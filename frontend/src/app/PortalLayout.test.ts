import { afterEach, expect, it, vi } from 'vitest';
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import { useSessionStore } from '../shared/stores/session';
import type { User } from '../shared/api/types';
import PortalLayout from './PortalLayout.vue';
const wrappers: VueWrapper[]=[];
afterEach(()=>{wrappers.splice(0).forEach(w=>w.unmount());vi.restoreAllMocks();});
it('keeps the shared search and home label on knowledge, community and personal pages',async()=>{
 const pinia=createPinia();useSessionStore(pinia).user={id:'1',username:'learner',nickname:'学习者',bio:null,status:'ACTIVE',roles:['LEARNER'],permissions:[],createdAt:'2026-11-30T00:00:00Z'} satisfies User;
 const router=createRouter({history:createMemoryHistory(),routes:['/','/knowledge','/science','/community','/account','/contribute'].map(path=>({path,component:{template:'<div />'}}))});
 await router.push('/knowledge');await router.isReady();
 const wrapper=mount(PortalLayout,{global:{plugins:[pinia,router],stubs:{AccountMenu:true,RouterView:true}}});wrappers.push(wrapper);
 expect(wrapper.get('#portal-navigation a[href="/"]').text()).toBe('首页');
 expect(wrapper.get('#portal-navigation a[href="/science"]').text()).toBe('科普中心');
 for(const path of ['/knowledge','/science','/community','/account']){
  await router.push(path);await flushPromises();
  expect(wrapper.find('form[aria-label="全站知识搜索"]').exists()).toBe(true);
 }
 await wrapper.get('input[aria-label="全站搜索知识"]').setValue('  本草  ');
 await wrapper.get('form[aria-label="全站知识搜索"]').trigger('submit');await flushPromises();
 expect(router.currentRoute.value.fullPath).toBe('/knowledge?q=%E6%9C%AC%E8%8D%89');
 expect(wrapper.get('button[aria-label="消息，尚未开放"]').attributes('disabled')).toBeDefined();
 expect(wrapper.get('button[aria-label="私信，尚未开放"]').attributes('disabled')).toBeDefined();
 expect(wrapper.get('.portal-tools').text()).toContain('待开放');
});
it('separates personal qualification from operational workspace and browse footers',async()=>{
 const pinia=createPinia();useSessionStore(pinia).user={id:'1',roles:['ADMIN'],permissions:['system:user:manage','knowledge:review']} as User;
 const router=createRouter({history:createMemoryHistory(),routes:['/','/knowledge','/community','/contribute','/reviews','/admin'].map(path=>({path,component:{template:'<div />'}}))});
 await router.push('/');await router.isReady();
 const wrapper=mount(PortalLayout,{global:{plugins:[pinia,router],stubs:{AccountMenu:true,RouterView:true}}});wrappers.push(wrapper);
 expect(wrapper.find('a[href="/applications"]').exists()).toBe(false);
 expect(wrapper.find('.workspace-links a[href="/contribute"]').exists()).toBe(true);
 expect(wrapper.find('.workspace-links a[href="/admin"]').exists()).toBe(true);
 expect(wrapper.find('.site-footer a[href="/contribute"]').exists()).toBe(false);
 expect(wrapper.findAll('.site-footer a')).toHaveLength(1);
});
