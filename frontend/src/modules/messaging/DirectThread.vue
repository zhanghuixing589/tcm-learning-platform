<script setup lang="ts">
import { computed, watch, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { errorMessage } from '../../shared/api/client'
import UserAvatar from '../account/UserAvatar.vue'
import { directApi, type History } from './directApi'

import { useUpdates } from './realtime'

const props = defineProps<{id:string;actor:string}>()
const emit = defineEmits<{changed:[]}>()
const history = ref<History|null>(null), list = ref<HTMLElement>()
const composer = ref<HTMLTextAreaElement>()
const busy = ref(false), error = ref(''), draft = ref(''), sent = ref(false)
const thread = computed(()=>history.value?.conversation)
const request = computed(()=>thread.value?.action==='REQUEST' || thread.value?.action==='REQUEST_AGAIN')
const limit = computed(()=>request.value ? 200 : 2000)
const length = computed(()=>Array.from(draft.value.trim()).length)
const date = new Intl.DateTimeFormat('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'})
let live = true, retry: { key:string; body:string } | undefined
let observer:IntersectionObserver|undefined, timer=0
const pending=new Set<string>(), seen=new Set<string>()
const {summary,refresh}=useUpdates(async changes=>{
  if(changes && !changes.some(c=>c.type==='PERMISSION_CHANGED'||c.type==='SETTINGS_CHANGED'||
     (c.objectId===props.id && c.type!=='SELF_READ_SYNC' && c.objectType==='CONVERSATION'))) return
  if(busy.value) throw new Error('retry')
  await read(false,true)
})
const manual=computed(()=>summary.value?.manualUnread.includes(props.id)??false)
async function toggle() {
  await directApi.read(props.id,{manualUnread:!manual.value})
  refresh()
}
async function flush() {
  if(!live || !pending.size) return
  const batch=[...pending].slice(0,100)
  batch.forEach(seq=>{pending.delete(seq);seen.add(seq)})
  try {
    await directApi.read(props.id,{visibleRanges:batch.map(seq=>({from:seq,to:seq}))})
    if(live) refresh()
  } catch { batch.forEach(seq=>seen.delete(seq)) }
  if(live && pending.size) timer=window.setTimeout(flush,100)
}
function observe() {
  observer?.disconnect()
  if(!positioned || !list.value || !live || document.hidden || !document.hasFocus() || !window.IntersectionObserver ||
     !summary.value?.conversations[props.id]) return
  observer=new IntersectionObserver(entries=>{
    if(document.hidden || !document.hasFocus() || !live) return
    for(const entry of entries) {
      const seq=(entry.target as HTMLElement).dataset.seq
      if(seq && entry.isIntersecting && entry.intersectionRect.height>0 && !seen.has(seq)) pending.add(seq)
    }
    if(pending.size) {clearTimeout(timer);timer=window.setTimeout(flush,120)}
  },{root:list.value})
  list.value.querySelectorAll('article[data-seq]').forEach(el=>observer!.observe(el))
}
onMounted(()=>{
  window.addEventListener('focus',observe)
  document.addEventListener('visibilitychange',observe)
})
onBeforeUnmount(()=>{
  live=false
  clearTimeout(timer)
  observer?.disconnect()
  window.removeEventListener('focus',observe)
  document.removeEventListener('visibilitychange',observe)
})

