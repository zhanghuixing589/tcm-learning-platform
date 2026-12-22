<script setup lang="ts">
import SharePicker from '../messaging/SharePicker.vue';
import { computed, onBeforeUnmount, ref, watch } from 'vue';import { useRoute } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';import { errorMessage } from '../../shared/api/client';
import { scienceApi, scienceLabels as labels, type ScienceResource, type ScienceReading, type ScienceCase } from './scienceApi';
import type { ReadingUnit, ReadingMode } from './readerApi';import ReaderAst from './ReaderAst.vue';import ReaderPdf from './ReaderPdf.vue';import ReaderOutline from './ReaderOutline.vue';
import AccountIcon from '../account/AccountIcon.vue';
import { useScienceProgress } from './useScienceProgress';
import './stage.css';import './science-workflow.css';
import './science-reading.css';
const route=useRoute(),session=useSessionStore(),item=ref<ScienceResource|null>(null),reading=ref<ScienceReading|null>(null),unit=ref<ReadingUnit|null>(null),cases=ref<ScienceCase[]>([]),assets=ref<Record<string,string>>({}),mode=ref<ReadingMode>('STRUCTURED'),font=ref(18),loading=ref(false),busy=ref(false),error=ref(''),message=ref(''),reason=ref(''),evidence=ref('');let epoch=0,unitEpoch=0;
const owner=computed(()=>item.value?.submittedBy===session.user?.id);const canRead=computed(()=>item.value?.access.read&&item.value.processingState==='SUCCEEDED');
const { article, feedback, failure, conflict, save, reset, display } =
  useScienceProgress(reading,unit,mode,font,()=>session.user?.id);
const modeLabels: Record<ReadingMode, string> = {
  STRUCTURED: '图文', PLAIN_TEXT: '纯文本', FIXED_LAYOUT: '固定版式', ORIGINAL_PREVIEW: '原版预览',
};
const infoPanel = ref<HTMLDialogElement>();
const showOutline = ref(false);
const fitPreview = ref(true);
const currentIndex = computed(() => reading.value?.units.findIndex(u => u.id === unit.value?.id) ?? -1);
const multiple = computed(() => (reading.value?.units.length ?? 0) > 1);
const hasContents = computed(() => multiple.value || !!reading.value?.outline.length);
const pageLabel = computed(() => unit.value?.unitType === 'PAGE' ? '页' : '节');
const heading = computed(() => {
  const title = unit.value?.title?.trim();
  if (multiple.value) return title || `第 ${currentIndex.value+1} ${pageLabel.value}`;
  return item.value?.title;
});
function step(by: number) {
  const next = reading.value?.units[currentIndex.value + by];
  if (next) void choose(next.id);
}
function resize(value: number) {
  font.value = Math.max(14,Math.min(32,Math.round(value || 18)));
}
function toggleInfo() {
  const el = infoPanel.value;
  if (el?.open) el.close();
  else el?.showModal();
}
function clear(){fitPreview.value=true;showOutline.value=false;reset();unitEpoch++;Object.values(assets.value).forEach(url=>URL.revokeObjectURL(url));assets.value={};item.value=null;reading.value=null;unit.value=null;cases.value=[];}
onBeforeUnmount(()=>{epoch++;clear();});
async function choose(id:string,wanted?:ReadingMode,resume=false){if(!item.value||!reading.value)return;const ticket=++unitEpoch,parent=epoch;error.value='';
  if (!resume) await save();
  if(ticket!==unitEpoch||parent!==epoch)return;
  try{const u=await scienceApi.unit(item.value.id,id,reading.value.revisionId,wanted);if(ticket!==unitEpoch||parent!==epoch)return;showOutline.value=false;unit.value=u;mode.value=wanted&&u.availableReadingModes.includes(wanted)?wanted:u.availableReadingModes[0];await display(resume);}catch(e){if(ticket===unitEpoch&&parent===epoch)error.value=errorMessage(e);}}
