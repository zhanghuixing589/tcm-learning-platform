import { expect, test } from "@playwright/test";

for (const width of [1366, 390]) {
  test("technical jobs at " + width, async ({ page }) => {
    await page.setViewportSize({ width, height: 850 });
    const user = { id: "1", username: "fixture", nickname: "验收管理员", status: "ACTIVE",
      roles: ["ADMIN"], permissions: ["system:job:manage"], bio: null, createdAt: "2026-12-15" };
    const item = { id: "91", jobType: "VECTOR_INDEX", status: "SUCCEEDED", createdAt: "2026-12-15",
      attemptCount: 1, serviceMessage: "本通道已完成", indexProgress: { targetState: "BUILDING", vectorReady: true, graphReady: false } };
    await page.route("**/api/v1/**", async route => {
      const url = new URL(route.request().url());
      const data = url.pathname.endsWith("/auth/refresh") ? { user, accessToken: "synthetic", expiresIn: 600 }
        : url.pathname.endsWith("/admin/jobs") ? { items: [item, { ...item, id: "92", jobType: "GRAPH_SYNC",
          status: "DEAD", serviceMessage: "本次调度已结束", retryEligible: true }], total: 2, page: 1, pageSize: 20 }
        : url.pathname.endsWith("/me") ? user : { items: [], total: 0 };
      await route.fulfill({ json: { code: "OK", data } });
    });
    await page.goto("/admin/jobs");
    await expect(page.getByRole("heading", { name: "技术任务", exact: true })).toBeVisible();
    await expect(page.getByText(/向量已完成.*图谱待完成/).first()).toBeVisible();
    await expect(page.getByRole("button", { name: "重试任务" })).toHaveCount(1);
    await expect(page.locator(".stage-list")).not.toContainText("双路就绪");
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width + 1);
  });
}
