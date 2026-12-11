import { ref, watch, onBeforeUnmount } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '../../shared/stores/session';
import { isAxiosError } from 'axios';
import { communityError, idempotencyKeys } from './editor';
import { governanceApi } from './governanceApi';

/** Form payload stays on 409/network failure. Route/session changes discard late command callbacks. */
export function useWorkflowCommand(refresh:()=>Promise<void>,clear:()=>void) {
 const session=useSessionStore(),route=useRoute(),busy=ref(false),error=ref(''),success=ref('');const keys=idempotencyKeys();let epoch=0;
 watch([()=>route.params.caseId,()=>session.user?.id,()=>session.user?.permissions.join('|')],()=>{epoch++;busy.value=false;error.value='';success.value='';keys.clear();clear();});
 onBeforeUnmount(()=>{epoch++;});
 async function send(path:string,input:object){if(busy.value)return;const ticket=++epoch;busy.value=true;error.value='';success.value='';try{await governanceApi.command(path,input,keys.for(path,input));if(ticket!==epoch)return;keys.forget(path);success.value='已提交。';clear();await refresh();}catch(cause){if(ticket!==epoch)return;error.value=communityError(cause);if(isAxiosError(cause)&&[401,403,404].includes(cause.response?.status||0)){clear();await refresh();}}finally{if(ticket===epoch)busy.value=false;}}
 return {busy,error,success,send};
}
