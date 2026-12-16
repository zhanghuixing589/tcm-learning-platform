# Q1索引执行实施计划

## 双路执行与运维联调（2026-12-15）

2026-12-16，12 项任务共 66 步分轮完成。当前实现范围、分批证据与 B01—B20 验收范围见[后续任务记录](../../workflow/tasks/2026-12-15-q1-completion.md)。早期批次和失败记录保留。下一步为 Q2 检索与方剂文本候选。


## 第五批组件验收完成（2026-12-15）

任务7五步完成，计划36/66，余30步。Python133通过/11条件跳过、真实固定Chroma22项通过、workflow98断言、工具20通过/1条件跳过。向量组件可调用，但HTTP/自动Work与Java提交仍未安装；合成向量不替代真实模型闭环。完整范围、持久回执/根摘要规则、独立实例清理及未执行层见[第五批记录](../../workflow/tasks/2026-12-15-q1-batch-five.md)。下一批从任务8开始；此前批次段落保留历史进度。

## 第四批执行范围（2026-12-15，组件验收完成）

授权任务6的租约、消费者/恢复、独立调度与双身份HTTP边界；任务5的双流建组/按容量消费同步实现。IndexJobLeaseIntegrationTest、IndexInternalApiIntegrationTest、IndexStreamsIntegrationTest、IndexSchedulerTest已建立；Streams/Recovery采用同一真实MySQL＋Redis测试类，避免重复初始化夹具。IndexJobs包含固定既定租约策略，未另设可调IndexProperties。正式IndexScheduler.Work需在任务7—9接入，不用空worker耗尽任务；Python写入口活任务校验后明确503。当前组件首轮14项通过，新增冻结删除校验/阻塞隔离专项在后续回归记录中核对，最终进度以[第四批](../../workflow/tasks/2026-12-14-q1-batch-four.md)为准，当前31/66步骤完成，余35步；本批分轮验收及复用迁移证据见上述记录。

## 第三批执行范围（2026-12-14，本批验收完成）

用户授权任务3/4快照准备及正式发布/失效/历史任务接入，任务3/4已完成实现、增量测试及分轮验收；当前23/66步骤完成，43条待开发。后端426项分轮覆盖，最新45项修正补验全部通过；不称单次Windows全绿。记录见[第三批](../../workflow/tasks/2026-12-14-q1-batch-three.md)。事件意图复用async_jobs，按D47在业务失效事务即冻结明确cleanup_items；后续worker仅恢复，不扩大集合。未启动主站调度、消费者、模型/store写入或业务缓存，不提交推送。

## 第二批执行范围（2026-12-14，本批组件验收完成）

本批实现任务1核心wire契约/规范摘要、任务2执行账本、任务5事务outbox与Streams投递接口。V35七表/扩列、V36代次检查列及独立relay已落地，默认关闭；正式发布/失效/历史队列联动依赖任务3/4，消费者、执行worker、HTTP索引/回调与业务缓存仍未实施。完整后端404项396通过，5个旧总数断言及3个Windows文件占用错误在同版独立Linux环境8项全部补验通过，404项分轮覆盖（非单次Windows全绿）。当前结果见[第二批记录](../../workflow/tasks/2026-12-13-q1-batch-two.md)。不将基础运输证明当作B01—B20全部完成。

2026-12-14：按本批证据共13/66完成，53条待开发。任务1剩余HTTP/活token及完整上下文联动、任务3/4业务接入和后续worker/缓存均未完成；任务5隔离测试由IndexRedisConnectionsIntegrationTest与IndexDispatchIntegrationTest等价覆盖，未另建重复类。

## 第一批执行范围（2026-12-11实现，2026-12-13基础验收完成）

用户已授权先接Redis基础设施与项目连接；先执行任务5中依赖/双实例/配置部分，具名连接和基础TTL/Streams/隔离验收已实现，完整结果见[第一批记录](../../workflow/tasks/2026-12-11-q1-batch-one-redis.md)。不要求本批先完成V35/relay/消费者或业务缓存；这些仍按下方顺序后续实施。只有完整任务验收满足才能勾任务步骤，基础命令通过不代替B15—B20。默认连接开关关闭，dev_redis生成的本地文件显式启用两个连接，worker并未实现。原12任务/66步骤不删除；本批完成后再按记录更新相应部分，不把全Q1标完成。

2026-12-13：第一批R01—R07完成，仅下方任务5的依赖与双实例/具名连接两条勾选（2/66），其余64条待开发。后端384项分轮覆盖（含中断复用及环境故障补验），真实Redis基础/完整Spring离线降级已验证；任务5的relay、消费与业务恢复验收仍未完成。下方“仅计划/未开发”描述方案编制时点，不能替代此进度。

2026-12-11。仅计划，尚未开始开发。用户本轮不授权实现、迁移、启动服务或模型调用；不暂存、提交或推送。当前codex/q0-foundation / 72b43466和全部Q0工作区改动必须保留。后续明确实施后，在当前会话按检查点执行，不默认启用子代理。

