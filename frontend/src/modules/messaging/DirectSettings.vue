<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, nextTick, computed, watch } from 'vue'
import { errorMessage } from '../../shared/api/client'
import {notificationApi,type Preferences} from '../account/notificationApi'
import { directApi, type Peer, type Scope, type Settings, type Options } from './directApi'

import './notices.css'
import AccountIcon from '../account/AccountIcon.vue'
import { useUpdates } from './realtime'

const emit=defineEmits<{changed:[]}>()
const settings=ref<Settings>(), blocked=ref<Peer[]>([])
const busy=ref(false), error=ref(''), note=ref('')
const scopes:Record<Scope,string>={ EVERYONE:'允许所有人',FOLLOWING:'仅我关注的人',MUTUAL:'仅互相关注的人',NOBODY:'关闭私信' }
const interaction=ref<Preferences>()
const options=computed(()=>settings.value?.options)
const tabs={chat:'私信设置',alerts:'通知提醒',blocks:'黑名单'}
const tab=ref<keyof typeof tabs>('chat')
const groups=[
  {tab:'chat',title:'私信提醒',items:{requestAlert:'陌生人消息提醒',previewEnabled:'在提醒中显示私信正文'}},
  {tab:'alerts',title:'系统与业务',items:{announcementsEnabled:'普通公告',circlesEnabled:'圈子动态',tasksEnabled:'工作任务'}},
  {tab:'alerts',title:'提醒方式',items:{badgeEnabled:'数字角标',toastEnabled:'站内浮窗',dmSound:'私信提示音',noticeSound:'通知提示音',desktopEnabled:'浏览器桌面通知'}}
] as const
const visibleGroups=computed(()=>groups.filter(group=>group.tab===tab.value))
const channels={COMMENTS:'评论与回复',LIKES:'点赞',BOOKMARKS:'收藏',FOLLOWS:'关注',MENTIONS:'提及'}
const desktopReady=()=>typeof Notification!=='undefined' && Notification.permission==='granted'
const quiet={OFF:'关闭',H1:'1 小时',H8:'8 小时',H24:'24 小时',DAILY:'每天固定时段',ALWAYS:'持续开启'}
const retention={OFF:'不自动清理',D30:'30 天前',D90:'90 天前',D180:'180 天前',Y1:'1 年前'}
let live=true,epoch=0,pending=false
onBeforeUnmount(()=>{live=false})
async function reload(){
  const ticket=++epoch
  const [current,people,prefs]=await Promise.all([directApi.settings(),directApi.blocks(),notificationApi.preferences().catch(()=>undefined)])
  if(!live || ticket!==epoch)return
  settings.value=current
  blocked.value=people
  interaction.value=prefs
}
const {refresh}=useUpdates(async changes=>{
  if(changes && !changes.some(c=>c.type==='SETTINGS_CHANGED'))return
  if(busy.value){pending=true;return}
  await reload()
})
async function run(fn:()=>Promise<void>){
  if(busy.value)return
  const focus=document.activeElement
  ++epoch
  busy.value=true
  note.value=error.value=''
  try {await fn()} catch(e){
    error.value=errorMessage(e)
    if(settings.value)pending=true
  } finally {
    busy.value=false
    await nextTick()
    if(error.value && focus instanceof HTMLElement)focus.focus({preventScroll:true})
    if(pending && live){
      pending=false
      await reload().catch(()=>{})
    }
  }
}
function load(){void run(reload)}
onMounted(load)
watch(note,(message,_,cleanup)=>{
  if(!message)return
  const timer=window.setTimeout(()=>{note.value=''},2500)
  cleanup(()=>window.clearTimeout(timer))
})
watch(()=>settings.value?.quietUntil,(until,_,cleanup)=>{
  if(!until)return
  const delay=Date.parse(until)-Date.now()
  if(delay<0)return
  const timer=window.setTimeout(()=>{
    if(busy.value)pending=true
    else void reload().catch(()=>{})
  },delay+1000)
  cleanup(()=>window.clearTimeout(timer))
})
function save(change:Partial<Settings>){
  const current=settings.value!
  return run(async()=>{
    settings.value=await directApi.save({dmScope:current.dmScope,lockVersion:current.lockVersion,...change})
    note.value=change.dmScope?'接收范围已保存':'已保存'
    if(change.reset)await reload()
    refresh()
  })
}
function select(e:Event,key:'dmScope'|keyof Options){
  const el=e.target as HTMLSelectElement
  const value=el.value
  if(key==='dmScope'){
    el.value=settings.value!.dmScope
    void save({dmScope:value as Scope})
    return
  }
  el.value=String(options.value![key])
  if(key==='retentionMode' && value!=='OFF' &&
    !confirm('定期清理会移除本人在所选期限前的聊天记录，清理后无法恢复。确认开启？'))return
  void save({options:{...options.value!,[key]:value}})
}
async function toggle(e:Event,key:string){
  const el=e.target as HTMLInputElement
  const value=el.checked
  el.checked=!value
  if(key==='desktopEnabled' && value){
    try{
      if(!('Notification' in window) || Notification.permission==='denied' ||
        (Notification.permission!=='granted' && await Notification.requestPermission()!=='granted')){
        throw new Error()
      }
    }catch{
      note.value=''
      error.value='浏览器未授权桌面通知。可在浏览器网站设置中授权，站内提醒不受影响。'
      return
    }
    if(!live)return
  }
  await save({options:{...options.value!,[key]:value}})
}
function interact(e:Event,key?:string){
  const el=e.target as HTMLInputElement
  const p=interaction.value!
  const next={...p}
  if(key){
    next.disabled=el.checked?p.disabled.filter(k=>k!==key):[...p.disabled,key]
    el.checked=!el.checked
  }else{
    next.mentionScope=el.value
    el.value=p.mentionScope
  }
  void run(async()=>{
    interaction.value=await notificationApi.save(next)
    settings.value=await directApi.settings()
    note.value='已保存'
    refresh()
  })
}
function reset(){
  if(confirm('恢复私信范围、互动、提醒、聊天和清理默认值，所有人将可发起私信和提及。保留黑名单、静音会话、屏蔽作品和已有草稿，不恢复已清理内容。'))void save({reset:true})
}
function restore(id:string,thread:boolean){
  void run(async()=>{
    if(thread)await directApi.mute(id,false)
    else await notificationApi.mute(id,false)
    await reload()
    refresh()
  })
}
function unblock(peer:Peer) {
  if (!window.confirm('解除拉黑不会恢复关注关系。确认解除？')) return
  void run(async()=>{
    await directApi.unblock(peer.id)
    blocked.value=blocked.value.filter(item=>item.id!==peer.id)
    if(live) emit('changed')
  })
}
</script>
<template>
  <section class="notice-feed dm-preferences" aria-label="消息偏好与隐私">
    <nav class="notice-tabs" aria-label="消息设置分类">
      <button v-for="(name,key) in tabs" :key="key" :aria-pressed="tab===key" @click="tab=key">{{name}}</button>
      <button class="reload" aria-label="刷新" title="刷新" :disabled="busy" @click="load"><AccountIcon name="refresh" :size="17"/></button>
    </nav>
    <p v-if="error" role="alert">{{error}}</p>
    <p v-else-if="note || busy" role="status">{{busy?'处理中…':note}}</p>
    <template v-if="settings">
      <fieldset v-if="tab==='chat'" :disabled="busy">
        <legend>接收范围</legend>
      <label>谁可以给我发私信
        <select :value="settings.dmScope" :disabled="busy" @change="select($event,'dmScope')">
          <option v-for="(name,key) in scopes" :key="key" :value="key">{{name}}</option>
        </select>
      </label>
        <small>修改后对已有会话立即生效，历史消息会保留。允许所有人时，陌生人的首条消息会进入「陌生人消息」。</small>
      </fieldset>
      <template v-if="options && tab!=='blocks'">
        <fieldset v-for="group in visibleGroups" :key="group.title" :disabled="busy">
          <legend>{{group.title}}</legend>
          <label v-for="(label,key) in group.items" :key="key">{{label}}
            <input type="checkbox" :checked="!!options[key as keyof Options]" @change="toggle($event,key)"/>
          </label>
          <small v-if="group.title==='系统与业务'">关闭提醒仍可查看通知。账号安全、重要业务与举报处罚始终接收。</small>
          <small v-if="group.title==='提醒方式'">桌面通知还需本机授权。关闭页面后不推送。提示音受浏览器播放限制。</small>
          <small v-if="group.title==='提醒方式' && options.desktopEnabled && !desktopReady()">此设备尚未授权桌面通知，请在浏览器网站设置中允许。</small>
        </fieldset>
        <template v-if="tab==='alerts'">
          <fieldset v-if="interaction" :disabled="busy">
            <legend>互动提醒</legend>
            <label>谁可以提及我<select :value="interaction.mentionScope" @change="interact($event)">
              <option value="EVERYONE">所有人</option><option value="FOLLOWING">我关注的人</option>
              <option value="MUTUAL">互相关注</option><option value="NOBODY">无人</option>
            </select></label>
            <label v-for="(label,key) in channels" :key="key">{{label}}
              <input type="checkbox" :checked="!interaction.disabled.includes(key)" @change="interact($event,key)"/>
            </label>
            <button v-for="id in interaction.muted" :key="id" @click="restore(id,false)">恢复作品 #{{id}} 提醒</button>
          </fieldset>
          <p v-else>互动偏好加载失败，请刷新重试。</p>
          <fieldset :disabled="busy">
            <legend>免打扰</legend>
            <label>暂停提醒<select :value="options.quietMode" @change="select($event,'quietMode')">
              <option v-for="(name,key) in quiet" :key="key" :value="key">{{name}}</option>
            </select></label>
            <template v-if="options.quietMode==='DAILY'">
              <label>开始（北京时间）<input type="time" :value="options.quietStart" @change="select($event,'quietStart')"/></label>
              <label>结束{{options.quietEnd<options.quietStart?'（次日）':''}}<input type="time" :value="options.quietEnd" @change="select($event,'quietEnd')"/></label>
            </template>
            <small v-if="settings.quietUntil">截止 {{new Date(settings.quietUntil).toLocaleString()}}</small>
            <small>暂停声音、浮窗和桌面通知，紧急安全提醒除外。未读记录保留。</small>
            <button v-for="id in settings.mutedThreads" :key="id" @click="restore(id,true)">取消会话 #{{id}} 静音</button>
          </fieldset>
        </template>
        <fieldset v-else :disabled="busy">
          <legend>聊天与历史记录</legend>
          <label>发送快捷键<select :value="options.sendShortcut" @change="select($event,'sendShortcut')">
            <option value="ENTER">Enter</option><option value="CTRL_ENTER">Ctrl + Enter</option>
          </select></label>
          <label>自动保存本地草稿<input type="checkbox" :checked="options.saveDrafts" @change="toggle($event,'saveDrafts')"/></label>
          <small>草稿仅保存在这台设备，关闭后不再保存新内容。已有草稿仍保留。</small>
          <label>定期清理本人聊天记录<select :value="options.retentionMode" @change="select($event,'retentionMode')">
            <option v-for="(name,key) in retention" :key="key" :value="key">{{name}}</option>
          </select></label>
          <small>仅清理本人视角的正常会话记录，不影响对方。已清理的内容无法恢复。</small>
        </fieldset>
        <footer class="pref-footer">
          <small>修改后自动保存</small>
          <button :disabled="busy" @click="reset">恢复默认设置</button>
        </footer>
      </template>
      <template v-if="tab==='blocks'">
        <p class="block-info">拉黑会解除双方关注，禁止私信、重新关注和直接评论回复。</p>
        <div v-if="!blocked.length" class="block-empty">
          <AccountIcon name="block" :size="36"/>
          <strong>黑名单为空</strong>
        </div>
        <div v-for="peer in blocked" :key="peer.id" class="block-row">
          <strong>{{peer.nickname}}</strong>
          <button :disabled="busy" @click="unblock(peer)">解除拉黑</button>
        </div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.dm-preferences{font-size:15px;line-height:1.6;color:#263e34}
.notice-tabs .reload{margin-left:auto;padding:0 12px;color:#536960}
.dm-preferences fieldset{min-width:0;padding:20px 0;border:0;border-bottom:1px solid var(--line);margin:0}
.dm-preferences legend{float:left;width:100%;font-size:16px;font-weight:650;margin-bottom:8px;padding:0}
.dm-preferences label,.block-row,.pref-footer{clear:both;display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;min-height:46px;gap:8px}
.dm-preferences label{cursor:pointer}
.dm-preferences small,.block-info{display:block;color:#61736a;font-size:13px;line-height:1.7;margin:3px 0 8px}
.dm-preferences :is(select,input[type=time]){font:inherit;font-size:14px;max-width:100%;border:1px solid #d9e3dd;border-radius:9px;background:white;color:inherit;padding:7px 10px;cursor:pointer}
.dm-preferences input[type=checkbox]{appearance:none;display:grid;align-items:center;flex:none;width:40px;height:24px;padding:3px;margin:0;border:0;border-radius:16px;background:#c6cfca;cursor:pointer}
.dm-preferences input[type=checkbox]::after{content:'';width:18px;height:18px;border-radius:50%;background:white;box-shadow:0 1px 3px #0002}
.dm-preferences input[type=checkbox]:checked{background:#287357}
.dm-preferences input[type=checkbox]:checked::after{justify-self:end}
.dm-preferences :focus-visible{outline:2px solid #287357;outline-offset:3px}
.dm-preferences :disabled{cursor:default}
.dm-preferences [role]{position:sticky;top:var(--portal-header-height,88px);z-index:1;background:#fff4ef;padding:8px 12px;border-radius:10px;font-size:14px}
.dm-preferences [role=status]{position:fixed;top:auto;bottom:24px;left:50%;transform:translateX(-50%);margin:0;white-space:nowrap;pointer-events:none;background:#214b3e;color:white;border-radius:24px;padding:9px 18px;z-index:10}
.pref-footer,.block-info{margin-top:16px}
.pref-footer small{margin:0}
.dm-preferences .pref-footer button,.dm-preferences .block-row button{border:1px solid #dde6e1}
.block-row{border-bottom:1px solid var(--line);padding:14px 0}
.block-empty{display:grid;justify-items:center;gap:10px;padding-top:12vh;color:#739581}
.block-empty strong{color:#32483e}
@media(max-width:520px){
  .dm-preferences .notice-tabs{justify-content:flex-start}
  .notice-tabs .reload{padding:0 6px}
  .dm-preferences fieldset{padding:16px 5px}
  .dm-preferences label{font-size:14px}
  .dm-preferences select{padding-inline:4px}
}
@media(forced-colors:active){
  .dm-preferences input[type=checkbox]{appearance:auto}
  .dm-preferences input[type=checkbox]::after{display:none}
}
</style>
