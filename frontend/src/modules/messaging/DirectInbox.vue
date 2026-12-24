<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { draftFor, draftVersion } from './drafts'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../shared/api/client'
import { search, type Hit } from '../search/search'
import MessageNav from './MessageNav.vue'
import AccountIcon from '../account/AccountIcon.vue'
import UserAvatar from '../account/UserAvatar.vue'
import { directApi, type Conversation } from './directApi'
import ReportDialog from './ReportDialog.vue'
import type { Message } from './directApi'
import DirectThread from './DirectThread.vue'
import DirectRequests from './DirectRequests.vue'
import DirectSettings from './DirectSettings.vue'

import { badge, useUpdates } from './realtime'

const props = defineProps<{actor:string}>()
const route = useRoute(), router = useRouter()
const id = computed(() => String(route.params.conversationId || ''))
const panel = computed(() => route.path.startsWith('/messages/settings') ? 'settings' :
  route.path === '/messages/requests' ? 'requests' : 'chats')
const recent = ref<Conversation[]>([])
const error = ref(''), busy = ref(false), more = ref(false)
const query = ref(''), results = ref<Hit[]|null>(null), searching = ref(false)
let ticket = 0, page = 1, controller: AbortController | undefined
const date = new Intl.DateTimeFormat('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'})

function resetSearch() {
  controller?.abort()
  results.value = null
  searching.value = false
}
async function find() {
  resetSearch()
  const q = query.value.trim()
  if (!q) return
  const request = controller = new AbortController()
  searching.value = true
  error.value = ''
  try {
    const data = await search(q,'USER',1,request.signal)
    if (!request.signal.aborted)
      results.value = (data.groups.find(g=>g.type==='USER')?.results.items ?? []).filter(i=>i.id!==props.actor)
  } catch (e) { if (!request.signal.aborted) error.value = errorMessage(e) }
  finally { if (!request.signal.aborted) searching.value = false }
}
async function load(append=false) {
  const current = ++ticket
  busy.value = true
  error.value = ''
  const next = append ? page+1 : 1
  try {
    const list = await directApi.recent(next)
    if (current !== ticket) return
    page = next
    recent.value = append ? [...recent.value,...list.filter(c=>!recent.value.some(r=>r.id===c.id))] : list
    more.value = list.length===30
  } catch(e) { if (current===ticket) error.value=errorMessage(e) }
  finally { if (current===ticket) busy.value=false }
}
async function open(peer: string) {
  const current = ++ticket
  busy.value = true
  error.value = ''
  try {
    const thread = await directApi.open(peer)
    if (current!==ticket) return
    await router.replace('/messages/chats/'+thread.id)
  } catch(e) { if (current===ticket) error.value=errorMessage(e) }
  finally { if (current===ticket) busy.value=false }
}
const {summary,refresh}=useUpdates(async changes=>{
  if(route.query.peer || (changes && changes.every(c=>c.type==='SELF_READ_SYNC'||c.type.startsWith('NOTIFICATION')))) return
  await load()
  if(error.value) throw new Error('refresh')
})
const actions=ref<HTMLDialogElement>()
const target=ref<Conversation>()
const report=ref<{id:string; items:Message[]}>()
const actionBusy=ref(false), actionError=ref('')
let live=true
const pendingCount=computed(()=>summary.value?.requestCount ?? 0)
const unread=computed(()=>summary.value?.conversations ?? {})
const hasUnread=computed(()=>Object.keys(unread.value).length>0)

async function showActions(item:Conversation,event:MouseEvent) {
  if(actionBusy.value)return
  const anchor=(event.currentTarget as HTMLElement).getBoundingClientRect()
  const pointer=event.type==='contextmenu' && (event.clientX || event.clientY)
  target.value=item
  await nextTick()
  const dialog=actions.value
  if(!dialog || !target.value)return
  dialog.showModal()
  const x=pointer?event.clientX:anchor.right-dialog.offsetWidth
  const y=pointer?event.clientY:anchor.bottom
  dialog.style.left=Math.max(6,Math.min(x,innerWidth-dialog.offsetWidth-6))+'px'
  dialog.style.top=Math.max(6,Math.min(y,innerHeight-dialog.offsetHeight-6))+'px'
}

async function runAction(fn:()=>Promise<void>) {
  if(actionBusy.value)return
  if(actions.value?.open) actions.value.close()
  actionBusy.value=true
  actionError.value=''
  try { await fn() }
  catch(e) { if(live) actionError.value=errorMessage(e) }
  finally { if(live) { actionBusy.value=false; refresh() } }
}

function markRead(only?:string) {
  // Freeze the unread boundaries at click time, including conversations outside the current page.
  const snapshot=Object.entries(unread.value).filter(([key])=>!only || key===only)
    .map(([key,item])=>({key,lastSeq:item.lastSeq}))
  void runAction(async()=>{
    for(const {key,lastSeq} of snapshot) {
      if(!live)return
      await directApi.read(key,{readThroughSeq:lastSeq})
    }
  })
}

function block(item:Conversation) {
  if(actions.value?.open) actions.value.close()
  if(!confirm('拉黑后双方无法发送私信或直接互动，并解除双方关注。历史消息保留。确认拉黑？'))return
  void runAction(async()=>{
    await directApi.block(item.peer.id)
    if(!live)return
    window.dispatchEvent(new Event('notifications-changed'))
    if(id.value===item.id) await router.push('/messages/chats')
    else await load()
  })
}

