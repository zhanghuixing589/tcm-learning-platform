# Q1索引执行设计与计划核验

## 继续任务 8—12（2026-12-15）

[双路执行、代次、任务页和验收](2026-12-15-q1-completion.md)。第五批之后的范围按此记录跟踪。

第五批任务7向量组件已完成验收（2026-12-15），计划36/66、余30步，见[第五批记录](2026-12-15-q1-batch-five.md)。HTTP/自动Work、图谱、Java提交与激活仍待后续联动，不表示整个Q1可用。前批记录与下方设计阶段时点保留历史进度；不暂存/提交/推送。

最新修订（2026-12-11）：用户要求Redis缓存/Streams纳入Q1，但仍不开发。当前方案为12任务/66步骤、B01—B20，MySQL outbox权威＋Streams运输＋版本化摘要缓存；新增内容和本轮验证见文末。下方10任务/52步骤/B01—B14及旧检查数字保留为前版设计快照，不作为最新实施范围。

2026-12-11。用户要求细化Q1具体设计、开发步骤、测试范围和验收条件，先不开发。本轮只写Markdown，未改实现/迁移/测试/依赖/环境配置，未启服务、访问业务库、调用模型或提交推送；Q0全部未提交修改继续保留。

## 当前基线与上下文

核对codex/q0-foundation / 72b43466及DEVELOPMENT_STATE，Q0基础和真实模型/双store已分轮验收。恢复线索参考D43主线历史，但所有本次结论重新读取当前代码；历史“模型未核实”等状态不作现状。

本次定向读取SourceJobs.claim/heartbeat/finish/view/retry、SourceScheduler.process、ContentSupport.job、ReviewService知识/来源批准、KnowledgeProposals.approve、KnowledgeService.indexable/suspend、SourceRights.restrict、SourceService.suspend、IdentityService.status、RagEligibility及Q0类型/清单规则、V1任务表/V34、Python probe/Chroma REST/图谱探针、JobsView/api.ts和SecurityConfiguration、Test-Policy。未默认扫描全仓或加载其他模块业务代码。

## 已交付的可评审文档

- [Q1设计](../../superpowers/specs/2026-12-11-q1-index-execution-design.md)：范围/现状差异、方案比较、五种身份、精确chunk和同事实manifest、追加数据、事件/历史任务、正式store与v2协议、独立worker、CAS代次、清理恢复、配置和B01—B14。
- [Q1实施计划](../../superpowers/plans/2026-12-11-q1-index-execution.md)：文件责任、10项任务、每项RED/GREEN/测试命令/验收、4个检查点、真实模型/store/并发隔离和需求映射。
- DEVELOPMENT_STATE、D45提案、MODULE_INDEX、qa模块、总交付计划、原投影设计和Q0契约入口同步；未改实际Test-Policy或现有路由。

## 核心问题与方案

1. 旧索引任务没有generation/payload，必须逐项按当前资格规范化；不得批改available_at或以v1当真实代次。
2. V34只有attempt产物无当前目标指针/分批账本，且config_hash唯一阻碍相同配置重建；拟追加V35五表/扩列/索引变化，旧迁移不改。
3. 默认@Scheduled线程可能被SourceScheduler同步等待占用；索引需专属调度资源、工作池、心跳和维护资源，不能仅换线程名就声称独立。
4. 数据库runToken拒绝旧回写不能取消外部请求；晚写必须隔离artifact、通过Java当前指针门禁拒绝，并精确回收。
5. 关系目标失效需反向重建源snapshot；被排除的关系也登记依赖以便恢复后重核，向量与图谱使用同一可用facts。
6. 内部回调须在Java MVC反序列化前核应用身份和活token；permitAll或Controller里晚校验都不足以满足前置鉴权。
7. 旧任务页硬编码等待且通用重试未按索引资格检查；Q1只维护既有技术任务页，不实现问答页。

以上均为可评审设计，尚未据此创建表、类、路由或测试。新增技术选择已列D45提案，不视为业务规则变更已获确认。

## 本次验证与下一步

文档检查与工作区文件哈希证据保存在ignored runtime/q1-design/。本次10份Markdown（7改/3增）的177个相对链接、围栏、占位和B01—B14需求映射检查通过；实施计划10项任务、52条执行步骤全部未勾选。与本轮开始928份文件哈希比较，仅这些Markdown变化，代码/迁移/测试/依赖/配置与HEAD均不变，暂存为空。git diff --check与完整工作区PlanOnly退出0（plan-only.log）；当前工作区仍含Q0实现，完整PlanOnly的保守业务选择不能误称本轮Q1文档已跑业务测试。

仅针对本次10份文档的document-only-plan.json同样保守选中全层：contracts/qa-internal.md命中Contract规则，database/检索投影设计.md命中未映射/共享路径兜底。已核对这两份仅追加“未来设计链接/历史基线说明”，实际字段/协议类型/路由/DDL无改变，全部非Markdown输入哈希不变。本次因此只作对应文档真实性/链接/一致性检查，未执行业务回归，不修改Test-Policy绕开规则；后续Q1实施仍须执行保守计划及必要安全覆盖。

