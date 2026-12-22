# 消息中心 · M7

## M7 系统与业务通知

- [D61 接口](../../contracts/messaging.md) · [V45](../../backend/src/main/resources/db/migration/V45__system_business_notices.sql) · [验收记录](../workflow/tasks/2026-12-22-messaging-m7.md)。45 次迁移、159 张业务表。V45 增加收件版本、关联旧版本和撤回时间，使用复合外键把确认绑定到接收人、通知及版本。历史重要结果只提升优先级，保留原时间和关联。
- JdbcNotificationInbox 根据已有 kind、资源类型和原站内路径兼容分类，UnreadService、列表及批量标读复用分类。BusinessNotices 动态复查专业任务分配、运营协调资格、治理回避和待处理状态。无权时不提供内部详情。处置通知从原决定读取申诉截止时间。
- NotificationController / InboxCommands 接入紧急列表和版本确认。前端 NotificationBell、UrgentNotice、NotificationsView、NoticeCard 分别负责预览、登录弹窗、分类和操作。普通提醒偏好待 M8，发布后台及重试待 M10。

## M6 互动通知

- NotificationController 与 InteractionController 提供本人收件箱、互动偏好、作品静音、提及候选和评论点赞。通知独立于私信开关。列表与角标共用可见范围，查看目标时重查公开状态。
- V44 在 user_notifications 上扩展分类及版本，旧评论通知沿用原行。InteractionEvents 在业务事务内写事件和聚合成员，收藏身份仅用于内部去重。InboxCommands 用事件版本和同步序号分别保护单项、批量已读，批量隐藏先校验所有权与类型。
- Mentions 跟随版本保存，在公开放行后按目标和接收人去重。NotificationBell 下拉预览，NotificationsView 保留旧路由，NoticeCard 支持快捷操作，MentionMenu 供编辑器共用。
- 见 [契约](../../contracts/messaging.md) 与 [T09/T10 记录](../workflow/tasks/2026-12-22-messaging-m6.md)。

## M5 站内分享

MessageOutbox.claim 使用独立配置的 READ_COMMITTED 事务模板，减少两个消费者在 ix_push_lease 上同时移动索引项时的间隙锁冲突。保留 FOR UPDATE SKIP LOCKED 和租约令牌检查，不改变应用共享事务模板。并发测试见 DirectMessageIntegrationTest.dispatchersCanClaimWhileSharesAreSent，故障重试见 MessageRelayTest。

DirectMessageController 增加候选内容、会话及卡片复核。DirectMessageService 复用账号锁、可达性、接收范围、限额和幂等，DirectMessages 将引用写入 V39 dm_message_shares。ChatActions 撤回同步清除分享行。ShareCatalog 限定正式版本，复用 PublishedResourceAccess、PublishedKnowledge、ScienceVisibility 与 ReadingProductAccess.VERSION。圈子含可公开只读的归档圈，名片只展示公开角色。所有路径先校验参与者或当前账号，再走相同公开投影，禁止使用作者或审核特权。未引入迁移和新权限。

SharePicker 用于详情页选人及正常聊天选内容，SharePreview 使用受控头像、真实药材参考图及科普封面。DirectThread 重新取卡后按白名单跳转，切回窗口更新历史。详见 [M5 契约](../../contracts/messaging.md) 与 [验收](../workflow/tasks/2026-12-22-messaging-m5.md)。

## M4 聊天体验

[契约](../../contracts/messaging.md) · [验收记录](../workflow/tasks/2026-12-21-messaging-m4.md) · [V43](../../backend/src/main/resources/db/migration/V43__direct_chat.sql)。共43次迁移、151张业务表。扩展现有附件为事务内 MEDIUMBLOB，绑定与消息同事务，转发复制独立行。WebP 使用 TwelveMonkeys ImageIO 3.12.0。临时对象和过期撤回文字由 ChatExpiry 每10秒分批扫描，先读取候选主键，再按状态与截止时间检查写入。撤回图片立即失去读取权限，已绑定图片物理回收留待证据与保留条件确定。

