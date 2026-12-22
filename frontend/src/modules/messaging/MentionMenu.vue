<script setup lang="ts">
import {ref,onBeforeUnmount,onMounted,nextTick,watch} from 'vue'
import {api,errorMessage} from '../../shared/api/client'
import type {Envelope} from '../../shared/api/types'
import UserAvatar from '../account/UserAvatar.vue'
import type {Candidate,Mark} from './mentions'

const props=defineProps<{inputId:string;max:number;marks:Mark[]}>()
const emit=defineEmits<{'update:marks':[marks:Mark[]]}>()
const rows=ref<Candidate[]>([]),message=ref(''),open=ref(false),selected=ref(0)
let epoch=0,timer=0,start=0,end=0,original=''
function close(){
  ++epoch
  clearTimeout(timer)
  open.value=false
  rows.value=[]
  message.value=''
}
function input(){return document.getElementById(props.inputId) as HTMLTextAreaElement|null}
function search(event:Event){
  const el=input()
  if(!el || event.target!==el || (event as InputEvent).isComposing)return
  close()
  original=el.value
  end=el.selectionStart
  const match=original.slice(0,end).match(/@([^@\s]{0,32})$/u)
  if(!match)return
  start=end-match[0].length
  open.value=true
  selected.value=0
  const ticket=epoch
  message.value='正在查找…'
  timer=window.setTimeout(async()=>{
    try{
      const response=await api.http.get<Envelope<Candidate[]>>('/me/mentions',{params:{q:match[1]}})
      if(ticket!==epoch)return
      rows.value=response.data.data
      message.value=rows.value.length?'':'没有可提及的用户'
    }catch(e){if(ticket===epoch)message.value=errorMessage(e)}
  },160)
}
async function choose(user:Candidate){
  const el=input()
  if(!el || el.value!==original || el.readOnly || el.disabled)return close()
  if(new Set([...props.marks.map(m=>m.userId),user.id]).size>props.max){
    message.value='最多提及 '+props.max+' 人'
    return
  }
  const token='@'+user.nickname
  close()
  el.setRangeText(token+' ',start,end,'end')
  el.dispatchEvent(new Event('input',{bubbles:true}))
  await nextTick()
  emit('update:marks',[...props.marks,{userId:user.id,start,end:start+token.length}])
  el.focus()
}
function key(event:KeyboardEvent){
  if(!open.value || event.target!==input() || event.isComposing)return
  if(event.key==='Escape'){event.preventDefault();close();return}
  if(!rows.value.length)return
  if(event.key==='Enter'){event.preventDefault();void choose(rows.value[selected.value]);return}
  if(event.key==='ArrowDown'||event.key==='ArrowUp'){
    event.preventDefault()
    selected.value=(selected.value+(event.key==='ArrowDown'?1:-1)+rows.value.length)%rows.value.length
    void nextTick(()=>document.getElementById(props.inputId+'-candidate-'+selected.value)?.scrollIntoView?.({block:'nearest'}))
  }
}
const root=ref<HTMLElement>()
function outside(e:Event){if(e.target!==input() && !root.value?.contains(e.target as Node))close()}
watch(()=>props.inputId,close)
onMounted(()=>{
  document.addEventListener('input',search)
  document.addEventListener('compositionend',search)
  document.addEventListener('keydown',key,true)
  document.addEventListener('pointerdown',outside)
})
onBeforeUnmount(()=>{
  close()
  document.removeEventListener('input',search)
  document.removeEventListener('compositionend',search)
  document.removeEventListener('keydown',key,true)
  document.removeEventListener('pointerdown',outside)
})
</script>
<template>
  <div ref="root" class="mention-picker">
    <small>输入 @ 选择用户 · 已提及 {{new Set(marks.map(m=>m.userId)).size}} / {{max}} 人</small>
    <div v-if="open" class="mention-list" aria-label="可提及的用户">
      <span role="status">{{message}}</span>
      <button v-for="(user,index) in rows" :key="user.id" :id="inputId+'-candidate-'+index" type="button"
        :class="{current:selected===index}" @click="choose(user)">
        <UserAvatar :nickname="user.nickname" :url="user.avatarUrl"/>{{user.nickname}} <small>UID {{user.id}}</small>
      </button>
    </div>
  </div>
</template>
<style scoped>
.mention-picker{color:var(--muted);position:relative;font-size:14px}
.mention-list{border:1px solid var(--line);background:var(--paper);border-radius:10px;padding:6px;max-height:210px;overflow:auto}
.mention-list button{display:flex;width:100%;align-items:center;gap:10px;background:transparent;border:0;padding:7px;color:var(--ink);cursor:pointer}
.mention-list .current,.mention-list button:hover{background:#e8f3eb;color:#215740}
</style>
