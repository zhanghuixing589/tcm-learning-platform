# 公共设施、运行与内部服务

## D61 / M7

NotificationController 提供接收端紧急列表、公告版本确认。NotificationRepository.receipt 由业务事务调用。通知不依赖私信功能开关。 见[消息契约](../../contracts/messaging.md)。

## D58 / M3

沿用 directMessages 能力与原四个通知接口。V42 对旧通知写入补充本人同步和待投递记录，不复制正文。见[消息模块](messaging.md)。

## D57 / M2（2026-12-19）

CapabilitiesController 向 GET /api/v1/capabilities 增加 directMessages。默认关闭，未启用时不注册私信控制器。原 identity 与 qa 字段保持兼容。[接口说明](../../contracts/messaging.md)。

## D56 / M1 通知兼容（2026-12-19）

operations 保留四条本人通知接口、有效账号检查及原业务写入。收件箱读取与标读委托 [messaging](messaging.md)，共享隐藏、过期与本人过滤条件。V38 扩展通知，V39 建立私信核心数据结构，私信入口未开放。

## 全站搜索（2026-12-18）
PortalLayout 顶部提交到登录路由 /search，跨模块只读接口见 ../../contracts/search.md。测试策略将 modules/search 加入内容依赖链。

## 2026-12-18 第二阶段流程优化

PortalLayout 顶部搜索面向全部知识，列表内搜索保留筛选。工作空间保留贡献和角色任务，个人举报、提交检查与案件移至 AccountView。

## 2026-12-18 第一阶段流程优化

NotificationRepository 增加来自社区首次公开评论与回复的调用。沿用已有消息接口、用户归属与事件唯一约束。P0 相关接口及回归入口见 MODULE_INDEX.md。

## Q1第四批调度与内部边界（2026-12-15，组件验收完成）

