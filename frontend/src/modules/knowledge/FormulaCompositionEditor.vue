<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { errorMessage } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import { get, post, type KnowledgeInput, type Ingredient } from "./api";
import { root, type HerbMatch, type FormulaInput, type CompositionPart } from "./importBatches";

const props=defineProps<{ resource:string; value:KnowledgeInput; disabled:boolean }>();
const emit=defineEmits<{findSource:[reference:string]}>();
const session=useSessionStore();
interface Row extends CompositionPart {
  lookup:string; revision:string; evidence:number; confirmed:boolean; searching:boolean; error:string;
}
const source=ref<FormulaInput>({}), text=ref(""), rows=ref<Row[]>([]);
const common=ref(-1), loading=ref(false), parsing=ref(false), originError=ref(""), error=ref(""), notice=ref("");
const selected=computed(()=>rows.value.filter(row=>row.confirmed));
const ids=computed(()=>new Set(props.value.ingredients.map(item=>item.herbResourceId)));
const option=(row:Row)=>row.matches.find(match=>match.revisionId===row.revision);
const duplicate=(row:Row)=>ids.value.has(option(row)?.resourceId??"");
const available=(row:Row)=>!!option(row)&&!duplicate(row)&&!!props.value.evidence[row.evidence];
// A corrected lookup can omit preparation or plant-part qualifiers from the original name.
const transcription=(row:Row)=>row.lookup.trim()===row.name ? row.doseText : row.raw;
const label=(i:number)=>{
  const evidence=props.value.evidence[i]!;
  return [`依据 ${i+1}`,evidence.documentTitle||"来源 "+evidence.documentId,evidence.locationLabel,evidence.quoteText.slice(0,28)].filter(Boolean).join(" · ");
};
let epoch=0;
async function loadOrigin(){
  const ticket=++epoch;
  originError.value="";
  loading.value=true;
  try{
    const result=await get<FormulaInput>(root+"/formula-drafts/"+props.resource);
    if(ticket!==epoch)return;
    source.value=result;
    if(!text.value)text.value=result.composition??"";
  }catch(e){if(ticket===epoch)originError.value=errorMessage(e);}
  finally{if(ticket===epoch)loading.value=false;}
}
function clearPreview(){
  epoch++;
  rows.value=[];
  parsing.value=false;
  common.value=-1;
  error.value=notice.value="";
}
watch(()=>session.user?.id,id=>{
  clearPreview();
  loading.value=false;
  source.value={};
  text.value=originError.value="";
  if(id && props.resource!=="new")void loadOrigin();
},{immediate:true,flush:"sync"});

// A removed evidence entry must never silently select the next quote in the list.
watch(()=>props.value.evidence.slice(),(next,previous)=>{
  if(common.value>=0 && previous[common.value]!==next[common.value])common.value=-1;
  for(const row of rows.value){
    if(row.evidence>=0 && previous[row.evidence]!==next[row.evidence]){
      row.evidence=-1;
      row.confirmed=false;
    }
  }
},{flush:"sync"});
async function parse(){
  clearPreview();
  const ticket=epoch;
  parsing.value=true;
  try{
    const result=await post<{items:CompositionPart[]}>(root+"/formula-preview",{text:text.value});
    if(ticket!==epoch)return;
    rows.value=result.items.map(part=>({
      ...part,lookup:part.name,revision:part.matches.length===1?part.matches[0]!.revisionId:"",
      evidence:-1,confirmed:false,searching:false,error:"",
    }));
  }catch(e){if(ticket===epoch)error.value=errorMessage(e);}
  finally{if(ticket===epoch)parsing.value=false;}
}
function invalidate(row:Row){
  row.revision="";
  row.confirmed=false;
  row.matches=[];
  row.error="";
}
async function lookup(row:Row){
  if(row.searching||!row.lookup.trim())return;
  invalidate(row);
  row.searching=true;
  try{
    const result=await post<{matches:HerbMatch[]}>(root+"/formula-preview",{text:row.lookup,exact:true});
    row.matches=result.matches;
    if(row.matches.length===1)row.revision=row.matches[0]!.revisionId;
  }catch(e){row.error=errorMessage(e);}
  finally{row.searching=false;}
}
function share(){
  for(const row of rows.value){
    if(row.evidence<0 && !duplicate(row))row.evidence=common.value;
  }
}
function append(){
  const used=new Set(ids.value);
  const additions:Ingredient[]=[];
  notice.value=error.value="";
  for(const row of selected.value){
    const herb=option(row);
    if(!herb || !available(row) || used.has(herb.resourceId)){
      error.value="选择中有重复药材或缺少依据，请重新核对。本次未追加。";
      return;
    }
    used.add(herb.resourceId);
    additions.push({
      herbResourceId:herb.resourceId,herbRevisionId:herb.revisionId,herbName:herb.canonicalName,
      role:"UNSPECIFIED",doseText:transcription(row)||undefined,doseValue:row.doseValue??undefined,
      doseUnit:row.doseUnit??undefined,evidenceIndex:row.evidence,
    });
  }
  if(used.size>100){error.value="每份草稿最多 100 味，请减少勾选项。";return;}
  props.value.ingredients.push(...additions);
  for(const row of rows.value)row.confirmed=false;
  notice.value=`已追加 ${additions.length} 味。请在下方方剂组成中复核，再保存草稿。`;
}
</script>

