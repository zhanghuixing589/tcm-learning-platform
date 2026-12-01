<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { errorMessage } from "../shared/api/client";
import { useSessionStore } from "../shared/stores/session";
import UserAvatar from "../modules/account/UserAvatar.vue";
import AccountIcon from "../modules/account/AccountIcon.vue";
import { useAvatarState } from "../modules/account/avatarState";

const session = useSessionStore(), route = useRoute(), router = useRouter();
const emit = defineEmits<{ opened: [] }>();
const root = ref<HTMLElement>(), toggle = ref<HTMLButtonElement>();
const open = ref(false), busy = ref(false), error = ref("");
const avatar = useAvatarState();
let alive = true;
function close() { open.value = false; }
function dismiss() { close(); toggle.value?.focus(); }
function outside(event: Event) {
  if (event.target instanceof Node && !root.value?.contains(event.target)) close();
}
function focusOut(event: FocusEvent) {
  // Disabling a pending action can blur it without moving focus to another element.
  if (event.relatedTarget instanceof Node && !root.value?.contains(event.relatedTarget)) close();
}
async function loadAvatar() {
  await avatar.load();
}
function toggleMenu() {
  open.value = !open.value;
  if (open.value) { error.value = ""; emit("opened"); void loadAvatar(); }
}
async function logout() {
  if (busy.value || !session.user) return;
  const viewer = session.user.id;
  busy.value = true;
  error.value = "";
  try {
    await session.logout();
    if (session.user && session.user.id !== viewer) return;
    // Clearing the session removes this menu; the requested logout still needs its redirect.
    if (alive) close();
    await router.push("/login");
  } catch (e) {
    if (alive && session.user?.id === viewer) error.value = errorMessage(e);
  } finally {
    if (alive) busy.value = false;
  }
}
watch(() => [session.user?.id, route.path], () => { close(); error.value = ""; void loadAvatar(); }, { immediate: true });
watch(() => route.fullPath, close);
onMounted(() => document.addEventListener("pointerdown", outside));
onBeforeUnmount(() => { alive = false; document.removeEventListener("pointerdown", outside); });
</script>
<template>
  <div v-if="session.user" ref="root" class="account-menu" @keydown.esc.stop.prevent="dismiss" @focusout="focusOut">
    <button ref="toggle" type="button" class="account-menu-toggle" aria-label="账户菜单" aria-controls="account-menu-panel" :aria-expanded="open" @click="toggleMenu">
      <UserAvatar :key="`${session.user.id}:${avatar.revision}`" :nickname="session.user.nickname" :url="avatar.url" />
      <span class="account-menu-label">我的</span>
    </button>
    <div v-if="open" id="account-menu-panel" class="account-menu-panel" aria-label="账户操作">
      <div class="account-menu-user"><UserAvatar :key="`${session.user.id}:${avatar.revision}`" :nickname="session.user.nickname" :url="avatar.url" /><strong>{{ session.user.nickname }}</strong></div>
      <RouterLink :to="`/users/${session.user.id}`" aria-label="我的主页" @click="close"><AccountIcon name="users" :size="18" /><span>我的主页</span></RouterLink>
      <RouterLink to="/account" aria-label="个人中心" @click="close"><AccountIcon name="settings" :size="18" /><span>个人中心</span></RouterLink>
      <RouterLink to="/personal-library" @click="close"><AccountIcon name="book" :size="18" />个人知识库</RouterLink>
      <RouterLink to="/learning" @click="close"><AccountIcon name="calendar" :size="18" />学习与测验</RouterLink>
      <button type="button" data-account-logout :disabled="busy" @click="logout"><AccountIcon name="logout" :size="18" />{{ busy ? '正在退出…' : '退出登录' }}</button>
      <p v-if="error" role="alert">{{ error }}</p>
    </div>
  </div>
</template>
