import {onBeforeUnmount,ref,watch} from 'vue';
import {useRoute} from 'vue-router';
import {isAxiosError} from 'axios';
import {useSessionStore} from '../../shared/stores/session';
import {communityError,idempotencyKeys} from './editor';
import {riskApi} from './riskApi';
export function useRiskCommand(refresh:()=>Promise<void>,clear:()=>void){
 const route=useRoute(),session=useSessionStore(),busy=ref(false),error=ref(''),success=ref(''),keys=idempotencyKeys();let epoch=0;
 watch([()=>route.params.evaluationId,()=>session.user?.id,()=>session.user?.permissions.join('|')],()=>{epoch++;busy.value=false;error.value='';success.value='';keys.clear();clear();});
 onBeforeUnmount(()=>{epoch++;});
 async function send(path:string,input:object){if(busy.value)return;const ticket=++epoch;busy.value=true;error.value='';success.value='';try{const result=await riskApi.command(path,input,keys.for(path,input));if(ticket!==epoch)return;keys.forget(path);clear();success.value='已提交。';await refresh();if(ticket===epoch)return result;}catch(cause){if(ticket!==epoch)return;error.value=communityError(cause);if(isAxiosError(cause)&&[401,403,404].includes(cause.response?.status||0)){clear();await refresh();}}finally{if(ticket===epoch)busy.value=false;}}
 return{busy,error,success,send};
}
