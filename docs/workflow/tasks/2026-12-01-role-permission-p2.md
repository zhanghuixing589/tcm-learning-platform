# P2专业授权与来源知识权限接入检查点

当前状态：2026-12-02恢复核验及最终验收完成，P2六项已勾选，未进入P3，未提交推送。以下最终验收为当前结论，其后的2026-12-01记录保留为过程历史。

## 2026-12-02恢复核验与最终验收

恢复先读计划/状态，定向检查Git差异、ProfessionalAuthorizationService、ReviewService、SourceService、管理/审核页面及测试日志。确认上轮业务代码已落地，最后118项相关后端测试、25项前端测试及构建已经成功，只缺浏览器收尾和状态同步；本轮没有重写业务实现、设计或计划。核对当前Java业务源码均不晚于已验证JAR、前端业务源码均不晚于成功构建，沿用这些有代码证据的结果，不重跑无变化的全量套件。

| 验证 | 准确结果及日志（均在ignored runtime/role-permission-p0） |
|---|---|
| 完整后端 | p2-backend-complete.log：239项，235通过、2失败、2错误，38:26；失败历史不覆写 |
| 最终相关后端复测 | p2-backend-last-diff.log：118项全通过，10:56，包含9项专业授权、角色/个人中心、来源/知识/提案/分类、并发、文件校验及V18升级专项 |
| 完整前端 | p2-frontend-complete.log：64文件285项通过，265.25秒；是末次小范围修改前的完整结果 |
| 最终前端增量 | p2-frontend-delivery.log：7文件25项全通过，54.15秒；覆盖管理403清理/自授权保留输入、审核旧请求隔离及有效来源访问标志 |
| 构建 | p2-build-delivery.log：vue-tsc/Vite成功，Vite45.04秒；p2-package-delivery.log：JAR成功，22.271秒 |
| AI | p2-ai-final.log：62通过/10跳过，42.89秒；1条既有Starlette/httpx警告。AI源码/协议/依赖未变 |
| 测试选择策略 | p2-workflow-final-20261202.log：55断言通过；p2-resume-plan.log保留保守测试计划预览 |
| 最终真实Edge专项 | p2-browser-range-final-20261202.log：1项通过，总1.4分钟；本轮先跑的p2-browser-delivery-20261202.log亦通过（29.9秒），随后补齐跨领域浏览器断言 |
| 数据保留 | p2-resume-preservation.json：891个P0账号的角色/状态、44份P0来源已记录原字段再次只读比对差异0；不宣称全库不变 |

最终相关后端准确命令：

```powershell
pwsh -NoProfile -File ./scripts/test-backend.ps1 -TestPattern 'IdentityIntegrationTest,PersonalCenterIntegrationTest,KnowledgeProposalIntegrationTest,KnowledgeTaxonomyIntegrationTest,KnowledgeWorkflowIntegrationTest,ProfessionalAuthorizationIntegrationTest,SourceReadingIntegrationTest,SourceWorkflowIntegrationTest,CommunityConcurrencyTest,SourceValidationV2Test,RolePermissionMigrationTest#upgradesV18KeepHistoricalDecisionsAndRequirePreReviewForPendingSources'
```

最终前端增量命令：在frontend执行`npm run test -- --run --maxWorkers=1 src/modules/admin/AdminProfessionalView.test.ts src/modules/admin/AdminUsersView.test.ts src/modules/knowledge/ProfessionalClassification.test.ts src/modules/knowledge/ReviewView.test.ts src/modules/knowledge/SourceRead.test.ts src/modules/knowledge/SourceView.test.ts src/modules/knowledge/SourceOverviewView.test.ts`，之后`npm run build`。浏览器命令：同目录执行`npx playwright test e2e/professional-review.spec.ts --workers=1`。

完整后端的4项失败均已修正并在118项复测中覆盖：分类审核夹具改为专业角色＋具体任务范围（2项），历史批准迁移夹具补足原表要求的审核人/审核时间（1项），大文件校验mock改为source:submit（1项）。未修改成功迁移版本，不给测试账号授通配范围，也不把这些分次结果写成单次完整239项全通过。

