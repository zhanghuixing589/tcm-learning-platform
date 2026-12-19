<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { useSessionStore } from '../../shared/stores/session';
import { errorMessage } from '../../shared/api/client';
import { scienceApi, scienceLabels as labels, type ScienceResource } from './scienceApi';
import './stage.css';import './science-workflow.css';
const session=useSessionStore(),items=ref<ScienceResource[]>([]),page=ref(1),total=ref(0),loading=ref(false),busy=ref(''),error=ref(''),message=ref('');let epoch=0;
onBeforeUnmount(()=>epoch++);
async function load(){const ticket=++epoch;items.value=[];error.value='';loading.value=true;try{const p=await scienceApi.mine(page.value);if(ticket===epoch){items.value=p.items;total.value=p.total;}}catch(e){if(ticket===epoch)error.value=errorMessage(e);}finally{if(ticket===epoch)loading.value=false;}}
async function submit(r:ScienceResource){const ticket=epoch;busy.value=r.id;error.value='';try{await scienceApi.submit(r);if(ticket!==epoch)return;message.value='已提交运营审核，审核通过后仍需运营者正式发布。';await load();}catch(e){if(ticket===epoch){error.value=errorMessage(e);if((e as {response?:{status?:number}}).response?.status===403)void session.reload().catch(()=>{});}}finally{busy.value='';}}
watch([page,()=>session.user?.id,()=>session.user?.permissions.join(',')],load,{immediate:true});
</script>
<template><section class="stage-page science-workflow"><header class="stage-heading"><div><h1>我的科普投稿</h1><p>内容审核、科普发布和知识来源准入分别管理。</p></div><RouterLink v-if="session.user?.permissions.includes('science:submit')" to="/science/contributions/new">投稿科普资源</RouterLink></header><p v-if="message" role="status">{{ message }}</p><p v-if="error" role="alert" class="science-error">{{ error }} <button @click="load">重试</button></p><p v-if="loading" role="status">正在读取投稿…</p><section v-else-if="!items.length && !error" class="stage-panel">
  <h2>还没有科普投稿</h2>
  <p v-if="session.user?.permissions.includes('science:submit')">已有知识来源不会自动转换为科普资源。选择上方“投稿科普资源”提交资料。</p>
  <template v-else>
    <p>投稿科普资料需要贡献资格。你可以在个人中心查看资格和申请进度。</p>
    <RouterLink to="/account?section=qualification#identity-permissions">查看或申请贡献资格</RouterLink>
  </template>
</section><article v-for="r in items" :key="r.id" class="stage-panel"><h2><RouterLink :to="`/science/resources/${r.id}`">{{ r.title }}</RouterLink></h2><p>当前修订 {{ r.versionNo }} · {{ labels[r.reviewState]||r.reviewState }} · {{ labels[r.professionalState]||r.professionalState }}</p><p>资源发布状态：{{ labels[r.publicationState]||r.publicationState }}<template v-if="r.publishedRevisionId">（发布修订 ID：{{ r.publishedRevisionId }}）</template></p><p v-if="r.publishedRevisionId&&r.publishedRevisionId!==r.revisionId">当前草稿与已发布内容独立；新修订失败不会影响有效的旧发布内容。</p><div class="science-actions"><RouterLink :to="`/science/resources/${r.id}`">查看处理、审核及下架复核</RouterLink><RouterLink v-if="r.reviewState!=='IN_REVIEW'&&session.user?.permissions.includes('science:submit')" :to="`/science/contributions/${r.id}/edit`">创建新修订</RouterLink><button v-if="r.reviewState==='DRAFT'&&session.user?.permissions.includes('science:submit')" :disabled="!!busy||r.processingState!=='SUCCEEDED'" @click="submit(r)">{{ busy===r.id?'正在提交…':'提交审核' }}</button></div><p v-if="r.reviewState==='DRAFT'&&r.processingState!=='SUCCEEDED'">文件状态：{{ r.processingState }}。处理成功后可提交审核。</p></article><nav v-if="total>20" aria-label="投稿分页" class="science-actions"><button :disabled="page===1||loading" @click="page--">上一页</button><span>第 {{ page }} 页</span><button :disabled="page*20>=total||loading" @click="page++">下一页</button></nav></section></template>
