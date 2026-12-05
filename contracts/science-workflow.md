# 科普审核与发布契约（P4）

本契约扩展[科普基础](science-foundation.md)，以已确认角色设计第十三节为规则依据。统一 `/api/v1`、字符串 ID、UTC、Envelope/Page 和原认证机制。旧来源与知识 API、ID 和审核目标保持。

## 资源及目录

- `GET /science/catalog?page&pageSize&q&kind=BOOK|DOCUMENT`：认证用户查询独立、有效的已发布版本；分类/检索先过滤再计数分页。没有历史用途核验的来源不会出现在这里。
- `GET /science/operations`：`science:review`，本人投稿排除。当前修订和发布修订独立。
- `GET /science/resources/{id}?revisionId`：投稿者、实际对应任务授权者或有效发布版本；未授权对象404。返回元数据、风险、审核/专业/发布独立状态、解析状态、阅读/下载 access。私有工作流附 reviews、publicationEvents、currentTakedownEventId；公开视图不暴露任务意见及内部文件 ID。
- 投稿和新修订 `metadata` 可含 summary/author/publisher/publicationYear/sourceUrl/authorizationEvidence/medicalStatements/citations/medicalTags/coverUrl/transcript/subtitles/proposedDomainIds。仅接受允许字段、总计40000字符，目录建议须来自有效独立专业目录。任何内容/来源/授权修改追加修订；审核中冻结，旧发布指针保持。
- `PATCH /science/resources/{id}/catalog`：`science:catalog:manage`；lockVersion、catalogKind、sortOrder、featured、nonMedicalTags、decorativeCoverUrl、decorativeCoverConfirmedNonMedical、basis。普通运营展示调整单独审计，不改内容修订；医学标签拒绝，装饰封面须显式无医学声明确认。

## 命令和任务

资源命令缺省版本体为 `{revisionId,lockVersion}`，均在事务中读取实时权限与目标；缺失参数400、无权限403、旧版本/冻结/条件不足409。审核通过和发布不互相代替。

| POST 路径 | 权限及参数 |
|---|---|
| `/science/resources/{id}/submit` | 本人及science:submit；已处理当前草稿；创建SCIENCE_OPERATIONS任务，冻结文件/内容指纹 |
| `.../risk` | 领取任务的独立运营者；版本体+riskLevel/basis/exemptionReason；记录判定人/依据/规则版本，风险改变须新修订 |
| `.../professional-referral` | 独立运营者；只创建SCIENCE_PROFESSIONAL，不代写结论；GENERAL可严格复用同版本/依据/规则/范围/有效授权快照 |
| `.../publish` | science:publish，排除本人；重新验证运营审核、风险、必要专业结论、版本和用途授权；同命令重复无二次事件/通知 |
| `.../takedown` | science:publish；版本体+reason/basis/category(OPERATIONS/MEDICAL/COPYRIGHT/FILE)/impactScope(READ/DOWNLOAD)；记录事件并通知 |
| `.../restore` | science:publish，排除本人；本事件RESTORE_ALLOWED已结束且版本/授权/必要专业结论仍有效；单独显式恢复 |
| `.../rights-revocation` | 版本投稿者；版本体+reason/basis；立即撤销已发布用途并下架，同版本不能恢复 |
| `.../shared-risks` | revisionId/reason/basis/category和明确sourceDocumentIds/scienceRevisionIds；同一文件、逐业务鉴权；来源仍须SOURCE_ADMISSION范围，复用SourceService停用/知识/RAG传播；仅指定受影响对象 |

风险按冻结全文及元数据做确定性初判；未知和非低风险不允许运营免审，高风险不允许降级。低风险须完整可读内容、人工核验及可追溯免审依据。来源批准不构成科普免审依据。已明确失效的科普修订不得因复核或重复发布绕过失效记录，须提交有效新修订。

通用 `/reviews` 列表、详情、领取、决定沿用原地址，新增 `kind=SCIENCE_OPERATIONS|SCIENCE_PROFESSIONAL|SCIENCE_DISPUTE|SCIENCE_TAKEDOWN|SCIENCE_TAKEDOWN_MEDICAL`、scienceRevisionId/sciencePurpose/scienceCaseId及冻结 science/case 详情。

