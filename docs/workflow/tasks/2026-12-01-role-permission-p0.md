# 角色权限重构 P0 兼容清单与切换前置条件

日期：2026-12-01。状态：P0核查与清单交付完成；未实施P1。基线main / 5901aac6。

依据：[业务设计](../../superpowers/specs/2026-12-01-role-permission-design.md)、[实施计划P0](../../superpowers/plans/2026-12-01-role-permission-plan.md)。本记录只固化执行清单，不更改已确认业务规则。

## 本次范围与证据

- 定向核对identity/account/source/content/knowledge/community、相应前端和现有测试，不扫描其他业务模块。
- 旧权限及角色显式消费者扫描含MODERATE常量引用，共72处、30个业务文件；间接服务调用和前后端数据消费者另在下表列出。测试/夹具命中33个文件，不把命中数量当成测试执行数量。
- 已生成本机ignored证据：runtime/role-permission-p0/consumers.json、test-consumers.json、constraints.json、snapshot.json。消费者记录为路径/行/符号/阶段；快照不含用户名、昵称、密码、token、文件名、标题、正文或授权声明原文。
- 通过项目已有dev_mysql.sql助手连接当前隔离实例；校验数据目录位于本项目runtime，未启动/停止服务。查询均为SELECT及START TRANSACTION READ ONLY/COMMIT，未迁移或修改业务数据。
- 开始前设计、计划、决策、模块索引及身份模块已有未提交内容保留；本次只新增本记录并更新计划与开发状态。

## 一 旧权限消费者迁移清单

路径缩写与计划一致：B为backend/src/main/java/cn/tcm/platform，F为frontend/src。行号是本次基线定位线索，执行时按符号核对，不根据行号机械替换。

