# 科普投稿正式专业领域目录（2026-12-06，D41；2026-12-07验收完成）

用户纠正“翻译测试名称”为“采用真正医学专业领域”，并明确采纳12类：中医基础理论、中医临床基础、方剂学、中医诊断学、中医内科学、中医外科学、中医骨伤科学、中医妇科学、中医儿科学、中医五官科学、针灸推拿学、中药学。保留codex/governance-g3 / aed208bc所有G1/G2/G3未提交修改，不提交推送。

## 实现与边界

V32只增加独立professional_domains记录，空关键词、无授权。GET /professional/submission-domains按首批代码顺序返回当前启用项；匿名/失效401。原完整目录、审核读取和既有测试领域active/keywords/授权关系不改。新目录不会把测试审核资格变成正式医学资格。

ScienceEditorView使用新目录，12类按网格显示。旧修订含目录外ID时提醒重新核对；新修订只提交当前所选正式ID，旧固定版本不改。原医学说明和其他元数据保留。专业归类与免审仍走既有人工门禁，没有自动放行或新判定词。契约见contracts/professional-submission-catalog.md，实施计划docs/superpowers/plans/2026-12-06-professional-submission-catalog.md。

## 已有验证

- 新HTTP接口先404真实RED（backend-red.log），组件先两项真实RED（frontend-red.log）。ProfessionalAuthorizationIntegrationTest和V31升级专项共12项通过（backend-first.log，1:15），验证12项中文目录、旧完整目录仍可读、匿名拒绝、无自动授权，以及旧领域/关键词/授权原样保留。
- 增加正式名称后，原授权测试夹具会与“中医诊断学”唯一名称冲突；只给新测试夹具名称加唯一后缀，保留原关键词与场景，不改现有数据库领域。
- 前端首轮相关13项12通过/1HTTP mock配置断言错误（frontend-first.log）；修正为验证实际路由，最终13项通过（frontend-second.log，3.01秒）。vue-tsc/Vite通过（build-first.log，Vite12.98秒）。未把夹具/断言错误当作业务RED或一次全绿。
- 新JAR打包通过（package-first.log，4.849秒），304 class及30 SQL迁移与编译/源码逐字节一致（artifact-final.json）。SHA256 a3dd2ac4ddea69c4326a77858abd4f6c1919d99017f118476896f0cb58e06db1，537项输入指纹inputs-before-full.json。dev.ps1恢复5177/8085/8004，保留原MySQL、MinIO卷/凭据和网络。
- 真实Edge 1项8.1秒通过（browser-first.log）：目录12项准确中文、无旧测试名、勾选ID与接口一致、匿名401、手机勾选状态保留且无横向溢出、页面异常为空。browser-evidence/domains-desktop.png与domains-mobile.png已逐张检查。
- 12月6日最终PlanOnly为完整保守计划，missingCoverage为空。当时记录完整必要计划runtime/workflow/20261206-170334-457-46608394运行中，workflow75断言通过；最终失败及后端补验结果在12月7日恢复时找回，详见下节，不再作为仍在运行的任务。

证据统一位于ignored runtime/professional-submission-catalog。无正式生产部署或真实模型调用。

## 2026-12-07 恢复核对与补齐验收

用户使用session-resume明确要求继续未完成任务。核对当前分支/HEAD仍为`codex/governance-g3` / `aed208bcdb2b4d8ff449909547388905ac22a9e4`，所有既有业务修改保留。本轮续做D41最后一项验收，不自行进入G4，不替代《伤寒论》的独立运营/专业审核。

### 找回的实际结果

