# 知识中心、药材与方剂

## K4 药材图片（2026-12-29）

投稿者在贡献工作台打开或先保存药材草稿，正文下方可多选上传、前后移动、设为封面、放大或移除。图片操作立即独立保存，正文仍需保存。审核页与详情页复用版本图集，知识目录与首页优先展示首图。没有版本图片时沿用现有静态参考图或主题插画。静态素材不进入审核图集。

[图片接口](../../contracts/herb-images.md) · [迁移](../../backend/src/main/resources/db/migration/V53__herb_images.sql)。复核上传、跨用户、来源失效与冻结运行 KnowledgeWorkflowIntegrationTest，模拟浏览器交互见 frontend/e2e/herb-images.spec.ts。

真实联调先在 frontend 执行 npm run build，然后在根目录的独立 PowerShell 会话中设置 `$env:TCM_HERB_BROWSER='1'`，执行 `./scripts/test-qa-isolated.ps1 -TestPattern 'HerbImageBrowserTest'`。需要本地 Edge 和空闲的 19459 端口。HerbImageBrowserTest 仅在校验临时 QA 库后创建合成账号、授权和来源。frontend/e2e/herb-images-live.cjs 使用三个独立会话操作生产构建，走两次送审和发布。核验版本关联后暂停测试来源，并检查旧链接。步骤日志见 runtime/k4-live-step.log。

## K3 方剂组成与依据（2026-12-29）

在贡献工作台打开方剂草稿，或新建知识并选择方剂。本人导入的草稿自动显示映射的组成原文和出处线索；手工草稿可粘贴原文。可从出处提取书名填入搜索框，核对已审核来源，添加片段、带位置的引文或已有摘录。出处文字本身不代表已核实的依据。

点击“解析组成”，逐味核对版本和用量。多候选须指定药材，缺少候选时可修改查询文字后重新匹配。共用依据只填入尚未选择的项。改选药材或依据后需重新勾选。点击“追加”只更改当前表单，仍可在方剂组成区复核。保存后形成版本和依据关联。已存在的药材不会被自动合并，未匹配或未确认的项目不写入。见 [K3 验收](../workflow/tasks/2026-12-29-k3.md)。

## K2 药材规范化和同名方（2026-12-29）

- 结构化导入时选“中药材”，或映射值为 HERB 的类型列。可另映射别名列。名称与别名做 Unicode NFKC、首尾去空白和连续空白压缩，比较时忽略字母大小写。保留炮制和部位描述，不拆词、不按拼音或相似度推断。
- 本人核对规范名、命中字段和版本后确认。多候选必须手选。已关联行可解除，旧版本不再公开时隐藏旧目标并提示重新核对。原始单元格不变。未命中且通过 K1 检查的新药材可带整理后的别名生成草稿。
- 方剂记录通过“对照同名方”查看本批同名记录及公开同名方入口。选择当前记录，根据组成或出处填写可区分名称后另名生成草稿。重复项可跳过、恢复，不合并正文、不创建正式引用或组成关系。
- 参见[契约](../../contracts/knowledge-imports.md)及[K2 验收记录](../workflow/tasks/2026-12-29-k2.md)。

## K1 结构化导入（2026-12-29）

贡献工作台 → 结构化导入 → 选择文件 → 核对字段和前五条样例 → 保存到待整理区 → 筛选待确认项 → 勾选生成草稿 → 打开稿件补充依据。支持返回“我的批次”继续处理。适配处方表的 chinese_name、composition、references 和空列，拼音等附加列可切换为仅保留原值。不要将出处文本当成已验证来源。参见[格式、状态和接口](../../contracts/knowledge-imports.md)。

原 /contribute/import 仍是直接创建最多 50 份草稿的小批量入口。新入口的批次与原文不进入公开检索、推荐或问答索引。验收见 [K1 记录](../workflow/tasks/2026-12-29-k1.md)。

2026-12-28 更新。KnowledgeDetailView 在正文后按版本查询[阅读自测](learning.md)，有投稿权限者可独立出题。换版或证据失效后不再出旧题。


## D61 / M7

KnowledgeService、KnowledgeProposals 在创建审核任务时写入版本或提案提交回执。ReviewService 按真实发布状态标明退回或已发布。 见[消息契约](../../contracts/messaging.md)。

## 全站搜索（2026-12-18）
KnowledgeListView 按类型、目录和标签限定本页搜索。全站搜索独立匹配标题、规范名、别名和有效标签，正式版本必须满足来源可见条件。

## 2026-12-18 第三阶段贡献与审核

