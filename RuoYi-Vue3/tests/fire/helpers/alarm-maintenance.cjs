// Existing dashboard fixtures retain their alarm-list cases; adapt them to the revision-bound API.
exports.withAlarmMaintenance = context => {
  const register = context.route.bind(context)
  const control = { revision: 'fixture-normal', paused: false, changedAt: '2026-12-10T00:00:00Z', operator: 'fixture' }
  context.route = (pattern, handler, ...options) => register(pattern, async (route, request) => {
    const url = new URL(route.request().url())
    if (url.pathname.endsWith('/fire/alarms/maintenance')) return route.fulfill({ json: { code: 200, data: control } })
    if (!url.pathname.endsWith('/fire/alarms/dashboard')) return handler(route, request)
    const originalRequest = route.request()
    const proxyRequest = new Proxy(originalRequest, { get(target, key) { if (key === 'url') return () => originalRequest.url().replace('/fire/alarms/dashboard', '/fire/alarms/list'); const value = Reflect.get(target, key); return typeof value === 'function' ? value.bind(target) : value } })
    const proxyRoute = new Proxy(route, { get(target, key) {
      if (key === 'request') return () => proxyRequest
      if (key === 'fulfill') return async result => {
        const body = result.json || JSON.parse(result.body)
        const json = body.code === 200 ? { code: 200, data: { control, available: true, rows: body.rows || [] } } : body
        return route.fulfill({ ...result, body: undefined, json })
      }
      const value = Reflect.get(target, key); return typeof value === 'function' ? value.bind(target) : value
    } })
    return handler(proxyRoute, proxyRequest)
  }, ...options)
}
