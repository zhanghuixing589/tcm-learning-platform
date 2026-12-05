import { afterEach, expect, it, vi } from 'vitest';
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { api } from '../../shared/api/client';
import { useSessionStore } from '../../shared/stores/session';
import type { User } from '../../shared/api/types';
import ContributionQualification from './ContributionQualification.vue';

const wrappers: VueWrapper[] = [];
afterEach(() => { wrappers.splice(0).forEach(w => w.unmount()); vi.restoreAllMocks(); });
const user = (id='1',roles=['LEARNER']) => ({id,roles,permissions:[],nickname:'学习者'} as unknown as User);
const envelope = (data: unknown) => ({ data: { data } });
it('shows private target roles without granting contribution or opening a future workflow',async()=>{
  vi.spyOn(api.http,'get').mockImplementation(async url=>envelope(url==='/me' ? {...user('1',['LEARNER','PROFESSIONAL_REVIEWER','CONTENT_OPERATOR']),permissions:['source:review','science:review']} : {items:[]}));
  const {wrapper}=setup();await flushPromises();
  expect(wrapper.text()).toContain('专业审核员');expect(wrapper.text()).toContain('内容运营者');
  expect(wrapper.find('a[href="/contribute"]').exists()).toBe(false);
});
function setup() {
  const pinia=createPinia(), session=useSessionStore(pinia); session.user=user();
  const wrapper=mount(ContributionQualification,{global:{plugins:[pinia],stubs:{RouterLink:{props:['to'],template:'<a :href="to"><slot/></a>'}}}});
  wrappers.push(wrapper); return {wrapper,session};
}
it('does not use the retired broad permission as a contribution capability',async()=>{
  vi.spyOn(api.http,'get').mockImplementation(async url=>envelope(url==='/me' ? {...user('1',['CONTRIBUTOR']),permissions:['contribution:submit']} : {items:[]}));
  const {wrapper}=setup();await flushPromises();
  expect(wrapper.find('a[href="/contribute"]').exists()).toBe(false);
});
it('refreshes actual roles and shows the granted state independently of old rejected history',async()=>{
  vi.spyOn(api.http,'get').mockImplementation(async url => envelope(url==='/me' ? {...user('1',['CONTRIBUTOR']),permissions:['source:submit']} : {items:[{status:'REJECTED'}]}));
  const {wrapper}=setup();await flushPromises();
  expect(wrapper.text()).toContain('身份与权限');expect(wrapper.text()).toContain('已获得资格');
  expect(wrapper.find('a[href="/applications"]').exists()).toBe(true);
  expect(wrapper.find('a[href="/contribute"]').exists()).toBe(true);
});
it('shows a retry instead of guessing an unqualified state when the status request fails',async()=>{
  vi.spyOn(api.http,'get').mockRejectedValue(new Error('offline'));
  const {wrapper}=setup();await flushPromises();
  expect(wrapper.text()).toContain('资格状态暂未加载');
  expect(wrapper.text()).not.toContain('申请贡献资格');
  expect(wrapper.find('a[href="/contribute"]').exists()).toBe(false);
});
it('discards old application and role responses after switching accounts',async()=>{
  const pending: ((value: ReturnType<typeof envelope>)=>void)[]=[];
  vi.spyOn(api.http,'get').mockImplementationOnce(()=>new Promise(done=>pending.push(done))).mockImplementationOnce(()=>new Promise(done=>pending.push(done)))
    .mockImplementation(async url=>envelope(url==='/me'?user('2'):{items:[{status:'PENDING'}]}));
  const {wrapper,session}=setup();session.user=user('2');await flushPromises();
  pending[0](envelope(user('1',['CONTRIBUTOR'])));pending[1](envelope({items:[{status:'APPROVED'}]}));await flushPromises();
  expect(session.user?.id).toBe('2');expect(wrapper.text()).toContain('审核中');expect(wrapper.text()).not.toContain('资格已撤销');
});
