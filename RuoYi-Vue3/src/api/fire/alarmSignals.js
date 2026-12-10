import { isDisplayAlarm } from './rules.js'

// The first successful snapshot is a baseline, not a batch of new incidents.
// Keep seen IDs for this dashboard session so polling/reconnection cannot replay them.
export function createAlarmSignals() {
  const seen = new Set()
  let initialized = false
  let pending = new Set()
  let revision = null, paused = false, silentBaseline = false
  return {
    setControl(control) {
      const changed = revision !== control.revision || paused !== control.paused
      if (changed) {
        silentBaseline = revision !== null || control.paused || paused
        seen.clear(); pending.clear(); initialized = false
        revision = control.revision; paused = control.paused
      }
      return changed
    },
    suspend() { paused = true; silentBaseline = true; pending.clear(); seen.clear(); initialized = false },
    update(rows, simulationId = '') {
      if (paused) return { fresh: [], pendingCount: 0 }
      const eligible = rows.filter(isDisplayAlarm)
      const current = new Set(eligible.map(row => row.id))
      const fresh = eligible.filter(row => !seen.has(row.id) && (initialized || (!silentBaseline && row.isSimulation && row.id === simulationId)))
      pending = new Set([...pending].filter(id => current.has(id)))
      for (const row of eligible) seen.add(row.id)
      for (const row of fresh) pending.add(row.id)
      initialized = true
      silentBaseline = false
      return { fresh, pendingCount: pending.size }
    },
    stop() { pending.clear() },
  }
}
