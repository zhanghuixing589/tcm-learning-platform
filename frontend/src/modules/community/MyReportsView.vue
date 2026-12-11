<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { governanceApi, reportStatus, reportReasons } from './governanceApi';
import { useGovernancePage } from './useGovernancePage';
import CommunityPageBar from './CommunityPageBar.vue';
import { formatDate } from '../account/personalCenter';
import './governance.css';
const route = useRoute(), router = useRouter();
const page = computed(() => Number(route.query.page || 1)), status = computed(() => String(route.query.status || 'ALL'));
const { value, loading, error, reload } = useGovernancePage([page, status, () => route.params.reportId], () => route.params.reportId ? governanceApi.own(String(route.params.reportId)).then(item => ({ page: 1, pageSize: 20, total: 1, items: [item] })) : governanceApi.mine(page.value, status.value));
function change(next: number) { router.push({ path: '/account/reports', query: { page: next, status: status.value } }); }
</script>
<template>
 <main class="governance-page">
  <h1>我的举报</h1><p>这里仅展示你提交的举报材料和受理状态。</p><RouterLink to="/account/community/cases">查看相关案件结果与补证</RouterLink>
  <RouterLink v-if="route.params.reportId" to="/account/reports">返回举报列表</RouterLink>
  <label v-else>筛选举报状态 <select :value="status" @change="router.push({ query: { status: ($event.target as HTMLSelectElement).value } })"><option value="ALL">全部</option><option v-for="s in ['PENDING','PROCESSING','RESOLVED','REJECTED']" :key="s" :value="s">{{ reportStatus[s] }}</option></select></label>
  <p v-if="loading" role="status">正在加载举报记录…</p>
  <div v-else-if="error"><p role="alert" class="error-message">{{ error }}</p><button type="button" @click="reload">重新加载</button></div>
  <template v-else-if="value">
   <p v-if="!value.items.length">暂无举报记录。</p>
   <article v-for="item in value.items" :key="item.id" class="governance-card">
    <h2><RouterLink :to="'/account/reports/' + item.id">举报记录 #{{ item.id }}</RouterLink></h2>
    <p>{{ item.targetKind === 'COMMENT' ? '评论' : '内容' }} #{{ item.targetId }} · {{ reportStatus[item.status] || item.status }}</p>
    <p v-if="item.observedRevisionId">固定版本 #{{ item.observedRevisionId }} · <RouterLink :to="'/account/community/cases/'+item.caseId">案件 #{{ item.caseId }}</RouterLink></p><p v-else>历史举报未绑定版本，保留原记录。</p>
    <p>原因：{{ reportReasons[item.reasonCode as keyof typeof reportReasons] || item.reasonCode }}</p><p class="governance-literal">{{ item.description || '未填写补充说明' }}</p><time>{{ formatDate(item.createdAt, true) }}</time>
   </article>
   <CommunityPageBar v-if="!route.params.reportId" :result="value" label="我的举报分页" @change="change" />
  </template>
 </main>
</template>