| 文件及入口 | 当前实际用途 | 迁移阶段与最小动作 |
|---|---|---|
| B/identity/api/IdentityDtos.java，UserRoleFilter、Roles | 四角色固定枚举、正则及数量上限 | P1扩展目标角色、保留REVIEWER历史识别；未知角色拒绝 |
| B/identity/application/IdentityService.java，roles、apply、decide | 多角色写入、本人管理角色修改限制、仅申请贡献资格 | P1保留现有接口与锁序；不新增角色自助申请 |
| B/identity/infrastructure/IdentityMapper.java、SecurityConfiguration.java、TokenService.java | 数据库权限并集，每请求查当前权限；JWT只有身份、凭据版本、会话族 | P1复用即时撤权基础，补旧token/刷新测试，不重建认证 |
| B/identity/infrastructure/AdminBootstrap.java:27 | 引导账号授ADMIN | P1保持技术管理员含义，不给引导账号附带业务角色 |
| F/modules/admin/AdminUsersView.vue:8/19 | 角色筛选和显示四种标签 | P1同步后端枚举、角色表单、错误保留及筛选总数 |
| F/modules/account/ProfileHero.vue:33 | 角色名称显示 | P1补名称；公开白名单不扩大 |
| F/modules/account/ContributionQualification.vue:14、ApplicationsView.vue:90；qualificationState.ts | 根据旧宽投稿权限显示贡献入口 | P1/P2区分本人资格与各业务动作；贡献申请规则不变 |
| F/shared/api/types.ts、shared/stores/session.ts、router/access.ts | roles/permissions已是string[]；权限缓存和路由判断 | P1无需重建用户DTO；更新真实受影响消费者和失效提示 |
| B/source/SourceFiles.java:30/55/62 | 宽投稿上传；knowledge:review可跨来源取文件 | P2上传入口按已接入用途控制，来源特权改用来源审核权限并叠加范围；P3科普对象另行鉴权 |
| B/source/SourceImportService.java:17；SourceService.create/update/submit/revise | contribution:submit创建、修改、确认、提交与修订来源 | P2切source:submit，保持原路径、所有者检查、幂等和冻结版本 |
| B/source/SourceService.list/parse/suspend；SourceAccess.visible | knowledge:review查看非本人来源、重解析与停用 | P2完整切换来源权限和对象范围；不能只改审核按钮；parse本就还有所有者及状态校验 |
| B/source/SourceRights.privileged、SourceReader.reader/excerpt | 审核者读全文/交付，宽投稿摘录整理 | P2明确来源查看与知识整理消费者，P3分离科普阅读权限；四用途门禁保留 |
| F/modules/knowledge/SourceView.vue:46/49 | 旧片段兼容页投稿/审核权限 | P2同步，不能因新版向导而漏改旧入口 |
| F/modules/knowledge/SourceOverviewView.vue:102/166、SourceRead.vue:8 | 权益限制、停用、特权全文提示 | P2跟服务端来源权限同步，P4保留/sources来源语义 |
| F/modules/knowledge/SourceReaderView.vue:168 | 选文与知识整理资格 | P2使用对应投稿能力；P3/P4共用展示不共用授权 |
| B/knowledge/application/KnowledgeService.create/update/revise/submit/imports/fromSegment | 宽权限提交知识、导入、从片段整理 | P2切knowledge:submit；引用、结构事实、类型校验及所有者边界不变 |
| KnowledgeService.readable/versions/version/suspend/feedbacks/resolveFeedback | knowledge:review读候选/历史、停用、查看全部纠错并处理 | P2继续知识专业权限，并补对应对象范围；不把这些入口当作无关查询跳过 |
| B/knowledge/application/KnowledgeReading.append；KnowledgeProposals.create/update/submit/detail/reviewer | 摘录追加、独立提案、候选读取和批准 | P2同步细投稿与专业范围，保留原作者独立提案机制 |
| F/modules/knowledge/WorkbenchView.vue:36、KnowledgeDetailView.vue:154/176 | 投稿动作、独立修订与专业停用入口 | P2按实际业务能力显示，不以有贡献角色就开放所有动作 |
| B/content/ReviewService.permitted/list/detail/claim/decideLocked | 来源和知识共享knowledge:review；ARTICLE走community:moderate | P2分来源/知识，P4追加科普目标与用途，P5保留受控旧ARTICLE审核；自审/版本锁不变 |
| F/modules/knowledge/ReviewsView.vue:14、ReviewView.vue及api.ts/readerApi.ts | 专业队列、纠错面板、任务类型与处理请求 | P2分队列能力；P4独立科普任务类型和专业意见，不只扩菜单 |
| F/router/index.ts:144/153/163/178/188/197 | 来源新建/编辑/详情、知识稿件/提案/导入均依赖宽投稿 | P2分别切来源/知识权限；个人工作台可继续按登录访问再提供具体动作 |
| F/router/index.ts:206/215；F/app/PortalLayout.vue:66、AdminLayout.vue:41 | 审核页和导航共享knowledge:review/community:moderate | P2/P4/P5按对应任务权限组合；不默认给新角色旧宽权限 |
| B/community/application/CommunitySectionService.MODERATE/grants/view | 生成全站置顶等能力，与owner关系并行 | P5区分全站治理与本圈维护；平台配置权不自动变治理裁决权 |
| B/community/application/CommunityPostService.pin/grantee | 本圈owner或MODERATE置顶；构造读取身份 | P5保留本圈关系，重查全站动作授权；不新增踢人/禁言 |
| B/community/application/CommunityArticleService.lockReview/grantee | 旧ARTICLE审核与稿件可见性 | P5逐调用者映射；P6映射完成才撤旧权限，旧文章不转科普书籍 |
| B/account/application/PersonalCenterService.resource/ownArticle，MODERATE引用 | 通用资源及本人稿件复用社区读取身份 | P5同步间接Grantee，不能只改community包；不泄露草稿 |
| B/community/infrastructure/CommunityPostRepository.Grantee及消费查询 | 接收moderator布尔值，并非直接权限字符串 | P5审核所有构造点；本次已追踪PostService、ArticleService、PersonalCenterService |
| F/modules/knowledge/ScienceCenterView.vue、stageApi.sources | 当前用approved=true来源作为科普目录，无直接旧权限字符串 | P4改独立已发布科普API；P6核实用途后再整理历史资源 |