工作台说明来源审核。KnowledgeDraftForm 在用户编辑规范名称时填入空白或跟随旧名称的标题。KnowledgeEditorView 和阅读器保留单独保存，可接续提交；提交失败保留服务器已保存的稿件。ReviewView 在预审确认后读取最新任务，领取失败可刷新重试，保留独立确认与手动领取。本人不能预审或领取自己的任务。

## 2026-12-18 第二阶段流程优化

顶部搜索全部知识，列表搜索保留类型、目录与标签。KnowledgeEvidence.test.ts 覆盖按预览返回的版本和范围定位、限制提示、版本切换丢弃旧响应。来源详情仍可单独查看。

## Q2 药材文本与方剂（2026-12-16）

Java qa/application/FormulaRecognition 使用当前版本规范名、别名、formula_ingredients 和 RagEligibility。两个登录接口只读。按位置确认后，以药材集合交并比比较，失效组成不能部分参与。返回命中与缺少项的版本原文和定位，未识别项需要重新编辑。现有知识浏览、方剂比较和收藏接口保持不变。见[接口与类型](../../contracts/qa-retrieval.md)。

## Q1 检索资格与索引（2026-12-15）

发布和失效继续通过 IndexEvents 写入意图。IndexCommitService、IndexReadFence 及代次检查共同使用 RagEligibility 复核来源、知识及关系端点。任务显示单路成功时仍需等待同快照配对和代次激活。详见[问答模块](qa.md)。

## Q1第三批接入（2026-12-14，本批验收完成）

普通审核与提案批准均保留SQL事件，不再以indexable初筛丢掉发布意图；知识停用同事务撤销当前指针和旧任务，重复停用不推进epoch。严格快照仍以RagEligibility、固定版本名称和SourceReader为依据。 证据见[第三批记录](../workflow/tasks/2026-12-14-q1-batch-three.md)。

## Q0严格RAG证据资格（2026-12-11）

新增application/RagEligibility、domain/RagEvidenceSnapshot、infrastructure/RagEvidenceRepository。require校验当前正式知识、作者/来源、严格用途授权、已审核阅读版和批准覆盖，通过SourceReader重建原文/locator/hash；eligible过滤最多50候选且无跨请求缓存，requireRelation重核真实关系、证据归属及两端版本。公开阅读PublishedKnowledge保持兼容。RagEligibilityIntegrationTest及共享来源/知识测试链纳入Test-Policy；验证与边界见[Q0任务](../workflow/tasks/2026-12-11-core-mainline-q0.md)。

## P2知识投稿与范围审核（2026-12-01）

KnowledgeService、KnowledgeProposals、KnowledgeReading使用knowledge:submit处理稿件、提案、导入和引用追加。私有草稿/版本/提案及已绑定版本的反馈按有效专业范围过滤，不以旧knowledge:review全局放行；未绑定版本的知识申请只保留本人读取。提交时对冻结正文初判专业主题，投稿页补充、审核页专业预审确认，正式决定检查所需范围并保存授权/分项意见快照。

publicationReady、indexable、来源证据和公开可见性原门禁保持；未实现AI索引执行器或新增科普流程。接口与准确测试见[专业审核契约](../../contracts/professional-review.md)、[P2记录](../workflow/tasks/2026-12-01-role-permission-p2.md)。

社区文章冻结审核视图现带topics，ReviewView通过TopicLinks显示待审版本的Tag；知识条目/专业审核规则不变。版本关联与公开隔离归社区模块，见community.md和contracts/community-topics.md；新增字段没有自动授予ADMIN社区审核权。

## 当前目录视觉方案（2026-11-30，D23，待用户确认）

仅/knowledge目录页按认可设计重构为类型侧栏、独立古籍横幅、六类快捷入口、紧凑知识列表与阅读辅助栏。KnowledgeListView复用原search/typeQuery/refresh和真实列表/目录/标签API；快捷入口与侧栏同步查询参数，关键词/跨类型标签保留，切类型清目录/分页。最近更新仍由后端固定，不假造热门/推荐筛选。

KnowledgeCatalogCard新增可选compact/illustration参数，保留全部原名称、别名、目录、版本、药性药味、组成、出处、标签、关联、依据和比较操作；准确药材图优先，主题插画标明性质，失败不影响阅读或比较。右栏只复用items和已提供的evidence，不额外请求详情、不制造浏览记录。正文、来源、权限、数据库和审核规则未改；详情与比较工作台仅做消费者回归，不做视觉重构。

样式入口knowledge-center.css只作用于本页；既有library.css/stage.css保留。最终素材knowledge-library-hero-v2.webp，来源与差异见docs/workflow/tasks/2026-11-30-knowledge-design.md。完整前端51文件236项通过，后补分页/最终调整专项5文件21项及最终构建通过；不将两次结果合称最终全量237项通过。

