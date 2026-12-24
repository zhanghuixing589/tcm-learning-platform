<script setup lang="ts">
import { computed, watch, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { errorMessage } from '../../shared/api/client'
import AccountIcon from '../account/AccountIcon.vue'
import { useAvatarSource } from '../account/useAvatarSource'
import { useAvatarState } from '../account/avatarState'
import { directApi, type History } from './directApi'

import { useUpdates } from './realtime'

const props = defineProps<{id:string;actor:string}>()
const emit = defineEmits<{changed:[]}>()
const history = ref<History|null>(null), list = ref<HTMLElement>()
const composer = ref<HTMLTextAreaElement>()
const busy = ref(false), error = ref(''), draft = ref(draftFor(props.actor,props.id)), sent = ref(false)
const thread = computed(()=>history.value?.conversation)
const ownAvatar = useAvatarState()
const {source: mine, failed: mineFailed} = useAvatarSource(()=>ownAvatar.url)
const {source: peer, failed: peerFailed} = useAvatarSource(()=>thread.value?.peer.avatarUrl)
const peerInitial = computed(()=>Array.from(thread.value?.peer.nickname || '友')[0])
const request = computed(()=>thread.value?.action==='REQUEST' || thread.value?.action==='REQUEST_AGAIN')
const limit = computed(()=>request.value ? 200 : 2000)
const length = computed(()=>Array.from(draft.value.trim()).length)
const date = new Intl.DateTimeFormat('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'})
import {useRouter} from 'vue-router'
import ChatForward from './ChatForward.vue'
import SharePicker from './SharePicker.vue'
import SharePreview from './SharePreview.vue'
import {shareLabels} from './directApi'
import StickerPanel from './StickerPanel.vue'
import StickerImage from './StickerImage.vue'
import ChatImage from './ChatImage.vue'
import ChatText from './ChatText.vue'
import {saveDraft,draftFor} from './drafts'
import type {Message} from './directApi'

