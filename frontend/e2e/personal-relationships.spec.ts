import { test, expect, type BrowserContext } from "@playwright/test";
import { mkdirSync } from "node:fs";

test("three people can explore public relationships, follow back and keep private records private", async ({ browser, baseURL }) => {
  test.setTimeout(120000);
  const contexts: BrowserContext[] = [];
  const suffix = Date.now();
  async function member(code: string, nickname: string) {
    const context = await browser.newContext({ baseURL });
    contexts.push(context);
    const data = { username: `relation_${code}_${suffix}`, password: "Relation891!", nickname };
    expect((await context.request.post("/api/v1/auth/register", { data })).status()).toBe(201);
    const response = await context.request.post("/api/v1/auth/login", { data: { username: data.username, password: data.password } });
    expect(response.status()).toBe(200);
    const auth = (await response.json()).data;
    return { context, id: String(auth.user.id), headers: { Authorization: `Bearer ${auth.accessToken}` } };
  }
  try {
    const owner = await member("owner", "知行本草"), viewer = await member("viewer", "林间读者"), person = await member("person", "青禾笔记");
    for (const [from, to] of [[owner, person], [person, owner], [person, viewer]]) {
      expect((await from.context.request.put(`/api/v1/users/${to.id}/follow`, { headers: from.headers })).status()).toBe(200);
    }
    const page = await viewer.context.newPage();
    const errors: string[] = [];
    page.on("pageerror", error => errors.push(error.message));
    await page.setViewportSize({ width: 1440, height: 1000 });
    await page.goto(`/users/${owner.id}`);
    await expect(page.getByRole("heading", { name: "知行本草", exact: true })).toBeVisible();
    await page.getByRole("button", { name: "关注 知行本草", exact: true }).click();
    await expect(page.getByRole("button", { name: "取消关注 知行本草", exact: true })).toHaveText("已关注");
    await page.getByRole("link", { name: "2 粉丝", exact: true }).click();
    await expect(page.getByRole("heading", { name: "知行本草的粉丝", exact: true })).toBeVisible();
    const row = page.locator(".people-list li").filter({ hasText: "青禾笔记" });
    await row.getByRole("button", { name: "回关 青禾笔记", exact: true }).click();
    await expect(row.getByRole("button", { name: "取消关注 青禾笔记", exact: true })).toHaveText("互相关注");
    const self = page.locator(".people-list li").filter({ hasText: "林间读者" });
    await expect(self.getByRole("button")).toHaveCount(0);
    await expect(self.getByText("我", { exact: true })).toBeVisible();
    mkdirSync("../runtime/relationships-browser", { recursive: true });
    await page.screenshot({ path: "../runtime/relationships-browser/public-followers-desktop.png", fullPage: true });
    await row.getByRole("button", { name: "取消关注 青禾笔记", exact: true }).click();
    await expect(row.getByRole("button", { name: "回关 青禾笔记", exact: true })).toBeVisible();
    await page.getByRole("link", { name: "关注", exact: true }).click();
    await expect(page.getByRole("heading", { name: "知行本草的关注", exact: true })).toBeVisible();
    await page.getByLabel("搜索用户昵称", { exact: true }).fill("不存在的用户");
    await page.getByRole("button", { name: "搜索用户", exact: true }).click();
    await expect(page.getByText("没有找到匹配的用户", { exact: true })).toBeVisible();
    await page.getByRole("button", { name: "清除搜索", exact: true }).click();
    await page.getByRole("link", { name: "青禾笔记", exact: false }).filter({ has: page.locator("strong") }).click();
    await expect(page.getByRole("heading", { name: "青禾笔记", exact: true })).toBeVisible();
    await page.getByRole("button", { name: "回关 青禾笔记", exact: true }).click();
    await expect(page.getByRole("button", { name: "取消关注 青禾笔记", exact: true })).toHaveText("互相关注");
    const following = await viewer.context.request.get("/api/v1/me/following", { headers: viewer.headers });
    expect((await following.json()).data.total).toBe(2);
    for (const kind of ["bookmarks", "history", "likes"]) {
      expect((await viewer.context.request.get(`/api/v1/users/${owner.id}/${kind}`, { headers: viewer.headers })).status()).toBe(404);
    }
    const guest = await browser.newContext({ baseURL });
    contexts.push(guest);
    expect((await guest.request.get(`/api/v1/users/${owner.id}/followers`)).status()).toBe(401);
    await page.goto("/account");
    await expect(page.getByRole("tab", { name: "我的收藏", exact: true })).toBeVisible();
    mkdirSync("../runtime/relationships-browser", { recursive: true });
    await page.screenshot({ path: "../runtime/relationships-browser/account-desktop.png", fullPage: true });
    await page.getByRole("link", { name: "查看我的主页", exact: false }).click();
    await page.getByRole("link", { name: "2 关注", exact: true }).click();
    await expect(page.getByRole("heading", { name: "林间读者的关注", exact: true })).toBeVisible();
    await expect(page.locator(".people-list li")).toHaveCount(2);
    // A failed write retains the previous relationship and offers the same action again.
    await page.route(`**/api/v1/users/${person.id}/follow`, route => route.fulfill({ status: 503, contentType: "application/json", body: JSON.stringify({ code: "UPSTREAM_UNAVAILABLE", message: "暂时无法更新关注", data: null }) }));
    const ownRow = page.locator(".people-list li").filter({ hasText: "青禾笔记" });
    await ownRow.getByRole("button", { name: "取消关注 青禾笔记", exact: true }).click();
    await expect(ownRow.getByRole("alert")).toBeVisible();
    await expect(ownRow.getByRole("button")).toHaveText("互相关注");
    await page.unroute(`**/api/v1/users/${person.id}/follow`);
    for (const width of [390, 768, 1440]) {
      await page.setViewportSize({ width, height: 950 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    }
    await page.setViewportSize({ width: 390, height: 950 });
    await page.screenshot({ path: "../runtime/relationships-browser/following-error-mobile.png", fullPage: true });
    await ownRow.getByRole("button", { name: "取消关注 青禾笔记", exact: true }).click();
    await expect(page.locator(".people-list li")).toHaveCount(1);
    await expect(page.getByRole("link", { name: "1 关注", exact: true })).toBeVisible();
    await page.screenshot({ path: "../runtime/relationships-browser/following-mobile.png", fullPage: true });
    expect(errors).toEqual([]);
  } finally {
    await Promise.all(contexts.map(context => context.close()));
  }
});
