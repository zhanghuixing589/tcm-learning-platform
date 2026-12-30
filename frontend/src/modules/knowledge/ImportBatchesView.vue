<script setup lang="ts">
import { computed, nextTick, ref, watch } from "vue";
import { useSessionStore } from "../../shared/stores/session";
import { get, post, typeLabels, type KnowledgeType } from "./api";
import { fields, issues, root, suggest, upload, type Batch, type Decision, type Detail, type Entry, type Page, type Preview } from "./importBatches";
import ImportResolution from "./ImportResolution.vue";
import { useWorkspace } from "./useWorkspace";
import "./stage.css";

const session=useSessionStore();
const { busy, actionError, message, act, reset }=useWorkspace();
const history=ref<Page<Batch>>(), active=ref<Batch>(), detail=ref<Detail>();
const file=ref<File>(), preview=ref<Preview>(), mapping=ref<string[]>([]), type=ref<KnowledgeType>("FORMULA");
const page=ref(1), issue=ref(""), query=ref(""), applied=ref(""), selected=ref<number[]>([]);
const notice=ref("");
const total=computed(()=> (active.value ? detail.value : history.value)?.total ?? 0);
const ready=computed(()=>detail.value?.items.filter(row=>row.canDraft).map(row=>row.rowNo) ?? []);
const generation=ref(0);
function list(n=1){
  act(()=>get<Page<Batch>>(root,{page:n}),data=>{
    history.value=data;
    active.value=detail.value=undefined;
    notice.value="";
    page.value=n;
  },"");
}
watch(()=>session.user?.id, id=>{
  reset();
  file.value=preview.value=history.value=active.value=detail.value=undefined;
  selected.value=[];
  issue.value=query.value=applied.value=notice.value="";
  if(id) list();
},{immediate:true,flush:"sync"});

function choose(event:Event){
  const input=event.target as HTMLInputElement;
  const next=input.files?.[0];
  input.value="";
  if(!next)return;
  preview.value=undefined;
  message.value="";
  file.value=next;
  if(next.size>32*1024*1024){actionError.value="文件超过 32 MiB";return;}
  act(()=>upload<Preview>(next),data=>{
    preview.value=data;
    mapping.value=data.headers.map(suggest);
    type.value=mapping.value.includes("composition")?"FORMULA":"CONCEPT";
  },"");
}
function show(batch:Batch,n=1,filter="",q="",feedback=""){
  act(()=>get<Detail>(root+"/"+batch.id,{page:n,issue:filter,q}),data=>{
    active.value={...batch,filename:data.filename};
    detail.value=data;
    generation.value++;
    selected.value=[];
    page.value=n;
    issue.value=filter;
    applied.value=query.value=q;
    notice.value=feedback;
  },"");
}
function stage(){
  const input=file.value;
  if(!input)return;
  act(()=>upload<{id:string;reused:boolean}>(input,mapping.value,type.value),result=>{
    const batch={id:result.id,filename:input.name,total:preview.value!.total,createdAt:""};
    file.value=preview.value=undefined;
    const owner=session.user?.id;
    nextTick(()=>{
      if(owner && owner===session.user?.id) show(batch,1,"","",notice.value);
    });
    notice.value=result.reused?"文件与映射相同，已复用原批次。":"批次已保存。";
  },"");
}
function decide(row:Entry,decision:Decision){
  const batch=active.value!;
  const owner=session.user?.id;
  const feedback={LINK:"已关联药材",RESTORE:"已恢复待整理状态",VARIANT:"已生成独立草稿",SKIP:"已跳过，可在已跳过中恢复"};
  const url=root+"/"+batch.id+"/rows/"+row.rowNo+"/decision";
  act(()=>post(url,{...decision,expectedVersion:row.version}),()=>{
    const remaining=total.value-(issue.value?1:0);
    const n=Math.max(1,Math.min(page.value,Math.ceil(remaining/20)));
    nextTick(()=>{
      if(owner && owner===session.user?.id)show(batch,n,issue.value,applied.value,feedback[decision.action]);
    });
  },"");
}
function drafts(){
  const batch=active.value!;
  const rows=[...selected.value];
  act(()=>post<{ids:string[]}>(root+"/"+batch.id+"/drafts",{rows}),result=>{
    const sorted=rows.sort((a,b)=>a-b);
    for(const row of detail.value!.items){
      const index=sorted.indexOf(row.rowNo);
      if(index>=0){
        const stats=detail.value!.stats;
        stats[row.issue]=(stats[row.issue]??1)-1;
        row.draftId=result.ids[index];row.issue="DRAFT";row.canDraft=false;
        row.draftName=row.name;row.matches=undefined;
      }
    }
    const stats=detail.value!.stats;
    stats.DRAFT=(stats.DRAFT??0)+rows.length;
    if(issue.value){
      detail.value!.items=detail.value!.items.filter(row=>!row.draftId);
      detail.value!.total-=rows.length;
      const owner=session.user?.id;
      nextTick(()=>{
        if(owner && owner===session.user?.id)show(batch,Math.max(1,Math.min(page.value,Math.ceil(total.value/20))),issue.value,applied.value,"草稿已生成，可在“已生成”中打开。");
      });
    }
    selected.value=[];
  },"草稿已生成，请打开稿件补充依据并提交审核。");
}
function navigate(n:number){
  if(active.value)show(active.value,n,issue.value,applied.value);
  else list(n);
}
</script>

