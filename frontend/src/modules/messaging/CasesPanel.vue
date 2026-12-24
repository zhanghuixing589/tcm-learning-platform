<script setup lang="ts">
import {computed,onMounted,ref,onBeforeUnmount} from 'vue'
import {useSessionStore} from '../../shared/stores/session'
import {errorMessage} from '../../shared/api/client'
import MessageNav from './MessageNav.vue'
import AccountIcon from '../account/AccountIcon.vue'
import './notices.css'
import {directApi} from './directApi'
import {paths,reasons,states,levels,query,submit,type CaseItem,type Snapshot} from './caseApi'

const session=useSessionStore()
const staff=session.user?.permissions?.some(p=>['message:case:manage','message:appeal:review','message:penalty:review','message:audit:read'].includes(p))
const tab=ref<keyof typeof paths>('reports')
const defaults=()=>({status:'',risk:''})
const filters=ref<Record<string,string>>(defaults()),page=ref(1),rows=ref<CaseItem[]>([])
const detail=ref<CaseItem>(),snapshot=ref<Snapshot>(),busy=ref(false),error=ref(''),action=ref('')
const file=ref<File>(),fields=ref<Record<string,string|number>>({})
const path=computed(()=>paths[tab.value])
const labels:Record<string,string>={
  claim:'认领',accept:'受理',reject:'不受理',duplicate:'关联重复案件',recuse:'回避',refer:'转交独立复核',
  'request-evidence':'要求补证',limit:'限制陌生人首联 24 小时',decide:'作出决定',approve:'批准永久禁发',
  'decline-major':'退回重审',admit:'受理逾期申请',decline:'拒绝逾期申请',uphold:'维持',dismiss:'维持原结论',
  adjust:'调整',revoke:'撤销',supplements:'提交补证',appeals:'正式申诉','late-intakes':'申请逾期受理',report:'举报',timeout:'补证到期'
}
const actions=computed(()=>{
  const d=detail.value
  if(!d)return []
  if(tab.value==='reports')return d.canSupply?['supplements']:[]
  if(tab.value==='penalties'){
    if(!d.canAppeal)return []
    const deadline=d.decisions?.find(it=>it.decisionId===d.decisionId)?.deadline
    return deadline && Date.parse(deadline)<=Date.now()?['late-intakes']:['appeals']
  }
  if(!d.mine)return d.canClaim?['claim']:[]
  const available={
    NEW:['accept','reject','duplicate'],HANDLING:['request-evidence','refer','limit','decide'],REVIEW:['decide'],
    EVIDENCE:[],MAJOR:['approve','decline-major'],LATE:['admit','decline'],APPEAL:['uphold','adjust','revoke'],
    CORRECTION:['dismiss','adjust','revoke'],CLOSED:[]
  }
  return [...available[d.status],'recuse']
})
const deciding=computed(()=>['decide','adjust','revoke'].includes(action.value))
const outcomes:Record<string,string>={CLEAR:'未发现违规',INSUFFICIENT:'证据不足',VIOLATION:'违规成立',REVOKED:'已撤销'}
const time=(v?:string)=>v?new Date(v).toLocaleString('zh-CN'):'—'
let active=true,key='',last=''
onBeforeUnmount(()=>{active=false})
function choose(name=''){
  fields.value={};action.value=name;file.value=undefined;error.value=''
}
async function run(fn:()=>Promise<void>){
  if(busy.value)return
  busy.value=true;error.value=''
  try{await fn()}catch(e){error.value=errorMessage(e)}finally{busy.value=false}
}
function list(next=tab.value,n=1){
  if(busy.value)return
  if(tab.value!==next)filters.value=defaults()
  tab.value=next;page.value=n;detail.value=undefined;snapshot.value=undefined;rows.value=[];choose()
  return run(async()=>{rows.value=await query<CaseItem[]>(path.value,{...filters.value,page:n})})
}
async function open(id:string){
  snapshot.value=undefined;choose()
  detail.value=await query<CaseItem>(path.value+'/'+id)
}
function inspect(id:string){
  snapshot.value=undefined
  return run(async()=>{snapshot.value=await query<Snapshot>(path.value+'/'+detail.value!.id+'/evidence/'+id)})
}
function save(){
  const d=detail.value!
  return run(async()=>{
    const url=path.value+'/'+d.id+'/'+action.value
    const data:Record<string,unknown>={lockVersion:d.lockVersion,...fields.value}
    if(tab.value==='penalties')data.decisionId=d.decisionId
    if(data.messageIds)data.messageIds=String(data.messageIds).trim().split(/[,，\s]+/)
    else delete data.messageIds
    if(file.value)data.attachmentId=await directApi.upload(file.value)
    if(!active)return
    const signature=url+JSON.stringify(data)
    if(signature!==last){last=signature;key=crypto.randomUUID()}
    await submit(url,data,key)
    detail.value=undefined;snapshot.value=undefined;choose()
    if(active)await open(d.id)
  })
}
onMounted(()=>list())
</script>
<template>
  <div class="notice-center">
    <MessageNav class="notice-side" current="cases"/>
    <section class="notice-feed cases" aria-label="举报与处罚">
    <nav class="notice-tabs" aria-label="举报与处罚分类"><button :disabled="busy" :aria-pressed="tab==='reports'" @click="list('reports')">我的举报</button>
      <button :disabled="busy" :aria-pressed="tab==='penalties'" @click="list('penalties')">我的处罚</button>
      <button v-if="staff" :aria-pressed="tab==='cases'" @click="list('cases')">案件办理</button></nav>
    <p role="alert" v-if="error && !action">{{error}} <button v-if="!detail" @click="list(tab,page)">重试</button></p>
    <p v-if="busy" role="status">处理中…</p>
    <template v-if="!detail">
      <form v-if="tab==='cases'" @submit.prevent="list()">
        <input v-for="(name,k) in {number:'案件编号',subject:'被举报用户 ID',handler:'处理人 ID'}" :key="k" v-model="filters[k]" :placeholder="name" :aria-label="name" inputmode="numeric">
        <select v-model="filters.status" aria-label="案件状态"><option value="">所有状态</option><option v-for="(s,k) in states" :key="k" :value="k">{{s}}</option></select>
        <select v-model="filters.risk" aria-label="风险"><option value="">全部风险</option><option value="HIGH">高</option><option value="NORMAL">中</option><option value="LOW">低</option></select>
        <label>起始 UTC <input type="datetime-local" v-model="filters.from"></label>
        <label>结束 UTC <input type="datetime-local" v-model="filters.until"></label>
        <label><input type="checkbox" v-model="filters.due" true-value="true" false-value="">一天内到期</label><button>筛选</button>
      </form>
      <div v-if="!busy && !error && !rows.length" class="case-empty" role="status">
        <AccountIcon name="shield" :size="38"/>
        <strong>{{page>1?'本页暂无记录':tab==='reports'?'暂无举报记录':tab==='penalties'?'暂无处罚记录':'暂无符合条件的案件'}}</strong>
        <span v-if="page===1 && tab==='reports'">提交举报后，可在这里查看进度。</span>
      </div>
      <button class="row" v-for="r in rows" :key="r.id" @click="run(()=>open(r.id))">
        <span class="case-summary">
          <b>{{r.reason?reasons[r.reason]:'私信处理记录'}}</b>
          <small>#{{r.id}} · <time>{{time(r.createdAt)}}</time></small>
        </span>
        <span v-if="r.subject">用户 {{r.subject}} · {{r.handler?'处理人 '+r.handler:'待认领'}} · {{r.risk}}</span>
        <span class="case-state" :class="{closed:r.status==='CLOSED'}">{{states[r.status]}}</span>
        <span aria-hidden="true" class="arrow">›</span>
      </button>
      <button v-if="page>1" @click="list(tab,page-1)">上一页</button><button v-if="rows.length===20" @click="list(tab,page+1)">下一页</button>
    </template>
    <article v-else>
      <button @click="list(tab,page)">返回列表</button> <button @click="run(()=>open(detail!.id))">刷新</button>
      <h2>#{{detail.id}} · {{states[detail.status]}}</h2>
      <p v-if="detail.reason">{{reasons[detail.reason]}} {{detail.result}}</p>
      <p v-if="detail.dueAt">补证截止 {{time(detail.dueAt)}}</p>
      <p v-if="detail.conversationId"><RouterLink :to="'/messages/chats/'+detail.conversationId">查看本人会话</RouterLink></p>
      <p v-if="tab==='penalties'">已正式申诉 {{detail.rounds}} / 2 轮。复核期间原决定继续执行，禁发不影响接收与查看记录。</p>
      <p v-for="(o,i) in detail.outcomes" :key="i">{{outcomes[o.outcome]}} · {{o.summary}} · {{o.basis}} {{o.policy}}</p>
      <section v-for="p in detail.decisions" :key="p.startsAt">
        <b>{{levels[p.severity]}} · {{p.penaltyStatus==='REVOKED'?'已撤销':p.penaltyStatus==='EXPIRED'?'已到期':'生效中'}}</b>
        <p>{{time(p.startsAt)}} 至 {{p.endsAt?time(p.endsAt):'无固定截止'}}</p>
        <p>{{p.summary || '临时限流'}} {{p.basis}} {{p.policy}}</p>
        <p v-if="p.deadline">申诉截止 {{time(p.deadline)}}</p>
      </section>
      <template v-if="tab==='cases'">
        <p v-if="!detail.mine && !detail.canClaim && detail.status!=='CLOSED'">已指派或不符合办理资格。当事人、回避者与原决定人员不得自审。</p>
        <p v-for="(e,i) in detail.timeline" :key="i">{{time(e.atTime)}} · {{e.actor || "系统"}} · {{labels[e.action]}} → {{states[e.state]}}</p>
        <p v-for="(e,i) in detail.history" :key="'h'+i">有效记录 · {{levels[e.severity]}} {{time(e.endsAt)}}</p>
        <p v-for="(e,i) in detail.reasons" :key="'r'+i">{{levels[e.severity]}} · {{outcomes[e.outcome]}} · {{e.summary}} · {{e.policy}} {{e.basis}} · 内部理由 {{e.reason}}</p>
        <details v-if="detail.audit"><summary>证据访问审计</summary>
          <p v-for="(e,i) in detail.audit" :key="i">{{time(e.atTime)}} · 用户 {{e.actor}} · 证据 #{{e.evidence}} · {{e.allowed?'允许':'拒绝'}}</p>
        </details>
        <p v-if="detail.evidence">仅按需查看，每次访问单独留痕。</p>
        <button v-for="id in detail.evidence" :key="id" @click="inspect(id)">证据 #{{id}}</button>
        <section v-if="snapshot">
          <button @click="snapshot=undefined">收起</button>
          <p>提交人 {{snapshot.submitterId}} · 取证 {{time(snapshot.capturedAt)}}</p>
          <p v-if="snapshot.messageId">消息 #{{snapshot.messageId}} · 发送人 {{snapshot.senderId}} · {{time(snapshot.sentAt)}}</p>
          <p>{{snapshot.payload}}</p>
          <img v-if="snapshot.image" :src="'data:'+snapshot.mediaType+';base64,'+snapshot.image" alt="案件图片证据">
          <small>SHA-256 {{snapshot.digest}}</small>
        </section>
      </template>
      <nav><button v-for="name in actions" :key="name" :disabled="busy" :aria-pressed="name===action" @click="choose(name)">
        {{name==='supplements' && detail.status==='CLOSED'?'补证申请纠错':labels[name]}}</button></nav>
      <form v-if="action" :key="action" @submit.prevent="save">
        <template v-if="tab==='cases'">
          <select v-if="action==='accept'" v-model="fields.risk" required aria-label="风险等级"><option value="HIGH">高风险</option><option value="NORMAL">中风险</option><option value="LOW">低风险</option></select>
          <input v-if="action==='duplicate'" required v-model="fields.duplicateId" placeholder="关联案件编号">
          <template v-if="deciding">
            <select v-if="action!=='revoke'" required v-model="fields.outcome" aria-label="结论">
              <option value="CLEAR">未发现违规</option><option value="INSUFFICIENT">证据不足</option><option value="VIOLATION">违规成立</option>
            </select>
            <select v-if="fields.outcome==='VIOLATION'" required v-model="fields.severity" aria-label="措施">
              <option v-for="(level,i) in levels.slice(1)" :key="i" :value="i+1">{{level}}</option>
            </select>
            <input v-if="fields.severity===2" required type="number" min="1" v-model.number="fields.days" placeholder="限制天数">
            <input required v-model="fields.policy" maxlength="64" placeholder="规则版本">
            <input required v-model="fields.basis" maxlength="300" placeholder="适用依据">
          </template>
          <textarea v-if="deciding || ['reject','duplicate','request-evidence'].includes(action)" required v-model="fields.summary" maxlength="500" placeholder="公开摘要或补证要求，请勿包含当事人身份"/>
          <textarea v-if="action!=='claim'" required v-model="fields.reason" maxlength="1000" placeholder="内部理由"/>
        </template>
        <template v-else>
          <textarea required v-model="fields.statement" maxlength="2000" placeholder="说明情况或申诉理由"/>
          <label class="case-ids">同一会话的消息编号（选填）
            <input v-model="fields.messageIds" placeholder="多个编号用逗号分隔">
          </label>
          <label>补充图片 <input type="file" accept="image/png,image/jpeg,image/webp" @change="file=($event.target as HTMLInputElement).files?.[0]"></label>
        </template>
        <button type="button" :disabled="busy" @click="choose()">取消</button>
        <p v-if="error" role="alert">{{error}}</p>
        <button :disabled="busy" class="primary">确认{{labels[action]}}</button>
      </form>
    </article>
    </section>
  </div>
