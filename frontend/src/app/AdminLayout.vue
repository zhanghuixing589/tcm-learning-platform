<script setup lang="ts">
import { useRoute } from "vue-router";
import { useSessionStore } from "../shared/stores/session";
import { provideMessaging } from '../modules/messaging/availability'
const messaging = provideMessaging()
const session = useSessionStore();
const route = useRoute();
</script>
<template>
  <a class="skip-link" href="#main">跳到主要内容</a>
  <div class="admin-shell">
    <aside class="admin-sidebar">
      <RouterLink to="/" class="brand">中医科普 · 管理</RouterLink>
      <nav aria-label="后台导航"><RouterLink v-if="session.user?.roles.includes('ADMIN')" to="/admin/community/circle-policies">专题圈政策</RouterLink><RouterLink v-if="session.user?.permissions.includes('community:section:govern')" to="/community/governance/circle-applications">圈子申请待办</RouterLink><RouterLink v-if="session.user?.permissions.includes('community:risk-policy:manage')" to="/admin/community/governance-policies">社区风险规则</RouterLink><RouterLink v-if="session.user?.permissions.includes('knowledge:taxonomy:manage')" to="/admin/knowledge/categories">知识目录与标签</RouterLink>
        <RouterLink v-if="session.user?.permissions.includes('community:topic:manage')" to="/admin/community/topics">社区话题</RouterLink>
        <RouterLink v-if="messaging && session.user?.permissions.includes('message:sticker:manage')" to="/admin/stickers">系统表情</RouterLink>
        <RouterLink
          v-if="session.user?.permissions.includes('system:user:manage')"
          to="/admin/applications"
          >资格申请</RouterLink
        ><RouterLink
          v-if="session.user?.permissions.includes('system:user:manage')"
          to="/admin/users"
          >用户管理</RouterLink
        ><RouterLink
          v-if="session.user?.permissions.includes('system:job:manage')"
          to="/admin/jobs"
          >技术任务</RouterLink
        ><RouterLink
          v-if="session.user?.permissions.includes('community:section:manage')"
          to="/admin/community/sections"
          >分区管理</RouterLink
        ><RouterLink
          v-if="session.user?.permissions.includes('community:quota:manage')"
          to="/admin/community/quotas"
          >正文扩容审批</RouterLink
        ><RouterLink
          v-if="session.user?.permissions.includes('community:section:manage')"
          to="/admin/community/policies"
          >社区文本政策</RouterLink
        ><RouterLink
          v-if="
            session.user?.permissions.some((p) =>
              ['source:review', 'knowledge:review', 'community:article:history', 'science:review', 'science:professional:review'].includes(p),
            )
          "
          to="/reviews"
          >内容审核</RouterLink
        ><RouterLink to="/account">返回个人中心</RouterLink>
      </nav>
    </aside>
    <div class="admin-content"><header class="admin-topbar"><div>平台管理 <span aria-hidden="true"> / </span><strong>{{ route.meta.title }}</strong></div><div>{{ session.user?.nickname }}<RouterLink to="/">返回学习门户 ↗</RouterLink></div></header><main id="main" class="admin-main" tabindex="-1"><RouterView /></main></div>
  </div>
</template>