DirectMessages 共享当前成员视图，按本人清空水位、单条隐藏、请求状态过滤引用、查找、重放和附件。ChatActions 在账号锁下执行个人操作，转发按目标和来源顺序分事务执行。dm_command_receipts 记录清单摘要及既有 SEND 回执，dm_messages.quota_hash 用于跨引用、转发和不同附件 ID 计额。前端本地草稿只存文字，按账号与会话隔离，图片仅在当前窗口临时预览。公共机器上的本地存储未加密。

## M3 实时与未读

[契约](../../contracts/messaging.md) · [验收与复现](../workflow/tasks/2026-12-19-messaging-m3.md) · [V42](../../backend/src/main/resources/db/migration/V42__message_sync.sql)。累计 42 个迁移，151 张业务表，其中消息新增12张。M2 的 DirectMessageService 在原事务调用 MessageSync.emit，个人设置行递增 sync_head，写入 message_sync_events 后由触发器写 message_outbox_events。旧 user_notifications 生产者分散，V42 以插入和阅读、隐藏、版本或过期时间更新触发器捕获变化，避免遗漏或多处重复登记。迁移后即使关闭私信，旧通知的新写入也会生成待投递记录。未补造历史事件，已有未读通过首次快照获取。需具备建触发器权限。删除隔离测试用户前按接收者清理 Outbox、同步记录和本人设置。无自动物理清理。

MessageOutbox 默认每500毫秒最多处理50项，短事务 SKIP LOCKED 领取30秒租约，run_token 且租约未过期才可完成。异常指数退避，6次后 FAILED。仅内部 requeue(id) 重排失败记录。没有把重投开放成公共接口。无在线设备时同步日志仍可补拉。发送及计额在 MySQL 完成，无 Redis 依赖。UnreadService 在一致快照内统计，按账号与会话锁合并可见阅读区间，不借对端状态计算本人计数。

沿用开关 tcm.messaging.enabled，默认关闭。使用 Web starter 所带 Tomcat Jakarta WebSocket 容器。单实例默认使用进程内票据及连接，重启需重新取票。跨实例须显式配置 tcm.messaging.redis.namespace、port、password，host 默认本机，username 可选，非本机必须开启 ssl。使用独立命名空间和凭据，避免混用索引队列，支持 Lua 单次消费及 Pub/Sub。各实例按账号过滤提示，失败时退回 REST。WebSocket 接收前及每次提示校验账号、凭据版本、登录会话族，另每5秒巡检，30秒心跳、90秒超时。代理需转发 /ws/messages 升级与原 Origin，不记录帧或认证信息。

前端 realtime.ts 按登录主体管理一个页面内的连接、快照和内存游标。提示只触发对账，分页应用成功才推进，断线每10秒、在线每30秒及恢复前台时对账。连接退避1～30秒并加抖动。DirectThread 只确认前台聚焦且实际可见的对方消息，手动标记单独同步。角标上限99+，静音仅显示点。现有通知页继续使用本人接口。

## M2 文字私信与请求（历史交付）

V41 追加 [dm_command_receipts](../../backend/src/main/resources/db/migration/V41__direct_message_command_receipts.sql)，累计落地10张消息表。客户端消息ID与HTTP命令键独立，回执按主体及操作去重，消息外键同时绑定会话与发送人。旧迁移不改动。

见[实际契约](../../contracts/messaging.md)及[验收记录](../workflow/tasks/2026-12-19-messaging-m2.md)。M2 在原9张表上追加 [V40](../../backend/src/main/resources/db/migration/V40__direct_message_commands.sql)，增加接收者处理键、请求摘要、唯一约束、冷却查询和发送者时间索引。M1 迁移不变。

DirectMessageController 根据 tcm.messaging.enabled 注册，默认关闭。DirectMessageService 的写事务使用 READ_COMMITTED，读取会话或请求所绑定的用户后，先按有序账号对锁定，重新读取当前关系、请求、接收范围和序号，串行执行计额与状态变更。发送者账号锁同时保护跨会话分钟及日额度。DirectMessages 依据成员、清空进度、个人隐藏与请求状态过滤历史。DirectAccounts 处理账号、关系及本人设置，DirectConversations 持有会话与请求记录。DirectText 负责规范化、首条限制和摘要。权限变更、跨账号和历史可见性按契约复查。

