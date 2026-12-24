<script setup lang="ts">
import {ref,onBeforeUnmount} from 'vue'
import {useRoute} from 'vue-router'
import {directApi,type Change} from './directApi'
import {useUpdates} from './realtime'
import {claim,quiet} from './alerts'

const props=defineProps<{actor:string}>()
const route=useRoute()
type Toast={key:string;title:string;body:string;path:string}
const items=ref<Toast[]>([])
const timers=new Map<string,number>()
const desktops=new Map<string,Notification>()
let live=true,lastSound=0,generation=0
const newest=new Map<string,string>()
let audio:AudioContext|undefined
function dismiss(key:string){
  items.value=items.value.filter(i=>i.key!==key)
  desktops.get(key)?.close()
  desktops.delete(key)
  window.clearTimeout(timers.get(key))
  timers.delete(key)
}
function sound(){
  if(Date.now()-lastSound<4000 || !window.AudioContext)return
  lastSound=Date.now()
  try{
    const ctx=audio??=new AudioContext()
    if(ctx.state!=='running')return
    const gain=ctx.createGain(),tone=ctx.createOscillator()
    gain.gain.setValueAtTime(0.035,ctx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.0001,ctx.currentTime+0.25)
    tone.frequency.value=660
    tone.connect(gain).connect(ctx.destination)
    tone.start()
    tone.stop(ctx.currentTime+0.26)
  }catch{/* Playback is optional. */}
}
function current(id:string){
  return !document.hidden && document.hasFocus() && route.params.conversationId===id
}
async function show(event:Change){
  const dm=event.type.startsWith('DM_'),id=event.objectId
  const key=(dm?'dm:':'notice:')+id
  const token=generation
  if(dm && current(id)){
    await claim(props.actor,event.eventId)
    return
  }
  const hint=await directApi.alert(event.eventId)
  if(!live || !hint.title || !hint.body || (dm && current(id)))return
  if(!document.hasFocus())await new Promise(resolve=>window.setTimeout(resolve,180))
  const settings=summary.value?.settings,o=settings?.options
  if(!live || generation!==token || newest.get(key)!==event.eventId || !o || (!hint.urgent && quiet(settings!)) || (dm && summary.value?.mutedThreads?.includes(id)))return
  const desktop=o.desktopEnabled && 'Notification' in window && Notification.permission==='granted'
  if(!await claim(props.actor,event.eventId) || !live || generation!==token ||
     newest.get(key)!==event.eventId || (dm && current(id)))return
  const path=dm?(event.type==='DM_REQUEST_NEW'?'/messages/requests':'/messages/chats/'+id):'/account/notifications'
  dismiss(key)
  if(o.toastEnabled && !document.hidden){
    if(items.value.length>=3)dismiss(items.value[0]!.key)
    items.value.push({key,path,title:hint.title,body:hint.body})
  }
  if(desktop && !document.hasFocus()){
    try{
      const n=new Notification(hint.title,{body:hint.body,tag:props.actor+key,silent:true})
      desktops.set(key,n)
      n.onclick=()=>{window.focus();dismiss(key)}
    }catch{/* Unsupported on some mobile browsers. */}
  }
  if(dm?o.dmSound:o.noticeSound)sound()
  timers.set(key,window.setTimeout(()=>dismiss(key),4000))
}
const {summary}=useUpdates(async changes=>{
  if(!changes || changes.some(e=>e.type==='SETTINGS_CHANGED' || e.type==='PERMISSION_CHANGED')){
    generation++
    newest.clear()
    for(const key of timers.keys())dismiss(key)
  }
  const latest=new Map<string,Change>()
  for(const e of changes??[]){
    if(['DM_NEW','DM_REQUEST_NEW','NOTIFICATION_NEW','NOTIFICATION_UPDATED'].includes(e.type))
      latest.set(e.objectType+e.objectId,e)
    else if(e.objectType==='CONVERSATION'){
      newest.delete('dm:'+e.objectId)
      latest.delete(e.objectType+e.objectId)
      dismiss('dm:'+e.objectId)
    }
  }
  for(const e of [...latest.values()].slice(-3)){
    const key=(e.type.startsWith('DM_')?'dm:':'notice:')+e.objectId
    newest.set(key,e.eventId)
    void show(e).catch(()=>{}).finally(()=>{
      if(newest.get(key)===e.eventId)newest.delete(key)
    })
  }
})
onBeforeUnmount(()=>{
  live=false
  for(const key of timers.keys())dismiss(key)
  void audio?.close()
})
</script>
<template>
  <aside v-if="items.length" aria-live="polite" class="message-toasts">
    <div v-for="item in items" :key="item.key">
      <RouterLink :to="item.path" @click="dismiss(item.key)"><strong>{{item.title}}</strong>{{item.body}}</RouterLink>
      <button aria-label="关闭提醒" @click="dismiss(item.key)">×</button>
    </div>
  </aside>
</template>
<style scoped>
.message-toasts { position:fixed; z-index:100; bottom:24px; right:16px; width:min(330px,calc(100vw - 32px)); display:grid; gap:10px }
.message-toasts div { display:flex; align-items:center; background:#fffef9; border:1px solid #c7d9ce; border-radius:14px; box-shadow:0 8px 26px #18392820 }
.message-toasts a { padding:14px 18px; overflow-wrap:anywhere; flex:1; color:#29483b; text-decoration:none }
.message-toasts strong { display:block; margin-bottom:4px }
.message-toasts button { background:none; border:none; color:#355647; font-size:20px; width:44px; height:44px; cursor:pointer }
</style>
