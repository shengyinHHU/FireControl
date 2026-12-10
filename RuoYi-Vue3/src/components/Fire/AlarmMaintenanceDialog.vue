<template>
  <el-dialog v-model="open" title="数据库维护" class="fire-dialog" width="min(560px, 94vw)" append-to-body :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving">
    <p>导入数据库前，开启维护模式即可暂停所有新版大屏的声音、闪烁和新增提醒，无需逐个关闭页面。</p>
    <p>维护期间设备接收和119同步继续运行。导入及初始化完成后，点击恢复；当前已有警情将作为历史静默加载，之后新增警情正常提醒。</p>
    <p v-if="loading" role="status">正在加载维护状态…</p>
    <el-alert v-if="state" :title="state.paused ? '维护模式已开启 · 大屏报警提示暂停' : '正常运行 · 大屏新增警情提示已启用'" :type="state.paused ? 'warning' : 'success'" :closable="false" show-icon />
    <p v-if="state" class="muted">最近操作：{{ state.operator || '系统' }} · {{ formatTime(state.changedAt) }}</p>
    <div v-if="error" class="fire-error" role="alert">{{ error }}<el-button link :disabled="saving || loading" @click="load">重新加载状态</el-button></div>
    <template #footer>
      <el-button :disabled="saving" @click="open = false">关闭</el-button>
      <el-button :type="state?.paused ? 'primary' : 'warning'" :loading="saving" :disabled="loading || !state" @click="change">{{ state?.paused ? '恢复正常提示' : '开启维护模式' }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getAlarmMaintenance, saveAlarmMaintenance } from '@/api/fire/alarmMaintenance'
const props = defineProps({ modelValue: Boolean }), emit = defineEmits(['update:modelValue'])
const loading = ref(false), saving = ref(false), state = ref(null), error = ref('')
const open = computed({ get: () => props.modelValue, set: value => { if (!saving.value) emit('update:modelValue', value) } })
let generation = 0, disposed = false
const formatTime = value => value ? new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) : '—'
async function load() {
  if (saving.value) return
  const current = ++generation; loading.value = true; error.value = ''; state.value = null
  try { const next = await getAlarmMaintenance(); if (current === generation && !disposed) state.value = next }
  catch (e) { if (current === generation && !disposed) error.value = e.message || '状态加载失败，请重试' }
  finally { if (current === generation && !disposed) loading.value = false }
}
async function change() {
  if (saving.value || loading.value || !state.value) return
  saving.value = true; error.value = ''
  const paused = !state.value.paused
  try {
    await ElMessageBox.confirm(paused ? '开启后，所有新版大屏暂停声音、闪烁和新增提醒。开启成功后再导入数据库。' : '请确认数据库导入及初始化、119同步已完成。恢复时当前已有警情将静默加载，之后新增警情正常提示。', paused ? '开启数据库维护' : '恢复大屏报警提示', { type: 'warning', confirmButtonText: paused ? '确认开启' : '确认恢复', cancelButtonText: '取消', closeOnClickModal: false })
    const next = await saveAlarmMaintenance({ paused, revision: state.value.revision })
    if (!disposed) { state.value = next; ElMessage.success(paused ? '维护模式已开启，所有新版大屏将暂停报警提示' : '已恢复，历史警情静默加载，新增警情正常提示') }
  } catch (e) { if (e !== 'cancel' && e !== 'close' && !disposed) error.value = e.message || '状态保存失败，请重新加载核对' }
  finally { saving.value = false }
}
watch(() => props.modelValue, value => { if (value) load(); else { generation++; loading.value = false } })
onBeforeUnmount(() => { disposed = true; generation++ })
</script>
