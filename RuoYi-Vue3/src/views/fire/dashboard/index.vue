<template>
  <div class="command-screen" ref="screen">
    <div v-if="pendingAlarmCount" class="alarm-light-border" aria-hidden="true"></div>
    <header class="command-header">
      <div class="header-left">
        <span class="shield">消</span
        ><span>南京江北新区</span>
      </div>
      <div class="command-title">
        <h1>大厂街道智慧消防监管平台</h1>
      </div>
      <div class="header-right">
        <span>{{ clock }}</span>
        <div>
          <AlarmAnnunciator :active="pendingAlarmCount > 0" :count="pendingAlarmCount" :sequence="alarmSequence" @stop="stopAlarmSignals" />
          <button @click="fullscreen">全屏</button
          ><button v-if="wideMap" @click="resetPanelLayout">还原布局</button
          ><router-link to="/fire/places">管理工作台 ↗</router-link>
        </div>
      </div>
    </header>
    <div v-if="error || alarmError || controlError" class="fire-error">
      {{ controlError || alarmError || error }}<el-button link @click="refresh">重试</el-button>
    </div>
    <div v-if="alarmControl?.paused" class="alarm-maintenance-note" role="status">数据库维护中 · 已暂停大屏声音、闪烁和新增提醒，当前保留维护前的警情列表；恢复后历史警情静默加载。</div>
    <div class="command-grid">
      <PanelStack ref="leftStack" class="command-column left-column" :enabled="wideMap" storage-key="fire:dashboard:panels:v1:left" :panels="leftPanels" :initial-sizes="initialLeftSizes">
        <template #overview>
        <Panel title="数据概览"
          ><div class="overview-grid">
            <button
              v-for="(s, i) in placeCategories"
              :key="s.name"
              :class="{ active: category === s.name }"
              :aria-pressed="category === s.name"
              @click="category = category === s.name ? '' : s.name"
            >
              <span class="stat-icon"
                ><el-icon
                  ><component
                    :is="
                      ['OfficeBuilding', 'School', 'Shop', 'FirstAidKit'][i]
                    " /></el-icon></span
              ><strong>{{ s.count }}</strong
              ><span>{{ s.name }}</span>
            </button>
          </div></Panel
        >
        </template>
        <template #places>
        <Panel title="重点场所" class="places-panel"
          ><template #action
            ><span class="tiny">{{ filteredPlaces.length }} 处</span></template
          ><el-input
            v-model="search"
            placeholder="搜索场所名称 / 地址"
            size="small"
            clearable
            ><template #prefix
              ><el-icon><Search /></el-icon></template
          ></el-input>
          <div class="screen-scroll place-rows">
            <button
              v-for="p in filteredPlaces"
              :key="p.id"
              @click="showPlace(p.id)"
            >
              <span
                >{{ p.name }}
                <small v-if="Array.isArray(p.onDuty)">（{{ p.onDuty.length }}人）</small></span
              ><b>详情 ›</b>
            </button>
            <p v-if="!filteredPlaces.length" class="fire-empty">暂无匹配场所</p>
          </div></Panel
        >
        </template>
        <template #monitor>
        <Panel :title="inspectionTab === 'inspections' ? '查岗管理' : '视频监控'" class="inspections-panel"
          ><template #action
            ><router-link :to="inspectionTab === 'video' ? '/fire/video' : '/fire/inspections'" class="tiny"
              >{{ inspectionTab === 'video' ? '全部监控 ›' : '查岗管理 ›' }}</router-link
            ></template
          >
          <el-tabs v-model="inspectionTab" class="monitor-panel-tabs">
            <el-tab-pane label="查岗管理" name="inspections" />
            <el-tab-pane label="视频监控" name="video" />
          </el-tabs>
          <VideoMonitor v-if="inspectionTab === 'video'" compact directory-tree />
          <InspectionManager v-else compact />
          </Panel
        >
        </template>
      </PanelStack>
      <div class="command-map">
        <MapPanel
          ref="map"
          :alarm-rows="displayAlarms"
          :place-rows="placesLoaded ? places : undefined"
          @changed="refreshResources"
          :panoramic="wideMap"
          @place="showPlace"
          @camera="showCamera"
          @alarm="showAlarm"
          @device="showDevice"
          @grid="grid = $event"
        />
        <div v-if="isFireMock" class="map-street-label">
          大厂街道 <small>演示模式</small>
        </div>
      </div>
      <PanelStack ref="rightStack" class="command-column right-column" :enabled="wideMap" storage-key="fire:dashboard:panels:v2:right" :panels="rightPanels" :initial-sizes="initialRightSizes">
        <template #alarms>
        <Panel title="消防警情" class="alarm-panel"
          ><template #action
            ><router-link to="/fire/alarms" class="tiny"
              >警情记录 ›</router-link
            ></template
          >
          <div class="fire-priority-note">🔥 待核验火警 <b>{{ activeFires.length }}</b></div>
          <p v-if="displayableAlarms.length > alarmDisplayLimit" class="tiny alarm-limit-note" role="status">最新 {{ alarmDisplayLimit }} 条 · <router-link to="/fire/alarms">全部记录 ›</router-link></p>
          <div v-show="!selectedAlarm" class="source-tabs">
            <button
              v-for="(s, i) in sources"
              :key="s"
              :class="{ active: source === s }"
              @click="source = s"
            >
              <span :class="'source-icon source-' + i"
                ><el-icon
                  ><component
                    :is="
                      ['Bell', 'Van', 'Cpu', 'Warning'][i]
                    " /></el-icon></span
              ><span>{{ s }}</span
              ><b>{{
                s === '全部'
                  ? displayAlarms.length
                  : displayAlarms.filter((a) => a.source === s).length
              }}</b>
            </button>
          </div>
          <div v-if="selectedAlarm" class="selected-fire">
            <div class="selected-fire-head"><strong>{{ selectedAlarm.sourceCode === '119' ? '119警情' : '火警上报（待核验）' }}</strong><button @click="alarmId = ''">返回列表 ›</button></div>
            <h3>{{ selectedAlarm.placeName }}</h3><p>{{ selectedAlarm.name }}</p>
            <dl><dt>发生时间</dt><dd>{{ selectedAlarm.occurredAt }}</dd><dt>来源状态</dt><dd><StatusTag :value="selectedAlarm.status" /></dd></dl>
            <div class="selected-fire-actions"><el-button type="danger" @click="alarmOpen = true">查看处置</el-button><AlarmPlaceArchive :key="selectedAlarm.id" :alarm-id="selectedAlarm.id" :address="selectedAlarm.address" @changed="refresh" /></div>
          </div>
          <div v-show="!selectedAlarm" class="screen-scroll alarm-list">
            <button
              v-for="a in filteredAlarms"
              :key="a.id"
              class="alarm-card"
              @click="showAlarm(a.id)"
            >
              <span
                class="alarm-symbol"
                :class="
                  a.source === 'AI监测预警'
                    ? 'ai'
                    : a.source === '119警情'
                      ? 'urgent'
                      : 'host'
                "
                ><el-icon
                  ><component
                    :is="
                      a.source === '119警情'
                        ? 'Van'
                        : a.source === 'AI监测预警'
                          ? 'Warning'
                          : 'Cpu'
                    " /></el-icon
              ></span>
              <div class="alarm-card-body">
                <div class="alarm-source">
                  <span>{{ a.source }}</span><span v-if="a.sourceCode === '119'">{{ a.caseTypeName }} · {{ a.caseNatureName }}</span>
                </div>
                <p class="alarm-content">{{ a.name }}</p>
                <div class="alarm-footer">
                  <div class="alarm-meta">
                    <span class="alarm-address">{{ a.placeName }}</span>
                    <time class="alarm-time">{{ a.occurredAt }}</time>
                  </div>
                  <StatusTag :value="a.status" />
                </div>
              </div>
            </button>
            <p v-if="!filteredAlarms.length" class="fire-empty">暂无匹配警情</p>
          </div></Panel
        >
        </template>
        <template #gateways>
        <Panel title="传输装置" class="gateways-panel"
          ><template #action
            ><router-link to="/fire/gateways" class="tiny"
              >设备台账 ›</router-link
            ></template
          >
          <div class="gateway-stats">
            <router-link v-for="s in gatewayStats" :key="s.name" :to="s.to"
              ><strong :style="{ color: s.color }">{{ s.value }}</strong
              ><span>{{ s.name }}</span></router-link
            >
          </div>
          <div class="history-head">
            <strong>设备上报（近24h）</strong
            ><el-input
              v-model="gatewaySearch"
              size="small"
              placeholder="单位 / 设备 / 预警"
              clearable
            />
          </div>
          <div class="screen-scroll history-list">
            <button v-for="a in history" :key="a.id" @click="showAlarm(a.id)">
              <div>
                <span>{{ a.occurredAt }}</span
                ><StatusTag :value="a.status" />
              </div>
              <strong>{{ a.placeName }}</strong>
              <p>{{ a.name }}</p>
              <small>设备：{{ a.deviceId }} · {{ a.source }}</small>
            </button>
            <p v-if="!history.length" class="fire-empty">近24小时暂无匹配记录</p>
          </div></Panel
        >
        </template>
      </PanelStack>
    </div>
    <footer class="command-footer">
      <span>街道消防安全监管中心</span>
      <span v-if="isFireMock">场所、查岗与监控为真实数据；其余业务为演示</span>
    </footer>
    <PlaceDetail
      v-model="placeOpen"
      :place-id="placeId"
      @changed="refresh"
    /><VideoDialog
      v-model="cameraOpen"
      :camera-id="cameraId"
      @changed="refresh"
    /><AlarmDetail v-model="alarmOpen" :alarm-id="alarmId" @changed="refresh" />
  </div>
