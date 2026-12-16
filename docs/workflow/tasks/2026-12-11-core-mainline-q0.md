# 核心主线接续与Q0现状核验

日期：2026-12-11。决策D43：用户明确先完成核心主线，其他工作后续完善。分支codex/governance-g4，HEAD aed208bc；保留全部既有修改，不提交推送。

## 2026-12-11具体设计细化（本轮）

本轮起点main / `72b43466`、git status --short为空；上段为归档前历史快照。本轮只读核对SourceJobs、KnowledgeService/Proposals、ReviewService、PublishedKnowledge、SourceEvidence/Rights、SourceInputController/SecurityConfiguration、V1/V11—V13、AI配置/健康/锁与开发导入/测试策略，以及现有架构/检索/契约设计。

产物：[Q0具体设计](../../superpowers/specs/2026-12-11-q0-foundation-design.md)、[7项实施任务](../../superpowers/plans/2026-12-11-q0-foundation.md)。识别并显式解决公开资格不等于RAG资格、外部晚写不能只靠MySQL runToken、旧qa表缺精确阅读锚点、Neo4j单resource唯一键不支持并存多代次等设计缺口。新增表/路由/适配器均标为提案，正式索引worker和检索生成仍在Q1—Q4。

依赖状态：未读取或输出runtime密钥，未安装依赖/启动服务/调用模型/新增迁移，故真实提供商、维度、Chroma/Neo4j版本与连接仍未验证。查阅Chroma集合配置与Neo4j5约束官方说明，具体本地版本留任务4/6核验；Chroma HTTP客户端说明页本次访问失败，不据此宣称已验证客户端方法。

核对过程的路径错误已缩小处理：仓库无infrastructure/docker-compose.yml/ai-service/.env.example，实际为infra/compose.infra.yml和根.env.example；ReviewService/ContentSupport位于content根包；V12实际名为V12__reading_build_identity.sql。PowerShell下rg不接受字符串路径V1*，后续使用精确文件或rg -g筛选，不原样重试。

本轮文档核验：`scripts/test-changed.ps1 -PlanOnly`退出0，识别8个Markdown文件，后端/前端/AI/workflow均未选中，missingCoverage为空（仅说明本次文档变更的选择结果）；Python检查8份文档的146个相对链接及代码围栏全部通过；`git diff --check`退出0；新设计/计划无TODO/TBD等占位，包含A01—A10验收与7项任务、38条执行复选框。首轮链接检查因Git中文路径转义只计7份，改用core.quotePath=false后完整复核8份；占位检索无命中时rg退出1不代表文档校验失败。

自审补齐数据库隔离前置：既有test-backend.ps1会导入tcm_stage_one，未来新增迁移验收必须经独立schema包装器；不得把事务回滚等同于主库迁移未发生。包装器及新测试的实际安全性仍待实施验证。

本次只改8份文档，未运行代码回归，未提交推送，不将Q0规划记为Q0已实施。下一步为审阅具体设计，后续实施从任务1开始。

## 范围与顺序

按[交付计划Q0—Q4](../../12-后续开发与软件交付计划书.md)推进检索、方剂文本识别、真实问答，再学习测验、推荐与必要集成交付。G5/G6及完整专业治理增强延后，需求未取消；既有专业待处理、私有权限、固定版本及来源资格规则继续生效。方剂识别沿原文本解析/别名/规则候选设计，不自动扩展为图片OCR。

## 本次已经核对的代码事实

| 入口 | 当前事实 |
| --- | --- |
| backend/.../qa与frontend/src/modules/qa | 后端只有分层目录，前端只有.gitkeep，没有问答业务或页面 |
| SourceJobs.claim | 当前领取PARSE、BUILD_READER、SCIENCE_PROCESS；VECTOR_INDEX/GRAPH_SYNC/REMOVE_INDEX未被该链路消费 |
| ai-service/app/main.py | capabilities始终返回generation.available=false；配置密钥也不能代表生成链路已实现 |
| ai-service/app/core/settings.py | 已有模型名、密钥及超时配置入口；尚无完整嵌入维度、集合代次配置 |
| ai-service/pyproject.toml及requirements.in/requirements.lock | Python要求>=3.11,<3.12，依赖使用in/lock；不存在requirements.txt，本次未修改依赖 |
| database/检索投影设计.md | 已定义Chroma代次/版本元数据及Neo4j证据边、受控Cypher；这些是设计，尚未核验实例可用 |

