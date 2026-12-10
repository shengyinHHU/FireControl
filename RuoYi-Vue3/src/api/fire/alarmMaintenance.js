import request from '@/utils/request'
import { normalizeDeviceRow } from './deviceAccess'

function control(value) {
  if (!value || typeof value.revision !== 'string' || !value.revision || typeof value.paused !== 'boolean') throw Error('报警提示状态响应异常，请重试')
  return value
}
export async function getAlarmMaintenance() {
  const response = await request({ url: '/fire/alarms/maintenance', silentError: true })
  return control(response.data)
}
export async function saveAlarmMaintenance(data) {
  const response = await request({ url: '/fire/alarms/maintenance', method: 'put', data, silentError: true, headers: { repeatSubmit: false } })
  return control(response.data)
}
export async function getDashboardAlarms() {
  const response = await request({ url: '/fire/alarms/dashboard', silentError: true })
  const data = response.data
  control(data?.control)
  if (typeof data.available !== 'boolean' || !Array.isArray(data.rows)) throw Error('警情快照响应异常，请重试')
  return { ...data, rows: data.rows.map(normalizeDeviceRow) }
}
