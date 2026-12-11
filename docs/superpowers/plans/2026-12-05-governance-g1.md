# G1固定版本举报与案件受理：新版实施准备

> 日期：2026-12-05。用户后续已授权开发，G1已实现并完成验收；准确分次结果与边界见[执行记录](../../workflow/tasks/2026-12-05-governance-g1.md)。下文保留原实施准备，未开放G2命令。总计划见[软件交付计划书](../../12-后续开发与软件交付计划书.md)。
>
> 目标：以当前main / aed208bc、V26权限与五目的社区为基础，交付举报受理、本人记录和治理待办。不包含裁决、处罚、申诉写入、建圈、旧ARTICLE重新开放或来源转换。

## 1. 执行边界

原[第二批计划](2026-11-25-stage-three-batch-two.md)的G1规则仍为输入，旧角色/迁移基线/路径由本文件校正；D07—D14中已确认的举报聚合、跨版本分案、申诉及来源联动不重置。只有获得后续实施指令才运行本计划。

S0/G1建议位于12月6—8日，12月9—12日留给G2a/G2b/G3核心；这是M1内部目标，不保证四个包必能在一周内完成。若G1超期或G2申诉未验收，G2a正式处罚入口继续关闭并重排。

先按AGENTS读取git status、DEVELOPMENT_STATE及本包模块入口。当前只有报告原始表，没有固定版本/案件服务；普通帖子和评论版本已有，角色细权限已存在。保留开始前修改，不自动开子代理、不提交推送。

## 2. 开工前需读的具体入口

| 路径/符号 | 用途 |
| --- | --- |
| backend/src/main/resources/db/migration/V1__initial_schema.sql：community_reports | 旧资源/评论二选一及状态约束，不能改写V1 |
| backend/src/main/java/db/migration/V8__CommunityVersionSnapshots.java | 评论修订、公开/候选指针、复合外键；完整迁移链包括Java迁移 |
| backend/src/main/resources/db/migration/V18__role_permission_foundation.sql、V26__retire_legacy_role_permissions.sql | 当前案件/申诉细权限及旧宽权限退役 |
| backend/src/main/java/cn/tcm/platform/community/application/CommunityWriteGuard.java：executeLocked、lockAccounts | 账号锁、重新鉴权、幂等回执、事务和计费点，不绕开旧回执权限核验 |
| backend/src/main/java/cn/tcm/platform/community/application/CommunityPostService.java、CommunityCommentService.java | 目标实际公开版和当前可读性，候选/隐藏/删除边界 |
| backend/src/main/java/cn/tcm/platform/community/infrastructure/CommunityPostRepository.java、CommunityCommentRepository.java | 版本与身份匹配、公开读取条件及现有锁顺序 |
| frontend/src/modules/community/CommunityReader.vue、CommentThread.vue、CommentItem.vue、api.ts | 正文/评论版本来源、举报入口与请求封装 |
| frontend/src/router/index.ts、frontend/src/app/PortalLayout.vue | 本人举报与治理待办的权限路由/导航 |
| scripts/Test-Policy.ps1、docs/modules/community.md、contracts/community-role-permissions.md | 验收选择与当前权限契约，不据页面位置推导权限 |

## 3. 数据与API方案（开工先审查再追加）

### 3.1 数据约束

1. 复用community_reports，追加固定资源修订/评论修订、case_id、snapshot_status、lock_version等本包必需字段；旧行不删、不猜当前版本，标记LEGACY_UNBOUND。新报告必须有合法版本，不能通过LEGACY分支接收新请求。
2. 拟新增community_governance_cases，固定target_kind、对象与修订身份、案件状态、lock_version和创建时间。同目标同版本共用稳定案件身份；不同版本单独建案，通过内容身份关联。结案后新证据进入同案纠错受理，不以新案件重置未来申诉次数。
3. 资源修订与resource_id、评论修订与comment_id分别用复合约束或同等强度约束匹配；不能只检查某个revisionId存在。目标二选一、版本二选一以及case目标一致性均要明确落实数据库约束与事务检查。
4. 同一目标同版本的案件唯一性由数据库保证；并发首报不能先查后插出两个案件。锁序先复用账号升序锁，再核对现有分区/资源/评论顺序，新增案件锁不得反向嵌套。
5. 案件受理事件和举报、审计、回执原子写入；G1不写生效处置或伪造裁决通知。G2再扩展决定、通知、申诉事件；不提前创建所有后续空表。
6. 迁移编号在实施当日读取SQL及Java完整链后确定，从实际最新版本追加；空库和现有V26库升级均验证，旧报告不能成为新功能唯一失败点。

