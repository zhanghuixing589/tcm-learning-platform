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
const busy = ref(false), error = ref(''), draft = ref(draftFor(props.actor,props.id)), sent = ref(false)
const thread = computed(()=>history.value?.conversation)
const request = computed(()=>thread.value?.action==='REQUEST' || thread.value?.action==='REQUEST_AGAIN')
const limit = computed(()=>request.value ? 200 : 2000)
const length = computed(()=>Array.from(draft.value.trim()).length)
const date = new Intl.DateTimeFormat('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'})
import {useRouter} from 'vue-router'
import ChatForward from './ChatForward.vue'
import SharePicker from './SharePicker.vue'
import SharePreview from './SharePreview.vue'
import {shareLabels} from './directApi'
import ChatImage from './ChatImage.vue'
import ChatText from './ChatText.vue'
import {saveDraft,draftFor} from './drafts'
import type {Message} from './directApi'

const router=useRouter()
const more=ref(false),menu=ref(''),quote=ref(''),emoji=ref(false),draftError=ref(false)
const selected=ref<string[]>([]),forwarding=ref(false),locating=ref('')
const searching=ref(false),hits=ref<Message[]>(),filters=ref({q:'',from:'',to:'',type:''})
const preview=ref(''),file=ref<File>(),picker=ref<HTMLInputElement>()
const quoted=computed(()=>history.value?.items.find(m=>m.id===quote.value && m.status==='ACTIVE'))
const now=ref(Date.now())
let tick=0,press=0
watch(draft,text=>{draftError.value=!saveDraft(props.actor,props.id,text)},{flush:'sync'})
onMounted(()=>{tick=window.setInterval(()=>{now.value=Date.now()},1000)})
onBeforeUnmount(()=>{clearInterval(tick);cancelHold();discard()})
function hold(id:string){cancelHold();press=window.setTimeout(()=>{menu.value=id},550)}
function cancelHold(){clearTimeout(press)}
function discard(){
  if(preview.value)URL.revokeObjectURL(preview.value)
  preview.value=''
  file.value=undefined
}
function pick(input?:File){
  if(!input || busy.value || thread.value?.action!=='CHAT')return
  if(!['image/png','image/jpeg','image/webp'].includes(input.type) || input.size>10485760){
    error.value='请选择不超过 10 MB 的 JPG、PNG 或 WebP 图片'
    return
  }
  error.value=''
  discard()
  file.value=input
  preview.value=URL.createObjectURL(input)
  if(picker.value)picker.value.value=''
}
function paste(e:ClipboardEvent){
  if(e.clipboardData?.files.length){e.preventDefault();pick(e.clipboardData.files[0])}
}
function select(id:string,single=false){
  menu.value=''
  if(single){selected.value=[id];forwarding.value=true}
  else if(selected.value.includes(id))selected.value=selected.value.filter(v=>v!==id)
  else if(selected.value.length<20)selected.value.push(id)
}
function openShare(m:Message){
  void perform(async()=>{
    const current=generation
    try {
      const card=await directApi.card(props.id,m.id)
      if(!live || current!==generation)return
      m.share=card
      if(!card.targetId || !card.targetType)return
      const routes={HERB:'/knowledge/',FORMULA:'/knowledge/',CONCEPT:'/knowledge/',SCIENCE:'/science/resources/',
        CIRCLE:'/community/circles/',POST:'/community/posts/',USER:'/users/'}
      const path=routes[card.targetType]+card.targetId
      await router.push(card.targetType==='SCIENCE' ? {path,query:{revisionId:card.targetVersionId}} : path)
    } catch(e){
      m.share=null
      throw e
    }
  })
}
function refreshShares(){
  if(hits.value?.some(m=>m.messageType==='SHARE'))hits.value=undefined
  if(!history.value?.items.some(m=>m.messageType==='SHARE'))return
  if(document.hidden){
    for(const m of history.value.items)if(m.messageType==='SHARE')m.share=null
    return
  }
  void perform(()=>read(false,true))
}
onMounted(()=>{
  window.addEventListener('focus',refreshShares)
  document.addEventListener('visibilitychange',refreshShares)
})
onBeforeUnmount(()=>{
  window.removeEventListener('focus',refreshShares)
  document.removeEventListener('visibilitychange',refreshShares)
})
function change(operation:()=>Promise<unknown>){
  more.value=false
  menu.value=''
  void perform(async()=>{
    await operation()
    if(!live)return
    refresh()
    emit('changed')
    await read(false,true)
  })
}
function remove(id:string){
  if(confirm('仅删除自己看到的这条消息？'))change(()=>directApi.remove(id))
}
function clear(hide:boolean){
  const seq=history.value?.items.at(-1)?.seqNo
  if(!seq || locating.value || !confirm(hide?'从列表移除会话？新消息到达后重新出现。':'清空本人当前聊天记录？无法恢复，不影响对方。'))return
  change(async()=>{
    if(!hide)return directApi.clear(props.id,seq)
    await directApi.hide(props.id,seq)
    if(live){emit('changed');await router.push('/messages/chats')}
  })
}
async function find(append=false){
  const {q,type,from,to}=filters.value
  const cursor=append?hits.value?.at(-1)?.seqNo:undefined
  const result=await directApi.search(props.id,{q,type,from:from||undefined,to:to||undefined,cursor})
  if(live)hits.value=append?[...hits.value??[],...result]:result
}
function locate(id:string|null){
  if(!id)return
  void perform(async()=>{
    const next=await directApi.around(props.id,id)
    if(!live)return
    generation++
    locating.value=id
    searching.value=false
    history.value=next
    await nextTick()
    list.value?.querySelector('.highlight')?.scrollIntoView({block:'center'})
    observe()
  })
}
function edit(id:string){
  if(draft.value && !confirm('用撤回的文字替换当前草稿？'))return
  void perform(async()=>{
    const text=await directApi.reedit(id)
    if(live){discard();draft.value=text;quote.value=''}
  }).then(()=>composer.value?.focus())
}
function copy(body:string){
  void perform(async()=>{await navigator.clipboard.writeText(body);menu.value=''})
}
let live=true,retry:{key:string;body:string;file?:File;attachment?:string;quote:string}|undefined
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
  if(!older){hits.value=undefined;locating.value=''}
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
  if(!quoted.value)quote.value=''
  if(!forwarding.value)selected.value=selected.value.filter(id=>next.items.some(m=>m.id===id && m.status==='ACTIVE'))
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
  if(!file.value && (!length.value || length.value>limit.value))return
  void perform(async()=>{
    const body=file.value?'':draft.value.trim()
    if(!retry || retry.body!==body || retry.file!==file.value || retry.quote!==quote.value)
      retry={key:crypto.randomUUID(),body,file:file.value,quote:quote.value}
    if(retry.file && !retry.attachment)retry.attachment=await directApi.upload(retry.file)
    if(!live)return
    await directApi.send(props.id,body,retry.key,retry.quote||undefined,retry.attachment)
    if(!live)return
    if(!file.value)draft.value=''
    quote.value=''
    emoji.value=false
    discard()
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
  <section class="dm-thread" aria-label="聊天窗口" @dragover.prevent @drop.prevent="pick($event.dataTransfer?.files[0])">
    <header>
      <RouterLink class="dm-return" to="/messages/chats" aria-label="返回会话列表">←</RouterLink>
      <RouterLink v-if="thread" class="dm-name" :to="'/users/'+thread.peer.id"><UserAvatar class="dm-avatar" :nickname="thread.peer.nickname" :url="thread.peer.avatarUrl"/>{{thread.peer.nickname}}</RouterLink>
      <button :disabled="busy" @click="perform(()=>read())">刷新消息</button>
      <button v-if="thread && summary" :disabled="busy" @click="perform(toggle)">{{manual?'取消标记':'标为未读'}}</button>
      <button v-if="thread"  :aria-expanded="more" @click="more=!more">更多</button>
    </header>
    <nav v-if="thread && more" class="dm-tools">
      <button :disabled="busy || !thread.lastMessageAt" @click="change(()=>directApi.pin(id,!thread?.pinned))">{{thread.pinned?'取消置顶':'置顶'}}</button>
      <button @click="searching=!searching;more=false">查找记录</button>
      <button :disabled="busy || !history?.items.length || !!locating" @click="clear(false)">清空记录</button>
      <button :disabled="busy || !history?.items.length || !!locating" @click="clear(true)">删除会话</button>
      <button class="dm-warn" :disabled="busy" @click="block">拉黑</button>
    </nav>
    <section v-if="searching" class="dm-find">
      <form class="dm-tools" @submit.prevent="perform(()=>find())" @input="hits=undefined">
        <input type="search" placeholder="查找本会话" aria-label="查找本会话" v-model="filters.q">
        <select v-model="filters.type" aria-label="消息类型"><option value="">全部</option><option value="TEXT">文字</option><option value="IMAGE">图片</option><option value="SHARE">站内分享</option><option v-for="(label,key) in shareLabels" :key="key" :value="key">{{label}}</option></select>
        <input type="date" v-model="filters.from" aria-label="起始日期"><input type="date" v-model="filters.to" aria-label="结束日期">
        <button :disabled="busy">查找</button><button type="button" @click="searching=false">关闭</button>
      </form>
      <p v-if="hits && !hits.length" class="dm-note">未找到消息</p>
      <button class="dm-hit" v-for="hit in hits" :key="hit.id" @click="locate(hit.id)">{{date.format(new Date(hit.createdAt))}} · {{hit.messageType==='SHARE' ? hit.share?.title??'该内容已失效' : hit.contentText??'[图片]'}}</button>
      <button v-if="hits?.length && hits.length%30===0" @click="perform(()=>find(true))">更多结果</button>
    </section>
    <div ref="list" class="dm-stream" aria-label="聊天记录">
      <button v-if="history?.hasMore" class="dm-older" :disabled="busy" @click="perform(()=>read(true))">查看更早消息</button>
      <p v-if="busy && !history" role="status">正在读取消息…</p>
      <p v-else-if="history && !history.items.length" class="dm-note">暂无聊天记录</p>
      <article v-for="(m,i) in history?.items" :key="m.id" :data-seq="m.senderId!==actor && m.status==='ACTIVE'?m.seqNo:undefined" :class="{mine:m.senderId===actor,highlight:locating===m.id}">
        <time v-if="!i || Date.parse(m.createdAt)-Date.parse(history!.items[i-1].createdAt)>300000">{{date.format(new Date(m.createdAt))}}</time>
        <small v-if="m.status==='RECALLED'" class="dm-recalled">{{m.senderId===actor?'你':'对方'}}撤回了一条消息
          <button v-if="m.reeditUntil && Date.parse(m.reeditUntil)>now" @click="edit(m.id)">重新编辑</button>
          <button @click="remove(m.id)">删除</button>
        </small>
        <template v-else>
          <div @contextmenu.prevent="menu=m.id" @touchstart.passive="hold(m.id)" @touchend="cancelHold" @touchmove="cancelHold" @touchcancel="cancelHold">
            <button v-if="m.quote" class="dm-quote" :disabled="!m.quote.id" @click="locate(m.quote.id)">{{m.quote.status==='RECALLED'?'原消息已撤回':m.quote.text??'原消息不可用'}}</button>
            <ChatImage v-if="m.attachmentId" :id="m.attachmentId"/>
            <template v-else-if="m.messageType==='SHARE'">
              <button v-if="m.share?.targetId" class="dm-card" :disabled="busy" @click="openShare(m)"><SharePreview :card="m.share"/></button>
              <span v-else>该内容已失效</span>
              <div v-if="m.share?.note"><ChatText :text="m.share.note"/></div>
            </template>
            <ChatText v-else :text="m.contentText??''"/>
          </div>
          <button v-if="!selected.length" class="dm-dots" aria-label="消息操作" :aria-expanded="menu===m.id" @click="menu=menu===m.id?'':m.id">•••</button>
          <button v-else :aria-pressed="selected.includes(m.id)" @click="select(m.id)">{{selected.includes(m.id)?'已选 '+(selected.indexOf(m.id)+1):'选择'}}</button>
          <nav class="dm-tools" v-if="menu===m.id">
            <button v-if="m.contentText" @click="copy(m.contentText)">复制</button>
            <template v-if="thread?.active">
              <button v-if="thread.action==='CHAT'" @click="quote=m.id;menu='';composer?.focus()">引用</button>
              <button @click="select(m.id,true)">转发</button><button @click="select(m.id)">多选</button>
              <button v-if="m.senderId===actor && now<Date.parse(m.createdAt)+120000" @click="change(()=>directApi.recall(m))">撤回</button>
            </template>
            <button @click="remove(m.id)">删除</button>
          </nav>
        </template>
      </article>
    </div>
    <button v-if="locating" @click="perform(()=>read())">返回最新消息 ↓</button>
    <nav v-if="selected.length" class="dm-tools"><button @click="selected=[]">取消</button><button @click="forwarding=true">逐条转发 {{selected.length}} / 20</button></nav>
    <ChatForward v-if="forwarding" :ids="selected" @close="forwarding=false;selected=[]" @changed="emit('changed');refresh()"/>
    <p v-if="draftError" class="dm-error">本地存储不可用，草稿未保存</p>
    <p v-if="error" role="alert" class="dm-error">{{error}}</p>
    <template v-if="thread">
      <form v-if="request || thread.action==='CHAT'" class="dm-compose" @submit.prevent="send">
        <small v-if="request">{{thread.action==='REQUEST_AGAIN' ? '可重新发送一条请求。' : '首次联系只能发送一条请求。'}}请勿填写联系方式或链接。</small>
        <nav class="dm-tools">
          <button type="button" :disabled="busy" @click="emoji=!emoji">表情</button>
          <template v-if="!request">
            <input ref="picker" type="file" hidden accept="image/png,image/jpeg,image/webp" @change="pick(picker?.files?.[0])">
            <button type="button" :disabled="busy" @click="picker?.click()">图片</button>
            <SharePicker v-if="thread.active" :conversation="id" @sent="change(async()=>{})"/>
            <button type="button" @click="searching=!searching">查找记录</button>
          </template>
          <template v-if="emoji"><button v-for="e in ['😊','👍','🌿','🙏','📚','❤️']" type="button" :key="e" :disabled="busy" @click="draft+=e;composer?.focus()">{{e}}</button></template>
        </nav>
        <button v-if="quoted" type="button" class="dm-quote" :disabled="busy" @click="quote=''">取消引用 ×　{{quoted.messageType==='SHARE'?'[站内分享]':quoted.contentText??'[图片]'}}</button>
        <div v-if="preview"><img class="dm-preview" :src="preview" alt="图片预览"><button type="button" :disabled="busy" @click="discard">移除图片</button></div>
        <textarea v-show="!preview" @paste="paste" ref="composer" v-model="draft" :disabled="busy" rows="3" aria-label="输入消息" placeholder="输入消息，Shift + Enter 换行" @keydown="keydown"/>
        <div><small v-if="!preview">{{ length }} / {{ limit }}</small>
          <button class="dm-primary" :disabled="busy || (!file && (!length || length>limit))">{{busy?'处理中…':file?'发送图片':request?'发送请求':'发送'}}</button>
        </div>
      </form>
      <p v-else-if="thread.action==='INCOMING'" class="dm-note"><RouterLink to="/messages/requests">先查看并处理对方的消息请求 →</RouterLink></p>
      <p v-else class="dm-note">{{ thread.action==='WAIT' ? '暂时不能继续发送，请等待对方回应。' : '当前无法向该用户发送消息' }}</p>
    </template>
  </section>
</template>
