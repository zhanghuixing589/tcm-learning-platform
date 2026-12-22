# M7 系统与业务通知 · 2026-12-22

基于 main 的 ed763ba8 及工作区已完成的 M5、M6 继续开发。保留原修改，无暂存、提交、推送或主库升级。用户确认 [D61](../../../DECISIONS.md)。见 [模块](../../modules/messaging.md)、[API](../../../contracts/messaging.md)。

## 范围和验收

1. V45 扩展 user_notifications，新增 notification_acknowledgements。旧通知不重发，旧关联及原申诉起点不动。一般、重要、紧急有独立展示。已读和确认分离，公告更正、撤回和到期遵循 D61。
2. T11 要求提交、退回、审核、发布和下架与真实状态对应，业务失败回滚，失去工作资格时不返回内部内容。身份变更、贡献资格及专业授权进入系统通知。知识、修订、科普、来源和社区业务在原事务内补充回执。原 review、science、gov 事件保留原键。科普审核通过不写发布，复核通过不写恢复。
3. 举报、申诉、逾期申请和补证回执跳到本人记录。社区工作提醒重新校验案件状态、权限和回避关系，科普任务校验分配和专业范围。失效资料不复制给被提醒人。圈主及有效成员收到状态变化，举报暂缓仅限圈主。
4. T12 保留本人原四接口、旧地址、站内安全路径、分类快照和治理时限。前端增加子类筛选、重要级别、任务及处置操作、紧急弹窗。关闭弹窗只读，知悉需当前版本。浏览器测试仅在随机隔离库内创建合成用户与公告。
5. 未增加尚无业务入口的异常登录判定、入圈审批或管理邀请。M8 偏好、M10 公告发布、定时和失败重试不在本轮执行。测试策略已有 identity、operations、messaging、community、迁移全层覆盖，共享链包含本轮改动的测试类，无需扩大规则。

## 验证记录

- 预览 `pwsh -NoProfile -File scripts/test-changed.ps1 -PlanOnly`，记录 runtime/m7plan.log、m7plan2.log、m7plan3.log。
- `scripts/test-qa-isolated.ps1 -TestPattern 'GovernanceNotificationIntegrationTest,ScienceNotificationRollbackIntegrationTest,IdentityIntegrationTest,KnowledgeWorkflowIntegrationTest,ScienceReviewIntegrationTest,CommunityWorkflowIntegrationTest,MessagingMigrationTest'` 首轮 60 项通过。runtime/m7cases.log，主库指纹未变，临时库已清理。
- `scripts/test-module.ps1 -Module all -Layer frontend,ai` 前端 83 文件 402 项通过，生产构建通过，AI 171 通过、12 跳过，1 项依赖弃用警告。runtime/m7layers.log。补充申诉期限与操作文案后 `npm.cmd run test -- src/modules/account/Notifications.test.ts src/app/PortalLayout.test.ts` 11 项和 `npm.cmd run build` 均通过，见 runtime/m7notice.log、m7build.log。
- `TCM_M2_BROWSER=1` 下运行 `scripts/test-qa-isolated.ps1 -TestPattern '*'`，见 runtime/m7full.log。启动后补充成员状态提醒、文章审核文案、申诉期限展示、Edge 测试子进程输入管道。全套 526 项中 496 通过、20 跳过、1 项断言失败、9 项错误。
- 再次预览 runtime/m7plan4.log 后，在新隔离库以 `TCM_M2_BROWSER=1` 执行 `scripts/test-qa-isolated.ps1 -TestPattern 'CommunityArticleIntegrationTest,CommunityCircleIntegrationTest,CommunityConcurrencyTest,CommunityDecisionConcurrencyTest,CommunityDecisionIntegrationTest,DirectMessageBrowserTest,GovernanceNotificationIntegrationTest,KnowledgeProposalIntegrationTest,KnowledgeWorkflowIntegrationTest,ProfessionalAuthorizationIntegrationTest,IndexCommitIntegrationTest,ScienceReviewIntegrationTest,SourceWorkflowIntegrationTest'`，runtime/m7retry.log 共 121 项通过，0 失败、0 跳过。覆盖原 10 项和后续补充。Edge 桌面与移动端流程通过，M7 移动端使用真实登录和合成公告，验证关闭、按分类确认、刷新仍保留确认且不重复弹窗。三轮隔离报告均为 mainUnchanged=true、cleaned=true。git diff --check 通过。

## 问题、修复和验证边界

- CommunityConcurrencyTest.cleanup 在删除账号时受通知外键约束，6 项出错。KnowledgeProposalIntegrationTest 和 ProfessionalAuthorizationIntegrationTest 各 1 项同类错误。仅清理各自创建的合成接收者通知及同步记录，保留数据库约束。治理并发断言区分举报提交回执和处理结果。
- DirectMessageBrowserTest 使用 inheritIO 后子进程标准输入已关闭，写入合成登录信息报 Stream closed。改为显式 PIPE，测试进程退出和异常均执行回收。
- IndexCommitIntegrationTest 第 87 行期望 PASSED 得到 FAILED。知识提案清理事务回滚可能遗留已发布知识，导致索引完整性检查发现未覆盖版本。修复夹具后按原先后顺序同库复测通过。未单独重现因果关系，未调整索引逻辑或放宽断言。
- 本轮为全套初跑加受影响范围复测，未在最终版本重新执行全部后端。未验证 M10 运营批量发布、实际重试或 M8 偏好。系统和业务事件只覆盖当前已有触发点。
