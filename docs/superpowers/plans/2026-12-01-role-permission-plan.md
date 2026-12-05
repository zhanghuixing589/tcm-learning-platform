# 角色权限重构实施计划

**最新完成状态（2026-12-04）：P0—P6在当前开发测试库全部完成。** P6已执行显式账号映射、旧模板停用、数据完整性与安全回退、会话及最终10项浏览器验收；原阶段中的“未进入后续”均为当时快照。真实部署仍需其自身资质/用途核实；未实现业务仍明确关闭。见[P6切换记录](../../workflow/tasks/2026-12-04-role-permission-p6-cutover.md)。

> 执行方式：后续按 executing-plans 技能逐阶段实施并记录验收；默认单代理，不因本计划启动子代理、提交、推送或业务开发。

**目标：** 在现有权限、来源、知识、审核、文件与阅读能力上完成角色职责拆分，并解除知识来源准入与科普发布的耦合。

**业务依据：** [2026-12-01角色权限设计](../specs/2026-12-01-role-permission-design.md)。本文仅安排实现依赖、复用点、修改文件、测试和开放门槛，不重新定义该设计的业务规则。

**架构与技术：** 保持 Java/Spring Boot、MySQL/Flyway、Vue/TypeScript、现有 RBAC 和异步任务体系。角色与权限数据、专业范围、独立科普实体按追加迁移实现；审核复用现有任务与事件编排；文件和安全阅读处理复用现有实现，拆开业务授权和状态。

**核查基线：** 2026-12-01，main / 5901aac6。开始时已有 DECISIONS.md、DEVELOPMENT_STATE.md、MODULE_INDEX.md、docs/modules/identity.md 的修改和本次业务设计新文件；均属于前轮成果，原样保留。本次只新增本计划，未执行测试或改变运行数据。

## 一 已有能力与本次工作分类

路径均相对项目根目录。B 表示 backend/src/main/java/cn/tcm/platform，F 表示 frontend/src，J 表示 backend/src/test/java/cn/tcm/platform；后文文件清单按此展开。

| 定向核查入口 | 已有能力，应直接复用 | 本次需改或新增 |
|---|---|---|
| B/identity/api/IdentityDtos.java；application/IdentityService.java；infrastructure/IdentityMapper.java | 用户角色多对多、权限并集、贡献申请、角色变更审计、禁止修改自身管理角色、账号升序锁 | 新角色枚举/校验/筛选，替换最多4角色限制，目标权限模板，旧权限逐项切换 |
| B/identity/infrastructure/TokenService.java、SecurityConfiguration.java；F/shared/stores/session.ts | JWT不携带角色权限；每次请求查询当前数据库权限；会话/凭据版本校验；reload与跨标签会话清理 | 验证撤权对旧token即时生效；补齐前端权限失效后的提示和数据清理，不重建认证体系 |
| V1、V2、V7/V8 Java迁移、V9—V17 SQL迁移 | RBAC表、审核任务/事件、来源/知识版本、文件授权、阅读版本、话题 | 当前最新SQL为V17；后续新增角色、专业范围、科普实体及审核目标兼容迁移，实施时重查最新版本再编号 |
| B/source/SourceFiles.java、SourceObjectStore.java、SourceImportService.java | 哈希去重、每上传者授权、MinIO/LOCAL兼容、确认幂等、受控文件校验 | 上传鉴权与业务用途分离；同一文件关联两类对象；不能重写已有对象存储或新增第二套上传器 |
| B/source/SourceService.java、SourceAccess.java、SourceRights.java | 来源草稿冻结、版权声明、四项授权、版本覆盖、停用传播 | source:submit/source:review消费者切换，专业范围与私有来源访问门禁，科普不再复用来源状态 |
| B/source/SourceJobs.java、SourceParser.java、SourceInputController.java、SourceReadingData.java、SourceReader.java | 租约、心跳、旧回写防护、内部V2处理协议、安全阅读树、原件/衍生件、阅读进度 | 从来源身份中隔离可共享处理产物与科普访问；支持仅科普文件的处理，不伪造知识来源 |
| B/content/ReviewService.java、ReviewController.java、ReviewDtos.java | 任务领取、乐观锁、本人回避、重复决定保护、事务通知、冻结目标 | 来源/知识权限分开；专业范围门禁；独立科普运营任务和专业复核任务，不能共用一个通过状态 |
| B/knowledge/application/KnowledgeService.java、KnowledgeProposals.java、KnowledgeReading.java；B/source/SourceEvidence.java | 六类型知识、独立提案、引用定位与哈希、可发布检查、indexable和索引任务入队 | knowledge:submit和专业范围接入；保持证据、停用、提案、正式版与索引门禁 |
| F/modules/knowledge/ScienceCenterView.vue、api.ts、readerApi.ts | 科普目录搜索分页和阅读组件；当前直接调用已批准来源API | 改读独立已发布科普资源；新增投稿/运营管理及独立状态展示，复用阅读UI |
| B/community/application/CommunitySectionService.java、CommunityWriteGuard.java；infrastructure/CommunitySectionRepository.java | owner_id局部负责人、简介/规则维护、账号禁用撤销关系、写入幂等/锁序 | 新角色与关系权限区分、旧community:moderate消费者归属；未实现治理按原G1—G6对接 |
| B/account/application/PersonalCenterService.java；F/modules/admin/AdminUsersView.vue、modules/account/ContributionQualification.vue、qualificationState.ts | 本人完整角色、公开角色白名单、资格申请、权限说明和管理弹窗错误保留 | 新名称和细权限说明、筛选/授权表单、公开身份回归；不新增公开认证徽章 |

