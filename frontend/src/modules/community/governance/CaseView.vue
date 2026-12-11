<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { governanceApi, reportReasons,reportStatus,governanceRisk,governanceEvents } from '../governanceApi';
import { useGovernancePage } from '../useGovernancePage';
import CommunityPageBar from '../CommunityPageBar.vue';
import WorkflowHistory from '../WorkflowHistory.vue';
import WorkflowActions from './WorkflowActions.vue';
import { formatDate } from '../../account/personalCenter';
import '../governance.css';
const route = useRoute(), router = useRouter();
const reportPage = computed(() => Number(route.query.reportPage || 1)), eventPage = computed(() => Number(route.query.eventPage || 1));
const { value, loading, error, reload } = useGovernancePage([() => route.params.caseId, reportPage, eventPage], () => governanceApi.case(String(route.params.caseId), reportPage.value, eventPage.value), true);
function change(key: string, page: number) { router.push({query:{...route.query,[key]:page}}); }
</script>
<template>
 <main class="governance-page"><RouterLink to="/community/governance/cases">返回治理待办</RouterLink><h1>举报案件</h1>
  <p v-if="loading" role="status">正在加载固定版本材料…</p><div v-else-if="error"><p role="alert" class="error-message">{{ error }}</p><button type="button" @click="reload">重新加载</button></div>
  <template v-else-if="value"><p>案件 #{{ value.id }} · {{ value.reportCount }} 条举报 · 固定版本 #{{ value.observedRevisionId }} · {{ reportStatus[value.status]||value.status }}</p><p>正式申诉 {{ value.appealRounds }} / 2 轮 · {{ governanceRisk[value.riskAssessment]||value.riskAssessment }}</p>
   <section class="governance-card"><h2>{{ value.target.title || '被举报评论' }}</h2><p>举报绑定版本的原始文本</p><pre class="governance-literal">{{ value.target.body }}</pre></section>
   <section><h2>举报材料</h2><article v-for="item in value.reports.items" :key="item.id" class="governance-card"><h3>举报 #{{ item.id }}</h3><p>举报人 #{{ item.reporterId }} · {{ reportReasons[item.reasonCode as keyof typeof reportReasons] || item.reasonCode }}</p><p class="governance-literal">{{ item.description || '无补充说明' }}</p><time>{{ formatDate(item.createdAt, true) }}</time></article><CommunityPageBar :result="value.reports" label="举报材料分页" @change="change('reportPage',$event)" /></section>
   <section><h2>受理记录</h2><ul><li v-for="event in value.events.items" :key="event.id">已受理举报 #{{ event.reportId }} · {{ formatDate(event.createdAt, true) }}</li></ul><CommunityPageBar :result="value.events" label="受理记录分页" @change="change('eventPage',$event)" /></section>
   <WorkflowHistory v-bind="value" @page="change('eventPage',$event)" />
   <section v-if="value.workflowEvents"><h2>处理记录</h2><ul><li v-for="event in value.workflowEvents.items" :key="event.id">{{ governanceEvents[event.type]||'案件状态更新' }} · {{ formatDate(event.createdAt,true) }}</li></ul><CommunityPageBar :result="value.workflowEvents" label="处理记录分页" @change="change('eventPage',$event)" /></section>
   <section v-if="value.recusals"><h2>回避记录</h2><p v-for="r in value.recusals.items" :key="r.id">账号 #{{ r.actorId }}：{{ r.reason }}</p><CommunityPageBar :result="value.recusals" label="回避记录分页" @change="change('eventPage',$event)" /></section>
   <WorkflowActions :item="value" :refresh="reload" />
  </template>
 </main>
</template>
