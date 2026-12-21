# D58 · M3 实时通信与未读同步

基线 main / c071d351，保留本地 M0 至 M2 未提交工作。沿用[阶段计划](../../messaging/16-分阶段开发计划.md)的 T05、T06 和可见阅读相关 T13。见[实现入口](../../modules/messaging.md)、[契约](../../../contracts/messaging.md)及[变更索引](../../../MODULE_INDEX.md)。

## 方案与验收条件

- 私信命令、旧通知写入、本人有序同步和 Outbox 同一事务。校验失败无孤儿事件，重试不双发。租约过期可接管，失效令牌不可覆盖新结果。失败项有上限并能内部重排。
- 受控握手、一次性票据、会话族、账号和凭据版本复查。连接无订阅参数，无正文，阅读及设置只到本人。多设备、断线、丢失末条提示后以本人连续游标和授权快照为准。
- 私信请求不重复累计，手动未读不增加总数，跳读不吞空隙，范围重复确认幂等。拉黑和静音排除，旧通知和分类计数保持相同的可见条件。切换账号清空内存并丢弃晚到响应。
- 文件按模块索引列出。额外同步旧迁移断言、社区和知识库测试专属通知清理、消息测试选择规则与工作流断言。仅在临时库迁移，保留默认关闭状态。

## 复现

~~~powershell
./scripts/test-changed.ps1 -PlanOnly
npm.cmd --prefix frontend run build
$env:TCM_M2_BROWSER='1'
try {
    ./scripts/test-qa-isolated.ps1 -Changed
} finally {
    Remove-Item Env:TCM_M2_BROWSER -ErrorAction SilentlyContinue
}
python scripts/test-messaging-redis.py
~~~

浏览器复用 M2 隔离开关，使用随机 Spring 端口、Vite 19449、Edge 桌面与手机视口及合成账号。Redis 专项脚本需要本地 redis-server、pwsh，使用回环随机端口、临时配置、随机密码和命名空间，进程退出后清理，不复用已有实例。

## 验证记录

- V42 初验原私信 7 项通过。新增阅读区间、越权、同步缺口及租约测试后 9 项通过。首轮浏览器在创建第二个标签时失败，改成显式 BrowserContext 后独立复测通过。定向前端 13 项通过并构建成功。
- 本机 Redis 5 使用 Lua 原子取票。通过临时配置启动独立实例后，跨实例票据和 Pub/Sub、过期及重放、本地浏览器共 3 项通过。首次试用标准输入启动本机 Redis 未成功，改用受控临时目录。日志 runtime/m3-redis.log。
- 为纳入旧测试清理依赖，停止原回归的测试 JVM（执行用例 0 项），确认清库且主库指纹不变，重新预览并启动完整隔离计划。历史结果与最终计划分列。
- 重新执行的隔离 -Changed 见 runtime/workflow/20261219-225548-893-7adcb8f8，113 项工作流断言通过。后端共 511 项，490 通过、20 跳过、1 失败。其中 DirectMessageIntegrationTest 10 项及 DirectMessageBrowserTest 1 项通过，含受信来源、隐私、请求计数、双标签、断线末条补拉、重放和注销。所有迁移及测试专属清理通过，隔离回执 mainUnchanged、cleaned 均为 true。
- 唯一失败为 IdentityIntegrationTest.sessionDeadlineIsThirtyDaysAndNeverMovesDuringRotation 原第175行。断言上界小数秒 .964706500，数据库结果 .965，差0.2935毫秒。V3 列为 DATETIME(3)，原断言将纳秒级时钟作为硬上界。仅修改测试，改取注册登录调用前后加30天，在数据库毫秒精度向下和向上取整，保留两次刷新后截止时间必须完全相等的断言。未改认证期限、令牌轮换或生产时间逻辑。
- 由于后端失败会阻断后续步骤，单独预览并执行 `./scripts/test-module.ps1 -Module all -Layer frontend,ai`。见 runtime/workflow/20261219-231816-308-baed9b3d。前端 82 个文件 378 项通过，生产构建成功。AI 171 通过、12 跳过。
- 时间断言调整后 `./scripts/test-qa-isolated.ps1 -TestPattern 'IdentityIntegrationTest'` 19 项全部通过，见 runtime/m3-auth.log。原 511 项按复测合并为 491 通过、20 跳过。未再重复全套回归。
- 补充 Redis 无响应测试后重新预览计划并执行 `python scripts/test-messaging-redis.py`，4 项通过。覆盖新版本浏览器断线、双标签和注销，两个实例共享 Redis 票据、发布订阅，本地过期和重放，以及用受控回环监听器模拟 Redis 不响应时取票 503 和投递失败回调。见 runtime/m3-redis-final.log。该专项包含上面跳过的 Redis 用例，未将重复项相加。所有隔离回执均确认主库指纹不变、临时库已清理。未修改开发站数据、未启用公共入口。

## 边界及下一步

只验证了本地单机和两个 Relay 对象共享独立 Redis，未做生产负载均衡、多机压测或真实服务进程崩溃演练。用过期租约接管和连接断开模拟中断。首次定位可能逐页加载较长未读历史，长会话性能留待负载验收。旧通知生产者即使关闭入口也会在应用 V42 后写同步日志，生产迁移前需安排投递及保留策略。未启用清理、桌面提醒、声音、撤回、图片和公共治理入口。下一阶段按 M4 实施聊天体验，先核查附件授权与消息生命周期。
