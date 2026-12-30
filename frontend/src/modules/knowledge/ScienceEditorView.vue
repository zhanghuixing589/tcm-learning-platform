<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { errorMessage } from '../../shared/api/client';
import { stageApi, type SourceDocument } from './api';
import { scienceApi, type ScienceInput, type ScienceResource } from './scienceApi';
import { professionalApi, type ProfessionalDomain } from './professionalApi';
import './stage.css';
import './science-workflow.css';
const route=useRoute(),router=useRouter(),session=useSessionStore();
const item=ref<ScienceResource|null>(null),file=ref<File|null>(null),busy=ref(false),loading=ref(false),error=ref(''),message=ref(''),domains=ref<ProfessionalDomain[]>([]);
const form=reactive({ title:'',author:'',publisher:'',publicationYear:'',sourceUrl:'',summary:'',citations:'',proposedDomainIds:[] as string[],licenseType:'AUTHORIZED' as ScienceInput['rights']['licenseType'],copyrightSource:'',authorizationScope:'',publicReadingAllowed:true,publicDownloadAllowed:false });
const origin=ref<SourceDocument|null>(null);
const retryProcessing=ref(false);
let requestKey='';
let epoch=0;onBeforeUnmount(()=>epoch++);
function reset(){retryProcessing.value=false;origin.value=null;requestKey="";Object.assign(form,{title:'',author:'',publisher:'',publicationYear:'',sourceUrl:'',summary:'',citations:'',proposedDomainIds:[],licenseType:'AUTHORIZED',copyrightSource:'',authorizationScope:'',publicReadingAllowed:true,publicDownloadAllowed:false});file.value=null;item.value=null;message.value='';}
async function load(){const ticket=++epoch;busy.value=false;reset();error.value='';loading.value=true;try{const directory=await professionalApi.submissionDomains();if(ticket!==epoch)return;domains.value=directory;
if(!route.params.id && route.query.sourceId!==undefined){
  const id=String(route.query.sourceId);
  if(!/^[1-9][0-9]*$/.test(id)) throw new Error('来源编号无效');
  const source=await stageApi.source(id);
  if(ticket!==epoch)return;
  if(source.submittedBy!==session.user?.id || source.sourceType!=='BOOK' || source.reviewState!=='APPROVED'
    || source.availability!=='ACTIVE' || !source.fileId || source.lockVersion==null)
    throw new Error('请从本人已审核通过且有效的书籍来源创建科普书稿。');
  origin.value=source;
  requestKey=crypto.randomUUID();
  Object.assign(form,{title:source.title,author:source.author||'',publisher:source.publisher||'',
    publicationYear:String(source.publicationYear||''),sourceUrl:source.sourceUrl||'',
    licenseType:'UNKNOWN',publicReadingAllowed:false,publicDownloadAllowed:false});
}
if(route.params.id){const r=await scienceApi.detail(String(route.params.id));if(ticket!==epoch)return;item.value=r;const m=r.metadata||{};Object.assign(form,{title:r.title,author:String(m.author||''),publisher:String(m.publisher||''),publicationYear:String(m.publicationYear||''),sourceUrl:String(m.sourceUrl||''),summary:String(m.summary||''),citations:Array.isArray(m.citations)?m.citations.join('\n'):'',proposedDomainIds:Array.isArray(m.proposedDomainIds)?m.proposedDomainIds.filter((id:unknown)=>directory.some(d=>d.id===id)):[],...r.rights});if(Array.isArray(m.proposedDomainIds)&&m.proposedDomainIds.some((id:unknown)=>!directory.some(d=>d.id===id)))message.value='原修订包含当前投稿目录以外的领域，历史记录仍保留；新修订请重新核对专业领域。';}}catch(e){if(ticket===epoch)error.value=errorMessage(e);}finally{if(ticket===epoch)loading.value=false;}}
async function startLinkedBook(id:string) {
  if (busy.value || String(route.params.id)!==id || !session.user?.permissions.includes('science:submit')) return;
  const ticket=epoch;
  busy.value=true;
  retryProcessing.value=false;
  error.value='';
  try {
    await scienceApi.process(id);
    if(ticket===epoch) message.value='科普书稿已保存并开始处理。处理完成后请在我的科普投稿中独立送审。';
  } catch(e) {
    if(ticket!==epoch) return;
    retryProcessing.value=true;
    error.value='科普书稿已保存，处理未确认成功。请核对处理状态后重试。'+errorMessage(e);
  } finally { if(ticket===epoch) busy.value=false; }
}

