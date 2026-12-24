# 消息中心接口

## M10 消息运营

下列地址均在 /api/v1/admin。GET 列表 page 从 1 起，每页 25，版本和投递追加 /{id} 返回单项数组。POST 需 Idempotency-Key（8～128 位可见 ASCII），相同账号同键同请求返回原 id，变更请求冲突。已有版本携带 lockVersion，时间传 ISO UTC。版本 ID 字符串。审核、回滚、撤回、取消、补偿和规则变更填写 reason，最长 300。

|路径|命令与数据|
|---|---|
|announcements|POST {payload}。/{id}/versions、correct 携带新 payload。submit、review（approve 布尔）、publish（due 可选）、cancel、withdraw 均为 POST。编辑生成新 ID，旧版失效。|
|notification-templates|POST {payload} 另含 code。/{id}/rollback 复制成新版本。只允许 {name} 和 {topic}，工作台本地文本替换和预览，公告保存最终文本与 template 版本 ID。|
|message-deliveries|GET 汇总，/{id}/failures 分批分错误聚合，/{id}/unconfirmed 限投递和发布双权限且有效重要或紧急确认公告。POST /{id}/retry 仅重排失败项。|
|message-risk-policies|GET {items,current,limits}。POST {payload,reason,due?} 传完整正整数规则。/{id}/review、rollback 均须独立复核才能生效。|
|message-statistics|GET days=1、7 或 30，北京日期起算。连接数限本实例。|
|message-audits|GET 运营操作成功记录，只含操作人、动作、对象、结果、UTC 时间。案件与证据仍走 M9。|

公告 payload 含 title、body、kind（ANNOUNCEMENT / EMERGENCY_MAINTENANCE / MAJOR_SECURITY_RISK）、priority（NORMAL / IMPORTANT / URGENT）、scope（ALL / ROLE / CIRCLE / USERS）、targets（全体留空，角色或圈子 ID，或逗号分隔用户 ID），可选 path、button、image（内置菊花或山水文件名）、ack、future（仅全体）、expires、template。通知返回可选 noticeButton、noticeImage，撤回隐藏。预览由 Vue 纯文本插值完成。

## D61 · M7 系统与业务通知

沿用 M6 的认证、路径前缀、十进制字符串 ID 及 UTC 时间格式。通知不要求启用私信。

|方法与路径|契约|
|---|---|
|GET /me/notifications|SYSTEM 子类为 ANNOUNCEMENTS、SECURITY、IDENTITY、PLATFORM。BUSINESS 子类为 KNOWLEDGE、SCIENCE、SOURCES、COMMUNITY、GOVERNANCE、TASKS。优先级 URGENT、IMPORTANT、NORMAL 依次排序，同级按最近时间和 ID 倒序。|
|GET /me/notifications/{id}、PUT /me/notifications/{id}/read|列表与详情均重查任务资格，失权或任务结束时返回 UNAVAILABLE，清除正文、链接及资源标识并给出中性提示。处置作者可见原 appealDeadline。标读不改变申诉截止时间。|
|GET /me/notifications/urgent|取本人有效、未撤回的紧急维护 EMERGENCY_MAINTENANCE 和重大安全风险 MAJOR_SECURITY_RISK，最近 10 条。已读但仍需确认的公告保留，已确认的不返回。|
|POST /me/notifications/{id}/acknowledge|请求体 `{"announcementVersionId":"901"}`，返回本人当前通知及 acknowledgedAt。首次同时标读，同版本重放返回原确认时间。无效 ID 为 400，未登录 401，非本人、隐藏、过期为 404，版本冲突、撤回、无需确认或非系统通知为 409。|

- 公告可带 requiresAck、announcementVersionId、correctionOfVersionId、acknowledgedAt。更正投递使用新行，旧确认不继承。撤回仅返回 WITHDRAWN 和中性提示。关闭弹窗、单条或批量已读均不写确认。
- 保留 REVIEW_RESULT 以及旧稿件、正式版本入口。科普 SCIENCE_SUBMITTED、REVIEW_RESULT、SCIENCE_PUBLISHED 分别代表提交、审核决定和正式发布，SCIENCE_REVIEW_RESULT 不代表 SCIENCE_RESTORED。案件跳转到本人记录，专业分配与社区待办按当前权限定位。
- 以上为接收端契约。M10 才处理运营发布与补投。

## D60 · M6 互动中心

以下路径均以 `/api/v1` 为前缀，需要登录，ID、版本及快照按十进制字符串传递。