</template>
<script setup>
import { updateSnapshot } from '@/api/fire/renderCache'
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fire } from '@/api/fire'
import { getToken } from '@/utils/auth'
import { startAlarmStream } from '@/api/fire/alarmStream'
import { createAlarmSignals } from '@/api/fire/alarmSignals'
import { getAlarmMaintenance, getDashboardAlarms } from '@/api/fire/alarmMaintenance'
import { deviceAlarmStats } from '@/api/fire/deviceAccess'
import { PLACE_LAYERS } from '@/api/fire/placeLayers'
import { listDashboardPlaces } from '@/api/fire/places'
import { canFire } from '@/api/fire/access'
import { hostAlarmSummary, isActiveFire, isDisplayAlarm } from '@/api/fire/rules'
import { isInAlarmScope } from '@/api/fire/dachangScope.js'
import { isFireMock } from '@/api/fire/config'
import { attempt } from '../useFire'
import Panel from '@/components/Fire/Panel.vue'
import PanelStack from '@/components/Fire/PanelStack.vue'
import VideoMonitor from '@/components/Fire/VideoMonitor.vue'
import InspectionManager from '@/components/Fire/InspectionManager.vue'
import StatusTag from '@/components/Fire/StatusTag.vue'
import MapPanel from '@/components/Fire/MapPanel.vue'
import PlaceDetail from '@/components/Fire/PlaceDetail.vue'
import AlarmPlaceArchive from '@/components/Fire/AlarmPlaceArchive.vue'
import VideoDialog from '@/components/Fire/VideoDialog.vue'
import AlarmDetail from '@/components/Fire/AlarmDetail.vue'
import AlarmAnnunciator from '@/components/Fire/AlarmAnnunciator.vue'
const alarmSignals = createAlarmSignals()
const alarmControl = ref(null), controlError = ref('')
let controlBusy = false, controlFence = 0
async function refreshAlarmControl() {
  if (disposed || controlBusy || !canFire('alarms')) return
  controlBusy = true
  let changed = false
  try {
    const next = await getAlarmMaintenance()
    if (disposed) return
    changed = alarmSignals.setControl(next)
    if (changed) { controlFence++; pendingAlarmCount.value = 0 }
    alarmControl.value = next; controlError.value = ''
  } catch (e) {
    if (!disposed) {
      alarmSignals.suspend(); controlFence++; pendingAlarmCount.value = 0; alarmControl.value = null
      controlError.value = (e.message || '报警提示状态加载失败') + '；提示已暂缓，正在重试'
    }
  } finally { controlBusy = false }
  if (changed && alarmControl.value && !alarmControl.value.paused) refreshAlarms()
}
const route = useRoute(), router = useRouter()
const pendingAlarmCount = ref(0), alarmSequence = ref(0)
function stopAlarmSignals() { alarmSignals.stop(); pendingAlarmCount.value = 0 }
const inspectionTab = ref('inspections')
const wideMap = ref(window.innerWidth > 1100)
const leftStack = ref(), rightStack = ref()
const leftPanels = [{id:'overview',label:'数据概览',minSize:106},{id:'places',label:'重点场所',minSize:150},{id:'monitor',label:'视频监控/查岗管理',minSize:240}]
const rightPanels = [{id:'alarms',label:'消防警情',minSize:240},{id:'gateways',label:'传输装置',minSize:180}]
const initialLeftSizes = available => [106, Math.max(0, available - 106 - available * .38), available * .38]
const initialRightSizes = available => {
  const alarmHeight = (window.innerHeight <= 800 ? 382 : available * 1.35 / 2.35) + 56
  return [alarmHeight, Math.max(0, available - alarmHeight)]
}
function resetPanelLayout(){leftStack.value?.reset();rightStack.value?.reset()}
const resizeMap = () => { wideMap.value = window.innerWidth > 1100 }
const screen = ref(),
  map = ref(),
  stats = ref({}),
  liveEventStats = ref({}),
  places = ref([]),
  alarms = ref([]),
  search = ref(''),
  category = ref(''),
  source = ref('全部'),
  sources = ['全部', '119警情', '传输装置', 'AI监测预警'],
  gatewaySearch = ref(''),
  grid = ref(''),
  clock = ref(''),
  error = ref(''),
  alarmError = ref('')
