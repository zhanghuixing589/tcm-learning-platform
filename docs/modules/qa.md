# 检索与问答

## 2026-12-18 第二阶段流程优化

个人中心进入 /qa?view=saved，复用已保存列表。知识版本上下文优先，新对话清除入口参数。AnswerDetails 保存成功提示个人中心入口。

## Q4 页面和反馈（2026-12-16）

[接口](../../contracts/qa-learning.md) · [验收](../workflow/tasks/2026-12-16-q4.md)。QaView 处理会话、断线恢复、手动停止和切换账号后的旧回写。AnswerDetails 提交评价、保存并显示运行信息，FormulaPanel 逐项确认药材。QaSessions 串行化提交，QaGeneration 在会话锁下写入本人评价与保存。阅读入口经过独立授权。下方保留各阶段历史。

> Q3（2026-12-16）已接入本人会话、消息幂等、运行领取、检索重验、精确引用、流式生成与停止恢复。[协议](../../contracts/qa-generation.md)及[验收](../workflow/tasks/2026-12-16-q3-generation.md)优先于下方历史阶段。共享发布与来源测试选择包含 QaSessionsIntegrationTest、QaGenerationIntegrationTest、QaHttpIntegrationTest。Q4 页面和反馈已接入。

## Q2 检索与方剂（2026-12-16）

RetrievalService 按 qa:ask 校验身份，查询正式名称、别名和当前 ACTIVE 双路清单。RetrievalClient 仅调用内部检索，Python 用显式问题向量、受限物理范围及参数化图谱模板召回。Java 重新定位原文、检查双路指针和依赖资格，合并同一依据的来源信号。没有 ACTIVE 或某路不可用时显式返回降级信息。FormulaRecognition 处理药材逐项确认和有依据的组成对比。详见[接口](../../contracts/qa-retrieval.md)和[执行记录](../workflow/tasks/2026-12-16-q2-retrieval.md)。

Q2 没有会话写入和生成。Q3 已接入上下文、生成前再验、无证据拒答和流式生成，Q4 负责用户页面和反馈。

## Q1 双路执行与代次管理（2026-12-15）

启用两个任务开关、专用 Streams 连接及匹配的配置摘要后，IndexScheduler 通过 IndexWork 调用 Python。IndexCommitService 核对活租约、目标 epoch、固定快照、资格、批次根摘要和数量。单路先提交自己的指针，配对后目标 READY。IndexReadFence 每次重查当前 ACTIVE、双指针与来源资格。IndexMaintenance 分页补目标、核验代次和回收孤立产物。IndexJobsAdmin 和 IndexSummaryCache 只给技术任务页提供进度，权限、状态和重试取自 SQL。

2026-12-16，IndexLeaseValidation 在 upsert、seal 和只读检查前重验快照资格。IndexGenerationService 切换前在代次锁下重算所选双路成员摘要。回收已删除的历史尝试不会阻止当前完整代次切换。独立审核、旧进程晚写、删除后回退和缓存延迟回填的测试分布在 IndexGenerationIntegrationTest、IndexCommitIntegrationTest、IndexRedisConnectionsIntegrationTest 和两套 Python 投影测试中。

具体路由见[执行契约](../../contracts/qa-indexing.md)，分轮验收证据及范围见[后续记录](../workflow/tasks/2026-12-15-q1-completion.md)。检索、会话和生成能力仍未开放。下方按批次保留历史。

## Q1第五批向量组件（2026-12-15）

VectorProjection及Chroma受控REST已实现并经固定真实镜像写/读/count/删除验证；批次回执、float32向量校验与seal根摘要规则见[第五批记录](../workflow/tasks/2026-12-15-q1-batch-five.md)。HTTP/自动Work仍未安装执行器，当前只完成任务7组件；Java VERIFIED/READY/激活与图谱属于后续联动。实际入口和独立测试见MODULE_INDEX；不能把合成嵌入测试计为真实模型闭环。

