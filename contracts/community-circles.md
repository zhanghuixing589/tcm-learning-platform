# G4 独立专题圈契约

2026-12-11：G4已验收，结果与分组测试环境见任务记录。运行时须开启全局后台任务JOBS_ENABLED（默认true）并保留圈子scheduler-enabled开关，扫描间隔由tcm.circles.scan-delay配置（默认60000毫秒）。专业最终处理和G5仍不开放。

状态：实现与本次验证见 docs/workflow/tasks/2026-12-07-governance-g4.md；D42及批准设计约束有效。G5交接、静默归档、恢复、合并和专业最终放行不开放。

全部接口位于 `/api/v1`，需有效登录。响应沿用 Envelope；ID字符串，时间UTC ISO8601，界面Asia/Shanghai。分页 page=1、pageSize=20，范围由PageResult统一校验。

| 方法/路径 | 入参与响应 / 权限 |
|---|---|
| GET /community/circles | q(最多100字)、mine、page/pageSize；Page<Circle>，mine为本人加入或管理 |
| GET /community/circles/{id} | Circle及最近判断汇总；不返回成员注册时刻、帖子修订集合或私有案件 |
| GET /community/circles/{id}/posts | sectionId/topicId/q/sort及分页叠加；Page<Post>，固定公开修订、现有可见性与圈内置顶排序 |
| GET /me/community/circle-eligibility | eligible/reasons/policyId/registeredAt/publicPostCount/postIds/observingCount，仅本人 |
| POST /community/circle-applications | CircleInput，community:post及实时资格；201固定申请回执 |
| PATCH /community/circles/{id}/profile | CircleInput加lockVersion，仅当前负责人；201待审申请，公开旧版保留 |
| GET /me/community/circle-applications[/{id}] | 本人分页/固定材料；他人对象404 |
| POST /community/circle-applications/{id}/withdraw | lockVersion，限本人待处理申请 |
| GET /governance/circle-applications[/{id}] | community:section:govern；列表只含待处理，详情含已处理固定材料 |
| POST /governance/circle-applications/{id}/decisions | lockVersion、decision=APPROVED/REJECTED、reason(必填最多2000)、conflictFree=true；本人403，专业/高敏感409；批准前重新核对资格、圈名、圈主、版本和风险政策 |
| PUT /community/circles/{id}/membership | 加入，无body；community:post，幂等，归档不能新加入 |
| DELETE /community/circles/{id}/membership | 退出，幂等；当前负责人409须等待G5交接，不删历史 |
| PUT /community/circles/{id}/posts/{post}/pin | lockVersion为circle_pin_version、pinned布尔；当前圈主和当前参与资格，目的分区/圈子可写；仅修改圈内置顶 |
| GET /governance/circles/{id}/evaluations | community:section:govern；分页冻结观察依据，不因圈主或ADMIN身份授权 |
| GET /admin/community/circle-policies | ADMIN角色，policyId/lockVersion/items，最近100个不可变版本 |
| POST /admin/community/circle-policies | config/reason；ADMIN，201新版本，未自动启用 |
| POST /admin/community/circle-policies/{id}/activate | lockVersion为政策头版本、reason；ADMIN，显式启用。已建圈仍使用原政策 |

POST申请/变更/决定/撤回/政策创建及启用必须传 Idempotency-Key(8—128可见ASCII)。同键同载荷重放同对象，异载荷409；重放仍复核当前权限。成员操作按目标状态幂等；圈内置顶使用乐观版本，重复旧版本409。

CircleInput：name(必填最多64)、description(最多500)、rulesText(最多4000)、theme(必填最多1000)、requiresSpecialReview布尔、资料变更lockVersion。名称NFKC/空白/大小写归一后全目录唯一，归档仍占名。申请不预占名；待审变更不可直接覆盖公开材料，修改后以新申请保存，原版本不可变。

Circle：id/name/description/rulesText/theme/creatorId/ownerId(可空)、lifecycle=OBSERVING/FORMAL/ARCHIVED、managementStatus=MANAGED/UNMANAGED、deadline(可空)、extensionCount、lockVersion、memberCount/joined/writable/canManage/canPost、metrics(可空)。metrics仅members/establishedMembers/authors/posts/outcome/unmet汇总，代表最近判断。

Application：id/applicantId/circleId/kind(CREATE/PROFILE)/payload/eligibility/risk/reviewClass/status/lockVersion/reason/createdAt。status=PENDING/WAITING_PROFESSIONAL/APPROVED/REJECTED/WITHDRAWN。risk冻结G3政策/命中及professionallyVerified=false；普通直建不代表专业核验。

POST创建新增可选circleId；不传保持旧行为；创建后归属固定，修订不提供迁移参数。Post.circle={id,name,pinned,pinLockVersion,canPin}可空。圈内只读同时约束原分区入口、修订、评论及风险放行，作者删除/举报/申诉仍按原能力。

政策config：minAccountDays/minPublicPosts/observationDays/extensionDays/minMembers/minEstablishedMembers/minAuthors/minPosts，整数、日期1—365、其他1—10000，资历成员阈值不大于总成员、作者不大于帖子。初值7/3/7/7/5/3/3/5；最多一个观察期圈的名额为固定规则。禁用立即撤销成员/圈主并保存剩余秒数，解禁不恢复；无主暂停等待G5。

观察判断冻结截止时点、政策/圈版本、成员ID与注册时刻、作者ID、当前有效公开POST及修订ID、未处理案件ID。待举报REPORT_DEFERRED不消耗延期；达标FORMAL；首次不足EXTENDED；再次不足ARCHIVED。重复相同快照不重复判断，圈/事件/通知使用唯一键。原始依据只经治理接口读取。

错误：400参数、缺少显式回避声明；401失效身份；403当前角色/本人回避；404他人申请/未知对象；409旧版本、不可写、需专业审核、名额与资格冲突。CIRCLE_NAME_CONFLICT规范重名；CIRCLE_INELIGIBLE实时门槛；CIRCLE_RECUSAL_REQUIRED本人或利益冲突。前端保留409输入，显式核对后重试；切换身份丢弃旧响应。
