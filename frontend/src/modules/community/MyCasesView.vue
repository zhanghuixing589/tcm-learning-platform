<script setup lang="ts">
import { computed,ref } from 'vue';
import { useRoute,useRouter } from 'vue-router';
import { governanceApi,reportStatus } from './governanceApi';
import { useGovernancePage } from './useGovernancePage';
import { useWorkflowCommand } from './useWorkflowCommand';
import WorkflowHistory from './WorkflowHistory.vue';
import CommunityPageBar from './CommunityPageBar.vue';
import './governance.css';
const route=useRoute(),router=useRouter(),page=computed(()=>Number(route.query.page||1)),id=computed(()=>String(route.params.caseId||''));
const list=useGovernancePage([page,id],()=>id.value?Promise.resolve(null):governanceApi.personalCases(page.value));
const detail=useGovernancePage([page,id],()=>id.value?governanceApi.personalCase(id.value,page.value):Promise.resolve(null));
const reason=ref(''),evidence=ref(''),kind=ref('corrections');const command=useWorkflowCommand(detail.reload,()=>{reason.value='';evidence.value='';});
const available=computed(()=>{const d=detail.value.value;return d?[...(d.canAppeal?[{id:'appeals',label:'正式申诉'}]:[]),...(d.canLateIntake?[{id:'late-intakes',label:'逾期受理申请'}]:[]),...(d.canCorrect?[{id:'corrections',label:'补证纠错'}]:[])]:[];});
async function submit(){const d=detail.value.value;if(!d)return;const selected=available.value.some(x=>x.id===kind.value)?kind.value:available.value[0]?.id;if(!selected)return;await command.send('/me/community/cases/'+id.value+'/'+selected,{lockVersion:d.lockVersion,decisionId:d.currentDecisionId,reason:reason.value,evidence:evidence.value});}
</script>
<template><main class="governance-page"><h1>{{ id?'案件结果与申请':'我的社区案件' }}</h1><RouterLink to="/account/reports">我的举报</RouterLink> · <RouterLink v-if="id" to="/account/community/cases">返回案件列表</RouterLink>
 <template v-if="!id"><p v-if="list.loading.value" role="status">正在加载…</p><p v-if="list.error.value" role="alert">{{ list.error.value }} <button @click="list.reload">重试</button></p><template v-if="list.value.value"><p v-if="!list.value.value.items.length">暂无相关案件。</p><article v-for="item in list.value.value.items" :key="item.id" class="governance-card"><RouterLink :to="'/account/community/cases/'+item.id">案件 #{{ item.id }}</RouterLink><p>{{ reportStatus[item.status]||item.status }}</p></article><CommunityPageBar :result="list.value.value" label="本人案件分页" @change="router.push({query:{page:$event}})" /></template></template>
 <template v-else><p v-if="detail.loading.value" role="status">正在加载…</p><p v-if="detail.error.value" role="alert">{{ detail.error.value }} <button @click="detail.reload">重新加载</button></p><template v-if="detail.value.value"><p>案件 #{{ id }} · {{ reportStatus[detail.value.value.status]||detail.value.value.status }}</p><p>已使用 {{ detail.value.value.appealRounds }} / 2 轮正式申诉。{{ detail.value.value.normalChainClosed?'常规申诉链已终结，可提交新证据申请纠错。':'正式申诉仅限受处置作者；逾期受理成功才占轮次。' }}</p><p v-if="!detail.value.value.isAuthor">举报人可补证纠错，不占用作者申诉轮次。</p>
 <p v-if="detail.value.value.targetId">目标 #{{ detail.value.value.targetId }} · 固定版本 #{{ detail.value.value.observedRevisionId }}</p><section v-if="detail.value.value.isAuthor && detail.value.value.target" class="governance-card"><h2>{{ detail.value.value.target.title || '被处置评论' }}</h2><p>本案绑定版本的原始文本，仅作者本人可见。</p><pre class="governance-literal">{{ detail.value.value.target.body }}</pre></section><WorkflowHistory v-bind="detail.value.value" @page="router.push({query:{page:$event}})" />
 <form v-if="available.length" class="governance-card governance-form" aria-label="提交案件申请" aria-describedby="request-error" @submit.prevent="submit"><h2>提交申请</h2><label>申请类型<select v-model="kind"><option v-for="item in available" :key="item.id" :value="item.id">{{ item.label }}</option></select></label><label>申请理由<textarea v-model="reason" required maxlength="5000" rows="4" /></label><label>补充证据（纠错必填）<textarea v-model="evidence" :required="kind==='corrections'" maxlength="5000" rows="4" /></label><p id="request-error" role="alert">{{ command.error.value }}</p><p role="status">{{ command.success.value }}</p><button :disabled="command.busy.value">{{ command.busy.value?'提交中…':'提交申请' }}</button><button type="button" :disabled="command.busy.value" @click="detail.reload">重新加载最新状态</button></form></template></template>
</main></template>