不重复实现：注册登录与刷新、对象存储、文档格式解析、引用溯源、通用通知/审计、来源版本冻结、独立知识修订提案。AI自动知识提取、真实RAG执行、推荐算法、学习测验、私信、圈内禁言踢人和新建圈子开放不在本计划新增范围。

## 二 实质冲突与最小解决方案

| 冲突及代码证据 | 最小处理 | 所在阶段 |
|---|---|---|
| IdentityDtos.Roles固定四角色正则和max=4，UserRoleFilter及AdminUsersView固定四类 | 扩展目标角色白名单与筛选；过渡期保留REVIEWER识别，不开放旧角色新授权；不重建RBAC | P1 |
| 来源和知识都用knowledge:review；SourceAccess/SourceRights/SourceFiles据其授予来源私有访问 | 同步切换提交、读取、审核与文件访问消费者；不能只修改ReviewService或前端路由 | P2 |
| review_tasks现有V11目标约束只允许revision/document/proposal三选一；同revision唯一 | 为科普冻结版本追加独立目标关联与任务用途维度，保留旧三类唯一约束；运营审核和专业复核分别有任务/意见，禁止塞入旧ARTICLE目标 | P4 |
| source_reading_editions、解析批次及jobs租约强绑定document_id，多个复合外键被证据使用 | 先抽离文件处理/阅读产物访问适配，再接科普；追加兼容关联，保留旧document/parse/edition/证据ID，不用“隐藏来源记录”给科普凑处理身份 | P3 |
| ScienceCenterView及其测试明确以approved=true来源为书架 | 独立科普实体/API就绪后一次切换目录；空目录如实空态；无逐项用途依据不能自动导入发布 | P4/P6 |
| community:moderate同时承担旧ARTICLE审核等能力，新治理角色不能整包继承 | 按调用者拆清兼容路径；旧文章目标/历史保留；未映射前阻止旧权限撤除，不自动将旧文章转科普书籍 | P5/P6 |
| 设计要求自然人独立，当前自审仅按user_id | 保留现有账号自审防线；明确核验输入不足时不宣称跨账号自然人独立已覆盖，依赖所需核验机制后再开放此类复核 | P2/P4 |

不因以上冲突重新讨论角色职责。数据/API细化只解决约束、锁序、兼容和调用方式，不增加业务能力。

## 三 阶段依赖与共同完成标准

执行顺序：P0 → P1 → P2 → P3 → P4 → P5 → P6。P5中的圈子关系回归可在P2后进行，但旧宽权限最终收敛须等待P4及旧文章归属核对。每阶段完成后保存差异审查、准确命令/结果和未覆盖项；当前计划不代替验收结果。

各阶段均须：先补能揭示该阶段风险的行为用例并确认失败，再最小实现；预览test-changed计划，执行选中套件；审查共享表、动态SQL和接口调用者；通过后更新contracts、MODULE_INDEX、对应模块文档、DEVELOPMENT_STATE。仅当新路径/依赖影响测试选择时修改Test-Policy，并补workflow测试。提交和推送由当次用户指令决定，不把本计划当成授权。

## 四 P0 固化兼容清单与切换前置条件

**状态：2026-12-01已完成P0核查与清单交付，尚未执行P1。** [完整检查点](../../workflow/tasks/2026-12-01-role-permission-p0.md)包含逐消费者迁移表、数据库约束、账号/用途脱敏清单、API差异和测试缺口。891账号与44来源均未自动映射或发布；实际职责/用途核实留作P6门槛。代码、API、迁移和账号未修改。

**范围：** 仅核对相关模块和形成实施所需清单。复用本计划一、二节，不再生成业务设计。

**文件：** 上述身份、source/content/knowledge/community入口；scripts/Test-Policy.ps1；contracts/README.md、source-reading-v2.md；docs/modules/{identity,source,content,knowledge,community,account}.md。

- [x] 在上述目录定向列出contribution:submit、knowledge:review、community:moderate、REVIEWER/ADMIN角色硬编码、前端菜单/路由及测试夹具使用点，逐项标注迁移阶段。
- [x] 对V1—V17及Java V7/V8核查目标唯一约束、复合外键、Flyway升级测试入口；实施时与最新版本比对，不提前占用迁移序号。
- [x] 生成脱敏逐账号职责映射和既有来源用途核对清单；仅保存必要ID、关系与摘要，不复制凭据或私人正文，不改账号。目标职责/用途标记待核实，不自动推断。
- [x] 将设计第十三节所列输入挂到具体阶段：未影响当前切片的项目不阻止前进；影响专业授权、专业复核或旧权限撤除的项目只阻止对应写入口开放。
- [x] 定稿实施用数据/API差异清单：旧字段兼容、错误类别、分页、任务目标和版本参数、授权变化后的旧页面行为；沿用当前ApiResponse、字符串ID、UTC和分页约定。

