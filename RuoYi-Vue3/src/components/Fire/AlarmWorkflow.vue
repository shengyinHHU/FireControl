<template>
  <section aria-label="共享处置流程">
    <h3>协同处置 · {{ workflowStateLabel(workflow?.state) }}</h3>
    <p class="muted">此处为本平台共享处置状态，与来源案件状态分别记录。每 5 秒同步。</p>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-alert v-if="submitError" :title="submitError" type="warning" :closable="false" />
    <el-button @click="load" :disabled="saving">刷新流程</el-button>
    <template v-if="workflow">
      <p class="workflow-stage-guide">{{ stageGuide }}</p>
      <p>{{ workflow.myPending ? '我的待办' : '当前无我的待办' }}</p>
      <FireResponseGuide v-model="category" :disabled="saving || !workflow.allowedActions?.includes('submit')" />
      <el-timeline>
        <el-timeline-item v-for="(item, i) in workflow.history" :key="i" :timestamp="item.time">
          <strong>{{ workflowActionLabel(item.action) }} · {{ item.operator }}</strong>
          <p>{{ workflowStateLabel(item.fromState) }} → {{ workflowStateLabel(item.toState) }}</p>
          <p style="white-space:pre-wrap">{{ item.note }}</p>
        </el-timeline-item>
      </el-timeline>
      <template v-if="workflow.allowedActions?.length">
        <el-input v-model="note" type="textarea" :rows="4" maxlength="1000" show-word-limit :placeholder="stageGuide + '（必填）'" :disabled="saving" />
        <div style="margin-top:16px">
          <el-button v-for="action in workflow.allowedActions" :key="action" :type="action === 'reject' ? 'warning' : 'primary'" :disabled="saving || !!error || !note.trim() || (action === 'submit' && !category)" @click="submit(action)">{{ workflowActionLabel(action) }}</el-button>
        </div>
      </template>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import request from '@/utils/request'
import { simulationRequestId } from '@/api/fire/alarmSimulation'
import FireResponseGuide from './FireResponseGuide.vue'
import { workflowStateLabel, workflowActionLabel } from '@/api/fire/workflowLabels'
const props = defineProps({ alarmId: { type: String, required: true } })
const emit = defineEmits(['changed'])
const submitError = ref('')
const workflow = ref(null), category = ref(''), note = ref(''), error = ref(''), saving = ref(false)
let pendingRequest = null, draftVersion = null
let timer, disposed = false, loading = false
const stageGuide = computed(() => ({
  intake: '核实起火地点、起火物、被困与伤亡情况、火势及报警人联系方式，记录信息真伪和研判依据。',
  initial_response: '立即报告站队领导、新区应急响应中心及消防、公安等部门；同步到场配合专业救援，在职责范围内开展先期处置，不违规开展专业灭火。记录电话及信息报送站主要领导、分管领导、队室负责人的情况，并填写信息快报。',
  duty_review: '值班领导审核火情信息和处置说明，填写审核意见。',
  team_review: '站带队领导审阅先期处置及信息快报，填写审阅意见。',
  chief_sign: '主要领导审签信息快报，填写审签意见。',
  reporting: '记录报送街道办事处总值班室、新区应急响应中心的时间、方式、接收人及报送内容。本操作仅登记报送情况。',
  tracking: '持续跟踪火情，记录处置进展；处置结束后填写结果并申请闭环。',
  closure_review: '核查报送及处置记录，填写闭环审核意见。',
  closed: '本次处置已闭环，可查看完整办理记录。'
}[workflow.value?.state] || '请查看当前流程。'))
const url = () => `/fire/alarms/${encodeURIComponent(props.alarmId)}/workflow`
async function load() {
  if (loading || saving.value || disposed) return
  loading = true
  try {
    const { data } = await request({ url: url(), silentError: true })
    if (disposed) return
    const changed = workflow.value && workflow.value.version !== data.version
    if (!workflow.value || changed) category.value = data.category === 'elevated' ? '一般及较大突发事件 / 敏感突发事件' : data.category === 'ordinary' ? '普通事件' : ''
    workflow.value = data
    error.value = ''
    if (changed) {
      if (note.value.trim()) submitError.value = '流程已更新，请核对记录；提交将校验填写时的版本，过期内容不会覆盖其他人的处置。'
      else draftVersion = data.version
      emit('changed')
    }
    if (draftVersion === null) draftVersion = data.version
  } catch (e) { if (!disposed) error.value = e.message || '流程读取失败，请刷新' }
  finally { loading = false }
}
async function submit(action) {
  if (saving.value || !workflow.value?.allowedActions?.includes(action)) return
  saving.value = true
  submitError.value = ''
  try {
    const payload = { action, note: note.value.trim(), category: category.value === '普通事件' ? 'ordinary' : 'elevated', version: draftVersion }
    const signature = JSON.stringify(payload)
    if (!pendingRequest || pendingRequest.signature !== signature) pendingRequest = { signature, data: { ...payload, requestId: simulationRequestId() } }
    await request({ url: url(), method: 'post', headers: { repeatSubmit: false }, data: pendingRequest.data })
    pendingRequest = null
    draftVersion = null
    note.value = ''
    emit('changed')
  } catch (e) { submitError.value = e.message || '提交失败，请核对最新状态'; if (draftVersion !== workflow.value.version) { draftVersion = workflow.value.version; pendingRequest = null; submitError.value += '；已更新版本，请核对后重新提交。' } }
  finally { saving.value = false; await load() }
}
onMounted(() => { load(); timer = setInterval(load, 5000) })
onBeforeUnmount(() => { disposed = true; clearInterval(timer) })
</script>
