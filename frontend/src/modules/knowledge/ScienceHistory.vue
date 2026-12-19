<script setup lang="ts">
import { readingLabel, readingLink, useRecentReading } from './recentReading'
const { records, failed, reload } = useRecentReading(50)
</script>
<template>
  <section v-if="records.length || failed" class="recent-books">
    <h2>最近阅读的科普资料</h2>
    <p v-if="failed">暂时无法读取进度。<button @click="reload">重试</button></p>
    <ul v-else>
      <li v-for="entry in records" :key="entry.revisionId">
        <RouterLink :to="readingLink(entry)">{{ readingLabel(entry) }}</RouterLink>
        <time v-if="entry.updatedAt" :datetime="entry.updatedAt">{{ new Date(entry.updatedAt).toLocaleString('zh-CN') }}</time>
      </li>
    </ul>
  </section>
</template>
<style scoped>
.recent-books { padding: 1rem; margin-bottom: 1rem; border-bottom: 1px solid var(--line); }
h2 { font-size: 1.1rem; margin: 0 0 .6rem; }
ul { padding: 0; margin: 0; max-height: 15rem; overflow: auto; }
li { display: flex; flex-wrap: wrap; gap: .25rem 1rem; justify-content: space-between; padding: .6rem 0; }
a { overflow-wrap: anywhere; color: var(--primary); }
time { font-size: .85rem; color: var(--muted); }
</style>