已确认的ADMIN相关独立权限还包括knowledge:taxonomy:manage（V10）、community:topic:manage（V14）、community:section:manage与community:quota:manage（Java V7）。文本政策复用section:manage。以上逐项保留在P0兼容清单，最终归属未给定时不自动移给运营或治理；对应系统配置与业务裁决不能混同。

## 二 数据迁移与约束核对

当前本地flyway_schema_history成功记录V1—V17；V7/V8为Java迁移，其余为SQL。本次源码与实例的版本清单一致，未分配V18或修改任何历史版本。相关11张表在实例共核对80项主键、唯一、外键和CHECK约束；完整名称在ignored constraints.json中。

| 迁移及现存约束 | 本次核对结果 | 下阶段约束 |
|---|---|---|
| V1/V2 RBAC；sys_roles.code VARCHAR(32) | 可容纳目标角色代码；用户角色多对多，无需新建RBAC | P1按code注册，不写死新ID，不批量扩权 |
| V3会话绝对期限 | 现有会话规则需保留 | P1撤权不修改固定期限 |
| V5/V6文件授权、候选名和别名 | 全局文件去重与上传者文件名分开；知识候选/正式投影分开 | P2/P3保留原授权和版本语义 |
| Java V7/V8、V9 | 负责人/版本快照/额度/幂等写入基础 | P5只接权限，不重建已有社区基础 |
| V10/V14—V17 | 分类、五目的分区、话题目录和版本Tag | 不改变当前五区与话题版本；不借角色迁移恢复旧建区开放 |
| V11 review_tasks.ck_review_target_one | revision_id/document_id/proposal_id恰一项非空 | P4追加科普目标时改当前约束，不能只改旧V1的已删除CHECK |
| review_tasks三个单目标唯一键 | revision、document、proposal分别唯一 | P4不能同一旧revision塞运营与专业两任务；新科普目标按用途区分并保留旧唯一键 |
| review_tasks自审CHECK和状态CHECK；review_events动作CHECK | DB层也禁止reviewer=submitter；四任务状态、四事件动作 | P2/P4保留约束；新专业意见独立关联，不写未支持事件动作 |
| V11 source_reading_editions复合外键 | document+parse/processing/supersedes绑定来源 | P3先解决处理身份兼容，不能用假来源支持仅科普上传 |
| source_documents.active/reviewed阅读指针、revision_evidence复合外键 | 引用版本和来源匹配由数据库约束 | P3保留旧document/parse/edition/block标识及定位，不批量重编号 |
| V12 uk_reading_build_job、fk_reading_build_job | 构建产物绑定唯一任务 | P3共享产物与业务任务关联不能破坏幂等 |
| V13 reviewed_rights快照 | 冻结授权与当前有效授权分离 | P2/P3不能把缩减授权覆盖进旧审核快照 |

升级测试复用J/KnowledgeTaxonomyMigrationTest、CommunityMigrationTest及source/SourceStorageMigrationTest的隔离schema/迁移思路。P1新增角色迁移测试，P3新增科普/共享产物迁移测试；空库与V17升级都要覆盖，保留旧角色/证据/审核关联。此次仅核查测试代码，未运行迁移测试。

## 三 脱敏账号与来源用途清单

以下是本地实例分次只读查询的快照，不是生产用户统计，也不保证跨查询一致性快照。raw清单仅保留在本机ignored runtime；持久文档只记录数量和核实规则。