## 下一条具体动作与验收条件

1. 定向读取现有问答/内部契约、qa/async_jobs/索引与证据表、PublishedKnowledge有效性入口，明确现有模型能否支持固定版本引用和索引任务。
2. 形成Q0具体设计与实施计划：Java负责身份/任务/证据复核，Python负责索引/检索/生成；独立索引worker、租约/旧回写防护、代次切换和故障状态写清楚。
3. 核验本地配置是否存在及服务可用性，仅记录配置状态，不输出凭据；确定模型、嵌入维度、集合代次、Chroma/Neo4j实际连接和依赖锁。未知输入单列，不伪造默认已可用。
4. 进入实现时先预览test-changed -PlanOnly；接口同步contracts/DTO/前端类型，新增测试纳入策略。最小验收覆盖有效发布→实际索引→检索→服务端证据重验，随后真实生成、引用、拒答与停止；不以固定回复或健康检查替代。

## 当前验证边界

本次仅完成开发顺序调整和只读代码核验，未实现索引/检索/生成，未安装依赖、调用模型、启动外部服务或新增迁移；不把历史G4测试转记为Q0通过。文档引用与差异格式单独检查，后续实际命令和失败/阻塞记录追加于此。


## 2026-12-11 Q0实施进行中（用户已授权，禁止提交推送）

当前分支codex/q0-foundation，基线72b43466；保留上一轮8份规划文档。已实现测试隔离包装器、共享v1契约夹具/Java与Pydantic类型、严格RAG资格/关系/阅读锚点重建、V34基础、提供商和store适配、能力探针/CLI、环境白名单与测试策略。完整最终验收尚在执行，不按本段认定Q0已验收。

用户本轮明确尚未选择模型，先完成其他工作，后续再说明配置。生成/嵌入真实调用因此后置；本机只配置ignored runtime/qa.env中的隔离store凭据，未索取或输出模型密钥。配置补验指南见[模型配置](../qa-model-configuration.md)。

阶段证据：isolation策略3项和CLI策略2项通过；契约/资格/迁移/产物规则初始RED分别保存在runtime/q0-*-red.log；Python92通过/10跳过，workflow79断言通过（后续新增store不确定写用例另补）。Chroma/Neo4j真实写读删均通过：runtime/qa-q0/686ec865-1fe4-4ce9-a777-1ccafdc00af0/probe.json，嵌入/生成未调用。Chroma客户端1.5.9，镜像digest锁定，服务version API字段1.0.0；Neo4j驱动5.28.8/服务5.26.35。

首轮组合后端5项：3通过、2错误；错误为旧V1在Windows原生MySQL上的1025/errno168，服务器日志对应MY-012611/012615、OS error32文件占用，未定位占用进程，不改历史迁移。其后等原组合执行释放并定向重建独立schema，迁移成功，暴露新测试夹具缺parser_name，修正后继续；下一轮资格2项通过、关系夹具缺knowledge_entries导致1错误，已补真实外键前置。均保留失败，不称一次全绿。

其他已修正问题：Python非ASCII内部凭据原触发TypeError，新增真实RED后改字节恒时比较；Chroma同步SDK默认无超时，锁定版本后用独立传输shim设置超时；创建确认不明时不删已有集合而返回PROBE_WRITE_UNCERTAIN残留标识；Windows下重复写回全部环境变量导致空GIT_CONFIG_VALUE丢失，CLI改为只写QA键并向git显式传环境。干净uv venv无pip，改用uv pip check确认50包兼容，不升级主站venv。

当前后端基础组合日志runtime/q0-java-foundation-final.log；后续源码追加eligible批量过滤、精确引用落库用例及旧表数/迁移数基线132/34后必须再完整验证。最终记录追加于下，不覆盖上述失败与适用版本。


### 最终必要计划已启动（进行中）

命令：`./scripts/test-changed.ps1 -PlanOnly`保存runtime/q0-acceptance-plan.json；`./scripts/test-qa-isolated.ps1 -Changed -Python runtime/qa-q0/verified/Scripts/python.exe`正在执行，日志runtime/q0-acceptance-full.log。当前Maven测试JVM为33232，仅供恢复时核对，不能只按PID操作。该计划保守包含全后端/全前端与构建/AI/workflow/QA工具，不是只跑新类。

