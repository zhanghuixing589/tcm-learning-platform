# 独立科普资源基础契约（P3）

## 2026-12-18 个人续读

- GET `/api/v1/science/reading-history?limit=20`，需登录，limit 为 1–50 的整数。成功 data 是数组。只取本人保存的、当前仍公开可读且处理产物与阅读版本一致的记录。按最后保存时间、修订 ID 降序排列。字段为字符串 id（科普资源）、revisionId、title，可空 unitTitle，整数 unitNo，可空 UTC 时间 updatedAt。空列表返回 []。未登录 401，参数无效 400。无 userId 入参。打开时阅读接口再次鉴权。
- 既有 reading-progress PUT 传 editionId、unitId、readingMode、fontSize 和 expectedVersion。结构化正文传 blockId 与 Unicode 码点 offset，原件预览按单元和页码恢复。偏移越界 400，旧版本 409。新记录初始 lockVersion 为 1，读取后按实际版本更新，旧记录版本保持。V37 新增可空 updated_at 与个人时间索引，旧进度没有可靠时间，保留空值排在新记录后。保存时间由服务端决定。

以下记载P3交付边界。P4扩展及当前访问规则以[科普审核发布契约](science-workflow.md)为准；P3的“尚无审核/发布/目录切换”不再描述当前实现。

P3仅提供已认证投稿者的私人资源和文件阅读基础。现有`/science`页面继续沿用原来源适配；审核、医学复核、显式发布及目录切换由P4接入，本契约不提供submit/review/publish命令。

## 业务接口

统一前缀`/api/v1/science`，复用标准响应、字符串ID、UTC数据库时间、认证和错误封装。创建/追加修订/处理/上传需要当前有效`science:submit`；LEARNER无投稿权。当前详情、阅读、下载和进度只允许资源本人，ADMIN、运营者、专业审核员不因角色或来源授权自动访问他人科普草稿。未认证401，缺投稿权限403，他人对象/无上传授权文件404，冻结/过时版本/进度冲突409，无效参数400。

| 方法/路径 | 输入与结果 |
| --- | --- |
| POST `/files` | multipart file；复用SourceFiles校验与存储，返回id/sha256/originalName/mimeType/byteSize/deduplicated；按上传者记录file_upload_grants，不创建来源 |
| POST `/resources` | fileId、title（1–240）、rights；创建独立资源与versionNo=1不可变内容修订；状态DRAFT/UNDETERMINED/DRAFT，不创建审核或索引任务 |
| GET `/resources` | page/pageSize；仅本人分页，items/total |
| GET `/resources/{id}` | 当前revisionId/fileId/title/rights、reviewState/professionalState/publicationState、processingState/productId及lockVersion |
| POST `/resources/{id}/revisions` | 同创建加expectedRevisionId；锁资源并检查当前修订，追加新版本，不修改旧标题/文件/版权快照，旧异步任务立即失去可回写资格 |
| POST `/resources/{id}/process` | 无请求字段；返回productId/jobId/status；相同修订重复请求返回原关联。完全匹配的固定产物可直接绑定，jobId为null；失败任务沿用管理员任务重试，不重写成功产物 |
| GET `/resources/{id}/reader` | 可选revisionId（必须属于此资源）；返回resourceId/revisionId、edition、outline、units、assets、该修订进度；未处理完成409 |
| GET `/resources/{id}/reader/units/{unit}` | 可选revisionId/mode；通过固定产物限定单元/块位置，拒绝跨版本单元 |
| GET `/resources/{id}/reader/assets/{asset}` | 可选revisionId；固定产物内PNG/JPEG，private/no-store；不能根据资产ID借来源权限 |
| GET `/resources/{id}/file` | 可选revisionId；对象鉴权后经SourceFiles原件哈希/大小校验，受控流下载，不暴露存储key |
| GET/PUT `/resources/{id}/reading-progress` | 可选revisionId；PUT需要editionId/unitId，可选blockId/offset/pageNumber/fontSize/readingMode/expectedVersion；位置以固定版本验证，更新须提供当前expectedVersion，隔离于source_reading_progress |

rights仅包含licenseType（UNKNOWN/OWNED/AUTHORIZED/PUBLIC_DOMAIN/OPEN_LICENSE）、copyrightSource、authorizationScope、publicReadingAllowed、publicDownloadAllowed。公开用途标记需要完整版权说明；标记本身不构成审核通过、公开阅读或发布。两类业务的版权、审核和发布状态不共享。

## 内部处理与兼容

继续使用`POST /internal/v2/process`的V2包格式和`GET /internal/v1/source-inputs/{jobId}`，Python协议不变；后者的ID始终为任务ID。应用内部token与有效job run token都必需，流读取中继续检查租约。SCIENCE_PROCESS明确绑定science_revision_id/file_product_id，来源PARSE/BUILD_READER仍绑定原document/parseRun。

文件产物固定身份为file_id/file_sha256/processor_version（`deterministic-v2/schema-2/isolated-v2`）；READY阅读版本哈希须一致。来源历史V2版本仅通过受控适配建立产物引用；不把documentId当resourceId、不重编号旧解析/阅读/证据、不产生隐藏可审核来源。科普专属产物的document_id/processing_run_id/parse_run_id为空，file_product_id必需；原来源版本保留原复合外键。

领取/续租/原件输入/结果提交均验证业务目标、修订、产物与run token；过期、旧尝试、替换修订、错误目标不能回写。只更新对应产物，不改另一类业务指针。科普处理不生成document_segments、知识实体或RAG索引。普通业务下架无共享file_id扩散；file_risk_impacts仅提供显式目标记录基础，对应处置流程不在P3开放。
