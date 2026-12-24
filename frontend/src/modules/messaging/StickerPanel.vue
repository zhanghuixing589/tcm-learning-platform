<script setup lang="ts">
import {computed,ref} from 'vue'
import {errorMessage} from '../../shared/api/client'
import StickerImage from './StickerImage.vue'
import {stickers,type Catalog,type Sticker} from './stickers'
const props=defineProps<{busy:boolean;request:boolean}>()
defineEmits<{insert:[string];send:[string]}>()
const tab=ref(0),catalog=ref<Catalog>(),pending=ref(false),error=ref('')
const groups=computed(()=>catalog.value?.packs.map(p=>({
  ...p,items:catalog.value!.items.filter(s=>s.packId===p.id && (tab.value===1 || s.favorite))
})).filter(p=>p.items.length))
async function change(index:number){
  tab.value=index
  if(!index || props.request)return
  pending.value=true
  error.value=''
  try{catalog.value=await stickers.list()}
  catch(e){catalog.value=undefined;error.value=errorMessage(e)}
  finally{pending.value=false}
}
async function toggle(item:Sticker){
  pending.value=true
  error.value=''
  try{await stickers.favorite(item.id,!item.favorite);item.favorite=item.favorite?0:1}
  catch(e){error.value=errorMessage(e)}
  finally{pending.value=false}
}
</script>
<template>
  <section class="stickers" aria-label="选择表情">
    <nav><button v-for="(name,i) in ['基础表情','系统表情','我的收藏']" :key="name" type="button"
      :disabled="pending||busy" :aria-pressed="i===tab" @click="change(i)">{{name}}</button></nav>
    <div v-if="tab===0" class="dm-emoji">
      <button v-for="e in ['😊','👍','🌿','🙏','📚','❤️','😄','😂','🥰','🤔','😅','😭','😮','🥳','😴','🤝','👏','💪','👌','👋','🎉','☀️','🌙','🍵','🌱','🌸','✨','✅']"
        :key="e" type="button" :disabled="busy" @click="$emit('insert',e)">{{e}}</button>
    </div>
    <p v-else-if="request">首次联系仅支持文字和基础表情</p>
    <template v-else>
      <p v-if="error" role="alert">{{error}}</p>
      <p v-else-if="pending" role="status">处理中…</p>
      <p v-else-if="!groups?.length">{{tab===1?'暂无系统表情':'还没有可用的收藏，点系统表情旁的星标即可收藏'}}</p>
      <div v-for="group in groups" :key="group.id">
        <strong>{{group.name}}</strong>
        <div class="tiles">
          <div v-for="item in group.items" :key="item.id">
            <button type="button" :disabled="busy||pending" :aria-label="'发送'+item.name" @click="$emit('send',item.id)">
              <StickerImage :id="item.id" :alt="item.name"/>{{item.name}}
            </button>
            <button class="star" type="button" :aria-label="(item.favorite?'取消收藏':'收藏')+item.name"
              :disabled="busy||pending" @click="toggle(item)">{{item.favorite?'★':'☆'}}</button>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>
<style scoped>
.stickers{max-height:min(26dvh,260px);overflow:auto;padding:0 4px 8px;font-size:13px}
.stickers nav{position:sticky;top:0;background:white;z-index:1;display:flex;gap:4px;padding:6px 0}
.stickers button{border:0;background:transparent;padding:6px;border-radius:8px}
.stickers button[aria-pressed=true],.stickers button:hover{background:#e6f3ec;color:#155844}
.tiles{display:grid;grid-template-columns:repeat(auto-fill,minmax(86px,1fr));gap:4px}
.tiles>div{position:relative}
.tiles button:first-child{width:100%;font-size:12px;overflow-wrap:anywhere;padding:8px 14px}
.tiles .star{position:absolute;top:0;right:0;font-size:20px;line-height:1;color:#976012;background:white}
</style>
