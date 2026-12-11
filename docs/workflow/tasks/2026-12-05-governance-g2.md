# G2执行记录（2026-12-05，普通核心已完成）

用户授权下一阶段并明确D39动作/申诉主体；当前codex/governance-g2 / aed208bc，G1和此前文档未提交改动全部保留，G1生产462指纹核对一致。本包按[G2计划](../../superpowers/plans/2026-12-05-governance-g2.md)共同交付G2a/G2b，旧运行G1包在联合验证前保留，不提前开放只有处罚无申诉的接口。

证据统一ignored runtime/governance-g2。以下是分次结果，不把G1历史结果充作G2通过。

## 恢复与当前验证

- 按用户指定session-resume恢复：分支codex/governance-g2、HEAD aed208bc，G1及规划修改全部保留。D39两项已经确认，旧runtime进度“待确认”作废。恢复时裁决首次编译因不存在ApiException.notFound()失败，改为现有异常构造后初始决定1项通过（decision-second.log）。
- `test-backend.ps1 -TestPattern 'GovernanceNotificationIntegrationTest,GovernanceTimePolicyTest'`：5项通过，notification-clock-green.log。后续通知/时间与申诉核心合跑10项通过（workflow-second.log）；首轮1项仅因404错误Envelope.data是null而非MissingNode断言失败，HTTP404本身正确，修正测试，不改私有访问规则。
- `test-backend.ps1 -TestPattern 'CommunityGovernanceMigrationTest'`：2项通过（migration-first.log），空库/V27升级，117业务表、28迁移；旧通知/报告保持与跨案件/轮次约束验证。V28已经执行，不再原位修改。
- 扩展裁决/并发/G1兼容首次17项中16项通过，唯一失败为新测试误用了/resources/{id}/comments，项目实际入口/posts/{id}/comments，修正夹具；CommunityDecisionConcurrencyTest三项在该轮通过。随后CommunityDecisionIntegrationTest10项全部通过（extended-second.log），包含多案限制、禁用作者、评论计数、初次驳回后纠错隐藏、日历提醒幂等与无人不自动改判。
- `npm run test -- ...GovernanceWorkflow ...GovernancePages ...ReportDialog`：3文件9项通过；含409保留输入/同幂等键、退出晚响应拒绝、专业案件无普通入口、安全通知链接。随后新增通知跨账户专项，待完整前端覆盖。首轮前端vue-tsc/Vite构建通过；后续表单完善后的最终构建待执行。
- 已运行test-changed -PlanOnly，missingCoverage为空；共享公开可见性、operations通知、路由与迁移要求完整Java、完整前端/构建、AI和workflow。合并必要计划已启动，证据runtime/workflow/20261205-203633-430-c2446c38，当前不能宣称完成。
- 恢复后实测5177/8085/8004均无监听，MinIO19000健康；以前的“G1仍运行”只代表原会话记录，不是当前存活证明。联合验证后通过dev.ps1恢复服务，不提前开放半成品。无生产迁移、网络/TLS调整、已有账号改写或提交推送。

## 自审时的待完成项（以下由末段结果闭合）

自审发现纠错申请缺少提交时决定的持久关联：当前只校验decisionId，CORRECTION_REQUESTED事件未写已有typed decision_id，历史输出为null。待完整回归结束后，先加断言RED，再用既有事件复合外键保存原决定；不修改V28、不猜测旧记录。不并发Maven，完整回归基线与后续局部修复结果分开记录。

## 完整计划结果与自审补强

