# D59 · M4 聊天体验（2026-12-21）

基线 main / b6db612c，开始时工作树干净。按[阶段计划](../../messaging/16-分阶段开发计划.md)执行 T04、T07，相关 T02、T05、T06、T14 只核对受影响部分。[实现入口](../../modules/messaging.md) · [契约](../../../contracts/messaging.md) · [文件及测试](../../../MODULE_INDEX.md)。

## 方案及验收条件

- 会话内文字与图片共用发送事务、摘要、频控、账号锁和同步提示。只允许本人未过期临时图，真实解码后保存。受控读取不提供静态路径。陌生人请求仍限纯文字。
- 查询、引用、查找定位、单条隐藏、清空、附件和撤回重放以成员的当前视图为准。清空按客户端已确认序号推进，不能吞并发新消息。置顶第六项拒绝，删除会话保留历史。
- 撤回与重编时间按服务端 UTC 毫秒计算，满 120 秒或 300 秒拒绝。重编限本人重新取回文字，过期先拒绝读取再分批清除。前端本地文字草稿按账号、会话隔离，发图不清除未发文字。
- 转发每目标保序，最多20条、5个目标。每条独立事务，命令键与清单绑定，同一清单重试跳过成功项。目标只看到新消息。转发受既有同内容和分钟频率限制，数量上界不承诺一次全部送达。
- 不迁移开发站。M5 站内分享与类型检索、M8 偏好、M9 证据保留不提前开放。既有 Test-Policy 覆盖 messaging 源码、依赖、迁移、契约及前端入口，继续使用原测试类和浏览器入口。

## 执行记录

- ./scripts/test-changed.ps1 -PlanOnly 预览，计划扩大到全后端、前端和 AI。首轮 Maven 下载 WebP 依赖时接口改动尚未接齐，Conversation 和 append 参数不一致，接齐后隔离编译通过。
- ./scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,MessagingMigrationTest' 首次遇到 No stable main fingerprint，TCP 探测项目实例未监听，python scripts/dev_mysql.py start 后恢复，未更改指纹检查。
- runtime/m4db.log 中首轮 DirectMessageIntegrationTest 13 项通过。调度线程清理临时附件时出现一次 MySQL 死锁，SQL 为按状态和过期时间范围删除。改为不加范围锁读取候选 ID，再按主键、状态及期限复核后写入。追加到期附件清理、并发置顶、并发清空和部分转发重试测试。
- npm.cmd --prefix frontend run build 通过。npm.cmd --prefix frontend run test -- src/modules/messaging --maxWorkers=1 通过 2 文件 9 项，见 runtime/m4build.log、runtime/m4vitest.log。
- 复测设置 TCM_M2_BROWSER=1，通过 ./scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,DirectMessageBrowserTest' 运行，日志 runtime/m4browser.log。

## 复测和结论

- 首轮 MessagingMigrationTest 空库用例通过，升级用例失败。与另一次 Maven 重编译重叠时 Flyway 只发现 41 个迁移，日志从 V6 跳到 V9，缺 V7/V8 两个 Java 迁移，V9 依赖 V8 的 community_text_policies 因而报 1824。停止并行编译，单独执行 ./scripts/test-qa-isolated.ps1 -TestPattern 'MessagingMigrationTest#upgradePreservesLegacyRecipientsTargetsAndAppealClock'，43 个迁移全部识别，升级和重复迁移检查通过。见 runtime/m4upgrade.log。两个迁移用例合计通过，未修改原有迁移。
- runtime/m4browser.log 中 DirectMessageIntegrationTest 14 项全部通过。含 10 MiB 和超限、伪 PNG、撤回与过期重编、个人隔离、附件转发独立授权、20/21 条与 5/6 个目标、限流部分失败重试、并发置顶和清空。未再观察到范围删除死锁。浏览器子进程触发原总时限 140 秒，失败。该次临时库清理回执标记 schema 未完成，后续使用 qa_isolation.schema_absent 查 information_schema 确认已不存在。
- 增加不含正文的阶段输出，延长测试进程等待上限，保留业务时限和断言。TCM_M2_BROWSER=1 时执行 ./scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageBrowserTest' 通过，见 runtime/m4edge.log。真实 Edge 桌面与手机视口覆盖请求、断线恢复、引用、撤回重编、上传和移动端查看图片、置顶、搜索定位、多标签未读、拉黑与注销。Surefire 提示子进程直接写 native stream，步骤输出见 backend/target/surefire-reports/2026-12-21T16-10-17_397-jvmRun1.dumpstream，Java 断言和退出码均通过。
- 上述已启动的四次隔离运行主库指纹均未变化，除上面已复核的一项外均记录 cleaned=true。已确认本次启动的项目 MySQL 无活动 TCP 连接，执行 python scripts/dev_mysql.py stop 恢复原状。
- 自审范围含新增文件、SQL、账号锁、可见性、同步、命令摘要、附件授权和前端异步状态。按用户确认本轮仅验收 M4，未跑完整跨模块计划。未实测 WebP/JPEG 样本、精确毫秒等值边界、浏览器多选转发、剪贴板及拖放、长时间并发压力。后续补齐全量回归，再推进 M5。