第二版验收更新（2026-11-27）：六类型真实草稿、跨资料多引文、手机选文直接整理、知识审核、他人独立提案审核发布及固定版本引用定位已通过浏览器验收；新建提案保存跳转后busy释放与审核通知提案路径已修复。准确命令及分次结果见[交付验收](../workflow/tasks/2026-11-26-source-reading/acceptance.md)。

来源阅读V2集成（2026-11-26）：KnowledgeReading提供真实条目匹配、个人摘录追加与授权引文预览；KnowledgeProposals保存独立提案，所有贡献者可建议修订，审核前不改原作者草稿/正式资源，批准时检查当前正式基线及作者是否已有待审/草稿，并保留资源owner。KnowledgeDtos.Evidence补充parseRunId/readingEditionId/locator/quoteHash/excerptId，服务端按规范原文重建引用；新增草稿更新expectedVersion，复制修订保留历史锚点。既有六类型结构化字段、目录/标签规则继续复用。实际通过与未验证范围见DEVELOPMENT_STATE。

## 当前分类体系（V10，2026-11-25）

用户授权本轮完整业务重构，取代下方视觉任务“不改后端”的历史限制。固定六类型 + 类型专属动态目录 + 跨类型通用标签。KnowledgeTaxonomy / KnowledgeTaxonomyController维护目录、标签、权限和版本锁；复用content_categories/content_tags/revision_tags。公开目录按type过滤启用且非归档项；写入和筛选拒绝跨类型、停用或历史目录。KnowledgeService提交/审核批准复查有效性，标签随草稿保存与修订复制，tagId及标签名称可检索。来源/正式版本/收藏原规则不变。

V10归档旧知识目录，保留ID/名称与旧版本分类引用、正文和标签关联，不猜测医学子类；新修订不继承不可选目录。数据库类型CHECK、同类型名称唯一、索引、新赋值触发器和目录身份不可变；目录/标签lock_version及knowledge:taxonomy:manage权限，只有ADMIN默认获得，不含知识审核权限。

KnowledgeListView改为标题下横向目录，切类型清目录/分页、全部隐藏；通用标签跨类型保留。KnowledgeEditorView只能选当前类型目录并维护标签；VersionCompare/KnowledgeRead呈现标签及差异。KnowledgeTaxonomyAdminView、taxonomyApi用于/admin/knowledge/categories，停用保留历史，无删除。

API和兼容见[分类契约](../../contracts/knowledge-taxonomy.md)。新增KnowledgeTaxonomyIntegrationTest / KnowledgeTaxonomyMigrationTest、KnowledgeTaxonomyAdminView.test / KnowledgeEditorView.test，增补目录回归；真实frontend/e2e/knowledge-taxonomy.spec.ts只在显式隔离环境启用。测试策略纳入knowledge/content共享回归簇。本轮记录见docs/workflow/tasks/2026-11-25-knowledge-taxonomy.md。

状态：第二阶段知识贡献、审核发布、浏览、纠错及方剂比较已实现；RAG/向量/图谱仍是后续阶段。详细依据：第二阶段 spec 与 `docs/10-第二阶段实现与验收.md`。

## 实现与数据

KnowledgeController / KnowledgeDtos → KnowledgeService，复用 ContentSupport 与 common/PublishedKnowledge。前端 modules/knowledge/api.ts 定义接口/类型，KnowledgeListView、KnowledgeDetailView、KnowledgeEditorView、ImportView、FormulaCompareView 为主要入口。

knowledge_entries / knowledge_aliases 保存正式名称；V5 的 knowledge_revision_names / knowledge_revision_aliases 保存候选版本名称，不允许草稿覆盖正式名。herb_profiles、formula_profiles、formula_ingredients、knowledge_relations 绑定结构化事实；公共版本和证据仍在 content_revisions / revision_evidence。

## 业务链与不变量

贡献者创建/编辑草稿 → 附加可追溯依据及结构化事实 → 提交冻结 → 专业审核 → 发布正式指针 → 知识中心读取。修订、新候选名称与旧公开内容隔离；发布事务创建待处理索引任务，但当前没有实际 RAG 检索能力。

已发布读取必须检查版本和来源有效性，影响收藏、历史、通用资源详情等消费者。纠错不能借详情获取重复增加浏览计数；方剂解析/匹配/比较的输出不作为诊断或医学正确概率。

## 接口与验证

