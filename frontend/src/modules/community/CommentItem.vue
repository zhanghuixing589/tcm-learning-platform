<script setup lang="ts">
import UserAvatar from "../account/UserAvatar.vue";
import { formatDate } from "../account/personalCenter";
import type { Comment } from "./types";
import { ref, watch } from 'vue';
import ReportDialog from './ReportDialog.vue';
const reporting = ref(false), reportMessage = ref('');

const props = defineProps<{ item: Comment; busy: boolean; writable: boolean }>();
watch(() => [props.item.id, props.item.revisionId, props.item.displayState], () => { reporting.value = false; reportMessage.value = ''; });
defineEmits<{ reply: [item: Comment]; edit: [item: Comment]; remove: [item: Comment] }>();
</script>

<template>
  <article class="community-comment">
    <template v-if="item.displayState === 'VISIBLE' && item.author">
      <div class="community-meta">
        <RouterLink :to="'/users/' + item.author.id" :aria-label="`查看${item.author.nickname}的主页`"><UserAvatar :nickname="item.author.nickname" :url="item.author.avatarUrl" /></RouterLink>
        <RouterLink :to="'/users/' + item.author.id">{{ item.author.nickname }}</RouterLink>
        <time v-if="item.createdAt" :datetime="item.createdAt">{{ formatDate(item.createdAt) }}</time>
        <span v-if="item.editedAt">已编辑</span>
      </div>
      <p class="community-literal">{{ item.body }}</p>
    </template>
    <p v-else class="muted">{{ item.displayState === 'DELETED' ? '评论已删除' : '评论暂不可查看' }}</p>
    <div class="community-actions community-comment-actions">
      <button v-if="item.displayState === 'VISIBLE' && item.revisionId" type="button" :disabled="busy" @click="reporting = true">举报评论</button>
      <template v-if="writable && item.displayState === 'VISIBLE'">
        <button v-if="item.capabilities.canReply" type="button" :disabled="busy" @click="$emit('reply', item)">回复</button>
        <button v-if="item.capabilities.canEdit" type="button" :disabled="busy" @click="$emit('edit', item)">编辑</button>
      </template>
      <button v-if="item.displayState !== 'DELETED' && item.capabilities.canDelete" type="button" :disabled="busy" @click="$emit('remove', item)">删除评论</button>
    </div>
    <p v-if="reportMessage" role="status">{{ reportMessage }}</p>
    <ReportDialog v-if="reporting && item.revisionId && item.displayState === 'VISIBLE'" :key="item.id + ':' + item.revisionId" :target="{targetKind:'COMMENT',targetId:item.id,observedRevisionId:item.revisionId}" @close="reporting = false" @submitted="reporting = false; reportMessage = '举报已受理。'" />
  </article>
</template>
