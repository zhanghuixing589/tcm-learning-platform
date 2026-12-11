import { flushPromises, mount } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, expect, it, vi } from 'vitest';
import { governanceApi, type CaseDetail } from './governanceApi';
import CaseView from './governance/CaseView.vue';
import MyReportsView from './MyReportsView.vue';
import { useSessionStore } from '../../shared/stores/session';

afterEach(() => vi.restoreAllMocks());
it('clears private case material immediately on revocation and discards a late response', async () => {
 let resolve!: (value: CaseDetail) => void;
 vi.spyOn(governanceApi, 'case').mockImplementation(() => new Promise(r => { resolve = r; }));
 const pinia = createPinia(), session = useSessionStore(pinia);
 session.user = {id:'governor',permissions:['community:case:manage'],roles:['COMMUNITY_MODERATOR']} as never;
 const router = createRouter({history:createMemoryHistory(),routes:[{path:'/cases/:caseId',component:CaseView}]});
 await router.push('/cases/1');
 const wrapper = mount(CaseView,{global:{plugins:[pinia,router]}}); await flushPromises();
 session.user = {id:'governor',permissions:[],roles:['LEARNER']} as never; await flushPromises();
 resolve({target:{body:'must never appear'}} as CaseDetail); await flushPromises();
 expect(wrapper.text()).not.toContain('must never appear');expect(wrapper.get('[role="alert"]').text()).toContain('权限');wrapper.unmount();
});
it('retries failed personal lists and never shows another session\'s late response', async () => {
 const request=vi.spyOn(governanceApi,'mine').mockRejectedValueOnce(new Error('List failed')).mockResolvedValueOnce({page:1,pageSize:20,total:0,items:[]});
 const pinia=createPinia(),session=useSessionStore(pinia);session.user={id:'reader',permissions:[],roles:['LEARNER']} as never;
 const router=createRouter({history:createMemoryHistory(),routes:[{path:'/account/reports',component:MyReportsView}]});await router.push('/account/reports');
 const wrapper=mount(MyReportsView,{global:{plugins:[pinia,router]}});await flushPromises();expect(wrapper.get('[role="alert"]').text()).toContain('List failed');
 await wrapper.get('button').trigger('click');await flushPromises();expect(wrapper.text()).toContain('暂无举报记录');
 let resolve!:(value:Awaited<ReturnType<typeof governanceApi.mine>>)=>void;request.mockImplementationOnce(()=>new Promise(r=>{resolve=r;}));
 await router.push('/account/reports?page=2');await flushPromises();session.user=null;await flushPromises();
 resolve({page:2,pageSize:20,total:1,items:[{id:'secret',description:'private old report'} as never]});await flushPromises();expect(wrapper.text()).not.toContain('private old report');wrapper.unmount();
});
