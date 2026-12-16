# Q1 双路索引、代次和任务页联调

2026-12-15，codex/q0-foundation，HEAD 72b43466。承接第五批 36/66。用户授权完成 Q1，并允许仅用隔离合成短句调用 text-embedding-v4。不调用生成模型，不使用用户正文。12 月 15 日暂缓提交。12 月 16 日用户授权完成后合入并推送 main。

## 方案与验收边界

1. GraphProjection 使用三个唯一约束、参数化 MERGE 和固定的 SOURCE、TARGET、EVIDENCE。按父 evidenceId 去重，FACT 仍保留独立原文与模板。seal 对照固定输入核全部节点属性、端点、连接和根摘要。精确移除仅限本次 storageKey。
2. 执行开关沿用 JOBS_ENABLED、INDEX_JOBS_ENABLED、INDEX_REDIS_STREAMS_ENABLED 和 INDEX_CONFIG_HASH。配置须与 /internal/v2/indexes/config 匹配。IndexWork 不持 SQL 锁等待 HTTP。IndexCommitService 在 SQL 事务内确认活任务、资格、快照、计数及摘要。只有同一目标的两路指针完整时才 READY，读取还需当前 ACTIVE、配置和资格。授权回调只返回当前任务的物理范围。
3. IndexGenerationService 在后台每页补 100 个目标，检查使用独立只读凭据核两库、成员完整性及 SQL 版本。激活在 60 秒内复核 head、catalog、build_epoch 和待清理状态。先前 ACTIVE 变为 RETIRED，回退复用同一检查流程。管理请求去重使用审计表和操作者锁。
4. IndexSummaryCache 只缓存数量、版本及时间，权限、指针、资格、重试和激活不使用缓存判定。技术任务页按真实类型显示单路、双路和传输状态，保留已有解析和阅读版入口。
5. 保留既有 V34—V36，未修改迁移。接口见[执行契约](../../../contracts/qa-indexing.md)，模块见[问答](../../modules/qa.md)，测试见[工作流](../README.md)。不开放问答。

## 分轮记录

证据位于 runtime/q1-final/。GraphProjection 缺模块的初始 RED 见 red.log。图谱 8 项纯测试通过，real.log 对固定 Neo4j 与 Chroma 运行 31 项通过，向量使用合成数据。commit.log 在隔离 MySQL 上验证提交与租约 10 项通过。首次启动时误改 FastAPI 异常处理器导入，修正后 api.log 三项通过。

pipeline2.log 真实嵌入、双库读回、SQL 提交、激活及撤权后拒读已执行。随后撤权触发的构建被 SQL 拒绝，prepare 抛出 RIGHTS_NOT_GRANTED 导致当前消费轮中断。调整 IndexStreamConsumer，仅在 SQL 已持久化终态或更新版本后才 ACK。该次主库指纹一致，隔离库已清理。ui.log 首轮 2 项通过、1 项失败，原因是断言匹配了页头对“双路就绪”的解释，已缩小到任务列表。

pipeline3.log 再次启用真实模型、真实存储、真实 Redis 三个开关。独立 namespace q1test_9ac8255ab5b64d2ba3b29486bfd0c503，MySQL qa_q0_b7a7cc77737143f2acc02eabe25a8d52，JDK 17，Maven 3.9.9，真实 JUnit 1 项通过、零跳过，测试 316.7 秒，Maven 9 分 19 秒。使用审核通过状态的合成测试夹具，调用真实业务事件入口、投递与领取、心跳、双库、百炼 1024 维嵌入、SQL 提交与确认、代次检查和激活、撤权拒读和清理。未在该测试中走人工审核界面，未调用生成模型。容器、卷及测试身份按本次范围清除。隔离包装器收到 schema 删除异常而返回非零，原报告保留在 runtime/qa-q0/ 对应 isolation.json，主库前后指纹一致。另查 information_schema.schemata，本次 UUID 库计数为零，见 cleanup-recheck.json。脚本已增加异常后的精确复核，无法确认时仍报错，guard.log 7 项通过。没有为了重写报告再次付费。

