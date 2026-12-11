import { afterEach, expect, it, vi } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { createPinia } from "pinia";
import { useSessionStore } from "../../shared/stores/session";
import { communityApi } from "../community/api";
import type { Section } from "../community/types";
import AccountCircles from "./AccountCircles.vue";
import {circleApi} from '../community/circleApi';
const group = (name: string) => ({ id: "3", name, description: null } as Section);
function setup() {
 vi.spyOn(circleApi,'list').mockResolvedValue({page:1,pageSize:20,total:0,items:[]});
 const pinia=createPinia(),session=useSessionStore(pinia);
 session.user={id:"1",username:"reader",nickname:"学习者",bio:null,roles:["LEARNER"],permissions:[],status:"ACTIVE",createdAt:"2026-11-27T00:00:00Z"};
 const wrapper=mount(AccountCircles,{global:{plugins:[pinia],stubs:{RouterLink:{props:["to"],template:'<a :href="to"><slot/></a>'}}}});return{wrapper,session};
}
afterEach(()=>vi.restoreAllMocks());
it("uses the existing joined-only service and links to the real section",async()=>{
 const get=vi.spyOn(communityApi,"sections").mockResolvedValue([group("知识讨论")]);const{wrapper}=setup();await flushPromises();
 expect(get).toHaveBeenCalledWith(undefined,true);expect(wrapper.get('a[href="/community/sections/3"]').text()).toContain("知识讨论");wrapper.unmount();
});
it("does not expose previous-account circles after a failed new request and can retry",async()=>{
 let finish!:(value:Section[])=>void;
 vi.spyOn(communityApi,"sections").mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve;})).mockRejectedValueOnce(new Error("连接中断")).mockResolvedValue([group("当前账号圈子")]);
 const{wrapper,session}=setup();session.user={...session.user!,id:"2"};await flushPromises();finish([group("之前账号圈子")]);await flushPromises();
 expect(wrapper.get('[role="alert"]').text()).toContain("连接中断");expect(wrapper.text()).not.toContain("之前账号圈子");await wrapper.get("button").trigger("click");await flushPromises();expect(wrapper.text()).toContain("当前账号圈子");wrapper.unmount();
});