**验收：** 每个旧权限消费者有明确去向；不存在自动扩权/自动发布映射；专业授予、学习审核及旧ARTICLE归属缺项有可定位的开放门槛。

**测试：** 不执行业务写入。使用命令A预览；核查已有用例能复用的行为和新增缺口。单独输出基线通过/失败/未执行记录，不把历史测试数量作为当前基线。

**本次结果：** 定向扫描72处/30业务文件，33个测试/夹具文件；实例只读核查80项相关约束，成功迁移版本V1—V17，来源44/文件29/依据41/任务40，自审分配记录0。PlanOnly仅选中文档、missingCoverage为空；10项脱敏/清单/阶段/链接/格式检查及git diff --check通过，runtime证据忽略规则通过。未跑业务测试/构建/E2E，未执行迁移。普通查询聚合错误已通过缩小诊断并改纯聚合计数修正，未改SQL模式。遗留输入按检查点第五节分别关联P2/P4/P5/P6，不阻塞P1基础兼容。

## 五 P1 新角色与权限基础及客户端兼容

**状态：2026-12-01已完成。** [P1完整记录](../../workflow/tasks/2026-12-01-role-permission-p1.md)。V18、角色筛选/授权兼容、私有角色显示与撤权处理已落地；旧账号未批量迁移。新专业角色的knowledge:review映射延至P2范围门禁接入时激活，P1不提前开放旧宽审核路由。

**依赖：** P0；此阶段只提供基础结构，不宣称专业范围或科普流程已完成。

**修改：** B/identity/api/IdentityDtos.java、application/IdentityService.java、infrastructure/IdentityMapper.java、SecurityConfiguration.java；F/modules/admin/AdminUsersView.vue、shared/api/types.ts、shared/stores/session.ts、router/access.ts；F/modules/account/{ContributionQualification.vue,qualificationState.ts,ProfileHero.vue}；B/account/application/PersonalCenterService.java中实际受影响处。

**新增：** 追加角色/权限字典迁移；J/RolePermissionMigrationTest.java。复用sys_roles/sys_permissions等表，不新建并行角色体系。TokenService只在实际验证发现缺陷时调整，当前token不含角色，不必为此重写签发逻辑。

- [x] 扩展角色校验与管理筛选，保留旧REVIEWER历史显示；未知角色拒绝；保护LEARNER基础身份、不可自改管理角色及现有锁序。
- [x] 新增目标权限模板，但不把旧REVIEWER批量映射为多个角色，不给ADMIN附带业务审核权；未接入的权限只作为字典，不暴露可用功能。
- [x] 同步后台标签、角色筛选、授权弹窗与私人资格说明；公开角色继续采用现有白名单，未开放后台能力不出现在公开作者身份。
- [x] 复用每次请求查当前权限；增加旧token撤权、会话refresh、双标签和页面reload用例。前端显示滞后不能导致服务端放行，403后不能保留可提交的旧操作状态；权限不变的refresh保留编辑输入。
- [x] 追加迁移用例覆盖空库、V17升级、重复migrate、原四角色与历史引用保留；角色代码按code查询，不硬编码新角色数字ID。

**验收：** 目标角色可正确识别，角色组合不越权；新角色未获得未实现业务；撤权不需等JWT自然过期才生效；未改变登录/刷新30天绝对期限或公开身份边界。

**测试：** 扩展J/IdentityIntegrationTest.java、SessionExpirationTest.java、PersonalCenterIntegrationTest.java；F/modules/admin/AdminUsersView.test.ts、modules/account/ContributionQualification.test.ts、router/access.test.ts、shared/api/client.test.ts。新迁移测试复用KnowledgeTaxonomyMigrationTest的独立schema模式，不修改开发库账号。阶段结尾执行A→B；浏览器用user-search.spec.ts/account.spec.ts中相关场景并追加角色撤销专项。

**本次验收：** 完整后端229项228通过/1旧REVIEWER新授夹具失败，修正后CommunityConcurrencyTest 15项全通过；后端生产代码未再变化，不伪称单次229全部通过。最终前端62文件279项通过，vue-tsc/Vite通过（Vite38.55秒）；AI62通过/10跳过；JAR打包通过。真实Edge专项1项通过（最终总1.7分钟），含六角色、筛选、隐私、旧token403、失效编辑器、双标签刷新及390px布局。P0既有891账号角色/状态、44来源已记录字段对比差异0。证据、失败历史与环境限制见P1记录；P2未实施，专业范围、真实职责核验和后续业务按既定阶段继续。

## 六 P2 专业范围与来源知识权限接入

**状态：2026-12-02已完成P2。** 已按设计及D35接入专业授权、独立目录、三步归类、范围门禁及决策快照，保留原冻结/版权/发布门禁。恢复核查确认上次实现已落地，补齐最终浏览器验收；未进入P3。详见[P2检查点](../../workflow/tasks/2026-12-01-role-permission-p2.md)。

