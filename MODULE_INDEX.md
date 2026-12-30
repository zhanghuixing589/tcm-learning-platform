# 模块索引

## K5 古籍导入与审核

- 实书专项 scripts/test-real-books.ps1 → BookImportBrowserTest → frontend/e2e/book-import-live.cjs。解析 ai-service/app/processing.py 的 EPUB 纯图单元，回归 ai-service/tests/test_processing.py。见[实书验收记录](docs/workflow/tasks/2026-12-30-k5-real-books.md)。

- /contribute/sources/books → knowledge/{WorkbenchView,BookImportView,SourceWizardView,SourceOverviewView} → stageApi、readerApi、SourceImportService、原来源审核。关联入口 ScienceEditorView → scienceApi.fromSource → ScienceController、ScienceService.fromSource、ScienceRepository。V54 science_resources.origin_source_id、origin_request_key 关联 source_documents，共用 file_objects。测试 BookImportView.test、ScienceBookOrigin.test、ScienceResourceIntegrationTest、BookImportBrowserTest、frontend/e2e/book-import-live.cjs。[来源](docs/modules/source.md) · [科普](docs/modules/science.md) · [契约](contracts/book-import.md)。

## K4 药材图片

- knowledge/KnowledgeEditorView、KnowledgeRead、KnowledgeCatalogCard、account/HomeKnowledgeCover → HerbGallery、HerbPhoto、herbPhotos.ts → HerbImageController、HerbImages、KnowledgeService。V53 herb_images、herb_revision_images。测试 KnowledgeWorkflowIntegrationTest、HerbPhoto.test.ts、frontend/e2e/herb-images.spec.ts。真实联调 HerbImageBrowserTest → frontend/e2e/herb-images-live.cjs（TCM_HERB_BROWSER=1，隔离库）。[知识模块](docs/modules/knowledge.md) · [接口](contracts/herb-images.md)。

## K3 方剂组成与来源依据（2026-12-29）

- 前端 knowledge/{KnowledgeEditorView,KnowledgeDraftForm,FormulaCompositionEditor,EvidenceEditor,FactsEditor}.vue、importBatches.ts。后端 KnowledgeImportController → KnowledgeImports → FormulaComposition / HerbMatches。读取本人 knowledge_import_rows 和有效公开药材，沿用 KnowledgeService、SourceEvidence、formula_ingredients、revision_evidence 保存。回归 KnowledgeWorkflowIntegrationTest、FormulaCompositionEditor.test.ts、KnowledgeImportBrowserTest、e2e/knowledge-imports.spec.ts、knowledge-import-live.cjs。[接口](contracts/knowledge-imports.md) · [知识模块](docs/modules/knowledge.md)。

## K2 药材与同名方整理（2026-12-29）

- 复用 K1 路由和授权。前端 knowledge/ImportResolution.vue；后端 knowledge/application/HerbMatches 和 KnowledgeImports，V52 扩展 knowledge_import_rows。依赖 knowledge_revision_names、knowledge_revision_aliases、content_resources、content_revisions、sys_users、revision_evidence、source_documents 的当前可见性。新增 KnowledgeImportMigrationTest，授权与状态回归沿用 KnowledgeWorkflowIntegrationTest，浏览器沿用 K1 入口。见[导入契约](contracts/knowledge-imports.md)。

## K1 结构化导入（2026-12-29）

- [知识模块](docs/modules/knowledge.md) · [契约](contracts/knowledge-imports.md)。前端 knowledge/ImportBatchesView.vue、importBatches.ts、WorkbenchView.vue，/contribute/imports。后端 knowledge/api/KnowledgeImportController、application/{ImportFile,KnowledgeImports} → KnowledgeService.create。V51 knowledge_import_batches、knowledge_import_rows。测试 KnowledgeWorkflowIntegrationTest、KnowledgeImportBrowserTest、frontend/e2e/knowledge-imports.spec.ts 和 knowledge-import-live.cjs。

## 消息设置（2026-12-24）

DirectInbox → DirectSettings 复用 MessageNav、notices.css。验证入口 DirectView.test.ts 与 frontend/e2e/messaging-m2.cjs 的 M8 preferences。

## 举报与处罚界面（2026-12-24）

MessageNav.vue 由 DirectInbox、NotificationsView、CasesPanel 共用，后两者共用 notices.css。验证入口 DirectView.test.ts、Notifications.test.ts 和 CasesPanel.test.ts。

## 通知分类（2026-12-24）

NotificationsView → notificationApi.list / readAll → InboxCommands → JdbcNotificationInbox.filter。组合筛选见 contracts/messaging.md、Notifications.test.ts 和 GovernanceNotificationIntegrationTest。

## 陌生人消息（2026-12-24）

最近会话 DirectInbox → /messages/requests → DirectRequests → DirectThread，复用 directApi.requests / decide 与 ReportDialog。见[消息模块](docs/modules/messaging.md)、DirectView.test.ts 和 frontend/e2e/messaging-m2.cjs。

## 私信会话与阅读（2026-12-24）

[模块](docs/modules/messaging.md) · [契约](contracts/messaging.md)。UnreadService.summary / mark → directApi.ts、DirectInbox.vue、DirectThread.vue。右键菜单复用 ReportDialog，右侧抽屉复用会话命令。测试 DirectMessageIntegrationTest、DirectMessageBrowserTest。

## M11 消息综合验收

[验收记录](docs/workflow/tasks/2026-12-24-messaging-m11.md) · [模块](docs/modules/messaging.md)。T19 由 DirectMessageBrowserTest 驱动 frontend/e2e/messaging-m2.cjs，T20 由 MessageOperationsIntegrationTest.mixedTrafficAndRecovery 在专用 QA 库执行，Redis 故障见 MessageRelayTest。开关与复现步骤见验收记录。

## M10 消息运营

[模块](docs/modules/messaging.md) · [接口](contracts/messaging.md) · [验收](docs/workflow/tasks/2026-12-23-messaging-m10.md)。V48 message_ops_versions、message_delivery_targets、message_ops_audit。messaging/api/MessageOperationsController → application/{MessageOperations,MessageOperationsQuery,AnnouncementDelivery}。依赖身份角色、圈子成员、私信配额、通知及确认。前端 modules/messaging/{MessageOperations.vue,operations.ts}。测试 MessageOperationsIntegrationTest、MessagingMigrationTest、DirectMessageIntegrationTest、DirectMessageBrowserTest。

## M8 消息偏好与隐私

[模块](docs/modules/messaging.md) · [接口](contracts/messaging.md) · [记录](docs/workflow/tasks/2026-12-23-messaging-m8.md)。V46 扩展 user_message_settings。DirectMessageController → MessagePreferences、MessageAlerts、UnreadService，Interactions 共用版本，HistoryRetention → dm_participants。前端 DirectSettings、DirectThread、MessageToasts、alerts.ts、NotificationBell、PortalLayout。沿用 messaging 全层策略，覆盖 DirectMessageIntegrationTest、MessagingMigrationTest、DirectMessageBrowserTest、DirectView.test.ts、alerts.test.ts。

## 消息中心 M7（2026-12-22）

- [模块](docs/modules/messaging.md) · [接口](contracts/messaging.md) · [验收](docs/workflow/tasks/2026-12-22-messaging-m7.md)。身份、专业授权、知识、科普、来源、社区 → user_notifications → JdbcNotificationInbox / BusinessNotices → NotificationsView / NoticeCard / UrgentNotice。
- V45 增加公告版本及撤回字段、notification_acknowledgements。NotificationController 和 InboxCommands 增加紧急列表与本人确认。重点回归 GovernanceNotificationIntegrationTest、CommunityDecisionIntegrationTest、ScienceReviewIntegrationTest、MessagingMigrationTest、Notifications.test.ts、DirectMessageBrowserTest。

## 消息中心 M6（2026-12-22）

- [互动中心](docs/modules/messaging.md) · [接口](contracts/messaging.md) · [验收](docs/workflow/tasks/2026-12-22-messaging-m6.md)。社区发布、审核和个人中心互动 → Mentions / InteractionEvents → JdbcNotificationInbox / InboxCommands → NotificationBell / NotificationsView。
- V44 新增 notification_events、notification_aggregates、notification_aggregate_items、community_comment_likes、content_mention_revisions、content_mentions、notification_mutes。回归入口为 CommunityWorkflowIntegrationTest、CommunityRiskReviewIntegrationTest、CommunityConcurrencyTest、Notifications.test.ts、mentions.test.ts 和 DirectMessageBrowserTest。

## 消息中心 M5（2026-12-22）