|方法与路径|请求与返回|
|---|---|
|GET /me/notifications|status 为 ALL、READ 或 UNREAD，page 默认 1，pageSize 默认 20。category 支持 ALL、INTERACTION、SYSTEM、BUSINESS。互动 subcategory 支持 COMMENTS、REACTIONS、FOLLOWS、MENTIONS。仅 category=INTERACTION 时，列表和 read-all 还可传 subcategory=COMMENTS_MENTIONS 合并评论、回复及提及，其他分类传此组合返回 400。返回项保留原子类。分页附 snapshot，关注项 dayFollowCount 为筛选后北京时间当日人数。|
|GET /me/notifications/{id}、GET /me/notifications/unread-count|本人详情、未读卡数。预览不标读。互动按可见性返回 preview、targetState 和 relativePath。收藏聚合只给出计数，不返回 actor 或 actors。|
|PUT /me/notifications/{id}/read|提交 seenVersion 对应 eventVersion，聚合另带 seenCount 对应 activeCount。返回最新详情。按版本确认，后续新增保留未读，旧客户端空请求体兼容。|
|POST /me/notifications/read-all|传列表 snapshot，可选 category 和 subcategory。仅确认快照范围。|
|POST /me/notifications/batch-hide|ids 为 1 至 100 个本人通知 ID，仅可隐藏普通且无需确认的互动。与批量已读均返回 updatedCount 和 count。|
|GET、PUT /me/notifications/preferences|mentionScope 取 EVERYONE、FOLLOWING、MUTUAL、NOBODY。disabled 可含 COMMENTS、LIKES、BOOKMARKS、FOLLOWS、MENTIONS。返回另含 muted 资源 ID。|
|PUT、DELETE /me/notifications/mutes/{resource}|屏蔽或恢复作品提醒，返回当前偏好。|
|PUT、DELETE /comments/{comment}/like|幂等点赞或取消，返回 count、liked、canLike。评论列表字段为 likes。仅可操作公开可见的他人评论，双向拉黑禁止。|
|GET /me/mentions?q=、GET /me/mentions/{type}/{revision}|候选最多 20 项，过滤范围、拉黑和本人。后者用于作者恢复版本提及位置。|

帖子、文章、评论的写入可附 `mentions: [{userId,start,end}]`。以 LF 规范化的正文 UTF-16 下标计算，左闭右开，有序且不重叠，必须匹配所选用户的 @昵称。正文最多 10 人，评论 5 人。纯文本不触发。发布前不发通知，直接回复优先于同一接收人的提及。赞、收藏按日及目标聚合，撤销归零隐藏，同日恢复不重复提醒。

## M5 站内分享

以下路径相对 /api/v1/me，继承 M2 登录、开关、错误信封和幂等约定。ID 为正十进制字符串。仅支持 HERB、FORMULA、CONCEPT、SCIENCE、POST、CIRCLE、USER。

- GET /messages/share-targets 使用 source（ALL 默认，BOOKMARK、HISTORY、MINE）、type（缺省全部）、q（名称或标题，最多 100 字符）、page（默认 1，每页 20）。返回 Card 数组。收藏读取本人资源收藏，最近浏览读取本人资源历史及科普阅读进度。我的发布按资源所有者、科普提交者或圈子创建者过滤。没有记录的来源不返回该类型。
- GET /messages/share-recipients 使用 q（昵称，最多 100 字符）、page（默认 1）。无搜索词按最近活动列出，搜索可找到隐藏的正常会话。返回 items（Conversation 数组）、hasMore。每页扫描 20 个正常会话，再过滤当前不可发送的对象，空页仍可能有下一页。
- POST /conversations/{id}/messages 沿用 Idempotency-Key 和 clientMessageId。messageType 为 SHARE，share 只提交 targetType、targetId、可选 targetVersionId 和 note。附言沿用普通文字规范，空白视为无附言。可选同会话 replyToMessageId，不混用 contentText 或 attachmentId。仅已正常交谈且当前允许发送的双方可分享。无权发信 403，不可见目标 404，修订不符或幂等冲突 409，格式错误 400，限额 429。相同目标按类型及 ID 计同内容额度。
- Message.share 与 GET /conversations/{thread}/messages/{message}/share 的 Card 包含 targetType、targetId、targetVersionId、title、summary、cover、updated、note。始终重新解析正式版本。失效时除附言外所有字符串为空值，updated 为 false。撤回不返回卡片或附言。打开前使用 GET 复核消息可见性和目标，按类型进入原详情。科普指定当次公开修订，防止投稿者进入草稿。
- GET /messages/search 的 type 增加 SHARE 和上述七类。关键词匹配附言或实时公开标题，引用只显示通用分享标识。转发逐项复核，使用最新公开版本。无新增 WebSocket 载荷、通知正文或已读回执。