**依赖：** P1；有效主题、操作授权及核验输入具备后才能开放新专业决策。

**修改：** B/source/{SourceAccess,SourceRights,SourceFiles,SourceService,SourceImportService,SourceReader}.java；B/knowledge/application/{KnowledgeService,KnowledgeProposals,KnowledgeReading}.java；B/content/{ReviewService,ReviewDtos}.java；F/modules/knowledge/{WorkbenchView,SourceWizardView,SourceOverviewView,SourceReaderView,ReviewsView,ReviewView,KnowledgeProposalView}.vue、api.ts、readerApi.ts；F/router/index.ts。

**新增：** B/identity/application/ProfessionalAuthorizationService.java及专业范围记录的追加迁移；J/ProfessionalAuthorizationIntegrationTest.java。服务集中核验授权，不在来源/知识/科普各写一套。管理API与页面仅接设计规定的显式核验授权，不扩展自助申请中心。

- [x] 建立用户、主题、操作、有效期、状态、依据、核验人和版本记录，复用现有审计；具体字段与索引按P0契约清单落地。
- [x] 任务保存所需范围，审核决定保存实际授权快照；同一授权服务用于列表过滤、详情、领取及事务内决定复核，不仅在领取时检查。
- [x] 将来源投稿/审核与知识投稿/审核分别切入对应权限，包含旧来源私有读取、文件下载、摘录整理、提案和技术重试调用者；旧宽权限兼容限制在尚未切换的明确消费者。
- [x] 保留review_tasks、review_events、冻结正文、版权/覆盖校验、自审与通知事务。范围授权撤回与审核并发按锁内重查处理，沿用可控Clock验证边界。
- [x] 原知识发布与提案批准的publicationReady/indexable门禁不改；来源批准不生成知识或索引任务。SOURCE与KNOWLEDGE_PROPOSAL的列表/详情不能因权限分开而遗漏。
- [x] 更新原REVIEWER测试夹具为对应新角色和必要有效范围，另保留旧角色兼容、过期授权及无范围拒绝用例，不能给全部测试账号补通配授权掩盖问题。

**验收：** 超主题/超操作、到期、撤销、无范围、自审及越权直接调用均被拒绝；来源和知识仍可分别完成原主流程；公开引用定位与来源失效链保持。多主题所需意见缺失时不能放行。

**测试：** 扩展J/SourceWorkflowIntegrationTest、SourceReadingIntegrationTest、KnowledgeWorkflowIntegrationTest、KnowledgeProposalIntegrationTest、PersonalCenterIntegrationTest；新增专业授权集成类。复用SourceReaderView.test.ts、ReviewView.test.ts、SourceWizardView.test.ts及router/access.test.ts。执行A→B；浏览器专项基于source-reading.spec.ts与stage-two.spec.ts验证真实投稿、自审拒绝、范围不符、授权撤回及quote-only证据，保留原来源/知识流程。

**本次验收：** 完整后端239项中235通过，4项夹具问题修正后，最终相关118项全部通过（含9项专业授权、迁移升级及并发）。前端完整64文件285项通过，末次变更7文件25项通过，vue-tsc/Vite及JAR打包通过；AI62通过/10跳过；workflow55断言通过。2026-12-02最终Edge专项1项通过（总1.4分钟），覆盖真实文件投稿、专业归类/准入、知识发布、quote-only溯源、跨领域403/404及页面隔离、撤权旧token/旧表单拒绝、本人回避和390px布局。P0记录的891账号角色/状态、44来源原字段再次只读核对差异0；不将分次结果写成单次完整回归全绿。失败历史、准确命令及证据见P2检查点。

**遗留边界：** ADMIN须依据真实材料维护目录与有效专业范围，不自动授予医学资格或补造历史授权；跨账号自然人识别仍未实现。旧来源与科普目录/实体的分离按P3/P4继续，不在P2提前切换。P2无未解决代码阻塞，未提交推送。

## 七 P3 独立科普实体与共享文件阅读基础

**状态：2026-12-02已完成P3。** 已交付独立科普身份/不可变修订、独立处理租约、固定文件产物复用、科普对象读取及进度隔离；保留旧来源/证据ID及读取适配。自审修复阅读响应跨修订竞争。审核/发布和目录切换未提前开放。准确分次结果见[P3检查点](../../workflow/tasks/2026-12-02-role-permission-p3.md)。

**依赖：** P2。此阶段解决数据和处理依赖，不切换用户科普目录，不开放未完成审核发布入口。

**新增：** B/science/ScienceController.java、ScienceService.java、ScienceRepository.java、ScienceReader.java；B/source/ReadingProductAccess.java；F/modules/knowledge/scienceApi.ts；V21科普资源/修订及文件阅读产物兼容关联迁移；J/ScienceMigrationTest.java、ScienceResourceIntegrationTest.java、science/ScienceReaderTest.java；frontend/e2e/science-foundation.spec.ts。

**复用和修改：** SourceFiles/SourceObjectStore的文件读取与上传校验，SourceParser的V2结果接收、SourceReadingData的安全结构校验、SourceJobs/SourceInputController的租约控制；SourceReader的阅读树/定位查询中可共享部分。改动与旧源适配集中在这些入口，不复制Python解析器和存储实现。