## Q1第四批租约与消费基础（2026-12-15，组件验收完成）

IndexJobs按jobId/dispatch版本领取，90秒lease、900秒硬期限，默认3次；重复通知不增加attempt。每次构建创建新的STAGING artifact并冻结期望batch；retry/到期撤销token、旧产物DELETE_PENDING、同事务推进通知版本。IndexStreamConsumer在SQL结果已提交后才ACK，120秒XAUTOCLAIM仅接管运输；IndexScheduler使用独立poll/恢复/心跳与2个执行槽，清理/构建8:2。未知group停裁剪，Lua保留PEL/未读/24小时历史。

IndexLeaseController与前置过滤器只安装精确POST validate路径，恒定时间校验应用凭据、数据库活token后才读取最多16KiB实际流，再核attempt/artifact/代次/固定hash与batch。Python写入口限2MiB实际流，固定回调禁环境代理/重定向。正式store/提交执行器尚未安装，自动消费不启动、写入口503，不宣称Q1正式索引可用。见[第四批](../workflow/tasks/2026-12-14-q1-batch-four.md)。

## Q1第三批接入（2026-12-14，本批验收完成）

IndexManifestService以严格全部证据、固定修订名称/别名构造chunk与同facts双路输入，IndexTargetService事务外候选/依赖锁重核/epoch绑定；资格问题归EXCLUDED，准备预算/数据错误保留DIRTY及失败job，避免代次误排除错误成员（45项修正补验通过）；IndexEvents与IndexLegacyJobs复用现有SQL账本，IndexIntentMaintenance在双开关开启时独立30秒维护，每次最多50行。正式发布/失效入口已接入，执行worker、消费者与业务缓存未实现。 证据见[第三批记录](../workflow/tasks/2026-12-14-q1-batch-three.md)。

## Q1第二批：账本与可靠投递（2026-12-14，本批组件验收完成）

严格v2类型与规范摘要在Java/Python共享夹具验证；V35七表及V36代次检查列、IndexRepository、SQL-only IndexOutbox、发布租约/CAS和Streams publisher已实现。IndexDispatchScheduler默认关闭且使用独立调度资源，INDEX_CONFIG_HASH必须与SQL代次及namespace一致。当前接口供后续业务事务调用，现有发布/失效/历史队列尚未切换；没有消费者、索引HTTP路由、SQL执行worker或业务缓存。测试与记录见[第二批](../workflow/tasks/2026-12-13-q1-batch-two.md)、[v2契约](../../contracts/qa-indexing.md)及[V35/V36设计](../database/2026-12-11-q1-index-execution.md)。

## Q1第一批Redis接入（2026-12-13基础验收完成）

已新增IndexRedisProperties/Configuration/Status、独立缓存/Streams实例和具名客户端；这是基础连接而不是任务分发或业务缓存。索引连接开关与worker开关分开，默认关闭；显式probe只报告DISABLED/HEALTHY/DEGRADED，不改变qa能力。实测/运行说明见[本批记录](../workflow/tasks/2026-12-11-q1-batch-one-redis.md)和[Redis配置](../workflow/q1-redis-configuration.md)。下方“无Redis接入”为设计阶段快照，Q1其余步骤仍未实施。

## Q1具体设计（2026-12-11，仅文档）

已更新[设计](../superpowers/specs/2026-12-11-q1-index-execution-design.md)与[实施计划](../superpowers/plans/2026-12-11-q1-index-execution.md)：12项任务、66条步骤、B01—B20，纳入Redis Streams运输及Redis摘要/进度缓存。MySQL任务/lease/资格/代次清单为权威，SQL提交或持久重试后ACK；缓存不可用于放行。拟增Redis依赖/两个实例、七张账本表、独立投递/消费/恢复与cache-aside，结合既有正式双store设计；当前没有安装或实现，本次不改实际业务/测试入口，Q1实施须后续授权。

## Q0基础实现（2026-12-11，验收结果见执行记录）

