import { afterEach, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import SourceOverviewView from './SourceOverviewView.vue';
import { stageApi } from './api';
import { useSessionStore } from '../../shared/stores/session';

afterEach(() => vi.restoreAllMocks());
it.each([
 ['/sources/75', '/science', '返回科普中心'],
 ['/contribute/sources/75', '/contribute?tab=sources', '返回来源资料'],
])('returns from %s to the matching reading or operational area', async (path, target, text) => {
 vi.spyOn(stageApi, 'source').mockImplementation(() => new Promise(() => {}));
 const router = createRouter({ history: createMemoryHistory(), routes: [
  { path: '/sources/:id', component: SourceOverviewView },
  { path: '/contribute/sources/:id', component: SourceOverviewView },
  { path: '/science', component: { template: '<h1>科普中心</h1>' } },
  { path: '/contribute', component: { template: '<h1>来源工作台</h1>' } },
 ] });
 await router.push(path); await router.isReady();
 const wrapper = mount(SourceOverviewView, { global: { plugins: [createPinia(), router] } });
 try {
  expect(wrapper.get(`a[href="${target}"]`).text()).toBe(text);
  await wrapper.get(`a[href="${target}"]`).trigger('click'); await flushPromises();
  expect(router.currentRoute.value.fullPath).toBe(target);
 } finally { wrapper.unmount(); }
});
it.each([undefined, false, true])('uses the object review capability, not a legacy permission, when access.review=%s',async(review)=>{
 const pinia=createPinia();useSessionStore(pinia).user={id:'reviewer',permissions:['source:review']} as never;
 vi.spyOn(stageApi,'source').mockResolvedValue({id:'75',title:'Scoped fixture',submittedBy:'owner',sourceType:'BOOK',availability:'ACTIVE',reviewState:'APPROVED',fileId:null,parseRun:null,access:review===undefined?undefined:{read:false,download:false,review}} as never);
 const router=createRouter({history:createMemoryHistory(),routes:[{path:'/sources/:id',component:SourceOverviewView}]});
 await router.push('/sources/75');await router.isReady();
 const wrapper=mount(SourceOverviewView,{global:{plugins:[pinia,router],stubs:{SourceRead:true,SourceProcessingSummary:true,SourceRightsRestriction:true}}});
 try {await flushPromises();expect(wrapper.text().includes('审核操作：停用来源')).toBe(review===true);expect(wrapper.findComponent({name:'SourceRightsRestriction'}).exists()).toBe(review===true);}
 finally {wrapper.unmount();}
});
