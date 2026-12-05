# P3 独立科普实体与共享文件阅读基础

状态：2026-12-02已完成。下方中间失败记录按发生时状态保留，最终结果以末节为准；未提交推送，未进入P4。

依据：[已确认设计](../../superpowers/specs/2026-12-01-role-permission-design.md)、[实施计划P3](../../superpowers/plans/2026-12-01-role-permission-plan.md)。仅执行P3，保留P0—P2全部未提交修改；不进入P4，不提交推送。

## 当前实现与验收边界

- V21追加science_resources/science_revisions、science_revision_processing、file_processing_products、science_reading_progress及file_risk_impacts。修订正文/文件/版权声明以追加版本保存，投稿审核、专业意见和发布状态分别存储。新记录默认私有草稿，不迁移旧来源或制造专业意见。
- 保留source_reading_editions及其子表和原复合外键。追加可空来源关联与独立file_product_id互斥约束，科普专属产物不创建source_documents、document_parse_runs或知识/RAG实体。旧来源继续使用原适配器及parse/edition/block/locator。
- SourceJobs沿用同一租约与尝试记录，新增SCIENCE_PROCESS目标和修订/产物身份；SourceParser、内部输入及SourceReadingData复用原V2协议、安全校验、存储与阅读树。不复制Python处理器。
- 仅在file_id、原件哈希、固定处理版本、READY阅读版本匹配时绑定共享产物。上传者授权保持独立记录；科普对象读取先按科普归属鉴权，不调用来源privileged。进度以user/revision/edition独立保存。
- 新增私人工作空间API及scienceApi类型封装。当前只开放本人的上传、创建、追加修订、处理、详情、阅读与进度；未开放审核/发布API。现有/science目录与/sources路由不切换。
- 普通来源状态变化不传播到科普。共享文件风险仅建立逐业务目标影响记录基础；对应审核/发布命令留给后续阶段，本阶段不宣称完成风险处置流程。

## 验证记录（执行中）

- test-changed.ps1 -PlanOnly已预览：契约/迁移/新增Java测试触发全栈保守覆盖；science加入模块枚举与来源共享回归，迁移仍触发完整覆盖。
- p3-red.log：3项科普行为用例在修改SourceJobs前运行，全部因科普上传入口404失败。此前首次测试编译因helper与静态post重名失败，修正helper调用后才获得上述行为失败；不将编译失败作为业务RED。
- p3-first.log：16项中13通过/3失败，科普创建500；正在获取精确栈帧修复，尚未宣称P3完成。
- p3-second.log：19项中15通过/4失败。升级与空库迁移2项通过；科普创建异常精确定位为@Repository代理的直接字段访问，改为support()方法后消除，未更改业务规则。
- p3-third.log：23项中22通过/1夹具错误；仅科普完整处理/输入、跨对象拒绝、共享文件固定产物、修订/进度、过期及旧尝试等已通过。剩余为测试角色编码长于32，已缩短到24；完整后端回归正在验证最终代码和夹具。
- p3-workflow.log：58项断言通过。
- p3-frontend.log：64文件288项通过（230.09秒）；p3-build-final.log：vue-tsc/Vite通过（Vite41.18秒）；新增可选任务字段为类型兼容补齐。p3-ai.log：62通过/10跳过（23.16秒），V2协议未改变。
- p3-package.log：JAR打包通过（18.481秒），不是测试结果；开发服务通过dev.ps1停止后打包再恢复，未停止隔离MySQL/MinIO或无关进程。
- p3-preservation.json：891个P0账号角色/状态、44个来源原字段只读差异0，仅对原记录字段保证；新科普/专业元数据及合成夹具不在该摘要范围。
- p3-browser.log：合成密码超过既有12字符限制导致注册400；修正测试输入后，p3-browser-second.log真实Edge专项1项通过（总14.5秒），验证AI独立处理、原件逐字节一致、管理员跨对象拒绝、草稿不混入目录、修订复用及独立进度。未修改业务密码规则、超时或网络。p3-workflow-final.log：58项断言通过。
- 其余专项、升级/空库迁移、共享链、前端、AI、构建和最终差异审查进行中；准确最终结果补记后再更新P3任务状态。

