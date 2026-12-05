# P4 科普运营、专业复核与显式发布

状态：2026-12-03已完成（12月2日运行中快照保留为历史）。依据[设计第十三节已确认结论](../../superpowers/specs/2026-12-01-role-permission-design.md)与[现有P4计划](../../superpowers/plans/2026-12-01-role-permission-plan.md)。保留P0—P3所有未提交修改；不进入P5/P6，不自动迁移历史来源或角色。

## 最终验收（2026-12-03）

- P4九项完成，未进入P5/P6。本轮未改业务代码；修正范围为ScienceWorkflowFixtures领域唯一名称、ScienceMigrationTest合法争议原任务，以及science-workflow.spec.ts下拉框语义定位、动作上限和异步状态等待。
- 浏览器首轮：`npx.cmd playwright test e2e/science-workflow.spec.ts e2e/science-foundation.spec.ts e2e/professional-review.spec.ts --workers=1`，2项通过/P4风险下拉框精确标签超时；p4-resume-browser.log、p4-resume-browser-first-results.json与p4-browser-first保存失败截图/trace。第二轮仅P4，转审返回200但测试抢读未提交任务导致undefined，16.6秒失败；p4-resume-browser-final.log、p4-resume-browser-second-results.json与p4-browser-second保留证据。先确认根因再修正，没有原样重复失败。
- 最后`npx.cmd playwright test e2e/science-workflow.spec.ts --workers=1`，1项通过（用例34.3秒，总36.2秒）；p4-resume-browser-third.log与p4-resume-browser-third-results.json。完整验证投稿处理、运营风险/审核、有效范围专业归类及意见、专业通过不发布、显式发布、目录与阅读、未授权下载隐藏入口、进度保存、下架、原下架者403、独立复核不自动恢复、显式恢复、无隐式来源。p4-reader-desktop.png与p4-reader-mobile.png已目视核对，390px无横向溢出，采集的页面错误为空。
- 最终只读运行`python runtime/role-permission-p0/verify_p4_preservation.py`，891账号角色/状态及44来源的P0已记录字段差异均0（p4-preservation.json）；不扩大此保证到未记录字段或本轮合成夹具。生产输入哈希仍与测试时一致，JAR class核验通过；服务由dev.ps1恢复且保持运行。
- 差异自审覆盖科普/通用审核分发、专业范围/回避、版本冻结、联合争议轮次、发布及恢复门槛、通知回滚、共享文件显式传播和前端失败/旧响应隔离；未发现阻止本阶段交付的新问题。契约、模块、索引与计划状态同步，末次文档和差异检查另见最终证据。没有提交、推送或更改既有账号，V22—V24成功后未修改。
- 边界：保留此前全量185项及续跑95项成功、最新20项结果的分别适用范围，不相加声称一次全量成功。前端本轮23项/构建与历史295项的失败/补测均保留；AI62通过/10跳过、workflow63断言为未变输入的历史结果。没有全量E2E承诺；自然人跨账号识别、历史角色/用途迁移、索引消费者和完整G1—G6仍未交付。

## 2026-12-03恢复核验

- 分支仍为codex/role-permission-p1，HEAD 5901aac6；按计划首个未完成阶段P4续做，没有重新实现P0—P3或进入P5。核对相关diff、新文件、V22—V24、科普/通用审核/专业授权调用者及契约。
- 上次p4-backend-resumed2.log实际已结束：97项95通过、1失败、1错误。根因均为夹具：联合争议建立两个领域时固定名称触发唯一约束；迁移争议事项遗漏original_task_id触发ck_science_case_target。领域名称加入本次唯一code，迁移夹具为对应修订建立原专业任务；未放宽生产约束、未修改成功迁移。
- 本轮串行命令：`pwsh -NoProfile -File scripts/test-backend.ps1 -TestPattern ScienceMigrationTest,ScienceReviewIntegrationTest,SciencePublicationIntegrationTest,ScienceSafetyIntegrationTest,ScienceConcurrencyIntegrationTest,ScienceNotificationRollbackIntegrationTest`。20项全部通过，11分29秒，含迁移3、并发1、通知回滚1、发布5、审核7、安全3；p4-resume-final-backend.log。包含16:38末次SciencePublicationService及原先未完成的联合争议多轮复核，不复用该改动之前的发布结果。
- 前端：`npm.cmd --prefix frontend run test -- src/modules/knowledge/ScienceWorkflow.test.ts src/modules/knowledge/ScienceCenterView.test.ts src/modules/knowledge/ReviewView.test.ts src/modules/knowledge/SourceRead.test.ts --maxWorkers=2`，4文件23项通过（128.54秒）。`npm.cmd --prefix frontend run build`成功，Vite37.56秒；p4-resume-front.log/p4-resume-front-build.log。
- 按`test-changed.ps1 -PlanOnly`重新预览，仍选全栈、missingCoverage为空。此前185项与续跑中95项的成功结果按原版本和范围保留，本轮仅修改上述夹具及P4浏览器定位器；未把分次结果包装成单次完整回归。AI62通过/10跳过、workflow63断言为12月2日未变输入的既有结果，未重复运行。
- 使用JDK17执行`mvn.cmd -B -DskipTests package`，8.629秒成功；此前20项已独立执行，不把skipTests视为测试通过。p4-resume-jar-verification.json确认237个class与测试后编译产物逐字节一致，保存的388项生产输入哈希无变化。`scripts/dev.ps1 start`恢复5177/8085/8004，readiness通过，网络/TLS不变。
- Edge合并专项中的professional-review和science-foundation已通过（40.5/12.6秒）；P4在领取后等待风险下拉框。最小独立Edge复现证明嵌套select的getByLabel精确匹配为0、getByRole(combobox)精确名称为1；修正风险/下架复核两个定位器并增加15秒动作、30秒导航上限。完整P4浏览器验收尚待本轮末次结果，不提前勾选完成。
- 本轮首次只读核对P0记录的891账号角色/状态及44来源字段差异均0；最终浏览器之后仍须再核对。原失败日志和运行中trace保留在ignored runtime，检查输出仅选必要字段，不将trace中的认证头或私人内容写入交付文档。

