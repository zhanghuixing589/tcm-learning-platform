# Q1第三批：快照准备与业务事件接入

2026-12-14。用户授权任务3/4实现、增量测试、验收及文档；不暂存、提交或推送。基线codex/q0-foundation / 72b43466，保留全部Q0及Q1前两批修改，指纹见runtime/q1-batch-three/baseline.json。已执行PlanOnly，plan-initial.log。

## 实施与验收

1. 固定修订名称/别名、严格完整证据、800码点/80重叠精确子locator、六类关系与方剂组成；无效关系两路同时排除并记录反向依赖。验证旧版、作者、授权、跨文档、emoji/跨range、零facts及预算。
2. 事务外准备候选，短事务按依赖重核与target epoch CAS，保存不可变snapshot/依赖与确定性分批。超预算明确失败，不静默丢尾。
3. 两条知识发布、知识/来源停用、来源授权/批准用途变化、作者启停接SQL-only事件意图；失效清当前指针并撤销旧任务，删除只绑定明确旧产物，反向源以新epoch重建。重复事件幂等，无代次仍保留意图。
4. 历史空/v1逐条重核：活RUNNING不接管，过期attempt到期后归档；旧成功保留，有效任务替换或等代次，失效任务取消，不改available_at或业务发布结果。
5. 合成UUID数据测试事务回滚、发布两路径、重复停用恢复、反向失效、读权限与RAG独立、历史任务隔离；共享来源/知识/审核/身份安全回归，核主库指纹/清理及敏感数据。

事件意图复用async_jobs的独立幂等行，无代次时payload为WAITING_FOR_GENERATION且不创建dispatch；relay只接已有严格v2代次任务。无需新增迁移或更改已执行V1—V36。准备/规范化入口为内部应用服务，不新增HTTP权限或开启主站调度；正式执行worker、消费者/ACK/PEL、store和缓存仍属后续批次。

状态：本批任务3/4已验收完成（2026-12-14）；以下保留实施中、失败与补验历史。

## 增量记录

- 首次new-tests-first.log在测试编译时失败：JsonNode链式泛型推断使removeAll不可见，改为显式ArrayNode；不计RED或通过。
- new-tests-second.log共17项，15通过/1失败/1错误：恢复事件再次为同一旧产物创建清理项；旧版拒绝测试先违反PUBLISHED必须有正式版的数据库约束。生产改为复用仍有活清理任务的旧集合，夹具同时切DRAFT以测到严格资格。原日志保留。
- 自审补齐未绑snapshot的旧artifact精确清理、候选协议完整编码校验、来源/知识重复停用幂等、历史未来available_at不提前规范化、独立30秒/每次50行的SQL意图维护（双开关关闭不创建，不阻塞relay/SourceScheduler）。维护不领取attempt或执行索引。
- 清理ID在业务失效事务内即按代次/64项冻结，替代原方案“首次claim时冻结”；可直接复用现有cleanup_items，避免事件后新产物被旧清理集合纳入。后续worker只能恢复该冻结集合，不再扩查resource。无新DDL，V1—V36保持原文件。

- new-tests-third.log共20项通过；targeted-fourth.log共82项全部通过，包含22项新增业务测试、scheduler2和既有知识/提案/来源/身份链。实际事务外prepare/排除、六知识类型/六事实、emoji跨range精确80重叠、64条/2MiB拆批及16MiB失败均通过。
- 随后自审补关联资源预锁（避免持代次等待后续资源）、沿既有KnowledgeService规则复核CONTAINS的FORMULA/HERB类型，并导出纯合成Java请求供Python校验；这些输入纳入本轮最终backend-full.log，不把较早82项当作修改后全量证明。
- 以Unicode安全Git清单冻结805项代码/配置/夹具/静态图输入，frozen-inputs-complete.json保留初始797项并补8个与上批SHA一致的中文Mermaid图。未重写原冻结或业务代码来迎合结果。full使用`runtime/qa-q0/verified/Scripts/python.exe -X utf8 scripts/run_q1_dispatch_acceptance.py --test-pattern '*'`，UUID主schema qa_q0_c7dec432defe479eb40e337fb9c8f0fa，当前仍运行，预计426项，以最终输出为准。
- workflow-final.log 91断言通过；unchanged-layers.json核对AI/前端所有此前冻结源码/测试/配置/依赖/锁字节一致，无新增模块文件或HTTP DTO变化，复用上批AI102通过/10条件跳过、前端342项及类型/构建证据；共享业务安全行为由本轮后端验证，不重复未变层。
- review-current.json当前981个Git可见路径已知本地凭据零命中，293本地链接有效，805冻结输入/本地env/HEAD不变且无暂存。尚需完整后端、Java→Python合成wire、主库前后指纹、精确清理和最终文档勾选；不得提前标第三批全验收。

