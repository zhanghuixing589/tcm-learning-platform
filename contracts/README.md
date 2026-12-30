# API与服务契约基线

- [K5 古籍批量导入与关联科普书稿](book-import.md)。

- [K4 版本药材图片](herb-images.md)（草稿图片管理和受控读取）。

- [K1 结构化导入、K2 个人整理与 K3 方剂组成](knowledge-imports.md)（个人批次、药材匹配、同名方对照、组成预览与来源依据）。

- [M2 私信核心、M3 实时与未读同步、M4 聊天体验、M5 站内分享、M6 互动中心、M7 系统与业务通知、M8 消息偏好与隐私、M9 私信举报治理、M10 消息运营、系统表情](messaging.md)（私信默认关闭，登录通知独立可用）。

- [全站搜索与模块范围](search.md)

- [阅读自测与独立题库](reading-quiz.md)。原专题报名和试卷设计路由未开放。
- [Q4 场景提问、引用、运行记录、评价和保存](qa-learning.md)。

- [Q3 本人会话、停止、历史和 SSE](qa-generation.md) 已接入。/capabilities 中 qa.sessionApi=true，qa.available=true 表示页面已接入，不能据此推断模型健康。

- [Q2 检索与方剂](qa-retrieval.md)（2026-12-16）。已接入药材解析确认、方剂匹配和内部多路检索。Q3 服务见上方契约。下文早期规划与实际状态不一致时以分阶段契约为准。

## Q1 索引执行

[双路执行、代次运维、技术任务](qa-indexing.md) 已接入内部 v2 写入与读回、Java 校验、管理 API 和 /admin/jobs。原 v1 协议独立。

- [Q1 索引 v2 与 Streams 消息 v1](qa-indexing.md)（2026-12-15）已接入双路执行、校验回调、SQL 提交与代次管理。

2026-12-15第五批已实现正式向量组件与批次/封存根摘要，受控Chroma REST经固定真实镜像验证；HTTP编排/Java提交仍待接入，见[第五批记录](../docs/workflow/tasks/2026-12-15-q1-batch-five.md)。

- [Q0内部契约](qa-internal.md)（2026-12-11）：依赖探针、分层能力状态与索引/移除/检索两端类型。业务路由仍待Q1—Q3，Java公共qa仍不可用；下文早期约定按此增量区分当前实现。

- [G4 独立专题圈与观察期](community-circles.md)：独立圈/申请/成员/政策/冻结统计、POST可选归属及身份禁用联动；G5仍关闭。

- [科普投稿专业领域目录](professional-submission-catalog.md)：D41正式12类目录，与历史审核/授权读取分开，V32无自动授权。

G1固定版本举报、本人记录与治理只读待办见[举报受理契约](community-governance.md)：POST /community/reports、GET /me/community/reports及/{id}、GET /community/governance/cases及/{id}。V27保留旧未绑定举报，新报告固定版本；案件读取按当前community:case:manage，不能由旧REVIEWER或ADMIN名称推导权限。无裁决/申诉写入口，准确验收以G1任务记录为准。

## P6最终切换

当前角色模板、旧ARTICLE只读权限、本地测试账号映射与安全回退见[切换契约](role-permission-cutover.md)。P1—P5中的旧模板保留描述属于历史阶段，V26后不再作为运行权限。

## P6 核实与过渡暂停（2026-12-04）

用户确认本轮只读核实、集中待确认清单及隔离合成演练，不执行真实迁移或删除旧权限。旧ARTICLE的历史列表/详情查询保留原授权；`POST /reviews/{id}/claim` 和 `/decisions` 在原权限/本人回避校验后，对ARTICLE统一返回409 `ARTICLE_REVIEW_PAUSED`，包括已领取旧表单和批准/退回。不会修改任务、版本、结论、发布指针或审计；其他审核目标仍走各自专业门禁。新内容运营与必要专业复核流程接入前不恢复旧写入口。

