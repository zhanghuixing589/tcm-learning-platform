# Q0 契约、数据兼容与依赖基础设计

日期：2026-12-11。状态：具体设计提案，尚未实施；本轮授权为细化设计和实施计划。代码核对基线：main / `72b43466`，开始时工作区干净。沿用D43与2027-01-17交付目标，不把原里程碑当作实测进度。

## 1. Q0交付边界

Q0交付可供Q1—Q4直接使用的类型契约、配置与依赖锁、证据资格服务、索引代次/产物清单基础、能力探测和验证工具。Q0结束应能证明真实依赖可调用、数据结构可承载后续链路，而不能宣称正式索引或RAG问答可用。

| 阶段 | 本设计划界 |
|---|---|
| Q0 | 契约与类型校验；追加兼容迁移；RAG资格读取；依赖适配与隔离探针；能力状态；开发/测试入口 |
| Q1 | 正式任务领取、续租、执行、产物提交与清理；发布/下架/授权事件接入；真实知识索引与代次切换 |
| Q2 | 别名/向量/图谱多路检索、候选合并、方剂文本解析匹配与证据重验接入 |
| Q3 | 本人会话、幂等消息、模型流式生成、取消/断线/超时终态、用量与引用白名单 |
| Q4 | 问答界面、固定版本引用跳转、保存评价、真实回答和拒答验收 |

Q0不新增医学业务规则、不自动审核内容、不扩展OCR、不开放G5/G6，不回填生产索引、不修改现有账号/稿件。Redis无本包唯一职责，暂不增加依赖。正式问答始终保持不可用，直至后续真实链路验收。

## 2. 已核对的代码与设计依据

下列是源码事实，未以旧验收或运行服务代替当前代码证据。

| 路径 / 符号 | 当前事实 | 对Q0的要求 |
|---|---|---|
| `backend/src/main/java/cn/tcm/platform/operations/CapabilitiesController.java` | `/api/v1/capabilities`固定qa不可用 | 保持兼容，不能由模型探针成功将qa改为true |
| `ai-service/app/main.py:create_app`、`tests/test_health.py` | 内部凭据/trace已实现；健康不探测模型；有key仍generation不可用 | 区分进程健康、依赖探针和业务能力 |
| `ai-service/app/core/settings.py:Settings` | 只有生成模型名/key/超时及解析配置，无生成base URL、嵌入/集合/图谱配置 | 分开生成和嵌入提供商；不得假设同一个key可用 |
| `ai-service/pyproject.toml`、`requirements.in`、`requirements.lock` | Python >=3.11,<3.12；已有httpx，无Chroma/Neo4j实现 | 使用现有in/lock工作流，禁止另建requirements.txt |
| `source/application/SourceJobs.java:claim/finish` | 仅消费PARSE/BUILD_READER/SCIENCE_PROCESS；runToken、90秒租约和条件回写已实现 | 新索引worker独立；不得把索引加入现有解析长链 |
| `content/ReviewService.java`、`knowledge/application/KnowledgeProposals.java` | 批准知识且indexable时投递VECTOR_INDEX/GRAPH_SYNC，后缀v1 | 兼容历史无payload任务；v1不是已核验的真实集合代次 |
| `content/ContentSupport.java:job` | 幂等键为type:revision:suffix，重复插入不改原任务 | 新代次须新键；不能把已完成任务直接改成待处理 |
| `knowledge/application/KnowledgeService.java:indexable` | 检查RAG/引用授权、TEXT_CITABLE、解析/阅读版本和精确引用能力；不是完整运行时资格校验 | 不能单独作为最终证据门禁 |
| `common/PublishedKnowledge.java:evidenceIsActive` | 公开资格保留LEGACY_UNCONFIRMED兼容；未要求RAG授权 | 保留阅读行为，单独建立严格RAG门禁 |
| `source/application/SourceEvidence.java:publication` | 核对reviewed_reading_edition_id及批准unitIds覆盖 | RAG必须复用等价规则，并核对固定锚点、原文哈希 |
| `source/application/SourceRights.java:restrict` | 限制授权后投递REMOVE_INDEX；撤回引用授权可暂停知识公开 | 数据库阻断先发生；删除积压不准放行新回答 |
| V1、V11—V13迁移 | 已有async_jobs/attempts与七张qa表；证据已有阅读版本/locator/quote_hash；qa命中/引用仅有旧segment字段 | 为精确定位和产物清单追加迁移；不改已执行SQL |
| `source/api/SourceInputController.java`、`identity/infrastructure/SecurityConfiguration.java` | 原文接口用应用凭据+活租约；Spring精确放行该路径再由Controller认证 | 新内部路由不能只加permitAll，也不能要求浏览器JWT代替服务身份 |
| `scripts/Import-DevEnvironment.ps1`、`infra/compose.infra.yml` | 已有本地密钥/端口导入，compose当前只有转换器和MinIO | 不假定Chroma/Neo4j已部署；扩展单独profile并验证 |

