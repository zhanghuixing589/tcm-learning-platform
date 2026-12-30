import {afterEach,expect,it,vi} from 'vitest';
import {flushPromises,mount} from '@vue/test-utils';
import {createPinia} from 'pinia';
import {createMemoryHistory,createRouter,RouterView} from 'vue-router';
import {useSessionStore} from '../../shared/stores/session';
import BookImportView from './BookImportView.vue';
import {stageApi,type UploadedFile} from './api';
import {readerApi} from './readerApi';

afterEach(()=>vi.restoreAllMocks());
async function setup(){
  const pinia=createPinia();
  const session=useSessionStore(pinia);
  session.user={id:'1',permissions:['source:submit']} as never;
  const router=createRouter({history:createMemoryHistory(),routes:[
    {path:'/contribute/sources/books',component:BookImportView},
    {path:'/:pathMatch(.*)*',component:{template:'<div />'}}
  ]});
  await router.push('/contribute/sources/books');
  const view=mount(RouterView,{global:{plugins:[pinia,router]}});
  await flushPromises();
  const choose=async (...names:string[])=>{
    const input=view.get('input[type=file]');
    Object.defineProperty(input.element,'files',{configurable:true,value:names.map(n=>new File(['text'],n))});
    await input.trigger('change');
    await flushPromises();
  };
  return {view,session,choose};
}
const file=(id:string)=>({id,originalName:id+'.epub',mimeType:'application/epub+zip',sha256:id,byteSize:4,deduplicated:false});
it('keeps successful uploads after a failed row, retries only that file and skips duplicates',async()=>{
  const upload=vi.spyOn(stageApi,'upload').mockRejectedValueOnce(new Error('failed')).mockResolvedValueOnce(file('2'))
    .mockResolvedValueOnce(file('2')).mockResolvedValueOnce(file('1'));
  vi.spyOn(readerApi,'metadata').mockResolvedValue({title:'样本乙',warnings:[]});
  const {view,choose}=await setup();
  await choose('one.epub','two.epub','again.epub','bad.exe');
  expect(upload).toHaveBeenCalledTimes(3);
  expect(view.text()).toContain('与本页第 2 本原件相同');
  expect(view.text()).toContain('请选择非空');
  expect(view.get('.source-wizard select').attributes('disabled')).toBeDefined();
  await view.get('aside li button').trigger('click');
  await flushPromises();
  expect(upload.mock.calls.map(([f])=>f.name)).toEqual(['one.epub','two.epub','again.epub','one.epub']);
  expect(view.text()).toContain('2 本待核对');
  view.unmount();
});
it('clears the queue and prevents the next upload after an account switch',async()=>{
  let resolve!:(file:UploadedFile)=>void;
  const upload=vi.spyOn(stageApi,'upload').mockReturnValue(new Promise<UploadedFile>(done=>{resolve=done;}));
  const metadata=vi.spyOn(readerApi,'metadata');
  const {view,session,choose}=await setup();
  await choose('one.epub','two.epub');
  session.user={id:'2',permissions:['source:submit']} as never;
  resolve(file('1'));
  await flushPromises();
  expect(upload).toHaveBeenCalledTimes(1);
  expect(metadata).not.toHaveBeenCalled();
  expect(view.find('aside').exists()).toBe(false);
  view.unmount();
});