### 3.2 拟定接口

外部均以/api/v1为前缀，ID按字符串传输，最终字段在contracts/community-governance.md定稿后与前后端同步。

| API | 输入/返回 | 安全和状态 |
| --- | --- | --- |
| POST /community/reports | targetKind、targetId、observedRevisionId、reasonCode、description；Idempotency-Key | 登录主体为举报人；绑定当前仍可读取的实际公开版本；成功201；相同请求重放返回同记录 |
| GET /me/community/reports | page、pageSize、可选状态 | 只列本人报告；不返回其他举报人/私密证据/候选正文 |
| GET /me/community/reports/{id} | 本人报告、绑定版本摘要、可公开给本人的受理状态 | Principal校验，不能靠前端userId过滤；失效正文显示安全状态 |
| GET /community/governance/cases | 合法状态、分页 | community:case:manage；治理待办，不提前提供决定按钮 |
| GET /community/governance/cases/{id} | 固定目标版本、处理所需报告与事件 | 权限、对象范围与当前回避/任务规则校验；普通ADMIN、运营者和圈子负责人不因身份名称获得此详情 |

版本竞争：页面读取V1、提交时V2已替换且V1当前无读取资格，拒绝并提示重新核对，保留举报输入；不得悄悄改为举报V2。若系统能证明V1仍是有权读取的公开历史版本，则按定稿契约处理V1；不得为了接受旧表单新增任意历史正文读取权。已成功提交V1举报后，即使出现V2，该举报仍绑定V1。

参数无效400、未登录401、无权403、不可安全披露/不存在404、版本或幂等冲突409、现有适用限流429按项目约定。举报是否需独立限流及阈值不在本计划擅自新增；不得把发帖额度混作举报权限，实施前明确与当前限流配置的兼容方式。

## 4. 分步实施与文件职责

所有新增路径均为计划，未创建空实现；细节未定稿时停在契约/迁移审查，不先开放接口。

### Task 1：数据与契约

- 新建contracts/community-governance.md：明确目标枚举、版本资格、报告/案件状态、隐私视图、ID与时间、幂等/错误、权限矩阵和G1不处罚边界。
- 在backend/src/main/resources/db/migration追加本包迁移，保留全部旧行并测试V26升级；参考Java迁移中的复合键，不修改旧版本。
- 拟新增backend/src/test/java/cn/tcm/platform/CommunityReportMigrationTest.java：验证旧无版本行保留、升级/空库、错对象版本/双目标拒绝与案件唯一性。
- 本步先记录旧代码/结构缺口的可复现实例，再实现追加迁移并跑迁移回归；DDL失败不得通过重建原业务库处理。

### Task 2：目标校验、受理与查询

- 拟新增community/api/CommunityReportController.java、CommunityReportDtos.java；DTO固定字段，不接受reporterId或客户端案件决定状态。
- 拟新增community/application/CommunityReportService.java：按Principal、当前对象/版本、幂等请求与数据库事务受理；本人查询在服务端过滤。
- 拟新增community/infrastructure/CommunityGovernanceRepository.java：目标/版本约束、案件聚合、报告/事件查询，不在Controller嵌SQL。
- 复用CommunityWriteGuard.executeLocked，重放前重新鉴权；safeRead只返回当前可披露字段。新旧token都须按当前角色和目标资格判定。
- 拟新增CommunityReportIntegrationTest.java，先复现未绑定版本、私稿/候选访问与越权缺口，再补实现验证第5节R01—R10。

### Task 3：治理待办，只读受理状态

- 拟新增community/api/CommunityGovernanceController.java和application/CommunityGovernanceService.java，本包仅list/detail，不提供决定命令。
- 使用community:case:manage，核对当前V18/V26细权限，拒绝旧REVIEWER宽模板、普通运营/圈子身份。撤权后旧token及旧页面请求立即失权。
- 受理查询按当前范围过滤后分页，items/total同口径；不可用目标以安全标记返回，不泄露原私密正文。
- 服务/DTO只承接本包，无需专业意见时不得造专业结果；未来医学转审用明确新目标契约接入。

### Task 4：真实页面与异常反馈

