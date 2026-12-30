<script setup lang="ts">
import { ref, watch } from 'vue';
import { readPhoto, type PhotoTarget } from './herbPhotos';

const props=defineProps<{ item:PhotoTarget, imageId:string, thumbnail?:boolean, alt:string }>();
const src=ref(''), failed=ref(false);
watch(()=>[props.item.id,props.item.revisionId,props.imageId,props.thumbnail],async (_,__,cleanup)=>{
  let active=true;
  src.value='';
  failed.value=false;
  cleanup(()=>{
    active=false;
    if(src.value) URL.revokeObjectURL(src.value);
  });
  try {
    const blob=await readPhoto(props.item,props.imageId,!!props.thumbnail);
    if(active) src.value=URL.createObjectURL(blob);
  } catch { if(active) failed.value=true; }
},{immediate:true});
</script>
<template>
  <img v-if="src && !failed" :src="src" :alt="alt" @error="failed=true" />
  <span v-else role="status">{{failed?'图片暂不可用':'图片加载中…'}}</span>
</template>
