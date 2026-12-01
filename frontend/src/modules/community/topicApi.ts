import { api } from '../../shared/api/client';
import type { Envelope, Page } from '../../shared/api/types';
export type TopicKind = 'SUBJECT' | 'OBJECT';
export interface TopicRef { id:string; name:string; kind:TopicKind; active:boolean }
export interface TopicSummary { postCount:number; participantCount:number }
export interface CommunityTopic { id:string; name:string; kind:TopicKind; description:string; active:boolean; sortOrder:number; lockVersion:number; createdAt:string; updatedAt:string }
export interface TopicInput { name:string; kind:TopicKind; description:string; active:boolean; sortOrder:number; lockVersion?:number }
export interface CommunityPurpose { id:string; code:string; name:string; description:string; active:boolean; sortOrder:number }
export interface TopicQuery { page?:number; pageSize?:number; q?:string; kind?:TopicKind }
async function get<T>(path:string,params?:object){return (await api.http.get<Envelope<T>>(path,{params})).data.data;}
export const topicApi={
 purposes:()=>get<CommunityPurpose[]>('/community/purposes'),
 list:(params:TopicQuery={})=>get<Page<CommunityTopic>>('/community/topics',params),
 adminList:(params:TopicQuery={})=>get<Page<CommunityTopic>>('/admin/community/topics',params),
 detail:(id:string)=>get<CommunityTopic>(`/community/topics/${id}`),
 summary:(id:string)=>get<TopicSummary>(`/community/topics/${id}/summary`),
 save:async(id:string|null,input:TopicInput)=>{const path='/admin/community/topics';return (id?await api.http.patch<Envelope<CommunityTopic>>(`${path}/${id}`,input):await api.http.post<Envelope<CommunityTopic>>(path,input)).data.data;},
};
