<script setup lang="ts">
import type { Page } from '../../shared/api/types';
import type { Decision, WorkflowRequest } from './governanceApi';
import { reportStatus } from './governanceApi';
import { formatDate } from '../account/personalCenter';
import CommunityPageBar from './CommunityPageBar.vue';
defineProps<{decisions?:Page<Decision>;appeals?:Page<WorkflowRequest>;lateIntakes?:Page<WorkflowRequest>;corrections?:Page<WorkflowRequest>}>();
defineEmits<{page:[page:number]}>();
defineOptions({inheritAttrs:false});
</script>
<template>
 <section v-if="decisions"><h2>处理决定</h2><p v-if="!decisions.items.length">尚无处理决定。</p><article v-for="d in decisions.items" :key="d.id" class="governance-card"><h3>第 {{ d.sequenceNo }} 次决定 · {{ d.action==='HIDE'?'隐藏':'不采纳举报／解除本案限制' }}</h3><p>作用域：{{ d.scope==='RESOURCE'?'整条内容（含后续版本）':d.scope==='VERSION'?'指定版本':'无隐藏限制' }}</p><p class="governance-literal">{{ d.publicSummary }}</p><p v-if="d.reasonText" class="governance-literal">内部依据：{{ d.reasonText }}</p><p v-if="d.policyBasis" class="governance-literal">政策依据：{{ d.policyBasis }}</p><p v-if="d.appealDeadline">申诉截止（不含该时刻）：{{ formatDate(d.appealDeadline,true) }}</p><time>{{ formatDate(d.createdAt,true) }}</time></article><CommunityPageBar :result="decisions" label="决定分页" @change="$emit('page',$event)" /></section>
 <section v-for="group in [{title:'正式申诉',data:appeals},{title:'逾期受理申请',data:lateIntakes},{title:'补证纠错',data:corrections}]" :key="group.title"><template v-if="group.data"><h2>{{ group.title }}</h2><p v-if="!group.data.items.length">暂无记录。</p><article v-for="r in group.data.items" :key="r.id" class="governance-card"><h3>申请 #{{ r.id }} · {{ reportStatus[r.status]||r.status }}</h3><p v-if="r.decisionId">针对处理决定 #{{ r.decisionId }}</p><p v-if="r.roundNo">第 {{ r.roundNo }} 轮</p><p class="governance-literal">{{ r.reason }}</p><p class="governance-literal">{{ r.evidence }}</p><p v-if="r.resolution" class="governance-literal">结果：{{ r.resolution }}</p><p>{{ r.reviewDueAt?'内部处理目标：'+formatDate(r.reviewDueAt,true):'尚未配置工作日历，未设置内部处理目标；不影响申请受理。' }}</p></article><CommunityPageBar :result="group.data" :label="group.title+'分页'" @change="$emit('page',$event)" /></template></section>
</template>
