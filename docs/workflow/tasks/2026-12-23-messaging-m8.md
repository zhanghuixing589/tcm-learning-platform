# M8 消息偏好与隐私设置 · 2026-12-23

## 目标及方案

从 main d5aa6389 的干净工作区开始。该提交包含 M5～M7，替代当时未提交的交接状态。本轮不提交或推送。依据 D62、消息设计 07 和 T13/T14，设置采用本人账号锁、乐观版本及同步事件。提醒读取按当前资格与未读范围复核，客户端不从同步载荷取正文。定期清理复用清空水位，保护另一方记录、仍有授权的附件和待建证据。双方删除预定宽限 30 天，M9 验收前不物理清理。

## 范围与验收

- [模块入口](../../modules/messaging.md) 与 [接口](../../../contracts/messaging.md)。V46 仅追加设置字段和索引，更新对应迁移总数断言。沿用 messaging 的全层选择。
- 验证设置初值、无效请求、本人归属、旧版本冲突、静音幂等、默认隐藏正文、恢复默认和保留历史。T13 覆盖跨日、截止时间、标签去重和拒绝授权。T14 对四档期限检查边界与幂等，原有临时附件过期与绑定锁检查沿用。
- `scripts/test-changed.ps1 -PlanOnly` 见 runtime/m8plan*.log。首轮隔离检查因专用 MySQL 未监听未能获取稳定指纹，按 dev.ps1 调用 `python scripts/dev_mysql.py start`。未跳过保护。`scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,MessagingMigrationTest'` 见 runtime/m8isolated.log。首轮 24 项，23 通过，设置校验先写后验导致测试事务内二次保存返回 409，已提前校验。两项迁移测试通过。首轮隔离库已清理、主库指纹不变。
- `scripts/test-module.ps1 -Module all -Layer ai` 171 通过、12 跳过、1 项 Starlette 依赖警告。见 runtime/workflow/20261223-093523-519-8e94ff36/ai.log。
- 前端专项 46 项通过。补充浮窗测试后全量 411 通过、1 失败，替身未渲染链接插槽。改用真实路由并断言目标地址。`npm.cmd run test -- src/modules/messaging/alerts.test.ts` 9 通过，`npm.cmd run test -- --maxWorkers=2 --minWorkers=1` 84 文件 412 通过，`npm.cmd run build` 通过。见 runtime/m8hint.log、m8frontfinal.log、m8buildfinal.log。
- `TCM_M2_BROWSER=1` 下 `scripts/test-qa-isolated.ps1 -TestPattern '*'` 全量初跑 532 项，510 通过、20 跳过、2 失败，见 runtime/m8full.log。DirectMessageIntegrationTest 发现 DATETIME 经 JDBC Timestamp 再转本地时间导致重复保存延后 8 小时，改为 LocalDateTime 读取 UTC，并同时断言首次绝对截止时间和更新后不延期。DirectMessageBrowserTest 在草稿开关 uncheck 时失败，控件保存期间回退旧值，改为点击后等待 PUT 成功、核对控件状态和刷新持久化。
- 重新预览 runtime/m8plan6.log，设置 TCM_M2_BROWSER=1，执行 `scripts/test-qa-isolated.ps1 -TestPattern 'DirectMessageIntegrationTest,DirectMessageBrowserTest,GovernanceNotificationIntegrationTest,CommunityWorkflowIntegrationTest'`。复测 43 项通过、0 失败、0 跳过，含 Edge 桌面与移动端。见 runtime/m8retry.log。三轮隔离报告均为 mainUnchanged=true、cleaned=true。git diff --check 通过。修正后未再跑完整后端。

## 验证边界

未在真实用户设备上授权系统通知或播放提示音，未验证跨物理设备的实际送达。浏览器完全关闭后不推送。未进行双方删除后的物理清理。M9 需先验证证据、转发、引用和保留例外。
