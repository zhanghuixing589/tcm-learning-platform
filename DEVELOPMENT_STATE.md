# 开发状态

## 项目进度与运行核查（2026-12-05）

- 本次检查保留codex/role-permission-p1 / 5901aac6全部既有未提交修改，不改业务代码。447项生产输入集合及最终JAR与12月4日P6验收一致；数据库26个成功迁移、最新V26，旧REVIEWER权限0。
- 发现本项目服务进程记录失效，按dev.ps1身份/启动时间保护清理后恢复5177/8085/8004；三端健康通过。Edge关键链路6项一次全部通过（3.0分钟）：社区权限/信息流、旧token与refresh撤权、科普投稿审核发布阅读及下架复核恢复、PDF/DOCX/TXT处理、摘录/六类知识表单/独立提案发布。
- 结论为已实现内容链路可跑通，非全系统完工。P0—P6完成；完整G1—G6、旧ARTICLE新审核、学习医学审核/医学分类标准确认、RAG、学习测验、推荐仍未完成或关闭；AI生成available=false / MODEL_NOT_CONFIGURED。未重跑全套回归/构建、真实模型或二进制DOC，不把历史测试改称本次通过。
- 完整命令、环境恢复、结果与覆盖边界见[本次检查](docs/workflow/tasks/2026-12-05-progress-flow-check.md)；原始证据runtime/progress-check-2026-12-05。本次只更新状态与检查记录，未提交推送；下一业务任务按既定社区治理计划从G1开始，等待后续指令，不自动开发。

## P6开发测试库正式切换已完成（2026-12-04，D38）

- 用户确认本地历史数据全部为开发测试数据，授权完成P6。1422账号清单中112个旧审核账号补内容运营、0个新增专业身份；保留全部密码、内容、文件、来源/证据/审核历史与原专业范围，68来源明确保留SOURCE，不自动科普发布。旧REVIEWER保留历史身份，V26后业务权限0，旧contribution:submit/community:moderate模板0。
- 显式本地plan/apply/rollback工具完成：实际首轮apply/重复apply、回退/重复回退、新清单最终apply/重复apply全部通过。41表维护窗口验证最终只新增112角色关系和113审计，其余39表完全一致，无原行改写/删除；回退只留下226条审计，原角色关系完整恢复，未恢复旧宽模板。全部1422原清单账号和68来源在浏览器验收后仍保留且角色符合目标。
- 自动化：完整后端286项285通过/1旧权限夹具失败（42:04），修正后知识工作流12项全通过（4:56），生产代码未再改变；不称一次全绿。前端完整309项、末次相关12项、vue-tsc/Vite通过；AI62通过/10跳过；工具19项（含独立MySQL）和workflow72断言通过。真实跨切换旧令牌、refresh、即时撤权、按目标角色恢复与密码保留通过；临时明文已删除。
- 最终Edge 10项一次全部通过（10.2分钟）：圈子/置顶、旧ARTICLE只读/暂停、角色恢复、旧身份无权及旧令牌刷新、六角色隐私与撤权、专业审核/引用/撤权、独立科普与发布/下架复核、混合文件处理及摘录/六类知识/提案。手机截图已检查，保留本次真实浏览器结果，不复用旧结果替代。
- 最终JAR SHA256 734d8dce0a5d15b1cc947614bacfbe15d44c4a5f16f7c08ceb67c4604b025e9c；241 class/V26与编译/源码匹配，旧source/science根包0，447生产输入指纹未变。dev.ps1恢复5177/8085/8004且最终三端readiness通过，MinIO19000/原卷/凭据保留，网络/TLS未改。原分支codex/role-permission-p1、HEAD5901aac6，未提交推送。
- 实施计划P6六项已勾选；单一清单[当前P6](docs/superpowers/plans/P6-migration-verification.md)，详细命令/原始失败/摘要/清单/验收见[切换记录](docs/workflow/tasks/2026-12-04-role-permission-p6-cutover.md)和ignored runtime/role-permission-p6-cutover。P0—P6在当前开发测试库完成；旧ARTICLE新审核、学习医学审核/医学分类标准确认、完整G1—G6及未实现RAG仍明确关闭，按其各自业务计划继续，不把本轮映射用于真实部署环境。后续等待用户指定下一业务任务，无P6未完成开发/验收项。

## P6本轮核实与隔离演练已完成，正式迁移未执行（2026-12-04）

- 文件整理已完成。用户确认暂无正式逐项迁移清单，P0待核实不得推断为授权；本轮只读核对、集中清单、隔离合成迁移/幂等/回退，不执行真实数据迁移、删旧权限或不可逆清理。
- 已确认ARTICLE一般审核与学习/科普业务目录归内容运营、医学内容专业复核；知识类型专属目录归ADMIN且医学标准须专业确认。另单独确认旧ARTICLE暂保历史查询，暂停领取与裁决，待新流程接入。
- 单一入口[P6-migration-verification](docs/superpowers/plans/P6-migration-verification.md)维护确认规则、核实草案、测试及准入。当前codex/role-permission-p1 / 5901aac6，P0—P5既有未提交改动保留。ReviewService及ReviewView落实旧ARTICLE历史可读/领取裁决409暂停；来源三个页面移除宽权限代替对象access。只读audit/generator及隔离P6MigrationVerificationTest、两项P6浏览器验收、契约/模块/测试策略同步，决策D37。
- 最终草案7角色/1386账号/39专业授权/68来源/100审核，建议均非授权；41表19,649行最终摘要，P0原891账号/44来源记录字段差异0。专用UUID schema合成迁移验证幂等、权限/领域/回避/撤权、双用途独立、历史完整性与关闭写门禁后的固定角色映射回退，1项通过且剩余schema 0；没有业务库apply入口。
- 验证：后端35类268项265通过/3旧夹具失败，修正历史夹具与暂停断言后受影响3类35项全通过；迁移静态项复用本日分层有效证据。前端65文件309项通过；模板类型冗余条件修正后8项及vue-tsc/Vite通过。workflow71、Python11通过。最终JAR的ARTICLE暂停/角色恢复两项通过，专业审核与科普两项先因Docker/MinIO停止失败，恢复原卷后两项补验通过；来源两项与圈子既有本阶段证据保留。AI未变，复用62通过/10跳过。分次命令/日志详见唯一P6清单，不称一次全量通过。
- 当前JAR SHA256 cb42b7ea04a4a9e3bf6ad6961f57b3971ab12153b16d020af67a28e30d9e930d，platform包241 class逐字节一致、旧根包0；服务5177/8085/8004及MinIO19000已恢复。原凭据/卷、网络/TLS不变，未提交推送。
- 下一步：等待逐账号职责/专业材料范围及逐来源用途核实，审阅真实迁移/回退映射后另行授权执行正式切换；ARTICLE新流程及学习/医学分类确认等缺口保留，不自动进入下一业务阶段。当前已授权独立开发无遗留未完成项。

## science/source 分层整理已完成，进入 P6（2026-12-04）

- 用户要求先整理两个扁平模块再进入 P6；当前 codex/role-permission-p1 / 5901aac6，保留全部 P0—P5 未提交修改。29 个根目录 Java 文件已移入职责层，拆出纯风险规则、租约/限制值、文件校验适配，来源 Controller 的文件 SQL 收回应用服务；HTTP、权限、事务、迁移和历史数据不变。
- JDK 17 及 6 项定向测试、workflow 66 断言通过。完整后端 282 项 233 通过/49 失败或错误；定位到 MinIO 未运行及两个隔离迁移的 OS32 文件冲突。恢复既有 Docker/项目私有存储、确认失败 schema 清理后，串行受影响 53 项全部通过，保留首轮失败，不称一次全量通过。前端 301 项、vue-tsc/Vite、AI62通过/10跳过及最终 JAR 通过；245 class 与 JAR 逐字节一致、旧根包 class 0。
- Edge 科普基础/流程两项通过；来源两项首次因合成夹具授权枚举错误失败，修正为 SOURCE_ADMISSION 后两项全部通过。真实阅读、摘录、六类知识、独立提案、发布/下架复核均有本次证据。原891账号及44来源记录字段差异0；静态687处SQL字面量保持、领域依赖/接口SQL/旧全名检查及自审通过。
- 服务已按 dev.ps1 恢复5177/8085/8004并readiness；原卷/凭据保留，未改网络/TLS/历史迁移，未提交推送。完整分次结果、失败和剩余结构债务见[分层整理](docs/workflow/tasks/2026-12-04-source-science-layering.md)及ignored runtime/source-science-layering。
- 后续进度以上方P6最新检查点为准：业务归属已确认，逐账号/来源执行清单仍待人工核实；本段保留文件整理时的验收记录。

## P5社区细权限与圈子关系兼容接入已完成（2026-12-04）

- 当前codex/role-permission-p1 / 5901aac6，保留P0—P4全部未提交修改。V25独立community:post:pin，Post/Section/Article及PersonalCenter间接能力一致；本圈负责人仍按精确owner_id，禁用撤销关系、解禁不恢复。旧ARTICLE保留community:moderate受控审核，配置与治理权限分离；P5五项已勾选，未进入P6或G1—G6。
- 12月3日完整后端37类279项277通过/1迁移数量基线失败/1隔离库文件占用错误；修正基线后Identity19项及受影响空库1项共20项通过（3分51秒）。完整前端301项300通过/1旧AdminUsersView超时，两worker定向13项通过；vue-tsc/Vite成功（32.60秒），AI62通过/10跳过，workflow65断言通过。原失败结果保留，不冒称一次全量通过。
- 最终JAR于12月3日成功打包（6.492秒），237个class及V25与编译/源码一致。首次打包因同项目开发后端占用失败，核对进程身份后仅用dev.ps1停止本项目服务再打包；InnoDB OS32另行记录，具体占用进程未确认，未改系统、MySQL、网络或TLS配置。
- 12月4日按session-resume恢复，428项生产/测试/脚本输入和JAR哈希未变，依赖/锁文件/开发配置无新增Git差异，复用有效回归。过期服务记录按启动时间跳过PID复用的未知进程，再由dev.ps1恢复5177/8085/8004并通过readiness。
- Edge首次28.6秒通过，但桌面截图停留加载中；仅补E2E正向加载断言后，末次1项总21.3秒通过。本圈维护、子圈隔离、独立全站置顶、旧token/表单撤权、旧审核/配置/账号禁用拒绝、禁用解禁后负责人不恢复均有验证。桌面与390px截图完整，无手机横向溢出，采集页面异常为空。
- 最终P0记录的891账号角色/状态及44来源字段差异0，官方五目的身份/负责人/状态无变化；保证仅限已记录字段，不包括本轮新建合成夹具。准确命令、失败及最终证据见[P5执行记录](docs/workflow/tasks/2026-12-03-role-permission-p5.md)与ignored runtime/role-permission-p5。未提交推送。
- 下一阶段P6仍需逐账号实际职责、来源用途及旧ARTICLE审核归属等执行输入，不自动迁移/发布、不直接撤除旧兼容权限。完整G1—G6继续由原治理计划承接。

## P4科普审核、专业复核与显式发布已完成（2026-12-03）

- 当前codex/role-permission-p1 / 5901aac6；恢复后从P4验收继续，核对既有实现、相关diff与调用者。V22—V24及独立科普运营/专业审核、争议协调、发布/下架/复核/恢复、目录和阅读入口已验收，计划P4九项已勾选。保留P0—P3全部修改，未进入P5/P6，未自动迁移历史用途或角色。
- 上次后端185项通过后中断，串行续跑97项95通过/2夹具失败；本次修正领域重名和争议原任务夹具，最新科普迁移/审核/发布/安全/并发/通知回滚20项全通过（11分29秒）。包含16:38末次发布服务及联合争议多轮用例，不冒称单次全量通过；历史队列恢复与失败证据保留在P4检查点。
- 本次前端相关4文件23项通过，vue-tsc/Vite成功（37.56秒），JAR成功（8.629秒）；237个class与测试后编译产物逐字节一致、388项生产输入哈希未变。此前完整前端295项294通过/1旧用例超时及后续补测记录保留；AI62通过/10跳过、workflow63断言复用未变输入的12月2日结果，没有重复标为本次新跑。
- Edge来源/知识兼容、科普基础2项通过；P4初轮精确下拉框标签超时、次轮异步任务读取竞争，修正测试定位/等待后完整投稿→运营→专业→显式发布→阅读→下架→独立复核→显式恢复1项通过（34.3秒）。桌面/390px截图已检查，无手机横向溢出和页面错误，科普投稿未自动生成来源。最终P0记录的891账号角色/状态及44来源字段只读差异0。
- 完整命令、分次结果、失败/trace/截图/哈希证据见[P4执行记录](docs/workflow/tasks/2026-12-02-role-permission-p4.md)，最终证据位于ignored runtime/role-permission-p0。服务已按dev.ps1恢复5177/8085/8004，未改网络/TLS，未提交推送。
- 下一步仅在后续授权中执行P5社区细权限与圈子关系兼容；P6人员/历史用途核对仍不自动执行。专业授权由ADMIN按材料配置，回避验证限账号身份，跨账号自然人识别未实现；索引消费及完整G1—G6不属于本阶段交付。

