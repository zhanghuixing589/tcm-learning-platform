<script setup lang="ts">
import { ref, watch } from "vue";
import { original, qaApi, type Result, type Vote } from "./sessions";
import { errorMessage } from "../../shared/api/client";

const props=defineProps<{id:string; initial?:Result}>();
const emit=defineEmits<{changed:[]}>();
const result=ref<Result>(), busy=ref(false), error=ref(""), note=ref(""), savedNote=ref("");
const rating=ref<Vote>();
let version=0;
const routes: Record<string,string>={HYBRID:"多路检索",STRUCTURED:"知识条目",GRAPH:"知识图谱",VECTOR:"语义检索",REFUSE:"未找到依据"};
async function update(action:()=>Promise<Result>, message=""){
  const current=++version;
  busy.value=true; error.value="";savedNote.value="";
  try {
    const data=await action();
    if(current!==version)return;
    result.value=data;
    if(!message || message==="评价已更新"){
      rating.value=data.rating??undefined;note.value=data.comment??"";
    }
    savedNote.value=message;
    if(message)emit("changed");
  } catch(e){if(current===version)error.value=errorMessage(e)}
  finally{if(current===version)busy.value=false}
}
watch(()=>[props.id,props.initial],()=>{
  result.value=undefined;
  void update(()=>props.initial?Promise.resolve(props.initial):qaApi.result(props.id));
},{immediate:true});
</script>
<template>
  <div class="qa-details">
    <p v-if="error" role="alert">{{error}} <button v-if="!result" @click="update(()=>qaApi.result(id))">重新加载</button></p>
    <template v-if="result">
      <p v-for="key in result.invalidKeys" :key="key" class="qa-warning">[{{key}}] 引用已失效，原文当前不可用。</p>
      <div v-for="c in result.citations" :key="c.key" class="qa-source">
        <RouterLink v-if="c.canRead" :to="original(c.documentId,c.editionId,c.locator)" target="_blank">[{{c.key}}] {{c.title}} · 查看原文 ↗</RouterLink>
        <span v-else>[{{c.key}}] {{c.title}} · 仅开放引用片段</span>
        <blockquote>{{c.quote}}</blockquote>
      </div>
      <div class="qa-tools">
        <template v-if="result.status==='COMPLETED'">
          <button :disabled="busy" :aria-pressed="result.saved" @click="update(()=>qaApi.save(id,!result!.saved),result.saved?'已取消保存':'已保存，可在个人中心的「已保存回答」中查看')">{{result.saved?'取消保存':'保存回答'}}</button>
          <details><summary>{{result.rating?'修改评价':'评价回答'}}</summary>
            <form @submit.prevent="rating && update(()=>qaApi.rate(id,rating!,note),'评价已更新')">
              <select v-model="rating" aria-label="回答评价" required><option disabled :value="undefined">请选择评价</option><option value="HELPFUL">有帮助</option><option value="UNHELPFUL">没有帮助</option><option value="INCORRECT">内容有误</option></select>
              <textarea v-model="note" aria-label="评价说明" placeholder="补充说明（选填）" rows="2" maxlength="10000"/>
              <button :disabled="busy||!rating">提交评价</button>
            </form>
          </details>
        </template>
        <details><summary>运行记录</summary>
          <p>运行编号 {{result.run.id}} · {{routes[result.run.route]||result.run.route}} · 命中 {{result.run.hits}} 条</p>
          <p>模型 {{result.run.model??'未记录'}} · 总耗时 {{result.run.latencyMs??'—'}} ms · 首段 {{result.run.firstTokenMs??'—'}} ms</p>
          <p>输入 / 输出 token　{{result.run.inputTokens??'—'}} / {{result.run.outputTokens??'—'}}</p>
          <p v-if="result.errorCode">原因代码 {{result.errorCode}}</p>
        </details>
      </div>
      <small role="status">{{savedNote}}</small>
    </template>
  </div>
</template>
