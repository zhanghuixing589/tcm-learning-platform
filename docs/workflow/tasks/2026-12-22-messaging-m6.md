# M6 互动中心 · 2026-12-22

基线为 main 的 ed763ba8，工作区已有 [M5](2026-12-22-messaging-m5.md) 未提交改动。沿用并保留。三项规则见 [D60](../../../DECISIONS.md)，接口见 [消息契约](../../../contracts/messaging.md)。

## 方案与验收

- V44 增加 7 张表，共 158 张业务表。匹配原事件键和资源回填评论关系，保留原通知行，不重投旧消息。社区发布、审核放行、个人互动与通知同事务，使用现有同步序号和通知收件箱。
- T09 要求 100 赞、20 收藏、5 评论共 7 卡。读请求携带已见版本，批量携带列表快照。新增 5 赞后提交原边界仍有 5 个新增，撤销归零不计未读，同日恢复不重复提醒。核对收藏列表与详情无成员身份。
- T10 核对回复与提及优先级、编辑新增、待审放行、正文 10 人和评论 5 人上限、24 小时关注去重、双向拉黑、本人禁赞和操作幂等。关注按北京时间和筛选后整日人数折叠，分页前计算。
- 前端入口覆盖 NotificationBell、NotificationsView、NoticeCard、MentionMenu 和社区编辑器。旧 /account/notifications 保留。私信仍由开关控制，系统与业务只消费已有通知，未实施后续公告投放或治理功能。
- 差异复核覆盖账号切换、隐藏所有权、失效目标、通知类别、关联表清理、锁顺序、迁移和共享依赖。补充 Test-Policy 的账户及共享内容链，使其覆盖消息迁移、私信和导航消费者。

## 问题与修复

- 混合批量隐藏在外层测试事务中捕获错误后可见前项被写入。改为先锁定并校验全部 ID，之后统一更新。评论点赞初版额外查询干扰列表请求，改用评论读取投影携带点赞状态。
- 隔离全后端初跑 523 项中 502 通过、20 跳过、1 失败。CommunityConcurrencyTest 等待单账号锁语句时遇到双账号 IN，清理夹具另受聚合外键限制。按账号 ID 顺序逐行加锁，补齐测试资源的聚合清理。并发、社区流程、个人中心和治理通知 59 项复测全部通过。
- 前端测试曾期待调用方显式传入默认页大小，已对齐调用约定。关注折叠曾仅按页内人数判断，现覆盖 6 人分成 5+1 的第二页。

## 本轮验证

- 先执行 scripts/test-changed.ps1 -PlanOnly。scripts/tests/workflow.Tests.ps1 通过 114 项断言。隔离库全后端运行中 MessagingMigrationTest 两项及开启 TCM_M2_BROWSER 的 DirectMessageBrowserTest 通过。Edge 覆盖桌面和移动端的铃铛预览、Esc、旧路由筛选、回关及标读，未对最后的跨页折叠重跑浏览器。
- scripts/test-module.ps1 选择 all 的 frontend、ai 两层。前端 83 文件 400 项通过，vue-tsc 和 Vite 生产构建通过。追加跨页界面场景后 Notifications.test.ts 7 项通过。AI 171 项通过、12 项跳过，另有 Starlette 测试客户端弃用警告。
- 跨页修正后，空库成功执行 V1 至 V44。社区审核 16、社区流程 14、私信 17、治理通知 3，共 50 项通过。最近三轮隔离报告均为 mainUnchanged=true、cleaned=true。git diff --check 通过。
- 证据位于本地 runtime 下 m6full.log、m6locks.log、m6layers.log、m6follow.log、m6boundary.log。初跑失败后按风险复测，不视作整套后端重新跑绿。未对开发主库执行 V44，未启用公共私信，未提交或推送。