const placeOpen = ref(false),
  placeId = ref(''),
  cameraOpen = ref(false),
  cameraId = ref(''),
  alarmOpen = ref(false),
  alarmId = ref('')
const selectedAlarm = computed(() => alarms.value.find(a => a.id === alarmId.value && isDisplayAlarm(a)))
const placesLoaded = ref(false)
// Count the same database snapshot used by the category buttons' place list.
const placeCategories = computed(() => PLACE_LAYERS.map(layer => ({
  name: layer.label,
  count: placesLoaded.value ? places.value.filter(place => place.placeType === layer.type).length : '—',
})))
const filteredPlaces = computed(() =>
  places.value.filter(
    (p) =>
      (!category.value || p.category === category.value) &&
      (!grid.value || p.gridId === grid.value) &&
      (!search.value ||
        `${p.name || ''}${p.address || ''}`.includes(
          search.value,
        )),
  ),
)
const activeFires = computed(() => alarms.value.filter(isActiveFire))
const alarmDisplayLimit = 100
const displayableAlarms = computed(() => alarms.value.filter(isDisplayAlarm))
// The API orders by occurredAt DESC, id DESC; apply the cap after geographic and display filtering.
const displayAlarms = computed(() => displayableAlarms.value.slice(0, alarmDisplayLimit))
const filteredAlarms = computed(() =>
  displayAlarms.value.filter(
    (a) => source.value === '全部' || a.source === source.value,
  ),
)
const hostAlarmData = computed(() => hostAlarmSummary(alarms.value))
const history = computed(() =>
  hostAlarmData.value.rows.filter(
    (a) =>
      Date.now() -
        new Date(a.occurredAt.replace(' ', 'T') + '+08:00').getTime() <=
        86400000 &&
      `${a.name}${a.placeName}${a.deviceId}`.includes(gatewaySearch.value),
  ),
)
const gatewayStats = computed(() => [
  { name: '装置总量', value: stats.value.gateways ?? '—', color: '#4ed9ee', to: '/fire/gateways' },
  { name: '火警（24h）', value: liveEventStats.value.fireEvents ?? stats.value.fireEvents ?? '—', color: '#ed7e93', to: '/fire/alarms?kind=fire' },
  { name: '在线装置', value: stats.value.gatewayOnline ?? '—', color: '#45d6aa', to: '/fire/gateways' },
])


let polling,
  alarmPolling,
  controlPolling,
  streamRefreshTimer,
  alarmFollowup,
  stopAlarmStream,
  alarmBusy = false,
  alarmStatsBusy = false,
  alarmQueued = false,
  ticking,
  busy = false,
  disposed = false
