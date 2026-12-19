<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { topicApi, type CommunityTopic, type TopicSummary } from './topicApi';
import { sectionTree, type SectionGroup } from './api';
import { latestRequest } from '../account/personalCenter';
import { communityError } from './editor';
import PostFeed from './PostFeed.vue';
import './community.css';
import './community-center.css';
import './topic-front.css';
const route = useRoute(), session = useSessionStore();
const topic = ref<CommunityTopic | null>(null), stats = ref<TopicSummary | null>(null);
const groups = ref<SectionGroup[]>([]), pending = ref(false), error = ref('');
const requests = latestRequest();
const section = computed(() => groups.value.find(group => group.section.id === route.query.purpose)?.section);
async function load() {
  const ticket = requests.begin(), id = String(route.params.topicId);
  pending.value = true; topic.value = null; stats.value = null; groups.value = []; error.value = '';
  try {
    const [detail, summary, purposes] = await Promise.all([topicApi.detail(id), topicApi.summary(id), sectionTree()]);
    if (!requests.isCurrent(ticket)) return;
    topic.value = detail; stats.value = summary; groups.value = purposes;
  } catch (cause) { if (requests.isCurrent(ticket)) error.value = communityError(cause); }
  finally { if (requests.isCurrent(ticket)) pending.value = false; }
}
watch(() => route.params.topicId, load, { immediate: true });
onBeforeUnmount(requests.invalidate);
</script>
<template>
 <div class="community-page community-design-v4 topic-landing">
  <RouterLink to="/community">← 返回科普社区</RouterLink>
  <p v-if="pending" role="status">正在加载话题…</p>
  <div v-if="error"><p role="alert" class="error-message">{{error}}</p><button type="button" @click="load">重新加载话题</button></div>
  <template v-if="topic && !pending && !error">
   <header class="topic-hero"><span>{{topic.kind === 'SUBJECT' ? '知识主题' : '具体知识对象'}} · 社区话题</span><h1># {{topic.name}}</h1><p>{{topic.description || '围绕这个话题，交流知识、记录学习、分享资源。'}}</p><p v-if="!topic.active">此话题已归档，已有内容仍可阅读，发布时不能新增选择。</p><div v-if="stats" class="topic-hero-stats"><span>{{stats.postCount}} 篇公开内容</span><span>{{stats.participantCount}} 人参与</span></div></header>
   <div class="topic-landing-layout"><section aria-label="话题聚合内容">
    <nav class="topic-purpose-tabs" aria-label="话题内发布目的"><RouterLink :to="{path:route.path}" :aria-current="!section ? 'page' : undefined">全部</RouterLink><RouterLink v-for="group in groups" :key="group.section.id" :to="{path:route.path,query:{purpose:group.section.id}}" :aria-current="section?.id === group.section.id ? 'page' : undefined">{{group.section.name}}</RouterLink></nav>
    <PostFeed :topic-id="topic.id" :section="section" compact><template #actions><RouterLink v-if="topic.active && session.user?.permissions.includes('community:post')" class="community-button community-primary" :to="{path:'/community/posts/new',query:{topic:topic.id,...(section ? {section:section.id} : {})}}">在此话题下讨论</RouterLink><RouterLink v-if="topic.active && session.user?.permissions.includes('community:article:submit')" :to="{path:'/account/articles/new',query:{topic:topic.id,...(section ? {section:section.id} : {})}}">撰写文章（审核暂停）</RouterLink></template></PostFeed>
   </section><aside class="topic-knowledge-note"><h2>关联正式知识</h2><p class="topic-hint">暂无已维护的正式知识关联。</p><RouterLink to="/knowledge">前往知识中心 →</RouterLink></aside></div>
  </template>
 </div>
</template>