IndexWorkerConfiguration在两个jobs开关开启后装配具名Streams消费者；只有IndexScheduler.Work bean存在才启动执行调度，目前无正式执行器。poll/BLOCK、30秒恢复、20秒心跳与两个worker分开，不占SourceScheduler。精确validate路由经内部应用/活任务认证过滤器，未扩大/internal/**权限。Redis应用ACL仅增加固定Lua所需EVAL/EVALSHA/SCRIPT LOAD/TIME；本机ACL/服务未改，新UUID夹具验证新权限。见[第四批](../workflow/tasks/2026-12-14-q1-batch-four.md)。

## Q1第三批接入（2026-12-14，本批验收完成）

新增IndexIntentMaintenance：双jobs开关开启才创建，私有调度线程与relay/SourceScheduler独立；仅规范化到期历史v1/空payload和等待代次意图，不领取执行attempt，不改available_at。 证据见[第三批记录](../workflow/tasks/2026-12-14-q1-batch-three.md)。

2026-12-14 Q1第二批（本批组件验收完成）：新增V35/V36执行/运输账本、SQL-only IndexOutbox与IndexDispatchRepository/Relay/StreamPublisher，独立SmartLifecycle调度不注册或替换SourceScheduler的默认TaskScheduler。默认INDEX_JOBS_ENABLED=false，需全局jobs/Streams/configHash均满足才创建relay；不增加公开能力或索引路由，不启动消费者。隔离测试及尚未接业务入口的范围见[第二批](../workflow/tasks/2026-12-13-q1-batch-two.md)。

2026-12-11 Q1第一批实际接入，12-13基础验收完成：Java具名Redis客户端、两独立实例/ACL、本地环境导入已实现；默认自动6379连接及Redis全局健康被排除，显式索引Redis状态与应用liveness/readiness分离。Redis离线的完整Spring启动/权限通过、共享回归分轮通过，证据见[本批记录](../workflow/tasks/2026-12-11-q1-batch-one-redis.md)，不由客户端存在声明outbox消费/索引/缓存业务可用。下方旧设计状态保留。

2026-12-11 Q1设计修订：拟在Java增加BOM管理的Redis客户端，两个独立实例分别做缓存和Streams。MySQL outbox保留可靠意图，Streams负责分发而不负责SQL lease/业务成功；缓存仅版本化索引摘要/统计，故障回源。启动/健康需避免默认localhost:6379连接和队列故障影响原解析，详见[Q1设计](../superpowers/specs/2026-12-11-q1-index-execution-design.md)。本轮仅文档，尚无Redis依赖/服务/客户端实现，不改变下文已实现入口。

2026-12-01 IDEA启动修正：本机ignored端口profile固定5177/8085/8004，避免8084 Docker/WSL冲突。dev.ps1可复用身份/端口/三端健康均匹配的既有服务；Windows AI允许时间匹配的已记录子进程监听。失效记录/错误端口仍拒绝，不杀其他程序或改网络。Dev-Ports.Test-DevServiceProcesses与workflow54断言、实际重复启动和浏览器访问通过，详见../workflow/tasks/2026-12-01-idea-startup.md。

2026-12-01 D32：AccountMenu固定我的主页、个人中心、个人知识库、学习与测验、退出五入口，保留键盘/收起/退出重试。后两者新建独立requiresAuth占位路由，不宣称业务实现；旧/account/settings重定向个人资料，账户内部home/关系/资格锚点兼容见account模块。页头主体与其他模块不改。

2026-11-30 D25：PortalLayout主导航新增真实/science科普中心（router.requiresAuth=true），保持全站知识搜索与账户菜单。ScienceCenterView使用现有来源目录和书目/阅读路由；源类型筛选的兼容扩展见source模块。本次共享导航须检查桌面/手机及站内往返，准确结果见../workflow/tasks/2026-11-30-science-design.md。

状态：统一响应/追踪、Java/AI 健康和能力声明已实现；任务入口在 source 包，完整运维平台与后续索引服务未完成。依据：`docs/08-本地开发.md`、`contracts/README.md`、架构文档。

## 实际入口

- common：ApiResponse、ApiException、GlobalExceptionHandler、TraceFilter、PageResult、PublishedKnowledge。它们影响全部消费者，不能只测命名相似的单个用例。
- operations/CapabilitiesController：`/api/v1/capabilities`；Java 健康由 actuator 提供。
- AI main.py / core/settings.py：内部凭据、traceId、健康与能力；document_api.py 提供解析。generation.available 当前为 false，即使配置模型密钥也不等于已实现问答。
- 前端 shared/api/client.ts / types.ts、shared/stores/session.ts、router、app 布局是公共依赖。刷新并发与跨账号晚到响应处理是安全契约的一部分。

## 数据与任务

全站导航（2026-11-30，D24）：PortalLayout.vue统一品牌、左侧主导航、常驻知识搜索和右侧账户工具；样式在app/portal-navigation.css，不由首页/知识页覆盖。查询复用/knowledge?q=及现有API，公开用户搜索、通知和私信尚未实现；后两项明确待开放并禁用。权限、资格入口与账户退出流程沿用，后端/API/数据表无变化。PortalLayout.test.ts验证跨页搜索/首页名称/未开放状态及权限入口，AccountMenu.test.ts覆盖账户生命周期。既有app路径规则选择完整前端，无需更改Test-Policy。

sys_audit_logs 保存敏感操作审计；async_jobs / async_job_attempts 保存任务。user_notifications 表已预建不证明存在通知 API；索引任务排队不证明索引可用。Java 统一写业务 MySQL，Python 不直接维护业务表。

内部请求需 X-Internal-Token；健康输出也受凭据保护，浏览器不直接访问内部服务。公开响应沿用 code/message/data/traceId、ID 字符串和分页约定；错误不向浏览器返回内部堆栈。日志脱敏，runtime 状态文件仅本地使用。

## 运行和验证

`scripts/dev.ps1` 管理三端隐藏进程；`dev_mysql.py` 管理隔离库，数据库停止与应用停止分开。check-env 只检查环境，不启动/停止、不安装依赖、不创建账号。已记录 PID 或 TCP 监听不构成 SQL/业务就绪证明。

端口由`scripts/Dev-Ports.ps1`统一解析，启动/Import-DevEnvironment/check-env共用；主站5177/8084/8004、127.0.0.1回环绑定。worktree须独立runtime/dev-ports.json或完整显式参数；重复/非法端口及占用失败关闭，不自动换号。MinIO宿主机19000/19001。详见工作流“开发端口与多工作区”；Test-Policy对共享启动/环境脚本保留全层回归并增加端口行为自检。

公共后端、配置、迁移及契约变更使用保守全自动回归；公共前端测试涵盖 client/access 并执行类型与构建。AI 健康/解析用 test_health.py / test_documents.py；E2E 按受影响场景选，不默认全跑。
