import {mount,flushPromises} from '@vue/test-utils'
import {ref} from 'vue'
import {createMemoryHistory,createRouter} from 'vue-router'
import MessageToasts from './MessageToasts.vue'
import {directApi,type Change,type Summary} from './directApi'
import * as updates from './realtime'

import {it,expect,vi,afterEach} from 'vitest'
import {quiet,claim} from './alerts'
import type {Options,Settings} from './directApi'

const settings:Settings={dmScope:'EVERYONE',lockVersion:1,
  options:{quietMode:'DAILY',quietStart:'22:00',quietEnd:'08:00'} as Options}
afterEach(()=>{localStorage.clear();vi.restoreAllMocks()})
it.each([['21:59',false],['22:00',true],['23:59',true],['00:00',true],['07:59',true],['08:00',false]])(
  'checks Shanghai quiet hours at %s',(time,result)=>{
    expect(quiet(settings,new Date('2026-12-23T'+time+':00+08:00'))).toBe(result)
  })
it('handles same-day windows and expiration',()=>{
  const now=new Date('2026-12-23T13:00:00+08:00')
  expect(quiet({...settings,options:{...settings.options!,quietStart:'12:00',quietEnd:'14:00'}},now)).toBe(true)
  for(const quietMode of ['H1','H8','H24'] as const){
    const timed={...settings,quietUntil:now.toISOString(),options:{...settings.options!,quietMode}}
    expect(quiet(timed,now)).toBe(false)
    expect(quiet(timed,new Date(+now-1))).toBe(true)
  }
})
it('claims a reminder once per account without storing content',async()=>{
  vi.spyOn(document,'hasFocus').mockReturnValue(true)
  expect(await claim('1','9')).toBe(true)
  expect(await claim('1','9')).toBe(false)
  expect(await claim('2','9')).toBe(true)
  expect(localStorage.getItem('dm:alerts:1')).toBe('["9"]')
})

it('merges same-chat notifications, suppresses delayed previews after a preference change and drops timers',async()=>{
  vi.useFakeTimers()
  vi.spyOn(document,'hasFocus').mockReturnValue(true)
  let receive!:(events:Change[])=>Promise<void>
  const summary=ref({settings:{...settings,options:{quietMode:'OFF',toastEnabled:true}},mutedThreads:[]} as unknown as Summary)
  vi.spyOn(updates,'useUpdates').mockImplementation(fn=>{
    receive=fn!
    return {summary,refresh:()=>{},connected:true}
  })
  const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{}},{path:'/messages/chats/:conversationId',component:{}}]})
  await router.push('/')
  const view=mount(MessageToasts,{props:{actor:'2'},global:{plugins:[router]}})
  const event=(id:string,type='DM_NEW')=>({objectId:'2',objectType:'CONVERSATION',eventId:id,type} as Change)
  const alert=vi.spyOn(directApi,'alert').mockResolvedValue({title:'同学',body:'发来一条新消息'})
  try{
    await receive([event('1'),event('2')])
    await flushPromises()
    expect(alert).toHaveBeenCalledTimes(1)
    expect(view.get('a').attributes('href')).toBe('/messages/chats/2')
    expect(view.text()).toContain('发来一条新消息')
    await receive([event('3')])
    await flushPromises()
    expect(view.findAll('button')).toHaveLength(1)
    await vi.advanceTimersByTimeAsync(4000)
    expect(view.text()).toBe('')
    let resolve!:(hint:{title:string;body:string})=>void
    alert.mockReturnValueOnce(new Promise(done=>{resolve=done}))
    await receive([event('4')])
    await receive([event('5','SETTINGS_CHANGED')])
    resolve({title:'同学',body:'不应展示'})
    await flushPromises()
    expect(view.text()).toBe('')
  }finally{view.unmount();vi.useRealTimers()}
})
