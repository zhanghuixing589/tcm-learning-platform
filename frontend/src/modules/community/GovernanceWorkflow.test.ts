import {flushPromises,mount} from '@vue/test-utils';
import {createPinia} from 'pinia';
import {createMemoryHistory,createRouter} from 'vue-router';
import {afterEach,expect,it,vi} from 'vitest';
import {AxiosError,AxiosHeaders} from 'axios';
import {governanceApi,type PersonalCase} from './governanceApi';
import MyCasesView from './MyCasesView.vue';
import WorkflowActions from './governance/WorkflowActions.vue';
import {useSessionStore} from '../../shared/stores/session';
import {notificationPath} from '../account/notificationApi';

const empty={page:1,pageSize:20,total:0,items:[]};
const detail:PersonalCase={id:'1',status:'DECIDED',lockVersion:1,currentDecisionId:'2',currentDecision:null,appealRounds:0,normalChainClosed:false,isAuthor:true,canAppeal:true,canLateIntake:false,canCorrect:true,decisions:empty,appeals:empty,lateIntakes:empty,corrections:empty};
afterEach(()=>vi.restoreAllMocks());
async function setup(){vi.spyOn(governanceApi,'personalCase').mockResolvedValue({...detail});const pinia=createPinia(),session=useSessionStore(pinia);session.user={id:'author',permissions:[],roles:['LEARNER']} as never;const router=createRouter({history:createMemoryHistory(),routes:[{path:'/cases/:caseId',component:MyCasesView}]});await router.push('/cases/1');const wrapper=mount(MyCasesView,{global:{plugins:[pinia,router]}});await flushPromises();return {wrapper,session,router};}
it('keeps correction input on 409 and reuses the exact idempotency key',async()=>{
 const failure=new AxiosError('Conflict','409',undefined,undefined,{status:409,data:{message:'State changed'},statusText:'Conflict',headers:new AxiosHeaders(),config:{headers:new AxiosHeaders()}});
 const command=vi.spyOn(governanceApi,'command').mockRejectedValueOnce(failure).mockResolvedValueOnce({id:'3'});const {wrapper}=await setup();
 await wrapper.get('textarea').setValue('Inspect the original evidence');await wrapper.findAll('textarea')[1].setValue('New evidence');await wrapper.get('form').trigger('submit');await flushPromises();
 expect(wrapper.get('textarea').element.value).toBe('Inspect the original evidence');expect(wrapper.get('#request-error').text()).toContain('核对最新状态');
 await wrapper.get('form').trigger('submit');await flushPromises();expect(command.mock.calls[0][2]).toEqual(command.mock.calls[1][2]);expect(command.mock.calls[0][1]).toMatchObject({lockVersion:1,decisionId:'2'});wrapper.unmount();
});
it('clears private form and ignores a late command after account change',async()=>{
 let resolve!:(r:{id:string})=>void;vi.spyOn(governanceApi,'command').mockImplementation(()=>new Promise(r=>{resolve=r;}));const {wrapper,session}=await setup();await wrapper.get('textarea').setValue('Private draft');await wrapper.findAll('textarea')[1].setValue('Evidence');await wrapper.get('form').trigger('submit');session.user=null;await flushPromises();resolve({id:'3'});await flushPromises();expect(wrapper.text()).not.toContain('Private draft');expect(wrapper.text()).not.toContain('已提交');wrapper.unmount();
});
it('uses explicit eligible review defaults and never offers a bypass for professional cases',async()=>{
 const pinia=createPinia(),session=useSessionStore(pinia);session.user={id:'reviewer',permissions:['community:appeal:review'],roles:[]} as never;const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{template:'<div />'}}]});await router.push('/');
 const wrapper=mount(WorkflowActions,{props:{item:{id:'1',lockVersion:3,canDecide:false,canReviewAppeal:false,canReviewIntake:false,canReviewCorrection:false,canRefer:false,canRecuse:true,appeals:empty,lateIntakes:empty,corrections:empty} as never,refresh:vi.fn().mockResolvedValue(undefined)},global:{plugins:[pinia,router]}});await flushPromises();expect(wrapper.findAll('option').map(o=>o.text())).toEqual(['声明本案回避']);expect(wrapper.find('input[type="checkbox"]').exists()).toBe(false);wrapper.unmount();
});
it('rejects unsafe or encoded external notification links',()=>{for(const value of ['//evil.invalid','/%2fexternal','/\\external','/%5cexternal','/path%0a','https://evil.invalid'])expect(notificationPath(value)).toBeNull();expect(notificationPath('/account/community/cases/12')).toBe('/account/community/cases/12');});
