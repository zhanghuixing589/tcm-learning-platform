import { test, expect } from "@playwright/test";
import { execFileSync } from "node:child_process";
import { mkdirSync } from "node:fs";

test.use({ actionTimeout: 15000, navigationTimeout: 30000 });

test("Target roles stay private; old sessions immediately lose revoked management rights", async ({ browser, baseURL }) => {
  test.setTimeout(120000);
  const manager = await browser.newContext({ baseURL }), target = await browser.newContext({ baseURL });
  const prefix = `rp_${Date.now()}`, password = "P1Roles891!", errors: string[] = [];
  try {
    const register = async (context: typeof manager, suffix: string) => {
      const username = `${prefix}_${suffix}`;
      const response = await context.request.post("/api/v1/auth/register", { data: { username, password, nickname: "P1角色验收" } });
      expect(response.status()).toBe(201);
      return { username, id: String((await response.json()).data.id) };
    };
    const actor = await register(manager, "manager"), subject = await register(target, "target");
    execFileSync("python", ["e2e/seed-role-permission.py", actor.id, subject.id, prefix], { windowsHide: true, stdio: "pipe" });
    const login = async (context: typeof manager, username: string) => {
      const response = await context.request.post("/api/v1/auth/login", { data: { username, password } });
      expect(response.status()).toBe(200); return (await response.json()).data.accessToken as string;
    };
    const managerToken = await login(manager, actor.username), oldToken = await login(target, subject.username);
    const page = await manager.newPage(), stale = await target.newPage(), otherTab = await target.newPage();
    [page, stale, otherTab].forEach(tab => tab.on("pageerror", error => errors.push(error.message)));
    await page.goto("/admin/users");
    await page.locator("#user-query").fill(subject.username);
    await page.getByRole("button", { name: "搜索", exact: true }).click();
    const row = page.getByRole("row").filter({ hasText: subject.username });
    await row.getByRole("button", { name: "角色设置", exact: true }).click();
    const dialog = page.getByRole("dialog", { name: "角色设置", exact: true });
    await expect(dialog.getByRole("checkbox", { name: "审核者（旧角色）", exact: true })).toBeDisabled();
    for (const label of ["贡献者", "内容运营者", "专业审核员", "社区治理员", "管理员"]) {
      await dialog.locator("label").filter({ hasText: new RegExp(`^${label}$`) }).click();
      await expect(dialog.getByRole("checkbox", { name: label, exact: true })).toBeChecked();
    }
    await dialog.getByRole("button", { name: "保存角色", exact: true }).click();
    await expect(dialog).not.toBeVisible();
    await page.locator("#user-role").selectOption("PROFESSIONAL_REVIEWER");
    await expect(page.getByText("共 1 位用户", { exact: true })).toBeVisible();
    const profile = await target.request.get("/api/v1/me", { headers: { Authorization: `Bearer ${oldToken}` } });
    const user = (await profile.json()).data;
    expect(user.roles).toHaveLength(6);
    expect(user.permissions).toContain("knowledge:review"); expect(user.permissions).not.toContain("community:moderate");
    const publicProfile = await manager.request.get(`/api/v1/users/${subject.id}/profile`, { headers: { Authorization: `Bearer ${managerToken}` } });
    expect((await publicProfile.json()).data.profile.roles).toEqual(["LEARNER", "CONTRIBUTOR"]);
    await otherTab.goto("/account?section=qualification");
    await expect(otherTab.locator(".qualification-card")).toContainText("内容运营者");
    await expect(otherTab.locator(".qualification-card")).toContainText("专业审核员");
    mkdirSync((process.env.E2E_EVIDENCE_ROOT || "../runtime/role-permission-p1"), { recursive: true });
    await otherTab.screenshot({ path: (process.env.E2E_EVIDENCE_ROOT || "../runtime/role-permission-p1") + "/qualification-desktop.png", fullPage: true });
    await otherTab.setViewportSize({ width: 390, height: 844 });
    expect(await otherTab.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await otherTab.screenshot({ path: (process.env.E2E_EVIDENCE_ROOT || "../runtime/role-permission-p1") + "/qualification-mobile.png", fullPage: true });
    // Open a role editor in the target's second session, then revoke its management role elsewhere.
    await stale.goto("/admin/users");
    await stale.locator("#user-query").fill(actor.username);
    await stale.getByRole("button", { name: "搜索", exact: true }).click();
    await stale.getByRole("row").filter({ hasText: actor.username }).getByRole("button", { name: "角色设置", exact: true }).click();
    const staleDialog = stale.getByRole("dialog", { name: "角色设置", exact: true });
    const revoke = await manager.request.put(`/api/v1/admin/users/${subject.id}/roles`, { headers: { Authorization: `Bearer ${managerToken}` }, data: { roles: ["LEARNER"] } });
    expect(revoke.status()).toBe(200);
    const refused = stale.waitForResponse(response => response.url().endsWith(`/admin/users/${actor.id}/roles`) && response.status() === 403);
    await staleDialog.getByRole("button", { name: "保存角色", exact: true }).click(); await refused;
    await expect(staleDialog).not.toBeVisible();
    expect((await target.request.get("/api/v1/admin/users", { headers: { Authorization: `Bearer ${oldToken}` } })).status()).toBe(403);
    await otherTab.reload();
    await expect(otherTab.locator(".qualification-card")).not.toContainText("内容运营者");
    await expect(otherTab.locator(".qualification-card")).toContainText("当前角色：学习者");
    expect(errors).toEqual([]);
  } finally { await Promise.allSettled([manager.close(), target.close()]); }
});
