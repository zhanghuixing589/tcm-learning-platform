# Q1 V35执行与运输账本

## 执行接入（2026-12-15）

沿用 V34—V36，无新增迁移。rag_index_batches 以 artifact 和 batch_no 保存核验结果。rag_index_artifacts 的 actual_counts 与 result_digest 必须在本次提交事务内写入。向量 expected_count 为 chunk 数，图谱为唯一知识、父依据和事实节点之和。清理保留历史账本；已删物理范围超过一天可重扫。代次检查使用 check_id、check_catalog_version、check_build_epoch、checked_at 和 check_lease_until。激活有效期 60 秒。sys_audit_logs 记录管理请求摘要和响应，同账号写操作在 sys_users 行上串行去重。技术管理权限不改变资格。


第四批（2026-12-14）：仍复用V35/V36，未追加或改写DDL。IndexJobs在领取短事务内写async_job_attempts的dispatch_version/stream_message_id/consumer_name及独立STAGING artifact/batch；90秒lease受attempt.started_at+900秒硬期限约束。持久重试/到期结束attempt、撤销token、旧STAGING转DELETE_PENDING、推进job.state_version与dispatch_version；SQL提交前不ACK。REMOVE_INDEX claim只使用已冻结cleanup_items，不按resource重新扩查。实现与验证见[第四批记录](../workflow/tasks/2026-12-14-q1-batch-four.md)，不代表任务7—9的正式store/READY提交已实现。

第三批接入（2026-12-14，本批验收完成）：复用V35/V36，不追加或改写DDL，仍139业务表/36迁移。IndexEvents的持久事件锚点是async_jobs独立幂等行（intentVersion=1，等待代次不产生dispatch），不是新表。失效时撤双路指针，明确旧artifact按64项冻结cleanup_items；历史成功/旧快照保留。IndexManifestService/TargetService保存不可变快照、依赖观察状态与唯一计数，代次build_epoch在准备/排除时推进；业务事件推进head/catalog。字段载荷及本批边界见[契约](../../contracts/qa-indexing.md)、[第三批](../workflow/tasks/2026-12-14-q1-batch-three.md)。

2026-12-13第二批实施。V35只追加；V1—V34原文件和旧行保留。config_hash唯一改普通索引允许同配置重建代次，不初始化ACTIVE，不推断旧artifact的snapshot。时间为UTC DATETIME(3)。

| 表 | 新列及约束 |
| --- | --- |
| rag_index_targets | BIGINT id/generation_id/resource_id/revision_id，target_epoch正数，desired_snapshot_id/vector_artifact_id/graph_artifact_id可空FK，state枚举DIRTY/BUILDING/READY/EXCLUDED，last_error VARCHAR80，lock_version非负，created_at/updated_at；generation/resource唯一，READY要求三个指针非空 |
| rag_index_snapshots | id/target_id/target_epoch，content_hash/fact_hash CHAR64，manifest JSON，expected_vector_count/expected_graph_count非负INT，graph_counts JSON，created_at；target/epoch唯一，生成后仓储无UPDATE接口 |
| rag_index_dependencies | id/snapshot_id，kind RESOURCE/OWNER/DOCUMENT，object_id正BIGINT，fixed_revision_id可空FK，revision_key生成列COALESCE(revision,0)，observed_state JSON；snapshot/kind/object/revision_key唯一，kind/object反查索引。多态object归属由服务核验 |
| rag_index_batches | id/artifact_id，batch_no/batch_count正INT且no<=count，batch_hash CHAR64，state PENDING/VERIFIED，actual_count非负可空，result_digest可空，updated_at；artifact/no唯一，VERIFIED要求count/digest |
| rag_index_cleanup_items | id/remove_job_id/artifact_id，status PLANNED/DELETED/ERROR，error_code可空，updated_at；job/artifact唯一。只精确插入，禁止重试扩大集合 |
| rag_index_dispatches | id/job_id唯一FK，namespace ASCII64，dispatch_version正BIGINT，state WAITING/PUBLISHING/SENT/HANDLED，next_publish_at，publish_owner ASCII64/lease_until可空，publish_failures非负INT，last_stream_id ASCII64/published_at/error_code可空，created_at/updated_at；state/next/id索引，PUBLISHING当且仅当owner/lease非空 |
| rag_index_message_failures | id，namespace ASCII64/stream_key ASCII191/message_id ASCII64，payload_hash CHAR64，error_code VARCHAR80，first_seen/last_seen，delivery_observations正BIGINT；namespace/stream/message唯一。无job FK允许隔离未知job消息，不存原正文 |
| async_jobs | state_version非负BIGINT默认0；投递不能增加业务attempt或state_version |
| async_job_attempts | dispatch_version正BIGINT可空，stream_message_id/consumer_name可空，旧行NULL |
| rag_index_artifacts | snapshot_id可空FK，fact_hash/expected_counts/actual_counts可空，旧attempt/channel唯一保留。新建完整产物由后续执行服务强制字段齐全 |
| rag_index_generations | build_epoch正BIGINT默认1，catalog_version非负BIGINT默认0，member_count非负INT默认0，last_error可空；config_hash普通索引 |
| rag_index_head | catalog_version非负BIGINT默认0 |

目标与快照循环FK按先target、snapshot、再追加指针建立；artifact已存在后追加snapshot FK。单列FK不能证明指针属同target/epoch/channel，IndexRepository在事务中核对完整身份，不能只凭FK放行。

第二批outbox仅为明确target/epoch/generation写可靠引用；正式发布/失效联动及旧任务规范化仍按任务3/4后续实现，旧空payload/v1任务不被relay识别。迁移验收须比较所有旧列定义/行集合及旧SQL摘要，保持主库不变，不能只检查表数。

## V36补齐代次检查列（2026-12-14）

逐节核对设计第8节时补齐检查账本；V35已在隔离库执行，因此保持原文件不变，用V36追加：check_state=IDLE/RUNNING/PASSED/FAILED默认IDLE、可空check_id ASCII64唯一、check_catalog_version非负BIGINT、check_build_epoch正BIGINT、check_manifest_hash CHAR64、check_lease_until、check_cursor非负BIGINT、checked_at。RUNNING必须有id/catalog/build/lease；PASSED必须有id/catalog/build/manifest/checked_at且无活check租约。旧行保持IDLE且元数据NULL，不启动检查、不初始化ACTIVE；状态版本/CAS及真实检查执行器仍待后续任务。

完整新库目标为139张业务表、36条迁移，不代表主站库已应用。升级验收比较V1—V34 checksum与全部旧列/行，新增V35/V36分别记录，不重写已执行迁移。
