import { createPinia } from 'pinia';
import { afterEach, expect, it, vi } from 'vitest';
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { scienceApi, type ScienceResource } from './scienceApi';
import ScienceCenterView from './ScienceCenterView.vue';

const wrappers: VueWrapper[] = [];
afterEach(() => { wrappers.splice(0).forEach(w => w.unmount()); vi.restoreAllMocks(); });
const source = (id: string, extra: Partial<ScienceResource> = {}) => ({ id, title: `公开书目${id}`, revisionId: '12', catalogKind: 'BOOK', metadata: { author: '测试作者' }, publicationState: 'PUBLISHED', reviewState: 'APPROVED', professionalState: 'NOT_REQUIRED', riskLevel: 'LOW', processingState: 'SUCCEEDED', access: { read: true, download: false }, ...extra } as ScienceResource);
const page = (items: ScienceResource[], total = items.length) => ({ items, total, page: 1, pageSize: 12 });
async function setup(path = '/science') {
 const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/science', component: ScienceCenterView }, { path: '/science/resources/:id', component: { template: '<div />' } }, { path: '/science/resources/:id/read', component: { template: '<div />' } }] });
 await router.push(path); await router.isReady();
 const wrapper = mount(ScienceCenterView, { global: { plugins: [router, createPinia()] } }); wrappers.push(wrapper); await flushPromises(); return { wrapper, router };
}
it('uses independent published science and distinguishes authorized reading from a bibliographic entry', async () => {
 const list = vi.spyOn(scienceApi, 'catalog').mockResolvedValue(page([source('1'), source('2', { access: { read: false, download: false } }), source('3', { processingState: 'NOT_STARTED' })]));
 const { wrapper } = await setup();
 expect(list).toHaveBeenLastCalledWith({ page: 1, pageSize: 12, q: undefined, kind: undefined });
 expect(wrapper.find('a[href="/science/resources/1?revisionId=12&read=1"]').exists()).toBe(true);
 expect(wrapper.find('a[href="/science/resources/2?revisionId=12&read=1"]').exists()).toBe(false);
 expect(wrapper.find('a[href="/science/resources/3?revisionId=12&read=1"]').exists()).toBe(false);
 expect(wrapper.find('a[href="/science/resources/2?revisionId=12"]').exists()).toBe(true);
 const shortcuts = wrapper.get('.science-shortcuts');
 expect(shortcuts.findAll('a').map(link => link.attributes('href'))).toEqual(['/science?kind=books', '/science?kind=documents']);
 expect(shortcuts.find('button').exists()).toBe(false);
 expect(wrapper.text()).not.toContain('热门下载');
});
it('searches, filters across the whole catalog and paginates with route-restored conditions', async () => {
 const list = vi.spyOn(scienceApi, 'catalog').mockResolvedValue(page([source('1')], 25));
 const { wrapper, router } = await setup('/science?q=本草&page=2');
 await wrapper.get('.science-side-nav a[href*="kind=books"]').trigger('click'); await flushPromises();
 expect(router.currentRoute.value.query).toEqual({ kind: 'books', q: '本草' });
 expect(list).toHaveBeenLastCalledWith(expect.objectContaining({ kind: 'BOOK', q: '本草', page: 1 }));
 await wrapper.get('#science-query').setValue('  医学  '); await wrapper.get('form[aria-label="搜索科普资料"]').trigger('submit'); await flushPromises();
 expect(router.currentRoute.value.query).toEqual({ kind: 'books', q: '医学' });
 await wrapper.get('[aria-label="下一页资料"]').trigger('click'); await flushPromises();
 expect(router.currentRoute.value.query).toEqual({ kind: 'books', q: '医学', page: '2' });
 await router.push('/science?kind=documents'); await flushPromises();
 expect(list).toHaveBeenLastCalledWith(expect.objectContaining({ kind: 'DOCUMENT', q: undefined, page: 1 }));
 expect(wrapper.get('#science-query').element).toHaveProperty('value', '');
});
it('ignores late responses and recovers from failures without retaining stale cards', async () => {
 let old!: (value: ReturnType<typeof page>) => void;
 vi.spyOn(scienceApi, 'catalog').mockImplementationOnce(() => new Promise(resolve => old = resolve)).mockRejectedValueOnce(new Error('offline')).mockResolvedValue(page([source('new')]));
 const { wrapper, router } = await setup(); await router.push('/science?kind=books'); await flushPromises();
 old(page([source('old')])); await flushPromises();
 expect(wrapper.text()).not.toContain('公开书目old'); expect(wrapper.find('[role="alert"]').exists()).toBe(true);
 await wrapper.get('[data-retry]').trigger('click'); await flushPromises(); expect(wrapper.text()).toContain('公开书目new');
});
it('distinguishes empty results, resets filters and normalizes unsupported route values', async () => {
 vi.spyOn(scienceApi, 'catalog').mockResolvedValue(page([]));
 const { wrapper, router } = await setup(); expect(wrapper.text()).toContain('书架正在整理中');
 await router.push('/science?kind=documents&q=不存在'); await flushPromises(); expect(wrapper.text()).toContain('没有找到匹配的资料');
 await wrapper.get('[data-reset]').trigger('click'); await flushPromises(); expect(router.currentRoute.value.query).toEqual({});
 await router.push('/science?kind=invalid&page=-2'); await flushPromises(); expect(router.currentRoute.value.query).toEqual({});
});
it('returns to the last available page when a bookmarked page no longer exists', async () => {
 const list = vi.spyOn(scienceApi, 'catalog').mockResolvedValueOnce(page([], 13)).mockResolvedValue(page([source('last')], 13));
 const { wrapper, router } = await setup('/science?kind=books&q=本草&page=9');
 expect(router.currentRoute.value.query).toEqual({ kind: 'books', q: '本草', page: '2' });
 expect(list).toHaveBeenLastCalledWith(expect.objectContaining({ page: 2, q: '本草', kind: 'BOOK' }));
 expect(wrapper.text()).toContain('公开书目last');
});