async function refreshAlarmStats() {
  if (alarmStatsBusy || disposed) return
  alarmStatsBusy = true
  try { const data = await deviceAlarmStats(); if (!disposed) updateSnapshot(liveEventStats, data) }
  catch { /* Retain last successful counters; the next alarm refresh retries independently. */ }
  finally { alarmStatsBusy = false }
}
async function refreshAlarms() {
  if (disposed || !canFire('alarms') || !alarmControl.value || alarmControl.value.paused) return
  if (alarmBusy) { alarmQueued = true; return }
  alarmBusy = true
  const fence = controlFence
  refreshAlarmStats()
  try {
    const response = await getDashboardAlarms()
    if (disposed || fence !== controlFence || !alarmControl.value) return
    if (response.control.revision !== alarmControl.value.revision || response.control.paused || !response.available) {
      refreshAlarmControl(); return
    }
    updateSnapshot(alarms, response.rows.filter(isInAlarmScope))
    const simulationId = typeof route.query.simulation === 'string' ? route.query.simulation : ''
    const { fresh, pendingCount } = alarmSignals.update(alarms.value, simulationId)
    if (simulationId && alarms.value.some(row => row.id === simulationId && row.isSimulation)) {
      const { simulation, ...query } = route.query
      router.replace({ query })
    }
    pendingAlarmCount.value = pendingCount
    if (fresh.length) {
      alarmSequence.value++
      ElMessage.warning(`新增 ${fresh.length} 条消防警情，请及时核查`)
    }
    alarmError.value = ''
  } catch (e) {
    if (!disposed) alarmError.value = e.message || '警情刷新失败，正在重试；当前保留上次成功数据'
  } finally {
    alarmBusy = false
    if (alarmQueued && !disposed) {
      alarmQueued = false
      clearTimeout(alarmFollowup)
      alarmFollowup = setTimeout(refreshAlarms, 100)
    }
  }
}
async function refreshResources() {
  if (busy || disposed) return
  busy = true
  try {
    const [s, p, c] = await Promise.allSettled([
      fire.dashboard(),
      listDashboardPlaces(),
      canFire('cameras') ? fire.list('cameras', { pageSize: 1 }) : Promise.resolve({ rows: [], total: 0 }),
    ])
    if (disposed) return
    const nextStats = { ...stats.value, ...(s.status === 'fulfilled' ? s.value.data : {}) }
    if (p.status === 'fulfilled') {
      updateSnapshot(places, p.value.rows)
      placesLoaded.value = true
      nextStats.total = p.value.total
    }
    if (c.status === 'fulfilled') nextStats.cameras = c.value.total
    updateSnapshot(stats, nextStats)
    const failures = [s, p, c].flatMap((result, index) => result.status === 'rejected' ? [`${['统计', '场所', '监控'][index]}：${result.reason?.message || '加载失败'}`] : [])
    error.value = failures.join('；')
    map.value?.refresh()
  } catch (e) { if (!disposed) error.value = e.message }
  finally { busy = false }
}
function refresh() { refreshAlarmControl(); refreshAlarms(); refreshResources() }

function showPlace(id) {
  placeId.value = id
  placeOpen.value = true
}
function showCamera(id) {
  if (!canFire('cameras', 'preview')) {
    ElMessage.warning('无视频预览权限')
    return
  }
  cameraId.value = id
  cameraOpen.value = true
}
function showAlarm(id) {
  alarmId.value = id
  if (selectedAlarm.value) map.value?.focusAlarm(id)
  else alarmOpen.value = true
}
async function showDevice(id) {
  const r = await attempt(() => fire.get('devices', id))
  if (r?.data.cameraId) showCamera(r.data.cameraId)
  else ElMessage.info('该设备尚未绑定摄像头')
}
async function fullscreen() {
  try {
    if (document.fullscreenElement) await document.exitFullscreen()
    // Include dialogs and messages teleported to body in the fullscreen subtree.
    else await document.documentElement.requestFullscreen()
  } catch {
    ElMessage.info('浏览器未允许全屏，请使用 F11')
  }
}
const tick = () =>
  (clock.value = new Date().toLocaleString('zh-CN', {
    timeZone: 'Asia/Shanghai',
    hour12: false,
  }))
