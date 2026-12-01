import { expect, it, vi, afterEach } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { topicApi, type CommunityTopic } from './topicApi';
import TopicSelector from './TopicSelector.vue';
vi.mock('./topicApi', () => ({ topicApi: { list: vi.fn() } }));
afterEach(() => vi.clearAllMocks());
const topic = (id: string) => ({ id, name: '话题' + id, kind: 'SUBJECT', active: true }) as CommunityTopic;
it('groups real topics, enforces five selections and permits removing archived choices', async () => {
  vi.mocked(topicApi.list).mockResolvedValue({ items: [topic('6')], total: 1, page: 1, pageSize: 20 });
  const selected = ['1','2','3','4','5'].map(topic); selected[0].active = false;
  const wrapper = mount(TopicSelector, { props: { modelValue: selected } });
  await flushPromises();
  expect(wrapper.get('button[aria-pressed="false"]').attributes('disabled')).toBeDefined();
  await wrapper.get('button[aria-label="移除话题：话题1"]').trigger('click');
  const remaining = wrapper.emitted('update:modelValue')![0][0] as CommunityTopic[];
  expect(remaining.map(item => item.id)).toEqual(['2','3','4','5']);
  await wrapper.setProps({ modelValue: remaining });
  await wrapper.get('button[aria-pressed="false"]').trigger('click');
  expect((wrapper.emitted('update:modelValue')!.at(-1)![0] as CommunityTopic[])).toHaveLength(5);
  wrapper.unmount();
});
it('ignores late search results and keeps selected topics when searching fails', async () => {
  let first!: (value: any) => void;
  vi.mocked(topicApi.list).mockReturnValueOnce(new Promise(resolve => { first = resolve; })).mockResolvedValueOnce({items:[topic('2')],page:1,pageSize:20,total:1});
  const wrapper = mount(TopicSelector, { props: { modelValue: [topic('1')] } });
  await wrapper.get('input').setValue('新的搜索');
  // A pending initial request disables the search button, but keyboard search can replace it.
  await wrapper.get('input').trigger('keydown', {key:'Enter'}); await flushPromises();
  first({items:[topic('3')],page:1,pageSize:20,total:1}); await flushPromises();
  expect(wrapper.text()).toContain('话题2'); expect(wrapper.text()).not.toContain('话题3');
  vi.mocked(topicApi.list).mockRejectedValueOnce(new Error('network'));
  await wrapper.get('input').trigger('keydown', {key:'Enter'}); await flushPromises();
  expect(wrapper.find('[role="alert"]').exists()).toBe(true);
  expect(wrapper.find('button[aria-label="移除话题：话题1"]').exists()).toBe(true);
  wrapper.unmount();
});