设计来源：[交付计划](../../12-后续开发与软件交付计划书.md)、[架构](../../01-项目架构设计.md)、[第四阶段验收](../../05-开发顺序与验收.md)、[契约基线](../../../contracts/README.md)、[投影设计](../../../database/检索投影设计.md)。文件中设计路由不代表已实现。

## 3. 技术方案与职责

比较三个方案：①Java任务编排+Python薄适配器，复用MySQL outbox；②Python直接访问业务MySQL并自行调度；③引入消息队列和通用代理/检索框架。推荐①：符合现有事实归属和租约模型，避免两套任务状态；②破坏业务写入边界，③增加交付依赖且本阶段没有必要。

```mermaid
flowchart LR
    J[Java 资格/任务/代次权威] --> M[(MySQL 事实与产物清单)]
    J -->|内部类型契约| P[Python 配置与薄适配器]
    P --> C[(Chroma 可重建投影)]
    P --> N[(Neo4j 可重建投影)]
    P --> E[独立嵌入接口]
    P --> L[生成接口]
    C -->|候选身份| J
    N -->|候选身份| J
```

Java负责身份与业务权限、证据资格、MySQL事务、任务租约、产物激活及检索后重验；Python负责文本切块、嵌入、向量/图谱投影、受控检索和生成适配，不持有业务库写凭据。浏览器只访问Java公共API。

Q0采用显式HTTP生成/嵌入适配器，复用httpx，不引入LangChain。Chroma经独立服务适配器接入，Neo4j经官方驱动接入；具体包版本/镜像摘要在Q0依赖任务中解析并经Python3.11及真实服务验证后锁定，不在本次文档虚构兼容版本。

## 4. 严格RAG资格与证据单位

新建`knowledge/application/RagEligibility.java`作为跨模块读取门面，返回冻结的`RagEvidenceSnapshot`或明确的拒绝分类；内部查询放`knowledge/infrastructure/RagEvidenceRepository.java`。不扩大`PublishedKnowledge`条件而改变现有公开阅读。

对当前新回答/索引候选必须同时满足：

1. resource为KNOWLEDGE、visibility_status=PUBLISHED，候选revision等于当前published_revision_id，revision_state=APPROVED，所属作者ACTIVE。
2. 有依据，且本知识版本的全部依据仍有效，保持现有indexable的保守资格；不自动降为“有一条有效即可”。
3. 每份来源APPROVED/ACTIVE、rights_status=DECLARED、rag_use_allowed与quote_display_allowed均true、approved_use=TEXT_CITABLE。LEGACY_UNCONFIRMED不进入RAG，即使公开阅读仍兼容。
4. evidence.documentId/parseRunId/readingEditionId归属一致；readingEditionId等于来源已审核阅读版本；精确引用能力为true；locator范围均在approved_coverage.unitIds内；quoteHash与从固定范围重建的原文一致。不能只检查这些字段非空。
5. 图谱边两端分别通过版本资格；边evidenceId属于sourceRevisionId；目标固定版本失效后边不得继续作为新回答依据。

`RagEvidenceSnapshot`字段：resourceId、revisionId、evidenceId、documentId、parseRunId、readingEditionId、可空segmentId、locator、quoteText、quoteHash、titleSnapshot、sourceLockVersion；关系补充targetResourceId/targetRevisionId。ID对外均为十进制字符串，时间UTC ISO-8601；locator复用现有阅读协议，不另造offset语义。

