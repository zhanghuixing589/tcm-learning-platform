import {flushPromises,mount} from '@vue/test-utils';
import {createPinia} from 'pinia';
import {createMemoryHistory,createRouter} from 'vue-router';
import {afterEach,expect,it,vi} from 'vitest';
import {useSessionStore} from '../../shared/stores/session';
import {notificationApi} from './notificationApi';
import NotificationBell from '../../app/NotificationBell.vue';
import NotificationsView from './NotificationsView.vue';

afterEach(()=>vi.restoreAllMocks());
async function context(){const pinia=createPinia(),session=useSessionStore(pinia);session.user={id:'one',permissions:[],roles:[]} as never;const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{template:'<div />'}},{path:'/account/notifications',component:NotificationsView}]});await router.push('/');return{pinia,session,router};}
it('drops the previous account unread count and keeps failures distinct from zero',async()=>{
 let resolve!:(value:number)=>void;vi.spyOn(notificationApi,'count').mockImplementationOnce(()=>new Promise(r=>{resolve=r;})).mockRejectedValueOnce(new Error('Network unavailable'));
 const {pinia,session,router}=await context();const wrapper=mount(NotificationBell,{global:{plugins:[pinia,router]}});session.user={id:'two',permissions:[],roles:[]} as never;await flushPromises();resolve(18);await flushPromises();expect(wrapper.text()).not.toContain('18');expect(wrapper.text()).not.toContain('0 条未读');wrapper.unmount();
});
it('clears old notification content on logout and does not accept a late list',async()=>{
 let resolve!:(value:Awaited<ReturnType<typeof notificationApi.list>>)=>void;vi.spyOn(notificationApi,'list').mockImplementation(()=>new Promise(r=>{resolve=r;}));const {pinia,session,router}=await context();await router.push('/account/notifications');const wrapper=mount(NotificationsView,{global:{plugins:[pinia,router]}});session.user=null;await flushPromises();resolve({page:1,pageSize:20,total:1,items:[{id:'1',kind:'COMMUNITY_DECISION',title:'Private notice',body:'Private result',relativePath:'/account/community/cases/1',readAt:null,createdAt:'2026-12-05T01:00:00Z'}]});await flushPromises();expect(wrapper.text()).not.toContain('Private result');wrapper.unmount();
});

it('offers published and author routes only for unambiguous publication notifications', async () => {
  const {publishedDraftPath} = await import('./notificationApi');
  const notification = {id:'1', kind:'REVIEW_RESULT', title:'审核结果', body:'', readAt:null,createdAt:'',relativePath:'/knowledge/12'};
  expect(publishedDraftPath(notification)).toBe('/contribute/knowledge/12');
  for (const relativePath of ['/contribute/knowledge/12','/contribute/sources/2','//outside','/knowledge/12?next=x',null])
    expect(publishedDraftPath({...notification,relativePath})).toBeNull();
  expect(publishedDraftPath({...notification,kind:'POST_COMMENT'})).toBeNull();
});
