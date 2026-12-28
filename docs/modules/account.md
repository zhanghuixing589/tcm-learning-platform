# 个人中心与既有文章

2026-12-28 门户首页 HomeContent 通过 useHomeFeed 接入[文章与讨论推荐](recommendation.md)。个人菜单与知识区不变。


2026-12-28 更新。/learning 现为[阅读自测](learning.md)本人记录和按权题库，取代旧占位说明。


## D61 / M7

通知页支持系统和业务子分类，重要标识、申诉截止时间及公告确认。工作任务按当前权限显示，服务端重新鉴权。入口仍兼容 /account/notifications。 见[消息契约](../../contracts/messaging.md)。

## D60 / M6

PersonalCenterService 的关注、赞、收藏与撤销接入 InteractionEvents，按用户 ID 顺序锁定相关账号后锁资源。NotificationsView 同时服务旧个人通知页与消息分类页。关注、收藏隐私、跨账号访问和阅读边界由 PersonalCenterIntegrationTest、CommunityWorkflowIntegrationTest、Notifications.test.ts 覆盖。

## D58 / M3

PortalLayout 按账号管理[消息同步](messaging.md)。NotificationBell 保留原计数接口，NotificationsView 在本人通知变化时按原筛选重载。未授权或关闭时不发起私信同步。

## D57 / M2（2026-12-19）

公开主页、隐私设置随 directMessages 开关接入[私信](messaging.md)。PersonalCenterService.follow 在双方账号锁内排除任一方向拉黑；取消关注不受阻。拉黑解除双方关注，单方解黑不恢复关系。公开主页仍按现有可见性规则展示。

## 全站搜索（2026-12-18）
公开用户检索仅匹配 ACTIVE 用户昵称，链接到 /users/:userId。本人收藏、历史与关注列表仍走原有独立查询。PersonalCenterIntegrationTest 覆盖昵称、草稿、停用及私密字段隔离。

## 2026-12-18 第三阶段贡献与审核

NotificationsView 对 REVIEW_RESULT 且路径严格匹配 /knowledge/正整数 的通知提供正式版本与稿件两个入口。旧通知、退回和其他类型保留原关联记录。已读状态与跳转独立。

## 2026-12-18 第二阶段流程优化

AccountContent 的可用知识、帖子分别进入知识详情和讨论详情，文章保留资源页，个人发表仍进管理页。AccountView 的社区事务包含举报、提交检查和案件，移动端在更多菜单展开。已保存回答受 qa:ask 控制。

## 2026-12-18 第一阶段流程优化

首页原“继续阅读”区域和个人历史使用本人可读科普进度。无记录时引导前往科普中心。保留原收藏与历史接口。旧文章入口和编辑前说明审核暂停，提交检查仍冻结当前稿，保留草稿和旧记录。

P6（2026-12-04）：贡献资格入口使用source:submit/knowledge:submit/science:submit或独立文章投稿权限，不再以contribution:submit放行；本人保留历史REVIEWER身份时明确显示“审核者（旧角色）”，不把它解释成有效审核权限。公开身份白名单不变。[最终契约](../../contracts/role-permission-cutover.md)。

P5（2026-12-03）：PersonalCenterService.resource/ownArticle传给CommunityPostRepository.Grantee的第三项改为独立community:post:pin；与帖子/文章/分区canPin一致，不以旧community:moderate推断治理或稿件访问权。归属、公开版本和私人稿件权限不变；共享测试选择增加社区工作流/文章/写入守卫/并发回归。见[社区权限契约](../../contracts/community-role-permissions.md)。

2026-12-01头像同步与主页留白：新增 avatarState.ts，仅保存当前登录者头像呈现状态。AccountView侧栏与app/AccountMenu共同消费，AccountSettingsView上传成功发布更新；revision强制同URL重新加载，latestRequest与actor隔离换号和旧响应，不改变session/后端授权。公开页封面88px（手机72px）、作者栏240px合成一张卡，原入口保留。avatarState.test.ts覆盖并发复用、同URL、旧响应与换号；e2e/avatar-sync.spec.ts用独立合成账号验证两次上传三处像素同步、刷新、公开页与多宽度。见[本次任务](../workflow/tasks/2026-12-01-avatar-profile-polish.md)。

## 当前职责与入口（2026-12-01，D32）

PublicProfileView统一本人/他人展示及RelationshipList；编辑资料指向/account?section=profile，管理指向publications，私信/视频占位保留。公开身份由PersonalCenterService.publicSummary强制限制LEARNER/CONTRIBUTOR，本人/me/profile-summary保留内部角色，不靠前端隐藏保护。