- 拟新增frontend/src/modules/community/ReportDialog.vue、MyReportsView.vue、governance/CasesView.vue、governance/CaseView.vue及对应API类型；普通正文/评论入口复用实际revisionId。
- 修改CommunityReader/CommentThread或CommentItem、router/index.ts及必要导航，新增入口遵循现有DESIGN，不重构首页。
- 弹窗提交失败在弹窗内显示，输入和焦点保留；409要求重新核对版本；403清除已失去资格的敏感详情，切换用户/对象废弃旧请求。
- 对组件补“旧响应晚到、重复提交、400/403/409、空态/重试、切换目标、本人列表、治理权限入口”行为测试，不能只镜像字段赋值。

### Task 5：跨域回归、Edge与交接

- 根目录先运行scripts/test-changed.ps1 -PlanOnly，审查迁移/身份/共享公开条件；新Java测试与契约按保守策略扩展，不借定向选项跳过共享安全回归。
- 必要专项入口为scripts/test-backend.ps1 -TestPattern 'CommunityReportIntegrationTest,CommunityReportMigrationTest'；完整所选计划另执行，单独专项通过不能替代完整必要覆盖。
- 拟新增frontend/e2e/community-governance-report.spec.ts：新合成账号实际发布帖子/评论、举报、本人隔离、治理待办、改版后报告不漂移、移动端表单；不通过SQL直接制造“业务成功”。
- 定向Edge在frontend目录用npx playwright test e2e/community-governance-report.spec.ts --workers=1；以最终已验证代码/JAR、当前新角色测试，无AI调用需求时不主动运行真实模型。
- 差异自审、git diff --check、更新MODULE_INDEX、docs/modules/community.md、contracts与必要Test-Policy场景；保存准确命令/退出码/输入/版本/失败/未验项，并更新DEVELOPMENT_STATE。

## 5. G1验收矩阵

| 编号 | Given/When | 必须成立的Then |
| --- | --- | --- |
| R01 | A看见帖子V1后提交报告 | 固定resourceId+V1，报告人为A；作者后续V2不改原报告 |
| R02 | 对评论C1传C2的revisionId，或同时传两类目标 | 服务/数据库拒绝，无报告/事件/回执残留 |
| R03 | A猜测作者私稿、候选版或未获权历史版ID | 不返回正文/存在性细节，不建立合法版本报告 |
| R04 | 同人同key同请求重试/并发重试 | 同一报告回执，不重复案件、审计或事件；当前读取权限重验 |
| R05 | 相同key改理由或目标 | 409，原记录不变 |
| R06 | A和B并发举报同目标V1；随后另有V2举报 | V1同案各保材料，V2独立案，不能由作者改版抹去原案 |
| R07 | A读取B的本人报告ID，或伪造userId | 拒绝，无其他举报人的身份/材料泄漏 |
| R08 | 仅有圈子负责人、CONTENT_OPERATOR、ADMIN或旧REVIEWER身份 | 不因这些身份自动获得治理待办；只有实际当前细权限授权者可用 |
| R09 | 管理员撤销治理权限后，用旧token/已开页面查询 | 立即拒绝，客户端不把迟到响应重新填回详情 |
| R10 | 分区归档但内容仍可合法读；或提交时内容已不可读 | 前者可受理；后者安全拒绝并保留客户端输入，不给归档增加隐性处罚 |
| R11 | 模拟报告/事件/审计某步失败 | 整笔事务回滚，无孤立案件或成功回执 |
| R12 | V26含旧无版本报告升级、旧账号/内容/来源保持 | 原字段/历史保留，旧报告不被猜填为当前公开版；V26之后迁移兼容 |
| R13 | 两个标签、用户切换、表单重复点击、400/403/409/503 | 不串号、不重复受理、不丢输入，错误可见且按当前权限恢复 |
| R14 | 手机390px与桌面走真实举报、本人列表、治理待办 | 可操作，无整页横向溢出；不是仅首页HTTP200 |

测试数量以实际实现和运行结果为准，不能用本表14行预报“14项已通过”。后台内嵌私人材料只保留本包处理所需范围，截图与报告脱敏。

## 6. 完成判定和后续

G1完成必须同时具备迁移、服务权限/并发、真实页面、必要共享回归和Edge证据。只允许声明“固定版本举报受理可用”，不能声明“治理闭环完成”。下一包按总计划进入G2a/G2b，先定通知期限和申诉/回避链，再开放正式处置；G4/G5/G6的未确认衔接不影响本包，但也不会因本包完成自动获准。
