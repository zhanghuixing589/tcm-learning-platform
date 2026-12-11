<script setup lang="ts">
import { onBeforeUnmount, ref } from "vue";
import { useSessionStore } from "../../shared/stores/session";
import { latestRequest } from "../account/personalCenter";
import { sectionTree, type SectionGroup } from "./api";
import { communityError } from "./editor";
import PostFeed from "./PostFeed.vue";
import SectionNavigation from "./SectionNavigation.vue";
import "../account/account.css";
import "./community.css";
import CommunityCompanion from "./CommunityCompanion.vue";
import TopicExplore from './TopicExplore.vue';
import AccountIcon from '../account/AccountIcon.vue';
import type { Post } from "./types";
import './community-center.css';

const session = useSessionStore();
const groups = ref<SectionGroup[]>([]);
const pending = ref(true);
const error = ref("");
const posts = ref<Post[]>([]);
const requests = latestRequest();
async function load() {
  const ticket = requests.begin();
  pending.value = true;
  error.value = "";
  try {
    const result = await sectionTree();
    if (requests.isCurrent(ticket)) groups.value = result;
  } catch (cause) {
    if (requests.isCurrent(ticket)) error.value = communityError(cause);
  } finally {
    if (requests.isCurrent(ticket)) pending.value = false;
  }
}
void load();
onBeforeUnmount(requests.invalidate);
</script>

<template>
  <div class="community-page community-discovery community-design-v4">
    <div class="community-discovery-layout">
      <div id="community-sections" class="community-navigation-column">
        <p v-if="pending" role="status">正在读取分区…</p>
        <template v-else-if="error">
          <p class="error-message" role="alert">{{ error }}</p>
          <button type="button" @click="load">重新加载分区</button>
        </template>
        <SectionNavigation v-else :groups="groups" />
      </div>
      <div class="community-discovery-main">
        <header id="community-participate" class="community-stream-heading">
          <h1><AccountIcon name="users" :size="22" />科普社区</h1>
          <p>本草之间，与你共谈</p>
        </header>
        <PostFeed compact @loaded="posts = $event?.items || []">
          <template #actions>
            <RouterLink to="/community/circles" class="community-button">专题圈</RouterLink>
            <RouterLink v-if="session.user?.permissions.includes('community:post')" to="/community/posts/new" class="community-button community-primary"><AccountIcon name="plus" :size="17" />发起讨论</RouterLink>
          </template>
        </PostFeed>
      </div>
      <div class="community-design-rail">
        <TopicExplore />
        <CommunityCompanion :groups="groups" :posts="posts" />
      </div>
    </div>
  </div>
</template>