- [x] 新建科普资源身份与不可变修订，关联file_id；版权用途、投稿审核、专业复核和发布状态在科普侧保存，不借来源review_state表达科普状态。
- [x] 按设计允许的公共处理产物层完成技术抽取：区分业务任务目标与文件处理产物，给新科普版本提供处理身份和固定产物关联；旧document/parse/edition关联保持兼容，不批量重编号。
- [x] 在修改SourceJobs前先补来源和科普的claim/heartbeat/input/complete行为用例；同样文件、不同业务目标的任务不得相互覆盖指针。不存在“只新增科普文件，却必须创建可审核来源”的前置条件。
- [x] file_id/哈希和固定处理版本匹配后才能复用产物。上传者文件授权继续按用户保存；新科普阅读/下载必须由科普对象鉴权，不调用来源privileged路径借权读取。
- [x] 科普与来源分别维护可见性与用途授权；普通来源停用不以共享文件为由直接改变科普发布，普通运营下架也不改变来源准入；共享文件风险走显式影响记录和对应复核。
- [x] 旧证据仍使用原固定parse/edition/block/locator；保留来源读取适配器。新增科普进度以科普业务对象隔离，旧来源阅读进度不强行合并或覆盖。

**验收：** 同一文件只存一份受控原件但可创建两个业务对象；仅科普上传可完成处理；两类授权分别生效；原有知识引用仍定位原版本；过期租约、错误目标及晚到结果不能回写；未审核科普不可公开读取。

**测试：** 新增ScienceMigrationTest覆盖V17升级后的各阶段增量及空库，验证旧复合外键/来源证据摘要不变；扩展SourceProcessingIntegrationTest、SourceParserBundleTest、SourceReadingIntegrationTest、SourceObjectStoreTest、SourceValidationV2Test。新增ScienceResourceIntegrationTest验证双用途/仅科普/跨对象拒绝。执行A→B；若V2处理协议输出改变，还必须运行原AI processing/reader测试，并同步Java bundle消费者；无协议变化则继续复用既有协议。

**验证结果：** 完整后端252项224通过/2统计夹具失败/26并行编译输出冲突错误（29:45），修正后串行55项全部通过（5:03），覆盖全部失败范围、新科普读取/修订竞争及双业务任务隔离；不宣称单次全量全部通过。迁移V17逐阶段升级/空库及旧证据摘要、复合外键通过。前端64文件288项、vue-tsc/Vite、AI62通过/10跳过、workflow58断言通过。最终JAR8.452秒成功，最终真实Edge专项1项13.3秒通过；P0的891账号角色/状态和44来源原字段只读差异0。日志保留在runtime/role-permission-p0/p3-*。

**遗留边界：** 无P3代码阻塞。现有目录仍沿用来源，P4才接运营审核、专业复核、显式发布及目录切换；共享文件风险当前仅提供显式影响记录基础，不宣称后续处置流程已完成。未确认的P4复核触发/分歧/重审分支保持不可发布，不在P3补造规则。未提交推送，未自动迁移历史用途或账号。

## 八 P4 科普运营审核专业复核与显式发布

**状态：2026-12-03已完成。** P3及其最终哈希/测试已核对。用户已补齐设计第十三节的风险分级、分歧、版本重审及下架复核输入；按更新后的既有设计执行，不重新生成方案。[本阶段检查点](../../workflow/tasks/2026-12-02-role-permission-p4.md)。

**依赖：** P3数据及阅读基础通过；P2专业授权服务可用。

**修改：** B/content/{ReviewService,ReviewController,ReviewDtos}.java，新增科普任务目标约束的迁移；B/science/ScienceService.java、ScienceController.java；F/modules/knowledge/{ScienceCenterView,ReviewsView,ReviewView}.vue、scienceApi.ts；F/router/index.ts与实际工作空间导航。

**新增：** B/science/ScienceReviewService.java；F/modules/knowledge/ScienceEditorView.vue、ScienceOperationsView.vue、ScienceOverviewView.vue；J/ScienceReviewIntegrationTest.java、SciencePublicationIntegrationTest.java；frontend/e2e/science-workflow.spec.ts。源阅读展示组件继续复用，业务数据通过科普API获取。

