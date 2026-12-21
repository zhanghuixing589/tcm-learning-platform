import { describe,expect,it,vi,afterEach } from 'vitest'
import { defineComponent,ref } from 'vue'
import { mount,flushPromises } from '@vue/test-utils'
import { badge,continuous,provideUpdates } from './realtime'
import { directApi,type Delta,type Summary } from './directApi'

afterEach(()=>{vi.restoreAllMocks();vi.useRealTimers()})

describe('message synchronization',()=>{
  const page=(seq:string[]):Delta=>({
    events:seq.map(userSeq=>({eventId:userSeq,userSeq,type:'DM_NEW',objectId:'4',objectType:'CONVERSATION',version:userSeq})),
    nextCursor:seq.at(-1)??'0',hasMore:false,snapshotVersion:seq.at(-1)??'0'
  })
  it('checks ordered ranges without rounding large ids',()=>{
    expect(continuous('9007199254740992',page(['9007199254740993']))).toBe(true)
    expect(continuous('1',page(['3']))).toBe(false)
    expect(continuous('1',page(['2','2']))).toBe(false)
    expect(continuous('1',page(['3','2']))).toBe(false)
    expect(continuous('1',{...page(['2']),snapshotVersion:'5'})).toBe(false)
    expect(badge(99)).toBe('99')
    expect(badge(100)).toBe('99+')
  })
  it('drops late counts on account switch and replaces duplicate hints with the server snapshot',async()=>{
    vi.useFakeTimers()
    const user=ref('1')
    let finish!:(s:Summary)=>void
    const delayed=new Promise<Summary>(resolve=>{finish=resolve})
    vi.spyOn(directApi,'summary').mockReturnValueOnce(delayed).mockResolvedValue({version:'2',dmCount:4} as Summary)
    vi.spyOn(directApi,'ticket').mockRejectedValue(new Error('offline'))
    const pull=vi.spyOn(directApi,'sync').mockResolvedValue(page(['2']))
    const w=mount(defineComponent({
      setup(){return {summary:provideUpdates(ref(true),()=>user.value)}},
      template:'<div>{{summary?.dmCount}}</div>'
    }))
    user.value='2'
    await flushPromises()
    finish({version:'20',dmCount:88} as Summary)
    await flushPromises()
    expect(w.text()).toBe('4')
    window.dispatchEvent(new Event('online'))
    await flushPromises()
    expect(pull).toHaveBeenCalledWith('2')
    expect(w.text()).toBe('4')
    user.value=''
    await flushPromises()
    expect(w.text()).toBe('')
    w.unmount()
    expect(vi.getTimerCount()).toBe(0)
  })
})
