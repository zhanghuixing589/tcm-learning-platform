<script setup lang="ts">
import { ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { stageApi, post, stateLabels, type Job } from "./api";
import { useWorkspace } from "./useWorkspace";
import WorkspaceState from "./WorkspaceState.vue";
import PaginationBar from "./PaginationBar.vue";
import "./stage.css";
import StatusBadge from "../../app/ui/StatusBadge.vue";
const route = useRoute(),
  router = useRouter(),
  { loading, busy, error, actionError, message, load, act } = useWorkspace();
const items = ref<Job[]>([]),
  total = ref(0),
  status = ref(""),
  jobType = ref(""),
  page = ref(1);
const labels: Record<string, string> = {
  PARSE: "资料解析", BUILD_READER: "阅读版构建", SCIENCE_PROCESS: "科普处理",
  VECTOR_INDEX: "向量索引", GRAPH_SYNC: "图谱同步", REMOVE_INDEX: "移除索引",
};
function refresh() {
  status.value = String(route.query.status || "");
  jobType.value = String(route.query.jobType || "");
  page.value = Math.max(1, Number(route.query.page) || 1);
  load(
    () =>
      stageApi.jobs({
        status: status.value,
        jobType: jobType.value,
        page: page.value,
      }),
    (value) => {
      items.value = value.items;
      total.value = value.total;
    },
  );
}
function search(next = 1) {
  router.push({
    path: "/admin/jobs",
    query: {
      status: status.value || undefined,
      jobType: jobType.value || undefined,
      page: next > 1 ? next : undefined,
    },
  });
}
function retry(item: Job) {
  act(
    () => post<Job>(`/admin/jobs/${item.id}/retries`),
    (updated) => {
      Object.assign(item, updated);
    },
    "已重新排队",
  );
}
function expired(item: Job) {
  return (
    item.status === "RUNNING" &&
    !!item.leaseUntil &&
    Date.parse(item.leaseUntil) <= Date.now()
  );
}
watch(() => route.fullPath, refresh, { immediate: true });
</script>
<template>
  <section class="stage-page">
    <header>
      <h1>技术任务</h1>
      <p class="muted">
        查看处理进度和失败原因，重新排队失败或租约到期的任务。
      </p>
    </header>
    <p class="stage-file-note">
      向量和图谱分别构建。双路就绪后，还需通过代次检查并激活才能用于检索。
    </p>
    <form class="stage-toolbar" @submit.prevent="search()">
      <label class="stage-field"
        >任务状态<select v-model="status">
          <option value="">全部状态</option>
          <option
            v-for="key in [
              'QUEUED',
              'RUNNING',
              'RETRY_WAIT',
              'SUCCEEDED',
              'DEAD',
              'CANCELLED',
            ]"
            :key="key"
            :value="key"
          >
            {{ stateLabels[key] }}
          </option>
        </select></label
      ><label class="stage-field"
        >任务类型<select v-model="jobType">
          <option value="">全部类型</option>
          <option value="PARSE">资料解析</option>
          <option value="BUILD_READER">阅读版构建</option>
          <option value="SCIENCE_PROCESS">科普处理</option>
          <option value="VECTOR_INDEX">向量索引</option>
          <option value="GRAPH_SYNC">图谱同步</option>
          <option value="REMOVE_INDEX">移除索引</option>
        </select></label
      ><el-button native-type="submit">筛选</el-button
      ><el-button @click="refresh">刷新任务</el-button>
    </form>
    <WorkspaceState
      :loading="loading"
      :error="error"
      :action-error="actionError"
      :message="message"
      @retry="refresh"
      ><ul v-if="items.length" class="stage-list">
        <li v-for="item in items" :key="item.id">
          <div class="stage-meta">
            <span class="stage-tag">{{
              labels[item.jobType] || item.jobType
            }}</span><StatusBadge :state="item.status" :label="stateLabels[item.status] || item.status" /><span>任务 {{ item.id }}</span>
          </div>
          <p v-if="item.serviceMessage">{{ item.serviceMessage }}</p>
          <p v-if="item.indexProgress?.targetState">
            <strong v-if="item.indexProgress.targetState === 'READY'">双路就绪</strong>
            <template v-else>
              {{ item.indexProgress.vectorReady ? "向量已完成" : "向量待完成" }} ·
              {{ item.indexProgress.graphReady ? "图谱已完成" : "图谱待完成" }}
            </template>
          </p>
          <p v-if="item.indexProgress?.batches?.total" class="stage-hint">
            {{ item.jobType === "REMOVE_INDEX" ? "已清理" : "已核验批次" }}
            {{ item.indexProgress.batches.completed }} / {{ item.indexProgress.batches.total }}
            · 更新于 {{ new Date(item.indexProgress.batches.asOf).toLocaleTimeString() }}
          </p>
          <p v-if="item.lastError || item.errorMessage" class="error-message">
            {{ item.lastError || item.errorMessage }}
          </p>
          <p class="stage-hint">
            尝试次数：{{ item.attemptCount }} · 创建时间：{{ item.createdAt }}
          </p>
          <el-button
            v-if="
              item.retryEligible !== false && (['DEAD', 'FAILED', 'RETRY_WAIT'].includes(item.status) || expired(item))
            "
            :loading="busy"
            @click="retry(item)"
            >重试任务</el-button
          >
        </li>
      </ul>
      <div v-else class="stage-empty">
        <h2>没有符合条件的任务</h2>
        <p>调整筛选条件，或上传资料并发起解析。</p>
      </div>
      <PaginationBar :page="page" :total="total" @change="search"
    /></WorkspaceState>
  </section>
</template>
