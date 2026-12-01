import { afterEach, expect, it, vi } from 'vitest';
import { mount, flushPromises, type VueWrapper } from '@vue/test-utils';
import CommunityTopicsAdminView from './CommunityTopicsAdminView.vue';
import { topicApi, type CommunityTopic } from './topicApi';
const topic=(extra:Partial<CommunityTopic>={}):CommunityTopic=>({id:'1',name:'黄芪',kind:'OBJECT',description:'话题说明',active:true,sortOrder:10,lockVersion:0,createdAt:'',updatedAt:'',...extra});
const wrappers:VueWrapper[]=[];
afterEach(()=>{wrappers.splice(0).forEach(w=>w.unmount());vi.restoreAllMocks();});
async function setup(){vi.spyOn(topicApi,'purposes').mockResolvedValue([{id:'p',code:'purpose-help',name:'学习求助',description:'学习方法',active:true,sortOrder:1}]);vi.spyOn(topicApi,'adminList').mockResolvedValue({items:[topic()],page:1,pageSize:20,total:1});const w=mount(CommunityTopicsAdminView);wrappers.push(w);await flushPromises();return w;}
it('creates a platform topic and retains input/errors if the server rejects a duplicate',async()=>{
 const save=vi.spyOn(topicApi,'save').mockRejectedValueOnce(new Error('已有同名话题')).mockResolvedValue(topic({id:'2',name:'经络',kind:'SUBJECT'}));const w=await setup();
 await w.get('[data-create]').trigger('click');await w.get('input[aria-label="话题名称"]').setValue('经络');await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();
 expect(w.get('[data-form-error]').text()).toContain('已有同名话题');expect((w.get('input[aria-label="话题名称"]').element as HTMLInputElement).value).toBe('经络');
 await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();expect(save).toHaveBeenLastCalledWith(null,expect.objectContaining({name:'经络',kind:'SUBJECT',active:true}));expect(w.text()).toContain('话题已保存');
});
it('archives with the current version and requires explicit conflict reconciliation before retrying',async()=>{
 const save=vi.spyOn(topicApi,'save').mockRejectedValueOnce({isAxiosError:true,response:{status:409,data:{code:'TOPIC_VERSION_CONFLICT',message:'话题已被修改'}}}).mockResolvedValue(topic({lockVersion:5,active:false}));vi.spyOn(topicApi,'detail').mockResolvedValue(topic({name:'最新名称',lockVersion:4}));const w=await setup();
 await w.get('[aria-label="编辑话题：黄芪"]').trigger('click');await w.get('input[aria-label="话题名称"]').setValue('我的名称');await w.get('input[aria-label="允许发布者选择"]').setValue(false);await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();
 expect(save).toHaveBeenLastCalledWith('1',expect.objectContaining({lockVersion:0,active:false}));
 await w.get('[data-compare]').trigger('click');await flushPromises();expect(w.text()).toContain('最新名称');expect((w.get('input[aria-label="话题名称"]').element as HTMLInputElement).value).toBe('我的名称');
 await w.get('[data-adopt]').trigger('click');await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();expect(save).toHaveBeenLastCalledWith('1',expect.objectContaining({lockVersion:4,name:'我的名称',active:false}));
});
it('does not apply a late version comparison after switching to a new topic form',async()=>{
 vi.spyOn(topicApi,'save').mockRejectedValue({response:{status:409,data:{code:'TOPIC_VERSION_CONFLICT'}}});let finish!:(value:CommunityTopic)=>void;vi.spyOn(topicApi,'detail').mockImplementation(()=>new Promise(resolve=>finish=resolve));const w=await setup();
 await w.get('[aria-label="编辑话题：黄芪"]').trigger('click');await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();await w.get('[data-compare]').trigger('click');
 await w.get('[data-create]').trigger('click');finish(topic({name:'旧请求资料',lockVersion:3}));await flushPromises();expect(w.find('[data-adopt]').exists()).toBe(false);expect(w.text()).not.toContain('旧请求资料');
});
it('lets the editor correct a duplicate name without treating it as a stale version',async()=>{
 const save=vi.spyOn(topicApi,'save').mockRejectedValueOnce({isAxiosError:true,response:{status:409,data:{code:'TOPIC_NAME_CONFLICT',message:'已有同名话题'}}}).mockResolvedValue(topic({name:'新名称',lockVersion:1}));const w=await setup();
 await w.get('[aria-label="编辑话题：黄芪"]').trigger('click');await w.get('input[aria-label="话题名称"]').setValue('重复名称');await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();
 expect(w.get('[data-form-error]').text()).toContain('已有同名话题');expect(w.find('[data-compare]').exists()).toBe(false);
 await w.get('input[aria-label="话题名称"]').setValue('新名称');await w.get('form[aria-label="维护话题"]').trigger('submit');await flushPromises();expect(save).toHaveBeenLastCalledWith('1',expect.objectContaining({name:'新名称',lockVersion:0}));
});
