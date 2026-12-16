# Q1索引执行具体设计

准备失败分类（2026-12-14，45项修正补验通过）：严格资格问题记EXCLUDED并取消构建；预算超限、固定名称缺失等处理失败保留DIRTY/last_error、构建job DEAD、活attempt FAILED。处理错误仍是代次未完成成员，不能通过排除错误条目取得完整性通过。只终结对应索引构建任务，不改业务发布结论或available_at。

第三批进度（2026-12-14，本批验收完成）：任务3/4已实现固定快照、同事实分批、业务事件和历史规范化入口，本批分轮验收完成；准确计数与环境边界见任务记录。无代次的SQL意图复用async_jobs独立幂等行；清理集合按D47提前到失效事务冻结，后续claim不能扩查。无需新迁移，历史V1—V36不改；实际代码和测试见[第三批](../../workflow/tasks/2026-12-14-q1-batch-three.md)。消费者、执行worker、索引HTTP/代次API和业务缓存仍待后续，不将本批当作全Q1验收。

第二批进度（2026-12-14，本批组件验收完成）：严格v2数据契约/规范摘要、V35执行/运输账本、V36代次检查列、SQL-only IndexOutbox、发布租约/CAS与真实Streams publisher已实现；现有发布/失效入口、快照准备、消费者/执行worker和业务缓存仍待后续。独立relay默认关闭，本批不安装HTTP索引/代次管理路由，不初始化ACTIVE，不调用模型；准确证据和原生Windows文件占用边界见[第二批记录](../../workflow/tasks/2026-12-13-q1-batch-two.md)。下文V35逻辑设计中的检查列实际以只追加V36交付，旧迁移不重写。

实施进度（2026-12-13）：用户随后授权第一批Redis基础设施/项目连接，双实例/具名客户端/ACL/本地白名单已落地，R01—R07基础验收及共享回归分轮通过，见[第一批记录](../../workflow/tasks/2026-12-11-q1-batch-one-redis.md)。本批新增INDEX_REDIS_STREAMS_ENABLED控制连接创建，与未来INDEX_JOBS_ENABLED消费开关不同；其余表/协议/relay/worker/业务缓存仍未实施。下文原“只授权设计”保留为方案编制时点，不能替代此最新范围。

2026-12-11。状态：设计提案，尚未开发、迁移或执行Q1验收。用户本轮明确将Redis缓存和Redis Streams纳入Q1，但只授权更新设计/实施计划；保留Q0全部未提交修改，不暂存、提交或推送。代码基线为codex/q0-foundation / 72b43466加当前已验收Q0工作区，不能只检出HEAD就声称具备Q0实现。本次修订取代早先“不增加消息队列”的技术选择，不扩大到Q2—Q4业务。

## 1. 目标、边界与方案选择

Q1交付“正式知识发布/当前资格变化→MySQL事务outbox→投递器→Redis Streams消费者组→独立索引worker→真实投影→Java清单提交→XACK”的闭环，并用Redis缓存非授权性的索引摘要/进度。验收直接读真实store并经Java重验，不以任务SUCCEEDED、消息ACK或端口健康代替产物存在性。

| 纳入Q1 | 不纳入Q1 |
| --- | --- |
| VECTOR_INDEX、GRAPH_SYNC、REMOVE_INDEX的独立领取、续租、失败、重试、进度 | Q2正式retrieve、重排、多路融合和方剂文本匹配 |
| 当前正式知识、证据片段、固定名称/别名与受控关系的投影 | 原始资料全书无审核入库、社区文章全文索引、OCR |
| attempt独立记录、不可变输入快照、分批写/读回封存、READY清单 | Q3会话、生成/流式/取消、引用展示与无依据拒答 |
| 新代次构建、同事实双路核验、CAS激活/受控回退、精确移除 | Q4问答界面和反馈；新的完整运维控制台 |
| 既有技术任务页准确状态、索引资格重试、最小代次管理API | 重构首页、替代旧公开阅读规则、放宽来源或专业审核 |
| Redis缓存、Streams投递/消费恢复、可重建通知账本 | 用Redis代替MySQL事实/租约权威、分布式锁授权或唯一死信记录 |

沿[主线计划](../../12-后续开发与软件交付计划书.md)和[Q0基础设计](2026-12-11-q0-foundation-design.md)推进。Q0真实模型/双store小样已通过，但其store类只有probe，不能算正式索引适配器。

方案对比：

1. **本轮选定：MySQL outbox＋Redis Streams＋独立Java索引执行器＋Python投影。** outbox保存可靠意图，Redis负责分发和非权威缓存，MySQL仍控制attempt/租约/清单；可重建通知并容忍重复，不宣称跨库恰好一次。
2. 扩充SourceScheduler处理全部任务：改动表面少，但现有调度方法同步等待解析结果，长解析/慢索引互相阻塞，且把两种资格和失败状态混在SourceJobs中，不采用。
3. 仅MySQL轮询执行：依赖少，是前版方案；本轮用户要求使用Streams，因此改为只轮询投递/恢复账本，正常worker不直接扫描全部任务执行。不另引入RabbitMQ/Kafka等第二种消息队列。

技术细节以本提案供审阅；D43/D44和既有资格规则保持不变，不能将本设计记为用户已授权Q1实现。

## 2. 当前代码证据与设计差异

以下均为本次读取的实际代码，不由历史摘要推断。

