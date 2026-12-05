<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { api, errorMessage } from '../../shared/api/client';
import type { Envelope, Page, RoleApplication, User } from '../../shared/api/types';
import { useSessionStore } from '../../shared/stores/session';
import { latestRequest } from './personalCenter';
import { qualificationState } from './qualificationState';
import AccountIcon from './AccountIcon.vue';
import { roleLabels } from '../../shared/roles';

const session = useSessionStore();
const latest = ref<RoleApplication | null>(null), loading = ref(false), error = ref('');
const requests = latestRequest();
const qualification = computed(() => qualificationState(session.user, latest.value));
const canContribute = computed(() => session.user?.permissions.some(p => ['source:submit', 'knowledge:submit', 'science:submit', 'community:article:submit'].includes(p)));
const assignedRoles = computed(() => (session.user?.roles || []).map(role => roleLabels[role] || role).join('、'));
async function load() {
  const ticket = requests.begin(), actor = session.user?.id;
  latest.value = null; error.value = ''; loading.value = !!actor;
  if (!actor) return;
  try {
    const [profile, applications] = await Promise.all([
      api.http.get<Envelope<User>>('/me'),
      api.http.get<Envelope<Page<RoleApplication>>>('/me/role-applications', { params: { page: 1, pageSize: 1 } }),
    ]);
    if (!requests.isCurrent(ticket) || session.user?.id !== actor || profile.data.data.id !== actor) return;
    session.user = profile.data.data;
    latest.value = applications.data.data.items[0] || null;
  } catch (e) {
    if (requests.isCurrent(ticket) && session.user?.id === actor) error.value = errorMessage(e);
  } finally {
    if (requests.isCurrent(ticket)) loading.value = false;
  }
}
watch(() => session.user?.id, load, { immediate: true });
onBeforeUnmount(() => requests.invalidate());
</script>
<template>
  <section id="identity-permissions" class="rail-section qualification-card" aria-labelledby="identity-permissions-title" :aria-busy="loading">
    <div class="rail-heading"><AccountIcon name="users" :size="19" /><h2 id="identity-permissions-title">身份与权限</h2><button class="qualification-refresh text-button" :disabled="loading" @click="load">刷新</button></div>
    <h3>贡献资格</h3>
    <p v-if="loading" role="status">正在同步资格状态…</p>
    <div v-else-if="error" class="rail-error" role="alert"><p>资格状态暂未加载：{{ error }}</p><button class="text-button" @click="load">重新加载</button></div>
    <template v-else>
      <p>当前角色：{{ assignedRoles }}</p>
      <p class="muted">角色按职责分别授予；具体操作以当前已开放权限为准，专业审核还需后续范围核验。</p>
      <span class="qualification-status" :data-state="qualification.state">{{ qualification.label }}</span>
      <p>{{ qualification.description }}</p>
      <p v-if="latest?.reviewNote && qualification.state === 'rejected'" class="qualification-review-note">处理意见：{{ latest.reviewNote }}</p>
      <RouterLink class="rail-link" to="/applications">{{ qualification.action }}<AccountIcon name="arrow" :size="16" /></RouterLink>
      <RouterLink v-if="qualification.state === 'granted' && canContribute" class="rail-link" to="/contribute">前往工作空间<AccountIcon name="arrow" :size="16" /></RouterLink>
    </template>
  </section>
</template>