ui2.log 任务页 3 项通过。browser.log 使用 Playwright Edge 及合成响应验证 /admin/jobs，1366 与 390 两种宽度 2 项通过。工作流 104 条断言通过。首轮工具套件 25 项中 24 通过、1 条件跳过。保守计划见 runtime/workflow/20261215-163541-958-4228e4b5/plan.json。

stores-final.log 使用两个独立 Python 进程和各自 Neo4j driver 并发写同一事实，跨 attempt 隔离、连接丢失、属性冲突事务回滚及精准删除通过。与向量一起 32 项通过，未调用真实模型。此次命名空间 q1test_576df85032d043119338b2ecd5af77ed。历史空 payload 在管理员任务页按历史意图处理，清理提交增加了任务、代次和剩余项集合重验。

## 分轮回归与隔离复核

- ai.log 中 Python 142 项通过、12 项条件跳过，另有 Starlette 警告。真实存储和流水线按独立命令统计。tools-final.log 中 26 项工具测试有 25 项通过、1 项真实 Redis 条件跳过，guard2.log 中 8 项隔离检查通过。front.log 中前端 75 文件 345 项通过，build-ui.log 中 vue-tsc 和 Vite 构建通过。
- focused.log 在 qa_q0_aad03be1b13a4f8789ba9b889283bbf6 跑提交、代次、内部接口、租约、后台任务、调度及缓存，25 项通过。下列业务回归含同名测试，不能叠加。
- changed.log 的累计计划跑完 7 类 64 项后，独立社区迁移耗时过长，约 47 分钟时主动中断本次 Surefire。未把该命令记为通过。核对范围后清除本轮遗留社区迁移库，9 个相关临时库均不存在，见 interrupted-cleanup.json、changed-recheck.json。采用其中 5 个业务类 60 项，其余 4 项与迁移证据重叠。
- 11 个独立迁移类 29 项沿用第四批审核过的分轮结果，包括 Windows 改名受限的两项 Linux 补验。migration-audit.json 复核 49 个输入未变。其余回归按 business-pattern.txt 选择。business.log 首次包装器在 JUnit 前失败，未确定原因。改进诊断和重试后，business2.log 在 qa_q0_1470cee0a35c4f07abc26b8075a3261b 运行 17 分 09 秒，65 类 370 项中 354 通过、16 条件跳过、零失败。主库指纹前后一致，清理成功。16 项为 5 项投递、7 项 Streams、3 项连接、1 项真实模型，需专项核验。
- commit.log 与 changed.log 旧版包装器曾报告主库摘要不一致。保留原报告。主库 130 张表两次一致性快照均与原前置摘要一致，见 main-recheck.json。分别模拟 science_resources、review_tasks 读成空结果能复现两次异常摘要，无法追溯证明历史瞬间状态。已修改 qa_isolation.py，在同一只读快照逐表核对随机标记与行数，要求连续两次完整摘要一致，异常时有限重试。focused 和 business2 的隔离报告均通过。

## 2026-12-16 恢复与增补

- 远端 main 和本地两个分支的初始提交都是 72b43466。累计交付包含 Q1 所需的 Q0 模型、契约、权限与数据库基础。12 月 15 日 pipeline4.log 在 V1 时中断。核实无人连接和专属授权后删除 qa_q0_1cc6f62f9d19437f80cf11c66515b56e 和对应临时账号，复核均不存在。按运行标签 459c61bbf1b9414bb21d9df2a5440f34 和名称逐个清除 4 个已退出容器与匿名卷。
- 计划预览见 plan16.log。pipeline16.log 在读取 Docker 归属标签时失败，尚未调用嵌入。改用 Docker JSON 标签输出，继续核实容器 ID 和运行标签。qa_q0_f02b13d8b55245df80a66c9313891da8 清理成功，主库指纹一致。
- IndexLeaseValidation 在送出存储位置前核对当前来源及关系资格。IndexGenerationService 在锁内重算所选成员及完整双路清单，避免检查后的清理造成失效回退。提交后响应丢失、旧任务、部分删除与跨日重扫共用 IndexCommitIntegrationTest 夹具。审批测试给独立的合成审核人配置限定专业范围，调用 ReviewService.decide 触发发布，保留真实业务事务。
- 旧写验证拆为真实外部进程与 SQL 两层。Python 子进程持有 A 的输入，等待 B 在真实库封存后放行，清除 A 再核 B。Java 使用隔离 MySQL 让 A 失去租约，B 提交后拒绝 A，再查权威指针。跨日重扫通过将测试行时间回拨 25 小时触发。

