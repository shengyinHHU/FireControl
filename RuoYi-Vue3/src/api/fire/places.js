import request from '@/utils/request'
import { getToken } from '@/utils/auth'
import { PLACE_LAYERS, normalizePlaceCategory, normalizePlaceRecord } from './placeLayers'

function requireLogin() {
  if (!getToken()) throw Error('请先登录后加载真实场所')
}
// Always query the real backend, even while unrelated dashboard business is in demo mode.
export function listMapPlaces() {
  requireLogin()
  return request({ url: '/fire/places/map', method: 'get' })
}
export async function listDatabasePlaces(query = {}) {
  requireLogin()
  const { category, keyword, ...params } = query
  if (category) params.placeType = (category === '机关单位' ? 'government' : PLACE_LAYERS.find(layer => layer.label === normalizePlaceCategory(category))?.type) || category
  if (keyword) params.name = keyword
  const response = await request({ url: '/fire/places/list', method: 'get', params })
  return { ...response, rows: (response.rows || []).map(normalizePlaceRecord).filter(Boolean) }
}

// The command screen filters locally, so its counters and list need every page,
// including records without map coordinates. Never publish a partial snapshot.
export async function listDashboardPlaces() {
  const pageSize = 1000
  const first = await listDatabasePlaces({ pageNum: 1, pageSize })
  const rows = [...first.rows]
  for (let pageNum = 2; rows.length < first.total; pageNum++) {
    const next = await listDatabasePlaces({ pageNum, pageSize })
    if (next.total !== first.total || !next.rows.length) throw Error('场所数据已变化，请重新加载')
    rows.push(...next.rows)
  }
  if (rows.length !== first.total || new Set(rows.map(row => row.id)).size !== rows.length) {
    throw Error('场所数据已变化，请重新加载')
  }
  return { ...first, rows }
}
export async function getDatabasePlace(id) {
  requireLogin()
  const response = await request({ url: `/fire/places/${encodeURIComponent(id)}`, method: 'get' })
  return { ...response, data: normalizePlaceRecord(response.data) }
}

export async function listDatabasePlaceContacts(id) {
  requireLogin()
  const response = await request({ url: `/fire/places/${encodeURIComponent(id)}/contacts`, method: 'get' })
  if (!Array.isArray(response.data)) throw Error('联系人返回格式异常，请重试')
  return response.data
}

export async function getPlaceEditor(id) {
  requireLogin()
  const response = await request({ url: `/fire/places/${encodeURIComponent(id)}/edit` })
  return { place: normalizePlaceRecord(response.data.place), contacts: response.data.contacts }
}
export function saveDatabasePlace(data) {
  requireLogin()
  // The editor owns submit locking; server revisions/name checks reject duplicates.
  // Allow explicit retry immediately after a failed request.
  return request({ url: `/fire/places${data.placeId ? '/' + encodeURIComponent(data.placeId) : ''}`, method: data.placeId ? 'put' : 'post', headers: { repeatSubmit: false }, data })
}
export function removeDatabasePlace(row) {
  requireLogin()
  return request({ url: `/fire/places/${encodeURIComponent(row.id)}`, method: 'delete', params: { revision: row.revision } })
}

export async function exportDatabasePlaces() {
  requireLogin()
  let blob
  try { blob = await request({ url: '/fire/places/export', method: 'post', responseType: 'blob', timeout: 120000, silentError: true, headers: { repeatSubmit: false } }) }
  catch (error) { throw Error(error.response?.status === 403 ? '没有导出权限，请联系管理员' : error.response?.status === 401 ? '登录已过期，请重新登录后导出' : '场所导出请求失败，请稍后重试') }
  // Binary requests bypass the normal JSON response interceptor. Never download an error as Excel.
  if (blob.type.includes('json') || blob.type.startsWith('text/')) {
    let message = '场所导出失败，请重试'
    try { const result = JSON.parse(await blob.text()); message = result.msg || message } catch {}
    throw Error(message)
  }
  const signature = new Uint8Array(await blob.slice(0, 4).arrayBuffer())
  if (signature.length !== 4 || signature[0] !== 0x50 || signature[1] !== 0x4b || signature[2] !== 3 || signature[3] !== 4) throw Error('导出文件格式异常，请重试')
  return blob
}
