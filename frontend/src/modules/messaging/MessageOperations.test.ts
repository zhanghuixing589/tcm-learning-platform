import {afterEach,expect,it,vi} from 'vitest'
import {flushPromises,mount} from '@vue/test-utils'
import {createPinia} from 'pinia'
import {useSessionStore} from '../../shared/stores/session'
import type {User} from '../../shared/api/types'
import * as api from './caseApi'
import MessageOperations from './MessageOperations.vue'
import {ratio} from './operations'

afterEach(()=>{vi.restoreAllMocks()})
async function render(permissions:string[],items:unknown[]){
  const pinia=createPinia()
  useSessionStore(pinia).user={id:'1',permissions} as User
  vi.spyOn(api,'query').mockResolvedValue(items)
  const view=mount(MessageOperations,{global:{plugins:[pinia]}})
  await flushPromises()
  return view
}
it('disables self review and renders submitted text without interpreting markup',async()=>{
  const v=await render(['notification:review'],[{id:'1',mine:1,state:'REVIEW',payload:{title:'<b>测试</b>'}}])
  expect(v.text()).toContain('<b>测试</b>')
  expect(v.find('b').exists()).toBe(false)
  expect(v.get('article button').attributes('disabled')).toBeDefined()
  expect(v.text()).not.toContain('新建版本')
  v.unmount()
})
it('keeps empty denominators and sensitive lists out of delivery summaries',async()=>{
  expect(ratio(0,0)).toBe('暂无数据')
  expect(ratio(1,4)).toBe('25.0%')
  const v=await render(['notification:delivery:manage'],[{id:'2',total:0,success:0,seen:0,ack:'true',state:'LIVE'}])
  expect(v.text()).toContain('阅读率 暂无数据')
  expect(v.text()).not.toContain('未确认名单')
  v.unmount()
})
it('retains the draft after a failed command',async()=>{
  const v=await render(['notification:manage'],[])
  vi.spyOn(api,'submit').mockRejectedValue(new Error('失败'))
  await v.get('.primary').trigger('click')
  await v.get('textarea').setValue('未保存的内容')
  await v.get('.primary').trigger('click')
  await flushPromises()
  expect(v.find('[role=alert]').exists()).toBe(true)
  expect(v.get('textarea').element.value).toBe('未保存的内容')
  v.unmount()
})