onMounted(() => {
  window.addEventListener('resize', resizeMap)
  tick()
  refresh()
  ticking = setInterval(tick, 1000)
  polling = setInterval(refreshResources, 30000)
  alarmPolling = setInterval(refreshAlarms, 3000)
  // Independent of the SQL snapshot: a slow/failed import query must not prevent global pause.
  controlPolling = setInterval(refreshAlarmControl, 3000)
  if (canFire('alarms')) stopAlarmStream = startAlarmStream({
    url: import.meta.env.VITE_APP_BASE_API + '/fire/alarms/stream', getToken, onChange: () => {
      // Coalesce bursts without postponing the first scheduled refresh.
      if (streamRefreshTimer || disposed) return
      streamRefreshTimer = setTimeout(() => { streamRefreshTimer = null; refreshAlarmControl(); refreshAlarms() }, 150)
    },
  })
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeMap)
  disposed = true
  clearInterval(ticking)
  clearInterval(polling)
  clearInterval(alarmPolling)
  clearInterval(controlPolling)
  clearTimeout(alarmFollowup)
  clearTimeout(streamRefreshTimer)
  stopAlarmStream?.()
})
</script>
<style scoped>
.alarm-maintenance-note { color:#e7bd70; padding:8px 12px; line-height:1.5; }
.command-screen {
  height: 100vh;
  min-height: 700px;
  display: flex;
  flex-direction: column;
  background: radial-gradient(ellipse at 50% 0, #103b56 0, #04152a 60%);
  padding: 0 18px;
  color: #c7dfed;
  overflow: hidden;
}
.alarm-light-border {
  position: fixed;
  inset: 0;
  z-index: 2001;
  pointer-events: none;
  border: 5px solid #ff443e;
  box-shadow: inset 0 0 26px 8px #ff302ccc;
  animation: alarm-border-pulse 1.2s ease-in-out infinite;
}
@keyframes alarm-border-pulse {
  0%, 100% { opacity: .18; }
  50% { opacity: 1; }
}
@media (prefers-reduced-motion: reduce) {
  .alarm-light-border { animation: none; opacity: 1; }
}
.command-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  min-height: 86px;
  position: relative;
  border-bottom: 1px solid #25516a;
}
.command-header:after {
  content: '';
  position: absolute;
  bottom: -1px;
  left: 32%;
  width: 36%;
  height: 2px;
  background: #37cde1;
  box-shadow: 0 0 12px #32bbda;
}
.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 24%;
  font-size: 14px;
  letter-spacing: 2px;
}
.header-left small {
  display: block;
  font-size: 9px;
  color: #648da6;
  letter-spacing: 2px;
  margin-top: 8px;
}
.shield {
  border: 1px solid #2d9bb7;
  color: #4ed4e7;
  padding: 9px 10px;
  font-size: 20px;
  clip-path: polygon(0 0, 100% 0, 100% 80%, 50% 100%, 0 80%);
  background: #104256;
}
.command-title {
  text-align: center;
  flex: 1;
}
.command-title h1 {
  font-size: clamp(22px, 1.8vw, 34px);
  letter-spacing: 4px;
  margin: 0;
  color: #dbf7ff;
  text-shadow: 0 0 20px #3991b066;
  font-weight: 600;
}
.command-title p {
  font-size: 10px;
  letter-spacing: 7px;
  color: #77acc3;
  margin: 8px 0 0;
}
.header-right {
  width: 24%;
  text-align: right;
  font-family: Consolas, 'Microsoft YaHei', sans-serif;
  font-size: 14px;
  color: #aed2e3;
}
.header-right > div {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 6px 10px;
  margin-top: 10px;
  font-size: 11px;
}
.header-right .alarm-annunciator { flex: 1 1 100%; }
.header-right button, .header-right a { white-space: nowrap; }
.header-right button {
  border: 0;
  background: none;
  color: #7ba6ba;
  cursor: pointer;
  padding: 0;
}
.header-right a {
  color: #47c7de;
}
.command-grid {
  display: grid;
  grid-template-columns: minmax(255px, 22%) minmax(400px, 1fr) minmax(
      300px,
      24%
    );
  gap: 12px;
  flex: 1;
  min-height: 0;
}
.command-column {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}
.left-column > .fire-panel:first-child {
  flex: 0 0 26%;
}
.places-panel {
  flex: 1;
  min-height: 0;
}
.inspections-panel {
  flex: 0 0 33%;
  min-height: 0;
}
.command-column :deep(.panel-body) {
  height: calc(100% - 44px);
  display: flex;
  flex-direction: column;
}
.overview-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 7px;
  height: 100%;
}
.overview-grid button {
  border: 1px solid #1a3f59;
  background: #0b2c4980;
  color: #8fb9d0;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: 11px;
  border-radius: 3px;
}
.overview-grid button.active {
  border-color: #42bed4;
  background: #15455c;
}
.overview-grid strong {
  font-size: clamp(22px, 2vw, 34px);
  font-family: Consolas, monospace;
  line-height: 1.1;
  color: #e0f8ff;
  text-shadow: 0 0 10px #43cfe055;
}
.stat-icon {
  border: 1px solid #23617c;
  border-radius: 50%;
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  background: #14465e;
  color: #43bad5;
  font-size: 17px;
}
.screen-scroll {
  overflow: auto;
  min-height: 0;
  scrollbar-width: thin;
  scrollbar-color: #24657f transparent;
}
.place-rows {
  margin-top: 9px;
  flex: 1;
}
.place-rows > button {
  display: flex;
  justify-content: space-between;
  gap: 5px;
  width: 100%;
  text-align: left;
  padding: 11px 10px;
  background: #0a2b46;
  border: 1px solid #11364f;
  color: #bbd7e7;
  margin-bottom: 7px;
  font-size: 12px;
  cursor: pointer;
}
.place-rows b {
  font-size: 10px;
  color: #35b9d3;
  white-space: nowrap;
}
.place-rows small {
  color: #93b8c9;
}
.tiny {
  font-size: 10px;
  color: #5899b4;
}
.inspection-filter {
  display: flex;
  gap: 7px;
  align-items: center;
  margin-bottom: 9px;
}
.inspection-filter > .el-select {
  flex: 1;
  min-width: 0;
}
.inspection-filter > span {
  color: #4baccc;
  font-size: 10px;
  white-space: nowrap;
}
.inspection-card {
  width: 100%;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border: 1px solid #12364e;
  padding: 10px;
  background: #08243d;
  text-align: left;
  margin-bottom: 8px;
  color: #86aec7;
  cursor: pointer;
}
.inspection-card p {
  margin: 0 0 5px;
  font-size: 10px;
}
.inspection-card strong {
  font-weight: 400;
  color: #bed9e8;
}
.inspection-card :deep(.fire-status) {
  font-size: 9px;
  padding: 0 8px;
  line-height: 17px;
}
.mini-camera {
  width: 70px;
  height: 62px;
  background: linear-gradient(145deg, #102b32, #030d17);
  border: 1px solid #1a3e4d;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: space-around;
  color: #426c77;
  flex-shrink: 0;
}
.mini-camera span {
  color: #ca656c;
  font-size: 8px;
}
.mini-camera small {
  font-size: 8px;
}
.command-map {
  position: relative;
  min-height: 0;
  border: 1px solid #1c6680;
}
.command-map :deep(.fire-map) {
  min-height: 100%;
  border: 0;
}
.map-street-label {
  position: absolute;
  bottom: 80px;
  left: 35px;
  font-size: 22px;
  letter-spacing: 6px;
  color: #8caeb2;
  pointer-events: none;
  opacity: 0.65;
}
.map-street-label small {
  display: block;
  font-size: 9px;
  letter-spacing: 3px;
  margin-top: 10px;
}
.alarm-panel {
  flex: 1.08;
  min-height: 0;
}
.gateways-panel {
  flex: 1;
  min-height: 0;
}
.source-tabs {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px;
  margin-bottom: 10px;
}
.source-tabs button {
  background: #08223a;
  border: 1px solid #123b56;
  border-radius: 3px;
  color: #7da7be;
  font-size: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 7px 0;
  cursor: pointer;
}
.source-tabs button.active {
  background: #104462;
  border-color: #218aaa;
  color: #c8ebf6;
}
.source-tabs b {
  font-size: 12px;
  font-family: Consolas, monospace;
}
.source-icon {
  width: 25px;
  height: 25px;
  border: 1px solid #3c728a;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 15px;
  color: #72c7e1;
}
.source-1 {
  color: #f78c97;
  border-color: #805260;
}
.source-2 {
  color: #d9c67d;
  border-color: #756a43;
}
.source-3 {
  color: #b092ed;
  border-color: #64538f;
}
.alarm-list {
  flex: 1;
}
.alarm-limit-note { flex-shrink: 0; margin: 0 0 8px; line-height: 1.5; }
.alarm-card {
  width: 100%;
  border: 1px solid #11334d;
  border-radius: 4px;
  background: #08243d;
  padding: 10px 9px;
  display: flex;
  gap: 9px;
  color: #c5dfec;
  text-align: left;
  margin-bottom: 8px;
  cursor: pointer;
}
.alarm-symbol {
  width: 33px;
  height: 35px;
  display: grid;
  place-items: center;
  border: 1px solid #664052;
  border-radius: 8px;
  font-size: 22px;
  color: #ed839a;
  background: #2d253a;
  flex-shrink: 0;
}
.alarm-symbol.ai {
  color: #b28ae2;
  border-color: #594b7c;
  background: #272746;
}
.alarm-symbol.host {
  color: #d2bf80;
  border-color: #756848;
  background: #2d3031;
}
.alarm-card-body {
  flex: 1;
  min-width: 0;
}
.alarm-source {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 4px 8px;
  font-size: 10px;
  color: #c290b6;
}
.alarm-card .alarm-content {
  color: var(--fire-text, #e5f1fa);
  font-size: 12px;
  line-height: 1.5;
  margin: 7px 0;
  overflow-wrap: anywhere;
}
.alarm-footer {
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: space-between;
}
.alarm-meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.alarm-address {
  font-size: 11px;
  color: #7dd8e8;
}
.alarm-time {
  font-size: 10px;
  color: #d9c67d;
  font-variant-numeric: tabular-nums;
}
.alarm-footer :deep(.fire-status) {
  font-size: 9px;
  padding: 1px 5px;
  line-height: 16px;
  max-width: 47px;
  white-space: normal;
  flex-shrink: 0;
}
.gateway-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px;
  margin-bottom: 12px;
}
.gateway-stats > a {
  display: flex;
  flex-direction: column;
  align-items: center;
  background: #0a2a45;
  border: 1px solid #143a54;
  padding: 8px 0;
}
.gateway-stats strong {
  font-size: 26px;
  font-family: Consolas, monospace;
  line-height: 1.1;
  text-shadow: 0 0 8px currentColor;
}
.gateway-stats span {
  font-size: 10px;
  color: #7aa1b8;
  margin-top: 5px;
}
.history-head {
  display: flex;
  gap: 9px;
  align-items: center;
  margin-bottom: 8px;
}
.history-head strong {
  color: #55bbd1;
  font-size: 11px;
  white-space: nowrap;
}
.history-head .el-input {
  min-width: 0;
}
.history-list {
  flex: 1;
}
.history-list > button {
  width: 100%;
  background: #08243b;
  border: 1px solid #13354d;
  text-align: left;
  padding: 10px;
  color: #accbde;
  margin-bottom: 7px;
  cursor: pointer;
}
.history-list > button > div {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 10px;
  color: #6e96ae;
}
.history-list strong {
  display: block;
  color: #51bed3;
  font-size: 11px;
  margin-top: 6px;
}
.history-list p {
  font-size: 11px;
  margin: 5px 0;
}
.history-list small {
  font-size: 9px;
  color: #6e96ae;
}
.history-list :deep(.fire-status) {
  font-size: 9px;
  line-height: 16px;
  padding: 0 6px;
}
.command-footer {
  display: flex;
  justify-content: space-between;
  height: 24px;
  align-items: center;
  color: #426c85;
  font-size: 9px;
  letter-spacing: 1px;
}
@media (max-height: 850px) and (min-width: 1100px) {
  .command-header {
    min-height: 72px;
  }
  .stat-icon {
    display: none;
  }
  .inspection-card {
    padding: 7px;
  }
  .alarm-card {
    padding: 7px;
  }
  .gateway-stats strong {
    font-size: 23px;
  }
}
@media (max-width: 1100px) {
  .command-screen {
    height: auto;
    overflow: visible;
    min-height: 100vh;
  }
  .command-grid {
    grid-template-columns: 1fr 1fr;
  }
  .command-map {
    grid-column: 1/-1;
    grid-row: 1;
    height: 550px;
  }
  .command-column {
    min-height: 850px;
  }
  .header-left {
    display: none;
  }
  .header-right {
    width: auto;
  }
  .command-title h1 {
    font-size: 22px;
  }
  .command-title p {
    letter-spacing: 3px;
  }
  .header-right > span {
    font-size: 11px;
  }
  .command-header {
    gap: 10px;
  }
  .command-column :deep(.panel-body) {
    max-height: 450px;
  }
  .command-footer {
    margin-top: 15px;
  }
}
@media (max-width: 650px) {
  .command-screen {
    padding: 0 8px;
  }
  .command-grid {
    display: flex;
    flex-direction: column;
  }
  .command-map {
    order: -1;
    height: 500px;
  }
  .command-title h1 {
    font-size: 17px;
    letter-spacing: 1px;
  }
  .command-title p {
    font-size: 8px;
    letter-spacing: 1px;
  }
  .header-right > span {
    display: none;
  }
  .header-right > div {
    flex-direction: column;
    gap: 6px;
  }
  .command-column {
    min-height: auto;
  }
  .command-column > .fire-panel {
    min-height: 260px;
  }
  .overview-grid {
    min-height: 180px;
  }
  .command-column :deep(.panel-body) {
    max-height: 420px;
  }
  .command-footer > span:nth-child(2) {
    display: none;
  }
}

/* Unified command-center styling, matching the supplied blue GIS reference. */
.command-screen { background: radial-gradient(ellipse at 50% 0, #122b61 0, #030b20 65%); border: 1px solid #2861aa; }
.command-header { background: linear-gradient(180deg, #173f8caa, #0b1d4766); border-bottom: 2px solid #337cdd; }
.command-title { padding: 12px 24px; background: linear-gradient(180deg, #2156b988, #14376c33); clip-path: polygon(0 0,100% 0,94% 100%,6% 100%); border-bottom: 3px solid #36a6f3; }
.command-title h1 { color:#eef5ff; text-shadow:0 0 14px #408aff; }
.command-column :deep(.fire-panel) { background: linear-gradient(135deg,#122653ed,#0c1b3cdd); border:1px solid #265ca0; box-shadow:inset 0 0 30px #14367544; }
.command-column :deep(.fire-panel > header) { background:linear-gradient(90deg,#19418288,transparent); border-bottom:1px solid #26569a; }
.command-column :deep(.panel-line) { width:10px; height:10px; transform:rotate(45deg); background:#1bbdf4; border:2px solid #307dce; box-shadow:0 0 10px #137cdd; }
.command-map { border-color:#2256a0; box-shadow:inset 0 0 45px #163366; }
.fire-priority-note { padding:9px 10px; margin-bottom:8px; background:linear-gradient(90deg,#742c3e88,#142956); border-left:3px solid #ff7667; color:#ffbdab; font-size:12px; }
.fire-priority-note b { font-size:20px; margin:0 6px; color:#fff1df; }
.fire-priority-note span { float:right; font-size:10px; margin-top:5px; }
.alarm-card { background:linear-gradient(110deg,#34253eaa,#122449); border-color:#514361; }
.gateway-stats > a, .overview-grid button, .history-list > button, .inspection-card, .place-rows > button { background:#10244bcc; border-color:#254576; }
/* Map-first command layout: floating readable panels, quiet chrome. */
.command-screen { --left-panel:clamp(280px,23vw,370px); --right-panel:clamp(320px,26vw,420px); padding:0 14px; background:#050b18; }
.command-header { min-height:72px; background:linear-gradient(180deg,#102954,#081427); }
.command-title { padding:8px 18px; }
.command-title h1 { font-size:clamp(23px,1.8vw,34px); letter-spacing:3px; text-shadow:none; }
.command-title p { margin-top:6px; }
.command-column :deep(.fire-panel) { background:linear-gradient(135deg,#102348f5,#0c1b35ed); border:1px solid #294b72; box-shadow:0 8px 26px #0005; backdrop-filter:blur(5px); }
.command-column :deep(.fire-panel > header) { height:38px; background:#15305588; }
.command-column :deep(.fire-panel h2) { font-size:16px; color:#d3ecf7; }
.command-column :deep(.panel-body) { height:calc(100% - 38px); padding:10px; }
.command-column :deep(.panel-line) { box-shadow:none; width:7px; height:7px; }
.tiny { font-size:12px; color:#8ab5ce; }
.overview-grid { grid-template-columns:repeat(4,1fr); gap:5px; }
.overview-grid button { min-width:0; padding-inline:2px; border:0; background:transparent; font-size:11px; gap:6px; }
.overview-grid button > span:last-child { white-space:nowrap; }
.overview-grid strong { font-size:28px; text-shadow:none; }
.stat-icon { display:none; }
.place-rows > button { padding:11px 9px; font-size:14px; border:0; border-bottom:1px solid #28415f; background:transparent; margin-bottom:3px; }
.place-rows b, .place-rows small { font-size:12px; }
.inspection-card { background:#10243b; padding:10px; }
.inspection-card p { font-size:12px; line-height:1.4; }
.inspection-filter > span { font-size:12px; }
.fire-priority-note { font-size:14px; padding:7px 10px; margin-bottom:6px; }
.fire-priority-note span { font-size:12px; }
.fire-priority-note b { font-size:22px; }
.source-tabs { gap:4px; margin-bottom:8px; }
.source-tabs button { flex-direction:row; justify-content:center; flex-wrap:wrap; font-size:11px; padding:6px 2px; border:0; background:#173253; }
.source-icon { display:none; }
.source-tabs button.active { background:#275078; color:#fff; }
.source-tabs b { font-size:13px; }
.alarm-card { padding:9px; gap:6px; margin-bottom:6px; background:#20243be6; border:1px solid #573f4b; border-left:2px solid #ec795e; }
.alarm-symbol { display:none; }
.alarm-code { font-size:11px; color:#9cb7ce; }
.alarm-code span { font-size:11px; color:#abbdd4; }
.alarm-card p { font-size:14px; font-weight:500; margin:5px 0; line-height:1.4; }
.alarm-footer small { font-size:12px; line-height:1.4; color:#a6bfd1; }
.alarm-footer :deep(.fire-status) { font-size:11px; max-width:none; white-space:nowrap; }
.gateway-stats { gap:4px; margin-bottom:8px; }
.gateway-stats > a { padding:5px 0; border:0; background:#17304a77; }
.gateway-stats strong { font-size:23px; text-shadow:none; }
.gateway-stats span { font-size:12px; margin-top:3px; }
.history-head strong { font-size:12px; }
.history-list > button { padding:8px; }
.history-list strong, .history-list p { font-size:13px; }
.history-list small, .history-list > button > div { font-size:11px; }
.map-street-label { display:none; }
@media(min-width:1101px) {
  .command-grid { position:relative; display:block; }
  .command-map { position:absolute; inset:0 -14px; border:0; box-shadow:none; z-index:0; }
  .command-map :deep(.fire-map) { min-height:100%; }
  .command-column { position:absolute; top:8px; bottom:8px; z-index:2; gap:10px; }
  .left-column { left:0; width:var(--left-panel); }
  .right-column { right:0; width:var(--right-panel); }
  .left-column > .fire-panel:first-child { flex:0 0 106px; }
  .places-panel { flex:1; }
  .inspections-panel { flex:0 0 38%; }
  .alarm-panel { flex:1.35; }
  .gateways-panel { flex:1; }
  .command-map :deep(.map-search) { left:calc(var(--left-panel) + 32px); width:calc(100% - var(--left-panel) - var(--right-panel) - 64px); top:14px; }
  .command-map :deep(.map-layer-toggle), .command-map :deep(.map-layer-buttons) { left:calc(var(--left-panel) + 32px); }
  .command-map :deep(.map-caption), .command-map :deep(.map-fire-legend) { left:calc(var(--left-panel) + 32px); }
  .command-map :deep(.map-zoom) { right:calc(var(--right-panel) + 32px); }
  .command-map :deep(.map-grid-info) { top:120px; left:calc(var(--left-panel) + 32px); }
  .command-map :deep(.map-error) { left:calc(var(--left-panel) + 32px); max-width:calc(100% - var(--left-panel) - var(--right-panel) - 64px); }
}
@media(min-width:1101px) and (max-height:800px) {
  .command-header { min-height:64px; }
  .command-title p { display:none; }
  .alarm-panel { flex:0 0 382px; }
  .alarm-card { padding:6px 8px; }
  .alarm-footer small { font-size:11px; }
  .fire-priority-note { padding:4px 8px; }
  .command-column :deep(.panel-body) { padding:8px; }
  .gateway-stats { gap:2px; }
  .gateway-stats strong { font-size:20px; }
  .gateway-stats span { font-size:10px; white-space:nowrap; }
}
@media(max-width:1100px) {
  .command-column { min-height:1000px; }
  .left-column > .fire-panel:first-child { flex:0 0 125px; }
  .overview-grid { min-height:75px; }
  .alarm-panel { min-height:430px; }
}
@media(max-width:650px) {
  .command-header { flex-wrap:wrap; padding-block:10px; }
  .command-title { flex:1 1 100%; min-width:0; }
  .command-title h1 { font-size:17px; letter-spacing:1px; }
  .header-right { width:100%; flex:1 1 100%; }
  .header-right > div { flex-direction:row; justify-content:center; margin-top:0; }
  .header-right .alarm-annunciator { justify-content:center; }
  .command-column { min-height:0; }
  .command-column > .fire-panel:first-child { min-height:130px; }
  .right-column > .alarm-panel:first-child { min-height:430px; }
}
.selected-fire { overflow:auto; min-height:0; padding:4px 2px; }
.selected-fire-head { display:flex; justify-content:space-between; align-items:center; font-size:13px; color:#ffb49c; }
.selected-fire-head button { border:0; background:none; color:#8fcbe2; cursor:pointer; }
.selected-fire h3 { margin:12px 0 6px; font-size:18px; color:#edf5ff; }
.selected-fire p { font-size:14px; margin:0 0 12px; }
.selected-fire dl { display:grid; grid-template-columns:70px 1fr; gap:9px; font-size:12px; }
.selected-fire dt { color:#8ba8bf; } .selected-fire dd { margin:0; }
.selected-fire-actions { display:flex; gap:8px; margin-top:12px; }
.selected-fire-actions .el-button + .el-button { margin-left:0; }
/* Resizable columns own the available height; only panel contents scroll. */
.command-column.panel-stack-enabled :deep(.fire-panel) { display:flex; flex-direction:column; flex:1 1 auto; min-height:0; }
.command-column.panel-stack-enabled :deep(.fire-panel > header) { flex:0 0 38px; }
.command-column.panel-stack-enabled :deep(.panel-body) { flex:1; height:auto; min-height:0; max-height:none; overflow:hidden; }
.panel-stack-enabled .monitor-panel-tabs,
.panel-stack-enabled .fire-priority-note,
.panel-stack-enabled .source-tabs,
.panel-stack-enabled .gateway-stats,
.panel-stack-enabled .history-head { flex-shrink:0; }
.panel-stack-enabled .selected-fire { flex:1; }
.command-column.panel-stack-enabled :deep(.inspection-manager.compact) { display:flex; flex-direction:column; flex:1; min-height:0; overflow:hidden; }
.command-column.panel-stack-enabled :deep(.inspection-toolbar) { flex-shrink:0; }
.command-column.panel-stack-enabled :deep(.inspection-cards) { flex:1; min-height:0; max-height:none; align-content:start; }
/* Narrow screens retain natural document scrolling instead of drag handles. */
@media(max-width:1100px) {
  .command-column :deep(.panel-stack-pane[data-panel="overview"]) { flex:0 0 125px; }
  .command-column :deep(.panel-stack-pane[data-panel="places"]) { flex:1 0 300px; }
  .command-column :deep(.panel-stack-pane[data-panel="monitor"]) { flex:0 0 380px; }
  .command-column :deep(.panel-stack-pane[data-panel="alarms"]) { flex:1.35 0 430px; }
  .command-column :deep(.panel-stack-pane[data-panel="gateways"]) { flex:1 0 264px; }
}
@media(max-width:650px) {
  .command-column :deep(.panel-stack-pane[data-panel="overview"]) { flex-basis:130px; }
}
</style>


