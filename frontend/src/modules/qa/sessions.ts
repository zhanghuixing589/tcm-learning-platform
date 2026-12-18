import { api } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";

type Status = "GENERATING" | "COMPLETED" | "REFUSED" | "FAILED" | "STOPPED";
export type Session = { id: string; title: string; created_at: string; updated_at: string };
type Submitted = { userMessageId: string; assistantMessageId: string; status: Status };
export type Message = { revisionId?: string | null; id: string; role: "USER" | "ASSISTANT"; body: string; status: Status;
  parentMessageId: string | null; refusalReason: string | null; created_at: string };
export type Citation = { canRead:boolean; key: string; resourceId: string; revisionId: string; evidenceId: string;
  documentId: string; editionId: string; title: string; quote: string; locator: Locator };
export type Locator = { ranges: Array<{unitId:string;blockId:string;start:number;end:number}> };
export type Vote = "HELPFUL" | "UNHELPFUL" | "INCORRECT";
export type Saved = { id: string; sessionId: string; question: string };
export type Result = Pick<Message, "id" | "body" | "status"> & { errorCode: string | null; citations: Citation[];
  saved:boolean; rating:Vote|null; comment:string|null; invalidKeys:string[];
  run:{id:string; route:string; status:string; model:string|null; hits:number; latencyMs:number|null;
    firstTokenMs:number|null; inputTokens:number|null; outputTokens:number|null} };
export type QaEvent = { eventId: string } & (
  | { event: "meta"; data: { messageId: string; runId: string } }
  | { event: "delta"; data: { text: string } }
  | { event: "citation"; data: Citation }
  | { event: "done" | "error"; data: Result }
);

async function get<T>(path: string) {
  return (await api.http.get<Envelope<T>>("/qa/" + path)).data.data;
}
async function post<T>(path: string, data?: object, key?: string) {
  return (await api.http.post<Envelope<T>>("/qa/" + path, data,
    { headers: key ? { "Idempotency-Key": key } : {} })).data.data;
}
export const qaApi = {
  create: (title: string) => post<{ id: string }>("sessions", { title }),
  list: () => get<Session[]>("sessions"),
  archive: (id: string) => post<boolean>(`sessions/${id}/archive`),
  history: (id: string) => get<Message[]>(`sessions/${id}/messages`),
  submit: (id: string, question: string, key: string, revisionId?: string) =>
    post<Submitted>(`sessions/${id}/messages`, { question, revisionId }, key),
  saved: () => get<Saved[]>("saved"),
  save: (id:string, saved:boolean) => post<Result>(`messages/${id}/saved`, {saved}),
  rate: (id:string, rating:Vote, comment:string) => post<Result>(`messages/${id}/feedback`, {rating,comment}),
  result: (id: string) => get<Result>(`messages/${id}`),
  stop: (id: string) => post<Result>(`messages/${id}/stop`),
  async stream(id: string, receive: (event: QaEvent) => void, signal: AbortSignal) {
    const token = api.getToken();
    if (!token) throw new Error("请先登录");
    const response = await fetch(`/api/v1/qa/messages/${id}/stream`, {
      headers: { Authorization: "Bearer " + token }, signal, cache: "no-store",
    });
    if (!response.ok || !response.body) throw new Error("无法连接，请查询回答状态");
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = "", sequence = 0;
    try {
      for (;;) {
        const part = await reader.read();
        if (part.done || token !== api.getToken() || signal.aborted) throw new Error("问答连接已中断");
        buffer += part.value;
        const frames = buffer.replaceAll("\r\n", "\n").split("\n\n");
        buffer = frames.pop()!;
        for (const frame of frames) {
          const [key, name, payload] = frame.split("\n");
          const item = JSON.parse(payload.slice(6));
          const event = name.slice(7);
          if (key !== "id: " + ++sequence || item.eventId !== String(sequence) ||
            !["meta", "delta", "citation", "done", "error"].includes(event))
            throw new Error("问答事件无效");
          receive({ ...item, event });
          if (event === "done" || event === "error") return;
        }
      }
    } finally { await reader.cancel(); }
  },
};

export function original(documentId:string, editionId:string, locator:Locator) {
  const first=locator.ranges[0];
  return {path:`/sources/${documentId}/read`, query:{editionId, unitId:first.unitId,
    blockId:first.blockId, start:String(first.start), end:String(first.end),
    ranges:JSON.stringify(locator.ranges)}};
}
