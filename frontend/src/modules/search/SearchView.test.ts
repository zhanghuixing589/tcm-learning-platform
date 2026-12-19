import { flushPromises, mount } from "@vue/test-utils";
import { createMemoryHistory, createRouter } from "vue-router";
import { expect, it, vi } from "vitest";
import { api } from "../../shared/api/client";
import SearchView from "./SearchView.vue";

it("keeps newer results, scopes pagination and resets it when switching types", async () => {
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/:pathMatch(.*)*", component: SearchView }] });
  await router.push("/search?q=前一次");
  const reply = (title: string) => ({ data: { data: { total: 14, groups: [
    { type: "BOOK", results: { total: 14, items: [{ id: "7", revisionId: "9", title }] } },
  ] } } });
  let finish!: (value: ReturnType<typeof reply>) => void;
  const get = vi.spyOn(api.http, "get").mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }))
    .mockResolvedValue(reply("本草"));
  const wrapper = mount(SearchView, { global: { plugins: [router] } });
  try {
    await router.push("/search?q=本草");
    await flushPromises();
    finish(reply("旧结果"));
    await flushPromises();
    expect(wrapper.text()).not.toContain("旧结果");
    expect(wrapper.get(".hit").attributes("href")).toBe("/science/resources/7?revisionId=9");
    await wrapper.get(".group-heading a").trigger("click");
    await flushPromises();
    await wrapper.get("footer a").trigger("click");
    await flushPromises();
    expect(get).toHaveBeenLastCalledWith("/search", expect.objectContaining({ params: { q: "本草", type: "BOOK", page: 2, pageSize: 12 } }));
    await wrapper.get("nav a").trigger("click");
    await flushPromises();
    expect(router.currentRoute.value.query).toEqual({ q: "本草" });
  } finally { wrapper.unmount(); get.mockRestore(); }
});
