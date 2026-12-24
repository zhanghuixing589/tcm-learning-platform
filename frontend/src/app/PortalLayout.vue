<script setup lang="ts">
import {opsPermissions} from "../modules/messaging/operations"
import { onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useSessionStore } from "../shared/stores/session";
import { authTarget } from '../router/access';
import AccountMenu from "./AccountMenu.vue";
import MessageToasts from '../modules/messaging/MessageToasts.vue';
import NotificationBell from './NotificationBell.vue';
import { provideUpdates, badge } from '../modules/messaging/realtime';
import { provideMessaging } from '../modules/messaging/availability';
import AccountIcon from "../modules/account/AccountIcon.vue";
import './portal-navigation.css';
const directMessages = provideMessaging();
const session = useSessionStore();
const unread = provideUpdates(directMessages,()=>session.user?.id);
const route = useRoute();
const router = useRouter();
const headerQuery = ref("");
function searchFromHeader() {
  const q = headerQuery.value.trim();
  if (q) void router.push({ path: "/search", query: { q } });
}
const menuOpen = ref(false);
const workspaceMenu = ref<HTMLDetailsElement>();
const menuToggle = ref<HTMLButtonElement>();
const header = ref<HTMLElement>();
let headerSize: ResizeObserver | undefined;
function closeMenus() { menuOpen.value = false; if (workspaceMenu.value) workspaceMenu.value.open = false; }
function dismissMenus() {
  if (menuOpen.value) menuToggle.value?.focus();
  else if (workspaceMenu.value?.open) workspaceMenu.value.querySelector("summary")?.focus();
  closeMenus();
}
function onPointerDown(event: PointerEvent) {
  if (event.target instanceof Node && !workspaceMenu.value?.contains(event.target) && workspaceMenu.value) workspaceMenu.value.open = false;
}
onMounted(() => {
  document.addEventListener("pointerdown", onPointerDown);
  const measure = () => document.documentElement.style.setProperty('--portal-header-height', `${header.value?.getBoundingClientRect().height || 88}px`);
  measure();
  if (typeof ResizeObserver !== 'undefined' && header.value) {
    headerSize = new ResizeObserver(measure);
    headerSize.observe(header.value);
  }
});
onBeforeUnmount(() => { document.removeEventListener("pointerdown", onPointerDown); headerSize?.disconnect(); document.documentElement.style.removeProperty('--portal-header-height'); });
watch(() => route.fullPath, closeMenus);
watch(() => route.path === '/search' ? String(route.query.q || '') : null, q => {
  headerQuery.value = q ?? '';
}, { immediate: true });
</script>
<template>
  <a class="skip-link" href="#main">跳到主要内容</a>
  <header ref="header" class="site-header portal-header">
    <RouterLink to="/" class="brand"
      ><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 32 32" fill="none" stroke="currentColor" stroke-width="1.5"><path d="M16 27V13M16 21C6 21 5 12 5 12s11-1 11 9ZM16 15C16 5 27 5 27 5s1 11-11 10Z"/></svg></span
      ><span
        >中医科普<span class="brand-subtitle">本草有知 · 学习有据</span></span
      ></RouterLink
    >
    <button ref="menuToggle" class="nav-toggle" type="button" aria-controls="portal-navigation" :aria-expanded="menuOpen" :aria-label="menuOpen ? '收起导航' : '浏览导航'"
      @click="menuOpen = !menuOpen" @keydown.esc="menuOpen = false"><AccountIcon name="menu"/><span class="nav-toggle-label">导航</span></button>
    <nav id="portal-navigation" class="portal-navigation" aria-label="主要导航" :class="{ 'is-open': menuOpen }" @keydown.esc.prevent="dismissMenus">
      <RouterLink to="/">首页</RouterLink>
      <RouterLink to="/knowledge">知识中心</RouterLink>
      <RouterLink to="/science">科普中心</RouterLink>
      <RouterLink to="/community">科普社区</RouterLink>
      <RouterLink v-if="session.user?.permissions.includes('qa:ask')" to="/qa">知识问答</RouterLink>
      <template v-if="session.user"
        ><details ref="workspaceMenu" class="nav-workspace"><summary>工作空间</summary><div class="workspace-links"><RouterLink to="/science/contributions">我的科普投稿</RouterLink><RouterLink v-if="session.user.permissions.includes('science:review')" to="/science/operations">科普运营</RouterLink><RouterLink v-if="session.user.roles.includes('ADMIN')" to="/science/cases">专业争议协调</RouterLink><RouterLink to="/contribute">贡献工作台</RouterLink
        ><RouterLink
          v-if="
            session.user.permissions.some((p) =>
              ['source:review', 'knowledge:review', 'community:article:history', 'science:review', 'science:professional:review'].includes(p),
            )
          "
          to="/reviews"
          >内容审核</RouterLink
        ><RouterLink v-if="session.user.permissions.includes('community:case:manage')" to="/community/governance/risks">风险核查</RouterLink
        ><RouterLink v-if="session.user.permissions.some(p=>['community:case:manage','community:appeal:review'].includes(p))" to="/community/governance/cases">治理待办</RouterLink
        ><RouterLink v-if="session.user.permissions.some(p=>opsPermissions.includes(p))" to="/messages/operations">消息运营</RouterLink
        ><RouterLink v-if="session.user.permissions.includes('community:section:govern')" to="/community/governance/circle-applications">圈子申请待办</RouterLink
        ><RouterLink
          v-if="session.user.permissions.includes('system:job:manage')"
          to="/admin/jobs"
          >技术任务</RouterLink
        ><RouterLink
          v-if="session.user.permissions.some((permission) =>
            ['community:risk-policy:manage', 'knowledge:taxonomy:manage', 'system:user:manage', 'community:section:manage', 'community:quota:manage', 'community:topic:manage', 'message:sticker:manage'].includes(permission))"
          to="/admin"
          >管理后台</RouterLink
        ></div></details></template
      >
    </nav>
    <form class="portal-header-search" role="search" aria-label="全站搜索" @submit.prevent="searchFromHeader"><button aria-label="提交全站搜索" type="submit"><AccountIcon name="search" :size="19"/></button><input v-model="headerQuery" aria-label="全站搜索关键词" type="search" maxlength="100" placeholder="搜全站 · 知识、书籍、帖子、用户…" title="搜索全站知识、书籍、文档、文章、帖子和用户" /></form>
    <div class="portal-tools">
      <NotificationBell />
      <RouterLink v-if="directMessages" class="portal-capability" to="/messages/chats"><AccountIcon name="message" :size="21"/><span>私信<small v-if="unread?.dmCount && unread.settings?.options?.badgeEnabled!==false" class="portal-dm-count">{{ badge(unread.dmCount) }}</small></span></RouterLink>
      <button v-else type="button" class="portal-capability" disabled aria-label="私信，尚未开放" title="私信尚未开放"><AccountIcon name="message" :size="21"/><span>私信<small>待开放</small></span></button>
      <AccountMenu v-if="session.user" @opened="closeMenus" />
      <div v-else class="portal-auth"><RouterLink :to="authTarget('/login', route.query.redirect)">登录</RouterLink><RouterLink :to="authTarget('/register', route.query.redirect)">创建账号</RouterLink></div>
    </div>
  </header>
  <MessageToasts v-if="directMessages && session.user" :key="session.user.id" :actor="session.user.id"/>
  <main id="main" class="portal-main" tabindex="-1" @focusin="closeMenus"><RouterView /></main>
  <footer class="site-footer">
    <RouterLink class="footer-brand" to="/">中医科普学习平台</RouterLink><span>一草一木，皆有学问。以可信知识，支持持续学习。</span>
  </footer>
</template>
