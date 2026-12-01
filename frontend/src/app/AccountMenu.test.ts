import { afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { api } from "../shared/api/client";
import { useSessionStore } from "../shared/stores/session";
import AccountMenu from "./AccountMenu.vue";
import UserAvatar from "../modules/account/UserAvatar.vue";

afterEach(() => vi.restoreAllMocks());
async function setup() {
  const pinia = createPinia();
  const session = useSessionStore(pinia);
  session.user = { id: "1", username: "reader", nickname: "本草读者", bio: null, roles: ["LEARNER"], permissions: [], status: "ACTIVE", createdAt: "2026-11-27T00:00:00Z" };
  vi.spyOn(api.http, "get").mockResolvedValue({ data: { data: { profile: { avatarUrl: null } } } });
  const router = createRouter({ history: createMemoryHistory(), routes: ["/", "/account", "/login", "/users/:userId", "/personal-library", "/learning"].map(path => ({ path, component: { template: "<div/>" } })) });
  await router.push("/");
  const wrapper = mount({ components: { AccountMenu }, setup: () => ({ session }), template: '<AccountMenu v-if="session.user" />' }, { attachTo: document.body, global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper, router, session };
}
it("opens the five necessary account actions and dismisses with Escape, outside click and navigation", async () => {
  const { wrapper, router } = await setup();
  const toggle = wrapper.get('button[aria-controls="account-menu-panel"]');
  expect(toggle.text()).toContain('我的');
  expect(wrapper.find("#account-menu-panel").exists()).toBe(false);
  await toggle.trigger("click");
  expect(toggle.attributes("aria-expanded")).toBe("true");
  expect(wrapper.findAll("#account-menu-panel > a").map(link => link.attributes("href"))).toEqual(["/users/1", "/account", "/personal-library", "/learning"]);
  await wrapper.get('a[href="/account"]').trigger("keydown", { key: "Escape" });
  expect(toggle.attributes("aria-expanded")).toBe("false");
  expect(document.activeElement).toBe(toggle.element);
  await toggle.trigger("click");
  document.body.dispatchEvent(new Event("pointerdown", { bubbles: true }));
  await flushPromises();
  expect(toggle.attributes("aria-expanded")).toBe("false");
  await toggle.trigger("click");
  await router.push("/account");
  await flushPromises();
  expect(toggle.attributes("aria-expanded")).toBe("false");
  wrapper.unmount();
});
it("keeps the session and menu available after logout failure and allows retry", async () => {
  const { wrapper, router, session } = await setup();
  const logout = vi.spyOn(session, "logout").mockRejectedValueOnce(new Error("退出暂时失败"))
    .mockResolvedValueOnce(undefined);
  await wrapper.get('button[aria-controls="account-menu-panel"]').trigger("click");
  await wrapper.get('button[data-account-logout]').trigger("click");
  await wrapper.get('button[data-account-logout]').trigger("focusout", { relatedTarget: null });
  await flushPromises();
  expect(wrapper.get('[role="alert"]').text()).toContain("退出暂时失败");
  expect(router.currentRoute.value.path).toBe("/");
  expect(session.user?.id).toBe("1");
  await wrapper.get('button[data-account-logout]').trigger("click");
  await flushPromises();
  expect(logout).toHaveBeenCalledTimes(2);
  expect(router.currentRoute.value.path).toBe("/login");
  wrapper.unmount();
});
it("does not display the previous account's avatar when its request resolves late", async () => {
  const { wrapper, router, session } = await setup();
  let finish!: (value: any) => void;
  vi.spyOn(api.http, "get").mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }))
    .mockResolvedValue({ data: { data: { profile: { avatarUrl: null } } } });
  await router.push("/account");
  await flushPromises();
  session.user = { ...session.user!, id: "2", nickname: "新的读者" };
  await flushPromises();
  finish({ data: { data: { profile: { avatarUrl: "/api/v1/users/1/avatar" } } } });
  await flushPromises();
  expect(wrapper.getComponent(UserAvatar).props("url")).toBeNull();
  expect(wrapper.getComponent(UserAvatar).props("nickname")).toBe("新的读者");
  wrapper.unmount();
});
it("finishes logout navigation when clearing the session unmounts the avatar menu", async () => {
  const { wrapper, router, session } = await setup();
  vi.spyOn(session, "logout").mockImplementation(async () => { session.user = null; });
  await wrapper.get('button[aria-controls="account-menu-panel"]').trigger("click");
  await wrapper.get('button[data-account-logout]').trigger("click");
  await flushPromises();
  expect(wrapper.find(".account-menu").exists()).toBe(false);
  expect(router.currentRoute.value.path).toBe("/login");
  wrapper.unmount();
});
