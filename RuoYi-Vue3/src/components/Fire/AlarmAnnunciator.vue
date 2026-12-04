<template>
  <div class="alarm-annunciator">
    <button type="button" class="alarm-sound-toggle" :class="{ enabled: soundOn }"
      :aria-pressed="soundOn" :aria-busy="enabling"
      :title="enabling ? '正在开启报警声音，点击可取消' : soundOn ? '收到新警情时播放报警声音，点击关闭' : '点击开启或重试报警声音'" @click="toggleSound">
      <el-icon class="alarm-sound-icon" aria-hidden="true"><BellFilled v-if="soundOn" /><MuteNotification v-else /></el-icon>
      <span>{{ soundOn ? '报警声音已开启' : '报警声音已关闭' }}</span>
    </button>
    <span v-if="active" class="alarm-signal-status" role="status">新警情报警中（{{ count }} 条）</span>
    <button v-if="active" type="button" class="alarm-signal-stop" @click="$emit('stop')">停止本次报警</button>
    <span v-if="message" class="alarm-sound-error" role="status">{{ message }}</span>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { BellFilled, MuteNotification } from '@element-plus/icons-vue'
import alarmAudioUrl from '@/assets/audio/firealarm.wav'

const props = defineProps({ active: Boolean, count: Number, sequence: Number })
defineEmits(['stop'])
const soundEnabled = ref(true), soundBlocked = ref(false), mediaAudible = ref(true), enabling = ref(false), message = ref('')
// Enabled means armed for new incidents, not that an idle dashboard is ringing.
// A rejected play, media failure or muted/zero-volume element must not show enabled.
const soundOn = computed(() => soundEnabled.value && !soundBlocked.value && mediaAudible.value)
let audio, previewTimer, generation = 0, playing = false, disposed = false

function stopSound() {
  generation++
  playing = false
  enabling.value = false
  clearTimeout(previewTimer)
  if (audio) { audio.pause(); audio.currentTime = 0 }
}

async function playSound(preview = false) {
  if (!audio || disposed) return
  if (playing) {
    if (!audio.paused && !enabling.value) soundBlocked.value = false
    return
  }
  clearTimeout(previewTimer)
  const current = ++generation
  playing = true
  enabling.value = true
  audio.loop = !preview
  message.value = ''
  try {
    if (audio.error) audio.load()
    await audio.play()
    if (disposed || current !== generation) return
    soundBlocked.value = false
    // A short preview confirms sound permission without leaving the siren running.
    if (preview && !props.active) previewTimer = setTimeout(stopSound, 1500)
  } catch (error) {
    if (disposed || current !== generation) return
    stopSound()
    soundBlocked.value = true
    message.value = error.name === 'NotAllowedError'
      ? '浏览器已拦截报警声音，请点击声音按钮重试开启'
      : '报警声音播放失败，请点击声音按钮重试开启'
  } finally {
    if (current === generation) enabling.value = false
  }
}

function toggleSound() {
  if (soundOn.value || enabling.value) {
    soundEnabled.value = false
    if (audio) audio.muted = true
    syncVolume()
    message.value = ''
    stopSound()
  } else {
    soundEnabled.value = true
    soundBlocked.value = true
    if (audio) { audio.muted = false; if (audio.volume === 0) audio.volume = 1 }
    syncVolume()
    // Call play directly in the gesture so browser sound permission can be granted.
    playSound(!props.active)
  }
}

function syncVolume() {
  if (audio) mediaAudible.value = !audio.muted && audio.volume > 0
}

watch([() => props.active, () => props.sequence], ([active]) => {
  // Promote an in-progress preview to the alarm loop when a new incident arrives.
  if (active && soundEnabled.value) {
    clearTimeout(previewTimer)
    if (audio) audio.loop = true
    playSound()
  } else {
    stopSound()
    message.value = ''
  }
})

onMounted(() => {
  audio = new Audio(alarmAudioUrl)
  audio.preload = 'auto'
  audio.onvolumechange = syncVolume
  syncVolume()
  audio.onerror = () => {
    if (disposed) return
    stopSound()
    soundBlocked.value = true
    if (soundEnabled.value) message.value = '报警声音加载失败，请点击声音按钮重试开启'
  }
  audio.onpause = () => {
    if (disposed || !playing || enabling.value || !props.active || !audio.paused) return
    stopSound()
    soundBlocked.value = true
    message.value = '报警声音已中断，请点击声音按钮重试开启'
  }
})
onBeforeUnmount(() => {
  disposed = true
  stopSound()
  if (audio) { audio.onerror = null; audio.onvolumechange = null; audio.onpause = null; audio.removeAttribute('src'); audio.load() }
})
</script>

<style scoped>
.alarm-annunciator { display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap; gap: 6px 10px; }
.alarm-annunciator button { border: 0; background: none; color: var(--fire-muted); padding: 2px; font: inherit; cursor: pointer; }
.alarm-annunciator button:hover { color: var(--fire-text); }
.alarm-annunciator button:active { opacity: .75; }
.alarm-annunciator button:focus-visible { outline: 2px solid var(--fire-cyan); outline-offset: 3px; }
.alarm-annunciator .alarm-sound-toggle { display: inline-flex; align-items: center; gap: 5px; white-space: nowrap; }
.alarm-annunciator .alarm-sound-toggle.enabled { color: var(--fire-cyan); }
.alarm-sound-icon { font-size: 15px; flex-shrink: 0; }
.alarm-signal-status, .alarm-sound-error, .alarm-annunciator .alarm-signal-stop { color: #ffb49c; }
.alarm-sound-error { flex-basis: 100%; line-height: 1.5; }
</style>
