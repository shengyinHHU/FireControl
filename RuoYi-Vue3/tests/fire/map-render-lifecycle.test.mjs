import test from 'node:test'
import assert from 'node:assert/strict'
import { build } from 'esbuild'
import vm from 'node:vm'
import path from 'node:path'

test('actual map adapter reuses markers, updates clicks and cancels scheduled drawing on destroy', async () => {
  const bundle = await build({ entryPoints: ['src/api/fire/mapAdapter.js'], bundle: true, write: false, format: 'cjs', platform: 'browser', alias: { '@': path.resolve('src') }, define: { 'import.meta.env': '{}' } })
  let created = 0, destroyed = false, currentMap, frameId = 0
  const frames = new Map(), visible = new Set(), selected = []
  const element = () => ({ style: {}, classList: { add() {} }, setAttribute() {}, removeAttribute() {}, replaceChildren() {}, appendChild() {} })
  class Overlay { constructor(options) { this.options = options } on() {} }
  class Marker extends Overlay { constructor(options) { super(options); created++ } }
  class MapSdk {
    constructor() { currentMap = this; this.zoom = 18; this.listeners = {} }
    add(items) { for (const item of Array.isArray(items) ? items : [items]) visible.add(item) }
    remove(items) { for (const item of Array.isArray(items) ? items : [items]) visible.delete(item) }
    on(event, callback) { this.listeners[event] = callback }
    getZoom() { return this.zoom } setFeatures() {} setFitView() {}
    setZoom(z) { this.zoom = z; this.listeners.zoomend?.() }
    setZoomAndCenter(z) { this.setZoom(z) }
    destroy() { destroyed = true; visible.clear() }
  }
  const context = { module: { exports: {} }, window: { AMap: { Map: MapSdk, Marker, Polygon: Overlay, Polyline: Overlay, Text: Overlay, Pixel: class {}, InfoWindow: class { close() {} open() {} setContent() {} }, TileLayer: { Traffic: Overlay } } }, document: { createElement: element }, requestAnimationFrame: callback => { frames.set(++frameId, callback); return frameId }, cancelAnimationFrame: id => frames.delete(id), console }
  vm.runInNewContext(bundle.outputFiles[0].text, context)
  const adapter = await context.module.exports.mountMap({ closest: () => null }, { showBoundary: false, onSelect: (...args) => selected.push(args), onPoint() {} })
  const flush = () => { for (const [id, callback] of [...frames]) { frames.delete(id); callback() } }
  const data = { places: [{ id: 'place1', name: '原名称', placeType: 'commercial', lng: 118.75, lat: 32.23 }], cameras: [], devices: [], alarms: [], grids: [], layers: [] }
  adapter.setFeatures(data); flush(); assert.equal(created, 1)
  const marker = [...visible].find(item => item instanceof Marker)
  for (let i = 0; i < 1000; i++) { adapter.setFeatures(structuredClone(data)); flush() }
  assert.equal(created, 1); assert.ok(visible.has(marker))
  marker.options.content.onclick({ stopPropagation() {} }); flush()
  assert.equal(selected[0][0], 'place'); assert.equal(selected[0][1], 'place1')
  const next = structuredClone(data); next.places[0].lng = 118.76
  adapter.setFeatures(next); flush()
  assert.equal([...visible].find(item => item instanceof Marker).options.position[0], 118.76)
  adapter.setFeatures({ ...data, places: [] }); flush()
  assert.equal([...visible].filter(item => item instanceof Marker).length, 0)
  adapter.setFeatures(data); assert.equal(frames.size, 1)
  adapter.destroy(); flush(); assert.equal(frames.size, 0); assert.equal(visible.size, 0); assert.equal(destroyed, true)
})