- `runtime/workflow/20261206-170334-457-46608394/result.json`实际为failed：workflow75断言通过；后端350项中337通过、0断言失败、13错误，前端/AI因顺序中止未执行。原“运行中”是过期状态。
- 两个迁移错误分别为`CommunityGovernanceMigrationTest.upgradeFromV27PreservesIntakeAndAddsWorkflowConstraints`及`RolePermissionMigrationTest.upgradesV24SplitPinWithoutMigratingAccountsOwnersOrLegacyReviews`，均在V1文件重命名阶段失败。隔离MySQL的server.log在对应时刻记录Operating system error 32，说明文件被其他程序占用；具体占用者未查明，不能认定是杀毒软件。其余11项SourceWorkflowIntegrationTest因Too many connections导致上下文启动失败，不是业务断言失败。
- 找回此前未记入状态的`backend-failure-followup.log`：两个原失败迁移方法及11项SourceWorkflowIntegrationTest全部通过（13项，1:37）。因此此前完整后端范围已经分次补齐，不能称350项单次全绿。
- 当前按原输入集合重新核对：537项源码/配置/依赖指纹全部一致，且无新增或删除输入，见`resume-input-verification-20261207.json`。JAR核对304 class、30 SQL迁移与当前编译/迁移字节一致，SHA256仍为`a3dd2ac4ddea69c4326a77858abd4f6c1919d99017f118476896f0cb58e06db1`。复用12月6日后端分次结果和真实Edge1项8.1秒及桌面/390px截图，不将历史验证改写成本轮重跑。

### 本轮验证与差异审查

- `./scripts/test-changed.ps1 -PlanOnly`退出0，missingCoverage为空，见`resume-plan-20261207.log`。按已完成证据补齐缺失的全前端/构建/AI层，不再次运行整套后端。
- `./scripts/test-module.ps1 -Module all -Layer frontend,ai`退出0，证据目录`runtime/workflow/20261207-163210-525-3cb21503`的result.json为selected-checks-passed：前端73文件335项通过（142.66秒），vue-tsc及Vite生产构建通过（Vite1分21秒），AI62通过/10跳过（24.75秒）。保留原Vue测试夹具路由/组件警告和Starlette依赖弃用警告，未扩大本次修复范围；跳过项不计通过。
- 追加当前环境新UUID临时库检查：`./scripts/test-backend.ps1 -TestPattern 'CommunityGovernanceMigrationTest#upgradeFromV27PreservesIntakeAndAddsWorkflowConstraints,RolePermissionMigrationTest#upgradesV18KeepHistoricalDecisionsAndRequirePreReviewForPendingSources'`退出0，两项通过、无失败/错误（9:09），见`resume-migrations-20261207.log`。该第二方法是额外V18升级覆盖，不冒充此前失败的V24方法；两个原失败方法的通过证据见上段旧补验。
- 清理后的开发库只读核对：正式目录12项、全部启用、全部空关键词、正式目录关联专业授权0；本轮后端追加检查仅在自有随机临时库写入/删除，不向现有业务库添加样本。现有服务PID/启动时间身份一致；后端readiness和前端HTTP200，AI正确内部鉴权readiness为UP，目录匿名请求401。最初探测了不存在的`/health/ready`得到404，按dev.ps1实际端点校正后通过，未据此修改业务。
- 自审限定D41的Controller/Service、追加V32、投稿编辑器/API/CSS、关联测试与契约/模块入口：SQL参数化、ACTIVE用户校验、目录顺序及停用筛选、原完整目录和历史授权保留、旧修订目录外ID提示与新修订过滤、epoch丢弃旧请求、错误展示均与已确认范围一致；未发现需要修复的D41问题。`git diff --check`对应代码通过。本轮无业务源码、接口、迁移或测试策略变更。
- 保留残余限制：尚未识别Windows文件占用者；未修改全套测试连接池上限，单进程完整回归仍可能遇到连接耗尽；本轮不声称已修复这些测试环境问题，也不执行生产部署或真实模型调用。

### 交接结论

D41最后一项已勾选完成，MODULE_INDEX、science模块文档及DEVELOPMENT_STATE同步最终状态；此前验收和本次补验分日期保留。本包没有未完成开发/验收项，不提交推送。后续G4按原计划明确业务边界后继续；用户提供的知识库保持已登记状态，具体链路任务再选用最小真实样本；《伤寒论》尚需独立审核，未在本轮伪造专业结论或发布。