- 完整回归中CommunityCircleMigrationTest#emptySchemaContainsSevenCircleTablesAndNoInventedMemberships遇V1 rename1025/errno168；本机server.log在2026-12-14T04:22:41Z（上海12:22:41）记录MY-012611 OS32及MY-012615文件被其他程序占用，占用者未知。没有改V1或重启/停止主站和系统服务，native其他测试继续。
- 仅调整迁移补验工具的报告隔离：新增受guard保护的--output-directory runtime/q1-batch-three，避免覆盖第二批历史报告；这2个Python工具/guard文件是冻结后唯一允许差异，test-infrastructure-followup.json登记新SHA，Java/SQL/依赖/业务测试未变。首次guard命令缺PYTHONPATH只遇导入错误，不计测试通过；按项目现有scripts导入环境补验4项全部通过。
- 已将准确失败的Circle方法交给同版Linux8.0.42固定digest/独立UUID卷，linux-migration-circle.log运行中；本轮native与Linux报告分开保存，结束才计有效通过。prior-batch-linux-report-hashes.json留存上一批指针及独立结果SHA，收尾核对其未被覆盖。

- Linux首次夹具在读取版本之前的90秒就绪预算内失败，未执行JUnit；linux-circle-setup-failed.json记录exitCode=1、cleaned=true、主库不变。没有原样重试：工具增加stage/failureType和清理前mysql诊断日志，等待预算受30—600秒guard限制（默认180、本次300），5项guard通过。第二次已观察到初始化、临时server及最终8.0.42就绪并开始实际测试，linux-migration-circle-followup.log；最终结束前不计补验通过。工具全部19项（含真实Redis）随后通过，tools-final.log。
- 原Redis包装器会更新第二批目录下的latest指针，本轮按原入口运行；旧按runId保存的报告未覆盖，已留prior-batch-redis-pointer.json与prior-batch-redis-history.json作历史定位。收尾将本轮Redis报告复制到第三批并核旧runId报告SHA，而非刷新旧验收结论。

- 自审发现处理失败被归入EXCLUDED的设计偏差：预算超限/固定名称缺失应保留失败成员，后续完整性检查不能通过排除它们变绿。已修正IndexTargetService：严格资格错误→EXCLUDED/CANCELLED/EXPIRED，准备处理错误→DIRTY＋last_error/DEAD/FAILED，均撤销lease并终结dispatch；扩充真实事务外prepare测试，要求16MiB超限后无snapshot、目标仍DIRTY、两路job DEAD。
- 该修正及1个测试文件在full冻结后修改，post-freeze-corrections.json登记SHA和待补验范围。正在运行的native全套使用原编译类，不把其结果当作该修正已验证；等其结束后再编译并执行45项有传递依赖的定向回归，不与原Maven并发写target/classes。其余业务入口/SQL/依赖未变，保留原full输入和结果。

- Circle与Risk空库方法均在独立Linux8.0.42通过，linux-circle-result.json、linux-risk-result.json都记录exitCode=0/cleaned=true/nativeMainUnchanged=true。Risk为本轮新增的同类V1重命名错误，未重跑已通过Circle。第二批Linux指针/独立结果SHA核对未变。
- full内的IndexSnapshotIntegrationTest结束后，verify_generated_wire.py将实际Java导出的两路合成请求交给Python UpsertRequest，2项严格类型、6条相同facts、content/fact/batch SHA一致；generated-wire-result.json。无HTTP鉴权、模型或store调用，不将此视为完整索引管道验收。
- 当前native完整回归已完成296项、2个旧迁移环境错误，准确最终总数仍待结束；超预算状态分类的post-freeze修正必须在新编译45项中另验，不提前计通过。

