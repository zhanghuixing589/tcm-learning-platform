<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import ReportDialog from './ReportDialog.vue'
const report=ref<Incoming>()
import { useRouter } from 'vue-router'
import { errorMessage } from '../../shared/api/client'
import AccountIcon from '../account/AccountIcon.vue'
import UserAvatar from '../account/UserAvatar.vue'
import { directApi, type Incoming } from './directApi'

import { useUpdates } from './realtime'

const router=useRouter()
const emit=defineEmits<{changed:[]}>()
const items=ref<Incoming[]>([]), total=ref(0), page=ref(1), processed=ref(false)
const busy=ref(false), error=ref(''), selectedId=ref(''), draft=ref('')
let generation=0
let live=true, retry:{id:string;accept:boolean;body:string;key:string}|undefined
const selected=computed(()=>items.value.find(item=>item.id===selectedId.value))
const timestamp=new Intl.DateTimeFormat('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'})
const replyLength=computed(()=>Array.from(draft.value.trim()).length)
function select(id=''){
  if(busy.value)return
  selectedId.value=id
  draft.value=error.value=''
}
function sendReply(){
  if(selected.value?.status==='PENDING' && replyLength.value>0 && replyLength.value<=2000)
    decide(selected.value,true,draft.value.trim())
}
function enter(event:KeyboardEvent){
  if(event.key!=='Enter'||event.isComposing||event.keyCode===229||event.shiftKey)return
  if(summary.value?.settings?.options?.sendShortcut==='CTRL_ENTER' && !event.ctrlKey && !event.metaKey)return
  event.preventDefault()
  sendReply()
}
const labels={PENDING:'待处理',ACCEPTED:'已接受',REJECTED:'已拒绝',BLOCKED:'已拉黑'}
onBeforeUnmount(()=>{live=false})
async function perform(fn:()=>Promise<void>) {
  if (busy.value) return
  busy.value=true
  error.value=''
  try { await fn() } catch(e) { error.value=errorMessage(e) } finally { busy.value=false }
}
async function load(done=false, target=1) {
  const ticket=++generation
  const data=await directApi.requests(done,target)
  if (!live || ticket!==generation) return
  processed.value=done
  items.value=data.items
  page.value=data.page
  total.value=data.total
  selectedId.value=draft.value=''
}
const {summary}=useUpdates(async changes=>{
  if(changes && !changes.some(c=>c.type.startsWith('DM_REQUEST')||c.type.endsWith('_CHANGED'))) return
  if(busy.value) throw new Error('retry')
  const ticket=++generation
  const data=await directApi.requests(processed.value,page.value)
  if(!live || busy.value || ticket!==generation) return
  items.value=data.items
  total.value=data.total
  if(!data.items.some(item=>item.id===selectedId.value)) selectedId.value=draft.value=''
})
onMounted(()=>perform(()=>load()))
function decide(item:Incoming, accept:boolean, body='') {
  if (!accept && !window.confirm('拒绝后，对方 30 天内不能再次申请。确认拒绝？')) return
  void perform(async()=>{
    if (!retry || retry.id!==item.id || retry.body!==body || retry.accept!==accept)
      retry={ id:item.id, accept, body, key:crypto.randomUUID() }
    const result=await directApi.decide(item,accept,body,retry.key)
    if (!live) return
    emit('changed')
    if (accept) await router.push('/messages/chats/'+result.conversationId)
    else await load(false,items.value.length===1 ? Math.max(1,page.value-1) : page.value)
  })
}
function block(item:Incoming) {
  if (!window.confirm('拉黑会解除双方关注，并阻止双方直接互动。确认拉黑？')) return
  void perform(async()=>{
    await directApi.block(item.peer.id)
    if (!live) return
    emit('changed')
    window.dispatchEvent(new Event('notifications-changed'))
    await load(false,items.value.length===1 ? Math.max(1,page.value-1) : page.value)
  })
}
</script>


