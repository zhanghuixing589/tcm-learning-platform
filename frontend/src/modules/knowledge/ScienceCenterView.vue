<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AccountIcon from '../account/AccountIcon.vue';
import { scienceApi, type ScienceResource } from './scienceApi';
const kindLabels: Record<string,string> = { BOOK: '书籍', DOCUMENT: '资料' };
import './science-center.css';
import { useRecentReading } from './recentReading';
const { records } = useRecentReading(50);
function hasProgress(item:ScienceResource) {
  return records.value.some(r=>r.id===item.id && r.revisionId===item.revisionId);
}

const route = useRoute(), router = useRouter();
type Kind = '' | 'books' | 'documents';
const kind = computed<Kind>(() => ['books', 'documents'].includes(String(route.query.kind)) ? route.query.kind as Kind : '');
const query = computed(() => String(route.query.q || '').trim().slice(0, 100));
const currentPage = computed(() => /^[1-9]\d*$/.test(String(route.query.page)) ? Math.min(Number(route.query.page), 100000) : 1);
const draftQuery = ref(''), items = ref<ScienceResource[]>([]), total = ref(0), pending = ref(false), failed = ref(false);
const pageSize = 12;
const pages = computed(() => Math.max(1, Math.ceil(total.value / pageSize)));
const heading = computed(() => kind.value === 'books' ? '经典书籍' : kind.value === 'documents' ? '科普文档' : '全部资源');
const searchScope = computed(() => kind.value === 'books' ? '在经典书籍中搜书名' : kind.value === 'documents' ? '在科普文档中搜标题' : '在科普中心搜书名、文档标题');
let epoch = 0;
function selection(next: Kind = kind.value, q = query.value, page = 1) {
 return { path: '/science', query: { ...(next ? { kind: next } : {}), ...(q ? { q } : {}), ...(page > 1 ? { page: String(page) } : {}) } };
}
function search() { void router.push(selection(kind.value, draftQuery.value.trim())); }
function reset() { void router.push(selection('', '')); }
function canRead(item: ScienceResource) { return item.access?.read && item.processingState === 'SUCCEEDED'; }
async function load() {
 const ticket = ++epoch;
 pending.value = true; failed.value = false; items.value = [];
 try {
  const result = await scienceApi.catalog({ page: currentPage.value, pageSize, q: query.value || undefined, kind: kind.value === 'books' ? 'BOOK' : kind.value === 'documents' ? 'DOCUMENT' : undefined });
  if (ticket !== epoch) return;
  total.value = result.total;
  const lastPage = Math.max(1, Math.ceil(result.total / pageSize));
  if (currentPage.value > lastPage) { await router.replace(selection(kind.value, query.value, lastPage)); return; }
  items.value = result.items;
 } catch { if (ticket === epoch) failed.value = true; }
 finally { if (ticket === epoch) pending.value = false; }
}
watch(() => route.fullPath, () => {
 draftQuery.value = query.value;
 const next = selection(kind.value, query.value, currentPage.value);
 if (JSON.stringify(route.query) !== JSON.stringify(next.query)) {
  // Query ordering is irrelevant; compare values before canonicalizing old links.
  const keys = new Set([...Object.keys(route.query), ...Object.keys(next.query)]);
  if ([...keys].some(key => route.query[key] !== (next.query as Record<string, string>)[key])) {
   ++epoch; void router.replace(next); return;
  }
 }
 void load();
}, { immediate: true });
onBeforeUnmount(() => { ++epoch; });
</script>