## M4 聊天体验 · D59

沿用下文身份、ID、时间、响应和操作键格式，以下省略 /api/v1/me。正文、检索词、图片与令牌均不得写日志。无权访问私有对象统一 404，参数错误 400，权限限制 403，版本、期限、配额之外的状态冲突或同键异载荷 409，频控 429。

|方法及路径|请求与结果|
|---|---|
|GET /conversations 与历史中的 conversation|新增 pinned、active。置顶优先，同组按最新活动和 ID 倒序。无私人摘要|
|PUT /conversations/{id}/pin|enabled 布尔值，返回当前值。本人最多 5 个|
|POST /conversations/{id}/clear|throughSeq 为确认的上界，返回请求序号。本人清空水位单调推进|
|DELETE /conversations/{id}|查询参数 throughSeq，仅隐藏本人列表行，再收到消息时重现|
|GET /conversations/{id}/messages|可选 aroundId 与 beforeSeq 互斥。定位页以指定的可见消息为末条，向前翻页沿用 nextBeforeSeq|
|POST /conversations/{id}/messages|Send 增加可选 replyToMessageId。IMAGE 用 attachmentId 替代正文。请求限纯文字。Message 新增 attachmentId、quote（id、status、text）、lockVersion、reeditUntil。RECALLED 不含正文、附件及引用，仅本人文字含重编期限。引用状态 ACTIVE、RECALLED 或 UNAVAILABLE|
|GET /messages/search|必填 conversationId。可传 q、from、to（上海日期，含首尾）、type（TEXT 或 IMAGE）、cursor（上页末条 seqNo）。返回至多30条可见有效 Message，倒序|
|DELETE /messages/{id}|本人隐藏单条，成功 true|
|POST /messages/{id}/recall|lockVersion。本人在发送后不足120秒时撤回，返回占位 Message。双方 DM_RECALLED 触发重查|
|GET /messages/{id}/reedit|撤回后不足300秒返回本人可见文字，其他情况 404。重发用新键|
|POST /messages/attachments|multipart 字段 file，JPG、PNG、WebP，10 MiB 内，超限 413，解码上限2500万像素。返回 attachmentId、expiresAt。24小时内本人单次绑定|
|GET /messages/attachments/{id}|当前可见且已绑定时返回图片字节，no-store、nosniff|
|POST /messages/forward|Idempotency-Key，messageIds（同会话有序1～20条）、conversationIds（1～5个）、note 可选。逐目标逐条返回 conversationId、sourceId（附言为空）、success、error。前项失败暂停该目标后续项。以相同键和清单重试，仅执行未成功项。原有每分钟30条及同内容3条限制仍适用|

个人操作仅同步本人 CONVERSATION_CHANGED。新消息和转发沿用 DM_NEW，提示不携带正文或来源。

## M3 实时与未读

以下 REST 均需 Bearer，路径前缀 /api/v1/me，仅取当前账号。仅在 tcm.messaging.enabled 开启时可用。序号、游标、版本、ID 均为十进制字符串，时间为 UTC。订阅不允许指定用户 ID。

|接口|参数和结果|
|---|---|
|POST /messages/socket-ticket|无参数。返回 ticket、expiresAt，30 秒单次使用，禁止缓存。绑定认证账号、凭据版本和登录会话族。Redis 票据服务故障返回 503，可继续 HTTP 同步|
|GET /messages/sync|cursor ≥ 0，limit 默认50，1～100。按本人序号升序返回 events、nextCursor、hasMore、snapshotVersion。事件仅含 eventId、userSeq、type、objectType、objectId、version、occurredAt。版本为本人事件顺序。越过上界或缺失区间返回 410 SYNC_EXPIRED，重新加载快照|
|GET /messages/unread-summary|同一快照返回 version、dmCount（含 requestCount）、requestCount、notificationCount、byCategory、bySubcategory（按分类嵌套）、conversations（会话 ID 到 count、firstSeq、lastSeq、muted，两端序号为当前未读集合的最小与最大序号字符串）、manualUnread（旧客户端兼容，恒为空数组）。旧通知分类为空时归 LEGACY，子类回退 kind。无未读会话省略，无未读分类省略|
|PUT /conversations/{id}/read|visibleRanges 为 1～100 个含 from、to 的闭区间，每段最多100条本人可见的对方消息。与 readThroughSeq 互斥，后者用于明确确认至指定快照上界。最近会话的单条和全部已读均提交本人摘要快照的 lastSeq，按会话幂等重试，不接受待处理请求。manualUnread=true 返回 400，不推进进度；false 仅兼容旧客户端。返回本人 version、manualUnread（恒 false）、readThroughSeq。幂等并集，旧进度不能覆盖新进度。越界400，非成员404|

