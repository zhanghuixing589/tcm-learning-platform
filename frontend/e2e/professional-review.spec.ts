import { test, expect, type BrowserContext } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { mkdirSync } from 'node:fs';
import { uploadWizard, waitReading } from './source-reading-helpers';
const evidenceRoot = process.env.E2E_EVIDENCE_ROOT || '../runtime/role-permission-p2';

test.use({ launchOptions: { args: ['--disable-features=CalculateNativeWinOcclusion', '--disable-background-timer-throttling', '--disable-renderer-backgrounding'] }, actionTimeout: 15000, navigationTimeout: 30000 });
test('P2 qualifications, frozen scopes, source and knowledge review, quote-only evidence and revocation', async ({ browser, baseURL }) => {
  test.setTimeout(240000);
  const admin = await browser.newContext({ baseURL }), owner = await browser.newContext({ baseURL }), reviewer = await browser.newContext({ baseURL });
  const prefix = `rp_${Date.now()}`, password = 'P2Scopes891!', errors: string[] = [];
  try {
    async function register(ctx: BrowserContext, suffix: string) {
      const username = `${prefix}_${suffix}`;
      const response = await ctx.request.post('/api/v1/auth/register', { data: { username, password, nickname: 'P2合成验收' } });
      expect(response.status()).toBe(201); return { username, id: String((await response.json()).data.id) };
    }
    const a = await register(admin, 'manager'), o = await register(owner, 'target'), r = await register(reviewer, 'reviewer');
    execFileSync('python', ['e2e/seed-role-permission.py', a.id, o.id, prefix], { windowsHide: true, stdio: 'pipe' });
    async function login(ctx: BrowserContext, username: string) {
      const response = await ctx.request.post('/api/v1/auth/login', { data: { username, password } }); expect(response.status()).toBe(200);
      return { Authorization: `Bearer ${(await response.json()).data.accessToken}` };
    }
    const ah = await login(admin, a.username), oh = await login(owner, o.username), rh = await login(reviewer, r.username);
    for (const [id, roles] of [[o.id, ['CONTRIBUTOR']], [r.id, ['PROFESSIONAL_REVIEWER']]] as const) {
      expect((await admin.request.put(`/api/v1/admin/users/${id}/roles`, { headers: ah, data: { roles } })).status()).toBe(200);
    }
    const ap = await admin.newPage();
    ap.on('pageerror', e => errors.push(e.message));
    await ap.bringToFront(); await ap.goto(`/admin/professional?userId=${r.id}`, { waitUntil: 'domcontentloaded' });
    const domainName = `P2Synth${prefix}`;
    await ap.getByLabel('领域代码', { exact: true }).fill(`p2-${prefix}`);
    await ap.getByLabel('领域名称', { exact: true }).fill(domainName);
    await ap.getByLabel('初判关键词（顿号分隔）', { exact: true }).fill(domainName);
    await ap.getByRole('button', { name: '保存领域', exact: true }).click();
    await expect(ap.getByRole('status')).toContainText('已保存');
    await ap.getByRole('combobox', { name: /^专业领域/ }).selectOption({ label: domainName });
    await ap.getByLabel('生效时间', { exact: false }).fill(new Date(Date.now() - 3600000).toISOString());
    await ap.getByLabel('到期时间', { exact: false }).fill(new Date(Date.now() + 86400000).toISOString());
    await ap.getByLabel('核验依据', { exact: true }).fill('Synthetic qualification evidence P2 only');
    await ap.getByRole('button', { name: '保存专业授权', exact: true }).click();
    await expect(ap.getByRole('status')).toContainText('已保存');
    const grantsResponse = await admin.request.get(`/api/v1/admin/professional/authorizations?userId=${r.id}`, { headers: ah });
    const grant = (await grantsResponse.json()).data[0], domainId = grant.domainId as string;
    expect((await admin.request.post('/api/v1/admin/professional/authorizations', { headers: ah, data: { userId: r.id, domainId, operation: 'KNOWLEDGE_REVIEW', startsAt: grant.startsAt, expiresAt: grant.expiresAt, status: 'ACTIVE', evidence: 'Synthetic knowledge scope' } })).status()).toBe(201);
    mkdirSync(evidenceRoot, { recursive: true });
    await ap.screenshot({ path: `${evidenceRoot}/admin-desktop.png`, fullPage: true });
    await ap.setViewportSize({ width: 390, height: 844 });
    expect(await ap.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await ap.screenshot({ path: `${evidenceRoot}/admin-mobile.png`, fullPage: true });

    console.info('P2 admin qualification saved');
    const op = await owner.newPage(); op.on('pageerror', e => errors.push(e.message));
    await op.bringToFront();
    const title = `${domainName} source`, doc = await uploadWizard(op, { name: 'p2-synthetic.txt', mimeType: 'text/plain', buffer: Buffer.from(`Synthetic text for scope and exact citation verification ${prefix}.\n\nSecond synthetic paragraph.`) }, title, true, false);
    const reader = await waitReading(owner, oh, doc);
    await op.goto(`/sources/${doc}`); await op.getByRole('button', { name: '提交来源审核', exact: true }).click();
    await expect(op.getByRole('heading', { name: '专业主题归类', exact: true })).toBeVisible();
    const classificationResponse = await owner.request.get(`/api/v1/professional/classifications/SOURCE/${doc}`, { headers: oh });
    const sourceTask = (await classificationResponse.json()).data.taskId as string;
    expect((await reviewer.request.post(`/api/v1/reviews/${sourceTask}/claim`, { headers: rh, data: { lockVersion: 0 } })).status()).toBe(409);
    await op.getByRole('group', { name: '补充涉及领域', exact: true }).getByLabel(domainName, { exact: true }).check();
    await op.getByLabel('归类依据', { exact: true }).fill('Contributor supplements the frozen source scope');
    await op.getByRole('button', { name: '保存补充领域', exact: true }).click();
    const rp = await reviewer.newPage(); rp.on('pageerror', e => errors.push(e.message));
    async function approve(task: string, source = false) {
      await rp.bringToFront();
      await rp.goto(`/reviews/${task}`);
      await rp.getByLabel('归类依据', { exact: true }).fill('Professional pre-review checked frozen content and relevant scope');
      await rp.getByRole('button', { name: '确认专业主题', exact: true }).click();
      await rp.getByRole('button', { name: '领取审核任务', exact: true }).click();
      if (source) {
        await rp.getByRole('combobox', { name: '批准用途', exact: true }).selectOption('TEXT_CITABLE');
        for (const checkbox of await rp.locator('form input[type=checkbox]:enabled').all()) await checkbox.check();
      }
      await rp.getByLabel('审核意见（必填）', { exact: true }).fill('Synthetic admission checked within verified scope');
      await rp.getByRole('button', { name: '确认审核结论', exact: true }).click();
      await expect(rp.getByRole('status')).toContainText('审核已通过');
    }
    await approve(sourceTask, true); console.info('P2 source admitted');
    const unitResponse = await owner.request.get(`/api/v1/source-documents/${doc}/reader/units/${reader.units[0].id}`, { headers: oh });
    const unit = (await unitResponse.json()).data, block = unit.blocks[0];
    const excerptResponse = await owner.request.post(`/api/v1/source-documents/${doc}/excerpts`, { headers: oh, data: { editionId: reader.edition.id, ranges: [{ blockId: block.id, start: 0, end: Array.from(block.text || block.body).length }], quoteText: block.text || block.body } });
    expect(excerptResponse.status()).toBe(200); const excerpt = (await excerptResponse.json()).data;
    const knowledgeResponse = await owner.request.post('/api/v1/knowledge', { headers: oh, data: { type: 'CONCEPT', canonicalName: `${domainName} concept`, title: `${domainName} knowledge`, body: 'Manually organized synthetic knowledge; no clinical advice.', evidence: [{ documentId: doc, excerptId: excerpt.id, quoteText: excerpt.quoteText, locationLabel: excerpt.locationLabel }] } });
    expect(knowledgeResponse.status()).toBe(201); const knowledge = (await knowledgeResponse.json()).data;
    expect((await owner.request.post(`/api/v1/revisions/${knowledge.revisionId}/submit`, { headers: oh })).status()).toBe(200);
    const kc = await owner.request.get(`/api/v1/professional/classifications/REVISION/${knowledge.revisionId}`, { headers: oh });
    await approve((await kc.json()).data.taskId); console.info('P2 knowledge published');
    const sourceResponse = await owner.request.get(`/api/v1/source-documents/${doc}`, { headers: oh }); const source = (await sourceResponse.json()).data;
    expect((await owner.request.post(`/api/v1/source-documents/${doc}/rights/restrict`, { headers: oh, data: { expectedVersion: source.lockVersion, publicReadingAllowed: false, publicDownloadAllowed: false, quoteDisplayAllowed: true, ragUseAllowed: false, reason: 'Synthetic quote-only authorization' } })).status()).toBe(200);
    const anonymousReader = await browser.newContext({ baseURL });
    const visitor = await register(anonymousReader, 'visitor'), vh = await login(anonymousReader, visitor.username), vp = await anonymousReader.newPage();
    vp.on('pageerror', e => errors.push(e.message));
    expect((await anonymousReader.request.get(`/api/v1/source-documents/${doc}/reader`, { headers: vh })).status()).toBe(404);
    const pub = await anonymousReader.request.get(`/api/v1/knowledge/${knowledge.id}`, { headers: vh }); expect(pub.status()).toBe(200); const published = (await pub.json()).data;
    const preview = await anonymousReader.request.get(`/api/v1/knowledge/${knowledge.id}/versions/${published.revisionId}/evidence/${published.evidence[0].id}/preview`, { headers: vh });
    expect(preview.status()).toBe(200); expect((await preview.json()).data.restricted).toBe(true);
    await vp.goto(`/knowledge/${knowledge.id}`); await expect(vp.getByText(excerpt.quoteText, { exact: true })).toBeVisible();
    await anonymousReader.close();

    const pendingResponse = await owner.request.post('/api/v1/source-documents', { headers: oh, data: { title: `${domainName} revoked`, sourceType: 'WEB', sourceUrl: 'https://example.com', rights: { licenseType: 'PUBLIC_DOMAIN', copyrightSource: 'Synthetic', authorizationScope: 'citation', quoteDisplayAllowed: true } } });
    const pending = (await pendingResponse.json()).data;
    expect((await owner.request.post(`/api/v1/source-documents/${pending.id}/submit`, { headers: oh })).status()).toBe(200);
    const pc = await owner.request.get(`/api/v1/professional/classifications/SOURCE/${pending.id}`, { headers: oh }); const task = (await pc.json()).data.taskId;
    const outside = await browser.newContext({ baseURL });
    try {
      const person = await register(outside, 'outside'), headers = await login(outside, person.username);
      expect((await admin.request.put(`/api/v1/admin/users/${person.id}/roles`, { headers: ah, data: { roles: ['PROFESSIONAL_REVIEWER'] } })).status()).toBe(200);
      const otherDomain = await admin.request.post('/api/v1/admin/professional/domains', { headers: ah, data: { code: `other-${prefix}`, name: `OtherScope${prefix}`, keywords: [`OtherScope${prefix}`], active: true } });
      expect(otherDomain.status()).toBe(201);
      expect((await admin.request.post('/api/v1/admin/professional/authorizations', { headers: ah, data: { userId: person.id, domainId: (await otherDomain.json()).data.id, operation: 'SOURCE_ADMISSION', startsAt: grant.startsAt, expiresAt: grant.expiresAt, status: 'ACTIVE', evidence: 'Synthetic qualification for a different domain' } })).status()).toBe(201);
      expect((await outside.request.get(`/api/v1/reviews/${task}`, { headers })).status()).toBe(403);
      expect((await outside.request.get(`/api/v1/source-documents/${pending.id}`, { headers })).status()).toBe(404);
      const denied = await outside.newPage(); denied.on('pageerror', e => errors.push(e.message));
      await denied.goto(`/reviews/${task}`); await expect(denied.getByRole('alert')).toBeVisible(); await expect(denied.locator('.stage-page form')).toHaveCount(0);
    } finally { await outside.close(); }
    await rp.bringToFront();
    await rp.goto(`/reviews/${task}`); await rp.getByLabel('归类依据', { exact: true }).fill('Frozen source scope checked'); await rp.getByRole('button', { name: '确认专业主题', exact: true }).click();
    await rp.getByRole('button', { name: '领取审核任务', exact: true }).click(); await rp.getByLabel('审核意见（必填）', { exact: true }).fill('This stale form must be refused after revocation');
    expect((await admin.request.patch(`/api/v1/admin/professional/authorizations/${grant.id}`, { headers: ah, data: { userId: grant.userId, domainId: grant.domainId, operation: grant.operation, startsAt: grant.startsAt, expiresAt: grant.expiresAt, evidence: grant.evidence, expectedVersion: grant.lockVersion, status: 'REVOKED', reason: 'Synthetic revoke while review is open' } })).status()).toBe(200);
    expect((await reviewer.request.post(`/api/v1/reviews/${task}/decisions`, { headers: rh, data: { lockVersion: 2, decision: 'APPROVED', note: 'Old token must not bypass revoked scope' } })).status()).toBe(403);
    await rp.getByRole('button', { name: '确认审核结论', exact: true }).click(); await expect(rp.locator('#review-note')).toHaveCount(0);
    await expect(rp.getByRole('alert')).toBeVisible();
    const scopedMetadata = await reviewer.request.get(`/api/v1/source-documents/${doc}`, { headers: rh });
    expect((await scopedMetadata.json()).data.access).toEqual({ read: false, download: false, review: false });
    const unchanged = await owner.request.get(`/api/v1/source-documents/${pending.id}`, { headers: oh }); expect((await unchanged.json()).data.reviewState).toBe('IN_REVIEW');
    expect((await admin.request.put(`/api/v1/admin/users/${o.id}/roles`, { headers: ah, data: { roles: ['CONTRIBUTOR', 'PROFESSIONAL_REVIEWER'] } })).status()).toBe(200);
    expect((await admin.request.post('/api/v1/admin/professional/authorizations', { headers: ah, data: { userId: o.id, domainId, operation: 'SOURCE_ADMISSION', startsAt: grant.startsAt, expiresAt: grant.expiresAt, status: 'ACTIVE', evidence: 'Synthetic self-review fixture qualification' } })).status()).toBe(201);
    expect((await owner.request.post(`/api/v1/reviews/${task}/claim`, { headers: oh, data: { lockVersion: 2 } })).status()).toBe(403);
    await rp.screenshot({ path: `${evidenceRoot}/revoked-review.png`, fullPage: true });
    await rp.goto(`/sources/${doc}`); await expect(rp.locator(`a[href="/sources/${doc}/read"]`)).toHaveCount(0);
    await expect(rp.getByRole('button', { name: /下载/ })).toHaveCount(0);
    expect(errors).toEqual([]);
  } finally { await admin.close(); await owner.close(); await reviewer.close(); }
});
