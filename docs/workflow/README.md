# 标准开发工作流

## Q4 问答页面回归

- 先构建 frontend。普通页面验收通过 frontend/e2e/q4-qa.spec.ts 在 Edge 检查桌面和手机，使用合成接口。前端组件测试在 src/modules/qa。
- 真实模型浏览器测试只在独立 UUID 空库单独运行。先启动隔离的当前 Python 服务，按下节配置 TCM_AI_BASE_URL 和 TCM_AI_INTERNAL_TOKEN。仅测试进程设置 TCM_Q4_BROWSER=1，单独执行 `./scripts/test-qa-isolated.ps1 -TestPattern QaBrowserAcceptanceTest`。需要空闲的本机端口 19448、当前构建的 frontend/dist、Edge 和模型配置，产生真实模型请求。Java 随机端口启动，q4-live.cjs 用 Vite 预览本次产物并代理本次 Java。夹具提交合成知识以供独立 HTTP 请求读取，测试结束由包装器删除整个专属库。不开启该变量时专项默认跳过。
- Q4 路径继续选择完整自动层。真实模型测试、浏览器测试需单独启用。见[执行记录](tasks/2026-12-16-q4.md)。

## Q3 问答服务回归

先预览 test-changed.ps1 -PlanOnly。用 `./scripts/test-qa-isolated.ps1 -TestPattern 'QaSessionsIntegrationTest,QaGenerationIntegrationTest,QaHttpIntegrationTest,RetrievalIntegrationTest'` 检查幂等、并发、权限、终态、撤权和引用。真实生成方法默认跳过。仅在合成隔离环境设置 TCM_Q3_REAL=1，TCM_AI_BASE_URL 指向本次隔离 Python 实例，TCM_AI_INTERNAL_TOKEN 与该实例的 AI_INTERNAL_TOKEN 匹配。模型配置按 AI 服务说明加载。验收后核对 runtime/qa-q0 下对应 UUID 报告的主库指纹和清理结果。Python 运行 tests/test_generation_api.py 和 tests/test_generation_stream.py，前端运行 src/modules/qa。见[记录](tasks/2026-12-16-q3-generation.md)。

## Q2 检索联调

隔离 MySQL 套件为 FormulaRecognitionIntegrationTest 和 RetrievalIntegrationTest。scripts/run_q1_pipeline.py 默认只运行真实双库存储专项，含关联和方剂模板。显式 --real-model 另经 IndexRealPipelineIntegrationTest 检查真实问题向量、三路融合与撤权，需要单独的小样授权。只使用合成输入，禁止把真实开关设到全局。见[验收记录](tasks/2026-12-16-q2-retrieval.md)。

## Q1 独立联调

在根目录使用 runtime/qa-q0/verified/Scripts/python.exe scripts/run_q1_pipeline.py 运行隔离 Neo4j、Chroma 专项。显式附加 --real-model 改为真实嵌入链路，需要本地已配置的 runtime/qa.env、Docker、PowerShell 7、隔离 MySQL 工具和小样调用授权。该模式会产生嵌入费用，只使用合成测试资料，启用 TCM_Q1_REAL_MODELS、TCM_Q1_STORE_TESTS、TCM_Q1_REDIS_TESTS，独占两套 Redis 实例及回调端口。不要把这些变量全局设为 1。运行器按本次标签删除容器和匿名卷，SQL 由 test-qa-isolated.ps1 清理。技术任务浏览器场景为 frontend/e2e/q1-jobs.spec.ts，使用合成接口响应。

目标：用稳定入口、局部证据和一次必要验证减少重复上下文；不以缩小测试牺牲权限、数据状态和跨模块完整性。本工作流只增加开发基础设施，不改变业务逻辑或既有阶段设计。

## 文档职责与渐进加载