| 入口/符号 | 当前行为 | Q1所需变化 |
| --- | --- | --- |
| source/application/SourceJobs.claim、heartbeat、finish | 仅PARSE/BUILD_READER/SCIENCE_PROCESS；90秒租约、SKIP LOCKED、runToken和attempt | 保留原任务边界；独立IndexJobs，不把三个索引类型塞回旧claim |
| source/infrastructure/SourceScheduler.process | 独立解析执行线程，但@Scheduled本身轮询等待20秒并续租 | 索引使用自己的调度器，tick只派发，心跳另有执行资源 |
| content/ReviewService.decide、knowledge/application/KnowledgeProposals.approve | indexable通过时事务投递VECTOR_INDEX/GRAPH_SYNC，幂等后缀v1且无payload | 投递可恢复的目标意图；无代次时也不能丢掉发布事件；历史v1不视为真实generation |
| content/ContentSupport.job | type:revision:suffix，重复插入不覆盖旧行 | 新job键须包含generation/target epoch；不重写旧任务的历史成功/attempt |
| KnowledgeService.indexable | 对全部依据的授权/阅读字段做保守初筛 | 正式执行前用RagEligibility重建原文，不能将初筛替代严格门禁 |
| SourceRights.restrict、SourceService.suspend、KnowledgeService.suspend | 先关资格/公开状态并投REMOVE_INDEX；部分幂等键不含完整事件版本 | 增补产物失效和精确删除意图，支持同revision反复失效/恢复 |
| identity/application/IdentityService.status | 禁用账号、撤会话、社区联动；无索引联动 | 同事务增加作者及其依赖关系的索引失效；启用仅触发重核，不恢复旧产物 |
| knowledge/application/RagEligibility | 当前正式版、作者、全部依据、原文锚点和关系两端重验；无跨请求缓存 | 继续复用，额外形成固定输入/依赖清单和提交时重验 |
| V34 rag_index_artifacts | UNIQUE(attempt_id,channel)，有数量/摘要但无目标指针、快照和分批账本 | 一个attempt/channel仍对应一个完整artifact，分批不得被误记为多个完整成功 |
| V34 rag_index_generations | config_hash唯一，只有状态和manifest_hash | 同配置故障重建仍需新generation，拟追加迁移将此唯一索引改普通索引 |
| qa/domain/IndexArtifactPolicy | 纯规则，无真实事务/外部写执行 | 必须在真实状态机和CAS调用，单测通过不等于并发已安全 |
| backend/pom.xml、application.yml、infra/compose.infra.yml | Boot3.5.16，无Redis starter/连接配置/Redis服务；原架构只规划缓存 | 拟引入Boot BOM管理的Spring Data Redis/Lettuce、两独立Redis实例和有界连接；本轮不安装或启动 |
| ai-service/app/indexes/* | Chroma只有create/add/query/delete探针；GraphStore只写Q0Probe | 正式投影类与probe分开，不借用Q0Probe标签/三维测试向量 |
| source/SourceJobs.view/retry、JobsView.vue | 通用重试可重排索引；后端和前端硬编码“等待第四阶段” | 委派索引重试资格校验；显示真实progress/serviceMessage，不重试失效目标 |

原[投影设计](../../../database/检索投影设计.md)的segmentId必有、Knowledge(resourceId唯一)和整代共享覆盖不满足当前证据与attempt隔离；沿Q0修订为精确locator可无segmentId、新Projection标签和artifact作用域。本包提出关系事实节点表示法（第6节），旧图谱不覆盖、不删除。

## 3. 权威对象、输入与摘要

### 3.1 五种身份

- generation：一份不可变索引配置；名称与数值主键由Java创建。AI_INDEX_GENERATION仅是本地候选值，不可决定活动代次。
- target：某generation下某resource的当前期望，UNIQUE(generation_id,resource_id)；revision、target_epoch、desired_snapshot_id可推进。
- snapshot：target某epoch的一份不可变输入。VECTOR和GRAPH必须来自同一snapshot/factHash，不能各自在不同时间读业务表凑成HYBRID。
- job/attempt：复用async_jobs和async_job_attempts；每次attempt发新runToken；artifact仅属于一个attempt和一个channel。
- artifact：一个channel的完整物理记录命名空间。分批请求不改变artifact身份；只有全部批次读回并经Java条件提交才READY。

configHash包含无密钥的provider标识、embedding模型、1024维、cosine、预处理/切块/事实模板/图谱投影/协议版本。生成模型不参与Q1索引配置；换生成模型不强迫重建向量。Key、token、请求耗时和探针TTL不入configHash；更换真实嵌入语义或切块规则须新代次。提供商别名可能升级，记录返回model；它不构成模型权重位级复现保证。

### 3.2 不可变snapshot

Java从已批准revision、knowledge_revision_names/aliases、revision_evidence、SourceReader和关系表生成：

| 内容 | 约束 |
| --- | --- |
| source与端点nodes | 原六knowledgeType；名称/别名取固定修订，不读取可变全局alias来伪造历史 |
| evidence chunks | 正文只取已批准locator重建的quote，带document/parseRun/readingEdition/evidence/quoteHash/locator |
| facts | 只取数据库formula_ingredients/knowledge_relations的六类事实；requireRelation逐条验两端与依据归属 |
| vector fact chunks | 同一facts用固定中文模板生成关系文本，含两端名称、关系、role、doseText与证据身份，不让LLM改写或补事实 |
| dependencies | 源/目标resource、revision、owner、来源document及读取时状态/lock_version、阅读与parse版本；被排除的关系目标也登记依赖，用于失效反查和恢复后重新纳入，不能只记录本次成功节点 |
| excludedFacts | 不合格目标/关系的ID和脱敏分类，图谱与向量事实文本同时排除，不把它们计为完整事实 |

源知识本身的任一依据不合格则整个target排除；目标关系失效只排除该关系并重建源snapshot，不自动撤下仍有完整有效依据的源知识。完整同事实指“双方接收相同经过资格过滤的facts”，不要求没有关系的知识造一条假边。零facts合法，零有效evidence不合法。

证据切块采用固定800个Unicode码点窗口、80码点重叠；仅在同一evidence内切，调整ranges并交给SourceReader重建，跨range的换行由既有重建规则产生，不能直接截字符串后沿用旧locator/hash。quoteHash仍对应子范围quoteText，父evidence.quoteHash另保存，校验子范围是父范围子集。事实chunk的text为模板文本，quoteText为支持它的精确原文；二者哈希分开，不能用生成的事实句冒充原文引文。

snapshot整体上限16MiB UTF-8、8192条chunk、4096条fact、8192个node；超限记录SNAPSHOT_LIMIT_EXCEEDED并终止该任务，不静默丢尾。边界是运行预算，不是业务输入准入规则；可调大预算须新configHash并先验库/请求容量。批次上限64 chunks、64 facts、128 nodes、2MiB真实编码，任一先到即切批。检索text仍<=8000码点，EVIDENCE的quoteText等于800码点窗口；FACT的quoteText保留支持该事实的完整父引文，沿SourceReader现有20000个Java UTF-16代码单元上限，quoteHash可等于parentQuoteHash。不能为满足text长度截断FACT引文还沿用父locator/hash。单条即超限明确失败，不无限切空批。

每批GRAPH都带本批源chunk及facts所需两端nodes，跨批相同node可重放；最终按唯一对象键计数，不按批次计数相加。VECTOR包含证据chunk和每一条可用fact的模板chunk，两组实验不会因图谱独占关系事实而失真。

### 3.3 规范摘要

两端增加共享manifest规范及正反例：UTF-8、无Unicode归一化、固定字段名排序、紧凑JSON、ID字符串、整数offset、显式null；数组按稳定业务键排序，别名去重按码点排序。Java须显式用Unicode码点比较器，不能假设UTF-16默认排序与Python码点排序一致。摘要输入中禁浮点数，不依赖Java/Python默认JSON顺序。

- contentHash：完整snapshot的nodes/chunks/facts/模板版本等有效输入；不含job、attempt、时间、外部物理键。
- factHash：过滤后facts及相关固定名称/role/doseText的规范内容，两路相同。
- batchHash：批号、批总数、该批唯一内容及contentHash/channel；不可把相同批号换内容。
- resultDigest：按channel对外部实际读回对象的规范业务键、内容/引用哈希和配置哈希排序计算，Java独立算预期摘要。向量数值不跨语言强求位级相等，但须实际读回为1024个有限数值；维度、记录集合、文本/元数据/来源锚点身份必须一致。

expected_count：VECTOR为唯一vector记录数；GRAPH为唯一KnowledgeProjection＋SourceEvidenceProjection＋KnowledgeFactProjection节点数。GRAPH另以counts JSON核对三类节点及三类固定连接数，避免只验总数就漏关系。actualCount不是嵌入维度，也不是请求批次数。

## 4. 追加数据设计（计划V35，不执行）

实施时核对迁移序号，若V35已占用则顺延；V1—V34不改。DDL不连接远端、不创建活动代次、不迁移旧任务为假成功。以下是逻辑字段，实施任务须形成逐列DDL与约束测试。

| 表/调整 | 字段与约束 |
| --- | --- |
| rag_index_targets新表 | id、generation_id、resource_id、revision_id、target_epoch>=1、desired_snapshot_id可空、vector_artifact_id/graph_artifact_id可空、state=DIRTY/BUILDING/READY/EXCLUDED、last_error、lock_version>=0、UTC时间；UNIQUE(generation_id,resource_id)，各身份FK；state=READY时须有snapshot及两路指针 |
| rag_index_snapshots新表 | id、target_id、target_epoch、content_hash/fact_hash、manifest JSON、expected_vector_count/expected_graph_count>=0、graph_counts JSON、created_at；UNIQUE(target_id,target_epoch)；生成后只读，不回写正文 |
| rag_index_dependencies新表 | snapshot_id、kind=RESOURCE/OWNER/DOCUMENT、object_id、fixed_revision_id可空、observed_state JSON；唯一(snapshot_id,kind,object_id,fixed_revision_id规范键)，索引(kind,object_id)；对象表不同，不能用一个伪FK证明所有归属，由服务逐类核对；避免NULL唯一键漏洞，规范键非空 |
| rag_index_batches新表 | artifact_id、batch_no>=1、batch_count>=1、batch_hash、state=PENDING/VERIFIED、actual_count可空、result_digest可空、updated_at；UNIQUE(artifact_id,batch_no)，CHECK(batch_no<=batch_count)，FK artifact |
| rag_index_cleanup_items新表 | remove_job_id、artifact_id、status=PLANNED/DELETED/ERROR、error_code、updated_at；UNIQUE(remove_job_id,artifact_id)，FK job/artifact；任务首次领取时冻结删除目标，重试不能扩大 |
| rag_index_dispatches新表 | id、job_id唯一FK、namespace、dispatch_version>=1、state=WAITING/PUBLISHING/SENT/HANDLED、next_publish_at、publish_owner/lease_until可空、publish_failures>=0、last_stream_id/published_at/error_code可空、UTC时间；索引(state,next_publish_at,id)；每job一个当前通知槽，不是第二份业务状态机 |
| rag_index_message_failures新表 | id、namespace、stream_key、message_id、payload_hash、error_code、first_seen/last_seen、delivery_observations>=1；UNIQUE(namespace,stream_key,message_id)；非法或不存在job的消息允许无job引用，记录摘要不存原消息正文；持久隔离证据不依赖Redis死信流 |
| async_jobs/async_job_attempts扩列 | jobs增加state_version BIGINT>=0默认0，索引状态/可见进度变更同事务递增；attempts增加dispatch_version、stream_message_id、consumer_name可空，旧行NULL；Redis投递次数不写attempt_count |
| rag_index_artifacts扩列 | snapshot_id可空FK（旧行不猜回填）、fact_hash可空、expected_counts/actual_counts JSON可空；旧UNIQUE(attempt_id,channel)保留；新记录三者必需，READY条件由服务完整检查 |
| rag_index_generations扩列 | build_epoch>=1、catalog_version>=0、member_count>=0、last_error可空；config_hash唯一改普通索引，generation仍唯一；同配置不同代次可并存 |
| rag_index_head扩列 | catalog_version BIGINT>=0默认0，原active_generation_id和lock_version保留；每次影响资格/输入的业务事务递增catalog_version |

targets与snapshots循环引用以先建target、后建snapshot、再加可空指针FK处理；artifacts指向snapshot，target的channel指针只准指回同target/epoch/snapshot/channel的READY产物。FK不够保证的跨表约束列入真实提交测试；不向外宣称单列FK已证明一致性。

清理不删除MySQL历史artifact/snapshot/attempt行；qa_retrieval_hits未来仍可能引用它们。外部内容删除与事实历史保留分开，历史snapshot访问仅技术权限且不出现在默认任务列表。

## 5. 发布投递、历史任务和资格变化

新增无业务反向依赖的IndexOutbox（JdbcTemplate＋序列化），供现有事务调用；它不注入KnowledgeService/SourceService，避免构造依赖环。外部模型/store调用永不在发布事务中进行。

| 事件 | 同事务动作 | worker后续 |
| --- | --- | --- |
| 普通知识批准、提案批准、新版替换 | 写当前revision，递增catalog_version，推进ACTIVE与BUILDING目标epoch；旧目标指针失效；插新双路任务 | 严格资格→冻结snapshot→双路构建；不合格标EXCLUDED并给分类 |
| 来源停用、quote/RAG撤权、知识停用 | 先执行业务阻断，再失效该来源/资源及反向依赖target，取消旧索引提交资格，投精确REMOVE_INDEX意图 | 清理旧artifact；仍合格的反向源知识以新epoch重建，排除失效关系 |
| 作者禁用 | 原身份/会话/社区处理保留；递增catalog_version，失效本人目标与引用其为端点的目标 | 删除及反向重建，不能只删除作者自己的源边 |
| 重新启用、正式再发布或来源新版本审核后产生新的有效知识 | 保持既有审核规则；投新的重核意图/epoch | 重查当前正式版、全部来源及端点，生成新artifact，不能恢复旧SUCCEEDED指针 |
| 仅撤公开阅读/下载但quote和RAG仍有效 | 沿现有规则，记录版本变化触发重核 | 不把“无公开下载权”擅自当作RAG无权；严格资格为准 |

ReviewService来源审核批准/批准阅读范围变化也须递增catalog_version并通知依赖重核；新来源对象不自动替换旧evidence.documentId，知识须沿既有修订/审核流程使用新来源。所有改变已审核parse/reading/coverage身份的当前写入口都须通过同一通知门面，不能只覆盖停用。

无活动/构建中代次时仍保留索引意图，展示WAITING_FOR_GENERATION，不消耗attempt、不调用模型；首个代次创建时扫描当前正式知识重新形成目标，不能只依靠历史队列完整性。配置不匹配/服务离线时同样不吞历史业务事件。

历史payload为空、后缀v1的VECTOR_INDEX/GRAPH_SYNC：逐条核对当前revision和严格资格，找到当前明确代次后创建规范target及新幂等job；旧QUEUED/RETRY_WAIT行记CANCELLED＋LEGACY_REPLACED，payload仅追加replacementJobIds/规范化原因，不删除原attempt；不能把v1当generation。旧RUNNING须先等租约失效并将旧attempt EXPIRED，绝不接管仍活租约。旧SUCCEEDED保留历史，但不产生READY清单。失效revision直接CANCELLED，不能为消费队列改published_revision或available_at。

新幂等键用`q1:{type}:{targetId}:{targetEpoch}`，channel由type确定；REMOVE_INDEX用`q1:remove:{eventId}:{generationId}:{pageNo}`，长度<=191。IndexOutbox同业务事务写async_jobs和dispatch槽；事件事务重放不重复建业务任务，不同epoch不得被旧键吞掉。同一target/epoch两路共用snapshot，某一路失败不重做另一条已验证成功产物；Streams可以重复通知但不得重复领取活任务。

REMOVE_INDEX按D47在失效业务事务内冻结数据库中明确失效且属于该事件的artifact ID集合，按generation分组且每job<=64项，落cleanup_items；首次claim只核对并恢复该集合，后续新artifact不加入旧清理集合。没有已落地artifact时本地完成空清理，不创建空REMOVE任务或向Python发不合法空数组；有artifact但当前业务已恢复，也只删旧集合，不再按resourceId宽泛删除。

## 5A. Redis职责、投递协议与恢复（本轮新增）

### 5A.1 三种权威不能混淆

| 组件 | 保存/负责 | 丢失或故障后 |
| --- | --- | --- |
| MySQL async_jobs＋dispatch账本 | 可靠任务意图、何时可执行、当前通知版本、投递恢复依据 | 无法访问时不得领取、续租、提交或ACK；Redis消息不能代替数据库证明 |
| MySQL attempts/target/snapshot/artifacts/head | 唯一执行租约、尝试预算、固定事实、当前产物与代次资格 | 所有业务判断实时核对；不用Redis锁或缓存放行 |
| Redis Streams/消费者组/PEL | job引用通知、竞争分发、未确认消息的运输恢复 | 暂停新消费/投递并保留MySQL任务；恢复后从未完成数据库任务补发 |
| Redis Cache | 可重建的摘要与统计，缓解重复聚合/计数 | miss或故障回源MySQL；不影响来源阻断、任务提交与激活安全 |
| Chroma/Neo4j | 已验证输入的外部派生产物 | 按既有snapshot/attempt/清理规则重建，不成为任务事实来源 |

```mermaid
flowchart LR
  A[发布或资格变化事务] --> B[(MySQL jobs与dispatch)]
  B --> C[投递器 短事务租约后XADD]
  C --> D[(Redis Streams与PEL)]
  D --> E[消费者 仅按jobId定向claim]
  E --> F[(MySQL活租约与固定snapshot)]
  F --> G[Python与双store]
  G --> H[MySQL条件提交或持久失败]
  H --> I[XACK运输消息]
  B --> J[MySQL未完成任务恢复扫描]
  J --> C
  K[技术摘要读取] --> L[(Redis Cache)]
  L --> M[miss或故障回源MySQL]
```

业务事务内不写Redis、不等待网络投递；XADD、外部模型调用、XACK均不在持有MySQL业务锁的事务里。系统是“运输可重复＋数据库幂等”的至少一次执行调度，不承诺Redis与MySQL两库恰好一次提交。

### 5A.2 两个实例与依赖边界

采用**两个独立Redis进程**，不是同实例的DB0/DB1：

| 实例 | 本地计划端口 | 策略 |
| --- | --- | --- |
| qa-redis-cache | 127.0.0.1:16379 | maxmemory 64MiB、allkeys-lru、不开AOF/RDB，可丢弃缓存 |
| qa-redis-streams | 127.0.0.1:16380 | maxmemory 128MiB、noeviction、AOF appendfsync everysec、独立持久卷；容器预算384MiB给AOF缓冲/重写留空间 |

队列实例内存满时XADD错误触发背压，不淘汰Stream key。缓存淘汰压力不能拖掉消息。AOF everysec仍有丢失最近写入的窗口，可靠性最终靠MySQL未完成任务补发，不靠AOF“绝不丢”。本包不部署Sentinel/Cluster或承诺高可用SLA，单实例故障恢复纳入验收。

目标Redis7命令集，使用XADD/XREADGROUP/XACK/XPENDING/XAUTOCLAIM/XTRIM MINID，XAUTOCLAIM须服务>=6.2；不使用Redis8专有CLAIM/ACKED等语法。实施首步选定仍维护的Redis7补丁版和官方镜像digest并在真实实例核命令/BOM客户端，未核前不虚填镜像哈希。新增infra的qa-redis profile；沿现有基础设施约定，本地Redis归入tcm-learning-platform项目的两个独立容器/卷，仅显式启动Redis服务；故障验收另用runId临时项目，不改变MinIO、转换器或Q0双store。Java使用Boot3.5.16 BOM管理的spring-boot-starter-data-redis/Lettuce，不在Python增加Redis依赖。

缓存与Streams分别命名ConnectionFactory/Template并显式Qualifier；阻塞XREADGROUP使用专有连接，不能占用缓存、XACK或MySQL心跳资源。设置连接1秒、普通命令2秒、BLOCK最多1秒，连接/请求队列均有界，阻塞命令超时必须大于BLOCK。ACL只允许本namespace键和必需命令，不向应用开放FLUSHALL/FLUSHDB/任意CONFIG；凭据来自ignored本地文件、不通过命令行参数/日志输出。

具体拆为cacheConnectionFactory、streamCommandsConnectionFactory、streamBlockingConnectionFactory三个命名工厂，对应两个物理实例；blocking工厂不共享native连接，每个有界consumer单独连接。IndexJobs与事务Outbox只依赖SQL，不反向依赖可选Redis Bean；relay/consumer按索引开关创建，关闭缓存时SummaryCache提供回源实现，避免关闭Redis后依赖注入仍使主站启动失败。

显式由IndexRedisConfiguration按启用项创建客户端，排除本包不使用的默认Redis自动连接/Repository及默认全局Redis健康贡献，避免starter在关闭开关时仍连接localhost:6379。索引Redis健康单独显示，不让队列离线改变原解析存活/就绪语义；相关启动/健康消费者列入回归，不靠隐藏异常假装运输健康。

### 5A.3 outbox投递与通知身份

每个namespace两条Stream：`q1:<namespace>:stream:build:v1`和`q1:<namespace>:stream:remove:v1`，各用同名消费者组`q1-index-workers-v1`，consumer名为有界的实例/进程UUID。清理流优先但按8:2轮转避免构建饥饿，读取COUNT不超过可用worker名额；不预取大量消息占满PEL/本地队列。

每次只读一条Stream，COUNT取剩余空位；一条流为空则先非阻塞检查另一条再短BLOCK，不能对两条流同时各取COUNT导致实际预取翻倍。XAUTOCLAIM真正接管的数量也受空位约束，满载时只读XPENDING指标，不抢一批消息放无限本地队列。

消息v1严格字段：schemaVersion=1、namespace、dispatchId、dispatchVersion、jobId、jobType、generationId/targetId/targetEpoch（不适用可null）、traceId。大小<=4KiB，ID为字符串，类型白名单，拒绝未知字段。**不携runToken、Key、原文、snapshot正文、向量或任意URL。** 消息是唤醒引用；worker从MySQL读取目标/资格，不能相信消息中的代次和epoch。新建组使用`XGROUP CREATE ... 0 MKSTREAM`，不使用`$`跳过启动前积压；BUSYGROUP仅在现有组设置符合预期时当幂等结果。

投递器每1秒取到期WAITING/SENT超时槽，短事务先锁job再锁dispatch（均SKIP LOCKED），占30秒publish租约后释放；不能先锁dispatch再等待job或靠JOIN优化器猜锁序。随后XADD，再短事务按publish_owner＋dispatch_version CAS记SENT/last_stream_id。XADD失败退避1/2/4至30秒，只增加publish_failures，不消耗业务attempt；XADD成功但记录失败/崩溃可重复发同一版本，不丢业务意图。消费者可能比SENT回写更快，CAS不能覆盖已HANDLED/新版槽；新通知槽必须以SQL当前job条件决定，不与终态作反序竞争。

RETRY_WAIT的延迟仅由MySQL available_at控制，不依赖Stream消息TTL、过期事件或Redis延时队列。失败持久化同事务将dispatchVersion加1、WAITING/next_publish_at设到期时间；管理员重试同样推进通知版本，旧Stream消息不会提前重领。无generation/配置不符/索引关闭时保留等待槽，不投可执行消息、不消耗attempt。

### 5A.4 消费、ACK与两套“重领”

1. XREADGROUP收到消息，核namespace/schema/dispatch槽和数据库任务；消息不可信或不存在job时先写message_failures持久隔离记录，成功后ACK。隔离表仅存消息hash/ID/分类，不存原body，不能循环投毒消息。
2. 新消息只调用IndexJobs.claim(jobId)，检查job类型、due time、当前dispatchVersion、target epoch和SQL活租约；正常路径不再无参扫表执行。claim提交后才允许外部嵌入/写入。Redis delivery次数不是业务attempt次数。
3. 完成提交/持久CANCELLED/DEAD，或已持久RETRY_WAIT且下次dispatch槽已安排后，才XACK本次消息。数据库回滚或未知提交状态时先查询确认，不能提前ACK。提交成功后ACK失败不撤销READY，也不重新嵌入；重新投递读到终态仅ACK。
4. 同一任务重复通知：已有别的活lease时不启动第二attempt。独立重复entry在确认数据库活owner/恢复槽后仅记SKIPPED诊断并ACK，不将dispatch改HANDLED；若是attempt记录的原执行entry被接管，则留PEL等待终态或SQL租约失效。原entry身份以attempt.stream_message_id核对，不能靠当前PEL owner猜测业务owner。
5. XPENDING/XAUTOCLAIM每30秒小批扫描，min-idle=120秒。**PEL idle不是MySQL lease**：长任务仍在20秒续SQL租约时，XAUTOCLAIM只转移运输所有权，不能抢SQL活任务、改runToken或让两人执行；新owner等待数据库终态。真正SQL lease过期才按既有规则创建新attempt/artifact，旧外部晚写仍由当前清单拒绝。

每30秒恢复扫描最多100条MySQL到期QUEUED/RETRY_WAIT、过期RUNNING或SENT超过30秒但仍未领取的任务：缺槽补槽，运输丢失重发，过期RUNNING推进通知版本等待定向claim。此扫描只修复投递，不绕过Streams直接执行，也不反复通知仍活的RUNNING。全量Redis/组丢失后重建组从0读取，再扫描所有未完成任务；终态任务不复活。可观测消息与MySQL各自状态，不把PEL空或SENT计作业务SUCCEEDED。

### 5A.5 保留、毒消息与故障恢复矩阵

XACK仅移除PEL，不删除Stream历史。默认保留至少24小时；不盲目`MAXLEN ~ N`截断。维护器用固定有界Lua脚本原子核预期唯一组、last-delivered-id和XPENDING最小ID，取时间保留边界与两条边界的最小值，再精确XTRIM MINID删前缀，避免检查和裁剪之间并发新建组/PEL的窗口。发现未知组、读不到元数据或MySQL恢复异常时停裁剪；未读/未确认消息不能为减内存被删。内存高水位告警并暂停新投递，不能危险截断掩盖积压。Redis7 XAUTOCLAIM返回被删PEL ID时记录恢复事件并从MySQL补发。

| 注入点 | 恢复动作与不可违反的条件 |
| --- | --- |
| MySQL业务事务回滚 | 无job/dispatch；Redis也不应有该未提交任务 |
| 提交后relay未运行、XADD失败/成功后记账失败 | WAITING/过期publish租约重投；重复只作通知，业务幂等 |
| 消费后claim前崩溃 | 原entry进PEL，XAUTOCLAIM或MySQL补发恢复，不丢任务 |
| claim后worker崩溃/假死，PEL被别人领走 | SQL活lease优先，未过期不能并行；到期新attempt隔离旧写 |
| READY提交后XACK丢失 | 重新读取终态后ACK，不能增加业务attempt或重复收费 |
| RETRY_WAIT消息提前到达/旧版乱序 | SQL due与dispatchVersion拒绝，等待槽仍在，旧消息不改变任务 |
| Redis重启/AOF少量丢失/全流或组丢失 | 未完成任务扫描重投；不依赖SENT标记永久不再发送 |
| Redis认证失败/noeviction OOM/离线 | 索引运输DEGRADED并背压；已有SQL租约可完成或超时，事实提交/来源阻断/解析不依赖Redis；无静默直接轮询执行模式 |
| MySQL离线 | 不ACK、不做新的外部调用；活任务心跳失败停止，晚写隔离，恢复后核状态 |
| 畸形/跨namespace/不存在对象的消息 | 持久隔离摘要再ACK；MySQL隔离记录失败则留PEL，不无限立即重试或打印原消息 |

### 5A.6 缓存范围、失效与降级

采用cache-aside，先核当前操作者权限及数据库版本，再读Redis DTO；miss回源、只在事务提交后回填。三个允许的缓存面：

| key后缀（统一前缀q1:<namespace>:cache:v1:） | 内容与TTL |
| --- | --- |
| snapshot:<snapshotId>:<contentHash> | 不可变数量/摘要/版本元数据，不含quote/manifest正文；TTL1800—2100秒 |
| job-progress:<jobId>:<stateVersion> | 已验证批次/数量等聚合，状态、lease、权限仍从DB读；TTL3—5秒 |
| generation-summary:<generationId>:<buildEpoch>:<catalogVersion>:<headVersion> | 成员/READY/失败/清理数量等显示统计；TTL5—7秒，不缓存激活许可 |

禁止缓存“此资源RAG可用”、runToken、有效lease、登录/审核/来源资格、IndexReadFence结果、ACTIVE head授权判断或整篇私人原文。本包不做全站知识列表缓存、答案缓存或模型embedding响应缓存。任务与generation API的权限每次执行，不能在cache hit时省掉认证；retry/commit/activation永远重新读MySQL。

索引状态/批次进度/清理变更同事务增加jobs.state_version，target改变增generation.build_epoch，资格事件增catalog_version，切换增head.lock_version。缓存键以当前DB版本构造，旧读请求晚回填只写旧版本键；新请求不能因DEL失败回退旧版本。afterCommit精确DEL已知旧键只是节省空间，失败由TTL兜底；不以删除缓存成功作为业务事务提交条件，也无需为正确性另建缓存失效消息队列。snapshot摘要不可变无需广播删除，外部内容清理后仍仅保留历史元数据。

单值上限32KiB、白名单JSON DTO、正TTL加抖动；不采用Java任意对象反序列化或缓存403/404。击穿合并只用短SET NX PX锁抑制同key重建，锁不可用于授权/任务租约；锁失败可回源或短等，不无限等待。缓存离线/超时/损坏时熔断短路回源MySQL并记录miss/fallback；不用旧值兜底资格，不让缓存故障变成来源撤权失效。跨实例失效与“旧回填落在新版本之后”列入真实Redis测试。

参考并已核对官方语义：[XGROUP CREATE](https://redis.io/docs/latest/commands/xgroup-create/)、[XACK](https://redis.io/docs/latest/commands/xack/)、[XAUTOCLAIM](https://redis.io/docs/latest/commands/xautoclaim/)、[XTRIM](https://redis.io/docs/latest/commands/xtrim/)、[AOF](https://redis.io/docs/latest/operate/oss_and_stack/management/persistence/)、[淘汰策略](https://redis.io/docs/latest/develop/reference/eviction/)、[cache-aside](https://redis.io/docs/latest/develop/use-cases/cache-aside/)。当前文档含Redis8新语法，实施按选定Redis7镜像做真实兼容测试，不直接照搬新命令。

## 6. 正式投影与分批协议

### 6.1 Chroma

每个generation一个受控collection，名字由Java分配的部署namespace、generation名称和configHash短摘要构造；metadata核对完整namespace/generation/configHash/维度/距离。相同代次重复初始化只读核对，发现同名异配置报冲突，不覆盖。artifact独立性通过记录ID和metadata作用域保证，不采用每chunk/每attempt新建collection。namespace纳入不可变配置，真实测试用q1test加runId的独立值，不能仅用各自MySQL中可能重复的数值generationId区分外部数据。

vector ID为ASCII稳定编码`a{artifactId}:r{revisionId}:e{evidenceId}:k{chunkKey}`，chunkKey为规范输入SHA256短标识并做冲突检查；metadata含artifact/generation/configHash/snapshot/contentHash、revision/evidence/reading身份、父证据与子quoteHash、kind和事实键。复杂locator留MySQL snapshot，Python不读业务库。

显式调用已配置嵌入服务，禁止默认模型下载；每次模型input保持有界，先复用Q0单输入适配器，不偷偷引入无界批量API。真正重放同一VERIFIED批次不再调用模型；未知结果先读回核对，只有缺失记录才补写。模型可能非确定，若旧完整记录已吻合就接受，不为比较浮点值重复收费。

补充ChromaHttpClient的受控get/count/upsert/delete能力；仍使用固定REST v2，不装新SDK。读取包含向量时每页最多16条，元数据读取每页最多128条，同时受1MiB响应上限；不能一次get全部突破现有安全边界。删除只按已冻结artifact IDs及已知记录键/metadata精确范围，不删除活动代次整个collection。垃圾回收整代collection须证明该代次非ACTIVE且没有保留引用。

### 6.2 Neo4j

新标签：KnowledgeProjection、SourceEvidenceProjection、KnowledgeFactProjection。全部使用非空唯一projectionKey，编码含namespace/generation/artifact及固定业务身份；MATCH/删除均限定namespace，不同attempt或隔离库绝不共享节点。为三种节点建立命名的单属性唯一约束，非空由适配器保证，不依赖Enterprise存在性/KEY约束。

用事实节点保存relationType（六枚举）、sourceRevisionId/targetRevisionId/evidenceId/role/doseText，固定连接SOURCE、TARGET、EVIDENCE指向同artifact的节点。该表示法替代旧提案的动态类型业务边：可对事实身份建节点唯一约束、重复MERGE可验证，且Python模板不接受任意Cypher。Q2后续从固定模板还原同样的六类事实，不把事实节点当独立医学依据。无关系知识仍可投影名称和证据，counts为实际非零节点、零fact/关系。

SourceEvidenceProjection按原evidenceId唯一表示父依据，属性存父parentQuoteHash、固定revision/document/reading身份，不用子chunk.quoteHash覆盖它；同一依据切成多个chunk仍只产生一个父证据节点，复杂父/子locator均由MySQL snapshot解析。FACT的EVIDENCE连接引用父依据，向量记录单独保留子范围hash，防止分批重复evidence把不同子quote互相覆盖。

每批受控UNWIND/MERGE写事务，仅操作本artifact标签和projectionKey；读回核对三类节点及连接，漏SOURCE/TARGET/EVIDENCE任一连接都拒绝seal。删除按artifact作用域DETACH DELETE；禁止操作旧Knowledge/SourceEvidence、Q0Probe或另一generation节点。

官方接口参考：[Chroma REST v2](https://api.trychroma.com/docs/)、[Neo4j 5约束](https://neo4j.com/docs/cypher-manual/5/constraints/create-constraints/)。当前官方资料只用于方案核对，实施必须在Q0固定镜像/Neo4j5.26.35上验证真实API和唯一约束，不以current文档替代该服务版本验收。

### 6.3 Q1协议v2提案

Q0 v1已有严格类型/夹具，但未安装业务路由、没有生产消费者。为解决多批artifact和fact文本/原文区分，Q1新增独立v2模型与夹具，不放宽v1未知字段校验；v1索引路由继续未安装，不伪装向后兼容。探针/健康/parse/process路径不变。实施时在contracts/qa-indexing.md冻结以下协议。

| 方向/路径（均未实现） | 请求/结果 |
| --- | --- |
| Java→Python GET /internal/v2/indexes/config | 固定应用身份；无请求body、零模型调用/零store写，返回namespace/providerCode/模型/维度/距离/协议与规则版本、configured及规范configHash，不含Key/上游URL；Java用它核对创建代次配置，配置变化不自动切head |
| Java→Python POST /internal/v2/indexes/upsert | contractVersion=2、jobId/attemptNo/generation/artifactId/channel/configHash/contentHash/factHash、batchNo/batchCount/batchHash、chunks/facts/nodes；chunk新增kind、quoteText、parentQuoteHash、factKey可空；结果仅BatchReceipt，不能返回整体READY |
| Java→Python POST /internal/v2/indexes/seal | 同任务上下文＋批总数；Python实际读回全部期望键、数量、维度与摘要，返回IndexReceipt（各hash、actualCount/counts、resultDigest、model/dimensions），不自行写MySQL READY |
| Java→Python POST /internal/v2/indexes/remove | contractVersion=2、jobId/attemptNo/generation/configHash、1—64个artifactIds；返回精确目标、逐项删除结果；不存在视幂等成功，不按资源扩大 |
| Python→Java POST /internal/v1/index-jobs/{id}/validate | 固定应用token＋X-Job-Run-Token，body<=16KiB，operation=UPSERT/SEAL/REMOVE、attemptNo、artifactId或remove目标、各hash和batchNo；返回仅限当前任务的已授权storageKey/期望批描述，不返回原件/任意DB读取能力 |

upsert/seal/remove均要求固定应用身份和活任务token，Python在每批模型调用前、外部写前、seal前调用Java验证；只准回调配置的BACKEND_URL固定路径，禁止URL/body指定地址、重定向与环境代理转送内部凭据。应用token错401；无效token/对象不匹配对外统一404；明确同任务状态/批次冲突409；JSON/未知版本/超限400；上游故障503含脱敏分类。错误码、必填/空值/数字布尔、UTC/ID规则与Q0一致。

Java SecurityConfiguration只为确切validate路径放开浏览器会话认证；新增IndexInternalAuthenticationFilter在MVC反序列化前恒定时间校验应用身份，并由路径jobId与runToken核活lease，再由Controller检body的attempt/artifact/hash绑定。16KiB按实际流字节限制，不能只信Content-Length；无效身份加畸形JSON须先401/404，不能仅靠permitAll或在@RequestBody解析后才鉴权。Python新增路径的鉴权在读取/验证body前，实际stream字节上限2MiB；保留原parse/process/probe上限和认证。普通用户不能借Cookie、jobId或artifactId访问内部入口。

同artifact同batchHash重放幂等；同批号不同hash、跨job/channel/代次、artifact不属attempt或batchCount变化拒绝。Python回调只是确认任务，不延长租约，也不能决定generation/目标集合。任务token不落snapshot、日志或页面。单机互斥减少重复，不作为跨进程正确性的唯一条件；外部唯一键、确定性记录和seal读回共同兜底。

Q1保留公开qa/generation.available=false，尚无正式retrieve时vectorIndex/graph的业务available也不宣称可用于问答；config路由的configured和管理任务进度用于索引运维，不把依赖READY转换成检索/问答能力。原能力消费者回归仍需覆盖。

## 7. 独立worker、租约和条件提交

拟新增qa/application/IndexJobs、IndexTargetService、IndexManifestService、IndexGenerationService、IndexInvalidationService，qa/infrastructure/IndexRepository、IndexOutbox、IndexDispatchRelay、IndexStreamConsumer、IndexStreamRecovery、IndexSummaryCache、IndexAiClient、IndexScheduler；纯身份/摘要/状态模型在qa/domain。IndexScheduler管理有界执行、投递、PEL/DB恢复和代次维护，不把这些放入SourceJobs形成第二套大类。

### 7.1 派发与准备

IndexScheduler运输/消费/维护同时受JOBS_ENABLED=true和INDEX_JOBS_ENABLED=true控制，索引开关默认false。专属ThreadPoolTaskScheduler注册relay/恢复/维护tick，独立阻塞Streams连接和有界2worker，不依赖SourceScheduler的默认线程、不替换旧默认bean。正常worker只消费Streams引用并定向claim(jobId)，tick不得无参扫表直接执行；MySQL扫描仅规范化/投递/恢复意图。COUNT不超空位，REMOVE流优先轮转，心跳独立池每20秒运行，不因阻塞XREADGROUP/慢嵌入/Redis重连而饿死；租约90秒、attempt硬期限900秒。停机停止读取/投递，不提前ACK未完成消息，取消Future但不伪造成功。

定向claim使用短REQUIRES_NEW事务和FOR UPDATE SKIP LOCKED；仅索引三类型，并核当前dispatchVersion/due time和数据库目标，生产与隔离验收走相同条件。到期RUNNING先将旧attempt标EXPIRED、旧artifact撤销可提交资格，再按max_attempts创建新attempt/token/独立artifact。无代次/配置不符/开关关闭不消耗attempt；重复消息或XAUTOCLAIM发现SQL活lease也不消耗attempt。Streams故障不能静默退为直接轮询执行，UI显示具体等待/运输降级条件。

snapshot构建不调用外部服务：先在事务外读取/重建固定输入，再在短事务按owner→source documents→resources（各自ID排序）→target→job顺序锁定并重核状态/epoch，插不可变snapshot、规划批次与artifact。若有差异，丢弃候选并重新准备，不在锁内做嵌入。既有代码锁序不一致处只作必要适配，数据库死锁视可恢复事务竞争，最多重做短事务3次，不重放已完成外部HTTP。

索引短事务若需更多锁，统一target→job→dispatch→attempt/artifact/batch→generation（多代按ID排序）→head；relay/SQL恢复只取其中job→dispatch，不反向获取target/source。激活只锁generation再head，检查targets用已冻结manifest/build_epoch条件，不反向锁target/source。禁止激活先head再等generation或relay先dispatch再job成环；涉及旧业务锁序差异实施前核对，不能只凭规则假设无死锁。

### 7.2 执行与提交

执行阶段无外层数据库事务：遍历批次推送，Python验证lease并写本artifact；心跳续租须同时检查target epoch、snapshot、generation/config仍可执行。心跳失败立即停发后续批次并取消本地等待；无法撤销已发外部请求是预期风险，不以Future.cancel当作外部回滚。

seal读回后Java以新的READ_COMMITTED短事务重锁上述依赖、target/job/artifact，重验RagEligibility及关系端点，确认：活lease/token、attempt、未被替换的target_epoch/desired_snapshot、允许的generation状态、完全相同的config/content/factHash、expectedCount与各counts、预期resultDigest和所有批次一致。任一不符：不能READY，artifact REJECTED/FAILED，job按原因取消或失败，撤销可见指针并安排精确清理。

通过后同事务将artifact置READY、job/attempt置SUCCEEDED、该channel目标指针CAS更新，并将本通知槽HANDLED、递增可见进度版本；事务提交后才XACK。只有同snapshot的两条READY指针都齐才target READY；提交GRAPH时不能把旧snapshot的VECTOR当作配对。task成功表示单channel完成，target READY表示两路完成，generation ACTIVE是另一个状态；SENT/PEL归属/ACK都不是这三者，页面不得混用。

Q2接受候选的接口门面同时校验head ACTIVE、artifact READY、target READY/当前snapshot/对应channel指针、当前正式版与严格资格。Q0纯canRead不足以独自证明当前target；Q1新增IndexReadFence供验收和Q2复用。物理上同generation的旧artifact即使残留，也不能通过此门面。

### 7.3 失败/重试状态

| 原因 | job/attempt/产物处理 |
| --- | --- |
| 发布版已替换、来源/作者/关系资格失效、epoch变化、lease失效 | job CANCELLED或旧attempt EXPIRED；产物REJECTED/RETIRED，清理；不自动重试旧输入 |
| 429/网络/超时/可恢复store故障 | attempt FAILED，job RETRY_WAIT；退避30秒、120秒，最多已有max_attempts（默认3）；新attempt新artifact |
| 401/403、模型/维度/config不符、非法锚点/超限、schema/摘要不符 | attempt FAILED，job DEAD并记录具体脱敏code；等待配置/输入修正与显式管理重试，不自动无限付费 |
| 响应丢失但外部可能成功 | 不直接计成功；先seal/readback核对本artifact，仍不明则失败并保留精确清理目标 |
| 删除部分失败 | 已删除项账本保留，job有限重试余项；artifact维持DELETE_PENDING，不回滚业务阻断，不伪装清理完成 |
| Redis投递/ACK失败或消息重复 | 只恢复运输账本/消息，SQL终态不可倒退，不能单独增加业务attempt或重复收费；Redis故障不计模型/索引失败 |

管理员仍须system:job:manage；索引重试从SourceJobs.retry在持锁旧通用分支前委派IndexJobs.retry，重核当前target/epoch/config/活lease。DEAD/RETRY_WAIT/到期RUNNING按现有可重试范围处理，成功/取消不能被重试改为新资格；需重建时投新的target epoch和job。REMOVE_INDEX的重试不要求被删revision仍合格，须验证原冻结目标确实失效且不在当前可读指针中。

## 8. 代次构建、激活与回退

### 8.1 最小管理API（提案）

沿现有system:job:manage权限，不新增普通用户入口或完整代次页面。新增GET/POST `/api/v1/admin/rag/generations`、GET `/api/v1/admin/rag/generations/{id}`、POST `/{id}/activation-checks`、POST `/{id}/activations`。创建仅接受generation、expectedHeadVersion、reason、requestKey及受控非密钥配置，不能提交任意嵌入URL/脚本；配置须匹配服务已验证的实际提供商/模型/维度。前端本包仅维护既有JobsView，代次API用隔离API验收。

创建generation BUILDING；以分页当前正式知识形成targets并记录排除原因，扫描前后catalog_version一致才接受本轮完整成员清单，否则增build_epoch并仅重核差异。构建期间发布事件同时维护ACTIVE和BUILDING目标。没有合格知识可以形成空构建报告，但不允许把空代次激活为“索引就绪”。

### 8.2 activation-checks与CAS

检查阶段在事务外逐页核对当前资格、所有纳入target两路同snapshot READY及真实store读回，计算成员排序manifestHash和catalog_version；报告摘要持久保存在generation并返回checkId（随机检查标识，不是授权token）。不在管理HTTP或激活事务内进行长时间模型请求；检查返回202，由generation详情GET看状态，检查本身不消耗嵌入调用。

实施契约冻结为：POST activation-checks返回202和checkId，GET generations/{id}返回最近check摘要；检查任务由IndexScheduler的独立维护tick分页推进，不能复用VECTOR_INDEX状态假装检查已完成。检查状态记录在generation.check_state=IDLE/RUNNING/PASSED/FAILED、check_id、check_catalog_version、check_build_epoch、check_manifest_hash、check_lease_until、check_cursor、checked_at，不含Key。CAS独占90秒check租约、每页续租；崩溃后过期检查从头重查并换checkId，不能把旧部分检查当PASSED。检查前记录catalog/build_epoch，最终再比较，途中任何变化使本次失败重查。上述字段一并纳入V35逐列设计。

激活请求必带expectedHeadVersion、checkId、expectedManifestHash、reason、requestKey。短事务锁generation/head，以汇总版本检查targets而不反向锁source；CAS要求check PASSED且checked_at距当前不超过60秒、代次READY/受控RETIRED、manifestHash与catalog_version匹配、旧head版本未变、目标指针未变、无待执行清理。一次事务将旧ACTIVE改RETIRED、新代次ACTIVE、head指向新ID并增lock_version。每次target提交/失效还须递增generation.build_epoch使旧check失效；与check记录的epoch比较，不能只看业务catalog版本。并发变更或检查过期返回409重新检查。外部store与MySQL无法跨库原子锁定，检查后外部损坏仍可能读不到数据；Q2须拒绝缺证据候选，不宣称已消除所有存储故障。

影响索引的每个业务写事务同步递增head.catalog_version；activation-checks起始读取版本、完成后CAS复核，避免分页过程中混入不同事实集。激活短事务不再反向读取/锁住source正文，也不持head锁做HTTP；事件先改事实再递增版本而未提交时，与激活按提交顺序线性化，事件提交立即失效目标并增加版本。同步该版本的所有写入口列入测试，漏掉任一入口即不能声称切换安全。

旧ACTIVE构建期间继续可读；初始head为空时不宣称可检索。回退复用activation-checks+activations对保留完整产物的RETIRED代次重新核资格/配置/真实产物；旧模型配置无法提供同模型查询向量时拒绝回退，必须先恢复对应服务配置。配置相同可新建generation重建；config_hash不再唯一。清理后旧代次不得自动复活，需同配置新generation重建。Q1不实现跨配置动态多模型路由，ACTIVE配置和实际query embedding必须一致。

## 9. 失效、迟到写与恢复清理

事件事务先清除target可读状态/当前指针并使artifact RETIRED/DELETE_PENDING，再异步删外部。引用target的反向source通过dependencies重核；同revision恢复产生新epoch，旧删除任务的冻结artifact集合不能包含新attempt。

晚写安全靠artifact独立ID/图谱键＋Java当前指针过滤，不声称“数据库条件更新已取消外部写”。即使旧A在新B READY后才写完，A最多留下不可读残留，不得覆盖B，不能将A的seal提交到B或删除B。

清理账本持久化；维护tick只扫描明确不再被ACTIVE/BUILDING所需的artifact，以分页精确集合删除。DELETED表示上次观察不存在，不是保证永远不会有迟到写；对已撤销attempt的DELETED命名空间周期复核，发现残留重新DELETE_PENDING。回收必须再次检查目标不在当前READY指针内。短期保留RETIRED完整代次供回退，人工选择清理后不再承诺回退；不自动删除用户原始资料、历史MySQL引用、旧非Projection图谱或其他Compose项目卷。

worker进程崩溃、seal后DB提交前崩溃、提交后响应丢失、清理中崩溃均可由lease/attempt/批次/清理账本恢复。允许可重试外部重复写；只要未满足权威提交条件，绝不把残留列入可读白名单。

## 10. 技术任务页、配置和可观察性

既有GET /admin/jobs与重试路径保留，索引任务新增可空indexProgress：generation、targetId/targetEpoch、snapshotId、channel、artifactId、verifiedBatches/totalBatches、completedItems/expectedItems、phase、errorCode、cleanupRemaining。另加transport摘要：dispatchVersion、state、publishFailures、lastPublishedAt、queueLag，实例级Redis健康为HEALTHY/DEGRADED/DISABLED；不返回消息原body或凭据。数据库status/lease/attempt实时读取，缓存仅聚合；serviceMessage区分等待代次/Redis降级/已投递未领取/实际构建/单路完成/清理待恢复。前端不把SENT或ACK当成功，也不再硬编码第四阶段等待，解析/科普类型保持正确。

后端不返回token、原文manifest、完整模型响应或凭据；审计记录创建/激活/重试/失效/清理的操作者、对象ID、hash、数量和脱敏原因。日志包含traceId/jobId/attemptNo/generation/artifact及阶段，不输出request body。跨线程显式传播traceId，不能靠沿用上一任务MDC。

新增INDEX_JOBS_ENABLED默认false（还需JOBS_ENABLED=true）、INDEX_WORKERS=2、INDEX_LEASE_SECONDS=90、INDEX_HEARTBEAT_SECONDS=20、INDEX_ATTEMPT_TIMEOUT_SECONDS=900、INDEX_POLL_DELAY_MS=2000，AI_INDEX_NAMESPACE默认tcm-rag（1—64位ASCII字母数字横线下划线，测试专属值）；须满足heartbeat<lease/2且worker池和队列有界。namespace由Java代次与Python配置共同核对，不接受请求任意越域。单机只允许一个namespace，本地脚本按白名单导入并保留进程值优先，不改全局系统环境/用户Key。运行后通过scripts/dev.ps1管理；本轮不改开关或应用进程。

Redis新增INDEX_REDIS_CACHE_ENABLED=false、INDEX_REDIS_CACHE_HOST/PORT/USERNAME/PASSWORD/SSL及INDEX_REDIS_STREAMS_HOST/PORT/USERNAME/PASSWORD/SSL。索引开启时Streams配置必需，缓存可独立禁用；默认SSL=false仅本地回环，远程启TLS。INDEX_RELAY_DELAY_MS=1000、INDEX_RECOVERY_DELAY_MS=30000、INDEX_STREAM_CLAIM_IDLE_MS=120000；INDEX_POLL_DELAY_MS保留作本地有界派发检查间隔而非DB扫表执行开关。新增ignored runtime/index-redis.env按显式白名单导入，现有runtime/qa.env模型Key不动。Redis连接不可用时主站仍可解析/处理普通请求，但索引运输标DEGRADED并等待恢复；缺Redis且索引关闭的原启动回归必须通过。

指标区分cache hit/miss/fallback、XADD失败/待投数量、SENT未领年龄、PEL数量/最老idle、毒消息隔离、实际SQL活attempt和目标完成率。消费者重领次数不能当模型重试次数，监控不打印命令参数中的密码、token或业务正文。

## 11. 测试范围与最终验收

### 11.1 分层覆盖

| 层 | 必须覆盖 | 边界 |
| --- | --- | --- |
| Java纯规则/契约 | v2规范hash/UTF-8/排序、两端共享夹具、批次去重、facts=0、amount/digest/state、ID/未知字段 | 不替代真实事务和外部晚写 |
| Java＋真实Redis运输 | outbox/XADD非原子窗口、组从0启动、重复/乱序、SQL lease与PEL重领、ACK丢失、全流丢失重放、背压/安全裁剪/隔离消息 | 专属Redis实例/namespace，不能只mock XADD/XACK通过 |
| 缓存与并发 | 命中确实减少聚合SQL、TTL抖动、版本切换/旧回填、跨实例失效、拒绝缓存授权、离线回源/连接隔离 | 不宣称资格可容忍TTL陈旧，禁用缓存后业务结论相同 |
| 独立MySQL集成 | 同时claim、到期重领、心跳、旧回写、两路指针、epoch、管理员越权/资格、事件回滚、catalog CAS、历史队列 | UUID schema及主库前后指纹；不操作现有账号 |
| Python mock/安全 | 每路径认证先于body、2MiB、回调无代理/无重定向、token对象绑定、嵌入维度/NaN、模板白名单、收费重放抑制、半失败恢复 | 不联网、不装默认模型，测试中Key为合成值 |
| Python真实store | 固定镜像、upsert/get分页/唯一约束、双attempt隔离、精确删除、数据损坏seal拒绝、进程恢复 | 专属测试namespace；模型可用受控假适配器隔离事务故障，不能据此计真实模型链路 |
| 真嵌入集成链 | 正式发布合成知识→MySQL outbox→实际Streams投递/消费→真实text-embedding-v4→双store→SQL提交后ACK→读回+门禁 | 需同时证明确实走Redis主路径及缓存命中/回源；独立库/namespace，实际1024维，不需再调生成模型 |
| 前端/浏览器 | JobsView真实类型/进度/错误/过期重试、无权限、开关关闭、旧请求污染；桌面/390px既有任务页局部验收 | 不做问答页，不默认全站E2E |
| 共享回归/迁移 | 来源/知识/审核/提案/身份禁用/公开可见性、source与science解析、权限契约及旧列数据 | Test-Policy保守计划只可补齐；有身份/迁移变更时不得按文件名跳安全回归 |

真实并发使用两条独立连接/两个worker或独立Python进程＋可控latch/代理屏障，不只mock回调成功。分别证明“旧任务MySQL拒绝”和“外部已晚写却不影响新产物/可读性”。调度独立性用真实生产tick＋阻塞解析夹具，不能仅直接调用IndexJobs证明未被SourceScheduler阻塞。

### 11.2 验收矩阵

| 编号 | 场景 | 通过条件 |
| --- | --- | --- |
| B01 | 空库、V34升级 | 旧表原列/行指纹及迁移checksum不变；五新表/扩列/FK/CHECK可用，空head不被伪激活；同配置新generation可建 |
| B02 | 发布/提案/事务回滚 | 两条发布路径投唯一双路意图；回滚无任务/目标残留；无代次不丢事件/不消费attempt |
| B03 | 历史v1任务与同revision恢复 | 每条重核资格、失效取消/有效规范化；不批改available_at、不伪成功；新epoch不同幂等键 |
| B04 | 双worker与慢解析并发 | 每job仅一活attempt；SKIP LOCKED生效；慢解析不挡索引/心跳；租约硬期限与关停可恢复 |
| B05 | 分批与读回封存 | 超64chunk/2MiB正确拆批，乱序/重复不重复收费或对象；同号异hash拒绝；缺批/多对象/错误1024维/假摘要不能READY |
| B06 | 双路同事实 | 精确locator无segment正例；向量含所有可用关系事实模板，图谱同factHash；无边知识合法，混snapshot/单路失败不能target READY |
| B07 | 旧attempt晚写与旧提交 | A过期、B成功后放行A外部写/回调；A不能覆盖B或CAS成READY；Java拒绝A候选，精确清理不动B |
| B08 | 撤权/下架/作者禁用及关系反向失效 | 在取输入、嵌入中、seal前、提交时分别注入变化；新候选立刻门禁拒绝；旧产物清理延迟不影响阻断；仍有效源重建排除失效边 |
| B09 | 删除及崩溃恢复 | 精确目标冻结、重复删除/空目标/部分失败可恢复；旧删除不删恢复后新产物；迟到残留重扫，外部不存在才观察为DELETED |
| B10 | generation激活/回退 | 全量合格成员两路同snapshot、真实store校验后CAS；并发发布/撤权/两个激活请求仅正确版本成功；旧代继续可用，失效/配置不兼容/已清理代次不能回退 |
| B11 | API安全与管理重试 | 内部身份/任务token前置、跨对象/过期/超限拒绝；普通用户不能建/切代次或重试；索引重试不复活失效，REMOVE重试不依赖旧RAG资格 |
| B12 | 真正模型/存储端到端 | 独立审核发布合成知识后，由生产索引路径产生1024维真实嵌入和真实图谱；读回/精确锚点/Java当前清单通过，清理成功且主站不变 |
| B13 | 原功能与任务页 | 原source/science处理/公开读取/审核/权限回归通过；技术任务页不再虚假等待或伪完成，桌面和手机局部链路通过 |
| B14 | 文档与交接 | 路由/类型/迁移/测试选择/模块索引同步；命令、HEAD、输入哈希、失败/补验/跳过分记；无凭据或用户正文入Git，未私自提交推送 |
| B15 | outbox→Streams投递窗口 | 业务回滚无消息；提交后崩溃、XADD失败/成功后记账失败均从槽恢复；重复通知不重复活attempt，due/dispatchVersion不被乱序绕过 |
| B16 | 消费确认与PEL恢复 | claim前/后崩溃、READY后ACK失败可恢复；真实长活SQL lease超过120秒遭XAUTOCLAIM也不并行；业务失败重试先持久安排再ACK，毒消息先SQL隔离后ACK |
| B17 | Redis持久化/清空/背压/裁剪 | 独立实例重启/AOF窗口/流或组丢失由DB未完成任务恢复；noeviction OOM背压不丢任务；裁剪不触及未读/PEL，未知组停裁剪，SENT不永久阻止补发 |
| B18 | 缓存命中/失效/旧回填/回源 | 减少相同版本聚合SQL有计数证据；状态变更后读新版本键，旧回填不污染；缓存/DEL/锁/反序列化失败可回源；命中也不能绕权限/撤权/当前指针或触发错误重试 |
| B19 | 实例/连接/namespace隔离 | 缓存淘汰不动队列；BLOCK读取不饿死XACK/心跳/缓存；不同测试库/namespace不能读写互相键；ACL/日志无密码正文，Redis关闭时旧解析仍启动工作 |
| B20 | Redis参与的真实闭环 | B12完整生产链走真实Redis，SQL成功后ACK；停Redis期间业务意图保留、恢复可执行；开启/关闭缓存业务门禁一致，命中SQL减少可测；主站/其他namespace不变且自有键/PEL/store精确清理 |

Q1完成要求B01—B20均有实际证据；真实Redis/缓存收益/故障恢复与原真实store/嵌入/并发/迁移任何项受阻，列为未验收，不用mock、Q0小样或旧服务健康替代。性能只记录吞吐/批耗时/聚合SQL变化，不承诺问答首字2秒。开发顺序和文件/命令见[Q1实施计划](../plans/2026-12-11-q1-index-execution.md)。