运行中自审调整只涉及Python store适配/依赖和工具隔离（Java编译输入未变）：SDK的HttpClient会覆盖API配置，generic Client又拒绝自定义API类，原shim方案未生效；新增明确RED后移除SDK与shim，改为httpx的Chroma REST v2，带单请求超时、1MiB响应上限、客户端关闭和trust_env=false。模型外部HTTP不改变用户全局代理/TUN。真实双store重验通过：runtime/qa-q0/a509f4e5-20ad-4d72-8e39-2732cdeb7f25/probe.json；此前custom SDK尝试失败的1daa0e70报告保留。代理凭据回归真实RED后通过，当前store5项通过。

最终lock SHA256为920cc917d863582db6f890d8a05a619ab68d33c984e905973cc8a0514cf049a9。另建全新runtime/qa-q0/locked-python，从最终lock离线安装29包、uv pip check及真实import/create_app通过，见runtime/q0-clean-lock-install.log；正式计划使用相同lock同步后的verified环境，主站venv未升级。

QA隔离工具补充拒绝Spring JSON、Java数据库配置覆盖及独立Flyway连接覆盖；Flyway跟随各测试的真实隔离数据源，不强设固定Flyway URL，以保留既有DynamicPropertySource独立schema测试。新增策略5项、CLI2项通过；这两项新增工具边界在完整计划启动后的独立单测补验，最终记录不能只沿用计划最初qa-tools的5项总数。

只读依赖报告runtime/qa-q0/8180d55c-1f49-4603-bb6a-62a67fb01546/probe.json确认两个store READY，两个模型MODEL_NOT_CONFIGURED。按用户指示模型保持待配置，不记通过。后端上一轮基础组合迁移通过，资格2通过/关系夹具1错误已修正；当前完整计划承担最新Java输入验证，不把旧组合写成最终全绿。


完整后端运行中复核Java DTO往返：通过已编译类的JShell实测发现Removal/Retrieval序列化缺少固定contractVersion（runtime/q0-contract-roundtrip-red.log为真实AssertionError），不是只检查入参能否解析。已补齐字段并把共享夹具Java正例升级为完整序列化往返比较。RagContracts仅被本包契约测试引用、无已有生产调用者；完整计划结束后必须单独运行当前RagContractTest两项以编译并验证此差异，不能把运行中的旧class结果计作修复后通过。其他Java/迁移/权限消费者代码未变，不原样重跑已完成的大套件。


契约输出补齐：IndexResult/RemovalResult/RetrievalResult及命中字段也以两端共享夹具验证，不只冻结输入；Python先3项RED后6组契约全通过（q0-result-contract-{red,green}.log）。Java纳入同一RagContractTest两项的结果往返核验，仍按上一条在当前完整Maven结束后独立编译补验；没有实际生产调用者新增。STRUCTURED只允许由Java自己的事实候选白名单确认，不凭远端channel字符串绕过投影清单。


为避免并发Maven改写同一target，当前DTO/测试在runtime/qa-q0/contracts-compiled独立目录用JDK17与现有Surefire报告中的精确依赖classpath编译，通过QaContractRunner直接执行当前RagContractTest两项方法（42份共享样例），q0-contracts-standalone-{compile,green}.log确认通过；不触碰正在执行的大套件class目录。仍在主Maven结束后经标准test-qa-isolated入口补当前契约测试，更新最终target与证据。


完整回归发现CommunityReportMigrationTest升级分支仍固定历史迁移总数33（q0-acceptance-full.log的真实断言expected33/actual34），迁移本身成功；已把该最新schema断言补为34，结束后仅补该升级方法，不能改历史迁移去满足旧数目。另确认G4集成夹具DROP自有schema后Spring context仍被缓存，HikariPool-2不断对已删除g4_test库补连接；已为该独有夹具添加AFTER_CLASS DirtiesContext，关闭资源，标准补验将含该15项类及当前契约2项。只改测试生命周期，不改圈子业务逻辑；不把运行中旧context噪声归因到Q0资格代码。


## session-resume接续（用户再次授权，2026-12-11）

