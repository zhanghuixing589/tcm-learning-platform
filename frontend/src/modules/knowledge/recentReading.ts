import { ref, watch } from 'vue'
import { useSessionStore } from '../../shared/stores/session'
import { scienceApi, type RecentReading } from './scienceApi'

export const readingLink = (entry: RecentReading) => ({
  path: '/science/resources/' + entry.id,
  query: { revisionId: entry.revisionId, read: '1' },
})
export function readingLabel(entry: RecentReading) {
  return entry.title + ' · ' + (entry.unitTitle || '第 ' + entry.unitNo + ' 节')
}

export function useRecentReading(limit: number) {
  const session = useSessionStore()
  const records = ref<RecentReading[]>([])
  const failed = ref(false)
  const retry = ref(0)
  watch([() => session.user?.id, retry], async ([id], _, cleanup) => {
    records.value = []
    failed.value = false
    if (!id) return
    let active = true
    cleanup(() => { active = false })
    try {
      const result = await scienceApi.history(limit)
      if (active && Array.isArray(result)) records.value = result
    } catch {
      if (active) failed.value = true
    }
  }, { immediate: true })
  return { records, failed, reload: () => retry.value++ }
}