<template>
  <section v-if="!selected" class="dm-thread dm-stranger-list" aria-label="陌生人消息">
    <header>
      <RouterLink class="dm-icon" to="/messages/chats" aria-label="返回最近会话"><AccountIcon name="back"/></RouterLink>
      <h2>{{processed?'已处理的消息':'陌生人消息'}}</h2>
      <button :disabled="busy" @click="perform(()=>load(!processed))">{{processed?'返回待处理':'已处理'}}</button>
      <button class="dm-icon" aria-label="刷新" title="刷新" :disabled="busy" @click="perform(()=>load(processed,page))"><AccountIcon name="refresh"/></button>
    </header>
    <p v-if="error" class="dm-error" role="alert">{{error}}</p>
    <div v-if="!items.length && !error" class="dm-stranger-empty">
      <span class="dm-avatar"><AccountIcon name="inbox" :size="30"/></span>
      <p role="status">{{busy?'正在加载…':processed?'暂无已处理的消息':'暂无陌生人消息'}}</p>
      <small v-if="!processed && !busy">需要你确认的私信会出现在这里</small>
    </div>
    <div v-else class="dm-stranger-scroll">
      <button v-for="item in items" :key="item.id" class="dm-person" :disabled="busy" @click="select(item.id)">
        <UserAvatar class="dm-avatar" :nickname="item.peer.nickname" :url="item.peer.avatarUrl"/>
        <span><strong>{{item.peer.nickname}}</strong>
          <small>{{processed ? labels[item.status] : summary?.settings?.options?.previewEnabled && item.contentText ? item.contentText : '发来一条消息'}}</small>
        </span>
        <time>{{timestamp.format(new Date(item.createdAt))}}</time>
        <AccountIcon class="dm-chevron" name="arrow" :size="16"/>
      </button>
    </div>
    <div v-if="page>1 || page*20<total" class="dm-stranger-pages">
      <button v-if="page>1" :disabled="busy" @click="perform(()=>load(processed,page-1))">上一页</button>
      <button v-if="page*20<total" :disabled="busy" @click="perform(()=>load(processed,page+1))">下一页</button>
    </div>
  </section>
  <section v-else class="dm-thread dm-stranger-detail" aria-label="陌生人消息详情">
    <header>
      <button class="dm-icon" aria-label="返回陌生人消息" :disabled="busy" @click="select()"><AccountIcon name="back"/></button>
      <RouterLink class="dm-name" :to="'/users/'+selected.peer.id">{{selected.peer.nickname}}</RouterLink>
      <button v-if="selected.contentText" :disabled="busy" @click="report=selected">举报</button>
      <button v-if="!processed" class="dm-warn" :disabled="busy" @click="block(selected)">拉黑</button>
    </header>
    <div class="dm-stream">
      <article>
        <time>{{timestamp.format(new Date(selected.createdAt))}}</time>
        <div class="dm-line">
          <UserAvatar class="dm-avatar" :nickname="selected.peer.nickname" :url="selected.peer.avatarUrl"/>
          <div class="dm-bubble">{{selected.contentText || '消息已不可见'}}</div>
        </div>
      </article>
      <p v-if="!processed" class="dm-safety"><AccountIcon name="shield" :size="16"/>请保护病历与联系方式，谨慎对待转账或私下交易。</p>
    </div>
    <p v-if="error" class="dm-error" role="alert">{{error}}</p>
    <div v-if="processed" class="dm-stranger-pages">
      <small>{{labels[selected.status]}}</small>
      <RouterLink v-if="selected.status==='ACCEPTED'" :to="'/messages/chats/'+selected.conversationId">进入会话 →</RouterLink>
    </div>
    <form v-else class="dm-compose dm-stranger-compose" @submit.prevent="sendReply">
      <div class="dm-invite">
        <small>回复后，对方就能继续发消息。</small>
        <button type="button" :disabled="busy" @click="decide(selected,false)">拒绝</button>
        <button type="button" :disabled="busy" @click="decide(selected,true)">接受聊天</button>
      </div>
      <div class="dm-entry">
        <textarea v-model="draft" aria-label="回复请求" placeholder="回复消息…" rows="1" :disabled="busy" @keydown="enter"/>
        <button class="dm-primary" :disabled="busy || !replyLength || replyLength>2000">接受并回复</button>
      </div>
      <small v-if="replyLength>=1700" :class="{'dm-error':replyLength>2000}">{{replyLength}} / 2000</small>
    </form>
  </section>
  <ReportDialog v-if="report" :request-id="report.id" :conversation="report.conversationId" @close="report=undefined" @done="emit('changed');perform(()=>load(processed))"/>
</template>