- stores16.log 的 q1test_51c03344aa7a418691b5378ca09b0e8f 双库 32 项全部通过，38.02 秒，使用合成向量。redis16.log 中 13 类 72 项有 71 项通过，1 项因缓存账号禁止 EXISTS 失败，未扩大权限，改用业务允许的 GET。cache16.log 重跑连接套件 4 项全过，覆盖原失败项。两轮 UUID 库 qa_q0_bd8cc844fcb24cc488366b65c10b5dba 和 qa_q0_325ab45487a94bc994052d012d8d0706 已清理，主库前后指纹一致。临时 Redis 项目 tcm-q1-redis-test-3b5bcd14def8 和 tcm-q1-redis-test-26a0fc73c395 已清理。
- 增量策略补入 IndexRedisConnectionsIntegrationTest，plan16-final.log 预览成功。pwsh -NoProfile -File scripts/tests/workflow.Tests.ps1 通过 105 条断言，见 workflow16.log。测试文件分组与最初计划有调整，提交、过期、删除共用一个类，缓存由模拟 SQL、真实 Redis 与完整链路分层覆盖。保留首轮失败记录，未逐个场景先执行 RED。

- 最终 full16.log 使用 q1test_aa32d046932547ac8919706db5e0c91a、qa_q0_65aff499c53446cdabcdfc37c8431161，三开关齐全。JUnit 1 项通过，零跳过，164.5 秒，Maven 共 3 分 17 秒，外层退出 0。审核服务独立发布后，暂停 Streams 保留两条 SQL 意图、零尝试，恢复投递并消费。百炼 text-embedding-v4 真实 1024 维与图谱同快照封存，通过只读检查。两个管理员竞争同一 head，返回 200 与 409，版本只增加一次。构建新代次时旧代可读。撤权后拒读、两个产物删除、两流 PEL 为零。未使用生成模型或用户正文。测试通过生产服务逐步驱动，定时调度另测。
- 真实缓存跨两个实例同版本两次读取仅执行一次聚合 SQL，独立 redis-cli 迟到写旧键未污染当前值。移除当前键后累计 2 次，关闭缓存后 3 次，暂停缓存实例触发回源，权限门禁不变。aof16.log 单独启用 TCM_Q1_REDIS_TESTS=1 运行 python -m unittest discover -s scripts/tests -p test_qa_redis_infrastructure.py，4 项通过，含独立 Redis 重启恢复。最终包装器报告主库指纹一致、清理成功，复查运行标签无剩余容器。
- 结论为 Q1 十二项任务分轮验收完成。测试未覆盖每个实际网络时间点，也未执行全站浏览器回归。后续进入 Q2 检索与方剂文本候选，问答仍未开放。

## 复现命令

在仓库根目录执行，真实模型命令需要本次环境及授权。自动回归未设置真实开关时，条件跳过项与专项分列。

