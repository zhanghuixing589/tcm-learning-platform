import { mount, flushPromises } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, expect, it, vi } from 'vitest';
import { herbImage } from './herbImages';
import KnowledgeEvidence from './KnowledgeEvidence.vue';
import { readerApi } from './readerApi';

afterEach(() => vi.restoreAllMocks());

function testRouter() {
  return createRouter({ history: createMemoryHistory(), routes: [
    { path: '/:pathMatch(.*)*', component: { template: '<div/>' } },
  ] });
}

async function setup() {
  const router = testRouter();
  await router.push('/knowledge/1');
  const preview = vi.spyOn(readerApi, 'evidencePreview');
  const wrapper = mount(KnowledgeEvidence, {
    props: { resourceId: '1', revisionId: '2', evidence: [
      { id: '3', documentId: '4', readingEditionId: '5', quoteText: '合成引文' },
    ] },
    global: { plugins: [createPinia(), router] },
  });
  return { router, preview, wrapper };
}

it('opens the authorized edition and range returned by the current preview', async () => {
  const { router, preview, wrapper } = await setup();
  preview.mockResolvedValue({ canOpenReader: true, evidence: {
    documentId: '4', readingEditionId: '6', locator: { ranges: [{blockId:'7',start:0,end:3}] },
  }} as never);
  await wrapper.get('button').trigger('click');
  await flushPromises();
  expect(preview).toHaveBeenCalledWith('1','2','3');
  expect(router.currentRoute.value.path).toBe('/sources/4/read');
  expect(router.currentRoute.value.query).toMatchObject({editionId:'6',blockId:'7',start:'0',end:'3'});
  wrapper.unmount();
});

it('keeps quote-only readers on the knowledge page with a source detail link', async () => {
  const { router, preview, wrapper } = await setup();
  preview.mockResolvedValue({ restricted:true, reason:'仅可查看引文' } as never);
  await wrapper.get('button').trigger('click');
  await flushPromises();
  expect(wrapper.get('[role=status]').text()).toBe('仅可查看引文');
  expect(wrapper.get('a').attributes('href')).toBe('/knowledge/1/versions/2/evidence/3');
  expect(router.currentRoute.value.path).toBe('/knowledge/1');
  wrapper.unmount();
});

it('ignores authorization from an earlier revision', async () => {
  const { router, preview, wrapper } = await setup();
  let finish!: () => void;
  preview.mockReturnValue(new Promise(resolve => {
    finish = () => resolve({canOpenReader:true,evidence:{documentId:'4',readingEditionId:'5'}} as never);
  }));
  await wrapper.get('button').trigger('click');
  await wrapper.setProps({revisionId:'8'});
  finish();
  await flushPromises();
  expect(router.currentRoute.value.path).toBe('/knowledge/1');
  wrapper.unmount();
});

it('renders only supplied evidence as text, with a real source route and knowledge version',()=>{
 const wrapper=mount(KnowledgeEvidence,{props:{versionNo:4,anchorPrefix:'read',evidence:[{documentId:'8',documentTitle:'真实来源',segmentId:'3',locationLabel:'卷一，第2页',quoteText:'<img src=x onerror=alert(1)> **原文**'}]},global:{plugins:[createPinia(),testRouter()],stubs:{RouterLink:{props:['to'],template:'<a :href="to"><slot /></a>'}}}});
 expect(wrapper.text()).toContain('知识第 4 版');expect(wrapper.text()).toContain('卷一，第2页');
 expect(wrapper.get('blockquote').text()).toBe('<img src=x onerror=alert(1)> **原文**');
 expect(wrapper.find('img').exists()).toBe(false);
 expect(wrapper.get('h3 a').attributes('href')).toBe('/sources/8#segment-3');
 expect(wrapper.get('li').attributes('id')).toBe('read-evidence-1');wrapper.unmount();
});
it('shows no fabricated source when evidence is absent',()=>{
 const wrapper=mount(KnowledgeEvidence,{props:{evidence:[]},global:{plugins:[createPinia(),testRouter()]}});expect(wrapper.text()).toContain('未提供可展示的来源依据');expect(wrapper.findAll('li')).toHaveLength(0);wrapper.unmount();
});
it('matches permitted images only to the exact canonical herb name',()=>{
 for(const canonicalName of ['黄芪','陈皮'])expect(herbImage({type:'HERB',canonicalName})?.alt).toBe(canonicalName+'药材参考图');
 for(const canonicalName of ['验收药材甲','黄芪片','黄芪与陈皮','constructor'])expect(herbImage({type:'HERB',canonicalName})).toBeUndefined();
 expect(herbImage({type:'CONCEPT',canonicalName:'黄芪'})).toBeUndefined();
});
