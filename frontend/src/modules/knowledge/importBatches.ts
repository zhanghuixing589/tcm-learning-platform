import { api } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";
import type { KnowledgeType } from "./api";

export const fields: Record<string,string> = {
  name:"规范名称", type:"知识类型代码", title:"标题", body:"正文", composition:"组成原文",
  reference:"出处原文", aliases:"别名", extra:"附加到正文", skip:"仅保留原值",
};
export const issues: Record<string,string> = {
  READY:"待确认", DRAFT:"已生成", DUPLICATE:"完全重复", CONFLICT:"批内同名",
  ALIASES:"别名过多或过长", MATCH:"单一匹配", AMBIGUOUS:"多项匹配", LINKED:"已关联", SKIPPED:"已跳过",
  EXISTING:"公开知识同名", OWN:"本人稿件同名", WIDTH:"列数不符", TYPE:"类型无效", NAME:"名称或标题异常", EMPTY:"正文或组成为空",
};
const known = new Map(Object.entries({
  chinese_name:"name",名称:"name",规范名称:"name",方名:"name",药名:"name",name:"name",canonicalname:"name",
  类型:"type",type:"type",标题:"title",title:"title",正文:"body",body:"body",组成:"composition",
  composition:"composition",references:"reference",出处:"reference",别名:"aliases",aliases:"aliases",alias:"aliases",
}));
export function suggest(header:string) {
  return known.get(header.toLowerCase()) ?? (header ? "extra" : "skip");
}
export interface Preview { headers:string[]; sample:string[][]; total:number }
export interface Batch { id:string; filename:string; createdAt:string; total:number }
export interface HerbMatch {
  resourceId:string; revisionId:string; canonicalName:string; input:string; matchedBy:"NAME"|"ALIAS";
}
export interface Entry {
  rowNo:number; kind:string; name:string; issue:string; cells:string[]; body?:string; draftId?:string;
  version:number; originalIssue:string; canDraft:boolean; draftName?:string;
  aliases?:string[]; matches?:HerbMatch[]; linked?:HerbMatch|null;
}
export type Decision = {action:"RESTORE"|"SKIP"} | {action:"LINK";revisionId:string} | {action:"VARIANT";name:string};
export interface FormulaRow {rowNo:number; issue:string; draftName?:string; composition:string; reference:string; body:string}
export interface FormulaGroup extends Page<FormulaRow> {published:{id:string;title:string}[]}
export interface Page<T> { items:T[]; total:number }
export interface Detail extends Page<Entry> {
  filename:string;
  stats:Record<string,number>; headers:string[]; mapping:{type:KnowledgeType; fields:string[]};
}
export const root="/knowledge-imports";
export interface FormulaInput { batchId?:string; rowNo?:number; composition?:string; reference?:string }
export interface CompositionPart {
  raw:string; name:string; doseText:string; doseValue:number|null; doseUnit:string|null;
  checkDose:boolean; matches:HerbMatch[];
}
export async function upload<T>(file:File, mapping?:string[], type?:KnowledgeType){
  const form=new FormData();
  form.append("file",file);
  if(mapping && type){
    form.append("type",type);
    mapping.forEach(field=>form.append("fields",field));
  }
  return (await api.http.post<Envelope<T>>(mapping?root:root+"/preview",form,{timeout:120000})).data.data;
}
