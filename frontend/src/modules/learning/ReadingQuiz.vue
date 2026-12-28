<script setup lang="ts">
import { onMounted, ref } from "vue";
import { learning, letter, types, type Attempt } from "./api";
import "./reading.css";
const props = defineProps<{ revisionId: string; recordId?: string }>();
const emit = defineEmits<{ submitted: [] }>();
const count = ref(0),
  attempt = ref<Attempt>(),
  busy = ref(false),
  error = ref("");
const answers = ref<Record<string, string[]>>({});
async function run(action: () => Promise<void>) {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  try {
    await action();
  } catch {
    error.value = "暂时无法加载或提交自测，请检查网络和原文版本后重试。";
  } finally {
    busy.value = false;
  }
}
function initialize() {
  return run(async () => {
    if (props.recordId) attempt.value = await learning.view(props.recordId);
    else count.value = (await learning.count(props.revisionId)).count;
  });
}
onMounted(initialize);
function start(retry?: string) {
  run(async () => {
    const next = await learning.start(props.revisionId, retry);
    answers.value = Object.fromEntries(next.items.map((item) => [item.id, []]));
    attempt.value = next;
  });
}
function select(id: string, key: string, multi: boolean) {
  const current = answers.value[id];
  answers.value[id] = multi
    ? current.includes(key)
      ? current.filter((k) => k !== key)
      : [...current, key]
    : [key];
}
function submit() {
  const a = attempt.value;
  if (!a || a.submittedAt) return;
  if (a.items.some((item) => !answers.value[item.id]?.length)) {
    error.value = "请为每道题选择答案。";
    return;
  }
  run(async () => {
    attempt.value = await learning.submit(a.id, answers.value);
    emit("submitted");
  });
}
</script>
<template>
  <section
    v-if="count || attempt || recordId || error"
    class="reading-quiz"
    aria-label="阅读自测"
  >
    <template v-if="attempt">
      <h3>
        {{ attempt.retryOf ? "错题再练" : "阅读自测" }}
        <span v-if="attempt.submittedAt"
          >答对 {{ attempt.score }} / {{ attempt.total }} 题</span
        >
      </h3>
      <p v-if="!attempt.active">原文或题目已更新，保留本次结果。</p>
      <form v-else @submit.prevent="submit">
        <fieldset
          v-for="(item, i) in attempt.items"
          :key="item.id"
          :disabled="busy || !!attempt.submittedAt"
        >
          <legend>
            {{ i + 1 }}. {{ item.stem }} <small>{{ types[item.type] }}</small>
          </legend>
          <label v-for="(option, n) in item.options" :key="n" class="rq-option">
            <input
              :type="item.type === 'MULTIPLE' ? 'checkbox' : 'radio'"
              :name="'option-' + item.id"
              :checked="
                (item.selected || answers[item.id] || []).includes(letter(n))
              "
              @change="select(item.id, letter(n), item.type === 'MULTIPLE')"
            />
            {{ letter(n) }}. {{ option }}
          </label>
          <div v-if="item.correct" class="rq-note">
            <strong>{{
              item.correct.join("、") ===
              item.selected?.slice().sort().join("、")
                ? "答对了"
                : "再想一想"
            }}</strong>
            · 正确答案 {{ item.correct.join("、") }} · 你的选择
            {{ item.selected?.join("、") }}
            <p>{{ item.explanation }}</p>
          </div>
        </fieldset>
        <button v-if="!attempt.submittedAt" :disabled="busy">
          提交并看解析
        </button>
        <button
          v-else-if="(attempt.score ?? 0) < attempt.total"
          type="button"
          :disabled="busy"
          @click="start(attempt.id)"
        >
          错题再练
        </button>
        <RouterLink v-if="recordId" :to="'/knowledge/' + attempt.resourceId"
          >回到原文</RouterLink
        >
        <a v-else href="#knowledge-original">回到原文</a>
      </form>
    </template>
    <template v-else-if="count"
      ><h3>读完了，试一试？</h3>
      <button :disabled="busy" @click="start()">自测 {{ count }} 题</button
      ><RouterLink to="/learning">我的自测记录</RouterLink></template
    >
    <p v-else-if="busy">正在读取…</p>
    <p v-if="error" role="alert">
      {{ error }}
      <button v-if="!attempt && !count" type="button" @click="initialize">
        重试
      </button>
    </p>
  </section>
</template>
