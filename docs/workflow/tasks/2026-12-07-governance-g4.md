# G4 独立专题圈实现与验收（2026-12-07至2026-12-11）

## 当前结果：已完成，未提交推送

文档同步补充（2026-12-11）：修正原设计仍为“进入实现”、总交付计划B01仍待确认及G4未开放的过期描述；同步docs/01—05的当前实现入口，并补充[V33字段、关系与约束](../../database/2026-12-11-g4-circles-v33.md)。保留原排期与历史验收日期，明确G5及专业最终处理未开放。本次仅做文档/迁移字段核对、相对链接检查及`git diff --check`，不重跑业务测试，不提交推送。

同步检查结果：10份本次文档的105个本地相对链接全部存在；V33新增7表和帖子3列均有对应说明；`git diff --check`退出0。Git仅提示工作区已有文件的LF/CRLF转换，不是差异格式失败；本次未改这些业务文件。

2026-12-11完成最终视觉验收及状态收口。分支`codex/governance-g4`，HEAD仍为`aed208bcdb2b4d8ff449909547388905ac22a9e4`；开始前修改全部保留。按D42及已批准设计完成G4，不扩大到G5或专业最终处理。

### 已交付范围

- V33追加独立圈子、成员、申请、政策/启用头、冻结观察依据、事件共7表及POST关联；五个目的分区、话题和历史文章不迁移。
- 服务端核对注册时长、当前有效公开POST、最多一个观察圈；普通无阻断申请直接创建，普通待审申请重新核对资格与版本；专业/高敏感保持待复核。本人回避、明确利益冲突声明、私有隔离、撤回、规范化重名与幂等均进入真实事务。
- POST创建可选圈子且之后固定；非成员可参与，圈内置顶不授予目的分区权限。归档限制新发帖、修订、评论、置顶和风险放行，保留历史阅读、举报、申诉及既有作者删除能力。
- 观察统计冻结成员/作者/公开修订/待处理案件集合与政策、圈版本和截点；5/3/3/5、举报暂缓、一次延期、不达标归档、通知去重、禁用撤销和无主暂停均已验证。公开只显示汇总与不足原因，治理原始依据单独授权。
- 前端目录、详情、申请/撤回、治理待办、ADMIN政策、发帖选择、个人圈子与原目的分区保留。工作空间按治理权限展示待办；409保留输入，身份/权限变化丢弃旧回写。旧无圈子草稿恢复不会继承当前路由的圈子。
- CircleDetail补共享社区样式上下文，筛选、列表和手机标签正常；样式限定圈内帖子流，未重构首页。最终四张截图均已人工查看。

### 验证与证据

全部日志/备份/截图位于ignored `runtime/governance-g4/`，不提交凭据、token、私人内容或原始备份。历史失败不计为通过。

| 检查 | 命令/结果 | 证据与适用范围 |
|---|---|---|
| 选择计划 | `scripts/test-changed.ps1 -PlanOnly`，退出0 | `plan-20261211.json`；预览不当作业务测试 |
| 后端联合覆盖 | 56类367项均有本次版本通过记录 | `backend-final-summary.json`按类取最新结果；来自`backend-full-resume.log`中27类、`backend-circle-shared.log`、`backend-remaining-shared.log`及`backend-storage-followup.log`。并非一次完整全绿命令 |
| G4专项 | `test-backend.ps1 -TestPattern CommunityCircleIntegrationTest`，15项通过；CircleMigration两项通过 | 精确Clock边界、并发、资格重核、政策版本、冻结集合、归档限制、禁用和私有隔离；迁移覆盖空库/V32升级，最终129业务表/33迁移 |
| 存储补验 | 9类51项通过，退出0 | `backend-storage-followup.log`；只在MinIO应用身份/私有桶恢复并核验后补验受影响类，原数据库state恢复 |
| 全前端 | `npm test -- --maxWorkers=2`，74文件342项通过 | `frontend-delivery-full.log/.exit`；对应功能版本，后续仅局部样式接入 |
| 末次界面修改 | `npm test -- --maxWorkers=2 src/modules/community/Circles.test.ts src/modules/community/communityUi.test.ts src/app/PortalLayout.test.ts`，19项通过；`npm run build`退出0 | `frontend-style-final.log/.exit`、`frontend-style-build.log/.exit`；与12月11日浏览器所用源码一致 |
| AI与工作流 | AI62通过/10跳过，workflow76断言通过 | `runtime/workflow/20261208-103848-838-fd3d8001`及`workflow-resume.log/.exit`；相关源码/依赖未变，12月11日未无条件重跑 |
| 后端打包 | `mvn -B -DskipTests package`退出0；随后核对字节 | `package-final.log/.exit`、`final-artifact.json`：320类、31个SQL及2个Java迁移，JAR与target/classes、SQL源码一致；后端输入哈希无变化 |
| 最终真实Edge | `npx playwright test e2e/community-circles.spec.ts`，1项通过（28.1秒，报告30.1秒） | `browser-first.log/.json/.exit`、`browser-runner-20261211.log`；桌面/390px，真实API、无pageerror/API5xx |
| 原库保护 | 12月8日升级前122表旧列不变；12月11日验收前后129表旧列不变 | `main-before-v33.sql/.json`与`main-after-v33.json`保留；本次另存`main-session-20261211.sql/.json`及`main-session-20261211-after.json`，changedOldColumns为空，主库圈子0 |

