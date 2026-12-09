<template>
  <el-dialog v-model="open" title="火情短信配置" class="fire-dialog alarm-sms-config" width="min(520px, 94vw)" top="5vh" append-to-body :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" :before-close="beforeClose">
    <p class="muted">新火情入库后，自动向列表中的所有号码发送通知。可添加或删除，最多100个；保存后对后续新火情生效。</p>
    <div v-if="error" class="fire-error" role="alert">{{ error }}<el-button link :disabled="saving || loading" @click="load">重新加载配置</el-button></div>
    <p v-if="loading" role="status">正在加载短信配置…</p>
    <el-form ref="form" :model="values" label-position="top" novalidate @submit.prevent="save" @keydown.enter="submitWithEnter">
      <div class="recipient-list">
        <el-form-item v-for="(recipient, index) in values.recipients" :key="recipient.key" :label="`接收号码${index + 1}`" :prop="`recipients.${index}.mobile`" :rules="[{ validator: validateMobile(recipient.key), trigger: 'blur' }]">
          <div class="recipient-row">
            <el-input v-model="recipient.mobile" :aria-label="`接收号码${index + 1}`" inputmode="tel" autocomplete="off" maxlength="11" :disabled="busy" />
            <el-button :icon="Delete" :aria-label="`删除接收号码${index + 1}`" :disabled="busy" @click="removeRecipient(index)">删除</el-button>
          </div>
        </el-form-item>
      </div>
      <el-button :icon="Plus" :disabled="busy || values.recipients.length >= 100" @click="addRecipient">添加接收号码</el-button>
      <span class="recipient-count muted">已配置 {{ values.recipients.length }} 个</span>
    </el-form>
    <el-alert v-if="loaded && !values.recipients.length" title="未配置接收号码，保存后将暂停后续新火情短信通知。" type="warning" :closable="false" show-icon class="empty-recipients" />
    <p class="muted">仅通知范围内的真实火警及设备手动报警；模拟报警、故障和历史警情不发送。已创建的短信任务保留原接收号码。</p>
    <template #footer><el-button :disabled="saving" @click="open = false">取消</el-button><el-button type="primary" :loading="saving" :disabled="loading || !loaded" @click="save">保存配置</el-button></template>
  </el-dialog>
</template>
<script setup>
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Delete, Plus } from '@element-plus/icons-vue'
import { getAlarmSmsConfig, saveAlarmSmsConfig } from '@/api/fire/sms'
const props = defineProps({ modelValue: Boolean })
const emit = defineEmits(['update:modelValue'])
const open = computed({ get: () => props.modelValue, set: value => { if (!saving.value) emit('update:modelValue', value) } })
const form = ref(), loading = ref(false), loaded = ref(false), saving = ref(false), error = ref('')
const values = reactive({ recipients: [], revision: null })
const busy = computed(() => loading.value || saving.value || !loaded.value)
const validateMobile = key => (_, value, done) => {
  const number = value?.trim()
  if (!/^1[3-9]\d{9}$/.test(number)) return done(new Error('请输入有效的11位手机号码'))
  done(values.recipients.some(row => row.key !== key && row.mobile.trim() === number) ? new Error('接收号码不能重复') : undefined)
}
let generation = 0, disposed = false, nextKey = 0
async function addRecipient() {
  if (busy.value || values.recipients.length >= 100) return
  values.recipients.push({ key: ++nextKey, mobile: '' })
  await nextTick()
  form.value?.$el.querySelectorAll('input')[values.recipients.length - 1]?.focus()
}
async function removeRecipient(index) {
  if (busy.value) return
  values.recipients.splice(index, 1)
  await nextTick(); form.value?.clearValidate()
  const target = form.value?.$el.querySelectorAll('input')[Math.min(index, values.recipients.length - 1)]
  ;(target || form.value?.$el.querySelector('button'))?.focus()
}
function beforeClose(done) { if (!saving.value) done() }
function submitWithEnter(event) { if (!event.isComposing && event.target.tagName === 'INPUT') { event.preventDefault(); save() } }
async function load() {
  if (saving.value) return
  const current = ++generation
  loading.value = true; loaded.value = false; error.value = ''
  try {
    const result = await getAlarmSmsConfig()
    if (current !== generation || disposed) return
    if (!result.data || !Number.isSafeInteger(Number(result.data.revision)) || Number(result.data.revision) < 1 || !Array.isArray(result.data.mobiles) || result.data.mobiles.length > 100 || result.data.mobiles.some(value => typeof value !== 'string')) throw new Error('短信配置响应异常，请重试')
    Object.assign(values, { recipients: result.data.mobiles.map(mobile => ({ key: ++nextKey, mobile })), revision: Number(result.data.revision) })
    loaded.value = true; form.value?.clearValidate()
  } catch (e) { if (current === generation && !disposed) error.value = e.message || '短信配置加载失败，请重试' }
  finally { if (current === generation && !disposed) loading.value = false }
}
async function save() {
  if (saving.value || loading.value || !loaded.value) return
  saving.value = true; error.value = ''
  try {
    if (!await form.value.validate().catch(() => false)) {
      saving.value = false; await nextTick(); form.value.$el.querySelector('.is-error input')?.focus(); return
    }
    await saveAlarmSmsConfig({ mobiles: values.recipients.map(row => row.mobile.trim()), revision: values.revision })
    if (disposed) return
    saving.value = false; ElMessage.success('短信接收号码已保存，将用于后续新火情'); open.value = false
  } catch (e) { if (!disposed) error.value = e.message || '保存失败，请重新加载配置核对后重试' }
  finally { saving.value = false }
}
watch(() => props.modelValue, value => {
  if (value) { Object.assign(values, { recipients: [], revision: null }); load() }
  else { generation++; loading.value = false; loaded.value = false }
})
onBeforeUnmount(() => { disposed = true; generation++ })
</script>
<style scoped>
.alarm-sms-config .muted { line-height:1.7; overflow-wrap:anywhere; }
.alarm-sms-config { max-height:90dvh; display:flex; flex-direction:column; }
.alarm-sms-config :deep(.el-dialog__body) { min-height:0; overflow-y:auto; }
.recipient-list { max-height:38vh; overflow-y:auto; padding:0 4px; }
.recipient-row { display:flex; gap:8px; width:100%; }
.recipient-row .el-input { flex:1; min-width:0; }
.recipient-count { margin-left:12px; }
.empty-recipients { margin-top:16px; }
</style>
