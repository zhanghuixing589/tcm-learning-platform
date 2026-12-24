export const sections = [
  ['announcements','公告与定向通知','notification:manage','notification:review','notification:publish'],
  ['message-deliveries','投递记录','notification:delivery:manage'],
  ['notification-templates','通知模板','notification:template:manage'],
  ['message-risk-policies','风控规则','message:risk-policy:manage'],
  ['message-statistics','运营概览','message:statistics:read'],
  ['message-audits','操作日志','message:audit:read']
]
export const opsPermissions=sections.flatMap(s=>s.slice(2))
export const ratio=(n:number,d:number)=>d?(100*n/d).toFixed(1)+'%':'暂无数据'
export const labels:Record<string,string>={
  daily:'每日陌生人数',minute:'每分钟文字',repeat:'每分钟重复内容',request:'首次字数',text:'普通字数',
  imageMB:'图片大小 MB',images:'每分钟图片',recall:'撤回秒数',forward:'转发条数',threads:'转发会话数',evidence:'举报证据条数',cooldown:'拒绝冷却天数',
  DRAFT:'草稿',REVIEW:'待审核',REJECTED:'已驳回',APPROVED:'可发布',SCHEDULED:'已排期',SUPERSEDED:'已替换',LIVE:'已发布',BLOCKED:'发布权限失效',
  CANCELLED:'已取消',WITHDRAWN:'已撤回',STOPPED:'已停止',EXPIRED:'已到期',ACTIVE:'已批准',
  NORMAL:'普通',IMPORTANT:'重要',URGENT:'紧急',ALL:'全体',ROLE:'角色',CIRCLE:'圈子',USERS:'指定用户',
  ANNOUNCEMENT:'平台公告',EMERGENCY_MAINTENANCE:'紧急维护',MAJOR_SECURITY_RISK:'重大安全风险',
  messages:'私信量',chats:'活跃会话',reports:'举报',risks:'非普通风险案件',appeals:'申诉',success:'成功',failed:'失败',pending:'待处理',oldest:'最早积压 UTC',
  delayMs:'平均延迟 ms',retries:'重试次数',connections:'本机连接',measured:'统计时间 UTC',total:'目标',excluded:'排除',cancelled:'取消',seen:'已读',confirmed:'已确认',batches:'批次数',
  submit:'提交',review:'审核',publish:'发布',cancel:'取消排期',withdraw:'撤回',retry:'重试失败项',rollback:'回滚为新版本',create:'新建',versions:'修订',correct:'更正'
}