## 完整跨模块回归

2026-12-21 追加授权，仅完成回归和问题处理，暂不开始 M5。基线 main / b6db612c 加现有 M4 工作区。没有提交、推送或更改业务代码。只更新本记录、DEVELOPMENT_STATE.md 及 docs/workflow/README.md 的依赖检查说明。

1. `./scripts/test-changed.ps1 -PlanOnly` 选择所有后端、前端、构建和 AI 测试。启动项目 MySQL 后执行 `./scripts/test-qa-isolated.ps1 -Changed`，证据 runtime/workflow/20261221-162450-087-cd4c3c1d、runtime/m4full.log。后端 91 类共 516 项，448 通过、45 失败、2 报错、21 条件跳过。脚本随即停止。社区死锁重试和无效历史数据迁移的异常日志对应预期负面测试，用例通过。
2. 科普上传期望 200 实际 503，SourceObjectStoreTest 提示连接被拒绝。Docker Desktop 引擎未运行。经用户授权执行 `docker desktop start --timeout 180`，核实原卷后执行 `python scripts/dev_minio.py start`。项目私有桶访问检查通过，未重置凭据或数据卷。
3. `./scripts/test-module.ps1 -Module all -Layer frontend,ai -PlanOnly` 预览后去掉 -PlanOnly 执行。runtime/workflow/20261221-174201-810-c6f979af 记录 82 个前端文件、380 项测试通过，生产构建成功。AI 171 通过、12 条件跳过，Starlette TestClient 使用 httpx 产生 1 条依赖弃用提示，未变更依赖版本。
4. 重新预览后执行 `./scripts/test-qa-isolated.ps1 -TestPattern 'ScienceConcurrencyIntegrationTest,ScienceNotificationRollbackIntegrationTest,SciencePublicationIntegrationTest,ScienceResourceIntegrationTest,ScienceReviewIntegrationTest,ScienceSafetyIntegrationTest,SourceObjectStoreTest,SourceReadingIntegrationTest,SourceWorkflowIntegrationTest'`。runtime/m4retry.log 记录 51 项全部通过。校验两轮类名集合和用例数量，复测覆盖全部 9 个失败类，包含首轮通过的 4 项。按类替换去重后共 495 通过、21 跳过，无剩余失败或错误。此为分次合并结果。另执行 `./scripts/tests/workflow.Tests.ps1`，runtime/m4workflow.log 记录 113 项断言通过。
5. 两次隔离回执 runtime/qa-q0/qa_q0_341484c8a686482e8eb27a6592dd0123-isolation.json 和 qa_q0_4034f1f3e787450a818c2256a5567e46-isolation.json 均确认 mainUnchanged 与 cleaned 为 true。项目 MySQL 无活动 TCP 连接后已恢复停止。Docker Desktop、项目 MinIO 和随引擎自动启动的两个项目 Redis 容器保持运行。未修改其他项目容器配置。

默认计划跳过的 Redis、真实模型和浏览器等条件专项不算通过。未额外执行全站 E2E 或调用外部模型。M4 浏览器专项结果见上节。工作区检查 `git diff --check` 无空白错误。