function reportChat(item:Conversation) {
  void runAction(async()=>{
    const history=await directApi.history(item.id)
    if(live && panel.value==='chats') report.value={id:item.id,items:history.items}
  })
}
watch(()=>route.fullPath,()=>{
  if(actions.value?.open) actions.value.close()
  actionError.value=''
  resetSearch()
  query.value=''
  if (panel.value==='chats' && route.query.peer) void open(String(route.query.peer))
  else void load()
},{ immediate:true })
onBeforeUnmount(()=>{ live=false; ++ticket; resetSearch() })
</script>

<template>
  <section v-if="panel==='settings'" class="notice-center" aria-label="消息中心">
    <MessageNav class="notice-side" current="settings"/>
    <DirectSettings @changed="load()"/>
  </section>
  <section v-else class="dm-shell" :class="{ 'dm-focused':id || panel==='requests' }" aria-label="消息中心">
    <MessageNav class="dm-nav" current="chats"/>
    <aside class="dm-recent">
      <header><h2>最近会话</h2>
        <button class="dm-read-all" :disabled="actionBusy || !hasUnread" @click="markRead()"><AccountIcon name="check" :size="16"/>全部已读</button>
        <button class="dm-icon" aria-label="刷新列表" title="刷新列表" :disabled="busy" @click="refresh();load()"><AccountIcon name="refresh" :size="17"/></button></header>
      <form class="dm-search" role="search" @submit.prevent="find">
        <input v-model="query" type="search" placeholder="搜索昵称，发起私信" aria-label="搜索用户昵称" @input="resetSearch"/>
        <button type="submit" class="dm-icon" :disabled="searching" aria-label="搜索" title="搜索"><AccountIcon name="search" :size="18"/></button>
      </form>
      <p v-if="actionError" class="dm-error" role="alert">{{actionError}}</p>
      <p v-if="error" class="dm-error" role="alert">{{ error }}</p>
      <p v-if="searching || busy" class="dm-note" role="status">正在加载…</p>
      <template v-if="results">
        <button class="dm-back" @click="query='';resetSearch()">← 返回会话</button>
        <p v-if="!results.length" class="dm-note">未找到匹配的其他用户</p>
        <button v-for="user in results" :key="user.id" class="dm-person" :disabled="busy" @click="open(user.id)">
          <span class="dm-avatar">{{ user.title.slice(0,1) }}</span><strong>{{ user.title }}</strong>
        </button>
      </template>
      <template v-else>
        <RouterLink class="dm-strangers" to="/messages/requests" :class="{current:panel==='requests'}">
          <span class="dm-avatar"><AccountIcon name="message" :size="23"/></span>
          <strong>陌生人消息</strong>
          <b v-if="pendingCount && summary?.settings?.options?.badgeEnabled!==false" class="dm-count" aria-label="待处理">{{badge(pendingCount)}}</b>
          <AccountIcon class="dm-chevron" name="arrow" :size="16"/>
        </RouterLink>
        <div v-for="item in recent" :key="item.id" class="dm-row" @contextmenu.prevent="showActions(item,$event)">
        <RouterLink :to="'/messages/chats/'+item.id" class="dm-person" :class="{current:item.id===id}">
          <UserAvatar class="dm-avatar" :nickname="item.peer.nickname" :url="item.peer.avatarUrl"/>
          <span><strong>{{ item.peer.nickname }}</strong><small :data-version="draftVersion">{{ summary?.mutedThreads?.includes(item.id)?'静音 · ':'' }}{{ item.pinned?'置顶 · ':'' }}{{ draftFor(actor,item.id)?'[草稿]':item.preview }}</small></span>
          <b v-if="unread[item.id]" class="dm-count"
             :class="{dot:summary?.settings?.options?.badgeEnabled===false || unread[item.id].muted}" aria-label="未读">{{ summary?.settings?.options?.badgeEnabled!==false && !unread[item.id].muted ? badge(unread[item.id].count) : '' }}</b>
          <time v-if="item.lastMessageAt">{{ date.format(new Date(item.lastMessageAt)) }}</time>
        </RouterLink>
        <button class="dm-icon dm-row-actions" :aria-label="item.peer.nickname+'的会话操作'" aria-haspopup="dialog" @click="showActions(item,$event)"><AccountIcon name="more"/></button>
        </div>
        <p v-if="!recent.length && !busy && !error" class="dm-note">还没有会话。搜索昵称或从对方主页发起私信。</p>
        <button v-if="more" :disabled="busy" @click="load(true)">更多会话</button>
      </template>
    </aside>
    <dialog ref="actions" aria-label="会话操作" class="dm-context" @click.self="actions?.close()" @close="target=undefined">
      <div v-if="target">
        <button :disabled="!unread[target.id]" @click="markRead(target.id)"><AccountIcon name="check"/>标为已读</button>
        <button @click="reportChat(target)"><AccountIcon name="shield"/>举报</button>
        <button class="dm-warn" @click="block(target)"><AccountIcon name="block"/>拉黑</button>
      </div>
    </dialog>
    <ReportDialog v-if="report" :conversation="report.id" :actor="actor" :items="report.items" @close="report=undefined" @done="refresh();load()"/>
    <DirectThread v-if="panel==='chats' && id" :key="actor+':'+id" :id="id" :actor="actor" @changed="load()"/>
    <div v-else-if="panel==='chats'" class="dm-placeholder"><AccountIcon name="message" :size="46"/><h2>选择一段会话</h2><p>在这里交流学习心得，注意保护个人信息。</p></div>
    <DirectRequests v-else-if="panel==='requests'" @changed="refresh();load()"/>
  </section>
</template>