核对codex/q0-foundation / 72b43466与遗留diff，全部保留。首轮完整后端374项：354通过、3失败、17错误，runtime/workflow/20261211-112418-673-8ecdad8f/result.json保留failed；流水线因后端失败未执行其后前端/AI，不转记为通过。三个断言是Report/P6/Science最新迁移数33→34（源码已修）；17错误为SourceProcessing6项+SourceWorkflow11项，最早根因为Too many connections，后续failure-threshold只是同一context失败的派生。主库指纹前后均d2665d04c1e1541ce372657060a0ac5e08ae8f2b8ac80a3475c2dfd141c0cfeb，独立schema及用户清理成功。

确认进程结束释放后MySQL连接11、上限151；不改全局连接上限，QA包装器新增仅测试子进程的spring.test.context.cache.maxSize=4（新增RED后策略6项通过），结合G4类后DirtiesContext释放自有pool。当前标准补验命令的TestPattern为CommunityCircleIntegrationTest、qa.RagContractTest、三个失败迁移方法、SourceWorkflowIntegrationTest、source.application.SourceProcessingIntegrationTest，共37项；日志runtime/q0-backend-followup.log，当前测试PID12360，仅供核对，不按旧PID操作。

独立继续原计划被跳过的前端/AI步骤：AI最终98通过/10既有容器专项跳过（q0-ai-acceptance-final.log），QA工具8项通过（q0-tools-final.log）；前端74文件342通过（q0-frontend-all.log），生产类型/构建在q0-frontend-build.log。与后端不同路径可并发，不重复原完整后端。后续按这些实际文件结果收尾，不宣称首轮全绿。

### 37项补验完成，最终契约及恢复后的依赖补验

runtime/q0-backend-followup.log：37项0失败/错误，14:36分钟，覆盖三个迁移数断言、17个来源case、G4生命周期15项、当时契约2项。确认G4池在类结束时Shutdown completed；主库指纹前后仍d2665d04c1e1541ce372657060a0ac5e08ae8f2b8ac80a3475c2dfd141c0cfeb，临时库/用户清理成功。不称374项一次全绿。

本轮补齐图谱输入的固定节点字段（六类知识类型、版本名称/别名），避免Python从自由文本猜节点或访问业务MySQL；节点和边端点必须一致。仅未安装业务路由的内部类型/夹具变化，无既有生产调用者。共享样例现44份；Python契约6项通过后，最终全AI98通过/10容器专项跳过（q0-ai-final-nodes.log）。标准Maven当前契约2项也通过（q0-contract-final-maven.log，1:43），不把此前旧class结果冒充本次输入结果。

恢复时Docker引擎管道缺失，57733798报告的双store探针失败保留；确认Docker Desktop未运行后以隐藏窗口启动，原脚本恢复MinIO并沿用现有凭据/卷，再恢复独立QA profile。真实双store当前代码写读删补验通过：runtime/qa-q0/0dc2941b-4998-4ad8-b90f-070454d9692f/probe.json。只停止tcm-qa-q0的两个验收容器、保留卷，MinIO及Docker保持恢复后的运行状态；未改变TUN/VPN。未调用生成/嵌入提供商。

V34补充全旧列/行指纹验收：原迁移正例已有代表性角色/历史问答断言，本轮将RagFoundationMigrationTest扩为对V33全部业务表的原列定义及行集合逐表SHA256比较，排除会正常变化的Flyway历史和新增列；不输出行正文。增强用例正在runtime/q0-v34-fingerprint-final.log单独执行，生产SQL/V1—V33没有改动。该最后一项完成后写最终验收矩阵及输入指纹。


最终V34增强用例通过：runtime/q0-v34-fingerprint-final.log，1项0失败/错误、8:47，覆盖V33全部129张业务表的原列名/类型/可空/default/extra及原行集合逐表SHA256不变、历史问答空锚点兼容、FK/CHECK/重复产物反例及空库V1—V34。外层测试库/用户清理成功，主库指纹一致；未改旧迁移。

共享入口兼容自审：RagEligibilityIntegrationTest最初依赖Q0包装器的TCM_QA_TEST_SCHEMA，不适合被原test-module共享选择直接调用。仅测试夹具改为和G4一致的自有rag_gate_UUID schema、类后DirtiesContext/精确清理，业务代码未改；这样该专项自身不依赖Q0专用环境变量。正在标准包装器下补其3项（runtime/q0-rag-owned-schema-final.log），仍不允许测试写主库。此为最后测试隔离补证，其他已完成业务/迁移/前端/AI输入不重跑。