## P3独立科普实体与共享阅读基础已完成（2026-12-02）

- 用户授权仅继续计划P3；P2完成状态和既有未提交修改保留。新增V21独立科普资源/修订、文件处理产物、修订处理关联、独立进度与显式文件风险影响记录；租约新增科普目标，复用V2解析与安全阅读树。未切换/science目录，未开放审核/发布，未进入P4。
- 先补科普RED并复用已有来源claim/input/heartbeat/complete回归；修复@Repository代理字段访问、夹具编码及迁移统计。完整后端252项224通过/2夹具失败/26并行编译输出冲突错误；消除并行编译并修复后，串行55项全部通过，覆盖所有失败范围及最新科普/来源读取。SourceReader共享代码与DDL在补测期间未再改变，保留可复用的其他已通过结果，不冒称单次全量全部通过。
- 自审ScienceReaderTest复现并修复跨修订读取竞争，reader/progress/saveProgress和详情均固定解析后的修订ID；串行GREEN及最终真实处理链通过。同原件双业务任务、独立版权状态、固定产物、版本进度、撤权、错误目标/过期/旧尝试与旧证据外键均有验证。
- 前端64文件288项、vue-tsc/Vite、AI62通过/10跳过、workflow58断言通过；最终JAR8.452秒成功，11个相关类与已验证编译产物逐字节一致。最终Edge专项1项13.3秒通过，P0的891账号/44来源原字段只读差异0。服务恢复5177/8085/8004，未改网络/TLS。完整命令、首轮失败及证据见[P3检查点](docs/workflow/tasks/2026-12-02-role-permission-p3.md)。
- 计划P3六项已完成，无P3代码阻塞，未提交推送，保留P0/P1/P2所有修改。下一阶段P4：科普运营审核、专业复核、显式发布及目录切换；设计中尚未确认的复核触发/分歧/重审分支不得默认放行。共享文件风险仅提供显式影响记录基础，后续审核处置不冒称已实现。

## P2专业授权与来源知识权限接入已完成（2026-12-02）

- 当前codex/role-permission-p1 / 5901aac6；保留P1及此前全部修改。V19/V20、集中专业授权/目录管理、三步归类、来源/知识/提案细权限、分项意见/授权快照已接入；补齐摘录按来源ID鉴权、来源access视图、失效领取接手及403/过时请求处理。计划P2六项已勾选，未进入P3，未提交推送。
- 恢复后核对真实差异与日志：完整后端239项235通过/4项夹具失败，修正后最终相关118项全通过；前端完整285项及末次25项通过，构建与JAR成功，AI62通过/10跳过。业务源码没有晚于这些已验证构建的改动，未重复实现或重跑无变化的大套件。
- 2026-12-02最终Edge专项1项通过（总1.4分钟），验证新文件投稿、专业准入、知识发布、quote-only引文、跨领域API/页面拒绝、撤权旧token和旧表单、本人回避及390px无横向溢出；workflow55断言通过。P0的891账号角色/状态、44来源原字段只读复核差异0。完整失败历史、分次结果和证据见[P2检查点](docs/workflow/tasks/2026-12-01-role-permission-p2.md)。
- 无P2代码阻塞。真实目录/资质仍由ADMIN按材料配置，不自动补历史授权，未实现跨账号自然人核验；科普实体/目录分离留在P3/P4。下一步仅在后续阶段执行授权下进入P3“独立科普实体与共享文件阅读基础”。本地服务已按dev.ps1恢复5177/8085/8004，未改网络或TLS设置。

## 角色权限重构P1已完成，下一阶段P2（2026-12-01）

- 当前codex/role-permission-p1 / 5901aac6；保留前轮设计与P0全部改动。P1五项任务已在计划勾选，V18、角色筛选/授予兼容、私人显示和撤权处理已完成，详见[P1任务](docs/workflow/tasks/2026-12-01-role-permission-p1.md)。新专业角色knowledge:review映射待P2范围门禁接入才激活，未提前开放新业务。
- 后端完整229项228通过/1旧REVIEWER新授夹具失败，改为CONTENT_OPERATOR后并发类15项全部通过（Maven2:13）；后端生产代码未再改变，不伪称单次229全部通过。身份19、个人中心26、角色迁移2项等其余类已通过。最终前端62文件279项通过（313.05秒）、vue-tsc/Vite通过（38.55秒）；AI62通过/10跳过，JAR打包通过，新服务5177/8085/8004已恢复。最终Edge专项1项通过（总1.7分钟），1280/390截图已目视检查。
- 自审复现权限未变的refresh误关编辑器，改多源watch后定向5项和上述最终完整回归通过。P0的891账号角色/状态、44来源已记录字段差异0；只对该范围保证。完整首轮失败、所有定向日志、manifest和数据核对位于ignored runtime/role-permission-p0，截图在runtime/role-permission-p1；契约/模块/索引/计划同步，文档与git diff --check通过。
- 本地TLS首启失败保留证据，JDBC有界探针成功后dev.ps1恢复，未改网络/TLS配置、不宣称环境永久修复。P1无阻塞，未提交推送；下一步按用户授权执行P2专业范围及来源/知识权限接入，实际职责核验与后续数据迁移仍按既定门槛进行。

## 角色权限重构P0已交付，下一阶段P1（2026-12-01）

- 用户授权按既定计划只执行首个未完成阶段；已按[P0检查点](docs/workflow/tasks/2026-12-01-role-permission-p0.md)完成消费者/迁移/测试/脱敏映射与API差异清单，实施计划P0五项已勾选，P1及后续未实施。
- 基线main/5901aac6，保留前轮全部修改。扫描72处/30业务文件、33测试/夹具；只读核查本地V1—V17与80约束，891账号、44来源（13已批准有效）只生成待核实映射，无自动授角色或科普发布。原始脱敏证据仅在ignored runtime/role-permission-p0，无凭据/文件名/标题/正文。
- 本次仅更新计划、状态并新增P0检查点，不改业务代码/API/迁移/账号，不启动服务、不提交推送。PlanOnly显示仅文档、无缺失覆盖；10项脱敏/完整性/阶段/链接/格式检查与git diff --check通过，证据忽略规则通过。未跑业务测试/构建/E2E，不能将只读统计视为自审接口或新权限验收通过。
- 遗留：角色实际职责/来源用途及专业核验等执行输入只阻塞对应后续切换；下一步在用户授权下一阶段时执行P1，保留旧REVIEWER兼容和公开身份白名单，不提前开发P2专业范围或G1治理。

## 角色权限设计已整理，尚未实施（2026-12-01，D34）

- 用户确认六类平台角色及圈子管理员局部关系身份，要求先交付设计文档。新增[角色与权限设计](docs/superpowers/specs/2026-12-01-role-permission-design.md)，包括职责矩阵、来源/科普/治理三条流程、范围授权、回避、共享文件与独立业务状态、旧角色迁移、实施切片与验收。
- 基线main/5901aac6，开始工作区干净；核对V2角色权限、IdentityDtos固定角色校验、来源/审核/科普目录等已有代码证据。D34及身份模块/索引只增加待实施入口，不改写历史设计和验收。
- 本次仅文档，未改业务代码、API、迁移或现有账号，未启动服务或执行业务测试，未提交推送。scripts/test-changed.ps1 -PlanOnly确认仅文档且无缺失覆盖；新设计全部相对链接检查通过、14节结构与单一D34记录核对通过、git diff --check通过。自审补正文本政策实际复用community:section:manage，无独立文本政策权限；这些检查不代表新权限模型已通过业务验收。
- 下一步：先由用户审阅设计；后续明确要求实施时，按第十三节逐项确认相应细则，再形成R1数据/API及兼容方案，不自动开始开发或G1治理。

## 科普社区四标签与帖子边界已完成（2026-12-01，D33）

- 用户确认现有视觉，要求社区只做帖子社交、导航换推荐/关注/最新/热门，算法后续。共享PostFeed在首页/分区/话题固定POST；推荐复用现有排序，最新固定NEWEST，关注/热门为可切换待开放空态，不混用其他列表；保留搜索/分页/重试/分区与话题条件。首页文章工作空间入口移除，文章数据、阅读、审核和私人管理保留，不声称迁移科普中心。
- 定向3文件16项通过；首次完整前端并行6项超时，限制maxWorkers=2后62文件273项全通过（75.76秒），未扩大超时。vue-tsc/Vite通过（Vite27.18秒）；真实Edge专项1项通过（总58.7秒），请求全部POST、占位不请求、搜索/排序/分区通过，五宽度320–1440无整页溢出、pageerror为空。当前本地帖子查询为空，截图如实展示，无创建或删除展示内容。
- PRODUCT/DESIGN/D33决策、模块/索引、旧D26任务、design-qa及原E2E发现页断言同步。见[任务与完整失败历史](docs/workflow/tasks/2026-12-01-community-social-tabs.md)与runtime/community-social-tabs。自审和差异空白检查通过；无后端/API/权限/迁移/依赖变化，未重跑后端/AI/完整发布审核E2E，未提交推送，保留全部既有修改。后续按用户要求再完善推荐、关注流与热门算法。

## 头像同步与公开主页留白已修正（2026-12-01）

- 私人侧栏原仅传昵称，遗漏头像URL；上传后也无共享更新。新增avatarState供侧栏/全局菜单共用，上传成功更新版本，同URL重新取图；换号与旧请求隔离。
- 公开页封面88px、头像72px、统计同行与本人操作横排；作者栏240px并为单卡；手机72px封面/56px头像、独占按钮行，空态高度收紧。原功能/入口保留，未改后端/API/权限/数据库/依赖。
- 完整前端62文件272项通过（265.75秒）；最终CSS后vue-tsc/Vite通过（Vite25.71秒），2项浏览器专项通过（55.7秒）。独立合成账号连续两次上传，像素核对顶部/侧栏/预览同步、刷新与公开页正确；桌面资料区约224px，320–1440宽度无整页溢出，页面错误为空。
- 产品/设计/模块/索引与历史草案已同步；见[任务记录](docs/workflow/tasks/2026-12-01-avatar-profile-polish.md)。保留既有修改，未提交推送；未重复后端/AI/全业务E2E。下一步按用户反馈定向调整。

## IDEA三端启动已修正并恢复（2026-12-01）

- 本机ignored runtime/dev-ports.json已保存5177/8085/8004，保留原Docker/WSL8084与原53793数据库。无参数dev.ps1 start已启动成功，重复start现核对PID/时间、核心或已记录子进程监听和三端健康后安全复用；未就绪/错误端口仍拒绝。
- workflow自检最终54断言通过；真实复用前后进程记录一致，指定8084被安全拒绝。Edge私人/公开职责专项1项通过（16.0秒/总18.8秒），浏览器和真实API均可访问。网址http://127.0.0.1:5177；文档和索引已同步，未提交推送。
- IDEA旧MySQL2038截图当前未复现，项目数据库探活与TCP查询正常；未清库或改系统MySQL。窗口有持续用户输入，未强制代输；已在同项目PowerShell实际验证命令，不声称IDEA中已手动运行。完整证据与步骤见[启动排查](docs/workflow/tasks/2026-12-01-idea-startup.md)。

## 公开主页与私人中心职责已按D32调整（2026-12-01）

- 同日菜单精修：按用户要求删除“我的主页／个人中心”右侧“公开展示／私人管理”文字及其闲置样式，保留五项入口和原操作；仅局部文案呈现，验证见runtime/account-boundaries/menu-label-*.log。

- 用户十五条新要求覆盖D31中间仪表盘：/account默认私人收藏，移除重复名片/公开流/统计/快捷卡/学习进度，保留原私人列表与稿件状态；圈子/资格/资料/安全/隐私有独立栏目。关注/粉丝/home旧链接转统一用户主页，设置与资格锚点兼容；公开页本人编辑/管理指向私人profile/publications。
- 头像菜单五入口，知识库/学习是独立授权占位。原编辑/头像与未保存保护复用，安全/隐私没有API的部分明确说明。公开profile服务端对本人/他人都只返回公开角色，完整角色留在/me/profile-summary；不是仅前端隐藏。新JAR已打包并由dev.ps1恢复5177/8085/8004。
- 最终前端61文件269项通过（233.97秒），后端个人中心26项通过（66.53秒/Maven1:54），最终vue-tsc/Vite通过（23.38秒）。新服务浏览器最后2专项通过（33.8秒），真实确认管理员公开/私人角色分离、5个私人接口匿名401、4项他人私人对象404、3页匿名重定向、未保存query拦截和新入口；见[任务记录](docs/workflow/tasks/2026-12-01-account-boundaries.md)与runtime/account-boundaries/browser-auth-final.log。
- PRODUCT/DESIGN/相关模块/契约/索引及之前公开页、旧主页标签/头像菜单文档已同步当前规则；旧D31只是中间历史，不据其268测试宣称当前版本。截图已目视检查；保留所有原修改，未提交推送。下一步仅按用户反馈定向完善，不自动开发改密、隐私配置、学习、私信或视频服务。

