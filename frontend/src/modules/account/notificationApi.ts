import { api } from '../../shared/api/client';
import type { Envelope,Page } from '../../shared/api/types';
export interface Notification {id:string;kind:string;title:string;body:string;relativePath:string|null;readAt:string|null;createdAt:string}
export function notificationPath(value:string|null){if(!value||!value.startsWith('/')||value.startsWith('//')||/[\\\u0000-\u001f\u007f]/.test(value))return null;try{const decoded=decodeURIComponent(value);if(decoded.startsWith('//')||/[\\\u0000-\u001f\u007f]/.test(decoded))return null;const url=new URL(value,'https://local.invalid');return url.origin==='https://local.invalid'?value:null;}catch{return null;}}
export function publishedDraftPath(n: Notification) {
  const match = n.kind === 'REVIEW_RESULT' && n.relativePath?.match(/^\/knowledge\/([1-9]\d*)$/);
  return match ? '/contribute/knowledge/' + match[1] : null;
}
export const notificationApi={
 list:async(page:number,status='ALL')=>(await api.http.get<Envelope<Page<Notification>>>('/me/notifications',{params:{page,status}})).data.data,
 count:async()=>(await api.http.get<Envelope<{count:number}>>('/me/notifications/unread-count')).data.data.count,
 read:async(id:string)=>(await api.http.put<Envelope<Notification>>('/me/notifications/'+id+'/read')).data.data,
};
