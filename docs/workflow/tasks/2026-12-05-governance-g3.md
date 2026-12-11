# G3执行与验收记录（2026-12-05开始，2026-12-06完成）

用户授权继续G3并异步确认D40，当前codex/governance-g3/aed208bc，全部G1/G2/规划未提交修改保留。起点G2最终488生产/248后端输入、273class JAR核对一致，未提交推送，无默认子代理或额外服务。

依据[G3设计](../../superpowers/specs/2026-12-05-governance-g3-design.md)与[G3计划](../../superpowers/plans/2026-12-05-governance-g3.md)。证据统一ignored runtime/governance-g3；当前尚无G3业务通过证据，不能复用G2结果称G3完成。

## 已开始的验证

- 风险领域测试先因测试var复合声明语法错误编译失败，修正后确认缺少风险领域类的RED（evaluator-red-missing.log）。实现期间同类var声明在新生产文件中再次出现，停止原样重试并改为显式List类型；最终CommunityRiskEvaluatorTest7项通过（evaluator-second.log）。首轮语法失败不算功能RED。
- CommunityRiskPolicyIntegrationTest在无接口时2项HTTP404真实RED（policy-http-red.log）；V29与政策Controller/Service/Repository接入后，领域7项＋政策2项共9项通过（policy-first.log，44.978秒）。验证ADMIN配置/治理员拒绝、创建不启用、启用旧锁409、幂等及文本额度不受影响、只对显式输入作私有预览。
- V29已在项目私有测试库成功应用，不再原位编辑。新增5表为政策、唯一头、评估、命中、事件，初始空规则与独立配置权限；普通发布/候选人工处理尚未接入。空库/V28升级及错版本/错目标/活动唯一/角色边界的CommunityRiskMigrationTest已启动（migration-first.log），尚待结果。
- 起点系统仍是G2已验收JAR；本包尚未打新运行包或声称G3联合验收完成。后续还需候选隔离、私人读写与治理处理、前端、必要完整回归、最终JAR/Edge及状态交接。

## 2026-12-06恢复与补齐

核对分支/HEAD/全部未提交状态，按session-resume纠正根状态。历史日志core-and-g2-second.log为后端28通过；frontend-submission-first.log为3文件27通过，均只代表其当时输入。新增文章提交检查与评论删除测试：首轮文章夹具无投稿角色403，修正仅新合成作者后，真实缺风险ID与删除仍HELD的RED保留resume-boundary-red-second.log；修复后相关3类20项通过（resume-boundary-second.log，24.777秒）。一次未加引号的多类TestPattern被PowerShell展为空格，未执行测试，错误保留resume-boundary-first.log，不算业务失败或通过。

风险页面测试先缺模块RED；首次生成脚本因Python3.9源文件读取编码报错且未生成文件。文件UTF-8严格解码有效，改为显式read_text/compile后执行；RiskPages3项通过（risk-pages-third.log），RiskPolicy创建不启用1项＋页面3项通过（risk-ui-first.log）。第一次构建发现Post.publishedAt真实可null而时间组件只接受可选string，修正读取后第二次vue-tsc/Vite构建通过（resume-build-second.log，Vite19.06秒）。不把首轮失败隐藏或说一次全绿。

新增CommunityRiskConcurrencyTest：真实相反处理仅一次200另一次409；通知异常后公开头/事件/回执回滚，重放仍校验即时角色，2项通过（concurrency-first.log）。同轮迁移新夹具误用author_id列，改user_id后发现还需community_post_profiles父行，已按真实外键补前置；前两次迁移错误保留，不称通过。后续风险处理集成10项通过（resume-review-second.log），覆盖WARN零举报关联G2、回避、作者资格/分区失效和事件分页。迁移结果待完整计划最终确认。

契约已补提交/私有记录/处理/重查、ARTICLE边界、事件分页与权限；MODULE_INDEX、community模块、Test-Policy与workflow同步G3专项/共享前端消费者。V29五表、V30 public_floor、V31资源候选指针追加且不改旧版本。设计原先误认为资源已有候选指针，已按代码事实纠正，并以V31落实，不静默改旧迁移。初始无医学词表、专业放行关闭。

MinIO经项目dev_minio.py start复用原卷/凭据，未打印凭据。最终输入指纹final-inputs.json已记录；test-changed最终PlanOnly缺覆盖项为空，完整计划runtime/workflow/20261206-152138-841-800ddbc5运行中，workflow75通过，其余结果、最终JAR、Edge、差异审查尚待完成。尚不计G3验收完成。

## 最终验收（2026-12-06）

D40核心范围全部实现；不计专业最终放行、旧ARTICLE新审核、G4—G6为本包完成。前面的检查点按当时时点保留，当前结论以本节和DEVELOPMENT_STATE为准。

### 必要回归与补验

