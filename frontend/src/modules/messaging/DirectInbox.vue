<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { draftFor, draftVersion } from './drafts'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '../../shared/api/client'
import { search, type Hit } from '../search/search'
import AccountIcon from '../account/AccountIcon.vue'
import UserAvatar from '../account/UserAvatar.vue'
import { directApi, type Conversation } from './directApi'
import DirectThread from './DirectThread.vue'
import DirectRequests from './DirectRequests.vue'
import DirectSettings from './DirectSettings.vue'

import { badge, useUpdates } from './realtime'

const props = defineProps<{actor:string}>()
const route = useRoute(), router = useRouter()
const id = computed(() => String(route.params.conversationId || ''))
const panel = computed(() => route.path.startsWith('/messages/settings') ? 'settings' :
  route.path === '/messages/requests' ? 'requests' : 'chats')
const recent = ref<Conversation[]>([]), pending = ref<number|null>(null)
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
    const [list, requests] = await Promise.all([directApi.recent(next),directApi.requests()])
    if (current !== ticket) return
    page = next
    pending.value = requests.total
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
const {summary}=useUpdates(async changes=>{
  if(route.query.peer || (changes && changes.every(c=>c.type==='SELF_READ_SYNC'||c.type.startsWith('NOTIFICATION')))) return
  await load()
  if(error.value) throw new Error('refresh')
})
watch(()=>route.fullPath,()=>{
  resetSearch()
  query.value=''
  if (panel.value==='chats' && route.query.peer) void open(String(route.query.peer))
  else void load()
},{ immediate:true })
onBeforeUnmount(()=>{ ++ticket; resetSearch() })
</script>

<template>
  <section class="dm-shell" :class="{ 'dm-focused':id, 'dm-wide':panel!=='chats' }" aria-label="消息中心">
    <nav class="dm-nav" aria-label="消息分类">
      <h1>消息中心</h1>
      <RouterLink to="/messages/chats" :class="{current:panel==='chats'}"><AccountIcon name="message"/>私信</RouterLink>
      <RouterLink to="/messages/requests" :class="{current:panel==='requests'}">消息请求 <b v-if="pending">{{ badge(summary?.requestCount ?? pending) }}</b></RouterLink>
      <RouterLink to="/messages/notifications"><AccountIcon name="bell"/>通知</RouterLink>
      <RouterLink to="/messages/settings" :class="{current:panel==='settings'}"><AccountIcon name="settings"/>设置</RouterLink>
    </nav>
    <aside v-if="panel==='chats'" class="dm-recent">
      <header><h2>最近会话</h2><button :disabled="busy" @click="load()">刷新列表</button></header>
      <form class="dm-search" role="search" @submit.prevent="find">
        <input v-model="query" type="search" placeholder="输入昵称发起私信" aria-label="搜索用户昵称" @input="resetSearch"/>
        <button type="submit" :disabled="searching">搜索</button>
      </form>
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
        <RouterLink v-for="item in recent" :key="item.id" :to="'/messages/chats/'+item.id" class="dm-person" :class="{current:item.id===id}">
          <UserAvatar class="dm-avatar" :nickname="item.peer.nickname" :url="item.peer.avatarUrl"/>
          <span><strong>{{ item.peer.nickname }}</strong><small :data-version="draftVersion">{{ item.pinned?'置顶 · ':'' }}{{ draftFor(actor,item.id)?'[草稿]':item.preview }}</small></span>
          <b v-if="summary?.conversations[item.id] || summary?.manualUnread.includes(item.id)" class="dm-count"
             :class="{dot:!summary.conversations[item.id] || summary.conversations[item.id].muted}" aria-label="未读">{{ summary.conversations[item.id] && !summary.conversations[item.id].muted ? badge(summary.conversations[item.id].count) : '' }}</b>
          <time v-if="item.lastMessageAt">{{ date.format(new Date(item.lastMessageAt)) }}</time>
        </RouterLink>
        <p v-if="!recent.length && !busy && !error" class="dm-note">还没有会话。搜索昵称或从对方主页发起私信。</p>
        <button v-if="more" :disabled="busy" @click="load(true)">更多会话</button>
      </template>
    </aside>
    <DirectThread v-if="panel==='chats' && id" :key="actor+':'+id" :id="id" :actor="actor" @changed="load()"/>
    <div v-else-if="panel==='chats'" class="dm-placeholder"><AccountIcon name="message" :size="46"/><h2>选择一段会话</h2><p>在这里交流学习心得，注意保护个人信息。</p></div>
    <DirectRequests v-else-if="panel==='requests'" @changed="load()"/>
    <DirectSettings v-else @changed="load()"/>
  </section>
</template>
