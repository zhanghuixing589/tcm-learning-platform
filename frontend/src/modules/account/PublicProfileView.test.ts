import { afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { api } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import PublicProfileView from "./PublicProfileView.vue";

const profile = (id = "3") => ({ profile: { id, nickname: `分享者${id}`, bio: "读本草，记所学。", avatarUrl: null, createdAt: "2026-11-27T00:00:00Z", roles: ["LEARNER"] }, receivedLikes: 12, followingCount: 2, followerCount: 4, following: false, followsYou: false });
const item = (title = "公开学习笔记") => ({ id: "11", resourceType: "ARTICLE", title, summary: "学习记录", available: true, occurredAt: "2026-11-27T00:00:00Z", ownerId: "3", ownerNickname: "分享者3", visibilityStatus: "PUBLISHED", revisionState: "APPROVED", revisionId: "12", likeCount: 6, bookmarkCount: 2 });
const envelope = (data: unknown) => ({ data: { data } });
const results = (title = "公开学习笔记", total = 21) => envelope({ items: [item(title)], total });
async function setup(path = "/users/3") {
  const pinia = createPinia();
  const session = useSessionStore(pinia);
  session.user = { id: "1", username: "reader", nickname: "学习者", bio: null, roles: ["LEARNER"], permissions: [], status: "ACTIVE", createdAt: "2026-11-27T00:00:00Z" };
  const router = createRouter({ history: createMemoryHistory(), routes: ["/account", "/users/:userId", "/resources/:id"].map(path => ({ path, component: { template: "<div/>" } })) });
  await router.push(path);
  const wrapper = mount(PublicProfileView, { global: { plugins: [pinia, router], stubs: { ElSkeleton: true, ElPagination: { props: ["currentPage", "total", "pageSize"], emits: ["current-change"], template: '<button class="next-page" @click="$emit(\'current-change\', 2)">下一页</button>' }, ElButton: { template: '<button><slot/></button>' } } } });
  await flushPromises();
  return { router, wrapper, session };
}
function mockData() {
  return vi.spyOn(api.http, "get").mockImplementation(async url => String(url).endsWith("/profile") ? envelope(profile(String(url).split("/")[2])) : results());
}
afterEach(() => vi.restoreAllMocks());

it("uses public identity badges even when the owner has internal management roles", async () => {
  vi.spyOn(api.http, "get").mockImplementation(async url => String(url).endsWith("/profile")
    ? envelope({ ...profile("1"), profile: { ...profile("1").profile, roles: ["LEARNER", "CONTRIBUTOR", "ADMIN", "REVIEWER"] } }) : results());
  const { wrapper } = await setup("/users/1");
  expect(wrapper.findAll(".profile-role").map(role => role.text())).toEqual(["内容贡献者"]);
  wrapper.unmount();
});

it("restores the video placeholder without querying publications and ignores a late article response", async () => {
  let finish!: (value: any) => void;
  const get = vi.spyOn(api.http, "get").mockImplementation(url => String(url).endsWith("/profile")
    ? Promise.resolve(envelope(profile())) : new Promise(resolve => { finish = resolve; }));
  const { wrapper, router } = await setup("/users/3?type=VIDEO");
  expect(wrapper.get('a[data-public-type="VIDEO"]').attributes("aria-current")).toBe("page");
  expect(wrapper.text()).toContain("视频内容暂未开放");
  expect(wrapper.find("form").exists()).toBe(false);
  expect(get.mock.calls.filter(([url]) => String(url).endsWith("/publications"))).toHaveLength(0);
  await router.push("/users/3?type=ARTICLE");
  await flushPromises();
  await wrapper.get('a[data-public-type="VIDEO"]').trigger("click");
  await flushPromises();
  finish(results("晚到的文章"));
  await flushPromises();
  expect(wrapper.text()).toContain("视频内容暂未开放");
  expect(wrapper.text()).not.toContain("晚到的文章");
  expect(get.mock.calls.filter(([url]) => String(url).endsWith("/publications"))).toHaveLength(1);
  wrapper.unmount();
});

it("filters on the server and preserves type/search through pagination, reload URLs and history", async () => {
  const get = mockData();
  const { wrapper, router } = await setup("/users/3?page=2&q=本草");
  await wrapper.get('a[data-public-type="ARTICLE"]').trigger("click");
  await flushPromises();
  expect(router.currentRoute.value.query).toEqual({ type: "ARTICLE", q: "本草" });
  expect(get).toHaveBeenLastCalledWith("/users/3/publications", { params: { page: 1, pageSize: 20, q: "本草", type: "ARTICLE" } });
  await wrapper.get(".next-page").trigger("click");
  await flushPromises();
  expect(router.currentRoute.value.query).toEqual({ type: "ARTICLE", q: "本草", page: "2" });
  await wrapper.get("input[type=search]").setValue("  方剂  ");
  await wrapper.get("form").trigger("submit");
  await flushPromises();
  expect(router.currentRoute.value.query).toEqual({ type: "ARTICLE", q: "方剂" });
  await router.push("/users/3?type=POST&q=恢复&page=2");
  await flushPromises();
  expect(wrapper.get('a[data-public-type="POST"]').attributes("aria-current")).toBe("page");
  expect((wrapper.get("input[type=search]").element as HTMLInputElement).value).toBe("恢复");
  expect(get).toHaveBeenLastCalledWith("/users/3/publications", { params: { page: 2, pageSize: 20, q: "恢复", type: "POST" } });
  router.back();
  await flushPromises();
  expect(wrapper.get('a[data-public-type="ARTICLE"]').attributes("aria-current")).toBe("page");
  wrapper.unmount();
});

it("shows real public information and offers editing only for the owner", async () => {
  mockData();
  const { wrapper, router, session } = await setup();
  expect(wrapper.get('aside[aria-label="关于作者"]').text()).toContain("读本草，记所学。");
  expect(wrapper.text()).toContain("6 获赞");
  expect(wrapper.text()).toContain("2 收藏");
  expect(wrapper.find('a[href="/account?section=profile"]').exists()).toBe(false);
  expect(wrapper.find('button[aria-label="关注 分享者3"]').exists()).toBe(true);
  await router.push(`/users/${session.user!.id}`);
  await flushPromises();
  expect(wrapper.get('a[href="/account?section=profile"]').text()).toContain("编辑资料");
  expect(wrapper.text()).toContain("管理我的内容");
  expect(wrapper.find(".follow-button").exists()).toBe(false);
  wrapper.unmount();
});

it("keeps the filter when clearing an empty search and retries only a failed list", async () => {
  let fail = false;
  const get = vi.spyOn(api.http, "get").mockImplementation(async url => {
    if (String(url).endsWith("/profile")) return envelope(profile());
    if (fail) throw new Error("列表连接中断");
    return envelope({ items: [], total: 0 });
  });
  const { wrapper, router } = await setup("/users/3?type=ARTICLE&q=不存在&page=2");
  expect(router.currentRoute.value.query.page).toBeUndefined();
  expect(wrapper.text()).toContain("没有找到匹配的内容");
  await wrapper.get("button.text-button").trigger("click");
  await flushPromises();
  expect(router.currentRoute.value.query).toEqual({ type: "ARTICLE" });
  fail = true;
  await router.push("/users/3?type=POST");
  await flushPromises();
  expect(wrapper.get('[role="alert"]').text()).toContain("列表连接中断");
  expect(wrapper.get("h1").text()).toBe("分享者3");
  fail = false;
  const profilesBefore = get.mock.calls.filter(([url]) => String(url).endsWith("/profile")).length;
  await wrapper.get('[role="alert"] button').trigger("click");
  await flushPromises();
  expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  expect(get.mock.calls.filter(([url]) => String(url).endsWith("/profile"))).toHaveLength(profilesBefore);
  wrapper.unmount();
});

it("discards late profile/list responses after owner changes and after sign out", async () => {
  let finishProfile!: (value: any) => void, finishList!: (value: any) => void;
  vi.spyOn(api.http, "get").mockImplementation(url => {
    if (String(url).includes("/3/")) return new Promise(resolve => {
      if (String(url).endsWith("/profile")) finishProfile = resolve; else finishList = resolve;
    });
    return Promise.resolve(String(url).endsWith("/profile") ? envelope(profile("4")) : results("新作者笔记"));
  });
  const { wrapper, router, session } = await setup();
  await router.push("/users/4");
  await flushPromises();
  finishProfile(envelope(profile("3")));
  finishList(results("旧作者笔记"));
  await flushPromises();
  expect(wrapper.get("h1").text()).toBe("分享者4");
  expect(wrapper.text()).toContain("新作者笔记");
  expect(wrapper.text()).not.toContain("旧作者笔记");
  await router.push("/users/3");
  await flushPromises();
  session.user = null;
  await flushPromises();
  finishProfile(envelope(profile("3")));
  finishList(results("退出后的旧内容"));
  await flushPromises();
  expect(wrapper.text()).not.toContain("退出后的旧内容");
  expect(wrapper.text()).not.toContain("分享者3");
  wrapper.unmount();
});

it("does not let an old filter overwrite the current list", async () => {
  let finish!: (value: any) => void;
  vi.spyOn(api.http, "get").mockImplementation((url, config) => {
    if (String(url).endsWith("/profile")) return Promise.resolve(envelope(profile()));
    if ((config?.params as { type?: string } | undefined)?.type === "ARTICLE") return new Promise(resolve => { finish = resolve; });
    return Promise.resolve(results("最新讨论"));
  });
  const { wrapper, router } = await setup("/users/3?type=ARTICLE");
  await router.push("/users/3?type=POST");
  await flushPromises();
  finish(results("过期文章"));
  await flushPromises();
  expect(wrapper.text()).toContain("最新讨论");
  expect(wrapper.text()).not.toContain("过期文章");
  wrapper.unmount();
});
