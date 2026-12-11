# G1 固定版本举报与案件受理

本页保留G1阶段契约。G2的裁决/通知/申诉与当前能力字段、待办权限和扩展状态见[工作流扩展](community-governance-workflow.md)；G2扩展覆盖本页“只读/canDecide恒false”的历史限定，实际完成状态仍以本次验收为准。

范围：举报受理、本人记录、治理只读待办。无裁决/处罚/申诉命令；G2a/G2b共同验收前不开放正式处置。来源、科普下架与旧ARTICLE审核不由本契约重开。

## 接口

外部前缀/api/v1；统一Envelope，ID字符串、UTC ISO时间、PageResult分页，page=1、pageSize=20，上限100。

| 方法/路径 | 输入与权限 | 返回 |
| --- | --- | --- |
| POST /community/reports | 当前有效登录主体；Idempotency-Key；targetKind=RESOURCE或COMMENT，targetId，observedRevisionId，reasonCode，description可空 | 201本人Report；同键同载荷仍201同一记录 |
| GET /me/community/reports | 本人；page/pageSize/status可选，合法状态PENDING/PROCESSING/RESOLVED/REJECTED及ALL | 本人Report分页 |
| GET /me/community/reports/{id} | 本人记录，否则404 | 本人Report |
| GET /community/governance/cases | 当前community:case:manage；page/pageSize/status可选，G1只接受ALL/OPEN | CaseSummary分页 |
| GET /community/governance/cases/{id} | 当前community:case:manage | CaseSummary＋target固定版本正文、reports分页、events分页；canDecide恒false |

reasonCode为1—40位大写ASCII字母/数字/下划线的受理原因标签，界面提供MEDICAL_RISK/PRIVACY/HARASSMENT/SPAM/OTHER；它不是违规认定或自动分流规则。description最多2000字符，拒绝NUL。未知DTO字段400，不允许指定reporterId、caseId、处理状态或客户端正文快照。

Report：id、caseId（旧记录可null）、targetKind、targetId、observedRevisionId（旧记录可null）、reasonCode、description、status、snapshotStatus、createdAt。本人接口不返回目标正文、其他举报人或他人材料。旧无版本行snapshotStatus=LEGACY_UNBOUND，保持原字段，不猜当前公开版；新写入恒BOUND。

CaseSummary：id、targetKind、targetId、observedRevisionId、status、lockVersion、createdAt、reportCount、canDecide=false。详情target含title/body/sourceFormat，始终从案件固定服务器修订读取，不能取最新私稿。治理授权者因履行案件调查可读取此已受理公开版本，即使后续被替换/隐藏；G1只读不等于裁决资格或豁免未来回避。

详情reports/events各自分页：reportPage/eventPage默认1，pageSize默认20、上限100；避免同版本多人举报形成无界响应。Report含举报人ID仅出现在治理详情，接口不提供用户名/密码/私人资料。事件含受理事件、操作者ID、报告ID、时间，不复制材料正文。

## 状态、竞争与安全

- 登录主体存在且ACTIVE才可受理/查询；新旧token都按当前数据库角色重验。普通ADMIN、CONTENT_OPERATOR、旧REVIEWER及本圈关系不自动获得案件权限。
- 新举报只能绑定提交事务中仍为公开指针且APPROVED的对应版本；评论还需自身VISIBLE、作者有效、父帖子可读。分区归档不阻止可读内容举报。
- 目标不可读404；仍公开但版本不符409，表单保留输入，不能静默替换举报目标版本。已经提交的举报不因后续改版漂移。隐私候选/任意历史修订不因本接口新增读取权。
- 先取得现有账号升序锁，再按分区→资源→评论顺序锁目标，最后案件与报告。数据库唯一约束保证同目标同版本归同案；不同版本分案。结案后新材料仍留原案，不建立重置申诉次数的新案。
- 使用CommunityWriteGuard的当前主体/幂等校验；举报不消耗POST_CREATE或COMMENT_CREATE额度，本包不新增未经确认的举报频率阈值。已有请求级限制仍适用；重复请求不得重复产生报告、事件、审计或回执。
- 重放重新核对当前登录及目标可读性；报告本人详情只提供已提交材料，不提供已失效正文。权限撤回后治理查询403，客户端清空失权详情并废弃晚到响应。
- 举报、案件受理事件、审计与回执同事务；任一步失败整体回滚。G1只创建OPEN案件和REPORT_RECEIVED事件，不创建生效处罚、专业结论或申诉窗口。
- 错误沿用400/401/403/404/409及适用429/503；不返回SQL、栈或私人正文。

## 兼容与验收

V27追加案件/报告受理事件及旧举报绑定字段，旧迁移不变。新旧数据复合目标外键与二选一约束同时验证。专项入口CommunityReportIntegrationTest、CommunityReportMigrationTest、CommunityReportConcurrencyTest；新增组件与Edge场景同步Test-Policy。业务通过以当前执行记录为准，本契约不是验收结果。
