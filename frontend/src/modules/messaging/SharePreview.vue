<script setup lang="ts">
import {computed, ref, watch} from 'vue'
import UserAvatar from '../account/UserAvatar.vue'
import {herbImage} from '../knowledge/herbImages'
import {shareLabels,type ShareCard} from './directApi'

const props=defineProps<{card:ShareCard}>()
const broken=ref(false)
const cover=computed(()=>{
  const {targetType,title,cover}=props.card
  if(targetType==='HERB' && title) return herbImage({type:'HERB',canonicalName:title})?.src
  if(cover && /^(https?:\/\/|\/images\/|\/api\/v1\/users\/)/.test(cover)) return cover
})
watch(cover,()=>broken.value=false)
</script>
<template>
  <span v-if="card.targetType" class="share-preview">
    <UserAvatar v-if="card.targetType==='USER'" :nickname="card.title??''" :url="card.cover"/>
    <img v-else-if="cover && !broken" :src="cover" alt="" referrerpolicy="no-referrer" @error="broken=true">
    <span v-else class="stamp">{{shareLabels[card.targetType].slice(0,1)}}</span>
    <span><small>{{shareLabels[card.targetType]}} {{card.updated?' · 内容已更新':''}}</small>
      <strong>{{card.title}}</strong><small v-if="card.summary">{{card.summary}}</small></span>
  </span>
  <span v-else>该内容已失效</span>
</template>
<style scoped>
.share-preview{display:flex;gap:10px;align-items:center;text-align:left;white-space:normal;overflow-wrap:anywhere}
.share-preview>span:last-child{min-width:0}
img,.stamp{width:48px;height:48px;flex:none;object-fit:cover;border-radius:9px}
.stamp{display:grid;place-items:center;background:#e6efe7;color:#285843;font:600 21px serif}
strong,small{display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;line-height:1.5}
small{font-size:12px;opacity:.85}
</style>
