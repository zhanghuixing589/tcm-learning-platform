<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue';
import { topicApi, type TopicRef, type CommunityTopic } from './topicApi';
import { latestRequest } from '../account/personalCenter';
import { communityError } from './editor';
import './topic-front.css';
const props = defineProps<{ disabled?: boolean }>();
const model = defineModel<TopicRef[]>({ required: true });
const query = ref('');
const items = ref<CommunityTopic[]>([]);
const page = ref(1), total = ref(0), pending = ref(false), error = ref('');
const requests = latestRequest();
let submitted = '';
async function load(next = 1) {
  const ticket = requests.begin(); pending.value = true; error.value = '';
  try {
    const result = await topicApi.list({ q: submitted || undefined, page: next, pageSize: 20 });
    if (!requests.isCurrent(ticket)) return;
    if (!Array.isArray(result?.items)) throw new Error('话题列表暂不可用，请重试。');
    items.value = result.items; page.value = result.page; total.value = result.total;
  } catch (cause) { if (requests.isCurrent(ticket)) error.value = communityError(cause); }
  finally { if (requests.isCurrent(ticket)) pending.value = false; }
}
function search() { submitted = query.value.trim(); void load(); }
function toggle(topic: TopicRef) {
  if (props.disabled) return;
  if (model.value.some(item => item.id === topic.id)) model.value = model.value.filter(item => item.id !== topic.id);
  else if (topic.active && model.value.length < 5) model.value = [...model.value, topic];
}
void load();
onBeforeUnmount(requests.invalidate);
</script>

<template>
  <section class="topic-selector" aria-label="添加话题">
    <div class="topic-selector-heading"><h2>添加话题 <span>选填 · 最多5个</span></h2><span>{{ model.length }} / 5</span></div>
    <p class="topic-hint">分区说明发布目的，话题标记涉及的知识主题或具体对象。</p>
    <div v-if="model.length" class="topic-chips" aria-label="已选话题">
      <button v-for="item in model" :key="item.id" type="button" :disabled="disabled" :aria-label="'移除话题：' + item.name" @click="toggle(item)">#{{ item.name }}<span v-if="!item.active">（已归档）</span><span aria-hidden="true">×</span></button>
    </div>
    <div class="topic-search"><input v-model="query" type="search" aria-label="搜索话题" placeholder="搜索黄芪、伤寒论等话题" maxlength="100" :disabled="disabled" @keydown.enter.prevent="search" /><button type="button" :disabled="pending || disabled" @click="search">搜索话题</button></div>
    <p v-if="pending" role="status">正在加载话题…</p>
    <p v-if="error" role="alert">{{ error }} <button type="button" @click="load(page)">重试</button></p>
    <template v-if="!pending && !error">
      <div v-for="group in [{kind:'SUBJECT',name:'知识主题'},{kind:'OBJECT',name:'具体知识对象'}]" :key="group.kind" class="topic-choice-group">
        <h3>{{ group.name }}</h3><div class="topic-chips">
          <button v-for="item in items.filter(item => item.kind === group.kind)" :key="item.id" type="button" :aria-pressed="model.some(selected => selected.id === item.id)" :disabled="disabled || (model.length >= 5 && !model.some(selected => selected.id === item.id))" @click="toggle(item)">#{{ item.name }}</button>
        </div>
      </div>
      <p v-if="!items.length" class="topic-hint">{{ submitted ? '没有匹配的话题，试试其他名称。' : '暂未开放可选话题，可以先完成内容。' }}</p>
      <div v-if="total > 20" class="topic-pagination"><button type="button" :disabled="page <= 1" @click="load(page-1)">上一页话题</button><span>{{page}} / {{Math.ceil(total/20)}}</span><button type="button" :disabled="page*20 >= total" @click="load(page+1)">下一页话题</button></div>
    </template>
  </section>
</template>
