import { afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { nextTick } from "vue";
import { api } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import FollowButton from "./FollowButton.vue";
import RelationshipList from "./RelationshipList.vue";
import ProfileHero from "./ProfileHero.vue";

const person = { id: "3", nickname: "分享者", bio: "读书", avatarUrl: null, following: false, followsYou: true };
function session() {
  const pinia = createPinia();
  useSessionStore(pinia).user = { id: "1", nickname: "我", username: "reader", bio: null, status: "ACTIVE", roles: ["LEARNER"], permissions: [], createdAt: "2026-11-27T00:00:00Z" };
  return pinia;
}
afterEach(() => vi.restoreAllMocks());
it("shows the owner's current roles without repeating the base learner badge", async () => {
  const summary = { profile: { ...person, roles: ["LEARNER", "ADMIN"] }, receivedLikes: 0, followingCount: 0, followerCount: 0, following: false, followsYou: false };
  const wrapper = mount(ProfileHero, { props: { own: true, summary }, global: { stubs: { RouterLink: true } } });
  expect(wrapper.findAll(".profile-role").map(tag => tag.text())).toEqual(["平台管理员"]);
  await wrapper.setProps({ summary: { ...summary, profile: { ...summary.profile, roles: ["LEARNER", "CONTRIBUTOR", "REVIEWER"] } } });
  expect(wrapper.findAll(".profile-role").map(tag => tag.text())).toEqual(["内容贡献者", "审核者（旧角色）"]);
  await wrapper.setProps({ summary: { ...summary, profile: { ...summary.profile, roles: ["LEARNER"] } } });
  expect(wrapper.findAll(".profile-role").map(tag => tag.text())).toEqual(["学习者"]);
  await wrapper.setProps({ summary: null });
  expect(wrapper.findAll(".profile-role")).toHaveLength(0);
  wrapper.unmount();
});
it("keeps the prior relationship and allows retry when a mutation fails", async () => {
  const pinia = session();
  const put = vi.spyOn(api.http, "put").mockRejectedValueOnce(new Error("连接中断"))
    .mockResolvedValueOnce({ data: { data: { following: true, followsYou: true } } });
  const wrapper = mount(FollowButton, { props: { user: person }, global: { plugins: [pinia] } });
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(wrapper.get('[role="alert"]').text()).toContain("连接中断");
  expect(wrapper.get("button").text()).toBe("回关");
  expect(wrapper.emitted("changed")).toBeUndefined();
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(put).toHaveBeenCalledTimes(2);
  expect(wrapper.text()).toBe("互相关注");
  expect(wrapper.emitted("changed")).toHaveLength(1);
  wrapper.unmount();
});
it("links public relationship counts to their owner's lists", async () => {
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/users/:userId", component: { template: "<div/>" } }] });
  await router.push("/users/3");
  const wrapper = mount(ProfileHero, { props: { summary: { profile: person, receivedLikes: 5, followingCount: 2, followerCount: 4, following: false, followsYou: true } }, global: { plugins: [router] } });
  expect(wrapper.get('a[aria-label="2 关注"]').attributes("href")).toBe("/users/3?section=following");
  expect(wrapper.get('a[aria-label="4 粉丝"]').attributes("href")).toBe("/users/3?section=followers");
  wrapper.unmount();
});
it("offers follow back, prevents duplicate requests and hides self actions", async () => {
  const pinia = session();
  let finish!: (value: any) => void;
  const put = vi.spyOn(api.http, "put").mockImplementation(() => new Promise(resolve => { finish = resolve; }));
  const wrapper = mount(FollowButton, { props: { user: person }, global: { plugins: [pinia] } });
  expect(wrapper.text()).toBe("回关");
  await wrapper.get("button").trigger("click");
  await wrapper.get("button").trigger("click");
  expect(put).toHaveBeenCalledTimes(1);
  finish({ data: { data: { following: true, followsYou: true } } });
  await flushPromises();
  expect(wrapper.text()).toBe("互相关注");
  expect(wrapper.get("button").attributes("aria-label")).toBe("取消关注 分享者");
  await wrapper.setProps({ user: { ...person, id: "1" } });
  expect(wrapper.find("button").exists()).toBe(false);
  expect(wrapper.text()).toBe("我");
  wrapper.unmount();
});
it("ignores mutation results after the signed-in account changes", async () => {
  const pinia = session();
  let finish!: (value: any) => void;
  vi.spyOn(api.http, "put").mockImplementation(() => new Promise(resolve => { finish = resolve; }));
  const wrapper = mount(FollowButton, { props: { user: person }, global: { plugins: [pinia] } });
  await wrapper.get("button").trigger("click");
  useSessionStore(pinia).user!.id = "9";
  await nextTick();
  finish({ data: { data: { following: true, followsYou: true } } });
  await flushPromises();
  expect(wrapper.emitted("changed")).toBeUndefined();
  expect(wrapper.text()).toBe("回关");
  wrapper.unmount();
});
it("loads another user's relationships and discards responses from the previous owner", async () => {
  const pinia = session();
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/users/:userId", component: { template: "<div/>" } }] });
  await router.push("/users/2?section=followers&page=2&q=草");
  let old!: (value: any) => void;
  const get = vi.spyOn(api.http, "get").mockImplementation((url) => String(url).includes("/2/")
    ? new Promise(resolve => { old = resolve; })
    : Promise.resolve({ data: { data: { items: [{ ...person, nickname: "新的分享者" }], total: 1 } } }));
  const wrapper = mount(RelationshipList, { props: { ownerId: "2", nickname: "乙", kind: "followers" }, global: { plugins: [pinia, router], stubs: { ElPagination: true } } });
  await flushPromises();
  expect(get).toHaveBeenCalledWith("/users/2/followers", { params: { page: 2, pageSize: 20, q: "草" } });
  await router.push("/users/4?section=following");
  await wrapper.setProps({ ownerId: "4", nickname: "丁", kind: "following" });
  await flushPromises();
  old({ data: { data: { items: [{ ...person, nickname: "旧账号数据" }], total: 1 } } });
  await flushPromises();
  expect(wrapper.text()).toContain("丁的关注");
  expect(wrapper.text()).toContain("新的分享者");
  expect(wrapper.text()).not.toContain("旧账号数据");
  wrapper.unmount();
});
it("returns an empty final page to page one even when total becomes zero", async () => {
  const pinia = session();
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/account", component: { template: "<div/>" } }] });
  await router.push("/account?section=following&page=2");
  vi.spyOn(api.http, "get").mockResolvedValue({ data: { data: { items: [], total: 0 } } });
  const wrapper = mount(RelationshipList, { props: { ownerId: "1", nickname: "我", kind: "following", own: true }, global: { plugins: [pinia, router], stubs: { ElPagination: true } } });
  await flushPromises();
  expect(router.currentRoute.value.query.page).toBeUndefined();
  expect(wrapper.text()).toContain("还没有关注的人");
  wrapper.unmount();
});