前端通过 PortalLayout 提供的能力标记接入路由，账号切换重建 DirectInbox。最近列表与聊天窗口独立刷新，按序号向前翻页。请求回复与接受同事务，重试保留客户端标识。没有后台推送、图片、撤回、举报、处罚或实时未读数。M3 前不把隔离验收开关作为正式上线开关。

## D56 / M1 历史交付

[总览](../messaging/00-消息中心设计总览.md) · [数据字典](../messaging/11-数据库设计与数据字典.md) · [验收记录](../workflow/tasks/2026-12-19-messaging-m1.md)

## 代码与兼容边界

- backend/src/main/java/cn/tcm/platform/messaging 下的 domain/ConversationPair 规范化一对一双方ID，domain/NotificationPath 统一旧站内链接过滤，application/NotificationInbox 定义内部收件箱接口，infrastructure/JdbcNotificationInbox 实现本人数据读取与标读。
- operations 的 NotificationController、NotificationService 保持原四条路由、主体认证、账号校验、事务与分页上限。NotificationRepository 仍承接业务写入与首次通知时间，原事件键唯一。读写共用安全路径规则。
- GET /api/v1/me/notifications、GET /api/v1/me/notifications/unread-count、GET /api/v1/me/notifications/{id}、PUT /api/v1/me/notifications/{id}/read 共用本人、未隐藏、有效期未到的过滤。相同操作只取一次服务端时间。历史记录按原 id 倒序，未映射 kind 不丢弃。旧读命令仅更新 event_version=0，不代替公告确认。M6 聚合卡通过版本化读契约确认，列表改按最近事件时间和 ID 倒序。
- 前端继续使用 NotificationBell、NotificationsView、notificationApi.ts。没有新增对外接口、WebSocket、授权绑定或私信页面。

## 已追加迁移

|版本|实现|后续依赖|
|---|---|---|
|[V38](../../backend/src/main/resources/db/migration/V38__messaging_foundation.sql)|登记12项权限，无角色默认授予。扩展 user_notifications 的分类、优先级、确认要求、事件及阅读版本、时间与索引。新增 user_message_settings，按需建行|保留 V1 事件键、V22 科普目标与 V28 裁决引用。聚合、公告和模板外键在对应阶段随目标表追加|
|[V39](../../backend/src/main/resources/db/migration/V39__direct_message_core.sql)|dm_conversations、dm_participants、dm_messages、dm_message_hides、dm_requests、user_blocks、dm_attachments、dm_message_shares|会话身份、序号、重试键、跨会话和首条请求归属在库内限制。实际可见性、权限与配额仍需 M2 及后续服务|

### 物理设计补充

成员表携带双方有序ID，通过复合外键和 CHECK 排除第三人。消息隐藏与绑定附件补 conversation_id，与成员或发送人联合校验。会话尾指针同时约束 ID 和序号。M2 的同一事务先建有序会话与两名成员，再写消息并推进尾指针；数据库限制最多两人，应用保证提交时恰好两人。请求与拉黑用生成列区分活动与历史。暂存附件绑定前只关联上传人，绑定后必须与同一会话发送者一致。清理正文时保留受尾指针和引用约束的占位行。

默认不开启对外回执。用户设置没有在线或回执开关。注册权限不等于业务授权，管理权限分配需按后续独立审核方案实施。新增设置不批量改写已有账号。其余30张候选表按 M3～M10 相关功能分批核对与追加。

## 验收与恢复

MessagingMigrationTest 使用工作树隔离实例的独立 UUID 测试库，覆盖空库、V37 升级、幂等及负向约束。GovernanceNotificationIntegrationTest 覆盖四条路由和越权。脚本支持 test-module.ps1 -Module messaging -PlanOnly，变更触发完整相关层。回退应用时保留兼容扩列，禁止删除原通知、回改旧迁移或对用户数据运行测试清理。