## 用户公开主页已实现并验收（2026-12-01，D30）

- 同日补齐图05视频栏目：讨论后增加可切换“视频”，暂未开放空态、刷新保留。VIDEO仅本页展示状态，不发API请求、不伪造计数或内容；切换时废弃旧列表响应。定向3文件15项通过（9.01秒），Edge专项1项通过（场景9.9秒/总16.2秒，video-browser.log），7种宽度无溢出、页错误为空；视频导航的新390px截图已目视确认。详细结果见任务记录video-*日志。

- 私信追加后的手机排版修正：操作区取消78px缩进，独占资料卡内宽，关注/私信两列等宽对齐。既有Edge专项增加320/360/450宽度和按钮边界/等宽/同高断言，7种宽度通过（场景8.4秒/总14.6秒，buttons-browser.log），390px新截图已目视确认；仅局部CSS和浏览器断言，无业务/API变更。

- 同日追加：按用户新要求，在他人主页关注旁展示描边“私信”占位按钮，原生禁用并常显“暂未开放”；本人不显示、不发接口请求。此项替代原设计隐藏私信的约定。桌面/手机新截图已目视检查；追加验收日志见任务记录及runtime/public-profile-design/message-*.log。

- 用户明确要求按[完整草案](docs/superpowers/specs/2026-11-30-public-profile-design.md)实现图05。公开页完成山水封面、白色人物资料、全部分享/文章/讨论服务端筛选、作者栏及本人编辑/管理入口。独立CSS与本地向量素材限定本页；共享ProfileHero、AccountView、account.css本轮哈希未变。无后端/API/依赖/迁移变更，无私信/访客/兴趣/最近活跃假数据。
- 前端完整59文件262项通过（189.77秒）；最终仅CSS调整后的vue-tsc/Vite通过（Vite14.71秒），Edge专项1项通过（场景10.6秒/总13.9秒）。真实公开24项跨页、筛选/搜索/刷新/空态、关系与本人入口、私人标签往返通过；1440/1024/768/390无整页溢出且pageerror为空。最终截图已目视检查，手机昵称挤压已修。
- 环境跨日已停止：最初5177拒绝连接；dev_mysql旧PID11944被ChatGPT.exe复用，确认无53793监听后仅修复runtime PID元数据，保留原副本，未停止该进程。dev.ps1恢复5177/8085/8004（8084原Docker/WSL转发不动），readiness与真实业务通过。没有变更数据库内容或修复启动脚本本身。
- 失败历史、命令、范围与限制见[任务记录](docs/workflow/tasks/2026-11-30-public-profile-design.md)，截图runtime/public-profile-design/profile-{desktop,mobile}.png。保留全部既有修改，未提交推送；未重复后端/AI/全量业务E2E。下一步按用户对此页反馈定向调整，不自动进入图06个人中心或其他模块。

## 社区Tag前台已完成并验收（2026-11-30，D29）

- 用户“把前端的做了”，并明确选填、最多5个。TopicSelector、TopicLinks、TopicExplore、CommunityTopicView和topic-front.css已实现，发布/卡片/阅读/冻结审核可见Tag，稳定话题路由复用PostFeed.topicId与五目的筛选；讨论本地草稿、文章服务器草稿及从话题页预选均接入。
- 必要后端V17版本关联与CommunityTopicAssignments，公开列表/统计只按当前有效发布版本；文章修订继承，省略保持、[]清空；归档不允许新选。旧请求哈希兼容；没有正式知识映射时保持空态，不按同名猜关联。契约/索引/模块/D29已同步。
- RED未知topicIds返回400；首轮27项通过。扩展6类83项82通过/1新增测试失败（ADMIN无审核权）；修正为独立审核夹具后话题7项全部通过，生产权限未扩大，不合并冒称单次83全通过。完整前端58文件257项通过（650.56秒），最终vue-tsc/Vite通过（30.42秒）。新JAR打包55.354秒，dev.ps1恢复5177/8084/8004、readiness UP。
- 按用户参考新增15个常用目录话题，不改已有话题状态。独立Edge专项1项通过（场景21.3秒/含启动1.1分钟）：实际讨论发布/刷新/Tag跳转/目的过滤、文章草稿保存刷新、话题预选、390px无溢出、pageerror为空。首次脚本精确label匹配数0导致超时，改可访问combobox定位后通过；没有加长超时掩盖故障。
- topic-desktop/mobile及editor-desktop截图已目视检查；合成讨论仅1条已SUSPENDED，测试草稿已删，原187资源/198修订/153档案与10旧分区的已有范围指纹保持。准确日志、版本指纹与限制见runtime/community-tags/final-manifest.json及任务docs/workflow/tasks/2026-11-30-community-tags-frontend.md。未提交推送，保留全部前轮修改。
- 后续：正式知识显式映射维护、话题别名与可审核历史内容归类；当前无映射时显示空态，不伪造关系。未重复全后端/AI/全量空库建表，之前Windows默认表文件占用不宣称修复。

## 五目的分区已切换并验收（2026-11-30，D28）

- 用户明确只保留知识讨论/学习心得/资源分享/学习求助/文化随谈。列表只返回PURPOSE；V15归档其他九个旧分区，旧帖/修订/成员不删且仍可按旧链接阅读。V16保持隐藏legacy-content文章容器的FORMAL/active=0身份，避免旧文章草稿冲突。两迁移均追加，未改已执行迁移。
- 社区首页、讨论及文章选择器共用五区；管理页去掉新建界面，分区概览不再伪装成Tag。旧管理员创建API保留兼容但结果不进入前台目录。话题Tag与独立聚合页仍属下一批。
- V15首轮扩展59项52通过/7失败，定位内部容器冲突；V16后六类64项全部通过（4分58秒）。前端初轮4文件30项，最终2文件3项及vue-tsc/Vite构建通过。187资源/198修订/153档案既有范围指纹保持，分区状态按需求变化。
- 未提交推送，保留全部前轮修改；任务docs/workflow/tasks/2026-11-30-community-five-sections.md。打包和dev.ps1恢复5177/8084/8004成功；独立Edge专项1项通过，真实导航/发布下拉精确五区、分区跳转/选择、1440/390无溢出且pageerror为空。用户IAB停在登录页，未代输凭据。未跑全量后端/AI/全量空库迁移。下一步仍是版本化Tag和独立话题聚合。

## 已调整：发布页分区下拉框（2026-11-30）

- 用户要求去掉“选择分区”的初始样式。仅SectionSelect.vue增加局部草本绿/暖白背景、10px圆角、自绘箭头、占位/悬停/聚焦/禁用与减少动画状态；讨论发布和文章编辑共享生效，原生select、分组、权限过滤、必填和数据绑定保留。未提交推送。
- test-changed -PlanOnly证据runtime/community-select-plan.log；仅局部呈现无业务变更，未重复后端/AI/全前端。vue-tsc/Vite构建通过，runtime/community-select-build.log；差异检查通过。真实发布页502px宽目视通过、无页面横向溢出、原生菜单Alt+Down展开/Escape关闭通过，未修改用户输入或发布内容。
- 社区目的/话题第一批状态仍如下；下一批发布Tag/独立话题聚合尚未实施。


## 第一批已完成：社区目的目录与话题后台，下一步发布/聚合（2026-11-30，晚间session-resume）

- 用户“根据设计草案开始吧，可以一步一步来”后，按草案推荐采用平台维护话题、五个官方目的目录；旧分区/资源不猜分类。实施计划docs/superpowers/plans/2026-11-30-community-purpose-topics.md，任务docs/workflow/tasks/2026-11-30-community-purpose-topics.md。当前main/c7ae7079，保留全部既有修改，不提交推送。
- 已新增V14：section_kind与五目的、community_topics、仅ADMIN获得community:topic:manage。旧sections列表继续LEGACY，新/community/purposes只读目录供下一批接入。TopicService/Controller提供普通启用列表/归档详情、管理员列表/创建/更新、NFKC/空白/大小写重名、审计和乐观锁；不伪造帖子/参与统计，尚未添加帖子topicIds/前台聚合页。
- 前端已完成并部署后台/admin/community/topics；表单保留输入，名称冲突可改名重试，过期版本需核对后显式采用版本号，旧核对结果不污染新表单。独立headless Edge专项1项通过，实际创建/并发更新/归档、普通账号403、五目的和四尺寸已验；用户现有浏览器登录态未替换。2条合成验收话题已归档，未物理删除。
- 首轮完整后端222项219通过/2旧基线失败/1Windows文件占用；下午7项补验中身份基线、知识目录升级等5项通过，另有空库文件占用和测试角色代码过长错误。晚间修正夹具（不扩宽真实字段）后话题4项通过；改变临时新表表空间模式后空库1项通过，原配置已在finally恢复1、现有表Single布局未变。不能声称默认Windows独立表文件环境已永久修复或最终整套222同命令重跑通过。
- 前端完整55文件250项通过，后补逻辑/用例后的最终3文件9项通过；AI62通过/10跳过；最终vue-tsc/Vite通过（31.34秒），新JAR打包通过并由dev.ps1恢复5177/8084/8004，实际readiness UP。准确命令、失败、环境差异、日志与限制见[任务记录](docs/workflow/tasks/2026-11-30-community-purpose-topics.md)。
- 既有resourceId<=1085的187资源/198修订/153帖子档案与10旧分区，部署前后数量和SHA一致；只保存摘要，不扩称全库不变。最终admin-desktop/mobile截图已目视检查，diff --check通过；新索引/契约/模块/D27已同步，未提交推送。
- 下一动作：第二批接讨论/文章版本化topicIds及审核，然后独立话题聚合页、真实统计与知识关联；旧内容目的仍待可审核整理。不把第一批后台与元数据API当完整新模型，前台仍是兼容的D26页面。

## 设计阶段记录：社区目的分区与独立话题聚合（2026-11-30，已进入上方实施）

- 用户本轮改变功能方向：分区按知识讨论/学习心得/资源分享/学习求助/文化随谈等发布目的，知识主题与具体对象改由Tag表达；话题要独立聚合页。当前运行代码仍是下方D26，不据其视觉验收宣称新业务模型完成。
- 已核对当前无社区topic字段、版本化分区、知识标签权限耦合及原自建两级分区规则冲突，新增[完整设计草案](docs/superpowers/specs/2026-11-30-community-purpose-topics-design.md)与[任务检查点](docs/workflow/tasks/2026-11-30-community-purpose-topics.md)。不修改业务代码、迁移或146条既有资源；保留开始前所有修改，未提交推送。
- 正在等待话题创建方式的产品选择：平台维护还是用户创建。随后确认固定五区与原自建分区/成员自治如何衔接；不能把建议默认为新业务规则。下一步沿设计第9节完成确认并形成契约/迁移方案，再实施。此次仅文档，未重跑业务测试/构建。

## 已完成科普社区发现页重构，待用户确认（2026-11-30，D26）

- 用户明确要求继续下一个科普社区；main/c7ae7079，保留全部开始前修改，未提交推送。本轮仅/community首页及共享组件可选compact呈现，不重构分区、阅读器、编辑器或治理。
- 紧凑三栏、分区导航、类型/发布工具栏、搜索排序、连续白色内容流、真实分区话题/成员数和本页分享者已实现。原讨论与文章工作空间权限、D21资格归属、摘要/日期/互动/分页和晚到响应保护保持；无后端/API/依赖/迁移变化，无假推荐/热门/关注状态/封面。
- 完整前端54文件248项通过（runtime/community-design/frontend-all.log，122.60秒）；后续仅修CSS，最终vue-tsc/Vite通过（build.log，17.50秒）。RED与测试stub Boolean类型修正历史保留；未跑后端/AI/全业务E2E。既有Test-Policy前端规则覆盖新增入口，无例外。
- 真实库当前146条、9个根分区，与旧2条快照不同；保留数据，不清库。真实第1→2页、类型/搜索/排序/空态、分区搜索/我的分区、作者、分区、评论锚点、发布编辑入口及科普页往返已验。手机旧display:contents/栅格继承冲突已修，390/768/1024/1280/1440无整页横向溢出；最终error日志为空。
- 截图runtime/community-design/community-{desktop,mobile}.jpg已目视对稿；默认尺寸恢复，独立验收标签保留/community，原用户分区标签未回退。D26、PRODUCT/DESIGN/MODULE_INDEX、community模块及design-qa同步；本轮差异审查与准确命令/限制见[社区重构记录](docs/workflow/tasks/2026-11-30-community-design.md)。下一步只按本页反馈定向调整，不自动改个人主页、编辑器或后续模块。

