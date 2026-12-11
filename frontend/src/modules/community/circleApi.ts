import {api} from '../../shared/api/client';
import type {Envelope,Page} from '../../shared/api/types';
import type {CommandHeaders} from './editor';
export interface Circle {id:string;name:string;description:string;rulesText:string;theme:string;ownerId:string|null;lifecycle:'OBSERVING'|'FORMAL'|'ARCHIVED';managementStatus:string;deadline:string|null;extensionCount:number;lockVersion:number;memberCount:number;joined:boolean;writable:boolean;canManage:boolean;canPost:boolean;metrics:null|{members:number;establishedMembers:number;authors:number;posts:number;outcome:string;unmet?:string[]}}
export interface CircleEligibility {eligible:boolean;reasons:string[];policyId:string;publicPostCount:number;observingCount:number}
export interface CircleInput {name:string;description:string;rulesText:string;theme:string;requiresSpecialReview:boolean;lockVersion?:number}
export interface CircleApplication {id:string;applicantId:string;circleId:string|null;kind:'CREATE'|'PROFILE';payload:CircleInput;eligibility:CircleEligibility;risk:{disposition:string;professionallyVerified:false};reviewClass:string;status:string;reason:string|null;lockVersion:number;createdAt:string}
export interface CirclePolicy {id:string;config:Record<string,number>;reason:string;createdAt:string}
export interface CirclePolicyList {policyId:string;lockVersion:number;items:CirclePolicy[]}
export interface CircleEvaluation {id:string;circleId:string;policyId:string;cutoffAt:string;expectedDeadline:string;outcome:string;snapshot:{circleVersion:number;members:{userId:string;registeredAt:string}[];establishedMembers:number;authors:string[];posts:{resourceId:string;revisionId:string;authorId:string}[];pendingCases:string[];unmet?:string[]}}
async function get<T>(path:string,params?:object){return(await api.http.get<Envelope<T>>(path,{params})).data.data;}
async function post<T>(path:string,input:object,headers:CommandHeaders){return(await api.http.post<Envelope<T>>(path,input,headers)).data.data;}
export const circleApi={
 list:(query:object={})=>get<Page<Circle>>('/community/circles',query),
 detail:(id:string)=>get<Circle>('/community/circles/'+id),
 evaluations:(id:string,page=1)=>get<Page<CircleEvaluation>>('/governance/circles/'+id+'/evaluations',{page}),
 eligibility:()=>get<CircleEligibility>('/me/community/circle-eligibility'),
 apply:(input:CircleInput,key:CommandHeaders)=>post<CircleApplication>('/community/circle-applications',input,key),
 profile:async(id:string,input:CircleInput,key:CommandHeaders)=>(await api.http.patch<Envelope<CircleApplication>>('/community/circles/'+id+'/profile',input,key)).data.data,
 applications:(internal:boolean,page=1)=>get<Page<CircleApplication>>((internal?'/governance':'/me/community')+'/circle-applications',{page}),
 application:(internal:boolean,id:string)=>get<CircleApplication>((internal?'/governance':'/me/community')+'/circle-applications/'+id),
 withdraw:(item:CircleApplication,key:CommandHeaders)=>post<CircleApplication>('/community/circle-applications/'+item.id+'/withdraw',{lockVersion:item.lockVersion},key),
 decide:(item:CircleApplication,input:{decision:string;reason:string;conflictFree:boolean},key:CommandHeaders)=>post<CircleApplication>('/governance/circle-applications/'+item.id+'/decisions',{...input,lockVersion:item.lockVersion},key),
 membership:async(id:string,join:boolean)=>(await api.http[join?'put':'delete']<Envelope<Circle>>('/community/circles/'+id+'/membership')).data.data,
 pin:async(circle:string,resource:string,lockVersion:number,pinned:boolean)=>(await api.http.put<Envelope<{lockVersion:number;pinned:boolean}>>('/community/circles/'+circle+'/posts/'+resource+'/pin',{lockVersion,pinned})).data.data,
 policies:()=>get<CirclePolicyList>('/admin/community/circle-policies'),
 createPolicy:(config:Record<string,number>,reason:string,key:CommandHeaders)=>post<CirclePolicy>('/admin/community/circle-policies',{config,reason},key),
 activate:(id:string,lockVersion:number,reason:string,key:CommandHeaders)=>post<CirclePolicyList>('/admin/community/circle-policies/'+id+'/activate',{lockVersion,reason},key),
};
export const circleStatus=(value:string)=>({OBSERVING:'观察期',FORMAL:'正式圈子',ARCHIVED:'已归档',PENDING:'待普通审核',WAITING_PROFESSIONAL:'待专业或独立复核',APPROVED:'已通过',REJECTED:'已退回',WITHDRAWN:'已撤回',REPORT_DEFERRED:'举报核查中，暂缓判断',EXTENDED:'已延期'}[value]||value);
