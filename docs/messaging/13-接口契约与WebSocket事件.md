# 13 · 接口契约与WebSocket事件

[设计总览](00-消息中心设计总览.md) · D56 · 目标设计，未实施

## 契约共识

本章为拟议契约，正式实施时按阶段同步 contracts、后端 DTO、前端类型和测试。下表省略 /api/v1，WebSocket 单列。登录使用现有 Bearer 机制，主体从认证上下文取得。ID、序号和长期游标为字符串；UTC 时间传输、上海时间显示。沿用 ApiResponse 与 PageResult，页码从1开始，默认20条。聊天默认30条，使用 beforeSeq 排他翻页，aroundId 用于上下文定位。列表返回当前主体可见对象，计数与筛选同口径。

写入命令带 Idempotency-Key，沿用社区可见 ASCII 8～128 字符约定；状态型 PUT/DELETE 按目标状态幂等。重试仍需重新鉴权，禁止用旧回执恢复隐藏数据。命令同主体、同操作、同键异载荷返回409。可变设置、审核、处罚及公告提交 lockVersion，旧版本拒绝。兼容接口不强加新必填字段。

## 现有四条后端路径

|方法与路径|现有输入输出|目标兼容|
|---|---|---|
|GET /me/notifications|status=ALL/UNREAD/READ，page、pageSize → PageResult|追加可选 category、subcategory、snapshot；面板请求10条|
|GET /me/notifications/unread-count|返回 count|仍为通知数，私信另算|
|GET /me/notifications/{notificationId}|仅本人 Notification|保持归属校验与安全路径过滤|
|PUT /me/notifications/{notificationId}/read|返回本人 Notification|新客户端可传 seenVersion，聚合按版本确认；旧请求不得误确认打开后新增的互动，迁移期未支持版本的客户端不开放聚合写|

旧 Notification 字段保留 id、kind、title、body、resourceId、relativePath、readAt、createdAt。扩展 category、subcategory、priority、eventVersion、newCount、requiresAck、acknowledgedAt、targetState 和授权 actions。匿名收藏不返回 actorId、头像或成员列表。

## 私信、请求与附件

|方法与路径|输入 → 结果|
|---|---|
|GET /me/conversations|cursor、q → 本人会话页，含 peer、lastPreview、pinned、muted、unreadCount、manualUnread|
|POST /me/conversations|peerId → 会话或受限发起视图与可用动作。仅打开不扣陌生人额度，不给对方创建空会话提醒|
|GET /me/conversations/{id}/messages|beforeSeq 或 aroundId、limit → items、nextBeforeSeq、hasMore|
|POST /me/conversations/{id}/messages|SendCommand → Message；首条受限文字与请求同事务|
|PUT /me/conversations/{id}/read|visibleRanges 或 readThroughSeq、manualUnread → 本人状态和计数版本|
|PUT /me/conversations/{id}/pin|enabled → 会话状态；第6个返回冲突|
|PUT /me/conversations/{id}/mute|mode、until → 会话状态|
|DELETE /me/conversations/{id}|上界或版本 → 本人列表隐藏结果|
|POST /me/conversations/{id}/clear|throughSeq → 本人清空位置|
|POST /me/messages/{id}/recall|当前消息版本 → 撤回提示及仅本人重编期限|
|DELETE /me/messages/{id}|仅本人隐藏 → 生效结果|
|POST /me/messages/forward|messageIds、conversationIds、note → 分目标逐项回执|
|GET /me/messages/search|q、conversationId、from、to、type、cursor → 可见命中及定位ID；查询词不进入通用日志|
|POST /me/messages/attachments|multipart 图片 → 临时 attachmentId、expiresAt|
|GET /me/messages/attachments/{id}|核验当前消息归属和可见性后返回受控文件流|
|GET /me/message-requests|status、page → 本人接收的请求列表|
|POST /me/message-requests/{id}/accept|lockVersion、可选 reply → 正常会话|
|POST /me/message-requests/{id}/reject|lockVersion → 处理回执，仅接收方|
|GET /me/blocks|page → 本人拉黑列表|
|PUT 或 DELETE /me/blocks/{userId}|拉黑或解除本人设置 → 本人状态|
|GET 或 PUT /me/message-settings|读取或按版本更新本人设置 → Settings|
|GET、PUT、DELETE /me/notification-mutes|查询或设置 targetType、targetId 的作品提醒例外，删除以目标键定位|

SendCommand 示例，客户端不指定发送者或消息序号。

~~~json
{
  "clientMessageId": "sample-local-001",
  "messageType": "TEXT",
  "contentText": "这篇文章的参考资料在哪里？",
  "replyToMessageId": "125"
}
~~~

