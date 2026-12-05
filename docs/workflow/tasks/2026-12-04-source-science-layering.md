# science/source 分层整理（2026-12-04）

用户要求先整理这两个模块，验证后再进入既定角色权限计划 P6。沿用已确认的四层职责，保留开始前 P0—P5 的未提交修改，不重写角色设计或实施计划。

## 范围与验收

- `api`：三个来源 Controller 和 ScienceController；接口中原有的来源文件查询收回 SourceReader。
- `application`：投稿、权限、审核、发布、争议、来源版权、阅读及任务事务编排。
- `domain`：纯科普风险规则；来源大小限制值、处理租约/分段值与租约检查端口、字节摘要。
- `infrastructure`：科普查询仓储与公开可见性 SQL；来源对象存储、文件/归档/元数据校验、处理适配、阅读产物持久化、调度、配置及显式存储迁移 CLI。
- 保持 URL/JSON/错误、权限判定顺序、事务边界、SQL 与锁、租约时间、风险规则版本/词表、表和历史 ID 不变。不新增数据库迁移或修改账户/来源用途。
- 不批量把包内字段/方法改成 public。SourceAccess 的 JDBC 仍限应用包；阅读持久化适配使用既有 ContentSupport，不反向依赖 SourceAccess。解析器通过 ProcessingLeaseGuard 获取租约判定。
- 这次整理不宣称完成完整 DDD：既有应用服务 SQL、ScienceRepository 的授权查询与视图组装仍有耦合；进一步拆分不夹带在权限切换中。

## 验证与进度

- [x] 核对 Git 状态、P5 实际进度、相关代码和调用者；保存整理前源码快照到 ignored `runtime/source-science-layering/before.json`。
- [x] 运行 `scripts/test-changed.ps1 -PlanOnly`；既有未提交权限/迁移/契约使完整计划覆盖 backend/frontend/ai/workflow，无 missingCoverage。
- [x] 移动文件、拆出纯规则/值与适配边界，更新 Java 调用者和存储迁移 CLI。
- [x] JDK 17 干净编译、选中回归、必要真实浏览器链。
- [x] 审查本次相对快照差异、同步索引/模块/测试选择、检查旧路径和领域依赖。
- [x] 整理完成后进入 P6；真实人员职责/来源用途等未核实输入仍受原计划约束。

首次直接 Maven 调用继承终端 JDK 8，无法解析既有 Java 17 语法；已确认 `mvn -version`，后续显式使用 `D:/develop/Java/jdk-17`。首次 JDK 17 编译定位到 KnowledgeService 内联摘要类全名未更新，修正为 domain.SourceHash；不改无关 Java 语法。失败日志均保留在上述 runtime 目录。

后续测试编译暴露包内测试边界：SourceProcessingIntegrationTest/SourceValidationV2Test 移到 application；归档预算用例拆到 infrastructure/SourceArchiveTest，没有为测试公开 SourceAccess 的 JDBC、insert 或 require。`unit-fixed.log`：ScienceReaderTest 2 项、ScienceRiskRulesTest 3 项、SourceArchiveTest 1 项，共 6 项通过（Maven 33.110 秒）。独立 workflow 66 断言通过；浏览器 5 文件显式 TypeScript 检查通过，Playwright 可列出来源阅读/科普基础/流程 4 项，尚不等于浏览器运行通过。

`structure-audit.json`：687 处生产 SQL 字面量逐项计数与整理前一致，两个模块根 Java 文件 0、领域禁止依赖 0、接口 SQL 0、旧 Java 全名 0、包/路径不匹配 0。本次 diff 单独保存在 ignored task-diff.patch，与 P0—P5 差异分开审查。P0 的 891 个账号角色/状态、44 条来源已记录字段只读差异 0（preservation-during.json），不扩大为全部历史数据保证。

来源阅读浏览器夹具此前仅授旧 REVIEWER，已改为严格校验本轮新账号的合成管理员引导，再经管理 API 授 CONTRIBUTOR/PROFESSIONAL_REVIEWER、创建独立合成领域及 SOURCE_ADMISSION/KNOWLEDGE_REVIEW 范围，正式领取前确认专业主题。未改既有账号或关闭门禁。E2E_EVIDENCE_ROOT 可将本轮截图输出到独立目录，保留旧阶段证据。

完整回归证据 `runtime/workflow/20261204-103750-331-c0f25ce1`，仍在执行。已发现 CommunityMigrationTest.populatedV6UpgradePreservesIdentityBodyStatusAndLegacySources 与 RolePermissionMigrationTest.upgradesV18KeepHistoricalDecisionsAndRequirePreReviewForPendingSources 的隔离库表重命名错误 1025；MySQL server.log 同时间记录 Windows/InnoDB OS 32 文件共享冲突。具体占用者未确认，不归咎于某个系统软件，不改历史迁移或系统/MySQL配置。失败社区 schema 已被本用例清理（information_schema 数量 0）；完整运行后再核对其余失败范围，最多补测受影响的新隔离库用例，不原样重跑全量。

## 最终交付与失败处理

上述完整运行最终 39 类 282 项：233 通过、45 失败、4 错误。除两个隔离迁移外，其余 47 项均在真实上传/对象存储处失败；查明 Docker Desktop 未运行、MinIO 19000 无监听，属于漏检前置依赖。本次未修改存储实现来绕过失败。启动既有 Docker Desktop，再由 `python scripts/dev_minio.py start` 复用原卷和凭据恢复私有存储及转换器；未打印/重置凭据。

两个失败隔离 schema 均确认已清理。环境恢复后串行 Maven 补测：两个失败迁移方法，以及 ScienceConcurrency/NotificationRollback/Publication/Resource/Review/Safety、SourceObjectStore/Reading/Workflow 共 53 项全部通过（7分39秒，backend-followup.log）。原 282 项失败结果及全套 XML/TXT 留存 full-surefire；只合并这些分次证据，不宣称首轮全量通过。

前端 `npm run test -- --maxWorkers=2`：65 文件 301 项通过（146.36秒），vue-tsc/Vite 成功（Vite 33.16秒）；AI `pytest tests -q`：62 通过、10 跳过（40.84秒），1 项既有 Starlette 弃用警告；workflow 66 断言通过。`mvn -DskipTests package` 成功（11.036秒），245 个 class 与 JAR 逐字节一致，旧根包 class 0，JAR SHA256 见 jar-verification.json。

服务按 dev.ps1 恢复 5177/8085/8004 并通过 readiness。首次 Edge 4 项中科普基础与完整发布/下架复核 2 项通过，来源 2 项因新夹具误用 SOURCE_REVIEW 而返回 400；核对实际契约后仅修正为 SOURCE_ADMISSION。补跑 `source-reading.spec.ts` 2 项全部通过（1.1分钟），覆盖真实 DOCX/TXT/混合 PDF、版本阅读/预览下载、精确摘录、六类知识表单与独立提案。没有提供真实二进制 DOC 文件，不将该可选验收计为通过。

桌面科普阅读和 390px 知识整理截图已查看，内容已加载、布局无新增横向溢出；源码/SQL/路径/文档链接与 git diff --check 通过。最终 P0 的 891 个原账号角色/状态及 44 条来源记录字段差异仍为 0。没有提交推送；本次任务结束后继续既定 P6，尚未修改实际历史角色或来源用途。
