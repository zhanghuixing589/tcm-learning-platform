import { afterEach, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { reactive } from 'vue';
import { topicApi, type CommunityTopic } from './topicApi';
import CommunityTopicView from './CommunityTopicView.vue';
const route = reactive({ params: {topicId:'1'}, query:{} as Record<string,string>, path:'/community/topics/1' });
vi.mock('vue-router',()=>({useRoute:()=>route}));
vi.mock('./topicApi',()=>({topicApi:{detail:vi.fn(),summary:vi.fn(async()=>({postCount:3,participantCount:2}))}}));
vi.mock('./api',()=>({sectionTree:vi.fn(async()=>[])}));
afterEach(()=>{vi.clearAllMocks();route.params.topicId='1';});
const detail=(id:string)=>({id,name:'真实话题'+id,active:true,kind:'OBJECT',description:'话题说明'}) as CommunityTopic;
const global={plugins:[createPinia()],stubs:{RouterLink:{props:['to'],template:'<a><slot/></a>'},PostFeed:{name:'PostFeed',props:['topicId','section'],template:'<div />'}}};
it('renders topic identity and actual aggregate counts with a scoped feed',async()=>{
 vi.mocked(topicApi.detail).mockResolvedValue(detail('1'));
 const wrapper=mount(CommunityTopicView,{global});await flushPromises();
 expect(wrapper.get('h1').text()).toContain('真实话题1');expect(wrapper.text()).toContain('3 篇公开内容');
 expect(wrapper.getComponent({name:'PostFeed'}).props('topicId')).toBe('1');wrapper.unmount();
});
it('does not let a late old topic replace the next route',async()=>{
 let first!:(value:CommunityTopic)=>void;
 vi.mocked(topicApi.detail).mockReturnValueOnce(new Promise(resolve=>first=resolve)).mockResolvedValueOnce(detail('2'));
 const wrapper=mount(CommunityTopicView,{global});route.params.topicId='2';await flushPromises();
 first(detail('1'));await flushPromises();expect(wrapper.get('h1').text()).toContain('真实话题2');wrapper.unmount();
});