来源对象的专业审核和特权展示使用服务端`access`，不以平台权限码替代对象能力。只读工具、核实草案、确认职责、人工事项与正式迁移准入集中见[P6核实清单](../docs/superpowers/plans/P6-migration-verification.md)。接口URL和DTO未改，新增过渡错误码；不将职责确认当成学习、RAG或完整治理功能已实现。

2026-12-04 结构整理仅调整 Java 包和内部租约类型：来源/科普 Controller 在各自 `api`，服务在 `application`，租约值为 `source/domain/SourceProcessing`；HTTP 路径、JSON、状态/错误和内部解析协议保持不变。完整当前路径见[来源模块](../docs/modules/source.md)、[科普模块](../docs/modules/science.md)。存储迁移 CLI 的 Java 全名同步到 `source.infrastructure.SourceStorageMigration`，仍经原脚本显式执行。

## 科普审核、发布与下架复核（P4）

当前独立目录、冻结科普任务、风险及专业范围、争议协调、显式发布/下架/复核/恢复、读下载门禁和V22—V24见[科普流程契约](science-workflow.md)。`/science`不再读取来源目录；旧来源API与路由保持。

## 独立科普资源与文件阅读基础（P3历史）

私人科普对象、修订、SCIENCE_PROCESS租约、共享固定产物与隔离进度见[科普基础契约](science-foundation.md)。不切换现有目录，不提供审核/发布接口，不复用来源业务身份或权限。

## 专业范围与来源、知识审核（P2）

新增专业资格管理、独立领域、三步归类及范围化读取/领取/决定见[专业审核契约](professional-review.md)。P2激活新专业角色knowledge:review，但每次均须有效主题及操作授权；P1的“暂未激活”仅指当时阶段。

## 角色权限基础兼容（2026-12-01，P1）

角色筛选、七角色兼容输入、停止新授旧REVIEWER及权限撤回行为见[角色权限基础契约](role-permission-foundation.md)。该条扩展下方11月27日的四角色枚举；P1的新专业角色暂不绑定knowledge:review，待P2范围门禁接入才激活目标映射。旧角色及已授权账号保持，不开放专业、科普或治理新业务。

社区前台Tag发布、版本与聚合扩展见[社区话题契约](community-topics.md)的2026-11-30前台发布章节；普通元数据API和管理权限保持第一批约定。

## 用户管理搜索与角色展示（2026-11-27）

`GET /admin/users`新增可选q（用户名或昵称包含搜索，trim，最多100字符，%/_/!按字面转义）、role（ALL/LEARNER/CONTRIBUTOR/REVIEWER/ADMIN）、status（ALL/ACTIVE/DISABLED）。缺省q空、role/status为ALL，page默认1、pageSize默认20，沿PageResult校验，旧调用兼容。列表和count共用USER_WHERE，并在只读事务中读取；角色按实际授予关系匹配，EXISTS避免多角色重复行。LEARNER仍为基础角色，选择它也包含兼任其他角色的账号。排序仍ID倒序，UserView字段、字符串ID与UTC时间不变。未知枚举、超长q或非法分页400，未登录401，无system:user:manage权限403。

2026-12-01职责调整：`GET /me/profile-summary`保留本人全部真实角色；`GET /users/{id}/profile`无论本人/他人访问，profile.roles均仅LEARNER/CONTRIBUTOR公开身份，不返回ADMIN/REVIEWER、username或permissions。此条取代11月27日本人公开接口可见内部角色的旧约定，不改变实际授权、CSRF/会话或写接口，无迁移。

私人`/me/{bookmarks|history|publications|likes|received-likes}`及`PATCH /me`由Principal取得主体，不接受目标userId；稿件详情检查归属。公开发表始终读取有效正式版本，不返回最新私人草稿。我的圈子复用`GET /community/sections?joinedOnly=true`按当前主体过滤；没有新增改密/隐私开关/个人知识库/学习API。

## 个人主页关系列表（2026-11-27）

新增已登录可读 `GET /users/{userId}/following` 与 `GET /users/{userId}/followers`；旧 `/me/following`、`/me/followers` 兼容保留。参数为 page（默认1）、pageSize（默认20）、可选 q（昵称包含搜索，最多100字，SQL通配符按字面匹配），分页校验沿 PageResult。返回既有分页结构与 Relationship：id（字符串）、nickname、bio、avatarUrl、following、followsYou。列表成员归属 userId，双向关系始终相对于当前访问者，排序沿关系创建时间及ID倒序。

