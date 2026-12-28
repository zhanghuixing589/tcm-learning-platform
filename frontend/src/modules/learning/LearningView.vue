<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { useSessionStore } from "../../shared/stores/session";
import { stageApi } from "../knowledge/api";
import ReadingQuiz from "./ReadingQuiz.vue";
import {
  learning,
  types,
  letter,
  type Kind,
  type Submission,
  type RecordRow,
} from "./api";
import "./reading.css";
const route = useRoute(),
  session = useSessionStore();
const canPost = computed(() =>
  session.user?.permissions.includes("knowledge:submit"),
);
const canReview = computed(() =>
  session.user?.permissions.includes("knowledge:review"),
);
const queue = computed(() =>
  route.query.tab === "review" && canReview.value
    ? "review"
    : route.query.tab === "mine" && canPost.value
      ? "mine"
      : "history",
);
const page = ref(1),
  rows = ref<RecordRow[]>([]),
  questions = ref<Submission[]>([]);
const opened = ref(""),
  loading = ref(false),
  busy = ref(false),
  error = ref(""),
  message = ref("");
const notes = ref<Record<string, string>>({});
const type = ref<Kind>("SINGLE"),
  stem = ref(""),
  explanation = ref(""),
  correct = ref<string[]>([]),
  options = ref(["", ""]);
