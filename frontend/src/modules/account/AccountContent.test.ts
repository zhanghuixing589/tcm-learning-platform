import { afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { api } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import AccountContent from "./AccountContent.vue";
const page = (title: string) => ({ data: { data: { items: [{ id: "11", resourceType: "ARTICLE", title, summary: "学习记录", available: true, occurredAt: "2026-11-27T00:00:00Z", ownerId: "1", ownerNickname: "学习者", visibilityStatus: "PUBLISHED", revisionState: "APPROVED", revisionId: "12", likeCount: 1, bookmarkCount: 0 }], total: 1 } } });
async function setup() {
 const pinia=createPinia(); useSessionStore(pinia).user={id:"1",username:"reader",nickname:"学习者",bio:null,roles:["LEARNER"],permissions:[],status:"ACTIVE",createdAt:"2026-11-27T00:00:00Z"};
 const router=createRouter({history:createMemoryHistory(),routes:["/account","/users/:userId","/resources/:id","/community"].map(path=>({path,component:{template:"<div/>"}}))}); await router.push("/account");
 const wrapper=mount(AccountContent,{props:{canPublish:false},global:{plugins:[pinia,router],stubs:{ElSkeleton:true,ElPagination:true}}});await flushPromises();return{router,wrapper};
}
afterEach(()=>vi.restoreAllMocks());
it("defaults to private collections and never reads a public feed",async()=>{
 const get=vi.spyOn(api.http,"get").mockResolvedValue(page("私人收藏"));const{wrapper,router}=await setup();
 expect(wrapper.get('#library-tab-bookmarks').attributes('aria-selected')).toBe('true');
 expect(wrapper.find('#library-tab-home').exists()).toBe(false);
 expect(get).toHaveBeenCalledWith('/me/bookmarks',expect.anything());
 await router.push('/account?section=publications&status=DRAFT');await flushPromises();
 expect(get).toHaveBeenLastCalledWith('/me/publications',expect.objectContaining({params:expect.objectContaining({status:'DRAFT'})}));
 expect(get.mock.calls.some(([url])=>String(url).startsWith('/users/'))).toBe(false);wrapper.unmount();
});
it("does not replace a private list with a late response from another list",async()=>{
 let finish!:(value:any)=>void;
 vi.spyOn(api.http,'get').mockImplementation(url=>String(url)==='/me/bookmarks'?new Promise(resolve=>{finish=resolve;}):Promise.resolve(page('浏览记录')));
 const{wrapper,router}=await setup();await router.push('/account?section=history');await flushPromises();finish(page('过期的收藏'));await flushPromises();
 expect(wrapper.text()).toContain('浏览记录');expect(wrapper.text()).not.toContain('过期的收藏');wrapper.unmount();
});