</template>
<style scoped>
.cases{font-size:15px;line-height:1.65;color:#263e34}
.case-empty{display:grid;justify-items:center;gap:8px;padding:clamp(65px,15vh,160px) 10px;text-align:center;color:#65776e;font-size:14px}
.case-empty svg{color:#769686;margin-bottom:6px}
.case-empty strong{color:#32483e;font-size:16px;font-weight:550}
.cases .row{display:flex;width:100%;gap:12px;padding:20px 6px;border-radius:0;border-bottom:1px solid var(--line)}
.case-summary{display:grid;gap:4px;margin-right:auto;min-width:0}
.case-summary b{font-size:16px;color:#243a30}
.case-summary small{font-size:13px;color:#69786f}
.case-state{flex:none;padding:3px 10px;background:#e9f4ee;color:#245d48;border-radius:16px;font-size:13px}
.case-state.closed{background:#f3f5f4;color:#56675e}
.arrow{font-size:22px;color:#74877c}
article{padding-block:14px}
article h2{font-size:18px;margin:16px 0}
article p{margin:10px 0}
article nav,form{display:flex;flex-wrap:wrap;gap:10px;align-items:center;margin:16px 0}
article section,form{padding:16px;border-radius:12px;background:#f6f8f7;margin-block:16px;min-width:0}
article nav button,form button{background:#fff;border:1px solid #dce6e0;padding:8px 16px}
.cases form .primary,.cases form .primary:hover{background:#225744;color:white}
form input,form select,form textarea{font:inherit;padding:9px;border:1px solid #ccdad1;border-radius:8px;background:white;color:inherit;max-width:100%;min-width:0}
form label{min-width:0;max-width:100%}
form textarea,form [role=alert]{width:100%}
.case-ids,.case-ids input{display:block;width:100%}
form textarea{min-height:100px;resize:vertical}
img{display:block;max-width:100%;max-height:50vh}
@media(max-width:520px){
  .cases .notice-tabs{justify-content:flex-start;gap:6px}
  .cases .notice-tabs button{padding-inline:9px}
  .cases .row{flex-wrap:wrap;gap:6px}
  .case-summary{flex:1 1 130px}
  .cases .row>span:nth-child(2):not(.case-state){order:1;width:100%}
  article section,form{padding:12px}
}
</style>
