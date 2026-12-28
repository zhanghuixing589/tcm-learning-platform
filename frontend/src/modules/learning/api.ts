import { api } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";

export const types = { SINGLE: "单选", MULTIPLE: "多选", TRUE_FALSE: "判断" };
export type Kind = keyof typeof types;
export type Prompt = { type: Kind; stem: string; options: string[] };
export type Solution = { correct: string[]; explanation: string };
export type Question = Prompt & Solution & { revisionId: string };
export type Entry = {
  id: string;
  resourceId: string;
  title: string;
  revisionId: string;
};
export type Submission = Entry & {
  prompt: Prompt;
  solution: Solution;
  status: "APPROVED" | "REJECTED" | "IN_REVIEW";
  note?: string;
};
export type RecordRow = Entry & {
  submittedAt: string | null;
  retryOf: string | null;
  score: number | null;
  total: number;
  active: boolean;
};
export type Attempt = RecordRow & {
  items: (Prompt & Partial<Solution> & { id: string; selected?: string[] })[];
};
export const letter = (i: number) => String.fromCharCode(65 + i);
async function get<T>(path: string) {
  return (await api.http.get<Envelope<T>>("/learning/" + path)).data.data;
}
async function post<T>(path: string, data: unknown) {
  return (await api.http.post<Envelope<T>>("/learning/" + path, data)).data
    .data;
}
export const learning = {
  count: (revision: string) => get<{ count: number }>("available/" + revision),
  start: (revisionId: string, retryOf?: string) =>
    post<Attempt>("attempts", {
      revisionId,
      retryOf,
      requestKey: crypto.randomUUID(),
    }),
  view: (id: string) => get<Attempt>("attempts/" + id),
  submit: (id: string, answers: Record<string, string[]>) =>
    post<Attempt>("attempts/" + id + "/submit", { answers }),
  history: (page: number) => get<RecordRow[]>("history?page=" + page),
  questions: (queue: "mine" | "review", page: number) =>
    get<Submission[]>("questions?queue=" + queue + "&page=" + page),
  post: (question: Question) => post<{ id: string }>("questions", question),
  decide: (id: string, approve: boolean, note: string) =>
    post("questions/" + id + "/decision", { approve, note }),
};
