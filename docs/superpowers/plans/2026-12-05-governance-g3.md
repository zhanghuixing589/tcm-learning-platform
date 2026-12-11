# G3风险分流实施计划

> 使用executing-plans按步骤单代理执行；遵循AGENTS，不默认子代理/额外工作区，不提交推送。

**Goal:** 实现D40的风险政策快照、候选隔离、普通人工处理及真实前端。

**Architecture:** 独立风险domain/application/infrastructure/api，复用版本指针、WriteGuard、通知和G2案件；不混入文本额度政策。

**Tech Stack:** Java17/Spring/JdbcTemplate/MySQL Flyway、Vue3/TypeScript、Vitest/Edge Playwright。

依据[设计](../specs/2026-12-05-governance-g3-design.md)、原第二批G3和D40。当前codex/governance-g3/aed208bc；488项G2生产输入匹配，全部既有修改保留。迁移只追加V29起，不改V28。

## Task 1 规则与政策

- [x] CommunityRiskEvaluatorTest真实RED，再实现domain/CommunityRiskPolicy与CommunityRiskEvaluator严格解析、字面条件/例外、多规则优先和不可变结果。
- [x] contracts/community-risk.md定义DTO/状态/幂等/权限/错误；政策HTTP、快照与隔离测试先RED。
- [x] V29追加风险政策/唯一头/评估/命中/事件及精确权限，类型化目标版本外键/活动任务约束；初始空规则。空库/V28升级保持旧数据测试。
- [x] application/CommunityRiskPolicyService、infrastructure/CommunityRiskRepository及api/CommunityRiskPolicyController实现创建/启用/审计。

## Task 2 提交与候选

- [x] HTTP先验证首次/编辑HOLD、WARN公开、例外、候选不可公开和重放。
- [x] CommunityRiskSubmissionService统一评估；PostService/CommentService及ArticleService提交点接入，保留额度、幂等、权限和锁序。
- [x] 追加资源候选指针并复用评论候选指针；作者撤回/新版本重提并重查，冻结正文不可改。DTO/前端类型追加元数据，未命中兼容既有调用。

## Task 3 私人读取与人工处理

- [x] 先覆盖作者/无权/普通ADMIN/独立回避、专业门禁、相反并发/回滚、旧政策/候选回写。
- [x] CommunityRiskReviewService、CommunityRiskController提供本人记录/撤回、治理队列/普通处理及WARN关联G2固定公开案件。
- [x] 释放前重查作者/分区/父帖/基准/删除/G2限制/活动政策；处理/通知/回执原子。ARTICLE不直接发布、不重开旧审核。

## Task 4 前端

- [x] 风险API类型；GovernancePolicyView、MyRiskSubmissionsView、RiskQueueView/RiskReviewView及按权限入口。
- [x] DiscussionEditorView/CommunityReader评论接真实暂存与私人链接；补409留输入/403净化/晚响应/候选隔离组件测试，不重构首页。

## Task 5 验证与交付

- [x] test-changed -PlanOnly审查共享公开可见性/迁移/权限/契约，补Test-Policy与workflow后执行稳定版本的完整必要计划，不并发Maven。
- [x] 最终JAR/输入/实际库版本表数匹配，dev.ps1复用原DB/MinIO/凭据/网络恢复三端。
- [x] Edge多角色HOLD/WARN/例外/旧版/释放/退回/专业等待/撤权与G2兼容、桌面/390px。
- [x] code-review；模块/契约/产品/DEVELOPMENT_STATE及准确命令/失败/最终补验更新。只完成G3核心，不宣称完整专业审核或G4—G6。

2026-12-06 D40核心范围已验收；准确分次结果与首轮失败见docs/workflow/tasks/2026-12-05-governance-g3.md，不能将勾选理解为专业最终放行或G4已实现。
