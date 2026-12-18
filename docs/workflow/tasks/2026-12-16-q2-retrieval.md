# Q2 多路检索和方剂候选

基线 main 3b26d5c5。用户授权完成 Q2、同步文档、仅合成小样真实嵌入。无生成调用，不提交推送。

## 方案

1. 保留 Q0 的 RetrieveRequest 和 RetrievalResult。POST /internal/v1/retrieve 仅接受内部令牌，Java 随请求传递当前双路清单绑定，将既有 Q1 的存储键映射回产物 ID，不改旧投影。Chroma 使用显式向量和余弦距离，Neo4j 固定参数模板。结构化命中由 Java 构造。
2. Java 只读服务按 qa:ask 鉴权，负责名称与别名、问题路由、各路排序和证据去重，拒绝失效来源、错误清单及未知引用。外部异常标记降级，保留独立有效结果。Q3 接会话和正式生成，Q4 接用户界面。
3. POST /api/v1/qa/formulas/parse 和 /match 无状态，需 qa:ask。药材文本与确认项由服务端重新解析复核，ID 用十进制字符串，400 参数错误、409 版本变化或未确认。按用户确认的交并比排序，剂量只保留，显示交集与差集，提供有证据的学习说明。无迁移。
4. 验收覆盖未登录、输入边界、重名、无匹配、权限失效、伪造与跨版本候选、规则评分、固定模板、真实双库与小样向量。日志在 runtime/q2/。

## 分轮证据

- scripts/test-changed.ps1 -PlanOnly 初次及补充预览见 plan.log、plan2.log。D48 记录决策，[接口](../../../contracts/qa-retrieval.md)列出边界。scripts/tests/workflow.Tests.ps1 的 107 条断言通过。
- 首次 python -m pytest ai-service/tests/test_retrieval.py -q 在缺少 graph_query 时失败，见 red.log。补实现后和索引接口共同验证 4 项通过。扩展测试后 ai.log 首轮因测试夹具只设置模型、未提供完整的模拟端点和密钥而无法收集。改为无效域名及测试占位值。ai2.log 中 python -m pytest ai-service/tests -q 有 147 项通过、12 项依赖开关跳过、1 条 TestClient 弃用警告。
- real.log 使用三开关真实链路，命名空间 q1test_122735e44b094a72b7ed603762aad05b、隔离库 qa_q0_6381e557c57a4660b816851af69c1593。独立审核、真实 text-embedding-v4 1024 维、真实双库和 Redis，合成别名问题返回一条依据和三路信号，撤权后为空。JUnit 1 项通过、0 跳过、53.35 秒，Maven 1 分 42 秒，包装器退出 0，主库指纹一致、隔离清理成功。只验证合成名称场景，未用用户正文或调用生成模型。
- stores.log 使用 q1test_9d7326c9098a4144ac275a299ae4705d、合成向量和真实双库。32 项通过、41.62 秒，包括 RELATED_KNOWLEDGE、FORMULA_INGREDIENTS 正反例与原投影隔离场景。镜像摘要见 scripts/run_q1_pipeline.py。
- backend.log 在 qa_q0_76936994b67b45e8ba4ff649a9cd58ba 分轮验证知识发布 12、方剂 6、索引提交 9、严格资格 3，共 30 项通过。另补全角剂量和方剂模板路由，故后续回归仍选中方剂测试。未改身份权限、迁移或共享表。独立迁移 11 类沿用 Q1 的 29 项审核结果，其中两项来自 Linux 补验。对照 Q1 输入清单的 49 个文件，46 个字节相同，V34—V36 的 LF 改为 CRLF，按 LF 归一后 SHA-256 一致。未修改旧迁移。见 migration-audit.json。

- business.log 复核剩余业务与共享依赖，隔离库 qa_q0_93aff18a74cf46dcb3699b056fa1d881，耗时 14 分 57 秒。423 项中 406 项通过，17 项条件跳过，零断言失败或 JUnit 错误。含本轮新增检索测试 5 项和复跑的方剂 6 项，不能与首轮简单相加。1 项真实流水线已由 real.log 独立验证，另 16 项 Redis 专项未开独立开关，本轮未改 Redis 实现。CommunityConcurrencyTest 期间记录一次 CannotAcquireLockException，该类 16 项通过，未据此认定社区不存在锁竞争，也未改动社区逻辑。两轮后端和真实链路的隔离报告均为主库指纹一致、清理成功、退出 0。
- front.log 中 76 个文件 347 项通过，build.log 中 vue-tsc 与 Vite 成功。仅增加调用类型与封装，不改界面或路由，未执行浏览器 E2E。合成数据只验证功能、授权和查询路径，尚不能报告真实问答效果、召回率或方剂准确率。
- 检查 git diff --check、改动文件中的运行时凭据字面值和相对链接，输入摘要保存在 runtime/q2/accepted-inputs.json，差异清单见 review.json。没有修改数据迁移，未暂存、提交或推送。

## 复现命令

在仓库根目录使用 JDK 17、已配置的隔离 MySQL 和 PowerShell 7。business.txt 是本轮已记录的排除清单，复现时也可运行完整隔离计划。收费的真实模型命令只在获授权后单独执行。

```powershell
$python = 'runtime/qa-q0/verified/Scripts/python.exe'
./scripts/test-changed.ps1 -PlanOnly
pwsh -NoProfile -File scripts/tests/workflow.Tests.ps1
& $python -m pytest ai-service/tests -q
& $python scripts/run_q1_pipeline.py
./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.FormulaRecognitionIntegrationTest,cn.tcm.platform.qa.IndexCommitIntegrationTest,cn.tcm.platform.RagEligibilityIntegrationTest,cn.tcm.platform.KnowledgeWorkflowIntegrationTest'
./scripts/test-qa-isolated.ps1 -TestPattern (Get-Content runtime/q2/business.txt -Raw).Trim()
Push-Location frontend
npm.cmd run test -- --maxWorkers=1 --minWorkers=1
npm.cmd run build
Pop-Location
```

授权小样命令为 `& $python scripts/run_q1_pipeline.py --real-model`。测试用独立命名空间与匿名卷。单个问题在结构化、VECTOR、GRAPH 三路各命中一次，按 revisionId 与 evidenceId 合并。Q2 完成后进入 Q3 会话、上下文、生成前复核、拒答和流式输出，不提前开放用户问答。