**设计输入：** [Q1具体设计](../specs/2026-12-11-q1-index-execution-design.md)、[Q0验收](../../workflow/tasks/2026-12-11-core-mainline-q0.md)、[Q0已定义类型](../../../contracts/qa-internal.md)。本包不实现Q2—Q4业务。

**完成标准：** B01—B20全部有本次输入对应的真实证据；任务SUCCEEDED、mock、Q0小样均不能替代正式产物、并发与真实模型验收。

**架构：** MySQL业务事务写outbox和dispatch槽，独立relay投Redis Streams；消费者只按jobId定向取得SQL租约，Python隔离写入/读回，Java提交后才ACK。Redis缓存索引摘要/统计，权限与当前资格仍每次核MySQL；缓存与队列使用独立实例。取代前版仅数据库轮询执行方案。

**技术栈：** 现有Java17/Boot3.5.16/JdbcTemplate/Flyway/MySQL，拟新增BOM管理的Spring Data Redis/Lettuce与Redis7命令集；Python3.11/FastAPI/Pydantic/httpx、Chroma REST v2、Neo4j5.26.35/驱动5.28.8不增加Python Redis依赖。Vue3/Vitest/Playwright仅维护任务页。

## 1. 文件责任与接入点（以下为拟新增/修改）

| 文件/目录 | 单一责任 |
| --- | --- |
| backend/.../qa/domain/IndexManifest.java、IndexLease.java、IndexLifecycle.java | 不可变输入/批次/摘要规则、索引租约、状态转换；保留Q0 RagContracts与IndexArtifactPolicy，不把全部逻辑放一个类 |
| backend/.../qa/application/IndexManifestService.java、IndexTargetService.java | 严格证据/关系到固定snapshot，目标epoch与双路指针 |
| backend/.../qa/application/IndexJobs.java、IndexCommitService.java、IndexReadFence.java | 独立claim/heartbeat/retry；短事务条件提交；Q2可复用当前可读门禁 |
| backend/.../qa/application/IndexInvalidationService.java、IndexGenerationService.java | 依赖失效、精确清理计划；构建/检查/激活/回退 |
| backend/.../qa/infrastructure/IndexOutbox.java、IndexRepository.java | 只做事务意图写入和投影清单SQL；Outbox不反向注入业务服务 |
| backend/.../qa/infrastructure/IndexDispatchRepository.java、IndexDispatchRelay.java | SQL运输槽/发布租约、XADD与发布结果CAS；不把SENT当业务成功 |
| backend/.../qa/infrastructure/IndexStreamConsumer.java、IndexStreamRecovery.java | 受控组消费、ACK、PEL接管、MySQL补发及安全裁剪；不得抢SQL活租约 |
| backend/.../qa/infrastructure/IndexSummaryCache.java | 版本键cache-aside、DTO上限、TTL抖动、故障回源，不缓存资格 |
| backend/.../qa/infrastructure/IndexRedisConfiguration.java、IndexRedisProperties.java | 两实例显式Qualifier、专属BLOCK连接和超时/有界资源 |
| backend/pom.xml、backend/src/main/resources/application.yml | 新Redis starter由现有Boot BOM统一版本；可选配置与默认关闭启动兼容 |
| infra/compose.infra.yml、infra/redis/{cache.conf,streams.conf,trim-index-stream.lua} | 新qa-redis profile、缓存/运输独立策略/ACL、固定有界安全裁剪脚本；真实镜像digest实施时核定 |
| backend/.../qa/infrastructure/IndexAiClient.java、IndexScheduler.java、IndexProperties.java | 有界HTTP、独立派发/心跳与维护tick、配置验证 |
| backend/.../qa/api/IndexLeaseController.java、IndexGenerationController.java、IndexDtos.java | 内部活租约校验、技术权限代次API与DTO |
| backend/.../qa/infrastructure/IndexInternalAuthenticationFilter.java | 内部回调在MVC读取body前核应用身份、路径job与活token，实际流体积限制 |
| backend/.../knowledge/{application/RagEligibility,domain/RagEvidenceSnapshot,infrastructure/RagEvidenceRepository}.java | 复用并按需扩固定名称/依赖读取，不改旧PublishedKnowledge公开阅读语义 |
| backend/.../content/ReviewService.java、knowledge/application/KnowledgeProposals.java、KnowledgeService.java | 两条正式发布路径和知识停用的事务索引意图 |
| backend/.../source/application/SourceRights.java、SourceService.java、SourceJobs.java | 来源授权/停用失效；索引重试委派及技术任务view；解析claim不加索引类型 |
| backend/.../identity/application/IdentityService.java、infrastructure/SecurityConfiguration.java | 作者状态变更索引联动；确切内部回调路径放行后仍须服务/活任务双校验 |
| backend/src/main/resources/db/migration/V35__rag_index_execution.sql、V36__rag_generation_checks.sql | 七张执行/运输账本表、V34与jobs/attempts追加列/约束/索引；实施时核对编号，旧迁移不改 |
| ai-service/app/index_contracts.py、index_manifest.py、index_api.py、index_execution.py | 严格v2模型、规范hash/批次、认证前置路由、写/封存编排 |
| ai-service/app/indexes/vector_projection.py、graph_projection.py、chroma_http.py | 正式投影读写/删除；扩受控Chroma REST能力，不复用probe业务数据 |
| ai-service/app/providers/embedding.py、core/settings.py、main.py | 按需扩受控调用、Q1配置与路径安装；原parse/process/probe行为不回退 |
| frontend/src/modules/knowledge/JobsView.vue、api.ts、JobsView.test.ts | 既有任务页真实分类、持久化进度、错误/重试；不创建问答页面 |
| contracts/qa-indexing.md、fixtures/qa-index-v2/ | 真实Q1协议与跨语言相同夹具；Q0 v1类型/夹具保留 |
| scripts/Test-Policy.ps1、tests/workflow.Tests.ps1、Import-DevEnvironment.ps1 | Q1真实套件纳入选择、环境白名单和场景自检，不放宽保守覆盖 |
| MODULE_INDEX.md、DEVELOPMENT_STATE.md、docs/modules/{qa,knowledge,source,platform}.md | 实际入口、开发状态与下一条动作 |

