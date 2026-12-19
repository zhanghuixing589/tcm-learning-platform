<script setup lang="ts">
import type { Outline } from "./readerApi";
defineProps<{ items: Outline[]; activeUnit?: number }>();
defineEmits<{ choose: [unitNo: number, localId?: string] }>();
</script>
<template>
  <ul class="reader-outline">
    <li v-for="(item, index) in items" :key="index">
      <button :aria-current="activeUnit != null && activeUnit === item.unitNo ? 'location' : undefined" @click="$emit('choose', item.unitNo, item.localId)">
        {{ item.title }}</button
      ><ReaderOutline
        v-if="item.children?.length"
        :items="item.children" :active-unit="activeUnit"
        @choose="(n, l) => $emit('choose', n, l)"
      />
    </li>
  </ul>
</template>
