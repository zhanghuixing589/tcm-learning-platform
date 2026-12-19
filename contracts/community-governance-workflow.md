# G2普通裁决、私有通知与申诉

## 2026-12-18 讨论互动通知

- 一级评论首次公开向资源作者发送 POST_COMMENT。回复只向直接回复对象发送 COMMENT_REPLY。本人不通知，审核暂留不通知，人工放行首次公开后通知，编辑和重复请求不重复发送。通知和发布同事务，事件键按评论 ID 唯一。通知不含正文，站内链接为 /resources/{resourceId}?comment={commentId}。沿用本人消息列表和标为已读接口。
- GET `/api/v1/posts/{resourceId}/comments/{commentId}/position`，登录并检查资源和评论可见性。路径 ID 为正整数。成功 data 含字符串 rootId、整数 rootPage、可空整数 replyPage。页码从 1 起，使用评论列表默认每页 20 条、created_at 与 id 升序，保留已公开占位。未登录 401，参数不合法 400，评论不存在、已删除、不可见或跨帖 404。不提供评论正文，页面仍经列表接口逐次读取并检查状态。只读无副作用。

2026-12-05，承接[G1受理](community-governance.md)及D39。前缀`/api/v1`，Envelope、字符串ID、UTC ISO时间及PageResult沿公共约定。page默认1，pageSize默认20、最大100；未知字段400。G2a/G2b联合验证前不启动新运行包；医学/高敏感专业裁决、账号处罚和来源转换不在本包。

## 接口

| 方法/路径 | 身份/职责 |
| --- | --- |
| GET /me/notifications | 有效接收者自己的通知；page/pageSize/status=ALL或UNREAD或READ |
| GET /me/notifications/unread-count | `{count}`，只统计本人 |
| GET /me/notifications/{id}；PUT /me/notifications/{id}/read | 本人，否则404；重复已读不改原readAt |
| GET /me/community/cases；/{id} | 作者或本人举报相关案件；page/pageSize。只返回公开决定与本人申请，无内部依据/他人材料 |
| GET /community/governance/cases；/{id} | `community:case:manage`；仅有`community:appeal:review`时限定有待处理申诉/逾期申请且符合独立回避资格的案件 |
| POST /community/governance/cases/{id}/decisions | case:manage；初判或已受理纠错重审，201 |
| POST /community/governance/cases/{id}/referrals；/recusals | 转待复核或本案回避，200；回避需case:manage或appeal:review |
| POST /me/community/cases/{id}/appeals；/late-intakes | 仅受处置作者，正式申诉或逾期受理请求，201 |
| POST /me/community/cases/{id}/corrections | 作者/举报人补证纠错，201 |
| POST /community/governance/appeals/{id}/decisions | appeal:review，独立处理人，201 |
| POST /community/governance/late-intakes/{id}/decisions | appeal:review，独立处理人，200 |
| POST /community/governance/corrections/{id}/decisions | case:manage，独立处理人，200 |

所有POST要求Idempotency-Key（8—128可见ASCII），同键同载荷返回原回执，同键异载荷409；重放仍校验当前有效账号/操作权限。本人通知GET不要求幂等键。所有材料先拒绝原始NUL再规范化，内部材料最多5000，政策/风险说明2000，公开摘要500。

## 输入