MessageOutbox.claim 领取事务隔离级别调整，复查 MessageRelayTest 和 DirectMessageIntegrationTest。

[站内分享](docs/modules/messaging.md) · [接口](contracts/messaging.md) · [验收](docs/workflow/tasks/2026-12-22-messaging-m5.md)。messaging/infrastructure/ShareCatalog 读取 content、knowledge、source、science、community、identity、account 公开数据和本人记录，DirectMessages 复用 V39 dm_message_shares。前端 messaging/{SharePicker,SharePreview,DirectThread,directApi}，入口 KnowledgeDetailView、ScienceOverviewView、CommunityReader、CircleDetailView、PublicProfileView。沿用 DirectMessageIntegrationTest、DirectView.test.ts、DirectMessageBrowserTest 和 messaging-m2.cjs。messaging 与契约仍选全模块回归。

## D59 消息中心 M4（2026-12-21）

[模块说明](docs/modules/messaging.md) · [接口](contracts/messaging.md) · [实施与验收](docs/workflow/tasks/2026-12-21-messaging-m4.md)。J/messaging/api/DirectMessageController、application/{DirectMessageTypes,DirectMessageService,ChatActions,ChatImages,ChatExpiry}、infrastructure/{DirectConversations,DirectMessages}。V43 扩展 dm_attachments、dm_messages、dm_command_receipts。F/modules/messaging/{DirectThread,DirectInbox,ChatImage,ChatForward,ChatText}.vue、directApi.ts、drafts.ts、messages.css。测试沿用 DirectMessageIntegrationTest、DirectMessageBrowserTest、MessagingMigrationTest、DirectView.test.ts 和 e2e/messaging-m2.cjs。

## D58 消息中心 M3（2026-12-19）

messaging/api/MessageSyncController → application/MessageSync、UnreadService；infrastructure/MessageSockets、MessageRelay、MessageOutbox；identity/infrastructure/SecurityConfiguration。V42 message_sync_events、message_outbox_events 和通知触发器，复用 user_message_settings.sync_head 与 dm_participants 阅读区间。前端 PortalLayout、NotificationBell、NotificationsView、messaging/realtime.ts、directApi、DirectInbox、DirectThread、DirectRequests、DirectSettings、vite.config.ts。测试 DirectMessageIntegrationTest、DirectMessageBrowserTest、MessageRelayTest、realtime.test.ts、frontend/e2e/messaging-*.cjs、scripts/test-messaging-redis.py。见[模块](docs/modules/messaging.md)、[契约](contracts/messaging.md)、[验收](docs/workflow/tasks/2026-12-19-messaging-m3.md)。

## D57 消息中心 M2（2026-12-19）

messaging/api/DirectMessageController → application/DirectMessageService、DirectMessageTypes，domain/DirectText，infrastructure/DirectAccounts、DirectConversations、DirectMessages、BlockRelations。V40 请求决策及限流索引、V41 dm_command_receipts 操作回执。跨模块 operations/CapabilitiesController、PersonalCenterService.follow、CommunityCommentService 创建与修订、CommunityCommentRepository.notifyFirstPublication、CommunityRiskLocks.interactionAllowed、CommunityRiskReadService。frontend/src/modules/messaging/DirectView → DirectInbox、DirectThread、DirectRequests、DirectSettings、availability、directApi；PortalLayout、PublicProfileView、AccountPreferences、router/index。测试 DirectMessageIntegrationTest、CommunityWorkflowIntegrationTest、CommunityRiskReviewIntegrationTest、DirectView.test.ts、DirectMessageBrowserTest → frontend/e2e/messaging-m2.cjs。见[模块](docs/modules/messaging.md)、[契约](contracts/messaging.md)、[记录](docs/workflow/tasks/2026-12-19-messaging-m2.md)。

## D56 消息中心（M1 基础）

后端 messaging/{application/NotificationInbox,infrastructure/JdbcNotificationInbox,domain/NotificationPath,domain/ConversationPair}，operations/NotificationService 委托收件箱。V38/V39 新增设置及私信核心共9表、扩展 user_notifications、登记12项权限。MessagingMigrationTest、GovernanceNotificationIntegrationTest；脚本模块 messaging。见[模块入口](docs/modules/messaging.md)和[M1记录](docs/workflow/tasks/2026-12-19-messaging-m1.md)。尚无私信业务入口。

### M0 设计基线

[消息中心设计总览](docs/messaging/00-消息中心设计总览.md) · [阶段计划](docs/messaging/16-分阶段开发计划.md) · [验收矩阵](docs/messaging/17-测试方案与验收标准.md)。现状查 operations 的 NotificationController/Service/Repository、frontend/src/app/{PortalLayout,NotificationBell}.vue、modules/account/{NotificationsView,PublicProfileView}.vue 与 notificationApi.ts。目标 messaging 的[表](docs/messaging/11-数据库设计与数据字典.md)、[接口](docs/messaging/13-接口契约与WebSocket事件.md)仅为设计，测试选择和运行契约未变。

## 全站搜索（D55，2026-12-18）
前端 app/PortalLayout.vue、modules/search/{SearchView.vue,search.ts}、router/index.ts。后端 content/api/SearchController、content/application/SearchService，GET /api/v1/search。只读依赖知识版本与标签、来源、科普目录、社区治理、公开用户。参见 docs/modules/content.md 和 contracts/search.md。回归入口 PersonalCenterIntegrationTest、CommunityDecisionIntegrationTest、PortalLayout.test.ts、SearchView.test.ts。

## 阅读视图（2026-12-18）

ScienceOverviewView → science-reading.css、ReaderOutline、ReaderPdf 可选适应宽度、useScienceProgress；社区 CommunityReader 的 ARTICLE 分支 → article-reading.css。定向测试和浏览器验收见[阅读记录](docs/workflow/tasks/2026-12-18-reading.md)。

## P2 贡献与审核（2026-12-18）

SourceReaderView、KnowledgeDraftForm、KnowledgeEditorView → stageApi.saveDraft / revisionAction；ProfessionalClassification → ReviewView 刷新任务后 claim；content/ReviewService → REVIEW_RESULT → notificationApi / NotificationsView。测试入口 KnowledgeEditorView、ProfessionalClassification、ReviewView、Notifications、KnowledgeWorkflowIntegrationTest、source-reading.spec.ts。见[验收记录](docs/workflow/tasks/2026-12-18-p2.md)。

## P1 入口和导航（2026-12-18）

PortalLayout / KnowledgeListView 控制搜索范围，AccountContent 分流详情，AccountView 负责个人事务和已保存回答，QaView 识别 /qa?view=saved，KnowledgeEvidence 先查 readerApi.evidencePreview，ScienceContributionsView 链接贡献资格。测试见同名视图用例及[隔离记录](docs/workflow/tasks/2026-12-18-p1.md)。

## P0 续读、互动通知和注册回跳（2026-12-18）

- 科普 → 首页 / 目录 / 个人历史：ScienceController、ScienceReader、ScienceVisibility、V37 science_reading_progress.updated_at，GET /science/reading-history，前端 knowledge/{recentReading,useScienceProgress,ScienceHistory,ScienceOverviewView}。测试 ScienceResourceIntegrationTest、ScienceMigrationTest、ScienceWorkflow.test、useScienceProgress.test。见 [科普契约](contracts/science-foundation.md)。
- 社区 → 消息：CommunityCommentRepository、CommunityRiskReviewService、NotificationRepository、CommunityCommentService.position、CommentThread，GET /posts/{resourceId}/comments/{commentId}/position。测试 CommunityWorkflowIntegrationTest，见 [通知契约](contracts/community-governance-workflow.md)。
- 身份与文章：PortalLayout、AuthView 共用 router/access.authTarget；ArticleEditorView、ComposeGuide、ComposeNavigation 及工作台、分区、话题展示文章审核暂停。身份回归见 access.test、ArticleEditorView.test。

## Q4 用户问答（2026-12-16）

- /qa 由 router、PortalLayout、HomeView、KnowledgeDetailView 接入。frontend/src/modules/qa 下 QaView、AnswerDetails、FormulaPanel、qa.css、sessions.ts、formulas.ts。
- Java qa/api/QaController、application/{QaSessions,QaGeneration,FormulaRecognition} 和 operations/CapabilitiesController。沿用 qa_sessions、qa_messages、qa_runs、qa_retrieval_hits、qa_citations、qa_feedback、qa_saved_answers。依赖知识发布、来源授权及 /sources/:id/read 的固定阅读版。
- [接口](contracts/qa-learning.md) · [问答模块](docs/modules/qa.md) · [验证记录](docs/workflow/tasks/2026-12-16-q4.md)。QaGenerationIntegrationTest、QaHttpIntegrationTest、QaBrowserAcceptanceTest、QaView.test.ts、e2e/q4-qa.spec.ts 和 q4-live.cjs。

