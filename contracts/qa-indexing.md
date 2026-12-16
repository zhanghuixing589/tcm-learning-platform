# Q1索引契约：v2输入与v1运输通知

2026-12-16 补充。构建与检查回调在交付物理存储范围前重新核对快照及其依赖资格。清理仍按冻结范围执行。激活或回退在锁定代次后重读按目标 ID 排序的双路 READY 指针，检查快照、版本、两种摘要及成员清单哈希，失配返回 409。请求和响应字段未变化。

准备失败分类（2026-12-14，45项修正补验通过）：严格资格问题记EXCLUDED并取消构建；预算超限、固定名称缺失等处理失败保留DIRTY/last_error、构建job DEAD、活attempt FAILED。处理错误仍是代次未完成成员，不能通过排除错误条目取得完整性通过。只终结对应索引构建任务，不改业务发布结论或available_at。

## 第三批内部准备与SQL意图（2026-12-14，本批验收完成）

IndexManifestService准备固定revision的{contractVersion,revisionId,chunks,facts,nodes,excludedFacts}，contentHash覆盖该完整规范对象，factHash只覆盖唯一facts/nodes。chunkKey分别为e_{evidenceId}_{window}和f_{kind}_{rowId}；factKey以i/r区分组成和关系行。严格所有依据通过后，SourceReader重新构造子locator/quoteHash，parentQuoteHash保留父引文。CONTAINS仍要求固定源FORMULA/端点HERB，其余关系沿既有规则，不把无效边改写成向量文本。两路共享同facts，批次重复nodes不累加总量。

候选依赖记录RESOURCE/OWNER/DOCUMENT及观察状态，包含未纳入事实的关系端点。IndexTargetService.prepare要求无外层事务；协议/编码预算在取得提交锁前校验，短事务按owner→document→resource→target重核观察值、严格资格及epoch，保存immutable snapshot并绑定。直接业务发布不做完整prepare，不调用外部服务。

业务事件复用async_jobs：`q1:intent:{SHA256(namespace:eventKey)}:{resourceId}`，payload含intentVersion=1、namespace、resourceId、eventKey、state、processedGenerationIds及替换后的replacementJobIds。WAITING_FOR_GENERATION意图没有dispatch，不增加attempt；明确代次的执行任务仍使用下方严格v2，事件重放不推进epoch/catalog。有可执行代次后意图CANCELLED/INTENT_REPLACED，保留历史行；此内部意图不是HTTP请求或Streams消息。

失效事务清当前双路指针、推进epoch/catalog、取消旧任务并撤销runToken；按明确generation/artifact冻结每页最多64项cleanup_items，已有活清理计划复用，恢复不扩大旧集合。这里按D47提前到事件事务冻结，后续claim不得重新按resource展开。历史空/v1 VECTOR_INDEX/GRAPH_SYNC逐条重核，活RUNNING和SUCCEEDED不接管；未来available_at不提前，过期attempt先EXPIRED，有效意图替换、无代次等待、失效取消。IndexIntentMaintenance在双jobs开关开启时独立30秒/50行运行，默认关闭；没有索引执行/消费或新增HTTP路由。实测见[第三批](../docs/workflow/tasks/2026-12-14-q1-batch-three.md)。

2026-12-13第二批。Java IndexExecutionContracts与Python index_contracts定义严格类型，夹具fixtures/qa-index-v2，两端使用IndexManifest/index_manifest摘要。类型存在不代表路由已安装。原qa-internal v1与fixtures/qa-v1不修改、不放宽。

## 双路执行与代次 API（2026-12-15）

执行器接入后，原先的未安装 503 由真实读写结果取代。存储或嵌入错误返回 503 INDEX_EXECUTION_FAILED，不泄露底层响应。seal 校验请求仍限 16 KiB，Java 在鉴权响应中附带由固定快照派生的 expectedBatches，Python 限制响应为 32 MiB。检查代次时仅在 check_state=RUNNING、检查租约有效且产物为当前 READY 指针时接受派生的只读 seal 凭据。checkId 本身不能调用内部接口。其他操作仍要求活的执行租约。

GRAPH 仅写 KnowledgeProjection、SourceEvidenceProjection、KnowledgeFactProjection，分别以 revisionId、父 evidenceId、factKey 在 storageKey 范围内唯一。事实节点指向 SOURCE、TARGET、EVIDENCE，三种连接各等于事实数。批次 resultDigest 在比对读回属性及边后使用 batchHash。完整根与 VECTOR 使用相同有序回执算法，图节点总数按跨批去重计算。无事实时仍保留名称和父依据。

