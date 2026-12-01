<script setup lang="ts">
import { onBeforeUnmount, reactive, ref } from 'vue';
import type { Page } from '../../shared/api/types';
import { errorMessage } from '../../shared/api/client';
import { topicApi, type CommunityTopic, type CommunityPurpose, type TopicKind, type TopicInput } from './topicApi';
import './community.css';
import './topic-admin.css';
const result=ref<Page<CommunityTopic>|null>(null),purposes=ref<CommunityPurpose[]>([]);
const query=ref(''),kind=ref<TopicKind|''>(''),page=ref(1),applied=ref<{q?:string;kind?:TopicKind}>({});
const loading=ref(false),saving=ref(false),loadError=ref(''),purposeError=ref(''),formError=ref(''),message=ref('');
const selected=ref<CommunityTopic|null>(null),editing=ref(false),conflict=ref(false),latest=ref<CommunityTopic|null>(null);
const form=reactive<TopicInput>({name:'',kind:'SUBJECT',description:'',active:true,sortOrder:0});
let epoch=0,alive=true;
async function load(next=page.value){const ticket=++epoch;page.value=next;loading.value=true;loadError.value='';try{const value=await topicApi.adminList({...applied.value,page:next,pageSize:20});if(ticket===epoch)result.value=value;}catch(cause){if(ticket===epoch)loadError.value=errorMessage(cause);}finally{if(ticket===epoch)loading.value=false;}}
async function loadPurposes(){try{const value=await topicApi.purposes();if(alive){purposes.value=value;purposeError.value='';}}catch{if(alive)purposeError.value='发布目的目录暂未加载';}}
function search(){applied.value={q:query.value.trim()||undefined,kind:kind.value||undefined};void load(1);}
function begin(topic:CommunityTopic|null=null){if(saving.value)return;selected.value=topic;editing.value=true;formError.value=message.value='';conflict.value=false;latest.value=null;Object.assign(form,{name:topic?.name||'',kind:topic?.kind||'SUBJECT',description:topic?.description||'',active:topic?.active??true,sortOrder:topic?.sortOrder??0});}
async function save(){if(saving.value)return;saving.value=true;formError.value=message.value='';try{const value=await topicApi.save(selected.value?.id||null,{...form,...(selected.value?{lockVersion:selected.value.lockVersion}:{})});if(!alive)return;selected.value=value;conflict.value=false;latest.value=null;message.value='话题已保存';void load();}catch(cause){if(alive){formError.value=errorMessage(cause);conflict.value=!!selected.value&&(cause as {response?:{data?:{code?:string}}})?.response?.data?.code==='TOPIC_VERSION_CONFLICT';}}finally{if(alive)saving.value=false;}}
async function compare(){if(!selected.value)return;const id=selected.value.id;try{const value=await topicApi.detail(id);if(alive&&selected.value?.id===id&&conflict.value)latest.value=value;}catch(cause){if(alive&&selected.value?.id===id)formError.value=errorMessage(cause);}}
function adoptVersion(){if(!latest.value||latest.value.id!==selected.value?.id)return;selected.value=latest.value;latest.value=null;conflict.value=false;formError.value='';message.value='已读取最新版本号，表单保留你的输入，请核对后保存。';}
void load();void loadPurposes();onBeforeUnmount(()=>{alive=false;++epoch;});
</script>

