# 首页推荐交接（2026-12-28）

main / df3702e8。采用 DECISIONS“门户首页推荐”。原有未提交阅读自测、V50、QA 隔离修复以及开发状态和工作流说明均保留。本轮无迁移、独立页面或社区频道变更。实施规则见[模块说明](../../modules/recommendation.md)，接口见[首页推荐](../../../contracts/home-recommendations.md)。

## 变动与验收

- 后端 recommendation/HomeRanking、HomeRecommendations、RecommendationController，测试 HomeRecommendationIntegrationTest。复用已有策略、推荐、反馈及行为表，按当前公开范围与本人最近 30 天有效关系生成两条推荐。动态依赖社区治理、激活账号、拉黑、阅读、点赞、收藏。无候选显示空态。
- 前端 modules/account 的 HomeContent、HomeView、home-design.css、useHomeFeed、homeRecommendations、HomeContent.test.ts，浏览器 frontend/e2e/home-recommendations.spec.ts。知识区和原始首页布局保留。同步产品、决策、模块索引、架构、数据库、计划、契约及 Test-Policy 和工作流自检。
- ./scripts/test-changed.ps1 -PlanOnly 预览含上轮 V50 等累计变动，见 runtime/home-rec-last-plan.log。按当前新增依赖补测安全与共享读取，不重复跑未修改的迁移、AI、真实模型或全站 E2E。./scripts/tests/workflow.Tests.ps1 115 断言通过。
- ./scripts/test-qa-isolated.ps1 -TestPattern 'HomeRecommendationIntegrationTest,CommunityArticleIntegrationTest,CommunityWorkflowIntegrationTest,IdentityIntegrationTest,PersonalCenterIntegrationTest,CommunityReportIntegrationTest' 88 项通过，runtime/home-rec-java.log，主库指纹一致、隔离库清理成功。审查发现按天同分时按 ID 可能覆盖发布时间，已改为保留输入发布时间的稳定排序并补回归。
- 首次前端专项的切换账号测试在旧账号触发降级前切换，导致首次桩响应实际发给新账号，现等待首次请求发出后再切换。./scripts/test-module.ps1 -Module all -Layer frontend 初跑 425 通过、3 项超时（账号管理与资格申请，均超过 5000ms），runtime/workflow/20261228-143140-644-0679890b。降低并发，不改超时阈值，vitest run --maxWorkers=2 --minWorkers=1 src/modules/admin/AdminUsersView.test.ts src/modules/account/ApplicationsView.test.ts src/modules/account/HomeContent.test.ts 共 27 项通过，runtime/home-rec-slow.log。
- 浏览器首轮把前端地址 /community/posts 当作 API，修正为 /posts 后，E2E_BASE_URL=http://127.0.0.1:5198 下 playwright test home-recommendations.spec.ts 两项通过，runtime/home-rec-edge2.log。Edge 1366/390，合成 API 覆盖手机首屏未曝光、滚入、隐藏、撤销、切换最新、点击跳转。测试站已停止。未做实际多人浏览器联调、用户效果实验、真实大数据量压测。未向主库写入示例内容或重启主应用。

## 最终复测

- ./scripts/test-qa-isolated.ps1 -TestPattern HomeRecommendationIntegrationTest 7/7，runtime/home-rec-final-java.log。两次隔离回执均为主库指纹一致、清理成功。按用例去重为 89 项后端通过，并非全量 Java。
- frontend 下 npm run build 通过（runtime/home-rec-build.log），vitest run --maxWorkers=3 --minWorkers=1 复跑全部前端 87 文件 428/428 通过（runtime/home-rec-vitest.log），未调整测试超时。git diff --check 通过。
- 后续在有合格文章和讨论的授权环境验证不同账号的实际排序及反馈，不预填真人数据。效果比较需另行组织真实样本与统一对照。