自审补齐了父evidence与子quoteHash区分、Java/Python码点排序、Java回调反序列化前鉴权、默认调度线程隔离、外部namespace、排除关系恢复依赖和激活检查60秒时效/崩溃租约。未进行Java/Python/前端业务测试、模型或外部store调用；Q1全部B项仍为待实施验收，不能复用Q0结果记通过。

下一条动作是用户审阅设计/实施计划；后续明确授权后从任务1v2契约夹具与PlanOnly开始。Q1未开发，全部执行步骤未勾选；Q2—Q4未实施，不宣称索引或问答上线。不暂存/提交/推送。

## Redis缓存/Streams纳入Q1（2026-12-11，仅设计修订）

本轮重新核对git status、Q0/Q1状态和相关代码：backend/pom.xml为Boot3.5.16、无Redis依赖，application.yml和compose无Redis连接/服务；架构文档原规划Redis7缓存，infra/README另有用户确认的同Docker项目约定。SourceJobs/异步任务仍是MySQL实现，当前Q1未开发，不把规划中的Redis说成已部署。

使用project-context、brainstorming与writing-plans按已有范围细化，在线核对Redis官方XGROUP CREATE/XACK/XAUTOCLAIM/XTRIM、AOF、内存淘汰和cache-aside语义，来源链接在设计§5A。命令集限制Redis7兼容，不误用current文档中的Redis8选项；实际镜像补丁/digest与Spring客户端组合列为实施首步核验，本轮未拉镜像、安装依赖或启动服务。

本次主要变化：

- MySQL async_jobs继续保存可靠意图，新增每job一个dispatch槽与消息隔离表，拟V35从五表扩为七表并补jobs.state_version和attempt运输跟踪。业务事务只写MySQL，relay短事务发布租约后XADD，重复通知允许、旧回写CAS拒绝。
- Streams两流同组分清理/构建；正常worker只按消息jobId定向SQL claim。业务结果或下次重试持久化后ACK，重复/过期通知可明确跳过；PEL idle和SQL lease分开，XAUTOCLAIM不能抢活租约。SQL未完成任务扫描只恢复运输，不静默退回直接扫表执行。
- 显式列提交前后、XADD前后、claim前后、SQL成功后ACK丢失、Redis重启/AOF/流组丢失、OOM/ACL失败、MySQL离线和毒消息隔离恢复矩阵；safe-prefix裁剪不删未读/PEL，SENT不永久阻止补发。
- 两独立Redis进程：缓存LRU/无持久化，队列noeviction/AOF/独立卷，命名客户端和BLOCK连接隔离。本地仍归tcm-learning-platform项目，故障测试用runId临时项目；禁止修改MinIO/Q0服务或清空共享Redis。
- 缓存范围限定不可变snapshot摘要、索引进度/代次聚合，DB当前版本键＋TTL/抖动；不缓存权限、来源资格、活lease、可读门禁或激活许可。DEL失败/旧回填/Redis离线不会改变业务授权，命中收益以聚合SQL计数证明。
- 计划新增任务5（Redis基础设施/relay）与任务11（版本缓存），重排为12任务66步骤，扩B15—B20运输/缓存/恢复验收；真实嵌入闭环必须经过实际Redis，不能以Q0探针或mock替代。

同步设计/实施计划、D45、根状态、模块索引/qa/platform、原架构/投影、总交付、基础设施说明及Q0契约的未来设计入口。所有新增依赖/配置/表/消息/路由仍为拟议，不修改pom、yaml、env、代码或Test-Policy。Q0既有结果保留；Q1全部步骤未勾选、业务与真实故障测试未执行。

验证证据放ignored runtime/q1-redis-design/：对本轮开始931份文件记录SHA256，收尾核对仅Markdown变化；记录计划预览、链接/围栏/占位与B01—B20映射、无敏感值泄漏及Git差异检查。计划保守命中不等于实际测试通过，后续实施仍按受影响消费者补齐安全覆盖。下一步是审阅修订方案，得到明确开发授权后再从任务1协议夹具及PlanOnly开始；未暂存、提交或推送。

本轮校验结果：13份Markdown、186个相对链接与围栏/占位检查通过；12项任务按1—12连续、66个执行框全部未勾选、B01—B20均有任务映射。本轮非Markdown输入0变化，HEAD仍72b43466、暂存为空。完整PlanOnly退出0；13份文档的单独计划也保守选中全层，原因是contracts路径、database设计和infra/README共享路径，已复核仅文字/链接/未来方案变化，实际协议/DDL/启动配置不变。因此只做文档核验，不改策略绕过规则、不跑Java/Python/前端业务或真实Redis测试，不把预览/missingCoverage为空记为业务通过。自审补齐了job→dispatch锁序、canonical entry与重复entry区分、默认Redis自动连接隔离、COUNT按单流空位约束；源码/服务保持未开发状态。
