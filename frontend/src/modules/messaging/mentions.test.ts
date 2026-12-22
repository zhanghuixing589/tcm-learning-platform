import {it,expect,vi,afterEach} from 'vitest'
import {mount,flushPromises} from '@vue/test-utils'
import {defineComponent,ref} from 'vue'
import {api} from '../../shared/api/client'
import {rebase,type Mark} from './mentions'
import MentionMenu from './MentionMenu.vue'

afterEach(()=>{vi.restoreAllMocks();vi.useRealTimers()})
it('keeps UTF-16 ranges through prefix edits and drops edited tokens',()=>{
  const mark={userId:'23',start:2,end:5}
  expect(rebase([mark],'🌱@同学','前🌱@同学')).toEqual([{...mark,start:3,end:6}])
  expect(rebase([mark],'🌱@同学','🌱@他人')).toEqual([])
})
it('only binds the explicitly selected user even with identical names',async()=>{
  vi.useFakeTimers()
  vi.spyOn(api.http,'get').mockResolvedValue({data:{data:[{id:'11',nickname:'同学'},{id:'12',nickname:'同学'}]}})
  const host=defineComponent({
    components:{MentionMenu},setup(){return {text:ref(''),marks:ref<Mark[]>([])}},
    template:'<textarea id="mention-test" v-model="text"/><MentionMenu input-id="mention-test" :max="5" v-model:marks="marks"/>'
  })
  const w=mount(host,{attachTo:document.body})
  await w.get('textarea').setValue('🌱@同')
  await vi.advanceTimersByTimeAsync(180)
  await flushPromises()
  expect(w.vm.marks).toEqual([])
  await w.findAll('.mention-list button')[1].trigger('click')
  await flushPromises()
  expect(w.vm.text).toBe('🌱@同学 ')
  expect(w.vm.marks).toEqual([{userId:'12',start:2,end:5}])
  w.unmount()
})
