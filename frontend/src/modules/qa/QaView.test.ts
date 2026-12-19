import { afterEach, expect, it, vi } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { useSessionStore } from "../../shared/stores/session";
import type { User } from "../../shared/api/types";
import { qaApi, type Result } from "./sessions";
import QaView from "./QaView.vue";

afterEach(()=>vi.restoreAllMocks());
const response:Result={id:"3",body:"",status:"STOPPED",saved:false,rating:null,comment:null,
  invalidKeys:[],errorCode:"DISCONNECTED",citations:[],run:{id:"1",route:"STRUCTURED",hits:1,status:"STOPPED",model:null,latencyMs:10,firstTokenMs:null,inputTokens:null,outputTokens:null}};

async function setup(){
  const pinia=createPinia();setActivePinia(pinia);
  const account=useSessionStore();
  account.user={id:"1",permissions:["qa:ask"],roles:[]} as unknown as User;
  const router=createRouter({history:createMemoryHistory(),routes:[{path:"/qa",component:QaView}]});
  await router.push("/qa");await router.isReady();
  vi.spyOn(qaApi,"list").mockResolvedValue([]);
  vi.spyOn(qaApi,"saved").mockResolvedValue([]);
  vi.spyOn(qaApi,"create").mockResolvedValue({id:"1"});
  vi.spyOn(qaApi,"submit").mockResolvedValue({userMessageId:"2",assistantMessageId:"3",status:"GENERATING"});
  const wrapper=mount(QaView,{global:{plugins:[pinia,router]}});
  await wrapper.get("textarea").setValue("合成提问");
  await wrapper.get("form").trigger("submit");
  await flushPromises();
  return {wrapper,account};
}
it("discards partial text on disconnect and recovers the persisted status",async()=>{
  vi.spyOn(qaApi,"stream").mockImplementation(async(_,send)=>{
    send({event:"delta",eventId:"1",data:{text:"部分内容"}});
    throw new Error("disconnect");
  });
  vi.spyOn(qaApi,"result").mockResolvedValue(response);
  const {wrapper}=await setup();
  expect(qaApi.result).toHaveBeenCalledWith("3");
  expect(wrapper.text()).not.toContain("部分内容");
  expect(wrapper.text()).toContain("已停止生成");
  wrapper.unmount();
});
it("aborts on account switch and ignores a late completion",async()=>{
  let finish!:()=>void;
  let connection!:AbortSignal;
  vi.spyOn(qaApi,"stream").mockImplementation(async(_,send,signal)=>{
    connection=signal;
    await new Promise<void>(resolve=>{finish=resolve});
    send({event:"done",eventId:"1",data:{...response,body:"旧回答",status:"COMPLETED"}});
  });
  const {wrapper,account}=await setup();
  account.user={...account.user!,id:"22"};
  await flushPromises();finish();await flushPromises();
  expect(connection.aborted).toBe(true);
  expect(wrapper.text()).not.toContain("旧回答");
  expect(wrapper.text()).not.toContain("合成提问");
  wrapper.unmount();
});
it("uses the server stop result and cancels the local stream",async()=>{
  vi.spyOn(qaApi,"stream").mockImplementation(async(_,send,signal)=>{
    send({event:"delta",eventId:"1",data:{text:"生成中内容"}});
    await new Promise<void>(resolve=>signal.addEventListener("abort",()=>resolve()));
  });
  vi.spyOn(qaApi,"stop").mockResolvedValue(response);
  const {wrapper}=await setup();
  await wrapper.get(".qa-compose button").trigger("click");
  await flushPromises();
  expect(qaApi.stop).toHaveBeenCalledWith("3");
  expect(wrapper.text()).not.toContain("生成中内容");
  expect(wrapper.text()).toContain("已停止生成");
  wrapper.unmount();
});

it("opens saved answers directly and leaves saved mode for a new conversation", async () => {
  const pinia = createPinia();
  useSessionStore(pinia).user = {id:"1", permissions:["qa:ask"], roles:[]} as unknown as User;
  const router = createRouter({history:createMemoryHistory(), routes:[{path:"/qa",component:QaView}]});
  await router.push("/qa?view=saved");
  vi.spyOn(qaApi,"list").mockResolvedValue([]);
  vi.spyOn(qaApi,"saved").mockResolvedValue([{id:"3",sessionId:"1",question:"已保存的问题"}]);
  const create = vi.spyOn(qaApi,"create").mockResolvedValue({id:"1"});
  const wrapper = mount(QaView,{global:{plugins:[pinia,router]}});
  await flushPromises();
  expect(wrapper.get(".qa-list").text()).toContain("已保存的问题");
  await wrapper.get("button.qa-primary").trigger("click");
  await flushPromises();
  expect(router.currentRoute.value.fullPath).toBe("/qa");
  expect(wrapper.get(".qa-list").text()).not.toContain("已保存的问题");
  expect(create).not.toHaveBeenCalled();
  wrapper.unmount();
});