JAR SHA256：`b60679401524fd77ec24d74dce197c0cc4b5d457ac86790743b86fd38542bc25`。12月11日核对后端代码/产物未变，复用代码、迁移和依赖一致的后端证据；本次原库只由`dev.ps1`恢复服务，未再创建合成账号/内容。

Edge真实链路包含：资格/建圈、成员加入退出、非成员发帖且固定圈子、圈内置顶、资料变更旧公开版保持、治理导航与普通批准、旧版本409保留输入、他人404/ADMIN无治理403、专业待复核无普通放行及撤回、政策保存/显式启用、定时延期/再次归档、归档移除发帖入口、治理统计读取及普通身份403。截图为`browser-evidence/{circle-desktop,circle-mobile,archived-mobile,governance-mobile}.png`。

### 关键修复、环境问题与验收边界

- 业务/实现修复：显式回避声明；草稿圈子保存与旧草稿恢复；分区只读时圈内置顶阻断；置顶服务拆分消除依赖环；统计成员预锁集合变化时重取；按圈/截止/结果去重；治理原始统计授权、撤权清理；治理工作空间入口与独立页面共享样式。
- 12月8日Windows错误32造成旧V1表重命名失败，旧V3 ALTER触发MySQL原生断言。原开发库已恢复；其后在全新专用MySQL进程/共享表空间运行未完成项，未改原开发库存储配置。占用者未定位，不能宣称修复了Windows/数据库内核问题。
- MinIO起初因Docker未启动离线，45失败/2错误未进入对应业务断言；恢复既有Docker/MinIO及应用身份后9类51项通过，未换凭据或存储卷。
- 浏览器首轮为`getByLabel`定位下拉框失败，真实预选值正确；改用combobox角色。第二轮验收脚本误关全局后台任务，观察扫描未启动；开启全局后台任务后第三轮业务链路通过。最后发现独立详情页漏加载共享样式，局部修复和19项/构建通过后，12月11日再次通过完整Edge链路。
- 真实调度要求`JOBS_ENABLED=true`（默认）且未关闭圈子scheduler-enabled；开启圈子开关不能代替全局调度总开关。直接调用Evaluation的集成测试与真实定时触发分开记录。
- 未运行全站全部E2E；只运行G4必要链路，未以浏览器向主库发布医学内容、授予专业资格或重开旧ARTICLE审核。专业最终处理、G5交接/静默归档/恢复/合并均未实现。

### 文件、运行入口和下一步

后端新增Circle Controller/Policy/Repository/Applications/Service/Pins/Evaluation/Scheduler及V33；POST/Comment/Report/Risk/Case锁与禁用消费者接入。前端新增Circle页面/API/选择器/个人圈子，改路由、工作空间/ADMIN入口、帖子与草稿消费者。契约见[专题圈](../../../contracts/community-circles.md)，模块入口和测试策略已同步。

