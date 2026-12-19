<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue';
import { professionalApi, type ProfessionalClassification, type ProfessionalDomain } from './professionalApi';
import { useSessionStore } from '../../shared/stores/session';
import { errorMessage } from '../../shared/api/client';
const props = defineProps<{ kind: string; target: string; reviewer?: boolean; allowClaim?: boolean }>();
const emit = defineEmits<{ changed: []; confirmedForClaim: []; invalid: [] }>();
const session = useSessionStore();
const item = ref<ProfessionalClassification | null>(null), domains = ref<ProfessionalDomain[]>([]), selected = ref<string[]>([]), note = ref(''), error = ref(''), busy = ref(false);
let epoch = 0;
onBeforeUnmount(() => epoch++);
async function load() {
  const ticket = ++epoch; item.value = null; error.value = ''; selected.value = []; note.value = ''; busy.value = false;
  try {
    const [value, directory] = await Promise.all([professionalApi.classification(props.kind, props.target), professionalApi.domains()]);
    if (ticket !== epoch) return;
    item.value = value; domains.value = directory;
    selected.value = props.reviewer ? [...new Set([...value.systemDomainIds, ...value.supplementDomainIds])] : [...value.supplementDomainIds];
  } catch (e) { if (ticket === epoch) error.value = errorMessage(e); }
}
async function save(claim = false) {
  if (!item.value || busy.value) return;
  if (!note.value.trim() || (props.reviewer && !selected.value.length)) { error.value = '请填写归类依据并选择涉及的专业领域'; return; }
  const ticket = epoch; busy.value = true; error.value = '';
  try {
    const fn = props.reviewer ? professionalApi.confirm : professionalApi.supplement;
    const value = await fn(item.value.taskId, { domainIds: selected.value, lockVersion: item.value.lockVersion, note: note.value.trim() });
    if (ticket === epoch) { item.value = value; note.value = ''; if (claim && props.allowClaim && value.state === 'CONFIRMED') emit('confirmedForClaim'); else emit('changed'); }
  } catch (e) { if (ticket === epoch) { error.value = errorMessage(e); if ((e as { response?: { status?: number } }).response?.status === 403) { item.value = null; emit('invalid'); } } }
  finally { if (ticket === epoch) busy.value = false; }
}
const names = (ids: string[]) => ids.map(id => domains.value.find(d => d.id === id)?.name || `领域 ${id}`).join('、') || '未判定，等待专业预审';
watch([() => props.kind, () => props.target, () => session.user?.id], load, { immediate: true });
</script>
<template>
  <section class="stage-section" aria-label="专业主题归类">
    <h2>专业主题归类</h2>
    <p v-if="error" role="alert" class="error-message">{{ error }}</p>
    <template v-if="item">
      <p>系统初判：{{ names(item.systemDomainIds) }}</p>
      <p>贡献者补充：{{ names(item.supplementDomainIds) }}</p>
      <p v-if="item.state === 'CONFIRMED'">专业预审已确认：{{ names(item.requiredDomainIds) }}</p>
      <form v-else-if="item.state === 'PENDING'" @submit.prevent="save()">
        <p class="stage-hint">{{ reviewer ? '核对全部涉及领域。调整系统初判或补充结果时，请在依据中说明。确认后才可领取正式审核任务。' : '可补充系统未识别的领域；必审范围最终由专业预审确认。' }}</p>
        <fieldset :disabled="busy"><legend>{{ reviewer ? '确认涉及领域' : '补充涉及领域' }}</legend>
          <label v-for="domain in domains" :key="domain.id" class="stage-check"><input v-model="selected" type="checkbox" :value="domain.id">{{ domain.name }}</label>
          <p v-if="!domains.length">专业目录尚未配置，请联系管理员。</p>
          <label class="stage-field">归类依据<textarea v-model="note" required maxlength="1000" /></label>
          <el-button v-if="reviewer && allowClaim" type="primary" native-type="button" :disabled="!domains.length" :loading="busy" @click="save(true)">确认并领取</el-button>
          <el-button native-type="submit" :disabled="!domains.length" :loading="busy">{{ reviewer ? '确认专业主题' : '保存补充领域' }}</el-button>
        </fieldset>
      </form>
    </template>
  </section>
</template>
