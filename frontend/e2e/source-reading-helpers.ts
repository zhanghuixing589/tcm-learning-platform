import {
  expect,
  type Browser,
  type BrowserContext,
  type Page,
} from "@playwright/test";
import { execFileSync } from "node:child_process";
const readingReviewDomains = new WeakMap<BrowserContext, string>();
export async function createReadingActors(
  browser: Browser,
  context: BrowserContext,
  baseURL: string,
) {
  const suffix = Date.now(),
    password = "Reader123!Ab";
  const names = ["owner", "reviewer", "reader", "other", "technician"].map(
    (role) => `read_${role}_${suffix}`,
  );
  const ids: string[] = [];
  for (const username of names) {
    const response = await context.request.post("/api/v1/auth/register", {
      data: { username, password, nickname: username },
    });
    expect(response.status()).toBe(201);
    ids.push(String((await response.json()).data.id));
  }
  execFileSync(
    "python",
    ["e2e/seed-reading-manager.py", ids[4]!, String(suffix)],
    { windowsHide: true, stdio: "pipe" },
  );
  const reviewer = await browser.newContext({ baseURL }),
    reader = await browser.newContext({ baseURL }),
    other = await browser.newContext({ baseURL });
  const login = async (ctx: BrowserContext, name: string) => {
    const response = await ctx.request.post("/api/v1/auth/login", {
      data: { username: name, password },
    });
    expect(response.status()).toBe(200);
    return {
      Authorization: `Bearer ${(await response.json()).data.accessToken}`,
    };
  };
  const manager = await browser.newContext({ baseURL });
  const domainName = `ReadingFixture${suffix}`;
  try {
    const headers = await login(manager, names[4]!);
    for (const [id, roles] of [[ids[0]!, ["CONTRIBUTOR"]], [ids[3]!, ["CONTRIBUTOR"]], [ids[1]!, ["PROFESSIONAL_REVIEWER"]]] as const) {
      expect((await manager.request.put(`/api/v1/admin/users/${id}/roles`, { headers, data: { roles } })).status()).toBe(200);
    }
    const domain = await manager.request.post("/api/v1/admin/professional/domains", {
      headers, data: { code: `reading-${suffix}`, name: domainName, keywords: [], active: true },
    });
    expect(domain.status()).toBe(201);
    const domainId = String((await domain.json()).data.id);
    for (const operation of ["SOURCE_ADMISSION", "KNOWLEDGE_REVIEW"]) {
      const grant = await manager.request.post("/api/v1/admin/professional/authorizations", {
        headers, data: { userId: ids[1], domainId, operation, startsAt: new Date(Date.now() - 60000).toISOString(), expiresAt: new Date(Date.now() + 3600000).toISOString(), status: "ACTIVE", evidence: "Synthetic reading acceptance scope only", reason: "Current-run isolated fixture" },
      });
      expect(grant.status()).toBe(201);
    }
    readingReviewDomains.set(reviewer, domainName);
  } finally { await manager.close(); }
  const ownerHeaders = await login(context, names[0]!),
    reviewerHeaders = await login(reviewer, names[1]!),
    readerHeaders = await login(reader, names[2]!),
    otherHeaders = await login(other, names[3]!);
  return {
    suffix,
    ids,
    names,
    ownerHeaders,
    reviewerHeaders,
    readerHeaders,
    otherHeaders,
    reviewer,
    reader,
    other,
  };
}
export async function uploadWizard(
  page: Page,
  file: string | { name: string; mimeType: string; buffer: Buffer },
  title: string,
  publicReading = false,
  publicDownload = false,
) {
  await page.goto("/contribute/sources/new");
  await page.getByLabel("选择资料文件", { exact: true }).setInputFiles(file);
  await expect(page.getByLabel("书目标题", { exact: true })).toBeVisible();
  await expect(
    page.getByRole("button", { name: "下一步：授权与确认", exact: true }),
  ).toBeEnabled();
  await page.getByLabel("书目标题", { exact: true }).fill(title);
  await page
    .getByRole("button", { name: "下一步：授权与确认", exact: true })
    .click();
  await page
    .getByRole("combobox", { name: "许可类型", exact: true })
    .selectOption(publicReading ? "PUBLIC_DOMAIN" : "AUTHORIZED");
  await page
    .getByLabel("版权或授权依据", { exact: true })
    .fill(
      publicReading?"Synthetic acceptance fixture; no real textbook license is inferred.":"User-supplied file authorized for private processing acceptance only; public rights are not inferred.",
    );
  await page
    .getByLabel("授权范围", { exact: true })
    .fill(
      publicReading
        ? "Fixture may be publicly read and cited for testing."
        : "Private processing acceptance only; no public distribution.",
    );
  await page
    .getByLabel("公开阅读全文", { exact: true })
    .setChecked(publicReading);
  await page
    .getByLabel("公开下载原文件", { exact: true })
    .setChecked(publicDownload);
  await page.getByLabel("展示引文", { exact: true }).setChecked(publicReading);
  await page.getByRole("button", { name: "确认并解析", exact: true }).click();
  await expect(page).toHaveURL(/\/sources\/\d+$/);
  return page.url().split("/").at(-1)!;
}
export async function waitReading(
  context: BrowserContext,
  headers: Record<string, string>,
  id: string,
) {
  await expect
    .poll(
      async () => {
        const response = await context.request.get(
          `/api/v1/source-documents/${id}`,
          { headers },
        );
        expect(response.status()).toBe(200);
        return (await response.json()).data.readingEditionId;
      },
      { timeout: 120000 },
    )
    .toBeTruthy();
  const response = await context.request.get(
    `/api/v1/source-documents/${id}/reader`,
    { headers },
  );
  expect(response.status()).toBe(200);
  return (await response.json()).data;
}
export async function approveByTitle(
  ctx: BrowserContext,
  title: string,
  source = false,
) {
  const page = await ctx.newPage();
  await page.goto("/reviews");
  await page.getByRole("link", { name: title, exact: true }).click();
  const domainName = readingReviewDomains.get(ctx);
  if (!domainName) throw new Error("Reading review requires this run's explicit synthetic scope");
  await page.getByRole("group", { name: "确认涉及领域", exact: true }).getByLabel(domainName, { exact: true }).check();
  await page.getByLabel("归类依据", { exact: true }).fill("Synthetic frozen reading content checked within this run's explicit domain");
  await page.getByRole("button", { name: "确认专业主题", exact: true }).click();
  await page.getByRole("button", { name: "领取审核任务", exact: true }).click();
  if (source) {
    const use = page.getByRole("combobox", { name: "批准用途", exact: true });
    await expect(use).toBeVisible();
    await use.selectOption("TEXT_CITABLE");
    await expect(page.getByRole("group", { name: "批准的可靠文字单元", exact: true })).toBeVisible();
    for (const box of await page.locator("form input[type=checkbox]:enabled").all())
      await box.check();
  }
  await page
    .getByLabel("审核意见（必填）", { exact: true })
    .fill(
      "Synthetic fixture checked against canonical source and approved scope.",
    );
  await page.getByRole("button", { name: "确认审核结论", exact: true }).click();
  await expect(
    page.getByRole("status").filter({ hasText: "审核已通过" }),
  ).toBeVisible();
  await page.close();
}