```powershell
./scripts/test-changed.ps1 -PlanOnly
$python = 'runtime/qa-q0/verified/Scripts/python.exe'
& $python scripts/run_q1_pipeline.py
& $python scripts/run_q1_pipeline.py --real-model
./scripts/test-qa-isolated.ps1 -Changed -Python (Resolve-Path $python).Path
./scripts/test-qa-isolated.ps1 -TestPattern (Get-Content runtime/q1-final/business-pattern.txt -Raw).Trim()
& $python scripts/run_q1_dispatch_acceptance.py --test-pattern 'cn.tcm.platform.qa.IndexDispatchIntegrationTest,cn.tcm.platform.qa.IndexStreamsIntegrationTest,cn.tcm.platform.qa.IndexRedisConnectionsIntegrationTest,cn.tcm.platform.qa.IndexSummaryCacheIntegrationTest,cn.tcm.platform.qa.IndexCommitIntegrationTest,cn.tcm.platform.qa.IndexGenerationIntegrationTest,cn.tcm.platform.qa.IndexJobLeaseIntegrationTest,cn.tcm.platform.qa.IndexInternalApiIntegrationTest,cn.tcm.platform.qa.IndexJobsAdminIntegrationTest,cn.tcm.platform.qa.IndexInvalidationIntegrationTest,cn.tcm.platform.qa.IndexPublicationIntegrationTest,cn.tcm.platform.qa.IndexSnapshotIntegrationTest,cn.tcm.platform.qa.IndexLegacyJobsIntegrationTest'
```

前端目录执行 npm run test -- src/modules/knowledge/JobsView.test.ts。启动本地 Vite 后，指定 E2E_BASE_URL，再执行 npx playwright test e2e/q1-jobs.spec.ts。没有启动全量 E2E。

## 验收矩阵

本表区分本轮实测和早期分批证据。未覆盖的场景不能从一次真实链路推断通过。

| 项 | 结果与证据边界 |
| --- | --- |
| B01 | 第二批迁移记录和真实链路隔离空库迁至 V36。旧版升级由专门迁移测试负责 |
| B02 | 发布和回滚见第三批，真实链路复核已发布知识事件及双路意图 |
| B03 | 第三批旧任务规范化和同版本恢复记录 |
| B04 | 第四批租约与调度记录，本轮验证重复领取及 900 秒硬截止 |
| B05 | 向量真实存储、批次回读、篡改与错误根拒绝，见 real.log 和 commit.log |
| B06 | 双库同快照及空事实链路通过，带事实图谱与向量分别专项测试 |
| B07 | 两个真实存储均在 B 封存后恢复旧进程，清理 A 后 B 读回正常。SQL 独立验证拒绝旧回调及丢响应重交 |
| B08 | 领取、写入授权、封存授权、提交及激活后分层验证。外部调用期间的失效通过在返回后提交前撤权模拟，另有作者禁用和关系反向失效专项 |
| B09 | 真实撤权后删除、重复删除、部分重试与人工调时触发跨日重扫通过 |
| B10 | 真实双管理员竞争及旧代可读通过。目录变化、配置不兼容、混快照及已删除指针拒绝另由隔离测试覆盖 |
| B11 | 第四批内部双认证及本轮只读复核、管理权限和重试分层验证 |
| B12 | full16 独立审核发布至真实双库、模型、读回和清理通过，早期异常单独保留 |
| B13 | 任务页单测与两种屏宽通过，真实账号审核界面未在浏览器重复操作 |
| B14 | 文档与交接见本记录，差异审查使用第五批 accepted-inputs.json 为基准 |
| B15 | 第二、四批事务投递证据及本轮真实 XADD 和消费 |
| B16 | 第四批 PEL、毒消息、租约恢复证据，本轮补验取消任务的确认路径 |
| B17 | 真实队列丢失、组重建、OOM、缓存淘汰及 PEL 裁剪保护通过。丢失窗口以移除隔离流模拟 |
| B18 | full16 实测 SQL 从两次减至一次，跨进程旧键回填、TTL、DEL 故障与离线回源通过 |
| B19 | 独立缓存、队列实例及运行标识，历史 ACL 和阻塞连接专项见第一、四批 |
| B20 | full16 同一链路暂停与恢复队列、缓存开关与故障、清理及隔离复核通过 |

镜像固定为 infra/compose.infra.yml 对应摘要，见 scripts/run_q1_pipeline.py 的 NEO、CHROMA、REDIS。Git 可见文件及依赖锁 SHA256 见 runtime/q1-final/accepted-inputs.json。按 12 月 16 日授权合入 main，提交号以 Git 记录为准。