## 已完成科普中心目录重构，待用户确认（2026-11-30，D25）

- 用户已明确授权继续科普中心，本次/science任务取代旧状态“不能自动进入”的限制；main/c7ae7079，全部开始前修改保留，未提交推送。
- /science实现左分类、植物横幅、书籍/视频/文档入口及真实书目卡片，搜索/分类/分页/旧响应/空态/重试接真实已审核有效来源。服务端可选sourceTypes在计数分页前过滤；无API权限/审核/迁移变化。视频明确待开放，不伪造封面、推荐或热度。公开书目返回科普中心，操作书目仍返回工作台；详情/阅读器主体未重构。
- 后端6类70项通过（backend-tests.log）。完整前端52文件243项通过（frontend-final.log，112.02秒）；最后补书目返回链接及测试后6文件18项通过（frontend-last-fixed.log，38.02秒），最终vue-tsc/Vite通过（build-final.log，27.72秒）。不宣称最终53文件整套重跑。首次超时、分页RED、测试挂载断言修正均保留历史。
- Windows运行JAR锁定致初次打包失败，dev.ps1停止后重新打包成功。第一次启动TLS握手中断，真实JDBC查询成功后通过dev.ps1恢复5177/8084/8004；具体中断原因未确认，未改网络/TLS/DB。准确命令/失败/结果见[任务记录](docs/workflow/tasks/2026-11-30-science-design.md)。
- 浏览器真实分类全部12/书籍10/文档2、成功/空搜索、重置、书目/EPUB阅读、返回与知识页往返已验；1440/1280/1024/768/390无横向溢出、破图0、最终error日志为空。截图runtime/science-design/science-{desktop,mobile,mobile-nav}.jpg已目视对稿，默认尺寸恢复、保留/science。未造库验真实跨页，分页由组件/Java测试覆盖；未跑全后端/AI/全业务E2E。
- D25、PRODUCT/DESIGN/MODULE_INDEX、source/platform模块及契约已同步，git diff --check通过；本次任务自审无可操作问题。下一步只按用户本页反馈定向调整，不自动进入社区或重构阅读器。

## 已补齐全站导航，待用户确认（2026-11-30，D24）

- 用户指出导航此前未按稿修改；本轮仅补齐PortalLayout、AccountMenu标签、AccountIcon及独立portal-navigation.css，移除首页/知识页对页头的覆盖。品牌与主菜单靠左，学习门户更名首页，全门户常驻真实知识搜索，右侧消息/私信与头像“我的”；原工作空间权限、账户菜单/退出流程、D21资格入口和Footer保持。
- 通知/私信/公开用户搜索没有现有接口，前两项明确待开放且禁用，搜索只承诺知识。没有后端/API/模型/审核/权限变更。已有全部未提交修改保留，未提交推送。D24及PRODUCT/DESIGN/MODULE_INDEX、account/platform模块文档同步。
- 已预览test-changed计划；本轮共享前端全套npm --prefix frontend test -- --maxWorkers=1通过51文件238项，169.16秒（runtime/portal-navigation-full.log）；vue-tsc/Vite最终构建通过，Vite19.30秒（portal-navigation-build.log）。初次新增测试User类型缺字段导致构建失败已修复。git diff --check通过；未重跑旧任务后端/AI或全业务E2E，工作区保守计划包含的旧改动不作为本轮已验证内容。
- 浏览器通过站内链接依次检查知识/社区/个人/首页及返回知识；全局搜索真实关键词去空格，3项变1项；手机导航与工作空间展开/Escape关闭，账户入口保留。1440/1280/1024/768/390无横向溢出，error日志为空；最终44px按钮调整后复查390，无溢出。完成导航比稿与截图，恢复浏览器默认尺寸，保留/knowledge页面供查看。
- 截图runtime/portal-navigation/{header-desktop,knowledge-desktop,knowledge-mobile,mobile-menu}.jpg；准确范围与差异见docs/workflow/tasks/2026-11-30-portal-navigation.md和design-qa.md。旧知识页final-manifest是D24前快照，不能再作为当前共享页头版本证据。下一步只接受用户对导航/知识中心的确认或定向调整，不能自动进入科普中心。

## 已完成本轮知识中心目录还原，待用户确认（2026-11-30，D23）

- 用户在首页认可后授权知识中心；本次session-resume核对main/c7ae7079及当前差异，发现旧状态遗漏该任务，已补记而未回滚代码。已有全部未提交修改保留；未提交推送。仅/knowledge目录页，未进入科普中心，详情/比较工作台未重构。
- KnowledgeListView、KnowledgeCatalogCard及knowledge-center.css实现左类型导航、古籍横幅、六类入口、紧凑列表、真实本页选读/比较/依据入口。查询、目录/标签、分页、旧响应、结构字段、来源与比较选择保留；无后端/API/权限/迁移变化。D21资格入口规则保持。
- 早上完整前端51文件236项通过（knowledge-design-frontend-full.log，97.12秒）；后补分页测试后5文件21项通过（knowledge-design-final-tests.log，11.75秒），最终vue-tsc/Vite通过（knowledge-design-final-build.log，11.06秒）。最后纯CSS细调后重做构建；不宣称最终整套237项同命令重跑。首次素材未落盘导致测试/构建失败的历史保留。
- 真实浏览器已验证关键词、六类切换/关键词保留、专属目录/空态、清除筛选、来源跳转至原详情依据、比较工作台入口；1440/1280/768/390无横向溢出，图片无失败，error日志为空。当前库只有3条中医概念/无正式方剂，真实分页/多方剂对照未在浏览器造数据验收，相关交互由组件/消费者测试覆盖。
- 恢复后未再改生产代码或重复全量测试；重建休眠浏览器绑定后确认当前3项/6类/0破图/0资格申请链接、1440宽无溢出、error为空，保存knowledge-desktop-resumed.jpg。HTTP前端/后端/横幅均200、匿名知识API401，源码/依赖及产物核对记录runtime/knowledge-design/final-manifest.json。
- 已目视对照设计稿与实际截图并修正横幅裁切、三栏比例、字号和手机导航。准确差异、素材来源、测试范围见docs/workflow/tasks/2026-11-30-knowledge-design.md及design-qa.md。当前入口http://127.0.0.1:5177/knowledge；下一步等用户确认或只定向调整本页，不能自动进入科普中心。

## 已完成本轮封面精修，待用户查看（2026-11-30，D22）

- 用户已认可首页整体，仅反馈发现好知卡片同图。本轮仅修改HomeContent封面、home-design.css封面样式，新增homeCovers/HomeKnowledgeCover及4张原创主题WebP；其他布局、D21入口和真实API保持。已有未提交修改保留，未提交推送。
- 准确HERB canonicalName优先复用既有黄芪/陈皮图；无图条目在首页最多4项内使用不同文化主题插画，明确主题配图，不伪装实际药材/书籍封面。同集合顺序无关，集合变化可重新分配，不是数据库永久逐条封面。图片失败保留阅读能力，换图后恢复。
- 先预览home-covers-plan.log；RED复现重复图/缺模块后，相关4文件25项通过（runtime/home-covers-tests.log，4.91秒），最终素材齐备后vue-tsc/Vite通过（home-covers-final-build.log，12.54秒），dist四张素材齐全，git diff --check通过。未重跑后端/AI/全业务E2E。
- 浏览器真实现有列表3张分别为herbarium/scroll/book，图片全部成功；分类空→全部后恢复正常，1440/390无横向溢出，error日志为空。截图runtime/home-covers/{cards-desktop,home-desktop,home-mobile}.jpg已目视检查。完整来源和边界docs/workflow/tasks/2026-11-30-home-covers.md；DESIGN/MODULE_INDEX/account及D22已同步。
- 当前http://127.0.0.1:5177/。下一步仅按用户首页反馈调整，不自动重构下一模块。

## 已完成本轮入口调整，待用户查看：个人贡献资格统一归属（2026-11-30）

- main/c7ae7079，保留开始前全部修改，未提交推送。D21确认知识/科普阅读/社区/个人事务/工作操作的归属原则；仅调整入口和页面视觉，不进入下一模块重构。
- 首页底部共建区、全站Footer共建链接、工作空间菜单个人资格项、社区浏览常驻资格申请已移除；个人中心ContributionQualification身份与权限卡片为统一常驻入口。/applications复用原表单/记录/详情/进度/重新申请并显示个人归属；当前角色+最新申请映射五态，分页不改变最新资格判断。未知历史不伪造撤销。管理员审核/权限/API/后端/数据库未改。
- 完整前端49文件226项通过（qualification-entry-frontend.log，96.59秒）。最终补社区入口清理后6文件26项通过（qualification-entry-final-tests.log，9.66秒），vue-tsc/Vite通过（qualification-entry-final-build.log，13.59秒）。未宣称最终50文件整套重跑；没有重跑后端/AI或全业务E2E。
- 浏览器真实新qentry_账号覆盖初次申请→审核中→详情→未通过→重新申请→获批→工作空间→原文章编辑；仅对该新合成账号通过既有管理API撤销/恢复以验证状态，既有用户未修改。普通贡献者请求管理申请API为403。手机390px、桌面1440px无横向溢出，error日志为空；首页/Footer/社区入口均复核。
- 截图runtime/qualification-entry/account-final.jpg、applications-mobile.jpg、home-final.jpg等已目视检查。详细记录docs/workflow/tasks/2026-11-30-qualification-entry.md；PRODUCT/DESIGN/DECISIONS/模块索引及相关模块文档已同步，git diff --check通过。当前http://127.0.0.1:5177/account可查看；下一步只按用户反馈定向调整，不自动继续知识中心或科普中心重构。

## 待用户验收：首页按认可设计稿还原（2026-11-30）

- 用户授权本轮新设计覆盖历史首页微调限制（D20）。仅实现首页，知识中心/科普中心未开始；不提交推送，前轮修改全部保留。下一步只按用户首页反馈调整，确认并要求继续后才进入下一页。
- 紧凑横幅、独立生成素材、四入口、真实知识筛选/社区预览、学习侧栏及首页顶部搜索已实现；API/权限/迁移/后端未改。完整记录docs/workflow/tasks/2026-11-30-home-design.md。
- 完整前端46文件212项通过；最终布局/顶部搜索后3文件18项及vue-tsc/Vite通过。真实浏览器验证搜索/登录跳转/真实内容/分类/收藏与1440/768/390无溢出，error日志为空。截图runtime/home-redesign/home-desktop.jpg、home-mobile.jpg，视觉记录design-qa.md。未重跑后端/AI或全业务E2E。
- 当前入口http://127.0.0.1:5177/。页面部分内容来自开发库历史合成数据，未将设计稿示例写库。素材、能力差异及验证边界均见任务记录。

## 已完成：恢复角色标签与用户管理搜索（2026-11-30）

- 用户要求按session-resume继续未完成任务。核对main/c7ae707、工作区及实际代码：本人真实角色/隐藏重复基础标签、用户名昵称搜索及role/status服务端筛选已实现，未部署新JAR或完成浏览器交付。旧根状态漏记此任务，详细方案在docs/workflow/tasks/2026-11-27-user-search-roles.md；所有前轮修改保留。
- 11月27日专项：后端2项通过（user-search-backend-green.log），前端15项通过（user-search-frontend-green.log）。完整后端runtime/workflow/20261127-160610-827-5390fca2实际217项，197通过/18失败/2错误，全部失败来自SourceReading/SourceWorkflow/SourceObjectStore的MinIO 19000连接失败，不能称整体通过。当前MinIO已healthy，无需重建数据。
- 本次预览user-search-resume-plan-20261130.json后定向补验上述3个失败类与IdentityIntegrationTest/PersonalCenterIntegrationTest，user-search-backend-recheck-20261130.log共67项全部通过（零失败/零跳过）。完整前端46文件211项通过（user-search-frontend-full-20261130.log，单worker309.84s），vue-tsc/Vite通过（user-search-build-20261130.log，Vite29.63s）。AI补验runtime/workflow/20261130-091409-519-e4cfa10c：62通过/10既有条件跳过。保留旧217项失败快照，未重跑历史迁移组或将其冒充本次完整217项通过。
- 新后端已打包并按dev.ps1恢复5177/8084/8004，证据user-search-package-20261130.log和user-search-start-20261130.log。浏览器首轮因旧fixture密码超出既有10–12位限制而400，未改注册规则，改合法测试密码后user-search-browser-recheck-20261130.log通过（36.1s）；补角色标签可见等待、禁用截图动画后user-search-browser-final-20261130.log再次通过（11.7s，14s总耗时）。覆盖25条分页、组合/字面搜索、状态恢复后保留筛选、角色变更本人即时标签/他人不公开后台角色、401/403、重置及390px无横向溢出，pageerror=0，仅新建uf_合成账号。
- 桌面/手机截图runtime/user-search-browser已目视核对。本次代码及调用者、SQL转义/同条件count、只读快照、权限、本人/他人资料、异步旧回写与更新后分页自审完成，无未处理的本次范围问题；git diff --check通过。已同步契约、模块文档、MODULE_INDEX、DESIGN；既有策略覆盖新测试，无迁移或Test-Policy特例。当前入口http://127.0.0.1:5177/admin/users与/account，健康/源码/产物证据runtime/user-search-final-20261130.json。未提交推送，后续仅按反馈定向调整。

