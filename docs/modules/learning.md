# 阅读后自测

2026-12-28 按用户确认调整 M3。前端 modules/learning 与知识详情联动。后端 learning/LearningController、QuestionBank、ReadingQuiz，见[接口](../../contracts/reading-quiz.md)和 [V50](../../backend/src/main/resources/db/migration/V50__reading_quiz.sql)。

- 登录后阅读当前知识，有合格题目才显示入口。可略过，无自动完成、报名、打卡或进度。个人菜单进入 /learning 查看本人已提交记录。
- knowledge:submit 在知识详情点“为本条出题”，提交独立 QUESTION 及选项、答案、解析，绑定该知识的当前发布版本。本人在“我的投稿”看状态。审核者从“题目审核”核对原文、答案和解析后写意见通过或驳回。须 knowledge:review、关联知识或修订提案的已确认专业范围和现行授权，排除本人投稿。无可核验范围时不允许通过。
- 复用 content_resources、content_revisions、question_profiles、question_options、question_knowledge_links。每轮抽取至多 3 题，复用同题集 READING 模板及 assessment_questions。quiz_attempts 按本人请求键去重。quiz_attempt_items 分开存公开与私有快照。一次提交全部选择，quiz_attempt_answers 存提交答案，不做课程暂存。单选和判断唯一正确，多选集合相等才得分。锁定本人作答后一次评分，更新 user_wrong_questions。再练从本人原记录错题新开一次，retry_of 区分，不改旧分。
- 知识换版、停用、证据失效或题目不可用时停止出题和提交，历史仅展示结果。无题不填充示例。不自动发布任何医学题目。
- 验证入口为 ReadingQuizIntegrationTest、ReadingQuiz.test.ts、frontend/e2e/reading-quiz.spec.ts（合成响应）。学习专题、卡片、报名和课程进度等 V1 表保留未启用。

## 联合验收

[HomeLearningBrowserTest 与 home-learning-live.cjs](../workflow/README.md#首页与自测真实浏览器验收) 通过独立登录会话验证投稿、范围审核、移动端新作答与错题再练、不同画像的首页排序、负反馈与点击。
