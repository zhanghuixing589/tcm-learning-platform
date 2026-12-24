import { onBeforeUnmount, ref, watch } from "vue";
import { api } from "../../shared/api/client";

// Reuse one authenticated image across all messages from the same participant.
export function useAvatarSource(getUrl: () => string | null | undefined) {
  const failed = ref(false);
  const source = ref("");
  let version = 0;
  function release() {
    if (source.value.startsWith("blob:")) URL.revokeObjectURL(source.value);
    source.value = "";
  }
  watch(
    getUrl,
    async (url) => {
      const ticket = ++version;
      failed.value = false;
      release();
      if (!url) return;
      if (!url.startsWith("/api/v1/users/")) {
        failed.value = true;
        return;
      }
      try {
        const response = await api.http.get<Blob>(url.slice("/api/v1".length), {
          responseType: "blob",
        });
        if (ticket === version) source.value = URL.createObjectURL(response.data);
      } catch {
        if (ticket === version) failed.value = true;
      }
    },
    { immediate: true },
  );
  onBeforeUnmount(() => {
    version++;
    release();
  });
  return { source, failed };
}
