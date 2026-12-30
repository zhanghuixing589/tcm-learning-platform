import { api } from '../../shared/api/client';
import type { Envelope } from '../../shared/api/types';
import type { KnowledgeDetail, KnowledgeSummary } from './api';

export type PhotoTarget = Pick<KnowledgeSummary,'id'|'revisionId'|'canonicalName'>;
export type PhotoChange = { order: string[], files?: File[] };
const root = (item: PhotoTarget) => `/knowledge/${encodeURIComponent(item.id)}/versions/${encodeURIComponent(item.revisionId)}/images`;

export async function savePhotos(item: KnowledgeDetail, change: PhotoChange) {
  const form = new FormData();
  form.append('expectedVersion', String(item.lockVersion));
  form.append('order', change.order.join(','));
  for (const file of change.files || []) form.append('files', file);
  return (await api.http.post<Envelope<{imageIds:string[],lockVersion:number}>>(root(item),form)).data.data;
}

export async function readPhoto(item: PhotoTarget, id: string, thumbnail: boolean) {
  return (await api.http.get<Blob>(root(item)+'/'+encodeURIComponent(id), {
    responseType:'blob', params:{thumbnail}
  })).data;
}