## 已完成：我的主页并入标签并设为默认（2026-11-27）

- 用户明确要求我的个人主页与收藏同组并默认主页。已改personalCenter默认home、AccountContent新增首标签和公开发表读取、AccountView删重复侧栏。/account?section=bookmarks等原明确链接保留；主页走公开/users/{本人}/publications，草稿/审核仍在我的发表。未改后端或认证规则，前轮未提交改动保持。
- 先RED：runtime/profile-home-red.log两文件6项中3失败（旧默认bookmarks、缺少主页标签与公开请求），补实现后完整前端profile-home-frontend.log45文件208项全部通过（maxWorkers=1，110.55s），profile-home-build.log的vue-tsc/Vite通过（Vite14.65s）。观察到约450MiB空闲内存后采用串行验证，未放宽断言或超时；后端/认证等源码哈希不变，范围依据见profile-home-validation-scope.json。
- 浏览器首轮profile-home-browser.log四项通过/两项脚本预期失败：资源返回现在默认主页，旧流程需显式选择收藏；公开发表倒序与收藏排序不同。核对代码/截图后只修脚本，profile-home-browser-final.log两项定向全部通过（23.0s），覆盖主页空/24条公开列表、分页/刷新/键盘、私人收藏和草稿隔离、390/768px无页面溢出，pageerror=0。截图runtime/profile-home-browser已目视检查。
- 本轮差异、调用者、公开/私人接口及异步回写已自审，git diff --check通过；DESIGN、MODULE_INDEX与模块文档同步，现有测试策略自动涵盖新增AccountContent.test，无Test-Policy特殊规则。当前http://127.0.0.1:5177/account刷新默认主页，健康和源码/产物证据见runtime/profile-home-final.json。任务记录docs/workflow/tasks/2026-11-27-profile-home-tab.md；未提交推送，后续仅按反馈定向调整。

## 已完成：头像菜单与重复入口精简（2026-11-27）

- 按用户明确反馈：公开主页删侧栏人物关系，本人侧栏删重复关注/粉丝及底部账户设置，保留资料区统计与编辑按钮。顶部仅头像，点击菜单只有个人中心和退出登录；手机头像在折叠导航外保持可见。
- PortalLayout/portal.css新增AccountMenu组件，复用UserAvatar、profile-summary与session.logout。支持Tab/Escape/外部点击/路由关闭、头像换号旧响应隔离、退出失败菜单内重试；修复按钮禁用的无目标失焦误收起，以及清会话卸载菜单后未完成显式退出跳转。未改后端、认证/store/client、迁移、依赖或配置，既有账号保留；未提交推送。
- 最终完整前端44文件206项通过：runtime/avatar-menu-low-concurrency-final.log（maxWorkers=2，87.63s）；最终vue-tsc/Vite通过：avatar-menu-build-verified.log（Vite55.12s）。此前默认并行运行204/206通过、ApplicationsView两项5000ms超时；源/断言无改动，单独10项通过后降低工作进程复验整套通过，不将原失败改称通过。后端216项和AI62通过/10跳过复用上轮同源码与依赖结果，核对见avatar-menu-reuse.json。
- 浏览器avatar-menu-browser-verified.log专项通过（36.4s），真实头像、键盘、390px、菜单与移动导航互斥、重复区域删除、失败503提示/重试、真实退出与私有页重定向，pageerror=0；关系链本轮avatar-menu-browser.log已通过。前两次菜单失败、RED/GREEN证据保留，详见docs/workflow/tasks/2026-11-27-avatar-menu.md。
- 截图runtime/avatar-menu-browser/{menu-desktop,menu-mobile}.png已目视核对；本轮代码与直接调用者自审、git diff --check通过。当前http://127.0.0.1:5177/account可刷新查看，服务健康与源码/产物证据见runtime/avatar-menu-final.json。仅按反馈继续定向调整。

## 已完成：个人主页与人物关系（2026-11-27）

- 已获用户授权按完整方案实施：先完善人物关系，关注内容流后续做；其他登录用户可看他人关注/粉丝，收藏/历史/点赞仍本人私有。设计与计划在docs/superpowers/{specs/2026-11-27-personal-relationships-design.md,plans/2026-11-27-personal-relationships.md}，决策D19。
- 已实现公开关系列表接口、viewer/owner分离与原/me兼容；前端FollowButton/RelationshipList共用，紧凑资料区、公开主页搜索、社区头像入口与侧栏预告压缩。未增加迁移、修改既有账号或提交推送。
- 专项先RED后GREEN：新后端测试原404失败，补接口后1项通过（runtime/relationships-backend-{red,green}.log）；新前端组件缺失时失败，补齐后4项通过（runtime/relationships-frontend-{red,green}.log）。后续增加失败重试和公开统计链接两项，最终完整回归已覆盖全部6项。初次文件生成的路径/管道编码错误未生成文件，不计通过；后续用绝对路径patch修正。
- 完整回归runtime/workflow/20261127-145255-115-f902d8ca/result.json为selected-checks-passed：后端216项零失败/零跳过，前端43文件202项、vue-tsc/Vite通过。契约补齐后的最终计划为runtime/relationships-plan-final.json，新增AI层单独补验runtime/workflow/20261127-145608-643-53a27e98完成，62通过/10既有条件跳过。后端完整回归耗时24分钟，主要为历史迁移临时建库；线程/只读数据库状态确认执行中，未重复启动相同套件。
- 新JAR由当前已编译类通过jar:jar/spring-boot:repackage打包（runtime/relationships-package.log），dev.ps1安全恢复5177/8084/8004（relationships-start.log），数据库/MinIO保持。浏览器首轮6项中4通过、2测试脚本失败：旧文章定位/状态断言未跟随既有Markdown编辑器，新关系登录多传nickname。修正脚本后relationships-browser-recheck.log两项定向通过；手机关系导航靠左微调后relationships-browser-final.log关系专项再次通过（1.8m），pageerror=0，390/768/1440无横向溢出。截图runtime/relationships-browser/已目视检查。详见docs/workflow/tasks/2026-11-27-personal-relationships.md。
- 本次差异、调用者、公开字段/归属、幂等及异步回写已自审，无未处理的本次范围问题；git diff --check通过。当前入口http://127.0.0.1:5177/account，新增接口运行在8084；最终健康与产物/源码哈希见runtime/relationships-final.json。后续仅按反馈定向调整，关注内容流仍未实现；不提交推送。

## 已完成：管理端自审入口与弹窗错误（2026-11-27）

- 用户复现本人申请仍能打开处理表单，后端拒绝自审的错误显示在弹窗后方。根因是UI只判断PENDING，未比较userId；decide失败又使用页面顶部error。保留本人记录可读，不过滤列表；本人待处理按钮禁用且显示“本人申请，需其他管理员处理”，详情移除自审动作，select/decide均防御性校验。审批错误移到弹窗表单前，滚动/聚焦提示并保留意见；AdminUsers角色保存失败同样放进角色弹窗。
- 截图所示字段有真实数据，改动前vue-tsc已通过（runtime/application-self-review-type-before.log）；两页改为明确类型的计算属性/状态函数，未修改字段或绕过类型检查。未现场验证IDE诊断是否刷新。后端/API/审批规则/迁移均未修改，已有未提交改动全部保留，未提交推送。
- 新专项先RED再GREEN，最终ApplicationsView.test 6项通过；前端全量42文件196项及vue-tsc/Vite通过，证据runtime/workflow/20261127-141444-294-59f9859b/result.json；后端explicitRoleGrantIsAuditedAndSelfReviewIsRejected 1项通过（runtime/application-self-review-backend.log）。本轮前后后端diff经换行规范化比较相同，依赖锁/tsconfig/client/types哈希相同，复用上轮215项后端完整结果，未重复迁移回归。
- 首次浏览器两项因5177 ECONNREFUSED失败：当时三端应用进程均已退出、记录PID/启动时间均不匹配，未冒充业务通过。已备份失效记录，按dev.ps1安全清理并恢复5177/8084/8004，后端UP，数据库/MinIO保留。就绪复验中，自审/审核错误步骤成功，角色检查因测试脚本点击隐藏的原生checkbox超时；改为点击真实可见标签，保留失败日志，未强制点击或修改组件交互。
- 最终runtime/application-self-review-browser-final.log两项全部通过（40.9s）：合成只读本人记录禁用且无审批请求、409审核错误在弹窗表单前/自动聚焦/意见保留、390px错误可见且无横向溢出、403角色错误在角色弹窗内/选择保留；以及真实新账号提交→他人审批→本人资格同步流程。pageerror=0；合成错误响应不宣称真实后台故障，后端真实自审拒绝由上述JUnit专项验证。截图runtime/application-self-review-browser/，未改写既有账号或申请。
- 本次增量差异及调用者、新测试已自审，无未处理的本次范围问题；git diff --check通过。runtime/application-self-review-final.json记录前端200、后端UP、后端源码差异未变与前端完整回归通过。当前http://127.0.0.1:5177/admin/applications可刷新使用，未提交推送。

## 已完成：资格申请详情与筛选（2026-11-27）

- 用户要求申请记录可点开详情，管理端可筛选已处理/待处理。个人ApplicationsView与AdminApplicationsView复用RoleApplicationDetails，显示申请编号、申请人、状态、完整说明/处理意见、提交/处理时间；手机弹窗内容内部滚动，关闭按钮保留可见。个人记录新增刷新并同步/me资格，不修改既有账号、申请或角色规则。
- 管理端ALL/PENDING/PROCESSED服务端筛选，IdentityDtos.ApplicationFilter→Controller→Service→Mapper.APPLICATION_WHERE，列表与total同条件；个人列表仍仅本人；状态切换回第一页，审批后空尾页回到有效页；详情无新增跨用户读取接口。补齐reviewerId/reviewedAt前端类型，换号清理详情/说明与旧异步响应防护。无迁移、依赖或审核权限变更；此前端口任务修改全部保留，未提交推送。
- 专项：前端ApplicationsView.test先RED后GREEN，最终3项通过（runtime/application-details-targeted-final.log），含空尾页回退；后端applicationFiltersUseMatchingCountsAndPreserveOwnershipAndPermissions先RED（筛选总数不匹配）后GREEN，涵盖分组/total/分页/非法参数/无权/本人归属。日志runtime/application-{details,filter}-*.log。初次vue-tsc行类型失败已用显式RoleApplication修正；最终构建通过。初次打包因Windows运行JAR锁定失败，dev.ps1安全停应用后打包成功并以5177/8084/8004恢复；MySQL/MinIO未停止。
- 浏览器frontend/e2e/applications.spec.ts：完整新合成账号申请→本人详情→管理员待处理详情/审批→已处理详情→本人刷新资格与意见通过；手机390px无横向溢出、处理意见可滚动到视口且关闭按钮保持可见，pageerror=0。初次服务未就绪代理500保留未计通过；最终稳定代码1项通过（runtime/application-details-browser-current.log，截图runtime/application-details-browser/）。未改写既有申请；验收仅新增application_前缀合成账号及申请，保留供复核。
- 已同步contracts/README.md、MODULE_INDEX、docs/modules/identity.md；本轮代码/调用者/契约及新文件自审完成，无未处理的本次范围问题，git diff --check通过。保守计划runtime/application-details-final-plan.json，全层回归runtime/workflow/20261127-105235-376-9b7dd05a/result.json为selected-checks-passed，5步骤退出0：workflow51、后端215（0失败/0跳过）、前端42文件193项、vue-tsc/Vite、AI62通过/10既有条件跳过。跳过不计通过，未跑全业务浏览器E2E。
- 当前入口http://127.0.0.1:5177/applications、http://127.0.0.1:5177/admin/applications；新JAR运行，服务健康/产物SHA见runtime/application-details-final-health.json。旧账号/申请与此前端口修改保留，未提交推送。本轮已交付，后续仅按反馈定向调整。

## 已完成：开发端口隔离（2026-11-27）

