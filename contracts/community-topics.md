# 社区目的目录与话题 · 第一批

## 前台发布与聚合扩展（2026-11-30）

- `POST /posts`、`POST /posts/{id}/revisions`、`POST /me/articles`、`PATCH /me/articles/{id}`追加可选`topicIds: string[]`。用户确认选填，去重后最多5个；非法ID/不存在/超限400，新增选择归档话题409；既有选择可保留和移除。更新省略字段继承原版本，`[]`显式清空；创建省略为空。省略字段时沿用历史请求哈希，防止旧幂等回执因新增空字段失效。现有锁、幂等、归属和审核权限不变。
- PostView、RevisionSource、本人文章和冻结审核视图追加`topics: [{id,name,kind,active}]`。关联保存在V17新增community_revision_topics中，公开读取仅取当前有效公开修订；新草稿不会污染已公开版本，文章修订复制原Tag。
- `GET /posts`追加可选字符串topicId，校验ID且不存在404；与sectionId、type、q、sort组合，在count/分页前按公开指针关联过滤，归档话题仍可读取已有内容。
- `GET /community/topics/{id}/summary`：认证读取，返回`postCount`和`participantCount`。范围同现有公开资源规则：已发布、公开版本已批准、作者活跃、社区文章/讨论；参与者为作者与可公开评论的活跃作者并集去重。草稿、审核中、下架资源不计；未知ID404，匿名401。总数不随目的筛选和分页变化。
- 没有维护知识映射的数据不会按同名搜索伪造关联。前台此时显示真实空态及知识中心入口；本批不新增后台知识关系管理。

## 2026-11-30 D28补充：分区目录切换

补充：V16保持隐藏legacy-content内部容器原有FORMAL/active=0身份，兼容旧文章草稿；它从不进入导航，其他LEGACY仍归档。

GET /api/v1/community/sections保持原DTO/认证/parentId与joinedOnly参数，但只返回PURPOSE五目的；旧ID详情仍可读，归档后writable=false。V15归档LEGACY，旧内容仍保留。管理员创建API暂兼容，新增LEGACY不进入目录，管理页面不再提供新建。


2026-11-30；本文件只说明本批实际契约，不宣称话题聚合/帖子标签已接入。外部前缀/api/v1。统一Envelope/Page、ID字符串、UTC时间、401身份规则沿用项目约定。

## 权限

新增community:topic:manage，V14只授予ADMIN角色；knowledge:taxonomy:manage、普通贡献者、学习者或审核者不隐式获得话题写权限。话题库独立于content_tags，不修改知识目录生命周期。

## 已实现路由

| 方法/路径 | 规则 |
|---|---|
| GET /community/purposes | 已登录可读，返回五个目的，按sortOrder,id排序，字段id/code/name/description/active/sortOrder |
| GET /community/topics | 已登录，只列active=true，q/kind/page/pageSize组合过滤后计数分页 |
| GET /community/topics/{id} | 已登录，启用/归档均可读元数据；不存在404，不含尚未实现的帖子数/参与数 |
| GET /admin/community/topics | 需要community:topic:manage，启用与归档一起列出，查询参数同上 |
| POST /admin/community/topics | 需要community:topic:manage，成功201，创建新稳定ID、版本0 |
| PATCH /admin/community/topics/{id} | 需要community:topic:manage，携带lockVersion，成功200且版本加1 |

列表默认page=1/pageSize=20，范围复用PageResult（page 1..100000，pageSize 1..100）。kind为SUBJECT知识主题、OBJECT具体知识对象；q为名称搜索，最多100字符，LIKE特殊字符按字面处理。排序sortOrder,name,id。

话题返回：id/name/kind/description/active/sortOrder/lockVersion/createdAt/updatedAt。不返回创建者凭据或稿件等私有正文，不将元数据列表冒称真实内容聚合。

## 写入与冲突

请求：name、kind、description（可空，最多2000字符）、sortOrder（0..100000）、active（必需布尔）；更新需lockVersion非负整数。name经NFKC、连续Unicode空白折叠、首尾裁剪；规范化重名键再按Locale.ROOT转小写。名称和重名键均为1..64个Unicode字符，不接受控制/格式字符。保持原名称大小写供显示。

- 400：字段缺失、非法类型/长度/排序/分页等。
- 403：无管理权限，不能借知识标签权限写入。
- 404：已获管理权限后仍找不到目标。
- 409 TOPIC_NAME_CONFLICT：规范化重名，包括重复创建；不会新增第二条记录。修改名字即可重试，不强制进行版本核对。
- 409 TOPIC_VERSION_CONFLICT：更新未带版本或版本过期；不会覆盖内容，客户端保留输入并读取最新元数据核对后，由用户明确采用最新版本号。

创建和更新均事务化并写审计。重复提交创建以规范名唯一约束拒绝重复效果；当前没有幂等键重放成功响应的承诺。更新FOR UPDATE与乐观锁共同保护。

active=false表示归档：从新选择的公开列表隐藏，稳定ID与只读详情保留；没有物理删除。此批未开放帖子topicIds，下一批才落实不可新选归档话题的发布校验，不将仅有目录API视为该业务验收完成。

## 迁移兼容

V14为community_sections追加section_kind，既有行LEGACY，新五目的PURPOSE，不更新旧内容归属、版本、成员或正文。旧GET /community/sections维持LEGACY集合；新目的独立读取。旧客户端/分区管理界面可继续使用；目的前台接入与历史分类按后续批次实施，不能让第一批混合新旧导航。

V1–V13不改，迁移可从空库和既有库顺序执行。新增community_topics，不提前建立空的版本关联或虚构统计表；关系结构在下一批追加迁移。

## 后续边界

帖子/文章版本的topicIds、独立/community/topics/:id前台、公开聚合、有效统计、正式知识关联、旧分区只读与迁移审阅尚未在本批开放，见设计与实施计划。
