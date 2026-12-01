# 科普社区四标签与帖子边界（2026-12-01，D33）

## 用户要求与方案

用户确认当前视觉，要求社区仅作帖子社交，将全部内容/科普文章/学习讨论改为推荐/关注/最新/热门，算法后续完善。以提供的图04作为导航参考，不另做三栏重构。查明PostFeed被社区首页、分区与话题复用；既有API支持type=POST和NEWEST/LATEST_REPLY，没有关注流或热度排序。

推荐暂用现有最新帖子，保留最近回复；最新固定NEWEST。关注/热门可切换，明确待开放，不用普通列表冒充算法结果。搜索、分页、重试、分区/话题条件、发布权限沿用原实现。文章实体与私人管理/审核/阅读保持，不迁移数据、不修改科普中心服务。

## 实现与自审

- PostFeed四标签与aria-pressed，列表统一POST；切换清列表/loaded事件并invalidate，阻止晚到旧响应污染占位或新列表。关注/热门不请求服务器，有“先看最新帖子”返回入口。
- CommunityListView移除文章工作空间入口；其他原文章入口保留，未改全局导航或后端。话题summary仍是历史公开内容汇总，不当作帖子分页total。
- 最新隐藏排序选择器，搜索填满该列；community-center.css沿既有手机换行，其他排版/配色保持。
- communityUi.test.ts同步四标签、POST、分页搜索与错误重试，新增旧响应/占位不请求断言。community-experience.spec.ts同步发现页帖子数量/标签，但没有执行其全发布审核流程。
- 无后端/API/权限/迁移/依赖变化，contracts与Test-Policy无需更改；索引、产品、设计、模块与旧设计任务关联当前规则。

## 本次验证

- scripts/test-changed.ps1 -PlanOnly：计划见runtime/community-social-tabs/plan.log；工作区包含前轮大量后端变更，不能用旧diff要求重跑所有无关后端。本次仅前端呈现与现有查询参数，覆盖共享消费者并运行完整前端。
- 定向3文件16项通过（2.88秒），targeted.log。
- 首次完整前端62文件，57通过/5文件失败，267项通过/6超时；全部为默认并行下5000ms超时，涉及AccountMenu/AdminUsers/Applications/KnowledgeList/KnowledgeTaxonomy。未扩大超时，保留frontend.log，降低并发后另行记录结果，不将首轮冒称通过。
- vue-tsc与Vite构建通过（Vite27.18秒），build.log。
- 限制并发后npm --prefix frontend test -- --run --maxWorkers=2：62文件273项全部通过（75.76秒），frontend-limited.log。未改断言或扩大5000ms超时；原6项超时在该运行全部通过，支持并行资源争用判断，不将初轮失败抹去。
- 真实Edge专项community-social-tabs.spec.ts一项通过（场景24.1秒/总58.7秒），browser.log。无模拟接口，无写入；检查四标签、所有请求type=POST、关注/热门无请求及不残留列表、搜索空态、NEWEST与LATEST_REPLY、分区往返，1440/1024/768/390/320无整页横向溢出，pageerror为空。browser-summary.json与desktop.png/mobile.png留存，截图已目视检查。

未重跑后端/AI或完整发布审核E2E，未创建业务帖子/改动既有内容。工作区原修改保留，无提交推送。推荐/关注/热门服务与算法属于后续工作，不声明本次已实现。

本次自审未发现需阻断问题：POST由服务端筛选，未将当前页过滤后假作完整分页；占位不发请求，切换清除列表与作者、旧响应失效，权限和原文章服务均未修改。git diff --check通过。文档编写曾遇PowerShell向Python管道的编码错误，未执行任何写入；改用apply_patch完成，无相关产品代码改动。