backend/...代表backend/src/main/java/cn/tcm/platform，测试放backend/src/test/java/cn/tcm/platform/qa；现有跨域集成测试仍在其原位置。表/API/文件为计划名，创建前若代码已有同职责对象应复用或记录等价命名，不能暗改协议语义。

## 2. 开工前置与证据隔离

实施授权到达后先status/HEAD/定向diff/输入哈希，再预览：

```powershell
./scripts/test-changed.ps1 -PlanOnly
```

本工作区Q0仍未提交，PlanOnly会选择Q0＋Q1全部差异；它是保守最终覆盖起点，不等于本次文档需要执行业务测试。实现过程中按下方定向RED/GREEN；最终按实际计划合并执行一次必要覆盖，不能因为文件名像qa就跳身份/审核/来源安全。

所有新集成/迁移测试使用qa_isolation包装器或自身UUID schema，不直接调用会导入主站数据源的test-backend执行新迁移。真实store夹具使用独立runId命名空间、Q1专属generation、节点key/属性前缀及Chroma collection，精确清理；同数值generationId在不同测试库不能碰撞外部正式数据。变更前后保存主库指纹，已有账号/正文/模型Key不入日志或测试样例。

Q1真实模型测试显式由新增测试的TCM_Q1_REAL_MODELS=1选择，真实store由TCM_Q1_STORE_TESTS=1、真实Redis由TCM_Q1_REDIS_TESTS=1选择，三个开关均尚未实现。缺依赖记skipped/blocked，不能计B12/B15—B20通过。真实Redis测试使用独立缓存/Streams实例和runId键/组，禁止FLUSHALL/共享DB清空；可重启自有实例/模拟AOF丢失，不能动用户已有Redis或其他项目卷。生成模型不参与Q1；受控假嵌入只用于故障注入，B12/B20另走实际text-embedding-v4与Streams生产主路径。

## 任务1：冻结v2协议与规范manifest

**目标：** 先解决Q0单批类型与完整artifact/事实原文语义差异。关联B05/B06/B11。

- [x] 在contracts/qa-indexing.md写明只读config、upsert/seal/remove、Java validate、generation管理API及Streams消息v1（4KiB/无token正文）的字段/状态/空值与2MiB/16KiB限制；所有路径标未实现，v1不安装索引路由。
- [x] 新增qa-index-v2共享夹具，正例含无segmentId的子范围quote、FACT文本与quote分离、零facts、跨批重复node；反例含未知版本/字段、跨artifact/token上下文、批号变化、同号异hash和超限体。
- [x] 新建Java IndexManifest与Python index_contracts/index_manifest；先用缺失类型/错误排序获得真实RED，再实现码点排序/规范JSON/hash规则；特别覆盖中文、emoji、组合字符、null与数组顺序。
- [x] 新增Java IndexManifestTest、IndexExecutionContractTest和Python test_index_contracts.py，验证同一规范字节/contentHash/factHash/batchHash与receipt往返，布尔不能冒充整数字段。
- [x] API契约同步DTO/Pydantic及错误分类；验证旧Q0契约仍严格拒绝v2字段，原v1正反例不放宽。

命令（未来实现后）：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexManifestTest,cn.tcm.platform.qa.IndexExecutionContractTest,cn.tcm.platform.qa.RagContractTest'`；Python在ai-service运行`../runtime/qa-q0/verified/Scripts/python.exe -m pytest tests/test_index_contracts.py tests/test_qa_contracts.py -q`。

