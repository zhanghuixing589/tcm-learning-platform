<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { destination, labels, search, type Results, type Scope } from "./search";

const route = useRoute();
const router = useRouter();
const q = computed(() => String(route.query.q || "").trim());
const scope = computed<Scope>(() => {
  const type = String(route.query.type);
  return Object.prototype.hasOwnProperty.call(labels, type) ? type as Scope : "ALL";
});
const page = computed(() => scope.value !== "ALL" && /^[1-9]\d{0,4}$|^100000$/.test(String(route.query.page))
  ? Number(route.query.page) : 1);
const data = ref<Results>();
const retry = ref(0);
const failed = ref(false);
const groups = computed(() => data.value?.groups.filter(g => g.results.total) ?? []);
const pages = computed(() => Math.ceil((data.value?.total ?? 0) / 12));

function link(type: Scope, next = 1) {
  return { path: "/search", query: { q: q.value, type: type === "ALL" ? undefined : type, page: next > 1 ? next : undefined } };
}

watch([q, scope, page, retry], async (_, __, cleanup) => {
  const controller = new AbortController();
  cleanup(() => controller.abort());
  data.value = undefined;
  failed.value = false;
  if (!q.value || q.value.length > 100) return;
  try {
    const result = await search(q.value, scope.value, page.value, controller.signal);
    if (controller.signal.aborted) return;
    data.value = result;
    if (page.value > Math.max(1, pages.value)) await router.replace(link(scope.value, Math.max(1, pages.value)));
  } catch {
    if (!controller.signal.aborted) failed.value = true;
  }
}, { immediate: true });
</script>

<template>
  <div class="search-page">
    <header><p>全站搜索</p><h1>{{ q ? '“' + q + '”' : '查找内容与用户' }}</h1>
      <span v-if="data" role="status">共 {{ data.total }} 条{{ scope === 'ALL' ? '' : labels[scope] }}结果</span>
    </header>
    <nav aria-label="搜索范围">
      <RouterLink v-for="(label, type) in labels" :key="type" :to="link(type)"
        :aria-current="scope === type ? 'page' : 'false'">{{ label }}</RouterLink>
    </nav>
    <p v-if="!q || q.length > 100" class="message">请在顶部搜索框输入 1 到 100 个字符。</p>
    <p v-else-if="failed" class="message" role="alert">搜索暂时不可用。<button @click="retry++">重新搜索</button></p>
    <p v-else-if="!data" class="message" role="status">正在搜索…</p>
    <div v-else-if="!data.total" class="message">
      <h2>没有找到相关{{ scope === 'ALL' ? '结果' : labels[scope] }}</h2>
      <RouterLink v-if="scope !== 'ALL'" :to="link('ALL')">在全站搜索这个关键词</RouterLink>
      <p v-else>试试更短的关键词，或检查名称是否准确。</p>
    </div>
    <template v-else>
      <section v-for="{ type, results } in groups" :key="type" :aria-label="labels[type]">
        <div class="group-heading">
          <h2>{{ labels[type] }} <small>{{ results.total }}</small></h2>
          <RouterLink v-if="scope === 'ALL' && results.total > results.items.length" :to="link(type)">查看全部{{ labels[type] }} →</RouterLink>
        </div>
        <RouterLink v-for="item in results.items" :key="item.id" class="hit" :to="destination(type,item)">
          <span v-if="type === 'USER'" class="initial" aria-hidden="true">{{ Array.from(item.title)[0] }}</span>
          <strong>{{ item.title }}</strong>
          <span v-if="item.subtitle && item.subtitle !== item.title">{{ item.subtitle }}</span>
          <span aria-hidden="true">→</span>
        </RouterLink>
      </section>
      <footer v-if="scope !== 'ALL' && pages > 1">
        <RouterLink v-if="page > 1" :to="link(scope,page-1)">上一页</RouterLink>
        第 {{ page }} / {{ pages }} 页
        <RouterLink v-if="page < pages" :to="link(scope,page+1)">下一页</RouterLink>
      </footer>
    </template>
  </div>
</template>

<style scoped>
.search-page { max-width: 960px; margin: 0 auto 64px; color: var(--ink); overflow-wrap: anywhere; }
header, .group-heading, .hit, footer, nav { display: flex; align-items: center; gap: 16px; }
header { flex-wrap: wrap; gap: 8px 20px; margin-bottom: 22px; }
header p { flex-basis: 100%; max-width: none; font-weight: 600; color: var(--primary); }
h1, h2, p { margin: 0; }
h1, h2 { font-family: var(--font-reading); }
h1 { font-size: clamp(24px, 4vw, 36px); }
h2 { font-size: 21px; }
header span, small, .hit span { font: 400 14px var(--font-body); color: var(--muted); }
header span, .group-heading a, .hit span:last-child { margin-left: auto; }
nav { gap: clamp(4px, 3vw, 36px); border-bottom: 1px solid var(--line); }
a { color: var(--primary); text-decoration: none; }
nav a { text-align: center; padding: 12px 4px; color: var(--muted); border-bottom: 3px solid transparent; }
nav a[aria-current="page"] { border-color: var(--primary); color: var(--primary); font-weight: 700; }
section { margin-top: 30px; border: 1px solid var(--line); background: var(--paper); border-radius: 12px; }
.group-heading, .hit { padding: 15px 22px; }
.group-heading { background: var(--primary-soft); border-radius: 12px 12px 0 0; color: var(--primary); }
.hit { border-top: 1px solid var(--line); color: var(--ink); }
.hit strong { font-weight: 500; }
.hit:hover, .hit:focus-visible { background: #f7faf4; color: var(--primary); }
.hit .initial { display: grid; place-items: center; flex: 0 0 34px; height: 34px; border-radius: 50%; background: var(--primary-soft); color: var(--primary); }
.message, .message p { max-width: none; text-align: center; line-height: 2; color: var(--muted); }
.message { padding: 64px 0; }
footer { justify-content: center; margin: 28px auto; }
@media (max-width: 600px) {
  nav { justify-content: space-between; gap: 0; }
  nav a { padding-inline: 2px; font-size: 14px; }
  .group-heading, .hit { padding: 14px; gap: 10px; }
  .hit span:not(:last-child,.initial) { max-width: 30%; }
}
</style>