- [x] review_tasks追加科普冻结修订目标和用途，扩展当前三选一约束，保留原任务外键与唯一约束；同一科普修订的运营审核和专业复核不能互相覆盖。review_events沿用既有领取/批准/退回动作；专业范围意见另以版本化记录关联，不滥用SOURCE或ARTICLE类型。
- [x] 复用领取、锁版本、本人回避、事务审计和结果通知；运营提交转审只能建立任务，不能自行写专业通过结果。专业意见绑定当前提交版本及操作范围。
- [x] 审核通过仅更新审核状态；发布由独立显式命令执行，事务内重查批准版本、必需专业意见、版权授权、对象当前版本和操作权限。重放同一决定/发布不得重复通知或改变版本。
- [x] 落实已确认的低/一般/高/未知内容风险、确定性强制复核、运营免审依据及规则版本；结论复用逐项匹配当前版本/范围/依据/授权/有效性，来源批准不能免审。
- [x] 落实错误/缺证退回、同主题独立争议及跨主题联合复核；ADMIN仅协调有范围且回避原参与者的任务，所有主题通过才能解阻断，不计角色数或多数票。
- [x] 实质内容/来源授权变化新建不可变版本并重审，保留有效旧发布版；纯运营配置独立审计；旧版风险立即限制或下架。
- [x] 运营下架记录事件并通知；按事件单一进行中复核、再申请须新证据，运营回避原下架人、医学争议交专业范围者；允许恢复仅解除阻断，恢复仍须显式校验，显式跨业务失效继续复用来源门禁及传播。
- [x] 将ScienceCenterView数据源替换为独立已发布科普API；来源/知识工作台继续查询来源，不移除来源溯源入口。目录搜索/分类/分页、书目与阅读/下载按新对象权限回归。
- [x] 未核实用途的历史来源不自动转发布；切换后没有资源时显示真实空态。新路由用稳定科普resource/revision身份，旧/sources路由保持来源语义。

**验收：** 来源批准不会上科普书架；专业复核批准不会自动发布；运营不能审来源，专业不能直接发布；待复核/缺证/争议、未知风险、旧版本、本人任务及复用条件不匹配均不可发布。低风险免审有判定/依据/规则记录，高风险不能由运营降级；争议有独立且足够覆盖的复核者。新版本失败不影响有效旧发布，下架/复核不自动恢复；旧事件不能覆盖新发布，单事件申请及新证据约束生效。普通科普下架不误停独立来源；共享失效显式指定对象、逐业务鉴权并保留传播审计。

**测试：** ScienceReviewIntegrationTest覆盖任务目标唯一性、并发领取/决定、过期lockVersion、撤权、自审和通知回滚；SciencePublicationIntegrationTest覆盖两类批准不发布、显式发布、下架、旧版本回写及双用途独立。扩展ScienceCenterView.test.ts、ReviewView.test.ts与新增编辑/运营组件测试。执行A→B；浏览器执行命令D，真实完成投稿→运营转审→专业复核→显式发布→目录阅读→下架，并验证来源主链仍可用。

**本次结果：** 上次续跑97项95通过、2夹具失败；修正后最新科普迁移/审核/发布/安全/并发/通知回滚20项全通过。前端相关23项、vue-tsc/Vite及最终JAR通过；Edge来源/知识兼容、科普基础2项通过，P4完整链修正下拉框定位及异步等待后1项34.3秒通过。桌面/390px截图已核对，P0的891账号及44来源已记录字段差异0。此前全量与分次结果、失败和本次命令保留在[检查点](../../workflow/tasks/2026-12-02-role-permission-p4.md)，不宣称单次完整回归通过。未进入P5/P6，未提交推送。

## 九 P5 社区细权限与圈子关系兼容接入

**状态：2026-12-04已完成。** P4已核对完成；本轮只接入既有圈子维护与独立置顶权限，旧ARTICLE归属未确认时保留受控兼容。见[P5检查点](../../workflow/tasks/2026-12-03-role-permission-p5.md)。不进入P6或完整G1—G6。

**依赖：** P2；最终兼容收敛依赖P4及旧ARTICLE消费者映射。

**修改：** B/community/application/{CommunitySectionService,CommunityPostService,CommunityArticleService,CommunityWriteGuard,CommunityPolicyService}.java、infrastructure/CommunitySectionRepository.java中确实受权限变化影响处；B/content/ReviewService.java旧ARTICLE分支；F/modules/community及router中对应权限呈现；角色字典的追加迁移仅调整已确定的授权。

- [x] 依据P0清单区分旧文章审核、平台分区配置、政策配置和全站治理，逐个消费者确定新权限，不把community:moderate直接给所有治理员。
- [x] 复用owner_id、profile、置顶和账号禁用撤销关系；新增回归证明本圈授权不扩散到其他圈子，关系撤销后旧请求失败，不新增第七种全局角色或多人管理员系统。
- [x] 保留五个目的分区和旧内容路径；不恢复普通用户建圈，不把全站治理身份默认写成每个圈子的负责人。
- [x] G1—G6中尚未实现的案件、申诉、观察期和交接生命周期，继续由原治理计划承接，在相关包创建时消费本次细权限与专业授权服务。此阶段只交付角色/接口衔接与已有行为隔离，不重复实现整套治理，也不宣称未实现入口可用。
- [x] 旧ARTICLE审核归属未完成映射时保留受控旧路径及审计，不迁移文章正文或自动创建科普资源；此缺项阻止对应旧权限最终撤除。

**验收：** 圈子负责人只有本圈维护能力；无下架他人、全站禁用或专业准入权；治理新角色不附带旧文章审核宽权限；禁用与解禁后的关系行为保持；既有文章审核不被无依据换归属。

**测试：** 扩展CommunityWorkflowIntegrationTest、CommunityWriteGuardIntegrationTest、CommunityArticleIntegrationTest、CommunityConcurrencyTest、IdentityIntegrationTest；复用communityUi.test.ts及CommunitySectionsAdminView.test.ts。执行A→B；community-experience.spec.ts只跑关联场景并验证跨圈子拒绝，未实现G1—G6另按原计划验收。

