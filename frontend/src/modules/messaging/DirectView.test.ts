import { afterEach, expect, it, vi } from 'vitest'
import { DOMWrapper, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { ref } from 'vue'
import { createPinia } from 'pinia'
import { useSessionStore } from '../../shared/stores/session'
import type { User } from '../../shared/api/types'
import * as realtime from './realtime'
import { directApi, type History, type ShareType, type Summary, type Incoming } from './directApi'
import {notificationApi} from '../account/notificationApi'
import {stickers} from './stickers'
import SharePicker from './SharePicker.vue'
import DirectView from './DirectView.vue'

const enabled = ref<boolean|null>(true)
vi.mock('./availability',()=>({useMessaging:()=>enabled}))
const wrappers: VueWrapper[]=[]
afterEach(()=>{ localStorage.clear(); wrappers.splice(0).forEach(w=>w.unmount());vi.restoreAllMocks();enabled.value=true })

function history(action:History['conversation']['action']='CHAT',content='课堂讨论'): History {
  return {conversation:{id:'10',peer:{id:'2',nickname:'学友',avatarUrl:null},action,preview:null,lastMessageAt:null},
    items:[{id:'31',seqNo:'1',status:'ACTIVE',messageType:'TEXT',conversationId:'10',senderId:'2',contentText:content,createdAt:'2026-12-19T08:00:00Z'}],
    nextBeforeSeq:null,hasMore:false}
}
async function mountInbox(path='/messages/chats/10') {
  const pinia=createPinia(), session=useSessionStore(pinia)
  session.user={id:'1'} as User
  const router=createRouter({history:createMemoryHistory(),routes:[
    '/messages/chats/:conversationId?','/messages/requests','/messages/settings','/messages/cases','/messages/notifications','/account/notifications','/users/:id','/knowledge/:id','/community/posts/:id','/community/circles/:id','/science/resources/:id',
  ].map(path=>({path,component:DirectView}))})
  await router.push(path)
  await router.isReady()
  vi.spyOn(directApi,'requests').mockResolvedValue({items:[],page:1,pageSize:20,total:0})
  vi.spyOn(directApi,'recent').mockResolvedValue([])
  const wrapper=mount(DirectView,{global:{plugins:[router,pinia]}})
  wrappers.push(wrapper)
  await flushPromises()
  return {wrapper,session,router}
}

it('does not request private data when the capability is off',async()=>{
  enabled.value=false
  const {wrapper}=await mountInbox()
  expect(wrapper.text()).toContain('暂未开放')
  expect(directApi.recent).not.toHaveBeenCalled()
})
it('keeps failed text and reuses its idempotency key, including IME selection',async()=>{
  vi.spyOn(directApi,'history').mockResolvedValue(history())
  const send=vi.spyOn(directApi,'send').mockRejectedValue(new Error('请稍后再试'))
  const {wrapper}=await mountInbox()
  const input=wrapper.get('textarea')
  await input.setValue('你好')
  await input.trigger('keydown',{key:'Enter',isComposing:true})
  await input.trigger('keydown',{key:'Enter',shiftKey:true})
  expect(send).not.toHaveBeenCalled()
  await input.trigger('keydown',{key:'Enter'})
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('请稍后再试')
  expect(input.element.value).toBe('你好')
  await input.trigger('keydown',{key:'Enter'})
  await flushPromises()
  expect(send).toHaveBeenCalledTimes(2)
  expect(send.mock.calls[1][2]).toBe(send.mock.calls[0][2])
})
it('restores only drafts owned by the current user and conversation',async()=>{
  vi.spyOn(directApi,'history').mockResolvedValue(history())
  const {wrapper,session}=await mountInbox()
  await wrapper.get('textarea').setValue('笔记')
  session.user={id:'3'} as User
  await flushPromises()
  expect(wrapper.get('textarea').element.value).toBe('')
  await wrapper.get('textarea').setValue('我的草稿')
  session.user={id:'1'} as User
  await flushPromises()
  expect(wrapper.get('textarea').element.value).toBe('笔记')
  await mountInbox('/messages/chats/20').then(({wrapper})=>expect(wrapper.get('textarea').element.value).toBe(''))
})
it('changes the retry key when a quote is removed',async()=>{
  const h=history()
  h.conversation.active=true
  vi.spyOn(directApi,'history').mockResolvedValue(h)
  const spy=vi.spyOn(directApi,'send').mockRejectedValue(new Error('失败'))
  const {wrapper}=await mountInbox()
  await wrapper.get('.dm-dots').trigger('click')
  await wrapper.findAll('button').find(b=>b.text()==='引用')!.trigger('click')
  await wrapper.get('textarea').setValue('收到')
  await wrapper.get('.dm-compose').trigger('submit')
  await flushPromises()
  await wrapper.get('.dm-quote').trigger('click')
  await wrapper.get('.dm-compose').trigger('submit')
  await flushPromises()
  expect(spy.mock.calls[0][3]).toBe('31')
  expect(spy.mock.calls[1][3]).toBeUndefined()
  expect(spy.mock.calls[0][2]).not.toBe(spy.mock.calls[1][2])
})
it('discards private late history when switching accounts',async()=>{
  let resolve!:(value:History)=>void
  vi.spyOn(directApi,'history').mockImplementationOnce(()=>new Promise(r=>{resolve=r})).mockResolvedValue(history('UNAVAILABLE','新会话'))
  const {wrapper,session}=await mountInbox()
  session.user={id:'3'} as User
  await flushPromises()
  resolve(history('CHAT','之前的会话'))
  await flushPromises()
  expect(wrapper.text()).not.toContain('之前的会话')
  expect(wrapper.text()).toContain('新会话')
  expect(wrapper.find('textarea').exists()).toBe(false)
})
it('limits a renewed request to 200 characters without exposing the rejection',async()=>{
  vi.spyOn(directApi,'history').mockResolvedValue(history('REQUEST_AGAIN'))
  const {wrapper}=await mountInbox()
  expect(wrapper.text()).toContain('可重新发送一条请求')
  expect(wrapper.text()).not.toContain('拒绝')
  await wrapper.get('textarea').setValue('学'.repeat(201))
  expect(wrapper.get('.dm-compose .dm-primary').attributes('disabled')).toBeDefined()
})
it('saves scope by version and restores the previous value on failure',async()=>{
  vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
  vi.spyOn(directApi,'settings').mockResolvedValue({dmScope:'EVERYONE',lockVersion:4})
  vi.spyOn(directApi,'blocks').mockResolvedValue([])
  const save=vi.spyOn(directApi,'save').mockRejectedValue(new Error('已更新'))
  const {wrapper}=await mountInbox('/messages/settings')
  await wrapper.get('select').setValue('NOBODY')
  await flushPromises()
  expect(save).toHaveBeenCalledWith({dmScope:'NOBODY',lockVersion:4})
  expect(wrapper.get('select').element.value).toBe('EVERYONE')
  expect(wrapper.get('[role="alert"]').text()).toBe('已更新')
})

it.each([
  ['HERB','/knowledge/81'],['FORMULA','/knowledge/81'],['CONCEPT','/knowledge/81'],
  ['SCIENCE','/science/resources/81?revisionId=13'],['USER','/users/81'],
  ['POST','/community/posts/81'],['CIRCLE','/community/circles/81']
])('rechecks %s before opening its public detail',async(type,path)=>{
  const h=history()
  const card={targetType:type as ShareType,targetId:'81',targetVersionId:'13',title:'公开名称',
    note:'附言',summary:'最新摘要',cover:null,updated:true}
  Object.assign(h.items[0],{messageType:'SHARE',contentText:null,share:card})
  vi.spyOn(directApi,'history').mockResolvedValue(h)
  const check=vi.spyOn(directApi,'card').mockResolvedValue(card)
  const {wrapper,router}=await mountInbox()
  expect(wrapper.text()).toContain('内容已更新')
  await wrapper.get('.dm-card').trigger('click')
  await flushPromises()
  expect(check).toHaveBeenCalledWith('10','31')
  expect(router.currentRoute.value.fullPath).toBe(path)
})

it('discards stale card fields when access is lost but retains the note',async()=>{
  const h=history()
  const card={targetType:'POST' as const,targetId:'81',targetVersionId:'13',title:'旧名称',
    note:'单独附言',summary:'旧摘要',cover:null,updated:false}
  Object.assign(h.items[0],{messageType:'SHARE',contentText:null,share:card})
  vi.spyOn(directApi,'history').mockResolvedValue(h)
  vi.spyOn(directApi,'card').mockResolvedValue({...card,targetType:null,targetId:null,targetVersionId:null,title:null,summary:null})
  const {wrapper,router}=await mountInbox()
  await wrapper.get('.dm-card').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('该内容已失效')
  expect(wrapper.text()).toContain('单独附言')
  expect(wrapper.text()).not.toMatch(/旧名称|旧摘要/)
  expect(wrapper.find('.dm-card').exists()).toBe(false)
  expect(router.currentRoute.value.path).toBe('/messages/chats/10')
})

it.each(['HERB','FORMULA','CONCEPT','POST','USER','SCIENCE','CIRCLE'] as ShareType[])(
  'sends only the %s reference and note from both entry points',async targetType=>{
    const pinia=createPinia(),session=useSessionStore(pinia)
    session.user={id:'1'} as User
    const target={targetType,targetId:'81',targetVersionId:['CIRCLE','USER'].includes(targetType)?null:'12'}
    const card={...target,title:'公开标题',summary:'摘要',cover:null,updated:false,note:null}
    vi.spyOn(directApi,'targets').mockResolvedValue([card])
    vi.spyOn(directApi,'recipients').mockResolvedValue({items:[history().conversation],hasMore:false})
    const send=vi.spyOn(directApi,'share').mockResolvedValue(history().items[0])
    for(const props of [{target},{conversation:'10'}]){
      const w=mount(SharePicker,{props,global:{plugins:[pinia]}})
      wrappers.push(w)
      const dialog=document.querySelector<HTMLDialogElement>('dialog[aria-label="站内分享"]')!
      const modal=new DOMWrapper(dialog)
      dialog.showModal=()=>{dialog.open=true}
      dialog.close=()=>{dialog.open=false}
      await w.get('button').trigger('click')
      await flushPromises()
      await modal.get('section button').trigger('click')
      await modal.get('textarea').setValue('附言')
      await modal.get('.send').trigger('click')
      await flushPromises()
      expect(send).toHaveBeenLastCalledWith('10',{...target,note:'附言'},expect.any(String))
      expect(w.emitted('sent')).toHaveLength(1)
      expect(dialog.open).toBe(false)
      wrappers.pop()?.unmount()
    }
    expect(send).toHaveBeenCalledTimes(2)
  })

it('does not request desktop permission again after denial or persist the failed toggle',async()=>{
  const requestPermission=vi.fn()
  vi.stubGlobal('Notification',{permission:'denied',requestPermission})
  try{
    vi.spyOn(notificationApi,'preferences').mockResolvedValue({mentionScope:'EVERYONE',disabled:[],muted:[]})
    vi.spyOn(directApi,'settings').mockResolvedValue({dmScope:'EVERYONE',lockVersion:4,options:{
      requestAlert:true,previewEnabled:false,toastEnabled:true,badgeEnabled:true,dmSound:false,noticeSound:false,
      desktopEnabled:false,saveDrafts:true,announcementsEnabled:true,circlesEnabled:true,tasksEnabled:true,
      sendShortcut:'ENTER',retentionMode:'OFF',quietMode:'OFF',quietStart:'22:00',quietEnd:'08:00'
    }})
    vi.spyOn(directApi,'blocks').mockResolvedValue([])
    const save=vi.spyOn(directApi,'save')
    const {wrapper}=await mountInbox('/messages/settings')
    const tabs=wrapper.findAll('.notice-tabs button')
    expect(wrapper.text()).toContain('自动保存本地草稿')
    await tabs[2].trigger('click')
    expect(wrapper.text()).toContain('黑名单为空')
    await tabs[1].trigger('click')
    expect(wrapper.text()).toContain('暂停提醒')
    const input=wrapper.findAll('label').find(n=>n.text().includes('桌面通知'))!.get('input')
    await input.setValue(true)
    expect(input.element.checked).toBe(false)
    expect(requestPermission).not.toHaveBeenCalled()
    expect(save).not.toHaveBeenCalled()
    expect(wrapper.get('[role="alert"]').text()).toContain('未授权')
  }finally{vi.unstubAllGlobals()}
})

it('only acknowledges the unread snapshot, including muted rows outside the recent page',async()=>{
  const summary=ref<Summary|null>({
    version:'4',dmCount:2,requestCount:1,notificationCount:1,byCategory:{},bySubcategory:{},
    conversations:{
      '10':{count:1,firstSeq:'7',lastSeq:'7',muted:false},
      '11':{count:2,firstSeq:'4',lastSeq:'8',muted:true}
    }
  })
  const refresh=vi.fn()
  vi.spyOn(realtime,'useUpdates').mockReturnValue({connected:true,summary,refresh})
  const read=vi.spyOn(directApi,'read').mockImplementation(async(_,data)=>{
    summary.value!.conversations['11'].lastSeq='9'
    return {version:'5',readThroughSeq:data.readThroughSeq!}
  })
  const {wrapper}=await mountInbox('/messages/chats')
  await wrapper.get('.dm-read-all').trigger('click')
  await flushPromises()
  expect(read.mock.calls).toEqual([['10',{readThroughSeq:'7'}],['11',{readThroughSeq:'8'}]])
  expect(refresh).toHaveBeenCalled()
})

it('keeps strangers under recent chats and loads the private list only when entered',async()=>{
  const {wrapper,router}=await mountInbox('/messages/chats')
  expect(wrapper.find('.dm-nav a[href="/messages/requests"]').exists()).toBe(false)
  expect(wrapper.get('.dm-recent .dm-strangers').text()).toContain('陌生人消息')
  expect(directApi.requests).not.toHaveBeenCalled()
  const item:Incoming={id:'42',conversationId:'10',peer:history().conversation.peer,contentText:'想请教读书方法',
    createdAt:new Date().toISOString(),status:'PENDING',lockVersion:0}
  vi.mocked(directApi.requests).mockResolvedValue({items:[item],page:1,pageSize:20,total:1})
  const decide=vi.spyOn(directApi,'decide').mockRejectedValueOnce(new Error('失败')).mockResolvedValue({conversationId:'10'})
  vi.spyOn(directApi,'history').mockResolvedValue(history())
  await router.push('/messages/requests')
  await flushPromises()
  expect(wrapper.get('.dm-stranger-list').text()).not.toContain(item.contentText)
  await wrapper.get('.dm-stranger-list .dm-person').trigger('click')
  expect(wrapper.get('.dm-bubble').text()).toBe(item.contentText)
  expect(decide).not.toHaveBeenCalled()
  await wrapper.get('textarea').setValue('一起讨论')
  await wrapper.get('textarea').trigger('keydown',{key:'Enter',isComposing:true})
  expect(decide).not.toHaveBeenCalled()
  await wrapper.get('.dm-stranger-compose').trigger('submit')
  await flushPromises()
  expect(wrapper.get('textarea').element.value).toBe('一起讨论')
  expect(wrapper.find('[role=alert]').exists()).toBe(true)
  await wrapper.get('.dm-stranger-compose').trigger('submit')
  await flushPromises()
  expect(decide.mock.calls[1]).toEqual([item,true,'一起讨论',decide.mock.calls[0][3]])
  expect(router.currentRoute.value.path).toBe('/messages/chats/10')
})

it('shows processed strangers without an invitation or a reply form',async()=>{
  const {wrapper}=await mountInbox('/messages/requests')
  vi.mocked(directApi.requests).mockResolvedValue({items:[{id:'42',conversationId:'10',peer:history().conversation.peer,
    contentText:null,createdAt:new Date().toISOString(),status:'REJECTED',lockVersion:1}],page:1,pageSize:20,total:1})
  await wrapper.get('.dm-stranger-list header button').trigger('click')
  await flushPromises()
  expect(directApi.requests).toHaveBeenLastCalledWith(true,1)
  await wrapper.get('.dm-stranger-list .dm-person').trigger('click')
  expect(wrapper.get('.dm-stranger-detail').text()).toContain('已拒绝')
  expect(wrapper.find('.dm-stranger-compose').exists()).toBe(false)
  await wrapper.get('[aria-label="返回陌生人消息"]').trigger('click')
  expect(wrapper.get('.dm-stranger-list').text()).toContain('已处理的消息')
})

it('inserts Unicode at the selection and prevents stickers in first contact',async()=>{
  vi.spyOn(directApi,'history').mockResolvedValue(history('REQUEST'))
  const catalog=vi.spyOn(stickers,'list')
  const send=vi.spyOn(directApi,'send').mockRejectedValue(new Error('offline'))
  const {wrapper}=await mountInbox()
  const input=wrapper.get('textarea')
  await input.setValue('你好')
  input.element.setSelectionRange(1,1)
  await wrapper.get('[aria-label="表情"]').trigger('click')
  await wrapper.findAll('.stickers nav button')[1].trigger('click')
  expect(catalog).not.toHaveBeenCalled()
  await wrapper.findAll('.stickers nav button')[0].trigger('click')
  await wrapper.findAll('.dm-emoji button')[0].trigger('click')
  await wrapper.get('.dm-compose').trigger('submit')
  expect(send.mock.calls[0][1]).toBe('你😊好')
  expect(send.mock.calls[0][5]).toBeUndefined()
})

it('keeps text during sticker retry and does not fetch blocked history',async()=>{
  const h=history()
  Object.assign(h.items[0],{messageType:'STICKER',contentText:null,stickerId:null})
  vi.spyOn(directApi,'history').mockResolvedValue(h)
  const image=vi.spyOn(stickers,'image').mockRejectedValue(new Error('offline'))
  const send=vi.spyOn(directApi,'send').mockRejectedValue(new Error('offline'))
  const pack={id:'1',name:'小芽',sortOrder:0,status:'ON' as const,version:0}
  vi.spyOn(stickers,'list').mockResolvedValue({packs:[pack],items:[{...pack,id:'9',packId:'1',name:'开心',favorite:1}]})
  const {wrapper}=await mountInbox()
  expect(wrapper.text()).toContain('表情已屏蔽')
  expect(image).not.toHaveBeenCalled()
  await wrapper.get('textarea').setValue('稍后发')
  await wrapper.get('[aria-label="表情"]').trigger('click')
  await wrapper.findAll('.stickers nav button')[2].trigger('click')
  await flushPromises()
  for(let i=0;i<2;i++){
    await wrapper.get('[aria-label="发送开心"]').trigger('click')
    await flushPromises()
  }
  expect(send.mock.calls[0][5]).toBe('9')
  expect(send.mock.calls[0][1]).toBe('')
  expect(send.mock.calls[1]).toEqual(send.mock.calls[0])
  expect(wrapper.get('textarea').element.value).toBe('稍后发')
})
