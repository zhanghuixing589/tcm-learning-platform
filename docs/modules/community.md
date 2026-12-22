# 社区与治理

## D61 / M7

新增文章提交、举报、申诉、逾期申请、补证回执及圈内置顶变更。专题圈转正、延期、归档通知有效成员，举报暂缓仅通知圈主。治理提醒按当前状态、资格及回避规则重查。作者申诉截止时间来自原决定。 见[消息契约](../../contracts/messaging.md)。

## D60 / M6

帖子、文章和评论的提及随版本保存，直接公开和待审放行均调用 Mentions.publish。评论读取包含点赞状态，写入由 InteractionController 校验可见性、本人及拉黑关系。详见 [消息契约](../../contracts/messaging.md)，对应 CommunityWorkflowIntegrationTest、CommunityRiskReviewIntegrationTest 和 CommunityConcurrencyTest。

## D57 / M2（2026-12-19）

CommunityCommentService.create/revise 在账号锁内检查评论作者与直接目标之间的[拉黑关系](messaging.md)，顶层目标为作品作者，回复目标为直接父评论作者。CommunityRiskReadService 和 CommunityRiskLocks 共享放行资格检查，CommunityCommentRepository.notifyFirstPublication 再次检查关系，防止延迟审核绕过限制。公开内容仍按原可见性处理。回归入口 CommunityWorkflowIntegrationTest、CommunityRiskReviewIntegrationTest。

## 全站搜索（2026-12-18）
PostFeed 根据社区、分区、话题或圈子标示范围，沿用 POST 查询。全站对 ARTICLE、POST 独立分组，按 PublishedResourceAccess.AVAILABLE 排除治理限制。CommunityDecisionIntegrationTest 校验版本隐藏前后计数。

## 2026-12-18 旧文章阅读排版

CommunityReader 仅为 ARTICLE 添加 reader-article 样式，调整纸面、标题、作者栏和正文行距。讨论帖、留言、审核与文章发布范围不变。

## 2026-12-18 第二阶段流程优化

个人中心的社区事务链接 /account/reports、/account/community/risks 和 /account/community/cases。角色工作入口及审核权限不变。个人收藏中的帖子直达 /community/posts/:id。

## 2026-12-18 第一阶段流程优化

直接发布和人工放行首条公开评论向帖子作者或直接回复对象发送站内消息。本人和修订不重复发送。CommentThread 通过 position 定位页码，加载根评论和目标回复后再核对可见性。旧文章入口标注暂停，讨论发布不受影响。

## G4 独立专题圈（D42，2026-12-11验收完成）

五目的分区及独立话题保持，新增独立无层级圈子，POST创建可选circleId且之后归属固定。普通建圈实时检查7天/3篇公开POST/最多一个观察圈；需要专业/高敏感复核的申请保持私有待处理。资料变更保存独立冻结申请，普通治理不得绕过专业复核或本人回避；ADMIN只维护政策，无自动治理资格。

观察期按创建政策冻结5成员/3资历成员/3作者/5有效公开POST集合。未处理案件暂缓、不耗延期；首次不足延7天，二次不足只读归档，重复扫描不重复事件/通知。治理专属统计依据查询与公开汇总分离。账号禁用在原identity事务内撤销成员/负责人、保存剩余观察秒数，无主暂停，解禁不恢复。圈内帖子/评论/风险放行/置顶不能从原目的入口绕过只读，举报/申诉/删除沿原规则。

入口与表见MODULE_INDEX的G4段，精确路由/错误/幂等/字段见[圈子契约](../../contracts/community-circles.md)，执行与证据见[G4记录](../workflow/tasks/2026-12-07-governance-g4.md)。G5交接、静默归档/恢复、合并及专业最终放行不纳入此包。

观察扫描要求全局后台任务开启（`JOBS_ENABLED=true`，默认开启）且未关闭`tcm.circles.scheduler-enabled`；全局调度由现有SourceScheduler配置启用。隔离浏览器验收也必须开启该总开关，不能以直接调用Evaluation的单元/集成测试替代真实定时触发验证。CircleDetail显式加载共享community.css，仅在圈子帖子流上添加community-page样式上下文，圈内标签样式限定circle-post-feed，不重构首页。
## G3 风险分流增量（2026-12-06）

D40：ADMIN独立维护不可变风险政策，独立治理员处理普通候选，医学/高敏感等待复核，初始空规则。具体API/状态/能力/幂等见[风险契约](../../contracts/community-risk.md)。V29独立政策/头/评估/命中/事件，V30私有评论公开楼层投影，V31资源候选指针；旧迁移不可修改。