AccountView为私人侧栏＋业务容器，默认bookmarks；无大名片/公开流/社交统计/快捷卡/学习进度。AccountShortcuts中间组件退场，原四列表业务保留。AccountContent仅调用/me列表，received-likes仍从本人主页/我的发表访问。AccountCircles复用communityApi.sections(undefined,true)，AccountPreferences只展示现有安全/隐私范围。资料原编辑器以embedded内嵌，onBeforeRouteUpdate保护未保存的query切换；资格复用原组件与/applications。旧设置、home、关注/粉丝、资格锚点兼容迁移。

头像菜单五入口，/personal-library与/learning是独立授权占位页，不宣称已实现业务。默认解析改收藏，不把旧home规则当当前契约。准确结果和之前页面文档修订见../workflow/tasks/2026-12-01-account-boundaries.md。

## 图06私人个人中心（2026-12-01，D31，历史中间方案，已由D32取代）

AccountView.vue组织174px侧导航、ProfileHero本人名片、AccountShortcuts、主页学习待开放区、原AccountContent/RelationshipList及常驻ContributionQualification。独立account-center.css仅作用本页，共享名片和公开页保持原实现。原五内容标签移到父级侧栏，保持library-tab-*与library-panel的aria关联和键盘；AccountContent.externalNavigation可选隐藏自身导航，默认调用不变。

AccountShortcuts.vue并行请求/me/bookmarks、/me/history、/me/publications、/me/likes的page=1/pageSize=1并读取total；各项加载/错误独立，失败为—，不把获赞当我的点赞。请求序号和主体隔离、卸载失效；AccountContent及关系变更通知使概要与四卡重读。没有新增端点或契约字段。默认home、所有旧section链接、列表操作/来源有效性/审核版本可见性、身份与权限锚点及资格规则均保持。

新增AccountShortcuts.test.ts、AccountView.test.ts和e2e/account-center-design.spec.ts；覆盖真实总数、部分失败/重试、旧主体响应与刷新、分类/键盘/URL、关系和资格/公开页往返。既有account路径选择已覆盖，无Test-Policy新例外；验证与限制见../workflow/tasks/2026-12-01-account-center-design.md。

## 用户公开主页（2026-12-01，D30）

同日补齐视频标签：PublicProfileView单独解析本页type=VIDEO并展示暂未开放空态，不改变共享parseLibraryQuery和公共类型，不向服务端传VIDEO。进入视频时使旧列表请求失效，隐藏搜索/计数/分页；PublicProfileView.test.ts覆盖直达URL、无列表请求及晚到文章不污染视频空态，浏览器专项覆盖点击/刷新/切回真实栏目。

同日用户追加私信占位：PublicProfileView的public-contact-actions把关注与禁用私信并排，常显暂未开放说明；手机保持独立操作行，本人仍只显示资料编辑/内容管理。没有接口、权限或数据模型变更。

PublicProfileView.vue增加公开页独立山水封面与关于作者栏；public-profile.css仅覆盖public-profile-page下共享名片和列表，不改变AccountView/ProfileHero默认结构。profile-landscape.svg为本地装饰向量，无真实封面字段或上传。

全部分享/文章/讨论映射既有GET /users/{id}/publications的type=ARTICLE/POST；q/type/page保存在URL，切类型和搜索回第一页，分页与空页回退保持条件。允许的公开类型仅ARTICLE/POST，不传私人status；列表展示真实likeCount/bookmarkCount，不伪造评论/访客。本人编辑资料进入/account/settings，管理内容进入/account；关注和关系面板复用现有服务。PublicProfileView.test.ts覆盖筛选、错误和旧响应隔离，e2e/public-profile-design.spec.ts使用本地手测账号只读验收，既有account/完整前端策略已覆盖，不加Test-Policy例外。准确结果见../workflow/tasks/2026-11-30-public-profile-design.md。

## 文章草稿Tag（2026-11-30，D29）

ArticleEditorView复用TopicSelector，编辑状态/dirty与保存输入包含topics/topicIds；从话题页进入可预选，服务器草稿刷新后恢复，继承原冲突/只读/审核流程。ArticleInput追加可选topicIds，省略保持旧选择、[]清空；版本关系由社区CommunityTopicAssignments管理，不影响其他个人资料功能。契约见../../contracts/community-topics.md，验证见../workflow/tasks/2026-11-30-community-tags-frontend.md。

## 共享账户导航（2026-11-30，D24）

PortalLayout与portal-navigation.css统一各门户页头，常驻知识搜索，头像下新增“我的”；下拉已按D32更新为五项必要入口，原退出失败重试、账号切换响应隔离与权限逻辑保持。此条替代下方历史“顶部搜索仅首页显示”和“仅头像”呈现说明；首页主体不再控制全站页头。导航截图和验证见docs/workflow/tasks/2026-11-30-portal-navigation.md。

## 首页封面（2026-11-30，D22）

