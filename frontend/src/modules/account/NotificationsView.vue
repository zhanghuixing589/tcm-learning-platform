<script setup lang="ts">
import {computed,nextTick,onBeforeUnmount,ref,watch} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {useSessionStore} from '../../shared/stores/session'
import {useUpdates} from '../messaging/realtime'
import {useMessaging} from '../messaging/availability'
import {notificationApi,notificationPath,interactionTabs,type Notification,type Preferences} from './notificationApi'
import {communityError} from '../community/editor'
import {useGovernancePage} from '../community/useGovernancePage'
import CommunityPageBar from '../community/CommunityPageBar.vue'
import MessageNav from '../messaging/MessageNav.vue'
import NoticeCard from '../messaging/NoticeCard.vue'
import '../messaging/notices.css'

const session=useSessionStore(),route=useRoute(),router=useRouter(),direct=useMessaging()
const {COMMENTS_MENTIONS,REACTIONS,FOLLOWS}=interactionTabs
const primary={COMMENTS_MENTIONS,REACTIONS,FOLLOWS}
const extra={BUSINESS:'业务通知',SYSTEM:'系统通知',INTERACTION:'全部互动',ALL:'全部通知'}
const more=ref(false)
const section=computed(()=>String(route.params.category||
  (route.path==='/account/notifications'||route.query.subcategory?'ALL':'COMMENTS_MENTIONS')).toUpperCase())