锁序：当前账号与相关作者升序→分区→资源→评论→评估→共享政策头；政策启用不反向锁目标。提交与处理通过WriteGuard事务，固定原文不可覆盖；相反并发仅一次成功，通知失败全部回滚。WARN关联G2实际版本，无虚构举报；HOLD保留安全旧公开头。ARTICLE提交仅检查，旧内容审核暂停；退回/撤回同步关闭旧待审任务。作者私有记录/治理私有队列与ADMIN配置权限分开，申诉权限不替代风险处理权限。

公开列表/详情/楼层/回复数不得返回私有候选，根评论猜测也404。public_floor默认1保留旧占位，首次暂存为0，仅明确公开时置1。前端复用治理视觉，冲突留输入、撤权净化、切换主体丢弃晚响应，不改首页或账户五项菜单。专项测试和当前联合验收结果以G3任务记录为准。


## G1举报受理（2026-12-05，已实现并验收）

CommunityReportService以当前有效主体受理帖子/评论固定公开版本，CommunityWriteGuard持账号升序锁，继而分区/资源/评论锁；CommunityGovernanceRepository以版本唯一约束归并案件，报告/事件/审计/回执同事务。旧community_reports保留LEGACY_UNBOUND，新记录BOUND，复合外键防错对象/错案件；不消耗帖子/评论发布额度，不新增频率阈值。帖子编辑后已有报告不漂移，过期新举报409，不可读目标404；归档仍可举报可读内容。

本人/me/community/reports仅本人材料；治理/community/governance/cases读当前community:case:manage，案件详情只读取已受理固定版本，举报材料与受理事件独立分页；旧REVIEWER、ADMIN及本圈身份不自动获权。前端ReportDialog在失败时保留输入和焦点，身份/目标切换废弃旧请求，useGovernancePage在撤权时清空详情；工作空间接我的举报/治理待办，现有正文及可见评论提供入口。

V27和三类CommunityReport专项、ReportDialog/GovernancePages组件及定向Edge承接验收；契约见[community-governance](../../contracts/community-governance.md)，准确结果见[执行记录](../workflow/tasks/2026-12-05-governance-g1.md)。仅受理核查，未实现G2裁决/通知/申诉或G3风险规则，旧ARTICLE裁决继续暂停，不把科普复核当社区治理闭环。

## P6切换（2026-12-04）

V26后REVIEWER不再有全站置顶或其他业务权限；置顶仅按community:post:pin或精确本圈负责人关系，旧ARTICLE历史改用community:article:history，裁决保持暂停。管理员配置与治理细权限不变。下方P5兼容模板为历史，已由[最终契约](../../contracts/role-permission-cutover.md)收敛；完整G1—G6未实现范围仍不开放。

## P5角色权限兼容（2026-12-04，已验收）

独立community:post:pin取代全站置顶对community:moderate的依赖；V25仅新增权限和COMMUNITY_MODERATOR/旧REVIEWER模板映射，不迁移账号、负责人或内容。本圈profile/置顶继续按精确owner_id及当前可写状态，禁用清除负责人和成员、解禁不恢复；不向父子圈或其他圈扩散。API canPin和命令保持一致，Post/Article及PersonalCenter的间接Grantee统一使用pinManager。

旧ARTICLE审核仍走community:moderate及原审计/本人回避/版本锁，新治理角色不获得旧审核和私人稿件读取权。分区配置与文本政策仍用section:manage，话题/额度分别保留原管理权限。五目的目录、旧文章路径保留，不提供建圈或G1—G6新入口。精确边界见[契约](../../contracts/community-role-permissions.md)，本次结果见[P5检查点](../workflow/tasks/2026-12-03-role-permission-p5.md)。测试策略保持社区全后端/前端/AI，并补齐个人中心能力的社区调用者。

## 四标签帖子信息流（2026-12-01，D33）

共享PostFeed在首页/分区/话题请求固定type=POST，四标签为推荐/关注/最新/热门。推荐暂用NEWEST并可选原LATEST_REPLY，最新固定NEWEST；关注/热门明确占位、不发列表请求。切换清空列表与loaded事件、废弃旧响应，搜索/分页/重试/sectionId/topicId/includeChildren复用既有接口。列表total为服务端帖子筛选总数；话题summary仍统计历史有效公开内容，不拿其总数代替当前列表条数。

CommunityListView移除文章工作空间入口；文章实体、旧阅读、编辑/审核/本人发表和其他既有入口保留，不声称迁移数据。communityUi.test.ts覆盖四标签、POST查询、旧响应与占位无请求，community-social-tabs.spec.ts为真实浏览器专项；既有community-experience.spec.ts发现页断言同步，不默认重跑其发布/审核全流程。无后端/契约/权限/迁移变动。见[本次任务](../workflow/tasks/2026-12-01-community-social-tabs.md)。

## 前台Tag发布与独立话题页（2026-11-30）

