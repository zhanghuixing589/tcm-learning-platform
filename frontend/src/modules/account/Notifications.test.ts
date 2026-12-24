import {flushPromises,mount} from '@vue/test-utils';
import {createPinia} from 'pinia';
import {createMemoryHistory,createRouter} from 'vue-router';
import {afterEach,expect,it,vi} from 'vitest';
import {useSessionStore} from '../../shared/stores/session';
import {notificationApi} from './notificationApi';
import NotificationBell from '../../app/NotificationBell.vue';
import NotificationsView from './NotificationsView.vue';

afterEach(()=>vi.restoreAllMocks());
async function context(){const pinia=createPinia(),session=useSessionStore(pinia);session.user={id:'one',permissions:[],roles:[]} as never;const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{template:'<div />'}},{path:'/account/notifications',component:NotificationsView},{path:'/messages/notifications/:category?',component:NotificationsView}]});await router.push('/');return{pinia,session,router};}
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

const base={id:'41',kind:'BOOKMARK',category:'INTERACTION',subcategory:'REACTIONS',eventVersion:'22',
  title:'有人收藏了你的作品',body:'查看相关内容',relativePath:'/resources/1',readAt:null,
  createdAt:'2026-12-22T01:00:00Z',activeCount:20,newCount:5}
const page={page:1,pageSize:20,total:1,snapshot:'801',items:[base]}

it('opens ten recent items without reading them and uses the displayed snapshot for a category read',async()=>{
  const {pinia,router}=await context()
  vi.spyOn(notificationApi,'count').mockResolvedValue(1)
  const list=vi.spyOn(notificationApi,'list').mockResolvedValue(page)
  const read=vi.spyOn(notificationApi,'read').mockResolvedValue(base)
  const all=vi.spyOn(notificationApi,'readAll').mockResolvedValue({} as never)
  const w=mount(NotificationBell,{attachTo:document.body,global:{plugins:[pinia,router]}})
  await w.get('a').trigger('click')
  await flushPromises()
  expect(list).toHaveBeenCalledWith(1,'ALL','ALL',undefined,10)
  expect(read).not.toHaveBeenCalled()
  expect(all).not.toHaveBeenCalled()
  await w.findAll('nav button')[1].trigger('click')
  await flushPromises()
  await w.get('header button').trigger('click')
  await flushPromises()
  expect(all).toHaveBeenCalledWith('801','INTERACTION')
  await w.get('a').trigger('keydown',{key:'Escape'})
  expect(w.find('.notice-pop').exists()).toBe(false)
  w.unmount()
})

it('keeps bookmark identities out of the card and confirms the displayed version',async()=>{
  const {pinia,router}=await context()
  const list=vi.spyOn(notificationApi,'list').mockResolvedValue(page)
  vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
  const read=vi.spyOn(notificationApi,'read').mockResolvedValue(base)
  await router.push('/account/notifications?status=UNREAD&page=2')
  const w=mount(NotificationsView,{global:{plugins:[pinia,router]}})
  await flushPromises()
  expect(list).toHaveBeenCalledWith(2,'UNREAD','ALL',undefined)
  expect(w.text()).toContain('20 人收藏')
  expect(w.find('.notice-people').exists()).toBe(false)
  await w.findAll('button').find(b=>b.text()==='标为已读')!.trigger('click')
  await flushPromises()
  expect(read).toHaveBeenCalledWith('41',expect.objectContaining({eventVersion:'22',activeCount:20}))
  w.unmount()
})

it('folds the sixth same-day follow and never offers deletion for business notices',async()=>{
  const {pinia,router}=await context()
  const items=Array.from({length:6},(_,i)=>({...base,id:String(i+1),kind:'FOLLOW',subcategory:'FOLLOWS',title:'关注'+i}))
  items.push({...base,category:'BUSINESS',kind:'REVIEW_RESULT',title:'审核结果'})
  vi.spyOn(notificationApi,'list').mockResolvedValue({...page,items,total:7})
  vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
  await router.push('/account/notifications')
  const w=mount(NotificationsView,{global:{plugins:[pinia,router]}})
  await flushPromises()
  expect(w.findAll('.notice-card')).toHaveLength(1)
  expect(w.find('[type=checkbox]').exists()).toBe(false)
  await w.get('.notice-collapse').trigger('click')
  expect(w.findAll('.notice-card')).toHaveLength(7)
  expect(w.findAll('[type=checkbox]')).toHaveLength(6)
  w.unmount()
})

