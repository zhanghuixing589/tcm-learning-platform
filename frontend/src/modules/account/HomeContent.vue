<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useSessionStore } from "../../shared/stores/session";
import { stageApi, typeLabels, type KnowledgeType, type KnowledgeSummary } from "../knowledge/api";
import type { Pick } from "./homeRecommendations";
import { useHomeFeed } from "./useHomeFeed";
import UserAvatar from "./UserAvatar.vue";
import { latestRequest } from "./personalCenter";
import ContentGlyph from "../../app/ui/ContentGlyph.vue";
import HomeKnowledgeCover from './HomeKnowledgeCover.vue';
import { buildHomeCovers } from './homeCovers';
const session = useSessionStore();
const selectedType = ref<KnowledgeType | "">("");
const filters: {value: KnowledgeType | ""; label: string}[] = [{value: "", label: "全部"}, {value: "HERB", label: "中药材"}, {value: "FORMULA", label: "方剂"}, {value: "CONCEPT", label: "中医概念"}];
const knowledge = ref<KnowledgeSummary[]>([]);
const covers = computed(() => buildHomeCovers(knowledge.value));
const { mode, posts, previews:postPreviews, pending:communityPending, failed:communityError,
  fallback, notice, busy, hidden, vImpression, load:loadCommunity, act } = useHomeFeed();