## 本轮最终验收与交接（2026-12-11）

后续配置准备：用户已确认百炼北京按量付费方案，qwen-plus生成、text-embedding-v4嵌入、1024维、cosine，探针超时30秒。runtime/qa.env七项非密钥参数更新；检测到两个Key已有非空值，原样保留且不展示，由用户自行核对或替换。配置指南、示例、D44和根状态同步。用户完成Key并通知后才继续Q0模型验收；本轮没有模型调用、没有应用重启、不提交推送。下方验收结果日期保留，A08仍部分通过。

本次配置验证：PlanOnly退出0（runtime/q0-model-config-plan-final.log；工作区含此前Q0实现，计划不等于本轮重跑）；七项非密钥值及字段去重检查通过，以合成Key验证Settings可解析通过，未用真实Key发请求。5份相关Markdown的82个相对链接及围栏检查通过，git diff --check通过，runtime/qa.env仍被忽略且暂存为空。证据runtime/qa-q0/model-config-preparation.json；仅配置与文档变化，不重复既有业务测试、不沿用旧报告冒称真实模型验收通过。

最终资格自有schema补验：`./scripts/test-qa-isolated.ps1 -TestPattern RagEligibilityIntegrationTest`，runtime/q0-rag-owned-schema-final.log，3项0失败/错误，5:07，16:32:44结束且连接池关闭。外层qa_q0_066f9806786b41cabd7dc88a2733d31b报告exitCode=0/mainUnchanged=true/cleaned=true；主库前后指纹仍d2665d04c1e1541ce372657060a0ac5e08ae8f2b8ac80a3475c2dfd141c0cfeb。测试自有rag_gate_UUID库精确清理成功。

| 验收 | 结果 | 证据及边界 |
| --- | --- | --- |
| A01 | 通过 | AI鉴权/超限JSON/未知版本/非ASCII凭据及原parse/process回归；q0-ai-final-nodes.log、两端44份夹具及q0-contract-final-maven.log |
| A02 | 通过 | 配置缺失/未探测/TTL过期/超时/局部失败和GET零调用单测；qa/generation业务仍false |
| A03 | 通过 | Python3.11.18，新环境从最终lock安装29包、uv pip check/import/create_app通过；q0-clean-lock-install.log |
| A04 | 通过 | 资格3项覆盖发布/来源/授权/覆盖/哈希/关系与撤权重验；原来源/公开阅读回归在首轮及37项补验覆盖 |
| A05 | 通过 | 无segmentId精确锚点的DTO往返及实际命中/引用保存，伪造锚点拒绝；资格3项、契约2项 |
| A06 | 通过 | q0-v34-fingerprint-final.log：V33全部129业务表原列定义/行集合指纹一致、旧qa新列NULL、约束反例、空库全迁移；V1—V33未改 |
| A07 | Q0基础规则通过 | IndexArtifactPolicyTest及契约拒绝旧run/config/错误摘要/非READY/旧代次；Q1事务CAS和外部晚写并发尚未实现 |
| A08 | 部分通过 | 双store真实写读删READY且cleaned=true：qa-q0/0dc2941b-4998-4ad8-b90f-070454d9692f/probe.json；生成/嵌入按用户决定未配置、未调用、未验收 |
| A09 | 通过 | PlanOnly/完整保守计划留证，workflow79断言、QA工具8项通过；Q1—Q4缺失覆盖仍列出 |
| A10 | 通过 | 差异自审及契约/模块/迁移/配置指南同步；最终检查见runtime/qa-q0/final-review.json；未暂存/提交/推送 |

保留首轮runtime/workflow/20261211-112418-673-8ecdad8f/result.json为failed。374项354通过，3个迁移计数失败和17个来源context错误在q0-backend-followup.log的37项中补验通过，另含G4生命周期15项及当时契约2项。当前最终契约2项、增强V34 1项、资格3项分别通过，不合并声称一次全绿。前端74文件342项及vue-tsc/Vite通过（q0-frontend-{all,build}.log），AI98通过/10专项跳过（q0-ai-final-nodes.log），工具8项（q0-tools-final.log），workflow79断言通过；无前台变化，未做浏览器E2E。

