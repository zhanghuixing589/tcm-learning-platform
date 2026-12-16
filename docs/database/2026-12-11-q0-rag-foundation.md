# V34：Q0 RAG基础与精确引用兼容

2026-12-11。实现文件`backend/src/main/resources/db/migration/V34__rag_foundation.sql`。只追加，不修改V1—V33；主站尚未应用，真实验收在独立UUID测试schema进行。

## 新表字段和约束

三表均使用InnoDB、utf8mb4_0900_ai_ci；UTC DATETIME(3)。字符串代次与存储键显式ascii_bin区分大小写。

| 表 | 字段 |
|---|---|
| rag_index_generations | id BIGINT自增PK；generation VARCHAR(64) ASCII非空唯一；config_hash CHAR(64) ASCII非空唯一；config JSON非空；status VARCHAR(16)默认BUILDING；manifest_hash CHAR(64)可空；created_at/updated_at默认当前UTC |
| rag_index_head | id TINYINT PK且只能1；active_generation_id BIGINT可空FK→generations；lock_version INT非空默认0且>=0；updated_at；仅插入空head |
| rag_index_artifacts | id BIGINT自增PK；generation_id/job_id/attempt_id/revision_id BIGINT非空FK→对应事实；channel VARCHAR(16)；status VARCHAR(20)默认STAGING；content_hash CHAR(64)；expected_count INT非空>=0；actual_count INT可空>=0；storage_key VARCHAR(191) ASCII非空唯一；result_digest CHAR(64)/error_code VARCHAR(80)可空；UTC创建/更新时间 |

generation状态CHECK：BUILDING/READY/ACTIVE/RETIRED/FAILED。artifact状态CHECK：STAGING/READY/FAILED/REJECTED/RETIRED/DELETE_PENDING/DELETED；channel仅VECTOR/GRAPH。artifact唯一(attempt_id,channel)，查询索引(generation_id,status,revision_id,channel)。所有外键删除RESTRICT，不物理级联删除事实或审计。

代次是模型/维度/距离/切块/投影配置快照；产物是一次attempt的物理写隔离。active head是唯一活动指针，Q1以乐观版本和资格/租约条件提交。job_id与attempt_id归属、manifest_hash/计数匹配、双路同事实、仅活动代次READY可读等跨表规则必须由Q1事务实现，单列FK不保证这些条件。Q0只提供表与纯规则，未实现worker或CAS。

config不保存密钥、带凭据URL或完整私人正文。配置哈希唯一表示一个不可变配置代次；同配置失败重建复用该代次下的新attempt产物，不伪造新配置哈希。

## 命中与引用增量

qa_retrieval_hits追加artifact_id/evidence_id/document_id/parse_run_id/reading_edition_id，均BIGINT可空；locator JSON和quote_hash CHAR(64)可空。qa_citations追加相同证据身份/锚点字段，artifact沿retrieval_hit追溯，不重复存。

- artifact→rag_index_artifacts；(revision_id,evidence_id)→revision_evidence；document_id→source_documents；(document_id,parse_run_id)→document_parse_runs；(document_id,reading_edition_id)→source_reading_editions；外键自动要求的索引随DDL创建。
- 保留原revision_id/segment_id约束、序号唯一、快照正文等字段。旧记录新列保留NULL，不按最新阅读版猜测旧锚点。
- 新RAG证据允许segment_id=NULL，但必须有固定revision/evidence/阅读版/locator与可重建quoteHash。服务验证命中属于本run、引用对应本轮白名单及各对象一致性；不以“外键存在”代替归属验证。

## 资格与旧版本兼容

RagEligibility是独立严格门禁，不改PublishedKnowledge的遗留公开阅读兼容。require读取全部依据并重建原文；requireRelation同时验证数据库关系、证据属于源版及两端当前正式版本。来源撤权或停用立即阻止新证据，无需等索引删除完成。快照保留固定身份，不能静默切换到新阅读版。

验证范围：空库、V33升级、旧行不变、空head、不合法状态/计数/重复产物/FK反例及阅读锚点。实际命令、通过与环境失败分别记录在Q0执行记录。
