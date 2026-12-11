<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from "vue";
import { communityApi } from "../community/api";
import type { Section } from "../community/types";
import { errorMessage } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import { latestRequest } from "./personalCenter";
import AccountIcon from "./AccountIcon.vue";
import AccountTopicCircles from './AccountTopicCircles.vue';
const session = useSessionStore(), groups = ref<Section[]>([]), loading = ref(false), error = ref("");
const requests = latestRequest();
async function load() {
  const ticket = requests.begin(), actor = session.user?.id;
  groups.value = []; error.value = ""; loading.value = !!actor;
  if (!actor) return;
  try { const result = await communityApi.sections(undefined, true); if (requests.isCurrent(ticket) && session.user?.id === actor) groups.value = result; }
  catch (e) { if (requests.isCurrent(ticket)) error.value = errorMessage(e); }
  finally { if (requests.isCurrent(ticket)) loading.value = false; }
}
watch(() => session.user?.id, load, { immediate: true });
onBeforeUnmount(() => requests.invalidate());
</script>
<template>
  <section class="account-business-panel" :aria-busy="loading" aria-label="我的圈子"><h1>我的圈子</h1><p class="account-panel-description">查看你已加入的社区分区，继续参与交流。</p>
    <AccountTopicCircles /><h2>已加入的目的分区</h2>
    <p v-if="loading" role="status">正在加载已加入的分区…</p>
    <div v-else-if="error" role="alert"><p>{{ error }}</p><button class="text-button" @click="load">重新加载</button></div>
    <div v-else-if="!groups.length" class="library-empty"><AccountIcon name="users" :size="32" /><h2>还没有加入圈子</h2><p>在社区选择感兴趣的分区，加入后会展示在这里。</p><RouterLink class="empty-action" to="/community">去社区看看<AccountIcon name="arrow" :size="16" /></RouterLink></div>
    <ul v-else class="account-circle-list"><li v-for="group in groups" :key="group.id"><RouterLink :to="`/community/sections/${group.id}`"><AccountIcon name="users" :size="24" /><span><strong>{{ group.name }}</strong><p>{{ group.description || '进入分区，查看内容与成员信息。' }}</p></span><AccountIcon name="arrow" :size="18" /></RouterLink></li></ul>
  </section>
</template>