主站入口`http://127.0.0.1:5177/community/circles`，后端8085、AI8004，MinIO19000。浏览器使用独立UUID库及全合成模板数据；验收库删除，专用MySQL停止，主站恢复。未暂存、提交或推送，原有工作区修改保留。G4无未完成项；下一阶段为G5，尚未启动。

## 历史恢复与排查记录（2026-12-07至2026-12-08）

14:04中断恢复：圈子15项通过（backend-circle-shared.log）；剩余28类180项133通过、45失败/2错误（backend-remaining-shared.log），失败均为MinIO离线导致上传503或对象连接拒绝。原数据库state文件已逐字恢复；MinIO在Docker启动后健康200，dev_minio.py再次启动/应用身份/私有桶核验退出0（minio-recovery-second.log）。在原独立共享表空间引擎上仅补9个存储受影响类，结果见backend-storage-followup.log与storage-followup-runner.log。

最终治理导航缺口已真实RED后修复：PortalLayout工作空间按community:section:govern显示圈子申请待办，管理员不因角色获得治理入口，撤权时隐藏。最终74个前端文件342项通过，vue-tsc/Vite退出0（frontend-delivery-full.log、frontend-delivery-build.log）。浏览器脚本包含通过该真实导航进入待办，尚待执行。此前339/专项12项为中间版本证据。

11:21环境故障与覆盖调整：完整后端在KnowledgeTaxonomyMigrationTest的旧V3 ALTER TABLE遇Windows错误32，随后MySQL 8.0.42原生handler0alter.cc:7081断言退出；后续连接拒绝不算业务失败。停止本轮自有Surefire JVM，保留mysql-native-crash.log及backend-full-resume.log，dev_mysql.py恢复原端口53793。27个测试类已完整通过；剩余28类与最终圈子专项改在runtime下全新独立MySQL进程、innodb_file_per_table=OFF测试，避开逐表文件重命名路径。该配置不写入原服务；isolated-engine.py在finally核对并逐字恢复原dev-mysql.json，原进程继续原端口。剩余列表见remaining-test-plan.json，结果未完成前不称全部通过。

2026-12-08恢复：当前codex/governance-g4 / aed208bc，保留全部开始前未提交修改。方案已经批准并实现，下面准备阶段文字为历史，不再等待重复审批。本轮按session-resume、project-context、targeted-debug、api-contract、incremental-test及code-review流程继续单代理补齐验证。

- 找回上次10项后端补验：9通过，1项因资格样本已用完每分钟3次发帖额度，第四次返回429；改为仅在自有UUID库插入置顶用固定样本，不改业务限流。前端构建恢复后通过。
- 治理统计依据查询缺失的真实RED：`test-backend.ps1 -TestPattern CommunityCircleIntegrationTest#circlePinHonorsPurposeReadOnlyAndEvidenceIsGovernanceOnly`，预期403实得404，backend-resume-red.log。补治理专属分页冻结依据、前端显式读取与撤权清理；补圈内置顶的目的分区锁、参与权限及资源锁。观察成员预锁集合与锁后集合不同时重试；通知/事件按圈/截止/结果去重。
- 首次完整后端运行因本轮新增圈服务与分区仓库双向依赖无法启动，已停止该次自有Surefire子进程，日志backend-full-context-cycle.log及退出1保留。将置顶拆到CommunityCirclePins独立服务，消除依赖环后在新的自有UUID库重新执行完整计划；不启用循环引用配置。第二次运行中。
- 前端初次全套337通过、2项旧测试5秒超时（AdminUsersView、ApplicationsView），计划停于此，未冒充AI已执行；限制Vitest maxWorkers=2后74文件339项全通过（frontend-full-resume-second.log）。新增治理撤权/晚到响应后Circles/useDiscussionDraft专项11项通过，最终vue-tsc/Vite通过（frontend-final-targeted.log、frontend-build-final.log）。AI另行62通过/10跳过（runtime/workflow/20261208-103848-838-fd3d8001）；workflow自检退出0。
- V33最新schema断言更新为129业务表/33迁移，历史显式target边界不改；新增V32升级/空库专项、政策/普通待审资格重核/并发扫描/精确Clock边界用例。完整后端在独立g4_regression_UUID库执行，连接池6、上下文缓存2；不把合成资料写入清理后的业务库。
- 下一步：完成当前后端回归并针对末次测试夹具/Clock补验；打包核对源码与JAR；通过dev.ps1用独立g4_browser_UUID库运行Edge桌面/390px链路，随后恢复主服务；完成自审和最终状态。

