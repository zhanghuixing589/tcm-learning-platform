# Q3 会话与流式生成执行记录

## 边界与基线

用户授权按计划完成 Q3。main / 3b26d5c5，保留开始前全部 Q2 未提交改动；不提交推送。Q4 用户页面、反馈与保存不在本包。

## 实施顺序与验收

1. 受控上下文：Unicode 码点预算，保留本轮问题，按完整轮次裁剪历史；证据与对话分区，证据视作不可信数据；只给模型本轮引用键。
2. 内部真实 SSE 适配：固定模型/模板，限制输入、输出、并发及总时长；校验上游事件、引用白名单与用量；缺配置、超时、限流、异常截断均独立失败，不自动重试。
3. Java 本人会话与消息：权限/归属、会话锁、同键同载荷返回原结果/异载荷冲突、单会话单活运行；只追加必要迁移，兼容旧行。
4. Java 生成编排：调用 Q2，生成前/输出期间/提交前重新验证证据；无证据拒答且不调用模型；保存命中、精确引用、模型与用量。
5. SSE 与生命周期：独立终态、取消/断线/超时、旧回写 CAS、防止重连重复生成、进程退出后的过期运行恢复；不让网络调用占用数据库事务。
6. 增量计划、安全及共享发布链回归、合成真实模型小样、差异审查、同步契约/模块/状态。

## 状态

第一批原始记录见下文，续作结果见文末。

## 第一批实际改动与验证

- 新增 QaSessions 内部服务：本人会话列表/历史、归档、会话行锁、同键同载荷返回原消息对、异载荷冲突、单会话活消息限制、停用账号拒绝。未开放 Controller，未调用生成；不把 GENERATING 消息创建能力作为完整运行状态机。
- 新增 generation_stream 内部适配器：问题4000码点、最近完整轮次8000码点、证据16000码点/最多10条、输出16000码点；上游最大2048 token、读超时15秒、总时限90秒（每个分块检查）、响应1MiB和行缓冲64KiB限制。固定模型，无自动重试。正常 finish_reason 与 [DONE]、引用白名单、非负整数用量校验。未安装内部 HTTP 路由、全局并发准入或 Java 客户端。
- 模型 delta 为暂态文本；只有 done 才通过引用白名单检查。未来 Java 不得将暂态内容当成最终回答或有效引用。
- 全 AI：`ai-service/.venv/Scripts/python.exe -m pytest tests -q`，169通过/12条件跳过，其中新组件22项通过。使用 httpx MockTransport 合成上游，未调用真实模型。日志 runtime/q3-ai.log。
- Java 首轮 `./scripts/test-qa-isolated.ps1 -TestPattern QaSessionsIntegrationTest`：4通过/0跳过，runtime/q3-sessions.log。最终加强另一名有 qa:ask 权限的用户对历史/提交/归档的越权测试后另跑 runtime/q3-sessions-final.log，不混用首轮源码。
- `./scripts/test-changed.ps1 -PlanOnly` 已预览，包含开始前 Q2/文档等改动，保守选择全层。此次新增生产代码只有未接公开入口的服务/适配器，未改原有消费者、身份链、迁移或前端；执行专项及完整 AI/工作流，不声称执行了全计划。前端与全后端回归、真实模型、浏览器、并发多连接与故障恢复尚未验收。
- 工作流107断言通过，runtime/q3-workflow.log；测试策略共享链纳入 QaSessionsIntegrationTest，模块索引与本记录同步。差异自审包含新增未跟踪文件，`git diff --check` 通过。

## 下一条动作

继续任务3—5：运行账本/租约和幂等状态、生成前及流式期间资格重验、命中/引用快照、Java/Python HTTP接口、取消/断线/过期恢复与重连协议。接通前不开放问答。无需重复请求 Q3 开发授权。

## 最终核对

- 最终 Java 源码专项4通过/0跳过；runtime/q3-sessions-final.log，隔离报告 runtime/qa-q0/qa_q0_2ce951a3896049eebdf3904c5e5be622-isolation.json 确认主库指纹不变、自有库及账号清理成功。V1迁移一度耗时较长（只读连接状态曾为 rename result table），随后自行继续并完成全部36迁移；没有修改历史迁移或重试原命令，不能仅凭该状态断言根因。
- 自审修正固定1KiB读取聚合造成的小事件转发延迟，改为按实际收到的数据块处理。最终完整 AI 在 runtime/q3-ai-final.log，再次169通过/12条件跳过。旧结果不累计。
- Q3 仍执行中：本批仅完成内部基础组件，剩余清单按上文继续，无新增开发审批前置。没有公开路由或前端变化，未改迁移、重启主站、调用真实模型或提交推送。

