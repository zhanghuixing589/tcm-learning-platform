import { api } from '../../shared/api/client';
import type { Envelope,Page } from '../../shared/api/types';
import type {PublicUser} from './personalCenter'
import type {Comment} from '../community/types'
export const noticeTabs={ALL:'全部',INTERACTION:'互动',SYSTEM:'系统',BUSINESS:'业务'}
export const interactionTabs={COMMENTS_MENTIONS:'评论和@',COMMENTS:'评论与回复',REACTIONS:'赞和收藏',FOLLOWS:'新增关注',MENTIONS:'提及'}
export interface NoticePage extends Page<Notification>{snapshot?:string}
export interface Preferences {lockVersion?:number;mentionScope:string;disabled:string[];muted:string[]}
export interface Notification {
 noticeImage?:string;noticeButton?:string;appealDeadline?:string;requiresAck?:boolean;announcementVersionId?:string|null;acknowledgedAt?:string|null;correctionOfVersionId?:string|null
 category?:string;subcategory?:string;priority?:string;resourceId?:string|null;lastEventAt?:string|null
 dayFollowCount?:number;eventVersion?:string;newCount?:number;activeCount?:number;actor?:PublicUser;actors?:PublicUser[]
 commentId?:string;rootCommentId?:string|null;preview?:string;likes?:Comment['likes'];targetState?:string
 id:string;kind:string;title:string;body:string;relativePath:string|null;readAt:string|null;createdAt:string}
export function notificationPath(value:string|null){if(!value||!value.startsWith('/')||value.startsWith('//')||/[\\\u0000-\u001f\u007f]/.test(value))return null;try{const decoded=decodeURIComponent(value);if(decoded.startsWith('//')||/[\\\u0000-\u001f\u007f]/.test(decoded))return null;const url=new URL(value,'https://local.invalid');return url.origin==='https://local.invalid'?value:null;}catch{return null;}}
export function publishedDraftPath(n: Notification) {
  const match = n.kind === 'REVIEW_RESULT' && n.relativePath?.match(/^\/knowledge\/([1-9]\d*)$/);
  return match ? '/contribute/knowledge/' + match[1] : null;
}
export const notificationApi={
 urgent:async()=>(await api.http.get<Envelope<Notification[]>>('/me/notifications/urgent')).data.data,
 acknowledge:async(id:string,announcementVersionId:string)=>
   (await api.http.post<Envelope<Notification>>('/me/notifications/'+id+'/acknowledge',{announcementVersionId})).data.data,
 list:async(page:number,status='ALL',category?:string,subcategory?:string,pageSize=20)=>
   (await api.http.get<Envelope<NoticePage>>('/me/notifications',{params:{page,status,category,subcategory,pageSize}})).data.data,
 count:async()=>(await api.http.get<Envelope<{count:number}>>('/me/notifications/unread-count')).data.data.count,
 read:async(id:string,n?:Notification)=>(await api.http.put<Envelope<Notification>>('/me/notifications/'+id+'/read',
   n?.eventVersion?{seenVersion:n.eventVersion,seenCount:n.activeCount}:undefined)).data.data,
 readAll:async(snapshot:string,category?:string,subcategory?:string)=>api.http.post('/me/notifications/read-all',{snapshot,category,subcategory}),
 hide:async(ids:string[])=>api.http.post('/me/notifications/batch-hide',{ids}),
 preferences:async()=>(await api.http.get<Envelope<Preferences>>('/me/notifications/preferences')).data.data,
 save:async(p:Preferences)=>(await api.http.put<Envelope<Preferences>>('/me/notifications/preferences',{mentionScope:p.mentionScope,disabled:p.disabled,lockVersion:p.lockVersion})).data.data,
 mute:async(id:string,active:boolean)=>{
   const path='/me/notifications/mutes/'+id
   return (await (active?api.http.put<Envelope<Preferences>>(path):api.http.delete<Envelope<Preferences>>(path))).data.data
 },
};
