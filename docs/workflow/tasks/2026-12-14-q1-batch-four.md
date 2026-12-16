# Q1第四批：独立租约与运输消费

## 第四批最终验收（2026-12-15）

第四批组件验收完成：当前业务416项首轮409通过/7个旧端口夹具错误；修正夹具后Dispatch＋Streams同轮19项通过，416项分轮覆盖。11类29项独立迁移复用第三批相同输入及准确Linux补验，合计445项覆盖，不称单次Windows全绿。最新索引19项、身份19项均已验；mock生命周期误判与端口错误及全部中断保留原日志。

Python112通过/10条件跳过；workflow97断言；工具18通过/1条件跳过；前端342项分轮覆盖及类型/构建通过。最终MySQL/Redis报告mainUnchanged/cleaned为true，昨天遗留UUID库账号及Redis容器卷已清理。未迁移主库、未重启主站、未调用模型或store、未暂存/提交/推送。

完成任务5剩余建组/消费步骤与任务6七步（固定租约策略内置IndexJobs；Streams/Recovery合并真实测试类；Lua单一classpath资源），计划31/66，余35步。正式store/commit Work尚未安装，默认不开消费，Python写入口活任务校验后明确503；不能把本批标成整个Q1可用。下一批从任务7正式向量投影推进，随后图谱/提交与激活；不自动扩大范围。

## 2026-12-15恢复检查点

恢复后的全部业务回归resume-business.log：416项409通过/7项Streams夹具连接错误。原因是此前IndexDispatchIntegrationTest重启自有Redis容器后随机host port改变，后续夹具仍从java.env读取旧端口；修正为核验UUID项目及runtime compose路径后查询docker compose port，不改应用连接配置。resume-transport-final.log在同一轮运行Dispatch与Streams验证此顺序，原失败保留。没有重复全部业务测试；生产Java未因该夹具修正变化。

按session-resume恢复，分支/HEAD仍codex/q0-foundation / 72b43466。昨天backend-current.log停在V1迁移且进程已退出，不能记为通过。Docker未运行、MySQL冷启动超过60秒就绪期限；Docker恢复后MySQL实际ready，未改服务配置/历史数据。恢复首轮入口失败分别保留resume-components.log、resume-verified.log；冷启动超时见本次过程，后续只在条件改变后继续。

resume-verified-two.log共38项37通过/1调度测试断言失败：Identity19、内部API3、租约6、真实Streams7均通过；Spring对mock bean的生命周期调用不等于消费，将verifyNoInteractions改为明确验证从不调用opsForStream。resume-scheduler.log新JVM3项通过。第四批19项与身份19项已分轮覆盖，不称一次全绿。实际SourceScheduler阻塞、自动20秒续租、120秒PEL接管、缺失payload恢复及提交前拒绝ACK均由真实MySQL/Redis验收。

workflow-accepted.log为97断言；Python最终python-accepted.log为112通过/10条件跳过（对应源码未再变化）。昨天遗留qa_q0_1ea05203bfda45c9ad11e9dffafa3817专用账号仅授该库且无活连接，已精确清理，resume-stale-cleanup.json；对应16:56创建、明确挂载该批UUID目录的Redis项目tcm-q1-redis-test-76dc14ed6277已限定compose项目删除自有容器/卷。主站容器未动。

当前resume-business.log执行全部非复用迁移后端测试，包含全部身份/权限/来源/审核/知识/社区；未完成前不得标第四批最终验收完成。暂不增加总计划勾选。

2026-12-14，用户授权开始第四批、同步文档，不提交推送。承接任务6及任务5消费者初始化；保留已有Q0和前三批未提交修改。

## 范围与验收条件

- MySQL定向claim、90秒租约、900秒硬期限、心跳、到期恢复、持久重试和attempt隔离产物。
- Streams双流/组、容量受控消费、SQL提交后ACK、PEL接管、毒消息持久隔离、安全裁剪；不以运输状态代替业务成功。
- 内部应用身份与活任务身份在正文解析前验证，实际流上限、固定回调URL、上下文校验。
- 正式双store执行与提交/激活/缓存属于后续任务7—11；默认关闭执行，不能用测试执行器宣称正式索引完成。

## 执行记录

开始前git status含前三批改动；输入SHA256保存在runtime/q1-batch-four/before.json。PlanOnly已执行退出0，因累积未提交修改仍选择全层；本批将按调用者、共享权限与新增入口核定必要覆盖，准确区分复用、未执行及通过。

## 实现与边界

- 新增IndexJobs，领取核due/namespace/config/dispatch版本及目标epoch；活RUNNING不会由PEL消费者接管；硬期限到达才EXPIRED，重试提交时清token并推进通知版本。构建创建独立STAGING artifact/批次；删除只读取事件冻结cleanup_items。固定90秒/900秒/两执行槽/默认三次沿既定方案，不新增可调业务规则。
- 新增IndexStreamConsumer、IndexScheduler、IndexWorkerConfiguration：双流从0建组，8:2清理/构建轮转，20秒独立心跳、30秒SQL/PEL恢复；SQL终态或已持久重试后ACK，毒消息只存hash/分类后ACK。Redis故障保留SQL意图，不静默改为扫库执行。Lua保留未读/PEL/24小时历史，未知group停裁剪；唯一脚本放classpath，未维护两份易漂移源码。
- 新增IndexInternalAuthenticationFilter、IndexLeaseController/Validation及Python index_api/index_execution：精确Java路径/方法权限，应用凭据/活token在读body前验证，实际16KiB限制，Context/批次/冻结清单复核。Python应用身份/runToken格式在读body前验证，实际2MiB；固定Java回调禁环境代理/重定向，响应16KiB与有界网络超时/脱敏错误。
- 本批不安装正式Work：自动消费需双jobs开关且后续正式Work存在，不能用空worker消耗attempt。Python写入口经活任务校验后503 INDEX_EXECUTOR_NOT_INSTALLED；没有模型/store写入、封存或SQL成功提交。任务7—9仍待开发。