| 入口 | 何时读取 / 谁负责更新 |
|---|---|
| AGENTS.md | 项目短规则，自动或首次进入读取；工作方式改变才更新 |
| DEVELOPMENT_STATE.md | 恢复/交接读取；任务负责人按里程碑和会话结束更新 |
| MODULE_INDEX.md | 定位职责/路径/表/API/测试；入口或依赖变更时更新对应行 |
| docs/modules/*.md | 只读任务模块；模块规则/状态变化时更新，保留原详细设计引用 |
| PRODUCT.md / DESIGN.md | 产品范围 / 视觉任务按需读取；保留现有有效约定 |
| DECISIONS.md | 有方案冲突/选择时读取相关条目；决定、撤销或替代时更新 |
| contracts/README.md | 接口变更或联调才读相关章节；与 Controller/DTO/消费者同一次修改 |
| 旧 task_plan.md / findings.md / progress.md、docs/07、09、10 | 历史追溯与验收快照，不作为当前任务进度，不每轮全读 |

读取顺序：短规则 → 当前状态（续做时）→ 索引对应行 → 一个模块文档 → 当前函数、直接消费者和关联规则。长文用标题/符号定位后读局部。不要复制完整数据库字典、阶段 spec 或接口总表进每个 Skill。模块文档标记已实现/待实现，细节仍以原设计与当前代码交叉核对。

上下文已有效加载且文件未变时直接复用；可保存路径、符号、内容哈希和一句结论。新会话缺少函数细节时读取局部，不能把“摘要说读过”当成代码仍在上下文。跨会话至少核对 HEAD、相关工作区 diff 和环境变化。

## 按任务复杂度执行

1. 确认目标、修改边界和验收条件。能从已有需求/设计得出的例行细节直接实施；会改变业务规则的歧义才向用户澄清。
2. 按索引加载必需上下文，保护开始前已有修改。
3. 小任务直接列简短方案；跨模块、权限、迁移、异步任务写清依赖、状态变化、兼容及验证计划。遵循 docs/05 的业务阶段顺序。
4. 实现限定范围；修 bug 先取得最小复现，新增行为补有意义的行为验证，不为纯文案堆测试。
5. 预览增量计划，合并重复套件后运行；失败先定位根因，不连续重复整套测试。
6. 审查本次差异和必要调用者；核对业务、权限、状态及契约/索引/设计同步。
7. 记录准确完成状态、测试证据和下一步。全部必要验收完成才标记完成；未跑的浏览器或专项测试明确留下缺口。

简单文案可缩为定位→修改→检查显示/链接→状态记录，不强制设计文件、全套测试或多代理。复杂任务可使用独立任务记录，但不同时维护多个相同进度源。

## 六个 Skill

| Skill | 触发场景 | 首个输出 |
|---|---|---|
| project-context | 不清楚模块、规则、代码入口或实际状态 | 必需入口与当前范围 |
| api-contract | 改路由、DTO、类型、错误、权限或内部回写 | 契约变化和消费者清单 |
| targeted-debug | 日志异常、traceId、HTTP/构建/测试失败 | 最小复现与一个待验证假设 |
| incremental-test | 为代码/配置/迁移/契约选择验证 | 去重后的测试计划及原因 |
| session-resume | 跨会话续做或交接、记录里程碑 | 代码与记录差异、下一条动作 |
| code-review | 本次变更交付前或用户要求审查 | 有证据的问题或残余验证缺口 |

项目技能位于 `.agents/skills/<name>/SKILL.md`。按任务调用 `$project-context` 等；客户端尚未发现新技能时可明确要求读取该路径，重新进入项目后再检查发现情况。只加载适用技能，日常无需读取此表后的所有参考。

## 测试策略与命令

**完整回归和文件上传专项**　先预览计划，再检查项目 MySQL 与 MinIO。运行 `./scripts/test-qa-isolated.ps1 -Changed` 前用 `python scripts/dev_mysql.py start` 确认实例在线，隔离脚本会先读取主库指纹。涉及来源、科普上传或 SourceObjectStoreTest 时，确认 Docker Desktop 运行，并用 `python scripts/dev_minio.py start` 核验项目私有桶。保留原有卷和凭据。若上传返回 503 且存储测试报连接被拒绝，先核对本机 19000 端口及项目容器。单独跑前端或无文件依赖的测试无需启动 MinIO。

在同一工作区串行运行 Maven 任务，避免重编译时 Flyway 漏扫 Java 迁移。后端失败会阻止后续层执行。修复后使用隔离脚本的 `-TestPattern` 复测受影响类，并用 `./scripts/test-module.ps1 -Module all -Layer frontend,ai` 补跑未执行层。核对各次报告与清理回执，合并结果时按用例去重。

在项目根目录 PowerShell 运行；参数支持 `-JavaHome`、`-Maven`、`-Python`，默认沿用既有本机开发路径。脚本不安装依赖，不修改 dev.ps1 的进程/数据库约定。

```powershell
# 环境诊断：只检查，不启动、不安装、不创建管理员
.\scripts\check-env.ps1

# 仅预览：包含 HEAD 以来工作区、暂存区、未跟踪文件
.\scripts\test-changed.ps1 -PlanOnly

# 分支范围：merge-base 到 HEAD 的已提交改动 + 上述本地改动
.\scripts\test-changed.ps1 -Base main -PlanOnly
.\scripts\test-changed.ps1 -Base main

# 运行合并后的必要计划
.\scripts\test-changed.ps1

# 指定模块；默认纳入模块相关层和跨模块消费者
.\scripts\test-module.ps1 -Module knowledge -PlanOnly
.\scripts\test-module.ps1 -Module source,knowledge

# 只核验前端组件时可定向；不能用它替代涉及后端的完整计划
.\scripts\test-module.ps1 -Module account -Layer frontend

# 修改测试策略后验证选择逻辑，不启动真实业务测试
.\scripts\tests\workflow.Tests.ps1
```

`test-changed` 不按文件名匹配同名测试。Test-Policy.ps1 是唯一选择实现，两个入口共享 Invoke-TestPlan 执行和证据输出：

| 变化 | 自动选择 |
|---|---|
| 个人中心 / 来源 / 审核 / 知识 Java | 共享资源回归组：IdentityIntegrationTest + PersonalCenter + SourceWorkflow + KnowledgeWorkflow；前端相关模块与 client/access；来源/审核/知识还包含 AI 测试 |
| identity / common / operations、迁移、全局配置、后端依赖、contracts、未知路径 | 保守选择全部 Java 测试、前端单元/组件和类型构建、AI 测试 |
| 前端 account / knowledge 普通局部改动 | 相关依赖组的前端测试与构建；auth/passwordPolicy/shared API/store/router 额外回归服务端安全边界 |
| 其他前端 / 前端依赖锁 | 前端全单元/组件与类型构建；仍需审查是否改变接口或安全行为并扩大 |
| AI 代码/依赖 | AI 测试及 Java/前端消费者回归 |
| Java 测试源码新增/修改/移动 | 全 Java 测试，避免新类被既有固定类列表漏选 |
| community | 已实现工作流/文章/并发等专项，仍保守选择全后端/前端/AI；G1—G6未实现流程另按原计划验收 |
| qa | Q0契约/严格证据/迁移/产物规则/探针与工具专项，保留全层安全回归；Q1 索引、Q2 检索与 Q3 会话流式已有专项，Q4 页面、反馈和保存另有浏览器与接口专项 |
| learning | [首页与自测真实浏览器验收](#首页与自测真实浏览器验收)、知识共享回归、ReadingQuizIntegrationTest、src/modules/learning，浏览器专项 reading-quiz.spec.ts |
| recommendation | [首页与自测真实浏览器验收](#首页与自测真实浏览器验收)、共享资源、个人中心、社区及 HomeRecommendationIntegrationTest、HomeContent.test.ts；浏览器专项 home-recommendations.spec.ts |
| 纯已知 Markdown 文档/Skill | 不跑业务套件；检查链接、事实、规则冲突。contracts Markdown 属于契约变更，按保守规则处理 |
| 本工作流脚本/自检 | 执行 workflow.Tests.ps1；其他脚本未知影响按保守规则处理 |

Java 复用 `test-backend.ps1 -TestPattern`：真实隔离 MySQL、测试编译及 Surefire；默认不是重新打包 JAR。要运行新后端应用时再执行既有 `test-backend.ps1` 打包，然后按 dev.ps1 管理进程，避免把旧 JAR 当新实现。脚本会启动缺失状态的隔离库；已存在状态却连接失败时先诊断，不自动停库或清数据。

前端每个计划只调用一次 Vitest，再执行 npm run build（包含 vue-tsc）；AI 使用项目 Python3.11 执行 pytest。选择规则刻意保守：共享 SQL/公开可见性不一定有 Java import，未知依赖不能据“没找到 import”跳过。

实际执行保存 `runtime/workflow/<run-id>/plan.json`、`result.json` 及各步骤日志；有失败立即退出并保留失败步骤，剩余步骤不冒充执行成功。`-PlanOnly` 不运行测试、不启动服务。没有选中测试记为 no-automated-tests-selected，成功仅称 selected-checks-passed，均不表示完整业务已验收。

复用测试结果需核对相关源码、传递依赖、迁移、锁文件、环境配置、工具版本、测试输入和命令相同；记录结果目录以及核对结论。脚本不提供仅按 HEAD、文件名或时间戳自动跳过测试的缓存。依赖相同且已有当前有效结果时，不因进入审查阶段再跑一次。

## 开发端口与多工作区

启动统一使用 `scripts/dev.ps1`。`scripts/Dev-Ports.ps1` 供启动、环境导入及check-env共用：主工作区默认前端5177、后端8084、AI8004，均绑定127.0.0.1；显式参数优先于本工作区 `runtime/dev-ports.json`，最后才使用主站默认值。独立Git worktree没有本地配置且未显式传入全部三个端口时拒绝启动，避免误用主站配置。端口必须为1024—65535的不同整数；启动前检查实际IPv4回环占用并报告端口与监听PID，不自动换号或结束占用者。

同一工作区的并发启动由runtime/dev-start.lock文件独占锁串行保护；锁随启动进程退出释放，文件存在不代表仍持锁。成功前检查本次启动进程仍存活，并核对前端HTTP、后端readiness及AI健康，避免误把另一个进程的监听当成本次启动成功。

2026-12-01：重复start可复用本工作区健康运行的三端。先核对核心PID与启动时间，再核对端口由记录的进程或时间匹配的已记录子进程监听（Windows虚拟环境Python可能由子进程监听），最后检查前端HTTP、Java与鉴权AI健康。通过才输出Already running，不创建/结束进程或改写记录；记录过期、端口不符或健康失败仍拒绝，不把另一个服务的200当成功。覆盖见workflow自检及真实重复启动验收。

每个独立工作区在其runtime目录保存配置（不提交Git），例如stage-three-batch-one：

```json
{"FrontendPort":15178,"BackendPort":18085,"AiPort":18005}
```

保存后在该目录运行 `./scripts/dev.ps1 start`；也可显式传入 `-FrontendPort 15178 -BackendPort 18085 -AiPort 18005`。新工作区需另选未占用端口；配置不是全局端口预留，实际占用检查为准。停止只管理对应目录记录的进程；历史PID记录须先核对启动时间，不能根据PID直接结束进程。当前已运行服务不因编辑配置而重启；下次启动按配置生效。

Java环境导入固定设置SERVER_ADDRESS=127.0.0.1，避免与Docker/WSL的IPv6监听混用；代理BACKEND_URL、AI回调、允许来源随所选端口同步。Vite独立启动的主站默认值同步为5177/8084与回环绑定；直接运行npm/Vite不读取本地profile，需要自定义端口时使用上述统一启动入口。既有隔离工作区的Vite默认值也同步为15178/18085。MinIO继续使用宿主机19000/19001→容器9000/9001，应用端点为127.0.0.1:19000，不能改成宿主机9000。

## E2E 与安全边界

不默认启动应用或跑全 E2E。认证/刷新/路由行为、上传权限、审核发布与个人列表的跨端变化，按验收条件选择真实浏览器场景；自动测试成功不能免除此类必要验收。现有入口为 account.spec.ts、personal-center.spec.ts、stage-two.spec.ts，查看相关 test 标题后选择 `--grep` 或文件。

```powershell
# 需要真实浏览器验收时：先确认应用与隔离测试账号条件
# 启动/管理员准备按 docs/08，已有服务不要重复启动
Push-Location frontend
npx playwright test e2e/stage-two.spec.ts
Pop-Location
```

未准备场景或账号时记为阻塞，不创建默认管理员、不重置已有账号、不以 mock 测试冒充真实验收。脚本只提出 manual 检查，不替用户完成依赖业务语义的场景选择。

## 日常示例

- **修改知识详情空状态**：project-context 定位 KnowledgeDetailView，读取 DESIGN 对应规范；调整组件，按前端计划验证并检查空状态。未变更接口，不重新分析数据库或运行全 E2E。
- **来源停用后收藏仍可见**：targeted-debug 用 traceId 和最小对象链复现；查看 SourceService、PublishedKnowledge、PersonalCenterService；修复后使用共享组回归及必要的来源→知识→收藏真实链路。根因与剩余问题记状态。
- **新增接口字段**：api-contract 查 Controller/DTO、knowledge/api.ts 和消费者，明确兼容/空值及权限；同步契约、实现与行为验证；test-changed 因契约变更扩大回归，完成后 code-review 核对一致性。
- **第二天继续未完成任务**：session-resume 读取状态，核对 HEAD 与未提交差异，只恢复下一步所需函数。若昨日相关测试输入/代码/环境未变则保留有效证据；修改依赖后重跑受影响部分。

## 持续维护与审查

P6只读核对入口：`ai-service/.venv/Scripts/python.exe -B scripts/role_permission_audit.py snapshot --output runtime/role-permission-p6/<唯一文件名>.json`；compare子命令用`--before/--after/--output`比较摘要，不执行回写。`scripts/generate_p6_verification.py`只更新[P6核实清单](../superpowers/plans/P6-migration-verification.md)中未被人工修改的自动草案区，建议均非授权。两工具只支持本checkout隔离MySQL，输出不含私人正文或凭据；单测`-m unittest discover -s scripts/tests -p 'test_role_permission_*.py'`不启外部服务。Test-Policy已接入workflow和11项工具单测。`P6MigrationVerificationTest`另在新建UUID schema运行真实Flyway/合成数据，结束仅删除自己的schema；正式业务库无迁移写入口。来源/科普集成和浏览器文件验收还须确认项目MinIO及转换服务可用，应用readiness不能替代存储前置检查。

新增/移动模块入口、表或测试时，同一次变更更新 MODULE_INDEX、对应模块文档和 Test-Policy。业务决定先更新 DECISIONS 的确认状态；设计未落地时模块文档继续标记待实现。不要用“更新日期”批量掩盖未核实内容。

结束任务核对：需求边界、已有修改保护、相关调用者、契约与状态一致、必要测试及证据、遗留问题与下一条动作。此流程依赖开发者执行和审查，目前未配置强制 CI 门禁，也不承诺未测量的额度节省比例。

## 本次文件清单

新增27份：

- 根入口：[AGENTS.md](../../AGENTS.md)、[MODULE_INDEX.md](../../MODULE_INDEX.md)、[DEVELOPMENT_STATE.md](../../DEVELOPMENT_STATE.md)、[DECISIONS.md](../../DECISIONS.md)。
- 模块设计：[identity.md](../modules/identity.md)、[account.md](../modules/account.md)、[source.md](../modules/source.md)、[content.md](../modules/content.md)、[knowledge.md](../modules/knowledge.md)、[platform.md](../modules/platform.md)、[community.md](../modules/community.md)、[qa.md](../modules/qa.md)、[learning.md](../modules/learning.md)、[recommendation.md](../modules/recommendation.md)。
- 技能：[project-context](../../.agents/skills/project-context/SKILL.md)、[api-contract](../../.agents/skills/api-contract/SKILL.md)、[targeted-debug](../../.agents/skills/targeted-debug/SKILL.md)、[incremental-test](../../.agents/skills/incremental-test/SKILL.md)、[session-resume](../../.agents/skills/session-resume/SKILL.md)、[code-review](../../.agents/skills/code-review/SKILL.md)。
- 脚本：[test-module.ps1](../../scripts/test-module.ps1)、[test-changed.ps1](../../scripts/test-changed.ps1)、[check-env.ps1](../../scripts/check-env.ps1)、[Test-Policy.ps1](../../scripts/Test-Policy.ps1)、[Invoke-TestPlan.ps1](../../scripts/Invoke-TestPlan.ps1)、[workflow.Tests.ps1](../../scripts/tests/workflow.Tests.ps1)。
- 指南：本文件 docs/workflow/README.md。

修改2份：[README.md](../../README.md) 增加工作流入口；[findings.md](../../findings.md) 标注历史快照。保留 PRODUCT.md、DESIGN.md、原阶段设计、已有业务改动和原开发脚本。


## Q0新增迁移的隔离验收入口（2026-12-11）

现有test-backend.ps1会导入开发库tcm_stage_one，不能把它当作自动创建独立测试schema的入口。Q0验收使用test-qa-isolated.ps1：核对本工作区MySQL状态，创建UUID schema和仅该库可用的临时身份，验证实际库名及主库访问拒绝后，在子进程复用原test-changed/test-backend；finally清理自有库/用户并比较主库指纹，不删现有数据。

```powershell
./scripts/test-changed.ps1 -PlanOnly
./scripts/test-qa-isolated.ps1 -Changed -Python runtime/qa-q0/verified/Scripts/python.exe
# 按失败点补验时使用实际类/方法，不默认再跑全部
./scripts/test-qa-isolated.ps1 -TestPattern cn.tcm.platform.qa.RagContractTest
```

包装器拒绝可能绕过数据源的Spring JSON/Java配置及独立Flyway连接覆盖；Flyway跟随每个测试自己的数据源，兼容既有DynamicPropertySource独立schema。仅子进程设置spring.test.context.cache.maxSize=4，减少长套件缓存pool造成连接耗尽，不改MySQL全局上限或应用配置。拥有独立schema的Spring夹具需在类结束时关闭context，避免删库后缓存pool继续重连。

本轮输入、首轮失败/分组补验及未配置模型的准确边界见[Q0执行记录](tasks/2026-12-11-core-mainline-q0.md)；结果通过仅对应已执行命令，不表示Q1—Q4业务已实现。

## Q1 Redis基础设施与连接层

2026-12-15第五批新增[向量组件验收](tasks/2026-12-15-q1-batch-five.md)。项目根以验证Python执行`scripts/run_q1_vector_acceptance.py`，只创建带UUID/runId标签的固定镜像Chroma，实际写读删使用合成1024维向量，不调用收费模型；核标签后删除自有容器/匿名卷。普通AI测试的真实项条件skip不记通过。当前HTTP执行器/自动Work仍未安装，组件通过不表示Java提交、图谱和激活可用。

第四批租约/消费/内部认证与Lua裁剪见[本批记录](tasks/2026-12-14-q1-batch-four.md)。正式store/提交执行器尚未安装；默认不消费任务，Python写入口明确503。Streams/PEL/恢复合并在IndexStreamsIntegrationTest，用现有UUID投递验收包装器执行；批次证据需保留带runId的报告，不能将固定别名文件当成不可变历史。安全回归同时检查原parse/process/probe错误处理，新增RequestValidationError处理器须保留旧路由处理器。

2026-12-13第一批基础验收完成，[运行与配置](q1-redis-configuration.md)说明双实例启动/停止、凭据与应用环境加载，[执行记录](tasks/2026-12-11-q1-batch-one-redis.md)保留中断、环境故障及分轮补验证据。真实Redis测试显式设置TCM_Q1_REDIS_TESTS=1；重启/AOF检查只操作UUID临时Compose项目，Java连接测试只写删UUID合成键。RedisApplicationAvailabilityIntegrationTest在Flyway前强制检查UUID隔离数据源，必须使用test-qa-isolated.ps1。基础通过不表示outbox、消费者、业务缓存或索引worker已经实现。

2026-12-14第二批新增严格v2/运输类型、V35/V36账本与SQL-only outbox/relay，见[第二批记录](tasks/2026-12-13-q1-batch-two.md)。有这些待应用迁移时共享回归一律走UUID MySQL包装器；source/science/content/knowledge共享async_jobs的计划现包含IndexDispatchIntegrationTest。真实投递故障必须用scripts/run_q1_dispatch_acceptance.py启动私有Redis夹具，不能给普通test-backend硬塞真实开关后操作共享实例。此入口可用--test-pattern '*'运行完整后端，其他层按PlanOnly与依赖审查分别执行并合并记录；条件skip不能充当真实验收。

### 原生Windows迁移出现OS32/errno168时

先保存首错及MySQL日志，查连接和事务，不改已执行迁移或原样重跑大套件。若释放/重启项目隔离MySQL后仍复现，可用独立Linux迁移补验入口：

```powershell
docker pull mysql:8.0.42
runtime/qa-q0/verified/Scripts/python.exe scripts/run_q1_migration_acceptance.py --test-pattern 'cn.tcm.platform.qa.IndexExecutionMigrationTest#upgradePreservesEveryOldColumnAndRowAndChecksLedgerConstraints'
```

先完成原backend测试编译；入口验证编译的V35/V36与源码一致，使用原test-classes/classes和同版服务，独立UUID容器/卷及回环随机端口，私有POM只执行surefire:test，不修改原项目runtime/dev-mysql.json。默认无参数仅用于本地已有full-failures.json的8项补验；新检出须显式给方法，禁止通配或非迁移类。前后核对本机主库指纹、清理自有Docker资源。Linux通过只证明该代码在该环境的迁移结果，不能写成原生Windows文件占用已修复；结果与环境必须分开记。


Q1第三批继续沿UUID包装器执行快照/事件共享回归，见[任务记录](tasks/2026-12-14-q1-batch-three.md)。Windows迁移文件占用补验可显式追加`--output-directory runtime/q1-batch-three`；输出目录只接受本项目runtime下的Q1批次目录，私有UUID项目/卷与原编译类/迁移约束保持不变。这样本轮结果不会覆盖第二批linux-migration-result.json及其历史证明。工具guard测试从项目根运行时设置`$env:PYTHONPATH='scripts'`，再用验证环境执行`-m unittest scripts/tests/test_qa_migration_runner.py`；缺该导入路径的命令不计工具通过。

### 隔离回执与二进制字段

在本项目 MySQL 在线时运行 `./scripts/test-qa-isolated.ps1 -TestPattern PersonalCenterIntegrationTest`。脚本先对主库连续读取两次一致的只读快照，验证临时身份无法读取主库后才启动测试。结束后按本次 schema 查找 `runtime/qa-q0/<schema>-isolation.json`，核对 exitCode 为 0、mainUnchanged 和 cleaned 为 true、cleanupFailed 为空，同时核对 Maven 的失败、错误和跳过数量。

主库指纹查询在 MySQL 客户端使用 `--binary-as-hex` 表示 BINARY、VARBINARY 和 BLOB 等二进制列，其余文本严格按 UTF-8 解码。不要通过忽略解码错误或替换字符修复指纹失败。含二进制值的旧版指纹可能与新版不同，应比较同一次运行的前后值。回执只保存摘要和执行结果，不保存表数据。

## 首页与自测真实浏览器验收

先执行 ./scripts/test-changed.ps1 -PlanOnly。HomeLearningBrowserTest 仅在显式开启时运行。使用刚构建的前端 dist、随机端口的 Spring Boot、独立 QA 库和本机 Edge。脚本只允许目标库名匹配本轮 qa_q0_*，不在开发主库创建测试账号。预览端口 19457 须空闲。PowerShell 在项目根执行以下命令，开启标记只用于这个隔离测试进程。

```powershell
npm.cmd --prefix frontend run build
if ($LASTEXITCODE) { throw 'Build failed' }
$env:TCM_HOME_LEARNING_BROWSER='1'
try {
    pwsh -NoProfile -File scripts/test-qa-isolated.ps1 -TestPattern 'HomeLearningBrowserTest,HomeRecommendationIntegrationTest,ReadingQuizIntegrationTest,ProfessionalAuthorizationIntegrationTest'
    if ($LASTEXITCODE) { throw 'Browser acceptance failed' }
} finally { Remove-Item Env:TCM_HOME_LEARNING_BROWSER -ErrorAction SilentlyContinue }
```

观测 runtime/home-learning-step.log 及 runtime/learning-preview 下的合成内容截图。检查隔离回执 mainUnchanged 和 cleaned。前置知识、范围授权、社区内容和一条偏好由测试夹具提供，真实登录、前端页面和 API 负责投稿审核、作答、历史与推荐交互。
