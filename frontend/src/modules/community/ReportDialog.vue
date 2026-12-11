<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue';
import { useSessionStore } from '../../shared/stores/session';
import { communityError, idempotencyKeys } from './editor';
import { governanceApi, reportReasons, type CommunityReport, type ReportTarget } from './governanceApi';
import './governance.css';
const props = defineProps<{ target: ReportTarget }>();
const emit = defineEmits<{ close: []; submitted: [report: CommunityReport] }>();
const session = useSessionStore(), dialog = ref<HTMLDialogElement>(), reasonInput = ref<HTMLSelectElement>();
const uid = useId(), reason = ref('OTHER'), description = ref(''), busy = ref(false), error = ref('');
const keys = idempotencyKeys(); let epoch = 0; let previous: HTMLElement | null = null;
async function submit() {
 if (busy.value) return;
 const ticket = ++epoch; const input = { ...props.target, reasonCode: reason.value, description: description.value };
 busy.value = true; error.value = '';
 try { const result = await governanceApi.report(input, keys.for('report', input)); if (ticket === epoch) emit('submitted', result); }
 catch (cause) { if (ticket === epoch) { error.value = communityError(cause); busy.value = false; await nextTick(); if (ticket === epoch) reasonInput.value?.focus(); } }
 finally { if (ticket === epoch) busy.value = false; }
}
watch(() => [session.user?.id, props.target.targetKind, props.target.targetId, props.target.observedRevisionId], () => { epoch++; emit('close'); });
onMounted(() => { previous = document.activeElement instanceof HTMLElement ? document.activeElement : null; if (dialog.value?.showModal) dialog.value.showModal(); else dialog.value?.setAttribute('open', ''); reasonInput.value?.focus(); });
onBeforeUnmount(() => { epoch++; dialog.value?.close?.(); previous?.focus(); });
</script>
<template>
 <dialog ref="dialog" class="governance-dialog" :aria-labelledby="uid + '-title'" :aria-describedby="uid + '-help'" @cancel.prevent="!busy && emit('close')">
  <h2 :id="uid + '-title'">举报{{ target.targetKind === 'COMMENT' ? '评论' : '内容' }}</h2>
  <p :id="uid + '-help'">举报将绑定当前看到的版本，由治理人员核查。提交举报不等于认定违规；已有决定的同版本举报作为补证纠错，须提供新的补充依据。</p>
  <form @submit.prevent="submit" :aria-busy="busy">
   <label :for="uid + '-reason'">举报原因</label>
   <select ref="reasonInput" :id="uid + '-reason'" v-model="reason" required :disabled="busy" :aria-describedby="error ? uid + '-error' : undefined">
    <option v-for="(label, value) in reportReasons" :key="value" :value="value">{{ label }}</option>
   </select>
   <label :for="uid + '-description'">补充说明（选填，最多2000字）</label>
   <textarea :id="uid + '-description'" v-model="description" maxlength="2000" rows="5" :readonly="busy" />
   <p v-if="error" :id="uid + '-error'" role="alert" class="error-message">{{ error }}</p>
   <div class="community-actions"><button type="button" :disabled="busy" @click="emit('close')">取消</button><button type="submit" :disabled="busy">{{ busy ? '正在提交…' : '提交举报' }}</button></div>
  </form>
 </dialog>
</template>