## Q3 会话和生成（2026-12-16）

- Java qa/api/QaController、application/{QaSessions,QaGeneration}、infrastructure/GenerationClient。本人 sessions、messages、stream、stop、archive 和详情。依赖 qa:ask、RagEligibility、IndexReadFence、RetrievalService 及 V1/V34 问答表。
- Python app/generation_api、providers/generation_stream、main、dependency_probe。前端 src/modules/qa/sessions.ts。能力声明 operations/CapabilitiesController。
- Qa{Sessions,Generation,Http}IntegrationTest、test_generation_{stream,api}.py、sessions.test.ts。[契约](contracts/qa-generation.md) · [模块](docs/modules/qa.md) · [执行记录](docs/workflow/tasks/2026-12-16-q3-generation.md)。

## Q2 检索与方剂（2026-12-16）

- [问答](docs/modules/qa.md) · [知识](docs/modules/knowledge.md) · [契约](contracts/qa-retrieval.md) · [执行记录](docs/workflow/tasks/2026-12-16-q2-retrieval.md)。Java qa/application/{RetrievalService,FormulaRecognition}、qa/infrastructure/RetrievalClient、qa/api/FormulaRecognitionController。Python app/retrieval、app/indexes/{vector_projection,chroma_http}。前端 src/modules/qa/formulas.ts。
- 依赖 qa:ask、RagEligibility、IndexReadFence、rag_index_head/generations/targets/artifacts/snapshots、knowledge_revision_names/aliases、formula_ingredients 和阅读版证据，无新表。POST /api/v1/qa/formulas/{parse,match}，内部 POST /internal/v1/retrieve。
- Java {FormulaRecognition,Retrieval,IndexRealPipeline}IntegrationTest，Python tests/test_{retrieval,graph_projection}.py，前端 formulas.test.ts。共享发布链测试策略覆盖以上消费者。

## Q1 双路索引与运维（2026-12-16）

- AI/app/indexes/{graph_projection,vector_projection,executor}.py、index_api.py、index_execution.py 负责双库写入、实际读回、按物理键删除。Java qa/application/{IndexWork,IndexCommitService,IndexReadFence,IndexGenerationService,IndexJobsAdmin}、qa/infrastructure/{IndexClient,IndexMaintenance,IndexSummaryCache} 和 qa/api/IndexGenerationController 使用 V34—V36 账本、async_jobs、sys_audit_logs。SourceJobs 委派技术任务展示与重试。
- [问答模块](docs/modules/qa.md) · [执行契约](contracts/qa-indexing.md) · [后续任务记录](docs/workflow/tasks/2026-12-15-q1-completion.md)。专项入口 Index{Commit,Generation,JobsAdmin,SummaryCache,RedisConnections,RealPipeline}IntegrationTest、test_graph_projection.py、scripts/run_q1_pipeline.py、frontend/src/modules/knowledge/JobsView.test.ts 及 e2e/q1-jobs.spec.ts。

## Q1第五批向量组件（2026-12-15，组件验收完成）

AI/app/indexes/vector_projection.py实现generation集合/attempt隔离、单条嵌入、持久批次回执、完整分页seal与精确remove；chroma_http.py扩受控REST。tests/test_vector_projection.py及scripts/run_q1_vector_acceptance.py提供合成向量＋固定真实Chroma的独立UUID验收，scripts/tests/test_qa_vector_runner.py守卫清理归属；Test-Policy已纳入工具选择。HTTP仍503，正式worker/Java提交尚未安装。见[第五批记录](docs/workflow/tasks/2026-12-15-q1-batch-five.md)，计划36/66。

## Q1第四批入口（2026-12-15，组件验收完成）

J/qa/application/{IndexJobs,IndexLeaseValidation}负责定向执行租约/硬期限/重试/到期恢复及活任务校验；J/qa/infrastructure/{IndexStreamConsumer,IndexScheduler,IndexWorkerConfiguration,IndexInternalAuthenticationFilter}提供双流消费/PEL/容量隔离/双身份前置认证。Lua唯一源码在backend/src/main/resources/redis/trim-index-stream.lua。默认关闭；只有正式IndexScheduler.Work执行器存在才启动自动消费，目前未安装此执行器。

Java新增POST /internal/v1/index-jobs/{id}/validate；AI app/{index_api,index_execution}安装只读config及受鉴权/限流保护的upsert/seal/remove入口，后者校验活任务后明确503 INDEX_EXECUTOR_NOT_INSTALLED。测试J/qa/{IndexJobLeaseIntegrationTest,IndexInternalApiIntegrationTest,IndexStreamsIntegrationTest,IndexSchedulerTest}及AI/tests/test_index_{api,execution}.py；真实组件经run_q1_dispatch_acceptance.py与UUID MySQL/Redis执行。见[第四批](docs/workflow/tasks/2026-12-14-q1-batch-four.md)。以下各批段落保留历史时点。

## Q1第三批入口（2026-12-14，本批验收完成）

J/qa/application/{IndexManifestService,IndexTargetService,IndexEvents,IndexLegacyJobs}负责固定证据/事实、候选重核、业务SQL事件与历史规范化；J/qa/infrastructure/IndexIntentMaintenance为可选独立SQL维护。ReviewService、KnowledgeProposals/KnowledgeService、SourceRights/SourceService、IdentityService接事务意图；复用V35/V36，不增加HTTP路由或执行worker。J/qa/{IndexSnapshotIntegrationTest,IndexPublicationIntegrationTest,IndexInvalidationIntegrationTest,IndexLegacyJobsIntegrationTest}及原共享链由Test-Policy选择，必须经UUID包装器。范围与证据见[第三批](docs/workflow/tasks/2026-12-14-q1-batch-three.md)。

## Q1第二批契约/执行账本/运输（2026-12-13，验收进行中）

J/qa/domain/{IndexManifest,IndexExecutionContracts}与ai-service/app/{index_manifest,index_contracts}.py、contracts/qa-indexing.md及fixtures/qa-index-v2定义严格v2与Streams消息。J/qa/infrastructure/{IndexRepository,IndexOutbox,IndexDispatchRepository,IndexDispatchRelay,IndexStreamPublisher,IndexDispatchScheduler}提供SQL账本、事务意图及独立可选relay，V35追加七表/执行列。无索引HTTP路由或消费者，发布/失效业务入口仍待任务3/4。

测试：J/qa/{IndexManifestTest,IndexExecutionContractTest,IndexExecutionMigrationTest,IndexDispatchIntegrationTest,IndexDispatchSchedulerTest}，ai-service/tests/test_index_contracts.py，scripts/tests/test_qa_dispatch_runner.py。真实投递故障必须经scripts/run_q1_dispatch_acceptance.py，自动创建UUID Redis项目与MySQL库；默认INDEX_JOBS_ENABLED=false，不重启主站。证据与边界见[第二批记录](docs/workflow/tasks/2026-12-13-q1-batch-two.md)。

Windows文件共享冲突的迁移补验入口：scripts/run_q1_migration_acceptance.py及scripts/tests/test_qa_migration_runner.py。只接受明确MigrationTest#method，固定同版MySQL8.0.42独立Linux容器，使用原编译测试与迁移资源、私有工作目录/POM，保留本机数据源状态，核对主库指纹并清理自有卷；此工具不修复或掩盖原生Windows占用根因。

## Q1第一批Redis连接层（2026-12-11实现，12-13基础验收完成）

实际新增J/qa/infrastructure/{IndexRedisProperties,IndexRedisConfiguration,IndexRedisStatus}，TcmPlatformApplication明确排除默认Redis/Repository/全局健康自动配置；Boot BOM管理Redis starter。infra/redis/{cache,streams}.conf与compose qa-redis双实例，scripts/dev_redis.py管理本地认证服务，Import-DevEnvironment白名单导入runtime/index-redis.env（不导入probe账户）。

J/qa/{IndexRedisConfigurationTest,IndexRedisConnectionsIntegrationTest,RedisApplicationAvailabilityIntegrationTest}；scripts/tests/test_qa_redis_infrastructure.py及workflow环境/选择规则自检。真实Redis用TCM_Q1_REDIS_TESTS=1显式选择，重启故障只在UUID临时项目；全Spring启动测试必须经test-qa-isolated包装器。当前只实现基础连接，outbox/Streams消费者/业务缓存/worker仍未实现，准确结果见[本批记录](docs/workflow/tasks/2026-12-11-q1-batch-one-redis.md)。

