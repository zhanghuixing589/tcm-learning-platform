<script setup lang="ts">
import {computed,nextTick,onBeforeUnmount,ref,watch} from "vue";
import {useRoute,useRouter} from "vue-router";
import {useSessionStore} from "../../shared/stores/session";
import {errorMessage} from "../../shared/api/client";
import {stageApi} from "../knowledge/api";
import {qaApi,type Message,type Result,type Saved,type Session} from "./sessions";
import FormulaPanel from "./FormulaPanel.vue";
import AnswerDetails from "./AnswerDetails.vue";
import "./qa.css";

const route=useRoute(),router=useRouter(),account=useSessionStore();
const list=ref<Session[]>([]),saved=ref<Saved[]>([]),messages=ref<Message[]>([]);
const details=ref<Record<string,Result>>({}), draft=ref(""), error=ref(""), sideError=ref("");
const sessionId=ref(""), tab=ref<"chat"|"formula">("chat"), showSaved=ref(false);
const scene=ref<{name:string;revisionId:string}>(),blocked=ref(false), busy=ref(false);
const log=ref<HTMLElement>(),box=ref<HTMLTextAreaElement>(),stopping=ref(false);
const active=computed(()=>messages.value.find(m=>m.status==="GENERATING"));
const title=computed(()=>list.value.find(s=>s.id===sessionId.value)?.title||"新对话");
let epoch=0,sidebar=0,controller:AbortController|undefined;
let retry:{text:string;key:string}|undefined;
function reset(){
  ++epoch;controller?.abort();controller=undefined;retry=undefined;
  messages.value=[];details.value={};draft.value="";error.value="";sessionId.value="";
  busy.value=stopping.value=blocked.value=false;scene.value=undefined;tab.value="chat";
}
async function refresh(){
  const n=++sidebar;
  try{
    const [a,b]=await Promise.all([qaApi.list(),qaApi.saved()]);
    if(n===sidebar){list.value=a;saved.value=b;sideError.value=""}
  }catch(e){if(n===sidebar)sideError.value=errorMessage(e)}
}
async function start(){
  reset();list.value=[];saved.value=[];sideError.value="";++sidebar;
  if(!account.user)return;
  void refresh();
  const {resourceId,revisionId}=route.query;
  showSaved.value=route.query.view==='saved' && !resourceId && !revisionId;
  if(!revisionId&&!resourceId)return;
  const n=epoch;blocked.value=true;
  try{
    if(typeof resourceId!=="string"||!/^[1-9]\d*$/.test(resourceId))throw new Error("知识链接无效");
    const item=await stageApi.detail(resourceId);
    if(n!==epoch)return;
    if(item.revisionId!==revisionId)throw new Error("该知识版本已变化，请从知识详情重新进入。");
    scene.value={name:item.canonicalName,revisionId};blocked.value=false;
  }catch(e){if(n===epoch)error.value=errorMessage(e)}
}
watch([()=>account.user?.id,()=>route.fullPath],start,{immediate:true});
onBeforeUnmount(()=>{++epoch;++sidebar;controller?.abort()});
function fresh(){
  showSaved.value=false;
  if(route.query.revisionId||route.query.resourceId||route.query.view==='saved')void router.replace("/qa");
  else reset();
}
async function scroll(id?:string){
  await nextTick();
  if(id)document.getElementById("answer-"+id)?.scrollIntoView({block:"center"});
  else if(log.value)log.value.scrollTop=log.value.scrollHeight;
}
async function open(id:string,focus?:string){
  reset();sessionId.value=id;busy.value=true;
  const n=epoch;
  try{
    const rows=await qaApi.history(id);
    if(n!==epoch)return;
    messages.value=rows.reverse();
    const key=focus||rows.at(-1)?.id;
    if(key)await inspect(key);
    const previous=[...rows].reverse().find(m=>m.role==="USER");
    if(n===epoch&&previous?.revisionId)scene.value={name:"知识版本 "+previous.revisionId,revisionId:previous.revisionId};
    if(n===epoch)void scroll(focus);
  }catch(e){if(n===epoch){error.value=errorMessage(e);blocked.value=true}}
  finally{if(n===epoch)busy.value=false}
}
function apply(data:Result){
  const row=messages.value.find(m=>m.id===data.id);
  if(row){row.body=data.body;row.status=data.status}
  details.value[data.id]=data;
}
async function inspect(id:string){
  const n=epoch;
  try{const data=await qaApi.result(id);if(n===epoch)apply(data)}
  catch(e){if(n===epoch)error.value=errorMessage(e)}
}
async function stop(){
  const id=active.value?.id,n=epoch;
  if(!id)return;
  stopping.value=true;
  try{
    const data=await qaApi.stop(id);
    if(n===epoch){apply(data);controller?.abort()}
  }catch(e){if(n===epoch)error.value=errorMessage(e)}
  finally{if(n===epoch)stopping.value=false}
}
async function archive(){
  if(!confirm("归档后，这段对话及其中已保存的回答将从列表隐藏。确定归档？"))return;
  const n=epoch;busy.value=true;
  try{await qaApi.archive(sessionId.value);if(n===epoch){fresh();void refresh()}}
  catch(e){if(n===epoch){error.value=errorMessage(e);busy.value=false}}
}
async function ask(){
  const text=draft.value.trim(),n=epoch;
  if(!text||busy.value||blocked.value||active.value)return;
  busy.value=true;error.value="";
  let id="";
  try{
    if(!sessionId.value){
      const s=await qaApi.create(Array.from(text).slice(0,40).join(""));
      if(n!==epoch)return;
      sessionId.value=s.id;
    }
    if(retry?.text!==text)retry={text,key:crypto.randomUUID()};
    const pair=await qaApi.submit(sessionId.value,text,retry.key,scene.value?.revisionId);
    if(n!==epoch)return;
    retry=undefined;draft.value="";id=pair.assistantMessageId;
    const common={created_at:new Date().toISOString(),refusalReason:null};
    messages.value.push({...common,id:pair.userMessageId,role:"USER",body:text,status:"COMPLETED",parentMessageId:null,revisionId:scene.value?.revisionId},
      {...common,id,role:"ASSISTANT",body:"",status:pair.status,parentMessageId:pair.userMessageId});
    void refresh();void scroll();
    if(pair.status!=="GENERATING"){await inspect(id);return}
    controller=new AbortController();
    const signal=controller.signal;
    await qaApi.stream(id,event=>{
      if(n!==epoch||signal.aborted)return;
      if(event.event==="delta"&&active.value?.id===id)active.value.body+=event.data.text;
      if(event.event==="done"||event.event==="error")apply(event.data);
      const el=log.value;
      if(el&&el.scrollHeight-el.clientHeight-el.scrollTop<90)void scroll();
    },signal);
  }catch(e){
    if(n!==epoch||controller?.signal.aborted)return;
    if(id){
      const interrupted=messages.value.find(m=>m.id===id&&m.status==="GENERATING");
      if(interrupted)interrupted.body="";
      await inspect(id);
      if(n===epoch&&messages.value.some(m=>m.status==="GENERATING"))error.value="连接已中断，请刷新回答状态或停止生成。";
    }else error.value=errorMessage(e);
  }finally{if(n===epoch){busy.value=false;controller=undefined}}
}
function retryQuestion(m:Message){
  draft.value=messages.value.find(x=>x.id===m.parentMessageId)?.body||"";
  box.value?.focus();
}
const failures:Record<string,string>={MODEL_NOT_CONFIGURED:"暂未配置生成模型",UPSTREAM_TIMEOUT:"模型响应超时",UPSTREAM_RATE_LIMITED:"模型请求已达上限",EVIDENCE_REVOKED:"资料授权或发布状态已变化",GENERATION_BUSY:"生成服务繁忙",RUN_TIMEOUT:"本次请求已超时"};
</script>
<template>
  <div class="qa-page">
    <aside class="qa-rail">
      <button class="qa-primary" :disabled="busy" @click="fresh">＋ 新对话</button>
      <div class="qa-tabs"><button :aria-pressed="!showSaved" @click="showSaved=false">历史对话</button><button :aria-pressed="showSaved" @click="showSaved=true">已保存</button></div>
      <p v-if="sideError" role="alert">{{sideError}} <button @click="refresh">重试</button></p>
      <div class="qa-list">
        <template v-if="showSaved">
          <button v-for="s in saved" :key="s.id" :disabled="busy" @click="open(s.sessionId,s.id)">{{s.question}}</button>
          <p v-if="!saved.length">暂无保存的回答</p>
        </template>
        <template v-else>
          <button v-for="s in list" :key="s.id" :aria-current="sessionId===s.id" :disabled="busy" @click="open(s.id)">{{s.title}}</button>
          <p v-if="!list.length">提问后，对话会保存在这里。</p>
        </template>
      </div>
    </aside>
    <section class="qa-paper">
      <header>
        <h1>知识问答</h1>
        <div class="qa-tabs"><button :aria-pressed="tab==='chat'" @click="tab='chat'">问答</button><button :disabled="busy" :aria-pressed="tab==='formula'" @click="tab='formula'">方剂解读</button></div>
      </header>
      <FormulaPanel v-if="tab==='formula'" :key="epoch"/>
      <template v-else>
        <div v-if="sessionId" class="qa-session"><strong>{{title}}</strong><button :disabled="busy||!!active" @click="archive">归档对话</button></div>
        <div ref="log" class="qa-log" aria-label="对话内容" tabindex="0">
          <section v-if="!messages.length&&!busy" class="qa-intro">
            <img src="/images/botanical-chrysanthemum.webp" alt=""/>
            <h2>{{scene?'围绕「'+scene.name+'」提问':'今天想了解什么？'}}</h2>
            <p>从已审核的知识中查找依据，沿引用回到原文。</p>
            <div><button v-for="q in (scene?['这条知识的主要内容是什么？','原文有哪些相关记载？']:['菊花有哪些别名？','四君子汤由哪些药材组成？'])" :key="q" @click="draft=q;box?.focus()">{{q}}</button></div>
          </section>
          <p v-if="!messages.length&&busy" role="status">正在加载…</p>
          <article v-for="m in messages" :id="'answer-'+m.id" :key="m.id" :class="m.role==='USER'?'qa-question':'qa-answer'">
            <small v-if="m.revisionId">知识版本 {{m.revisionId}}</small>
            <p v-if="m.body" class="qa-text">{{m.body}}</p>
            <template v-if="m.role==='ASSISTANT'">
              <p v-if="m.status==='GENERATING'" role="status">{{busy?'正在生成 · 内容待核验':'尚未完成'}} <button v-if="!busy" @click="inspect(m.id)">刷新状态</button></p>
              <p v-if="m.status==='FAILED'||m.status==='STOPPED'" class="qa-warning">{{m.status==='STOPPED'?'已停止生成':failures[details[m.id]?.errorCode||'']||'本次生成失败'}} <button :disabled="busy" @click="retryQuestion(m)">重新编辑</button></p>
              <template v-if="m.status!=='GENERATING'">
                <AnswerDetails v-if="details[m.id]" :id="m.id" :initial="details[m.id]" @changed="refresh"/>
                <button v-else @click="inspect(m.id)">查看引用与记录</button>
              </template>
            </template>
          </article>
        </div>
        <p v-if="error" role="alert">{{error}}</p>
        <form class="qa-compose" @submit.prevent="ask">
          <small v-if="scene">限定依据 · {{scene.name}} <button type="button" :disabled="busy" @click="fresh">取消限定</button></small>
          <textarea ref="box" v-model="draft" aria-label="输入问题" rows="2" placeholder="输入你想了解的中医知识…" :disabled="busy||blocked" @keydown.ctrl.enter.prevent="ask"/>
          <div><small>仅供科普学习，不用于诊断或开方。</small>
            <button v-if="active" class="qa-primary" type="button" :disabled="stopping" @click="stop">停止生成</button>
            <button v-else class="qa-primary" :disabled="busy||blocked||!draft.trim()||Array.from(draft.trim()).length>4000">{{busy?'处理中…':'发送 ↑'}}</button>
          </div>
        </form>
      </template>
    </section>
  </div>
</template>