- `scripts/test-changed.ps1 -PlanOnly`：完整保守计划，missingCoverage为空；共享公开可见性、权限、迁移、契约和动态消费者均纳入。`scripts/test-changed.ps1`证据`runtime/workflow/20261206-152138-841-800ddbc5`：workflow75断言通过；完整后端344项335通过、1失败、8错误，24:35。后端失败后原runner未执行前端/AI，不把未执行说通过。
- 首轮旧CommunityConcurrencyTest仍按POST/资源ID断言回执，且清理自身固定版本前未清理新增风险外键。仅修正合成夹具的子记录清理顺序、候选指针及RISK_POST/评估ID断言，未放宽生产外键或并发断言。CommunityMigrationTest一项在V1创建隔离库时遇SQL1025；server.log同时间明确OS32文件占用，具体占用程序未确认，未改系统/杀未知进程。新UUID隔离库串行补验该项通过12.96秒，旧并发16项通过。
- `scripts/test-backend.ps1 -TestPattern 'CommunityConcurrencyTest,CommunityMigrationTest#cyclicLegacyReplyFailsBeforeRemovingOrOverwritingBodies,CommunityRiskReviewIntegrationTest'`：30项29通过/1规范化规则键快照真实RED（review-backend-red.log）。其中新增G2整条限制/删除回复对象阻止候选发布均通过。
- 修复规则键规范化后原始规则快照丢失，并结构化返回治理证据；`CommunityRiskReviewIntegrationTest,CommunityRiskSubmissionIntegrationTest,CommunityRiskConcurrencyTest,CommunityConcurrencyTest`最终35项通过（final-backend-targeted.log，59.076秒）。再发现NO_ACTION筛选错误排除已结束WARN，单项真实RED（review-queue-red.log）后修复为保留已结束WARN而排除未命中提交；CommunityRiskReviewIntegrationTest最终14项通过（final-read-queue-second.log，50.398秒）。一次PowerShell引号使修复未写入，随后测试仍失败，保留final-read-queue.log，不计修复或通过；确认文件实际变化后才重跑。
- `scripts/test-module.ps1 -Module all -Layer frontend,ai`证据`runtime/workflow/20261206-153207-029-c7f0964d`：72文件330项前端、vue-tsc/Vite、AI62通过/10跳过。后续动作保留修复的5文件33项通过（final-front-targeted.log），证据隔离展示的2文件8项通过（final-risk-evidence-ui.log），最终vue-tsc/Vite通过（final-build-evidence.log，Vite10.75秒）。保留分次输入，不宣称全部最终代码一次全绿。

### 本次差异审查

单代理检查新增与修改文件、调用者、私有/公开投影、权限/回避、事务/锁序/幂等、旧政策/候选回写、迁移与失败状态。发现并处理：

1. GovernancePolicyView按数组长度生成默认ID，删行再加会冲突；真实RED后改为选择未占用标识，RiskPolicy测试通过。
2. RiskDetailView刷新时临时空数据会将RETURN重置为RELEASE；真实RED后保留仍有效的处理意图和理由，换身份/对象才清除，RiskPages测试通过。
3. CommunityRiskRepository用原始JSON键匹配已规范化键，造成rule_snapshot为JSON null；真实RED后用同一规范化方式定位并保留原快照，缺快照主动失败回滚。治理API提供结构化规则/例外/证据，作者不返回内部材料，HTTP和组件隔离测试通过。
4. CommunityRiskReadService的NO_ACTION筛选无法找回ACKNOWLEDGE后的WARN；真实RED后修复，未命中普通提交仍不混入治理记录。
5. 评论删除关闭未处理风险记录；ARTICLE退回/撤回同步结束旧待审任务；删除目标、资格/分区失效、G2独立限制、历史专业类别、旧回调均不能借候选公开绕过。相关用例通过；无新处罚动作或专业放行口。

修复后无已知阻断本包交付的问题。残余边界是明确关闭的专业最终审核/ARTICLE新审核/G4—G6；OS32具体外部占用者仍未确认，但原失败项已在新隔离库通过，未以业务代码掩盖环境问题。

### 最终包与真实浏览器

- Maven `-f backend/pom.xml -B -DskipTests package`通过（final-package.log，7.887秒）；verify_artifact.py逐字节核对304 class及29 SQL迁移。SHA256：ff8c22cdd5ad7d0791365869f7a3d3311a474c8626317f92237584916076f45e。原始535项输入清单final-inputs.json与审查后final-verified-inputs.json分开保留，变更10项均有相应补验。
- 首次停止旧服务遇启动时间不可读：CIM确认8条记录全部失效，其中PID已复用为系统进程。端口确认空闲后只归档/移除自己的runtime服务记录，未终止未知进程、未修改共享停止脚本。随后dev.ps1恢复5177/8085/8004并readiness，保留原私有MySQL、MinIO19000卷/凭据及网络。
- Edge G3首轮评论重提后过宽URL断言提前通过，尚未等异步提交完成就查数量；修正为等待新检查ID和新原文。第二轮单一合成作者在一分钟内超过既有限频429；专业/WARN场景改用另一合成作者，未改生产限频。第三轮1项12.7秒通过（browser-third.log/json），覆盖配置创建不启用/独立启用、HOLD私有、普通发布、旧公开版保留、RETURN、过期表单409保留输入、例外、评论撤回新版本重提、专业等待/无放行、新政策重查且专业类别不可清除、WARN关联G2、ADMIN/他人隔离和旧token撤权。结束恢复原空政策。
- Edge兼容三项29.3秒通过（browser-compatibility.log/json）：G1固定版本举报/私有/409/撤权，G2普通裁决/通知/独立两轮申诉/补证/撤权，既有圈子/置顶/旧ARTICLE暂停。未默认全量E2E或真实模型调用。
- browser-evidence下policy-desktop、author-mobile、review-mobile截图已逐张检查。作者390px脚本确认无横向溢出，治理390px视觉检查布局完整，页面异常收集为空。兼容截图另存compatibility-evidence，未覆盖G3证据。
- 实际库31成功迁移、122业务表，原活动政策规则0已恢复（final-db-proof.json）。git差异格式检查通过。未提交、未推送，保留全部开始前修改；下一阶段另行授权。
