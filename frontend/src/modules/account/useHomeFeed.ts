import { computed, onBeforeUnmount, ref, watch, type ObjectDirective } from "vue";
import { useSessionStore } from "../../shared/stores/session";
import { communityApi } from "../community/api";
import type { Post } from "../community/types";
import { communityExcerpt } from "../community/reading";
import { recommendations, type Pick } from "./homeRecommendations";

export function useHomeFeed() {
  const session = useSessionStore();
  const mode = ref<"recommend"|"latest">("recommend");
  const posts = ref<Post[]>([]), picks = ref<Pick[]>([]);
  const pending = ref(false), failed = ref(false), fallback = ref(false);
  const hidden = ref<Pick>(), notice = ref(""), busy = ref(false);
  let generation = 0;
  const previews = computed(() => posts.value.map(post => ({
    ...post, pick:picks.value.find(item => item.post.id===post.id),
    excerpt:communityExcerpt(post.summary || "", post.sourceFormat)
  })));

  // Deduplicate concurrent observer, click and feedback requests. A failed exposure may retry.
  const impressions = new Map<string,Promise<void>>();
  function expose(item:Pick) {
    let request=impressions.get(item.id);
    if(!request) {
      request=recommendations.record(item,"exposures").catch(error=>{
        impressions.delete(item.id);
        throw error;
      });
      impressions.set(item.id,request);
    }
    return request;
  }
  const cleanups = new Map<Element,()=>void>();
  const vImpression:ObjectDirective<HTMLElement,Pick|undefined> = {
    mounted(el,{value:item}){
      if(!item || typeof IntersectionObserver==="undefined")return;
      const ticket=generation;
      const observer=new IntersectionObserver(entries=>{
        if(ticket!==generation || !el.isConnected || document.visibilityState!=="visible")return;
        if(entries.some(e=>e.isIntersecting && e.intersectionRatio>=.5)){
          void expose(item).then(()=>observer.disconnect()).catch(()=>{});
        }
      },{threshold:.5});
      function visibility(){
        observer.disconnect();
        if(document.visibilityState==="visible")observer.observe(el);
      }
      visibility();
      document.addEventListener("visibilitychange",visibility);
      cleanups.set(el,()=>{
        observer.disconnect();
        document.removeEventListener("visibilitychange",visibility);
      });
    },
    unmounted(el){cleanups.get(el)?.();cleanups.delete(el)}
  };

  async function load(next:"recommend"|"latest"=mode.value,keepUndo=false){
    const ticket=++generation;
    mode.value=next;
    posts.value=[];picks.value=[];notice.value="";
    if(!keepUndo)hidden.value=undefined;
    impressions.clear();
    busy.value=false;failed.value=false;fallback.value=false;
    pending.value=!!session.user;
    if(!session.user)return;
    try{
      if(next==="recommend"){
        try{
          const items=await recommendations.discover();
          if(ticket!==generation)return;
          picks.value=items;
          posts.value=items.map(row=>row.post);
          return;
        }catch{
          if(ticket!==generation)return;
          fallback.value=true;
          mode.value="latest";
        }
      }
      const result=await communityApi.posts({page:1,sort:"NEWEST"});
      if(ticket===generation)posts.value=result.items.slice(0,2);
    }catch{if(ticket===generation)failed.value=true}
    finally{if(ticket===generation)pending.value=false}
  }
  async function act(item:Pick,action:"clicks"|"feedback"|"restore",navigate?:()=>unknown){
    if(busy.value || pending.value || document.visibilityState!=="visible")return;
    const ticket=generation;
    busy.value=true;notice.value="";
    try{
      if(action==="restore")await recommendations.restore(item);
      else {
        await expose(item);
        if(ticket!==generation)return;
        await recommendations.record(item,action);
      }
      if(ticket!==generation)return;
      if(action==="clicks")navigate?.();
      else{
        hidden.value=action==="feedback"?item:undefined;
        await load("recommend",action==="feedback");
      }
    }catch{
      if(ticket===generation)notice.value="操作未完成，内容可能已更新，请重新加载。";
    }finally{if(ticket===generation)busy.value=false}
  }
  watch(()=>session.user?.id,()=>void load("recommend"),{immediate:true,flush:"sync"});
  onBeforeUnmount(()=>{generation++;cleanups.forEach(stop=>stop());cleanups.clear()});
  return {mode,posts,previews,pending,failed,fallback,notice,busy,hidden,vImpression,load,act};
}
