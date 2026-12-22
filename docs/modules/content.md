# 公共内容、版本与审核

## D61 / M7

ReviewService 保留原 review:{taskId} 和 REVIEW_RESULT，按来源准入、知识、修订提案、社区文章区分审核结果。科普发布继续由独立流程通知。 见[消息契约](../../contracts/messaging.md)。

## 全站搜索（2026-12-18）
SearchService 以同一只读事务聚合六类轻量结果，计数与列表复用相同条件。依赖 PublishedResourceAccess、PublishedKnowledge、ScienceVisibility、knowledge_revision_names、knowledge_revision_aliases、revision_tags、content_tags 及 sys_users。搜索不触发浏览、收藏或问答。详见 ../../contracts/search.md。

## Q1第三批接入（2026-12-14，本批验收完成）

ReviewService在正式知识批准和来源批准用途/覆盖落库后调用IndexEvents，KnowledgeProposals在正式版本切换同事务调用；未改变既有回避、专业授权、领取与审批规则。来源批准只触发当前引用的重核，不将新来源自动绑定旧evidence。 证据见[第三批记录](../workflow/tasks/2026-12-14-q1-batch-three.md)。

## P6最终权限（2026-12-04）

V26后旧ARTICLE历史列表/详情使用community:article:history，仅内容运营默认持有；community:moderate不再作为鉴权消费者。裁决继续409暂停，历史读权限不提供写能力。来源/知识与科普仍走专业范围及独立任务门禁。下方过渡记录保留为历史。[最终契约](../../contracts/role-permission-cutover.md)。

## P6 ARTICLE过渡只读（2026-12-04）

用户已确认一般ARTICLE审核由内容运营负责，医学内容须专业复核。新流程接入前，ReviewService保留原授权的历史查询，暂停旧ARTICLE领取与批准/退回，统一409 `ARTICLE_REVIEW_PAUSED`；旧领取人、旧表单、ADMIN叠加旧角色也不能绕过。前端ReviewView在待审ARTICLE中展示暂停说明，不提供领取或裁决表单。来源、知识与科普专业流程不受此分支影响。

业务职责与实际迁移授权分开，逐项清单和本次验证见[P6核实](../superpowers/plans/P6-migration-verification.md)。未删除旧角色/权限，未改写历史审核身份或结论。

P5历史兼容记录：当时旧ARTICLE使用community:moderate受控审核；当前由上方P6暂停规则取代写审核行为。新COMMUNITY_MODERATOR仍仅通过独立community:post:pin维护置顶，不自动取得旧文章审核权。原历史、本人回避、事件与审计保留，不迁移文章为科普资源，见[当前契约](../../contracts/community-role-permissions.md)。

## P4 科普目标分发（2026-12-02）

ReviewService/ReviewDtos保留原来源、知识、提案与ARTICLE路径，按science_revision_id分发独立科普审核用途至ScienceReviewService；列表按当前运营/专业范围过滤。科普状态和发布事件不写content_resources。DTO追加可选scienceOpinions/scienceCaseOutcome并保留旧构造兼容。V22—V24目标复合外键/轮次、通知与状态机见[科普模块](science.md)和[流程契约](../../contracts/science-workflow.md)。共享审核与专业权限变更需原链安全回归。

## P2专业任务范围（2026-12-01）

ReviewService对SOURCE、KNOWLEDGE、KNOWLEDGE_PROPOSAL使用同一专业范围服务完成分页前过滤、详情、领取和事务内决定复核；ARTICLE仍走原社区审核。预审确认先冻结非空必审主题，多主题批准逐项保存意见，缺项/阻断不能通过。本人回避、领取/任务乐观锁、通知和正式发布事务保留；保存实际专业授权快照，撤回授权不改历史决定。归类补充/确认使用V20扩展的review_events，不重建审核系统。

详情/页面入口见ReviewView、ProfessionalClassification，前端403后清除旧操作；具体契约与验收进度见[专业审核](../../contracts/professional-review.md)、[P2记录](../workflow/tasks/2026-12-01-role-permission-p2.md)。

2026-11-27验收更新：来源覆盖确认、知识审核、独立提案审核及通知跳转已通过专项；本人回避、角色门禁、版权复查与冻结机制保留。当前交付及分次测试证据见[验收](../workflow/tasks/2026-11-26-source-reading/acceptance.md)。

来源阅读V2集成（2026-11-26）：ReviewService新增KNOWLEDGE_PROPOSAL任务，绑定独立提案而非伪造正式revision；来源审核记录冻结阅读版本、警告确认、可靠文字批准覆盖和REFERENCE_ONLY/TEXT_CITABLE用途。提交和批准都复查当前版权/来源有效性，正式发布与RAG索引许可分离；未许可或无可靠锚点不建索引任务。权限/本人回避/领取/乐观锁保留，新增专项KnowledgeProposalIntegrationTest/SourceReadingIntegrationTest及共享回归策略。准确测试范围见DEVELOPMENT_STATE。

V10分类补充（2026-11-25）：知识稿件目录必须属于其固定类型，标签仍通过revision_tags跨类型关联并绑定版本。KnowledgeService.publicationReady在原提交/审核编排中检查目录及标签有效性并取得共享锁；管理员停用后待审稿需退回修订，已发布阅读/收藏不受影响。旧目录归档不改冻结版本引用。契约见contracts/knowledge-taxonomy.md，迁移及回归新增KnowledgeTaxonomyIntegrationTest/KnowledgeTaxonomyMigrationTest。

状态：通用资源版本、来源/知识/基础文章审核已实现；第三阶段专业意见复用与治理增强仍是方案。依据：第二阶段 spec、第三阶段 spec 和 `docs/03-数据库关系与业务规则.md` 对应内容规则。

## 结构与数据

content 包的 ContentSupport 提供通用数据和权限支持，ReviewController / ReviewService 编排审核；知识写入在 KnowledgeService，文章写入在 PersonalCenterService，来源流程在 SourceService。前端 ReviewView / ReviewsView / FeedbackQueue 均位于 knowledge 目录。

content_resources 是稳定资源身份，content_revisions 保存版本；revision_evidence 绑定来源依据；review_tasks / review_events 保存审核任务和历史。引用、公开指针与状态不能仅按页面所在目录归属。

## 状态和权限

编辑草稿 → 提交冻结 → 待审任务 → 领取/决策 → 发布或退回；领取/决策携带 lockVersion，过时版本应冲突。既有正式版与待审修改隔离，不以修订替换原公开版。精确枚举读取 ReviewDtos / ReviewService 和提交方实现。

ReviewService 按任务对象区分 knowledge:review 和 community:moderate，并禁止本人审核。不能从 ADMIN 角色推导医学审核权。公开知识还需要有效来源/证据，审核通过不等于后续检索索引就绪。

## 契约与回归

独立修订提案的审核结果通知跳转`/contribute/proposals/:proposalId`，沿用resource_id关联正式知识；不要求提案贡献者拥有原知识编辑权限。回归由SourceReadingIntegrationTest的真实提交/审核/通知断言覆盖。

`/reviews` 及任务详情、领取、决策，精确路由见 ReviewController；资源修订、文章提交和知识草稿并非都由 ReviewController 提供。维护契约时必须同时核对三个消费者。

KnowledgeWorkflowIntegrationTest、SourceWorkflowIntegrationTest、PersonalCenterIntegrationTest，前端 ReviewView.test.ts / FeedbackQueue.test.ts。重点验证自审、越权、版本冲突、重复决策、退回重提、来源失效和旧公开版保留。任何通用审核修改都进入共享回归组。
