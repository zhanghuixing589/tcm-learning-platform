import { ref, watch } from "vue";
import { defineStore } from "pinia";
import { api } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";
import { useSessionStore } from "../../shared/stores/session";
import { latestRequest } from "./personalCenter";

/** Shared presentation state only; identity and upload authorization remain server-owned. */
export const useAvatarState = defineStore("own-avatar", () => {
  const session = useSessionStore(), url = ref<string | null>(null), revision = ref(0);
  const requests = latestRequest();
  let pending: Promise<void> | null = null;
  watch(() => session.user?.id, () => { requests.invalidate(); pending = null; url.value = null; revision.value++; }, { immediate: true });
  function load(): Promise<void> {
    const actor = session.user?.id;
    if (!actor) return Promise.resolve();
    if (pending) return pending;
    const ticket = requests.begin();
    pending = api.http.get<Envelope<{ profile: { avatarUrl: string | null } }>>("/me/profile-summary")
      .then(response => {
        if (requests.isCurrent(ticket) && session.user?.id === actor) { url.value = response.data.data.profile.avatarUrl ?? null; revision.value++; }
      })
      .catch(() => { /* Keep this owner's current avatar, or its initial fallback. */ })
      .finally(() => { if (requests.isCurrent(ticket)) pending = null; });
    return pending;
  }
  function updated(actor: string, avatarUrl: string) {
    if (session.user?.id !== actor) return;
    requests.invalidate(); pending = null; url.value = avatarUrl; revision.value++;
  }
  return { url, revision, load, updated };
});
