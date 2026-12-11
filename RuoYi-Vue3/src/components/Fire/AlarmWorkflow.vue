<template>
  <section aria-label="共享处置流程">
    <h3>警情处置 · {{ workflowStateLabel(workflow?.state) }}</h3>
    <p class="muted">处置提交 → 审批闭环；记录自动同步。</p>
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
  intake: '填写核查情况、实际措施、报送情况和处置结果，提交审批。',
  closure_review: '核查处置记录并填写审批意见，通过后闭环；需补充时退回处置。',
  closed: '已闭环，可查看完整处置记录。'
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
