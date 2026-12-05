import { test, expect, type BrowserContext } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';

test.use({ launchOptions: { args: ['--disable-features=CalculateNativeWinOcclusion', '--disable-background-timer-throttling', '--disable-renderer-backgrounding'] } });
test('P3 private science processes its own original, retains isolated versions and does not enter the catalog', async ({ browser, baseURL }) => {
  test.setTimeout(180000);
  const manager = await browser.newContext({ baseURL }), owner = await browser.newContext({ baseURL });
  const prefix = `rp_${Date.now()}`, password = 'P3Read891!';
  const register = async (ctx: BrowserContext, suffix: string) => {
    const username = `${prefix}_${suffix}`;
    const response = await ctx.request.post('/api/v1/auth/register', { data: { username, password, nickname: 'P3合成验收' } });
    expect(response.status()).toBe(201); return { id: String((await response.json()).data.id), username };
  };
  const login = async (ctx: BrowserContext, username: string) => {
    const response = await ctx.request.post('/api/v1/auth/login', { data: { username, password } });
    expect(response.status()).toBe(200); return { Authorization: `Bearer ${(await response.json()).data.accessToken}` };
  };
  try {
    const a = await register(manager, 'manager'), o = await register(owner, 'target');
    execFileSync('python', ['e2e/seed-role-permission.py', a.id, o.id, prefix], { windowsHide: true, stdio: 'pipe' });
    const admin = await login(manager, a.username);
    expect((await manager.request.put(`/api/v1/admin/users/${o.id}/roles`, { headers: admin, data: { roles: ['CONTRIBUTOR'] } })).status()).toBe(200);
    const headers = await login(owner, o.username);
    const text = `P3独立科普原文 ${prefix}\n科普阅读用途与公共知识来源分开。`, bytes = Buffer.from(text);
    const upload = await owner.request.post('/api/v1/science/files', { headers, multipart: { file: { name: 'science.txt', mimeType: 'text/plain', buffer: bytes } } });
    expect(upload.status()).toBe(200); const file = (await upload.json()).data;
    expect(file.sha256).toBe(createHash('sha256').update(bytes).digest('hex'));
    const input = { fileId: file.id, title: prefix, rights: { licenseType: 'AUTHORIZED', copyrightSource: 'Synthetic fixture', authorizationScope: 'Science reading only', publicReadingAllowed: true, publicDownloadAllowed: true } };
    const created = await owner.request.post('/api/v1/science/resources', { headers, data: input });
    expect(created.status()).toBe(200); const resource = (await created.json()).data, path = `/api/v1/science/resources/${resource.id}`;
    const process = await owner.request.post(`${path}/process`, { headers });expect(process.status()).toBe(200);const job = (await process.json()).data;
    expect((await (await owner.request.post(`${path}/process`, { headers })).json()).data.productId).toBe(job.productId);
    await expect.poll(async () => (await (await owner.request.get(path, { headers })).json()).data.processingState, { timeout: 90000 }).toBe('SUCCEEDED');
    const response = await owner.request.get(`${path}/reader`, { headers });expect(response.status()).toBe(200);const reading = (await response.json()).data;
    const unit = reading.units[0];const content = await owner.request.get(`${path}/reader/units/${unit.id}`, { headers });expect(content.status()).toBe(200);const block = (await content.json()).data.blocks[0];
    expect(block.text).toContain(prefix);
    const progress = { editionId: reading.edition.id, unitId: unit.id, blockId: block.id, offset: 2, readingMode: unit.availableReadingModes[0], fontSize: 20 };
    expect((await owner.request.put(`${path}/reading-progress`, { headers, data: progress })).status()).toBe(200);
    expect((await owner.request.put(`${path}/reading-progress`, { headers, data: progress })).status()).toBe(409);
    const download = await owner.request.get(`${path}/file`, { headers });expect(download.status()).toBe(200);expect(await download.body()).toEqual(bytes);
    for (const suffix of ['', '/reader', '/file', `/reader/units/${unit.id}`, '/reading-progress']) expect((await manager.request.get(path + suffix, { headers: admin })).status()).toBe(404);
    expect((await owner.request.post(`${path}/submit`, { headers })).status()).toBe(400);expect((await owner.request.post(`${path}/publish`, { headers, data: {revisionId: resource.revisionId,lockVersion:resource.lockVersion} })).status()).toBe(403);
    const next = await owner.request.post(`${path}/revisions`, { headers, data: { ...input, title: prefix + ' revision 2', expectedRevisionId: resource.revisionId } });expect(next.status()).toBe(200);const revision = (await next.json()).data;
    expect(revision.revisionId).not.toBe(resource.revisionId);expect(revision.reviewState).toBe('DRAFT');expect(revision.publicationState).toBe('DRAFT');
    const reuse = await owner.request.post(`${path}/process`, { headers });expect(reuse.status()).toBe(200);expect((await reuse.json()).data).toMatchObject({ productId: job.productId, jobId: null, status: 'SUCCEEDED' });
    const current = (await (await owner.request.get(`${path}/reader`, { headers })).json()).data;expect(current.progress).toBeNull();expect(current.edition.id).toBe(reading.edition.id);
    expect((await (await owner.request.get(`${path}/reading-progress?revisionId=${resource.revisionId}`, { headers })).json()).data.offset).toBe(2);
    const sources = await owner.request.get('/api/v1/source-documents', { headers, params: { q: prefix } });expect(sources.status()).toBe(200);expect((await sources.json()).data.total).toBe(0);
    const page = await owner.newPage();const errors: string[] = [];page.on('pageerror', error => errors.push(error.message));await page.bringToFront();
    await page.goto(`/science?q=${prefix}`, { waitUntil: 'domcontentloaded' });await expect(page.getByRole('heading', { name: '科普中心', exact: true, level: 1 })).toBeVisible();
    await expect(page.getByRole('heading', { name: '没有找到匹配的资料', exact: true })).toBeVisible();
    await expect(page.locator('.science-center')).not.toContainText(prefix);expect(errors).toEqual([]);
  } finally { await Promise.all([manager.close(), owner.close()]); }
});
