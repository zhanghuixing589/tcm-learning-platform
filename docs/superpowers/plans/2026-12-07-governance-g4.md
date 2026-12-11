# G4 Implementation Plan

执行方式：按用户已批准设计在当前会话单代理执行（executing-plans），保留已有工作区，不默认另起worktree或代理，不提交推送。

**Goal:** 完成独立专题圈的资格、申请、普通处理、成员、帖子、政策与观察期闭环。

**Architecture:** 五目的及话题不变，追加独立圈子实体。复用G3纯风险评估、社区事务幂等、现有公开可见性、通知与账号禁用入口；申请材料、统计依据均冻结保存。

**Tech Stack:** Java17/Spring/JDBC/MySQL8/Flyway，Vue3/TypeScript，JUnit/MockMvc、Vitest、Playwright Edge。

## 执行清单

2026-12-11：T1—T9已完成并验收。精确命令、分组结果、历史失败、环境边界、最终浏览器和数据指纹见[交付记录](../../workflow/tasks/2026-12-07-governance-g4.md)。后端367项为分组取最终通过结果，不能解释为一次完整全绿命令。

- [x] T1 保存开始前输入快照；新增自有UUID库集成测试，HTTP资格/申请/私有隔离先RED；新增政策/观察结果及并发行为用例。
- [x] T2 追加V33：circle/policy/head/application/member/evaluation/event及帖子关联/圈内置顶约束；验证空库与V32升级保留原始数据。圈名全局唯一，申请私有，原sections不变。
- [x] T3 后端domain CirclePolicy、infrastructure CircleRepository/Locks、application CircleService/ApplicationService/EvaluationService及scheduler、api CircleController。资格和普通直建在账号锁内；批准前重新核验，专业/高敏感无普通放行，撤回/版本冲突/幂等与回避真实生效。
- [x] T4 给POST增加可选circleId并保留兼容构造函数；帖子流增加circle筛选；创建/编辑/评论/置顶/风险旧回写检查圈可写；圈内只读不阻断删除/举报/申诉。所有关联写入统一账号→圈→分区→资源锁序；禁用在已有identity事务撤销成员和圈主并暂停观察时长。
- [x] T5 可控Clock到期统计保存成员/作者/当前有效公开修订集合和举报依据；5/3/3/5、举报暂缓、首次延期、二次归档、重复扫描/通知幂等、无主暂停；公开只返回汇总。
- [x] T6 前端圈子API/类型及组件RED；社区独立入口、目录/详情/申请、本人申请和治理普通处理、ADMIN政策管理、发帖可选圈子、个人中心圈子及原分区保留。加载/失败/403/409/旧响应、桌面390px保持真实。
- [x] T7 同步契约、模块索引、测试策略及对应文档；PlanOnly后按迁移/身份/共享依赖补齐测试。完整后端使用隔离环境和合适连接池预算，避免把合成资料写入清理后的业务库。
- [x] T8 必要后端/前端/AI/workflow检查、最终JAR/源码匹配、scripts/dev.ps1启动复用、真实浏览器必要链路；自审修复后仅补验影响范围。
- [x] T9 更新DEVELOPMENT_STATE及执行记录，区分成功/失败/跳过/未验证；G5/专业最终处理关闭，留下真实下一步，不提交推送。

测试命令入口：`scripts/test-changed.ps1 -PlanOnly`、`scripts/test-backend.ps1 -TestPattern CommunityCircleIntegrationTest`、`scripts/test-module.ps1 -Module community -Layer frontend,ai`；以本次风险审查确定最终必要集合，不用定向命令绕过迁移/权限回归。新增迁移后的旧测试表数/版本断言仅按最终schema改变更新，保留明确旧target的边界断言。

具体需求/验收逐项见已批准spec第1—7节。分区/资源/评论/风险放行/禁用调用者属于T4；私有统计与并发成员变更属于T5；新增错误/权限/前端消费者属于T7，均不可省略。