Python提供的原文与哈希只作对照，Java以数据库与固定阅读产物重建。sourceLockVersion用于诊断与失效检测，不取代实时重验。资格在生成/索引输入形成前与结果提交前各检查；Q3流式期间来源撤权的检测与终止属于Q3验收。

拒绝分类至少为RESOURCE_NOT_CURRENT、RESOURCE_UNAVAILABLE、SOURCE_UNAVAILABLE、RIGHTS_NOT_GRANTED、ANCHOR_INVALID、RELATION_TARGET_INVALID；内部记录分类，不向匿名用户泄漏对象存在性。历史引用保留快照，但查看时重核当前资格并标记失效，不能默默跳到新版本。

## 5. 索引代次与过期外部写防护

### 5.1 两种版本不能混用

- `generation`：模型/维度/距离/切块/投影规则的不可变配置代次，配置改变创建新代次。
- `artifactId`：一次任务尝试的独立物理产物，绑定jobId+attemptNo；runToken仅作租约凭据，不作为可公开ID。

仅用runToken条件更新MySQL不能阻止已经发出的外部写。每次尝试只写自己的STAGING产物命名空间；过期尝试即使晚到也不能写新尝试的产物。Java在短事务内重核租约、资格、配置哈希和产物摘要后将清单置READY。检索结果只有匹配当前有效代次与READY清单的artifactId才可进入证据白名单。

Chroma ID包含revision/evidence/chunk/generation/artifactId，允许segmentId为空；metadata额外保存reading_edition_id、evidence_id、quote_hash、artifact_id。复杂locator不强塞进标量metadata，保存在MySQL清单/证据中，由evidenceId解析。Python显式传embeddings，禁止无配置时隐式下载默认模型。

Neo4j采用`KnowledgeProjection`和`SourceEvidenceProjection`新标签，身份包含generation、artifactId和固定业务ID；独立尝试只改自己的标签节点/关系。旧设计Knowledge(resourceId唯一)不足以并存多代次，本提案不直接修改或删除可能存在的旧图谱。关系记录sourceRevisionId、targetRevisionId、evidenceId，候选回Java重验。新标签唯一键建议为`projectionKey`（generation/artifact/resource/revision规范编码），必须非空并由适配器验证；实际约束初始化在Q1隔离实例验证，避免依赖企业版存在性约束。

### 5.2 状态与切换

代次：BUILDING → READY → ACTIVE → RETIRED；构建失败为FAILED，失败代次不能激活。MySQL单行head控制active_generation_id，以lock_version比较更新；全量初次激活需向量与图谱完成同一事实快照的清单核验，不以集合存在代替就绪。

产物：STAGING → READY；失败为FAILED/REJECTED；撤销/清理为RETIRED → DELETE_PENDING → DELETED。只有READY清单可被接受。构建新代次期间旧ACTIVE可服务；切换仅更新MySQL权威指针；Python缓存旧指针返回的候选会被Java拒绝。回退前重新核对资格和清单，不复活失效来源。

同一代次增量新发布只激活当前revision产物；旧版虽物理残留，也因published_revision_id不符而被拒绝。REMOVE_INDEX携带精确代次/产物目标；迟到删除不能按resourceId广泛删除新版本。恢复授权必须重新审核/核验及新建索引任务，不复用旧SUCCEEDED状态。

Q0实现表/类型/转换规则及单元验证；Q1实现worker和真实切换。向量或图谱单路失败时可以分别诊断，完整HYBRID就绪必须两路通过，不以降级掩盖缺失链路。

## 6. 追加迁移设计（尚未执行）

当前仓库迁移最高V33。计划使用`V34__rag_foundation.sql`，实施前再核对序号，若已占用顺延；从不改V1—V33。不在迁移中访问Chroma/Neo4j/收费服务。