HomeContent新增封面计算，HomeKnowledgeCover负责图片及失败状态，homeCovers复用knowledge/herbImages的准确药材名映射；其他条目按类型优先分配原创文化插画，当前最多四张不重复、同集合顺序不影响分配。没有新增API封面字段或把装饰图伪装为实际书籍封面；主题配图有明确标签。图片失败不影响标题、版本、来源或阅读链接。首页其他布局和资格入口规则保持，素材与验证见docs/workflow/tasks/2026-11-30-home-covers.md。

## 当前资格归属（2026-11-30，D21）

ContributionQualification.vue现位于AccountView的贡献资格栏目（D32；原D21常驻位置为历史布局）；qualificationState.ts为纯显示映射，依据GET /me真实角色和GET /me/role-applications最新申请。并行读取、独立错误/重试、序号与actor双重隔离；不改变后台授权。/applications继续使用ApplicationsView/RoleApplicationDetails，增加返回个人中心路径和当前状态；记录翻页时另取最新申请，避免旧页改变资格状态。未通过/撤销保留重新申请。没有获批历史的直接授权撤销，现接口无法区分，不凭空显示撤销。

首页和Footer移除共建/资格区域；工作空间菜单移除个人资格项。我的发表的新内容入口前往/contribute，由工作台进入原科普文章编辑路由；既有内容管理/编辑保留。详细验证docs/workflow/tasks/2026-11-30-qualification-entry.md。下方首页还原和11月历史说明中的底部贡献入口已由D21取代。

## 首页设计稿还原（2026-11-30，待用户确认）

按D20，HomeView/HomeContent采用紧凑横幅、四入口、知识与社区预览和学习侧栏；底部贡献区域随后按D21移除。HomeContent筛选走既有stageApi.knowledge({page:1,type})，独立请求/重试与latestRequest保持，最多4项知识；社区保留2项及真实作者、摘要和互动。知识缺封面字段，用装饰插画且不请求详情拼首页；学习链接指向原收藏/历史，不伪造进度。PortalLayout顶部搜索仅首页显示，原导航/头像/权限逻辑保留。无后端或契约变更，历史视觉验证见docs/workflow/tasks/2026-11-30-home-design.md。

2026-11-27角色标签修正：PersonalCenterService.summary对本人返回当前真实角色，对其他访问者仍只返回LEARNER/CONTRIBUTOR公开身份。ProfileHero统一映射ADMIN/REVIEWER/CONTRIBUTOR/LEARNER，有其他角色时不重复显示基础学习者，不再在资料未加载时伪造学习者标签。角色变更后重新读取本人资料即可反映真实角色，不依赖旧会话角色缓存；不更改实际授权或后台角色的公开边界。PersonalCenterIntegrationTest验证本人完整/他人隐藏，Relationships.test验证标签切换和未知状态。

2026-11-27最新调整：AccountContent首标签增加home“我的主页”，/account默认home，未知section同样回退home，显式bookmarks/history/publications/likes兼容。主页从/users/{当前用户}/publications读取公开版本，内容链接公开详情；我的发表继续走/me/publications管理私有稿件。删除AccountView的“我的个人主页”侧栏块，公开主页入口移入home标题旁。新增AccountContent.test.ts验证默认公开列表、私人标签URL保留与旧响应隔离；浏览器profile-home.spec.ts核验空主页与真实公开列表、收藏隔离、键盘、刷新和手机。无API/权限/迁移更改。

2026-11-27局部精简：按用户反馈删除公开页侧栏人物关系、本人重复关注/粉丝链接和底部账户设置；资料区关系统计与编辑按钮保留。PortalLayout通过app/AccountMenu.vue提供仅头像的账户下拉，复用UserAvatar、/me/profile-summary与既有session.logout，不新增API或修改认证规则。键盘/外部点击/换页关闭、失败重试及换号头像旧响应由app/AccountMenu.test.ts覆盖，真实退出与手机验收见e2e/account-menu.spec.ts。

## 2026-11-27 人物关系与个人主页

AccountView与PublicProfileView共用RelationshipList.vue和FollowButton.vue；本人默认收藏，公开主页默认正式发表。关系统计进入分页搜索列表，URL沿原页面section/page/q；取消关注后空尾页回到有效页，统计从服务端刷新。按钮按访问者显示关注/回关/已关注/互相关注，自己的行只显示“我”。换主页/账号/卸载丢弃旧响应，失败局部重试；社区文章、讨论、评论头像补齐主页链接。

新增GET /users/{userId}/{following|followers}，PersonalCenterService.relationships分离viewer/owner，旧/me接口兼容。目标有效性、登录限制、非ACTIVE过滤、私人列表隔离与写入幂等沿既有规则。关系查询仍有逐行关系状态查询，不宣称消除N+1。新增Relationships.test.ts，既有account测试规则自动覆盖，无迁移或Test-Policy特殊规则。最终证据见本轮状态与验收记录。