- 主工作区默认5177/8084/8004，后端固定127.0.0.1；Dev-Ports统一启动/环境导入/check-env解析，Vite与Playwright及示例环境同步主站入口。MinIO保持19000/19001→容器9000/9001，不改网络或其他程序。
- 独立worktree须runtime/dev-ports.json或三个完整显式参数；旧stage-three-batch-one已定向同步启动/导入/前端配置与共享helper，本地ignored配置15178/18085/18005，历史失效dev-services记录备份后由安全停止入口清理；未启动旧应用或改写旧库。
- 新增端口整数/范围/重复校验、占用服务/端点/PID提示、不自动跳号；同目录启动独占锁，成功前验证本次进程存活及前端HTTP。当前主站保持运行；Vite配置变更由开发服务器自动重载，未手动重启后端/AI或MinIO。未提交推送。
- 专项workflow最终51项断言通过（runtime/port-fix-workflow-final.log），覆盖profile、worktree拒绝回退、显式覆盖、非法/重复/占用、锁互斥/释放、代理/回调/Origin与IPv4绑定。真实重复启动被拒绝且原记录哈希不变、锁释放（port-fix-launch-guard.json）；check-env通过，主站/后端/MinIO HTTP200；Playwright --list加载21条/9文件，仅列举未运行浏览器业务。
- 保守全层计划已预览并执行：runtime/workflow/20261127-100804-243-d520fd30的后端214项中206通过、8失败，原因是IdentityIntegrationTest与CommunityWriteGuardIntegrationTest写死Origin=5173，而启动环境已切到5177。仅将这两个测试类改为读取实际SecurityProperties.allowedOrigins，保留恶意来源/CSRF拒绝断言；完整两类23项补验全部通过（runtime/workflow/20261127-103140-108-a20d5130）。不把首次失败改称通过，也不称最终同一命令全后端重跑。既有社区6项迁移/分类1项迁移均在首次全量通过。
- 前端41文件190项、vue-tsc/Vite构建及AI 62通过/10按既有条件跳过，证据runtime/workflow/20261127-102325-210-7b00620d；10个跳过不计通过。旧worktree相同Origin测试定向同步，mvn -DskipTests test-compile成功（runtime/port-fix-isolated-compile.log），未运行旧库业务测试。当前真实CORS OPTIONS允许5177来源200、恶意来源403（port-fix-live-cors.json）。
- 最终计划runtime/port-fix-final-plan.json；源码、调用者及两个工作区差异已自审，无未处理的本次范围问题；脚本检查及差异空白检查通过。当前入口http://127.0.0.1:5177/；后续本工作区直接dev.ps1 start使用固定默认端口，启动前如有既有服务仍需先使用本目录dev.ps1 stop。未重新执行浏览器业务E2E或重启后端/AI；测试结果仅适用于本次配置、环境和输入。

## 已完成：来源阅读第二版实施与验收（2026-11-27）

- main / 849710e21c41ffcb08a22390e8cc0e81e22e4fc0；保留开始前EPUB、治理规划和全部工作区修改，未提交推送。D18取代下方历史“仅设计暂停”。[完整交付、命令、失败与适用边界](docs/workflow/tasks/2026-11-26-source-reading/acceptance.md)，契约contracts/source-reading-v2.md。
- 已完成文件上传优先/书目修正/授权确认、MinIO流式原件、异步解析/重试/状态、不可变阅读版本/目录/块、按能力阅读/搜索/进度、精确摘录/跨书多引文、六类型知识整理、知识审核及独立修订建议。旧片段/解析/引用保留；重建追加版本，公开使用审核冻结版本；V11/V12/V13均已执行，禁止改写已应用迁移。
- 存储：同一tcm-learning-platform Compose项目的独立MinIO和转换容器，私有桶tcm-learning-sources，19000/19001；未新增Redis。6个LOCAL原件已全库备份后迁移，原文件/ID/grants保留；强制重建MinIO后全部读回校验，0个LOCAL。v2-storage-apply-fixed.log/v2-storage-after-recreate.log；备份before-minio-v12-20261126.sql与清单runtime/storage-migration-*保留。
- 运行：本次新JAR已打包，SHA256=73a6b8472a4f35767efa16c2c133156425729adaed22a76a9dc7dd7d154f8e72。当前http://127.0.0.1:5177，后端8084、AI8004；SERVER_ADDRESS=127.0.0.1、JAVA_TOOL_OPTIONS=-Xmx512m，经dev.ps1启动成功(v2-resume-loopback-start.log)。默认IPv6端口被WSL/Docker转发占用，未停止转发或改全局网络；重启命令见验收文档。最终后端/AI UP、MinIO200、匿名桶403(v2-delivery-health.json)。
- 验证边界：上次完整后端209执行/206通过/3失败，修复后共享84通过(v2-backend-final-shared.log)，不宣称最终全后端重跑；本次通知修复后最新16项通过(v2-proposal-notification-live-store.log)。前端旧完整188通过，后续最终4文件13项及类型/Vite构建通过(v2-pdf-page-mode-green.log/v2-delivery-frontend-build.log)。AI真实容器完整72通过、0跳过(v2-ai-all-real-final.log)，workflow33通过(v2-workflow-final.log)，相关代码未再变更。
- 浏览器最终3条均完成：v2-browser-delivery.log中EPUB与知识整理2条通过，新增PDF增强专项最后单独1条通过(v2-browser-pdf-final.log)，不称同一命令3条全绿。含真实上传/解析、目录/全文搜索/字号进度、四视口/XSS、手机选文直接保存、六类型草稿、多引文、审核/独立提案及固定引用定位；PDF.js真实原始页文字层、翻页画布变化、受限公开预览和DOC转换均已验收。
- 实际《伤寒论》25个阅读单元，原件下载哈希一致、未公开审批，最新source329/edition67；二进制DOC为生成格式夹具，source338/edition76，未冒充真实教材。仅记录ID/数量/哈希结论，不保存实际书正文截图。合成截图位于runtime/source-reading-acceptance，已查看桌面/手机阅读及手机整理面板。
- 本次收尾修复：独立提案通知跳到原作者编辑页；新提案保存跳转后busy不释放导致无法提交；PDF翻页丢失原始模式；新工作流原生控件样式及向导错误依赖阅读页CSS。均有定向/浏览器验证。保留RED与环境失败日志；Edge RAF暂停由仅测试进程禁用CalculateNativeWinOcclusion解决，不强制点击；审核夹具等待覆盖表单，不绕过审核。
- 限制：复杂样式/竖排不承诺完全复刻，扫描PDF不OCR，预览型内容禁可靠引用。50MiB等配置上限不等于大文件吞吐基准；G1与真实RAG执行仍属后续范围。
- 下一步：本轮授权实施与验收完成，按用户反馈定向调整；继续沿用已确认设计，不重做首页、历史审核或扩展未授权业务。工作区留待用户审阅，不自动提交推送。

## 设计第二版已交付、业务实施按用户要求停止：来源阅读与知识整理（2026-11-26）

- 用户在确认第一版后追加评审，最新范围为“先输出第二版设计、版本差异、模型/API影响与待确认决策，不继续全部业务实施”。完整[设计第二版](docs/superpowers/specs/2026-11-26-source-reading-design.md)、[差异与决策](docs/superpowers/specs/2026-11-26-source-reading-v2-review.md)、[任务索引](docs/workflow/tasks/2026-11-26-source-reading.md)。第一版原件已保留。
- 第二版保留审核/不可变引用/协作提案/MinIO兼容，补DOC隔离转换、能力驱动多模式、PARTIAL_SUCCESS及覆盖、扫描PDF安全预览、扩展媒体、通用reading_units与独立目录、跨书摘录/当前与其他草稿、配置化容量、受限引文及PDF原件交付策略。以上是方案，不是已实现能力。
- 已确认：同一Compose项目管理独立服务/卷；所有贡献者可提交独立知识修订建议；四授权分离及LEGACY_UNCONFIRMED原则。第二版新增D2-01预览型来源审核、D2-02受限PDF交付、D2-03容量候选测试配置仍待确认。用户后续确认不自动恢复本轮全部业务实施。
- MinIO已按单独授权新建并保持运行：tcm-learning-platform项目，127.0.0.1:19000/19001，私有桶tcm-learning-sources；应用往返/匿名403验证通过，根凭据未输出。未验证容器重建持久化，未切换现有Java存储或迁移历史原件。
- 开始前EPUB及治理规划的所有修改保留。第一版曾短暂实施的Python/Java/前端草稿及未执行V11也保留；三个实施代理均已停止。数据库仍V10、无storage_backend列；迁移工具未运行。当前旧运行Java/AI未重启；前端路由未新增，但共享编辑表单变更可能HMR生效，未经验证。
- 验证不能混用：Java存储2项+既有EPUB5项通过，确认集成上传500失败；后续单位命令被停止。Python某次43项通过后又新增失败用例，当前不判全通过。前端未测试/构建/浏览器验收。[准确文件、失败、日志和运行状态](docs/workflow/tasks/2026-11-26-source-reading/implementation-checkpoint.md)。日志中的MockMvc认证信息保持私有。
- 本轮后半段只改文档并进行只读核查。文档链接、内容一致性及git diff --check按本次记录核验，不把它们算业务验收。未提交推送，未删除历史数据，未开始G1或第四阶段RAG。
- 下一步：先核对第二版及新增决策；得到后续明确实施范围后，从M1模型/契约和安全用例收敛开始，不能直接执行尚未对齐第二版的V11或恢复第一版完整开发。

## 已完成：EPUB来源导入及实际书籍验收（2026-11-26）

- 依据session-resume在main / 849710e21c41ffcb08a22390e8cc0e81e22e4fc0恢复，保留开始前全部未提交修改，仅完成EPUB收尾，不进入G1。完整记录：[EPUB任务](docs/workflow/tasks/2026-11-25-epub.md)。
- 昨日迁移阻塞已定位到MySQL控制台日志的Windows文件占用错误32（具体占用进程未确认）；今天重启后的环境中，原失败方法1项及首轮全后端177项均通过。没有修改历史迁移、清库或调整系统安全配置。
- 实际《伤寒论》暴露ZipInputStream不能读取STORED+数据描述符的兼容缺陷；补失败回归后改用ZipFile中央目录读取，保留ZIP/XML/路径/容量限制，显式校验长度/CRC；只临时暂存原压缩包并自动清理。新增Java描述符/中央目录/CRC和Python兼容回归；未改权限、依赖或业务状态规则。
- 首轮合并计划退出0：后端177项、前端169项、类型/Vite构建、AI33项；runtime/workflow/20261126-091006-776-e3eed0b1/。后续归档修复定向复验15项（EPUB5+来源10）及完整AI34项通过，runtime/epub-compat-{green,ai}.log。未将修复前177项说成最终全179项重跑；未改模块复用首轮结果的依据见任务文档。
- 最终打包及dev.ps1重启成功；运行入口5173/8080/8000已更新。Edge专项真实浏览器1项通过，含合成EPUB上传→解析→预览→下载→来源审核、未审核来源越权拒绝、伪造/加密拒绝、桌面/手机及脚本隔离。实际书籍24章节930片段，全部片段摘要和原文件下载SHA256一致；来源159保留在独立验收账号私有草稿，未自动审核实际书籍。pageerror=0，临时归档残留0。
- 日志runtime/epub-resume-e2e.log，截图与artifact/实际书籍结果runtime/epub-acceptance/；任务记录保留早期夹具失败和真实兼容性失败，不计入最终通过。新增frontend/e2e/epub.spec.ts及模块映射已同步，diff检查通过。未修改原书籍文件、既有账号或清理测试数据，未提交推送。
- 本任务已闭合。下一步仅按用户反馈定向调整；第三阶段G1仍未实施，不因EPUB完成而自动启动。

## 已完成规划、尚未实施：第三阶段第二批治理闭环（2026-11-25）

- 本轮用户选择B：仅拆包、数据/API方案和验收计划，不修改业务代码；已确认先举报/裁决/申诉，后开放普通用户自建区。决策D07。
- 基线main / 849710e2，开始工作区干净；计划见docs/superpowers/plans/2026-11-25-stage-three-batch-two.md，含G1—G6依赖、旧举报兼容、通知/申诉/风险规则/分区/来源的数据与API提案及验收矩阵。
- 额度查询初次5小时已用78%、周44%，后续79%/44%；账户共享、不可精确换算token。本轮拟在88%前交接，保留约12%；不自动使用重置券或付费余额。
- 本次仅新增上述计划及更新DECISIONS/本状态；test-changed.ps1 -PlanOnly退出0，仅文档，未选择业务套件；git diff --check及新计划链接/占位检查通过。未改contracts/代码/迁移/权限/服务，未跑业务测试或浏览器验收，不提交推送。交接查询5小时已用81%（剩19%）、周44%（剩56%），未达本轮88%交接阈值。
- 已确认D08：首次站内通知成功写入当天按北京时间为第0天，第7天结束时截止；已读及重复通知不重算。仅更新规划、决策与状态，diff空白检查通过，未执行业务测试。
- 已确认D09/D10：同版本举报归并、不同版本分案，通过内容身份关联；申诉次数按案计算；新版本不解除资源级处置，跨版本重复事实人工核查，不自动重复处罚。仅规划更新，diff空白检查通过。
- 已确认D11/D12：普通删除不自动停用来源；明确阻断风险涉及来源版本时按治理决定暂停并复核，内容不受影响的分区/位置类下架仅复核；恢复须复核且不自动联动。仅规划更新，diff空白检查通过。最新额度5小时已用84%（剩16%）、周44%（剩56%），仍低于本轮88%交接阈值。
- 已确认D13：静默归档预告默认提前7天，普通成熟分区可配置3—7天，观察期/有恢复记录分区可配置14天；不改变观察期/延期或接管期限，不增加延期申请状态机。仅规划修改，diff空白检查通过。
- 已确认D14：只有讨论首次公开/文章首次审核公开重置静默计时，编辑/评论/点赞不重置，删除/下架不倒退；与观察期当前有效帖统计分离。
- 规划与本轮业务边界确认已完成。最终额度快照5小时已用85%（剩15%）、周45%（剩55%），未达本轮88%交接阈值。最终文档预览/链接/占位/空白检查通过；未执行业务测试，未开始G1实施。
- 下一步：本轮结束，仅交付规划。后续明确开发指令及重新核查额度后，从G1的迁移/API定稿与行为用例开始，不默认跨包开发。