async function openReader(){if(!item.value)return;const ticket=epoch;try{const r=await scienceApi.reader(item.value.id,item.value.revisionId);if(ticket!==epoch)return;reading.value={...r,resourceId:item.value!.id};font.value=r.progress?.fontSize||18;for(const a of r.assets){const blob=await scienceApi.asset(item.value!.id,a.id,r.revisionId);if(ticket!==epoch)return;assets.value[a.ref]=URL.createObjectURL(blob);}const first=r.units.find(u=>u.id===r.progress?.unitId)||r.units[0];if(first)await choose(first.id,r.progress?.readingMode,true);}catch(e){if(ticket===epoch)error.value=errorMessage(e);}}
async function load(){const ticket=++epoch;clear();reason.value='';evidence.value='';message.value='';error.value='';loading.value=true;busy.value=false;try{const r=await scienceApi.detail(String(route.params.id),typeof route.query.revisionId==='string'?route.query.revisionId:undefined);if(ticket!==epoch)return;item.value=r;if(r.submittedBy===session.user?.id){const all=await scienceApi.cases();if(ticket!==epoch)return;cases.value=all.filter(c=>c.resourceId===r.id);}if(route.query.read==='1'&&canRead.value)await openReader();}catch(e){if(ticket===epoch)error.value=errorMessage(e);}finally{if(ticket===epoch)loading.value=false;}}
async function act(fn:()=>Promise<unknown>,success:string){if(busy.value)return;const ticket=epoch;busy.value=true;error.value='';try{await fn();if(ticket!==epoch)return;await load();message.value=success;}catch(e){if(ticket===epoch){error.value=errorMessage(e);if((e as {response?:{status?:number}}).response?.status===403){clear();void session.reload().catch(()=>{});}}}finally{if(ticket===epoch)busy.value=false;}}
async function download(){if(!item.value)return;const r=item.value,ticket=epoch;try{const blob=await scienceApi.file(r.id,r.revisionId);if(ticket!==epoch)return;const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=r.title;a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}catch(e){if(ticket===epoch)error.value=errorMessage(e);}}
function outline(n:number){const u=reading.value?.units.find(x=>x.unitNo===n);if(u)void choose(u.id);}
const preview=()=>scienceApi.preview(item.value!.id,reading.value!.revisionId);
watch([()=>route.params.id,()=>route.query.revisionId,()=>route.query.read,()=>session.user?.id,()=>session.user?.permissions.join(',')],load,{immediate:true});
</script>
<template><section :class="reading ? 'folio-view' : 'stage-page science-workflow'"><RouterLink v-if="!reading" to="/science">返回科普中心</RouterLink><p v-if="loading && !reading" role="status">正在读取科普资料…</p><p v-if="error" role="alert" class="science-error">{{ error }} <button @click="load">重新加载</button></p><p v-if="message" role="status">{{ message }}</p><template v-if="item">
<component :is="reading ? 'dialog' : 'div'" ref="infoPanel" class="stage-page science-workflow folio-info" aria-label="资料信息">
<p v-if="reading && error" role="alert" class="science-error">{{ error }}</p>
<button v-if="reading" @click="toggleInfo">收起资料信息</button>
<header class="stage-heading"><div><h1>{{ item.title }}</h1><SharePicker v-if="canRead && item.rights.publicReadingAllowed && item.publishedRevisionId===item.revisionId && item.publicationState==='PUBLISHED'" :target="{targetType:'SCIENCE',targetId:item.id,targetVersionId:item.revisionId}" /><p>修订 {{ item.versionNo }} · {{ labels[item.publicationState]||item.publicationState }} · {{ labels[item.riskLevel]||item.riskLevel }}</p></div><RouterLink v-if="owner" to="/science/contributions">我的投稿</RouterLink></header><p>{{ item.metadata.summary }}</p><dl><dt>作者 / 出版社</dt><dd>{{ item.metadata.author||'未提供' }} / {{ item.metadata.publisher||'未提供' }}</dd><dt>版权与用途</dt><dd>{{ item.rights.copyrightSource }} · {{ item.rights.authorizationScope }}</dd></dl><p v-if="owner">运营审核：{{ labels[item.reviewState]||item.reviewState }}；专业复核：{{ labels[item.professionalState]||item.professionalState }}；文件处理：{{ item.processingState }}</p><div class="science-actions"><button v-if="canRead&&!reading" @click="openReader">开始阅读</button><button v-if="item.access.download" @click="download">下载授权原件</button><RouterLink v-if="owner&&item.reviewState!=='IN_REVIEW'&&session.user?.permissions.includes('science:submit')" :to="`/science/contributions/${item.id}/edit`">创建新修订</RouterLink><RouterLink v-for="t in item.reviews" v-show="!owner" :key="t.id" :to="`/reviews/${t.id}`">{{ labels[t.purpose]||t.purpose }}</RouterLink></div><p v-if="!item.access.read">本版本仅展示书目信息，未授权公开阅读。</p><section v-if="owner" class="stage-panel"><h2>审核及发布记录</h2><p v-for="t in item.reviews" :key="t.id">{{ labels[t.purpose]||t.purpose }}：{{ labels[t.status]||t.status }} {{ t.reviewNote }}</p><article v-for="event in item.publicationEvents" :key="event.id"><h3>{{ event.action==='TAKEDOWN'?'下架事件':event.action==='RESTORE'?'恢复发布':'正式发布' }} · {{ event.createdAt }}</h3><p>修订 {{ event.revisionId }}；原因：{{ event.reason }}</p><p>依据：{{ event.basis }}；影响：{{ event.impactScope.join('、') }}</p></article><form v-if="item.currentTakedownEventId" @submit.prevent="act(()=>scienceApi.requestReview(item!.currentTakedownEventId!,reason,evidence.split('\n').map(s=>s.trim()).filter(Boolean)),'下架复核申请已提交，复核期间保持下架。')"><h3>申请下架复核</h3><label class="stage-field">申请理由<textarea v-model="reason" required maxlength="4000"/></label><label class="stage-field">补充证据（每行一项；再次申请须有新证据）<textarea v-model="evidence" required maxlength="12000"/></label><button :disabled="busy||cases.some(c=>c.takedownEventId===item!.currentTakedownEventId&&['OPEN','IN_REVIEW'].includes(c.status))">提交复核申请</button></form><article v-for="c in cases" :key="c.id"><h3>复核申请 {{ c.id }} · {{ labels[c.status]||c.status }}</h3><p>{{ c.reason }}</p><p>{{ labels[c.outcome||'']||c.outcome }} {{ c.resolution }}</p></article><form v-if="item.publishedRevisionId" @submit.prevent="act(()=>scienceApi.revoke(item!,reason,evidence),'已撤销本版本公开用途授权，资源已下架。')"><h3>撤销已发布版本的用途授权</h3><label class="stage-field">撤销原因<textarea v-model="reason" required maxlength="1000"/></label><label class="stage-field">处理依据<textarea v-model="evidence" required maxlength="10000"/></label><button :disabled="busy">撤销授权并立即下架</button></form></section>
</component>
<section v-if="reading" class="science-reader" :class="{ 'with-contents': hasContents }" aria-label="科普阅读">
  <header class="folio-tools">
    <RouterLink to="/science" aria-label="返回科普中心" class="folio-back"><AccountIcon name="back" /><span>科普中心</span></RouterLink>
    <button class="folio-info-toggle" aria-label="资料信息" @click="toggleInfo" aria-haspopup="dialog" title="查看资料信息与授权">
      <AccountIcon :name="item.catalogKind === 'BOOK' ? 'book' : 'file'" :size="17" />
      <span>{{ item.title }}</span><span class="folio-info-label">资料信息</span>
    </button>
    <template v-if="unit">
      <select v-if="unit.availableReadingModes.length > 1" aria-label="阅读模式" :value="mode"
        @change="choose(unit!.id,($event.target as HTMLSelectElement).value as ReadingMode)">
        <option v-for="m in unit.availableReadingModes" :key="m" :value="m">{{ modeLabels[m] }}</option>
      </select>
      <button v-if="mode === 'ORIGINAL_PREVIEW'" class="folio-zoom" @click="fitPreview = !fitPreview">{{ fitPreview ? '原始大小' : '适应宽度' }}</button>
      <div v-else-if="unit.capabilities.fontSizeAdjustable" class="folio-font">
        <button aria-label="缩小文字" :disabled="font <= 14" @click="resize(font-1)">−</button>
        <input aria-label="字号" type="number" v-model.number="font" min="14" max="32" @change="resize(font)" />
        <button aria-label="放大文字" :disabled="font >= 32" @click="resize(font+1)">+</button>
      </div>
      <button class="folio-save" aria-label="保存阅读位置" :disabled="busy || conflict" @click="save(true)" :title="feedback || '保存阅读位置'">
        <AccountIcon :name="feedback ? 'check' : 'bookmark'" :size="17" /><span>保存阅读位置</span>
      </button>
    </template>
  </header>
  <div v-if="failure" class="progress-warning" role="alert">{{failure}}
    <button v-if="conflict" @click="load">重新载入</button><button v-else @click="save(true)">重试保存</button>
  </div>
  <div class="folio-layout">
    <aside v-if="hasContents" aria-label="科普目录" class="folio-directory" :class="{ expanded: showOutline }">
      <div class="folio-contents-heading">
        <button v-if="multiple" class="folio-outline-toggle" :aria-expanded="showOutline" @click="showOutline=!showOutline">
          <AccountIcon name="menu" :size="18" />目录
        </button>
        <span class="folio-contents-title"><AccountIcon name="menu" :size="18" />目录</span>
        <small v-if="multiple">{{ currentIndex+1 }} / {{ reading.units.length }}</small>
      </div>
      <select v-if="multiple" aria-label="阅读单元" :value="unit?.id" @change="choose(($event.target as HTMLSelectElement).value)">
        <option v-for="u in reading.units" :key="u.id" :value="u.id">{{ u.title || ('第 '+u.unitNo+' '+pageLabel) }}</option>
      </select>
      <ReaderOutline v-if="reading.outline.length" :items="reading.outline" :active-unit="unit?.unitNo" @choose="outline" />
      <ol v-else class="folio-units">
        <li v-for="(u,index) in reading.units" :key="u.id">
          <button @click="choose(u.id)" :aria-current="unit?.id === u.id ? 'location' : undefined">
            <small>{{ String(index+1).padStart(2,'0') }}</small>{{ u.title || ('第 '+u.unitNo+' '+pageLabel) }}
          </button>
        </li>
      </ol>
    </aside>
    <article v-if="unit" ref="article" class="folio-sheet" :class="{ 'folio-preview':mode==='ORIGINAL_PREVIEW' }">
      <header class="folio-heading">
        <div class="folio-byline">
          <span v-if="multiple && heading !== item.title">{{ item.title }}</span>
          <span v-else>{{ item.catalogKind === 'BOOK' ? '经典书籍' : '科普文档' }}</span>
          <span v-if="item.metadata.author">{{ item.metadata.author }}</span>
        </div>
        <h1>{{ heading }}</h1>
        <div class="folio-ornament" aria-hidden="true">
          <svg viewBox="0 0 54 26" width="54" height="26" fill="none" stroke="currentColor" stroke-width="1.2" stroke-linecap="round">
            <path d="M6 22Q26 19 41 5M23 17Q13 18 10 7Q20 7 23 17ZM29 14Q26 5 34 2Q35 8 29 14ZM24 17Q35 13 43 18Q33 24 24 17ZM36 10Q40 2 51 3Q45 11 36 10Z"/>
          </svg>
        </div>
      </header>
      <ReaderPdf v-if="mode==='ORIGINAL_PREVIEW'" :key="item.id+'-'+reading.revisionId" :document-id="item.id+':'+reading.revisionId" :fit-width="fitPreview" :blob-loader="preview" :page-number="unit.pageNumber||1" :scale="1" />
      <div v-else class="folio-prose" :style="{fontSize:font+'px'}">
        <ReaderAst :nodes="unit.nodes" :blocks="unit.blocks" :assets="assets"/>
      </div>
      <footer class="folio-footer">
        <button v-if="multiple" :disabled="currentIndex<=0" @click="step(-1)"><AccountIcon name="back" :size="16" />上一{{ pageLabel }}</button>
        <span role="status">{{ feedback }}</span>
        <button v-if="multiple" :disabled="currentIndex>=reading.units.length-1" @click="step(1)">下一{{ pageLabel }}<AccountIcon name="arrow" :size="16" /></button>
      </footer>
    </article>
    <p v-else-if="!error" role="status">{{ reading.units.length ? '正在打开正文…' : '当前版本暂无可阅读的正文。' }}</p>
  </div>
</section>

</template></section></template>