## Q1设计入口（2026-12-11，尚未实施）

[具体设计](docs/superpowers/specs/2026-12-11-q1-index-execution-design.md)、[12项实施任务](docs/superpowers/plans/2026-12-11-q1-index-execution.md)、[设计核验记录](docs/workflow/tasks/2026-12-11-core-mainline-q1.md)。新增Redis缓存与Streams：MySQL jobs/dispatch保持权威，发布/消费者/PEL恢复和版本缓存独立；B01—B20覆盖原双store/租约/CAS及Redis故障。拟增七表/扩列、Redis客户端/基础设施/测试均未创建；当前实际模块路径与Test-Policy不改。

## Q0基础入口（2026-12-11）

J/qa/domain/{RagContracts,IndexArtifactPolicy}；knowledge/application/RagEligibility、domain/RagEvidenceSnapshot、infrastructure/RagEvidenceRepository；V34 rag_index_generations/head/artifacts与qa精确锚点。AI/qa_contracts、providers、indexes/{chroma_http,chroma_store,graph_store}、dependency_probe/probe_api。契约[Q0](contracts/qa-internal.md)，模块[qa](docs/modules/qa.md)，[V34](docs/database/2026-12-11-q0-rag-foundation.md)。

J/RagContractTest、IndexArtifactPolicyTest、RagEligibilityIntegrationTest、RagFoundationMigrationTest；AI新增五组Q0测试和既有健康/解析消费者；scripts/qa_isolation、test-qa-isolated、probe_qa、probe-qa及工具策略单测。Test-Policy扩展严格资格共享消费者及qaTools实际执行；保留Q1—Q4未实施缺口，不以Q0基础代表问答可用。实际验收见[Q0记录](docs/workflow/tasks/2026-12-11-core-mainline-q0.md)。

> 2026-12-11，D43：当前开发入口转到qa检索与问答，按Q0—Q4后接学习、推荐；G5/G6及专业治理增强延后。见[Q0接续记录](docs/workflow/tasks/2026-12-11-core-mainline-q0.md)，当前业务仍待实现。

Q0细化入口（2026-12-11，仅设计）：[具体设计](docs/superpowers/specs/2026-12-11-q0-foundation-design.md)、[实施计划](docs/superpowers/plans/2026-12-11-q0-foundation.md)。覆盖契约、严格RAG资格、兼容数据基础与真实依赖核验；文中的新表/类/路由/测试为计划创建，未增加实际模块入口或改变测试选择。

## G4 独立专题圈（D42，2026-12-11已验收）

V33追加community_circles、community_circle_policies/head、community_circle_applications/members/evaluations/events共7表与POST.circle_id/圈内置顶。community/api/CommunityCircleController，application/CommunityCircle{Service,Applications,Policies,Evaluation,Pins}，domain/CommunityCirclePolicy，infrastructure/CommunityCircle{Repository,Scheduler}。消费者：Post/CommentService、RiskLocks、CaseLocks、ReportService、SectionRepository.removeDisabledAccount及identity禁用事务。锁序为账号、圈、目的分区、资源/评论。

前端community/circleApi、Circle{DirectoryView,DetailView,ApplyView,ApplicationsView,PolicyView,Select}、circles.css，account/AccountTopicCircles；/community/circles、/account/community/circle-applications、/community/governance/circle-applications、/admin/community/circle-policies。PostFeed/DiscussionEditor/useDiscussionDraft/CommunityReader/PostCard消费circleId与circle引用。

契约[专题圈](contracts/community-circles.md)。J/CommunityCircleIntegrationTest、CommunityCircleMigrationTest，F/Circles.test、useDiscussionDraft、AccountCircles及社区消费者；frontend/e2e/community-circles.spec.ts与seed-g4-isolated.py仅在独立UUID浏览器库验收，不向主站写合成资料。共享资源策略包含两个后端专项。G5交接、恢复、静默归档、合并及专业最终处理仍关闭；准确验证见[G4任务](docs/workflow/tasks/2026-12-07-governance-g4.md)。

## D41 科普投稿专业领域目录（2026-12-06实现，2026-12-07验收完成）

V32__professional_submission_catalog.sql；ProfessionalAuthorizationService.submissionDomains、ProfessionalAuthorizationController.GET /professional/submission-domains；frontend/knowledge/professionalApi.submissionDomains、ScienceEditorView、ScienceSubmissionDomains.test。独立12类正式中文目录，原完整领域/历史授权保留。ProfessionalAuthorizationIntegrationTest与RolePermissionMigrationTest覆盖无自动授权和V31升级，ScienceWorkflow和新组件测试覆盖旧修订/元数据。identity、契约及迁移的现有保守选择已覆盖，无新测试策略入口。见[契约](contracts/professional-submission-catalog.md)。

## G3 风险分流（2026-12-06，D40核心已验收）

社区 domain/CommunityRisk{Policy,Evaluator}；application/CommunityRisk{Policy,Submission,Read,Review}Service、CommunityRiskLocks；infrastructure/CommunityRisk{PolicyRepository,Repository}；api/CommunityRisk{PolicyController,Controller}。提交消费者：CommunityPostService/CommentService/ArticleService；可见性消费者：PostRepository/CommentRepository与PublishedResourceAccess。V29五表、V30 public_floor、V31资源候选指针。前端community/{riskApi,useRiskCommand,RiskListView,RiskDetailView,GovernancePolicyView,riskSubmission}及作者/治理/ADMIN路由，编辑器/评论接真实暂存状态。契约[风险分流](contracts/community-risk.md)，测试CommunityRiskEvaluator/Migration/PolicyIntegration/SubmissionIntegration/ReviewIntegration/Concurrency及RiskPages/RiskPolicy；共享资源测试链保留这些入口。专业最终放行、ARTICLE新审核与G4—G6仍关闭。详细状态见DEVELOPMENT_STATE。


## G1固定版本举报与案件受理（2026-12-05，已实现并验收）

V27新增community_governance_cases/community_report_events及community_reports版本/案件绑定，旧记录LEGACY_UNBOUND保留。community/api/{CommunityReportController,CommunityGovernanceController,CommunityReportDtos}、application/{CommunityReportService,CommunityGovernanceService}、infrastructure/CommunityGovernanceRepository；复用账号→分区→资源→评论锁与CommunityWriteGuard。前端community/{ReportDialog,MyReportsView,governanceApi,useGovernancePage}、governance/{CasesView,CaseView}接入正文/评论、工作空间及/account/reports、/community/governance/cases。契约见[举报受理](contracts/community-governance.md)，测试CommunityReportIntegration/Migration/Concurrency及ReportDialog/GovernancePages/CommunityReader；共享后端策略补齐三个专项，社区仍保守全层。无裁决/申诉写入口，当前进度/验证见[执行记录](docs/workflow/tasks/2026-12-05-governance-g1.md)。

## 后续软件交付规划入口（2026-12-05，仅计划）

[后续开发与软件交付计划书](docs/12-后续开发与软件交付计划书.md)按2027-01-17软件截止安排治理核心、真实检索问答、学习测验、推荐及集成恢复；[G1新版实施准备](docs/superpowers/plans/2026-12-05-governance-g1.md)更新V26/当前路径与固定版本举报验收。仅文档提案，未新增模块/表/API/测试或修改选择策略，不替代原业务决策；未确认建圈/旧ARTICLE/专业增强保持各自边界。

## P6最终角色切换入口（2026-12-04）

V26__retire_legacy_role_permissions.sql、ReviewService/CommunityArticleService的community:article:history、ProfessionalAuthorizationService专业身份门禁；前端AdminLayout/PortalLayout/router及资格入口同步。显式本地账号计划/apply/rollback为scripts/role_permission_cutover.py，真实MySQL工具回归在scripts/tests/test_role_permission_cutover.py（P6_MYSQL_TESTS=1），追加迁移回归RolePermissionMigrationTest。Test-Policy将该工具归入permissionAudit与workflow；身份/迁移/契约保守全层覆盖。[契约](contracts/role-permission-cutover.md)，[本轮记录](docs/workflow/tasks/2026-12-04-role-permission-p6-cutover.md)。其余P0—P5段落保留历史阶段状态。

## P6核实与旧ARTICLE过渡（2026-12-04）