验收：规范摘要两端一致；批成功与整体成功类型分离；不靠新增可选字段悄悄放松Q0验证。

## 任务2：追加执行账本迁移与仓储

**目标：** 为目标指针、immutable snapshot、分批和精确清理提供持久化权威。关联B01/B09/B10。

- [x] 先写docs/database/2026-12-11-q1-index-execution.md逐列定义；包括七张新表、dispatch发布租约/通知版本/到期时间/消息隔离，jobs.state_version、attempt运输跟踪、generation检查字段、head catalog_version、FK/唯一/CHECK和跨表约束。
- [x] 新建IndexExecutionMigrationTest：V34独立库中保留旧用户/知识/attempt/artifact/qa引用，记录全部旧表原列/行集合指纹；空库夹具验证全迁移。先确认拟新增对象缺失RED。
- [x] 创建V35（序号占用则顺延），仅追加七表/列，config_hash唯一换普通索引；不猜测回填旧artifact snapshot，保留旧行和历史引用，不初始化ACTIVE。
- [x] 实现IndexRepository最小目标/快照/批次/删除账本操作；FK覆盖、NULL唯一键、负数/错误枚举/重复批次反例，以及同配置两代可创建、target指针跨snapshot必须由服务拒绝。
- [x] 测V34→新版本及空库，验证V1—V34 checksum和所有旧列/行指纹不变；DDL不访问外部store/模型，主站指纹相同并清理临时库。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexExecutionMigrationTest'`。不得修改旧迁移来满足表数断言；确需更新最新schema总数的既有测试时，逐项记录真实失败与修正。

验收：七张新表及V35/V36扩列可承载设计，旧数据兼容，不伪造旧任务或索引就绪。

## 任务3：严格snapshot、chunk与同事实双路输入

**目标：** Java提供可复核固定输入，Python不访问业务MySQL。关联B05/B06/B08。

- [x] 用独立合成夹具建六类正式知识、全部有效精确证据、方剂组成与关系；先写IndexSnapshotIntegrationTest反例：任一来源无权、旧正式版、作者停用、跨文档、子范围越界、目标旧版。
- [x] 实现IndexManifestService：复用RagEligibility、SourceReader与固定修订名称/别名；800码点/80重叠，子locator/hash重新重建，原evidence hash和子hash分离，跨range换行及emoji正确。
- [x] 生成facts与确定性中文关系文本，保存排除关系分类；图谱与向量模板facts完全相同。无边知识合法，非法边不能靠文本模板进入向量；全部依据不合格时不部分放行源知识。
- [x] 按64/64/128条及2MiB编码同时拆批，每批补足所需nodes；整snapshot16MiB等预算超限失败且无静默截尾，图谱最终唯一键计数不累加重复nodes。
- [x] 实现IndexTargetService：不可变snapshot按target epoch唯一，依赖行完整落库；输入形成后状态改变导致准备CAS失败，不能把旧快照绑定新epoch。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexSnapshotIntegrationTest,RagEligibilityIntegrationTest'`。先用合成内容，不读用户原始书籍正文做测试日志。

验收：直接给定snapshot可重建精确证据，向量/图谱内容可追溯同一facts，不需要LLM生成事实。

## 任务4：事务投递、失效依赖与历史队列规范化

**目标：** 发布/失效不丢意图，旧v1任务不能越权消费。关联B02/B03/B08/B09。

- [x] 新建IndexPublicationIntegrationTest、IndexInvalidationIntegrationTest、IndexLegacyJobsIntegrationTest；两条批准路径回滚、无代次、重复事件、同revision重复停用/恢复、反向关系源重建先RED。
- [x] 实现IndexOutbox及事件/target epoch写入，同事务创建async_jobs和dispatch槽，禁止事务内XADD；接入两条发布/停用路径，即使初筛不通过也保留待重核意图，业务回滚不能留下运输通知。
- [x] 接入SourceRights/SourceService停用、ReviewService来源批准/阅读范围变化和IdentityService禁用/启用；保留原专业范围、会话撤销、社区联动；先数据库阻断、同事务失效指针/增catalog_version，再异步删除，新来源不能自动重绑旧evidence。
- [x] 按dependencies重核引用失效目标的源snapshot；来源仅撤公开阅读/下载时不自行收紧RAG规则；恢复必须新epoch并严格复核，不恢复旧artifact指针。
- [x] 逐条转换历史空payload/v1意图，活RUNNING不接管；旧非成功任务CANCELLED＋替代job IDs，新job幂等键含target epoch。失效取消、无代次等待均不篡改available_at/正文/批准结果。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexPublicationIntegrationTest,cn.tcm.platform.qa.IndexInvalidationIntegrationTest,cn.tcm.platform.qa.IndexLegacyJobsIntegrationTest'`，然后按调用者补KnowledgeWorkflow/KnowledgeProposal、SourceWorkflow/SourceReading与Identity禁用相关回归；最终保守计划不免除此共享覆盖。