- 用户已明确授权开始G4；当前`codex/governance-g3` / `aed208bc`及全部既有未提交修改保留，没有提交/推送。
- 通过B01结构问题确认，用户选择“独立专题圈，保留现有分区和话题”，不恢复旧知识领域二级分区。
- 已核对原阶段设计、第二批G4/G5计划、D28/D29/D33、当前Section/Post/Risk及identity禁用调用链。准备[具体设计](../../superpowers/specs/2026-12-07-governance-g4-design.md)，等待完整方案审阅确认后进入详细计划及业务实现；尚未写业务代码或追加迁移。

## 已确认的代码衔接事实

- 目的目录由CommunityTopicService.purposes按PURPOSE读取；CommunitySectionService.list只列五目的。直接复用旧创建API会产生LEGACY且不出现在前台，不能据此实现新圈子。
- POST只有sectionId和版本topicIds；私人AccountCircles目前展示已加入目的分区，不是独立专题圈。
- G3的规则对象支持SECTION_APPLICATION，但V29风险评估行的身份约束只支持POST/ARTICLE/COMMENT；新申请需独立保存快照，不能伪造资源/修订ID。
- IdentityService.status在目标账号锁内调用community.removeDisabledAccount后写账号状态及撤销会话；G4禁用联动必须进入该真实事务链。
- 原观察期/资格与延期阈值已确认，保留；G5交接/静默归档/恢复/合并不提前计入G4完成。

## 下一步与验收边界

## 用户批准后执行进度

- 用户回复“可以”批准完整方案。新分支codex/governance-g4，开始前835项文件摘要及代码备份位于runtime/governance-g4/baseline-inputs.json和baseline/。不提交推送、不启动子代理，所有旧修改保留。
- HTTP资格404真实RED（backend-red.log，1项断言失败）；社区入口2项真实RED（frontend-red.log）。V33/独立圈子服务及初始链路实现后，隔离UUID库CommunityCircleIntegrationTest首批3项通过（backend-first.log，1:23）。
- 观察期7项初轮：4通过，回避声明缺失应400却200为真实RED，已修复为必须显式声明；另2项统计夹具在设置公开指针前插入PUBLISHED，违反既有check约束，修正夹具，不将其称业务缺陷。详见backend-observation-first.log。追加并发、禁用联动、圈名归一及圈内置顶隔离后补验运行中（backend-observation-second.log）。
- 草稿恢复圈子ID先RED（frontend-components-first.log），修复解析/保存并保留旧无圈子草稿兼容；前端相关14项通过（frontend-components-second.log）。测试挂载泛型导致vue-tsc错误已修正，最终构建补验中，不将第一次仅未接路由的成功构建计为最终验证。
- 准备阶段一条PowerShell大括号路径语法错误和一次Python相对路径在frontend工作目录下错误，均改用实际路径/项目根后执行；未据此改业务。所有失败保留日志，不原样重复失败套件。

本次文档准备验证：`git diff --check -- DEVELOPMENT_STATE.md DECISIONS.md`退出0；新设计/任务文档空白检查通过，方案自审补明公开汇总与私有举报/成员明细隔离。`./scripts/test-changed.ps1 -PlanOnly`退出0，结果runtime/g4-preparation-plan-20261207.json；包含既有工作区业务差异，不作为本次业务测试通过。本次未运行新业务测试或启动服务。

审阅确认本设计中的命名范围、帖子归属和权限/观察期衔接后，写详细实施计划，建立G4a/G4b行为RED并实现。当前文档准备不代表建圈或观察期已可用，不改写G3/D41验收结果。