## 恢复检查点：完整回归结束，修正补验中

backend-full.log结束于2026-12-14 13:51:22+08:00：72类426项，424通过/0失败/2错误，full-failures.json记录准确Circle/Risk方法，native-full-counts.json保存各类数量。两方法Linux补验各1项通过；native-full-isolation.json主库不变/清理成功，redis-full-isolation.json清理成功，均保留首轮exitCode=1，不改写成单次全绿。

恢复核对801冻结输入未变、4项白名单差异SHA匹配、env/HEAD不变、981可见路径凭据零命中、327本地链接有效。新JVM以post-freeze-corrections.json的targetedPattern运行`runtime/qa-q0/verified/Scripts/python.exe -X utf8 scripts/run_q1_dispatch_acceptance.py --test-pattern <45项选择器>`，日志targeted-final-45.log，正在执行。原full XML失败方法与数量先归档，不与原Maven并发编译；其余SQL/业务入口未变。尚未将状态分类修正或任务3/4标验收完成。


## 最终验收（2026-12-14）

| 条件 | 结果及证据 |
| --- | --- |
| 固定证据与名称 | 通过；六知识类型、固定名称/别名、无segment锚点、任一依据无效整源拒绝、旧版/作者/来源与epoch边界 |
| 子locator与同facts分批 | 通过；emoji/跨range可重建、最多800码点/精确80重叠；六事实类型，非法端点/组成类型两路共同排除并保留依赖；零facts合法；64条与实际2MiB拆批、16MiB超限不截尾 |
| 业务事务与无代次意图 | 通过；普通批准和提案批准真实入口创建规范双路任务；无代次仍持久保存，事务回滚/重复事件、ACTIVE与BUILDING并行维护 |
| 失效/恢复 | 通过；来源授权及账号真实入口、旧指针/lease撤销、精确旧产物集合、反向源重建与同revision新epoch；单独撤阅读/下载不收紧RAG |
| 历史与错误成员 | 通过；活RUNNING/SUCCEEDED保留，过期attempt归档，未来available_at不提前，有效替换/无代次等待/失效取消；超预算目标保持DIRTY/错误、双路job DEAD，无新snapshot |
| 共享回归与隔离 | 426项分轮覆盖，最新45项修正补验全通过；主库不变，自有夹具清理，原失败不改写；Windows占用者未知 |

`targeted-final-45.log`：45通过/0失败/0错误/0跳过，BUILD SUCCESS，结束15:22:01+08:00。native-full-isolation.json、targeted-final-isolation.json、redis-full-isolation.json、redis-targeted-isolation.json及两份Linux结果共同证明主库不变与精确清理。Linux XML方法集合与native full的两个失败方法完全一致；完整后端首轮426项424通过/2错误，不能称单次全绿。

最终Java→Python复核也使用新JVM导出的实际合成请求：2路、6事实、content/fact/batch摘要匹配；前一full版本另存generated-upserts-full.json和generated-wire-result-full.json，不覆盖原证明。工具19项、workflow91断言通过；AI与前端按unchanged-layers.json复用已确认未变输入的历史结果。

本批汇总acceptance-summary-20261214.json；post-freeze-corrections.json已清除testsPending并登记45项通过。日志38个UUID标识与本机schema交集为零，自有Q1 Redis/MySQL测试容器和卷无残留，原Linux报告和Redis按runId历史报告SHA不变。805冻结输入中801未变，4项差异已逐项验证，主库/模型/Redis配置不变。

任务3/4十条已勾选，总计23/66；独立worker、消费者/ACK/PEL、HTTP索引/回调、正式store写入/封存、代次管理与业务缓存仍未实施。未暂存、提交或推送，未开始下一批。

最终差异审查review-final.json：981个Git可见路径已知本地凭据零命中，327个本地文档链接有效；801原冻结输入不变，4项已登记差异均完成相应验证。accepted-inputs.json保存当前805项最终接受输入。git diff --check通过，分支codex/q0-foundation / HEAD72b43466不变，暂存区空；未提交或推送。最终仅追加本段文档，不重复已有效通过的业务测试。
