# Q0具体实施计划

> 当前结果（2026-12-11）：用户授权后已逐项实施，38/38执行步骤完成，真实模型小样与双store验收通过；详见末尾交接和执行记录。正式worker/检索/生成业务仍属Q1—Q4。未暂存、提交或推送。下文保留原设计和执行条件。

**目标：** 为Q1—Q4交付经过验证的内部契约、RAG资格、兼容数据基础和真实依赖适配。

**架构：** Java独占业务状态/租约/证据权威；Python使用薄适配器连接生成、嵌入、Chroma和Neo4j；外部写采用每attempt独立产物，后续由Java清单提交决定可用性。

**技术栈：** 现有Java17/Spring Boot/Flyway/MySQL、Python3.11/FastAPI/Pydantic/httpx；Chroma采用现有httpx的REST v2薄客户端，Neo4j驱动经实际兼容验证后锁定（见实施调整）。

设计依据：[Q0具体设计](../specs/2026-12-11-q0-foundation-design.md)。基线main / `72b43466`；实施前核对实际HEAD及diff，不按本文撤销后来修改。

## 0. 执行约定与范围

- 每个代码任务按“先加行为测试→执行并确认预期失败→最小实现→同输入验证→差异审查”进行。失败记录保留，不把编译失败冒充业务RED。
- 方案未批准前只可继续核对设计；本计划不自动开始业务代码、迁移或收费探针。
- 首次与每个影响范围变化时执行`./scripts/test-changed.ps1 -PlanOnly`；检查plan.json中的paths、steps与missingCoverage，不按文件名随意削减安全回归。
- 下述新增路径为计划创建，不能作为当前存在入口引用。每个任务结束记录源码/锁/环境指纹及实际命令、失败/跳过/未执行，不承诺虚构用例数。
- 默认不启动服务或全E2E；实际依赖探针用独立profile和合成文本；运行应用统一用dev.ps1，先核对本地profile端口和进程归属。
- 数据库隔离是执行前置：现有test-backend.ps1会导入tcm_stage_one，不能直接用它验证新增迁移。任务1先建立下述隔离包装器，所有涉及Spring/Flyway的命令经包装器运行；新集成测试同时采用CommunityCircleIntegrationTest的UUID schema模式，不能只凭@Transactional宣称未改主站。

## 任务1：冻结类型契约与验收夹具（无外部依赖）

文件：新增`contracts/qa-internal.md`、`backend/src/main/java/cn/tcm/platform/qa/domain/RagContracts.java`、`ai-service/app/qa_contracts.py`；修改`contracts/README.md`；新增`backend/src/test/java/cn/tcm/platform/qa/RagContractTest.java`、`ai-service/tests/test_qa_contracts.py`；共享样例放`contracts/fixtures/qa-v1/`。

- [x] 先新增`scripts/test-qa-isolated.ps1`及`scripts/tests/qa-isolation.Tests.ps1`：核对runtime/dev-mysql.json的scratch绝对路径属于当前runtime，创建qa_q0_加UUID的独立schema；在子进程用SPRING_DATASOURCE_URL/USERNAME/PASSWORD覆盖应用配置，调用现有test-backend.ps1（-TestPattern）或test-changed.ps1（-Changed），不复制测试选择规则。验证子进程实际schema匹配后才允许Flyway，finally仅清理本次命名schema并恢复环境；错误目标必须拒绝，凭据不进日志。共享回归也通过该包装器，保留主库前后指纹。
- [x] 按设计节7写请求/响应字段、ID/UTC/错误、幂等和兼容范围，明确Q0仅安装probe，upsert/remove/retrieve/generate仍未实现。
- [x] 写入最小正例：contractVersion=1、jobId/attemptNo/generation/artifactId/configHash/contentHash；正例包含无segmentId但有evidenceId/readingEditionId/locator。
- [x] 为未知版本、非十进制ID、错误hash、空chunk、超过64chunk/8000码点、非白名单channel、任意Cypher和额外危险字段写两端反例；两端解析同一组夹具必须一致。
- [x] 执行两端契约测试，先确认失败指向待补类型/约束；补Java records及Pydantic模型，序列化时不丢失ID精度。
- [x] 在契约中标出应用token为现有固定密钥、runToken为短期任务凭据；禁止写“已实现短期应用身份”。

命令（包装器创建后）：`./scripts/test-qa-isolated.ps1 -TestPattern cn.tcm.platform.qa.RagContractTest`；在ai-service目录执行`.\.venv\Scripts\python.exe -m pytest tests/test_qa_contracts.py -q`。预期：夹具正反例分类一致；未装业务路由不声称业务接口通过。

验收：A01类型部分、A05类型部分；交付冻结协议v1及两端测试。