<template>
  <section class="composition stage-section" aria-label="方剂组成解析">
    <h2>方剂组成解析</h2>
    <p class="stage-hint">逐味核对公开药材、原文和依据。只追加勾选项，不换算古代单位，不推断配伍角色。</p>
    <fieldset :disabled="disabled">
      <p v-if="loading" role="status">正在读取导入记录…</p>
      <p v-if="originError" role="alert">{{originError}} <button type="button" @click="loadOrigin">重新读取</button></p>
      <div v-if="source.batchId" class="origin">
        <strong>导入批次 #{{source.batchId}} · 第 {{source.rowNo}} 条</strong>
        <p v-if="source.reference">原始出处（待核对）　{{source.reference}}</p>
        <button v-if="source.reference" type="button" @click="emit('findSource',source.reference)">填入来源搜索框</button>
        <button v-if="source.composition && text!==source.composition" type="button" @click="text=source.composition;clearPreview()">恢复导入原文</button>
      </div>
      <label class="stage-field">组成原文
        <textarea v-model="text" rows="3" maxlength="16384" :disabled="loading" placeholder="粘贴组成，用逗号、顿号、分号或换行分隔" @input="clearPreview"></textarea>
        <small>修改或重新解析会清空本次预选，保留已追加的组成。出处文字仅用于查找来源。</small>
      </label>
      <button type="button" :disabled="loading||parsing||!text.trim()" @click="parse">{{parsing?'解析中…':'解析组成'}}</button>
      <template v-if="rows.length">
        <p>共 {{rows.length}} 项 · 已确认 {{selected.length}} 项</p>
        <p v-if="!value.evidence.length" class="stage-hint">请先在下方“来源依据”添加引文，再逐味确认。</p>
        <div v-else class="pair">
          <label class="stage-field">共用依据
            <select v-model.number="common">
              <option :value="-1">选择本稿依据</option>
              <option v-for="(_,i) in value.evidence" :key="i" :value="i">{{label(i)}}</option>
            </select>
          </label>
          <button type="button" :disabled="common<0" @click="share">填入未选依据的药味</button>
        </div>
        <article v-for="(row,index) in rows" :key="index">
          <strong>第 {{index+1}} 项　{{row.raw}}</strong>
          <p class="stage-hint">用量与附注　{{transcription(row)||"未单独识别"}}{{row.checkDose?" · 请对照原文核实":""}}</p>
          <p v-if="row.lookup.trim()!==row.name" class="stage-hint">已调整匹配药名，追加时在原文用量栏保留该项全文，便于核对炮制和部位。</p>
          <div class="pair">
            <label class="stage-field">核对药名
              <input v-model="row.lookup" maxlength="160" :disabled="row.searching" @input="invalidate(row)" @keydown.enter.prevent="lookup(row)">
            </label>
            <button type="button" :disabled="row.searching||!row.lookup.trim()" @click="lookup(row)">重新匹配</button>
          </div>
          <p v-if="row.error" role="alert">{{row.error}}</p>
          <p v-else-if="!row.matches.length" class="stage-hint">{{row.searching?'正在匹配…':'暂无候选。请核实炮制和部位，再按规范名或别名匹配。'}}</p>
          <label v-else class="stage-field">公开药材
            <select v-model="row.revision" @change="row.confirmed=false">
              <option value="">有多个候选，请选择</option>
              <option v-for="match in row.matches" :key="match.revisionId" :value="match.revisionId">
                {{match.canonicalName}} · {{match.matchedBy==='NAME'?'规范名':'别名'}}「{{match.input}}」 · 版本 #{{match.revisionId}}
              </option>
            </select>
          </label>
          <label class="stage-field">本味依据
            <select v-model.number="row.evidence" @change="row.confirmed=false">
              <option :value="-1">请选择本稿依据</option>
              <option v-for="(_,i) in value.evidence" :key="i" :value="i">{{label(i)}}</option>
            </select>
          </label>
          <blockquote v-if="value.evidence[row.evidence]">{{value.evidence[row.evidence]?.quoteText}}</blockquote>
          <span v-if="duplicate(row)">稿件已有该药材，请在下方组成中核对。</span>
          <label v-else><input type="checkbox" v-model="row.confirmed" :disabled="!available(row)"> 已核对第 {{index+1}} 项的药材、用量及依据</label>
        </article>
        <button type="button" class="append" :disabled="!selected.length" @click="append">追加已确认的 {{selected.length}} 味</button>
      </template>
      <p v-if="error" role="alert">{{error}}</p>
      <p v-if="notice" role="status">{{notice}}</p>
    </fieldset>
  </section>
</template>

<style scoped>
.composition{overflow-wrap:anywhere}
fieldset{min-width:0;border:0;padding:0;margin:0}
.origin,article{padding:16px;margin:14px 0;border:1px solid var(--line);border-radius:var(--radius)}
.origin,blockquote{background:var(--primary-soft)}
blockquote{margin:10px 0;padding:12px;white-space:pre-wrap;max-height:12rem;overflow:auto}
.pair{display:flex;flex-wrap:wrap;align-items:end;gap:10px;margin-bottom:14px}
.pair label{flex:1 1 250px;margin:0}
.stage-field{margin-bottom:12px}
button{min-height:42px;padding:8px 14px;border-radius:var(--radius);border:1px solid var(--primary);background:var(--paper);color:var(--primary);cursor:pointer;font:inherit}
button+button{margin:6px}
button.append{background:var(--primary);color:var(--paper)}
button:disabled{opacity:.55;cursor:not-allowed}
input[type=checkbox]{width:18px;height:18px;vertical-align:middle;accent-color:var(--primary)}
[role=alert]{color:#a23721}
</style>
