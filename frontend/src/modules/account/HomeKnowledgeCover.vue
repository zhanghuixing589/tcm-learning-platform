<script setup lang="ts">
import { ref, watch } from 'vue';
import type { HomeCover } from './homeCovers';
import HerbPhoto from '../knowledge/HerbPhoto.vue';
import type { KnowledgeSummary } from '../knowledge/api';
import ContentGlyph from '../../app/ui/ContentGlyph.vue';
const props = defineProps<{ cover: HomeCover; kind: string; item?: KnowledgeSummary }>();
const failed = ref(false);
watch(() => props.cover.src, () => { failed.value = false; });
</script>
<template>
  <div class="home-entry-art" :class="{ 'home-entry-art-failed': failed }">
    <template v-if="kind==='HERB' && item?.imageIds?.[0]">
      <HerbPhoto :item="item" :image-id="item.imageIds[0]" thumbnail :alt="item.canonicalName+'药材封面'" />
      <span class="home-cover-label">药材图片</span>
    </template>
    <template v-else>
    <img v-if="!failed"  :src="cover.src" :alt="cover.alt" loading="lazy" width="640" height="400" @error="failed = true" />
    <span v-if="!failed" class="home-cover-label">{{ cover.label }}</span>
    </template>
    <ContentGlyph :kind="kind" />
    <small v-if="failed" class="home-cover-unavailable">图片暂不可用</small>
  </div>
</template>
