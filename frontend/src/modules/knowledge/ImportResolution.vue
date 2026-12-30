<script setup lang="ts">
import { computed, ref } from "vue";
import { get } from "./api";
import { issues, root, type Decision, type Entry, type FormulaGroup } from "./importBatches";
import { useWorkspace } from "./useWorkspace";

const props=defineProps<{batch:string; row:Entry}>();
const emit=defineEmits<{decide:[decision:Decision]}>();
const { loading, error, load }=useWorkspace();
const group=ref<FormulaGroup>(), page=ref(1), variant=ref(""), choice=ref("");
const target=computed(()=>props.row.matches?.length===1 ? props.row.matches[0]?.revisionId : choice.value);
const canRename=computed(()=>["CONFLICT","EXISTING","OWN","READY"].includes(props.row.issue));
function compare(n:number){
  load(()=>get<FormulaGroup>(root+"/"+props.batch+"/rows/"+props.row.rowNo+"/formulas",{page:n}),data=>{
    group.value=data;
    page.value=n;
  });
}
</script>

<template>
  <div class="resolution">
    <template v-if="row.issue==='SKIPPED'">
      <p>跳过前为「{{issues[row.originalIssue]}}」，原始数据仍保留。</p>
      <button @click="emit('decide',{action:'RESTORE'})">恢复此条</button>
    </template>
    <template v-else-if="row.issue==='LINKED'">
      <p v-if="row.linked">已关联公开药材
        <RouterLink :to="'/knowledge/'+row.linked.resourceId">{{row.linked.canonicalName}}</RouterLink>
        · 版本 #{{row.linked.revisionId}}
      </p>
      <p v-else role="alert">原关联版本已变更或不再公开，请解除后重新核对。</p>
      <button @click="emit('decide',{action:'RESTORE'})">解除关联</button>
    </template>
    <template v-else>
      <div v-if="row.matches" class="match">
        <p v-if="row.aliases?.length">整理后别名　{{row.aliases.join('、')}}</p>
        <template v-if="row.matches.length">
          <strong>{{row.matches.length===1?'找到一项公开药材，请核对':'存在多个候选，请查看详情后选择'}}</strong>
          <label v-for="option in row.matches" :key="option.revisionId">
            <input v-if="row.matches.length>1" v-model="choice" type="radio"
              :name="'herb-'+row.rowNo" :value="option.revisionId">
            <RouterLink :to="'/knowledge/'+option.resourceId" target="_blank" rel="noopener">{{option.canonicalName}} ↗</RouterLink>
            <span>{{option.matchedBy==='NAME'?'规范名':'别名'}}「{{option.input}}」命中 · 版本 #{{option.revisionId}}</span>
          </label>
          <button class="source-primary" :disabled="!target" @click="target && emit('decide',{action:'LINK',revisionId:target})">确认关联药材</button>
          <p>仅保存本条与公开版本的关联，不修改已有药材。</p>
        </template>
        <p v-else>未匹配到有效公开药材。{{row.canDraft?'核对后可勾选生成草稿。':'请先核对同名记录。'}}</p>
      </div>
      <template v-if="row.kind==='FORMULA' && row.name">
        <button v-if="!group" :disabled="loading" @click="compare(1)">{{loading?'正在读取…':'对照同名方'}}</button>
        <button v-else @click="group=undefined">收起对照</button>
        <p v-if="error" role="alert">{{error}}</p>
        <div v-if="group" class="comparison">
          <strong>本批「{{row.name}}」共 {{group.total}} 条</strong>
          <p v-for="item in group.published" :key="item.id">同名公开方剂&#12288;
            <RouterLink :to="'/knowledge/'+item.id" target="_blank" rel="noopener">{{item.title}} ↗</RouterLink>
          </p>
          <ol>
            <li v-for="item in group.items" :key="item.rowNo" :class="{current:item.rowNo===row.rowNo}">
              <b>第 {{item.rowNo}} 条{{item.rowNo===row.rowNo?' · 当前':''}}　{{item.draftName||issues[item.issue]}}</b>
              <p>出处　{{item.reference||'未提供'}}</p>
              <p>组成　{{item.composition||'未提供'}}</p>
              <p v-if="item.body">正文　{{item.body}}</p>
            </li>
          </ol>
          <div v-if="group.total>20">
            <button :disabled="loading||page===1" @click="compare(page-1)">上一组</button>
            第 {{page}} 页
            <button :disabled="loading||page*20>=group.total" @click="compare(page+1)">下一组</button>
          </div>
          <form v-if="canRename" @submit.prevent="emit('decide',{action:'VARIANT',name:variant})">
            <label>第 {{row.rowNo}} 条的独立规范名
              <input v-model.trim="variant" maxlength="160" required placeholder="根据出处或组成填写可区分的名称">
            </label>
            <button class="source-primary" :disabled="!variant||variant===row.name">另名生成草稿</button>
          </form>
        </div>
      </template>
      <button v-if="!row.draftId" @click="emit('decide',{action:'SKIP'})">跳过此条</button>
    </template>
  </div>
</template>

<style scoped>
.resolution{margin-top:12px;overflow-wrap:anywhere}
.resolution button{margin:4px 10px 4px 0}
.match,.comparison{padding:14px;background:var(--primary-soft);border-radius:var(--radius)}
.match label,form{display:flex;align-items:center;flex-wrap:wrap;gap:10px;margin:12px 0}
.match input{accent-color:var(--primary);width:18px;height:18px}
.comparison ol{list-style:none;padding:0;display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,280px),1fr));gap:10px}
.comparison li{padding:12px;min-width:0;background:var(--paper);border:1px solid var(--line);border-radius:var(--radius)}
.comparison li.current{border-color:var(--primary)}
.comparison p{white-space:pre-wrap;margin:6px 0}
form label{display:grid;gap:6px;flex:1 1 260px;min-width:0}
form input{width:100%;box-sizing:border-box;min-width:0;padding:10px;border:1px solid var(--line);border-radius:6px}
[role=alert]{color:#a23721}
</style>
