<script setup lang="ts">
import {ref,watch,onBeforeUnmount} from 'vue'
import {errorMessage} from '../../shared/api/client'
import {useSessionStore} from '../../shared/stores/session'
import {useMessaging} from './availability'
import {directApi,shareLabels,type ShareCard,type ShareTarget,type Conversation} from './directApi'
import SharePreview from './SharePreview.vue'

const props=defineProps<{target?:ShareTarget; conversation?:string}>()
const emit=defineEmits<{sent:[]}>()
const enabled=useMessaging(),session=useSessionStore()
const dialog=ref<HTMLDialogElement>()
const q=ref(''),source=ref('ALL'),type=ref(''),page=ref(1),note=ref('')
const cards=ref<ShareCard[]>([]),peers=ref<Conversation[]>([])
const chosen=ref<ShareCard>(),recipient=ref<Conversation>()
const more=ref(false),loading=ref(false),sending=ref(false),error=ref(''),sent=ref(false)
let epoch=0,retry:{payload:string;key:string}|undefined
function close(){
  ++epoch
  if(dialog.value?.open)dialog.value.close()
  chosen.value=recipient.value=undefined
  cards.value=[]
  peers.value=[]
  note.value=q.value=type.value=error.value=''
  source.value='ALL'
  retry=undefined
}
watch(()=>[session.user?.id,enabled.value,props.conversation,props.target?.targetType,props.target?.targetId,props.target?.targetVersionId],()=>{
  sent.value=false
  close()
},{flush:'sync'})
onBeforeUnmount(close)
async function load(p=1){
  const ticket=++epoch
  more.value=false
  page.value=p
  loading.value=true
  error.value=''
  chosen.value=recipient.value=undefined
  cards.value=[]
  peers.value=[]
  try{
    if(props.target){
      const rows=await directApi.recipients(q.value,p)
      if(ticket===epoch){
        peers.value=rows.items
        more.value=rows.hasMore
      }
    }else{
      const rows=await directApi.targets({source:source.value,type:type.value,q:q.value,page:p})
      if(ticket===epoch){
        cards.value=rows
        more.value=rows.length===20
      }
    }
  }catch(e){if(ticket===epoch) error.value=errorMessage(e)}
  finally{if(ticket===epoch) loading.value=false}
}
function open(){
  sent.value=false
  dialog.value?.showModal()
  void load()
}
async function send(){
  const id=props.conversation??recipient.value?.id
  const target=props.target??chosen.value
  if(!id || !target?.targetType || !target.targetId || sending.value)return
  const share={targetType:target.targetType,targetId:target.targetId,targetVersionId:target.targetVersionId,note:note.value}
  const payload=JSON.stringify([id,share])
  if(retry?.payload!==payload)retry={payload,key:crypto.randomUUID()}
  sending.value=true
  error.value=''
  const ticket=epoch
  try{
    await directApi.share(id,share,retry.key)
    if(ticket!==epoch)return
    close()
    sent.value=true
    emit('sent')
  }catch(e){if(ticket===epoch)error.value=errorMessage(e)}
  finally{sending.value=false}
}
</script>
<template>
  <button v-if="conversation || enabled" type="button" :class="{'library-secondary':target,'dm-icon':conversation}" :aria-label="conversation ? '＋ 分享' : undefined" :title="conversation ? '分享站内内容' : undefined" @click="open"><slot>{{target?'分享给好友':'＋ 分享'}}</slot></button>
  <small v-if="target && sent" role="status">已分享</small>
  <Teleport v-if="conversation || enabled" to="body">
    <dialog ref="dialog" aria-label="站内分享" @cancel.prevent="!sending && close()">
      <header><strong>{{target?'分享给好友':'分享站内内容'}}</strong><button type="button" :disabled="sending" @click="close">关闭</button></header>
      <form @submit.prevent="load()">
        <div v-if="!target">
          <select v-model="source" aria-label="内容来源" :disabled="sending" @change="load()">
            <option value="ALL">站内搜索</option><option value="BOOKMARK">我的收藏</option>
            <option value="HISTORY">最近浏览</option><option value="MINE">我的发布</option>
          </select>
          <select v-model="type" aria-label="分享类型" :disabled="sending" @change="load()">
            <option value="">全部类型</option><option v-for="(label,key) in shareLabels" :key="key" :value="key">{{label}}</option>
          </select>
        </div>
        <div><input v-model="q" type="search" maxlength="100" :disabled="sending" :placeholder="target?'搜索正常会话中的用户昵称':'输入标题或名称'" aria-label="搜索分享对象"><button :disabled="sending">搜索</button></div>
      </form>
      <p v-if="target">仅可发送到正常会话</p>
      <section :key="page">
        <p v-if="loading" role="status">正在加载…</p>
        <button v-for="c in peers" :key="c.id" :aria-pressed="recipient?.id===c.id" :disabled="sending" @click="recipient=c">{{c.peer.nickname}}</button>
        <button v-for="c in cards" :key="c.targetType+'-'+c.targetId" :aria-pressed="chosen===c" :disabled="sending" @click="chosen=c"><SharePreview :card="c"/></button>
        <p v-if="!loading && !error && !cards.length && !peers.length">暂无可选项</p>
      </section>
      <footer v-if="page>1 || more">
        <button :disabled="sending || page===1" @click="load(page-1)">上一页</button>{{page}}
        <button :disabled="sending || !more" @click="load(page+1)">下一页</button>
      </footer>
      <textarea v-model="note" rows="2" placeholder="附言（选填）" aria-label="分享附言" :disabled="sending"/>
      <p v-if="error" role="alert">{{error}}</p>
      <footer><span>{{chosen?.title??recipient?.peer.nickname}}</span><button class="send" :disabled="sending || (!chosen && !recipient)" @click="send">{{sending?'发送中…':'发送分享'}}</button></footer>
    </dialog>
  </Teleport>
</template>
<style scoped>
dialog{width:min(92vw,440px);max-height:90dvh;padding:20px;border:1px solid var(--line);border-radius:16px;background:var(--paper);color:var(--ink);overflow:auto}
dialog::backdrop{background:#132f265e}
header,footer,form div{display:flex;align-items:center;justify-content:space-between;gap:8px;margin:6px 0}
section{max-height:34dvh;overflow:auto;margin:12px 0}
section button,textarea{display:block;width:100%;text-align:left;overflow-wrap:anywhere}
input,select{flex:1;min-width:0}
button,select,input,textarea{border:1px solid var(--line);border-radius:8px;padding:8px;background:transparent;color:inherit;font:inherit}
button{cursor:pointer;flex-shrink:0}
button:disabled{opacity:.5;cursor:default}
button[aria-pressed=true]{border-color:#34735c;background:#eaf3eb;color:#214639}
.send{background:#275b48;color:white}
footer span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
[role=alert]{color:#a33324}
</style>
