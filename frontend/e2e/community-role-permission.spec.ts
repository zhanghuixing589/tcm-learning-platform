import { test, expect, type BrowserContext, type APIResponse } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';

test.use({ actionTimeout: 15000, navigationTimeout: 30000, launchOptions: { args: ['--disable-features=CalculateNativeWinOcclusion', '--disable-background-timer-throttling', '--disable-renderer-backgrounding'] } });
test('P5 exact circle ownership, independent global pin, revocation and controlled legacy review', async ({ browser, baseURL }) => {
  test.setTimeout(240000);
  const contexts: BrowserContext[] = [];
  const context = async () => { const value = await browser.newContext({ baseURL }); contexts.push(value); return value; };
  const manager = await context(), owner = await context(), writer = await context(), governor = await context();
  const prefix = `rp_${Date.now()}`, password = 'P5Scopes891!', errors: string[] = [];
  const data = async (r: APIResponse, code = 200) => { expect(r.status()).toBe(code); return (await r.json()).data; };
  const register = async (c: BrowserContext, suffix: string) => {
    const username = `${prefix}_${suffix}`;
    const user = await data(await c.request.post('/api/v1/auth/register', { data: { username, password, nickname: 'P5合成权限验收' } }), 201);
    return { id: String(user.id), username };
  };
  const login = async (c: BrowserContext, username: string) => ({ Authorization: `Bearer ${(await data(await c.request.post('/api/v1/auth/login', { data: { username, password } }))).accessToken}` });
  try {
    const a = await register(manager, 'manager'), o = await register(owner, 'target'), w = await register(writer, 'writer'), g = await register(governor, 'governor');
    execFileSync('python', ['e2e/seed-role-permission.py', a.id, o.id, prefix], { windowsHide: true, stdio: 'pipe' });
    const ah = await login(manager, a.username);
    for (const [user, roles] of [[w, ['LEARNER', 'CONTRIBUTOR']], [g, ['LEARNER', 'COMMUNITY_MODERATOR']]] as const)
      await data(await manager.request.put(`/api/v1/admin/users/${user.id}/roles`, { headers: ah, data: { roles } }));
    const oh = await login(owner, o.username), wh = await login(writer, w.username), gh = await login(governor, g.username);
    const section = async (suffix: string, ownerId?: string, parentId?: string) => data(await manager.request.post('/api/v1/admin/community/sections', {
      headers: { ...ah, 'Idempotency-Key': randomUUID() }, data: { name: `${prefix} ${suffix}`, code: `${prefix}-${suffix}`, ownerId, parentId, description: '仅合成夹具', rulesText: '保留真实数据', sortOrder: 0 },
    }), 201);
    // New synthetic fixture sections only; the five official purposes and their owners are untouched.
    const local = await section('local', o.id), child = await section('child', undefined, local.id);
    const publish = async (sectionId: string) => data(await writer.request.post('/api/v1/posts', {
      headers: { ...wh, 'Idempotency-Key': randomUUID() }, data: { sectionId, title: `${prefix} synthetic post`, body: '仅验证圈子权限，不提供医学建议。' },
    }), 201);
    const p = await publish(local.id), q = await publish(child.id);
    const localPath = `/api/v1/community/sections/${local.id}`, childPath = `/api/v1/community/sections/${child.id}`;
    expect((await data(await owner.request.get(childPath, { headers: oh }))).capabilities.canEditProfile).toBe(false);
    expect((await owner.request.put(`${childPath}/posts/${q.id}/pin`, { headers: oh, data: { lockVersion: 0, pinned: true } })).status()).toBe(403);
    expect((await owner.request.put(`${localPath}/posts/${q.id}/pin`, { headers: oh, data: { lockVersion: 0, pinned: true } })).status()).toBe(404);
    const page = await owner.newPage(); page.on('pageerror', e => errors.push(e.message));
    await page.goto(`/community/sections/${local.id}`);
    await page.getByRole('button', { name: '编辑介绍与规则', exact: true }).click();
    await page.getByLabel('分区介绍', { exact: true }).fill('P5本圈维护成功');
    await page.getByRole('button', { name: '保存分区介绍与规则', exact: true }).click();
    await expect.poll(async () => (await data(await owner.request.get(localPath, { headers: oh }))).description).toBe('P5本圈维护成功');
    await page.goto(`/community/posts/${p.id}`);
    await page.getByRole('button', { name: '在本区置顶', exact: true }).click();
    await expect(page.getByRole('button', { name: '取消置顶', exact: true })).toBeVisible();
    await page.goto(`/community/posts/${q.id}`);
    await expect(page.getByRole('heading', { name: q.title, level: 1, exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '在本区置顶', exact: true })).toHaveCount(0);
    const gp = await governor.newPage(); gp.on('pageerror', e => errors.push(e.message));
    await gp.goto(`/community/posts/${q.id}`);
    await gp.getByRole('button', { name: '在本区置顶', exact: true }).click();
    await expect(gp.getByRole('button', { name: '取消置顶', exact: true })).toBeVisible();
    expect((await data(await governor.request.get(`/api/v1/resources/${q.id}`, { headers: gh }))).community.capabilities.canPin).toBe(true);
    expect((await governor.request.get('/api/v1/reviews', { headers: gh })).status()).toBe(403);
    expect((await governor.request.patch(`/api/v1/admin/users/${w.id}/status`, { headers: gh, data: { status: 'DISABLED' } })).status()).toBe(403);
    expect((await governor.request.patch(`/api/v1/admin/community/sections/${local.id}`, { headers: gh, data: { lockVersion: 1, active: false } })).status()).toBe(403);
    const draft = await data(await writer.request.post('/api/v1/me/articles', { headers: { ...wh, 'Idempotency-Key': randomUUID() }, data: { sectionId: local.id, title: `${prefix} legacy article`, body: '旧文章保留独立审核' } }), 201);
    await data(await writer.request.post(`/api/v1/me/articles/${draft.id}/submit`, { headers: { ...wh, 'Idempotency-Key': randomUUID() }, data: { baseRevisionId: draft.revisionId, lockVersion: draft.lockVersion } }));
    // Revocation is checked with the already-issued token and the already-open pin form.
    await data(await manager.request.put(`/api/v1/admin/users/${g.id}/roles`, { headers: ah, data: { roles: ['LEARNER'] } }));
    expect((await governor.request.put(`${childPath}/posts/${q.id}/pin`, { headers: gh, data: { lockVersion: 1, pinned: false } })).status()).toBe(403);
    await gp.getByRole('button', { name: '取消置顶', exact: true }).click();
    await expect(gp.getByRole('alert')).toBeVisible();
    expect((await data(await governor.request.get(`/api/v1/posts/${q.id}`, { headers: gh }))).pinned).toBe(true);
    await data(await manager.request.patch(`/api/v1/admin/users/${o.id}/status`, { headers: ah, data: { status: 'DISABLED' } }));
    await data(await manager.request.patch(`/api/v1/admin/users/${o.id}/status`, { headers: ah, data: { status: 'ACTIVE' } }));
    const renewed = await login(owner, o.username), revoked = await data(await owner.request.get(localPath, { headers: renewed }));
    expect(revoked.ownerId).toBeNull(); expect(revoked.capabilities.canEditProfile).toBe(false); expect(revoked.capabilities.canPin).toBe(false);
    expect((await owner.request.patch(`${localPath}/profile`, { headers: renewed, data: { lockVersion: revoked.lockVersion, description: 'stale owner form' } })).status()).toBe(403);
    await page.goto(`/community/posts/${p.id}`);
    await expect(page.getByRole('heading', { name: p.title, level: 1, exact: true })).toBeVisible();
    await expect(page.getByText('P5本圈维护成功', { exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '取消置顶', exact: true })).toHaveCount(0);
    await page.screenshot({ path: (process.env.E2E_EVIDENCE_ROOT || '../runtime/role-permission-p5') + '/revoked-owner-desktop.png', fullPage: true });
    await page.setViewportSize({ width: 390, height: 844 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: (process.env.E2E_EVIDENCE_ROOT || '../runtime/role-permission-p5') + '/revoked-owner-mobile.png', fullPage: true });
    const purposes = await data(await owner.request.get('/api/v1/community/purposes', { headers: renewed }));
    expect(purposes).toHaveLength(5); expect(errors).toEqual([]);
  } finally { await Promise.all(contexts.map(c => c.close())); }
});
