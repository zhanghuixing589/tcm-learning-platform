<script setup lang="ts">
import {computed} from 'vue';
import {useRoute,useRouter} from 'vue-router';
import {useSessionStore} from '../../shared/stores/session';
import {riskApi,riskStatus,riskClass} from './riskApi';
import {useGovernancePage} from './useGovernancePage';
import CommunityPageBar from './CommunityPageBar.vue';
import './governance.css';
const props=withDefaults(defineProps<{internal?:boolean}>(),{internal:false}),route=useRoute(),router=useRouter(),session=useSessionStore();
const page=computed(()=>Number(route.query.page||1)),status=computed(()=>String(route.query.status||'ALL'));
const base=computed(()=>props.internal?'/community/governance/risks':'/account/community/risks');
const{value,loading,error,reload}=useGovernancePage([page,status],()=>{if(props.internal&&!session.user?.permissions.includes('community:case:manage'))throw new Error('当前账号没有风险核查权限。');return riskApi.list(props.internal,page.value,status.value);});
</script>
<template><section class="governance-page"><h1>{{ internal?'风险核查待办':'我的提交检查' }}</h1><p>规则匹配用于分流，不代表违规结论或医学专业审核。暂存稿仅本人及有权处理人员可见。</p><label>记录状态 <select :value="status" @change="router.push({query:{status:($event.target as HTMLSelectElement).value,page:1}})"><option value="ALL">全部</option><option v-for="(label,key) in riskStatus" :key="key" :value="key">{{ label }}</option></select></label><p v-if="loading" role="status">正在读取记录…</p><div v-else-if="error"><p role="alert">{{ error }}</p><button @click="reload">重新加载</button></div><template v-else-if="value"><p v-if="!value.items.length">暂无提交检查记录。</p><article v-for="item in value.items" :key="item.id" class="governance-card"><h2><RouterLink :to="base+'/'+item.id">检查记录 #{{ item.id }}</RouterLink></h2><p>{{ item.targetKind==='COMMENT'?'评论':item.targetKind==='ARTICLE'?'文章':'讨论' }} #{{ item.targetId }} · 固定版本 #{{ item.revisionId }}</p><p>{{ riskStatus[item.status] }} · {{ riskClass[item.reviewClass] }}</p></article><CommunityPageBar :result="value" @change="router.push({query:{...route.query,page:$event}})" /></template></section></template>
