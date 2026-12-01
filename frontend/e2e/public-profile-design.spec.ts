import { test, expect } from "@playwright/test";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";

test.use({ trace: "off", actionTimeout: 15000 });
test.skip(!existsSync("../runtime/manual-test-accounts.json"), "Requires local manual test accounts.");

test("public author page uses real filters, relationships and responsive layout while private account stays unchanged", async ({ browser, baseURL }) => {
  test.setTimeout(180000);
  expect(["127.0.0.1", "localhost"]).toContain(new URL(baseURL!).hostname);
  const accounts = JSON.parse(readFileSync("../runtime/manual-test-accounts.json", "utf8").replace(/^\uFEFF/, ""));
  const account = accounts.find((a: any) => a.username === "demo_learner" || a.role === "LEARNER");
  expect(account).toBeTruthy();
  const context = await browser.newContext({ baseURL, viewport: { width: 1440, height: 1000 } });
  const output = "../runtime/public-profile-design";
  mkdirSync(output, { recursive: true });
  try {
    const login = await context.request.post("/api/v1/auth/login", { data: { username: account.username, password: account.password } });
    expect(login.ok()).toBe(true);
    const auth = (await login.json()).data;
    const headers = { Authorization: `Bearer ${auth.accessToken}` };
    const feed = await context.request.get("/api/v1/posts", { headers, params: { pageSize: 50 } });
    expect(feed.ok()).toBe(true);
    const owners = [...new Set<string>((await feed.json()).data.items.map((p: any) => String(p.owner.id)))].filter(id => id !== String(auth.user.id));
    expect(owners.length).toBeGreaterThan(0);
    let owner = owners[0]!, largest = -1;
    for (const id of owners.slice(0, 8)) {
      const response = await context.request.get(`/api/v1/users/${id}/publications`, { headers, params: { pageSize: 20 } });
      expect(response.ok()).toBe(true);
      const { total } = (await response.json()).data;
      if (total > largest) { owner = id; largest = total; }
    }
    const page = await context.newPage(), errors: string[] = [];
    page.on("pageerror", error => errors.push(error.message));
    await page.goto(`/users/${owner}`, { waitUntil: "domcontentloaded" });
    await expect(page.locator(".profile-hero")).toHaveAttribute("aria-busy", "false");
    await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
    await expect(page.locator(".public-sharing-entry").first()).toBeVisible();
    await expect(page.getByRole("complementary", { name: "关于作者" })).toBeVisible();
    await expect(page.locator(".profile-hero .follow-button")).toBeVisible();
    await expect(page.locator('a[href="/account/settings"]')).toHaveCount(0);
    await expect(page.getByRole("navigation", { name: "公开内容类型" }).getByRole("link", { name: "全部分享", exact: true })).toHaveAttribute("aria-current", "page");
    const landscape = await context.request.get("/images/profile-landscape.svg");
    expect(landscape.ok()).toBe(true);
    expect(landscape.headers()["content-type"]).toContain("svg");
    expect((await landscape.text()).startsWith("<svg")).toBe(true);
    const types = page.getByRole("navigation", { name: "公开内容类型" });
    await types.getByRole("link", { name: "视频", exact: true }).click();
    await expect(page).toHaveURL(/type=VIDEO$/);
    await expect(page.getByRole("heading", { name: "视频内容暂未开放", exact: true })).toBeVisible();
    await expect(page.getByRole("searchbox", { name: "搜索公开发表", exact: true })).toHaveCount(0);
    await page.reload({ waitUntil: "domcontentloaded" });
    await expect(types.getByRole("link", { name: "视频", exact: true })).toHaveAttribute("aria-current", "page");
    await expect(page.getByRole("heading", { name: "视频内容暂未开放", exact: true })).toBeVisible();
    let searchType = "", searchLabel = "";
    for (const [type, label] of [["ARTICLE", "文章"], ["POST", "讨论"]]) {
      const response = page.waitForResponse(r => r.url().includes(`/users/${owner}/publications?`) && new URL(r.url()).searchParams.get("type") === type);
      await types.getByRole("link", { name: label, exact: true }).click();
      const result = (await (await response).json()).data;
      expect(result.items.every((i: any) => i.resourceType === type)).toBe(true);
      if (result.items.length) { searchType = type!; searchLabel = label!; }
      await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
      await expect(page).toHaveURL(new RegExp(`type=${type}`));
    }
    expect(searchType).not.toBe("");
    await types.getByRole("link", { name: searchLabel, exact: true }).click();
    const title = await page.locator(".public-sharing-entry h3").first().innerText();
    const searchTerm = title.slice(0, 5);
    await page.getByRole("searchbox", { name: "搜索公开发表", exact: true }).fill(`  ${searchTerm}  `);
    await page.getByRole("button", { name: "搜索公开发表", exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`type=${searchType}.*q=`));
    await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
    expect(new URL(page.url()).searchParams.get("q")).toBe(searchTerm);
    await page.reload({ waitUntil: "domcontentloaded" });
    await expect(page.getByRole("searchbox", { name: "搜索公开发表", exact: true })).toHaveValue(searchTerm);
    await expect(types.getByRole("link", { name: searchLabel, exact: true })).toHaveAttribute("aria-current", "page");
    await page.getByRole("searchbox", { name: "搜索公开发表", exact: true }).fill("不存在的验收关键词_873151");
    await page.getByRole("button", { name: "搜索公开发表", exact: true }).click();
    await expect(page.getByRole("heading", { name: "没有找到匹配的内容", exact: true })).toBeVisible();
    await page.getByRole("button", { name: "清除搜索", exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`/users/${owner}\\?type=${searchType}$`));
    await types.getByRole("link", { name: "全部分享", exact: true }).click();
    await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
    let paginationChecked = false;
    if (largest > 20) {
      await page.getByLabel("第 2 页", { exact: true }).click();
      await expect(page).toHaveURL(/page=2/);
      await page.reload({ waitUntil: "domcontentloaded" });
      await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
      await expect(page.locator(".public-sharing-entry").first()).toBeVisible();
      await types.getByRole("link", { name: "全部分享", exact: true }).click();
      paginationChecked = true;
    }
    const desktopHero = await page.locator(".profile-hero").boundingBox();
    const privateAvatar = await page.locator(".profile-identity > .user-avatar").boundingBox();
    expect(privateAvatar!.y).toBeLessThan(desktopHero!.y);
    const viewportChecks = [];
    for (const width of [1440, 1024, 768, 450, 390, 360, 320]) {
      await page.setViewportSize({ width, height: 1000 });
      await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
      const layout = await page.evaluate(() => ({ viewport: innerWidth, scroll: document.documentElement.scrollWidth, client: document.documentElement.clientWidth }));
      expect(layout.scroll).toBeLessThanOrEqual(layout.client);
      const hero = await page.locator(".profile-hero").boundingBox();
      const follow = await page.locator(".public-contact-actions .follow-button").boundingBox();
      const message = await page.locator(".public-message-button").boundingBox();
      expect(follow!.x).toBeGreaterThanOrEqual(hero!.x);
      expect(message!.x + message!.width).toBeLessThanOrEqual(hero!.x + hero!.width);
      await expect(page.getByRole("button", { name: "私信", exact: true })).toBeDisabled();
      if (width < 768) {
        expect(Math.abs(follow!.width - message!.width)).toBeLessThanOrEqual(1);
        expect(Math.abs(follow!.y - message!.y)).toBeLessThanOrEqual(1);
      }
      if (width === 390) {
        const description = await page.locator(".profile-description").boundingBox();
        expect(description!.width).toBeGreaterThanOrEqual(200);
      }
      viewportChecks.push(layout);
      if (width === 1440 || width === 390) await page.screenshot({ path: `${output}/profile-${width === 1440 ? "desktop" : "mobile"}.png`, fullPage: false });
    }
    await page.locator('a.profile-stat[href*="section=followers"]').click();
    await expect(page.locator(".relationship-panel")).toHaveAttribute("aria-busy", "false");
    await expect(page.getByRole("complementary", { name: "关于作者" })).toBeVisible();
    await page.locator(".relationship-panel").getByRole("link", { name: "返回主页", exact: true }).click();
    await expect(types.getByRole("link", { name: "全部分享", exact: true })).toHaveAttribute("aria-current", "page");
    await page.goto(`/users/${auth.user.id}`, { waitUntil: "domcontentloaded" });
    await expect(page.getByRole("link", { name: "编辑资料", exact: true })).toBeVisible();
    await expect(page.locator(".profile-hero .follow-button")).toHaveCount(0);
    await page.getByRole("link", { name: "编辑资料", exact: true }).click();
    await expect(page).toHaveURL(/\/account\?section=profile$/);
    await page.goto(`/users/${auth.user.id}`, { waitUntil: "domcontentloaded" });
    await page.getByRole("link", { name: "管理我的内容", exact: true }).click();
    await expect(page.getByRole("tab", { name: "我的发表", exact: true })).toHaveAttribute("aria-selected", "true");
    expect(await page.locator(".public-profile-cover").count()).toBe(0);
    await expect(page.locator(".profile-stats")).toHaveCount(0);
    await page.getByRole("tab", { name: "我的收藏", exact: true }).click();
    await expect(page).toHaveURL(/\/account$/);
    await page.goto(`/users/${owner}`, { waitUntil: "domcontentloaded" });
    await page.setViewportSize({ width: 1440, height: 1000 });
    await expect(page.locator(".public-content")).toHaveAttribute("aria-busy", "false");
    expect(errors).toEqual([]);
    writeFileSync(`${output}/browser-summary.json`, JSON.stringify({ ownerId: owner, publicTotal: largest, paginationChecked, viewportChecks, pageErrors: errors, mutations: "none; read-only existing data", checks: ["type", "search", "empty/reset", "reload", "relationships", "self editing", "private account tabs", "scoped CSS"] }, null, 2));
  } finally { await context.close(); }
});
