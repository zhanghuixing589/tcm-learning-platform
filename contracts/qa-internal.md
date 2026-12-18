# Q0内部契约 v1

> Q3 的生成输入、事件、终态和取消以[流式协议](qa-generation.md)为准。

2026-12-16 更新。v1/retrieve 已实现，传输时附加受限的 bindings 列表，原查询与结果夹具保持兼容。结构化候选只由 Java 生成。图谱返回定位线索，引用由 Java 重建。详见 [Q2 当前契约](qa-retrieval.md)。下文 Q0 未安装的说明为历史状态。

2026-12-11后续设计：Q1拟以独立v2索引协议支持完整artifact的分批/封存、事实文本与精确quote分离及活租约回调，见[Q1设计](../docs/superpowers/specs/2026-12-11-q1-index-execution-design.md)。当前v1类型/夹具/实际路由均未改，拟新增路由和contracts/qa-indexing.md尚未实现；不得将此设计链接解读为服务已支持v2。

本轮Redis修订仅属Q1提案：Streams通知使用独立schemaVersion=1，字段是dispatch/job引用，无runToken、凭据或正文；它与HTTP索引contractVersion=2不是同一个版本号。MySQL仍核任务资格和当前产物，提交后ACK、未完成任务可补发；实际v1路由/DTO/夹具不变。

2026-12-11。Q0基础契约；实际安装的是能力查询和依赖探针。索引、移除、检索的两端类型已定义，但未安装业务路由；流式生成待Q3。不得由本文推定RAG已上线。

## 公共与安全约定

- Java公共`GET /api/v1/capabilities`保持`qa.available=false`；无新增浏览器问答入口。
- Python仅内网/本机回环；请求用`X-Internal-Token`既有固定应用身份，错误/缺失401；`X-Trace-Id`沿用1—64字符校验。固定应用token不是短期凭据；未来任务另带短期`X-Job-Run-Token`。
- 标准响应`{code,message,data,traceId}`，Cache-Control:no-store。探针错误体不回显输入值/堆栈；非法JSON/版本/参数/超限400，正在探测409；各依赖失败用正常结果体逐项标记，不宣称成功。
- BIGINT以非零开头的十进制字符串传输，范围1—9223372036854775807；UTC时间ISO-8601。v1拒绝未知字段、布尔数值、非小写64位SHA256。

## 已实现路由

### GET /internal/v1/capabilities

服务身份必需。返回embedding、vectorIndex、graph、generation，各含available、configured、dependencyStatus、checkedAt、code、dependencyCode。GET不发起模型调用、探测或写入；缓存60秒（可配置），过期STALE。Q0四项业务available均false，真实探针READY不改变此值。

generation旧available/code保留兼容：无key为MODEL_NOT_CONFIGURED，有key但正式生成未实现为NOT_IMPLEMENTED；dependencyCode独立表示依赖状态。现有liveness/readiness仍表示解析服务可运行，不等于RAG就绪。

### POST /internal/v1/dependencies/probe

请求不超过4096 UTF-8字节，鉴权前置于body验证；字段：

```json
{"contractVersion":1,"components":["chroma","graph"],"mode":"READ_ONLY","probeId":"1d782711-c684-4e6b-a267-c842a3d26a13"}
```

components为embedding/chroma/graph/generation的1—4个不重复值；probeId为规范小写UUID；mode默认READ_ONLY，可显式选ISOLATED_SMOKE。拒绝调用方传入任意文本、模型地址、预算、集合名或Cypher。

- READ_ONLY：模型只检查是否配置，不调用生成/嵌入，状态UNKNOWN/MODEL_CALL_REQUIRED；store只读连通性和版本。
- ISOLATED_SMOKE：每个请求组件最多一次合成文本嵌入或一次16输出token上限生成；store只操作UUID专属测试对象。Chroma显式三维测试向量，禁用默认embedding function；图谱使用Q0Probe+probeId+随机ownerNonce参数化查询和精确清理。
- 单进程探针互斥；重复probeId不表示缓存重放，每次显式ISOLATED_SMOKE都可能产生新的模型调用。CLI每次生成新UUID，不自动重试收费请求。
- 每项结果含configured/dependencyStatus/code/checkedAt/mode/latencyMs及必要的维度/实际模型/版本/cleaned；失败不回显上游正文。清理失败返回PROBE_CLEANUP_FAILED及自有对象残留标识，不返回cleaned=true。
- 错误分类：MODEL_NOT_CONFIGURED、DEPENDENCY_NOT_CONFIGURED、MODEL_CALL_REQUIRED、UPSTREAM_AUTH_FAILED、UPSTREAM_RATE_LIMITED、UPSTREAM_TIMEOUT、UPSTREAM_UNAVAILABLE、EMBEDDING_RESPONSE_INVALID、GENERATION_RESPONSE_INVALID、DEPENDENCY_UNAVAILABLE、PROBE_CLEANUP_FAILED。

