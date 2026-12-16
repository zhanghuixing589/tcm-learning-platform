# Q1第五批：向量投影组件验收

2026-12-15。用户授权第五批并同步文档，不暂存/提交/推送。承接任务7五步；不扩大到任务8图谱、任务9 Java提交/清理协调、任务10激活、任务11缓存或Q2问答。使用session-resume与incremental-test，保留前四批全部工作区修改，HEAD仍72b43466。初始SHA见runtime/q1-batch-five/before.json。

## 实现与边界

- ChromaHttpClient/HttpCollection补get/count/upsert/delete与原子get_or_create；显式嵌入、网络超时、禁环境代理/重定向与1MiB响应上限保持。新VectorProjection按namespace/generation生成集合名；同时核对返回metadata与实际cosine配置，同名异配置拒绝，不采用默认embedding。
- storageKey来自可信Java授权，按其摘要隔离attempt；VECTOR记录和BATCH标记使用不同ID前缀。正文存chunk.text（FACT模板与quoteText分离），metadata存固定上下文/定位ID/原文及chunk摘要、批次摘要和向量校验值，不存token或上游URL。
- 一次只嵌入一条输入，向量长度/数值有限性/float32溢出/返回模型均校验。写入未知先读回；未完成批次只补缺失记录。持久化标记存在即要求原记录完整，缺失/损坏明确失败，不再次收费修补已验证批次；新执行器的重放也复用持久记录。嵌入响应丢失或写前崩溃仍可能再次收费，不宣传提供商调用exactly-once；同一活attempt的串行调用由后续正式worker负责。
- seal接收可信Java固定snapshot生成的完整expected_batches，不能接受HTTP客户端自行声明的清单。逐批核标记/摘要与实际数据，再分页扫描全部VECTOR和BATCH成员；向量页最多16、仅metadata页最多128，缺批/多批/重复或跨artifact键/多余/损坏记录均拒绝。最多8192条、8192批，执行循环检查120秒软期限，单次网络请求仍受Settings超时限制。
- remove只对已授权storageKey的精确scope删除并读回确认，不按resource或整个代次清空。删除A不影响B、旧集合或其他namespace。旧writer晚写的物理残留仍须任务9的SQL门禁/清理协调处理。
- 当前HTTP入口仍返回503 INDEX_EXECUTOR_NOT_INSTALLED，未安装自动Work。VectorProjection是可调用且经真实store验收的组件；正式HTTP编排、SQL VERIFIED/READY、Java摘要提交核验及代次激活待任务8/9以后联动，不能据本批声称生产索引已上线。

## 摘要规则

向量先转为IEEE754 float32，小端字节SHA256存embeddingHash；读回必须有相同维度、有限数值及相同校验值。BatchReceipt.resultDigest为按ID排序的规范数组摘要，每项含id、documentHash、完整metadata及embeddingHash。IndexReceipt.resultDigest为按batchNo排序的{batchNo,batchHash,actualCount,resultDigest}数组摘要，Java后续可从已验证SQL批次回执重建根摘要，不必传输向量。seal仍独立检查全artifact物理集合，不能只累加回执计数。

## 本次证据

| 命令/结果 | 证据 |
|---|---|
| test-changed -PlanOnly 初次/最终预览 | runtime/q1-batch-four/fifth-plan-initial.log；runtime/q1-batch-five/plan-final.log；累计未提交改动仍保守选择全层 |
| 缺模块边界RED，随后组件实现及完整测试 | runtime/q1-batch-five/red.log；vector-first.log。首次写测试命令工作目录重复了ai-service路径，已修正，未将浅边界测试当完整验收 |
| 全量AI 133通过/11条件跳过 | ai-release.log；包含旧parse/process/probe、HTTP上下文/大小限制与v1/v2契约回归；11项跳过不计通过 |
| 固定镜像真实Chroma 22项通过/0跳过 | vector-release.log；脚本run_q1_vector_acceptance.py只创建带runId label的UUID容器/匿名卷、回环随机端口，并校验label后清理；各次chroma-<runId>.json保留镜像/namespace/清理结果 |
| workflow98断言、QA工具21项20通过/1条件跳过 | workflow.log、tools.log；新runner两项守卫测试也单独通过runner-guards.log |

真实store测试使用受控合成1024维向量，不调用百炼嵌入或生成模型，不计B12/B20真实模型闭环。基于既定snapshot和原v2类型接入；没有修改Java/迁移/前端/依赖锁/本地凭据，不迁移主库、不重启主站，不启动其他store。相关输入核验及敏感值检查见accepted-inputs.json和review.json；不重复未变Java/前端大套件，复用第四批分轮证据并明确本轮未执行。Docker版本漂移不用于推导旧验收，当前真实组件以固定image digest和本轮独立实例为准。

任务7五步完成，Q1计划36/66，余30步。本批不代表全部B01—B20完成。下一批从任务8图谱投影/完整事实封存推进，再做任务9双路提交、读门禁与可恢复清理；等待后续批次授权。