const category=computed(()=>section.value in interactionTabs?'INTERACTION':section.value||'ALL')
const sub=computed(()=>section.value in interactionTabs?section.value:String(route.query.subcategory||'')||undefined)
const page=computed(()=>Number(route.query.page||1)),status=computed(()=>String(route.query.status||'ALL'))
const tabs={...extra,...interactionTabs}
const systemTabs={ANNOUNCEMENTS:'平台公告',SECURITY:'账号安全',IDENTITY:'身份与权限',PLATFORM:'平台提醒'}
const businessTabs=computed(()=>{
  const options:Record<string,string>={KNOWLEDGE:'知识贡献',SCIENCE:'科普创作',SOURCES:'来源资料',COMMUNITY:'社区与圈子',GOVERNANCE:'举报与申诉'}
  const workPermissions=['community:case:manage','community:appeal:review','system:role:manage','science:professional:review']
  if(session.user?.permissions.some(p=>workPermissions.includes(p)))options.TASKS='工作任务'
  return options
})
const controls={COMMENTS:'评论与回复',LIKES:'点赞',BOOKMARKS:'收藏',FOLLOWS:'关注',MENTIONS:'提及'}
const label=computed(()=>tabs[(section.value||'ALL') as keyof typeof tabs])
const {value,loading,error,reload}=useGovernancePage([page,status,category,sub],()=>notificationApi.list(page.value,status.value,category.value,sub.value))
const prefs=ref<Preferences>(),settings=ref(false),actionError=ref(''),busy=ref(false),changed=ref(false)
const selected=ref<string[]>([]),expanded=ref<string[]>([]),editing=new Set<string>()
const {refresh}=useUpdates(async changes=>{
  if(!changes || changes.some(c=>c.type.startsWith('NOTIFICATION'))){
    if(busy.value || editing.size || selected.value.length || value.value)changed.value=true
    else await reload()
  }
})
let epoch=0
async function loadPreferences(){
  const ticket=epoch
  if(!session.user)return
  try{
    const result=await notificationApi.preferences()
    if(ticket===epoch)prefs.value=result
  }catch(e){if(ticket===epoch && settings.value)actionError.value=communityError(e)}
}
watch([()=>session.user?.id,()=>route.fullPath],()=>{
  more.value=false
  ++epoch
  selected.value=[]
  expanded.value=[]
  editing.clear()
  changed.value=busy.value=settings.value=false
  actionError.value=''
  prefs.value=undefined
  void loadPreferences()
},{immediate:true})
onBeforeUnmount(()=>++epoch)
const groups=computed(()=>{
  const days=new Map<string,Notification[]>()
  const groups:{day:string;items:Notification[]}[]=[]
  for(const n of value.value?.items??[]){
    if(n.subcategory!=='FOLLOWS'){groups.push({day:'',items:[n]});continue}
    const day=new Date(n.createdAt).toLocaleDateString('zh-CN',{timeZone:'Asia/Shanghai'})
    if(!days.has(day)){
      const items:Notification[]=[]
      days.set(day,items)
      groups.push({day,items})
    }
    days.get(day)!.push(n)
  }
  return groups
})
function toggle(list:string[],id:string){const index=list.indexOf(id);if(index<0)list.push(id);else list.splice(index,1)}
async function update(){
  selected.value=[]
  changed.value=false
  editing.clear()
  await reload()
}
async function run(operation:()=>Promise<unknown>,reloadAfter=true){
  if(busy.value)return
  const ticket=epoch
  busy.value=true
  actionError.value=''
  try{
    await operation()
    if(ticket!==epoch)return
    window.dispatchEvent(new Event('notifications-changed'))
    refresh()
    if(reloadAfter)await update()
  }catch(e){if(ticket===epoch)actionError.value=communityError(e)}
  finally{if(ticket===epoch)busy.value=false}
}
function read(n:Notification,open:boolean){
  const ticket=epoch
  void run(async()=>{
    const fresh=await notificationApi.read(n.id,n)
    if(ticket!==epoch)return
    const path=notificationPath(fresh.relativePath)
    if(open && path){
      sessionStorage.setItem(scrollKey(),String(window.scrollY))
      await router.push(path)
    }
  })
}
function scrollKey(){return 'notice-scroll:'+session.user?.id+':'+route.fullPath}
watch(value,async result=>{
  if(!result)return
  const key=scrollKey(),saved=sessionStorage.getItem(key)
  if(saved!=null){
    sessionStorage.removeItem(key)
    await nextTick()
    if(value.value===result)window.scrollTo(0,Number(saved))
  }
})
function readAll(all=false){
  const snapshot=value.value?.snapshot
  if(snapshot)void run(()=>notificationApi.readAll(snapshot,all?undefined:category.value,all?undefined:sub.value))
}
function mute(id:string){
  const ticket=epoch
  void run(async()=>{
    const saved=await notificationApi.mute(id,!prefs.value?.muted.includes(id))
    if(epoch===ticket)prefs.value=saved
  },false)
}
function saveSettings(){
  const ticket=epoch
  void run(async()=>{
    const saved=await notificationApi.save(prefs.value!)
    if(ticket===epoch){prefs.value=saved;settings.value=false}
  },false)
}
function link(key:string){
  if(key==='ALL')return '/account/notifications'
  return '/messages/notifications'+(key==='COMMENTS_MENTIONS'?'':'/'+key.toLowerCase())
}
</script>
<template>
  <div class="notice-center">
    <MessageNav v-if="direct" class="notice-side" current="notifications"/>
    <section class="notice-feed" :aria-label="label">
      <nav class="notice-tabs" aria-label="通知分类">
        <RouterLink v-for="(text,key) in primary" :key="key" :to="link(key)" :aria-current="section===key?'page':undefined">{{text}}</RouterLink>
        <button aria-controls="notice-extra" :aria-expanded="more" :class="{current:!(section in primary)}" @click="more=!more">
          {{section in primary?'更多':label}}<svg width="14" height="14" viewBox="0 0 16 16" aria-hidden="true"><path d="m3 6 5 5 5-5" fill="none" stroke="currentColor" stroke-width="1.6"/></svg>
        </button>
      </nav>
      <nav v-if="more" id="notice-extra" class="notice-filters" aria-label="更多通知分类">
        <RouterLink v-for="(text,key) in extra" :key="key" :to="link(key)" :aria-current="section===key?'page':undefined" @click="more=false">{{text}}</RouterLink>
      </nav>
      <form v-if="settings" class="notice-settings" @submit.prevent="saveSettings">
        <h2>互动设置</h2>
        <template v-if="prefs">
          <label>谁可以提及我
            <select v-model="prefs.mentionScope"><option value="EVERYONE">所有人</option><option value="FOLLOWING">我关注的人</option><option value="MUTUAL">互相关注</option><option value="NOBODY">无人</option></select>
          </label>
          <fieldset><legend>关闭以下提醒</legend><label v-for="(text,key) in controls" :key="key"><input type="checkbox" v-model="prefs.disabled" :value="key"> {{text}}</label></fieldset>
          <button v-for="id in prefs.muted" :key="id" type="button" @click="mute(id)">恢复作品 #{{id}} 提醒</button>
          <button class="notice-primary" :disabled="busy">保存设置</button>
        </template>
      </form>
      <nav v-if="category==='SYSTEM'||category==='BUSINESS'" aria-label="通知子分类" class="notice-filters">
        <button :aria-pressed="!sub" @click="router.push({query:{status}})">全部分类</button>
        <button v-for="(text,key) in category==='SYSTEM'?systemTabs:businessTabs" :key="key"
          :aria-pressed="sub===key" @click="router.push({query:{status,subcategory:key}})">{{text}}</button>
      </nav>
      <div class="notice-filters notice-tools">
        <button v-for="(text,key) in {ALL:'全部',UNREAD:'未读',READ:'已读'}" :key="key" :aria-pressed="status===key" @click="router.push({query:{status:key,subcategory:route.query.subcategory}})">{{text}}</button>
        <span class="notice-spacer"></span>
        <button :disabled="busy || !value?.snapshot" @click="readAll()">{{category==='ALL'?'全部通知已读':'当前分类已读'}}</button>
        <button v-if="category!=='ALL'" :disabled="busy || !value?.snapshot" @click="readAll(true)">全部通知已读</button>
        <button :aria-expanded="settings" @click="settings=!settings;if(settings)loadPreferences()">互动设置</button>
      </div>
      <div v-if="selected.length || changed" class="notice-filters">
        <button v-if="selected.length" :disabled="busy" @click="run(()=>notificationApi.hide([...selected]))">隐藏已选（{{selected.length}}）</button>
        <button v-if="changed" @click="update">有新动态，刷新</button>
      </div>
      <p v-if="actionError" role="alert">{{actionError}}</p>
      <p v-if="error" role="alert">{{error}} <button @click="update">重新加载</button></p>
      <p v-if="loading" role="status">正在加载…</p>
      <template v-if="value">
        <p v-if="!value.items.length" class="notice-empty">暂无{{status==='UNREAD'?'未读':status==='READ'?'已读':''}}通知<button v-if="page>1" @click="router.push({query:{...route.query,page:1}})">返回第一页</button></p>
        <template v-for="group in groups" :key="group.day||group.items[0].id">
          <button v-if="(group.items[0].dayFollowCount??group.items.length)>5" class="notice-collapse" :aria-expanded="expanded.includes(group.day)" @click="toggle(expanded,group.day)">
            {{group.day}} · {{group.items[0].dayFollowCount??group.items.length}} 人关注了你<span v-if="(group.items[0].dayFollowCount??0)>group.items.length">（本页 {{group.items.length}} 人）</span> · {{expanded.includes(group.day)?'收起':'展开'}}
          </button>
          <template v-if="(group.items[0].dayFollowCount??group.items.length)<=5 || expanded.includes(group.day)">
            <NoticeCard v-for="n in group.items" :key="n.id" :n="n" :selected="selected.includes(n.id)" :busy="busy"
              :muted="!!n.resourceId && !!prefs?.muted.includes(n.resourceId)" @select="toggle(selected,n.id)"
              @editing="v=>v?editing.add(n.id):editing.delete(n.id)" @read="open=>read(n,open)"
              @acknowledge="run(()=>notificationApi.acknowledge(n.id,n.announcementVersionId!))"
              @mute="mute(n.resourceId!)" @hide="run(()=>notificationApi.hide([n.id]))"/>
          </template>
        </template>
        <CommunityPageBar :result="value" label="通知分页" @change="router.push({query:{...route.query,page:$event}})"/>
      </template>
    </section>
  </div>
</template>
