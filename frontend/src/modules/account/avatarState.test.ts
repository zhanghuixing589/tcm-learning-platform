import { afterEach, expect, it, vi } from "vitest";
import { createPinia } from "pinia";
import { nextTick } from "vue";
import { api } from "../../shared/api/client";
import { useSessionStore } from "../../shared/stores/session";
import { useAvatarState } from "./avatarState";
function setup() {
 const pinia=createPinia(),session=useSessionStore(pinia);
 session.user={id:"1",username:"reader",nickname:"学习者",bio:null,roles:["LEARNER"],permissions:[],status:"ACTIVE",createdAt:"2026-11-27T00:00:00Z"};
 return {avatar:useAvatarState(pinia),session};
}
const response=(url:string|null)=>({data:{data:{profile:{avatarUrl:url}}}});
afterEach(()=>vi.restoreAllMocks());
it("shares one request across consumers and reloads the same avatar URL after upload",async()=>{
 let finish!:(value:any)=>void;const get=vi.spyOn(api.http,"get").mockImplementation(()=>new Promise(resolve=>{finish=resolve;}));const{avatar}=setup();
 const first=avatar.load(),second=avatar.load();expect(get).toHaveBeenCalledTimes(1);finish(response('/api/v1/users/1/avatar'));await Promise.all([first,second]);
 const previous=avatar.revision;avatar.updated('1','/api/v1/users/1/avatar');expect(avatar.url).toBe('/api/v1/users/1/avatar');expect(avatar.revision).toBeGreaterThan(previous);
});
it("does not let an old metadata response erase an uploaded avatar",async()=>{
 let finish!:(value:any)=>void;vi.spyOn(api.http,"get").mockImplementation(()=>new Promise(resolve=>{finish=resolve;}));const{avatar}=setup();
 const loading=avatar.load();avatar.updated('1','/api/v1/users/1/avatar');const revision=avatar.revision;finish(response(null));await loading;
 expect(avatar.url).toBe('/api/v1/users/1/avatar');expect(avatar.revision).toBe(revision);
});
it("clears prior-account data and ignores late loads or uploads from that account",async()=>{
 let finish!:(value:any)=>void;vi.spyOn(api.http,"get").mockImplementation(()=>new Promise(resolve=>{finish=resolve;}));const{avatar,session}=setup();const loading=avatar.load();
 session.user={...session.user!,id:'2'};await nextTick();finish(response('/api/v1/users/1/avatar'));await loading;avatar.updated('1','/api/v1/users/1/avatar');expect(avatar.url).toBeNull();
});