[唯一核实清单](docs/superpowers/plans/P6-migration-verification.md)集中管理用户确认职责、逐账号/专业范围/来源/历史审核、非授权建议和正式迁移准入。只读入口scripts/role_permission_audit.py、generate_p6_verification.py，单测scripts/tests/test_role_permission_*.py；Test-Policy/Invoke-TestPlan接入质量检查，不自动启服务或迁移数据。ReviewService旧ARTICLE领取/裁决409暂停、历史查询保留；F/knowledge/ReviewView与SourceRead/SourceView/SourceOverviewView同步。J/P6MigrationVerificationTest在专用UUID schema演练幂等、范围、完整性和回退；浏览器legacy-article-pause与role-cutover-rehearsal验收。真实迁移/删除旧权限未执行。

## science/source 当前分层（2026-12-04）

Java 当前入口：`science/api/ScienceController`；`science/application/{ScienceService,ScienceReviewService,ScienceCaseService,SciencePublicationService,ScienceRiskPolicy,ScienceReader}`；`science/domain/ScienceRiskRules`；`science/infrastructure/{ScienceRepository,ScienceVisibility}`。来源 Controller 在 `source/api`，服务及权限/事务在 `source/application`，租约/限制/摘要在 `source/domain`，文件/解析/存储/产物/调度在 `source/infrastructure`。具体类清单见[来源](docs/modules/source.md)和[科普](docs/modules/science.md)。下方历史交付中的扁平类名以此定位；表、HTTP 和业务流程不变。[整理记录](docs/workflow/tasks/2026-12-04-source-science-layering.md)。

## P5 社区权限与圈子兼容（2026-12-04，已完成）

V25拆出community:post:pin；CommunitySectionService/PostService、CommunityPostRepository.Grantee.pinManager、CommunityArticleService公开能力及PersonalCenterService间接读取接入。profile仍按精确owner_id，旧ARTICLE审核保留community:moderate，分区/政策/话题/额度配置权限不扩散；无新增治理端点。契约见[社区权限](contracts/community-role-permissions.md)，执行见[P5检查点](docs/workflow/tasks/2026-12-03-role-permission-p5.md)。专项复用CommunityWorkflow/Article/Concurrency、RolePermissionMigration与CommunityReader测试，新增e2e/community-role-permission.spec.ts；Test-Policy保留社区全层覆盖，并将社区能力消费者纳入共享资源回归。

## P4 科普审核发布与复核（2026-12-03，已完成）

science/{ScienceReviewService,ScienceRiskPolicy,ScienceCaseService,SciencePublicationService}与原ScienceController/Service/Repository/Reader；content/ReviewService/ReviewDtos、identity/application/ProfessionalAuthorizationService。V22—V24追加独立任务目标、风险/专业意见、发布/下架/复核和轮次隔离。F/modules/knowledge/{ScienceCenterView,ScienceEditorView,ScienceContributionsView,ScienceOperationsView,ScienceCasesView,ScienceReviewPanel,ScienceOverviewView}.vue及scienceApi.ts、router/PortalLayout入口；纯阅读组件复用，来源路由保留。见[当前模块](docs/modules/science.md)、[流程契约](contracts/science-workflow.md)、[执行检查点](docs/workflow/tasks/2026-12-02-role-permission-p4.md)。测试选择含科普审核/发布/安全/并发/通知回滚，DDL和共享权限变化按全栈回归。

## P3 独立科普基础（2026-12-02，历史交付）

science/{ScienceController,ScienceService,ScienceRepository,ScienceReader}及source/ReadingProductAccess；V21新增science_resources/science_revisions/science_revision_processing/science_reading_progress/file_processing_products/file_risk_impacts，兼容追加阅读版本和任务目标。复用SourceJobs/SourceParser/SourceInputController/SourceReadingData/SourceFiles/SourceReader；前端仅knowledge/scienceApi.ts类型封装，旧/science目录不切换。测试ScienceResourceIntegrationTest/ScienceReaderTest/ScienceMigrationTest及来源共享链；[模块文档](docs/modules/science.md)、[契约](contracts/science-foundation.md)、[检查点](docs/workflow/tasks/2026-12-02-role-permission-p3.md)。审核/发布与目录切换仍待P4。

## P2专业范围与来源、知识权限入口（2026-12-02验收完成）

集中服务identity/application/ProfessionalAuthorizationService及identity/api/ProfessionalAuthorizationController；追加V19专业目录/授权/任务范围、V20归类事件。消费者source/{SourceAccess,SourceRights,SourceFiles,SourceService,SourceImportService,SourceReader}、knowledge/application/{KnowledgeService,KnowledgeProposals,KnowledgeReading}、content/{ReviewService,ReviewDtos}。前端admin/AdminProfessionalView、knowledge/{professionalApi,ProfessionalClassification,ReviewView}及投稿页/路由；契约见[专业审核](contracts/professional-review.md)。

专项ProfessionalAuthorizationIntegrationTest、ProfessionalReviewFixtures、RolePermissionMigrationTest；复用来源/知识/提案/身份与前端既有测试。identity、contracts、新Java测试和迁移仍保守触发完整后端/前端/AI；共享来源/知识链已补选ProfessionalAuthorizationIntegrationTest，并扩展workflow自检。P1下方“P2尚未实施”保留为当时验收状态，当前验收进展见DEVELOPMENT_STATE和P2检查点。

## P1角色权限基础入口（2026-12-01，已验收）

identity的IdentityDtos/IdentityService与V18__role_permission_foundation.sql；前端modules/admin/AdminUsersView、shared/roles.ts、account/ProfileHero与ContributionQualification。新增RolePermissionMigrationTest及e2e/role-permission.spec.ts、seed-role-permission.py，复用现有身份/个人中心/会话测试。契约见[角色权限基础](contracts/role-permission-foundation.md)；P2范围与科普新业务尚未实施。测试选择仍由identity/contracts/迁移/测试源码保守触发完整相关层，无Test-Policy规则变更。

## 角色权限设计入口（2026-12-01，D34，历史设计入口）

[六类平台角色与圈子关系授权](docs/superpowers/specs/2026-12-01-role-permission-design.md)覆盖identity/source/content/knowledge/community与科普业务边界，旧角色兼容及实施切片见第十至十三节。基础实现已由上方P1更新，其余设计中的专业范围和科普实体不当成已实现。

D33：社区PostFeed在首页/分区/话题仅请求POST，推荐/关注/最新/热门四标签；推荐/最新复用现有排序，关注/热门占位。测试入口为F/modules/community/communityUi.test.ts和frontend/e2e/community-social-tabs.spec.ts，原文章API保留。见[本次任务](docs/workflow/tasks/2026-12-01-community-social-tabs.md)。

## 社区Tag前台发布与聚合（2026-11-30）

- F/community/{TopicSelector,TopicLinks,TopicExplore,CommunityTopicView}.vue及topic-front.css；/community/topics/:topicId稳定路由，PostFeed.topicId复用筛选分页；DiscussionEditorView/ArticleEditorView选择与草稿，Reader/PostCard/ReviewView显示版本Tag。
- J/community/application/CommunityTopicAssignments、V17 community_revision_topics；CommunityPost/ArticleService保存版本关系，PostRepository公开读取/筛选；CommunityTopicService.summary按共享公开规则统计。契约contracts/community-topics.md。
- TopicSelector/CommunityTopicView/useDiscussionDraft与现有前端回归，CommunityTopicIntegrationTest发布/草稿/审核/归档/去重/统计；e2e/community-tags.spec.ts独立Edge。新增cleanup-topic-post.py只停用该套新建TAG_UI_讨论，校验本地隔离实例和资源/作者/标题/时间，不删除旧数据。通用迁移/社区/共享前端规则覆盖，无测试豁免。

## 五目的分区切换（2026-11-30，D28）

补充：V16保持隐藏legacy-content内部容器原有FORMAL/active=0身份，兼容旧文章草稿；它从不进入导航，其他LEGACY仍归档。

CommunitySectionRepository.list只列PURPOSE；V15归档LEGACY保留内容。CommunitySectionsAdminView移除新建界面；CommunityTopicIntegrationTest检验五区和旧区只读，关联发布测试使用purpose-discussion。任务docs/workflow/tasks/2026-11-30-community-five-sections.md；既有迁移/社区规则覆盖，无Test-Policy特例。


## 社区目的与话题 · 第一批实施（2026-11-30，D27）

