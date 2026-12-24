<script setup lang="ts">
import { useSessionStore } from "../../shared/stores/session";
import { useMessaging } from "../messaging/availability";
const directMessages = useMessaging();
defineProps<{ kind: "security" | "privacy" }>();
const session = useSessionStore();
</script>
<template>
  <section class="account-business-panel">
    <template v-if="kind === 'security'"><h1>账号安全</h1><p class="account-panel-description">查看当前账号信息与可用的安全功能。</p>
      <dl class="account-preferences-list"><div><dt>登录账号</dt><dd>{{ session.user?.username || '暂未加载' }}</dd></div><div><dt>登录方式</dt><dd>当前使用账号与密码登录。<br />密码修改功能暂未开放。<br /><button type="button" disabled>修改密码 · 暂未开放</button></dd></div><div><dt>退出当前登录</dt><dd>可以通过右上角头像菜单退出登录。</dd></div></dl>
    </template>
    <template v-else><h1>隐私设置</h1>
      <RouterLink v-if="directMessages" to="/messages/settings">消息偏好、私信接收范围与黑名单 →</RouterLink>
      <p v-else class="account-panel-description">以下为平台当前的数据可见范围；可自行调整的隐私开关暂未开放。</p>
      <dl class="account-preferences-list"><div><dt>公开主页</dt><dd>展示公开资料、公开身份标识、获赞、关注和粉丝数量，以及允许公开访问的发表内容。</dd></div><div><dt>私人记录</dt><dd>收藏、浏览历史、点赞记录和本人稿件管理仅供登录本人访问。</dd></div><div><dt>关注与粉丝</dt><dd>通过用户主页查看现有公开关系列表。</dd></div></dl>
    </template>
  </section>
</template>
