# 社区前台话题闭环

用户授权完成前台：发布选择、卡片Tag、独立聚合页。已明确话题可不选、最多5个，旧内容保持无Tag。保留所有既有修改，不提交推送。

必要支持：V17版本话题关联，讨论create/edit及ArticleInput追加topicIds；省略表示更新保留，[]表示清空。归档话题不可新选，既有选择可保留/移除。公开PostView/RevisionSource增加topics；GET/posts追加topicId，在计数分页前过滤当前有效公开版本；新增GET/community/topics/{id}/summary，复用公开资源、评论可见性。旧请求兼容。

页面沿现有暖白/草本绿；选择器按知识主题/具体对象分组、搜索/分页/已选删除；卡片与详情链接稳定topicId。独立页有话题介绍、真实总数、五目的切换与实际分页列表；无正式知识映射时不伪造关联。优先复用PostFeed和现有发布/审核/锁/幂等规则。

验收：讨论持久化/重复/归档/筛选；文章草稿、修订、冻结、审核前后公开隔离；统计不泄露草稿/下架/失效作者；前台迟到响应、错误重试、旧本地草稿兼容；实际浏览器桌面/手机与刷新。日志runtime/community-tags-*，执行后补准确结果。

## 实施与审查边界

已实现V17和版本关联、API过滤/统计、发布选择器、卡片/详情/审核Tag、讨论本地草稿和文章服务器草稿、稳定话题路由、目的筛选和真实空态。正式知识没有显式映射数据及维护功能，保持空态，不把同名搜索当关联。

话题数量用户已选择可不选、最多5个。旧客户端更新省略topicIds继承，[]清空；省略字段请求哈希与旧回执保持一致。归档话题不允许新增选择，既有历史选择可保留/移除。关联仅修订表，文章草稿不会改公开指针的Tag。首次后端RED因未知topicIds返回400；首轮27项通过。扩展6类83项82通过/1失败，错误在新用例用ADMIN账号审核，但ADMIN无community:moderate；改用事务内独立审核角色，不增加真实权限，补验结果待写。

首次前端专项暴露旧测试GET mock返回文章对象被选择器当列表，已加列表结构校验保持选择与错误重试；构建检查发现测试get().exists()类型错误，改find().exists()。失败记录保留，未当作通过。最终完整前端和构建另记。

新增cleanup-topic-post.py仅对新建TAG_UI_讨论停用，不删除正文/修订；校验本地隔离实例、数字ID、作者、时间和精确标题前缀，检查结果SUSPENDED。文章测试只删除自身新建未发布草稿，沿原版本锁。用户已有浏览器cookie/登录账户不替换。

## 最终验证与交付

- test-changed -PlanOnly：community-tags-plan.log。选择扩展社区发布/版本/审核、身份、知识审核隔离与个人文章调用者；没有修改AI、来源存储或网络配置，未重复无关AI/全来源组或全量空库重建。
- 首轮27项通过：community-tags-backend.log。六类扩展83项中82通过/1新增夹具失败：community-tags-backend-final.log；修正独立社区审核角色后话题7项全部通过（2分10秒，方法63.99秒）：community-tags-backend-recheck.log。不得记作同命令一次83项全通过。旧客户端省略哈希、归档保留/拒绝新选、重复去重、公开指针过滤、作者与评论者并集、冻结/修订隔离均有专项断言。
- npm --prefix frontend test -- --maxWorkers=1：58文件257项通过，650.56秒，community-tags-frontend-final.log。Vue测试stub/路由提示保留，失败历史不抹除。
- npm --prefix frontend run build：vue-tsc/Vite通过，Vite30.42秒，community-tags-build-final.log。新JAR -DskipTests package通过55.354秒；dev.ps1恢复5177/8084/8004、实际readiness UP，community-tags-{package,start}.log。skipTests只计打包。
- 按用户参考初始化15个主题/具体对象，经既有管理员话题API创建，只新增元数据；runtime/community-tags/initialized-topics.json与initialize.log，无账号/原话题状态改写，不添加业务示例帖子。
- npm --prefix frontend run test:e2e -- e2e/community-tags.spec.ts：修正后1项通过，场景21.3秒/含Edge启动1.1分钟，community-tags/e2e-recheck.log。首次e2e.log超时停在分区选择，实际精确getByLabel匹配数0，改按combobox可访问名定位并保持15秒动作/30秒导航限制，domcontentloaded后验证真实可交互控件；未延长超时。清理不会覆盖原错误。
- 实际讨论发布刷新后Tag仍在、Tag跳转独立页、五目的筛选/空态/返回、从话题页预选、文章草稿保存刷新、1440/390尺寸与pageerror为空均通过。topic-desktop/mobile、editor-desktop截图已目视检查；合成讨论1条已停用，未发布测试草稿已删除。目录15条启用，未伪造统计。
- 与前批community-purpose-data-after.json比较，187资源、198修订、153帖子档案、10旧分区的记录范围行数/SHA全部一致；data-after.json及final-manifest.json保存摘要/源文件哈希，不含正文或凭据。不扩称全库不变。
- 单代理范围自审：身份/权限、版本写入守卫、幂等兼容、归档竞争、公开统计范围、SQL参数、旧响应隔离与既有消费者核对完成；git diff --check退出0。V17只追加表，没有改既有迁移。通用测试规则覆盖新入口，无例外。
- 边界：正式知识关系管理/别名及历史内容人工归类仍待后续；当前知识关联空态诚实显示。未提交推送，保留全部前轮修改。
