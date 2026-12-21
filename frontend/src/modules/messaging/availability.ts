import { inject, onMounted, provide, ref, type InjectionKey, type Ref } from 'vue'
import { api } from '../../shared/api/client'
import type { Envelope } from '../../shared/api/types'

const available: InjectionKey<Ref<boolean | null>> = Symbol('directMessages')
export function provideMessaging() {
  const enabled = ref<boolean | null>(null)
  provide(available, enabled)
  onMounted(async () => {
    try {
      const response = await api.http.get<Envelope<{ directMessages?: boolean }>>('/capabilities')
      enabled.value = response.data.data.directMessages === true
    } catch {
      enabled.value = false
    }
  })
  return enabled
}
export function useMessaging() {
  return inject(available, ref(false))
}