- runtime/workflow/20261205-203633-430-c2446c38完整计划通过：后端317项、0失败/错误/跳过，用时29:44；前端69文件322项通过、vue-tsc/Vite通过；AI62通过/10跳过；workflow74断言通过。对应最终状态以该目录result.json为准；后端是full-backend-inputs.json冻结的自审补强前版本，不声称已经覆盖后来添加的两项断言。
- 两项补强断言在后端结束后执行真实RED，`CommunityDecisionIntegrationTest#hideIsAtomicVersionBoundAndNotifiedWithoutRewritingPublication+correctionsPreserveClosedChainAndPrivateStanding`：2失败/0错误，原因为本人输出缺固定版本标识、纠错decisionId为空（review-red.log）。
- 后续窄修复：CORRECTION_REQUESTED写入既有typed decision_id，申请查询由该不可变事件关联投影原决定；不修改V28、不回填旧记录。固定原文查询复用已有固定版本函数，私人详情仅作者获得target，举报人无该字段；列表/详情提供目标版本身份，前端显示。相关后端27项、前端定向/构建正在补验，尚未据此宣称完成。

## 最终交付与验收

- 后端相关6类27项全部通过，`test-backend.ps1 -TestPattern 'CommunityDecisionIntegrationTest,CommunityDecisionConcurrencyTest,CommunityReportIntegrationTest,CommunityReportConcurrencyTest,GovernanceNotificationIntegrationTest,GovernanceTimePolicyTest'`（review-green.log，1:26）；覆盖新断言、G1固定原文、竞争/回滚/撤权、窗口和提醒。仅四个G2持久/读取函数及一处测试有自审后变化，无迁移/共享可见性/权限规则变化，不无依据重跑所有隔离迁移。
- 最终前端四文件10项通过（frontend-final-targeted.log），包括Workflow/GovernancePages/Notifications/PortalLayout；最终vue-tsc/Vite通过（frontend-final-build.log，19.29秒）。完整322项在前，目标版本/原文展示窄补验在后，分别保留。
- `mvn -B -f backend/pom.xml -DskipTests package`成功（package-final.log，7.470秒），随后verify_artifact.py匹配273 class、V27/V28、248最终后端/488生产输入；JAR SHA256 `76b57dd124500860963f564d3d8fc4b10a23b110a0adeec67abc98718bc11a93`。原完整后端输入另存full-backend-inputs.json，不覆盖历史适用性。
- `dev.ps1 start -BackendPort 8085 -FrontendPort 5177 -AiPort 8004`恢复三端readiness；重复start输出Already running并再次健康核对，日志dev-start-final/dev-recheck。实际库查询V28/117业务表；MinIO19000健康，原卷/凭据/网络/TLS保留，无生产部署或真实模型调用。
- Edge命令：三个专项community-governance-workflow/report/role-permission首轮2通过/1失败（browser-first.log/json），唯一失败为G2测试密码长度超过已确认10—12位策略；只修夹具，G2单独1项17.1秒通过（browser-second）。为让截图显示API纠错审理后的最新状态增加reload，精确定位遗漏“结果：”前缀导致补拍失败（browser-final，原trace单独保存）；修正定位后G2末次1项18.3秒通过（browser-delivery.log/json，output playwright-delivery）。不把这些分次结果拼成一次全绿。
- 浏览器覆盖隐藏/消息/作者固定原文、旧表单409保留、作者两轮与独立回避、调整后资源级隐藏、第二轮撤销后公开恢复、举报人仅本人补证、普通ADMIN拒绝、旧token撤权与页面清理。G1和圈子/置顶兼容两项保持首轮有效证据。页面异常数组为空；桌面、作者390px与治理390px截图已人工查看，无整页横向溢出，见browser-evidence。
- 自审问题已闭合，无新增未处理发现；API契约、模块入口、产品开放范围、测试策略及开发状态同步。仅完成G2普通核心；完整医学/高敏感复核、来源影响复核、账号处罚和G3—G6保留未实现。当前codex/governance-g2 / aed208bc，既有G1/规划和本包修改全部保留，未暂存/提交/推送。

完整必要回归与失败修复；最终JAR/输入匹配；G2真实Edge多角色闭环、G1和权限兼容、桌面/390px检查；本次差异审查、计划和根状态更新。当前开发范围仅G2普通核心，G3—G6、完整专业/高敏裁决及来源影响复核未实现。
