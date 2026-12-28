import { afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { api } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import AccountView from "./AccountView.vue";

async function setup(path = "/account") {
  const pinia = createPinia();
  useSessionStore(pinia).user = { id: "1", username: "reader", nickname: "学习者", bio: null, roles: ["LEARNER"], permissions: [], status: "ACTIVE", createdAt: "2026-11-27T00:00:00Z" };
  const get = vi.spyOn(api.http, "get").mockImplementation(async url => ({ data: { data: String(url).endsWith("profile-summary")
    ? { profile: { id: "1", nickname: "学习者", bio: null, roles: ["LEARNER"] }, receivedLikes: 5, followingCount: 2, followerCount: 3 }
    : { items: [], total: 0 } } }));
  const router = createRouter({ history: createMemoryHistory(), routes: ["/account", "/account/settings", "/users/:userId", "/applications", "/community", "/personal-library", "/learning", "/qa", "/account/reports", "/account/community/risks", "/account/community/cases"].map(path => ({ path, component: { template: "<div/>" } })) });
  await router.push(path);
  const wrapper = mount(AccountView, { global: { plugins: [pinia, router], stubs: { ContributionQualification: { template: '<section id="identity-permissions">贡献资格</section>' }, AccountSettingsView: { props: ["embedded"], template: '<section>个人资料编辑</section>' }, ElSkeleton: true, ElPagination: true, ElButton: { template: '<button><slot/></button>' } } } });
  await flushPromises();
  return { wrapper, router, get, session: useSessionStore(pinia) };
}
afterEach(() => vi.restoreAllMocks());

it("defaults to private bookmarks without a duplicated profile, social stats or public feed", async () => {
  const { wrapper, get } = await setup();
  expect(wrapper.get('#library-tab-bookmarks').attributes("aria-selected")).toBe("true");
  expect(wrapper.find(".profile-hero").exists()).toBe(false);
  expect(wrapper.find(".account-shortcuts").exists()).toBe(false);
  expect(wrapper.find(".account-learning-panel").exists()).toBe(false);
  expect(wrapper.findAll('[role="tablist"]')).toHaveLength(1);
  expect(wrapper.get('a[href="/users/1"]').text()).toContain("查看我的主页");
  expect(get).toHaveBeenCalledWith("/me/bookmarks", expect.anything());
  expect(get.mock.calls.some(([url]) => String(url).startsWith("/users/"))).toBe(false);
  wrapper.unmount();
});

it("embeds the existing editor and isolates qualification and private publication views", async () => {
  const { wrapper, router, get } = await setup("/account?section=profile");
  expect(wrapper.text()).toContain("个人资料编辑");
  expect(wrapper.find("#library-panel").exists()).toBe(false);
  await router.push("/account?section=qualification");
  await flushPromises();
  expect(wrapper.find("#identity-permissions").exists()).toBe(true);
  await router.push("/account?section=publications&status=DRAFT");
  await flushPromises();
  expect(get).toHaveBeenCalledWith("/me/publications", expect.objectContaining({ params: expect.objectContaining({ status: "DRAFT" }) }));
  wrapper.unmount();
});

it("redirects old relationship URLs to the shared public profile relationship panel", async () => {
  const { wrapper, router } = await setup("/account?section=following&q=本草&page=2");
  expect(router.currentRoute.value.path).toBe("/users/1");
  expect(router.currentRoute.value.query).toMatchObject({ section: "following", q: "本草", page: "2" });
  expect(wrapper.find(".relationship-panel").exists()).toBe(false);
  wrapper.unmount();
});

it("groups personal cases and gates saved answers by the active permission", async () => {
  const { wrapper, session } = await setup();
  const group = wrapper.get('nav[aria-label="社区事务"]');
  expect(group.findAll("a").map(a => a.attributes("href"))).toEqual([
    "/account?section=circles", "/account/reports", "/account/community/risks", "/account/community/cases",
  ]);
  const saved = 'a[href="/qa?view=saved"]';
  expect(wrapper.find(saved).exists()).toBe(false);
  session.user!.permissions.push("qa:ask");
  await flushPromises();
  expect(wrapper.get(saved).text()).toContain("已保存回答");
  wrapper.unmount();
});
