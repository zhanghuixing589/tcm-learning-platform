<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue';
import { useRouter } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { errorMessage } from '../../shared/api/client';
import { readerApi } from './readerApi';
import type {Evidence} from './api';
import {evidenceReaderLink} from './readerSelection';
const props=defineProps<{evidence:Evidence[];versionNo?:number;anchorPrefix?:string;resourceId?:string;revisionId?:string}>();
function target(source:Evidence){return source.id&&props.resourceId&&props.revisionId?`/knowledge/${props.resourceId}/versions/${props.revisionId}/evidence/${source.id}`:evidenceReaderLink(source)}
const router = useRouter();
const session = useSessionStore();
const checking = ref('');
const notice = ref<{id:string; message:string}>();
let epoch = 0;
function reset() {
  epoch++;
  checking.value = '';
  notice.value = undefined;
}
watch(() => [props.resourceId, props.revisionId, session.user?.id], reset);
onBeforeUnmount(reset);

async function locate(source:Evidence) {
  const { resourceId, revisionId } = props;
  const id = source.id;
  if (!id || !resourceId || !revisionId || checking.value) return;
  const ticket = ++epoch;
  checking.value = id;
  notice.value = undefined;
  try {
    const preview = await readerApi.evidencePreview(resourceId, revisionId, id);
    if (ticket !== epoch) return;
    if (!preview.canOpenReader || preview.restricted || !preview.evidence.readingEditionId) {
      notice.value = { id, message: preview.reason || '此来源只允许查看引文，暂不开放全文。' };
      return;
    }
    await router.push(evidenceReaderLink(preview.evidence));
  } catch (e) {
    if (ticket === epoch) notice.value = { id, message: errorMessage(e) };
  } finally {
    if (ticket === epoch) checking.value = '';
  }
}
</script>
<template>
 <p v-if="!evidence.length" class="muted">此版本未提供可展示的来源依据。</p>
 <ol v-else class="knowledge-evidence">
  <li v-for="(source,index) in evidence" :key="source.id || index" :id="anchorPrefix && anchorPrefix+'-evidence-'+(index+1)">
   <header><span class="evidence-number">依据 {{index+1}}</span><span v-if="versionNo" class="evidence-version">知识第 {{versionNo}} 版</span></header>
   <h3><RouterLink :to="target(source)">{{source.documentTitle || '查看来源资料'}}</RouterLink></h3>
   <p v-if="source.locationLabel" class="evidence-location">原文定位：{{source.locationLabel}}</p>
   <figure v-if="source.quoteText"><figcaption>原文摘录</figcaption><blockquote>{{source.quoteText}}</blockquote></figure>
   <div class="evidence-actions">
     <button v-if="resourceId && revisionId && source.id && source.readingEditionId" type="button"
       class="library-secondary" :disabled="!!checking" @click="locate(source)">
       {{ checking === source.id ? '正在核对权限…' : '定位原文' }}
     </button>
     <RouterLink class="evidence-open" :to="target(source)">查看来源详情 ↗</RouterLink>
   </div>
   <p v-if="notice && notice.id === source.id" role="status" class="evidence-location">{{ notice.message }}</p>
  </li>
 </ol>
</template>
<style scoped>
.knowledge-evidence{list-style:none;padding:0;margin:0;display:grid;gap:22px;}
.knowledge-evidence>li{padding-bottom:22px;border-bottom:1px solid var(--line);min-width:0;scroll-margin-top:calc(var(--portal-header-height,88px) + 24px);}
.evidence-version{font-size:14px;color:var(--muted);}
.knowledge-evidence>li:last-child{border-bottom:0;padding-bottom:0;}
header{display:flex;flex-wrap:wrap;gap:10px 18px;align-items:center;}
.evidence-number{color:var(--primary);font-size:14px;}
.knowledge-evidence h3{font:600 17px/1.7 var(--font-body);margin:8px 0;overflow-wrap:anywhere;}
.evidence-location{font-size:14px;color:var(--muted);margin:6px 0;overflow-wrap:anywhere;}
figure{margin:14px 0;}
figcaption{font-size:14px;color:var(--muted);margin-bottom:8px;}
.knowledge-evidence blockquote{margin:0;padding:12px 18px;border-left:2px solid var(--primary);background:var(--surface);color:var(--ink);white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.9;}
.evidence-actions{display:flex;align-items:center;flex-wrap:wrap;gap:6px 16px;margin-top:8px;}
.evidence-open{display:inline-flex;align-items:center;min-height:44px;font-size:14px;}
</style>