自审未发现待修复的阻断问题。资格门面不替换公开阅读规则，追加V34不伪造旧锚点，探针仅使用合成独立空间并精确清理，测试选择/契约/模块索引同步。剩余边界为模型实调和Q1—Q4业务链路，mock/健康探针不能代表业务已实现；历史Windows文件占用者未定位，不宣称修复操作系统。

交接：Q0基础实现及独立验收完成，37/38步骤勾选，A08模型部分保持未完成，Q0不标全验收。下一步按[配置说明](../qa-model-configuration.md)填写ignored runtime/qa.env并补真实小样，之后进入Q1独立索引worker。codex/q0-foundation / 72b43466，未暂存/提交/推送，主站库未迁移。QA两容器停止且卷保留，Docker和原MinIO恢复运行，不改代理/TUN；运行报告仅留ignored runtime。

## 真实模型验收完成，Q0收尾（2026-12-11 16:49）

用户明确Key已经填好，授权继续真实模型验收及故障修复，仍不提交推送。先核对分支codex/q0-foundation / 72b43466和全部遗留diff，再PlanOnly（runtime/q0-real-model-plan.log，退出0）。未重读或输出凭据，不启动额外服务、不重启主站、不改业务数据。

1. `./scripts/probe-qa.ps1 -Mode ReadOnly -Components embedding,generation -Python runtime/qa-q0/verified/Scripts/python.exe`：两项UNKNOWN/MODEL_CALL_REQUIRED，CLI自身按设计退出1；报告64faf9d6-c22f-450b-af27-9f3d754fbbbd。此为预期未实调状态，无收费请求。
2. `./scripts/probe-qa.ps1 -Mode IsolatedSmoke -Components embedding,generation -Python runtime/qa-q0/verified/Scripts/python.exe`：退出0、result=passed，两项READY/OK，报告runtime/qa-q0/17ce5feb-6d7b-42b0-a3e6-c794385dd619/probe.json。仅两次固定合成小样，无失败、未重试、无代码修复。text-embedding-v4实际1024维、842ms；qwen-plus返回非空content、860ms，实际响应model=qwen-plus，用量输入16/输出6/总22 Token。嵌入用量未采集、费用unknown，未存向量/回答正文。
3. 输入核验：与runtime/qa-q0/final-input-hashes.json比较，74文件逐字节不变，变化仅.env.example和5份此前配置文档；所有生产源码、测试、V34/旧迁移及lock未变。Python仍3.11.18，lock仍920cc917d863582db6f890d8a05a619ab68d33c984e905973cc8a0514cf049a9。此次模型配置/Key改变由本次真实调用验证；未变源码及原数据库夹具复用先前分轮结果，不重新执行收费探针或完整后端。

| 最终验收 | 当前结论 |
| --- | --- |
| A01—A06 | 前述基础契约、配置、安全、资格、精确锚点、兼容迁移结果继续有效；业务源码/测试/锁未变 |
| A07 | Q0纯规则通过；Q1真实事务/CAS、外部晚写与并发属于下阶段 |
| A08 | 通过：本次生成/嵌入真实小样；16:12双store报告0dc2941b-4998-4ad8-b90f-070454d9692f实际写读删且cleaned=true。分两次验收，不声称四组件同一报告或正式RAG闭环 |
| A09—A10 | 保守计划、差异自审与文档同步完成；最后文件/链接/敏感值检查和输入哈希见runtime/qa-q0/real-model-final-review.json及real-model-final-input-hashes.json |

审查本轮只新增真实调用证据并同步文档，无业务代码修复或接口变动，不改变已验收源码。未发现阻断问题；只读报告与真实报告均留存，原后端failed也保留，不改写成一次全绿。38/38步骤完成，Q0按设计的基础与依赖边界验收完成。

本次READY只对命令、合成输入、环境、版本和当时账号有效；CLI进程的缓存不传播至主站，过期后应重新显式探测。此次约0.8秒的响应时延不代表实际知识问答首字性能，不验证中文中医检索/答案质量、引用/拒答或流式撤权。问答业务能力仍false，Q1—Q4未实施。下一条开发动作：Q1独立索引worker、续租/attempt隔离、READY清单CAS与双路同事实代次激活；本轮不启动Q1。未暂存/提交/推送，主站库未迁移，既有Key和网络设置不变。
