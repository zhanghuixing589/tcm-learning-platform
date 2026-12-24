<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import type {Notification} from '../account/notificationApi'
import {notificationPath,publishedDraftPath} from '../account/notificationApi'
import {useSessionStore} from '../../shared/stores/session'
import {communityApi} from '../community/api'
import {communityError,idempotencyKeys} from '../community/editor'
import {useMessaging} from './availability'
import UserAvatar from '../account/UserAvatar.vue'
import FollowButton from '../account/FollowButton.vue'
import MentionMenu from './MentionMenu.vue'
import {useMentions} from './mentions'

const props=defineProps<{n:Notification;busy:boolean;selected:boolean;muted:boolean}>()
const emit=defineEmits<{acknowledge:[];read:[open:boolean];select:[];hide:[];mute:[];editing:[value:boolean]}>()
const session=useSessionStore(),direct=useMessaging(),body=ref(''),replying=ref(false)
const keys=idempotencyKeys(),writing=ref(false),error=ref(''),feedback=ref(''),likes=ref(props.n.likes)
const {marks,payload}=useMentions('COMMENT',()=>body.value,()=>undefined)
const date=computed(()=>new Date(props.n.lastEventAt??props.n.createdAt))
const relative=computed(()=>{
  const elapsed=Math.max(0,Date.now()-date.value.getTime())
  if(elapsed<60000)return '刚刚'
  if(elapsed<3600000)return Math.floor(elapsed/60000)+' 分钟前'
  if(elapsed<86400000)return Math.floor(elapsed/3600000)+' 小时前'
  return date.value.toLocaleDateString('zh-CN')
})
const ordinary=computed(()=>props.n.category==='INTERACTION' && (!props.n.priority || props.n.priority==='NORMAL'))
const actionLabel=computed(()=>{
  const n=props.n
  if(n.noticeButton)return n.noticeButton
  if(n.commentId)return '查看上下文'
  if(publishedDraftPath(n) || n.kind==='SCIENCE_PUBLISHED' || n.kind==='SCIENCE_RESTORED')return '查看正式版本'
  if(n.kind==='REVIEW_RESULT')return '查看稿件与审核意见'
  if(n.kind==='SCIENCE_TAKEDOWN')return '查看下架依据与复核入口'
  if(n.kind==='REPORT_SUBMITTED')return '查看举报进度'
  if(n.kind==='COMMUNITY_DECISION')return '查看处置与申诉记录'
  if(n.subcategory==='TASKS')return '进入工作任务'
  if(n.subcategory==='IDENTITY')return '查看身份与权限'
  if(n.subcategory==='SECURITY')return '查看账号安全'
  return '查看关联记录'
})
const available=computed(()=>(!props.n.targetState || props.n.targetState==='AVAILABLE'))
watch(()=>props.n.likes,value=>likes.value=value)
watch(replying,v=>emit('editing',v))
async function act(reply:boolean){
  const {commentId,rootCommentId,resourceId}=props.n
  if(writing.value || !commentId || !resourceId)return
  writing.value=true
  feedback.value=error.value=''
  try{
    if(reply){
      const input={body:body.value,rootCommentId:rootCommentId??commentId,replyToCommentId:commentId,...payload()}
      const result=await communityApi.createComment(resourceId,input,keys.for('reply',input))
      feedback.value=result.submissionState==='PUBLISHED'?'回复已发布':'回复已提交，请到原帖查看处理状态'
      keys.forget('reply')
      body.value=''
      replying.value=false
    }else if(likes.value)likes.value=await communityApi.likeComment(commentId,!likes.value.liked)
  }catch(e){error.value=communityError(e)}
  finally{writing.value=false}
}
</script>
<template>
  <article class="notice-card" :class="{unread:!n.readAt}">
    <div class="notice-avatar">
      <RouterLink v-if="n.actor" :to="'/users/'+n.actor.id"><UserAvatar :nickname="n.actor.nickname" :url="n.actor.avatarUrl"/></RouterLink>
      <span v-else aria-hidden="true">{{n.kind==='BOOKMARK'?'藏':n.subcategory==='REACTIONS'?'赞':n.category==='SYSTEM'?'告':'信'}}</span>
    </div>
    <div class="notice-main">
      <header><div><RouterLink v-if="n.actor" :to="'/users/'+n.actor.id">{{n.actor.nickname}}</RouterLink>
        <strong v-if="available && (n.priority==='URGENT' || n.priority==='IMPORTANT')" class="notice-level">{{n.priority==='URGENT'?'紧急':'重要'}}</strong>
        <span v-if="n.correctionOfVersionId">更正公告</span>
        <button class="notice-title" :disabled="busy" @click="emit('read',true)">{{n.title}}</button>
        <small v-if="!n.readAt" class="notice-new">{{n.newCount?'新增 '+n.newCount:'未读'}}</small></div>
        <time :datetime="date.toISOString()" :title="date.toLocaleString('zh-CN')">{{relative}}</time>
      </header>
      <p v-if="n.activeCount!=null">{{n.activeCount}} 人{{n.kind==='BOOKMARK'?'收藏':'点赞'}}</p>
      <p v-if="n.actors?.length && n.kind!=='BOOKMARK'" class="notice-people">
        <RouterLink v-for="u in n.actors" :key="u.id" :to="'/users/'+u.id">{{u.nickname}}</RouterLink>
      </p>
      <img v-if="available && n.noticeImage" :src="'/images/'+n.noticeImage" alt="" style="width:100%;max-height:180px;object-fit:cover">
      <p v-if="n.category!=='INTERACTION' || !available" class="notice-text">{{n.body}}</p>
      <p v-if="n.appealDeadline" class="notice-text">本次处置申诉截止时间 <time :datetime="n.appealDeadline">{{new Date(n.appealDeadline).toLocaleString('zh-CN')}}</time></p>
      <blockquote v-if="available && n.preview">{{n.preview}}</blockquote>
      <div class="notice-actions">
        <button v-if="notificationPath(n.relativePath)" :disabled="busy" @click="emit('read',true)">{{actionLabel}}</button>
        <RouterLink v-if="publishedDraftPath(n)" :to="publishedDraftPath(n)!">查看稿件与审核意见</RouterLink>
        <template v-if="n.subcategory==='FOLLOWS' && n.actor">
          <FollowButton :user="n.actor"/>
          <RouterLink v-if="direct" :to="{path:'/messages/chats',query:{peer:n.actor.id}}">私信</RouterLink>
        </template>
        <template v-if="n.commentId && available">
          <button v-if="session.user?.permissions.includes('community:post')" :disabled="writing" @click="replying=!replying">{{replying?'收起回复':'快捷回复'}}</button>
          <button v-if="likes?.canLike" :aria-pressed="likes.liked" :disabled="writing" @click="act(false)">{{likes.liked?'已赞':'点赞'}} {{likes.count}}</button>
        </template>
        <template v-if="available && n.requiresAck && n.announcementVersionId">
          <span v-if="n.acknowledgedAt">已确认知悉</span>
          <button v-else class="notice-primary" :disabled="busy" @click="emit('acknowledge')">我已知悉</button>
        </template>
        <button v-if="!n.readAt" :disabled="busy" @click="emit('read',false)">标为已读</button>
        <button v-if="ordinary && n.resourceId && (available || muted)" :disabled="busy" @click="emit('mute')">{{muted?'恢复作品提醒':'屏蔽作品提醒'}}</button>
        <button v-if="ordinary" :disabled="busy" @click="emit('hide')">隐藏</button>
      </div>
      <form v-if="replying" @submit.prevent="act(true)">
        <textarea v-model="body" :id="'quick-'+n.id" :disabled="writing" required rows="3" aria-label="回复内容"/>
        <MentionMenu :input-id="'quick-'+n.id" :max="5" v-model:marks="marks"/>
        <button class="notice-primary" :disabled="writing || !body.trim()">提交回复</button>
      </form>
      <p v-if="feedback" role="status">{{feedback}}</p><p v-if="error" role="alert">{{error}}</p>
    </div>
    <input v-if="ordinary" type="checkbox" :checked="selected" :aria-label="'选择通知 '+n.title" @change="emit('select')">
  </article>
</template>
