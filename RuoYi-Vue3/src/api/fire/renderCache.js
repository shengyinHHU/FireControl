// Cache only the current scene; removed objects and their handlers are released.
export function createOverlayCache(add, remove) {
  const entries = new Map()
  let seen = new Set(), added = [], removed = []
  return {
    begin() { seen = new Set(); added = []; removed = [] },
    use(key, value, create) {
      seen.add(key)
      const signature = JSON.stringify(value), previous = entries.get(key)
      if (previous?.signature === signature) return previous.overlay
      const overlay = create()
      if (previous) removed.push(previous.overlay)
      entries.set(key, { signature, overlay }); added.push(overlay)
      return overlay
    },
    end() {
      for (const [key, entry] of entries) if (!seen.has(key)) { removed.push(entry.overlay); entries.delete(key) }
      if (removed.length) remove(removed)
      if (added.length) add(added)
      added = []; removed = []
    },
    clear() { if (entries.size) remove([...entries.values()].map(entry => entry.overlay)); entries.clear(); seen.clear(); added = []; removed = [] },
    get size() { return entries.size },
  }
}
export function updateSnapshot(target, next) {
  if (JSON.stringify(target.value) === JSON.stringify(next)) return false
  target.value = next
  return true
}