| 记录 | 本次数量 | 清单状态 |
|---|---|---|
| 账号 | 891 | 每个userId记录当前角色及ACTIVE/DISABLED，目标职责均REQUIRES_DUTY_VERIFICATION |
| LEARNER / ADMIN+LEARNER / CONTRIBUTOR+LEARNER | 498 / 158 / 134 | 不因测试账号数量或旧名称推断真实职责 |
| LEARNER+REVIEWER / CONTRIBUTOR+LEARNER+REVIEWER | 84 / 9 | 不自动授专业加治理两角色 |
| ADMIN+CONTRIBUTOR+LEARNER / ADMIN+LEARNER+REVIEWER | 2 / 6 | 保留角色组合证据，不默认解除回避 |
| 来源 | 44（BOOK 40、WEB 4） | 每个documentId记录fileId、提交人ID、父来源、审核/有效状态、阅读指针、授权布尔值、证据引用数；用途均REQUIRES_PURPOSE_VERIFICATION |
| 已批准且有效来源 | 13 | 只表示当前来源准入状态，不认定其已通过科普运营审核 |
| 文件 / 引用依据 / 审核任务 | 29 / 41 / 40 | 保留ID和关系，未修改 |
| 审核目标 | SOURCE 20、PROPOSAL 2、REVISION 18 | REVISION未在此汇总中进一步归类，不能当作18条知识或科普 |
| 本人被分配为本人提交任务的审核者 | 0 | 仅本地现有数据查询结果，不等同自审接口回归测试通过 |

清单已生成；实际职责/用途判断依赖核验材料，不由代码角色和文件类型推导。账号不含目标授权指令，来源不含自动科普发布指令。此项不阻塞P1字典与兼容实现，但阻塞P6逐账号迁移及历史科普发布。

## 四 实施用数据与 API 差异清单

本节锁定兼容要求、所需字段和验收边界；尚未存在的新实体由相应阶段按这些差异落DDL/DTO，不在P0执行建表或注册路由。

| 对象/API | 保留 | 后续修改/新增 | 消费与测试 |
|---|---|---|---|
| GET /api/v1/admin/users | q/role/status、PageResult、总数条件一致 | P1角色筛选允许目标角色；兼容REVIEWER历史筛选 | AdminUsersView/IdentityIntegrationTest |
| PUT /api/v1/admin/users/{id}/roles | roles集合、LEARNER基础身份、禁止自改管理角色、审计 | P1扩白名单/集合上限；未知值400；无权限403；自改沿现有409 | IdentityDtos、角色弹窗；不新增自助角色申请 |
| GET /me及本人摘要、公开profile | roles/permissions string[]，公开白名单 | P1新增私有显示名；不添加公开后台角色 | session、资格卡、公开主页 |
| /files、/source-documents及confirm/parse/submit/revise/suspend | 原URI、字符串ID、现有书目/rights/expectedVersion/requestKey、处理与冻结语义 | P2来源权限和范围；P3上传/产物复用支持独立科普对象，不能借另一对象的权利读取 | SourceWizard/SourceOverview/Reader、旧SourceView、源码API及readerApi |
| /contributions/knowledge及知识修订/导入/独立提案 | 正文、结构事实、来源定位、baseRevisionId/expectedVersion及提案独立性 | P2knowledge:submit与范围检查；知识历史、停用、纠错队列同样受控 | KnowledgeService/Proposals/Reading、工作台/编辑器/详情 |
| /reviews及/{id}/claim、/{id}/decisions | lockVersion、decision/note，来源警告/用途/覆盖/hash，原任务ID及SOURCE/KNOWLEDGE/ARTICLE/KNOWLEDGE_PROPOSAL兼容 | P2来源/知识任务按权限和所需主题/操作过滤；决定保存授权快照；P4科普修订目标、审核用途和专业意见关联独立保存/返回 | ReviewDtos/Service、Review类型、ReviewsView/ReviewView；同一科普冻结版本的两类任务不可互相覆盖 |
| 新专业授权记录与核验接口 | 复用用户/权限/审计、版本锁与时间约定 | P2字段至少userId、主题、operation、startsAt/expiresAt、status、核验依据引用、verifiedBy、lockVersion；审核任务保存required scopes，意见保存授权快照 | 写入口开放前需核验操作者权限及来源材料；不把角色授予当成专业资质核验 |
| 独立科普资源/修订、任务和发布命令 | 复用fileId、存储、处理协议和展示组件 | P3独立resource/revision/file/固定产物关联；P4独立审核、专业复核与发布状态，显式publish检查expectedVersion和批准修订 | 新scienceApi/Controller及ScienceCenter；服务不能返回source documentId冒充科普id |
| 共享文件与阅读产物关联 | 原SHA、上传者授权、旧parse/edition/block ID、V2 bundle协议 | P3增加新业务目标与产物映射；必要的jobs租约目标校验同时更新claim/input/heartbeat/complete，不另建解析器 | SourceJobs/Parser/ReadingData/InputController、旧证据与阅读进度 |
| 圈子profile/pin及旧ARTICLE审核 | 当前所有者/负责人关系与原内容版本 | P5全站能力不再依赖未经分拆的宽权限；本圈关系不变、跨圈403/404按原端点约定 | Community*Service、PersonalCenterService的Grantee及前端capabilities |

