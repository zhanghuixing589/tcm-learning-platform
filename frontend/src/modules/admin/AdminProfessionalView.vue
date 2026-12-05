<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { professionalApi, type ProfessionalDomain, type ProfessionalGrant } from '../knowledge/professionalApi';
import { errorMessage } from '../../shared/api/client';
import '../knowledge/stage.css';
const route = useRoute(), session = useSessionStore();
const domains = ref<ProfessionalDomain[]>([]), grants = ref<ProfessionalGrant[]>([]), userId = ref(String(route.query.userId || ''));
const error = ref(''), message = ref(''), busy = ref(false), domainId = ref(''), grantId = ref('');
const domain = ref({ code: '', name: '', keywords: '', active: true, expectedVersion: 0 });
const emptyGrant = () => ({ domainId: '', operation: 'SOURCE_ADMISSION', startsAt: '', expiresAt: '', status: 'ACTIVE', evidence: '', reason: '', expectedVersion: 0 });
const grant = ref(emptyGrant());
const permissionDenied = ref(false);
let epoch = 0;
onBeforeUnmount(() => epoch++);
function permitted() { return !permissionDenied.value && !!session.user?.roles.includes('ADMIN') && !!session.user.permissions.includes('system:role:manage'); }
function failed(e: unknown) {
  error.value = errorMessage(e);
  const response = (e as { response?: { status?: number; data?: { code?: string } } }).response;
  if (response?.status === 403 && response.data?.code !== 'SELF_AUTHORIZATION_FORBIDDEN') {
    permissionDenied.value = true; domains.value = []; grants.value = []; editDomain(); editGrant();
    void session.reload().catch(() => {});
  }
}
function editDomain(d?: ProfessionalDomain) { domainId.value = d?.id || ''; domain.value = { code: d?.code || '', name: d?.name || '', keywords: d?.keywords.join('、') || '', active: d?.active ?? true, expectedVersion: d?.lockVersion || 0 }; }
function editGrant(g?: ProfessionalGrant) {
  grantId.value = g?.id || ''; grant.value = g ? { domainId: g.domainId, operation: g.operation, startsAt: g.startsAt, expiresAt: g.expiresAt, status: g.status, evidence: g.evidence, reason: g.reason, expectedVersion: g.lockVersion } : emptyGrant();
}
async function load() {
  const ticket = ++epoch; domains.value = []; grants.value = []; error.value = ''; message.value = ''; editDomain(); editGrant();
  if (!permitted()) { error.value = '专业资格管理需要管理员身份与角色管理权限'; return; }
  try {
    const directory = await professionalApi.domains(true);
    const values = userId.value ? await professionalApi.grants(userId.value) : [];
    if (ticket === epoch) { domains.value = directory; grants.value = values; }
  } catch (e) { if (ticket === epoch) failed(e); }
}
async function save(type: 'domain' | 'grant') {
  if (busy.value || !permitted()) return;
  const ticket = epoch; busy.value = true; error.value = ''; message.value = '';
  try {
    if (type === 'domain') await professionalApi.saveDomain({ ...domain.value, keywords: domain.value.keywords.split(/[、,，\n]/).map(x => x.trim()).filter(Boolean) }, domainId.value || undefined);
    else await professionalApi.saveGrant({ ...grant.value, userId: userId.value, startsAt: new Date(grant.value.startsAt).toISOString(), expiresAt: new Date(grant.value.expiresAt).toISOString() }, grantId.value || undefined);
    if (ticket === epoch) { await load(); message.value = '已保存，新的权限校验立即生效'; }
  } catch (e) { if (ticket === epoch) failed(e); }
  finally { busy.value = false; }
}
watch([() => session.user?.id, () => session.user?.roles.includes('ADMIN'), () => session.user?.permissions.includes('system:role:manage')], () => { permissionDenied.value = false; void load(); }, { immediate: true });
watch(userId, () => { epoch++; grants.value = []; editGrant(); message.value = ''; });
watch(() => route.query.userId, value => { userId.value = String(value || ''); });
</script>
<template>
  <section class="stage-page">
    <header class="stage-heading"><div><h1>专业资格与领域</h1><p>独立专业目录用于知识来源和知识审核；角色任命后仍须核验具体操作、领域和有效期。禁止为本人授权。</p></div><RouterLink to="/admin/users">返回用户管理</RouterLink></header>
    <p v-if="error" role="alert" class="error-message">{{ error }}</p><p v-if="message" role="status">{{ message }}</p>
    <template v-if="permitted()">
      <section class="stage-section"><h2>中医药专业领域目录</h2>
        <ul class="stage-list"><li v-for="d in domains" :key="d.id">{{ d.name }} · {{ d.active ? '启用' : '停用' }} <el-button :disabled="busy" @click="editDomain(d)">编辑领域</el-button></li></ul>
        <form @submit.prevent="save('domain')"><fieldset :disabled="busy"><legend>{{ domainId ? '编辑领域' : '新增领域' }}</legend>
          <label class="stage-field">领域代码<input v-model="domain.code" required maxlength="64" pattern="[a-zA-Z0-9][a-zA-Z0-9_\-]{0,63}"></label>
          <label class="stage-field">领域名称<input v-model="domain.name" required maxlength="100"></label>
          <label class="stage-field">初判关键词（顿号分隔）<textarea v-model="domain.keywords" /></label>
          <label><input v-model="domain.active" type="checkbox">启用领域</label>
          <div class="stage-actions"><el-button native-type="submit" :loading="busy">保存领域</el-button><el-button @click="editDomain()">新建领域</el-button></div>
        </fieldset></form>
      </section>
      <section class="stage-section"><h2>专业授权</h2>
        <form class="stage-toolbar" @submit.prevent="load"><label class="stage-field">审核员用户 ID<input v-model="userId" required pattern="[1-9][0-9]*"></label><el-button native-type="submit" :disabled="busy">查询授权</el-button></form>
        <ul class="stage-list"><li v-for="g in grants" :key="g.id">{{ domains.find(d => d.id === g.domainId)?.name }} · {{ g.operation === 'SOURCE_ADMISSION' ? '来源准入' : g.operation === 'KNOWLEDGE_REVIEW' ? '知识审核' : '科普专业复核' }} · {{ ({ACTIVE: "有效", SUSPENDED: "暂停", REVOKED: "已撤销"} as Record<string, string>)[g.status] || "未知状态" }} · {{ g.startsAt }} — {{ g.expiresAt }} <el-button :disabled="busy" @click="editGrant(g)">更新授权</el-button></li></ul>
        <form v-if="userId" @submit.prevent="save('grant')"><fieldset :disabled="busy"><legend>{{ grantId ? '更新专业授权' : '核验并授予专业授权' }}</legend>
          <label class="stage-field">专业领域<select v-model="grant.domainId" required :disabled="!!grantId"><option value="">请选择</option><option v-for="d in domains.filter(d => d.active)" :key="d.id" :value="d.id">{{ d.name }}</option></select></label>
          <label class="stage-field">操作<select v-model="grant.operation" :disabled="!!grantId"><option value="SOURCE_ADMISSION">来源准入</option><option value="KNOWLEDGE_REVIEW">知识审核</option><option value="SCIENCE_REVIEW">科普专业复核</option></select></label>
          <label class="stage-field">生效时间（含时区，例如 2026-12-01T09:00:00+08:00）<input v-model="grant.startsAt" required></label>
          <label class="stage-field">到期时间（到期即失效）<input v-model="grant.expiresAt" required></label>
          <label class="stage-field">核验依据<textarea v-model="grant.evidence" required maxlength="4000" /></label>
          <label class="stage-field">状态<select v-model="grant.status"><option value="ACTIVE">有效</option><option value="SUSPENDED">暂停</option><option value="REVOKED">撤销</option></select></label>
          <label class="stage-field">变更原因<textarea v-model="grant.reason" maxlength="1000" :required="grant.status !== 'ACTIVE'" /></label>
          <div class="stage-actions"><el-button native-type="submit" :loading="busy">保存专业授权</el-button><el-button @click="editGrant()">新建授权</el-button></div>
        </fieldset></form>
      </section>
    </template>
  </section>
</template>
