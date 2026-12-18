# Q3 私有问答

以下相对路径均在 /api/v1/qa 下。Bearer 身份、有效账号和 qa:ask 必需。他人或归档对象 404，输入错误 400，状态冲突 409。ID 使用字符串，时间使用 UTC。

- POST /sessions {title} 返回 {id}，GET /sessions 返回最近 100 个会话。POST /sessions/{id}/archive 归档无活跃生成的会话。
- POST /sessions/{id}/messages {question} 携带 Idempotency-Key（小写 UUID），返回 userMessageId、assistantMessageId、status。同会话同键同正文复用，异文冲突，重试使用新键。GET 同路径读取历史。
- GET /messages/{id}/stream 首次连接领取助手消息，重复领取冲突。SSE 每连接从 1 编号，id 与 JSON eventId 一致。meta 后跟暂态 delta、已提交的 citation，最终 done 或 error。断流丢弃暂态正文，GET /messages/{id} 查询持久化结果与可用引用。POST /messages/{id}/stop 幂等停止。
- 复用 V1/V34，qa_runs.retrieval_config 保存阶段及检索参数。提交后 180 秒硬期限，未连接或进程中断也会到期。单次领取，无自动重放。失败与停止不保存部分正文。
- 内部 POST /internal/v1/generate-stream 需 X-Internal-Token。JSON 为 runId、promptVersion=q3-v1、question、history（user/assistant 对）、evidence（按顺序的 key=C1… 和 text）。单行 data JSON 含 runId 和 event，delta 带 text，done 带 model 和 usage，error 只带分类 code。

## 生命周期与证据

历史按消息 ID 倒序取最近 1000 条。提交的 question 为 1—4000 码点，title 最长 160 个 Java 字符。会话锁内创建 USER、GENERATING 助手消息和 RUNNING 记录。并发领取通过 WAITING → CLAIMED 条件更新裁决。开始生成后保留检索代次、配置摘要、排序信号、降级通道和命中快照。运行阶段以 status 为准。

- 每个 Java 实例和每个 Python 进程各允许 5 个并发生成。超出时返回 GENERATION_BUSY。Java 连接超时 5 秒，读取超时 25 秒。Python 上游读取超时 15 秒，按分块检查 90 秒限制。定时任务启用时每 15 秒回收超过 180 秒的运行。
- 检索前五条，单条上下文最多 8000 码点，总计 16000。最近 20 轮中仅传同会话、成功且证据仍符合条件的完整问答对，合计最多 8000 码点。当前问题与本轮证据单独发送。模型只看到引用键和文本。无合格依据时 REFUSED / NO_EVIDENCE，不请求生成。
- 每段输出前重新检查权限、当前证据与索引资格。最终事务再次检查并按运行状态条件提交。仅 COMPLETED / SUCCEEDED 写入回答和引用，引用由 Java 按本次 run 的排名绑定。历史引用会重验，失效时隐藏引用，保留原回答。首段时延、总时延按运行创建时间计算，缺少用量或价格时留空。
- 主动停止和已检测的断线为 STOPPED，分别记录 USER_STOP、DISCONNECTED。检测依赖下一次写入，已提交的结果不会被迟到的断线覆盖。撤权 EVIDENCE_REVOKED、超时 UPSTREAM_TIMEOUT / RUN_TIMEOUT、限流 UPSTREAM_RATE_LIMITED 和无效引用进入 FAILED。终态互斥，新键重新提问保留原记录。

## 消费方式

前端 src/modules/qa/sessions.ts 使用 fetch 和 AbortSignal。每帧 JSON 为 {eventId,data}。meta 给出 messageId、runId，delta 给出 text。citation 给出 key、resourceId、revisionId、evidenceId、documentId、editionId、locator、title 和 quote。done（含停止和拒答）与 error 的 data 同消息详情 {id,status,body,errorCode,citations}。收到终态后以持久化正文替换临时内容。GET 详情需使用助手消息 ID。[Q4 页面与字段扩展](qa-learning.md)已接入。