const knowledgePending = ref(false), knowledgeError = ref(false);
const knowledgeRequests = latestRequest();
function openPost(event:MouseEvent,pick:Pick|undefined,navigate:()=>unknown) {
  if(!pick || event.button!==0 || event.ctrlKey || event.metaKey || event.altKey || event.shiftKey)return;
  event.preventDefault();
  void act(pick,"clicks",navigate);
}
async function loadKnowledge() {
  const ticket = knowledgeRequests.begin();
  knowledge.value = []; knowledgeError.value = false;
  knowledgePending.value = !!session.user;
  if (!session.user) return;
  try {
    const result = await stageApi.knowledge({ page: 1, ...(selectedType.value ? { type: selectedType.value } : {}) });
    if (knowledgeRequests.isCurrent(ticket)) knowledge.value = result.items.slice(0, 4);
  } catch {
    if (knowledgeRequests.isCurrent(ticket)) knowledgeError.value = true;
  } finally {
    if (knowledgeRequests.isCurrent(ticket)) knowledgePending.value = false;
  }
}
watch(selectedType, () => { void loadKnowledge(); });
watch(() => session.user?.id, () => { void loadKnowledge(); }, { immediate: true });
onBeforeUnmount(() => { knowledgeRequests.invalidate(); });
</script>
<template>
  <div class="home-dashboard"><section class="home-discover" aria-labelledby="discover-title">
    <div class="home-panel-heading"><h2 id="discover-title">发现好知</h2><RouterLink to="/knowledge">全部知识 →</RouterLink></div>
    <div v-if="!session.user" class="discovery-invitation"><ContentGlyph kind="CONCEPT" /><div><h3>从可靠的知识，开始你的探索</h3><p>登录后阅读已审核的药材、方剂与中医知识，收藏感兴趣的内容，也可以沿依据追溯原文。</p><RouterLink to="/login?redirect=/knowledge">登录，开启阅读 →</RouterLink></div></div>
    <div v-else class="discovery-columns" :class="{ 'discovery-columns-split': knowledge.length > 1 && posts.length > 0 }">
      <section class="discovery-knowledge" aria-labelledby="knowledge-preview-title" :aria-busy="knowledgePending">
        <div class="home-filter-bar"><h3 id="knowledge-preview-title">知识选读</h3><div aria-label="筛选知识类型"><button v-for="filter in filters" :key="filter.value" :data-type="filter.value" :aria-pressed="selectedType === filter.value" @click="selectedType = filter.value">{{ filter.label }}</button></div></div>
        <p v-if="knowledgePending" class="home-content-state" role="status">正在加载知识选读…</p>
        <div v-else-if="knowledgeError" class="home-content-state"><p role="alert">知识内容暂未加载，请稍后重试。</p><button class="text-button" @click="loadKnowledge">重新加载知识</button><RouterLink to="/knowledge">前往知识中心 →</RouterLink></div>
        <div v-else-if="!knowledge.length" class="home-content-state"><div><h4>知识目录正在积累</h4><p>已审核的正式知识将在这里与你见面，先去目录看看，或到社区交流学习发现。</p></div><RouterLink to="/knowledge">浏览知识目录 →</RouterLink></div>
        <div v-else class="home-knowledge-list" :class="{ 'home-knowledge-grid': !posts.length }">
          <article v-for="item in knowledge" :key="item.id" class="discovery-entry">
            <HomeKnowledgeCover :item="item" :cover="covers[item.id]" :kind="item.type" /><div class="discovery-entry-heading"><small>{{ typeLabels[item.type] }}<template v-if="item.categoryName"> · {{ item.categoryName }}</template><span> · 第 {{ item.versionNo }} 版</span></small></div>
            <h3><RouterLink :to="'/knowledge/' + item.id">{{ item.title }}</RouterLink></h3>
            <p>{{ item.summary || '阅读知识正文，了解结构化事实与来源依据。' }}</p>
            <RouterLink class="home-source-link" :to="'/knowledge/' + item.id + '#knowledge-read-evidence'">查看来源依据 <span aria-hidden="true">↗</span></RouterLink>
          </article>
        </div>
      </section>
      <section class="discovery-community" aria-labelledby="community-preview-title" :aria-busy="communityPending">
        <div class="column-heading home-feed-heading">
          <h3 id="community-preview-title">社区动态</h3>
          <div role="group" aria-label="社区内容排序">
            <button :aria-pressed="mode==='recommend'" @click="loadCommunity('recommend')">为你推荐</button>
            <button :aria-pressed="mode==='latest'" @click="loadCommunity('latest')">最新</button>
          </div>
          <RouterLink to="/community">浏览社区 →</RouterLink>
        </div>
        <p v-if="fallback && !communityError" class="feed-hint" role="status">推荐暂不可用，先看看最新动态。</p>
        <p v-if="hidden" class="feed-hint" role="status">已从推荐中隐藏这篇内容。<button :disabled="busy || communityPending" @click="act(hidden,'restore')">撤销</button></p>
        <p v-if="notice" class="feed-hint" role="alert">{{ notice }} <button @click="loadCommunity()">重新加载</button></p>
        <p v-if="communityPending" class="home-content-state" role="status">正在加载社区新声…</p>
        <div v-else-if="communityError" class="home-content-state"><p role="alert">社区内容暂未加载，请稍后重试。</p><button class="text-button" @click="loadCommunity()">重新加载社区</button><RouterLink to="/community">前往科普社区 →</RouterLink></div>
        <div v-else-if="!posts.length" class="home-content-state"><p>{{mode==='recommend'?'暂时没有合适的推荐。':'还没有公开内容，来分享你的学习发现。'}}</p><RouterLink to="/community">走进科普社区 →</RouterLink></div>
        <div v-else class="home-community-list">
          <article v-for="post in postPreviews" :key="post.pick?.id ? 'pick-'+post.pick.id : post.id" v-impression="post.pick">
            <small>{{ post.section.name }} · {{ post.resourceType === 'ARTICLE' ? '科普文章' : '讨论' }}</small>
            <h3><RouterLink :to="'/community/posts/' + post.id" @click.capture="openPost($event,post.pick,()=>$router.push('/community/posts/' + post.id))">{{ post.title }}</RouterLink></h3>
            <p v-if="post.excerpt" class="home-post-summary">{{ post.excerpt }}</p>
            <RouterLink class="home-post-author" :to="'/users/' + post.owner.id"><UserAvatar :nickname="post.owner.nickname" :url="post.owner.avatarUrl" />{{ post.owner.nickname }}</RouterLink>
            <p class="home-post-stats"><RouterLink :to="'/community/posts/' + post.id + '#community-comments-' + post.id" @click.capture="openPost($event,post.pick,()=>$router.push('/community/posts/' + post.id + '#community-comments-' + post.id))">{{ post.commentCount }} 条评论</RouterLink><span>{{ post.likeCount }} 个赞</span><span v-if="post.resourceType === 'ARTICLE'">{{ post.bookmarkCount }} 人收藏</span></p>
            <div v-if="post.pick" class="feed-hint feed-reason">
              <span>{{post.pick.reason}}</span>
              <button :disabled="busy" :aria-label="'不感兴趣：'+post.title" @click="act(post.pick,'feedback')">不感兴趣</button>
            </div>
          </article>
        </div>
      </section>
    </div>

  </section><slot name="sidebar" /></div>
</template>
