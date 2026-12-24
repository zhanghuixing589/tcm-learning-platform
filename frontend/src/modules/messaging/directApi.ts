import { api } from '../../shared/api/client'
import type { Envelope, Page } from '../../shared/api/types'

export type Scope = 'EVERYONE' | 'FOLLOWING' | 'MUTUAL' | 'NOBODY'
export interface Options {
  requestAlert:boolean; previewEnabled:boolean; toastEnabled:boolean; badgeEnabled:boolean
  dmSound:boolean; noticeSound:boolean; desktopEnabled:boolean; saveDrafts:boolean
  announcementsEnabled:boolean; circlesEnabled:boolean; tasksEnabled:boolean
  sendShortcut:'ENTER'|'CTRL_ENTER'; retentionMode:'OFF'|'D30'|'D90'|'D180'|'Y1'
  quietMode:'OFF'|'H1'|'H8'|'H24'|'DAILY'|'ALWAYS'; quietStart:string; quietEnd:string
}
export interface Settings {
  dmScope:Scope; lockVersion:number; options?:Options; quietUntil?:string|null; mutedThreads?:string[]
  reset?:boolean
}
export interface Hint {title?:string; body?:string; urgent?:boolean}
export interface Peer { id: string; nickname: string; avatarUrl: string | null }
export interface Conversation {
  id: string
  peer: Peer
  action: 'OPEN' | 'CHAT' | 'REQUEST' | 'REQUEST_AGAIN' | 'WAIT' | 'INCOMING' | 'UNAVAILABLE'
  lastMessageAt: string | null
  preview: string | null
  pinned?:boolean; active?:boolean
}
export const shareLabels = {HERB:'中药', FORMULA:'方剂', CONCEPT:'概念', SCIENCE:'科普', POST:'讨论', CIRCLE:'专题圈', USER:'名片'}
export type ShareType = keyof typeof shareLabels
export interface ShareTarget { targetType:ShareType; targetId:string; targetVersionId?:string|null }
export interface ShareCard {
  targetType:ShareType|null; targetId:string|null; targetVersionId:string|null; title:string|null
  summary:string|null; cover:string|null; updated:boolean; note:string|null
}
export interface Message {
  share?:ShareCard|null
  id: string; conversationId: string; senderId: string; seqNo: string; status: 'ACTIVE'|'RECALLED'; stickerId?:string|null; messageType: 'TEXT'|'IMAGE'|'SHARE'|'STICKER'; contentText: string|null; createdAt: string
  attachmentId?:string|null; lockVersion?:number; reeditUntil?:string|null
  quote?:{id:string|null;status:string;text:string|null}|null
}
export interface History { conversation: Conversation; items: Message[]; nextBeforeSeq: string | null; hasMore: boolean }
export interface Incoming {
  id: string; conversationId: string; peer: Peer; contentText: string | null; createdAt: string
  status: 'PENDING' | 'ACCEPTED' | 'BLOCKED' | 'REJECTED'; lockVersion: number
}
const segment = (id: string) => {
  if (!/^[1-9]\d*$/.test(id)) throw new Error('目标不存在')
  return id
}
async function get<T>(url: string, params?: object) {
  return (await api.http.get<Envelope<T>>('/me/' + url, { params })).data.data
}
async function post<T>(url: string, data: object, key: string) {
  return (await api.http.post<Envelope<T>>('/me/' + url, data, { headers: { 'Idempotency-Key': key } })).data.data
}
function text(key: string, contentText: string) {
  return { clientMessageId: key, messageType: 'TEXT', contentText }
}
export interface Summary {
  settings?:Settings; mutedThreads?:string[]
  version:string; dmCount:number; requestCount:number; notificationCount:number
  byCategory:Record<string,number>; bySubcategory:Record<string,Record<string,number>>
  conversations:Record<string,{count:number; muted:boolean; firstSeq:string; lastSeq:string}>
}
export interface Change {eventId:string; userSeq:string; type:string; objectId:string; objectType:string; version:string}
export interface Delta {events:Change[]; nextCursor:string; hasMore:boolean; snapshotVersion:string}
export interface Manifest {messageIds:string[];conversationIds:string[];note:string}
export interface Outcome {conversationId:string;sourceId:string|null;success:boolean;error:string|null}
export const directApi = {
  targets:(params:object)=>get<ShareCard[]>('messages/share-targets',params),
  recipients:(q:string,page:number)=>get<{items:Conversation[];hasMore:boolean}>('messages/share-recipients',{q,page}),
  card:(id:string,message:string)=>get<ShareCard>('conversations/'+segment(id)+'/messages/'+segment(message)+'/share'),
  share:(id:string,share:ShareTarget & {note:string},key:string)=>
    post<Message>('conversations/'+segment(id)+'/messages',{clientMessageId:key,messageType:'SHARE',share},key),
  pin:(id:string,enabled:boolean)=>api.http.put('/me/conversations/'+segment(id)+'/pin',{enabled}),
  clear:(id:string,throughSeq:string)=>api.http.post('/me/conversations/'+segment(id)+'/clear',{throughSeq}),
  hide:(id:string,throughSeq:string)=>api.http.delete('/me/conversations/'+segment(id),{params:{throughSeq}}),
  remove:(id:string)=>api.http.delete('/me/messages/'+segment(id)),
  recall:(m:Message)=>api.http.post('/me/messages/'+segment(m.id)+'/recall',{lockVersion:m.lockVersion}),
  reedit:(id:string)=>get<string>('messages/'+segment(id)+'/reedit'),
  search:(conversationId:string,filters:object)=>get<Message[]>('messages/search',{conversationId,...filters}),
  around:(id:string,aroundId:string)=>get<History>('conversations/'+segment(id)+'/messages',{aroundId}),
  forward:(body:Manifest,key:string)=>post<Outcome[]>('messages/forward',body,key),
  image:async(id:string)=>(await api.http.get<Blob>('/me/messages/attachments/'+segment(id),{responseType:'blob'})).data,
  upload:async(file:File)=>{
    const form=new FormData()
    form.append('file',file)
    return (await api.http.post<Envelope<{attachmentId:string}>>('/me/messages/attachments',form)).data.data.attachmentId
  },
  summary:()=>get<Summary>('messages/unread-summary'),
  sync:(cursor:string)=>get<Delta>('messages/sync',{cursor,limit:100}),
  ticket:async()=> (await api.http.post<Envelope<{ticket:string;expiresAt:string}>>('/me/messages/socket-ticket')).data.data,
  read:async(id:string,data:{visibleRanges?:{from:string;to:string}[];readThroughSeq?:string})=>
    (await api.http.put<Envelope<{version:string;readThroughSeq:string}>>('/me/conversations/'+segment(id)+'/read',data)).data.data,
  recent: (page = 1) => get<Conversation[]>('conversations', { page }),
  open: (peerId: string) => post<Conversation>('conversations', { peerId: segment(peerId) }, 'open-peer-' + peerId),
  history: (id: string, beforeSeq?: string) => get<History>('conversations/' + segment(id) + '/messages', { beforeSeq }),
  send: (id: string, body: string, key: string,replyToMessageId?:string,attachmentId?:string,stickerId?:string) =>
    post<Message>('conversations/' + segment(id) + '/messages', {
      ...(stickerId ? {clientMessageId:key,messageType:'STICKER',stickerId} : attachmentId ? {clientMessageId:key,messageType:'IMAGE',attachmentId} : text(key,body)),replyToMessageId
    }, key),
  requests: (processed = false, page = 1) =>
    get<Page<Incoming>>('message-requests', { status: processed ? 'PROCESSED' : 'PENDING', page }),
  decide: (item: Incoming, accept: boolean, reply: string, key: string) =>
    post<{ conversationId: string }>('message-requests/' + segment(item.id) + (accept ? '/accept' : '/reject'),
      { lockVersion: item.lockVersion, reply: reply ? text(key, reply) : undefined }, key),
  blocks: () => get<Peer[]>('blocks'),
  block: (peer: string) => api.http.put('/me/blocks/' + segment(peer)),
  unblock: (peer: string) => api.http.delete('/me/blocks/' + segment(peer)),
  alert:(event:string)=>get<Hint>('messages/alerts/'+segment(event)),
  mute:(thread:string,muted:boolean)=>api.http.put('/me/conversations/'+segment(thread)+'/mute',{muted}),
  settings: () => get<Settings>('message-settings'),
  save: async (settings: Settings) =>
    (await api.http.put<Envelope<Settings>>('/me/message-settings', settings)).data.data,
}
