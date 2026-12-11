import { api } from '../../shared/api/client';
import type { Envelope, Page } from '../../shared/api/types';
import type { CommandHeaders } from './editor';

export interface ReportTarget { targetKind: 'RESOURCE' | 'COMMENT'; targetId: string; observedRevisionId: string }
export interface ReportInput extends ReportTarget { reasonCode: string; description: string }
export interface CommunityReport extends Omit<ReportInput, 'observedRevisionId' | 'description'> {
 id: string; caseId: string | null; observedRevisionId: string | null;
 status: string; snapshotStatus: 'BOUND' | 'LEGACY_UNBOUND'; createdAt: string; reporterId?: string; description: string | null;
}
export interface GovernanceCase extends ReportTarget {
 id: string; status: string; lockVersion: number; createdAt: string; reportCount: number; canDecide: boolean;
}
export interface Decision { id:string; sequenceNo:number; kind:string; action:string; scope:string; publicSummary:string; appealDeadline:string|null; createdAt:string; reasonText?:string; policyBasis?:string }
export interface WorkflowRequest { id:string; status:string; decisionId:string; roundNo?:number; reason:string; evidence:string; resolution:string|null; lockVersion:number; reviewDueAt:string|null; createdAt:string }
export interface PersonalCase { id:string;status:string;lockVersion:number;targetKind?:string;targetId?:string;observedRevisionId?:string;target?:{title:string|null;body:string;sourceFormat:string};currentDecisionId:string|null;currentDecision:Decision|null;appealRounds:number;normalChainClosed:boolean;isAuthor:boolean;canAppeal:boolean;canLateIntake:boolean;canCorrect:boolean;decisions:Page<Decision>;appeals?:Page<WorkflowRequest>;lateIntakes?:Page<WorkflowRequest>;corrections:Page<WorkflowRequest> }
export interface CaseDetail extends GovernanceCase {
 target: { title: string | null; body: string; sourceFormat: string };
 reports: Page<CommunityReport>;
 events: Page<{id: string; reportId: string; actorId: string; eventType: string; createdAt: string}>;
 currentDecisionId:string|null; appealRounds:number;normalChainClosed:boolean;riskAssessment:string;
 canReviewAppeal:boolean;canReviewIntake:boolean;canReviewCorrection:boolean;canRefer:boolean;canRecuse:boolean;
 decisions:Page<Decision>;appeals:Page<WorkflowRequest>;lateIntakes:Page<WorkflowRequest>;corrections:Page<WorkflowRequest>;
 workflowEvents:Page<{id:string;type:string;createdAt:string}>;recusals:Page<{id:string;actorId:string;reason:string;createdAt:string}>;
}
async function get<T>(path: string, params?: object) { return (await api.http.get<Envelope<T>>(path, { params })).data.data; }
export const governanceApi = {
 report: async (input: ReportInput, command: CommandHeaders) => (await api.http.post<Envelope<CommunityReport>>('/community/reports', input, command)).data.data,
 mine: (page: number, status = 'ALL') => get<Page<CommunityReport>>('/me/community/reports', { page, status }),
 own: (id: string) => get<CommunityReport>('/me/community/reports/' + id),
 cases: (page: number) => get<Page<GovernanceCase>>('/community/governance/cases', { page }),
 case: (id: string, reportPage = 1, eventPage = 1) => get<CaseDetail>('/community/governance/cases/' + id, { reportPage, eventPage }),
 personalCases: (page:number) => get<Page<PersonalCase>>('/me/community/cases',{page}),
 personalCase: (id:string,page=1) => get<PersonalCase>('/me/community/cases/'+id,{page}),
 command: async (path:string,input:object,headers:CommandHeaders) => (await api.http.post<Envelope<{id:string}>>(path,input,headers)).data.data,
};
export const reportReasons = { MEDICAL_RISK: '医学内容或安全风险', PRIVACY: '隐私信息', HARASSMENT: '攻击或骚扰', SPAM: '广告或垃圾内容', OTHER: '其他问题' };
export const governanceRisk:Record<string,string>={UNKNOWN:'待人工核对',ORDINARY:'普通内容纠纷',PROFESSIONAL_REQUIRED:'等待专业复核',HIGH_SENSITIVITY:'高敏感事项，等待独立复核'};
export const governanceEvents:Record<string,string>={CASE_DECIDED:'已作出处理决定',APPEAL_SUBMITTED:'作者提交正式申诉',APPEAL_DECIDED:'已完成申诉审理',LATE_INTAKE_REQUESTED:'作者申请逾期受理',LATE_INTAKE_DECIDED:'已审核逾期受理申请',CORRECTION_REQUESTED:'已收到补证纠错材料',CORRECTION_REVIEWED:'已审核补证纠错申请',PROFESSIONAL_REQUIRED:'已转待专业或独立复核',ACTOR_RECUSED:'处理人员声明回避',NO_ELIGIBLE_REVIEWER:'暂无合格独立处理人员，继续等待',REVIEW_REMINDER_SENT:'已发送待处理提醒'};
export const reportStatus: Record<string, string> = {PENDING:'待处理',PROCESSING:'处理中',RESOLVED:'已处理',REJECTED:'未采纳',OPEN:'待核查',DECIDED:'已作出决定',CLOSED:'常规申诉已终结',APPEAL_PENDING:'申诉待处理',WAITING_PROFESSIONAL:'待专业或独立复核',ACCEPTED:'已受理',DEFERRED:'材料保留，等待处理',UPHELD:'维持',REVOKED:'撤销',ADJUSTED:'调整'};
