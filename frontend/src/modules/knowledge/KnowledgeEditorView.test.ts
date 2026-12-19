import {afterEach,expect,it,vi} from 'vitest';
import {mount,flushPromises} from '@vue/test-utils';
import {createRouter,createMemoryHistory} from 'vue-router';
import KnowledgeEditorView from './KnowledgeEditorView.vue';
import {stageApi} from './api';
afterEach(()=>vi.restoreAllMocks());
it('restricts authoring directories to the current type and clears the previous type choice',async()=>{
 vi.spyOn(stageApi,'categories').mockResolvedValue([{id:'c',code:'c',name:'基础理论',type:'CONCEPT'},{id:'h',code:'h',name:'解表药',type:'HERB'}]);
 vi.spyOn(stageApi,'tags').mockResolvedValue([{id:'t',name:'共享标签',active:true}]);
 const router=createRouter({history:createMemoryHistory(),routes:[{path:'/contribute/knowledge/:id',component:KnowledgeEditorView}]});await router.push('/contribute/knowledge/new');
 const wrapper=mount(KnowledgeEditorView,{global:{plugins:[router],stubs:{EvidenceEditor:true,FactsEditor:true,VersionCompare:true}}});await flushPromises();
 const category=()=>wrapper.findAll('select').find(node=>node.findAll('option').some(option=>option.text()==='未分类'))!;
 expect(category().text()).toContain('基础理论');expect(category().text()).not.toContain('解表药');await category().setValue('c');
 await wrapper.get('select[aria-label="知识类型"]').setValue('HERB');await flushPromises();expect(category().text()).toContain('解表药');expect(category().text()).not.toContain('基础理论');expect((category().element as HTMLSelectElement).selectedIndex).toBe(0);expect(wrapper.get('.taxonomy-tags').text()).toContain('共享标签');wrapper.unmount();
});

it('suggests a title and preserves an independently edited title', async () => {
  vi.spyOn(stageApi,'categories').mockResolvedValue([]);
  vi.spyOn(stageApi,'tags').mockResolvedValue([]);
  const router = createRouter({history:createMemoryHistory(),routes:[{path:'/contribute/knowledge/:id',component:KnowledgeEditorView}]});
  await router.push('/contribute/knowledge/new');
  const wrapper = mount(KnowledgeEditorView,{global:{plugins:[router],stubs:{EvidenceEditor:true,FactsEditor:true,VersionCompare:true}}});
  await flushPromises();
  const name = wrapper.get('input[maxlength="160"]');
  const title = wrapper.get('input[maxlength="255"]');
  await name.setValue('青竹');
  await name.setValue('青竹册');
  expect((title.element as HTMLInputElement).value).toBe('青竹册');
  await title.setValue('目录摘记');
  await name.setValue('青竹册第二版');
  expect((title.element as HTMLInputElement).value).toBe('目录摘记');
  wrapper.unmount();
});

it('keeps the saved revision after a failed submit and retries without another create', async () => {
  const {libraryItem} = await import('./libraryTestFixtures');
  const {default: DraftForm} = await import('./KnowledgeDraftForm.vue');
  const draft = {...libraryItem('42'), revisionState:'DRAFT' as const,
    evidence:[{documentId:'1',quoteText:'测试引文',locationLabel:'首段'}]};
  vi.spyOn(stageApi,'categories').mockResolvedValue([]);
  vi.spyOn(stageApi,'tags').mockResolvedValue([]);
  const save = vi.spyOn(stageApi,'saveDraft').mockResolvedValue(draft);
  const submit = vi.spyOn(stageApi,'revisionAction').mockRejectedValueOnce(new Error('冲突'))
    .mockResolvedValue({...draft,revisionState:'IN_REVIEW'});
  const router = createRouter({history:createMemoryHistory(),routes:[{path:'/contribute/knowledge/:id',component:KnowledgeEditorView}]});
  await router.push('/contribute/knowledge/new');
  const wrapper = mount(KnowledgeEditorView,{global:{plugins:[router],stubs:{
    EvidenceEditor:true, FactsEditor:true, VersionCompare:true, ProfessionalClassification:true,
    ElButton:{template:'<button type="button"><slot/></button>'},
  }}});
  await flushPromises();
  wrapper.getComponent(DraftForm).vm.$emit('update:modelValue',draft);
  await flushPromises();
  const button = (text:string) => wrapper.findAll('button').find(b=>b.text()===text)!;
  await button('保存并提交审核').trigger('click');
  await flushPromises();
  expect(router.currentRoute.value.path).toBe('/contribute/knowledge/42');
  expect(wrapper.text()).toContain('草稿已保存，未确认提交成功');
  expect(submit).toHaveBeenCalledWith('r42','submit');
  await button('提交知识审核').trigger('click');
  await flushPromises();
  expect(save).toHaveBeenCalledTimes(1);
  expect(submit).toHaveBeenCalledTimes(2);
  expect(wrapper.getComponent(DraftForm).props('editable')).toBe(false);
  wrapper.unmount();
});