## 失败与修正（保留原始证据）

| 轮次 | 结果与原因 | 修正/后续 |
|---|---|---|
| lease-api-first.log | 编译失败，StreamRecords.withId需要RecordId，不能传String | 改为RecordId.of；未进入业务测试 |
| lease-api-second.log | 7项夹具错误；在测试外层未提交事务内创建任务，而dispatch.claim使用REQUIRES_NEW，正确看不到新任务 | 事务内测试按SQL槽构造准确通知；真实投递/并发另走已提交UUID夹具；不放宽生产隔离 |
| component-third.log | 编译期间继续改构造器导致主类/测试输入不一致，未执行测试 | 停止改编译输入后重编译；此轮不计通过 |
| component-fourth.log | Java14项全通过，含5项真实MySQL＋Redis运输组件 | 后续增加冻结删除校验1项，随最终回归执行 |
| frontend.log | 342项中341通过，ApplicationsView一项5秒超时；并行Java/前端负载下出现 | 未改前端；--maxWorkers=1单文件8项通过，frontend-followup.log；类型/构建通过frontend-build.log。不是一次全绿 |

## 验证进度

- 首轮Python112通过/10条件跳过（python-full.log），HTTP错误码/无效JSON细节补齐后另跑python-final.log。
- python-final.log发现3个旧parse/process错误码回归（422代替400），原因是新增RequestValidationError处理器覆盖了document_api已安装处理器。保存旧处理器并仅对索引路径接管；python-followup.log全套112通过/10条件跳过。原失败日志保留，非一次全绿。
- workflow-first.log：95断言通过。tools.log：19项中18通过/1真实基础设施条件跳过；真实Redis消费另有component-fourth.log，不把条件跳过记通过。
- 组件Redis与MySQL报告已拷贝到runtime/q1-batch-four/{redis,mysql}-components-isolation.json：主库指纹不变、自有夹具清理成功。完整后端正在backend-full.log执行；本批不改历史V1—V36、不迁移主库、不重启主站、不调用付费模型。

当前：最终回归与本次差异审查中；暂未标本批验收完成。

## 回归覆盖调整（2026-12-14）

backend-full.log在7类64项全部通过后主动中断：独立迁移重复建库占据主要耗时，本批未改DDL。逐一按CREATE DATABASE/Flyway、无Spring/MockMvc及实际依赖筛选11类，而非按名称跳过安全测试；49个测试/DDL/配置/直接依赖SHA与第三批accepted-inputs完全一致，两份本地配置亦相同。复用这些29项第三批迁移证据（含当时2项Windows rename错误的准确Linux补验），不宣称本轮Windows全部迁移重验；本轮Circle/Governance已额外各2项通过。

中断仅停止核验过PID/启动时间/命令归属的自有Surefire JVM；包装器仍完成主库指纹检查及Redis/QA库账号清理，报告mysql-interrupted-isolation.json与redis-interrupted-isolation.json均cleaned=true/mainUnchanged=true。JVM中断留下的1个自有community_migration UUID库按本轮日志清单精确删除，7个本轮迁移schema当前均无残留；interrupted-migration-cleanup.json。编译/VM中断原始日志及已通过XML保留，未把中断称作通过。

backend-current.log在当前代码新JVM执行全部其余后端，精确排除的11类在backend-pattern.txt/migration-reuse-audit.json登记。SourceStorageMigrationTest未因名称而被排除；所有权限/来源/审核/知识/社区调用链、19项最新索引租约/HTTP/消费/调度专项均保留。仅在该运行通过后结合复用29项记录覆盖，不将旧输入的backend-full.log当成最终新输入整套全绿。

完整后端开始后仅新增IndexStreamsIntegrationTest的真实SourceScheduler阻塞＋自动20秒心跳专项方法，未改已编译的生产Java；此新增方法将在整套结束后定向执行。frozen.json作为整套输入快照，后续Python错误处理修复与此测试差异明确记录，不把旧输入结果冒称新输入全套。

最终自审补齐：IndexJobs.contextMatches必须严格拒绝v1/未知payload字段，不能因伪造通知升级旧任务；HANDLED槽不能因旧通用重试而重新执行。增加对应反例、真实SourceScheduler阻塞/自动心跳、缺失PEL payload与缺正式Work不启动消费测试。完整回归继续使用其已编译冻结版本；随后在新JVM补验IndexJobLease/InternalApi/Streams/Scheduler及Snapshot/Publication/Invalidation/Legacy和身份、来源、知识调用链。仅对收紧的执行入口补齐必要覆盖，不原样重跑整个未变迁移套件。