## 第二批实现与验收（2026-12-16）

- 新增 QaController、QaGeneration、GenerationClient、generation_api.py 及前端 sessions.ts，更新 QaSessions、generation_stream、能力声明和内部鉴权。见 [D49](../../../DECISIONS.md) 和[契约](../../../contracts/qa-generation.md)。增加 QaGenerationIntegrationTest、QaHttpIntegrationTest、test_generation_api.py 和 sessions.test.ts。V1—V36 未改。
- 提交在会话锁内创建运行。READ COMMITTED 避免锁等待前形成的旧快照影响幂等查询。运行以 qa_runs 唯一助手关联和 JSON 阶段一次领取。短事务保存命中、核验提交与引用。无证据不调用生成。停止、失败、超时和迟到写入按 RUNNING 条件处理。
- 首轮 runtime/q3-run.log 的 Java 隔离用例 38 项全部通过，含真实模型生成 1 项、检索、严格来源资格及身份。隔离库标识 ccc55eb8b440431480d9ddeeb3cc1b64，报告主库指纹一致、清理成功。真实输入只有夹具中的合成问题和原文。该轮未包含后加入的并发 HTTP 测试和最终提交依赖锁。
- 完整 AI 用 ai-service/.venv/Scripts/python.exe -m pytest ai-service/tests -q，最终 171 通过、12 条件跳过，runtime/q3-py2.log。工作流首次因旧断言要求流式未实现而失败，改为检查 Q4 未开放与三项套件选择，最终 110 断言通过，runtime/q3-workflow2.log。前端问答专项 5 项通过，生产构建含 vue-tsc 通过，runtime/q3-ui.log、q3-build.log。

### 最终结果

- 第二轮 Java 85 项全部通过，无跳过。运行 runtime/q3-final.py 临时启动独立端口的当前 Python 服务，仅导入本地模型配置，使用临时内部令牌。按 docs/workflow/README.md 的环境运行 `./scripts/test-qa-isolated.ps1 -TestPattern 'Qa*IntegrationTest,RetrievalIntegrationTest,FormulaRecognitionIntegrationTest,IndexInvalidationIntegrationTest,IndexPublicationIntegrationTest,IndexCommitIntegrationTest,KnowledgeWorkflowIntegrationTest,IdentityIntegrationTest,SourceWorkflowIntegrationTest'`。日志 runtime/q3-java-final.log，报告 runtime/qa-q0/qa_q0_836cf33d94694c35ac20d2ca637b7f6f-isolation.json 退出 0、主库指纹一致、专属库和账号已清理。首轮 38 项有重叠，不相加。
- QaGeneration 的 9 项包含真实模型合成小样、空候选拒答、引用白名单、提交前撤权和输出中撤权、停止后迟到回写、断线及过期恢复、超时。QaHttp 用两条独立连接并发提交同一键，验证仅一对消息，再经 MockMvc 验证未登录、跨账号、无效请求、拒答事件和重复领取冲突。没有用真实账号或私人资料。真实模型只验证小样完成和引用关联，未评估医学准确率。
- `npm.cmd --prefix frontend test -- --maxWorkers=2 --minWorkers=1` 共 77 文件 350 项通过（runtime/q3-front-full.log）。Edge 用 runtime/q3-browser.cjs 加载实际客户端与本地合成流，收到首段时服务端尚未结束，主动取消后未收到后续终态。日志 runtime/q3-browser.log。未执行 Q4 页面或全站 E2E。
- 预览 runtime/q3-accepted-plan.log 包含工作区 Q2 和契约、公共配置路径，选择全层。完整前端、构建、AI、工作流及上述 Java 受影响链分开执行。Java 未跑全仓，未修改身份实现、DDL、社区和 Redis，验证覆盖身份、来源、知识、发布、索引资格和问答消费者。未执行进程强杀或网络故障注入，过期回收以调整隔离运行时间验证，断线以写出异常及浏览器取消验证。代码清单 runtime/q3-inputs.json 核对一致，git diff --check 通过。
- Q3 服务交付完成。保留已有 Q2 改动，未重启主站、迁移主库、暂存、提交或推送。下一阶段 Q4 用户页面、反馈与保存。
