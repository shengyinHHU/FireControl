import { createOverlayCache } from './renderCache.js'
import { isInAlarmScope } from './dachangScope.js'
import { incidentKind, incidentIcon, incidentSummary, incidentUrgent, incidentEnded, incidentClusterKind } from './incidentPresentation'
import { clusterPlaces, placeIcon, cameraIcon } from './mapPresentation'
import { hasMapCoordinates, placeLayer } from './placeLayers'
import dachangBoundary from '@/assets/geo/dachang-boundary.json'
// AMap JS API 2.0. Browser key is public; configure serviceHost to keep the security code on the server.
let sdkPromise
export function loadMapSdk() {
  if (window.AMap) return Promise.resolve(window.AMap)
  if (sdkPromise) return sdkPromise
  const key = import.meta.env.VITE_FIRE_AMAP_KEY
  if (!key) return Promise.reject(Error('请配置 VITE_FIRE_AMAP_KEY 后重试'))
  const serviceHost = import.meta.env.VITE_FIRE_AMAP_SERVICE_HOST
  if (serviceHost) window._AMapSecurityConfig = { serviceHost: new URL(serviceHost, window.location.origin).href }
  sdkPromise = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    const timer = setTimeout(() => { script.remove(); sdkPromise = null; reject(Error('地图服务加载超时，请检查网络与域名配置')) }, 15000)
    script.src = `https://webapi.amap.com/maps?v=2.0&key=${encodeURIComponent(key)}`
    script.onload = () => { clearTimeout(timer); if (window.AMap) resolve(window.AMap); else { sdkPromise = null; reject(Error('地图SDK未加载成功')) } }
    script.onerror = () => { clearTimeout(timer); script.remove(); sdkPromise = null; reject(Error('地图服务连接失败')) }
    document.head.appendChild(script)
  })
  return sdkPromise
}
export async function mountMap(container, { onSelect, onPoint, showBoundary = true }) {
  const AMap = await loadMapSdk()
  const map = new AMap.Map(container, { center: [118.753, 32.229], zoom: 14, mapStyle: 'amap://styles/darkblue', viewMode: '2D', features: ['bg', 'road', 'building', 'point'] })
  const boundaryOverlays = []
  const boundaryLabels = []
  const boundaryPieces = dachangBoundary.geometry.type === 'Polygon'
    ? [dachangBoundary.geometry.coordinates] : dachangBoundary.geometry.coordinates
  const padding = () => {
    const screen = container.closest('.command-screen')
    if (!screen || window.innerWidth <= 1100) return [110, 70, 35, 35]
    return [120, 65,
      (screen.querySelector('.left-column')?.getBoundingClientRect().width || 0) + 40,
      (screen.querySelector('.right-column')?.getBoundingClientRect().width || 0) + 40]
  }
  const fitBoundary = () => {
    if (showBoundary && boundaryOverlays.length) map.setFitView(boundaryOverlays, true, padding(), 15)
    else map.setZoomAndCenter(14, [118.753, 32.229])
  }
  if (showBoundary) {
    // Exact geometric union of supplied polygons. Preserve gaps, never use a convex hull.
    const outside = new AMap.Polygon({
      path: [[[70, 0], [140, 0], [140, 60], [70, 60]], ...boundaryPieces.map(p => p[0])],
      fillColor: '#020817', fillOpacity: 0.72, strokeWeight: 0, zIndex: 40, bubble: true
    })
    map.add(outside)
    for (const path of boundaryPieces) {
      const polygon = new AMap.Polygon({ path, fillColor: '#20a7ce', fillOpacity: 0.07,
        strokeColor: '#72e4ff', strokeOpacity: 0.45, strokeWeight: 1, zIndex: 45, bubble: true })
      boundaryOverlays.push(polygon)
    }
    map.add(boundaryOverlays)
    const info = new AMap.InfoWindow({ offset: new AMap.Pixel(0, -12) })
    for (const region of dachangBoundary.regions) {
      const ring = region.geometry.coordinates[0]
      const polygon = new AMap.Polygon({ path: ring, fillOpacity: 0, strokeColor: '#a8d1ed',
        strokeOpacity: 0.18, strokeWeight: 1, zIndex: 46 })
      polygon.on('click', e => {
        const content = document.createElement('div')
        content.textContent = `大厂街道 · ${region.properties.name === '白色部分' ? '产业区域（资料白色部分）' : region.properties.name}`
        content.style.cssText = 'color:#153049;padding:6px 10px;font-size:14px'
        info.setContent(content); info.open(map, e.lnglat)
      })
      map.add(polygon)
      const position = region.properties.labelPoint
      if (position) boundaryLabels.push(new AMap.Text({ position,
        text: `◆ ${region.properties.name === '白色部分' ? '产业区域' : region.properties.name}`,
        zIndex: 60, style: { color: '#e0f6ff', background:'#081c30e8', border:'1px solid #46768b',
          borderRadius:'4px', fontWeight:'600', whiteSpace:'nowrap',
          fontSize:'12px', textShadow:'0 1px 2px #000', padding:'3px 6px',
          boxShadow:'0 2px 6px #0008' } }))
    }
    const updateLabels = () => {
      // Region names remain visible in the street overview.
      map.add(boundaryLabels)
    }
    map.on('zoomend', updateLabels)
    map.on('complete', () => { fitBoundary(); updateLabels() })
    fitBoundary()
    updateLabels()
  }
  const traffic = new AMap.TileLayer.Traffic({ autoRefresh: true, interval: 180 })
  let draft, features, selectedPlace, selectedAlarm, frame, destroyed = false, lastFeatures, lastTraffic, lastPoi
  const overlays = createOverlayCache(items => map.add(items), items => map.remove(items))
  const clusterInfo = new AMap.InfoWindow({ offset: new AMap.Pixel(0, -20) })
  const redraw = () => {
    if (destroyed || frame !== undefined) return
    frame = requestAnimationFrame(() => { frame = undefined; if (!destroyed && features) renderFeatures(features) })
  }
  map.on('zoomend', redraw)
  map.on('click', e => { selectedAlarm = null; clusterInfo.close(); redraw(); onPoint([e.lnglat.getLng(), e.lnglat.getLat()]) })
  function renderFeatures({ places, grids, cameras, devices, alarms, layers, showAlarmNames = false }) {
      overlays.begin()
      const marker = (row, type, color) => {
        if (!hasMapCoordinates(row.lng, row.lat)) return
        overlays.use(`${type}:${row.id}`, [row, selectedPlace === row.id, selectedAlarm === row.id, showAlarmNames, type === 'camera' && map.getZoom() >= 17], () => {
        const element = document.createElement('button')
        element.type = 'button'; element.textContent = `${type === 'alarm' ? (row.sourceCode === '119' ? '119' : '🔥') : '●'} ${row.name}`
        element.style.cssText = `background:#082539;color:${color};border:1px solid ${color};padding:5px 7px;border-radius:3px;white-space:nowrap;cursor:pointer;font-size:11px`
        if (type === 'place') {
          const layer = placeLayer(row.placeType)
          const icon = document.createElement('span')
          icon.innerHTML = placeIcon(row.placeType)
          icon.setAttribute('aria-hidden', 'true')
          const label = document.createElement('span')
          label.className = 'fire-map-place-name'
          label.textContent = row.name
          element.replaceChildren(icon, label)
          element.className = 'fire-map-place-marker'
          element.setAttribute('data-place-type', row.placeType || 'unknown')
          element.title = `${layer?.label || '场所'}：${row.name}`
          element.setAttribute('aria-label', element.title)
          element.removeAttribute('style')
          if (selectedPlace === row.id) element.classList.add('is-selected')
        }
        if (type === 'camera') {
          const name = row.name || row.deviceName || '未命名摄像头'
          const icon = document.createElement('span')
          icon.innerHTML = cameraIcon()
          icon.setAttribute('aria-hidden', 'true')
          const label = document.createElement('span')
          label.className = 'fire-map-camera-name'
          label.textContent = name
          element.replaceChildren(icon, label)
          element.removeAttribute('style')
          element.className = `fire-map-camera-marker${map.getZoom() >= 17 ? ' show-name' : ''}`
          element.title = `摄像头：${name}`
          element.setAttribute('aria-label', `${element.title}，点击查看监控点位`)
        }
        if (type === 'alarm') {
          const kind = incidentKind(row)
          element.removeAttribute('style')
          element.className = `fire-incident-marker kind-${kind}${incidentUrgent(row) ? ' is-urgent' : ''}${incidentEnded(row) ? ' is-ended' : ''}${selectedAlarm === row.id ? ' is-selected' : ''}${showAlarmNames ? ' show-name' : ''}`
          const icon = document.createElement('span'); icon.innerHTML = incidentIcon(kind)
          const label = document.createElement('span'); label.className = 'fire-incident-name'; label.textContent = incidentSummary(row)
          element.replaceChildren(icon, label)
          element.setAttribute('aria-label', `${incidentSummary(row)}，点击查看完整详情`)
        }
        element.onclick = e => { e.stopPropagation(); if (type === 'place') { selectedPlace = row.id; redraw() }; if (type === 'alarm') { selectedAlarm = row.id; redraw() }; onSelect(type, row.id) }
        return new AMap.Marker({ position: [Number(row.lng), Number(row.lat)], content: element, anchor: type === 'place' || type === 'camera' ? 'center' : 'bottom-center', zIndex: type === 'alarm' ? 220 : 120 })
        })
      }
      clusterPlaces(places, map.getZoom()).forEach(group => {
        if (group.rows.length === 1) { marker(group.rows[0], 'place', '#64cfe8'); return }
        overlays.use('place-cluster:' + JSON.stringify(group.rows.map(row => row.id).sort()), [group.position, group.rows], () => {
        const button = document.createElement('button')
        button.type = 'button'
        button.className = 'fire-map-cluster'
        button.textContent = group.rows.length
        button.setAttribute('aria-label', `${group.rows.length}个场所，点击展开`)
        button.onclick = e => {
          e.stopPropagation()
          if (map.getZoom() < 18) { map.setZoomAndCenter(Math.min(18, map.getZoom() + 2), group.position); return }
          const list = document.createElement('div')
          list.className = 'fire-map-cluster-list'
          for (const row of group.rows) {
            const item = document.createElement('button')
            item.type = 'button'; item.textContent = `${placeLayer(row.placeType)?.label || '场所'} · ${row.name}`
            item.onclick = () => { selectedPlace = row.id; clusterInfo.close(); onSelect('place', row.id) }
            list.appendChild(item)
          }
          clusterInfo.setContent(list); clusterInfo.open(map, group.position)
        }
        return new AMap.Marker({position: group.position, content: button, anchor: 'center', zIndex: 130})
        })
      })
      if (layers.includes('摄像头')) cameras.forEach(p => marker(p, 'camera', '#73dcc3'))
      if (layers.includes('告警设备')) devices.forEach(p => marker(p, 'device', '#e7bd70'))
      clusterPlaces(alarms.filter(isInAlarmScope), map.getZoom()).forEach(group => {
        if (group.rows.length === 1) { marker(group.rows[0], 'alarm', '#fc788b'); return }
        overlays.use('alarm-cluster:' + JSON.stringify(group.rows.map(row => row.id).sort()), [group.position, group.rows], () => {
        const button = document.createElement('button')
        const kind = incidentClusterKind(group.rows)
        button.type = 'button'; button.className = `fire-incident-cluster kind-${kind}${group.rows.every(incidentEnded) ? ' is-ended' : ''}`
        const icon = document.createElement('span'); icon.innerHTML = incidentIcon(kind)
        const count = document.createElement('span'); count.textContent = group.rows.length; count.className = 'fire-incident-count'
        button.replaceChildren(icon, count)
        button.setAttribute('aria-label', `${group.rows.length}起警情，点击展开`)
        if (group.rows.some(incidentUrgent)) button.className += ' has-fire'
        button.onclick = e => {
          e.stopPropagation()
          if (map.getZoom() < 18) { map.setZoomAndCenter(Math.min(18, map.getZoom() + 2), group.position); return }
          const list = document.createElement('div'); list.className = 'fire-map-cluster-list fire-incident-list'
          for (const row of group.rows) {
            const item = document.createElement('button'); item.type = 'button'
            item.textContent = `${incidentSummary(row)} · ${row.status || '状态未提供'}`
            item.onclick = () => { selectedAlarm = row.id; clusterInfo.close(); redraw(); onSelect('alarm', row.id) }
            list.appendChild(item)
          }
          clusterInfo.setContent(list); clusterInfo.open(map, group.position)
        }
        return new AMap.Marker({ position:group.position, content:button, anchor:'center', zIndex:220 })
        })
      })
      if (layers.includes('网格')) grids.forEach((g, i) => {
        if (!g.polygon?.length) return
        overlays.use(`grid:${g.id}`, [g, i % 3], () => {
        const polygon = new AMap.Polygon({ path: g.polygon, strokeColor: ['#ceb45f', '#3cba9d', '#49a4cc'][i % 3], fillColor: ['#ceb45f', '#3cba9d', '#49a4cc'][i % 3], fillOpacity: .18, strokeWeight: 2 })
        polygon.on('click', () => onSelect('grid', g.id)); return polygon
        })
      })
      overlays.end()
      const trafficEnabled = layers.includes('实时路况'), poiEnabled = layers.includes('地图POI')
      if (lastTraffic !== trafficEnabled) { if (trafficEnabled) map.add(traffic); else map.remove(traffic); lastTraffic = trafficEnabled }
      if (lastPoi !== poiEnabled) { map.setFeatures(poiEnabled ? ['bg', 'road', 'building', 'point'] : ['bg', 'road', 'building']); lastPoi = poiEnabled }
    }
  return {
    setFeatures(value) {
      if (destroyed) return
      const signature = JSON.stringify(value)
      if (signature === lastFeatures) return
      lastFeatures = signature; features = value; clusterInfo.close(); redraw()
    },
    setDraft(path) { if (draft) map.remove(draft); draft = new AMap.Polyline({ path, strokeColor: '#66e6ef', strokeWeight: 3 }); map.add(draft) },
    focus(position) { map.setZoomAndCenter(16, position) },
    zoom(delta) { map.setZoom(map.getZoom() + delta) },
    reset() { fitBoundary() },
    convert(coordinates, from = 'gps') { return new Promise((resolve, reject) => AMap.convertFrom(coordinates, from, (status, result) => status === 'complete' ? resolve(result.locations.map(p => [p.getLng(), p.getLat()])) : reject(Error('坐标转换失败')))) },
    destroy() { destroyed = true; if (frame !== undefined) cancelAnimationFrame(frame); overlays.clear(); features = null; lastFeatures = null; clusterInfo.close(); map.destroy() }
  }
}