- J/community/api/CommunityTopicController、application/CommunityTopicService；V14追加community_topics与community_sections.section_kind，五目的独立目录/community/purposes，旧sections列表保持LEGACY。新增权限community:topic:manage仅ADMIN获权。
- F/modules/community/topicApi.ts、CommunityTopicsAdminView.vue、topic-admin.css；/admin/community/topics，AdminLayout与PortalLayout管理入口/路由按新权限显示。归档/分页/规范化重名/并发核对为实际能力；帖子topicIds与独立前台话题页待下一批。
- J/CommunityTopicIntegrationTest、CommunityMigrationTest空库表/版本基线；F/CommunityTopicsAdminView.test.ts；frontend/e2e/community-topics-admin.spec.ts。迁移与新增Java测试由现有全后端策略、admin/router/app由全前端策略覆盖，无Test-Policy例外。契约contracts/community-topics.md；实施计划docs/superpowers/plans/2026-11-30-community-purpose-topics.md。

## 科普社区发现页（2026-11-30，D26）

- F/modules/community/CommunityListView.vue组合紧凑PostFeed、SectionNavigation、CommunityTopics（新增）和原CommunityCompanion；新增community-center.css限定community-page.community-design-v4。PostFeed/PostCard新增可选compact，PostFeed新增actions插槽，分区默认消费者不变。
- 数据复用sectionTree/communityApi.posts与当前items，无新接口或额外作者/热榜请求。话题显示真实分区/成员数，分享者仍注明当前列表；资格与工作空间规则保持D21。
- 新CommunityTopics.test.ts、CommunityListView.test.ts及communityUi.test.ts补工具栏/筛选/分页/话题/权限呈现；既有frontend通用规则选整套前端，Test-Policy无需例外。准确验证、截图与旧样式冲突修复见docs/workflow/tasks/2026-11-30-community-design.md。

## 科普中心目录（2026-11-30，D25）

- /science：F/modules/knowledge/ScienceCenterView.vue、science-center.css、ScienceCenterView.test.ts；由router/index.ts及PortalLayout导航接入。
- 复用stageApi.sources → SourceController/SourceService.list；可选sourceTypes在计数与分页前筛选既有来源类型，approved=true保持已审核且有效边界。书目/sources/:id和阅读/sources/:id/read继续使用原SourceOverviewView/SourceReaderView。
- Java SourceWorkflowIntegrationTest新增目录类型/分页/私有与停用隔离/无效类型/匿名拒绝回归。既有knowledge前端规则、source共享后端链与router/app全前端规则覆盖新入口，无Test-Policy特例。契约与本轮测试范围见contracts/README.md、docs/modules/source.md、docs/workflow/tasks/2026-11-30-science-design.md。

## 知识中心设计稿还原（2026-11-30，D23，待用户确认）

- F/modules/knowledge/KnowledgeListView.vue、KnowledgeCatalogCard.vue，新增knowledge-center.css；独立素材public/images/knowledge-library-hero-v2.webp。compact/illustration为可选展示参数，列表保留原结构字段、依据、比较选择与图片失败回退。
- 侧栏与六类快捷入口复用typeQuery/search/refresh；读取/me或申请的逻辑未加入知识页。右侧本页选读复用当前items，无新API或逐条详情请求。分页/目录/标签/旧响应隔离保持。
- 直接验证KnowledgeListView/KnowledgeCatalogCard/formulaShelf/FormulaCompareView/KnowledgeDetailView.test.ts；既有knowledge前端策略覆盖，无Test-Policy特例。状态、截图及准确分次结果见docs/workflow/tasks/2026-11-30-knowledge-design.md。

## 首页知识封面（2026-11-30，D22）

F/modules/account/homeCovers.ts、HomeKnowledgeCover.vue由HomeContent使用；优先复用knowledge/herbImages.ts准确药材图，缺图用public/images/home-covers/{book,scroll,herbarium,mortar}.webp。homeCovers.test与HomeContent.test覆盖同类四项不重图、顺序无关、准确匹配和图片失败恢复；现有account前端策略自动覆盖。无API/数据库/权限变化，详见docs/workflow/tasks/2026-11-30-home-covers.md。

## 资格入口归属（2026-11-30，D21）

- F/modules/account/ContributionQualification.vue、qualificationState.ts及测试；AccountView身份与权限常驻，本人/applications继续复用ApplicationsView/RoleApplicationDetails。翻页独立读取最新申请状态，不让历史页覆盖资格判断。GET /me、/me/role-applications契约不变。
- HomeView移除底部资格区；PortalLayout移除Footer共建链接与工作空间个人资格项；AccountContent新内容入口转工作空间，WorkbenchView复用原科普文章编辑路由并保留主动访问的资格引导。管理员审核路由与权限不变。既有account/app测试策略覆盖新测试，无Test-Policy特例；详见docs/workflow/tasks/2026-11-30-qualification-entry.md。
- CommunityListView移除普通用户常驻资格申请，已有文章资格者前往工作空间；新增CommunityListView.test.ts覆盖两态与原发起讨论入口，自动纳入既有community前端测试组。

## 首页设计稿还原（2026-11-30，D20，待用户验收）

- 入口F/modules/account/{HomeView,HomeContent}.vue；home-design.css限定本页样式，PortalLayout仅首页增加顶部知识搜索；复用既有tokens/AccountIcon/ContentGlyph/UserAvatar。独立素材public/images/home-herbal-landscape.webp。
- HomeContent复用stageApi.knowledge新增type筛选、latestRequest丢弃旧分类/旧会话响应；最多4项知识与原2项社区。sidebar slot由HomeView装配。无API、权限、迁移或Test-Policy变更。新增筛选竞态测试仍由既有account策略覆盖。详见docs/workflow/tasks/2026-11-30-home-design.md。

## 来源阅读第二版实施与验收（2026-11-27）

[设计](docs/superpowers/specs/2026-11-26-source-reading-design.md)、[实施契约](contracts/source-reading-v2.md)、[当前状态](DEVELOPMENT_STATE.md)。用户D18已恢复实施，V11/V12/V13已应用。source新增SourceObjectStore/SourceFileMetadata/SourceStorageMigration、SourceImportService、SourceReader/SourceReaderController、SourceReadingData、SourceRights/SourceEvidence、SourceInputController；knowledge新增KnowledgeReading/KnowledgeProposals及Controller；content审核识别独立提案及来源覆盖。AI入口process_api/processing/reader/conversion；前端SourceWizardView/SourceOverviewView/SourceReaderView、Reader*、ExcerptLibrary、KnowledgeProposalView、EvidencePreviewView和共享KnowledgeDraftForm。新增reading_editions/units/blocks/toc_nodes/assets/progress/excerpts、rights_events/confirmation_requests、knowledge_revision_proposals/proposal_evidence，旧parse/segments/evidence保留。新增专项SourceReadingIntegrationTest、SourceProcessingIntegrationTest、SourceParserBundleTest、SourceObjectStoreTest、SourceFileMetadataTest、SourceValidationV2Test、KnowledgeProposalIntegrationTest及frontend/e2e/source-reading.spec.ts；Test-Policy共享链已同步，新增Java测试仍触发完整后端。本轮三条真实浏览器业务验收已完成；准确分次结果、适用限制及运行入口见docs/workflow/tasks/2026-11-26-source-reading/acceptance.md和根状态。

## 来源EPUB增量（2026-11-25）

source新增backend/.../source/EpubFiles.java与ai-service/app/epub.py；由SourceFiles.validate、documents.parse_document接入，SourceView.vue接受.epub。复用既有API/表/权限/版本审核，新增J/source/EpubValidationTest.java和AI/tests/test_epub.py；SourceView.test.ts覆盖EPUB上传后导航旧回写隔离；frontend/e2e/epub.spec.ts覆盖真实上传/解析/审核、私有访问与下载，支持本机书籍摘要比对。详细边界见docs/modules/source.md、contracts/README.md及docs/workflow/tasks/2026-11-25-epub.md；2026-11-26已独立完成部署和实际书籍浏览器验收，准确测试版本及边界见任务记录。

核对日期：2026-11-24，HEAD `9341620d` 加本地未提交改动。这里只保存入口；每项实现状态以对应模块文档为准，不把空目录、数据库预建表或设计接口计为已实现。

“已实现”表示已有代码和历史验收依据，不承诺当前工作区构建通过。本次验证发现 KnowledgeService 有重复 update 方法导致编译阻塞，准确结果与位置见 DEVELOPMENT_STATE.md。

路径缩写：B = `backend/src/main/java/cn/tcm/platform/`；F = `frontend/src/`；J = `backend/src/test/java/cn/tcm/platform/`。Java 外部路由统一 `/api/v1`，下表省略此前缀。表为主要归属/使用关系，跨模块共享不表示独占所有权；完整表清单及字段看 V1–V6 和字段字典。