## 任务2：严格RAG资格与冻结证据快照

文件：新增`knowledge/application/RagEligibility.java`、`knowledge/domain/RagEvidenceSnapshot.java`、`knowledge/infrastructure/RagEvidenceRepository.java`（以上均在backend/src/main/java/cn/tcm/platform下）；新增`backend/src/test/java/cn/tcm/platform/RagEligibilityIntegrationTest.java`。读取并复用SourceEvidence/SourceReadingData/KnowledgeService的对应规则，默认不改公开阅读门禁。

- [x] 用独立MySQL测试夹具建立“已审核来源＋精确阅读范围＋正式知识”正例；不得使用既有账户/主站数据。
- [x] 先写当前版、旧版、作者停用、私有、来源停用、LEGACY_UNCONFIRMED、RAG撤权、quote撤权、覆盖外、跨文档阅读版、错误quoteHash、失效关系目标的反例。
- [x] 运行定向测试确认资格门面缺失/反例不满足；实现批量资格读取与固定范围重建，返回不可变快照及内部错误分类。
- [x] 保持indexable已有“全部依据合格”的保守语义；公开阅读仍按原规则运行，不能直接替换PublishedKnowledge。
- [x] 加入先取候选后撤权的重验用例；确认第二次读取拒绝。Q3的流式撤权另验，不以此替代。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern RagEligibilityIntegrationTest`；再按PlanOnly计划补来源/知识/身份共享消费者；必要类名以当前策略输出为准。

验收：A04/A05资格部分；来源/公开阅读既有行为未回退。

## 任务3：追加清单与引用兼容迁移

文件：新增`backend/src/main/resources/db/migration/V34__rag_foundation.sql`（执行前核实序号）、`backend/src/test/java/cn/tcm/platform/RagFoundationMigrationTest.java`；新增`docs/database/2026-12-11-q0-rag-foundation.md`；更新字段字典/关系规则相应增量入口。

- [x] 把设计节6逐列写入数据库增量文档，明确长度、默认值、可空、FK/唯一索引/CHECK与服务层跨表一致性约束。
- [x] 建立V33升级夹具和空库夹具，固定旧数据指纹；新测试先验证目标表/字段缺失。
- [x] 编写追加迁移，创建generations/head/artifacts及qa命中/引用锚点字段；只初始化空head，不初始化活动代次。
- [x] 验证全部既有迁移checksum不变；升级后原有行与旧列指纹一致；无segmentId的新精确引用可保存。
- [x] 验证非法状态/负数量/重复attempt-channel/外键孤儿失败；旧qa行新字段仍NULL，不伪造锚点；迁移不连接远端服务。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern RagFoundationMigrationTest`；迁移属于全栈保守选择，最终执行PlanOnly选中的完整必要回归，不只验新类。

验收：A06；以真实隔离MySQL结果为准，不修改主站库做验收。

## 任务4：配置、适配器与依赖锁

文件：修改`ai-service/app/core/settings.py`、`requirements.in`、`requirements.lock`、`.env.example`、`scripts/Import-DevEnvironment.ps1`、`infra/compose.infra.yml`、`infra/README.md`；新增`ai-service/app/providers/{embedding,generation}.py`、`app/indexes/{chroma_store,graph_store}.py`、`tests/test_qa_settings.py`、`tests/test_qa_providers.py`。

- [x] 配置测试先覆盖缺少可选组仍可解析、显式启用却参数无效、密钥脱敏、生成与嵌入不同key/base URL、维度不一致、非有限向量、请求超时/401/429；不得在单测调用外网。
- [x] 实现显式HTTP适配器与独立客户端生命周期，关闭无界重试；生成/嵌入都有硬超时，记录实际模型而非仅请求模型名；不加载默认本地嵌入模型。
- [x] 增加Chroma/Neo4j独立profile，明确回环端口、持久卷与测试命名空间；镜像用核验过的固定版本/摘要，不使用latest，不改MinIO/转换器现有入口。
- [x] 在Python3.11干净临时环境解析依赖并更新in/lock；锁生成过程及工具版本写README；安装锁后pip check和真实import通过才确定版本组合。
- [x] 环境导入仅增加白名单QA字段，当前进程优先；ignored runtime/qa.env不进Git；不覆盖现有AI_INTERNAL_TOKEN/JWT或端口profile。

命令：ai-service目录`.\.venv\Scripts\python.exe -m pytest tests/test_qa_settings.py tests/test_qa_providers.py -q`；对干净验证环境执行`python -m pip install -r requirements.lock`、`python -m pip check`；`docker compose -f infra/compose.infra.yml config --quiet`只证明配置可解析，不能作为服务验收。

验收：A03与配置反例；干净环境验证不得直接升级正在运行的主站venv。