技术管理路径均以 /api/v1/admin/rag/generations 为根，要求 system:job:manage。GET 支持 page、pageSize（默认 1、20，上限 100），返回 PageResult。GET /{id} 返回 id 字符串、generation、status、configHash、headVersion、catalogVersion、buildEpoch、checkState、checkId、manifestHash、checkedAt、lastError 和 summary。不存在或外部命名空间返回 404。以下 POST 必填 expectedHeadVersion 非负整数、reason 为 1—240 字符非空说明、requestKey 为 1—64 位 ASCII 字母数字或下划线、连字符。未知字段 400，无权 403，同账号同请求键同内容复用原结果，不同内容或状态冲突 409，服务配置不可用 503。

| POST 相对路径 | 额外字段 | 成功响应 data |
| --- | --- | --- |
| 根 | generation，1—64 位同类标识，配置取内部 GET config | 200，id、headVersion、status=BUILDING |
| /{id}/activation-checks | 无 | 202，id、headVersion、checkId、checkState=RUNNING，轮询详情 |
| /{id}/activations | checkId、expectedManifestHash | 200，id、递增 headVersion、status=ACTIVE，回退复用本入口 |

GET /api/v1/admin/jobs 与 POST /api/v1/admin/jobs/{id}/retries 保留原权限和分页。索引项增加 transport、retryEligible、serviceMessage、indexProgress，含 targetState、vectorReady、graphReady、batches 和 snapshot（按适用性返回）。聚合字段 version、asOf（Unix 毫秒）、total、completed、failed、pendingCleanup 只用于展示。retryEligible 表示目标适用性，重试仍需满足状态或租约到期条件。运输状态 NO_DISPATCH、DISABLED、DEGRADED、WAITING、PUBLISHING、SENT、PENDING_ACK、HANDLED 不代表双路就绪。最终状态由 MySQL 决定。

## 路径、身份与兼容

| 方向/方法/路径 | 状态 | 数据与权限 |
| --- | --- | --- |
| Java→Python GET /internal/v2/indexes/config | 第四批已安装 | 应用身份，无body/无模型调用；namespace/providerCode/embeddingModel/embeddingDimensions/embeddingDistance/chunkVersion/factTemplateVersion/graphProjectionVersion/contractVersion/configured/configHash；未配置时configHash=null，不返回Key或URL |
| Java→Python POST /internal/v2/indexes/upsert | 已接入双路执行 | 应用身份＋X-Job-Run-Token；严格Context、批次、活任务授权和真实写入读回后返回 BatchReceipt |
| Java→Python POST /internal/v2/indexes/seal | 同上 | 返回 IndexReceipt，只有 Java 能提交 READY |
| Java→Python POST /internal/v2/indexes/remove | 同上 | 固定generation与1—64个artifactIds，经 Java 核对冻结清单剩余项后返回逐项 RemovalReceipt |
| Python→Java POST /internal/v1/index-jobs/{id}/validate | 第四批已安装 | 应用身份＋X-Job-Run-Token，在读取body前认证；operation与严格上下文，核当前SQL活lease、attempt/artifact/hash/batch；仅返回本任务storageKey与期望批次，不能提交业务结果 |
| Java技术管理 GET/POST /api/v1/admin/rag/generations、GET /{id}、POST /{id}/activation-checks、POST /{id}/activations | 已安装 | system:job:manage，创建仅接generation/expectedHeadVersion/reason/requestKey及受控非密钥配置；检查返回202/checkId，激活带expectedHeadVersion/checkId/expectedManifestHash/reason/requestKey，必须当前PASSED检查及catalog/build/head CAS；回退复用检查/激活，不对普通用户开放 |

