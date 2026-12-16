# Q1第一批：Redis基础设施与项目接入

2026-12-11。用户授权按“基础设施→连接/隔离/降级→后续outbox/索引”顺序开始第一批，要求增量测试、验收和文档，不提交推送。本批只接Redis基础和客户端，不实现V35、outbox relay/消费者、业务缓存、索引worker或代次管理API。

## 基线与实现

codex/q0-foundation / 72b43466，全部Q0和Q1设计未提交改动保留。实际新增：

- Redis7.4.9官方linux/amd64镜像固定sha256:b1addbe72465a718643cff9e60a58e6df1841e29d6d7d60c9a85d8d72f08d1a7；compose qa-redis profile两个服务归tcm-learning-platform项目。cache回环16379/64MiB/allkeys-lru/无持久化，streams回环16380/128MiB/noeviction/AOF everysec/独立卷。原MinIO/Q0检索容器和卷不改变。
- dev_redis.py start/status/stop仅管理两个明确服务，生成或复用ignored runtime/index-redis.env及哈希ACL；默认用户关闭、app账号仅namespace内命令，probe账号只诊断，不导入Java。无密码命令行参数，不输出凭据，不执行down/删共享卷。
- Boot3.5.16 BOM管理starter，实际Spring Data Redis3.5.13、Lettuce6.6.0.RELEASE、Netty4.1.135.Final；IndexRedisProperties验证namespace/两端点/凭据/远程TLS并脱敏toString，IndexRedisConfiguration提供三个具名工厂/模板，共享有界Netty资源，BLOCK专属不共享native连接。
- 默认两连接开关关闭，不创建客户端；排除默认Redis/Repository/Reactive和全局Redis健康自动配置。IndexRedisStatus只在显式调用时返回DISABLED/HEALTHY/DEGRADED，不把Redis运输异常混为主站健康，也不声明索引/问答可用。
- 环境白名单仅导入应用连接字段，进程值优先，probe/DB/系统变量不能经Redis文件覆盖。INDEX_REDIS_STREAMS_ENABLED是本批新增的“连接启用”开关，不表示INDEX_JOBS_ENABLED或消费已经实现。

本批不修改SQL迁移，不对主站库应用V34/V35；不重启主站既有JAR。Java接入由新代码真实Redis测试和隔离Spring上下文验收，不能把运行中旧JAR当作已加载新连接层。

## 验收范围与证据

| 编号 | 本批必须验证 | 状态/证据 |
| --- | --- | --- |
| R01 | 镜像/独立进程/内存策略/认证/ACL | 通过。实际7.4.9，两进程run_id不同、64/128MiB与policy/AOF正确、错误Key/FLUSHALL拒绝 |
| R02 | Streams基础命令与AOF重启保留 | 通过。专属UUID项目XADD/组从0消费/XPENDING/XAUTOCLAIM/XACK/XTRIM MINID语法及重启读回；项目/卷精确清理 |
| R03 | Java默认关闭/错误配置/脱敏 | 通过。IndexRedisConfigurationTest最终5项，含精确TLS错误断言；q1-resume-backend-followup.log。初始RED/GREEN保留 |
| R04 | 真实SDK缓存TTL/Streams/ACL/BLOCK连接隔离 | 通过。IndexRedisConnectionsIntegrationTest最终3项，含UUID拒绝写入目标与精确清理；同上补验日志 |
| R05 | Redis不可达时完整应用健康/原权限 | 2026-12-13 RedisApplicationAvailabilityIntegrationTest 2项通过：隔离MySQL、端口1/2不可达，DEGRADED但root/liveness/readiness UP、qa能力false、匿名管理401；日志q1-resume-backend.log |
| R06 | 环境白名单/运行脚本与保守回归 | 通过。workflow82断言、QA工具12项、AI98项（另10条件跳过）、前端342项及类型/构建通过；后端384项分轮覆盖，详见收尾结果 |
| R07 | 数据/输入/敏感值/文档审查 | 通过。两次本轮MySQL包装报告mainUnchanged/cleaned均true；日志中28个自有临时schema无残留，输入hash/凭据/链接/差异审查见review及汇总JSON |

阶段结果：q1-redis-java-red-fixed-command.log的4项ClassNotFound为真实RED；q1-redis-java-green.log初始4项通过；q1-redis-real-java.log配置4＋真实连接3共7项通过。q1-redis-python-real.log最初在本批刚创建的本地Redis验证4项通过；自审后将重启故障测试迁到UUID临时Compose项目，避免将来误重启正常业务Redis。

隔离夹具初次在容器重启后连接旧随机宿主端口导致超时，finally删除错误又遮蔽原失败；日志q1-redis-isolated-python-real.log保留。修复为重启后重新读取实际映射端口、清理不遮蔽首错；同时修复socket.makefile未关闭的ResourceWarning。后续以-W error::ResourceWarning补验，最终证据q1-redis-isolated-python-final.log与real-infra.json。不得把这次夹具失败描述为正式固定端口Redis故障。

完整PlanOnly已预览（q1-first-final-plan.log），经test-qa-isolated.ps1 -Changed执行保守全层计划；TCM_Q1_REDIS_TESTS=1，全部MySQL验收在qa_q0_UUID中，限制context缓存4，主库指纹前后比对。日志q1-first-full-acceptance.log；首轮QA工具12通过、workflow82通过，后端仍运行。后端启动后隔离脚本修复只影响Python工具证据，需单独补新版工具，不重复无变化的后端。

