<script setup lang="ts">
import {ref,watch,onBeforeUnmount,onMounted,nextTick} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {useSessionStore} from '../shared/stores/session'
import {notificationApi,notificationPath,noticeTabs,type NoticePage,type Notification} from '../modules/account/notificationApi'
import {errorMessage} from '../shared/api/client'
import {useUpdates} from '../modules/messaging/realtime'
const {summary}=useUpdates()
import UrgentNotice from '../modules/messaging/UrgentNotice.vue'
import AccountIcon from '../modules/account/AccountIcon.vue'

const session=useSessionStore(),route=useRoute(),router=useRouter()
const count=ref<number|null>(null),open=ref(false),tab=ref('ALL'),page=ref<NoticePage>()
const panel=ref<HTMLElement>(),trigger=ref<HTMLAnchorElement>(),busy=ref(false),error=ref('')
let epoch=0,request=0
async function reload(){
  const ticket=++epoch
  if(!session.user)return
  try{
    const result=await notificationApi.count()
    if(ticket===epoch)count.value=result
  }catch{if(ticket===epoch)count.value=null}
}
async function show(category:string){
  tab.value=category
  open.value=true
  page.value=undefined
  error.value=''
  const ticket=++request
  try{
    const result=await notificationApi.list(1,'ALL',category,undefined,10)
    if(ticket===request)page.value=result
  }catch(e){if(ticket===request)error.value=errorMessage(e)}
}
function close(focus=false){
  ++request
  open.value=false
  page.value=undefined
  if(focus)void nextTick(()=>trigger.value?.focus())
}
function toggle(e:MouseEvent){
  if(!session.user || e.ctrlKey || e.metaKey || e.shiftKey)return
  e.preventDefault()
  if(open.value)close()
  else void show('ALL')
}
function outside(e:Event){
  if(open.value && !panel.value?.contains(e.target as Node))close()
}
function changed(){void reload()}
async function read(n?:Notification){
  if(busy.value || !page.value)return
  const ticket=request
  busy.value=true
  error.value=''
  try{
    const fresh=n?await notificationApi.read(n.id,n):undefined
    if(!n && page.value.snapshot)await notificationApi.readAll(page.value.snapshot,tab.value)
    if(ticket!==request)return
    window.dispatchEvent(new Event('notifications-changed'))
    const path=notificationPath(fresh?.relativePath??null)
    if(fresh?.announcementVersionId){close();await router.push('/messages/notifications/system')}
    else if(path){close();await router.push(path)}
    else await show(tab.value)
  }catch(e){if(ticket===request)error.value=errorMessage(e)}
  finally{busy.value=false}
}
watch([()=>session.user?.id,()=>route.fullPath],()=>{
  close()
  count.value=null
  void reload()
},{immediate:true})
onMounted(()=>{
  window.addEventListener('notifications-changed',changed)
  document.addEventListener('pointerdown',outside)
  document.addEventListener('focusin',outside)
})
onBeforeUnmount(()=>{
  ++epoch
  ++request
  document.removeEventListener('pointerdown',outside)
  document.removeEventListener('focusin',outside)
  window.removeEventListener('notifications-changed',changed)
})
</script>
<template>
  <div ref="panel" class="notice-bell" @keydown.esc.prevent.stop="close(true)">
    <UrgentNotice v-if="session.user" :key="session.user.id"/>
    <a ref="trigger" :href="session.user?'/account/notifications':'/login?redirect=/account/notifications'" class="portal-capability"
       :aria-label="count===null?'消息通知':'消息通知，'+count+'条未读'" :aria-expanded="open" @click="toggle">
      <AccountIcon name="bell" :size="21"/><span>通知<small v-if="count && summary?.settings?.options?.badgeEnabled!==false">{{count>99?'99+':count}} 条未读</small></span>
    </a>
    <section v-if="open" class="notice-pop" aria-label="最近通知">
      <header><strong>通知</strong><button :disabled="!page?.snapshot || busy" @click="read()">当前分类已读</button></header>
      <nav><button v-for="(label,key) in noticeTabs" :key="key" :aria-pressed="key===tab" @click="show(key)">{{label}}</button></nav>
      <div class="notice-recent">
        <p v-if="error" role="alert">{{error}} <button @click="show(tab)">重试</button></p>
        <p v-else-if="!page" role="status">正在加载…</p>
        <p v-else-if="!page.items.length">暂无通知</p>
        <button v-for="n in page?.items" :key="n.id" class="preview-row" :disabled="busy" @click="read(n)">
          <span :class="{unread:!n.readAt}"><strong v-if="n.priority==='URGENT' || n.priority==='IMPORTANT'">{{n.priority==='URGENT'?'紧急':'重要'}} · </strong>{{n.title}} <b v-if="n.newCount">+{{n.newCount}}</b></span>
          <small>{{n.actor?.nickname || n.preview || n.body}}</small>
        </button>
      </div>
      <RouterLink :to="tab==='ALL'?'/account/notifications':'/messages/notifications/'+tab.toLowerCase()" @click="close()">查看全部通知 →</RouterLink>
    </section>
  </div>
</template>
<style scoped>
.notice-bell{position:relative}
.notice-pop{position:absolute;top:calc(100% + 12px);right:-64px;z-index:110;width:min(368px,94vw);border-radius:16px;border:1px solid var(--line);background:var(--paper,#fffefa);color:var(--ink);padding:16px;box-shadow:0 12px 38px #142c2224;text-align:left}
.notice-pop header,.notice-pop nav{display:flex;align-items:center;justify-content:space-between;gap:4px}
.notice-pop button{background:transparent;color:var(--ink);font:inherit;font-size:14px;border:0;padding:8px;cursor:pointer}
.notice-pop button:disabled{opacity:.55}
.notice-pop nav button[aria-pressed=true]{border-radius:20px;background:#e4efe6;color:#204f3c}
.notice-recent{max-height:min(48dvh,410px);overflow:auto;min-height:64px;white-space:normal;overflow-wrap:anywhere}
.notice-pop .preview-row{width:100%;border-top:1px solid var(--line);display:grid;gap:4px;min-width:0;text-align:left}
.preview-row small{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;color:var(--muted)}
.unread:before{content:"";display:inline-block;background:var(--primary);border-radius:50%;width:7px;height:7px;margin-right:7px}
.notice-pop>a{display:block;text-align:center;font-size:14px;padding:12px 0 0;color:var(--primary)}
@media(max-width:760px){.notice-pop{position:fixed;top:72px;left:3vw;right:auto;width:94vw;max-height:calc(100dvh - 86px);overflow:auto}}
</style>
