<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { api, errorMessage } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";
import { useSessionStore } from "../../shared/stores/session";
import type { PublicUser } from "./personalCenter";
import AccountIcon from "./AccountIcon.vue";

const props = defineProps<{ user: PublicUser }>();
const emit = defineEmits<{ changed: [] }>();
const session = useSessionStore();
const following = ref(false), followsYou = ref(false), busy = ref(false), error = ref("");
let version = 0;
watch(() => [props.user.id, props.user.following, props.user.followsYou, session.user?.id], () => {
  version++;
  following.value = !!props.user.following;
  followsYou.value = !!props.user.followsYou;
  busy.value = false;
  error.value = "";
}, { immediate: true });
const label = computed(() => following.value ? followsYou.value ? "互相关注" : "已关注" : followsYou.value ? "回关" : "关注");
async function toggle() {
  if (busy.value || !session.user || session.user.id === props.user.id) return;
  const ticket = ++version, userId = props.user.id, viewer = session.user.id;
  const current = () => ticket === version && userId === props.user.id && viewer === session.user?.id;
  busy.value = true;
  error.value = "";
  try {
    const response = await (following.value
      ? api.http.delete<Envelope<{ following: boolean; followsYou: boolean }>>(`/users/${userId}/follow`)
      : api.http.put<Envelope<{ following: boolean; followsYou: boolean }>>(`/users/${userId}/follow`));
    if (!current()) return;
    following.value = response.data.data.following;
    followsYou.value = response.data.data.followsYou;
    emit("changed");
  } catch (e) {
    if (current()) error.value = errorMessage(e);
  } finally {
    if (current()) busy.value = false;
  }
}
onBeforeUnmount(() => version++);
</script>
<template>
  <span v-if="user.id === session.user?.id" class="relationship-self">我</span>
  <div v-else class="follow-control">
    <button type="button" class="follow-button" :class="{ 'is-following': following }" :disabled="busy || !session.user"
      :aria-label="`${following ? '取消关注' : label} ${user.nickname}`"
      :title="following ? '点击取消关注' : undefined" :aria-busy="busy" @click="toggle">
      <AccountIcon :name="following ? 'check' : 'plus'" :size="16" />{{ label }}
    </button>
    <p v-if="error" class="follow-error" role="alert">{{ error }}</p>
  </div>
</template>