**本次结果：** V25独立置顶细权限、精确圈子关系及旧ARTICLE受控兼容已验收。12月3日完整后端279项277通过/1基线失败/1文件占用错误，20项补验全通过；完整前端301项300通过/1超时，13项补验通过；类型检查、构建、JAR、AI62通过/10跳过及workflow65断言均有证据。12月4日核对428项输入和最终JAR未变，补齐Edge专项，增加加载完成断言后1项总21.3秒通过。原891账号、44来源已记录字段及五目的分区身份/负责人/状态无变化。详见[P5检查点](../../workflow/tasks/2026-12-03-role-permission-p5.md)，保留分次失败，不宣称一次全量通过。未进入P6或G1—G6，未提交推送。

## 十 P6 历史用途核对与旧权限切换验收

**2026-12-04最终状态：P6已完成（开发测试库，D38）。** 用户明确当前本地库全部为开发测试数据，允许保留部分并要求完成P6。1422账号清单中112个补内容运营，0个新增专业身份；68来源全保留SOURCE。V26旧模板停用、显式清单执行/幂等/回退、41表摘要、真实跨切换旧token/refresh、最终10项Edge均已验收。保留全部密码/内容/历史/原专业范围，不自动发布；替代下方上一轮人工待核限制，仅适用于当前私有开发库。已关闭的ARTICLE裁决及未实现业务继续显式保留边界，不作为旧宽权限兼容。详见[本轮任务](../../workflow/tasks/2026-12-04-role-permission-p6-cutover.md)。

**上一轮仅核实历史记录（2026-12-04，D37）：** 用户当时授权仅完成只读核对、逐项待核实草案、隔离合成迁移/幂等/权限边界/完整性/回退演练。文件整理已先行完成；旧ARTICLE历史查询保留、领取与裁决409暂停，来源界面依对象access。该轮独立开发及验证已完成，分次测试与人工事项维护于[P6核实清单](P6-migration-verification.md)。当时真实账号/用途迁移、撤旧权限和正式切换验收未执行，不据合成演练勾选完成；职责归属由D37确认。此历史记录不覆盖上方D38的后续授权及已完成切换。

**依赖：** P1—P5；P0职责/用途清单和设计第十三节中影响切换的输入齐备。

**修改：** 追加旧角色权限收敛迁移或经审查的幂等管理命令；IdentityService/IdentityMapper和仍有兼容的调用点；测试夹具；contracts、MODULE_INDEX、相关模块及DEVELOPMENT_STATE。不删除REVIEWER字典和历史审核身份。

- [x] 按逐账号清单授予已核实的目标角色及范围；无依据不迁移为多角色，不重置密码、不改写历史审核人与结论。
- [x] 按逐来源用途清单创建需要的科普对象，分别走对应审核/发布；迁移本身不代表通过，保留来源、证据和阅读ID。未核实记录保留来源用途，不批量发布。
- [x] 分批撤下旧REVIEWER权限及已无消费者的旧宽权限；未完成的学习/旧文章/目录配置权限保留明确兼容清单，不得以“六角色已新增”宣称切换完成。
- [x] 复核所有授权判定不再用旧宽权限OR新细权限长期兜底；用切换前token和刷新会话验证撤权、对象归属及新矩阵，校验私人/公开角色展示。
- [x] 发布前核对账号/文件授权/来源/修订/证据/审核历史的数量及稳定摘要，变化必须能对应清单；只使用隔离合成数据验证，清理仅限本次夹具。
- [x] 演练分阶段回退：关闭新写入口、保留已发生业务决定与审计、保留新增表，按审核后的映射恢复兼容服务；不能直接回滚权限表或重开旧版本科普来源目录导致重新泄露。

**验收：** 全链路目标矩阵、双用途独立、来源/知识回归、旧权限拒绝和历史可追溯均有本次证据；所有兼容项已关闭或显式阻塞，不能隐藏遗漏。未上线的RAG/治理/学习模块继续标注未实现。

**测试：** 执行A→B完整选中覆盖；阶段中有新改动后重新评估，不重复已通过且输入版本未变的检查。对迁移、并发撤权、来源失效传播必须使用真实MySQL；浏览器执行角色专项、source-reading、science-workflow及圈子权限专项，按实际影响选择，不默认全量E2E。

## 十一 测试命令与证据要求

以下均为后续实施命令，本次仅做计划预览与文档检查。PowerShell在项目根执行；B为计划选中套件的正式阶段检查，C/D是补充定向复现，不能替代B要求的覆盖。

### A 每阶段先预览

```powershell
./scripts/test-changed.ps1 -PlanOnly
```

预期：列出本阶段实际变更、backend/frontend/ai及missingCoverage。身份、contracts、迁移、测试源码变更通常扩大覆盖；scripts/Test-Policy.ps1将identity/global变化扩为全相关层，新Java测试源码触发全后端。不能因目标类少而按文件名缩掉安全回归。

### B 执行已审查的增量计划

```powershell
./scripts/test-changed.ps1
```

