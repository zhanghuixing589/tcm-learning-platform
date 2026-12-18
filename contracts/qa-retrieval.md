# Q2 检索与方剂学习接口

> Q4 在 matched 和 missing 的每项中新增 canRead。只有开放阅读的固定阅读版才提供全文跳转。

2026-12-16。浏览器只能调用 Java，内部检索凭据和存储键不进入前端。两个方剂请求都采用 POST JSON、统一 ApiResponse 响应、登录身份及 qa:ask 权限。无状态且无业务写入，同一输入在数据未变时可重试。ID 一律使用正十进制字符串，位置是从 0 开始的整数。

## POST /api/v1/qa/formulas/parse

请求示例

```json
{"text":"甲草10克、乙草，甲别名"}
```

text 限 1—4000 码点。以中英文逗号、分号、顿号、句号、空白和换行分隔，支持药名后带数字、小数或中文数字与常见单位。拆分后的药材项最多 100 个。匹配当前正式版本的规范名或别名，按 NFKC 和小写归一，保留识别出的剂量字串，不换算剂量。只用有可展示原文且获 RAG 授权的药材，无法拆分的连写、未识别标记等保留为 UNKNOWN，需修改文本后重新解析。

data 包含 fingerprint 和 items。每项有 position、name、dose（可空）、state、options。状态为 UNKNOWN、UNIQUE 或 AMBIGUOUS。options 中的药材给出 resourceId、revisionId、name。服务不会默认选择重名候选。fingerprint 是解析结果的 SHA-256 版本指纹，不是授权凭据。

## POST /api/v1/qa/formulas/match

请求字段为原 text、parse 返回的 fingerprint、按原顺序逐项选择的 revisionIds。重复输入也要确认。Java 重新解析并验证每一项所属版本，不能直接传名称、资源 ID 或客户端评分替代。前端调用见 frontend/src/modules/qa/formulas.ts。

data 返回 algorithm=JACCARD_V1、items、candidates、notice。只比较有交集的当前正式方剂。任一组成药材已换版、停用或当前依据不合格时排除整方。每个候选包括 resourceId、revisionId、name、score、matched、missing、extra、explanation。matched 和 missing 包含 herb、role、doseText、evidence。extra 是仅由用户输入的药材。evidence 固定 resourceId、revisionId、evidenceId、documentId、parseRunId、readingEditionId、segmentId（可空）、locator、quoteText、quoteHash、titleSnapshot 和 sourceLockVersion。locator 沿用阅读版 v2 定位。

按药材资源 ID 去重。得分为交集数除以并集数，按得分降序、命中数降序、方剂资源 ID 升序取前 50，不设分页。剂量不参与排序，无交集返回空数组。说明只解释版本中有依据的组成，不能推导诊断概率、疗效或处方建议。

错误包括 400 参数格式、数量或长度错误，401 未登录，403 无权限，409 解析已变化、未知项或选择不在当前候选中。冲突后需重新解析并由用户确认。

## 内部检索

Java 的 RetrievalService.retrieve(actor, question, topK) 供 Q3 调用，需 qa:ask，问题限 1—4000 码点、topK 为 1—50。没有开放浏览器直连模型的通道。正式名称和别名以字面包含检索，长名称优先。按首个合格名称选择图谱模板，方剂走组成，普通名称精确匹配走名称查询，其余关联问题走受控关系。结构化证据由 Java 构造，无可用代次时仍须通过严格资格。

POST /internal/v1/retrieve 使用 X-Internal-Token，正文上限 2 MiB，沿用 [Q0 请求和结果](qa-internal.md)并在传输时附加 bindings 数组。每项只有 artifactId 和 storageKey，上限 4096，同一批 ID 和存储键均不可重复。空或缺少绑定不查外部库。每一路独立调用，按当前 SQL 清单分批，取最多 min(3 × topK, 50) 个候选。绑定分批时每批向量查询独立调用嵌入服务。配置不符返回 409，请求格式错误 400，内部身份错误 401，依赖或物理范围校验失败 503。没有外部写入。

VECTOR 查询 Q1 集合的显式嵌入，只读 VECTOR 数据，cosine_distance 越小越近。GRAPH 只执行 NAME_LOOKUP、FORMULA_INGREDIENTS、RELATED_KNOWLEDGE 三个参数模板。图谱 hit.text 是规范名或快照 factKey，向量 hit.text 是块文本，均不得直接当作引文。Java 回查当前代次、双指针、固定快照、事实、原文哈希、版本和授权，仅从 SQL 重建 evidence 和 context。远端 STRUCTURED 命中一律丢弃。

按 revisionId 和 evidenceId 合并，保留各通道首次命中的信号。score 为各通道 1/(60+rank) 之和，原始距离独立记录，没有概率意义。结果含 generation、configHash、unavailable 和 candidates。个别通道失败时保留通过校验的其余通道，代次或目录变化返回冲突。无证据返回空候选，生成前须由 Q3 再次核验。当前不创建会话、消息或历史快照。
