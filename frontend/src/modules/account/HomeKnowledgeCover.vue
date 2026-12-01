<script setup lang="ts">
import { ref, watch } from 'vue';
import type { HomeCover } from './homeCovers';
import ContentGlyph from '../../app/ui/ContentGlyph.vue';
const props = defineProps<{ cover: HomeCover; kind: string }>();
const failed = ref(false);
watch(() => props.cover.src, () => { failed.value = false; });
</script>
<template>
  <div class="home-entry-art" :class="{ 'home-entry-art-failed': failed }">
    <img v-if="!failed" :src="cover.src" :alt="cover.alt" loading="lazy" width="640" height="400" @error="failed = true" />
    <span v-if="!failed" class="home-cover-label">{{ cover.label }}</span>
    <ContentGlyph :kind="kind" />
    <small v-if="failed" class="home-cover-unavailable">图片暂不可用</small>
  </div>
</template>
