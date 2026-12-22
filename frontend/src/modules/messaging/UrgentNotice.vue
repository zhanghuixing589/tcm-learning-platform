<script setup lang="ts">
import {ref,onMounted,onBeforeUnmount,nextTick} from 'vue'
import {notificationApi,type Notification} from '../account/notificationApi'
import {errorMessage} from '../../shared/api/client'

const dialog=ref<HTMLDialogElement>()
const pending=ref<Notification[]>([])
const busy=ref(false),error=ref('')
let alive=true
onBeforeUnmount(()=>{alive=false;dialog.value?.close()})
onMounted(async()=>{
  try{
    const notices=await notificationApi.urgent()
    if(!alive || !notices?.length)return
    pending.value=notices
    await nextTick()
    dialog.value?.showModal()
  }catch{
    // The regular inbox remains available when the login prompt cannot load.
  }
})
async function finish(ack:boolean){
  const notice=pending.value[0]
  if(!notice || busy.value)return
  busy.value=true
  error.value=''
  try{
    if(ack && notice.announcementVersionId)
      await notificationApi.acknowledge(notice.id,notice.announcementVersionId)
    else await notificationApi.read(notice.id,notice)
    if(!alive)return
    window.dispatchEvent(new Event('notifications-changed'))
    pending.value.shift()
    if(!pending.value.length)dialog.value?.close()
  }catch(e){if(alive)error.value=errorMessage(e)}
  finally{busy.value=false}
}
</script>
<template>
  <Teleport to="body">
    <dialog v-if="pending.length" ref="dialog" aria-labelledby="urgent-title" @cancel.prevent="finish(false)">
      <strong>紧急通知</strong>
      <h2 id="urgent-title">{{pending[0].title}}</h2>
      <p>{{pending[0].body}}</p>
      <p v-if="error" role="alert">{{error}}</p>
      <footer>
        <button :disabled="busy" @click="finish(false)">关闭</button>
        <button v-if="pending[0].requiresAck && pending[0].announcementVersionId" :disabled="busy" @click="finish(true)">我已知悉</button>
      </footer>
    </dialog>
  </Teleport>
</template>
<style scoped>
dialog{max-width:min(440px,90vw);padding:28px;color:var(--ink);border:1px solid var(--line);border-radius:16px;background:var(--paper,#fff)}
dialog::backdrop{background:#14282075}
strong,[role=alert]{color:#99341c}
p{white-space:pre-wrap;overflow-wrap:anywhere}
footer{display:flex;justify-content:flex-end;gap:12px}
button{padding:9px 16px;background:#edf3ef;color:#24483c;border:none;border-radius:8px;cursor:pointer}
button+button{color:white;background:#24624e}
</style>
