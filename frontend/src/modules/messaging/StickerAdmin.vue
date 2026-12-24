<script setup lang="ts">
import {useMessaging} from './availability'
import {watch,ref} from 'vue'
import {errorMessage} from '../../shared/api/client'
import StickerImage from './StickerImage.vue'
import {stickers,type Catalog,type Pack} from './stickers'
const catalog=ref<Catalog>({packs:[],items:[]})
const busy=ref(false),error=ref(''),notice=ref(''),selected=ref('')
async function refresh(){
  catalog.value=await stickers.list(true)
  if(!catalog.value.packs.some(p=>p.id===selected.value))selected.value=catalog.value.packs[0]?.id??''
}
async function run(operation?:()=>Promise<unknown>,form?:HTMLFormElement){
  if(busy.value)return
  busy.value=true
  error.value=notice.value=''
  try{
    if(operation){
      await operation()
      form?.reset()
      notice.value='已保存'
    }
    await refresh()
  }catch(e){error.value=errorMessage(e)}
  finally{busy.value=false}
}
function create(event:Event,upload=false){
  const form=event.currentTarget as HTMLFormElement
  const data=new FormData(form)
  void run(()=>upload?stickers.upload(selected.value,data):stickers.create(String(data.get('name')),Number(data.get('sortOrder'))),form)
}
function update(item:Pack,pack:boolean,event:Event){
  const data=new FormData(event.currentTarget as HTMLFormElement)
  void run(()=>stickers.update({...item,name:String(data.get('name')),sortOrder:Number(data.get('sortOrder')),
    status:data.get('status') as Pack['status']},pack))
}
const enabled=useMessaging()
watch(enabled,value=>{if(value)void run()},{immediate:true})
</script>
<template>
  <p v-if="!enabled" role="status">{{enabled===null?'正在读取私信设置…':'私信暂未开放'}}</p>
  <section v-else class="sticker-admin">
    <header><h1>系统表情</h1><button :disabled="busy" @click="run()">刷新</button></header>
    <p>排序值越小越靠前。表情包和资源均上架后才可发送。下架保留聊天历史，违规屏蔽会隐藏历史图片。</p>
    <p v-if="error" role="alert">{{error}}</p>
    <p v-else role="status">{{busy?'处理中…':notice}}</p>
    <fieldset :disabled="busy">
      <form @submit.prevent="create($event)">
        <label>新表情包<input name="name" required maxlength="48" placeholder="表情包名称"></label>
        <label>排序<input type="number" name="sortOrder" required value="10"></label>
        <button>新建表情包</button>
      </form>
      <label v-if="catalog.packs.length">管理表情包
        <select v-model="selected"><option v-for="p in catalog.packs" :key="p.id" :value="p.id">{{p.name}} · {{p.status==='ON'?'已上架':'已下架'}}</option></select>
      </label>
      <template v-for="p in catalog.packs" :key="p.id">
        <template v-if="selected===p.id">
          <template v-for="item in [p,...catalog.items.filter(s=>s.packId===p.id)]" :key="('packId' in item?'s':'p')+item.id+'-'+item.version">
            <form @submit.prevent="update(item,!('packId' in item),$event)">
              <StickerImage v-if="'packId' in item" :id="item.id" :alt="item.name" admin/>
              <label>{{'packId' in item?'表情':'表情包'}}名称<input name="name" required maxlength="48" :value="item.name"></label>
              <label>排序<input name="sortOrder" type="number" required :value="item.sortOrder"></label>
              <label>状态<select name="status" :value="item.status">
                <option value="ON">上架</option><option value="OFF">下架</option>
                <option v-if="'packId' in item" value="BLOCKED">违规屏蔽</option>
              </select></label>
              <button>{{'packId' in item?'保存表情':'保存表情包'}}</button>
            </form>
          </template>
          <form @submit.prevent="create($event,true)">
            <label>新增表情<input name="name" required maxlength="48"></label>
            <label>排序<input name="sortOrder" type="number" required value="10"></label>
            <label>静态图片或 GIF<input name="file" type="file" required accept="image/png,image/jpeg,image/webp,image/gif"></label>
            <button>上传并保持下架</button>
          </form>
        </template>
      </template>
    </fieldset>
  </section>
</template>
<style scoped>
.sticker-admin{max-width:1000px;margin:auto}
header,form{display:flex;flex-wrap:wrap;align-items:center;gap:16px;justify-content:space-between}
form{justify-content:start;align-items:end;padding:16px 0;border-bottom:1px solid #dde6df}
fieldset{border:0;background:white;padding:18px;border-radius:14px;min-width:0}
label{display:grid;gap:6px;font-size:14px;max-width:100%}
fieldset>label{margin-top:20px;width:320px}
input,select,button{font:inherit;border-radius:8px;padding:9px;border:1px solid #bacec5;max-width:100%;min-width:0}
input[type=number]{width:95px}
button{background:#216651;color:white;cursor:pointer}
.sticker-admin :deep(img){width:64px}
[role=alert]{color:#a53429}
</style>
