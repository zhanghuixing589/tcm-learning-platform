import { api } from "../../shared/api/client";
import type { Envelope, Page } from "../../shared/api/types";

export const labels = {
  ALL: "综合", KNOWLEDGE: "知识", BOOK: "书籍", DOCUMENT: "文档",
  ARTICLE: "文章", POST: "帖子", USER: "用户",
} as const;
export type Scope = keyof typeof labels;
type Kind = Exclude<Scope, "ALL">;
export interface Hit { id: string; title: string; revisionId?: string; subtitle?: string }
export interface Results { total: number; groups: { type: Kind; results: Page<Hit> }[] }

export function destination(type: Kind, item: Hit) {
  switch (type) {
    case "USER": return "/users/" + item.id;
    case "ARTICLE": return "/resources/" + item.id;
    case "POST": return "/community/posts/" + item.id;
    case "KNOWLEDGE": return "/knowledge/" + item.id;
    case "BOOK":
    case "DOCUMENT": return { path: "/science/resources/" + item.id, query: { revisionId: item.revisionId } };
  }
}

export async function search(q: string, type: Scope, page: number, signal: AbortSignal) {
  const response = await api.http.get<Envelope<Results>>("/search", {
    params: { q, type, page, pageSize: 12 }, signal,
  });
  return response.data.data;
}