## 已定义类型，业务路由未实现

实现入口：Java `qa/domain/RagContracts.java`；Python `app/qa_contracts.py`。共享成功/失败样例在`contracts/fixtures/qa-v1/`，两端使用同一文件验证。

### POST /internal/v1/indexes/upsert（Q1）

顶层必填：contractVersion=1、jobId、attemptNo正整数、generation（1—64位字母数字下划线横线）、artifactId、channel=VECTOR/GRAPH、configHash、contentHash、chunks、facts、nodes。

chunks为1—64条，chunkKey唯一（1—80 ASCII标识），每条含resourceId/revisionId/evidenceId/documentId/parseRunId/readingEditionId/segmentId（必须显式提供，可null）/quoteHash/text/locator。text为1—8000码点非空白文本。locator固定schemaVersion=2、editionId及1—100 ranges；range含blockId/unitId/localId/start/end，offset为Unicode码点，0<=start<end；实际原文重建、归属和批准范围由Java门禁复核。

nodes为0—128条固定版本节点，含resourceId/revisionId/knowledgeType（原六类型）/canonicalName（非空白、<=160码点）/aliases（<=200个非空白、各<=160码点且不重复）。节点(resourceId,revisionId)唯一；GRAPH批次的源chunk和每条关系的两端都必须在nodes中，不能从自由文本猜节点名/类型。Java从knowledge_revision_names/knowledge_revision_aliases冻结这些字段并逐节点重验资格，Python不直接读业务MySQL。VECTOR无结构事实时nodes可为空。

facts为0—64条，含sourceResourceId/sourceRevisionId/targetResourceId/targetRevisionId/relationType/evidenceId/role/doseText，后两项可null、最大40/160码点。关系枚举CONTAINS/HAS_EFFECT/INDICATED_FOR/ENTERS_MERIDIAN/COMPATIBLE_WITH/RELATED_TO；禁止自连接，source三元组必须在本批chunk白名单。Q1还须重验数据库关系事实与两端版本资格。JSON body整体上限2MiB由Q1路由实施，批次不能只按条数估算大小。

Java以MySQL为资格/清单权威；产物绑定attempt，绝不把过期外部写覆盖到共享活动产物。成功结果将携带artifactId/contentHash/actualCount/resultDigest，Q1实现真实提交验证。

### POST /internal/v1/indexes/remove（Q1）

必填contractVersion/jobId/attemptNo/generation/configHash/artifactIds，artifactIds为1—64个不重复合法ID。只删除明确清单目标；不接受“按resourceId删除全部代次”。重复删除幂等，迟到任务不得删除新产物。

### POST /internal/v1/retrieve（Q2）

必填contractVersion/generation/configHash/question/channels/topK/templateId/parameters。question非空白、<=4000码点；channels为VECTOR/STRUCTURED/GRAPH不重复组合；topK=1—50整数。无图谱时templateId可null且parameters必须空；图谱必须有白名单模板：NAME_LOOKUP仅canonicalName（1—160字符），FORMULA_INGREDIENTS/RELATED_KNOWLEDGE仅resourceId。不存在自由Cypher参数。

候选输出设计字段为artifactId/revisionId/evidenceId/segmentId?/channel/metricName/rawMetric/quoteHash/text；distance不当作similarity或答案概率。Java重建证据并检查当前代次、READY产物、当前正式版本及来源资格。

### 结果类型（Q0已定义，随Q1/Q2真实路由接入）

Java与Python均定义并对同一夹具验证往返：IndexResult包含contractVersion=1、artifactId、contentHash、actualCount（0—INT上限）、resultDigest；RemovalResult包含contractVersion、generation、1—64个不重复artifactIds和removedCount（允许0，重复删除幂等）；RetrievalResult包含contractVersion、generation、configHash与0—50个hits。

hit字段均需出现，segmentId可null；rawMetric为有限数值或null，metricName为1—40位ASCII度量标识，text为非空白且<=8000码点。VECTOR/GRAPH必须有artifactId；Java直接读取的STRUCTURED事实可无artifactId，但仍须固定revisionId/evidenceId及严格资格。远端仅声明channel=STRUCTURED不能绕过清单门禁，Q2只能接受与Java自己形成的结构化候选白名单一致的命中；远端候选ID不作为授权证明。没有证据的hits=[]是合法检索结果，拒答由Q3编排，不以假命中填充。

### POST /internal/v1/generate-stream（Q3）

保留runId/promptVersion、裁剪后上下文和本轮引用白名单。Q3 已安装该路由，详见[事件与终态](qa-generation.md)。

## 配置与验证

配置按Settings与根.env.example；本地ignored runtime/qa.env只导入白名单，已有进程值优先。生成与嵌入独立key/base URL。CLI `scripts/probe-qa.ps1`默认只读，`-Mode IsolatedSmoke`显式实调，可选`-Components chroma,graph`只验store；报告在runtime/qa-q0/。真实结果与未配置项见Q0任务记录。