通用响应继续ApiResponse/PageResult，ID字符串、时间UTC、页码从1起。沿用401 UNAUTHENTICATED、403 FORBIDDEN/SELF_REVIEW_FORBIDDEN、404 NOT_FOUND、409 STATE_CONFLICT、400 VALIDATION_ERROR；不为本次清单新增错误码。无权限与对象不可见保持当前端点区分，不能通过错误差异泄露私人记录。分页任务总数与列表使用相同权限/范围条件，不能先分页再在前端删掉无权任务。

新的专业核验/科普路由在P2/P3/P4与DTO一起登记到contracts；本清单未选择未知业务规则或对外承诺尚不存在的接口。旧URI与消费者的切换、读写条件和字段差异已明确；专业批准前的配置缺项见下一节，不以空主题或通配授权作为默认值。

## 五 输入缺项与开放门槛

| 输入/兼容项 | 影响阶段 | 本次状态与最小处理 |
|---|---|---|
| 角色任命、专业核验操作者及自我授权限制 | P2专业写入口/P6 | 现有代码仅有管理员授角色，不等于专业核验流程；缺少可追溯执行配置时门禁关闭，不阻塞P1字典 |
| 主题/操作范围、有效期、材料权限及自然人核验 | P2/P4 | 复用原设计的范围模型；没有配置不发通配范围，user_id回避不冒充自然人核验 |
| 必须专业复核的条件、分歧与修改重审范围 | P4 | 缺少输入的分支不可发布；不默认“无需复核” |
| learning:review及分类/话题/分区/额度/文本政策/推荐配置权限归属 | P5/P6 | 暂保兼容并逐项登记，不给新运营或治理角色整包继承 |
| 旧ARTICLE审核及moderator读取身份 | P5/P6 | 旧文保留；PersonalCenter与Repository间接调用也纳入切换；未映射不撤对应旧权限 |
| 圈子多人管理/负责人任命、五目的分区衔接 | P5相关扩展 | 本阶段只沿现有owner关系；不实现多人关系表或恢复自建圈子 |
| 运营下架告知与复核 | P4相关入口 | 不套用完整社区处罚申诉状态机；按设计已有确认输入实施，缺项只影响对应开放 |
| 891账号职责、44来源用途逐条核实 | P6 | 清单已列全但目标待核实；不得凭当前角色/BOOK类型自动授予或发布 |

以上是设计中已有输入项的落点记录，不是新增业务问题，也未要求重新进行需求分析。P1可直接开始；后续遇到确实缺少已确认输入或实质冲突时，按执行约束处理。

## 六 现有测试覆盖及新增缺口