未登录401，目标不存在或非ACTIVE为404，非法分页/超长搜索400；列表过滤非ACTIVE账号，不返回登录名、后台权限或私人记录。PUT/DELETE /users/{userId}/follow继续返回following/followsYou，禁止自关注、幂等计数和账号锁顺序不变。收藏、历史、点赞仍仅本人可读，无新增他人的同名接口，无迁移。

## 来源阅读第二版（2026-11-26，实施及验收中）

本轮精确字段、权限、流式内部通道、容量候选和历史兼容以[source-reading-v2](source-reading-v2.md)为准，取代下方历史EPUB上传10MB/2000项/32MB的限制与默认片段阅读流程。V11/V12已执行；整体交付状态见DEVELOPMENT_STATE，不将设计或接口存在当作链路验收。

## EPUB格式扩展（2026-11-25）

`POST /files`新增接受未加密文本EPUB（application/epub+zip），仍限制10MB、实际结构校验、SHA256去重及每上传者授权；现有路径/字段/权限/错误格式不变。拒绝无效包、加密描述、重复或越界ZIP项、超过2000项/32MB解压总量/200倍压缩比的文件；不解压到磁盘，不加载外部资源。

内部`POST /internal/v1/parse`的fileName新增.epub（大小写不敏感），输入/输出结构不变。按OPF spine顺序提取XHTML纯文本，headingPath包含书名与标题路径（最长500字符），pageLabel为“章节N · 段落M”（不是纸书页码）。忽略脚本/样式等非正文，不执行HTML；文本上限200万字符、片段1万条，图像型/无正文/加密EPUB不宣称解析成功。允许普通XHTML DOCTYPE但禁止实体及外部获取；解析失败沿现有DOCUMENT_INVALID安全错误与任务重试路径。不会自动通过来源审核或进入RAG。当前实现及验证边界见docs/workflow/tasks/2026-11-25-epub.md。

## 知识分类体系重构（2026-11-25）

类型专属目录、跨类型标签、管理权限、乐观版本、写入/筛选有效性及历史兼容按[实际分类契约](knowledge-taxonomy.md)实现。新增V10迁移，替代第二阶段独立平面知识分类的语义；知识审核、正式版本、来源与收藏规则保留。

## 第三阶段第一批接口（已实现，整体验收进行中）

角色重构P5的置顶细权限、本圈负责人及旧ARTICLE受控兼容见[社区角色权限契约](community-role-permissions.md)。G1—G6的案件/申诉/生命周期仍按原治理计划推进。

社区分区、成员、讨论、版本化评论，以及文章文献/扩容的字段、权限、并发和兼容规则按 [第一批数据库与接口详细设计](../docs/superpowers/specs/2026-11-20-stage-three-batch-one-data-api-design.md) 实现，实际验证见 [本批记录](../docs/11-第三阶段第一批实现与验收.md)。公开讨论路径为 `/posts`，分区为 `/community/sections`；原 `/me/articles` 与资源互动路径保留，文章写入统一检查版本锁、正文额度和文献。创建及显式状态命令需要 `Idempotency-Key`，草稿 PATCH 与 DELETE 按具体契约携带版本锁。

正文格式与文献绑定到版本。`GET /resources/{id}` 保留平铺正文并附加 `community` 正式版元数据，其嵌套正文为空以免重复传输长文；客户端不应为补元数据再读取一次 `/posts/{id}` 而重复计入历史。过期版本命令响应通过 `staleResult` 和可选 `resultRevision` 区分原处理结果与当前 `latestRevision`，客户端须保留未保存输入并要求核对，不能静默覆盖。

## 第二阶段接口