WebSocket /ws/messages 仅接受允许来源、无查询参数。首个文本帧是一次性票据，成功返回 READY。客户端每30秒发 PING，回复 PONG，90秒无心跳断开。认证失败、重复票据或非法帧关闭。提示 JSON 仅有 eventId、userSeq、type，不能用提示直接推进游标。客户端首次取快照，再按序补拉，断线、重复、乱序时按本人最新授权刷新。本人阅读和设置只分发本人。拒绝只更新接收方请求，不向申请人推送拒绝事件。没有对端回执。

## M2 兼容接口

本文件只描述本期代码。M0 的[完整规划](../docs/messaging/13-接口契约与WebSocket事件.md)中其他契约未开放。现有 operations 的通知四接口不变。

## 可用性与身份

GET /api/v1/capabilities 增加布尔 directMessages，缺失或失败按关闭处理。后端仅在 tcm.messaging.enabled=true 注册下列控制器，默认关闭。开发验收使用独立 UUID 库、随机后端端口和合成账号。消息页登录后可达，关闭状态不请求私密数据。

以下省略 /api/v1/me 前缀。所有端点必须登录，主体由服务端取得。使用 ApiResponse，ID 和消息序号用十进制字符串，时间 UTC，版本为非负整数。无对外已读、送达或在线信息。M2 仅文字，按 Unicode 码点计数，规范化首尾空白和换行。所有私信正文按文本渲染。

## 会话、请求与历史

|方法与路径|输入|data|
|---|---|---|
|POST /conversations|peerId、Idempotency-Key|Conversation。按有序双方唯一键幂等获取，空会话不进入最近列表、不发请求、不扣额|
|GET /conversations|page 默认1，pageSize 默认30、最多100|Conversation 数组，按本人活动时间倒序，使用页码继续读取，摘要不返回原文|
|GET /conversations/{id}/messages|beforeSeq 可选、排他，limit 默认30、最多100|conversation、items、nextBeforeSeq、hasMore，页内序号升序|
|POST /conversations/{id}/messages|Send 和 Idempotency-Key|Message；首次陌生人文本原子创建待处理请求|
|GET /message-requests|status=PENDING 或 PROCESSED，page、pageSize 默认1和20|本人收到的 PageResult，含 id、conversationId、peer、contentText、createdAt、status、lockVersion|
|POST /message-requests/{id}/accept|lockVersion、可选 reply（Send），Idempotency-Key|conversationId、status=ACCEPTED；回复失败则接受一起回滚|
|POST /message-requests/{id}/reject|lockVersion、Idempotency-Key|conversationId、status=REJECTED，仅本人可见，不给对方发送拒绝事件|
|GET /message-settings|无|dmScope、lockVersion；无行默认为 EVERYONE、0|
|PUT /message-settings|dmScope、lockVersion|省略 options 时仅更新范围，版本冲突409，M8 扩展见下|
|GET /blocks|无|本人主动拉黑的 Peer 数组|
|PUT 或 DELETE /blocks/{peer}|无|本人方向是否生效，重复操作幂等，解除不恢复关注|

Peer 为 id、nickname、avatarUrl。Conversation 为 id、peer、action、lastMessageAt、preview。列表 OPEN 表示需打开获取当前能力。详情 action 按当前资格返回 CHAT、REQUEST、REQUEST_AGAIN、WAIT、INCOMING 或 UNAVAILABLE。WAIT 同时覆盖等待与拒绝后冷却；REQUEST_AGAIN 只提示可以重新发起一条请求。被拉黑或无接收资格统一不可发送。收件人未接受的首条只在请求面板显示，处理后不重复复制首条。