<template>
 <div class="science-center">
  <aside class="science-sidebar">
   <h2><AccountIcon name="book" />科普中心</h2>
   <nav class="science-side-nav" aria-label="科普资源分类">
    <RouterLink :to="selection('')" :aria-current="!kind ? 'page' : undefined"><AccountIcon name="menu" />全部资源</RouterLink>
    <RouterLink :to="selection('books')" :aria-current="kind === 'books' ? 'page' : undefined"><AccountIcon name="book" />经典书籍</RouterLink>
    <RouterLink :to="selection('documents')" :aria-current="kind === 'documents' ? 'page' : undefined"><AccountIcon name="file" />科普文档</RouterLink>
   </nav>
   <div class="science-sidebar-note"><span aria-hidden="true">一卷在手<br />本草有知</span><p>从一页原文开始，<br />慢慢读懂中医。</p></div>
  </aside>
  <div class="science-main">
   <header class="science-hero">
    <div><h1>科普中心</h1><p>诵读经典 · 走近本草 · 深入了解中医文化</p></div>
    <img src="/images/botanical-chrysanthemum.webp" alt="" width="1024" height="1536" fetchpriority="high" />
   </header>
   <nav class="science-shortcuts" aria-label="科普阅读入口">
    <RouterLink :to="selection('books')" :class="{ selected: kind === 'books' }"><span class="science-shortcut-icon"><AccountIcon name="book" :size="26" /></span><span><strong>经典书籍</strong><small>走近经典，循文寻知</small></span><span class="science-shortcut-arrow" aria-hidden="true">↗</span></RouterLink>
    <RouterLink :to="selection('documents')" :class="{ selected: kind === 'documents' }"><span class="science-shortcut-icon"><AccountIcon name="file" :size="26" /></span><span><strong>科普文档</strong><small>论文、网页与参考资料</small></span><span class="science-shortcut-arrow" aria-hidden="true">↗</span></RouterLink>
   </nav>
   <section class="science-catalog" aria-labelledby="science-catalog-title" :aria-busy="pending">
    <div class="science-catalog-top"><div class="science-catalog-heading"><h2 id="science-catalog-title">{{ heading }}</h2><span>最新入库</span></div><span v-if="!pending && !failed" class="science-result-count">共 {{ total }} 项资料</span></div>
    <form class="science-search" role="search" aria-label="搜索科普资料" @submit.prevent="search"><label class="sr-only" for="science-query">{{ searchScope }}</label><AccountIcon name="search" :size="19" /><input id="science-query" v-model="draftQuery" type="search" maxlength="100" :placeholder="searchScope" /><button type="submit">搜索</button></form>
    <div v-if="pending" class="science-state" role="status"><AccountIcon name="book" :size="30" /><p>正在整理书架…</p></div>
    <div v-else-if="failed" class="science-state"><p role="alert">资料暂时未能加载，请稍后重试。</p><button type="button" data-retry @click="load">重新加载</button></div>
    <div v-else-if="!items.length" class="science-state"><AccountIcon name="book" :size="36" /><h3>{{ query || kind ? '没有找到匹配的资料' : '书架正在整理中' }}</h3><p>{{ query || kind ? '试试其他标题，或查看全部资源。' : '经审核的书籍和资料将在这里与你相见。' }}</p><button v-if="query || kind" type="button" data-reset @click="reset">查看全部资源</button></div>
    <div v-else class="science-resource-grid">
     <article v-for="item in items" :key="item.id" class="science-resource-card">
      <RouterLink :to="'/science/resources/' + item.id + '?revisionId=' + item.revisionId" class="science-bookplate" :data-kind="item.catalogKind" tabindex="-1" aria-hidden="true"><img v-if="item.catalogConfig?.decorativeCoverUrl" class="science-decorative-cover" :src="String(item.catalogConfig.decorativeCoverUrl)" alt="" loading="lazy"><template v-else><span class="science-bookplate-type">{{ kindLabels[item.catalogKind] || '资料' }} · 书目</span><span class="science-bookplate-title">{{ item.title }}</span><span class="science-bookplate-author">{{ item.metadata?.author || '作者未注明' }}</span><AccountIcon :name="item.catalogKind === 'BOOK' ? 'book' : 'file'" :size="78" /></template></RouterLink>
      <div class="science-card-content"><h3><RouterLink :to="'/science/resources/' + item.id + '?revisionId=' + item.revisionId">{{ item.title }}</RouterLink></h3><p class="science-card-author">{{ item.metadata?.author || '作者未注明' }}<span v-if="item.metadata?.publicationYear"> · {{ item.metadata?.publicationYear }}</span></p><div class="science-card-bottom"><span>{{ kindLabels[item.catalogKind] || '资料' }}</span><RouterLink v-if="canRead(item)" :to="'/science/resources/' + item.id + '?revisionId=' + item.revisionId + '&read=1'" :aria-label="(hasProgress(item) ? '继续阅读：' : '阅读：') + item.title">{{ hasProgress(item) ? '继续阅读' : '开始阅读' }} <span aria-hidden="true">→</span></RouterLink><RouterLink v-else :to="'/science/resources/' + item.id + '?revisionId=' + item.revisionId" :aria-label="'查看书目：' + item.title">查看书目 <span aria-hidden="true">→</span></RouterLink></div></div>
     </article>
    </div>
    <nav v-if="!pending && !failed && total > pageSize" class="science-pagination" aria-label="科普资料分页"><button type="button" aria-label="上一页资料" :disabled="currentPage <= 1" @click="router.push(selection(kind, query, currentPage - 1))">上一页</button><span>第 {{ currentPage }} / {{ pages }} 页</span><button type="button" aria-label="下一页资料" :disabled="currentPage >= pages" @click="router.push(selection(kind, query, currentPage + 1))">下一页</button></nav>
    <p class="science-catalog-note">书目排版为资料导览；原文阅读以资料的实际授权为准。</p>
   </section>
  </div>
 </div>
</template>
