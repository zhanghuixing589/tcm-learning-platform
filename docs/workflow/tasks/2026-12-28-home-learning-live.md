# 首页推荐与阅读自测联合验收

2026-12-28，main / df3702e8 未提交工作树。保留既有阅读自测、推荐与 QA 隔离变更。

## 问题定位

浏览器独立登录后可投稿，审核时曾遇到 404 和待审队列为空。15:05 复现的 traceId 是 417b6af5-9514-4904-b8e6-fb1fa6c2882f。QuestionBank.decide 的联合锁定查询未命中，同一请求完成时另查可见题目 3 项、有效授权 1 项。仅改成子查询仍可复现，数据库内部原因未证实。

QuestionBank 改为分开查已确认且范围非空的知识版本与题目，锁定题目后在同一事务核对专业范围、非本人和当前版本。ReadingQuizIntegrationTest 增加过期授权负例。reading.css 防止题型标签拆行。新增 HomeLearningBrowserTest、frontend/e2e/home-learning-live.cjs，同步模块、工作流、Test-Policy 及自检。诊断代码已移除。

## 复测记录

先用 ./scripts/test-changed.ps1 -PlanOnly 预览。按[验收说明](../README.md#首页与自测真实浏览器验收)使用隔离新库，内容、账号及授权为合成夹具，浏览器使用真实 Spring API。

- 首次修复后 15 项通过。移除诊断后 TCM_HOME_LEARNING_BROWSER=1，./scripts/test-qa-isolated.ps1 -TestPattern 'HomeLearningBrowserTest,HomeRecommendationIntegrationTest,ReadingQuizIntegrationTest,ProfessionalAuthorizationIntegrationTest' 26/26。两次主库指纹一致，已清理临时库。
- 三种题型独立投稿后连续刷新五次均 3 项，逐题审核后为空。手机 390px 首答 2/3，再练 1/1，历史两条。桌面 1366px 冷启动与有点赞偏好账号首条不同，隐藏、撤销、点击及入库归因通过。
- frontend 下 vitest run --maxWorkers=2 --minWorkers=1 src/modules/learning src/modules/account/HomeContent.test.ts 16/16，npm run build 通过。./scripts/tests/workflow.Tests.ps1 116 断言通过。未跑全量 E2E、AI、长期并发或用户效果实验。
- 证据在 runtime/verify50-{split,final,front,build,policy}.log、runtime/home-learning-step.log 和 runtime/learning-preview 下的 review、questions、answers、history、recommendations 截图。

## 开发库迁移

先独立打包并核对 V50、QuestionBank、HomeRecommendations。保留旧 JAR，停项目应用后用 mysqldump 单事务备份，含历史共 174 张表。核对表清单、备份结尾与哈希。受限备份在 runtime/upgrade-v50-20261228-144820，仅本机保留。未演练恢复。

通过 scripts/dev.ps1 启动新包。15:18 项目 tcm_stage_one 从 V49 仅追加 V50 reading quiz。独立执行备份目录下 verify.py verify，50 条迁移成功、0 失败，173 张业务表行数一致，4 个新增列和 READING 约束通过。后端 8085 readiness UP，前端 5177 首页和 /learning 返回 200，未登录访问两项历史接口均为 401，内部 AI 8004 已启动。

没有往开发库导入验收数据。开发库当时没有已发布知识、文章或讨论，下一步在正式内容发布后走查真实首页和自测入口。
