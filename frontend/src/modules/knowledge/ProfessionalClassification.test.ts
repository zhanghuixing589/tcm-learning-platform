import { afterEach, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia } from 'pinia';
import ProfessionalClassification from './ProfessionalClassification.vue';
import { professionalApi } from './professionalApi';
afterEach(() => vi.restoreAllMocks());
const classification = { taskId: '12', state: 'PENDING' as const, systemDomainIds: ['1'], supplementDomainIds: [], requiredDomainIds: [], lockVersion: 3 };
async function page(reviewer = false) {
  vi.spyOn(professionalApi, 'classification').mockResolvedValue(classification);
  vi.spyOn(professionalApi, 'domains').mockResolvedValue([{ id: '1', code: 'tcm', name: '中医基础理论', keywords: ['基础理论'], active: true, lockVersion: 0 }]);
  const wrapper = mount(ProfessionalClassification, { props: { kind: 'SOURCE', target: '8', reviewer }, global: { plugins: [createPinia()], stubs: { ElButton: { template: '<button><slot /></button>' } } } });
  await flushPromises(); return wrapper;
}
it('shows system classification and submits only contributor supplementation with its version', async () => {
  const save = vi.spyOn(professionalApi, 'supplement').mockResolvedValue({ ...classification, lockVersion: 4 });
  const wrapper = await page();
  expect(wrapper.text()).toContain('系统初判：中医基础理论');
  await wrapper.get('input[type=checkbox]').setValue(true); await wrapper.get('textarea').setValue('涉及基础理论');
  await wrapper.get('form').trigger('submit'); await flushPromises();
  expect(save).toHaveBeenCalledWith('12', { domainIds: ['1'], lockVersion: 3, note: '涉及基础理论' });
  expect(wrapper.emitted('changed')).toHaveLength(1); wrapper.unmount();
});
it('requires pre-review justification and clears stale actions after a revoked grant returns 403', async () => {
  const save = vi.spyOn(professionalApi, 'confirm').mockRejectedValue({ response: { status: 403, data: { message: '范围授权已撤回' } } });
  const wrapper = await page(true);
  await wrapper.get('form').trigger('submit'); expect(save).not.toHaveBeenCalled();
  await wrapper.get('textarea').setValue('核对全文确认'); await wrapper.get('form').trigger('submit'); await flushPromises();
  expect(wrapper.find('form').exists()).toBe(false); expect(wrapper.emitted('invalid')).toHaveLength(1); wrapper.unmount();
});

it('requests a claim only for an explicit combined action after successful confirmation', async () => {
  const confirm = vi.spyOn(professionalApi, 'confirm').mockResolvedValue({
    ...classification, state: 'CONFIRMED', requiredDomainIds: ['1'], lockVersion: 4,
  });
  const wrapper = await page(true);
  expect(wrapper.text()).not.toContain('确认并领取');
  await wrapper.setProps({allowClaim: true});
  const claim = wrapper.findAll('button').find(button => button.text() === '确认并领取')!;
  await claim.trigger('click');
  expect(confirm).not.toHaveBeenCalled();
  await wrapper.get('textarea').setValue('核对全文');
  await claim.trigger('click');
  await flushPromises();
  expect(confirm).toHaveBeenCalledTimes(1);
  expect(wrapper.emitted('confirmedForClaim')).toHaveLength(1);
  expect(wrapper.emitted('changed')).toBeUndefined();
  wrapper.unmount();
});
