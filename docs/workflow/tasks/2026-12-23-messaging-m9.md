# M9 私信举报治理与证据保护

## 边界与验收

基线 main d5aa6389，工作区包含未提交的 M8。保留原变更。本次按 D63 和消息设计 07、08、13、14、16～18 执行。验收要求为 T15、T16 和 T14 受保护清理。私信开关默认关闭，禁止迁移真实开发库或操作手工账户。

1. 从单条、多选、会话及请求入口采集本人可见材料。与撤回共用账户锁并锁消息，不读取未选择的上下文。图片复制到独立案内记录。本人举报、处罚和后台视图分开。被处罚人响应不返回举报者、来源会话或内部理由。
2. V47 复用 V38 首次分配 ADMIN 五项权限，使用一案一举报和内部数字案号。认领后核验权限、冲突和案件状态，离任或失权后原人不得读，合格人员可重新认领。无合格人保留待办。重复案件不共享材料。读取证据单次授权并单独保存允许或拒绝记录。
3. 决定和处罚历史分开，重大复核通过才执行。发送路径检查当前最高有效措施，优先沿用原有拉黑与联系规则。逾期申请获批才计轮次，复核排除利益冲突。通知复用 user_notifications 和同步触发器。
4. CaseMaintenance 处理 7 天补证超时、到期通知、180 天证据和 3 年审计。DeletedChatCleanup 默认禁用，独立验收按首次观察双方删除起 30 天后再次检查双方删除、可见引用和在案证据。转发本身存独立副本。保留序号和幂等元数据，不按会话隐藏执行清理。
5. 客户端入口 /messages/cases。新增接口见 contracts/messaging.md，变更文件入口见 MODULE_INDEX.md。脚本既有 messaging 和共享资源规则已覆盖三层。

## 验证过程

- 计划预览 runtime/m9plan*.log。首轮专用库未运行，隔离检查无法获得稳定指纹。按 dev.ps1 使用项目 dev_mysql.py start，启动脚本超时后确认对应实例已就绪，未绕开隔离校验。
- 开发中发现 V38 已建权限，移除 V47 重复定义。第一轮 Maven 在编译中同步了已纠正的 V47 资源到 target。以之后完整构建为最终依据。
- 前端消息专项 5 文件 38 项通过，见 runtime/m9front.log。npm.cmd run build 两次通过，见 runtime/m9build.log、m9build2.log。
- AI 按全层计划运行 scripts/test-module.ps1 -Module all -Layer ai，171 通过、12 跳过，1 条 Starlette 测试依赖警告。见 runtime/workflow/20261223-110556-532-7ae50222/ai.log。

- scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,MessagingMigrationTest' 初轮 27 通过，见 runtime/m9check3.log。随后补充拆分授权、回收权限再认领、请求举报与拉黑、跨会话和伪造字段、重放、超时和叠加限制、删除保护及并发撤回用例。
- 前端 npm.cmd run test -- --maxWorkers=1 --minWorkers=1，85 文件 414 通过，见 runtime/m9frontall.log。存在测试路由替身未配置所有链接的警告。
- TCM_M2_BROWSER=1 下 scripts/test-qa-isolated.ps1 -TestPattern '*' 全量初跑 538 项，512 通过、6 失败、20 跳过，见 runtime/m9full.log。DirectMessageIntegrationTest 29 项、DirectMessageBrowserTest 1 项（Edge 桌面和移动视口，含移动端举报）、MessagingMigrationTest 2 项通过。六个旧断言预期 159 张表，V47 实际新增 8 张，改为 167，未降低历史数据和权限断言。
- 重新预览 runtime/m9plan8.log 后按方法定向执行 scripts/test-qa-isolated.ps1 -TestPattern 'CommunityCircleMigrationTest#emptySchemaContainsSevenCircleTablesAndNoInventedMemberships,CommunityGovernanceMigrationTest#upgradeFromV27PreservesIntakeAndAddsWorkflowConstraints,CommunityMigrationTest#emptySchemaCreatesElevenTablesPolicyContractAndOnlyExplicitAdminCapabilities,CommunityRiskMigrationTest#upgradeFromV28PreservesExistingRowsAndUsesTypedRiskVersionKeys,IdentityIntegrationTest#flywayCreatedCompleteSchemaAndPaginationRejectsOversizedRequests,RolePermissionMigrationTest#freshV19HasNoInventedProfessionalQualification'。6 项全部通过，见 runtime/m9retry.log。合并覆盖 518 通过、20 跳过，修正后未再完整跑一轮。三轮 runtime/qa-q0 隔离报告均为 cleaned=true、mainUnchanged=true。确认无其他连接后停止本次启动的专用 MySQL。git diff --check 通过。

## 边界

未在常用开发库执行 V47 或真实清理。未逐个在真实浏览器走完多管理员交接、两轮申诉和审计筛选，核心复核及权限用隔离接口覆盖。长周期采用隔离库时间边界模拟，没有等待实际 180 天或 3 年。未对所有组合（如仍被引用的消息和转发图片与清理并发）做专项验收，双方删除清理不自动启用。未暂存、提交、推送。后续按计划进入 M10。
