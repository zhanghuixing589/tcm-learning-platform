<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api, errorMessage } from "../../shared/api/client";
import type { Envelope, Page } from "../../shared/api/types";
import { useSessionStore } from "../../shared/stores/session";
import { latestRequest, parseLibraryQuery, type PublicUser } from "./personalCenter";
import FollowButton from "./FollowButton.vue";
import UserAvatar from "./UserAvatar.vue";
import AccountIcon from "./AccountIcon.vue";

const props = defineProps<{ ownerId: string; nickname: string; kind: "following" | "followers"; own?: boolean; refreshKey?: number }>();
const emit = defineEmits<{ changed: [] }>();
const route = useRoute(), router = useRouter(), session = useSessionStore();
const filters = computed(() => parseLibraryQuery(route.query));
const people = ref<PublicUser[]>([]), total = ref(0), loading = ref(true), error = ref(""), search = ref("");
const requests = latestRequest();
const title = computed(() => `${props.own ? '我' : props.nickname}的${props.kind === 'following' ? '关注' : '粉丝'}`);
function navigate(kind = props.kind, page = 1, q = filters.value.q) {
  return router.push({ path: route.path, query: { section: kind, page: page > 1 ? String(page) : undefined, q: q || undefined } });
}
async function load() {
  const ticket = requests.begin();
  loading.value = true;
  error.value = "";
  people.value = [];
  total.value = 0;
  const { page, q } = filters.value;
  search.value = q;
  if (!session.user || !props.ownerId) { loading.value = false; return; }
  try {
    const response = await api.http.get<Envelope<Page<PublicUser>>>(`${props.own ? '/me' : `/users/${props.ownerId}`}/${props.kind}`,
      { params: { page, pageSize: 20, q: q || undefined } });
    if (!requests.isCurrent(ticket)) return;
    const result = response.data.data;
    if (page > 1 && !result.items.length) {
      await navigate(props.kind, Math.max(1, Math.ceil(result.total / 20)));
      return;
    }
    people.value = result.items;
    total.value = result.total;
  } catch (e) {
    if (requests.isCurrent(ticket)) error.value = errorMessage(e);
  } finally {
    if (requests.isCurrent(ticket)) loading.value = false;
  }
}
function changed() { emit("changed"); void load(); }
watch(() => [props.ownerId, props.kind, props.own, props.refreshKey, route.fullPath, session.user?.id], load, { immediate: true });
onBeforeUnmount(() => requests.invalidate());
</script>
<template>
  <section class="account-library relationship-panel" :aria-label="title" :aria-busy="loading">
    <div class="relationship-heading">
      <div><p class="relationship-context">{{ own ? '人物关系' : nickname + '的个人主页' }}</p><h2>{{ title }}</h2></div>
      <RouterLink class="text-button" :to="own ? '/account' : `/users/${ownerId}`">返回{{ own ? '个人中心' : '主页' }}</RouterLink>
    </div>
    <nav class="library-tabs" aria-label="人物关系列表">
      <RouterLink :to="{ path: route.path, query: { section: 'following' } }" :aria-current="kind === 'following' ? 'page' : undefined">关注</RouterLink>
      <RouterLink :to="{ path: route.path, query: { section: 'followers' } }" :aria-current="kind === 'followers' ? 'page' : undefined">粉丝</RouterLink>
    </nav>
    <div class="library-toolbar">
      <span class="muted">{{ loading ? '正在加载…' : error ? '列表暂未加载' : `共 ${total} 人` }}</span>
      <form class="library-search" role="search" @submit.prevent="navigate(kind, 1, search.trim())">
        <label class="sr-only" for="relationship-search">搜索用户昵称</label>
        <input id="relationship-search" v-model="search" type="search" maxlength="100" placeholder="搜索用户昵称" />
        <button type="submit" aria-label="搜索用户"><AccountIcon name="search" :size="18" /></button>
      </form>
    </div>
    <el-skeleton v-if="loading" :rows="5" animated />
    <div v-else-if="error" class="library-empty" role="alert"><h3>关系列表暂时无法加载</h3><p>{{ error }}</p><button class="text-button" @click="load">重新加载</button></div>
    <div v-else-if="!people.length" class="library-empty">
      <AccountIcon :name="filters.q ? 'search' : 'users'" :size="32" />
      <h3>{{ filters.q ? '没有找到匹配的用户' : kind === 'following' ? '还没有关注的人' : '还没有粉丝' }}</h3>
      <p>{{ filters.q ? '试试其他昵称，或清除搜索。' : own ? '在社区遇见分享者，让学习多一些交流。' : '新的关系会展示在这里。' }}</p>
      <button v-if="filters.q" class="text-button" @click="navigate(kind, 1, '')">清除搜索</button>
      <RouterLink v-else-if="own" class="empty-action" to="/community">去社区看看</RouterLink>
    </div>
    <ul v-else class="people-list">
      <li v-for="user in people" :key="`${session.user?.id}:${user.id}`">
        <RouterLink :to="`/users/${user.id}`" class="person-identity"><UserAvatar :nickname="user.nickname" :url="user.avatarUrl" /><span><strong>{{ user.nickname }}</strong><span class="person-bio">{{ user.bio || '暂未填写简介' }}</span></span></RouterLink>
        <FollowButton :user="user" @changed="changed" />
      </li>
    </ul>
    <el-pagination v-if="!loading && !error && total > 20" :current-page="filters.page" :total="total" :page-size="20" layout="prev, pager, next" @current-change="navigate(kind, $event)" />
  </section>
</template>
