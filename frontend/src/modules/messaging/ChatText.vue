<script setup lang="ts">
import { computed } from 'vue'
const props=defineProps<{text:string}>()
const spans=computed(()=>props.text.split(/(https?:\/\/[^\s<>"'，。！？、；（）]+)/ig).map((text,i)=>{
  if(i%2) {
    try {
      const url=new URL(text)
      if(['https:','http:'].includes(url.protocol) && !url.username && !url.password) return {text,url}
    } catch { /* invalid links remain text */ }
  }
  return {text,url:null}
}))
function visit(url:URL) {
  if(window.confirm('即将访问站外域名 '+url.host+'，请注意隐私和诈骗风险。继续打开？'))
    window.open(url.href,'_blank','noopener,noreferrer')
}
</script>
<template><template v-for="(s,i) in spans" :key="i"><button v-if="s.url" class="dm-link" @click="visit(s.url)">{{s.url.host}} ↗ 站外链接</button><template v-else>{{s.text}}</template></template></template>
