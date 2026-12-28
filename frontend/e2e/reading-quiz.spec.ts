import { expect, test } from "@playwright/test";

for (const width of [1366, 390]) {
  test(
    "reading quiz, submission and independent review at " + width,
    async ({ page }) => {
      await page.setViewportSize({ width, height: 850 });
      const user = {
        id: "1",
        username: "fixture",
        nickname: "阅读者",
        status: "ACTIVE",
        roles: ["CONTRIBUTOR", "PROFESSIONAL_REVIEWER"],
        permissions: ["knowledge:submit", "knowledge:review"],
      };
      const knowledge = {
        id: "11",
        revisionId: "12",
        type: "CONCEPT",
        canonicalName: "阅读样例",
        title: "阅读样例",
        body: "原文提到甲与乙。",
        versionNo: 1,
        visibilityStatus: "PUBLISHED",
        revisionState: "APPROVED",
        ownerId: "2",
        aliases: [],
        evidence: [],
        ingredients: [],
        relations: [],
      };
      const prompt = {
        stem: "原文提到了什么？",
        type: "MULTIPLE",
        options: ["甲", "乙", "丙"],
      };
      const solution = { correct: ["A", "B"], explanation: "文中提到甲与乙。" };
      const attempt = {
        id: "31",
        title: knowledge.title,
        resourceId: "11",
        revisionId: "12",
        total: 1,
        score: null,
        active: true,
        items: [{ id: "32", ...prompt }],
      };
      const result = {
        ...attempt,
        score: 0,
        submittedAt: "2026-12-28T00:00:00Z",
        items: [{ ...attempt.items[0], selected: ["A"], ...solution }],
      };
      let reviewed = false,
        posted = false;
      await page.route("**/api/v1/**", async (route) => {
        const request = route.request(),
          url = new URL(request.url()),
          path = url.pathname.slice(7);
        let data: unknown = { items: [], total: 0 };
        if (path === "/auth/refresh")
          data = { user, accessToken: "synthetic", expiresIn: 600 };
        if (path === "/me") data = user;
        if (path === "/knowledge/11") data = knowledge;
        if (path === "/learning/available/12") data = { count: 1 };
        if (path === "/learning/attempts")
          data = request.postDataJSON().retryOf
            ? { ...attempt, id: "33", retryOf: "31" }
            : attempt;
        if (path === "/learning/attempts/31/submit") {
          expect(request.postDataJSON().answers).toEqual({ "32": ["A"] });
          data = result;
        }
        if (path === "/learning/history") data = [result];
        if (path === "/learning/attempts/31") data = result;
        if (path === "/learning/questions") {
          if (request.method() === "POST") {
            expect(request.postDataJSON()).toMatchObject({
              revisionId: "12",
              type: "TRUE_FALSE",
              correct: ["A"],
            });
            posted = true;
            data = { id: "40" };
          } else
            data =
              url.searchParams.get("queue") === "review" && !reviewed
                ? [
                    {
                      id: "41",
                      title: knowledge.title,
                      resourceId: "11",
                      revisionId: "12",
                      prompt,
                      solution,
                      status: "IN_REVIEW",
                    },
                  ]
                : [];
        }
        if (path === "/learning/questions/41/decision")
          reviewed = request.postDataJSON().approve;
        await route.fulfill({ json: { code: "OK", data } });
      });
      await page.goto("/knowledge/11");
      await page.getByText("自测 1 题").click();
      await expect(page.getByText(solution.explanation)).toHaveCount(0);
      await page.locator(".reading-quiz input").first().check();
      await page.getByText("提交并看解析").click();
      await expect(page.getByText(solution.explanation)).toBeVisible();
      await page.getByRole("button", { name: "错题再练" }).click();
      await expect(
        page.locator(".reading-quiz input").first(),
      ).not.toBeChecked();
      await page.getByText("为本条出题").click();
      await page.locator(".rq-space select").selectOption("TRUE_FALSE");
      await page.getByLabel("题干").fill("原文提到甲吗？");
      await page.getByLabel("正确答案 A").check();
      await page.getByLabel("解析", { exact: true }).fill("见原文。");
      await expect
        .poll(() => page.evaluate(() => document.documentElement.scrollWidth))
        .toBeLessThanOrEqual(width);
      await page.getByText("提交审核", { exact: true }).click();
      await expect(page.getByText(/题目已独立提交/)).toBeVisible();
      expect(posted).toBeTruthy();
      await page.getByText("题目审核", { exact: true }).click();
      await page.getByLabel("审核意见").fill("已核对");
      await page.getByRole("button", { name: "通过", exact: true }).click();
      await expect(page.getByText("审核意见已保存")).toBeVisible();
      expect(reviewed).toBeTruthy();
      await page.getByText("我的记录", { exact: true }).click();
      await page.getByText("查看解析与再练").click();
      await expect(page.getByText(solution.explanation)).toBeVisible();
      await page.getByText("回到原文", { exact: true }).click();
      await expect(page).toHaveURL(/knowledge\/11$/);
    },
  );
}