let generation=0, positioned=false
async function read(older=false,background=false) {
  const current=++generation
  const stay=background && list.value && list.value.scrollHeight-list.value.clientHeight-list.value.scrollTop>48
  const prev=history.value, height=list.value?.scrollHeight ?? 0
  const next=await directApi.history(props.id,older ? prev?.nextBeforeSeq ?? undefined : undefined)
  if (!live || generation!==current) return
  const first=summary.value?.conversations[props.id]?.firstSeq
  const anchor=!positioned && first ? first : background ? prev?.items[0]?.seqNo : undefined
  while(!older && anchor && next.nextBeforeSeq && BigInt(next.nextBeforeSeq)>BigInt(anchor)) {
    const extra=await directApi.history(props.id,next.nextBeforeSeq)
    if(!live || generation!==current) return
    next.items.unshift(...extra.items)
    next.nextBeforeSeq=extra.nextBeforeSeq
    next.hasMore=extra.hasMore
  }
  if (older && prev) next.items.push(...prev.items)
  history.value=next
  await nextTick()
  if(!list.value || generation!==current) return
  const unread=first && !positioned && list.value.querySelector<HTMLElement>('article[data-seq="'+first+'"]')
  if(unread) list.value.scrollTop+=unread.getBoundingClientRect().top-list.value.getBoundingClientRect().top
  else if(!stay) list.value.scrollTop=older ? list.value.scrollHeight-height+list.value.scrollTop : list.value.scrollHeight
  if(summary.value) positioned=true
  observe()
}
async function perform(operation:()=>Promise<void>) {
  if (busy.value) return
  busy.value=true
  error.value=''
  try { await operation() }
  catch(e) {
    if (!live) return
    const wait = isAxiosError(e) && e.response?.headers['retry-after']
    error.value=(sent.value ? '消息已发送，刷新失败。' : '')+errorMessage(e)+(wait ? ' 请在 '+wait+' 秒后重试。' : '')
  } finally { busy.value=false; sent.value=false }
}
watch(summary,()=>nextTick(observe))
onMounted(()=>perform(()=>read()))
function send() {
  if (!length.value || length.value>limit.value) return
  void perform(async()=>{
    const body=draft.value.trim()
    if (!retry || retry.body!==body) retry={key:crypto.randomUUID(),body}
    await directApi.send(props.id,body,retry.key)
    if (!live) return
    draft.value=''
    retry=undefined
    sent.value=true
    emit('changed')
    await read()
  }).then(async()=>{ await nextTick(); if (live) composer.value?.focus() })
}
function block() {
  const peer=thread.value?.peer
  if (!peer || !window.confirm('拉黑后双方无法发送私信或直接互动，并解除双方关注。历史消息保留。确认拉黑？')) return
  void perform(async()=>{
    await directApi.block(peer.id)
    if (live) { emit('changed'); window.dispatchEvent(new Event('notifications-changed')); await read() }
  })
}
function keydown(e: KeyboardEvent) {
  if (e.key==='Enter' && !e.shiftKey && !e.isComposing && e.keyCode!==229) {
    e.preventDefault()
    send()
  }
}
</script>

<template>
  <section class="dm-thread" aria-label="聊天窗口">
    <header>
      <RouterLink class="dm-return" to="/messages/chats" aria-label="返回会话列表">←</RouterLink>
      <RouterLink v-if="thread" class="dm-name" :to="'/users/'+thread.peer.id"><UserAvatar class="dm-avatar" :nickname="thread.peer.nickname" :url="thread.peer.avatarUrl"/>{{thread.peer.nickname}}</RouterLink>
      <button :disabled="busy" @click="perform(()=>read())">刷新消息</button>
      <button v-if="thread && summary" :disabled="busy" @click="perform(toggle)">{{manual?'取消标记':'标为未读'}}</button>
      <button v-if="thread" class="dm-warn" :disabled="busy" @click="block">拉黑</button>
    </header>
    <div ref="list" class="dm-stream" aria-label="聊天记录">
      <button v-if="history?.hasMore" class="dm-older" :disabled="busy" @click="perform(()=>read(true))">查看更早消息</button>
      <p v-if="busy && !history" role="status">正在读取消息…</p>
      <p v-else-if="history && !history.items.length" class="dm-note">暂无聊天记录</p>
      <article v-for="(m,i) in history?.items" :key="m.id" :data-seq="m.senderId!==actor?m.seqNo:undefined" :class="{mine:m.senderId===actor}">
        <time v-if="!i || Date.parse(m.createdAt)-Date.parse(history!.items[i-1].createdAt)>300000">{{date.format(new Date(m.createdAt))}}</time>
        <div>{{m.contentText}}</div>
      </article>
    </div>
    <p v-if="error" role="alert" class="dm-error">{{error}}</p>
    <template v-if="thread">
      <form v-if="request || thread.action==='CHAT'" class="dm-compose" @submit.prevent="send">
        <small v-if="request">{{thread.action==='REQUEST_AGAIN' ? '可重新发送一条请求。' : '首次联系只能发送一条请求。'}}请勿填写联系方式或链接。</small>
        <textarea ref="composer" v-model="draft" :disabled="busy" rows="3" aria-label="输入消息" placeholder="输入消息，Shift + Enter 换行" @keydown="keydown"/>
        <div><small>{{ length }} / {{ limit }}</small>
          <button class="dm-primary" :disabled="busy || !length || length>limit">{{request ? '发送请求' : '发送'}}</button>
        </div>
      </form>
      <p v-else-if="thread.action==='INCOMING'" class="dm-note"><RouterLink to="/messages/requests">先查看并处理对方的消息请求 →</RouterLink></p>
      <p v-else class="dm-note">{{ thread.action==='WAIT' ? '暂时不能继续发送，请等待对方回应。' : '当前无法向该用户发送消息' }}</p>
    </template>
  </section>
</template>