验收：DB事务回滚时意图/目标一起回滚；相同事件幂等、不同epoch不吞任务；没有资格扩张或大范围历史队列修改。

## 任务5：Redis基础设施与outbox到Streams投递

**目标：** 先落可靠投递和独立实例，不把Redis写入混入业务事务。关联B15/B17/B19。

- [x] 新增IndexDispatchIntegrationTest、IndexRedisConnectionsIntegrationTest与消息解析单测：提交前回滚、XADD失败/成功后记账前崩溃、重复通知、两个relay争抢、跨namespace、无Key正文等先RED；BOM依赖引入后先验证Redis关闭时旧应用可启动。
- [x] pom仅加Boot管理的Redis starter，记录实际Spring Data/Lettuce依赖树；选择Redis7补丁和官方digest，显式核XGROUP/XAUTOCLAIM/XTRIM及客户端支持。不用Redis8专用语法，不在Python装Redis库。
- [x] 追加qa-redis profile的cache/streams服务：16379缓存allkeys-lru/64MiB无持久化，16380队列noeviction/128MiB与AOF everysec/独立卷；本地沿既有tcm-learning-platform项目分独立容器，测试用runId临时项目。两套ACL/模板、专属BLOCK连接/有界超时，排除默认localhost:6379自动连接和全局Redis健康耦合；凭据只进ignored runtime/index-redis.env，不动模型配置。
- [x] 实现IndexDispatchRepository/Relay：短事务SKIP LOCKED取30秒发布租约，释放后XADD，再CAS记SENT；1秒投递tick、1至30秒有界退避，不占用业务attempt。每job一个槽，dispatchVersion随持久重试推进，晚回写不能覆盖新版本/HANDLED。
- [x] 建两条namespace Stream和组从0开始，COUNT按空闲容量；确认仅投到期、有generation且配置匹配的通知；旧v1规范化创建新槽，未就绪只等待，不通过改available_at催执行。
- [x] 真实MySQL＋Redis注入投递双写窗口/relay崩溃/OOM/认证失败/全流或组丢失，证明意图仍在MySQL、恢复会补发、缓存压力不淘汰队列。记录端口/版本/digest/命名空间/精确清理，不能只mock客户端。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexDispatchIntegrationTest,cn.tcm.platform.qa.IndexRedisConnectionsIntegrationTest'`；实际Redis分支需显式TCM_Q1_REDIS_TESTS=1，未启时真实项保持未验收。基础设施仅在实施授权后按明确服务名启动，不启动整个Compose默认服务集。

验收：事务意图与运输职责分离，XADD确认/记账丢失可重放，两个实例/连接确实隔离，Redis断连不阻塞原来源解析或撤权事务。

## 任务6：Streams消费者、独立租约worker与双身份回调

**目标：** 不受旧解析等待链阻塞，跨attempt验证真实生效。关联B04/B07/B11。

