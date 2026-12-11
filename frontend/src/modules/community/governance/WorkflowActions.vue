<script setup lang="ts">
import { computed,ref,watch } from 'vue';
import type { CaseDetail } from '../governanceApi';
import { reportReasons } from '../governanceApi';
import { useWorkflowCommand } from '../useWorkflowCommand';
const props=defineProps<{item:CaseDetail;refresh:()=>Promise<void>}>();
const mode=ref('decision'),requestId=ref(''),outcome=ref(''),action=ref('HIDE'),scope=ref('VERSION'),summary=ref(''),reason=ref(''),policy=ref(''),risk=ref(''),basis=ref('NEW_EVIDENCE'),declared=ref(false);
const reasonCode=ref('OTHER'),referralRisk=ref('PROFESSIONAL_REQUIRED');
const command=useWorkflowCommand(props.refresh,()=>{summary.value='';reason.value='';policy.value='';risk.value='';declared.value=false;});
const modes=computed(()=>[{id:'decision',label:'作出普通决定',allow:props.item.canDecide},{id:'appeal',label:'处理正式申诉',allow:props.item.canReviewAppeal&&props.item.appeals?.items.some(r=>r.status==='PENDING')},{id:'intake',label:'审核逾期受理',allow:props.item.canReviewIntake&&props.item.lateIntakes?.items.some(r=>r.status==='PENDING')},{id:'correction',label:'审核补证纠错',allow:props.item.canReviewCorrection&&props.item.corrections?.items.some(r=>['PENDING','DEFERRED'].includes(r.status))},{id:'referral',label:'转专业／独立复核',allow:props.item.canRefer},{id:'recusal',label:'声明本案回避',allow:props.item.canRecuse}].filter(m=>m.allow));
const selected=computed(()=>modes.value.some(m=>m.id===mode.value)?mode.value:modes.value[0]?.id);
const requests=computed(()=>selected.value==='appeal'?props.item.appeals?.items.filter(r=>r.status==='PENDING'):selected.value==='intake'?props.item.lateIntakes?.items.filter(r=>r.status==='PENDING'):selected.value==='correction'?props.item.corrections?.items.filter(r=>['PENDING','DEFERRED'].includes(r.status)):[]);
const outcomes=computed(()=>selected.value==='appeal'?['UPHELD','REVOKED','ADJUSTED']:selected.value==='intake'?['ACCEPTED','REJECTED']:['REOPEN','REJECTED']);
watch(modes,m=>{if(!m.some(x=>x.id===mode.value))mode.value=m[0]?.id||'';},{immediate:true});
watch(requests,r=>{if(!r?.some(x=>x.id===requestId.value))requestId.value=r?.[0]?.id||'';},{immediate:true});
watch(outcomes,o=>{if(!o.includes(outcome.value))outcome.value=o[0]||'';},{immediate:true});
const labels:Record<string,string>={UPHELD:'维持',REVOKED:'撤销',ADJUSTED:'调整',ACCEPTED:'受理为正式申诉',REJECTED:'不受理',REOPEN:'受理并重新审查'};
async function submit(){const m=selected.value;if(!m)return;const base='/community/governance/',c=props.item;let path=base+'cases/'+c.id;let input:Record<string,unknown>={lockVersion:c.lockVersion,reason:reason.value};
 if(m==='decision'){path+='/decisions';input={lockVersion:c.lockVersion,action:action.value,scope:action.value==='HIDE'?scope.value:'NONE',riskAssessment:'ORDINARY',riskReason:risk.value,reasonCode:reasonCode.value,publicSummary:summary.value,reasonText:reason.value,policyBasis:policy.value,conflictFree:declared.value};}
 else if(m==='referral'){path+='/referrals';input.riskAssessment=referralRisk.value;}
 else if(m==='recusal')path+='/recusals';
 else{const request=requests.value?.find(r=>r.id===requestId.value)||requests.value?.[0];if(!request)return;path=base+({appeal:'appeals',intake:'late-intakes',correction:'corrections'}[m])+'/'+request.id+'/decisions';input={caseLockVersion:c.lockVersion,lockVersion:request.lockVersion,outcome:outcomes.value.includes(outcome.value)?outcome.value:outcomes.value[0],publicSummary:summary.value,reasonText:reason.value,conflictFree:declared.value};if(m==='appeal')Object.assign(input,{adjustedAction:action.value,adjustedScope:action.value==='HIDE'?scope.value:'NONE',policyBasis:policy.value,riskReason:risk.value,basisCategory:basis.value});}
 await command.send(path,input);
}
</script>
<template><section class="governance-card"><h2>案件处理</h2><p>本案固定版本；普通决定须人工核对风险、政策与利益冲突。医学或高敏感材料转待复核，缺少合格人员时保持待处理。</p><p v-if="!modes.length">当前账号没有可执行动作。</p>
 <form v-else class="governance-form" aria-label="案件处理表单" aria-describedby="workflow-error" @submit.prevent="submit"><label>处理类型<select v-model="mode"><option v-for="m in modes" :key="m.id" :value="m.id">{{ m.label }}</option></select></label>
 <template v-if="['appeal','intake','correction'].includes(selected||'')"><label>申请记录<select v-model="requestId"><option v-for="r in requests" :key="r.id" :value="r.id">申请 #{{ r.id }}</option></select></label><label>处理结论<select v-model="outcome"><option v-for="o in outcomes" :key="o" :value="o">{{ labels[o] }}</option></select></label></template>
 <label v-if="selected==='decision'">处理理由类别<select v-model="reasonCode"><option v-for="(label,code) in reportReasons" :key="code" :value="code">{{ label }}</option></select></label>
 <label v-if="selected==='referral'">待复核类型<select v-model="referralRisk"><option value="PROFESSIONAL_REQUIRED">医学或其他专业问题</option><option value="HIGH_SENSITIVITY">高敏感事项，等待独立复核</option></select></label>
 <template v-if="selected==='decision'||selected==='appeal'"><label>处理动作（调整时适用）<select v-model="action"><option value="HIDE">隐藏</option><option value="DISMISS_REPORT">不采纳举报／解除本案限制</option></select></label><label v-if="action==='HIDE'">隐藏范围<select v-model="scope"><option value="VERSION">仅指定版本</option><option value="RESOURCE">整条内容，后续版本也受限制</option></select></label><label>政策依据<textarea v-model="policy" required maxlength="2000" rows="3" /></label><label>普通风险认定依据<textarea v-model="risk" required maxlength="2000" rows="3" /></label><label v-if="selected==='appeal'">结论依据类别<select v-model="basis"><option value="NEW_EVIDENCE">新证据</option><option value="ORIGINAL_CONFIRMED">原决定依据成立</option><option value="ORIGINAL_ERROR">原处理错误</option><option value="POLICY_CHANGE">政策变化</option></select></label></template>
 <label v-if="!['recusal','referral'].includes(selected||'')">公开结果摘要<textarea v-model="summary" required maxlength="500" rows="3" /></label><label>{{ ['recusal','referral'].includes(selected||'')?'说明理由':'内部事实与处理依据' }}<textarea v-model="reason" required :maxlength="['recusal','referral'].includes(selected||'')?2000:5000" rows="4" /></label>
 <label v-if="!['recusal','referral'].includes(selected||'')" class="governance-check"><input v-model="declared" type="checkbox" required />我已核对材料，确认不存在本案利益冲突，且符合当前处理资格。</label><p id="workflow-error" role="alert">{{ command.error.value }}</p><p role="status">{{ command.success.value }}</p><button :disabled="command.busy.value">{{ command.busy.value?'提交中…':'提交处理结果' }}</button><button type="button" :disabled="command.busy.value" @click="refresh">重新加载最新状态</button></form></section></template>
