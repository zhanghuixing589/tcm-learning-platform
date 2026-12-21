<script setup lang="ts">
import { ref,onMounted,onBeforeUnmount } from 'vue'
import { errorMessage } from '../../shared/api/client'
import { directApi,type Conversation,type Manifest,type Outcome } from './directApi'
const props=defineProps<{ids:string[]}>()
const emit=defineEmits<{close:[];changed:[]}>()
const dialog=ref<HTMLDialogElement>(),targets=ref<Conversation[]>([]),chosen=ref<string[]>([])
const note=ref(''),busy=ref(false),error=ref(''),results=ref<Outcome[]>([])
const key=crypto.randomUUID(),manifest=ref<Manifest>()
let live=true
onBeforeUnmount(()=>{live=false})
async function load(){
  busy.value=true
  error.value=''
  try {
    targets.value=[]
    for(let page=1;live;page++){
      const items=await directApi.recent(page)
      targets.value.push(...items.filter(c=>c.active))
      if(items.length<30) break
    }
  } catch(e){error.value=errorMessage(e)}
  finally {busy.value=false}
}
onMounted(()=>{dialog.value?.showModal();void load()})
async function submit(){
  if(busy.value || !chosen.value.length) return
  busy.value=true
  error.value=''
  manifest.value??={messageIds:[...props.ids],conversationIds:[...chosen.value],note:note.value}
  try {
    results.value=await directApi.forward(manifest.value,key)
    if(live) emit('changed')
  } catch(e){error.value=errorMessage(e)}
  finally {busy.value=false}
}
</script>
<template>
  <dialog ref="dialog" class="dm-dialog" aria-label="逐条转发" @cancel.prevent="!busy && emit('close')">
    <header><h2>转发 {{ids.length}} 条消息</h2><button :disabled="busy" @click="emit('close')">关闭</button></header>
    <p>已选 {{chosen.length}} / 5 个会话</p>
    <fieldset :disabled="busy || !!manifest">
      <label v-for="c in targets" :key="c.id"><input type="checkbox" v-model="chosen" :value="c.id" :disabled="chosen.length>=5 && !chosen.includes(c.id)"> {{c.peer.nickname}}</label>
      <p v-if="!targets.length && !busy">暂无可选的正常会话</p>
      <textarea v-model="note" aria-label="转发附言" placeholder="附言（可选）" rows="2"/>
    </fieldset>
    <p v-if="error" role="alert" class="dm-error">{{error}}</p>
    <p v-for="r in results" :key="r.conversationId+'-'+r.sourceId">{{targets.find(t=>t.id===r.conversationId)?.peer.nickname}} · {{r.sourceId?'第 '+(ids.indexOf(r.sourceId)+1)+' 条':'附言'}} · {{r.success?'成功':r.error}}</p>
    <button v-if="error && !manifest" @click="load">重新加载</button>
    <button v-else-if="!results.length || results.some(r=>!r.success)" class="dm-primary" :disabled="busy || !chosen.length" @click="submit">{{busy?'处理中…':manifest?'重试失败项':'确认转发'}}</button>
  </dialog>
</template>