TEXT 接收正文，IMAGE 绑定本人临时 attachmentId，SHARE 提交 share.targetType、targetId、可选 targetVersionId、note。引用按同会话校验。Message 含 id、conversationId、seqNo、senderId、messageType、status、createdAt 及可见载荷，撤回仅返回占位信息。禁止对端 readAt、deliveredAt、online 或 lastSeen。

## 收件箱与同步

|方法与路径|输入 → 输出|
|---|---|
|GET /me/messages/unread-summary|返回 version、dmCount、requestCount、notificationCount、byCategory；dmCount 已含请求，不重复相加|
|POST /me/notifications/read-all|category?、subcategory?、snapshot → updatedCount 与新计数，不确认公告|
|POST /me/notifications/batch-hide|ids → 本人互动通知隐藏结果，越权或必达对象拒绝|
|POST /me/notifications/{id}/acknowledge|announcementVersionId → acknowledgedAt，幂等|
|GET /me/messages/sync|cursor、limit → events、nextCursor、hasMore、snapshotVersion；过期要求重新同步|
|POST /me/messages/socket-ticket|当前登录态 → 短时单次票据与过期时间，禁止缓存与记录票据|

## 治理与后台命令

下表花括号表示资源标识，后缀各自为独立动作。列表 GET 分页，详情 GET /{id}；仅本人接口与内部接口使用不同 DTO。写入 POST 返回对象ID、状态、版本和必要动作，拒绝越权字段。

|资源路径|方法及动作|关键输入与约束|
|---|---|---|
|/me/message-reports|GET 列表及详情、POST 创建、POST /{id}/supplements|conversationId、messageIds、reasonCode、statement、blockAlso；补证仅本人|
|/me/message-penalties|GET 列表及详情、POST /{id}/appeals、POST /{id}/late-intakes|decisionId、statement、evidenceIds，校验轮次与截止|
|/messaging/governance/cases|GET 列表详情；POST /{id}/ 下的 intake、assign、recuse、request-evidence、decisions、reviews、corrections|状态、风险、期限、理由、规则版本、处罚等级；永久需复核|
|/messaging/governance/cases/{id}/evidence/{evidenceId}|GET 受控证据或附件|核对案件、指派、权限与回避，访问审计|
|/messaging/governance/appeals|GET 列表详情、POST /{id}/reviews|案件版本及申请版本、结论、理由、调整项，独立人员|
|/admin/announcements|GET 列表详情、POST 创建；POST /{id}/ 下的 versions、preview、submit、review、publish、cancel、withdraw、correct|版本、范围、级别、排期、确认、首页与更正关联|
|/admin/notification-templates|GET 列表详情、POST 新版本、POST /{id}/preview 或 rollback|变量白名单、模板版本|
|/admin/message-deliveries|GET 列表详情、POST /{id}/retry、GET /{id}/unconfirmed|批次、错误筛选、获授权的确认对象|
|/admin/message-risk-policies|GET 列表详情、POST 新版、POST /{id}/review 或 rollback|差异、理由、生效时间、双人审核|
|/admin/message-statistics|GET 汇总|from、to、metric；不返回个人正文|
|/admin/message-audits|GET 审计|对象、动作、时间、分页，脱敏|

## WebSocket /ws/messages

受控来源建立连接后先提交单次票据完成认证，服务端从会话绑定主体，客户端不可指定订阅 userId。推送示例仅含引用。

~~~json
{
  "eventId": "928361",
  "userSeq": "321",
  "type": "DM_NEW",
  "occurredAt": "2026-12-19T08:30:00Z",
  "data": {"conversationId": "10086", "messageId": "20001", "sequence": "128"}
}
~~~

|事件|接收范围及行为|
|---|---|
|DM_NEW、DM_RECALLED|获授权参与者，按消息ID刷新或替换占位|
|DM_REQUEST_NEW、DM_REQUEST_CHANGED|接收方自己的设备刷新请求，不向申请人暴露拒绝|
|CONVERSATION_CHANGED、SELF_READ_SYNC|本人设备刷新会话；阅读进度绝不广播给对方|
|NOTIFICATION_NEW、NOTIFICATION_UPDATED、NOTIFICATION_REVOKED|仅本人增量刷新或失效|
|UNREAD_CHANGED、SETTINGS_CHANGED、PERMISSION_CHANGED|本人重查计数、偏好和能力，失权立即移除敏感信息|

## 错误处理

400 参数、类型、范围或关联无效；401 登录或票据失效；403 已知操作无权或统一不可发送；404 他人私有对象或不存在；409 版本冲突、异载荷重放、状态或期限冲突；410 同步游标失效并要求快照；413 附件超限；429 限流携带 retryAfterSeconds；503 临时依赖不可用。错误沿用统一响应，不透露拉黑、对方已读或案件材料。请求超时先以原命令键核验，不盲目换键重发。
