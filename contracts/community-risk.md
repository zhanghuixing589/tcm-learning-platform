# G3风险分流契约（2026-12-06，D40核心已验收）

遵循D40及G3设计，前缀/api/v1、Envelope、字符串ID、UTC ISO时间、PageResult；未知字段400。风险配置与文本额度独立，匹配不是医学/违规结论。政策、帖子/评论候选、私有记录及普通处理已有实现；最终联合验收状态见DEVELOPMENT_STATE，不把设计或局部测试当作交付证据。

## 政策API

仅当前有效community:risk-policy:manage（默认ADMIN）可访问，COMMUNITY_MODERATOR不会因此得到配置权；账号失效401、无权403。

| 方法/路径 | 输入/结果 |
| --- | --- |
| GET /admin/community/governance-policies | page/pageSize默认1/20、最大100，版本倒序分页 |
| GET /admin/community/governance-policies/{id} | 固定不可变政策详情，无记录404 |
| POST /admin/community/governance-policies | Idempotency-Key；config/reason，201固定政策；创建不自动启用 |
| GET /admin/community/governance-policy-head | 当前policyId、lockVersion |
| PUT /admin/community/governance-policy-head | Idempotency-Key；policyId/lockVersion/reason，过期409，只切换指针、不改历史 |
| POST /admin/community/governance-policies/{id}/preview | targetKind/title/body，仅检查调用者明确输入的文本，不按任意资源ID获取私稿、不落个人内容快照 |

政策详情：policyId/versionNo/config/reason/createdBy/createdAt；初始化系统版本createdBy可null，rules为空，不暗示医学已核验。预览：policyId/versionNo/disposition/reviewClass/matches/policySnapshot/professionallyVerified=false。预览非发布裁决。

config精确为schemaVersion=1、rules。最多100规则、JSON序列化字符100000；每规则字段必须完整：

- id：1—64位ASCII字母/数字/点/下划线/连字符，首位字母或数字，政策内唯一。
- enabled布尔；theme=ORDINARY/MEDICAL_CLAIM/PERSONAL_ADVICE/PRODUCT/QUALIFICATION/CONFLICT/PRIVACY。
- targets：非空不重复POST/COMMENT/ARTICLE/SECTION_APPLICATION数组。SECTION_APPLICATION仅统一评估对象，不代表已开放G4建圈API。
- field=TITLE/BODY/BOTH；any、all、exceptions均为数组，分别最多20项、每项1—120码点，any/all至少一个非空。同列表不允许重复词，拒绝NUL/无效控制符，不接受任意正则。
- action=WARN/HOLD；reviewClass=ORDINARY/PROFESSIONAL/HIGH_SENSITIVITY；医学宣称/个体化诊疗主题不得声明ORDINARY。
- message：1—300码点公开提示。政策理由1—1000码点。

字面忽略大小写匹配，any为任一、all为全部，两组同时满足才触发；exceptions任一只豁免本规则，豁免命中也保留证据。BOTH为标题＋换行＋正文，命中start/end为相应字段的Unicode码点偏移，end排他。多规则HOLD优先，高敏感/专业HOLD不可被普通规则或别的例外抵消。未命中输出ALLOW且professionallyVerified始终false。输入和返回快照深拷贝，规则/词表不可变。

写命令沿CommunityWriteGuard幂等键8—128可见ASCII，同键异载荷409，重放仍校验当前权限；创建和启用审计在同事务。提交时评估/命中快照与后续处理接口按实现补充，不复活旧ARTICLE审核或增加账号处罚。

## 提交与私有记录

帖子与评论原有创建/修订路由不变，返回追加submissionState、riskEvaluationId。ALLOW公开为PUBLISHED；WARN公开且进入WARN_PENDING；HOLD普通为HELD，专业/高敏感为WAITING_PROFESSIONAL。新暂存无公开指针，编辑暂存保留旧公开版本；首次暂存评论public_floor=0，不进入楼层、回复数、猜测rootId查询。旧隐藏/删除占位public_floor默认1保留。

资源candidate_revision_id由追加V31提供（此前只有公开指针）；评论指针复用。V29五表与V30公开楼层投影已执行，不修改旧迁移。ARTICLE既有submit记录评估并保留旧审核暂停，不直接发布，作者视图追加riskEvaluationId；文章退回/撤回同步结束旧待审任务。G4尚无提交API。

| 方法/路径 | 身份/契约 |
| --- | --- |
| GET /me/community/risk-evaluations | 当前作者本人记录，status默认ALL、page/pageSize默认1/20 |
| GET /me/community/risk-evaluations/{id} | 仅提交作者，其他人404；eventPage默认1，每页20 |
| GET /community/governance/risks | 当前community:case:manage，申诉权限/ADMIN配置权限均不能替代；状态分页 |
| GET /community/governance/risks/{id} | 相同治理权限，eventPage分页；返回匹配证据，作者只返回提示 |
| POST /me/community/risk-evaluations/{id}/withdrawals | Idempotency-Key，lockVersion/targetLockVersion/reason；本人冻结候选可撤回 |
| POST /community/governance/risks/{id}/decisions | Idempotency-Key，lockVersion/targetLockVersion/outcome/reason/conflictFree |
| POST /community/governance/risks/{id}/rechecks | 同上，outcome固定RECHECK；201新评估，旧评估SUPERSEDED，不自动公开 |

详情包含id/policyId/targetKind(POST,COMMENT,ARTICLE)/targetId/revisionId/status/disposition/reviewClass/caseId/lockVersion/createdAt/professionallyVerified=false，以及targetLockVersion/currentPolicyId/currentPolicyHeadVersion/generation/supersedesId/currentEvaluationId。target为固定原文title/body/sourceFormat，hints为作者提示；events为标准Page。能力canWithdraw/canRelease/canReturn/canAcknowledge/canOpenCase/canRecuse/canRecheck/canResubmit由当前事实计算，服务器执行时再次校验。

RELEASE仅独立普通POST/COMMENT候选；RETURN退回普通候选；ACKNOWLEDGE结束WARN提示；OPEN_CASE关联曾公开固定版本的G2案件，不伪造举报、不消耗作者申诉；RECUSE记录本人固定版本回避。作者/已回避者处理403；未声明无冲突400；医学/高敏感普通处理409。理由1—2000字符，拒绝NUL。

发布重查作者资格、分区/父帖/回复对象、删除/下架、G2独立限制、目标/评估版本、候选及基准。政策变化409，须显式重查；历史专业/高敏感类别不得被普通新规则清除。相反处理并发只成功一次，通知/事件/公开指针/回执同事务。旧回调409；相同键相同载荷重放仍检查当前权限。删除评论关闭未处理记录并禁止晚放行。撤回/退回的正文不可改，重提创建新版本、用新键重新评估。

前端作者/account/community/risks[/id]、治理/community/governance/risks[/id]、ADMIN /admin/community/governance-policies。409保留表单和键，403清除私有材料，换账号/权限/对象丢弃晚响应。配置版本创建不自动启用，预览只检查用户提供示例，不修改内容。

治理详情额外返回ruleHits：ruleId、rule（原始固定规则JSON对象）、evidence（条件/词/start/end数组）、action、excepted；作者详情不返回这些内部规则与命中证据。规范化后的规则键用于匹配，原始规则快照保留。前端治理详情可展开核对字面条件、规则内例外和命中证据，作者只看到提示。

治理列表不混入未命中的NO_ACTION提交，但保留已结束的WARN记录，NO_ACTION筛选可查回ACKNOWLEDGE后的记录；作者列表保留本人全部提交检查。最终验收及分次证据见DEVELOPMENT_STATE与G3任务记录。