const source = ref<{ id: string; title: string; revisionId: string }>();
const status = { APPROVED: "已通过", IN_REVIEW: "待审核", REJECTED: "未通过" };
const length = computed(() =>
  queue.value === "history" ? rows.value.length : questions.value.length,
);
let generation = 0;
async function load(reset = true) {
  const seq = ++generation;
  loading.value = true;
  error.value = "";
  if (reset) {
    opened.value = "";
    rows.value = [];
    questions.value = [];
  }
  try {
    if (queue.value === "history") {
      const result = await learning.history(page.value);
      if (seq === generation) rows.value = result;
    } else {
      const result = await learning.questions(queue.value, page.value);
      if (seq === generation) questions.value = result;
    }
  } catch {
    if (seq === generation) error.value = "读取失败，请刷新重试。";
  } finally {
    if (seq === generation) loading.value = false;
  }
}
watch(
  () => [route.fullPath, session.user?.id],
  async () => {
    page.value = 1;
    source.value = undefined;
    message.value = "";
    notes.value = {};
    stem.value = "";
    explanation.value = "";
    correct.value = [];
    options.value = ["", ""];
    type.value = "SINGLE";
    const pending = load(),
      seq = generation;
    await pending;
    if (
      seq !== generation ||
      queue.value !== "mine" ||
      typeof route.query.from !== "string" ||
      !/^\d+$/.test(route.query.from)
    )
      return;
    try {
      const item = await stageApi.detail(route.query.from);
      if (seq === generation && item.revisionId === route.query.revision)
        source.value = item;
      else if (seq === generation)
        error.value = "原文已换版，请从最新知识详情重新进入。";
    } catch {
      if (seq === generation) error.value = "原文不可用。";
    }
  },
  { immediate: true },
);
function changePage(delta: number) {
  page.value += delta;
  load();
}
function changeType() {
  correct.value = [];
  options.value = type.value === "TRUE_FALSE" ? ["正确", "错误"] : ["", ""];
}
async function act(action: () => Promise<unknown>, success: string) {
  if (busy.value) return;
  const seq = generation;
  busy.value = true;
  message.value = "";
  error.value = "";
  try {
    await action();
    if (seq !== generation) return;
    message.value = success;
    source.value = undefined;
    await load();
  } catch {
    if (seq === generation)
      error.value = "提交失败，请检查填写内容、原文版本和当前权限。";
  } finally {
    busy.value = false;
  }
}
function send() {
  if (!source.value) return;
  if (
    options.value.some((o) => !o.trim()) ||
    new Set(options.value).size !== options.value.length
  ) {
    error.value = "请填写不同的选项。";
    return;
  }
  if (correct.value.length < (type.value === "MULTIPLE" ? 2 : 1)) {
    error.value = "请标记正确答案，多选题至少两项。";
    return;
  }
  const body = {
    revisionId: source.value.revisionId,
    type: type.value,
    stem: stem.value,
    options: options.value,
    correct: correct.value,
    explanation: explanation.value,
  };
  act(() => learning.post(body), "题目已独立提交，专业审核通过后才会出题。");
}
</script>
<template>
  <main class="rq-space">
    <h1>阅读自测</h1>
    <p>读完知识条目后，可以用几道小题回顾原文。</p>
    <nav aria-label="自测栏目">
      <RouterLink
        to="/learning"
        :aria-current="queue === 'history' ? 'page' : undefined"
        >我的记录</RouterLink
      >
      <RouterLink
        v-if="canPost"
        to="/learning?tab=mine"
        :aria-current="queue === 'mine' ? 'page' : undefined"
        >我的投稿</RouterLink
      >
      <RouterLink
        v-if="canReview"
        to="/learning?tab=review"
        :aria-current="queue === 'review' ? 'page' : undefined"
        >题目审核</RouterLink
      >
    </nav>
    <p role="alert" v-if="error">{{ error }}</p>
    <p role="status" v-if="message">{{ message }}</p>
    <form
      v-if="source && queue === 'mine'"
      class="reading-quiz"
      @submit.prevent="send"
    >
      <h2>为《{{ source.title }}》出题</h2>
      <RouterLink :to="'/knowledge/' + source.id" target="_blank"
        >核对原文 ↗</RouterLink
      >
      <label
        >题型<select v-model="type" @change="changeType">
          <option v-for="(label, key) in types" :key="key" :value="key">
            {{ label }}
          </option>
        </select></label
      >
      <label
        >题干<textarea
          v-model.trim="stem"
          required
          maxlength="500"
          placeholder="围绕原文中的一个知识点提问"
        ></textarea>
      </label>
      <fieldset>
        <legend>选项 · 勾选正确答案</legend>
        <div v-for="(_, i) in options" :key="i" class="rq-option">
          <input
            v-if="type === 'MULTIPLE'"
            type="checkbox"
            v-model="correct"
            :value="letter(i)"
            :aria-label="'正确答案 ' + letter(i)"
          />
          <input
            v-else
            type="radio"
            name="answer"
            :checked="correct.includes(letter(i))"
            @change="correct = [letter(i)]"
            :aria-label="'正确答案 ' + letter(i)"
          />
          {{ letter(i)
          }}<input
            type="text"
            required
            maxlength="300"
            :aria-label="'选项 ' + letter(i)"
            v-model.trim="options[i]"
            :readonly="type === 'TRUE_FALSE'"
          />
        </div>
        <template v-if="type !== 'TRUE_FALSE'">
          <button
            type="button"
            v-if="options.length < 6"
            @click="options.push('')"
          >
            添加选项
          </button>
          <button
            type="button"
            v-if="options.length > 2"
            @click="
              options.pop();
              correct = [];
            "
          >
            移除末项
          </button>
        </template>
      </fieldset>
      <label
        >解析<textarea
          v-model.trim="explanation"
          required
          maxlength="1500"
          placeholder="说明原文依据和答案理由"
        ></textarea>
      </label>
      <button :disabled="busy">提交审核</button>
    </form>
    <p v-if="loading" role="status">正在读取…</p>
    <p v-else-if="!length && !error && !source">
      {{
        page > 1
          ? "本页没有更多记录"
          : queue === "mine"
            ? "暂无投稿，可从知识详情进入出题。"
            : queue === "review"
              ? "当前范围没有待审核题目。"
              : "还没有自测记录。"
      }}
      <RouterLink to="/knowledge">浏览知识</RouterLink>
    </p>
    <article v-for="row in rows" :key="row.id">
      <h2>{{ row.title }}</h2>
      <p>
        {{ row.retryOf ? "错题再练" : "自测" }} · 答对 {{ row.score }} /
        {{ row.total }} 题 · {{ new Date(row.submittedAt!).toLocaleString() }}
      </p>
      <button
        v-if="row.active"
        @click="opened = opened === row.id ? '' : row.id"
      >
        {{ opened === row.id ? "收起" : "查看解析与再练" }}
      </button>
      <span v-else>原文或题目已更新，保留结果</span>
      <ReadingQuiz
        v-if="opened === row.id"
        :record-id="row.id"
        :revision-id="row.revisionId"
        @submitted="load(false)"
      />
    </article>
    <article v-for="q in questions" :key="q.id">
      <RouterLink :to="'/knowledge/' + q.resourceId" target="_blank"
        >{{ q.title }} ↗</RouterLink
      >
      · {{ status[q.status] }}
      <h2>{{ types[q.prompt.type] }} · {{ q.prompt.stem }}</h2>
      <p v-for="(o, i) in q.prompt.options" :key="i">
        {{ letter(i) }}. {{ o }}
      </p>
      <div class="rq-note">
        答案 {{ q.solution.correct.join("、") }} · {{ q.solution.explanation }}
      </div>
      <p v-if="q.note">审核意见 · {{ q.note }}</p>
      <template v-if="queue === 'review'">
        <label
          >审核意见<textarea
            v-model.trim="notes[q.id]"
            maxlength="1000"
            placeholder="核对知识版本、答案与解析"
          ></textarea>
        </label>
        <button
          v-for="pass in [true, false]"
          :key="String(pass)"
          :disabled="busy || !notes[q.id]"
          @click="
            act(
              () => learning.decide(q.id, pass, notes[q.id]),
              '审核意见已保存',
            )
          "
        >
          {{ pass ? "通过" : "驳回" }}
        </button>
      </template>
    </article>
    <button v-if="page > 1" :disabled="loading" @click="changePage(-1)">
      上一页
    </button>
    <button v-if="length === 20" :disabled="loading" @click="changePage(1)">
      下一页
    </button>
  </main>
</template>
