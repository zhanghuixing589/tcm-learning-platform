<script setup lang="ts">
import {computed,ref,onMounted} from 'vue'
import {useSessionStore} from '../../shared/stores/session'
import {errorMessage} from '../../shared/api/client'
import {query,submit} from './caseApi'
import {sections,labels as L,ratio} from './operations'

const session=useSessionStore()
const can=(p:string)=>!!session.user?.permissions.includes(p)
const tabs=sections.filter(s=>s.slice(2).some(can))
const tab=ref(tabs[0]?.[0]), page=ref(1), days=ref(7)
const notice=computed(()=>tab.value==='announcements'), template=computed(()=>tab.value==='notification-templates')
const rule=computed(()=>tab.value==='message-risk-policies')
type Row=Record<string,any>
const rows=ref<Row[]>([]), stats=ref<Row>({}),current=ref<Row>({}),limits=ref<Row>({})
const draft=ref<Row>(),source=ref<Row>(),action=ref(''),reason=ref(''),due=ref(''),expires=ref('')
const loading=ref(false),error=ref(''),busy=ref(false),detail=ref<Row>(),topic=ref(''),name=ref('')
const url=()=>'/admin/'+tab.value
const iso=(s:string)=>s?new Date(s).toISOString():''
let generation=0
async function load(next=tab.value,n=1){
  const seq=++generation;loading.value=true
  tab.value=next;page.value=n;rows.value=[];stats.value={};detail.value=undefined;error.value=''
  draft.value=undefined;source.value=undefined;action.value='';reason.value='';due.value=''
  try{
    const data=await query<any>(url(),{page:n,days:days.value})
    if(seq!==generation)return
    if(rule.value){current.value=data.current;limits.value=data.limits;rows.value=data.items}
    else if(Array.isArray(data))rows.value=data
    else stats.value=data
  }catch(e){if(seq===generation)error.value=errorMessage(e)}finally{if(seq===generation)loading.value=false}
}
onMounted(()=>load())
function edit(mode:string,r?:Row){
  error.value='';action.value=mode;source.value=r;reason.value='';due.value='';expires.value=''
  draft.value=rule.value?{...current.value}:r?{...r.payload}:{title:'',body:'',kind:'ANNOUNCEMENT',priority:'NORMAL',scope:'USERS',targets:'',future:false,ack:false,path:'',code:'',button:'',image:''}
  if(draft.value?.expires){
    const d=new Date(draft.value.expires)
    expires.value=new Date(+d-d.getTimezoneOffset()*60000).toISOString().slice(0,16)
  }
}
function useTemplate(r:Row){
  tab.value='announcements';page.value=1;rows.value=[];edit('create')
  const render=(s:string)=>s.replaceAll('{topic}',()=>topic.value).replaceAll('{name}',()=>name.value)
  Object.assign(draft.value!,r.payload,{title:render(r.payload.title),body:render(r.payload.body),template:r.id,scope:'USERS',targets:'',future:false})
}
let last='',token=''
async function run(mode:string,r?:Row,approve?:boolean){
  if(busy.value)return
  busy.value=true;error.value=''
  try{
    const path=url()+(r?'/'+r.id+'/'+mode:'')
    const payload=draft.value?{...draft.value}:undefined
    if(payload&&notice.value)payload.expires=iso(expires.value)
    const data={payload,reason:reason.value,due:iso(due.value),approve,lockVersion:r?.lockVersion}
    const signature=path+JSON.stringify(data)
    if(last!==signature){last=signature;token=crypto.randomUUID()}
    await submit(path,data,token)
    last='';await load(tab.value,mode==='create'||mode==='versions'||mode==='correct'||mode==='rollback'?1:page.value)
  }catch(e){error.value=errorMessage(e)}finally{busy.value=false}
}
async function details(r:Row,kind:string,n=1){
  const seq=generation
  try{
    const items=await query<Row[]>(url()+'/'+r.id+'/'+kind,{page:n})
    if(seq===generation)detail.value={id:r.id,items,kind,n}
  }catch(e){if(seq===generation)error.value=errorMessage(e)}
}
function begin(r:Row,mode:string){
  source.value=r;action.value=mode;reason.value='';due.value='';error.value=''
}
</script>
<template>
<main class="ops">
 <h1>消息运营</h1>
 <nav><button v-for="[id,title] in tabs" :key="id" :aria-pressed="tab===id" :disabled="busy" @click="load(id)">{{title}}</button></nav>
 <p v-if="error" role="alert">{{error}}</p>
 <p v-if="loading" role="status">读取中…</p>
 <fieldset :disabled="busy||loading">
 <template v-if="draft">
  <h2>{{L[action]}} · {{tabs.find(t=>t[0]===tab)?.[1]}}</h2>
  <div v-if="rule" class="grid">
   <label v-for="(max,k) in limits" :key="k">{{L[k]}} · 当前 {{current[k]}} / 上限 {{max}}<input type="number" min="1" :max="max" v-model.number="draft[k]"></label>
  </div>
  <template v-else>
   <label v-if="template">模板编码<input v-model.trim="draft.code" placeholder="CONTENT_APPROVED"></label>
   <label>标题<input v-model.trim="draft.title" maxlength="160"></label>
   <div class="grid">
    <label>类型<select v-model="draft.kind"><option v-for="k in ['ANNOUNCEMENT','EMERGENCY_MAINTENANCE','MAJOR_SECURITY_RISK']" :key="k" :value="k">{{L[k]}}</option></select></label>
    <label>重要程度<select v-model="draft.priority" @change="draft.ack=false"><option v-for="k in ['NORMAL','IMPORTANT','URGENT']" :key="k" :value="k" :disabled="k==='URGENT'&&draft.kind==='ANNOUNCEMENT'">{{L[k]}}</option></select></label>
    <label v-if="draft.priority!=='NORMAL'"><input type="checkbox" v-model="draft.ack"> 要求确认知悉</label>
   </div>
   <label>正文 {{template?' · 可用变量 {name} 和 {topic}':''}}<textarea rows="5" v-model.trim="draft.body" maxlength="10000"/></label>
   <label>公告配图<select v-model="draft.image"><option value="">无</option><option value="botanical-chrysanthemum.webp">菊花</option><option value="home-herbal-landscape.webp">本草山水</option></select></label>
   <label>链接按钮名称<input maxlength="30" v-model.trim="draft.button"></label>
   <label>站内链接<input v-model.trim="draft.path" placeholder="/messages/notifications/system"></label>
   <div v-if="notice" class="grid">
    <label>接收范围<select v-model="draft.scope" @change="draft.targets='';draft.future=false"><option v-for="k in ['USERS','ROLE','CIRCLE','ALL']" :key="k" :value="k">{{L[k]}}</option></select></label>
    <label v-if="draft.scope!=='ALL'">{{L[draft.scope]}} ID {{draft.scope==='USERS'?'（英文逗号分隔）':''}}<input v-model.trim="draft.targets"></label>
    <label v-else><input type="checkbox" v-model="draft.future"> 后续注册可见</label>
    <label>有效期至（本地时间）<input type="datetime-local" v-model="expires"></label>
   </div>
   <article><img v-if="draft.image" :src="'/images/'+draft.image" alt=""><small>接收预览 · {{L[draft.priority]}}</small><h3>{{draft.title}}</h3><p class="body">{{draft.body}}</p><span>{{draft.button}} {{draft.path}}</span></article>
  </template>
  <label v-if="rule">生效时间（留空则审核后生效）<input v-model="due" type="datetime-local"></label>
  <label>变更原因<input maxlength="300" v-model.trim="reason"></label>
  <button class="primary" @click="run(action,source)">{{notice?'保存为新草稿':rule?'提交独立审核':'保存新版本'}}</button>
  <button @click="load(tab,page)">放弃编辑</button>
 </template>
 <template v-else>
  <button v-if="template||rule||(notice&&can('notification:manage'))" class="primary" @click="edit('create')">新建版本</button>
  <button @click="load(tab,page)">刷新</button>
  <template v-if="tab==='message-statistics'">
   <select v-model.number="days" aria-label="统计时段" @change="load()"><option v-for="n in [1,7,30]" :key="n" :value="n">{{n===1?'今日':'近 '+n+' 日'}}</option></select>
   <div class="grid"><template v-for="(v,k) in stats" :key="k"><article v-if="k!=='trend'">{{L[k]}}<h3>{{v??'暂无数据'}}</h3></article></template></div>
   <h2>每日私信分布（北京时间）</h2>
   <p v-for="r in stats.trend" :key="r.dayKey+r.kind">{{r.dayKey}} · {{r.kind}} · {{r.amount}} 条</p>
  </template>
  <template v-else>
   <div class="grid" v-if="template"><label>姓名变量<input v-model="name"></label><label>主题变量<input v-model="topic"></label></div>
   <p v-if="!loading&&!rows.length">暂无记录</p>
   <article v-for="(r,index) in rows" :key="r.id||index">
    <template v-if="tab==='message-audits'">{{r.created}} UTC · 操作人 #{{r.actor}} · {{L[r.action]}} #{{r.versionId}} · {{L[r.result]}}</template>
    <template v-else>
     <small>#{{r.id}} · {{L[r.state]}} {{r.previousId?' · 源版本 #'+r.previousId:''}} {{r.correction?' · 更正 #'+r.correction:''}} {{r.due?' · 计划 '+r.due+' UTC':''}}</small>
     <template v-if="tab==='message-deliveries'">
      <h3>{{r.title}}</h3><small>{{r.measured}} UTC · {{r.batches}} 批</small>
      <p><span v-for="k in ['total','success','pending','failed','excluded','cancelled','seen']" :key="k">{{L[k]}} {{r[k]}}　</span>未读 {{r.success-r.seen}}</p>
      <p>成功率 {{ratio(r.success,r.total)}} · 阅读率 {{ratio(r.seen,r.success)}} <span v-if="r.ack==='true'"> · 确认 {{r.confirmed}} 人（{{ratio(r.confirmed,r.success)}}）</span></p>
      <button v-if="r.failed&&r.state==='LIVE'" @click="begin(r,'retry')">重试失败项</button>
      <button @click="details(r,'failures')">未投原因</button>
      <button v-if="r.ack==='true'&&can('notification:publish')&&r.state==='LIVE'" @click="details(r,'unconfirmed')">未确认名单</button>
      <div v-if="detail?.id===r.id && detail">
       <p v-if="!detail.items.length">暂无记录</p>
       <p v-for="(v,j) in detail.items" :key="j">{{v.recipient?'用户 #'+v.recipient:'批次 '+v.batch_no+' · '+v.error_code+' · 尝试 '+v.attempts+' 次 · '+v.amount+' 人'}}</p>
       <button v-if="detail.n>1" @click="details(r,detail.kind,detail.n-1)">上一组</button><button v-if="detail.items.length===25" @click="details(r,detail.kind,detail.n+1)">下一组</button>
      </div>
     </template>
     <template v-else>
      <p v-if="rule"><span v-for="(v,k) in r.payload" :key="k">{{L[k]}} {{current[k]}} → {{v}}　</span></p>
      <template v-else>
       <h3>{{r.payload.code}} {{r.payload.title}}</h3>
       <p>{{L[r.payload.kind]}} · {{L[r.payload.priority]}} {{r.payload.ack?' · 须确认':''}} {{notice?L[r.payload.scope]:''}} {{r.payload.targets}} {{r.payload.future?' · 后续注册可见':''}} {{r.payload.expires}}</p>
       <p class="body">{{r.payload.body}}</p><img v-if="r.payload.image" :src="'/images/'+r.payload.image" alt=""><p>{{r.payload.button}} {{r.payload.path}}</p>
      </template>
      <p v-if="r.reason">原因 · {{r.reason}}</p>
      <button v-if="template&&can('notification:manage')" @click="useTemplate(r)">套用至新公告</button>
      <button v-if="!notice&&r.state==='ACTIVE'" @click="begin(r,'rollback')">回滚为新版本</button>
      <button v-if="notice&&r.mine&&can('notification:manage')&&['DRAFT','REJECTED','APPROVED','REVIEW','SCHEDULED'].includes(r.state)" @click="edit('versions',r)">修订并重新送审</button>
      <button v-if="notice&&r.mine&&can('notification:manage')&&r.state==='DRAFT'" @click="run('submit',r)">提交</button>
      <button v-if="r.state==='REVIEW'&&(rule||can('notification:review'))" :disabled="!!r.mine" @click="begin(r,'review')">{{r.mine?'本人提交，不可自审':'审核此版本'}}</button>
      <template v-if="notice&&can('notification:publish')">
       <button v-if="r.state==='APPROVED'" @click="begin(r,'publish')">立即或定时发布</button>
       <button v-if="r.state==='SCHEDULED'" @click="begin(r,'cancel')">取消排期</button>
       <button v-if="['LIVE','STOPPED'].includes(r.state)" @click="begin(r,'withdraw')">撤回</button>
      </template>
      <button v-if="notice&&can('notification:manage')&&['LIVE','WITHDRAWN','STOPPED'].includes(r.state)" @click="edit('correct',r)">发布更正</button>
     </template>
     <div v-if="source?.id===r.id">
      <label v-if="['publish','rollback'].includes(action)&&!template">本地时间（留空立即）<input type="datetime-local" v-model="due"></label>
      <label>操作原因<input maxlength="300" v-model.trim="reason"></label>
      <p v-if="error" role="alert">{{error}}</p>
      <button class="primary" @click="run(action,r,true)">{{action==='review'?'批准':'确认'+L[action]}}</button>
      <button v-if="action==='review'" @click="run(action,r,false)">驳回</button>
      <button @click="source=undefined">返回</button>
     </div>
    </template>
   </article>
   <button :disabled="page===1" @click="load(tab,page-1)">上一页</button> 第 {{page}} 页 <button :disabled="rows.length<25" @click="load(tab,page+1)">下一页</button>
  </template>
 </template>
 </fieldset>
</main>
</template>
<style scoped>
.ops{max-width:1080px;margin:auto;padding:24px 16px 80px;color:#243e35;overflow-wrap:anywhere}
fieldset{border:0;padding:0;min-width:0;margin:18px 0}
nav{border-bottom:1px solid #cedbd1;padding-bottom:12px}
button,input,textarea,select{background:white;color:inherit;font:inherit;border:1px solid #bdcec6;border-radius:8px;padding:9px 13px;max-width:100%;box-sizing:border-box}
button{cursor:pointer;margin:4px 6px 4px 0}
button:hover:not(:disabled){border-color:#256554}
button:disabled{opacity:.55;cursor:default}
.primary,[aria-pressed=true]{background:#205948;color:white}
label{display:block;margin:10px 0}
input:not([type=checkbox]),textarea,label select{display:block;margin-top:5px;width:100%}
article{border:1px solid #dae4dd;background:white;border-radius:12px;padding:18px;margin:14px 0}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(210px,100%),1fr));gap:10px;align-items:center}
img{display:block;width:100%;max-height:180px;object-fit:cover}.body{white-space:pre-wrap;line-height:1.8}
small{color:#526960}
[role=alert]{color:#9e351e}
</style>
