import { onBeforeUnmount, ref, watch, type Ref, type WatchSource } from 'vue';
import { useSessionStore } from '../../shared/stores/session';
import { communityError } from './editor';

/** Clears private data before every request and discards cross-route/session/permission responses. */
export function useGovernancePage<T>(sources: WatchSource[], fetch: () => Promise<T>, casePermission = false) {
 const session = useSessionStore();
 const value = ref<T | null>(null) as Ref<T | null>, loading = ref(false), error = ref(''); let epoch = 0;
 async function reload() {
  const ticket = ++epoch; value.value = null; error.value = ''; loading.value = false;
  if (!session.user || (casePermission && !session.user.permissions.some(p=>['community:case:manage','community:appeal:review'].includes(p)))) { error.value = '当前账号没有访问此页面的权限。'; return; }
  loading.value = true;
  try { const result = await fetch(); if (ticket === epoch) value.value = result; }
  catch (cause) { if (ticket === epoch) error.value = communityError(cause); }
  finally { if (ticket === epoch) loading.value = false; }
 }
 watch([...sources, () => session.user?.id, () => session.user?.permissions.join('|')], reload, { immediate: true });
 onBeforeUnmount(() => { epoch++; });
 return { value, loading, error, reload };
}
