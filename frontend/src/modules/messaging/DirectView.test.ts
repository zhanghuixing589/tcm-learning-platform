import { afterEach, expect, it, vi } from 'vitest'
import { DOMWrapper, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { ref } from 'vue'
import { createPinia } from 'pinia'
import { useSessionStore } from '../../shared/stores/session'
import type { User } from '../../shared/api/types'
import { directApi, type History, type ShareType } from './directApi'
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
    '/messages/chats/:conversationId?','/messages/requests','/messages/settings','/account/notifications','/users/:id','/knowledge/:id','/community/posts/:id','/community/circles/:id','/science/resources/:id',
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
