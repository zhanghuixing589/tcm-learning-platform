<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { governanceApi,reportStatus } from '../governanceApi';
import { useGovernancePage } from '../useGovernancePage';
import CommunityPageBar from '../CommunityPageBar.vue';
import '../governance.css';
const route = useRoute(), router = useRouter(), page = computed(() => Number(route.query.page || 1));
const { value, loading, error, reload } = useGovernancePage([page], () => governanceApi.cases(page.value), true);
</script>
<template>
 <main class="governance-page"><h1>治理待办</h1><p>核查固定版本材料，处理普通案件、申诉与补证。医学或高敏感案件等待专业或独立复核。</p>
  <p v-if="loading" role="status">正在加载案件…</p><div v-else-if="error"><p role="alert" class="error-message">{{ error }}</p><button type="button" @click="reload">重新加载</button></div>
  <template v-else-if="value"><p v-if="!value.items.length">暂无待核查案件。</p>
   <article v-for="item in value.items" :key="item.id" class="governance-card"><h2><RouterLink :to="'/community/governance/cases/' + item.id">案件 #{{ item.id }}</RouterLink></h2><p>{{ item.targetKind === 'COMMENT' ? '评论' : '内容' }} #{{ item.targetId }} · 固定版本 #{{ item.observedRevisionId }}</p><p>{{ item.reportCount }} 条举报 · {{ reportStatus[item.status]||item.status }}</p></article>
   <CommunityPageBar :result="value" label="案件分页" @change="router.push({query:{page:$event}})" />
  </template>
 </main>
</template>
