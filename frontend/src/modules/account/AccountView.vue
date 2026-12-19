<script setup lang="ts">
import ScienceHistory from '../knowledge/ScienceHistory.vue';
import { computed, nextTick, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useSessionStore } from "../../shared/stores/session";
import { parseLibraryQuery, sectionLabels, type LibrarySection } from "./personalCenter";
import AccountContent from "./AccountContent.vue";
import AccountSettingsView from "./AccountSettingsView.vue";
import ContributionQualification from "./ContributionQualification.vue";
import AccountCircles from "./AccountCircles.vue";
import AccountPreferences from "./AccountPreferences.vue";
import AccountIcon from "./AccountIcon.vue";
import UserAvatar from "./UserAvatar.vue";
import { useAvatarState } from "./avatarState";
import "./account.css";
import "./account-center.css";

const route = useRoute(), router = useRouter(), session = useSessionStore();
const avatar = useAvatarState();
watch(() => session.user?.id, () => { void avatar.load(); }, { immediate: true });
const moreOpen = ref(false);
const firstSection = computed(() => (Array.isArray(route.query.section) ? route.query.section[0] : route.query.section) || "");
const privateLists = ["bookmarks", "history", "publications", "likes", "received-likes"];
const businessPanels = ["circles", "qualification", "profile", "security", "privacy"];
const active = computed(() => [...privateLists, ...businessPanels].includes(firstSection.value) ? firstSection.value : "bookmarks");
const legacy = computed(() => ["home", "following", "followers"].includes(firstSection.value));
const tabs: { key: LibrarySection; icon: string }[] = [
  { key: "bookmarks", icon: "bookmark" }, { key: "history", icon: "clock" },
  { key: "publications", icon: "pen" }, { key: "likes", icon: "heart" },
];
const groups = [
  { label: "兴趣管理", items: [{ key: "circles", label: "我的圈子", icon: "users" }] },
  { label: "身份与权限", items: [{ key: "qualification", label: "贡献资格", icon: "check" }] },
  { label: "账号设置", items: [{ key: "profile", label: "个人资料", icon: "users" }, { key: "security", label: "账号安全", icon: "settings" }, { key: "privacy", label: "隐私设置", icon: "file" }] },
];
const canPublish = computed(() => session.user?.permissions.includes("community:article:submit") || false);
function location(section: string) { return { path: "/account", query: { section: section === "bookmarks" ? undefined : section } }; }
async function select(section: string) { await router.push(location(section)); }
async function moveTab(event: KeyboardEvent, index: number) {
  if (!["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
  event.preventDefault();
  const target = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1 : (index + (["ArrowDown", "ArrowRight"].includes(event.key) ? 1 : -1) + tabs.length) % tabs.length;
  await select(tabs[target].key); await nextTick();
  document.getElementById(`library-tab-${tabs[target].key}`)?.focus();
}
watch(() => [route.fullPath, session.user?.id], () => {
  moreOpen.value = false;
  if (route.path !== "/account" || !session.user) return;
  const section = firstSection.value;
  if (legacy.value) {
    const query = parseLibraryQuery(route.query);
    void router.replace({ path: `/users/${session.user.id}`, query: section === "home"
      ? { type: route.query.type, q: route.query.q, page: route.query.page }
      : { section, q: query.q || undefined, page: query.page > 1 ? String(query.page) : undefined } });
  } else if (route.hash === "#identity-permissions" && section !== "qualification") {
    void router.replace({ path: "/account", query: { section: "qualification" }, hash: route.hash });
  }
}, { immediate: true });
</script>
<template>
  <div v-if="!legacy" class="personal-center account-center-page">
    <aside class="account-center-nav" aria-label="个人中心管理导航">
      <div class="account-private-identity"><UserAvatar :key="`${session.user?.id}:${avatar.revision}`" :nickname="session.user?.nickname || '学'" :url="avatar.url" /><div><strong>{{ session.user?.nickname }}</strong><RouterLink v-if="session.user" :to="`/users/${session.user.id}`">查看我的主页<AccountIcon name="arrow" :size="14" /></RouterLink></div></div>
      <p class="account-nav-label">内容管理</p>
      <div class="account-center-tabs" role="tablist" aria-label="个人内容分类" aria-orientation="vertical">
        <button v-for="(tab, index) in tabs" :id="`library-tab-${tab.key}`" :key="tab.key" type="button" role="tab" :aria-selected="active === tab.key"
          :aria-controls="privateLists.includes(active) ? 'library-panel' : undefined" :tabindex="active === tab.key || (!tabs.some(t => t.key === active) && index === 0) ? 0 : -1"
          @click="select(tab.key)" @keydown="moveTab($event, index)"><AccountIcon :name="tab.icon" :size="17" />{{ sectionLabels[tab.key] }}</button>
      </div>
      <nav v-if="session.user?.permissions.includes('qa:ask')" class="account-nav-group" aria-label="我的问答">
        <RouterLink to="/qa?view=saved"><AccountIcon name="message" :size="17" />已保存回答</RouterLink>
      </nav>
      <button class="account-more-toggle" type="button" :aria-expanded="moreOpen" aria-controls="account-more-menu" @click="moreOpen = !moreOpen"><AccountIcon name="menu" :size="17" />更多管理入口</button>
      <div id="account-more-menu" class="account-center-tools" :class="{ 'is-open': moreOpen }">
        <nav class="account-nav-group" aria-label="社区事务">
          <p>社区事务</p>
          <RouterLink to="/account/reports"><AccountIcon name="file" :size="17" />我的举报</RouterLink>
          <RouterLink to="/account/community/risks"><AccountIcon name="check" :size="17" />我的提交检查</RouterLink>
          <RouterLink to="/account/community/cases"><AccountIcon name="message" :size="17" />我的社区案件</RouterLink>
        </nav>
        <nav v-for="group in groups" :key="group.label" class="account-nav-group" :aria-label="group.label"><p>{{ group.label }}</p>
          <RouterLink v-for="item in group.items" :key="item.key" :to="location(item.key)" :aria-current="active === item.key ? 'page' : undefined"><AccountIcon :name="item.icon" :size="17" />{{ item.label }}</RouterLink>
        </nav>
        <nav class="account-nav-group" aria-label="独立学习空间"><p>独立学习空间</p><RouterLink to="/personal-library"><AccountIcon name="book" :size="17" />个人知识库</RouterLink><RouterLink to="/learning"><AccountIcon name="calendar" :size="17" />学习与测验</RouterLink></nav>
      </div>
    </aside>
    <div class="account-center-body">
      <ScienceHistory v-if="active === 'history'" />
      <AccountContent v-if="privateLists.includes(active)" :key="session.user?.id" :can-publish="canPublish" external-navigation />
      <AccountSettingsView v-else-if="active === 'profile'" :key="`profile:${session.user?.id}`" embedded />
      <section v-else-if="active === 'qualification'" class="account-business-panel"><h1>贡献资格</h1><p class="account-panel-description">查看当前资格、申请记录与处理结果。</p><ContributionQualification :key="session.user?.id" /></section>
      <AccountCircles v-else-if="active === 'circles'" :key="session.user?.id" />
      <AccountPreferences v-else-if="active === 'security' || active === 'privacy'" :key="`${active}:${session.user?.id}`" :kind="active" />
    </div>
  </div>
  <p v-else role="status">正在前往用户主页…</p>
</template>
