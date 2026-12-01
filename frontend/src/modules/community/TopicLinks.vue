<script setup lang="ts">
import type { TopicRef } from './topicApi';
import './topic-front.css';
defineProps<{ topics?: TopicRef[] }>();
</script>
<template><nav v-if="topics?.length" class="topic-chips topic-links" aria-label="内容话题"><RouterLink v-for="topic in topics" :key="topic.id" :to="'/community/topics/'+topic.id">#{{topic.name}}<small v-if="!topic.active"> · 已归档</small></RouterLink></nav></template>
