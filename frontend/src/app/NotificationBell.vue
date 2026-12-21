<script setup lang="ts">
import { ref,watch,onBeforeUnmount,onMounted } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '../shared/stores/session';
import { notificationApi } from '../modules/account/notificationApi';
import AccountIcon from '../modules/account/AccountIcon.vue';
const session=useSessionStore(),route=useRoute(),count=ref<number|null>(null);let epoch=0;
async function reload(){const ticket=++epoch;count.value=null;if(!session.user)return;try{const result=await notificationApi.count();if(ticket===epoch)count.value=result;}catch{/* A failed count must not masquerade as zero unread. */}}
watch([()=>session.user?.id,()=>route.fullPath],reload,{immediate:true});
onMounted(()=>window.addEventListener('notifications-changed',reload));onBeforeUnmount(()=>{epoch++;window.removeEventListener('notifications-changed',reload);});
</script>
<template><RouterLink :to="session.user?'/account/notifications':'/login?redirect=/account/notifications'" class="portal-capability" :aria-label="count===null?'消息通知':'消息通知，'+count+'条未读'"><AccountIcon name="bell" :size="21"/><span>消息<small v-if="count">{{ count>99?'99+':count }} 条未读</small></span></RouterLink></template>
