# P2 专业授权与来源、知识审核

## 2026-12-18 贡献和审核快捷操作

保存并提交先调用现有创建或修改草稿接口，成功后仅提交返回的 revisionId。确认并领取先提交分类及其 lockVersion，再读取最新审核任务，仅对已确认、仍待处理、未领取且非本人投稿的任务请求领取，使用新 lockVersion。两步均独立授权和提交，后一步失败不会回滚前一步。

站内消息 REVIEW_RESULT 保留字段和事件键。普通知识审核通过的新消息 relativePath 为 /knowledge/{resourceId}，打开当前可见的正式版，允许另行访问 /contribute/knowledge/{resourceId} 查看本人稿件。普通知识退回仍为稿件路径。修订建议、来源、文章的路径不变。不回填旧通知，不按标题或意见推断审批结果，关联页仍执行访问控制。

## P6最终身份门禁

2026-12-04 V26后新增/更新专业授权要求目标具备PROFESSIONAL_REVIEWER；REVIEWER不再作为专业身份替代。既有领域/操作/有效期/自审门禁不变，不自动创建新资质。见[切换契约](role-permission-cutover.md)。

2026-12-01。沿用ApiResponse、字符串ID、UTC、既有分页和错误约定。P2不开放科普审核或发布。

## 管理接口

全部路径在/api/v1下。管理接口同时要求ADMIN身份和system:role:manage，禁止本人核验/授予；目标须有PROFESSIONAL_REVIEWER或兼容REVIEWER身份。

| 方法与路径 | 输入/输出 |
|---|---|
| GET /professional/domains | 登录用户读取启用的独立中医药专业目录 |
| GET /admin/professional/domains | 管理员读取完整目录 |
| POST /admin/professional/domains | code、name、keywords数组、active；201返回领域及lockVersion |
| PATCH /admin/professional/domains/{id} | 同上，附expectedVersion |
| GET /admin/professional/authorizations?userId=… | 指定用户授权及核验依据，仅管理员可见 |
| POST /admin/professional/authorizations | userId、domainId、operation、startsAt、expiresAt、status、evidence、reason；201返回授权 |
| PATCH /admin/professional/authorizations/{id} | 同上，附expectedVersion；用户/领域/操作不可更换 |

领域不复用知识类型、科普分类或Tag。授权按用户＋领域＋操作唯一，重复创建409；更新需使用已有ID和版本。操作SOURCE_ADMISSION、KNOWLEDGE_REVIEW、SCIENCE_REVIEW，P2仅开放前两条业务链。状态ACTIVE/SUSPENDED/REVOKED；有效期[start,expires)，不设统一年限。核验依据不扩散至公开资料。

## 归类、审核与快照

来源、知识或提案提交时按独立目录关键词对冻结内容作系统初判；无匹配不表示免审。

| 方法与路径 | 行为 |
|---|---|
| GET /professional/classifications/{kind}/{target} | kind为SOURCE/REVISION/PROPOSAL；提交人或有相应专业范围的预审人读取 |
| POST /professional/classifications/{taskId}/supplement | 提交人发送domainIds、lockVersion、note；仅待预审可更新补充范围 |
| POST /reviews/{taskId}/professional-confirmation | 预审人发送同上字段；须覆盖系统、补充和最终主题，最终主题非空，调整归类记录依据 |
| GET /reviews、GET /reviews/{id} | 同一范围服务过滤，计数在分页前完成；含SOURCE和KNOWLEDGE_PROPOSAL |
| POST /reviews/{id}/claim | 保留lockVersion；必须已确认主题且当前授权覆盖全部必审范围 |
| POST /reviews/{id}/decisions | 保留原决策/来源覆盖字段；新增可选professionalOpinions数组，每项domainId、decision、note |

多主题批准须每个必审领域分别有意见；缺项、重复/陌生领域、阻断意见不能整体批准。普通单主题旧客户端可用总审核意见作为该主题意见。审核者仍须持有全部所需授权，意见字段不扩大权限。P2沿用普通单人任务；后续治理高敏感双人复核不在本阶段开放。

归类响应含taskId、state、systemDomainIds、supplementDomainIds、requiredDomainIds、domainNames、confirmedBy、note、lockVersion。补充与确认各使任务版本加一并写review_events；领取/决定须读取最新版本。未归类任务仅进入具有该操作有效专业授权者的预审队列；不是正式审核放行，无范围者不可读取。无人覆盖则保持待审，不设全主题或管理员兜底。

## 权限、并发和兼容

- 来源写入、文件上传、确认使用source:submit；摘录、知识整理、提案、引用追加使用knowledge:submit。来源私有访问/文件下载使用source:review＋任务范围；知识私有版本及对应反馈使用knowledge:review＋版本范围。未绑定知识版本的申请只保留本人读取。
- 本人不可预审、领取或决定本人提交的任务。ADMIN、运营、治理不能替代专业授权。旧REVIEWER及尚未迁移的社区/学习消费者保留，旧knowledge:review也不能绕过新范围门禁。
- 审核先锁当前账号，再沿用来源/资源/修订/任务锁序；事务内重查并锁定所用领域/授权。资格修改和角色撤回复用账号锁。决定保存授权ID、版本、起止时间、依据、核验人、必审主题和分项意见快照；撤销不改历史快照。
- 原版权、冻结解析/阅读版本、警告和可靠文字覆盖、publicationReady/indexable保持。来源批准不创建知识或索引任务。
- 权限不足403，私有对象不可见404，输入无效400，版本/状态/未完成预审或缺少必审意见409。失败事务不写批准、正式知识、索引或通知。403后页面清除旧审核操作，不重放写请求。
- V19追加目录、授权及任务元数据；V20追加归类事件动作。不修改成功迁移或批量改角色。既有待审进入预审；已完成任务不补造范围或授权。历史无范围对象的专业管理须后续核对，不能用通配授权兼容。

管理入口/admin/professional；投稿待审页补充领域，审核页确认领域和分项意见。目录初始为空，由ADMIN按真实目录/材料配置，不自动生成医学资质。

来源详情/列表及审核中的来源视图附加access.read/download/review，按当前请求人的实际范围和版权计算。前端优先使用这些结果，不能仅凭source:review角色权限显示其他领域的阅读、下载或管理操作；服务端仍逐请求核验。

专业任务原领取人的当前权限/范围失效后，其他覆盖完整必审范围的人员可携当前lockVersion再次领取；记录新的CLAIM事件及原领取人ID，旧领取历史不删除。原领取人仍有效时保持409占用保护；ARTICLE领取机制不变。