| 表 | 最小字段与约束 |
|---|---|
| 新`rag_index_generations` | id BIGINT主键；generation VARCHAR(64) ASCII二进制唯一；config_hash CHAR(64)唯一；config JSON非空（提供商标识/模型/维度/距离/切块/投影协议版本，无密钥/URL凭据）；status VARCHAR(16)枚举；manifest_hash CHAR(64)可空；created_at/updated_at DATETIME(3) UTC |
| 新`rag_index_head` | id TINYINT主键且CHECK(id=1)；active_generation_id BIGINT可空FK；lock_version INT>=0；updated_at；迁移只插id=1、active为空，不伪造ACTIVE |
| 新`rag_index_artifacts` | id BIGINT主键（artifactId）；generation_id、job_id、attempt_id非空FK；revision_id非空FK；channel=VECTOR/GRAPH；status枚举；content_hash CHAR(64)、expected_count INT>=0；actual_count INT可空且>=0；storage_key VARCHAR(191) ASCII二进制唯一；result_digest CHAR(64)可空；error_code VARCHAR(80)可空；UTC时间；UNIQUE(attempt_id,channel)，查询索引(generation_id,status,revision_id,channel) |
| 扩`qa_retrieval_hits` | 新增artifact_id/evidence_id/document_id/parse_run_id/reading_edition_id（BIGINT可空、相应FK/索引）、locator JSON可空、quote_hash CHAR(64)可空；保留旧字段与旧约束 |
| 扩`qa_citations` | 同上证据身份字段（不重复artifact_id，沿retrieval_hit追溯），locator、quote_hash；保留title_snapshot/quote_snapshot与旧数据 |

新记录由服务保证：引用必须对应本run命中、revision/evidence/文档/阅读版关系一致、引用号唯一；不靠单列FK假装保证跨表归属。命中可无segmentId，但RAG新记录必须有revisionId/evidenceId及可靠locator。旧行保持可空、不猜测回填锚点，不修改历史回答。Q3再为会话幂等/运行取消补充所需迁移，Q0不预造整套SSE事件表。

迁移验收：空库与V33升级；升级前后旧表旧列/业务行指纹一致；重复迁移由Flyway管理；FK和CHECK反例；无远端访问；不创建ACTIVE代次或业务测试账号。

测试执行注意：现有test-backend.ps1把应用数据源导入tcm_stage_one，不能直接对它运行新迁移验收。Q0先建立独立UUID schema包装器，子进程显式覆盖Spring数据源并核对实际库名，再复用既有测试选择/执行脚本；新集成与迁移测试参考CommunityCircleIntegrationTest/CommunityCircleMigrationTest自有schema方式。主站数据指纹保持不变，不能将事务回滚等同于迁移未改库。

## 7. 内部契约草案

实施时新增`contracts/qa-internal.md`并同步README/Java DTO/Pydantic类型/测试；本节目前是待实施提案，不新增可调用端点。

### 7.1 通用约定与安全

沿用`{code,message,data,traceId}`；`X-Trace-Id`仅允许现有1—64字符规则。应用身份沿用`X-Internal-Token`恒定时间比较，任务调用另带`X-Job-Run-Token`及body中的jobId/attemptNo/generation/artifactId/contractVersion。令牌不入响应、清单和日志。

旧契约的“短期内部凭据”在代码中实际为固定应用token加短期runToken；本包明确这一差异，不宣称已实现短期应用token。新增Q0探针和Python内部入口统一鉴权前置；Java本包采用主动推送冻结输入，因此不新增宽泛的Java内部读取接口。若后续改为Python拉取，必须单独设计等价服务鉴权与活租约校验，不能permitAll后遗漏认证。

任务body按UTF-8累计限制2MiB、最多64条chunk/批、单chunk最多8000码点；无效/超限400，身份错误401，旧租约/清单状态冲突409，上游失败503/超时分类UPSTREAM_TIMEOUT。未知contractVersion拒绝400。不可重试错误（资格、配置、维度、锚点）不得自动循环；网络超时/限频在Q1有限退避并记录attempt，凭据错误等待配置修复。

检索输入question限制4000码点、topK为1—50整数；探针body上限4096字节、components最多4项且不可重复、probeId须UUID、只允许两种mode；不接受调用方自定测试文本/输出预算。实际批次编码超过2MiB时客户端拆批，不能仅按chunk数量估算请求大小。

### 7.2 路由与字段

