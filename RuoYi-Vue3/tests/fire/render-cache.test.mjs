import test from 'node:test'
import assert from 'node:assert/strict'
import { createOverlayCache, updateSnapshot } from '../../src/api/fire/renderCache.js'

test('1000 identical refreshes retain overlays and only changed/deleted records touch the map', () => {
  let creates = 0, adds = 0, removes = 0
  const cache = createOverlayCache(rows => adds += rows.length, rows => removes += rows.length)
  const scene = rows => { cache.begin(); for (const row of rows) cache.use(row.id, row, () => ({ serial: ++creates })); cache.end() }
  const rows = Array.from({ length: 100 }, (_, id) => ({ id, name: `场所${id}` }))
  scene(rows)
  for (let n = 0; n < 1000; n++) scene(structuredClone(rows))
  assert.equal(creates, 100); assert.equal(adds, 100); assert.equal(removes, 0)
  rows[10].name = '更新后的场所'; scene(rows)
  assert.equal(creates, 101); assert.equal(removes, 1)
  scene(rows.slice(1)); assert.equal(cache.size, 99); assert.equal(removes, 2)
  scene([...rows.slice(1), { id: 100, name: '新增场所' }]); assert.equal(cache.size, 100)
  cache.clear(); assert.equal(cache.size, 0); assert.equal(adds, removes)
})
test('unchanged snapshots retain reactive identity; status and coordinate changes propagate', () => {
  const target = { value: [{ id: '1', status: '待核验', lng: 118.75 }] }, before = target.value
  assert.equal(updateSnapshot(target, structuredClone(before)), false); assert.equal(target.value, before)
  assert.equal(updateSnapshot(target, [{ ...before[0], status: '已闭环' }]), true)
  assert.equal(updateSnapshot(target, [{ ...before[0], lng: 118.76 }]), true)
})
