# 独立科普资源

## K5 关联古籍书稿（2026-12-29）

来源概览 → 关联创建科普书稿。ScienceEditorView 根据 sourceId 预填可核对书目，关闭阅读和下载开关，清空版权来源与用途声明，不显示替换文件入口。服务端复核已审 BOOK、本人归属、原件权限、科普投稿资格与来源版本。仅记录初始关联，不向公开读者提供来源 ID。新建的 BOOK 草稿仍需处理、科普审核和发布，来源授权不自动转为科普授权。[契约](../../contracts/book-import.md) · [入口与验收](source.md)。

## D61 / M7

ScienceReviewService 为运营审核任务写入投稿回执，区分运营及专业审核与正式发布。科普复核申请和结果跳转复核事项。专业分配及争议协调由 BusinessNotices 重查人员、资格和状态。 见[消息契约](../../contracts/messaging.md)。

## 全站搜索（2026-12-18）
ScienceCenterView 按当前目录切换搜索提示和 BOOK、DOCUMENT 条件。全站结果按公开书目标题匹配，按指定修订进入资料概览，保留原阅读权限。

## 2026-12-18 科普阅读模式

ScienceOverviewView 保持既有权限与固定修订。进入阅读后书目信息及作者操作可从资料信息打开。多单元提供前后切换，手机目录可展开。ReaderPdf 仅在科普页默认启用 fitWidth，画布和文字层同时缩放。useScienceProgress 计入吸顶工具栏，软换行按字符范围恢复。详见[验收记录](../workflow/tasks/2026-12-18-reading.md)。

## 2026-12-18 阅读目录

ScienceCenterView 使用两个等宽快捷入口。books 对应 BOOK，documents 对应 DOCUMENT，全部资源不传类型。前端与服务端均只支持这两类，目录、投稿、审核及阅读 API 不变。

## 2026-12-18 第二阶段流程优化

我的科普投稿在无记录且无 science:submit 时引导至 /account?section=qualification#identity-permissions。已有投稿、可投稿空状态与加载失败分别处理。

## 2026-12-18 第一阶段流程优化

ScienceReader.recent 复用公开可见性和正式产物约束。V37 仅追加保存时间和索引。useScienceProgress 在滚动停顿、切章、站内离开及页面隐藏时保存，手动操作继续可用。正文按原文块和 Unicode 偏移，预览按页。版本冲突停止自动写回，提示重新载入。首页和历史分别读 1 条和最近 50 条。

## D41 投稿专业领域（2026-12-06实现，2026-12-07验收完成）

ScienceEditorView通过professionalApi.submissionDomains读取用户确认的12类真实中文领域，V32提供独立记录。旧完整专业目录、测试领域及历史授权不修改；新领域空关键词、无自动授权。旧修订包含目录外ID时提示重新核对，新修订只携带当前所选正式ID，原固定版本保留。见[目录契约](../../contracts/professional-submission-catalog.md)与MODULE_INDEX中的专项测试。

## 当前代码分层（2026-12-04）

`science/api/ScienceController` 负责 HTTP；`science/application/{ScienceService,ScienceReviewService,ScienceCaseService,SciencePublicationService,ScienceRiskPolicy,ScienceReader}` 负责用例、权限和事务；`science/domain/ScienceRiskRules` 是无 Spring/JDBC 的确定性风险规则；`science/infrastructure/{ScienceRepository,ScienceVisibility}` 承担查询/视图及公开可见性 SQL。旧章节中的扁平类名按此定位。来源共享入口见来源模块的当前分层。

规则版本、词表、风险优先级和内容指纹语义保留，读取数据库的分类用例仍在 application，未将其伪装成纯领域规则。移动测试路径与包一致，新增 ScienceRiskRulesTest。具体结果见[整理记录](../workflow/tasks/2026-12-04-source-science-layering.md)；仓储授权/视图与应用 SQL 的进一步拆分仍是结构债务，不宣称完整 DDD。

## P4 当前入口（2026-12-03，已验收）

审核、风险、争议、发布和下架复核分别由 science/ScienceReviewService、ScienceRiskPolicy、ScienceCaseService、SciencePublicationService 承担；ScienceController扩展，通用content/ReviewService按科普目标分发，P2 ProfessionalAuthorizationService接入SCIENCE_REVIEW及精确任务归类。接口见[科普流程契约](../../contracts/science-workflow.md)。不使用隐藏来源或ARTICLE身份。

V22追加三个业务表science_publication_events/science_cases/science_professional_opinions、review_tasks科普修订及用途、内容风险/指纹/依据、通知science_resource_id和运营配置；V23目标复合外键，V24争议轮次起点。P4交付时共108张业务表、24个成功迁移；P5追加V25仅拆分社区置顶权限，现为25个迁移，科普实体及表数不变，非自动数据迁移。

前端 knowledge/ScienceCenterView读取独立已发布目录；ScienceEditorView/ScienceContributionsView管理投稿及修订，ScienceOperationsView管理运营配置/发布/下架，ScienceCasesView展示复核与ADMIN协调，ScienceReviewPanel接入旧ReviewView，ScienceOverviewView复用ReaderAst/ReaderOutline/ReaderPdf纯展示组件。原sources路由继续来源语义；没有独立发布资源时显示真实空态。

测试：ScienceReviewIntegrationTest、SciencePublicationIntegrationTest、ScienceSafetyIntegrationTest、ScienceConcurrencyIntegrationTest、ScienceNotificationRollbackIntegrationTest及P3 ScienceResourceIntegrationTest/ScienceReaderTest/ScienceMigrationTest；前端ScienceWorkflow.test.ts/ScienceCenterView.test.ts，浏览器e2e/science-workflow.spec.ts。共享专业/审核/DDL影响沿用全后端和身份/来源/知识回归；Test-Policy与workflow自检同步。实际结果见[P4检查点](../workflow/tasks/2026-12-02-role-permission-p4.md)，不能把入口说明当验收通过。

## P3 交付时边界（历史）

实施入口：science/ScienceController、ScienceService、ScienceRepository、ScienceReader；私人API与前端类型见[契约](../../contracts/science-foundation.md)及frontend/src/modules/knowledge/scienceApi.ts。本阶段无页面/路由切换，无运营审核、专业复核或发布入口。

V21新增science_resources、science_revisions、science_revision_processing、science_reading_progress、file_processing_products及file_risk_impacts；仅追加source_reading_editions和async_jobs兼容关联。资源身份、内容修订与版权、投稿审核、专业复核、发布分别保存，旧来源/阅读/证据和审核历史不迁移。

source/ReadingProductAccess管理固定文件产物引用和共享阅读单元；SourceJobs、SourceInputController、SourceParser、SourceReadingData与原SourceFiles/SourceObjectStore构成同一受控处理链。仅科普文件可独立处理，访问先校验科普归属，进度不写来源表。旧来源停止准入或版权改变不隐式变更科普发布。

测试：ScienceResourceIntegrationTest、ScienceReaderTest、ScienceMigrationTest及来源处理/阅读/包安全/存储/校验共享回归。scripts/test-module.ps1支持science，并与account/source/content/knowledge共享安全回归；追加迁移/新测试/契约依旧扩大至全栈，按实际日志记录结果。[本阶段检查点](../workflow/tasks/2026-12-02-role-permission-p3.md)。
