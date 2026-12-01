import { test, expect, type Locator } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";

test.use({ trace: "off" });
test("an isolated account avatar updates header/sidebar/preview immediately and the profile stays compact", async ({ page, context, baseURL }) => {
  test.setTimeout(120000);
  expect(["127.0.0.1", "localhost"]).toContain(new URL(baseURL!).hostname);
  const username = `avsync_${Date.now()}`, password = "Avatar891!";
  const created = await context.request.post("/api/v1/auth/register", { data: { username, password, nickname: "头像同步验收" } });
  const registered = await created.json();
  expect(created.status(), registered.message).toBe(201);
  const owner = String(registered.data.id);
  expect((await context.request.post("/api/v1/auth/login", { data: { username, password } })).status()).toBe(200);
  const errors: string[] = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto("/account?section=profile");
  await expect(page.getByRole("button", { name: "保存资料", exact: true })).toBeVisible();
  const surfaces = [".account-menu-toggle .user-avatar img", ".account-private-identity .user-avatar img", ".settings-avatar .user-avatar img"];
  async function expectColor(image: Locator, color: "red" | "blue") {
    await expect(image).toBeVisible();
    await expect.poll(() => image.evaluate((element: HTMLImageElement) => {
      if (!element.complete || !element.naturalWidth) return "loading";
      const canvas = document.createElement("canvas"); canvas.width = canvas.height = 1;
      const ctx = canvas.getContext("2d")!; ctx.drawImage(element, 0, 0, 1, 1);
      const pixel = ctx.getImageData(0, 0, 1, 1).data;
      return pixel[0]! > pixel[2]! ? "red" : "blue";
    })).toBe(color);
  }
  for (const [name, fill] of [["red", "#d53a30"], ["blue", "#2c7acb"]] as const) {
    const data = await page.evaluate(color => { const canvas = document.createElement("canvas"); canvas.width = canvas.height = 48; const ctx = canvas.getContext("2d")!; ctx.fillStyle = color; ctx.fillRect(0, 0, 48, 48); return canvas.toDataURL("image/png").split(",")[1]!; }, fill);
    const saved = page.waitForResponse(r => r.url().endsWith("/api/v1/me/avatar") && r.request().method() === "POST");
    await page.locator('input[type="file"]').setInputFiles({ name: `${name}.png`, mimeType: "image/png", buffer: Buffer.from(data, "base64") });
    expect((await saved).ok()).toBe(true);
    await expect(page.getByRole("status").filter({ hasText: "头像已更新" })).toBeVisible();
    for (const selector of surfaces) await expectColor(page.locator(selector), name);
  }
  await page.getByRole("tab", { name: "我的收藏", exact: true }).click();
  await expectColor(page.locator(surfaces[1]!), "blue");
  await page.reload();
  await expectColor(page.locator(surfaces[1]!), "blue");
  await page.getByRole("link", { name: "查看我的主页", exact: false }).click();
  await expect(page).toHaveURL(new RegExp(`/users/${owner}$`));
  await expectColor(page.locator(".profile-identity > .user-avatar img"), "blue");
  const masthead = await page.locator(".public-profile-masthead").boundingBox();
  expect(masthead!.height).toBeLessThan(245);
  await expect(page.locator(".public-author-rail .rail-section")).toHaveCount(1);
  mkdirSync("../runtime/avatar-profile-polish", { recursive: true });
  await page.screenshot({ path: "../runtime/avatar-profile-polish/own-desktop.png", fullPage: false });
  const widths = [];
  for (const width of [1440, 1024, 768, 390, 320]) {
    await page.setViewportSize({ width, height: 1000 });
    const dimensions = await page.evaluate(() => ({ width: innerWidth, scroll: document.documentElement.scrollWidth, client: document.documentElement.clientWidth }));
    expect(dimensions.scroll).toBeLessThanOrEqual(dimensions.client); widths.push(dimensions);
    const description = await page.locator(".profile-description").boundingBox();
    if (width === 390) { expect(description!.width).toBeGreaterThan(200); await page.screenshot({ path: "../runtime/avatar-profile-polish/own-mobile.png", fullPage: false }); }
  }
  expect(errors).toEqual([]);
  writeFileSync("../runtime/avatar-profile-polish/avatar-summary.json", JSON.stringify({ syntheticOwnerId: owner, uploads: 2, checkedSurfaces: 3, sameUrlRefresh: "pixel colors verified", desktopMastheadHeight: masthead!.height, widths, pageErrors: errors, existingAccountsChanged: false }, null, 2));
});