最终浏览器使用新建合成账号和独有文件内容，真实完成管理员资格授予、上传解析、贡献者补充、专业预审/领取/来源准入、带固定摘录的知识发布、撤回整书阅读但保留引文溯源。另一名仅获不同领域授权的审核员对任务403、私有来源404，页面只有错误提示而无任务操作表单；随后撤权使旧token决定403、旧操作表单清除、来源access全部为false，合格角色本人提交仍不能自审。截图在runtime/role-permission-p2，桌面及390px管理页已目视检查，无横向溢出。

本轮补齐范围断言时，首次把全站搜索表单误计为审核表单（期望0、实际1），失败原始日志保留在p2-browser-final-20261202.log，最小证据整理为p2-browser-range-selector-failure.json。收窄为`.stage-page form`后在p2-browser-range-final-20261202.log通过，只修测试选择器，没有削弱页面或服务端权限。此前冷访问、后台页稳定性、首次对象写入超时及不符合DTO的测试payload分别保留p2-browser-1至6.log；最终串行验收使用新文件成功，没有增加超时或改动上传、网络、TLS配置。旧迁移6项在完整套件中全部通过，耗时1223秒；不把先前的SQL读取等待推断为TLS故障。

本轮仅补浏览器用例、数据核对及文档状态；代码与已验证构建匹配。服务通过dev.ps1恢复，入口http://127.0.0.1:5177，后端8085/AI8004。专业目录/真实资质须由ADMIN按实际材料配置；历史无范围对象不自动补授权，多账号自然人核验仍未实现。来源与科普的实体、目录和发布分离仍属P3/P4，P2不提前切换。无本阶段代码阻塞，下一阶段P3。

## 执行恢复（2026-12-01历史）

新增V19、ProfessionalAuthorizationService/Controller、管理与归类前端；来源、知识和提案接集中范围门禁。初判未命中仍须专业确认，无目录不默认授权；历史决定不补造快照，待审任务进入预审。

ProfessionalAuthorizationIntegrationTest先确认2项因端点404失败（p2-red.log）；实现后核心2项通过（p2-core-3.log，36.640秒）。中间重复声明和重复建表已修正；重复建表只留下空professional_domains及失败V19条目，验证V19成功条目0、目录记录0、授权表/任务新列均不存在后，移除本次空残留和失败条目，未改成功版本或业务数据。V19随后成功应用，失败日志保留。

完整回归和前端/迁移专项待完成，不标记P2完成。

## 实现与增量验证进展（2026-12-01历史）

- 专业授权保存用户/独立领域/操作/有效期/状态/依据/核验人/版本；ADMIN＋角色管理权限管理，禁止自授权。任务保存初判、补充、预审确认领域；决定保存实际授权及逐主题意见快照，多主题缺意见或阻断不能批准。
- 同一服务接来源/知识/提案的列表计数、详情、领取、事务内决定及私有文件/版本/摘录/反馈范围。版权、冻结、publicationReady/indexable和原通知事务保留；来源批准不创建知识或索引。ARTICLE及科普目录切换留在原后续阶段。
- 失效领取允许其他完整范围人员通过原claim接手，留新CLAIM及原领取人ID；原人有效仍409。摘录投影按document_id校验，不把摘录id误作来源id。来源详情/列表附当前actor的access.read/download/review，前端不凭全局角色显示其他领域管理能力。
- 旧工作流夹具改专业角色和逐任务明确领域，ProfessionalReviewFixtures不授全主题通配；预审流程本身由新集成类真实接口验证。Test-Policy共享链补ProfessionalAuthorizationIntegrationTest，workflow自检55断言通过（p2-workflow-policy-2.log）；首轮断言位置错误保留在p2-workflow-policy.log。
- p2-workflows-2.log：五类46项通过（6:13），在末次摘录/访问视图/接手增补前，不能冒充最终完整结果。p2-frontend-complete.log：64文件285项通过（265.25秒），末次接手按钮需再定向复测；p2-ai-final.log：62通过/10跳过，1条既有Starlette/httpx警告。前端构建日志分次保留。
- p2-preservation.json：P0记录的891账号角色/状态、44来源原字段差异0，未检查全库逐字段；新增专业元数据属于本阶段预期变更。业务账号未批量改角色或授范围，验收只新增受控合成账号。
- p2-browser-1.log：新管理路由首次冷访问load事件30秒超时，尚未进入业务表单，不当作业务断言失败或通过。浏览器第二轮在缓存已预热、前端完整套件结束的条件下执行；未增加超时。p2-jvm-threads.log记录旧迁移SQL读取等待；p2-jdbc-probe.log的PREFERRED/禁用TLS探针均成功，仅延迟不同，不能据此宣称TLS根因已确认，未改网络或TLS配置。
- 初次JAR重打包因运行服务占用文件失败；用dev.ps1停止本项目服务后成功打包，未杀无关进程。完整后端（p2-backend-complete.log）及最终共享链复测、最终JAR/浏览器/文档审查未结束，P2暂不勾选完成。