## 已完成：知识搜索框样式冲突修复（2026-11-25）

- 复现个人中心 → 知识中心的站内导航后，账号模块全局 `.library-search` 将同名知识搜索框覆盖为224px宽。知识目录与方剂比较页改用独立 `.knowledge-search`，恢复横向布局、输入框单层边框和按钮不换行；不修改搜索业务。
- Edge真实浏览器沿上述导航路径验证1440/1280/768/390四视口、两页面共8项通过，Enter搜索正常，无横向溢出或pageerror；相关Vitest两文件8项、vue-tsc/Vite构建及定向diff检查通过。证据与修改后截图：`runtime/knowledge-search-fix/`。本次涉及三个知识模块文件及本状态记录，未提交推送。

## 已完成：知识类型 / 类型专属目录 / 通用标签重构（2026-11-25）

- 用户授权本轮后端/数据库/管理端完整业务改造。已实现固定六类型、31个初始类型专属目录、跨类型通用标签；后台动态维护、乐观版本/权限/审计；前台横向目录、类型切换清目录和分页、全部隐藏、独立标签筛选及准确空态。编辑器、审核阅读、版本对照、标签检索及修订复制同步。
- V10已在主站和既有隔离库执行；旧目录只读归档，旧版本正文/分类指针不改写，后续稿件需选有效目录或未分类。类型CHECK/赋值触发器与保存/提交/批准有效性校验落地；停用不撤销已发布知识。新权限knowledge:taxonomy:manage默认仅ADMIN，不授予知识审核。契约见contracts/knowledge-taxonomy.md，决策K01。
- 迁移前完整备份及指纹保存在runtime/knowledge-taxonomy/；最终校验主站15个既有知识版本/3个旧目录、隔离28个版本/3个旧目录均保留。非空旧标签关系由专门迁移测试覆盖。未清理旧业务或验收数据，未commit/push。
- 全后端174项执行：172项首次通过，2处旧迁移数9断言改为10后原失败方法复验2项通过（backend-all.log、backend-count-checks.log）；新增分类4项及迁移兼容通过。首次专项16项通过。后端package成功，两个环境部署JAR哈希一致。
- 全前端32文件167项及后续编辑/配置专项7文件18项通过，vue-tsc/Vite最终通过；AI24项、工作流32断言通过。原知识E2E和分类管理/标签/编辑保存E2E各1条通过，四视口无页面溢出/pageerror=0。打包及状态恢复后主站只读13项再次通过。
- 两套服务最终均运行新JAR：主站5173/8080、隔离5175/8082。任务启动脚本曾因statePath变量与环境导入冲突误写本地MySQL状态文件，已恢复原配置及服务记录，以原凭据重新认证（未重置密码），幂等DB启动和最终指纹检查通过；脚本使用独立变量名，临时认证文件已删除。产品/数据库内容未受此脚本错误影响，详见本轮记录。
- 新文件/接口/数据库/测试映射及PRODUCT/DESIGN/DECISIONS/字典/模块/契约已同步。完整文件清单、失败与复验边界、迁移说明、截图见[本轮交付](docs/workflow/tasks/2026-11-25-knowledge-taxonomy.md)。本次授权范围已完成，后续按具体反馈调整；推荐/RAG仍未实现，不将标签基础描述为这些能力已完成。

## 已完成：知识中心第二轮精细化（2026-11-25）

- 在 main / 1cdbceb1 的未提交工作区继续，保留前序所有修改。范围仅知识目录/详情/比较及其必要组件；不改首页社区、后端、接口、数据库和审核权限。
- 已实现：浅白卡片/核心属性/类型与目录分离/导航线性图标；用户提供黄芪与陈皮图片按HERB规范名严格匹配；来源抽取KnowledgeEvidence；阅读目录当前章节、版本与质量维护；比较成功自动定位/候选收起/调整恢复、三类组成标识/仅差异及双向sticky表格。图片只用于匹配条目的参考图，不宣称为版本审核附件。
- 新增文件：KnowledgeEvidence.vue及.test.ts、KnowledgeTypeIcon.vue、herbImages.ts、assets/herbs/{huangqi,chenpi}.png；另修改现有目录/详情/比较组件、library.css及相关测试。增量计划runtime/knowledge-polish/test-plan.log。
- 隔离真实E2E1条/4步骤通过（runtime/knowledge-polish/e2e.log）；比较定位时“正在读取”提示移除造成43px偏移已修复，实测标题顶109.55px/导航底90px。补充Edge28项及边界32项通过，含四视口、有图/无图、长名称/50段正文/12条来源、版本对照、纠错失败保留与实际重试、比较定位/调整/差异/双向sticky和加载失败恢复；无页面溢出、pageerror=0。有图和长内容使用明确标注的浏览器响应夹具，未写主站数据。
- 本轮全前端31文件163项通过（tests-final.log）；最后重复比较失败恢复候选的修复后，3文件9项及vue-tsc/Vite通过（tests-delivery.log、build-delivery.log）。初期测试/脚本失败及原因保留，不计为通过。无后端/接口/依赖/数据库/审核权限变动；未清理旧数据，未提交推送。
- 模块索引已同步；[完整本轮文件清单、测试边界、问题原因、三类页面截图与接口限制](docs/workflow/tasks/2026-11-25-knowledge-polish.md)。授权范围内已完成，后续仅按用户反馈定向调整；主站5173/8080和隔离5175/8082继续运行。此前第一轮159项作为历史记录保留，不混同本轮证据。

## 已完成：知识中心及方剂比较专项重构（2026-11-25）

- 知识目录突出真实搜索，保留全部及六类型单套导航、后台共享分类和分页；按实际药材/方剂/概念/其他类型字段分别展示，无图不造图。详情保留收藏、版本、纠错、来源与关联，动态章节导航和异步来源锚点避让；不可见版本安全提示。
- 唯一账号隔离方剂选择：目录/详情加入、跨搜索分页保留、2–3项限制、移除替换/清空；比较沿原接口，真实药材ID区分共同与差异，保留原用量依据，手机横向滚动固定维度。刷新清空有明确说明。
- 最终全前端30文件159项通过（runtime/knowledge-library/tests-final.log）；最后来源锚点补验2文件8项及vue-tsc/Vite通过（anchor-tests.log、build-delivery.log）。首次高并行超时证据保留，未修改社区测试掩盖失败。
- 独立5175真实E2E1条/4步骤通过：普通注册/赋权/来源审核/知识审核后13条正式验收记录，含六类型及2/3方比较、收藏与普通读者越权拒绝；主站保持真实空库。补充Edge42项通过、四视口无横向溢出/pageerror=0；另补验来源hash/键盘焦点/对比度通过。
- 无后端/接口契约/数据库/依赖/认证/审核规则修改，不改首页社区，不改写或清理原数据，未提交推送。完整本次文件、截图、模型不支持项及测试边界见[专项交付](docs/workflow/tasks/2026-11-25-knowledge-library.md)。原5173/8080及独立5175/8082服务继续运行。

## 已完成：社区第三轮精细化（2026-11-25）

- 后续按用户截图微调：移除编辑器底部“Markdown正文·预览自动更新”说明及讨论字数前的格式名称，仅保留真实字数/额度；MarkdownEditor与App共4项针对性测试通过（runtime/community-round-three/remove-format-tests.log），不改变格式、编辑、保存或预览逻辑。

- 保留第二版设计，创作区改为单层写作画布、图标工具栏/自适应正文/更清楚的模式切换；讨论呈现实际本地草稿状态，文章顶部复用服务器保存并区分未保存/保存中/成功/失败，工具栏避让实际保存条高度。
- 文献顶部添加、可折叠滚动列表与删除确认，原编号/字段不变；大量分区检索、讨论列表收藏与详情一致、同日期去重、评论提示/回复间距。用户ID去重、按实际标题显示目录等已满足逻辑直接保留。
- 全前端26文件147项、vue-tsc/Vite通过（runtime/workflow/20261125-105746-380-5596d62e）；最后纯样式补验构建通过（runtime/community-round-three/build-final.log）。独立真实E2E含文献/顶部保存/刷新/审核/评论回复折叠通过；浏览器27项通过、四视口无横向溢出、pageerror=0。
- 无后端/API/迁移/依赖/权限/审核/Design System变更；未改写或清理原有测试数据，未提交推送。原5173/8080及独立验收5175/8082继续运行。完整范围/截图/失败与未验证边界见[第三轮交付](docs/workflow/tasks/2026-11-25-community-round-three.md)。

## 已完成：社区完整流程第二轮优化（2026-11-25）

- 保留已确认视觉，完成筛选去重/自动排序/分页失败正确重试、右栏去重与无封面文字排版；新增共享MarkdownEditor与CommunityGlyph、讨论本地草稿；文章复用服务器草稿/审核，目录高亮和导航/Skip Link/焦点避让完善。导航“长图中段”经实测为滚动截图伪影，不改z-index；摘要已有解析器，本轮补回归、统一实时预览与正式渲染。
- 业务范围仅社区页面、文章编辑器及必要公共导航/焦点；保留用户此前改动，无后端/API/迁移/依赖/角色规则改动，未提交推送。新模块/组件/测试关系已同步索引及模块文档。
- 最终25文件137测试及vue-tsc/Vite通过（runtime/workflow/20261125-103141-888-317d4b97）；最后仅补工具栏段落代码块/空首行边界，专项8项与最终构建通过（runtime/community-round-two/final-tool-tests.log、final-source-build.log）。
- 独立5175环境真实E2E1条/7步骤通过，含发布、草稿恢复、文章审核、互动评论与成员加入退出；浏览器35项状态检查及18项最终补验通过，四视口无横向溢出，pageerror=0。原5173/8080及原数据未改写或清理，独立验收服务仍运行以便复核。
- 删除线/图片上传受当前服务端排版策略约束，明确禁用；Post DTO无真实封面字段，采用无图布局。未运行后端/AI全量或全阶段三E2E，早期失败均保留而不计作通过。
- [完整交付、原因、文件清单、截图和验证边界](docs/workflow/tasks/2026-11-25-community-round-two.md)。本轮授权实施完成，后续按用户反馈定向调整，不扩大为新业务或全站重构。

## 已完成：首页第二版细节定稿（2026-11-25）

- 用户正式确认第二版为全站视觉基准，已记录 DESIGN.md；仅调整搜索主次按钮、复用社区摘要/头像/互动规则、移动辅助字14px，保留布局与所有真实路由、权限、空状态和功能预告。
- 针对性3文件19测试、vue-tsc/Vite构建通过；Edge18项检查通过（四视口、真实空知识/社区、有知识响应夹具、格式边界、整区点击与焦点、搜索和内容跳转），pageerror=0；辅助文字对比度5.12–5.63:1。
- 证据与截图 runtime/home-polish/，完整边界见[细节交付记录](docs/workflow/tasks/2026-11-25-home-polish.md)。复用原5173/8080，未改后端/依赖/账户，无外部调研，未提交推送。后续仅按具体反馈定向调整，不再次整体重构首页。

## 已完成：首页第二轮 UI/UX 优化（2026-11-25）

- 保留第一轮设计，桌面 Hero 620→约492px（减少20.6%）；新增真实搜索、整块学习入口与权限相关共建入口。知识为空紧凑显示，社区自适应排版，两区独立加载/重试并丢弃旧会话响应。用户确认中医概念使用 CONCEPT，未开放功能统一紧凑预告。
- 本轮业务修改仅 HomeView/HomeContent/home.css，新增 HomeView.test 与增补 HomeContent.test；保留所有既有修改，无 API/依赖/后端/认证/导航变更。同步模块入口，未提交推送。
- 最终全前端21文件121测试、vue-tsc/Vite构建退出0，证据 runtime/workflow/20261125-093504-314-249fdfdb。Edge32项通过，四视口三状态、搜索/导航/内容/资格路由已验，pageerror=0。脚本早期错误保留失败证据，未计作通过。
- 真实知识仍无已发布记录，有知识状态用浏览器响应夹具验证，未写库；接口无封面/来源名称，采用无图排版及详情来源入口。未运行后端/AI、全量 E2E 或真实知识发布写入链。
- 复用 dev.ps1 管理的运行服务 http://127.0.0.1:5173/ 和8080；[完整交付与前后截图](docs/workflow/tasks/2026-11-25-home-round-two/acceptance.md)。本轮实施与验收已完成，后续按用户视觉反馈定向调整。