用户确认可不选、最多5个Tag。TopicSelector搜索/分组/分页与已选移除，TopicLinks链接稳定ID，TopicExplore展示平台目录，CommunityTopicView展示介绍/真实公开计数/五目的聚合，复用PostFeed的topicId与section分页。新讨论/文章从话题页进入预选；讨论本地草稿和文章服务器草稿均保留选择。没有正式知识关系时显示空态，不按同名猜关联。

V17记录版本话题；CommunityTopicAssignments验证/继承/归档保留，讨论发布与文章草稿/修订沿原写入守卫、权限和审核冻结。公开详情/列表和统计只用当前有效发布指针；审核页展示冻结Tag。省略字段更新保持旧Tag，空数组清空，省略的请求哈希兼容旧幂等回执。精确契约见../../contracts/community-topics.md；运行证据与限制见../workflow/tasks/2026-11-30-community-tags-frontend.md。

## 前台五目的目录（2026-11-30，D28）

补充：V16保持隐藏legacy-content内部容器原有FORMAL/active=0身份，兼容旧文章草稿；它从不进入导航，其他LEGACY仍归档。

V15将LEGACY旧区归档且停止写入；list只列PURPOSE，首页/讨论与文章发布共用五区。旧区/内容仍按ID可读，未迁移帖子目的。管理页无新增分区界面，旧创建API保留兼容但结果不进入目录。此节取代下方第一批“旧sections列表保持LEGACY”的当前行为；详情见../workflow/tasks/2026-11-30-community-five-sections.md。


## 目的目录与平台话题 · 第一批（2026-11-30，D27）

此批新增CommunityTopicService/Controller、V14目的目录与community_topics，独立community:topic:manage权限，只授予ADMIN；知识目录管理员不自动获得权限。GET/community/purposes返回五个目的；旧GET/community/sections仍返回LEGACY，原内容/版本/成员不迁移。新话题可创建、按主题/对象查询、编辑、归档与读归档详情，不伪造帖子数或参与人数。

后台/admin/community/topics经topicApi维护名称/类型/简介/排序/启用，NFKC/空白/小写规范键唯一；TOPIC_NAME_CONFLICT允许改名重试，TOPIC_VERSION_CONFLICT需显式核对后采用版本号，保留输入，旧核对请求不污染新编辑。AdminLayout/门户管理入口及路由同步新权限。

帖子topicIds、版本关联、聚合计数、独立前台话题页与知识关联在后续批次，不将此批目录当完整新社区。精确契约见../../contracts/community-topics.md，测试/运行证据与未完成项见../workflow/tasks/2026-11-30-community-purpose-topics.md。现有全后端/前端策略覆盖新入口，无测试规则例外。

## 科普社区发现页重构（2026-11-30，D26）

仅/community首页按全站设计第04页重组为分区导航/内容流/辅助栏，移除欢迎横幅。CommunityListView使用PostFeed compact与actions插槽，CommunityPostCard compact将真实类型移至作者行，原作者、摘要处理、日期、评论/点赞/收藏与分区入口保持；分区使用默认参数，阅读/编辑主体不改。新增CommunityTopics复用sectionTree的前四个根分区和memberCount，按实际顺序显示，不做热度排序或新增请求；原CommunityCompanion继续标注本页分享者。

community-center.css仅在community-page.community-design-v4生效；手机覆盖原display:contents、label:first-child跨列和sidebar栅格的冲突，保留本地分区检索/我的分区/局部滚动。无后端/API/依赖/迁移/业务权限改动，不新增推荐、关注流、排行或假封面。D21申请归个人中心保持。

测试：CommunityTopics.test.ts新增两项话题与三状态；CommunityListView.test.ts扩展紧凑布局与原权限入口；communityUi.test.ts新增compact插槽与搜索/排序/分页联动，原晚到响应/重试/摘要/分区测试保留。既有Test-Policy通用前端规则已覆盖，无需新规则。完整54文件248项、构建及真实浏览器结果见[本轮交付](../workflow/tasks/2026-11-30-community-design.md)，不以本轮代替后续治理/完整E2E验收。

## 资格入口边界（2026-11-30，D21）

CommunityListView浏览首页移除普通用户常驻“成为内容贡献者”链接；原community:post校验和发起讨论保留。具备community:article:submit的用户进入/contribute工作空间，再使用原文章编辑能力。个人申请只在个人中心身份与权限管理，管理员审核单独保留。新增CommunityListView.test.ts覆盖有/无资格两态和讨论入口，既有community前端策略自动覆盖；无后端、契约或权限逻辑变更。

## 第三轮局部体验（2026-11-25）