| 方法/路径 | 输入与结果 | Q0实现范围 |
|---|---|---|
| GET `/internal/v1/capabilities` | 按节8返回各依赖状态及检查时间 | 实现只读缓存状态，无模型调用副作用 |
| POST `/internal/v1/dependencies/probe` | `{contractVersion:1, components:[embedding,chroma,graph,generation], mode:READ_ONLY或ISOLATED_SMOKE, probeId:UUID}`；返回每项status/code/checkedAt/latencyMs、可公开的模型/维度/版本 | 实现；默认READ_ONLY；ISOLATED_SMOKE只供显式CLI调用 |
| POST `/internal/v1/indexes/upsert` | 通用任务上下文、channel、configHash、contentHash、chunks[{chunkKey,evidenceId,revisionId,quoteHash,text}]及受控结构化facts；返回artifactId/contentHash/actualCount/resultDigest | Q0定义与类型反例测试；Q1接真实路由、worker与写入 |
| POST `/internal/v1/indexes/remove` | 通用上下文、明确artifactIds/generation；返回删除数量和结果分类，重复删除成功 | Q0定义；Q1实现；不接受用户Cypher、任意集合名/存储路径 |
| POST `/internal/v1/retrieve` | generation/configHash、question、允许的channel、topK及受控templateId/参数；返回候选{artifactId,revisionId,evidenceId,segmentId?,channel,metricName,rawMetric,quoteHash,text} | Q0类型；Q2实现；Java最终决定候选资格，Python不返回授权结论 |
| POST `/internal/v1/generate-stream` | runId、promptVersion、已裁剪上下文及候选白名单{citationKey,evidenceSnapshot}；模型只可引用citationKey | Q0保留字段边界；Q3冻结完整SSE协议并实现，不在Q0安装伪生成接口 |

retrieve的rawMetric记录真实距离，不能跨渠道直接相加；融合/阈值由Q2开发集冻结。图谱只接受预定义templateId和参数，不接受Cypher片段。HTTP超时不等于写入没发生，重试必须复用同尝试产物身份或开启隔离的新attempt，不能写入共享活动集合。

## 8. 配置、能力与真实探测

| 配置组 | 拟新增/沿用字段 | 约束 |
|---|---|---|
| 生成 | 沿用AI_MODEL_NAME/AI_MODEL_API_KEY；新增AI_MODEL_BASE_URL | URL配置独立；key=SecretStr；不得通过请求指定任意URL |
| 嵌入 | AI_EMBEDDING_BASE_URL/MODEL/API_KEY/DIMENSIONS | 原text-embedding-v3作为设计线索；没有实际配置不自动选新模型；维度须显式正整数并与返回一致 |
| Chroma | AI_CHROMA_HOST/PORT/SSL、AI_CHROMA_TENANT/DATABASE、AI_CHROMA_TOKEN（可选SecretStr） | HTTP独立服务；客户端/服务端版本组合验证后锁定；本地仅回环绑定 |
| Neo4j | AI_NEO4J_URI/USER/PASSWORD/DATABASE | 密码SecretStr；受控库和预定义查询，无任意URI入参 |
| 投影 | AI_INDEX_GENERATION、AI_EMBEDDING_DISTANCE=cosine、AI_CHUNK_VERSION、AI_GRAPH_PROJECTION_VERSION | generation为本地候选配置，Java head才是活动权威；距离显式，不依赖库默认 |
| 运维 | AI_PROBE_TIMEOUT_SECONDS、AI_PROBE_TTL_SECONDS、INDEX_JOBS_ENABLED（Q1） | 初始超时10秒、缓存60秒、索引开关默认false；Q1调度还须JOBS_ENABLED=true |

新增环境配置必须经现有Import-DevEnvironment显式白名单导入；优先当前进程配置，其次ignored `runtime/qa.env`，不得写入真实密钥到.env.example。缺少完整可选配置时AI解析仍能启动；显式启用的配置无效应失败或报告明确配置错误，不能因extra=ignore默默忽略拼错字段。

能力分三层：liveness仅进程；现有readiness继续保障解析进程，返回不代表RAG就绪；capabilities分embedding/vectorIndex/graph/generation，字段configured、dependencyStatus（UNKNOWN/READY/FAILED/STALE）、checkedAt、code，available只代表对应业务实现已可用。Q0所有尚未实现的索引/检索/生成能力available=false；provider探针READY仍不改变该值；Java qa.available保持false。现有generation.available/code字段保留兼容。

