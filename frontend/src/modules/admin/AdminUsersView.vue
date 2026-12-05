<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { api, errorMessage } from "../../shared/api/client";
import type { Envelope, Page, User } from "../../shared/api/types";
import { useSessionStore } from "../../shared/stores/session";
import { latestRequest } from "../account/personalCenter";
import { roleLabels } from "../../shared/roles";
const session = useSessionStore();
type RoleFilter = "ALL" | "LEARNER" | "CONTRIBUTOR" | "REVIEWER" | "ADMIN" | "CONTENT_OPERATOR" | "PROFESSIONAL_REVIEWER" | "COMMUNITY_MODERATOR";
type StatusFilter = "ALL" | "ACTIVE" | "DISABLED";
const items = ref<User[]>([]), loading = ref(true), busy = ref(false), error = ref(""), success = ref(""), page = ref(1), total = ref(0);
const search = ref(""), query = ref(""), role = ref<RoleFilter>("ALL"), status = ref<StatusFilter>("ALL");
const selected = ref<User | null>(null), selectedRoles = ref<string[]>([]), dialog = ref(false);
const selectedUsername = computed(() => selected.value?.username ?? "");
const roleError = ref(""), roleErrorElement = ref<HTMLElement | null>(null);
const requests = latestRequest();
let contextVersion = 0;
function isActive(user: User) { return user.status === "ACTIVE"; }
function userStatus(user: User) { return isActive(user) ? "正常" : "已禁用"; }
const labels = roleLabels;
const canManageUsers = computed(() => !!session.user?.permissions.includes("system:user:manage"));
const canManageRoles = computed(() => !!session.user?.permissions.includes("system:role:manage"));
function displayRoles(user: User) { const specialized = user.roles.filter(code => code !== "LEARNER"); return specialized.length ? specialized : user.roles; }
const filtered = computed(() => !!query.value || role.value !== "ALL" || status.value !== "ALL");
async function load() {
  const ticket = requests.begin();
  loading.value = true;
  error.value = "";
  if (!session.user || !canManageUsers.value) {
    items.value = []; total.value = 0; loading.value = false;
    if (session.user) error.value = "用户管理权限已变化，请返回个人中心查看当前权限。";
    return;
  }
  try {
    const { data } = await api.http.get<Envelope<Page<User>>>("/admin/users", {
      params: { page: page.value, pageSize: 20, q: query.value || undefined, role: role.value, status: status.value },
    });
    if (!requests.isCurrent(ticket)) return;
    items.value = data.data.items;
    total.value = data.data.total;
    if (page.value > 1 && !items.value.length) {
      page.value = Math.max(1, Math.ceil(total.value / 20));
      await load();
    }
  } catch (e) {
    if (requests.isCurrent(ticket)) { error.value = errorMessage(e); items.value = []; total.value = 0; }
  } finally {
    if (requests.isCurrent(ticket)) loading.value = false;
  }
}
function applyFilters() { query.value = search.value.trim(); page.value = 1; success.value = ""; void load(); }
function resetFilters() { search.value = ""; role.value = "ALL"; status.value = "ALL"; applyFilters(); }
watch([() => session.user?.id, () => canManageUsers.value, () => canManageRoles.value], () => {
  contextVersion++; requests.invalidate(); items.value = []; total.value = 0;
  selected.value = null; selectedRoles.value = []; dialog.value = false; busy.value = false;
  search.value = ""; query.value = ""; role.value = "ALL"; status.value = "ALL"; page.value = 1;
  error.value = ""; roleError.value = ""; success.value = ""; void load();
}, { immediate: true });
onBeforeUnmount(() => { contextVersion++; requests.invalidate(); });
async function changeStatus(user: User) {
  if (busy.value || user.id === session.user?.id) return;
  const context = contextVersion;
  busy.value = true; error.value = ""; success.value = "";
  try {
    await api.http.patch(`/admin/users/${user.id}/status`, { status: user.status === "ACTIVE" ? "DISABLED" : "ACTIVE" });
    if (context !== contextVersion) return;
    await load();
    if (context === contextVersion) success.value = "账号状态已更新";
  } catch (e) { if (context === contextVersion) error.value = errorMessage(e); }
  finally { if (context === contextVersion) busy.value = false; }
}
function select(user: User) {
  if (!canManageRoles.value || busy.value || user.id === session.user?.id) return;
  roleError.value = ""; selected.value = user; selectedRoles.value = [...user.roles]; dialog.value = true;
}
async function saveRoles() {
  if (!canManageRoles.value || !selected.value || busy.value || selected.value.id === session.user?.id) return;
  const context = contextVersion, target = selected.value.id;
  busy.value = true; error.value = ""; roleError.value = ""; success.value = "";
  try {
    await api.http.put(`/admin/users/${target}/roles`, { roles: [...selectedRoles.value] });
    if (context !== contextVersion || selected.value?.id !== target) return;
    dialog.value = false;
    await load();
    if (context === contextVersion) success.value = "角色权限已更新";
  } catch (e) {
    if (context !== contextVersion || selected.value?.id !== target) return;
    if ((e as { response?: { status?: number } }).response?.status === 403) {
      selected.value = null; selectedRoles.value = []; dialog.value = false;
      error.value = "角色管理权限已变化，请刷新权限后重试。";
      void session.reload().catch(() => {});
      return;
    }
    roleError.value = errorMessage(e); await nextTick();
    if (context !== contextVersion) return;
    roleErrorElement.value?.scrollIntoView?.({ block: "nearest" });
    roleErrorElement.value?.focus({ preventScroll: true });
  } finally { if (context === contextVersion) busy.value = false; }
}
</script>
<template>
  <div class="page-heading">
    <div>
      <h1>用户管理</h1><RouterLink v-if="session.user?.roles.includes('ADMIN') && canManageRoles" to="/admin/professional">专业资格与领域</RouterLink>
      <p class="muted">管理账号状态，按职责授予角色。</p>
    </div>
    <el-button :loading="loading" @click="load">刷新列表</el-button>
  </div>
  <form id="user-filters" class="user-filters" role="search" @submit.prevent="applyFilters">
    <label class="user-filter-field user-search"><span>用户名或昵称</span><input id="user-query" v-model="search" type="search" maxlength="100" placeholder="搜索用户名或昵称" /></label>
    <label class="user-filter-field"><span>角色筛选</span><select id="user-role" v-model="role" @change="applyFilters"><option value="ALL">全部角色</option><option v-for="(label, code) in labels" :key="code" :value="code">{{ code === 'LEARNER' ? '学习者（基础角色）' : label }}</option></select></label>
    <label class="user-filter-field"><span>账号状态</span><select id="user-status" v-model="status" @change="applyFilters"><option value="ALL">全部状态</option><option value="ACTIVE">正常</option><option value="DISABLED">已禁用</option></select></label>
    <div class="user-filter-actions"><el-button type="primary" native-type="submit">搜索</el-button><el-button data-reset-users @click="resetFilters">重置</el-button></div>
  </form>
  <p v-if="role === 'LEARNER'" class="muted">学习者为基础角色，此筛选也包含兼任其他角色的账号。</p>
  <p class="user-result-count" aria-live="polite">{{ loading ? '正在查询用户…' : error ? '列表暂未加载' : `共 ${total} 位用户` }}</p>
  <p v-if="error" class="error-message" role="alert">{{ error }}</p>
  <p v-if="success" class="success-message" role="status">{{ success }}</p>
  <el-skeleton v-if="loading" :rows="5" animated /><el-table
    v-else
    :data="items"
    :empty-text="filtered ? '没有匹配的用户，请调整搜索或筛选条件' : '暂无用户'"
    class="data-table"
    ><el-table-column
      prop="username"
      show-overflow-tooltip
      label="用户名"
      min-width="150"
    /><el-table-column
      prop="nickname"
      show-overflow-tooltip
      label="昵称"
      min-width="120"
    /><el-table-column label="角色" min-width="230"
      ><template #default="{ row }"
        ><div class="role-tags">
          <el-tag v-for="role in displayRoles(row as User)" :key="role" effect="plain">{{
            labels[role]
          }}</el-tag>
        </div></template
      ></el-table-column
    ><el-table-column label="状态" width="90"
      ><template #default="{ row }">{{
        userStatus(row as User)
      }}</template></el-table-column
    ><el-table-column label="操作" min-width="200"
      ><template #default="{ row }"
        ><template v-if="row.id !== session.user?.id"
          ><el-button
            v-if="session.user?.permissions.includes('system:role:manage')"
            link
            type="primary"
            :disabled="busy"
            @click="select(row as User)"
            >角色设置</el-button
          ><el-popconfirm
            :title="
              isActive(row as User)
                ? '禁用后该用户的登录会话将立即失效，确认？'
                : '确认恢复该账号？'
            "
            confirm-button-text="确认"
            cancel-button-text="取消"
            width="260"
            @confirm="changeStatus(row as User)"
            ><template #reference
              ><el-button
                link
                :type="isActive(row as User) ? 'danger' : 'primary'"
                :disabled="busy"
                >{{
                  isActive(row as User) ? "禁用账号" : "恢复账号"
                }}</el-button
              ></template
            ></el-popconfirm
          ></template
        ><span v-else class="muted">当前账号</span></template
      ></el-table-column
    ></el-table
  >
  <el-pagination
    v-if="total > 20"
    v-model:current-page="page"
    layout="prev, pager, next"
    :total="total"
    :page-size="20"
    @current-change="load"
  />
  <el-dialog
    v-if="canManageRoles"
    v-model="dialog"
    title="角色设置"
    width="min(520px, 92vw)"
    :close-on-click-modal="!busy"
    :close-on-press-escape="!busy"
    :show-close="!busy"
    ><p>{{ selectedUsername }}</p>
    <p class="muted">运营、专业审核、社区治理与系统管理分别授权。专业范围和相关业务尚未开放；旧审核者仅保留现有授权。</p>
    <p v-if="roleError" ref="roleErrorElement" class="error-message" role="alert" tabindex="-1">{{ roleError }}</p>
    <el-checkbox-group
      v-model="selectedRoles"
      :disabled="busy"
      aria-label="用户角色"
      ><el-checkbox
        v-for="(label, code) in labels"
        :key="code"
        :value="code"
        :disabled="code === 'LEARNER' || (code === 'REVIEWER' && !selected?.roles.includes('REVIEWER'))"
        >{{ label }}</el-checkbox
      ></el-checkbox-group
    ><template #footer
      ><el-button :disabled="busy" @click="dialog = false">取消</el-button
      ><el-button type="primary" :loading="busy" @click="saveRoles"
        >保存角色</el-button
      ></template
    ></el-dialog
  >
</template>
<style scoped>
.user-filters { display: grid; grid-template-columns: minmax(220px, 1fr) 190px 160px auto; gap: 16px; margin: 0 0 20px; align-items: end; }
.user-filter-field { display: flex; flex-direction: column; gap: 6px; min-width: 0; font-size: 14px; color: var(--muted); }
.user-filter-field input, .user-filter-field select { width: 100%; min-width: 0; min-height: 44px; padding: 9px 12px; border: 1px solid var(--line); border-radius: var(--radius); background: white; color: var(--ink); font: inherit; }
.user-filter-field input:focus-visible, .user-filter-field select:focus-visible { outline: 2px solid var(--primary); outline-offset: 2px; }
.user-filter-actions { display: flex; gap: 8px; }
.user-filter-actions :deep(.el-button + .el-button) { margin-left: 0; }
.user-result-count { margin: 0 0 16px; color: var(--muted); font-size: 14px; }
@media (max-width: 1100px) { .user-filters { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); } .user-search, .user-filter-actions { grid-column: 1 / -1; } }
@media (max-width: 767px) { .user-filters { gap: 12px; } .user-filter-actions :deep(.el-button) { flex: 1; min-height: 44px; } }
</style>