证据均位于ignored runtime/role-permission-p0/的p3-*日志。原失败日志保留，不覆盖成成功结果。

## 自审修复与串行回归要求

- ScienceReaderTest在p3-reader-race-red-behavior.log稳定复现首次修订11返回edition102（应101）。首次RED脚本有var复合声明编译错误，已修正，编译错误不计业务RED。ScienceReader读取/进度及ScienceRepository详情已固定首次解析的修订ID；待串行GREEN及实际JAR验收。
- 并行Maven编译清理共享target/test-classes，完整回归中CommunityTopic/CommunityWriteGuard出现缺失class资源及失败缓存。后续停止并行Maven，不将这些失败标为通过；保存完整日志并串行复测受影响测试。
- 完整回归另发现Community空库迁移及Identity统计仍断言20次迁移/99表；V21后应为21/105，已仅修正统计夹具。已有成功迁移版本未修改。
- 完整套件启动后补充了同原件来源/科普待处理任务隔离及重复process断言；连同新ScienceReaderTest，必须在最终串行科普回归中覆盖。最新科普读取源码与已运行JAR尚不一致，交付前须重新打包及真实处理链验收。

## 最终交付与可复用证据

- 当前codex/role-permission-p1 / 5901aac6，保留此前P0/P1/P2修改。P2交付manifest的37个业务文件中34个哈希保持，另外3个变化为本阶段SourceFiles、SourceReader和前端api.ts的必要兼容修改，原专业/身份门禁保留。
- 完整后端命令：`./scripts/test-backend.ps1 -TestPattern '*'`，p3-backend-complete.log：252项224通过、2统计夹具失败、26共享测试输出目录冲突错误，29:45。旧证据V17逐阶段升级、空库、复合外键和摘要测试2项、角色迁移4项、来源处理6项及原知识/个人中心/专业授权等已通过；不将整轮标为成功。
- 最终串行命令：`./scripts/test-backend.ps1 -TestPattern 'CommunityMigrationTest#emptySchemaCreatesElevenTablesPolicyContractAndOnlyExplicitAdminCapabilities,CommunityTopicIntegrationTest,CommunityWriteGuardIntegrationTest,IdentityIntegrationTest,SourceReadingIntegrationTest,ScienceResourceIntegrationTest,ScienceReaderTest'`，p3-backend-final.log：55项全部通过，5:03，覆盖全部首轮失败范围及最终修改；其中ScienceResource8项、SourceReading11项、ScienceReader竞争1项。已通过的其他类在共享源码、DDL和依赖未再变化条件下复用，不重复整个耗时迁移套件。
- `npm run test -- --maxWorkers=2`：64文件288项通过；`npm run build`：vue-tsc/Vite通过（最终Vite41.18秒）；`python -m pytest ai-service/tests -q`：62通过/10跳过；workflow最终58断言通过。science模块枚举及3个science测试入口已同步，追加迁移/新测试仍保留全栈保守选择，missingCoverage为空。
- 最终`mvn -B -DskipTests package`：p3-package-final.log成功8.452秒，跳过的测试由上方单独证据覆盖。dev.ps1停止/恢复成功；JAR内11个相关类与最终target/classes逐字节一致。`npx playwright test e2e/science-foundation.spec.ts --workers=1`：p3-browser-final.log最终1项通过13.3秒，确认新JAR的真实解析/原件/版本/私有/目录隔离；未重复全量E2E。
- p3-preservation.json最终只读核对P0范围：891账号角色/状态、44来源原字段差异0。没有按来源自动创建科普对象，没有改变原授权/审核人/证据ID；新增验收账号及私人科普夹具不在该基线范围内，未冒称全库摘要一致。
- 已完成定向差异审查、契约/模块/计划同步、文档链接及git diff --check。最终哈希与分次证据索引在runtime/role-permission-p0/p3-delivery-manifest.json，无凭据或私人正文。

无P3未解决代码阻塞。现有目录仍以来源适配读取；P4才开放投稿审核、必要专业复核、显式发布和新科普目录。医学复核触发、分歧和修改重审等设计待确认分支保持不可发布；共享文件风险记录的后续处置流程也不在本阶段冒充完成。未修改任何已执行迁移，未改网络或TLS，未提交推送。
