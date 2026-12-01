import { test, expect } from '@playwright/test';
import { existsSync, readFileSync } from 'node:fs';

test.use({ trace: 'off' });
test.skip(!existsSync('../runtime/manual-test-accounts.json'), 'Requires local manual test accounts.');
test('community navigation and publishing offer exactly five purposes', async ({ browser, baseURL }) => {
  expect(['localhost', '127.0.0.1']).toContain(new URL(baseURL!).hostname);
  const accounts = JSON.parse(readFileSync('../runtime/manual-test-accounts.json', 'utf8').replace(/^\uFEFF/, ''));
  const account = accounts.find((a: any) => a.username === 'demo_learner' || a.role === 'LEARNER');
  expect(account).toBeTruthy();
  const context = await browser.newContext({ baseURL, viewport: { width: 1440, height: 1000 } });
  try {
    const login = await context.request.post('/api/v1/auth/login', { data: { username: account.username, password: account.password } });
    expect(login.ok()).toBe(true);
    const page = await context.newPage();
    const errors: string[] = [];
    page.on('pageerror', error => errors.push(error.message));
    const names = ['知识讨论', '学习心得', '资源分享', '学习求助', '文化随谈'];
    await page.goto('/community');
    const nav = page.getByRole('navigation', { name: '社区分区', exact: true });
    await expect(nav.getByRole('link')).toHaveText(['全部内容', ...names]);
    await nav.getByRole('link', { name: '知识讨论', exact: true }).click();
    await expect(page.getByRole('heading', { name: '知识讨论', exact: true })).toBeVisible();
    await page.goto('/community/posts/new');
    await expect(page.locator('select.community-section-select option')).toHaveText(['选择分区', ...names]);
    await page.locator('select.community-section-select').selectOption({ label: '学习心得' });
    await expect(page.locator('select.community-section-select option:checked')).toHaveText('学习心得');
    for (const width of [1440, 390]) {
      await page.setViewportSize({ width, height: 1000 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
    }
    expect(errors).toEqual([]);
  } finally {
    await context.close();
  }
});