Q0现已完成基础与真实依赖验收：百炼qwen-plus、text-embedding-v4/1024维/cosine真实小样通过，双store实际写读删通过，计划38/38完成。仅合成小样依赖验收，模型效果与正式检索问答尚待Q1—Q4；未提交推送。下文“按用户要求待配置”属于此前快照，以[最新结果](../workflow/tasks/2026-12-11-core-mainline-q0.md)为准。

实际入口：Java qa/domain/RagContracts与IndexArtifactPolicy；严格证据门面在knowledge/application/RagEligibility。V34新增三张代次/head/attempt产物清单表并扩展qa命中/引用锚点；尚无会话Controller/页面、正式索引worker、检索和流式生成。

Python app/qa_contracts、providers/{http,embedding,generation}、indexes/{chroma_http,chroma_store,graph_store}、dependency_probe/probe_api已实现。能力与探针见[契约](../../contracts/qa-internal.md)；Chroma走有界REST v2 HTTP客户端，Neo4j驱动5.28.8，不引入Chroma SDK/默认嵌入模型。

测试入口：J/RagContractTest、IndexArtifactPolicyTest、RagEligibilityIntegrationTest、RagFoundationMigrationTest；AI/test_qa_contracts、test_qa_settings、test_qa_providers、test_dependency_probe、test_qa_stores及原解析/健康回归；scripts/test-qa-isolated、probe-qa和对应工具单测。Test-Policy保留全层安全覆盖，qa缺口准确限定为Q1—Q4。模型真实调用按用户要求待配置；[配置指南](../workflow/qa-model-configuration.md)，[实际结果](../workflow/tasks/2026-12-11-core-mainline-q0.md)。

下文为实施前设计快照，其“待实现”主要对应正式检索问答业务；具体当前状态以上述入口与执行记录为准。

2026-12-11具体设计已细化：[Q0设计](../superpowers/specs/2026-12-11-q0-foundation-design.md)、[Q0实施计划](../superpowers/plans/2026-12-11-q0-foundation.md)。当前仍仅规划，尚未执行迁移或新增业务代码。Q0交付契约、资格/数据基础和依赖探针；正式worker在Q1、检索在Q2、会话生成在Q3、界面在Q4。下文既有状态与实际契约入口仍有效。

执行顺序更新（2026-12-11，D43）：用户确认核心主线优先，当前进入Q0契约与依赖准备，沿Q1—Q4推进；G5/G6及专业治理增强延后，不作为本模块前置条件。[当前准备记录](../workflow/tasks/2026-12-11-core-mainline-q0.md)。此更新不是业务已实现声明。

状态：待实现；qa 包无业务实现、无专属页面。当前只有能力不可用声明和内部资料解析，不存在可验收的 RAG 问答链路。

## 既有设计与数据

按 `docs/05-开发顺序与验收.md` 第四阶段、`contracts/README.md` 问答/内部服务约定及 `database/检索投影设计.md` 分别加载所需章节。架构定义 Java 负责会话权限及证据有效性，Python 负责检索/生成；MySQL 为事实来源，Chroma/Neo4j 为可重建投影。

V1 预建 qa_sessions、qa_messages、qa_runs、qa_retrieval_hits、qa_citations、qa_feedback、qa_saved_answers。`/qa/sessions`、消息/stream/stop 及 Python retrieve/generate-stream 均已接入，反馈与保存已在 Q4 接入。

## 计划中的关键规则

私有会话校验归属、消息幂等键、引用绑定版本/原文片段；生成前重新验证公开版本和来源。SSE 事件及终态按契约执行，停止/断线保留明确状态；不编造来源 ID，也不混用嵌入维度/索引代次。

## 后续验证入口

没有问答专项测试；test_health.py 只验证当前内部健康/不可用能力，不证明检索质量。实施时需要权限、幂等/停止、旧版本/失效证据、无依据拒答、流终态及同输入实验，新增测试再写入索引/策略。`test-module -Module qa` 的现有基线回归会保留专项覆盖缺口。
