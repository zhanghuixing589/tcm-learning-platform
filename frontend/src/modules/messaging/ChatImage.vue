<script setup lang="ts">
import { ref, watch } from 'vue'
import { directApi } from './directApi'

const props=defineProps<{id:string}>()
const url=ref(''), failed=ref(false), dialog=ref<HTMLDialogElement>(), attempt=ref(0)
watch([()=>props.id,attempt],async([id],_,cleanup)=>{
  let active=true
  cleanup(()=>{
    active=false
    dialog.value?.close()
    if(url.value) URL.revokeObjectURL(url.value)
    url.value=''
  })
  failed.value=false
  try {
    const blob=await directApi.image(id)
    if(active) url.value=URL.createObjectURL(blob)
  } catch { if(active) failed.value=true }
},{immediate:true})
</script>
<template>
  <button v-if="failed" @click="attempt++">图片不可用，重试</button>
  <button v-else-if="url" class="dm-photo" @click="dialog?.showModal()"><img :src="url" alt="查看图片"></button>
  <small v-else>正在读取图片…</small>
  <dialog ref="dialog" class="dm-dialog dm-viewer" aria-label="查看图片">
    <template v-if="url">
      <img :src="url" alt="私信图片">
      <a :href="url" download="聊天图片">保存图片</a>
      <button @click="dialog?.close()">关闭</button>
    </template>
  </dialog>
</template>