| 模块/职责 | 前端路径（F 下） | 后端入口（B 下） | 主要表 | API 入口 | 测试入口 | 设计/状态 |
|---|---|---|---|---|---|---|
| identity 身份、角色、资格 | modules/account/AuthView.vue、ApplicationsView.vue；modules/admin；shared/stores/session.ts | identity/api/{Auth,Account,AdminIdentity}Controller.java | sys_users、sys_roles、sys_permissions、sys_user_roles、sys_role_permissions、sys_role_applications、auth_refresh_tokens | /auth/*、/me、/me/role-applications、/admin/users | J/IdentityIntegrationTest.java、SessionExpirationTest.java、RegistrationPasswordValidationTest.java、RoleValidationTest.java；F/modules/account/passwordPolicy.test.ts、F/shared/api/client.test.ts、F/router/access.test.ts | [身份](docs/modules/identity.md)；已实现 |
| account 私人管理、公开主页、资源互动 | modules/account/AccountView.vue、AccountCircles.vue、AccountPreferences.vue、account-center.css、AccountSettingsView.vue、avatarState.ts、ArticleEditorView.vue、PublicProfileView.vue、public-profile.css、RelationshipList.vue、FollowButton.vue | account/api/PersonalCenterController.java；PersonalCenterService.publicSummary限制公开角色 | user_follows、resource_bookmarks、resource_likes、user_resource_history、content_resources、content_revisions、community_post_profiles | /me/profile-summary、/me/articles、/resources/{id}、/users/{id}/*；/account默认收藏，profile/qualification/circles/security/privacy为私人栏目 | J/PersonalCenterIntegrationTest.java；F/modules/account/{personalCenter,avatarState,AccountView,AccountCircles,AccountContent,ArticleEditorView,Relationships,PublicProfileView}.test.ts；frontend/e2e/{personal-center,personal-relationships,profile-home,public-profile-design,account-center-design,avatar-sync}.spec.ts | [个人中心](docs/modules/account.md)；D32统一公开与私人边界 |
| source 来源文件、解析与停用 | modules/knowledge/{SourceView,WorkbenchView,JobsView}.vue | source/api/SourceController.java；source/application/{SourceService,SourceJobs}.java；source/infrastructure/SourceParser.java | file_objects、file_upload_grants、source_documents、document_parse_runs、document_segments、async_jobs、async_job_attempts | /files、/source-documents、/admin/jobs | J/SourceWorkflowIntegrationTest.java；F/modules/knowledge/SourceView.test.ts；ai-service/tests/test_documents.py | [来源](docs/modules/source.md)；已实现 |
| content 版本、审核与依据 | modules/knowledge/{ReviewsView,ReviewView}.vue | content/{ReviewController,ReviewService,ContentSupport}.java | content_resources、content_revisions、revision_evidence、review_tasks、review_events、resource_feedback | /reviews；文章编辑入口在 account，知识草稿在 knowledge | J/KnowledgeWorkflowIntegrationTest.java、SourceWorkflowIntegrationTest.java、PersonalCenterIntegrationTest.java；F/modules/knowledge/{ReviewView,FeedbackQueue}.test.ts | [内容](docs/modules/content.md)；已实现的通用审核 |
| knowledge 知识中心、药材方剂、纠错 | modules/knowledge/{api.ts,taxonomyApi.ts,KnowledgeTaxonomyAdminView.vue,KnowledgeListView.vue,KnowledgeCatalogCard.vue,KnowledgeTypeIcon.vue,KnowledgeDetailView.vue,KnowledgeRead.vue,KnowledgeEvidence.vue,herbImages.ts,KnowledgeEditorView.vue,FormulaCompareView.vue,FormulaSelectionBar.vue,formulaShelf.ts,library.ts,library.css} | knowledge/api/{KnowledgeController,KnowledgeTaxonomyController}.java、knowledge/application/{KnowledgeService,KnowledgeTaxonomy}.java | knowledge_entries、knowledge_aliases、knowledge_revision_names、knowledge_revision_aliases、herb_profiles、formula_profiles、formula_ingredients、knowledge_relations；复用content_categories/content_tags/revision_tags（V10列与约束） | /knowledge、/knowledge/categories、/knowledge/tags、/admin/knowledge/*、/contributions/knowledge、/formulas/* | J/{KnowledgeWorkflowIntegrationTest,KnowledgeTaxonomyIntegrationTest,KnowledgeTaxonomyMigrationTest}.java；F/modules/knowledge/{editor,KnowledgeEditorView,KnowledgeTaxonomyAdminView,KnowledgeDetailView,KnowledgeListView,KnowledgeCatalogCard,KnowledgeEvidence,FormulaCompareView,formulaShelf}.test.ts；frontend/e2e/{stage-two,knowledge-library,knowledge-taxonomy}.spec.ts（后两者显式隔离环境启用） | [知识](docs/modules/knowledge.md)；已实现 |
| platform 通用响应、可见性、运维能力及 AI 内部入口 | shared/api；router；app；modules/knowledge/JobsView.vue | common/；operations/CapabilitiesController.java；任务在 source/ | sys_audit_logs、async_jobs、async_job_attempts（通知表预建不等于有通知 API） | /capabilities、/actuator/health/*；AI /internal/v1/health/*、/capabilities、/parse | 全部 J 测试；F/shared/api/client.test.ts、router/access.test.ts；ai-service/tests/test_health.py | [平台](docs/modules/platform.md)；部分实现 |
| community 社区、讨论、治理 | modules/community/{CommunityListView,DiscussionEditorView,CommunityReader,MarkdownEditor}.vue；modules/account/ArticleEditorView.vue | community/api/{CommunityController,CommunityArticleController,CommunityPolicyController,CommunityAdminController}.java | community_sections、community_post_profiles、community_comments、community_section_members、community_article_quotas | /posts、/community/sections、/community/text-policy、/me/articles；精确契约见DTO/API | F/modules/community/*.test.ts；frontend/e2e/community-experience.spec.ts；J/CommunityWorkflowIntegrationTest.java等（本轮未跑Java） | [社区](docs/modules/community.md)；第一批已实现，第二轮UI见下节，后续治理不据此宣称完成 |
| qa 检索与问答 | /qa | qa/domain、application、infrastructure、api 已接入 Q0—Q3 | qa_sessions、qa_messages、qa_runs、qa_retrieval_hits、qa_citations、qa_feedback、qa_saved_answers | [会话和生成](contracts/qa-generation.md)、[检索和方剂](contracts/qa-retrieval.md) | QaSessions、QaGeneration、QaHttp 等专项 | [问答](docs/modules/qa.md)，Q4 页面已接入 |
| learning 阅读自测 | modules/learning/{LearningView,ReadingQuiz}.vue、api.ts、reading.css、KnowledgeDetailView | learning/{LearningController,QuestionBank,ReadingQuiz}.java | content_resources、content_revisions、question_profiles、question_options、question_knowledge_links、learning_assessments、assessment_questions、quiz_attempts、quiz_attempt_items、quiz_attempt_answers、user_wrong_questions，V50 | /learning/{available,questions,attempts,history} | ReadingQuizIntegrationTest、ReadingQuiz.test.ts、e2e/reading-quiz.spec.ts、HomeLearningBrowserTest + e2e/home-learning-live.cjs（隔离实测） | [阅读自测](docs/modules/learning.md)，依赖知识可见性及专业授权 |
| recommendation 首页文章与讨论 | modules/account/{HomeContent.vue,useHomeFeed.ts,homeRecommendations.ts,home-design.css} | recommendation/{RecommendationController,HomeRecommendations,HomeRanking}.java | recommendation_strategies、recommendation_requests、recommendation_items、recommendation_feedback、behavior_events，依赖社区公开版本、分区话题、拉黑、阅读、点赞和收藏 | /recommendations、/recommendation-items/{id}/* | HomeRecommendationIntegrationTest、HomeContent.test.ts、e2e/home-recommendations.spec.ts、HomeLearningBrowserTest（隔离实测） | [首页推荐](docs/modules/recommendation.md) |

## 更新与定位

用户查询与本人角色（2026-11-30恢复）：AdminUsersView.vue/测试AdminUsersView.test.ts、e2e/user-search.spec.ts；GET /admin/users新增q/role/status，Controller→IdentityService→IdentityMapper.USER_WHERE，列表/count共享只读筛选。本人profile-summary/本人公开页返回实际角色，他人仍只公开LEARNER/CONTRIBUTOR；ProfileHero隐藏重复基础标签。具体契约见contracts/README及docs/modules/identity.md、account.md；既有identity/admin/account路径测试规则已覆盖，无新增Test-Policy特殊选择。

资格申请详情与状态分组：F/modules/account/RoleApplicationDetails.vue由ApplicationsView与AdminApplicationsView复用；F/modules/account/ApplicationsView.test.ts验证两页；GET /admin/role-applications新增可选status=ALL/PENDING/PROCESSED，列表/count共用IdentityMapper.APPLICATION_WHERE。依赖与边界见docs/modules/identity.md、contracts/README.md；个人列表归属与原审批权限不变。

本地多工作区端口入口：`scripts/Dev-Ports.ps1`（由dev.ps1、Import-DevEnvironment.ps1、check-env.ps1共用），配置为各工作区ignored `runtime/dev-ports.json`；规则见`docs/modules/platform.md`与`docs/workflow/README.md`，行为验证合并于`scripts/tests/workflow.Tests.ps1`。

2026-12-01启动复用：Dev-Ports.Test-DevServiceProcesses核对PID/启动时间；dev.ps1进一步校验本项目核心或已记录子进程监听及三端健康，才允许重复start复用。原端口锁/错误拒绝/Stop-ProjectProcess保护保持。实证见docs/workflow/tasks/2026-12-01-idea-startup.md。

数据库定义入口：`backend/src/main/resources/db/migration/`；V1 为69表基线，V4/V5新增表，不能只读旧字典推断当前结构。接口总览：`contracts/README.md`；当前精确字段/状态由 Controller、DTO、前端类型及测试交叉核对。

补充公共表归属：`content_categories`、`content_tags`、`revision_tags` 属于 content 公共分类/标签与版本关联，由知识等模块复用；`user_notifications` 属于 platform 通知数据设计，已建表但不据此认定通知服务/API 已实现。结合上表覆盖当前 V1–V6 的全部73张业务表。

新增模块/测试需同时更新此表与测试策略；未知路径自动扩大测试范围。定向定位示例：`rg -n 'publishedView|PublishedKnowledge' backend/src/main/java/cn/tcm/platform/knowledge backend/src/main/java/cn/tcm/platform/common`。不要把本表作为全仓库扫描清单。

## 全站前端视觉入口（2026-11-24）

- 公共样式与布局：F/app/{tokens.css,styles.css,portal.css,portal-navigation.css,PortalLayout.vue,AccountMenu.vue,AdminLayout.vue}；F/app/ui/{BotanicalPlate,ContentGlyph,StatusBadge}.vue。D24统一门户导航与常驻知识搜索，消息/私信明确待开放；F/app/PortalLayout.test.ts覆盖跨页搜索与权限入口。只负责呈现，不引入新API、数据表、权限或路由。头像菜单复用既有session.logout和profile-summary，测试F/app/AccountMenu.test.ts及frontend/e2e/account-menu.spec.ts，既有app路径规则覆盖完整前端。
- 首页：F/modules/account/{HomeView,HomeContent}.vue、home.css；HomeContent 在登录后读取既有 stageApi.knowledge 和 communityApi.posts，分别处理失败，退出/切换账户丢弃旧回写。测试 F/modules/account/HomeContent.test.ts（新增4项）。
- 页面组合：知识目录/详情与贡献工作台用 stage.css；社区列表/阅读沿 community.css；账户沿 account.css。完整设计与参考见 DESIGN.md、docs/design/reference-analysis.md。
- 测试选择：现有 account 路径规则包含 HomeContent.test.ts，公共 app/UI 路径已有全前端覆盖，无需更改 Test-Policy 选择逻辑。此次仅前端和视觉文档，文档截图触发的未知路径降级在任务记录中解释，未触达服务端安全或迁移。
- 上表 community 的“空包/无页面”是旧工作流快照；本次核对的当前路由包含 modules/community 与三类社区管理页，已有真实列表/分区/编辑/阅读/评论/治理功能；本次未新增该业务。准确第一批范围仍见 docs/11-第三阶段第一批实现与验收.md。

## 首页第二轮优化（2026-11-25）


细节定稿：用户确认第二版为全站视觉基准，见 DESIGN.md。HomeContent.postPreviews 复用 community/reading.ts 的 communityExcerpt、account/UserAvatar，摘要保留两行截断；HomeContent.test.ts 与 communityUi.test.ts 覆盖格式边界。reading.ts 变更仍由既有全前端规则覆盖，无 Test-Policy 调整。记录：docs/workflow/tasks/2026-11-25-home-polish.md。

- 首页仍为 F/modules/account/{HomeView,HomeContent}.vue、home.css；HomeView.search 复用 /knowledge?q=，学习入口筛选 HERB/FORMULA/CONCEPT 与社区。contribution 根据登录状态与 contribution:submit 链接到登录/资格/工作台。
- HomeContent.loadKnowledge/loadCommunity 各自管理加载/失败/重试与 latestRequest，退出、换账户及卸载不接受旧回写；空知识采用紧凑单行，社区随内容数量切换排版。
- 回归入口 F/modules/account/{HomeView,HomeContent}.test.ts。已有 account 路径测试规则自动涵盖，无新增依赖/接口/后端修改，无需改 Test-Policy。验证记录见 docs/workflow/tasks/2026-11-25-home-round-two/acceptance.md。

## 社区第三轮局部体验（2026-11-25）

社区第三轮入口：community/MarkdownEditor新增kind区分讨论/文章，MarkdownToolIcon呈现工具；ReferenceEditor保留编号/模型并加入删除确认；useDiscussionDraft.draftState标记实际浏览器写入结果；ArticleEditorView.draftSaveLabel与saveBar提供服务器保存状态。SectionNavigation支持大量分区检索，列表讨论收藏与详情一致。详见 docs/workflow/tasks/2026-11-25-community-round-three.md；新增社区测试由现有全前端规则覆盖，无Test-Policy更改。
# G2开发入口（2026-12-05，普通核心已完成）

V28追加决定/限制/申诉/逾期受理/纠错/事件/回避七表。community/api/CommunityWorkflowController、CommunityWorkflowDtos；application/Community{CaseLocks,CaseReadService,DecisionWriter,DecisionService,AppealService,CorrectionService,GovernanceReminders}、GovernanceClock、domain/GovernanceTimePolicy；infrastructure/CommunityWorkflowRepository、CommunityVisibility。通知复用operations/{api/NotificationController,application/NotificationService,infrastructure/NotificationRepository}及user_notifications。公开消费者PublishedResourceAccess、CommunityPostRepository/CommentRepository和TopicService共享限制查询。

前端community/{MyCasesView,WorkflowHistory,useWorkflowCommand}、governance/WorkflowActions；account/{NotificationsView,notificationApi}、app/NotificationBell；/account/community/cases[/:caseId]、/account/notifications及原治理页。契约[ G2 ](contracts/community-governance-workflow.md)，计划/真实验证见[G2记录](docs/workflow/tasks/2026-12-05-governance-g2.md)。新增CommunityDecisionIntegration/Concurrency、CommunityGovernanceMigration、GovernanceNotificationIntegration、GovernanceTimePolicy及GovernanceWorkflow.test；共享资源回归补齐五项，社区/operations仍保守全层。本包最终运行与分次验收已完成，G1历史段落保留；完整专业复核及G3-G6仍未实现。

## M9 私信治理

F/modules/messaging/{ReportDialog,CasesView,CasesPanel}.vue、caseApi.ts，/messages/cases。messaging/api/MessageCaseController → application/{MessageCases,CaseAccess,CaseEvidence,CaseMaintenance,DeletedChatCleanup}，DirectMessageService 发送门禁，JdbcNotificationInbox 业务分类。V47 dm_governance_cases / dm_case_events / dm_evidence_snapshots / dm_evidence_access / dm_decisions / dm_appeals / dm_penalties / dm_case_reviews。DirectMessageIntegrationTest、MessagingMigrationTest、DirectMessageBrowserTest、frontend/e2e/messaging-m2.cjs。见 [消息模块](docs/modules/messaging.md) 与 [接口](contracts/messaging.md)。

## 私信表情 V49

[模块](docs/modules/messaging.md) · [接口](contracts/messaging.md)。messaging/api/StickerController → application/Stickers、ChatImages，DirectMessageService、DirectMessages、CaseEvidence。dm_sticker_packs、dm_stickers、dm_sticker_favorites、dm_messages、dm_attachments。前端 messaging/{StickerPanel,StickerAdmin,StickerImage,stickers}、DirectThread、/admin/stickers。DirectMessageIntegrationTest、MessagingMigrationTest、DirectMessageBrowserTest，已有 messaging、迁移和 shared 路由规则覆盖。