## 任务5：产物清单的基础规则与安全能力探针

文件：新增`backend/src/main/java/cn/tcm/platform/qa/domain/IndexArtifactPolicy.java`、`backend/src/test/java/cn/tcm/platform/qa/IndexArtifactPolicyTest.java`；新增`ai-service/app/dependency_probe.py`、`app/probe_api.py`、`tests/test_dependency_probe.py`；修改`app/main.py`、`tests/test_health.py`。Java公共CapabilitiesController只在确需补兼容字段时修改，qa.available保持false。

- [x] 先写规则反例：旧attempt提交、configHash不同、产物计数/摘要不符、非READY读取、非ACTIVE代次、未齐双路激活。实现纯规则，明确Q1仍需真实事务/CAS和晚写并发测试。
- [x] 探针单测用HTTP mock/假store覆盖无凭据、错误凭据、超限体、READ_ONLY零模型调用/零写入、GET零调用、过期状态、超时和局部失败。
- [x] 实现设计节8的分层状态和缓存；probe运行互斥，拒绝同进程并发探针，不在GET后台悄悄重试收费请求。
- [x] ISOLATED_SMOKE只能使用合成公开测试句、一次嵌入和一次有限输出生成；测试store必须按probeId精确写读删，失败时返回脱敏残留标识。
- [x] 将新的probe路径纳入Python鉴权前置和请求大小保护；确认原parse/process鉴权仍在，不只依赖body校验之后的认证。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern cn.tcm.platform.qa.IndexArtifactPolicyTest`；ai-service目录`.\.venv\Scripts\python.exe -m pytest tests/test_dependency_probe.py tests/test_health.py -q`。

验收：A01/A02/A07基础；即使provider依赖READY，generation.available及Java qa.available仍false。

## 任务6：真实依赖隔离验证与证据记录

文件：新增`scripts/probe-qa.ps1`、`scripts/tests/qa-probe.Tests.ps1`；更新`ai-service/README.md`；原始报告写ignored `runtime/qa-q0/<run-id>/`。

- [x] CLI使用`-Mode ReadOnly`默认参数；`-Mode IsolatedSmoke`为显式选择；先验证没有配置时清晰失败、日志无敏感值、清理仅接受本probeId，不自动启动服务。
- [x] 只读检查当前版本、配置是否存在（不打印值）、Python/依赖导入、Chroma/Neo4j版本及连通性；错误保留分类，不用端口开放代替应用认证成功。
- [x] 对配置齐全的独立服务执行真实ISOLATED_SMOKE；实际返回向量维度必须等于配置，生成结果必须来自提供商实际响应；隔离store写读删均成功。
- [x] 记录runId、HEAD、输入指纹、lock哈希、提供商/模型/维度、服务版本/镜像摘要、耗时、清理结果。用量缺失写unknown，不估造费用。
- [x] 若模型/嵌入/服务未配置，继续其他独立任务；此项保持未完成并列出缺少哪个配置组，不写Q0全通过，不要求用户把密钥发到聊天。

计划命令（脚本创建后）：`./scripts/probe-qa.ps1 -Mode ReadOnly`；`./scripts/probe-qa.ps1 -Mode IsolatedSmoke`。预期：各组件明确通过/失败/未配置，合成对象全部清理或准确列出残留；不触碰正式业务数据。

验收：A08；真实依赖结果不能被mock或旧健康测试替代。Q0不验证模型答案质量、真实知识检索质量或首字2秒目标。

## 任务7：增量覆盖、审查和Q1交接

文件：修改`scripts/Test-Policy.ps1`、`scripts/tests/workflow.Tests.ps1`、`docs/modules/qa.md`、`MODULE_INDEX.md`、`DEVELOPMENT_STATE.md`；按实际改动同步knowledge/source模块文档、contracts、架构与数据库增量入口。

- [x] 测试策略加入RagContract、RagEligibility、RagFoundationMigration、IndexArtifactPolicy及新增AI测试；QA基础已有专项后，missingCoverage改为准确列出“会话/检索/流式尚未实现”，不可直接清空所有缺口。
- [x] 对新增scripts/probe-qa及环境/依赖/迁移/共享资格变化补规则；运行workflow自检，断言原共享来源/知识/身份安全回归仍被选中。
- [x] 执行`./scripts/test-changed.ps1 -PlanOnly`保存plan；审查动态SQL/共享表/公开资格和前后端能力消费者，按风险补必要覆盖。
- [x] 执行`./scripts/test-qa-isolated.ps1 -Changed`，由包装器调用`test-changed.ps1`实际选中计划；如有环境失败，保留首轮结果、原因、改变条件后的补验范围，不合并声称一次全绿。
- [x] 真实浏览器仅在公共能力/导航行为发生变化时定向验收“问答仍显示未开放、原阅读/解析入口仍可用”；没有前台变化则不默认跑全E2E。
- [x] 自审完整diff、链接、敏感信息、迁移兼容、API/DTO/Pydantic一致性，逐条登记A01—A10结果；未完成的真实依赖不得勾选。
- [x] 更新交接：实际HEAD/工作区、改动文件、命令/结果/日志、模型与服务配置验证结论、剩余Q1—Q4缺口。下一条动作写“Q1独立索引worker”，不得写“问答已上线”。

命令：`./scripts/tests/workflow.Tests.ps1`、`./scripts/test-changed.ps1 -PlanOnly`、`./scripts/test-qa-isolated.ps1 -Changed`、`git diff --check`。预期：策略自检通过，必要计划通过且明确未实现范围；没有未说明的失败/阻塞。

验收：A09/A10与总矩阵；全部满足才标Q0已验收。提交/推送须按当轮明确授权执行。

## 依赖顺序、检查点和风险

顺序：1→2→3→4→5→6→7；外部配置缺失时不阻断1—5与7的文档/策略准备，6保持未验收。每次交接保留第一个未完成复选框，从该处恢复，不默认重跑未变化文件和旧测试。

| 检查点 | 可评审产物 | 不可越过的门槛 |
|---|---|---|
| C1：任务1—3 | 契约/资格/数据库基础 | 类型正反例、真实MySQL升级和公开读取兼容 |
| C2：任务4—5 | 锁文件/适配器/能力探针 | 干净环境、原解析回归、状态诚实、过期写基础规则 |
| C3：任务6—7 | 真实依赖报告与最终差异 | 模型/嵌入/双store真实小样，清理和必要回归全部留证 |

主要风险：缺少嵌入独立提供商/维度、服务版本兼容、历史v1任务无真实代次、旧Neo4j唯一键与多代次冲突、阅读锚点无法重建。对应处理已分配至4/6、4/6、Q1输入归一化、Q1新标签隔离、任务2；不通过放宽授权或伪造成功消除风险。

Q1实施时必须接续：独立worker/续租与新事务、历史任务逐项当前资格核验、attempt隔离外部晚写、READY清单CAS提交、双路同事实代次切换、精确删除与恢复重索引、管理员重试的索引资格分支和任务页serviceMessage更新。这些没有在Q0代码基础中被自动完成。


## 本轮交接（2026-12-11）

最终补验：用户确认Key后，真实生成/嵌入两项READY/OK，报告17ce5feb-6d7b-42b0-a3e6-c794385dd619；实际text-embedding-v4/1024维、qwen-plus非空响应。结合此前双store真实写读删，A08补齐，38/38步骤完成，Q0基础包验收通过。下一条开发动作是Q1独立索引worker，本轮未开始；历史37/38记录见下，不覆盖当时失败/未验收事实。

后续选型已确认：百炼北京qwen-plus与text-embedding-v4/1024维/cosine，非密钥配置已写入runtime/qa.env，Key由用户核对或替换；待用户通知后继续第29步真实模型小样。未发起模型请求，A08仍部分通过，37/38勾选不变。

37/38项执行步骤完成。任务6真实小样的双store部分通过，生成/嵌入按用户决定后置，A08部分通过，Q0不标全验收。下一步按[配置说明](../../workflow/qa-model-configuration.md)补两组模型配置与真实小样，之后进入Q1独立索引worker。完整分轮结果、差异自审与验收矩阵见[执行记录](../../workflow/tasks/2026-12-11-core-mainline-q0.md)。

## 实施调整（2026-12-11）

用户已授权本计划开发并明确不提交推送。任务1补齐remove/retrieve共享夹具及图谱事实白名单；任务4实测发现Chroma SDK默认无HTTP超时，HttpClient覆盖自定义传输，且generic Client拒绝自定义API。经SDK源码和真实请求核对后，最终使用app/indexes/chroma_http.py的REST v2客户端，复用httpx，删除未能生效的shim并从依赖锁移除chromadb-client；Neo4j仍使用官方5.28.8驱动。不改变MySQL权威/投影/权限/任务边界。此调整及真实补验记录见Q0执行记录。

用户明确尚未选择模型，本轮先完成其他工作；任务6中的真实生成/嵌入调用和相关模型验收保持未完成，配置指南已提供，不以mock或store通过代替。


最终契约补齐说明：除请求，还定义IndexResult/RemovalResult/RetrievalResult；共享夹具44份并验证Java完整序列化往返。upsert追加nodes，冻结六类知识的版本名称/别名并验证关系两端与源chunk；不要求Python猜测自由文本或读MySQL。类型尚未对外安装业务路由，Q1接入时以contracts/qa-internal.md为实际协议入口。
