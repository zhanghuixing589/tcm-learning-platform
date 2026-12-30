<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { onBeforeRouteLeave } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { errorMessage } from '../../shared/api/client';
import { stageApi, stateLabels, type SourceDocument, type UploadedFile } from './api';
import SourceWizardView from './SourceWizardView.vue';
import './stage.css';

interface Book {
  key: number;
  name: string;
  file?: File;
  uploaded?: UploadedFile;
  document?: SourceDocument;
  opened?: boolean;
  confirmed?: boolean;
  pending?: boolean;
  error?: string;
}
const session=useSessionStore();
const books=ref<Book[]>([]);
const current=ref<number>();
const busy=ref(false);
const ready=computed(()=>books.value.filter(b=>b.uploaded && !b.confirmed).length);
const authorized=computed(()=>session.user?.permissions.includes('source:submit'));
let epoch=0, serial=0;
function clear(){
  epoch++;
  books.value=[];
  current.value=undefined;
  busy.value=false;
}
watch([()=>session.user?.id,authorized],clear,{flush:'sync'});
onBeforeUnmount(clear);
onBeforeRouteLeave(()=>!books.value.some(b=>b.file || b.uploaded && !b.confirmed)
  || window.confirm('离开将清空本页队列和未保存的修改，已保存的书目仍在工作台。确定离开？'));

function choose(event:Event){
  const input=event.target as HTMLInputElement;
  const selected=Array.from(input.files || []);
  input.value='';
  if(!authorized.value || busy.value || !selected.length) return;
  const start=books.value.length;
  for(const file of selected){
    const valid=file.size>0 && file.size<=50*1024*1024 && /\.(epub|pdf|docx?|txt)$/i.test(file.name);
    books.value.push({key:++serial,name:file.name,...(valid?{file}:{error:'请选择非空且不超过 50 MB 的支持格式'})});
  }
  void upload(books.value.slice(start));
}
async function upload(queue:Book[]){
  if(busy.value || !authorized.value) return;
  const ticket=epoch;
  busy.value=true;
  try {
    for(const row of queue){
      if(ticket!==epoch) return;
      if(!row.file) continue;
      row.pending=true;
      row.error='';
      try {
        const result=await stageApi.upload(row.file);
        if(ticket!==epoch) return;
        row.file=undefined;
        const same=books.value.find(b=>b.uploaded?.id===result.id);
        if(same) row.error='与本页第 '+same.key+' 本原件相同，已跳过';
        else {
          row.uploaded={...result,originalName:row.name};
          if(current.value===undefined) open(row);
        }
      } catch(e){row.error=errorMessage(e);}
      finally {row.pending=false;}
    }
  } finally {if(ticket===epoch) busy.value=false;}
}
function open(row:Book){
  row.opened=true;
  current.value=row.key;
}
function saved(row:Book,document:SourceDocument,confirmed:boolean){
  row.document=document;
  row.confirmed=confirmed;
  if(confirmed && current.value===row.key){
    current.value=undefined;
    const next=books.value.find(b=>b.uploaded && !b.confirmed);
    if(next) open(next);
  }
}
async function refresh(row:Book){
  if(!row.document || row.pending) return;
  row.pending=true;
  row.error='';
  try{row.document=await stageApi.source(row.document.id);}
  catch(e){row.error=errorMessage(e);}
  finally{row.pending=false;}
}
function status(row:Book){
  if(row.pending) return row.document?'刷新中':'上传中';
  const d=row.document;
  if(!d) return row.uploaded?'待核对':row.error?'未导入':'等待上传';
  if(!row.confirmed) return '书目已保存';
  if(d.reviewState!=='DRAFT') return stateLabels[d.reviewState] || d.reviewState;
  if(d.readingEditionId) return '待核对解析结果';
  if(['DEAD','RETRY_WAIT'].includes(d.processingJob?.status || '') || d.parseRun?.status==='FAILED') return '解析异常';
  return '解析中';
}
</script>
<template>
  <section v-if="authorized" class="stage-page book-import">
    <RouterLink to="/contribute?tab=sources">返回资料工作台</RouterLink>
    <header><h1>古籍导入</h1>
      <p>选择多本书后逐本核对版本、书目和授权。解析完成后，请打开每本书的来源概览核对内容并提交专业审核。</p>
      <label class="stage-field">选择古籍文件
        <input type="file" multiple accept=".epub,.pdf,.doc,.docx,.txt" :disabled="busy" @change="choose" />
      </label>
      <small>EPUB、PDF、Word 或 UTF-8 TXT，每本不超过 50 MB。选择后立即上传。本页队列不会跨刷新保留，已保存的书目可在工作台找到。</small>
    </header>
    <div v-if="books.length" class="book-layout">
      <aside aria-label="古籍队列">
        <p role="status">共 {{books.length}} 本 · {{ready}} 本待核对</p>
        <ol>
          <li v-for="row in books" :key="row.key" :class="{chosen:current===row.key}">
            <strong>{{row.key}}. {{row.name}}</strong>
            <p>{{status(row)}}</p>
            <p v-if="row.error" role="alert">{{row.error}}</p>
            <button v-if="row.file && row.error" :disabled="busy" @click="upload([row])">重试上传</button>
            <button v-if="row.uploaded && !row.confirmed" :aria-pressed="current===row.key" @click="open(row)">核对书目与授权</button>
            <template v-if="row.confirmed && row.document">
              <button :disabled="row.pending" @click="refresh(row)">刷新状态</button>
              <RouterLink :to="'/sources/'+row.document.id" target="_blank" rel="noopener">核对解析与送审 ↗</RouterLink>
            </template>
          </li>
        </ol>
      </aside>
      <div class="book-detail">
        <template v-for="row in books" :key="row.key">
          <SourceWizardView v-if="row.opened && row.uploaded && !row.confirmed" v-show="row.key===current"
            :book="row.uploaded" @saved="(d,confirmed)=>saved(row,d,confirmed)" />
        </template>
        <p v-if="!current" role="status">{{busy?'正在逐本上传…':'选择可核对的书目，或在来源概览查看解析和审核进度。'}}</p>
      </div>
    </div>
  </section>
</template>
<style scoped>
.book-import{overflow-wrap:anywhere}
header,aside{padding:1rem;background:#fff;border:1px solid #d6e2d9;border-radius:12px}
header input{display:block;margin:.5rem 0;max-width:100%}
.book-layout{display:grid;grid-template-columns:minmax(15rem,28%) minmax(0,1fr);gap:1rem;margin-top:1rem;align-items:start}
ol{padding:0;list-style:none;max-height:65vh;overflow:auto}
li{padding:1rem;border-top:1px solid #dae5dc}
li.chosen{background:#eef6f1;border-left:3px solid #28664c}
li p{margin:.35rem 0;color:#455e53}
li [role=alert]{color:#9c3524}
button{padding:.5rem;margin:.25rem .5rem .25rem 0;background:white;border:1px solid #96b3a5;border-radius:6px;color:#18553d;cursor:pointer}
.book-detail{min-width:0}
@media(max-width:760px){.book-layout{grid-template-columns:minmax(0,1fr)}ol{max-height:34vh}}
</style>