`/knowledge/categories`、`/knowledge`、`/contributions/knowledge`、`/knowledge/{id}` 下 relations/draft/revise 等，以及 `/formulas/*`；精确操作和输入由 KnowledgeController、KnowledgeDtos、前端 api.ts 交叉核对，不以旧契约总表代替。

KnowledgeWorkflowIntegrationTest、editor.test.ts、KnowledgeDetailView.test.ts；联动 SourceWorkflowIntegrationTest、PersonalCenterIntegrationTest 和审核组件测试。验证草稿隔离、审核/发布、别名版本、依据失效、公开详情及纠错副作用；真实链路按 stage-two.spec.ts 选择。

## 2026-11-24 视觉入口补充

KnowledgeListView 保留查询参数/分类/分页，增加类型索引与记录卡。KnowledgeDetailView 用知识正文与阅读导航两栏组合；KnowledgeRead 增加可选 anchorPrefix，仅正式详情传入，审核/版本比较不生成重复页面锚点。贡献工作台、审核与任务复用 StatusBadge，状态值和操作条件不变。样式仍由 stage.css 管理，无API、表结构或审核规则变动。

## 2026-11-25 数字本草图书馆

- 目录改为突出搜索、单套六类型导航、后台真实共享分类与分页。KnowledgeCatalogCard 按类型展示药材属性、方剂组成/出处、概念定义/关联、功效/症状/经络轻量条目；library.css 只覆盖本次页面。无图片字段时不生成鉴别图。
- KnowledgeCatalogEntry 补充现有搜索响应已含的可选结构字段；不改服务端契约、不逐条请求详情增加浏览记录。当前分类只有 id/name/code，无类型映射或层级；排序由后端固定为最近更新。
- formulaShelf 是账号隔离的内存选择，最多3项，跨目录/详情/比较及搜索分页保留，刷新清空；账号变化同步清除。FormulaSelectionBar 共用选择/移除/清空反馈。比较仍请求原 /formulas/compare，依据真实药材 resource ID 标识共同/差异组成，保留原始角色、用量、依据索引。
- 正式详情保留收藏、版本对照、纠错、审核者停用；按实际章节生成导航，异步载入后处理来源锚点，403/404统一为不泄露存在性的不可访问提示。正文仍按现有纯文本格式安全展示，不擅自解释成 Markdown。
- 新回归：KnowledgeCatalogCard/KnowledgeListView/FormulaCompareView/formulaShelf.test.ts，增补 KnowledgeDetailView.test.ts；知识目录文件仍命中现有 knowledge 前端回归簇，未改变 Test-Policy 的依赖规则。
- 新 opt-in E2E：frontend/e2e/knowledge-library.spec.ts。只有显式 KNOWLEDGE_LIBRARY_ACCEPTANCE_ROOT 且5175、隔离数据库路径/端口检查通过才允许注册及审核发布验收记录；普通 test:e2e 默认跳过该写入场景。实测记录见 docs/workflow/tasks/2026-11-25-knowledge-library.md。

## 2026-11-25 第二轮精细化

- KnowledgeCatalogCard 改为浅白底、核心属性浅绿块、同排等高与底部操作对齐；名称保留换行，长别名可展开，类型与目录分开标注，主链接扩大点击范围且避让来源/关联/比较等独立操作。KnowledgeTypeIcon 仅知识导航使用，不改变首页/社区图标。
- 用户提供并允许使用 img/黄芪.png、img/陈皮.png，复制到 assets/herbs/；herbImages.ts 仅按 HERB + 完全匹配规范名选择参考照片，无图时无占位。当前接口仍无图片字段或审核附件关系，这两张图不宣称属于某知识版本的审核附件，也不按别名、近似名或标题推断图片。
- KnowledgeEvidence.vue 抽取已提供的资料名、原文定位、摘录、知识版本及原资料路由，纯文本渲染、无额外资料请求；可用于后续引用展示，但本次无RAG功能。KnowledgeRead 复用它；详情目录按真实章节追踪当前位置，关联依据支持定位到具体证据，版本与纠错归入质量维护区域，权限条件不变。
- 比较成功后收起候选、自动聚焦/定位结果，调整对象恢复原搜索/分页/已选；变更对象清除旧结果。三类ID组成标记及图例，支持仅隐藏共同药材；不比较疗效或按名称合并，不改变原始组成。表格内双向滚动固定表头与维度列。选择store和刷新清空策略未改。
- 新测试 KnowledgeEvidence.test.ts，增补 FormulaCompareView.test.ts；现有knowledge测试簇会自动覆盖，无新增生产接口/数据表或测试策略依赖规则。完整文件、截图及本轮证据见 docs/workflow/tasks/2026-11-25-knowledge-polish.md。