<template>
 <section class="community-page topic-admin">
  <header class="community-heading"><div><h1>社区话题管理</h1><p>独立维护知识主题与具体知识对象。归档后保留身份与历史入口。</p></div><button type="button" class="community-primary" data-create :disabled="saving" @click="begin()">新建话题</button></header>
  <details class="topic-purpose-preview"><summary>五个发布目的 · 社区固定分区</summary><p v-if="purposeError" role="alert">{{purposeError}} <button type="button" @click="loadPurposes">重试</button></p><ul v-else><li v-for="purpose in purposes" :key="purpose.id"><strong>{{purpose.name}}</strong><span>{{purpose.description}}</span></li></ul></details>
  <form class="topic-admin-search" role="search" aria-label="搜索话题" @submit.prevent="search"><label>话题名称<input v-model="query" type="search" maxlength="100" /></label><label>话题类型<select v-model="kind"><option value="">全部类型</option><option value="SUBJECT">知识主题</option><option value="OBJECT">具体知识对象</option></select></label><button type="submit" :disabled="loading">搜索</button><button type="button" :disabled="loading" @click="load()">刷新列表</button></form>
  <p v-if="loadError" role="alert" class="error-message">{{loadError}}</p><p v-if="loading" role="status">正在加载话题…</p>
  <div class="topic-admin-layout">
   <section aria-label="话题列表"><p v-if="result">共 {{result.total}} 个话题（含归档）</p><p v-if="result && !result.items.length && !loading">暂无匹配话题，可调整搜索或新建。</p><div v-if="result?.items.length" class="topic-admin-table"><table><thead><tr><th>话题</th><th>类型</th><th>状态</th><th>排序</th><th>操作</th></tr></thead><tbody><tr v-for="topic in result.items" :key="topic.id"><td>{{topic.name}}</td><td>{{topic.kind==='SUBJECT'?'知识主题':'具体对象'}}</td><td>{{topic.active?'已启用':'已归档'}}</td><td>{{topic.sortOrder}}</td><td><button type="button" :disabled="saving" :aria-label="'编辑话题：'+topic.name" @click="begin(topic)">编辑</button></td></tr></tbody></table></div><nav v-if="result && result.total>20" class="community-pagination" aria-label="话题分页"><button type="button" :disabled="loading||page<=1" @click="load(page-1)">上一页</button><span>第 {{page}} / {{Math.ceil(result.total/20)}} 页</span><button type="button" :disabled="loading||page*20>=result.total" @click="load(page+1)">下一页</button></nav></section>
   <form v-if="editing" class="community-panel topic-admin-form" aria-label="维护话题" @submit.prevent="save"><h2>{{selected?'编辑话题':'新建话题'}}</h2><label>话题名称<input v-model="form.name" aria-label="话题名称" required maxlength="64" :disabled="saving" /></label><label>类型<select v-model="form.kind" :disabled="saving"><option value="SUBJECT">知识主题</option><option value="OBJECT">具体知识对象</option></select></label><label>简介<textarea v-model="form.description" maxlength="2000" rows="4" :disabled="saving" /></label><label>排序<input v-model.number="form.sortOrder" type="number" required min="0" max="100000" :disabled="saving" /></label><label class="community-check"><input v-model="form.active" aria-label="允许发布者选择" type="checkbox" :disabled="saving" />允许发布者选择</label><p class="muted">关闭后归档；已有话题身份保留，后续发布不能新选。</p><p v-if="formError" role="alert" class="error-message" data-form-error>{{formError}}</p><p v-if="message" role="status">{{message}}</p><button v-if="conflict" type="button" data-compare @click="compare">核对最新版本</button><section v-if="latest" class="topic-version-comparison"><h3>服务端最新资料（版本 {{latest.lockVersion}}）</h3><dl><dt>名称</dt><dd>{{latest.name}}</dd><dt>类型</dt><dd>{{latest.kind==='SUBJECT'?'知识主题':'具体知识对象'}}</dd><dt>简介</dt><dd>{{latest.description||'无简介'}}</dd><dt>状态与排序</dt><dd>{{latest.active?'已启用':'已归档'}} · {{latest.sortOrder}}</dd></dl><button type="button" data-adopt @click="adoptVersion">保留我的输入，采用此版本号</button></section><div class="community-actions"><button type="submit" class="community-primary" :disabled="saving||conflict">{{saving?'保存中…':'保存话题'}}</button><button type="button" :disabled="saving" @click="editing=false">取消</button></div></form>
  </div>
 </section>
</template>
