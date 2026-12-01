import { expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import CommunityTopics from './CommunityTopics.vue';
import type { SectionGroup } from './api';

it('links actual sections with membership counts without claiming a popularity ranking', () => {
 const groups = Array.from({ length: 6 }, (_, index) => ({ section: { id: String(index), name: '真实话题' + index, memberCount: index + 3 }, children: [] })) as unknown as SectionGroup[];
 const wrapper = mount(CommunityTopics, { props: { groups }, global: { stubs: { RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' } } } });
 expect(wrapper.findAll('.community-topic-link')).toHaveLength(5);
 expect(wrapper.text()).toContain('分区概览'); expect(wrapper.text()).not.toContain('社区话题');
 expect(wrapper.get('a[href="/community/sections/0"]').text()).toContain('3 位成员');
 expect(wrapper.get('a[href="#community-sections"]').text()).toBe('浏览全部分区');
 expect(wrapper.text()).not.toContain('热门'); expect(wrapper.text()).not.toContain('讨论量'); wrapper.unmount();
});
it('distinguishes loading, failure and no sections', async () => {
 const wrapper = mount(CommunityTopics, { props: { groups: [], pending: true } });
 expect(wrapper.find('[role="status"]').exists()).toBe(true);
 await wrapper.setProps({ pending: false, failed: true }); expect(wrapper.text()).toContain('分区暂未加载');
 await wrapper.setProps({ failed: false }); expect(wrapper.text()).toContain('暂无可浏览分区'); wrapper.unmount();
});
