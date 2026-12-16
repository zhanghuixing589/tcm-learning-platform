import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import { stageApi, type Job } from "./api";
import JobsView from "./JobsView.vue";

vi.mock("vue-router", () => ({
  useRoute: () => ({ query: {}, fullPath: "/admin/jobs" }),
  useRouter: () => ({ push: vi.fn() }),
}));
afterEach(() => vi.restoreAllMocks());
const job = (jobType: string): Job => ({
  id: jobType, jobType, status: "RUNNING", attemptCount: 1, createdAt: "2026-12-15",
});
const render = () => mount(JobsView, {
  global: { stubs: { "el-button": { template: "<button><slot /></button>" }, PaginationBar: true } },
});
function page(items: Job[]) {
  return { page: 1, pageSize: 20, items, total: items.length };
}
it("distinguishes index progress, science and expired retry", async () => {
  vi.spyOn(stageApi, "jobs").mockResolvedValue(page([
    { ...job("VECTOR_INDEX"), indexProgress: { vectorReady: true, graphReady: false, targetState: "BUILDING" },
      serviceMessage: "本通道已完成", status: "SUCCEEDED" },
    job("SCIENCE_PROCESS"), job("BUILD_READER"),
    { ...job("GRAPH_SYNC"), leaseUntil: "2020-01-01", retryEligible: true, serviceMessage: "等待消息确认" },
    { ...job("REMOVE_INDEX"), status: "DEAD", retryEligible: false },
  ]));
  const wrapper = render();
  await flushPromises();
  expect(wrapper.text()).toContain("向量已完成");
  expect(wrapper.text()).toContain("图谱待完成");
  expect(wrapper.text()).toContain("科普处理");
  expect(wrapper.text()).toContain("阅读版构建");
  expect(wrapper.text().match(/重试任务/g)).toHaveLength(1);
  expect(wrapper.get(".stage-list").text()).not.toContain("双路就绪");
});
it("keeps newer jobs after a late response", async () => {
  let finish!: (v: ReturnType<typeof page>) => void;
  vi.spyOn(stageApi, "jobs").mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }))
    .mockResolvedValue(page([{ ...job("GRAPH_SYNC"), indexProgress: { targetState: "READY" } }]));
  const wrapper = render();
  await wrapper.findAll("button").find(b => b.text() === "刷新任务")!.trigger("click");
  await flushPromises();
  finish(page([job("PARSE")]));
  await flushPromises();
  expect(wrapper.get(".stage-list").text()).toContain("双路就绪");
  expect(wrapper.text()).not.toContain("任务 PARSE");
});
it("shows server errors", async () => {
  vi.spyOn(stageApi, "jobs").mockRejectedValue(new Error("任务暂不可用"));
  const wrapper = render();
  await flushPromises();
  expect(wrapper.text()).toContain("任务暂不可用");
});
