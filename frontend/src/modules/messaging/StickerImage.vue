<script setup lang="ts">
import {ref,watch} from 'vue'
import {stickers} from './stickers'
const props=defineProps<{id:string;admin?:boolean;messageId?:string;alt?:string}>()
function broken(){failed.value=true;URL.revokeObjectURL(url.value);url.value=""}
const url=ref(''),failed=ref(false)
watch(()=>[props.id,props.messageId,props.admin],async(_,__,cleanup)=>{
  let live=true
  url.value=''
  failed.value=false
  cleanup(()=>{
    live=false
    if(url.value)URL.revokeObjectURL(url.value)
  })
  try {
    const blob=await stickers.image(props.id,!!props.admin,props.messageId)
    if(live)url.value=URL.createObjectURL(blob)
  } catch {if(live)failed.value=true}
},{immediate:true})
</script>
<template>
  <img v-if="url" class="sticker-image" :src="url" :alt="alt||'系统表情'" @error="broken">
  <small v-else>{{failed?'表情不可用':'加载中…'}}</small>
</template>
<style scoped>
.sticker-image{display:block;width:100%;max-width:112px;aspect-ratio:1;object-fit:contain}
</style>
