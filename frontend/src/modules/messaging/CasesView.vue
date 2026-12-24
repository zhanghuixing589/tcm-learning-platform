<script setup lang="ts">
import {useSessionStore} from '../../shared/stores/session'
import {useMessaging} from './availability'
import CasesPanel from './CasesPanel.vue'
const session=useSessionStore(),enabled=useMessaging()
</script>
<template>
  <CasesPanel v-if="enabled && session.user" :key="session.user.id"/>
  <p v-else role="status">{{enabled===null?'正在读取设置…':'私信暂未开放'}}</p>
</template>