已知边界：B15—B20中的outbox双写恢复、业务重试/ACK、PEL与SQL lease、完整缓存收益等尚未实现，R01—R07只验基础。下一批按Q1计划做协议/执行账本和outbox→Streams，不提前宣称消息消费、RAG索引或问答上线。全部后续动作仍需当轮范围授权，不提交推送。

## 2026-12-13恢复与补验（已完成，以下保留过程）

12月11日完整命令被中断，workflow目录没有result.json，不记为通过。中断前5个后端类52项通过，恢复时核验生产Java/迁移/依赖及这5个测试类输入未变，补跑其余类；中断留下的qa_q0_3fa483e9e15c4a0fadb7928ad1fe7ca5临时库与唯一专用账号，在确认无活连接、无额外授权后精确清理，证据runtime/q1-redis-infrastructure/interrupted-cleanup-20261213.json。未删除手工数据或既有账号。

恢复后PlanOnly再次预览；本地两Redis经start恢复并认证PONG。新版QA工具12项通过、workflow82条断言通过，AI98通过/10条件跳过，前端342项与类型/生产构建通过。分别见runtime/q1-resume-{all-tools,workflow,ai,frontend-tests,frontend-build}.log。独立Redis基础设施用ResourceWarning作为错误补验4项通过（q1-resume-tools.log），只重启自有UUID测试项目。

后端剩余回归通过test-qa-isolated.ps1执行，日志runtime/q1-resume-backend.log；未完成前不标R05/R06通过。自审发现远程TLS单测的短密码先触发了凭据长度校验，已改为有效长度合成密码并断言精确TLS错误；这是测试补强，生产代码未改，须在后端结束后单独补跑配置5项，避免并行Maven覆盖target。

同轮把Java ACL拒绝写入目标改为UUID合成键并在finally精确删除，即使权限出现回归也不会覆盖固定键；该真实连接3项也纳入后端结束后的补验。Python夹具另补XTRIM MINID基础语法检查，q1-resume-all-tools-final.log中12项通过，不能替代后续业务裁剪门禁验收。本地两Redis认证及64/128MiB服务内存上限经只读检查符合配置，见local-status-final.json。

本次CommunityMigrationTest.populatedV6UpgradePreservesIdentityBodyStatusAndLegacySources在旧V1建表时出现SQL1025/errno168；数据库server.log同一时刻（UTC14:39:31，即本地22:39:31）记录MY-012611/Operating system error32与MY-012615，证据支持Windows文件占用，尚未定位占用进程，不能归因于杀毒软件。磁盘剩余约38GB，无空间不足证据；不修改历史V1或业务规则。保留原错误，待当前套件结束释放连接后，在新UUID库定向补验该方法，禁止原样盲目重跑整套。

敏感值自审发现.env.example注释中带入实际模型Key，已仅将示例替换为占位，runtime/qa.env原配置保持不变。随后Git可见943文件扫描无实际本地模型/Redis凭据命中；报告runtime/q1-redis-infrastructure/review-20261213.json只记录路径、计数及输入变化，不记录密钥。

## 2026-12-13最终结果

本批R01—R07按基础设施/连接层边界验收完成。后端补跑命令为`./scripts/test-qa-isolated.ps1 -TestPattern '*,!CommunityArticleIntegrationTest,!CommunityCircleIntegrationTest,!CommunityCircleMigrationTest,!CommunityConcurrencyTest,!CommunityDecisionConcurrencyTest'`，332项331通过/1个环境文件占用错误，失败日志保留。待该进程结束、连接释放后，用新UUID库补验`CommunityMigrationTest#populatedV6UpgradePreservesIdentityBodyStatusAndLegacySources,cn.tcm.platform.qa.IndexRedisConfigurationTest,cn.tcm.platform.qa.IndexRedisConnectionsIntegrationTest`，9项全部通过（迁移1＋配置5＋真实Redis3），日志q1-resume-backend-followup.log。未改历史V1，也未定位文件占用进程；补验通过仅对应新库/当次环境。

保留的52项＋本轮332项，经上述失败方法补验和两组改动测试替换后，384个独立用例分轮覆盖通过，不是一次完整全绿。QA工具12项、workflow82断言、AI98通过/10跳过、前端342项及类型/构建通过。所有真实Redis测试显式TCM_Q1_REDIS_TESTS=1，条件跳过不充当真实验收。补验后仅更新文档和证据，业务输入未再改动。

汇总：runtime/q1-redis-infrastructure/acceptance-summary-20261213.json；最终可执行输入SHA256：acceptance-input-hashes-20261213-final.json。与首轮相比只有.env.example、两组Redis测试、dev_redis.py及其Python测试变化；生产Java/迁移/依赖未变。两个本轮MySQL包装报告分别qa_q0_1b3b79e065a3403ab59565f8a72d51a5-isolation.json与qa_q0_05bac0d57a8a4845a0d64cc1e513dbab-isolation.json，主库前后指纹相同、专用库/用户清理成功；三份执行日志涉及28个自有临时schema，最终无残留。凭据复查零命中、55个本地链接有效、git diff --check通过，暂存区为空，HEAD仍72b43466。

本地Redis两实例保持运行，主站既有JAR未重启，主库未应用V34/V35，未调用模型。Q1计划只勾任务5的依赖和双实例/连接两条（2/66），其余64条、V35、outbox relay、消费者、业务缓存和正式索引worker继续待开发。后续按Q1计划推进契约与执行账本，不以本次基础验收替代B01—B20；未暂存、提交或推送。