GET能力不触发收费请求。显式ISOLATED_SMOKE：使用固定合成公开测试句做一次嵌入（检查有限数值、维度一致）和一次非流式生成（限制输出和调用次数）；Chroma新建probeId专属集合、写入显式测试向量并检索/删除；Neo4j只写`Q0Probe`标签且带probeId、参数化查询后精确清理。不得访问正式知识集合或全库清理；连接失败不自动启动/删除服务。中途失败保留脱敏的残留名称以便精确清理。

READ_ONLY只做配置/连通性/版本等检查，不调用模型生成/嵌入或写探针对象；报告不得将其当作ISOLATED_SMOKE通过。探针超时/401/429/错误维度分别记录，日志仅状态/耗时/版本/维度/trace，不保存key、完整URL凭据或私人正文。

## 9. 验收矩阵与Q1入口

| 编号 | 验收输入/动作 | 必须得到的结果 |
|---|---|---|
| A01 | 缺失/错误内部凭据；未知版本；超限JSON | 分别401/400；响应无token/堆栈；原parse/process仍受保护 |
| A02 | 模型未配置、配置但未探测、探测成功、过期、超时 | 明确状态转换；GET无收费调用；qa始终false；解析健康不被混同 |
| A03 | Python3.11干净环境从lock安装、pip check、真实导入 | 锁可复现；记录客户端/服务端版本和镜像摘要，无默认模型下载 |
| A04 | 严格RAG正例及私有/旧版/作者停用/来源停用/无RAG授权/遗留授权/覆盖外/错误哈希 | 仅正例获快照；每个反例被拒，公开阅读兼容回归通过 |
| A05 | 固定阅读版有locator但无segmentId | 新类型与表接受可靠锚点；伪造跨文档/跨版本锚点拒绝 |
| A06 | 空库与V33升级、FK/CHECK反例、旧数据指纹 | 迁移兼容通过，无ACTIVE代次，无旧记录破坏 |
| A07 | 两个attempt产物、过期token、不同configHash、旧代次 | 类型/清单规则拒绝交叉提交；Q1另验真实并发外部晚写，不能以本包单测代替 |
| A08 | Chroma/Neo4j真实隔离写读删；嵌入和生成实际小样调用 | 各组件结果、版本、维度、耗时和清理可追溯；失败/未配置不计通过 |
| A09 | test-changed计划、策略自检及受影响消费者 | 新套件在策略中选中；移除qa缺口声明时不得误称会话/流式已覆盖 |
| A10 | 文档/类型/配置/测试差异审查 | 模块索引、契约、状态一致；无凭据/运行产物入Git，无私自发布/提交 |

Q0完成须A01—A06、A08—A10实际通过，A07基础规则通过并明确Q1并发覆盖；真实依赖无法配置时记“基础实现完成、Q0依赖验收未完成”，不能称Q0全验收。模型/嵌入未知不阻塞契约、资格和迁移的独立开发。

Q1开工还需获得实施授权，并使用本包验证过的锁文件/配置代次及服务组合；之后首条业务验收为“有效知识发布→事务投递→独立索引worker→外部产物→Java条件提交→真实检索→服务端重验”。完整链路属于Q1/Q2，真实生成回答及拒答属于Q3/Q4。

## 10. 外部依据与未验证项

2026-12-11查阅：[Chroma集合配置](https://docs.trychroma.com/docs/collections/configure)说明距离配置，故显式固定cosine并记录rawMetric；[Neo4j 5约束](https://neo4j.com/docs/cypher-manual/5/constraints/create-constraints/)说明唯一性约束及缺失属性限制，故由应用验证projectionKey非空。这些文档不证明本地已安装或版本兼容。Chroma HTTP客户端页面本次访问失败，具体客户端方法在Q0锁定版本后核对。

本轮没有探测本地模型配置、Chroma/Neo4j实例或实际模型账单，没有安装/启动/调用服务；因此模型提供商、实际维度、服务端版本、镜像摘要和真实探针结果均未验证。它们有明确核验任务与完成门槛，不以默认值伪造结果。