- [x] 新建IndexJobLeaseIntegrationTest、IndexStreamsIntegrationTest、IndexStreamRecoveryIntegrationTest与IndexInternalApiIntegrationTest；两连接/消费者同job、乱序/过期dispatch、PEL超idle但SQL lease活跃、终态后ACK丢失、非法消息和内部越权先RED。
- [x] 实现IndexJobs定向claim(jobId)/heartbeat/retry和IndexProperties，核due/dispatchVersion、90秒lease/900秒硬期限/默认3次；重复运输不算业务尝试，到期才EXPIRED并新artifact。正常worker不无参扫表执行。
- [x] 新建IndexScheduler与StreamConsumer，以专属调度/阻塞连接和有界2worker派发；1秒relay、30秒SQL/PEL恢复、20秒心跳互不阻塞，清理/构建流8:2轮转。双开关控制；用阻塞SourceScheduler与Redis BLOCK夹具证明索引心跳不被饿死。
- [x] SQL成功/取消/DEAD或持久RETRY_WAIT＋新槽提交后才XACK；实现重复分类、120秒min-idle XAUTOCLAIM、毒消息先SQL隔离、30秒未完成任务补发。Redis断连不静默启用DB轮询执行，READY后ACK失败只恢复运输，不重新收费。
- [x] 实现有界Lua安全裁剪及未知group停裁剪，保留未读/PEL与24小时历史；用自有测试权限将PEL idle设置超过阈值而持续SQL心跳，验证接管运输不抢活lease，避免只靠超长sleep模拟并发。重启/组丢失/缺失PEL payload由DB恢复。
- [x] 实现IndexInternalAuthenticationFilter、IndexLeaseController及固定URL的Python回调客户端：MVC body解析前恒定时间核应用token及路径job活runToken，再核attempt/artifact/batch/hash/generation；16KiB实际流上限，确切SecurityConfiguration规则，不扩大/internal/**放行。
- [x] Python新增路由前置鉴权/stream字节上限与脱敏错误，原parse/process/probe安全回归；内部回调trust_env=false、禁止重定向，不给调用方任意URL/Cypher能力；关停/进程中断能靠租约恢复。

命令：Java定向上述租约/Streams/恢复/内部API四类及既有身份回归；真实Redis分支显式开启，纯mock不计运输验收。Python运行`tests/test_index_api.py tests/test_index_execution.py tests/test_health.py tests/test_dependency_probe.py`。用独立实例、可控Clock/latch与明确故障屏障，不以PEL空冒充业务成功。

验收：忙解析不堵索引，失效token不能续租/封存，错误内部请求在处理正文前被拒绝；应用token仍是既有固定凭据，不宣传成短期应用身份。

## 任务7：真实向量投影、幂等批次与读回

**目标：** 正式Chroma记录来自当前嵌入配置，完整读回后才封存。关联B05/B06/B07/B12。

- [x] Python test_vector_projection.py先覆盖同名异配置、错误维度/NaN、记录ID串artifact、重复批次、写后超时、缺失记录、响应上限和精准删除；以真实RED驱动最小REST扩展。
- [x] 扩ChromaHttpClient get/count/upsert/delete，仍显式超时/1MiB响应限制；新增VectorProjection按generation受控collection/namespace存储，metadata与configHash固定，禁止默认embedding function。
- [x] 实现单输入嵌入有界执行和batchHash幂等，已VERIFIED重放不重复收费；未知写结果先读回，存在的完整合法记录不重复生成，缺失才补齐。
- [x] seal逐页获取期望键、文本/元数据及有限1024维向量，比较集合/数量/resultDigest；读向量页<=16、普通页<=128，坏一条不得整体成功，错误不回显提供商正文。
- [x] 真实store专项用runId隔离collection，验证不同attempt同chunk不会覆盖、删除A不动B；用受控假向量测试网络中断，不将该专项计为真实模型端到端。

命令：Python定向`tests/test_vector_projection.py tests/test_qa_stores.py tests/test_qa_providers.py`；真实store专项在已明确配置隔离空间后启用TCM_Q1_STORE_TESTS=1，仅选新store测试，不默认启动全部外部服务。

验收：真实固定Chroma镜像支持全部新增REST操作；分页/幂等/隔离/封存可复现，实际向量维度检查不能只看配置值。

## 任务8：图谱投影与完整事实封存

**目标：** 图谱与向量同事实、同artifact隔离，不覆盖旧标签。关联B05/B06/B07/B12。

- [x] Python test_graph_projection.py先覆盖六类关系、空facts、缺端点、跨artifact、连接丢失、重复node/fact、动态Cypher注入、部分事务失败与清理范围。
- [x] 在固定Neo4j5.26.35专项实例为三种Projection节点创建命名单属性projectionKey唯一约束；重复初始化幂等，空key在入库前拒绝，旧Knowledge/SourceEvidence/Q0Probe不改。
- [x] 实现GraphProjection，固定SOURCE/TARGET/EVIDENCE连接及受枚举约束事实节点，role/doseText保留原字段；UNWIND/MERGE全部参数化，禁止任意relationType拼Cypher。
- [x] seal真实读回节点＋三类连接及counts/resultDigest；同一batch多次提交无重复对象，缺一类连接即失败，contentHash/factHash须匹配Java预期。
- [x] 两独立attempt和进程并发写同固定事实，验证节点/连接仅在各自namespace内，精确清理A不触及B或旧图谱。

命令：Python定向`tests/test_graph_projection.py tests/test_qa_stores.py tests/test_index_contracts.py`及显式真实store专项；不要依赖Enterprise约束或仅用mock宣称唯一约束已安装。

验收：实际counts/摘要和双方facts一致，没有关系时仍可完成合法名称/证据投影。

## 任务9：条件提交、当前门禁与可恢复清理

**目标：** 外部晚写、失效和清理重试不影响当前可读产物。关联B06—B09/B11。

- [x] IndexCommitIntegrationTest 合并提交、晚写和清理场景，覆盖 A 过期后 B 成功、拒绝 A 的旧提交、撤权、响应丢失、部分清理重试和跨日重扫。两个真实存储另用独立进程延迟 A 的写入并验证精确删除。
- [x] 实现IndexCommitService新短事务锁与当前资格复查，调用IndexArtifactPolicy并扩snapshot/epoch/配对条件；receipt的所有hash/counts/批次都核对，CAS不符回滚，不向外部调用持锁。
- [x] 同事务单channel READY/attempt与job SUCCEEDED/target指针更新；只有同snapshot双路齐全才target READY。失败不得残留可读指针，旧source snapshot不得与新graph拼对。
- [x] 实现IndexReadFence供Q2与验收复用：head ACTIVE、generation/config、artifact READY、target当前snapshot/通道指针及RagEligibility；内部直接store查询旧A不代表它可读。
- [x] REMOVE_INDEX首次claim核对并复用事件事务已冻结的cleanup_items（D47），空目标由事件本地完成、非空按代次<=64项；重试只恢复余项，不重新按resource扩查。维护扫描再次检查无当前引用，删除失败保留DELETE_PENDING；对已撤销的DELETED namespace复扫迟到残留，所有历史MySQL行保留。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexCommitIntegrationTest'`；B07须同时运行真实store/两个外部执行者，不能只模拟数据库回调。

验收：旧artifact哪怕物理写成功也过不了Java门禁；新artifact不被旧回调或旧删除误伤；崩溃后清理可追踪恢复。

## 任务10：generation管理、同事实检查与激活CAS

**目标：** 首次建库、同配置重建、切换及回退可执行。关联B01/B10/B11。

- [x] 新建IndexGenerationIntegrationTest覆盖空库/零合格成员、双路不同snapshot、已有ACTIVE时构建B、检查后发布/撤权、两管理员同时激活、已删代次回退、模型配置不兼容。
- [x] 实现IndexGenerationController/Service的列表/创建/详情/异步activation-checks/activations与Python只读config校验；权限复用system:job:manage，requestKey幂等，日志只保留非密钥配置/hash/原因。namespace及generation名隔离独立库外部数据，能力仍不开放问答。
- [x] 分页建立全量targets，构建期间事件同步更新ACTIVE和BUILDING；使用catalog_version/build_epoch检测成员漂移，资格排除和构建失败分开，不能将错误条目悄悄排除以通过完整性检查。
- [x] 维护tick推进异步check，真实读回双store与当前资格后冻结checkId/manifestHash/catalogVersion；标READY前验证两路同snapshot，未完成或空集合不开放激活。
- [x] 激活短事务CAS generation/head/检查结果，先前ACTIVE仍可服务；并发事件、target提交后的build_epoch变化或检查超过60秒均返回409重新检查。RETIRED回退须重新检查且模型配置可服务，清理过的旧代次拒绝回退。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexGenerationIntegrationTest,cn.tcm.platform.qa.IndexInternalApiIntegrationTest'`，真实store检查专项配合运行；只读管理列表不得触发模型调用。

验收：head唯一权威、两个并发切换最多一个成功，分页扫描无混事实集；代次准备不等于业务问答开放。

## 任务11：Redis缓存、版本失效与故障回源

**目标：** 可观察地减少重复聚合SQL，但不缓存任何权威资格。关联B18/B19/B20。

- [x] IndexSummaryCacheIntegrationTest 和 IndexRedisConnectionsIntegrationTest 验证 SQL 计数、两实例、TTL 过期、旧事务回填、坏 JSON、超限、离线和 DEL 失败。Redis 真实故障和权限门禁另由流水线验证。
- [x] 实现IndexSummaryCache白名单JSON DTO，范围仅snapshot不可变摘要、job进度聚合、generation显示统计；使用namespace/schema/对象/hash或当前SQL版本的key，TTL分别1800—2100/3—5/5—7秒。不缓存原文、lease、token、RagEligibility、IndexReadFence或激活许可。
- [x] jobs状态/批次/清理同事务递增state_version，target/显示统计变动推进generation.build_epoch，资格/切换分别推进catalog/head版本；提交后填缓存/尽力删已知旧键，失败由版本键＋TTL兜底，不另造正确性依赖的失效消息队列。
- [x] 明确每次API先核权限/读当前版本再cache-aside；retry/commit/激活仍实时SQL重验。限值、TTL抖动、短SET NX击穿合并、熔断回源有界，不把缓存锁当任务锁，不给403/404负缓存。
- [x] 真实Redis验证跨进程旧回填不覆盖新版本，缓存淘汰/关闭/故障都不改变业务门禁结论；查询计数证明热路径聚合SQL减少，不能只证明写出了key。
- [x] 记录cache hit/miss/fallback、数据asOf时间与版本、清理范围和凭据脱敏；缺缓存Redis时自动回源且不影响Streams连接/SQL心跳，精确清理本runId键，不清空共享库。

命令：`./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexSummaryCacheIntegrationTest,cn.tcm.platform.qa.IndexRedisConnectionsIntegrationTest'`，显式TCM_Q1_REDIS_TESTS=1；补真实事务变化与权限/公开可见性回归，不把mock TTL测试计为跨实例验收。

验收：有SQL计数收益，陈旧显示有界；源资格/当前head/业务提交不因缓存命中被放宽，Redis Cache不可用时仍可工作。

## 任务12：技术任务页、保守回归、真实闭环和交接

**目标：** 交付可操作、可核对的Q1执行基础。关联B12—B14及全部矩阵。

- [x] 先写JobsView.test.ts真实类型/状态/错误/过期重试/晚响应用例；indexProgress/transport/serviceMessage区分已投递、PEL等待、Redis降级、实际成功，缓存的聚合不能决定重试。原source/science不误标索引，不改首页/问答页。
- [x] SourceJobs.view对索引委派，retry在锁旧通用分支前委派；权限与错误契约同步。补IndexJobsAdminIntegrationTest和桌面/390px既有/admin/jobs局部浏览器验收，显示单路完成与整体READY差异。
- [x] Test-Policy加入新Java/Python/前端专项与环境脚本场景；workflow自检保证来源/审核/身份/迁移保守回归仍被选中，missingCoverage只删已实际实现的indexing，保留Q2—Q4缺口。
- [x] 执行PlanOnly复核动态SQL、共享表、权限/事件入口和消费者；准备独立MySQL schema、独立外部namespace和恢复清理记录，再经`./scripts/test-qa-isolated.ps1 -Changed -Python runtime/qa-q0/verified/Scripts/python.exe`执行一次保守计划。环境/代码变化后只补受影响结果，保留首轮失败，不合并称一次全绿。
- [x] 新增IndexRealPipelineIntegrationTest：独立审核发布→SQL outbox→真实XADD/XREADGROUP→SQL claim/heartbeat→真实text-embedding-v4与双store→SQL提交后XACK/激活→读回门禁；实际1024维、同facts、撤权拒绝、停Redis保留意图并恢复、缓存开关结果一致/命中减少SQL。三个真实测试开关显式开启，缺项不能记通过；不调用生成模型，不读用户私有正文。
- [x] 逐项B01—B20登记通过/失败/跳过/阻塞、HEAD/输入哈希/镜像与lock/耗时/命名空间/清理及主库前后指纹；自审完整diff、内部鉴权、旧写/删除、迁移/契约一致性和敏感值。
- [x] 更新MODULE_INDEX、模块/数据库/契约/总计划/DEVELOPMENT_STATE及Q1执行记录。只有证据齐全才标Q1验收，下一条动作写Q2检索与方剂文本候选，不说问答已上线。提交推送仅按当轮明确授权，本计划不包含Git发布动作。

前端定向命令：在frontend运行`npm test -- src/modules/knowledge/JobsView.test.ts`及`npm run build`（当前package.json为vue-tsc --noEmit再vite build）；最终保守计划执行其选择的消费者。浏览器夹具须明确独立库/进程归属，复用scripts/dev.ps1，不覆盖既有账户。

## 3. 依赖顺序与检查点

顺序：1→2→3→4→5→6→7→8→9→10→11→12；向量7/图谱8在v2/任务身份固定后职责独立，可逐项实现，不要求多代理。每项RED→最小实现→GREEN→消费者；Streams/缓存不等到最终验收才补故障测试。

| 检查点 | 可评审产物 | 不得省略的门槛 |
| --- | --- | --- |
| C1：任务1—3 | v2夹具、迁移、snapshot与同事实manifest | 两端字节hash一致、真实MySQL兼容、精确子locator |
| C2：任务4—6 | 事务outbox/旧队列/Redis投递/租约/鉴权 | 发布回滚、双写故障、PEL不抢SQL活租约、ACK边界、慢解析隔离 |
| C3：任务7—9 | 两种真实store写/读回/提交/删除 | 真实晚写A不影响B、缺批不READY、撤权即时门禁 |
| C4：任务10—12 | 双路代次、Redis缓存、任务页、真实嵌入闭环 | CAS/回退、缓存收益与安全、Redis丢失恢复、共享回归和精确清理 |

若外部服务或模型不可用：继续纯类型、资格、SQL与mock任务，真实项保持未验收，不能把Q0模型小样当作本轮生产worker调用。若出现Windows文件占用/连接耗尽，停止原样重跑大套件，留最早错误并核隔离进程/连接池；只在条件改变后补验受影响项。不得为通过测试改全局MySQL上限、已有账户或主站数据。

## 4. 需求到任务映射与实施边界

| 验收 | 主任务 | 必要辅助任务 |
| --- | --- | --- |
| B01 | 2 | 5/10/12 |
| B02/B03 | 4 | 3/5/6 |
| B04 | 6 | 5/12 |
| B05/B06 | 1/3/7/8 | 9 |
| B07 | 6/9 | 7/8真实store |
| B08/B09 | 4/9 | 3/6/12 |
| B10 | 10 | 2/4/9 |
| B11 | 1/6/10 | 9/11/12 |
| B12 | 12 | 3—11完整链 |
| B13/B14 | 12 | 各任务回归与文档 |
| B15 | 5 | 2/4/6 |
| B16/B17 | 6 | 5/9/12 |
| B18 | 11 | 4/9/10 |
| B19 | 5/11 | 6/12 |
| B20 | 12 | 5/6/7/8/9/10/11 |

以上为分批执行计划。当前进度见页首的联调记录，未勾选项仍有未完成的专项验证。
