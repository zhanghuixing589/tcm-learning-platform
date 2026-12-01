<script setup lang="ts">
import type { SectionGroup } from './api';
defineProps<{ groups: SectionGroup[]; pending?: boolean; failed?: boolean }>();
</script>

<template>
 <section class="community-topics" aria-labelledby="community-topics-title">
  <h2 id="community-topics-title">分区概览 <span>按发布目的划分</span></h2>
  <p v-if="pending" class="community-topics-state" role="status">正在读取分区…</p>
  <p v-else-if="failed" class="community-topics-state">分区暂未加载，请在分区导航重试。</p>
  <p v-else-if="!groups.length" class="community-topics-state">暂无可浏览分区。</p>
  <template v-else>
   <ul><li v-for="{section} in groups.slice(0, 5)" :key="section.id"><RouterLink class="community-topic-link" :to="'/community/sections/' + section.id"><span class="community-topic-symbol" aria-hidden="true">·</span><span class="community-topic-name">{{ section.name }}</span><small>{{ section.memberCount }} 位成员</small></RouterLink></li></ul>
   <a class="community-topics-all" href="#community-sections">浏览全部分区</a>
  </template>
 </section>
</template>