const router=useRouter()
const drawer=ref<HTMLDialogElement>()
const menu=ref(''),quote=ref(''),emoji=ref(false),draftError=ref(false)
import ReportDialog from './ReportDialog.vue'
const reporting=ref<string[]>()
const dismissedRisks=ref<string[]>([])
function riskHint(text?:string|null){
  return !!text && /转账|汇款|收款码|私下交易|买药|卖药|代购药|包治|根治|百分百治|保证治|私聊问诊|加我看病|我是.{0,5}(医生|主任|专家)|微信|加微|手机号|1[3-9]\d{9}/i.test(text.normalize('NFKC').replace(/\s/g,''))
}
const selected=ref<string[]>([]),forwarding=ref(false),locating=ref('')
const searching=ref(false),hits=ref<Message[]>(),filters=ref({q:'',from:'',to:'',type:''})
const preview=ref(''),file=ref<File>(),picker=ref<HTMLInputElement>()
const quoted=computed(()=>history.value?.items.find(m=>m.id===quote.value && m.status==='ACTIVE'))
const now=ref(Date.now())
let tick=0,press=0
watch(draft,text=>{
  if(text && (summary.value?.settings?.options?.saveDrafts===false || (connected && !summary.value)))return
  draftError.value=!saveDraft(props.actor,props.id,text)
},{flush:'sync'})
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
  if(drawer.value?.open) drawer.value.close()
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
let live=true,retry:{key:string;body:string;file?:File;attachment?:string;sticker?:string;quote:string}|undefined
let observer:IntersectionObserver|undefined, timer=0
const pending=new Set<string>(), seen=new Set<string>()
const {summary,refresh,connected}=useUpdates(async changes=>{
  if(changes && !changes.some(c=>c.type==='PERMISSION_CHANGED'||c.type==='SETTINGS_CHANGED'||
     (c.objectId===props.id && c.type!=='SELF_READ_SYNC' && c.objectType==='CONVERSATION'))) return
  if(busy.value) throw new Error('retry')
  await read(false,true)
})
const muted=computed(()=>summary.value?.mutedThreads?.includes(props.id)??false)
const controlEnter=computed(()=>summary.value?.settings?.options?.sendShortcut==='CTRL_ENTER')
async function flush() {
  if(!live || !pending.size) return
  // A recall, hide or history refresh can invalidate observations during the debounce.
  const eligible=new Set(history.value?.items
    .filter(m=>m.senderId!==props.actor && m.status==='ACTIVE').map(m=>m.seqNo))
  for(const seq of pending)if(!eligible.has(seq))pending.delete(seq)
  if(!pending.size)return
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
function insertEmoji(value:string) {
  const input=composer.value
  if(!input)return
  input.setRangeText(value,input.selectionStart,input.selectionEnd,'end')
  draft.value=input.value
  emoji.value=false
  input.focus()
}
function send(sticker?:string) {
  if(sticker && (request.value || file.value))return
  if(!sticker && !file.value && (!length.value || length.value>limit.value))return
  void perform(async()=>{
    const body=sticker || file.value?'':draft.value.trim()
    if(!retry || retry.sticker!==sticker || retry.body!==body || retry.file!==file.value || retry.quote!==quote.value)
      retry={key:crypto.randomUUID(),body,sticker,file:file.value,quote:quote.value}
    if(retry.file && !retry.attachment)retry.attachment=await directApi.upload(retry.file)
    if(!live)return
    if(sticker)await directApi.send(props.id,body,retry.key,retry.quote||undefined,undefined,sticker)
    else await directApi.send(props.id,body,retry.key,retry.quote||undefined,retry.attachment)
    if(!live)return
    if(!sticker && !file.value)draft.value=''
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
  if (e.key==='Enter' && (!controlEnter.value || e.ctrlKey || e.metaKey) && !e.shiftKey && !e.isComposing && e.keyCode!==229) {
    e.preventDefault()
    send()
  }
}
</script>

<template>
  <section class="dm-thread" aria-label="聊天窗口" @dragover.prevent @drop.prevent="pick($event.dataTransfer?.files[0])">
    <header>
      <RouterLink class="dm-return" to="/messages/chats" aria-label="返回会话列表">←</RouterLink>
      <RouterLink v-if="thread" class="dm-name" :to="'/users/'+thread.peer.id"><span class="dm-avatar" aria-hidden="true"><img v-if="peer && !peerFailed" :src="peer" alt="" @error="peerFailed=true"><template v-else>{{peerInitial}}</template></span>{{thread.peer.nickname}}</RouterLink>
      <button class="dm-icon" aria-label="查找记录" title="查找记录" :aria-expanded="searching" @click="searching=!searching"><AccountIcon name="search"/></button>
      <button class="dm-icon" aria-label="刷新消息" title="刷新消息" :disabled="busy" @click="perform(()=>read())"><AccountIcon name="refresh"/></button>
      <button v-if="thread" class="dm-icon" aria-label="更多" title="更多" aria-haspopup="dialog" @click="drawer?.showModal()"><AccountIcon name="more" :size="24"/></button>
    </header>
    <dialog v-if="thread" ref="drawer" class="dm-drawer" aria-label="会话设置" @click.self="drawer?.close()">
      <section>
        <header><h2>会话设置</h2><button class="dm-icon" aria-label="关闭会话设置" autofocus @click="drawer?.close()">×</button></header>
        <RouterLink class="dm-drawer-peer" :to="'/users/'+thread.peer.id">
          <span class="dm-avatar" aria-hidden="true"><img v-if="peer && !peerFailed" :src="peer" alt=""><template v-else>{{peerInitial}}</template></span>
          <strong>{{thread.peer.nickname}}</strong><AccountIcon name="arrow"/>
        </RouterLink>
        <div class="dm-drawer-actions">
          <button :disabled="busy || !thread.lastMessageAt" @click="change(()=>directApi.pin(id,!thread?.pinned))"><AccountIcon name="bookmark"/>{{thread.pinned?'取消置顶':'置顶'}}</button>
          <button v-if="summary" :disabled="busy" @click="change(()=>directApi.mute(id,!muted))"><AccountIcon name="bell"/>{{muted?'取消静音':'会话静音'}}</button>
          <button :disabled="busy || !history?.items.length || !!locating" @click="clear(false)"><AccountIcon name="refresh"/>清空记录</button>
          <button :disabled="busy || !history?.items.length || !!locating" @click="clear(true)"><AccountIcon name="trash"/>删除会话</button>
          <button @click="drawer?.close();reporting=[]"><AccountIcon name="shield"/>举报会话</button>
          <button class="dm-warn" :disabled="busy" @click="drawer?.close();block()"><AccountIcon name="block"/>拉黑</button>
        </div>
      </section>
    </dialog>
    <section v-if="searching" class="dm-find">
      <form class="dm-tools" @submit.prevent="perform(()=>find())" @input="hits=undefined">
        <input type="search" placeholder="查找本会话" aria-label="查找本会话" v-model="filters.q">
        <select v-model="filters.type" aria-label="消息类型"><option value="">全部</option><option value="TEXT">文字</option><option value="IMAGE">图片</option><option value="STICKER">表情</option><option value="SHARE">站内分享</option><option v-for="(label,key) in shareLabels" :key="key" :value="key">{{label}}</option></select>
        <input type="date" v-model="filters.from" aria-label="起始日期"><input type="date" v-model="filters.to" aria-label="结束日期">
        <button :disabled="busy">查找</button><button type="button" @click="searching=false">关闭</button>
      </form>
      <p v-if="hits && !hits.length" class="dm-note">未找到消息</p>
      <button class="dm-hit" v-for="hit in hits" :key="hit.id" @click="locate(hit.id)">{{date.format(new Date(hit.createdAt))}} · {{hit.messageType==='STICKER'?'[表情]':hit.messageType==='SHARE' ? hit.share?.title??'该内容已失效' : hit.contentText??'[图片]'}}</button>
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
          <div class="dm-line">
            <span class="dm-avatar" aria-hidden="true">
              <template v-if="m.senderId===actor"><img v-if="mine && !mineFailed" :src="mine" alt="" @error="mineFailed=true"><template v-else>我</template></template>
              <template v-else><img v-if="peer && !peerFailed" :src="peer" alt="" @error="peerFailed=true"><template v-else>{{peerInitial}}</template></template>
            </span>
            <div class="dm-bubble" :class="{'dm-media':m.attachmentId || m.messageType==='STICKER' || m.messageType==='SHARE'}" @contextmenu.prevent="menu=m.id" @touchstart.passive="hold(m.id)" @touchend="cancelHold" @touchmove="cancelHold" @touchcancel="cancelHold">
              <button v-if="m.quote" class="dm-quote" :disabled="!m.quote.id" @click="locate(m.quote.id)">{{m.quote.status==='RECALLED'?'原消息已撤回':m.quote.text??'原消息不可用'}}</button>
              <template v-if="m.messageType==='STICKER'">
                <StickerImage v-if="m.stickerId" :id="m.stickerId" :message-id="m.id"/>
                <small v-else>表情已屏蔽</small>
              </template>
              <ChatImage v-else-if="m.attachmentId" :id="m.attachmentId"/>
              <template v-else-if="m.messageType==='SHARE'">
                <button v-if="m.share?.targetId" class="dm-card" :disabled="busy" @click="openShare(m)"><SharePreview :card="m.share"/></button>
                <span v-else>该内容已失效</span>
                <div v-if="m.share?.note"><ChatText :text="m.share.note"/></div>
              </template>
              <ChatText v-else :text="m.contentText??''"/>
              <aside v-if="m.senderId!==actor && !dismissedRisks.includes(m.id) && riskHint(m.contentText||m.share?.note)">
                请保护病历、身份与联系方式，警惕私下转账和诊疗招揽。
                <button @click="reporting=[m.id]">举报此消息</button>
                <button @click="dismissedRisks.push(m.id)">关闭提醒</button>
              </aside>
            </div>
            <button v-if="!selected.length" class="dm-dots" aria-label="消息操作" :aria-expanded="menu===m.id" @click="menu=menu===m.id?'':m.id">•••</button>
            <button v-else :aria-pressed="selected.includes(m.id)" @click="select(m.id)">{{selected.includes(m.id)?'已选 '+(selected.indexOf(m.id)+1):'选择'}}</button>
          </div>
          <nav class="dm-tools" v-if="menu===m.id">
            <button v-if="m.senderId!==actor && m.status==='ACTIVE'" @click="reporting=[m.id];menu=''">举报</button>
            <button v-if="m.contentText" @click="copy(m.contentText)">复制</button>
            <template v-if="thread?.active">
              <button v-if="thread.action==='CHAT'" @click="quote=m.id;menu='';composer?.focus()">引用</button>
              <button @click="select(m.id,true)">转发</button><button @click="select(m.id)">多选</button>
              <button v-if="m.senderId===actor && now<Date.parse(m.createdAt)+120000" @click="change(()=>directApi.recall(m))">撤回</button>
            </template>
            <small>消息编号 {{m.id}}</small>
            <button @click="remove(m.id)">删除</button>
          </nav>
        </template>
      </article>
    </div>
    <button v-if="locating" @click="perform(()=>read())">返回最新消息 ↓</button>
    <nav v-if="selected.length" class="dm-tools"><button @click="selected=[]">取消</button><button @click="reporting=selected">举报所选</button><button @click="forwarding=true">逐条转发 {{selected.length}} / 20</button></nav>
    <ReportDialog v-if="reporting" :initial="reporting" :actor="actor" :items="history?.items" :conversation="id" @close="reporting=undefined" @done="selected=[];emit('changed');refresh()"/>
    <ChatForward v-if="forwarding" :ids="selected" @close="forwarding=false;selected=[]" @changed="emit('changed');refresh()"/>
    <p v-if="draftError" class="dm-error">本地存储不可用，草稿未保存</p>
    <p v-if="error" role="alert" class="dm-error">{{error}}</p>
    <template v-if="thread">
      <form v-if="request || thread.action==='CHAT'" class="dm-compose" @submit.prevent="send()">
        <small v-if="request">{{thread.action==='REQUEST_AGAIN' ? '可重新发送一条请求。' : '首次联系只能发送一条请求。'}}请勿填写联系方式或链接。</small>
        <button v-if="quoted" type="button" class="dm-quote" :disabled="busy" @click="quote=''">取消引用 ×　{{quoted.messageType==='STICKER'?'[表情]':quoted.messageType==='SHARE'?'[站内分享]':quoted.contentText??'[图片]'}}</button>
        <div v-if="preview"><img class="dm-preview" :src="preview" alt="图片预览"><button type="button" :disabled="busy" @click="discard">移除图片</button></div>
        <StickerPanel v-if="emoji && !preview" :busy="busy" :request="request" @insert="insertEmoji" @send="send"/>
        <div class="dm-entry">
          <textarea v-show="!preview" @paste="paste" ref="composer" v-model="draft" :disabled="busy" rows="1" aria-label="输入消息" placeholder="发消息…" :title="controlEnter?'Ctrl + Enter 发送，Enter 换行':'Enter 发送，Shift + Enter 换行'" @keydown="keydown"/>
          <button type="button" class="dm-icon" aria-label="表情" title="表情" :aria-expanded="emoji" :disabled="busy || !!preview" @click="emoji=!emoji"><AccountIcon name="smile" :size="22"/></button>
          <template v-if="!request">
            <input ref="picker" type="file" hidden accept="image/png,image/jpeg,image/webp" @change="pick(picker?.files?.[0])">
            <button type="button" class="dm-icon" aria-label="图片" title="图片" :disabled="busy" @click="picker?.click()"><AccountIcon name="image"/></button>
            <SharePicker v-if="thread.active" :conversation="id" @sent="change(async()=>{})"><AccountIcon name="share"/></SharePicker>
          </template>
          <button class="dm-primary" :disabled="busy || (!file && (!length || length>limit))">{{busy?'处理中…':file?'发送图片':request?'发送请求':'发送'}}</button>
        </div>
        <small v-if="!preview && length>=limit*0.85" :class="{'dm-error':length>limit}">{{ length }} / {{ limit }}</small>
      </form>
      <p v-else-if="thread.action==='INCOMING'" class="dm-note"><RouterLink to="/messages/requests">前往陌生人消息查看 →</RouterLink></p>
      <p v-else class="dm-note">{{ thread.action==='WAIT' ? '暂时不能继续发送，请等待对方回应。' : '当前无法向该用户发送消息' }}</p>
    </template>
  </section>
</template>
