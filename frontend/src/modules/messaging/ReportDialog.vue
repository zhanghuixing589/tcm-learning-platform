<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { errorMessage } from '../../shared/api/client'
import { paths, reasons, submit } from './caseApi'
import type { Message } from './directApi'

const props=defineProps<{conversation:string; items?:Message[]; initial?:string[]; requestId?:string; actor?:string}>()
const emit=defineEmits<{close:[]; done:[]}>()
const selected=ref([...(props.initial??[])])
const dialog=ref<HTMLDialogElement>(),reasonCode=ref(''),statement=ref(''),blockAlso=ref(false)
const busy=ref(false),error=ref(''),success=ref('')
let key='',previous=''
onMounted(()=>dialog.value?.showModal())
async function report(){
  if(busy.value)return
  const data={conversationId:props.conversation,requestId:props.requestId,messageIds:selected.value,
    reasonCode:reasonCode.value,statement:statement.value,blockAlso:blockAlso.value}
  if(previous!==JSON.stringify(data)){key=crypto.randomUUID();previous=JSON.stringify(data)}
  busy.value=true;error.value=''
  try{success.value=(await submit(paths.reports,data,key)).id;emit('done')}
  catch(e){error.value=errorMessage(e)}
  finally{busy.value=false}
}
</script>
<template>
  <dialog ref="dialog" aria-labelledby="report-title" @cancel.prevent="!busy && emit('close')">
    <h2 id="report-title">举报私信</h2>
    <template v-if="success"><p role="status">已提交举报 #{{success}}</p>
      <RouterLink to="/messages/cases">查看进度</RouterLink> <button @click="emit('close')">完成</button>
    </template>
    <form v-else @submit.prevent="report">
      <p>仅提交所选材料，聊天记录删除或撤回后仍会保留证据。结案 180 天后清理。</p>
      <fieldset v-if="items"><legend>选择相关消息，至少一条来自对方（{{selected.length}} / 20）</legend>
        <label v-for="m in items.filter(i=>i.status==='ACTIVE')" :key="m.id">
          <input type="checkbox" v-model="selected" :value="m.id" :disabled="selected.length>=20 && !selected.includes(m.id)">
          {{m.senderId===actor?'我':'对方'}} · {{m.contentText || (m.messageType==='STICKER'?'[表情]':m.messageType==='IMAGE'?'[图片]':'[站内分享]')}}
        </label>
      </fieldset>
      <p v-else>将提交这条陌生人消息。</p>
      <select v-model="reasonCode" aria-label="举报原因" required><option value="" disabled>请选择举报原因</option>
        <option v-for="(label,code) in reasons" :key="code" :value="code">{{label}}</option></select>
      <textarea v-model="statement" maxlength="2000" rows="3" aria-label="举报说明" placeholder="补充说明（选填）"/>
      <label><input type="checkbox" v-model="blockAlso"> 同时拉黑对方</label>
      <p v-if="error" role="alert">{{error}}</p>
      <button type="button" :disabled="busy" @click="emit('close')">取消</button>
      <button class="dm-primary" :disabled="busy || (!requestId && !items?.some(m=>m.senderId!==actor && selected.includes(m.id)))">提交举报</button>
    </form>
  </dialog>
</template>
<style scoped>
dialog{width:min(94vw,30rem);max-height:88dvh;border:1px solid #cfdbd1;border-radius:16px;color:#243e36;padding:1.4rem}
dialog::backdrop{background:#132e2866}
fieldset{max-height:30dvh;overflow:auto;border:1px solid #d3ddd4;border-radius:8px}
label{display:block;padding:.5rem;overflow-wrap:anywhere}
textarea,select{display:block;width:100%;margin:.8rem 0;padding:.6rem;border:1px solid #a8b9af;border-radius:8px}
[role=alert]{color:#963d30}
</style>