预期：选中测试和必要前端构建通过，日志/result.json保存在runtime/workflow的本次执行目录内。新增science模块目前不在test-module的ValidateSet内，新增路径默认保守降级全量；P3同步Test-Policy及test-module模块枚举、共享依赖和workflow.Tests后再评估是否建立专用选择，不先用不存在的science模块命令。

### C 定向复现及前端验证示例

```powershell
pwsh -NoProfile -File ./scripts/test-backend.ps1 -TestPattern IdentityIntegrationTest,SessionExpirationTest
npm.cmd --prefix frontend run test -- src/modules/admin/AdminUsersView.test.ts src/router/access.test.ts src/shared/api/client.test.ts
npm.cmd --prefix frontend run build
```

预期：指定用例通过、vue-tsc/Vite通过。后续新增测试类在本阶段文件落地后才加入TestPattern；不提前运行不存在的测试。新增Java测试导致的全后端覆盖仍通过B执行。Windows JAR占用或MinIO/MySQL未就绪时记录阻塞，按scripts/dev.ps1管理本地服务，不删库、不修改全局网络或超时掩盖失败。

### D 真实浏览器专项

```powershell
Get-Content -LiteralPath runtime/dev-services.json | ConvertFrom-Json | Select-Object name,pid,port
```

结合进程、监听端口和readiness确认当前三端；上述运行记录仅是定位线索，不等于服务存活。现有dev.ps1仅支持start/stop，必要时按其既有流程恢复，不调用不存在的status动作，不另起一套未知服务。设置E2E_BASE_URL为该次已核实的前端地址，在frontend目录执行：

```powershell
npx.cmd playwright test e2e/user-search.spec.ts e2e/account.spec.ts --workers=1
npx.cmd playwright test e2e/source-reading.spec.ts e2e/stage-two.spec.ts --workers=1
npx.cmd playwright test e2e/science-workflow.spec.ts --workers=1
npx.cmd playwright test e2e/community-experience.spec.ts --workers=1
```

每阶段只选择其对应命令/场景；science-workflow在P4创建后才运行。复用现有Edge配置、隔离账号及合成夹具，不改真实账号；现有grant-stage-two-roles等辅助脚本同步新角色/范围，不通过给ADMIN临时授专业权限获得假通过。

### E 阶段记录

每阶段记录HEAD/差异、迁移版本、环境、命令、通过/失败/阻塞/未执行、必要浏览器截图与请求证据。失败后先缩小复现，同一错误不原样重试；修正夹具、环境和生产逻辑分别说明。每阶段进行git diff --check、权限调用者审查与API契约核对。

## 十二 风险与局部阻塞

1. **现有设计第十三节仍列出执行输入。** 本计划不重开业务讨论；角色任命/专业资质核验、主题和有效期、专业复核触发/分歧、学习审核及旧管理权限归属、自然人核验等应由已确认结论或可追溯配置提供。缺失时只阻塞对应专业/发布写入口或旧权限切换，不阻塞P1基础兼容，也不自行推导新规则。
2. **处理产物拆分是P3硬依赖。** 仅给科普表加file_id或直接复用SourceReader会继续继承来源状态/权限，不能作为P3通过；同时必须保住旧证据复合外键与定位ID。
3. **旧角色迁移依赖人员映射。** 未核实旧REVIEWER具体职责时，不自动迁成专业加治理；历史文章来源/用途未核实时，不自动迁发布。P6可因此局部阻塞。
4. **旧ARTICLE与未实现治理不能被本计划吞并。** P5只做既有能力的权限拆分和接口衔接；完整G1—G6及专业增强继续按原实施依赖验收，不能把角色重构计作治理完成。
5. **测试夹具和环境依赖。** 现有集成测试依赖本地隔离MySQL、部分文件链依赖MinIO；新角色与专业范围会使旧REVIEWER夹具失败，应改夹具并保留拒绝用例，不扩大生产权限。未执行本次业务测试，因此本文没有通过数量承诺。

## 十三 计划覆盖核对

| 设计章节 | 实施承接 |
|---|---|
| 一至五的角色、权限与默认模板 | P0清单、P1字典/接口/客户端、P2领域接入、P6收敛 |
| 六的圈子关系与五目的开放边界 | P5复用owner与禁用撤销；不增加建圈/多人管理员 |
| 七的来源/知识及科普流程 | P2保留来源知识链；P3对象基础；P4独立运营复核发布 |
| 七的治理与申诉 | P5权限衔接原G1—G6，未实现业务不重复创建 |
| 八的专业授权与回避 | P2集中服务及快照；P4复核接入；P6撤权与回退验证 |
| 九的共享文件与状态独立 | P3处理产物与授权适配；P4目录切换；P6用途整理 |
| 十的旧角色与旧数据 | P0职责用途清单、P1兼容、P5旧ARTICLE、P6最终切换 |
| 十一至十二的影响与验收 | 各阶段文件及测试清单、本计划十一节执行命令 |
| 十三的输入边界 | 本计划十二节局部阻塞，未擅自补充业务规则 |

计划完成后先交付文档；后续执行从P0可核实清单开始，不因本文件存在就修改账号、迁移数据库或启动实现。