async function save(){
  if(busy.value || loading.value) return;
  error.value='';
  if(!form.title.trim() || (!item.value && !file.value && !origin.value)){
    error.value='请填写标题并选择原始文件。';
    return;
  }
  if(!form.copyrightSource.trim() || !form.authorizationScope.trim()){
    error.value='请完整说明版权来源及科普阅读用途授权。';
    return;
  }
  const ticket=epoch;
  busy.value=true;
  try{
    const source=origin.value;
    let fileId=item.value?.fileId || source?.fileId;
    if(file.value && !source) fileId=(await scienceApi.upload(file.value)).id;
    if(ticket!==epoch) return;
    if(!fileId) throw new Error('缺少已授权原始文件');
    const input:ScienceInput={
      fileId,title:form.title.trim(),
      rights:{licenseType:form.licenseType,copyrightSource:form.copyrightSource,
        authorizationScope:form.authorizationScope,publicReadingAllowed:form.publicReadingAllowed,
        publicDownloadAllowed:form.publicDownloadAllowed},
      metadata:{...(item.value?.metadata||{}),author:form.author,publisher:form.publisher,
        ...(form.publicationYear?{publicationYear:Number(form.publicationYear)}:{}),
        sourceUrl:form.sourceUrl,summary:form.summary,citations:form.citations.split('\n').map(x=>x.trim()).filter(Boolean),
        proposedDomainIds:form.proposedDomainIds}
    };
    const saved=item.value
      ?await scienceApi.revise(item.value.id,{...input,expectedRevisionId:item.value.revisionId})
      :source
        ?await scienceApi.fromSource(source.id,source.lockVersion!,requestKey,input)
        :await scienceApi.create(input);
    if(ticket!==epoch) return;
    item.value=saved;
    file.value=null;
    if(source){
      await router.replace('/science/contributions/'+saved.id+'/edit');
      if(session.user?.id===source.submittedBy) await startLinkedBook(saved.id);
      return;
    }
    await scienceApi.process(saved.id);
    if(ticket!==epoch) return;
    message.value='新修订已保存，文件正在处理；处理完成后可在投稿记录中提交审核。';
    await router.replace('/science/contributions/'+saved.id+'/edit');
  }catch(e){
    if(ticket!==epoch) return;
    error.value=errorMessage(e);
    if((e as {response?:{status?:number}}).response?.status===403){
      reset();
      void session.reload().catch(()=>{});
    }
  }finally{if(ticket===epoch)busy.value=false;}
}
watch([()=>route.params.id,()=>route.query.sourceId,()=>session.user?.id,()=>session.user?.permissions.join(',')],load,{immediate:true});
</script>
<template><section class="stage-page science-workflow"><header class="stage-heading"><div><h1>{{ route.params.id?'新建科普修订':route.query.sourceId?'关联创建科普书稿':'投稿科普资源' }}</h1><p>资料用于阅读与学习。专业风险由运营及专业审核流程确认，投稿不会直接发布。</p></div><RouterLink to="/science/contributions">我的科普投稿</RouterLink></header><p v-if="loading" role="status">正在读取投稿资料…</p><p v-if="message" class="science-status" role="status">{{ message }}</p><p v-if="error" role="alert" class="science-error">{{ error }}</p>
<p v-if="origin" class="science-status">复用来源《{{origin.title}}》的原件。请单独核对科普用途授权，来源审核不会自动批准科普发布。</p>
<p v-if="item?.originSourceId && item.submittedBy===session.user?.id">最初关联的书籍来源：<RouterLink :to="'/sources/'+item.originSourceId">查看来源书目</RouterLink></p>
<form v-if="!loading && (route.params.id || route.query.sourceId===undefined || origin)" @submit.prevent="save"><fieldset :disabled="busy"><legend>内容与来源</legend><p v-if="item">每次保存都会创建新修订。有效的旧发布版本会继续保留，新内容必须重新审核。</p><div class="science-form-grid"><label class="stage-field">资源标题<input v-model="form.title" maxlength="240" required></label><p v-if="origin">复用原件：{{origin.fileName}}</p><label v-else class="stage-field">原始文件<input type="file" accept=".epub,.pdf,.doc,.docx,.txt" @change="file=($event.target as HTMLInputElement).files?.[0]||null"><small>{{ item?'不替换时继续使用当前授权文件。':'支持 EPUB、PDF、Word 和 TXT。' }}</small></label><label class="stage-field">作者<input v-model="form.author" maxlength="240"></label><label class="stage-field">出版社<input v-model="form.publisher" maxlength="240"></label><label class="stage-field">出版年份<input v-model="form.publicationYear" type="number" min="1" max="9999"></label><label class="stage-field">来源网址<input v-model="form.sourceUrl" type="url" maxlength="1500"></label></div><label class="stage-field">简介<textarea v-model="form.summary" maxlength="4000" /></label><label class="stage-field">引用依据（每行一项）<textarea v-model="form.citations" maxlength="12000" /></label><fieldset><legend>补充涉及的专业领域</legend><div class="science-domain-grid"><label v-for="d in domains" :key="d.id" class="stage-check"><input v-model="form.proposedDomainIds" type="checkbox" :value="d.id">{{ d.name }}</label></div><p v-if="!domains.length">暂无可选专业领域，请联系管理员检查目录。</p><p>这里是补充建议，不能决定免审；必审范围由专业预审确认。</p></fieldset><fieldset><legend>版权及科普用途</legend><label class="stage-field">版权类型<select v-model="form.licenseType"><option v-if="origin || form.licenseType==='UNKNOWN'" value="UNKNOWN">尚未确认</option><option value="OWNED">本人享有权利</option><option value="AUTHORIZED">已获授权</option><option value="PUBLIC_DOMAIN">公共领域</option><option value="OPEN_LICENSE">开放许可</option></select></label><label class="stage-field">版权来源<textarea v-model="form.copyrightSource" required maxlength="4000" /></label><label class="stage-field">用途授权依据<textarea v-model="form.authorizationScope" required maxlength="4000" /></label><label class="stage-check"><input v-model="form.publicReadingAllowed" type="checkbox">允许审核发布后公开阅读</label><label class="stage-check"><input v-model="form.publicDownloadAllowed" type="checkbox">允许审核发布后下载原件</label></fieldset><div class="science-actions"><button v-if="retryProcessing && item" type="button" :disabled="busy" @click="startLinkedBook(item.id)">重试处理当前书稿</button><button class="primary" :disabled="busy" type="submit">{{ busy?'正在保存…':origin?'保存科普书稿并处理文件':'保存新修订并处理文件' }}</button><RouterLink v-if="item" :to="`/science/resources/${item.id}`">查看内容及处理状态</RouterLink></div></fieldset></form></section></template>
