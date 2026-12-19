<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from "vue";
import type { Page } from "../../shared/api/types";
import { latestRequest } from "../account/personalCenter";
import { communityApi } from "./api";
import { characterCount, communityError } from "./editor";
import type { Post, PostQuery, PostSort, Section } from "./types";
import CommunityPageBar from "./CommunityPageBar.vue";
import CommunityPostCard from "./CommunityPostCard.vue";

const props = defineProps<{ section?: Section; compact?: boolean; topicId?: string; circleId?: string }>();
const emit = defineEmits<{ loaded: [result: Page<Post> | null] }>();
const searchLabel = computed(() => props.circleId ? '搜索圈内帖子' : props.topicId ? '搜索话题内帖子' : props.section ? '搜索版内帖子' : '搜索社区帖子');
const form = reactive({ q: "", sort: "NEWEST" as PostSort, includeChildren: true });
type FeedTab = "recommended" | "following" | "latest" | "hot";
const tabs: { value: FeedTab; label: string }[] = [
  { value: "recommended", label: "推荐" }, { value: "following", label: "关注" },
  { value: "latest", label: "最新" }, { value: "hot", label: "热门" },
];
const activeTab = ref<FeedTab>("recommended");
const unavailable = computed(() => activeTab.value === "following" || activeTab.value === "hot");
const submitted = ref<PostQuery>({});
const list = ref<Page<Post> | null>(null);
const error = ref("");
const loading = ref(false);
const requestedPage = ref(1);
const requests = latestRequest();

async function load(page = 1) {
  if (unavailable.value) return;
  const ticket = requests.begin();
  requestedPage.value = page;
  loading.value = true;
  error.value = "";
  emit("loaded", null);
  try {
    const result = await communityApi.posts({ ...submitted.value, sectionId: props.section?.id, topicId: props.topicId, circleId: props.circleId, page });
    if (requests.isCurrent(ticket)) { list.value = result; emit("loaded", result); }
  } catch (cause) {
    if (requests.isCurrent(ticket)) error.value = communityError(cause);
  } finally {
    if (requests.isCurrent(ticket)) loading.value = false;
  }
}
function selectTab(value: FeedTab) {
  activeTab.value = value;
  if (value === "latest") form.sort = "NEWEST";
}
function search() {
  if (unavailable.value) {
    requests.invalidate(); list.value = null; loading.value = false; error.value = "";
    requestedPage.value = 1; emit("loaded", null); return;
  }
  const q = form.q.trim();
  if (characterCount(q) > 100) {
    error.value = "搜索词最多 100 字符。";
    return;
  }
  submitted.value = { q: q || undefined, type: "POST", sort: activeTab.value === "latest" ? "NEWEST" : form.sort, includeChildren: form.includeChildren };
  void load();
}
watch(() => [activeTab.value, form.sort, form.includeChildren, props.section?.id, props.topicId, props.circleId], () => {
  requests.invalidate();
  list.value = null;
  search();
}, { immediate: true });
onBeforeUnmount(requests.invalidate);
defineExpose({reload:()=>load(requestedPage.value)});
</script>

<template>
  <section class="community-list" :class="{ 'community-feed-compact': compact }" aria-label="社区内容">
    <div class="community-feed-toolbar">
    <nav class="community-feed-tabs" aria-label="内容发现类型">
      <button v-for="tab in tabs" :key="tab.value"
        type="button" :aria-pressed="activeTab === tab.value" @click="selectTab(tab.value)">{{ tab.label }}</button>
    </nav>
    <div v-if="$slots.actions" class="community-feed-publish"><slot name="actions" /></div>
    </div>
    <div v-if="unavailable" class="community-empty" role="status">
      <h2>{{ activeTab === 'following' ? '关注动态暂未开放' : '热门帖子暂未开放' }}</h2>
      <p>{{ activeTab === 'following' ? '关注用户的帖子将汇集在这里，功能完善后开放。' : '帖子热度排序将在后续完善。' }}</p>
      <button type="button" @click="selectTab('latest')">先看最新帖子</button>
    </div>
    <p v-else-if="activeTab === 'recommended'" class="community-feed-note">先看看社区的新分享，个性化推荐后续完善。</p>
    <form v-if="!unavailable" class="community-filter" :class="{ 'is-latest': activeTab === 'latest' }" @submit.prevent="search">
      <div class="community-form-grid">
        <label class="community-field"><span class="community-control-label">{{ searchLabel }}</span>
          <input v-model="form.q" type="search" :placeholder="searchLabel" />
        </label>
        <label v-if="activeTab !== 'latest'" class="community-field"><span class="community-control-label">排序</span>
          <select v-model="form.sort">
            <option value="NEWEST">最新发布</option>
            <option value="LATEST_REPLY">最近回复</option>
          </select>
        </label>
      </div>
      <div class="community-actions">
        <label v-if="section && !section.parentId" class="community-check">
          <input v-model="form.includeChildren" type="checkbox" /> 包含子分区
        </label>
        <button class="community-primary" type="submit" :disabled="loading">{{ compact ? '搜索' : '应用筛选' }}</button>
      </div>
    </form>
    <p v-if="loading" role="status" class="community-empty">正在读取社区内容…</p>
    <div v-if="error">
      <p role="alert" class="error-message">{{ error }}</p>
      <button type="button" @click="load(requestedPage)">重新加载</button>
    </div>
    <template v-if="list && !loading && !error">
      <div class="feed-heading"><h2>{{ section ? '分区里的声音' : '发现与讨论' }}</h2><span>{{ list.total }} 条内容</span></div>
      <p v-if="!list.items.length && !loading" class="community-empty">没有符合条件的内容。</p>
      <ul class="community-rows community-discovery-feed">
        <li v-for="item in list.items" :key="item.id">
          <CommunityPostCard :item="item" :compact="compact" />
          <slot name="post-actions" :post="item" />
        </li>
      </ul>
      <CommunityPageBar :result="list" :disabled="loading" @change="load" />
    </template>
  </section>
</template>
