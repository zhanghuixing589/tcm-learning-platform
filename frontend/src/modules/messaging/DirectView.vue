<script setup lang="ts">
import { useSessionStore } from '../../shared/stores/session'
import { useMessaging } from './availability'
import DirectInbox from './DirectInbox.vue'
import './messages.css'

const session = useSessionStore()
const enabled = useMessaging()
</script>

<template>
  <DirectInbox v-if="enabled && session.user" :key="session.user.id" :actor="session.user.id" />
  <p v-else class="dm-offline" role="status">{{ enabled === null ? '正在读取私信设置…' : '私信暂未开放' }}</p>
</template>