it('keeps a split day collapsed on the last page and labels the local count',async()=>{
  const {pinia,router}=await context()
  const item={...base,kind:'FOLLOW',subcategory:'FOLLOWS',dayFollowCount:6,title:'新增关注'}
  vi.spyOn(notificationApi,'list').mockResolvedValue({...page,page:2,pageSize:5,total:6,items:[item]})
  vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
  await router.push('/account/notifications?page=2')
  const w=mount(NotificationsView,{global:{plugins:[pinia,router]}})
  await flushPromises()
  const toggle=w.get('.notice-collapse')
  expect(toggle.text()).toContain('6 人关注了你（本页 1 人）')
  expect(w.find('.notice-card').exists()).toBe(false)
  await toggle.trigger('click')
  expect(w.findAll('.notice-card')).toHaveLength(1)
  w.unmount()
})

it('keeps acknowledgement separate from reading and sends the delivered announcement version',async()=>{
  const {pinia,router}=await context()
  const notice={...base,category:'SYSTEM',subcategory:'ANNOUNCEMENTS',kind:'ANNOUNCEMENT',priority:'IMPORTANT',
    title:'维护安排',readAt:base.createdAt,requiresAck:true,announcementVersionId:'987',relativePath:null}
  const list=vi.spyOn(notificationApi,'list').mockResolvedValue({...page,items:[notice]})
  vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
  const ack=vi.spyOn(notificationApi,'acknowledge').mockResolvedValue(notice)
  await router.push('/account/notifications')
  const w=mount(NotificationsView,{global:{plugins:[pinia,router]}})
  await flushPromises()
  expect(w.text()).toContain('重要')
  expect(ack).not.toHaveBeenCalled()
  list.mockResolvedValue({...page,items:[{...notice,acknowledgedAt:base.createdAt}]})
  await w.findAll('button').find(b=>b.text()==='我已知悉')!.trigger('click')
  await flushPromises()
  expect(ack).toHaveBeenCalledWith('41','987')
  expect(w.text()).toContain('已确认知悉')
  w.unmount()
})

it('groups comments with mentions and expands secondary categories on demand',async()=>{
  const {pinia,router}=await context()
  const list=vi.spyOn(notificationApi,'list').mockResolvedValue(page)
  const all=vi.spyOn(notificationApi,'readAll').mockResolvedValue({} as never)
  vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
  await router.push('/messages/notifications')
  const w=mount(NotificationsView,{global:{plugins:[pinia,router]}})
  await flushPromises()
  expect(list).toHaveBeenCalledWith(1,'ALL','INTERACTION','COMMENTS_MENTIONS')
  expect(w.get('.notice-tabs [aria-current]').text()).toBe('评论和@')
  expect(w.find('#notice-extra').exists()).toBe(false)
  await w.findAll('button').find(b=>b.text()==='当前分类已读')!.trigger('click')
  await flushPromises()
  expect(all).toHaveBeenCalledWith('801','INTERACTION','COMMENTS_MENTIONS')
  await w.get('.notice-tabs button').trigger('click')
  await w.get('#notice-extra a[href$="/business"]').trigger('click')
  await flushPromises()
  expect(w.find('#notice-extra').exists()).toBe(false)
  expect(w.text()).toContain('知识贡献')
  expect(w.text()).not.toContain('工作任务')
  expect(list).toHaveBeenLastCalledWith(1,'ALL','BUSINESS',undefined)
  await router.push('/messages/notifications/mentions')
  await flushPromises()
  expect(list).toHaveBeenLastCalledWith(1,'ALL','INTERACTION','MENTIONS')
  w.unmount()
})
