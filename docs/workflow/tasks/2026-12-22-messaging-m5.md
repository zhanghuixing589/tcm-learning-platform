# M5 站内内容分享（2026-12-22）

基线 main / ed763ba8，开始时工作区干净。按[阶段计划](../../messaging/16-分阶段开发计划.md)和 T08 推进。沿用默认关闭策略，不迁移开发站，不开启公共私信，不提前实现 M6 导航或 M9 举报。无新表或迁移。见[模块索引](../../../MODULE_INDEX.md)、[实现入口](../../modules/messaging.md)和[接口](../../../contracts/messaging.md)。

## 范围和验收条件

- 中药、方剂、概念、科普、讨论、专题圈、名片均支持从详情页选会话，或在正常会话内从本人收藏、最近浏览、本人发布、站内搜索选择公开内容。按真实记录提供候选，科普阅读历史沿用阅读进度。接受搜索范围为已建立正常会话的用户。归档圈沿用公开只读详情。
- 复用消息发送和逐项转发事务、幂等摘要、拉黑及限流。卡片只保存目标、正式版本和附言。发送和转发不得使用待审或内部权限。读取跟随当前正式版本，失效不回显标题、摘要、封面、目标和链接。引用无内容快照。打开再次验证，科普按公开修订定位。
- 自审覆盖 ShareCatalog 的公开投影、消息成员和隐藏边界、版本冲突、附言与正文隔离、幂等及限流摘要、卡片与搜索刷新、异步旧请求、失败重试和账号切换。原脚本对 messaging、契约及测试类已选全后端、前端和 AI，无需改变测试策略。

## 验证记录

下列为首轮基线，最终结果见下节。

- 先运行 ./scripts/test-changed.ps1 -PlanOnly。项目 MySQL 原 PID 已被 StartMenuExperienceHost 复用，项目端口空闲。用 scripts/dev_mysql.py 的 launch 恢复原数据目录，未终止系统进程。python scripts/dev_minio.py start 通过。
- ./scripts/test-qa-isolated.ps1 -TestPattern DirectMessageIntegrationTest 首轮 15 项通过，runtime/m5db.log。追加七类数据和变更可见性用例后启用 TCM_M2_BROWSER=1，运行 ./scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,DirectMessageBrowserTest'。16 项集成通过。浏览器在分享步骤超时，确认预览使用 12 月 21 日的旧 dist。该轮后台 Outbox 领取任务时记录一次 MySQL 死锁。两轮临时库均已清理，主库指纹未变。
- ./scripts/test-module.ps1 -Module all -Layer frontend,ai 预览后执行，首轮 369 通过、11 失败，未执行后续构建和 AI。jsdom 下关闭未打开的 dialog 触发异常，增加 open 判断并在能力关闭时不挂载弹窗。受影响 4 个文件连同新增跳转用例复测 28 项通过，runtime/m5focused.log。vue-tsc 发现知识类型还包含功效、症状、经络，详情入口改为显式限定三种知识，npm.cmd run build 通过，runtime/m5build.log。

## 跨模块回归与复测

- 增加两种入口的七类参数用例。Teleport 替身下 7 项关闭状态断言失败，改用真实 Teleport 挂载并检查实际弹窗。npm.cmd test -- --maxWorkers=1 src/modules/messaging/DirectView.test.ts 22 项通过，runtime/m5picker2.log。最终 npm.cmd run build 通过，runtime/m5build2.log。
- 再次预览后设置 TCM_M2_BROWSER=1 运行 ./scripts/test-qa-isolated.ps1 -Changed，runtime/m5full.log。后端 518 项，497 通过、20 条件跳过、1 失败。09:39:58 浏览器在接受请求后发普通文字收到 500，GlobalExceptionHandler 只记录 CannotAcquireLockException，未记录具体锁及 traceId。09:41:05 另见 MessageOutbox.claim 更新 RUNNING 发生死锁，InnoDB 最新死锁记录显示两个领取事务同时持有 ix_push_lease 上的锁并等待插入意向锁。可确认领取冲突，不能据此认定先前 500 是同一次死锁。
- MessageOutbox 复制事务模板，只调整领取操作至 READ_COMMITTED，保留 SKIP LOCKED 和运行令牌。增加两个领取线程并发发送 12 张卡片的集成用例。./scripts/test-module.ps1 -Module all -Layer frontend,ai 补齐受后端失败中断的层。前端 82 文件 395 项通过，生产构建通过。AI 171 通过、12 条件跳过、1 条依赖警告，runtime/workflow/20261222-094501-216-836918ba。
- 复测命令为设置 TCM_M2_BROWSER=1 后运行 ./scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,DirectMessageBrowserTest,MessageRelayTest'。runtime/m5retest.log 记录 Edge 桌面和移动视口、17 项私信集成通过。MessageRelayTest 的模拟 worker 传入 null 事务模板导致构造失败，改用带模拟事务管理器的真实模板。保留原 Redis 故障和失败重试断言。
- 最终同命令复测 runtime/m5verified.log 共 21 项，20 通过、真实 Redis 1 项条件跳过，未再观察到锁异常。含两次成功的浏览器专项在内，按用例去重合并全量与受影响类复测后，后端 499 项通过、20 项条件跳过。五轮隔离报告均为 mainUnchanged=true、cleaned=true。git diff --check 通过。
- 覆盖边界包括七类后端合成数据和两入口组件测试，真实 Edge 桌面与移动视口走名片双向分享和原聊天回归。其余六类未逐一在真实浏览器走完，不包含生产多实例压力、实时撤权推送和真实 Redis 联调。长期停留的页面依赖重新读取、切回窗口或打开时复核，不保证即时刷新。
- 下一阶段为 M6 互动中心。保留现有开关和数据，不自动启动下一阶段。
