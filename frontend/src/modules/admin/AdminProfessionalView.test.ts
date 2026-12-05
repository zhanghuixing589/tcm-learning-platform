import { afterEach, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { professionalApi } from '../knowledge/professionalApi';
import AdminProfessionalView from './AdminProfessionalView.vue';
afterEach(() => vi.restoreAllMocks());
async function page(admin = true) {
  const pinia = createPinia(); const session = useSessionStore(pinia);
  session.user = { id: '1', roles: admin ? ['ADMIN'] : ['PROFESSIONAL_REVIEWER'], permissions: admin ? ['system:role:manage'] : ['knowledge:review'] } as never;
  const domains = vi.spyOn(professionalApi, 'domains').mockResolvedValue([{ id: '4', code: 'diagnosis', name: '中医诊断学', keywords: ['诊断'], active: true, lockVersion: 2 }]);
  vi.spyOn(professionalApi, 'grants').mockResolvedValue([{ id: '8', userId: '2', domainId: '4', operation: 'SOURCE_ADMISSION', startsAt: '2026-12-01T00:00:00Z', expiresAt: '2027-12-01T00:00:00Z', status: 'ACTIVE', evidence: '核验编号', verifiedBy: '1', reason: '', lockVersion: 3 }]);
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/admin/professional', component: AdminProfessionalView }] });
  await router.push('/admin/professional?userId=2');
  const wrapper = mount(AdminProfessionalView, { global: { plugins: [pinia, router], stubs: { ElButton: { props: ['nativeType'], template: '<button :type="nativeType || \'button\'"><slot /></button>' } } } });
  await flushPromises(); return { wrapper, session, domains };
}
it('requires ADMIN and never loads private qualification evidence for a reviewer', async () => {
  const { wrapper, domains } = await page(false); expect(domains).not.toHaveBeenCalled(); expect(wrapper.find('form').exists()).toBe(false); expect(wrapper.text()).toContain('管理员身份'); wrapper.unmount();
});
it('updates the selected grant with its optimistic version and clears evidence after permission revocation', async () => {
  const save = vi.spyOn(professionalApi, 'saveGrant').mockResolvedValue({} as never);
  const { wrapper, session } = await page();
  await wrapper.findAll('button').find(b => b.text() === '更新授权')!.trigger('click');
  const forms = wrapper.findAll('form'); await forms[2]!.trigger('submit'); await flushPromises();
  expect(save).toHaveBeenCalledWith(expect.objectContaining({ userId: '2', domainId: '4', operation: 'SOURCE_ADMISSION', expectedVersion: 3 }), '8');
  session.user = { ...session.user!, roles: ['LEARNER'], permissions: [] }; await flushPromises();
  expect(wrapper.text()).not.toContain('核验编号'); expect(wrapper.find('form').exists()).toBe(false); wrapper.unmount();
});
it('clears the previous target grant when the administrator changes the queried user', async () => {
  const { wrapper } = await page(); await wrapper.findAll('button').find(b => b.text() === '更新授权')!.trigger('click');
  expect(wrapper.findAll('textarea').some(t => t.element.value === '核验编号')).toBe(true);
  const input = wrapper.findAll('input').find(i => i.attributes('pattern') === '[1-9][0-9]*')!;
  await input.setValue('3'); await flushPromises();
  expect(wrapper.findAll('textarea').some(t => t.element.value === '核验编号')).toBe(false); wrapper.unmount();
});
it('closes all stale management forms after a permission 403 without replaying the write', async () => {
  const { wrapper, session } = await page(); vi.spyOn(session, 'reload').mockResolvedValue();
  const save = vi.spyOn(professionalApi, 'saveGrant').mockRejectedValue({ isAxiosError: true, response: { status: 403, data: { code: 'FORBIDDEN', message: '权限已收回' } } });
  await wrapper.findAll('button').find(b => b.text() === '更新授权')!.trigger('click');
  await wrapper.findAll('form')[2]!.trigger('submit'); await flushPromises();
  expect(wrapper.find('form').exists()).toBe(false); expect(save).toHaveBeenCalledTimes(1); expect(wrapper.text()).toContain('权限已收回'); wrapper.unmount();
});
it('keeps qualification input when the administrator is refused self authorization', async () => {
  const { wrapper } = await page();
  vi.spyOn(professionalApi, 'saveGrant').mockRejectedValue({ isAxiosError: true, response: { status: 403, data: { code: 'SELF_AUTHORIZATION_FORBIDDEN', message: '不能为本人授权' } } });
  await wrapper.findAll('button').find(b => b.text() === '更新授权')!.trigger('click');
  await wrapper.findAll('form')[2]!.trigger('submit'); await flushPromises();
  expect(wrapper.findAll('textarea').some(t => t.element.value === '核验编号')).toBe(true); expect(wrapper.find('form').exists()).toBe(true); wrapper.unmount();
});
