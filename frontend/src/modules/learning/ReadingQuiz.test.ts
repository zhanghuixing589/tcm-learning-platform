import { afterEach, expect, it, vi } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import ReadingQuiz from "./ReadingQuiz.vue";
import { learning, type Attempt } from "./api";

afterEach(() => vi.restoreAllMocks());
function render() {
  return mount(ReadingQuiz, {
    props: { revisionId: "7" },
    global: { stubs: { RouterLink: true } },
  });
}
it("does not offer a quiz without approved questions", async () => {
  vi.spyOn(learning, "count").mockResolvedValue({ count: 0 });
  const wrapper = render();
  await flushPromises();
  expect(wrapper.find("section").exists()).toBe(false);
});
it("keeps the solution hidden until submission and creates a separate retry", async () => {
  const item = {
    id: "8",
    type: "MULTIPLE" as const,
    stem: "原文提到哪些内容？",
    options: ["甲", "乙", "丙"],
  };
  const attempt: Attempt = {
    id: "1",
    title: "原文",
    resourceId: "2",
    revisionId: "7",
    submittedAt: null,
    retryOf: null,
    score: null,
    total: 1,
    active: true,
    items: [item],
  };
  vi.spyOn(learning, "count").mockResolvedValue({ count: 1 });
  const start = vi
    .spyOn(learning, "start")
    .mockResolvedValueOnce(attempt)
    .mockResolvedValueOnce({ ...attempt, id: "3", retryOf: "1" });
  const submit = vi
    .spyOn(learning, "submit")
    .mockResolvedValue({
      ...attempt,
      submittedAt: "2026-12-28",
      score: 0,
      items: [
        {
          ...item,
          selected: ["A", "C"],
          correct: ["A", "B"],
          explanation: "原文没有丙",
        },
      ],
    });
  const wrapper = render();
  await flushPromises();
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(wrapper.text()).not.toContain("原文没有丙");
  await wrapper.get("form").trigger("submit");
  expect(submit).not.toHaveBeenCalled();
  for (const n of [0, 2]) await wrapper.findAll("input")[n].setValue(true);
  await wrapper.get("form").trigger("submit");
  await flushPromises();
  expect(submit).toHaveBeenCalledWith("1", { "8": ["A", "C"] });
  expect(wrapper.text()).toContain("原文没有丙");
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(start).toHaveBeenLastCalledWith("7", "1");
  expect(wrapper.text()).not.toContain("原文没有丙");
});
