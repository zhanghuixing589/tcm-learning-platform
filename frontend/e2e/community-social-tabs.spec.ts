import { test, expect } from '@playwright/test';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';

test.use({ trace: 'off' });
test.skip(!existsSync('../runtime/manual-test-accounts.json'), 'Requires local manual accounts.');
test('community streams contain only posts and unfinished streams never reuse the current list', async ({ browser, baseURL }) => {
  expect(['localhost', '127.0.0.1']).toContain(new URL(baseURL!).hostname);
  const accounts = JSON.parse(readFileSync('../runtime/manual-test-accounts.json', 'utf8').replace(/^\uFEFF/, ''));
  const account = accounts.find((item: any) => item.username === 'demo_learner');
  const context = await browser.newContext({ baseURL, viewport: { width: 1440, height: 1000 } });
  const output = '../runtime/community-social-tabs'; mkdirSync(output, { recursive: true });
  try {
    const login = await context.request.post('/api/v1/auth/login', { data: { username: account.username, password: account.password } });
    expect(login.ok()).toBe(true);
    const page = await context.newPage(), errors: string[] = [], queries: string[] = [];
    page.on('pageerror', error => errors.push(error.message));
    page.on('request', request => { const url = new URL(request.url()); if (url.pathname === '/api/v1/posts' && request.method() === 'GET') queries.push(url.search); });
    await page.goto('/community');
    const tabs = page.getByRole('navigation', { name: '内容发现类型' });
    await expect(tabs.getByRole('button')).toHaveText(['推荐', '关注', '最新', '热门']);
    await expect(page.locator('.feed-heading')).toBeVisible();
    expect(queries.length).toBeGreaterThan(0);
    await expect(page.locator('.post-card-article')).toHaveCount(0);
    await page.screenshot({ path: output + '/desktop.png', fullPage: true });
    const before = queries.length;
    await tabs.getByRole('button', { name: '关注', exact: true }).click();
    await expect(page.getByRole('heading', { name: '关注动态暂未开放' })).toBeVisible();
    await expect(page.locator('.community-post-card')).toHaveCount(0);
    await tabs.getByRole('button', { name: '热门', exact: true }).click();
    await expect(page.getByRole('heading', { name: '热门帖子暂未开放' })).toBeVisible();
    expect(queries.length).toBe(before);
    await page.getByRole('button', { name: '先看最新帖子' }).click();
    await expect(page.locator('.feed-heading')).toBeVisible();
    await expect(tabs.getByRole('button', { name: '最新', exact: true })).toHaveAttribute('aria-pressed', 'true');
    await page.getByRole('searchbox', { name: '搜索社区内容', exact: true }).fill('NO_MATCH_SOCIAL_' + Date.now());
    await page.locator('.community-filter button[type=submit]').click();
    await expect(page.getByText('没有符合条件的内容。', { exact: true })).toBeVisible();
    await page.getByRole('searchbox', { name: '搜索社区内容', exact: true }).fill('');
    await tabs.getByRole('button', { name: '推荐', exact: true }).click();
    await expect(page.locator('.feed-heading')).toBeVisible();
    await page.getByRole('combobox', { name: '排序', exact: true }).selectOption('LATEST_REPLY');
    await expect(page.locator('.feed-heading')).toBeVisible();
    expect(new URLSearchParams(queries.at(-1)).get('sort')).toBe('LATEST_REPLY');
    const widths: number[] = [];
    for (const width of [1440, 1024, 768, 390, 320]) {
      await page.setViewportSize({ width, height: 1000 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
      widths.push(width);
      if (width === 390) await page.screenshot({ path: output + '/mobile.png', fullPage: true });
    }
    const purpose = page.locator('.community-nav a[href^="/community/sections/"]').first();
    if (await purpose.count()) {
      await purpose.click(); await expect(page.locator('.feed-heading')).toBeVisible();
      await expect(page.locator('.post-card-article')).toHaveCount(0);
    }
    expect(queries.every(query => new URLSearchParams(query).get('type') === 'POST')).toBe(true);
    expect(errors).toEqual([]);
    writeFileSync(output + '/browser-summary.json', JSON.stringify({ onlyPostRequests: true, widths, errors, requestCount: queries.length, writes: false }, null, 2));
  } finally { await context.close(); }
});
