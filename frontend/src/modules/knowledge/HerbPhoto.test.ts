import { afterEach, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { createMemoryHistory, createRouter } from 'vue-router';
import HerbPhoto from './HerbPhoto.vue';
import KnowledgeCatalogCard from './KnowledgeCatalogCard.vue';
import HomeKnowledgeCover from '../account/HomeKnowledgeCover.vue';
import { libraryItem } from './libraryTestFixtures';
import { readPhoto } from './herbPhotos';

vi.mock('./herbPhotos',()=>({readPhoto:vi.fn()}));
afterEach(()=>{vi.unstubAllGlobals(); vi.resetAllMocks();});

it('releases photo URLs and discards late responses from a previous version',async()=>{
  const createObjectURL=vi.fn(()=> 'blob:latest'), revokeObjectURL=vi.fn();
  vi.stubGlobal('URL', {createObjectURL,revokeObjectURL});
  let resolve!: (blob:Blob)=>void;
  vi.mocked(readPhoto).mockReturnValueOnce(new Promise<Blob>(done=>{resolve=done;}))
    .mockResolvedValueOnce(new Blob()).mockRejectedValueOnce(new Error('unavailable'));
  const item=libraryItem('10','HERB');
  const wrapper=mount(HerbPhoto,{props:{item,imageId:'7',alt:'图'}});
  await wrapper.setProps({item:{...item,revisionId:'99'}});
  await flushPromises();
  expect(wrapper.get('img').attributes('src')).toBe('blob:latest');
  resolve(new Blob());
  await flushPromises();
  expect(createObjectURL).toHaveBeenCalledTimes(1);
  await wrapper.setProps({imageId:'8'});
  await flushPromises();
  expect(revokeObjectURL).toHaveBeenCalledWith('blob:latest');
  expect(wrapper.find('img').exists()).toBe(false);
  expect(wrapper.text()).toContain('图片暂不可用');
  wrapper.unmount();
});

it('prefers the first versioned thumbnail over static references in both lists',async()=>{
  const item={...libraryItem('1','HERB'),canonicalName:'黄芪',imageIds:['12','11']};
  const router=createRouter({history:createMemoryHistory(),routes:[{path:'/:pathMatch(.*)*',component:{template:'<div />'}}]});
  await router.push('/');
  const global={plugins:[createPinia(),router],stubs:{HerbPhoto:true}};
  const card=mount(KnowledgeCatalogCard,{props:{item},global});
  const home=mount(HomeKnowledgeCover,{props:{item,kind:'HERB',cover:{src:'fallback',label:'配图',alt:'主题'}},global});
  for(const wrapper of [card,home]) {
    expect(wrapper.getComponent(HerbPhoto).props()).toMatchObject({imageId:'12',thumbnail:true});
    expect(wrapper.find('img').exists()).toBe(false);
    wrapper.unmount();
  }
});
