<script setup lang="ts">
import { ref } from "vue";
import { useRouter } from "vue-router";
import { useSessionStore } from "../../shared/stores/session";
import ContentGlyph from "../../app/ui/ContentGlyph.vue";
import AccountIcon from "./AccountIcon.vue";
import { useRecentReading, readingLink, readingLabel } from '../knowledge/recentReading';
import HomeContent from "./HomeContent.vue";
import "./home.css";
import "./home-design.css";
const router = useRouter(), session = useSessionStore();
const { records } = useRecentReading(1);
const query = ref("");
function search() {
  void router.push({ path: "/knowledge", query: query.value.trim() ? { q: query.value.trim() } : {} });
}
const paths = [
  { kind: "HERB", label: "中药材知识", title: "认识一味本草", text: "从名称、药性到来源，建立清晰的知识脉络。", to: "/knowledge?type=HERB" },
  { kind: "FORMULA", label: "方剂知识", title: "读懂一张方剂", text: "对照组成与出处，理解方剂之间的联系。", to: "/knowledge?type=FORMULA" },
  { kind: "CONCEPT", label: "中医概念", title: "理解一个概念", text: "从基本概念出发，逐步梳理中医知识。", to: "/knowledge?type=CONCEPT" },
  { kind: "POST", label: "科普社区", title: "交流一种见解", text: "在有据可循的讨论中，让理解更进一步。", to: "/community" },
];
</script>
<template>
  <div class="home-page home-design-v3">
    <section class="home-hero" aria-labelledby="home-title">
      <div class="hero-copy">
        <h1 id="home-title">探索中医，认识本草</h1>
        <p class="hero-lead">从中医基础理论到本草经典，发现感兴趣的知识</p>
        <form class="home-search" role="search" aria-label="知识搜索" @submit.prevent="search">
          <label class="home-search-label" for="home-knowledge-query">搜索知识</label>
          <div class="home-search-control"><input id="home-knowledge-query" v-model="query" type="search" maxlength="100" placeholder="搜索中药材、方剂、中医知识…" /><button type="submit" aria-label="搜索"><AccountIcon name="search" /></button></div>
        </form>
        <nav class="hero-topics" aria-label="知识分类"><span>探索：</span><RouterLink to="/knowledge?type=HERB">中药材</RouterLink><RouterLink to="/knowledge?type=FORMULA">方剂</RouterLink><RouterLink to="/knowledge?type=CONCEPT">中医概念</RouterLink><RouterLink to="/knowledge?type=MERIDIAN">经络</RouterLink></nav>
      </div>
      <img class="home-hero-art" src="/images/home-herbal-landscape.webp" alt="水墨远山、草本枝叶、古籍与研钵的原创本草意象插画" fetchpriority="high" width="2172" height="724" />
    </section>
    <nav class="home-shortcuts" aria-label="快捷入口">
      <RouterLink to="/knowledge"><AccountIcon name="book" :size="28" /><span><strong>知识百科</strong><small>学习中医药核心知识</small></span></RouterLink>
      <RouterLink to="/knowledge?type=FORMULA"><AccountIcon name="file" :size="28" /><span><strong>方剂与经典</strong><small>理解组成，追溯来源</small></span></RouterLink>
      <RouterLink to="/community"><AccountIcon name="users" :size="28" /><span><strong>科普社区</strong><small>交流见解，分享所学</small></span></RouterLink>
      <RouterLink to="/qa"><AccountIcon name="search" :size="28" /><span><strong>AI 问答</strong><small>提问、识方与查阅出处</small></span></RouterLink>
    </nav>
    <HomeContent>
      <template #sidebar>
        <aside class="home-sidebar" aria-label="我的学习">
          <section class="home-panel home-learning"><h2>我的学习</h2><div class="home-study-intro"><AccountIcon name="book" :size="30" /><div><strong>{{ session.user ? '欢迎回来，' + session.user.nickname : '开启你的本草之旅' }}</strong><p>{{ session.user ? records[0] ? readingLabel(records[0]) : '从收藏与阅读记录，继续探索。' : '登录后收藏知识，记录阅读足迹。' }}</p></div></div><RouterLink class="home-start-learning" :to="session.user ? records[0] ? readingLink(records[0]) : '/science' : '/login?redirect=/account'">{{ session.user ? records[0] ? '继续阅读' : '前往科普中心' : '登录，开始学习' }} <AccountIcon name="arrow" :size="16" /></RouterLink><RouterLink :to="session.user ? '/account?section=bookmarks' : '/login?redirect=/account?section=bookmarks'"><AccountIcon name="bookmark" />我的收藏<AccountIcon name="arrow" :size="16" /></RouterLink><RouterLink :to="session.user ? '/account?section=history' : '/login?redirect=/account?section=history'"><AccountIcon name="clock" />浏览历史<AccountIcon name="arrow" :size="16" /></RouterLink><div class="home-upcoming-row"><AccountIcon name="file" />个人知识库<span>尚未开放</span></div><RouterLink to="/learning"><AccountIcon name="check" />阅读自测<AccountIcon name="arrow" :size="16" /></RouterLink></section>
          <section class="home-panel home-paths"><h2>循着兴趣学本草</h2><nav aria-label="学习入口"><RouterLink v-for="path in paths" :key="path.kind" :to="path.to" class="learning-path"><ContentGlyph :kind="path.kind" /><span><strong>{{ path.title }}</strong><small>{{ path.label }}</small></span><AccountIcon name="arrow" :size="16" /></RouterLink></nav></section>
        </aside>
      </template>
    </HomeContent>
    <section class="home-future" aria-labelledby="future-title"><h2 id="future-title">更多学习方式，正在生长</h2><p>个人知识库 <span>尚未开放</span></p></section>
  </div>
</template>
