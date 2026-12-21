<script setup lang="ts">
import { useUpdates } from '../messaging/realtime';
import { computed,ref } from 'vue';
import { useRoute,useRouter } from 'vue-router';
import { notificationApi,notificationPath,publishedDraftPath } from './notificationApi';
import { useGovernancePage } from '../community/useGovernancePage';
import { communityError } from '../community/editor';
import CommunityPageBar from '../community/CommunityPageBar.vue';
import { formatDate } from './personalCenter';
import '../community/governance.css';
const route=useRoute(),router=useRouter(),page=computed(()=>Number(route.query.page||1)),status=computed(()=>String(route.query.status||'ALL'));
const {value,loading,error,reload}=useGovernancePage([page,status],()=>notificationApi.list(page.value,status.value));
const actionError=ref(''),pending=ref<string|null>(null);
useUpdates(async changes=>{
  if(!changes || changes.some(change=>change.type.startsWith('NOTIFICATION'))) {
    await reload()
    if(error.value) throw new Error('refresh')
  }
})
async function read(id:string){if(pending.value)return;const snapshot=value.value;pending.value=id;actionError.value='';try{await notificationApi.read(id);if(value.value!==snapshot)return;window.dispatchEvent(new Event('notifications-changed'));await reload();}catch(cause){if(value.value===snapshot)actionError.value=communityError(cause);}finally{if(pending.value===id)pending.value=null;}}
</script>
<template><main class="governance-page"><h1>消息通知</h1><p>仅显示发送给你的站内通知。阅读通知不会延长申诉窗口；关联页面按当前权限核对。</p><label>消息筛选<select :value="status" @change="router.push({query:{status:($event.target as HTMLSelectElement).value}})"><option value="ALL">全部</option><option value="UNREAD">未读</option><option value="READ">已读</option></select></label><p v-if="loading" role="status">正在加载…</p><p v-if="error" role="alert">{{ error }} <button @click="reload">重新加载</button></p><p v-if="actionError" role="alert">{{ actionError }}</p><template v-if="value"><p v-if="!value.items.length">暂无通知。</p><article v-for="n in value.items" :key="n.id" class="governance-card"><h2>{{ n.title }} <small>{{ n.readAt?'已读':'未读' }}</small></h2><p class="governance-literal">{{ n.body }}</p><time>{{ formatDate(n.createdAt,true) }}</time><p><RouterLink v-if="notificationPath(n.relativePath)" :to="notificationPath(n.relativePath)!">{{ publishedDraftPath(n) ? '查看正式版本' : '查看关联记录' }}</RouterLink>
<RouterLink v-if="publishedDraftPath(n)" :to="publishedDraftPath(n)!">查看稿件与审核意见</RouterLink> <button v-if="!n.readAt" :disabled="pending!==null" @click="read(n.id)">标为已读</button></p></article><CommunityPageBar :result="value" label="消息分页" @change="router.push({query:{page:$event,status}})" /></template></main></template>