Send 为 clientMessageId、messageType=TEXT、contentText。Message 为 id、conversationId、seqNo、senderId、messageType、status、contentText、createdAt。M2 正常文字状态为 ACTIVE。HTTP 操作键为8～128位可见 ASCII，clientMessageId 独立使用8～64位 ASCII 字母数字或下划线、点、冒号、短横线，建议 UUID。会话和发送按主体与操作键校验请求摘要，发送还按发送者与客户端ID去重并比较会话和内容。处理请求按接收者、处理键和载荷摘要去重。相同请求重放仍受当前权限与个人可见性限制。

## 服务端约束

- 接收策略 EVERYONE、FOLLOWING、MUTUAL、NOBODY 作用于每次发送，包括已有会话。EVERYONE 首次联系时，对方已关注自己可直接聊，其他仅一条200字内纯文字，禁止链接与联系方式。已接受会话无需关注。普通文本上限2000字。
- 同一对用户同时首发仅保留先到的一个请求。另一方明确接受或回复才可聊天。拒绝后30天内无法再次申请，冷却到期可重新发起。每日上海自然日最多主动联系10名陌生人。跨会话滚动60秒最多30条，规范化相同内容最多3条。429 配 Retry-After 秒数。
- 拉黑原子解除双方关注、终止待处理请求、隐藏可验证来源的既有评论与回复通知。阻止私信、关注以及直接评论或回复。修订和审核放行时重新检查互动权限，限制期间不可放行。双方任一方向仍有拉黑时限制继续有效。历史保留，公开内容继续沿原可见性判断。
- 400 输入无效；401 登录失效；403 当前不可发送或不可互动；404 非本人的会话或请求；409 旧版本、幂等冲突、需先处理请求；429 限流。禁止通过错误消息泄露拉黑方向或拒绝原因。

推送与未读按上文 M3 实施。撤回、清空、置顶和附件见 M4，站内卡片见 M5。M9 的处罚和证据授权尚未接入，不据此对公众全面开放。

## M8 消息偏好与隐私（D62）

以下路径相对 /api/v1/me。需要有效登录、本人主体。私信相关接口沿用 tcm.messaging.enabled。所有 ID 为十进制字符串，时间戳 UTC。无效选项 400，非本人会话或事件 404，设置版本冲突 409。

- GET /message-settings 返回 dmScope、lockVersion、options、quietUntil 和 mutedThreads（本人静音会话 ID）。PUT /message-settings 接收 dmScope、lockVersion 和可选完整 options。省略 options 兼容 M2。reset=true 配合 lockVersion 重置私信、互动分类、提及、提醒、免打扰、快捷键、草稿保存和清理偏好，保留作品屏蔽、会话静音、黑名单和历史清空位置。写入只增本人版本并发 SETTINGS_CHANGED。
- options 中 requestAlert、toastEnabled、badgeEnabled、saveDrafts、announcementsEnabled、circlesEnabled、tasksEnabled 默认 true，previewEnabled、dmSound、noticeSound、desktopEnabled 默认 false。sendShortcut 取 ENTER（默认）或 CTRL_ENTER。retentionMode 取 OFF（默认）、D30、D90、D180 或 Y1。quietMode 取 OFF（默认）、H1、H8、H24、ALWAYS 或 DAILY。quietStart、quietEnd 为北京时间 HH:mm，默认 22:00 至 08:00，左闭右开，跨夜允许，DAILY 不可相同。定时档使用服务端 quietUntil，其余偏好保存不延长截止时间。
- PUT /conversations/{thread}/mute 接收 muted 布尔值，按目标状态幂等，返回本人静音状态。GET /messages/unread-summary 增加 settings 和 mutedThreads。数字角标开关只影响展示，不修改已读和未读事实。
- GET /messages/alerts/{event} 只接受本人的同步事件 ID，重新检查可见性，返回空对象或 title、body 及可选 urgent。仅在开启预览时允许返回当前可见未读私信的前 70 个字符。WebSocket 和增量重放不携带正文。关闭普通公告、圈子动态或工作任务提醒不删除收件箱记录。
- GET 和 PUT /notifications/preferences 共享 lockVersion，旧客户端可省略，新客户端带版本。互动类别和作品屏蔽仍沿用 M6 规则。

## M9 私信治理（D63）

