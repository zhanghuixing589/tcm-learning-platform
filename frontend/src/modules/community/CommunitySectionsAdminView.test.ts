import { expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import CommunitySectionsAdminView from './CommunitySectionsAdminView.vue';
vi.mock('./api', () => ({ sectionTree: vi.fn(async () => []), communityApi: {} }));

it('explains purpose-based sections and offers no create-section form', async () => {
  const wrapper = mount(CommunitySectionsAdminView);
  await flushPromises();
  expect(wrapper.text()).toContain('五类发布目的');
  expect(wrapper.text()).not.toContain('新建分区');
  expect(wrapper.find('input[pattern="[a-z0-9][a-z0-9_-]{0,63}"]').exists()).toBe(false);
  expect(wrapper.findAll('button').map(button => button.text())).toContain('刷新分区');
  wrapper.unmount();
});
