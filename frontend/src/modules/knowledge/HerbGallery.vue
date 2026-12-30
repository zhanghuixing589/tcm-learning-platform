<script setup lang="ts">
import { computed, ref } from 'vue';
import type { KnowledgeDetail } from './api';
import type { PhotoChange } from './herbPhotos';
import HerbPhoto from './HerbPhoto.vue';

const props=defineProps<{ item:KnowledgeDetail, editable?:boolean, busy?:boolean }>();
const emit=defineEmits<{change:[value:PhotoChange]}>();
const ids=computed(()=>props.item.imageIds || []);
const warning=ref('');
const enlarged=ref('');
const dialog=ref<HTMLDialogElement>();
function upload(event:Event) {
  const input=event.target as HTMLInputElement;
  const files=Array.from(input.files || []);
  input.value='';
  warning.value='';
  if(!files.length) return;
  if(files.length+ids.value.length>8) warning.value='每版最多 8 张，请减少所选文件。';
  else if(files.some(file=>!['image/png','image/jpeg'].includes(file.type)||file.size>5*1024*1024))
    warning.value='请选择单张不超过 5 MB 的 JPEG 或 PNG 图片。';
  else emit('change',{order:ids.value,files});
}
function move(index:number,to:number) {
  const order=[...ids.value];
  const [id]=order.splice(index,1);
  if(to>=0) order.splice(to,0,id);
  else if(!window.confirm('从当前草稿移除这张图片？')) return;
  warning.value='';
  emit('change',{order});
}
function open(id:string) {
  enlarged.value=id;
  dialog.value?.showModal();
}
</script>
<template>
  <section v-if="editable || ids.length" class="herb-gallery" aria-label="药材图片">
    <h2>药材图片 <small v-if="editable">{{ids.length}} / 8</small></h2>
    <p v-if="editable" class="stage-hint">首图用作封面，图片操作立即保存，随稿件审核后公开。请仅上传有权使用的图片。</p>
    <ol v-if="ids.length">
      <li v-for="(id,i) in ids" :key="id">
        <button class="preview" type="button" :aria-label="'放大第'+(i+1)+'张药材图片'" @click="open(id)">
          <HerbPhoto :item="item" :image-id="id" thumbnail :alt="item.canonicalName+'药材图 '+(i+1)" />
          <span>{{i===0?'封面':i+1}}</span>
        </button>
        <div v-if="editable">
          <button v-if="i" type="button" :disabled="busy" @click="move(i,0)">设为封面</button>
          <button v-if="i>1" type="button" :disabled="busy" @click="move(i,i-1)">前移</button>
          <button v-if="i<ids.length-1" type="button" :disabled="busy" @click="move(i,i+1)">后移</button>
          <button type="button" :disabled="busy" @click="move(i,-1)">移除</button>
        </div>
      </li>
    </ol>
    <label v-if="editable && ids.length<8">添加图片（JPEG / PNG，每张 ≤ 5 MB）
      <input type="file" multiple accept="image/jpeg,image/png" :disabled="busy" @change="upload" />
    </label>
    <p v-if="warning" role="alert">{{warning}}</p>
    <dialog ref="dialog" aria-label="药材图片大图" @close="enlarged=''">
      <button type="button" @click="dialog?.close()">关闭大图</button>
      <HerbPhoto v-if="enlarged" :item="item" :image-id="enlarged" :alt="item.canonicalName+'药材图'" />
    </dialog>
  </section>
</template>
<style scoped>
.herb-gallery{margin:1rem 0;padding:1rem;border:1px solid #d6e2d9;border-radius:12px;background:#fff}
h2{font-size:1.1rem;margin:0 0 .6rem}small{font-weight:400;color:#526961}
ol{list-style:none;display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,190px),1fr));gap:1rem;padding:0}
button{border:0;background:transparent;color:#225b48;padding:.5rem;cursor:pointer}
button:hover{text-decoration:underline}button:disabled{opacity:.55;cursor:wait}
.preview{width:100%;padding:0;position:relative;background:#f4f6f1;display:grid;place-items:center;min-height:120px;border-radius:8px;overflow:hidden}
.preview img{width:100%;height:180px;object-fit:contain}
.preview>span:last-child{position:absolute;top:6px;left:6px;background:#204d40;color:white;padding:.2rem .5rem;border-radius:5px;font-size:.8rem}
input{display:block;margin-top:.5rem;max-width:100%}
dialog{border:0;border-radius:12px;max-width:94vw;padding:.75rem}dialog::backdrop{background:#10281fc9}
dialog img{display:block;max-width:85vw;max-height:75vh;object-fit:contain}
</style>
