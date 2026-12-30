import {afterEach,expect,it,vi} from 'vitest';
import {flushPromises,mount} from '@vue/test-utils';
import {createPinia} from 'pinia';
import {createMemoryHistory,createRouter,RouterView} from 'vue-router';
import {useSessionStore} from '../../shared/stores/session';
import ScienceEditorView from './ScienceEditorView.vue';
import {stageApi} from './api';
import {professionalApi} from './professionalApi';
import {scienceApi,type ScienceResource} from './scienceApi';

afterEach(()=>vi.restoreAllMocks());

async function setup(owner='11'){
  const pinia=createPinia();
  useSessionStore(pinia).user={id:'11',permissions:['science:submit']} as never;
  const router=createRouter({history:createMemoryHistory(),routes:[
    {path:'/science/contributions/new',component:ScienceEditorView},
    {path:'/science/contributions/:id/edit',component:ScienceEditorView},
    {path:'/:pathMatch(.*)*',component:{template:'<div />'}}
  ]});
  vi.spyOn(professionalApi,'submissionDomains').mockResolvedValue([]);
  vi.spyOn(stageApi,'source').mockResolvedValue({id:'33',title:'古籍甲',fileId:'44',sourceType:'BOOK',
    lockVersion:7,submittedBy:owner,reviewState:'APPROVED',availability:'ACTIVE',
    rights:{publicReadingAllowed:true,copyrightSource:'原授权'}} as never);
  await router.push('/science/contributions/new?sourceId=33');
  const view=mount(RouterView,{global:{plugins:[pinia,router]}});
  await flushPromises();
  return view;
}

it('blocks manual deep links to another contributor’s source',async()=>{
  const view=await setup('22');
  expect(view.find('form').exists()).toBe(false);
  expect(view.text()).toContain('本人已审核通过');
  view.unmount();
});

it('retries only processing after the independent draft was already created',async()=>{
  const saved={id:'55',fileId:'44',revisionId:'66',originSourceId:'33',title:'古籍甲',submittedBy:'11',
    metadata:{},rights:{licenseType:'AUTHORIZED',publicReadingAllowed:false}} as ScienceResource;
  const create=vi.spyOn(scienceApi,'fromSource').mockResolvedValue(saved);
  const upload=vi.spyOn(scienceApi,'upload');
  const revise=vi.spyOn(scienceApi,'revise');
  vi.spyOn(scienceApi,'detail').mockResolvedValue(saved);
  const process=vi.spyOn(scienceApi,'process').mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce({productId:'4',jobId:null,status:'SUCCEEDED'});
  const view=await setup();
  expect(view.find('input[type=file]').exists()).toBe(false);
  const rights=view.findAll('fieldset').at(-1)!;
  const fields=rights.findAll('textarea');
  expect(fields[0].element.value).toBe('');
  await rights.get('select').setValue('AUTHORIZED');
  await fields[0].setValue('科普版权');
  await fields[1].setValue('科普用途');
  await view.get('form').trigger('submit');
  await flushPromises();
  expect(create).toHaveBeenCalledWith('33',7,expect.any(String),expect.objectContaining({fileId:'44',
    rights:expect.objectContaining({publicReadingAllowed:false,copyrightSource:'科普版权'})}));
  expect(view.text()).toContain('处理未确认成功');
  await view.get('.science-actions button[type=button]').trigger('click');
  await flushPromises();
  expect(process.mock.calls).toEqual([['55'],['55']]);
  expect(create).toHaveBeenCalledTimes(1);
  expect(upload).not.toHaveBeenCalled();
  expect(revise).not.toHaveBeenCalled();
  view.unmount();
});
