<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { errorMessage } from '../../shared/api/client'
import { directApi, type Peer, type Scope, type Settings } from './directApi'

import { useUpdates } from './realtime'

const emit=defineEmits<{changed:[]}>()
const settings=ref<Settings>(), blocked=ref<Peer[]>([])
const busy=ref(false), error=ref(''), note=ref('')
const scopes:Record<Scope,string>={ EVERYONE:'允许所有人',FOLLOWING:'仅我关注的人',MUTUAL:'仅互相关注的人',NOBODY:'关闭私信' }
let live=true
onBeforeUnmount(()=>{ live=false })
async function run(fn:()=>Promise<void>) {
  if (busy.value) return
  busy.value=true
  note.value=error.value=''
  try { await fn() } catch(e) { error.value=errorMessage(e) } finally { busy.value=false }
}
function load() {
  void run(async()=>{
    const [preferences,people]=await Promise.all([directApi.settings(),directApi.blocks()])
    settings.value=preferences
    blocked.value=people
  })
}
useUpdates(async changes=>{
  if(busy.value || (changes && !changes.some(c=>c.type==='SETTINGS_CHANGED'))) return
  const [preferences,people]=await Promise.all([directApi.settings(),directApi.blocks()])
  if(live && !busy.value && preferences.lockVersion>=(settings.value?.lockVersion??0)) {
    settings.value=preferences
    blocked.value=people
  }
})
onMounted(load)
function change(e:Event) {
  if (!settings.value) return
  const el=e.target as HTMLSelectElement
  const next={...settings.value,dmScope:el.value as Scope}
  el.value=settings.value.dmScope
  void run(async()=>{
    settings.value=await directApi.save(next)
    note.value='接收范围已保存'
  })
}
function unblock(peer:Peer) {
  if (!window.confirm('解除拉黑不会恢复关注关系。确认解除？')) return
  void run(async()=>{
    await directApi.unblock(peer.id)
    blocked.value=blocked.value.filter(item=>item.id!==peer.id)
    if(live) emit('changed')
  })
}
</script>
<template>
  <section class="dm-panel">
    <header><h2>私信设置</h2><button :disabled="busy" @click="load">刷新</button></header>
    <p v-if="error" role="alert" class="dm-error">{{error}}</p>
    <p v-if="note" role="status">{{note}}</p>
    <template v-if="settings">
      <label>谁可以给我发私信
        <select :value="settings.dmScope" :disabled="busy" @change="change">
          <option v-for="(name,key) in scopes" :key="key" :value="key">{{name}}</option>
        </select>
      </label>
      <p>新范围立即生效，包括已有会话。历史消息会保留。允许所有人时，陌生人须先发送一条请求。</p>
      <h3>黑名单</h3>
      <p>拉黑会解除双方关注，禁止私信、重新关注和直接评论回复。</p>
      <p v-if="!blocked.length">黑名单为空</p>
      <div v-for="peer in blocked" :key="peer.id" class="dm-actions">
        <strong>{{peer.nickname}}</strong>
        <button :disabled="busy" @click="unblock(peer)">解除拉黑</button>
      </div>
    </template>
  </section>
</template>