保留第二版布局。MarkdownEditor支持ARTICLE/POST创作密度、图标工具栏与自适应正文，继续复用applyMarkdown/CommunityMarkdown。ReferenceEditor只改交互与确认，不改字段或编号；useDiscussionDraft.draftState只在实际localStorage成功后显示已保存。SectionNavigation大量分区搜索、列表讨论收藏、评论提示及日期去重均不增加API。参见[第三轮交付、文件与截图](../workflow/tasks/2026-11-25-community-round-three.md)。

## 当前入口更新（2026-11-25）

下方“空包/第三阶段待实现”是早期快照，已不适用于当前代码。现有CommunityController/CommunityArticleController及第一批社区、文章审核、评论、分区成员已实现；本轮只进行UI/UX第二轮优化，不宣称完成后续治理批次。

创作复用MarkdownEditor→SourcePreview→CommunityMarkdown/markdown.ts，新增markdownEditing选区工具和useDiscussionDraft浏览器讨论草稿；文章复用服务器草稿、版本锁与审核。发现页保留Tab/搜索/排序，requestedPage处理筛选失败后的正确页码重试；CommunityGlyph统一列表/详情图标。CommunityOutline支持唯一标题定位、点击/滚动高亮与动态导航避让。无API/迁移/依赖更改；新社区路径由既有全前端测试规则覆盖。

完整文件、测试、限制及四尺寸截图见 [第二轮交付](../workflow/tasks/2026-11-25-community-round-two.md)。

状态：当前只有个人中心基础文章及通用审核，community 目录为空包；第三阶段完整社区待实现。独立工作树或历史测试不能当作当前 checkout 的完成证据。

## 保留的详细设计

- 业务规则：`docs/superpowers/specs/2026-11-20-stage-three-design.md`。
- 第一批数据/API：`docs/superpowers/specs/2026-11-20-stage-three-batch-one-data-api-design.md`。
- 阶段顺序与验收：`docs/05-开发顺序与验收.md` 第三阶段。

这些设计已分离业务确认与技术建议；实施前只读所负责批次和相关规则，不把全文装入每次上下文。

## 当前实现与后续边界

既有文章由 PersonalCenterController 的 `/me/articles`、content 的审核处理，前端 ArticleEditorView。V1 已建 community_sections、community_post_profiles、community_knowledge_links、community_comments、community_reports、community_moderation_actions；表存在不能证明分区、成员、讨论或举报 API 已实现。

确认方向为基础社区、治理闭环、专业审核增强三批。文章公开与进入 AI 知识库独立；公开修订不覆盖旧版；专业意见复用、授权范围、到期和回退规则按已有 spec 实施，不从本索引增补新规则。

## 实施时的覆盖要求

新增迁移、Controller/DTO、页面和专项测试后同步 MODULE_INDEX、契约和 Test-Policy。验收按既有阶段要求覆盖跨帖子回复拒绝、互动幂等、举报记录/通知、版本隔离及知识准入。

当前 PersonalCenterIntegrationTest 仅覆盖既有文章。`test-module -Module community` 会执行已有基线并明确报告没有社区专项覆盖，不能将其当作第三阶段验收。

## 2026-11-24 视觉入口补充

当前代码已有第三阶段第一批社区页面（旧文档待实现状态不适用于本节）：CommunityListView/SectionNavigation/PostFeed、分区、讨论编辑/阅读、文章版本文献、评论及管理路由均沿既有实现。此次只重组页头、分区与筛选比例和文章/讨论呈现，保留社区分页文案与所有请求/权限条件。DTO 无封面字段，文章采用 ContentGlyph 文稿标识；真实头像仍使用 UserAvatar，不从正文推断封面。样式 community.css 覆盖桌面和手机，后台继续按AdminLayout呈现。
# G2普通治理核心（2026-12-05，已完成）

按D39提供普通裁决、私有通知、作者两轮申诉、逾期受理及举报人补证纠错。入口和七张V28新表见[模块索引](../../MODULE_INDEX.md)，精确路由/DTO/状态/分页/回避/幂等见[G2契约](../../contracts/community-governance-workflow.md)。独立投影限制固定版本或整条目标，解除只作用于本案，不改发布指针/删除/原下架/其他限制。医学或高敏感停在待专业/独立复核；来源复用缺少影响复核时显式阻断。无账号禁用、禁言、关闭评论新动作，不重开旧ARTICLE审核或G3—G6。

测试按共享公开可见性、账号权限、迁移、状态机和事务风险扩大；不复用G1结果冒称G2完成。实时命令/失败/完成边界见[G2执行记录](../workflow/tasks/2026-12-05-governance-g2.md)。

G3 D40核心于2026-12-06完成分次验收，准确命令、首轮失败和最终包/Edge证据见[执行与验收](../workflow/tasks/2026-12-05-governance-g3.md)。专业最终复核和G4—G6仍关闭。