本阶段沿用P2专业SCIENCE_REVIEW授权与任务范围、review_tasks/review_events、user_notifications/audit和P3文件/版本/阅读产品。追加独立科普审核目标/用途、内容风险及审核依据、专业意见/争议/下架事件和复核记录，保留所有旧外键与数据。审核与发布独立；未满足条件默认拒绝。

接口落点：投稿/修订与运营配置、风险分类、转审/争议协调、显式发布/下架/复核/恢复在science；通用reviews按科普用途分发，原来源/知识/文章路径保持；科普目录只读独立已发布版本，书目及阅读使用稳定科普身份和共享阅读组件。下架通知不借content_resources业务ID。共享失效复用对应来源门禁，不以科普权限绕过来源准入。

验收按计划逐项覆盖：多角色回避、风险强制/免审/复用、全主题专业意见、独立争议协调、冻结版本和旧回写、通知事务回滚、目录私有隔离、旧版发布与新版失败、下架事件单一申请/新证据/独立复核、显式恢复与跨业务范围。

测试先RED，再单次合并增量/安全回归和实际浏览器业务链；Maven只串行，不与编译/打包并行。每次失败保留原日志，不把预览或旧版本结果标为当前通过。准确命令、结果、残余风险和最终阶段状态在完成时补记。

## 实现与验证检查点

- 追加V22科普审核/风险/发布/下架/复核，V23目标复合外键，V24争议轮次；V22已成功执行后未再修改，原来源、阅读、知识、账号不自动迁移。首次V22重复列在首条ALTER原子失败，经只读确认无新列/表后仅移除本次失败历史并正确执行，保留p4-first.log，不对成功迁移做repair。
- 独立科普任务接入通用reviews；专业复核逐主题绑定冻结内容、依据和授权快照；风险分类、复用、争议独立/联合复核及管理员协调；发布与审核分离；旧发布版保留；普通展示配置单独审计。
- 下架事件通知、本人按事件申请、进行中唯一、至少一项新证据、原下架人回避、医学转审、显式恢复重校验；共享失效逐目标和业务权限调用原SourceService传播，普通下架不传播。
- 前端独立目录、投稿/修订、投稿记录、阅读、运营、专业审核及复核协调已接入现有导航和纯展示阅读组件；旧来源路径保留。新投稿不会生成隐藏来源、知识实体或RAG任务。
- 首轮p4-red为4项缺入口失败；p4-second为5项通过；p4-third为19项13通过/6失败（测试201状态、事件SQL参数、夹具事务与运行中旧worker竞争）；修正后p4-fourth为11项10通过/1争议失败。未将这些失败隐去。
- 争议专项明确复现失败协调任务和关联查询同名ID问题，已前置校验/保留轮次并改用准确审核任务ID。p4-sixth为新并发测试继承方法遮蔽编译失败，修正为明确MockMvc构造器。p4-seventh为15项14通过/1目录夹具非唯一失败，发现并发测试会提交独立合成数据，已让新夹具标题唯一。
- 前端首次构建发现option闭合错误已修；p4-front-build2通过。首次定向22项20通过/2失败，定位empty-array.forEach传入缺失URL函数导致jsdom异常，已使用实际回调。随后完整前端中的ScienceWorkflow原7项通过；追加编辑/运营失败保留表单用例后仍需末次验证。
- AI：`ai-service/.venv/Scripts/python.exe -m pytest tests -q`，62通过/10跳过（153.35秒）；workflow：`scripts/tests/workflow.Tests.ps1`，63断言通过。证据p4-ai.log/p4-workflow.log。
- 正在运行完整后端（p4-backend-full.log）及完整前端（p4-front-full.log）。完整运行开始后仅科普发布风险门禁/失效视图、新证据集合校验继续收紧，完成后必须对最新这些代码及新增联合争议用例补跑；不得把全量开始时版本视为末次版本。浏览器P4完整流程和最终JAR尚未验收，不宣称P4完成。