2026-11-25第三轮：ArticleEditorView增加顶部保存入口与draftSaveState/Label，复用原save与上下文版本保护；saveBar测量实际高度供Markdown工具栏避让。未增加本地文章草稿或直接发布。ReferenceEditor沿原服务器字段、文献编号和审核引用，新增删除提醒。见[社区第三轮交付](../workflow/tasks/2026-11-25-community-round-three.md)。

2026-11-25：ArticleEditorView正文改用community/MarkdownEditor，复用策略与安全渲染，提供实时预览/分屏和选区工具栏。继续使用现有服务器草稿、额度、文献、版本锁、审核冻结与离开提醒，不新增文章本地草稿或改API。见 [社区第二轮交付](../workflow/tasks/2026-11-25-community-round-two.md)。

状态：已实现个人中心和基础文章流程；完整第三阶段社区尚未实现。既有详细设计：`docs/superpowers/specs/2026-11-18-personal-center-design.md`；验收快照：`docs/09-个人中心改版与验证.md`。

## 结构与数据

PersonalCenterController → PersonalCenterService / AvatarService；前端 AccountView、AccountSettingsView、PublicProfileView、ResourceView、ArticleEditorView、personalCenter.ts。前端 account 目录也包含身份页面，不把整个目录视为同一接口边界。

个人关系：user_follows（V4）、resource_bookmarks、resource_likes、user_resource_history；内容复用 content_resources/content_revisions 和 community_post_profiles。公开资料与本人收藏/历史分开；数据库返回 ID 按前端类型字符串处理。

## 流程与约束

用户概要/关注 → 本人列表或公开主页 → 资源详情/互动。文章在 `/me/articles` 创建和修改草稿，通过 submit/withdraw/revise 流程与通用审核关联，修订不直接覆盖原公开版本。具体可编辑状态由服务条件判定，不把第三阶段配额/文献设计当作当前能力。

收藏/点赞重复调用不重复计数；私有列表须由当前主体查询。知识资源能否显示依赖公共 PublishedKnowledge 和来源有效性，不能仅检查 resource.status；修改知识/来源时需回归个人列表。头像只经受控上传入口读取，不暴露本地存储路径。

## 接口与验证

入口：`/me/profile-summary`、`/users/{userId}/profile`、`/users/{userId}/follow`、`/me/{bookmarks|history|publications|likes|received-likes|following|followers}`、`/resources/{resourceId}`、`/me/articles`、`/me/avatar`。精确 DTO 在 account/api/。

测试 PersonalCenterIntegrationTest、personalCenter.test.ts、ArticleEditorView.test.ts；浏览器 personal-center.spec.ts。跨用户隐私、公开/待审版本、重复互动、来源停用及历史清理是主要回归点。标准测试脚本将 account/source/content/knowledge 合并选择，避免共享表规则遗漏。

## 2026-11-24 视觉入口补充

HomeView 改为编辑式首页，HomeContent 只在登录后用现有知识/社区列表接口读取公开预览；独立失败不互相遮蔽，账号变化与卸载沿 latestRequest 丢弃旧响应。新增 HomeContent.test.ts，已有account测试选择自动覆盖。个人中心仍是名片、收藏/历史/发表/点赞列表与辅助栏，不新增个人文档知识库接口；新样式在 home.css/account.css，公共图形与状态在 app/ui。所有业务、认证和原账户保持不变。

## 2026-11-25 首页第二轮优化

第二版已正式确认为全站视觉基准。细节定稿仅加强搜索主次层级、移动端辅助文字字号，并在 HomeContent.postPreviews 复用 communityExcerpt（Markdown 转纯文本、历史纯文本原样显示）；作者复用 UserAvatar，互动文案与评论入口沿社区。四个整区学习入口、空状态、知识卡片及紧凑预告已满足要求，保留原实现。验证见 docs/workflow/tasks/2026-11-25-home-polish.md。

保留第一轮本草风格，首页增加真实知识搜索和全区域可点击的学习入口。中医概念使用现有 CONCEPT，不新增基础理论分类。贡献 CTA 使用现有 contribution:submit，游客先登录、普通学习者查看资格、可提交用户进入工作台；资格状态由原 ApplicationsView 处理。

HomeContent 的知识与社区独立请求/重试，知识为空或只有一项时不与社区等高分栏；摘要列表无封面或来源名称字段，采用无图卡片并链接知识详情来源依据，不请求会记录浏览历史的知识详情来拼装首页。社区展示真实摘要、分区、作者及评论/点赞/收藏。新增 HomeView.test.ts，HomeContent.test.ts 增补加载隔离、重试隔离与换账户旧响应回归。无 API/角色/路由契约更改。