第二阶段来源资料、解析任务、知识版本、专业审核、知识中心、纠错与方剂比较的具体路径和字段，按 [第二阶段设计](../docs/superpowers/specs/2026-11-19-stage-two-design.md) 实现；当前验收状态见 [第二阶段实际记录](../docs/10-第二阶段实现与验收.md)。来源工作台与知识中心复用现有统一响应、身份与权限；以下表格仍含第三至七阶段的设计契约，不代表全部路由已实现。

外部前缀/api/v1；内部前缀/internal/v1，内部接口不通过Nginx公开。第一阶段已实现账户、角色资格、用户管理与健康端点；第二阶段补充来源、知识、审核与任务接口。下表同时保留其他阶段的设计契约，不能据此宣称问答、学习测验或推荐已实现。尚未生成OpenAPI文件。

第一阶段补充接口：GET /me/role-applications；GET /admin/users；PATCH /admin/users/{id}/status；PUT /admin/users/{id}/roles；GET /admin/role-applications。角色修改要求system:role:manage，其他账户管理要求system:user:manage。用户不能在该接口修改自己的角色或禁用自己；LEARNER基础角色保留。

资格申请列表补充（2026-11-27）：`GET /admin/role-applications?page=1&pageSize=20&status=ALL`新增可选status分组：ALL（默认，兼容旧调用）、PENDING（待处理）、PROCESSED（APPROVED/REJECTED/WITHDRAWN）。未知值400；system:user:manage权限不变。items与total使用同一服务端筛选条件，按id倒序分页。`GET /me/role-applications`仍仅返回本人记录；两端详情复用列表已有ApplicationView，不新增跨用户详情接口。字段含字符串id/userId/reviewerId、username、roleCode、statement、status、reviewNote、reviewedAt、createdAt；reviewerId/reviewNote/reviewedAt允许null，时间为UTC字符串，前端按上海时间展示。筛选不改变审核、自审禁止、状态冲突及授予CONTRIBUTOR规则。

Cookie：tcm_refresh，HttpOnly，SameSite=Strict，Path=/api/v1/auth。refresh/logout必须携带受信任Origin和X-CSRF-Token: 1，自定义头要求浏览器预检，配合精确Origin列表防止跨站调用。生产Cookie默认Secure。登录响应只返回短期accessToken、expiresIn和用户视图，刷新令牌仅通过Set-Cookie返回。重放旧刷新令牌撤销整个登录链，旧JWT随之失效；退出、禁用同样即时撤销。

2026-11-30 D25：GET /source-documents新增可选sourceTypes字符串，逗号分隔BOOK/PAPER/WEB/COMMUNITY/OTHER，可组合且去重，项两侧空白裁剪；缺省或空白不加类型过滤，非法类型、空项或超过100字符返回400。与q、state、approved共同作用于计数和分页前；page/pageSize、响应Page<SourceDocument>、字符串ID和时间约定不变。身份必需；approved=true仍只返回APPROVED且ACTIVE，未传时原本人/审核者范围保持。只读查询无幂等或版本冲突要求，不改变详情/阅读/下载授权。前端/science恒传approved=true，书籍为BOOK、文档为其余四类；阅读器逐次校验实际授权。

已实现Java健康：GET /actuator/health/liveness、/actuator/health/readiness，后者包含数据库检查。GET /api/v1/capabilities明确当前问答未实现。AI内部健康：GET /internal/v1/health/liveness、/health/readiness、/capabilities，请求带X-Internal-Token。