第四批精确Java validate路由放行并由前置过滤器执行双认证；没有放开/internal/**。认证错误401；无效runToken/外来对象404；同任务上下文/批次冲突409；未知字段/版本/无效JSON/超限400；不可用503且仅脱敏分类。实际流上限upsert/seal/remove 2MiB、validate 16KiB，按读取字节执行，不能只查Content-Length。token只在认证头，不能入manifest/transport/日志。

validate请求为严格v2上下文加operation；seal含Context与batchCount；upsert再含batchNo/batchHash（不发chunks/nodes/facts）；remove含contractVersion/jobId/attemptNo/generation/configHash/artifactIds与operation，集合必须等于冻结清单中仍未删除的子集（全部剩余项）。响应为标准ApiResponse，data返回对应上下文与storageKey；upsert额外返回batchNo/batchHash；remove的items给出每个artifactId/storageKey/channel，不含token。GET config的embedding providerCode默认bailian、factTemplateVersion默认facts-v1，可由AI_EMBEDDING_PROVIDER_CODE/AI_FACT_TEMPLATE_VERSION配置，其他参数沿Settings；configHash对不含configured/configHash的9字段规范摘要。

第五批VECTOR组件摘要：向量以float32小端字节SHA256校验。BatchReceipt.resultDigest对按ID排序的{id,documentHash,metadata,embeddingHash}数组规范摘要；IndexReceipt.resultDigest对按batchNo排序的{batchNo,batchHash,actualCount,resultDigest}批次数组规范摘要。seal同时核完整物理VECTOR/BATCH集合；根摘要不是只凭计数推定成功。BATCH标记只证明该组件的持久读回，不将SQL批次自动改VERIFIED。trusted expected_batches由后续Java固定snapshot派生，当前不新增允许客户端传清单的HTTP参数；Java 提交服务从 SQL 已核验批次重建根摘要。[组件边界与实测](../docs/workflow/tasks/2026-12-15-q1-batch-five.md)。

## 已实现的严格wire类型

所有字段必有，只有明确列出的字段可null；ID是正signed BIGINT范围十进制字符串，计数/版本是真整数，布尔不能冒充整数；hash为小写64位SHA256，generation/namespace为1—64位ASCII字母数字下划线连字符。

- Context：contractVersion=2、jobId、attemptNo>=1、generation、artifactId、channel=VECTOR/GRAPH、configHash/contentHash/factHash。
- upsert：Context＋batchNo/batchCount（1<=no<=count）、batchHash、1—64 chunks、0—64 facts、0—128 nodes。批内chunkKey/factKey与node身份唯一，跨批可重复node；GRAPH必须覆盖所有源node，事实两端node及源依据必须在批内。
- chunk：沿v1全部锚点字段，另加kind=EVIDENCE/FACT、quoteText、parentQuoteHash、factKey可null。segmentId可null，locator schemaVersion=2及完整range保留。EVIDENCE的factKey必须null且text=quoteText<=800码点；FACT必须引用本批factKey，text可为关系模板（<=8000码点），quoteText保留独立原文（<=20000 UTF-16单元）。quoteHash严格对应quoteText UTF-8 SHA256，不能拿模板文本冒充原文。
- fact：v1八字段加factKey（1—80 ASCII字母数字下划线连字符），role/doseText可null；六类关系白名单及原v1身份边界不变。无facts合法，不造假边。
- seal：Context＋batchCount。
- BatchReceipt：seal字段＋batchNo/batchHash/actualCount>=0/resultDigest，只代表单批。
- IndexReceipt：seal字段＋actualCount/counts/resultDigest/model/dimensions。VECTOR counts={}且model/dimensions必有；GRAPH model/dimensions均null，counts六键knowledgeNodes/evidenceNodes/factNodes/hasEvidenceEdges/sourceEdges/targetEdges，各非负INT，actualCount为前三种node之和。批次相加不能代替全artifact唯一对象读回。
- remove：contractVersion=2、jobId/attemptNo/generation/configHash/artifactIds（不重复1—64）。RemovalReceipt含相同任务上下文及1—64个不重复items，每项artifactId/status=DELETED/ABSENT/ERROR/errorCode；ERROR必须有1—80位ASCII大写分类码，其余errorCode必须null。任一ERROR不能当作整个任务删除成功。

requireContext/require_context只比较可信授权对象与请求的jobId/attemptNo/generation/artifactId/channel/configHash/contentHash/factHash/batchCount；两端类型或值不同均拒绝。它不是活lease授权替代品；同批不同hash由后续仓储/worker幂等门禁判冲突。

## 规范摘要

UTF-8、紧凑JSON、无Unicode归一化，无浮点数或任意对象；对象键显式按Unicode码点排序。aliases去重按码点排序；chunks按chunkKey、facts按factKey、nodes按(resourceId,revisionId)字典序排序；其余数组保留位置顺序，尤其locator ranges不得重排。null显式保留，数字限制signed BIGINT。

contentHash为完整规范snapshot内容摘要，不包含job/attempt/token/时间/物理键；factHash为过滤后的事实和固定端点名称等规范内容摘要；batchHash输入严格为batchNo/batchCount/channel/contentHash/chunks/facts/nodes。两端均重新计算batchHash；完整snapshot的真实性和同事实双路关系由后续snapshot服务验证，本批仅提供确定性规范函数。

## Streams消息v1（本批生产投递使用）

每条entry只有payload字段，值为<=4KiB规范JSON。严格字段：schemaVersion=1、namespace、dispatchId、dispatchVersion正整数、jobId、jobType=VECTOR_INDEX/GRAPH_SYNC/REMOVE_INDEX、generationId、targetId/targetEpoch、traceId（1—64 ASCII标识）。本批只发送明确代次，generationId必有；REMOVE可无target，此时targetId/targetEpoch同时null，构建类型两者必有。

构建流q1:<namespace>:stream:build:v1、删除流q1:<namespace>:stream:remove:v1，组q1-index-workers-v1从0 MKSTREAM创建。通知不含runToken/Key/原文/snapshot/向量/任意URL，也不是授权证明。至少一次投递允许同dispatch/version重复；未完成SQL任务可在SENT超时后补发。MySQL jobs/dispatch仍为唯一可靠意图，Redis故障只影响运输，投递不能消耗业务attempt。

后续实现由 IndexStreamConsumer 处理 ACK、PEL、异常消息隔离，IndexJobs 和 IndexLegacyJobs 维护重试及历史意图。