领取仍传 lockVersion；决定传 lockVersion/decision(APPROVED|REJECTED)/note，专业决定额外 `scienceOpinions:[{domainId,outcome(APPROVED|ERROR|INSUFFICIENT|CONFLICT),note,evidence:string[]}]`；多主题逐项齐备，所有通过才能整体批准。下架复核还传 `scienceCaseOutcome=UPHOLD|RESTORE_ALLOWED|REVISE_REQUIRED`，仅RESTORE_ALLOWED对应APPROVED。保留旧决定 DTO 参数兼容。

专业操作需有效 SCIENCE_REVIEW 专业范围授权，复用P2专业主题补充/确认 API；精确任务归类使用 `kind=SCIENCE_TASK,target=taskId`。贡献者补充仅为建议，不决定必审范围和免审。原投稿者、运营风险/审核决策者、原下架者及原争议决策者按相应任务回避。ADMIN本身无专业决策或发布捷径。

## 复核事项

- `GET /science/cases[/{id}]`：投稿本人、相关运营/专业范围者及ADMIN协调人；原意见、证据和历史任务保留。
- `POST /science/takedowns/{eventId}/reviews`：本人、当前有效下架事件，reason及evidence数组；单事件最多一个进行中申请，再申请必须有新证据。
- `POST /science/cases/{id}/medical-referral`：独立运营者，basis；撤回原运营复核任务，转专业范围审核。
- `POST /science/cases/{id}/coordinate`：实际ADMIN，lockVersion/basis/assignments:[{reviewerId,domainIds}]；仅协调争议、覆盖全部冻结主题，跨主题至少两人，排除原参与者；不创建额外全局角色。
- 未解决或新冲突维持不可发布；重新协调标记新任务轮次，原意见不覆盖，不计多数票。复核结果记录理由、通知申请人；结果不自动恢复发布。

共享来源失效的索引部分沿用既有REMOVE_INDEX排队，不宣称已实现索引消费服务；实际来源与已发布知识限制在原业务服务内立即执行。内部处理可指定jobId复用原领取逻辑，无外部选择任务的新入口，避免验证夹具调整其他队列。

## 阅读与存储

阅读、单元、图片、进度始终校验独立科普授权与固定revisionId。`GET /science/resources/{id}/file`需要download；`.../original-preview`仅PDF、需要read，用于授权阅读但未授权下载的页面预览，private/no-store/nosniff。其他文件不通过预览端点放行。浏览器阅读仍会接收页面数据，不能宣称DRM防复制。

V22新增 science_publication_events/science_cases/science_professional_opinions，review_tasks独立科普目标及用途、science专属通知关联、风险/依据/运营配置；V23复合目标外键；V24争议当前轮次起点。旧来源、content_resources、审核、文件、阅读证据不重写。没有独立知识来源不会生成知识实体、提取或RAG索引。共享文件允许双用途，审核/状态/发布/进度分别保存。

```mermaid
stateDiagram-v2
    [*] --> 草稿
    草稿 --> 运营审核中: 当前已处理版本提交
    运营审核中 --> 运营通过: 风险分类和用途核验
    运营审核中 --> 退回: 错误或依据不足
    运营通过 --> 专业复核: 非低风险或无法确认
    专业复核 --> 争议: 冲突意见
    争议 --> 专业复核: ADMIN安排独立或联合复核
    专业复核 --> 具备发布条件: 所有必审主题通过
    运营通过 --> 具备发布条件: 审计完整的低风险免复核
    具备发布条件 --> 已发布: 独立显式命令重新校验
    已发布 --> 已下架: 事件及结果通知
    已下架 --> 下架复核: 投稿者按事件申请
    下架复核 --> 允许恢复: 独立复核允许
    下架复核 --> 已下架: 维持或要求修改
    允许恢复 --> 已发布: 显式恢复且版本及授权有效
```

图为发布门槛概览；新修订和有效旧发布版本并存，不把多维状态压缩成单字段。