- 初判/纠错决定：lockVersion、action=HIDE或DISMISS_REPORT、scope=VERSION或RESOURCE或NONE、riskAssessment=ORDINARY、riskReason、reasonCode（大写ASCII类别）、publicSummary、reasonText、policyBasis、conflictFree=true。HIDE只配VERSION/RESOURCE；DISMISS_REPORT只配NONE。RESOURCE作用于整条目标及后续版本；评论案件只作用于该评论。
- 转待复核：lockVersion、riskAssessment=PROFESSIONAL_REQUIRED或HIGH_SENSITIVITY、reason；回避：lockVersion、reason。无专业放行接口。
- 作者/举报人申请：lockVersion、decisionId（必须是当前决定）、reason、evidence。纠错evidence必填。已决定的同版本新举报通过原G1入口受理到同案纠错，description须有补充依据，不新建案件或清零轮次。
- 正式申诉审理：caseLockVersion、lockVersion（申请版本）、outcome=UPHELD/REVOKED/ADJUSTED、publicSummary、reasonText、policyBasis、riskReason、basisCategory=ORIGINAL_CONFIRMED/ORIGINAL_ERROR/NEW_EVIDENCE/POLICY_CHANGE、conflictFree=true；ADJUSTED额外要求adjustedAction/adjustedScope合法组合。
- 逾期受理审理：caseLockVersion、lockVersion、outcome=ACCEPTED/REJECTED、publicSummary、reasonText、conflictFree=true。受理成功才原子创建正式申诉并消耗轮次。
- 补证审理：同上，outcome=REOPEN/REJECTED。REOPEN仅在无正在进行的正式申诉或另一纠错重审时允许，之后通过decisions追加纠错决定。正式申诉优先，已受理纠错转DEFERRED，材料保留。

## 输出、边界与错误

Notification：id/kind/title/body/resourceId/relativePath/readAt/createdAt；非法外链relativePath返回null。消息唯一事件键不更新createdAt/readAt。申诉截止取作者通知首次入站日期的北京时间第8日00:00作为排他点，不按168小时；读消息不延长窗口。

案件详情包含currentDecisionId、lockVersion、appealRounds、normalChainClosed、riskAssessment和按当前账号计算的canDecide/canReviewAppeal/canReviewIntake/canReviewCorrection/canRefer/canRecuse；G1的canDecide恒false被该能力判定替代。内部详情保留reportPage/eventPage，decisions/appeals/lateIntakes/corrections/workflowEvents/recusals分别返回PageResult，使用eventPage/pageSize翻页；本人详情用page/pageSize。本人输出额外isAuthor/canAppeal/canLateIntake/canCorrect；仅作者得到其本人申诉/逾期材料，纠错始终仅本人。

本人列表/详情提供targetKind/targetId/observedRevisionId以识别目标版本；只有目标作者的本人详情提供target.title/body/sourceFormat固定原文，举报人不获取该原文或他人材料。纠错的decisionId来自提交时CORRECTION_REQUESTED事件中的类型化决定关联，即使后来改判也不变化；没有该历史关联的旧记录保持null，不用当前决定猜测回填。

决定追加sequenceNo/previousDecisionId，包含kind/action/scope/reasonCode/publicSummary/appealDeadline/createdAt；内部才有actorId/reasonText/policyBasis/riskReason。申请包含id/caseId/decisionId/roundNo/status/reason/evidence/resolution/resultDecisionId/appealId/lockVersion/createdAt/reviewDueAt。缺日历不设置reviewDueAt；配置`tcm.governance.working-dates=YYYY-MM-DD,...`只计明确列出的日期，提醒不自动改判或恢复公开。

同决定最多一次正式申诉、同案最多两轮；首轮维持/撤销终结常规链，调整可有第二轮，第二轮必终结。纠错不重置轮次或已关闭的常规链；首次不采纳尚未消耗申诉的案件若纠错后首次隐藏，可获得首轮窗口。作者、举报人、已回避者及所有此前决定处理人不能审理申诉/纠错。无合格人员保持待处理。

无效输入400；失效账号401；无权限/回避403（CASE_RECUSAL_REQUIRED）；他人私人对象404；旧版本、已处理/窗口或轮次冲突409（STATE_CONFLICT）。发现来源复用但缺少独立影响复核能力时隐藏409；不绕过G6。

决定、限制、历史动作、审计、事件、通知与回执同事务。撤销/调整只解除本案投影，不覆盖其他案件限制、删除、原下架、发布指针或作者状态。公开列表/详情/评论/统计及互动共享可见性判定，内部案件仅查已受理固定版本。

评论沿既有楼层占位约定：隐藏/删除后不给正文、作者或版本，原楼层及分页记录总数保留以维持回复关系；帖子有效评论数、最近公开回复和话题有效参与人数排除受限评论。楼层记录总数不等于有效公开评论数。