| 复用入口 | 已有测试代码覆盖 | 后续新增缺口及阶段 |
|---|---|---|
| IdentityIntegrationTest、SessionExpirationTest；AdminUsersView.test、client.test、access.test | 四角色授予/筛选、自改与申请回避、登录刷新、禁用/绝对过期 | P1六角色兼容/旧token撤权/多角色/私有公开显示；角色迁移空库与V17升级 |
| SourceWorkflowIntegrationTest、SourceReadingIntegrationTest及source包处理/存储/校验测试 | 上传去重与授权、解析/冻结、用途和覆盖、阅读引用、旧回写 | P2来源专用权限/范围；P3双对象及仅科普处理/租约/外键保持 |
| KnowledgeWorkflowIntegrationTest、KnowledgeProposalIntegrationTest、PersonalCenterIntegrationTest | 草稿/提案独立、正式版、证据、停用和个人列表 | P2专业范围/新投稿权限；P3/P4源状态与科普状态独立 |
| KnowledgeTaxonomyMigrationTest、CommunityMigrationTest、SourceStorageMigrationTest | 独立schema升级、社区历史与存储兼容 | P1新角色升级、P3目标/产物兼容、P4任务约束升级 |
| CommunityWorkflowIntegrationTest、CommunityArticleIntegrationTest、CommunityConcurrencyTest、CommunityWriteGuardIntegrationTest | 负责人/成员、文章审核、并发和写入守卫 | P5新全站细权限、本圈/跨圈、间接Grantee、撤权后旧请求 |
| SourceWizard/Overview/Reader、ReviewView、ScienceCenterView组件测试 | 页面原主链、旧角色夹具、来源书架 | P2细权限与授权失效；P4独立科普数据源/状态与运营页面 |
| frontend/e2e/source-reading.spec.ts、stage-two.spec.ts、source-reading-helpers.ts、grant-stage-two-roles.py | 实际上传、阅读、知识整理与审核；旧REVIEWER夹具 | P2改合成夹具为范围授权；P4新增science-workflow；不得给ADMIN加专业权蒙混通过 |
| user-search.spec.ts、account.spec.ts、community-experience.spec.ts | 用户管理、身份及社区业务浏览器流程 | P1角色变化/撤权；P5圈子隔离；只跑关联场景 |

完整33文件命中清单保存在runtime/role-permission-p0/test-consumers.json。当前没有专业范围、独立科普运营和自然人核验专项，不能拿旧套件通过证明这些新能力。本次没有执行以上业务测试或E2E；P0不改行为、不需要启动新服务或写测试账号。

## 七 本次验证结果与失败记录

| 检查 | 结果 |
|---|---|
| git status/HEAD与前轮改动核对 | 已核对；不覆盖前轮改动，未提交推送 |
| 定向消费者扫描及常量调用者追踪 | 72处/30文件；33测试/夹具文件；逐项迁移表完成 |
| 本地数据库只读核查 | 成功；V1—V17、80项相关约束、891账号和44来源脱敏清单；无业务写入 |
| scripts/test-changed.ps1 -PlanOnly | 仅文档，无业务套件选择、missingCoverage为空；不表示新角色验收通过 |
| 脱敏/完整性/阶段/链接/格式检查 | 10项全部通过：只读模式、账号来源行数、无自动映射、字段白名单、消费者位置有效、迁移与约束证据、仅文档测试计划、只完成P0、文档链接、文档格式；证据runtime/role-permission-p0/validation.json |
| git diff --check与证据忽略规则 | 通过；git check-ignore确认snapshot.json处于ignored runtime，未提交原始逐账号/逐来源清单 |
| 后端/前端/AI业务测试、构建、E2E、升级迁移 | 未执行；P0未改变代码/配置/数据库，不用历史通过数代替本次证据 |

本次普通执行问题与修正：首次rg路径使用了PowerShell不支持的花括号展开，改为显式目录数组后完成；首次只读聚合查询使用未选择的target别名，缩小诊断确认数据库连接正常，表达式分组仍受ONLY_FULL_GROUP_BY限制，最终改为纯聚合独立计数查询。保留失败类型于snapshot.json，未调整SQL模式、服务或数据，未原样重试相同命令。

## 八 交接结论

P0的消费者、迁移约束、脱敏职责/用途清单、差异清单和测试缺口均已交付。实际账号目标职责和来源用途仍待材料核实，属于P6切换门槛；专业范围与复核等缺项仅阻塞对应后续入口开放。

下一阶段为P1角色权限基础及客户端兼容。不得因为清单完成而开始授予真实账号新角色、撤销旧权限或发布科普资源。后续实施按计划P1处理，仅在其实际需要处修改代码。
