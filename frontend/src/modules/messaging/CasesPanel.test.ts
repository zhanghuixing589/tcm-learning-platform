import { afterEach, expect, it, vi } from 'vitest'
import { mount,flushPromises } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { useSessionStore } from '../../shared/stores/session'
import type { User } from '../../shared/api/types'
import * as api from './caseApi'
import CasesPanel from './CasesPanel.vue'
import ReportDialog from './ReportDialog.vue'

afterEach(()=>vi.restoreAllMocks())
const global={stubs:{RouterLink:true}}
it('keeps report input on failure and submits IDs only with opt-in blocking',async()=>{
  Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:vi.fn()})
  const submit=vi.spyOn(api,'submit').mockRejectedValueOnce(new Error('failed')).mockResolvedValue({id:'8'})
  const wrapper=mount(ReportDialog,{global,props:{actor:'1',conversation:'10',initial:['31'],items:[
    {id:'31',seqNo:'1',senderId:'2',conversationId:'10',contentText:'fixture',createdAt:'',messageType:'TEXT',status:'ACTIVE'}
  ]}})
  await wrapper.get('select').setValue('SPAM')
  await wrapper.get('textarea').setValue('details')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(wrapper.get('textarea').element.value).toBe('details')
  expect(wrapper.find('[role=alert]').exists()).toBe(true)
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(submit.mock.calls[0][2]).toBe(submit.mock.calls[1][2])
  expect(submit.mock.calls[0][1]).toMatchObject({messageIds:['31'],blockAlso:false})
  expect(JSON.stringify(submit.mock.calls[0][1])).not.toContain('fixture')
  expect(wrapper.text()).toContain('#8')
  wrapper.unmount()
})
it('does not offer claim or evidence to a conflicted reviewer',async()=>{
  const pinia=createPinia()
  useSessionStore(pinia).user={id:'1',permissions:['message:case:manage']} as unknown as User
  const item={id:'9',status:'MAJOR',mine:false,canClaim:false,createdAt:'2026-12-23T00:00:00Z'}
  const get=vi.spyOn(api,'query').mockResolvedValueOnce([]).mockResolvedValueOnce([item]).mockResolvedValueOnce(item)
  const wrapper=mount(CasesPanel,{global:{...global,plugins:[pinia]}})
  await flushPromises()
  await wrapper.findAll('nav button')[2].trigger('click')
  await flushPromises()
  await wrapper.get('.row').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('不得自审')
  expect(wrapper.text()).not.toContain('批准永久禁发')
  expect(get).toHaveBeenCalledTimes(3)
  wrapper.unmount()
})

it('keeps the message navigation and distinguishes empty reports, errors and penalties',async()=>{
  const pinia=createPinia()
  useSessionStore(pinia).user={id:'1',permissions:[]} as unknown as User
  vi.spyOn(api,'query').mockResolvedValueOnce([]).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce([])
  const wrapper=mount(CasesPanel,{global:{...global,plugins:[pinia]}})
  await flushPromises()
  expect(wrapper.get('.notice-side .current').attributes('to')).toBe('/messages/cases')
  expect(wrapper.get('.case-empty').text()).toContain('暂无举报记录')
  const tabs=wrapper.findAll('.notice-tabs button')
  expect(tabs).toHaveLength(2)
  await tabs[1].trigger('click')
  await flushPromises()
  expect(wrapper.find('.case-empty').exists()).toBe(false)
  await wrapper.get('[role=alert] button').trigger('click')
  await flushPromises()
  expect(wrapper.get('.case-empty').text()).toContain('暂无处罚记录')
  wrapper.unmount()
})