| 领域 | 主要路由 | 规则 |
|---|---|---|
| 账户 | POST /auth/register、/auth/login、/auth/refresh、/auth/logout；GET/PATCH /me | 注册分配LEARNER；刷新令牌轮换；注销撤销链 |
| 角色 | POST /me/role-applications；GET/PATCH /admin/role-applications/{id} | 仅贡献资格可申请；审核、管理员需单独授权 |
| 文件资料 | POST /files；POST/GET /source-documents；GET /source-documents/{id}/segments | 文件访问校验资料权限，禁止任意路径参数 |
| 社区话题（第一批） | GET /community/purposes；GET /community/topics及/{id}；GET/POST /admin/community/topics；PATCH /admin/community/topics/{id} | [目的/话题第一批精确契约](community-topics.md)；仅平台维护，尚未接帖子标签与聚合页 |
| 草稿版本 | POST /resources/{id}/revisions；PATCH /revisions/{id} | 仅本人DRAFT允许编辑；提交后冻结 |
| 审核 | POST /revisions/{id}/submit；GET /reviews；POST /reviews/{id}/decisions | 携带lockVersion；自审拒绝；重复决策返回原结果或409 |
| 知识 | GET /knowledge；GET /knowledge/{id}；GET /knowledge/{id}/relations | 公开请求只读取有效正式版本 |
| 方剂 | POST /formulas/parse；POST /formulas/match；POST /formulas/compare | 用户先确认解析；匹配分不是诊断或正确概率 |
| 问答 | POST/GET /qa/sessions；POST /qa/sessions/{id}/messages；GET /qa/messages/{id}/stream；POST /qa/messages/{id}/stop | 本人鉴权；消息幂等键；SSE独立终态 |
| 学习 | GET /topics；POST /topics/{id}/enrollments；GET /me/enrollments；PUT /enrollments/{id}/cards/{cardId}/completion | 目录版本固定；完成标记可重复调用 |
| 测验 | POST /assessments/{id}/attempts；PUT /attempts/{id}/answers/{itemId}；POST /attempts/{id}/submit | 仅本人IN_PROGRESS；服务端评分；重交不重复累加 |
| 错题 | GET /me/wrong-questions；POST /me/wrong-question-practices | 复习形成新作答，不覆盖旧成绩 |
| [首页推荐](home-recommendations.md) | POST /recommendations，POST /recommendation-items/{id}/exposures、clicks、feedback，DELETE feedback，GET /recommendations/history、metrics | 按登录身份生成、归因和撤销，汇总需推荐配置权限 |
| 社区 | GET/POST /posts；POST /posts/{id}/revisions；POST /me/articles；GET/POST /posts/{id}/comments | 第一批讨论直接公开、文章审核后公开；举报接口属于后续批次 |
| 共用 | PUT/DELETE /resources/{id}/bookmark；GET /me/notifications | 收藏和点赞重复请求不重复计数 |
| 运维 | GET /admin/jobs；POST /admin/jobs/{id}/retries；GET /admin/audit-logs | 只允许技术管理权限，日志脱敏 |

Python接口：POST /internal/v1/parse、/extract、/indexes/upsert、/indexes/remove、/retrieve、/generate-stream。每次调用携带短期内部凭据、traceId和明确对象版本。Java负责鉴权、MySQL状态和任务回写，Python负责输出结构化结果及检索数据写入。返回证据必须包含revisionId/segmentId、channel、metricName、rawMetric及原文，不接受模型自行编造来源ID。

第二阶段实际实现的是 /internal/v1/parse：请求 {fileName,contentBase64}，携带既有内部凭据和任务 traceId；响应 {parserName,segments:[{segmentNo,pageLabel,headingPath,body}]}。Java 保留 jobId/parseRunId/runToken 上下文并执行带租约的条件回写，浏览器不能直接调用内部接口或传递文件系统路径。其余 Python 提取、索引、检索和生成接口仍为后续设计，索引任务当前明确显示等待第四阶段服务。

错误分类：VALIDATION_ERROR→400、UNAUTHENTICATED→401、FORBIDDEN→403、NOT_FOUND→404、STATE_CONFLICT→409、RATE_LIMITED→429、UPSTREAM_UNAVAILABLE→503。内部堆栈不返回浏览器。

异步任务领取和回写：领取生成runToken；回写携带jobId、runToken及artifactGeneration。Java以WHERE id=? AND run_token=? AND status='RUNNING'更新，受影响行数0表示过期回写，不能覆盖新执行结果。
# G2补充

[普通裁决、通知与申诉](community-governance-workflow.md)扩展G1能力、状态、输入与隐私投影；原G1受理契约保留其阶段范围描述，当前运行能力以联合验收记录为准。

- [社区风险分流](community-risk.md)：G3不可变政策、候选、私有记录、普通处理与显式重查；专业最终放行关闭。
