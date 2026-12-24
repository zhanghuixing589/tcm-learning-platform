<script setup lang="ts">
import AccountIcon from '../account/AccountIcon.vue'
defineProps<{current:'chats'|'notifications'|'cases'|'settings'}>()
const links=[
  {key:'chats',icon:'message',label:'私信'},
  {key:'notifications',icon:'bell',label:'通知'},
  {key:'cases',icon:'shield',label:'举报与处罚'},
  {key:'settings',icon:'settings',label:'设置'}
]
</script>
<template>
  <nav aria-label="消息分类">
    <h1>消息中心</h1>
    <RouterLink v-for="item in links" :key="item.key" :to="'/messages/'+item.key"
      :class="{current:current===item.key}" :aria-current="current===item.key?'page':undefined">
      <AccountIcon :name="item.icon"/>{{item.label}}
    </RouterLink>
  </nav>
</template>
