<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { errorMessage } from '../../shared/api/client'
import UserAvatar from '../account/UserAvatar.vue'
import { directApi, type Incoming } from './directApi'

import { useUpdates } from './realtime'

const router=useRouter()
const emit=defineEmits<{changed:[]}>()
const items=ref<Incoming[]>([]), total=ref(0), page=ref(1), processed=ref(false)
const busy=ref(false), error=ref(''), replying=ref(''), draft=ref('')
let live=true, retry:{id:string;accept:boolean;body:string;key:string}|undefined
const labels={PENDING:'待处理',ACCEPTED:'已接受',REJECTED:'已拒绝',BLOCKED:'已拉黑'}
onBeforeUnmount(()=>{live=false})
async function perform(fn:()=>Promise<void>) {
  if (busy.value) return
  busy.value=true
  error.value=''
  try { await fn() } catch(e) { error.value=errorMessage(e) } finally { busy.value=false }
}
async function load(done=false, target=1) {
  const data=await directApi.requests(done,target)
  if (!live) return
  processed.value=done
  items.value=data.items
  page.value=data.page
  total.value=data.total
  replying.value=draft.value=''
  emit('changed')
}
useUpdates(async changes=>{
  if(changes && !changes.some(c=>c.type.startsWith('DM_REQUEST')||c.type.endsWith('_CHANGED'))) return
  if(busy.value) throw new Error('retry')
  const data=await directApi.requests(processed.value,page.value)
  if(!live || busy.value) return
  items.value=data.items
  total.value=data.total
  if(!data.items.some(item=>item.id===replying.value)) replying.value=draft.value=''
})
onMounted(()=>perform(()=>load()))
function decide(item:Incoming, accept:boolean, body='') {
  if (!accept && !window.confirm('拒绝后，对方 30 天内不能再次申请。确认拒绝？')) return
  void perform(async()=>{
    if (!retry || retry.id!==item.id || retry.body!==body || retry.accept!==accept)
      retry={ id:item.id, accept, body, key:crypto.randomUUID() }
    const result=await directApi.decide(item,accept,body,retry.key)
    if (!live) return
    if (accept) await router.push('/messages/chats/'+result.conversationId)
    else await load()
  })
}
function block(item:Incoming) {
  if (!window.confirm('拉黑会解除双方关注，并阻止双方直接互动。确认拉黑？')) return
  void perform(async()=>{
    await directApi.block(item.peer.id)
    if (!live) return
    window.dispatchEvent(new Event('notifications-changed'))
    await load()
  })
}
</script>

<template>
  <section class="dm-panel">
    <header><h2>消息请求</h2><button :disabled="busy" @click="perform(()=>load(processed,page))">刷新</button></header>
    <p>请保护病历与联系方式，谨慎对待转账或私下交易请求。</p>
    <div class="dm-tabs">
      <button v-for="done in [false,true]" :key="String(done)" :disabled="busy" :aria-pressed="processed===done" @click="perform(()=>load(done))">{{ done ? '已处理' : '待处理' }}</button>
    </div>
    <p v-if="error" class="dm-error" role="alert">{{error}}</p>
    <p v-else-if="busy" role="status">正在处理…</p>
    <p v-else-if="!items.length">暂无{{processed ? '已处理的' : '待处理的'}}请求</p>
    <article v-for="item in items" :key="item.id" class="dm-request">
      <RouterLink :to="'/users/'+item.peer.id"><UserAvatar class="dm-avatar" :nickname="item.peer.nickname" :url="item.peer.avatarUrl"/><strong>{{item.peer.nickname}}</strong></RouterLink>
      <time>{{new Date(item.createdAt).toLocaleString('zh-CN')}}</time>
      <p>{{item.contentText || '消息已不可见'}}</p>
      <span v-if="processed">{{labels[item.status]}}</span>
      <template v-else>
        <div class="dm-actions">
          <button class="dm-primary" :disabled="busy" @click="decide(item,true)">接受聊天</button>
          <button :disabled="busy" @click="replying=item.id;draft=''">回复</button>
          <button :disabled="busy" @click="decide(item,false)">拒绝</button>
          <button :disabled="busy" class="dm-warn" @click="block(item)">拉黑</button>
        </div>
        <form v-if="replying===item.id" @submit.prevent="decide(item,true,draft.trim())">
          <textarea v-model="draft" aria-label="回复请求" rows="2" :disabled="busy"/>
          <button :disabled="busy || !draft.trim() || Array.from(draft.trim()).length>2000">接受并回复</button>
          <button type="button" :disabled="busy" @click="replying=''">取消</button>
        </form>
      </template>
    </article>
    <button v-if="page>1" :disabled="busy" @click="perform(()=>load(processed,page-1))">上一页</button>
    <button v-if="page*20<total" :disabled="busy" @click="perform(()=>load(processed,page+1))">下一页</button>
  </section>
</template>
