<script setup lang="ts">
import {ref,watch} from "vue";
import {formulaApi,type ParsedHerbs,type FormulaResult} from "./formulas";
import {original} from "./sessions";
import {errorMessage} from "../../shared/api/client";
const input=ref(""), parsed=ref<ParsedHerbs>(), choices=ref<string[]>([]), result=ref<FormulaResult>();
const busy=ref(false), error=ref("");
watch(input,()=>{parsed.value=undefined;result.value=undefined;error.value=""});
async function analyze(match:boolean){
  busy.value=true;error.value="";result.value=undefined;
  try{
    if(match&&parsed.value)result.value=await formulaApi.match(input.value,parsed.value,choices.value);
    else{
      parsed.value=await formulaApi.parse(input.value);
      choices.value=parsed.value.items.map(item=>item.options.length===1?item.options[0].revisionId:"");
    }
  }catch(e){error.value=errorMessage(e)}
  finally{busy.value=false}
}
</script>
<template>
  <section class="qa-formula">
    <h2>从药材组成认识方剂</h2>
    <p>用逗号或换行分隔药材。核对名称后，按组成重合度查找方剂。</p>
    <textarea v-model="input" :disabled="busy" aria-label="药材组成" rows="3" placeholder="例如：人参、白术、茯苓、甘草"/>
    <button class="qa-primary" :disabled="busy||!input.trim()" @click="analyze(false)">解析药材</button>
    <form v-if="parsed" @submit.prevent="analyze(true)">
      <label v-for="(item,i) in parsed.items" :key="i">{{item.name}} {{item.dose}}
        <select v-if="item.options.length" v-model="choices[i]" required :disabled="busy" @change="result=undefined">
          <option value="" disabled>请选择对应药材</option>
          <option v-for="h in item.options" :key="h.revisionId" :value="h.revisionId">{{h.name}} · 版本 {{h.revisionId}}</option>
        </select>
        <span v-else class="qa-warning">未识别，请修改后重新解析</span>
      </label>
      <button class="qa-primary" :disabled="busy||choices.includes('')">确认组成并匹配</button>
    </form>
    <p v-if="busy" role="status">正在核对药材…</p>
    <p v-if="error" role="alert">{{error}}</p>
    <template v-if="result">
      <p>{{result.notice}}</p>
      <p v-if="!result.candidates.length">没有找到组成相近且有可靠依据的方剂。</p>
      <article v-for="c in result.candidates" :key="c.revisionId">
        <h3><RouterLink :to="'/knowledge/'+c.resourceId">{{c.name}}</RouterLink> · 组成重合度 {{Math.round(c.score*100)}}%</h3>
        <p>{{c.explanation}}</p>
        <p>相同：{{c.matched.map(i=>i.herb.name).join('、')||'无'}}　缺少：{{c.missing.map(i=>i.herb.name).join('、')||'无'}}　多出：{{c.extra.map(i=>i.name).join('、')||'无'}}</p>
        <details><summary>组成与出处</summary>
          <p v-for="i in [...c.matched,...c.missing]" :key="i.herb.revisionId">{{i.herb.name}} {{i.role}} {{i.doseText}}
            <span v-if="!i.canRead">{{i.evidence.quoteText}} · 仅开放引用片段</span>
            <RouterLink v-else :to="original(i.evidence.documentId,i.evidence.readingEditionId,i.evidence.locator)" target="_blank">{{i.evidence.quoteText}} ↗</RouterLink>
          </p>
        </details>
        <RouterLink :to="{path:'/qa',query:{resourceId:c.resourceId,revisionId:c.revisionId}}">围绕此方提问 →</RouterLink>
      </article>
    </template>
  </section>
</template>