<template>
<section class="stage-page source-workflow imports">
  <RouterLink class="back-link" to="/contribute?tab=knowledge">← 贡献工作台</RouterLink>
  <h1>结构化导入</h1>
  <p class="muted">文件先存入个人待整理区。确认后生成草稿，补充来源依据并通过专业审核后才能公开。</p>
  <p v-if="actionError" role="alert">{{actionError}}</p>
  <p role="status">{{busy?'正在处理，请稍候…':message||notice}}</p>
  <fieldset :disabled="busy">
    <template v-if="!active">
      <div class="panel">
        <h2>新建批次</h2>
        <p>UTF-8，首行列名。支持 CSV、TSV、制表符 TXT，或仅含一个根目录数据文件的 ZIP。解压前后均不超过 32 MiB，最多 5 万条、32 列。</p>
        <input aria-label="选择结构化文件" type="file" accept=".csv,.tsv,.txt,.zip" @change="choose">
        <template v-if="preview">
          <h3>{{file?.name}} · {{preview.total}} 条</h3>
          <p>请核对前 {{preview.sample.length}} 条样例。至少指定规范名称和正文或组成。“仅保留原值”的列不会写进草稿。</p>
          <p>别名可用顿号、逗号、分号或竖线分隔。药材匹配保留炮制和部位差异。</p>
          <label>未映射类型列时使用
            <select v-model="type" :disabled="mapping.includes('type')">
              <option v-for="(label,key) in typeLabels" :key="key" :value="key">{{label}}</option>
            </select>
          </label>
          <div class="scroll">
            <table><thead><tr><th>原始列</th><th>目标字段</th><th v-for="(_,i) in preview.sample" :key="i">样例 {{i+1}}</th></tr></thead>
              <tbody><tr v-for="(header,i) in preview.headers" :key="i">
                <th>{{header||'空列 '+(i+1)}}</th>
                <td><select v-model="mapping[i]" :aria-label="'第 '+(i+1)+' 列映射'"><option v-for="(label,key) in fields" :key="key" :value="key">{{label}}</option></select></td>
                <td v-for="(row,j) in preview.sample" :key="j"><div class="sample">{{row[i]}}</div></td>
              </tr></tbody>
            </table>
          </div>
          <button class="source-primary" @click="stage">保存到待整理区</button>
        </template>
      </div>
      <div class="bar"><h2>我的批次</h2><button @click="list()">刷新</button></div>
      <p v-if="history?.total===0">还没有导入记录。</p>
      <button v-for="b in history?.items" :key="b.id" class="batch" @click="show(b)">
        <strong>#{{b.id}}　{{b.filename}}</strong><span>{{new Date(b.createdAt).toLocaleString()}} · {{b.total}} 条　查看 →</span>
      </button>
    </template>
    <template v-else-if="detail">
      <button @click="list()">← 我的批次</button>
      <h2>#{{active.id}}　{{active.filename}} · {{active.total}} 条</h2>
      <p>药材候选以当前公开版本为准，匹配统计按导入时记录。遇到同名方，请对照组成和出处后分别命名。跳过的记录可以恢复。</p>
      <div class="bar">
        <button :aria-pressed="!issue" @click="show(active)">全部 {{active.total}}</button>
        <button v-for="(count,key) in detail.stats" :key="key" :aria-pressed="issue===key" @click="show(active,1,String(key))">{{issues[key]}} {{count}}</button>
      </div>
      <form class="bar" @submit.prevent="show(active,1,issue,query)">
        <input v-model.trim="query" type="search" maxlength="160" aria-label="检索名称" placeholder="输入规范名称">
        <button>查找</button><span>共 {{total}} 条</span>
      </form>
      <div class="bar">
        <button :disabled="!ready.length" @click="selected=selected.length===ready.length?[]:[...ready]">{{selected.length&&selected.length===ready.length?'取消全选':'选中本页待确认项'}}</button>
        <button class="source-primary" :disabled="!selected.length" @click="drafts">确认生成 {{selected.length}} 条草稿</button>
      </div>
      <article v-for="row in detail.items" :key="generation+'-'+row.rowNo">
        <div class="bar">
          <label><input v-if="row.canDraft" v-model="selected" type="checkbox" :value="row.rowNo"> 第 {{row.rowNo}} 条　<strong>{{row.name||'未命名'}}</strong></label>
          <strong v-if="row.draftName && row.draftName!==row.name">→ {{row.draftName}}</strong>
          <span>{{row.kind}} · {{issues[row.issue]}}</span>
          <RouterLink v-if="row.draftId" :to="'/contribute/knowledge/'+row.draftId">打开草稿 →</RouterLink>
        </div>
        <details><summary>核对原始字段{{row.body?'与草稿正文':''}}</summary>
          <dl v-for="(value,i) in row.cells" :key="i"><dt>{{detail.headers[i]||'列 '+(i+1)}} · {{fields[detail.mapping.fields[i]??'skip']}}</dt><dd>{{value||'空'}}</dd></dl>
          <p v-if="row.body" class="body">{{row.body}}</p>
        </details>
        <ImportResolution :batch="active.id" :row="row" @decide="decide(row,$event)" />
      </article>
    </template>
    <div v-if="total>20||page>1" class="bar">
      <button :disabled="page===1" @click="navigate(page-1)">上一页</button>
      <span>第 {{page}} 页</span>
      <button :disabled="page*20>=total" @click="navigate(page+1)">下一页</button>
    </div>
  </fieldset>
</section>
</template>

<style scoped>
.imports{overflow-wrap:anywhere;max-width:1080px;margin:auto}
fieldset{min-width:0;border:none;margin:0;padding:0}
.panel,article{background:var(--paper);padding:clamp(12px,2vw,24px);border:1px solid var(--line);border-radius:var(--radius);margin:12px 0}
.bar,.batch{display:flex;flex-wrap:wrap;align-items:center;gap:10px;margin:14px 0}
.batch{width:100%;justify-content:space-between;text-align:left}
.scroll{overflow:auto;margin:18px 0}
table{border-collapse:collapse;text-align:left}
td,th{padding:10px;border-bottom:1px solid var(--line)}
.sample{width:14em;max-height:7em;overflow:auto;white-space:pre-wrap}
input,select{max-width:100%;padding:9px;border:1px solid var(--line);border-radius:6px;background:var(--paper);color:inherit}
input[type=checkbox]{width:18px;height:18px;accent-color:var(--primary)}
button[aria-pressed=true],.body{background:var(--primary-soft);color:var(--primary)}
summary{cursor:pointer;color:var(--primary)}
dd,.body{white-space:pre-wrap;padding:10px;margin:0}
[role=alert]{color:#a23721}
</style>