均需有效登录及私信开关，以下省略 /api/v1。ID 用十进制字符串，时间 UTC，页码 page 从 1 开始，每页 20。GET 三类资源及 /{id} 详情分别按本人举报、本人处罚、办理权限投影。处罚路径的 id 是案件编号。列表不带证据。所有 POST 必须带 Idempotency-Key，除首次举报外传 lockVersion，成功返回 id、status、lockVersion。同人同键同请求重放原回执，改参或旧版本 409，无效参数 400，越权 403，非本人或不可见材料 404。

|路径|方法与输入|
|---|---|
|/me/message-reports|GET，POST conversationId、messageIds（1～20，至少一条对方发出，消息请求用 requestId 替代）、reasonCode、statement?、blockAlso 默认 false。原因 ABUSE / SPAM / FRAUD / MEDICAL_AD / ILLEGAL_TRADE / IMPERSONATION / OBSCENE / PRIVACY / OTHER|
|/me/message-reports/{id}/supplements|POST statement、messageIds?、attachmentId?，等待补证或结案后申请纠错|
|/me/message-penalties|GET，POST /{id}/appeals 或 /{id}/late-intakes，补证字段加 decisionId，按首次通知北京时间第八天零时区分|
|/messaging/governance/cases|GET，筛选 status、number、risk、subject、handler、from、until、due=true（一天内到期）|
|/messaging/governance/cases/{id}/evidence/{evidenceId}|GET，案内授权，返回来源、payload、mediaType、image（Base64）、digest 和时间。禁止缓存，成功拒绝均审计|
|/messaging/governance/cases/{id}/{action}|POST claim 认领，其余需已认领及 reason。accept 带 risk（HIGH/NORMAL/LOW），reject、duplicate、request-evidence 带 summary，duplicate 另传 duplicateId。recuse 回避，refer 转交，limit 临时限流。decide、adjust、revoke 传 summary、policy、basis，前两项另传 outcome（CLEAR/INSUFFICIENT/VIOLATION），成立传 severity 1～6，2 另传 days。approve / decline-major 重大复核，admit / decline 逾期，uphold 维持，dismiss 驳回纠错|

通知类型 DM_GOVERNANCE，IMPORTANT，使用既有通知同步事件，跳转 /messages/cases。未新增全会话读取、通用附件下载或批量导出接口。

## 私信表情 V49

沿用 /api/v1、登录身份、私信开关和标准响应。ID 使用十进制字符串。基础 Unicode Emoji 随 TEXT 正文发送，首联和接受请求时的回复仍只收 TEXT。

- POST /me/conversations/{conversationId}/messages 增加 `{"clientMessageId":"example-01","messageType":"STICKER","stickerId":"2"}`。沿用 Idempotency-Key 和可选 replyToMessageId，不可同时给正文、附件或分享。返回、历史、定位和搜索沿用 Message，增加可空 stickerId，撤回与屏蔽时为空。支持类型过滤 STICKER，引用摘要为 [表情]。按 status 优先显示撤回，再对缺失的表情显示屏蔽提示。转发重新检查包和资源，重复请求按原回执回放。
- GET /me/stickers 返回 {packs,items}，仅含包和资源同时 ON 的条目。按包排序值、包 ID、资源排序值、资源 ID 升序。包字段 id、name、sortOrder、status、version，资源另有 packId、favorite（本人 0/1）。一次返回全目录，不含文件字节。PUT /me/stickers/{id}/favorite?enabled=true 或 false 幂等设置本人收藏，返回布尔值。下架期间隐藏关联，仍可取消。
- GET /me/stickers/{id}/image 返回已上架资源。带 messageId 时必须是本人可见的有效消息且引用相同表情，允许正常下架，违规屏蔽或无权时 404。二进制响应 no-store、nosniff。
- 以下 /admin 路径要求 message:sticker:manage。GET /admin/stickers 返回全部目录，GET /admin/stickers/{id}/image 可预览。POST /admin/sticker-packs 传 name（1～48）、sortOrder（整数）、status（ON/OFF）。POST /admin/sticker-packs/{pack}/stickers 用 multipart 传 name、sortOrder、file（PNG/JPEG/WebP/GIF，沿用图片大小上限，GIF 至多 120 帧，累计不超过 2500 万像素），初始 OFF。PUT /admin/sticker-packs/{id} 或 /admin/stickers/{id} 传 name、sortOrder、status、version，资源另支持 BLOCKED。写入返回 ID。更新使用乐观锁，新增包不保证重试幂等，文件按 SHA-256 防重复。无权限 403，格式错误 400，超限 413，重复文件、版本过期、不可发送或不可新增收藏 409。资源不可替换，避免改写历史。