## 已核对范围

- 当前codex/role-permission-p1 / 5901aac6，P1全部未提交改动保留。实施依据为[角色权限设计](../../superpowers/specs/2026-12-01-role-permission-design.md)及[计划P2](../../superpowers/plans/2026-12-01-role-permission-plan.md)。
- P1的V18只提供职责字典，新专业角色尚不绑定knowledge:review；没有现存专业范围记录/核验服务可以直接复用。
- SourceService.Input和KnowledgeDtos.KnowledgeInput没有必审专业主题；来源提交只以document_id创建review_tasks。ReviewService仍用knowledge:review同时准入来源和知识，没有已实现的主题范围分配入口。
- AdminIdentityController只有账号/角色/贡献资格管理，不能从system:role:manage接口推导已有医学资质核验授权。

## 计划内前置缺项

设计第十三节明确将专业资质核验人、专业主题目录等列为待确认；计划P2明确要求“有效主题、操作授权及核验输入具备后才能开放新专业决策”。P0检查点第五节也将其列为P2开放门槛。这些输入尚未在当前设计、决策或代码中找到可执行结论。

| 必需输入 | 不得自行采用的替代 | 最小处理 |
|---|---|---|
| 谁可以核验资质并授予专业范围 | 把全部ADMIN或专业审核员自动认作核验人 | 取得已确认的核验职责与授权结论后接现有RBAC；继续禁止自授权 |
| 专业主题目录及与稿件的匹配依据 | 将六种知识对象类型、sourceType或普通Tag直接当专业资格范围 | 使用已确认的专业主题分类，不从名称或文件类型推断 |
| 谁确认来源/知识稿件的必审主题 | 仅相信投稿人自选主题，或给所有审核员全主题通配 | 确认可信主题归类入口后冻结任务所需范围，再进行队列/领取/决定范围校验 |

缺项涉及谁能授予专业权及哪些人能审核具体稿件，属于业务授权边界，不能作为普通实现细节补默认值。未重新进行头脑风暴或提出替代业务设计；已向用户请求补充上述已有讨论结论。

## 本轮修改与验证

本轮仅新增此检查点，并在实施计划、DEVELOPMENT_STATE记录前置状态；未修改P1代码、来源/知识API、数据库迁移或任何账号/业务数据。未激活新专业角色knowledge:review，也未削弱旧审核接口的检查。

业务代码没有变化，不重跑P1已通过的业务测试。执行test-changed.ps1 -PlanOnly和文档/差异检查，结果在本轮交付时记录；这些仅验证文档，不表示P2实现或验收通过。

## 前置核对时的恢复入口（历史）

补齐三项执行结论后，继续原P2六项任务：专业授权记录与集中服务、任务范围和授权快照、来源/知识细权限接入、事务内范围复核、原发布证据与索引门禁保持、夹具与新增行为测试。其余设计细则只在对应阶段需要时处理，不扩大为全站需求分析。
