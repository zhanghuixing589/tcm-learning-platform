import { afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { createPinia } from "pinia";
import { api } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import AdminUsersView from "./AdminUsersView.vue";

const wrappers: VueWrapper[] = [];
const user = (username: string) => ({ id: "2", username, nickname: "筛选测试", roles: ["LEARNER", "ADMIN"], status: "ACTIVE" });
const envelope = (username: string) => ({ data: { data: { items: [user(username)], total: 1 } } });
async function setup() {
  const pinia = createPinia();
  const session = useSessionStore(pinia);
  session.user = { id: "970", username: "manager", nickname: "管理员", roles: ["LEARNER", "ADMIN"], permissions: ["system:user:manage", "system:role:manage"], bio: null, status: "ACTIVE", createdAt: "" };
  const wrapper = mount(AdminUsersView, { global: { plugins: [pinia] } });
  wrappers.push(wrapper);
  await flushPromises();
  return { wrapper, session };
}
afterEach(() => { wrappers.splice(0).forEach(wrapper => wrapper.unmount()); vi.restoreAllMocks(); });
it("combines server-side search, role and status filters and hides duplicate base role tags", async () => {
  const get = vi.spyOn(api.http, "get").mockResolvedValue(envelope("目标账号"));
  const { wrapper } = await setup();
  expect(wrapper.get(".role-tags").text()).toBe("管理员");
  await wrapper.get("#user-query").setValue("  目标  ");
  await wrapper.get("#user-role").setValue("ADMIN");
  await wrapper.get("#user-status").setValue("DISABLED");
  await wrapper.get("#user-filters").trigger("submit");
  await flushPromises();
  expect(get).toHaveBeenLastCalledWith("/admin/users", { params: { page: 1, pageSize: 20, q: "目标", role: "ADMIN", status: "DISABLED" } });
  await wrapper.get('button[data-reset-users]').trigger("click");
  await flushPromises();
  expect(get).toHaveBeenLastCalledWith("/admin/users", { params: { page: 1, pageSize: 20, q: undefined, role: "ALL", status: "ALL" } });
});
it("ignores an older search response and clears results when the current account changes", async () => {
  let finish!: (value: any) => void;
  vi.spyOn(api.http, "get").mockResolvedValueOnce(envelope("初始账号"))
    .mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }))
    .mockResolvedValue(envelope("新的结果"));
  const { wrapper, session } = await setup();
  await wrapper.get("#user-query").setValue("旧关键词");
  await wrapper.get("#user-filters").trigger("submit");
  await wrapper.get("#user-role").setValue("ADMIN");
  await flushPromises();
  finish(envelope("过期结果"));
  await flushPromises();
  expect(wrapper.text()).toContain("新的结果");
  expect(wrapper.text()).not.toContain("过期结果");
  session.user = null;
  await flushPromises();
  expect(wrapper.text()).not.toContain("新的结果");
});

it("offers target roles in filters and prevents new legacy assignments", async () => {
  vi.spyOn(api.http, "get").mockResolvedValue(envelope("目标账号"));
  const { wrapper } = await setup();
  await wrapper.get("#user-role").setValue("PROFESSIONAL_REVIEWER");
  await flushPromises();
  expect(wrapper.get("#user-role").element).toHaveProperty("value", "PROFESSIONAL_REVIEWER");
  expect(wrapper.text()).toContain("内容运营者");
  (wrapper.vm as any).select(user("目标账号")); await flushPromises();
  const legacy = wrapper.findAll('input[type="checkbox"]').find(input => (input.element as HTMLInputElement).value === "REVIEWER");
  expect(legacy?.attributes("disabled")).toBeDefined();
});

it("clears an open role editor when the same account loses management permission", async () => {
  vi.spyOn(api.http, "get").mockResolvedValue(envelope("目标账号"));
  const { wrapper, session } = await setup();
  (wrapper.vm as any).select(user("目标账号"));
  await flushPromises();
  session.user = { ...session.user!, permissions: [] };
  await flushPromises();
  expect(wrapper.text()).not.toContain("目标账号");
  expect(wrapper.text()).toContain("用户管理权限已变化");
  expect(wrapper.findAll('input[type="checkbox"]')).toHaveLength(0);
});

it("keeps an open editor and its input on a same-account refresh with unchanged management permissions", async () => {
  vi.spyOn(api.http, "get").mockResolvedValue(envelope("目标账号"));
  const { wrapper, session } = await setup();
  (wrapper.vm as any).select(user("目标账号")); await flushPromises();
  (wrapper.vm as any).selectedRoles = ["LEARNER", "CONTENT_OPERATOR"];
  session.user = { ...session.user!, roles: [...session.user!.roles], permissions: [...session.user!.permissions] };
  await flushPromises();
  expect((wrapper.vm as any).dialog).toBe(true);
  expect((wrapper.vm as any).selectedRoles).toEqual(["LEARNER", "CONTENT_OPERATOR"]);
});