### 16:00恢复点（非完成声明）

以下为16:00历史快照，16:13恢复以本段为准：完整后端185项/17类通过后，主动中断后续运行，原因是发现P4的已提交夹具使用了全队列延期SQL。只读确认受影响28条均为尚无worker的VECTOR_INDEX/GRAPH_SYNC/REMOVE_INDEX、QUEUED、attempt_count=0、无任何attempt/JOB_RETRY审计/令牌/错误；创建和调度列均同一CURRENT_TIMESTAMP(3)默认值，代码无其他初始调度分支。保存原延期值和创建值后，带精确时间戳、类型、状态、零尝试及基数28保护，恢复available_at=created_at；逐条确认28条已恢复，其他字段未改。证据p4-queue-schedule-restoration.json；不假称存在事前队列快照。现有账号/来源原字段仍未变。

修复复用SourceJobs同一领取与租约逻辑增加指定jobId的内部选择，默认scheduler接口不变；所有科普夹具改用本任务ID，移除影响其他任务的延期SQL，并新增“选择B不领取或推迟A、不存在任务不回退领取其他任务”回归。中断JVM前核对进程谱系/启动时间/本项目Maven；清理仅本轮日志中唯一、已无连接的roles_migration隔离库。全量185项结果保留，p4-backend-resume-selection.json逐类列出剩余20类，加相关ProfessionalAuthorization安全回归，共21类串行续跑于p4-backend-resumed.log（session9198）。不能将中断标作全量成功。

最新前端还补上运营审核批准后继续转专业复核入口、批准后工作台链接、Editor保留未编辑metadata和对应用例；新版本在最后测试/构建后冻结。服务保持停止，MySQL/MinIO保留，最终仍须打包、恢复、浏览器及状态更新。

16:22更新：首次续跑testCompile仍读取修正前的var复合声明，失败日志p4-backend-resumed.log保留；修正为独立声明后重新启动p4-backend-resumed2.log（session21587），已通过ProfessionalAuthorization9，正执行RolePermissionMigration四项隔离升级。仅这个续跑在运行，不并行Maven。末次前端p4-front-final16.log为16项全部通过（科普工作流11、目录5，77.58秒），p4-front-final16-build.log的vue-tsc/Vite成功（Vite38.77秒），包含批准后转审、进度保持及metadata保留。

- 完整后端仍在运行，exec session=10958；日志p4-backend-full.log，尚在CommunityMigrationTest的第六个隔离库。已通过CommunityArticle14、CommunityConcurrency15，旧迁移持续执行，未截断也未并行Maven。V22—V24没有在成功执行后修改。
- 完整前端295项294通过、PublicProfile旧公开身份单项5秒超时；缩小至该类及科普后21项全通过（p4-front-final-targeted.log，15秒单项限额）。追加读取进度版本、保存后不关闭阅读器后，末次科普15项全部通过（p4-front-last.log，73.15秒）。最后仅Editor保存时补保留原有未编辑metadata，并在用例断言该字段，需补跑此类。
- p4-front-delivery-build.log：vue-tsc与Vite成功（Vite41.77秒）；此后仅上述Editor metadata保留及对应断言有变化。AI62通过/10跳过、workflow63通过，数据核对891账号/44来源已记录字段差异0。
- 最新后端变化仅science：未知风险/已确认共享失效拒绝发布与公开；新证据至少新增一项；发布/下架/恢复统一用户排序锁、READ_COMMITTED及参与者变化409，复核授权当前快照校验；私有审核记录增加意见及时间。新增未知风险、联合争议重新协调和非PDF预览拒绝用例。完整结束后必须串行补跑这些代码，不能复用之前15项的旧版本结论。
- 开发旧服务已用scripts/dev.ps1 stop停止，仅本项目记录的5177/8085/8004；隔离MySQL/MinIO保持。已核对相关Source集成测试禁用jobs并手动提交结果，Parser包测试使用mock，不依赖旧开发app。最终测试/JAR完成后须用dev.ps1 start恢复，不改网络/TLS。
- 浏览器待运行frontend/e2e/science-workflow.spec.ts（新增），连同science-foundation.spec.ts、professional-review.spec.ts做独立科普兼容及来源/知识实际主链。新增P4脚本已使用owner读取预审分类，独立专业目录/范围由合成ADMIN显式授予；所有账号为rp_时间戳合成记录，不改既有账号。
- 最后步骤：完成全量日志解析→串行最新科普/专业/来源/知识必要补测→最终JAR→dev启动→真实Edge专项/截图检查→末次数据与差异审查→计划P4九项状态/测试记录、MODULE_INDEX与DEVELOPMENT_STATE更新。P5/P6不执行，未提交推送。