## 已完成：全站前端视觉重构（2026-11-24）

- 按用户要求先完成外部参考调研、真实站点截图及访问失败记录，再实施本草阅读馆方向。独立交付记录：[全站视觉重构交付与验证](docs/design/acceptance.md)；设计入口 DESIGN.md、docs/design/reference-analysis.md。
- 改造首页、全站导航、社区、知识目录/详情、个人中心、资格、贡献/审核/任务、后台及共享控件；新增tokens、门户样式、三个公共UI组件和真实内容首页组合。保留原接口/路由/权限/业务状态，原社区分页文案和已有工作流修改未覆盖。未提交推送。
- 本次19文件105项前端测试、vue-tsc/Vite通过（runtime/workflow/20261124-170825-289-25c410b1）；最后纯样式/aria修改后再次构建退出0（runtime/design-final-build.log）。真实Edge多角色/四尺寸检查、最终16项补验与10项独立夹具通过；最终零pageerror及API 5xx，具体失败修复与证据见交付记录。不把早期脚本错误和审核模板失败计作通过。
- 当前库无已发布知识记录：真实空状态已验，有内容目录/详情仅用浏览器独立夹具补验，未写数据库。个人知识库/RAG/测验/推荐依然未开放。未执行后端/AI、全量E2E或真实发布审批写入链。
- 入口 http://127.0.0.1:5173/；服务复用原5173/8080，无需重启。后续内容发布或新增业务单独按原阶段推进，不以本次视觉验收代替业务验收。


## 已完成：社区分页文案（2026-11-24）

- 按用户要求，CommunityPageBar统一显示“共N条 · 第X/Y页”，总页数按ceil(total/pageSize)计算，翻页逻辑未改。仅一处共享组件文案修改，既有修改保留，无接口或依赖变化。
- test-changed -PlanOnly后执行scripts/test-changed.ps1退出0：工作流31条断言、前端101项、类型检查和生产构建通过，证据runtime/workflow/20261124-162118-456-e2fd1b24/{plan,result}.json及日志。
- 真实Edge复验显示“共2条 · 第1/1页”，两条记录、前后页按钮禁用、无pageerror，runtime/community-pagination-browser.json及community-pagination-after.png。首次临时验收脚本因正则中的斜线未转义而语法失败，改成精确文本匹配后退出0；不是页面错误。
- 本次差异及共享组件消费者已审查，git diff --check通过；未运行后端或全量E2E，未提交推送。

## 已完成：社区测试文章清理（2026-11-24）

- 用户要求保留两条测试数据。已确认144项公开文章全部是浏览器验收夹具，备份原库后在单事务删除142篇及相关档案、版本、收藏/点赞/历史；保留资源78、79。账号、其余草稿和知识资源未改。
- 真实Edge复验HTTP200、total=2、两条列表记录、“第1页，共2项”，翻页按钮禁用，无pageerror。命令/事务边界与备份路径见 [测试文章清理记录](docs/workflow/tasks/2026-11-24-community-fixture-cleanup.md)。无业务代码修改，不提交或推送。

## 活动排查：原站点社区不可用（2026-11-24）

- 已解决：5173 登录后分区和帖子列表 HTTP500，原因是8080仍运行11月19日旧JAR；发布编辑器还因原node_modules缺dompurify/markdown-it无法加载。已重新打包、按锁文件npm ci并通过dev.ps1更新原服务。
- 当前5173/8080/8000正常启动，原库V6→V9；升级前备份在ignored runtime，用户及正文版本指纹一致。后端13项、前端101项及构建通过；真实Edge的列表、筛选、分区详情、发布编辑器和刷新加载通过，无pageerror。未跑全量E2E，未通过浏览器发布合成内容。
- 本任务证据、命令、结果及边界见 [社区运行版本排查](docs/workflow/tasks/2026-11-24-community-runtime-debug.md)。不覆盖既有工作流修改，不提交或推送。

## 活动排查：demo账号登录（2026-11-24）

- 用户确认地址5173。五个账号接口登录及真实Edge表单登录/刷新会话均通过，未改密码、账号或业务代码。
- 当前不能复现用户异常；等待具体错误提示与账号，继续定向定位。证据、命令与边界见 [登录排查记录](docs/workflow/tasks/2026-11-24-demo-login-debug.md)。

## 当前恢复检查点：第三阶段第一批已验收并推送（2026-11-24）

- 当前主分支：`main`，远程已核对 `1cdbceb1395845d2d684090be5674fcbe1c261c4`，中文提交“完成第三阶段第一批社区功能与验收”。本提交与隔离验收分支的已提交 tree 完全一致；不推送 codex 分支。
- 本批范围：两级分区、成员、讨论与评论版本、文章文献及长文额度、社区与管理界面。完整结果与边界见 `docs/11-第三阶段第一批实现与验收.md`；整个第三阶段仍有后续治理与专业审核批次。
- 当前隔离工作区：`C:/Users/86150/.codex/worktrees/stage-three-batch-one/tcm-learning-platform`，本地分支 `codex/stage-three-batch-one`，HEAD `3dcaec79`。服务入口 `http://localhost:5174`，后端8081、AI8001；原项目数据库与服务未改动。
- 验证：隔离工作区 `./scripts/test-backend.ps1` 退出0，169项通过并打包；`runtime/stage-three-accepted-backend.log`。前端101项及构建、AI24项通过；新JAR运行Edge全量15项通过，无跳过或flaky，`runtime/stage-three-accepted-e2e.log/.exit`与`runtime/playwright-results.json`。最终规格及独立质量审查均通过，日志均位于隔离工作区runtime。
- 原main学习注释已保留，重复KnowledgeService.update方法按用户确认仅留完整备份和stash，不合入。备份位于隔离工作区 `runtime/main-user-changes-20261124-36107715`，stash提交 `031b92a972e81494b2c8981395bfa366d8bed10a`；不要整份pop，以免重新引入重复方法。
- 独立工作流任务的27份新增文件及README/findings的入口说明仍保留本地未提交，未纳入上述社区提交。下方记录是该任务的历史快照；其中基线、73表、旧前端55项和重复方法编译阻塞不再代表当前业务代码。模块索引和测试选择策略需在后续工作流任务中按新社区模块校准。
- 下一步：本次恢复和已授权交付已完成。继续业务时进入第三阶段第二批治理闭环，先核对既定设计和数据/API方案；不要将第一批等同整个第三阶段完成，也不要无条件重复全量测试。

## 历史任务：标准化开发工作流（2026-11-24）

- 基线：`9341620d`；本轮不修改业务逻辑，不提交或推送。
- 范围：项目规则、模块索引/分模块设计、六个项目 Skill、环境及增量测试脚本。
- 计划：①核实现有入口；②编写工作流与模块文档；③实现测试选择；④场景验证与审查；⑤记录结果与恢复入口。五项已完成；业务后端回归存在下述既有编译阻塞。
- 完成情况：复用 README / PRODUCT / DESIGN、原设计和 dev.ps1/test-backend.ps1；确认当前迁移 V1–V6。已建立短规则、模块索引、10份模块设计入口、决策记录、6个精简技能、测试选择与证据脚本。完整使用说明和文件清单见 docs/workflow/README.md。
- 开始前已有修改：PersonalCenterService、ReviewService、SecurityConfiguration、TokenService、KnowledgeService、contracts/README.md、docs/05-开发顺序与验收.md；另有两份第三阶段 specs 未跟踪。全部保留，不视作本轮完成内容。
- 本轮文件：新增27份、修改2份，清单见下节；PRODUCT.md / DESIGN.md / 既有业务代码和迁移均未改动。
- 遗留：KnowledgeService 已有未提交代码包含重复 update 方法，阻止当前后端编译；本任务按“不修改业务逻辑”约束保留原样。前端/AI 通过不代表当前全栈可重新构建运行。
- 下一步：新开发任务从本文件和 MODULE_INDEX 对应模块恢复；若后续处理编译问题，先比较 KnowledgeService 第87、125行同签名方法与原设计，再在该业务任务内修复及回归。本次不自动扩展到业务修复。

## 本次验证（2026-11-24）

| 检查/命令 | 结果 | 证据/范围 |
|---|---|---|
| `./scripts/check-env.ps1` | 退出0 | JDK17.0.12、Maven3.9.9、Node22.22.3、npm10.9.8、Python3.11.18、MySQL8.0.42；隔离库53793监听。应用端口已占用，仅提示未重启；TCP不等于数据库鉴权证明 |
| check-env 子进程传入不存在的 JavaHome | 符合预期，退出1 | JDK 检查明确 failed，验证环境失败不会假通过 |
| `./scripts/tests/workflow.Tests.ps1` | 退出0，31条断言通过 | 最后一次 fixture：runtime/workflow-fixture-68e67411f5714c65bd46ee810aa1ee11；包括依赖扩散、公共/契约/未知路径、Java新增测试、中文/空格、暂存与工作区反向修改、删除/重命名、分支基线、错误退出和结果落盘。fake runner 仅为脚本自检，不计入业务测试 |
| `./scripts/test-changed.ps1` | 退出1，正确中止 | runtime/workflow/20261124-151634-417-dcc2946f/{plan,result}.json、backend.log；已有身份/契约修改触发全自动计划，工作流自检通过，Java编译失败，后续步骤未执行 |
| `./scripts/test-module.ps1 -Module all -Layer frontend,ai` | 退出0 | runtime/workflow/20261124-151738-551-c90694db/{plan,result}.json：前端10文件55测试通过，vue-tsc + Vite构建通过，AI24测试通过（1条依赖弃用提示） |
| 文档/索引静态核验 | 通过 | 23份相关Markdown相对链接可解析；6份Skill名称/description/长度检查；索引73个表名均见实际迁移，覆盖全部当前业务表；6份PowerShell脚本语法检查通过 |
| E2E / 服务重启 / Java打包 | 未执行 | 本次不改业务，不启动全量E2E、不重启已有应用；不能把旧运行JAR或历史验收当作当前工作区通过 |

后端确定原因：KnowledgeService.java 第87与125行各定义 `update(long actor,long resource,KnowledgeInput in)`，新增方法与保留的原方法重复；Maven在第125行报同签名重复定义，尚未进入测试阶段。没有原样重试，也没有改动该文件。

审查结论：本次新增文件未引入业务逻辑变更；未知路径保守扩大覆盖、跨共享表扩散、失败即停且留证据；修正了自检函数与原生 git 同名造成递归的问题，并将自检 fake 结果隔离在 fixture 目录，防止被误读为真实回归。最后一次脚本调整只涉及选择和证据目录，已重跑31条自检；未重复运行源码未变化的前端/AI测试。

## 文件清单

- 新增根入口：AGENTS.md、MODULE_INDEX.md、DEVELOPMENT_STATE.md、DECISIONS.md。
- 新增模块文档：docs/modules/{identity,account,source,content,knowledge,platform,community,qa,learning,recommendation}.md（10份，具体路径见工作流指南）。
- 新增指南：docs/workflow/README.md。
- 新增技能：.agents/skills/{project-context,api-contract,targeted-debug,incremental-test,session-resume,code-review}/SKILL.md（6份）。
- 新增脚本：scripts/test-module.ps1、scripts/test-changed.ps1、scripts/check-env.ps1、scripts/Test-Policy.ps1、scripts/Invoke-TestPlan.ps1、scripts/tests/workflow.Tests.ps1。
- 修改：README.md 增加日常入口；findings.md 增加历史快照说明。
- 未改动：所有开始前已有业务/契约/阶段设计修改；PRODUCT.md / DESIGN.md；scripts/dev.ps1 / test-backend.ps1；迁移与依赖锁文件。运行日志、fixture、构建产物在忽略目录，不提交。

## 记录约定

每项任务记录目标/边界、分支与基线、完成/进行中/待处理、修改文件、关键决策引用、命令/环境/退出码/结果/日志、未验证项及下一条动作。凭据只记 runtime 文件路径，不记内容。
测试复用须满足相关源码、传递依赖、迁移、锁文件、配置和环境未变；只检查目标文件时间戳不充分。状态与 Git 冲突时先核对差异，不能据文档覆盖代码。
多人/多任务并行时本文件只保留活动任务索引，各任务用 docs/workflow/tasks/<task-id>.md 独立记录，避免互相覆盖。此目录按需创建。
