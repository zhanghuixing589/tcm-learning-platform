<script setup lang="ts">
import SharePicker from '../messaging/SharePicker.vue';
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api, errorMessage } from "../../shared/api/client";
import type { Envelope, Page } from "../../shared/api/types";
import { useSessionStore } from "../../shared/stores/session";
import { formatDate, latestRequest, parseLibraryQuery, type ContentItem, type ProfileSummary } from "./personalCenter";
import ProfileHero from "./ProfileHero.vue";
import AccountIcon from "./AccountIcon.vue";
import FollowButton from "./FollowButton.vue";
import { useMessaging } from "../messaging/availability";
import RelationshipList from "./RelationshipList.vue";
import "./account.css";
import "./public-profile.css";
const directMessages = useMessaging();
const route = useRoute(), router = useRouter(), session = useSessionStore();
const summary = ref<ProfileSummary | null>(null), items = ref<ContentItem[]>([]), total = ref(0);
const profileLoading = ref(true), listLoading = ref(true), error = ref(""), listError = ref(""), refreshKey = ref(0), search = ref("");
const profileRequests = latestRequest(), listRequests = latestRequest();
const filters = computed(() => parseLibraryQuery(route.query));
const relationship = computed(() => filters.value.section === "following" || filters.value.section === "followers" ? filters.value.section : null);
const userId = computed(() => String(route.params.userId));
const own = computed(() => !!summary.value && summary.value.profile.id === session.user?.id);
const publicSummary = computed(() => summary.value ? { ...summary.value, profile: { ...summary.value.profile, roles: summary.value.profile.roles?.filter(role => ["LEARNER", "CONTRIBUTOR"].includes(role)) } } : null);
const videoSelected = computed(() => (Array.isArray(route.query.type) ? route.query.type[0] : route.query.type) === "VIDEO");
const contentType = computed(() => videoSelected.value ? "VIDEO" : ["ARTICLE", "POST"].includes(filters.value.type) ? filters.value.type : "");
const contentTabs = [{ type: "", label: "全部分享" }, { type: "ARTICLE", label: "文章" }, { type: "POST", label: "讨论" }, { type: "VIDEO", label: "视频" }];
function contentLocation(type = contentType.value, page = 1, q = filters.value.q) {
  return { path: route.path, query: { type: type || undefined, page: type !== "VIDEO" && page > 1 ? String(page) : undefined, q: type !== "VIDEO" ? q || undefined : undefined } };
}
const followUser = computed(() => summary.value ? {
  ...summary.value.profile,
  following: summary.value.following,
  followsYou: summary.value.followsYou,
} : null);
async function loadProfile() {
  const ticket = profileRequests.begin();
  profileLoading.value = true;
  error.value = "";
  try {
    const response = await api.http.get<Envelope<ProfileSummary>>(`/users/${userId.value}/profile`);
    if (profileRequests.isCurrent(ticket)) summary.value = response.data.data;
  } catch (e) {
    if (profileRequests.isCurrent(ticket)) error.value = errorMessage(e);
  } finally {
    if (profileRequests.isCurrent(ticket)) profileLoading.value = false;
  }
}
function navigate(page = 1, q = filters.value.q) {
  return router.push(contentLocation(contentType.value, page, q));
}
async function loadItems() {
  const ticket = listRequests.begin();
  items.value = [];
  total.value = 0;
  listError.value = "";
  const { page, q } = filters.value;
  search.value = q;
  if (relationship.value || videoSelected.value || !session.user) { listLoading.value = false; return; }
  listLoading.value = true;
  try {
    const response = await api.http.get<Envelope<Page<ContentItem>>>(`/users/${userId.value}/publications`, { params: { page, pageSize: 20, q: q || undefined, type: contentType.value || undefined } });
    if (!listRequests.isCurrent(ticket)) return;
    items.value = response.data.data.items;
    total.value = response.data.data.total;
    if (page > 1 && !items.value.length) await navigate(Math.max(1, Math.ceil(total.value / 20)));
  } catch (e) {
    if (listRequests.isCurrent(ticket)) listError.value = errorMessage(e);
  } finally {
    if (listRequests.isCurrent(ticket)) listLoading.value = false;
  }
}
function changed(refreshList = false) {
  void loadProfile();
  if (refreshList) refreshKey.value++;
}
watch(() => [userId.value, session.user?.id], () => {
  profileRequests.invalidate();
  summary.value = null;
  error.value = "";
  if (session.user) void loadProfile();
}, { immediate: true });
watch(() => [route.fullPath, session.user?.id], loadItems, { immediate: true });
onBeforeUnmount(() => { profileRequests.invalidate(); listRequests.invalidate(); });
</script>
<template>
  <div class="personal-center public-profile-page">
    <RouterLink class="account-back" to="/account"><AccountIcon name="back" :size="18" />返回个人中心</RouterLink>
    <div v-if="error && !summary" class="library-empty public-profile-error" role="alert"><h1>暂时无法查看这个主页</h1><p>{{ error }}</p><el-button @click="loadProfile">重新加载主页</el-button></div>
    <template v-else>
      <div class="public-profile-masthead">
      <div class="public-profile-cover" aria-hidden="true"></div>
      <ProfileHero :summary="publicSummary" :loading="profileLoading" :active="relationship || undefined">
        <template #action><SharePicker :target="{targetType:'USER',targetId:userId}" />
          <div v-if="own" class="public-profile-actions">
            <RouterLink class="profile-edit" to="/account?section=profile"><AccountIcon name="pen" :size="16" />编辑资料</RouterLink>
            <RouterLink class="public-manage-link" to="/account?section=publications">管理我的内容<AccountIcon name="arrow" :size="15" /></RouterLink>
          </div>
          <div v-else-if="followUser" class="public-contact-actions">
            <FollowButton :key="`${session.user?.id}:${followUser.id}`" :user="followUser" @changed="changed(true)" />
            <RouterLink v-if="directMessages" class="public-message-button" :to="{path:'/messages/chats',query:{peer:userId}}"><AccountIcon name="message" :size="16" />私信</RouterLink>
            <div v-else class="public-message-control">
              <button type="button" class="public-message-button" disabled title="私信功能暂未开放" aria-describedby="public-message-note"><AccountIcon name="message" :size="16" />私信</button>
              <span id="public-message-note">暂未开放</span>
            </div>
          </div>
        </template>
      </ProfileHero>
      </div>
      <p v-if="error" role="alert" class="error-message">{{ error }} <button class="text-button" :disabled="profileLoading" @click="loadProfile">重新加载主页</button></p>
      <div v-if="summary" class="personal-center-layout public-profile-layout">
        <RelationshipList v-if="relationship" :owner-id="userId" :nickname="summary.profile.nickname" :kind="relationship" :refresh-key="refreshKey" @changed="changed()" />
        <section v-else class="account-library public-content" aria-label="公开发表" :aria-busy="listLoading">
          <nav class="public-content-tabs" aria-label="公开内容类型">
            <RouterLink v-for="tab in contentTabs" :key="tab.type" :data-public-type="tab.type" :to="contentLocation(tab.type)" :aria-current="contentType === tab.type ? 'page' : undefined">{{ tab.label }}</RouterLink>
          </nav>
          <div v-if="videoSelected" class="library-empty public-video-placeholder" role="status">
            <svg width="36" height="36" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="5" width="18" height="14" rx="3" /><path d="m10 9 5 3-5 3V9Z" /></svg>
            <h2>视频内容暂未开放</h2><p>视频功能开放后，作者公开发布的视频将在这里展示。</p>
          </div>
          <template v-else>
          <div class="public-content-toolbar">
            <h2>公开发表 <span v-if="!listLoading && !listError">{{ total }} 项</span></h2>
            <form class="public-author-search" role="search" aria-label="搜索作者公开内容" @submit.prevent="navigate(1, search.trim())"><label class="sr-only" for="public-search">搜索公开发表</label><input id="public-search" v-model="search" type="search" maxlength="100" placeholder="搜索这位作者的公开内容" /><button type="submit" aria-label="搜索公开发表"><AccountIcon name="search" :size="18" /></button></form>
          </div>
          <div v-if="listLoading" class="public-content-loading" role="status" aria-label="正在加载公开发表"><el-skeleton :rows="5" animated /></div>
          <div v-else-if="listError" class="library-empty" role="alert"><h2>发表内容暂未加载</h2><p>{{ listError }}</p><el-button @click="loadItems">重新加载列表</el-button></div>
          <div v-else-if="!items.length" class="library-empty"><AccountIcon :name="filters.q ? 'search' : 'pen'" :size="32" /><h2>{{ filters.q ? '没有找到匹配的内容' : contentType ? `还没有公开发表的${contentType === 'ARTICLE' ? '文章' : '讨论'}` : '还没有公开发表的内容' }}</h2><p>{{ filters.q ? '试试其他关键词，或清除搜索。' : '有新的分享后，会展示在这里。' }}</p><button v-if="filters.q" class="text-button" @click="navigate(1, '')">清除搜索</button></div>
          <ul v-else class="public-sharing-list"><li v-for="item in items" :key="item.id"><article class="content-entry public-sharing-entry">
            <div class="public-entry-context"><span class="public-entry-type"><AccountIcon :name="item.resourceType === 'POST' ? 'message' : 'book'" :size="14" />{{ item.resourceType === 'POST' ? '学习讨论' : '科普文章' }}</span><time :datetime="item.occurredAt">{{ formatDate(item.occurredAt) }}</time></div>
            <h3><RouterLink :to="`/resources/${item.id}`">{{ item.title }}</RouterLink></h3>
            <p v-if="item.summary" class="entry-summary">{{ item.summary }}</p>
            <div class="public-entry-footer"><div class="public-entry-stats"><span><AccountIcon name="heart" :size="15" />{{ item.likeCount }} 获赞</span><span><AccountIcon name="bookmark" :size="15" />{{ item.bookmarkCount }} 收藏</span></div><RouterLink class="public-read-link" :to="`/resources/${item.id}`" :aria-label="`查看内容：${item.title}`">查看内容<AccountIcon name="arrow" :size="15" /></RouterLink></div>
          </article></li></ul>
          <el-pagination v-if="!listLoading && !listError && total > 20" :current-page="filters.page" :total="total" :page-size="20" layout="prev, pager, next" @current-change="navigate($event)" />
          </template>
        </section>
        <aside class="profile-rail public-author-rail" aria-label="关于作者">
          <section class="rail-section public-about"><h2><AccountIcon name="users" :size="18" />关于作者</h2><p>{{ summary.profile.bio || '暂未填写简介' }}</p><p v-if="summary.profile.createdAt" class="public-author-joined"><AccountIcon name="calendar" :size="15" />{{ formatDate(summary.profile.createdAt) }} 加入</p><div class="public-author-links"><RouterLink class="rail-link" :to="route.path">查看全部发表<AccountIcon name="arrow" :size="16" /></RouterLink><RouterLink v-if="own" class="rail-link" to="/account?section=received-likes">查看收到的赞<AccountIcon name="arrow" :size="16" /></RouterLink></div></section>
        </aside>
      </div>
    </template>
  </div>
</template>
