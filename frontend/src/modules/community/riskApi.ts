import {api} from '../../shared/api/client';
import type {Envelope,Page} from '../../shared/api/types';
import type {CommandHeaders} from './editor';
export interface RiskSummary {id:string;policyId:string;targetKind:string;targetId:string;revisionId:string;status:string;disposition:string;reviewClass:string;lockVersion:number;generation:number;supersedesId:string|null;createdAt:string;caseId:string|null}
export interface RiskDetail extends RiskSummary {ruleHits?:{ruleId:string;rule:RiskRule;evidence:{condition:string;term:string;start:number;end:number}[];action:string;excepted:boolean}[];targetLockVersion:number;currentEvaluationId:string;canResubmit:boolean;canWithdraw:boolean;canRelease:boolean;canReturn:boolean;canAcknowledge:boolean;canOpenCase:boolean;canRecuse:boolean;canRecheck:boolean;target:{title:string|null;body:string;sourceFormat:string};hints:string[];events:Page<{id:string;type:string;reason:string|null;createdAt:string}>;matches?:{ruleId:string;message:string;excepted:boolean;action:string}[]}
export interface RiskRule {id:string;enabled:boolean;theme:string;targets:string[];field:string;any:string[];all:string[];exceptions:string[];action:string;reviewClass:string;message:string}
export interface RiskConfig {schemaVersion:1;rules:RiskRule[]}
export interface RiskPolicy {policyId:string;versionNo:number;config:RiskConfig;reason:string;createdAt:string}
export interface RiskHead {policyId:string;lockVersion:number}
async function get<T>(path:string,params?:object){return(await api.http.get<Envelope<T>>(path,{params})).data.data;}
const base='/admin/community';
export const riskApi={
 list:(internal:boolean,page:number,status:string)=>get<Page<RiskSummary>>(internal?'/community/governance/risks':'/me/community/risk-evaluations',{page,status}),
 detail:(internal:boolean,id:string,eventPage=1)=>get<RiskDetail>((internal?'/community/governance/risks/':'/me/community/risk-evaluations/')+id,{eventPage}),
 command:async(path:string,input:object,headers:CommandHeaders)=>(await api.http.post<Envelope<RiskDetail>>(path,input,headers)).data.data,
 policies:(page:number)=>get<Page<RiskPolicy>>(base+'/governance-policies',{page}),head:()=>get<RiskHead>(base+'/governance-policy-head'),
 create:async(input:{config:RiskConfig;reason:string},headers:CommandHeaders)=>(await api.http.post<Envelope<RiskPolicy>>(base+'/governance-policies',input,headers)).data.data,
 activate:async(input:RiskHead&{reason:string},headers:CommandHeaders)=>(await api.http.put<Envelope<RiskHead>>(base+'/governance-policy-head',input,headers)).data.data,
 preview:async(id:string,input:{targetKind:string;title:string;body:string})=>(await api.http.post<Envelope<{disposition:string;reviewClass:string;professionallyVerified:boolean}>>(base+'/governance-policies/'+id+'/preview',input)).data.data,
};
export const riskStatus:Record<string,string>={NO_ACTION:'检查已结束',WARN_PENDING:'已公开，提示待核查',HELD:'本次版本暂存，等待核查',WAITING_PROFESSIONAL:'等待专业或独立复核',RELEASED:'固定版本已公开',RETURNED:'退回修改',WITHDRAWN:'已撤回',LINKED_CASE:'已关联举报案件',SUPERSEDED:'已由新检查记录替代'};
export const riskClass:Record<string,string>={ORDINARY:'普通内容核查',PROFESSIONAL:'专业复核',HIGH_SENSITIVITY:'高敏感独立复核'};
export const riskEvents:Record<string,string>={SUBMISSION_EVALUATED:'已保存提交检查',ACTOR_RECUSED:'处理人员声明回避',RELEASED:'固定版本已公开',RETURNED:'已退回修改',WITHDRAWN:'候选已撤回',LINKED_CASE:'已关联案件',NO_ACTION:'提示核查结束',POLICY_RECHECKED:'已按新政策建立检查记录'};
