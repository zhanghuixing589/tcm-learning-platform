<script setup lang="ts">
import { useAvatarSource } from "./useAvatarSource";
const props = defineProps<{
  nickname: string;
  url?: string | null;
  large?: boolean;
}>();
const { source, failed } = useAvatarSource(() => props.url);
</script>
<template>
  <span
    class="user-avatar"
    :class="{ 'user-avatar-large': large }"
    aria-hidden="true"
    ><img
      v-if="source && !failed"
      :src="source"
      alt=""
      @error="failed = true"
    /><span v-else>{{ Array.from(nickname || "学")[0] }}</span></span
  >
</template>
