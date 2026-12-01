<script setup lang="ts">
import { ref, onBeforeUnmount } from 'vue';
import { topicApi, type CommunityTopic } from './topicApi';
import { latestRequest } from '../account/personalCenter';
import './topic-front.css';
const items = ref<CommunityTopic[]>([]), pending = ref(true), failed = ref(false);
const requests = latestRequest();
async function load() {
 const ticket = requests.begin(); pending.value = true; failed.value = false;
 try { const result = await topicApi.list({pageSize:20}); if(requests.isCurrent(ticket)) items.value=result.items; }
 catch { if(requests.isCurrent(ticket)) failed.value=true; }
 finally { if(requests.isCurrent(ticket)) pending.value=false; }
}
void load(); onBeforeUnmount(requests.invalidate);
</script>
<template><section class="community-topics"><h2>话题探索 <span>围绕知识交流</span></h2><p v-if="pending" role="status">正在读取话题…</p><p v-else-if="failed">话题暂未加载。<button type="button" @click="load">重试</button></p><template v-else><p v-if="!items.length" class="topic-hint">暂未开放话题。</p><div v-for="kind in [{value:'SUBJECT',name:'知识主题'},{value:'OBJECT',name:'具体知识对象'}]" :key="kind.value"><h3 v-if="items.some(item=>item.kind===kind.value)" class="topic-hint">{{kind.name}}</h3><div class="topic-chips"><RouterLink v-for="item in items.filter(item=>item.kind===kind.value)" :key="item.id" :to="'/community/topics/'+item.id">#{{item.name}}</RouterLink></div></div></template></section></template>
