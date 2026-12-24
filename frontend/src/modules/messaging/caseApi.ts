import { api } from '../../shared/api/client'
import type { Envelope } from '../../shared/api/types'

export const reasons = {
  ABUSE:'骚扰辱骂', SPAM:'垃圾广告', FRAUD:'诈骗引流', MEDICAL_AD:'虚假医疗宣传',
  ILLEGAL_TRADE:'非法诊疗与药品交易', IMPERSONATION:'冒充专业人士', OBSCENE:'色情低俗', PRIVACY:'泄露个人隐私', OTHER:'其他'
}
export const states = {
  NEW:'待受理', HANDLING:'处理中', EVIDENCE:'等待补证', REVIEW:'待复核', MAJOR:'重大处罚待复核',
  APPEAL:'申诉中', LATE:'逾期申请待受理', CORRECTION:'纠错中', CLOSED:'已结案'
}
export const levels=['无处罚','警告','限制主动联系陌生人','禁发 24 小时','禁发 7 天','禁发 30 天','永久禁发']
export const paths={reports:'/me/message-reports', penalties:'/me/message-penalties', cases:'/messaging/governance/cases'}
export interface CaseItem {
  id:string; status:keyof typeof states; lockVersion:number; reason?:keyof typeof reasons
  createdAt:string; dueAt?:string; risk?:string; subject?:string; handler?:string; result?:string
  canSupply?:boolean; outcomes?:{outcome:string;summary:string;policy:string;basis:string}[]; mine?:boolean; canClaim?:boolean; canAppeal?:boolean; decisionId?:string; rounds:number; conversationId?:string
  decisions?:{decisionId:string; severity:number; summary:string; policy:string; basis:string; penaltyStatus:string; startsAt:string; endsAt?:string; deadline?:string}[]
  timeline?:{actor?:string;action:string;state:keyof typeof states; atTime:string}[]
  audit?:{actor:string;evidence:string;allowed:boolean;atTime:string}[]
  evidence?:string[]; history?:{severity:number;endsAt:string}[]
  reasons?:{severity:number;summary:string;reason:string;basis:string;policy:string;outcome:string}[]
}
export interface Snapshot {messageId?:string;senderId?:string;submitterId:string;sentAt?:string;capturedAt:string;payload?:string;mediaType?:string;image?:string;digest:string}
export async function query<T>(path:string,params?:object){
  return (await api.http.get<Envelope<T>>(path,{params})).data.data
}
export async function submit(path:string,data:object,key:string){
  return (await api.http.post<Envelope<{id:string}>>(path,data,{headers:{'Idempotency-Key':key}})).data.data
}
