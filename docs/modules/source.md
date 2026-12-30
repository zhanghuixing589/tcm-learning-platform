# 来源文件与解析

旧 EPUB 纯图片单元可能缺少阅读模式。SourceReaderView 对无模式单元请求时省略 mode，仅为没有文字块且不可选文的旧 EPUB 图片页呈现授权加载的图片，不保存不存在的模式，不回退到原文件。回归见 SourceReaderView.test.ts 及[开发库 Edge 验收](../workflow/tasks/2026-12-30-k5-reader-edge.md)。

## K5 实书验收（2026-12-30）

先构建 frontend，再以独立 PowerShell 从根目录执行 `./scripts/test-real-books.ps1 -BookDirectory <四本原书目录>`。使用本机已有的 minio/minio:latest 镜像、回环端口及临时内存存储。要求项目隔离 MySQL、Docker、Edge 及本机解析环境就绪。仅在得到本次原件验收授权时执行。真实书籍模式使用单独的测试账号和来源专业审核授权，禁用公开阅读、下载、引文展示和 RAG，未向科普侧写入。详见[验收说明](../workflow/tasks/2026-12-30-k5-real-books.md)。

可重排 EPUB 的已转换纯图页可使用结构化阅读，无文字能力。历史版本不会自动重建。详见[阅读契约](../../contracts/source-reading-v2.md)。

## K5 古籍批量导入（2026-12-29）

贡献工作台 → 古籍导入。可同时选择 EPUB、PDF、DOC、DOCX 或 UTF-8 TXT，每本非空且最多 50 MiB。文件按顺序上传，一本失败不影响其余书。按原件 ID 识别同页重复，书目核对时可在说明中记录底本、校注、卷数与缺页。选书队列和未保存内容仅在当前页面保留，换号或刷新清空。保存过的书目可从资料工作台继续处理。

核对书目与授权后点击“确认并解析”，待处理完成再打开“核对解析与送审”，查看来源概览的处理结果、警告和阅读版本，按原专业流程提交。必要时重试解析。来源审批只决定来源侧用途。[科普关联条件](../../contracts/book-import.md)。

真实联调先在 frontend 运行 npm run build，再在根目录独立 PowerShell 中设置 `$env:TCM_BOOK_BROWSER='1'` 并运行 `./scripts/test-qa-isolated.ps1 -TestPattern 'BookImportBrowserTest'`。需本地 Edge、19460 空闲端口、项目存储配置及 ai-service/.venv。仅临时 QA 库，随机端口启动本机解析服务，测试线程领取租约并调用正式解析器，合成 EPUB 和 TXT，不调用外部模型。

## D61 / M7

SourceService 提交时写回执。停用保留原来源通知，对受影响的已发布稿件按来源、版本和目标向负责人发核查提醒，不复制原失效资料。 见[消息契约](../../contracts/messaging.md)。

## 2026-12-18 第三阶段贡献与审核

SourceReaderView 的选文工具栏按当前稿件与未保存内容切换新建、加入或另建操作。保留其他草稿和仅存个人摘录。在工作区内显示保存、提交或冻结结果。来源主题预审可确认后继续领取，来源用途批准仍独立进行。

## Q1第三批接入（2026-12-14，本批验收完成）

SourceRights仅在quote/RAG授权实际变化时发索引事件，单独撤公开阅读/下载不收紧RAG；SourceService首次停用推进来源lock_version并同事务撤销依赖指针，重复停用不重复业务失效。旧泛REMOVE_INDEX写入替换为精确产物清理与等待代次意图。 证据见[第三批记录](../workflow/tasks/2026-12-14-q1-batch-three.md)。

## P6对象权限与用途核实（2026-12-04）

SourceRead、SourceView和SourceOverviewView不再因持有source:review便在access缺失时展示专业维护或特权下载；有效对象能力由服务端access给出，原拥有者/公开版权的基础阅读逻辑保留。来源与科普共享文件不共享业务用途、审核/发布或生命周期，不把来源APPROVED或现有RAG许可标记当成科普发布/实际RAG入库资格。

逐来源文件/阅读指针/版权标记/证据/共享科普关联与待核用途见[P6核实清单](../superpowers/plans/P6-migration-verification.md)。未改变正式来源用途或自动授予新资格。

## 当前代码分层（2026-12-04）

- `source/api`：SourceController、SourceReaderController、SourceInputController；接口不再直接执行文件查询。
- `source/application`：SourceService、SourceAccess、SourceFiles、SourceImportService、SourceRights、SourceEvidence、SourceReader、SourceJobs。保留权限与事务编排；SourceAccess 的 JDBC 不向接口和技术适配公开。
- `source/domain`：SourceLimits、SourceProcessing、ProcessingLeaseGuard、SourceHash；无 Spring、JDBC 和存储依赖。大小限制由 infrastructure/SourceConfiguration 绑定原配置键。
- `source/infrastructure`：SourceObjectStore、SourceFileValidation、SourceFileMetadata、SourceArchive、EpubFiles、SourceParser、SourceReadingData、ReadingProductAccess、SourceRows、SourceScheduler、SourceStorageMigration。解析器依赖租约端口，阅读持久化不依赖应用授权服务。

文件、存储与解析包测试在 `J/source/infrastructure/`，SourceProcessingIntegrationTest 与 SourceValidationV2Test 在 `J/source/application/`，原归档预算用例单独归入 infrastructure/SourceArchiveTest，未扩大生产方法可见性；来源任务租约/分段 Java 类型改为 `source/domain/SourceProcessing`，HTTP/内部处理 JSON 不变。存储迁移脚本已更新 CLI 全名。旧章节的扁平类名以此为当前路径索引。验收与剩余 SQL 耦合见[整理记录](../workflow/tasks/2026-12-04-source-science-layering.md)。

## P4 目录分离及显式共享失效（2026-12-02）

SourceJobs增加仅内部的claim(jobId)定向选取，复用完全相同的可执行条件、目标/版本、尝试数和租约回写校验；scheduler仍调用原claim()。用于科普隔离夹具时只领取本任务，不再延期其他队列。无新增HTTP领取入口；ScienceResourceIntegrationTest新增不领取/不推迟其他任务断言，共享SourceProcessing/Reading/Workflow与包安全回归继续保留。

`/science`改读独立科普目录，原source-documents查询、来源详情/阅读/溯源路由保留。普通科普运营下架不改来源；明确共享文件/授权/医学证据失效时，SciencePublicationService逐对象校验同文件与SOURCE_ADMISSION专业范围，调用既有SourceService.suspend完成来源停用、知识限制、REMOVE_INDEX任务及通知审计。科普权限不代替来源权限；没有独立来源不会产生知识/RAG实体。见[科普模块](science.md)。

## P3共享文件处理与阅读适配（2026-12-02，已完成）

source/ReadingProductAccess抽取固定产物和单元查询，SourceReader仍先按来源权限/固定版本鉴权；SourceJobs兼容原来源Lease并支持独立科普修订目标，SourceParser与内部输入复用同一V2协议。V21只追加兼容关联，不改旧document/parse/edition/block/locator；科普专属文件无需来源记录。来源停用不传播科普状态，科普访问不走来源privileged。见[科普基础](science.md)、[契约](../../contracts/science-foundation.md)、[P3验证记录](../workflow/tasks/2026-12-02-role-permission-p3.md)。

## P2来源权限及专业范围（2026-12-01）

来源写入/上传/确认使用source:submit，选文摘录使用knowledge:submit；SourceAccess、SourceRights和SourceFiles的专业私有访问统一接ProfessionalAuthorizationService的source:review及主题/操作门禁。文件原上传者授权仍独立保存，专业访问通过关联来源核验；公开批准/有效/版权边界保留。待审页ProfessionalClassification支持补充主题；系统按冻结内容初判，预审确认后才能正式审核。历史无范围对象不补造授权，原科普目录切换留待P3/P4。

不改变冻结解析/阅读版本、版权、批准覆盖、publicReading/publicDownload/quote/RAG权限与来源失效链。来源批准不创建知识/索引。接口与验收边界见[专业审核契约](../../contracts/professional-review.md)及[P2记录](../workflow/tasks/2026-12-01-role-permission-p2.md)。

## 科普中心阅读目录（2026-11-30，D25）

前端ScienceCenterView.vue/science-center.css独立/science，读取stageApi.sources({approved:true,...})，支持标题、书籍/文档分类及分页；PortalLayout新增导航。BOOK为书籍，其余四个既有类型为文档，不增加来源类型。阅读入口只在公开阅读授权及readingEditionId存在时展示，其余查看书目；原SourceOverviewView/SourceReaderView及SourceRights服务继续逐次校验，无权限扩展。

SourceController/SourceService.list新增可选sourceTypes（逗号分隔BOOK/PAPER/WEB/COMMUNITY/OTHER），COUNT和items使用相同参数化条件，原调用保持兼容。ScienceCenterView.test.ts覆盖搜索/分类/分页/地址恢复/晚到响应/错误重试/空态/阅读授权呈现；SourceWorkflowIntegrationTest新增类型分页与私有、停用、匿名拒绝回归。既有Test-Policy source共享链、knowledge前端和router/app路径规则已覆盖，不另加例外。准确命令与限制见../workflow/tasks/2026-11-30-science-design.md。

## 2026-11-27：第二版实施与业务验收完成

用户已按D18完成第二版实施，依据[第二版设计](../superpowers/specs/2026-11-26-source-reading-design.md)及[统一契约](../../contracts/source-reading-v2.md)。V11/V12/V13已执行；流式MinIO、租约输入、V2产物接收、不可变阅读单元/目录、四项授权、选文/个人摘录、引用预览、独立提案及审核覆盖已实现。真实EPUB/实际书、DOC/PDF/DOCX/TXT及三条浏览器业务验收通过范围见[交付验收](../workflow/tasks/2026-11-26-source-reading/acceptance.md)，不把局部通过合计成未运行的全量命令。

主要新增Java入口为SourceImportService、SourceReader/SourceReaderController、SourceReadingData、SourceRights/SourceEvidence、SourceInputController及KnowledgeReading/KnowledgeProposals；Python process_api/processing/reader/conversion；前端SourceWizardView/SourceOverviewView/SourceReaderView及复用六类型KnowledgeDraftForm。旧SourceView仅保留旧片段定位兼容。原始文件和安全衍生件位于私有MinIO；历史LOCAL读取兼容，迁移显式执行并保留原件/授权/备份，不随服务启动自动迁移。

独立MinIO已在tcm-learning-platform Compose项目创建，入口/凭据文件位置及启停见[infra说明](../../infra/README.md)；6个历史LOCAL原件已备份迁移，保留原件与授权，容器重建后全部读回校验通过（v2-storage-after-recreate.log）。原EPUB交付历史保留如下，不与本次重构验证混用。

2026-11-25 EPUB增量：SourceFiles→EpubFiles校验有界未加密EPUB；Python documents→epub.epub_segments按OPF spine顺序提取书名/章节/段落纯文本，复用既有headingPath/pageLabel及来源任务/审核。前端SourceView新增.epub。新增EpubValidationTest、ai-service/tests/test_epub.py，均由既有全Java/AI测试发现规则覆盖，无Test-Policy更改。2026-11-26兼容实际书籍的STORED数据描述符：Java改用ZipFile读取中央目录，核对长度/CRC并保留容量/路径/压缩比限制；只短暂暂存原始压缩包，finally自动清理，不按成员路径解压。没有数据库迁移或权限扩展；真实服务及浏览器验收边界见../workflow/tasks/2026-11-25-epub.md。

状态：第二阶段已实现。详细依据：`docs/superpowers/specs/2026-11-19-stage-two-design.md` 的来源/任务章节及 `docs/10-第二阶段实现与验收.md`。

## 结构与数据

Java SourceController、SourceFiles、SourceService、SourceAccess、SourceJobs、SourceParser、SourceScheduler；Python `ai-service/app/document_api.py` 与 `documents.py`；前端 SourceView / SourceRead / WorkbenchView / JobsView。

file_objects 保存受控文件对象，file_upload_grants（V5/V6）保存每位上传者授权与文件名；source_documents 是来源身份，document_parse_runs / document_segments 保存解析批次和不可变原文；async_jobs / async_job_attempts 跟踪执行。字段字典属于 V1 快照，V5/V6 增量必须一起看。

## 生命周期与边界

上传 → 创建来源 → 请求解析 → 预览片段 → 提交冻结 → 审核 → 可用来源。审核状态和可用状态独立；修改冻结内容通过复制/修订，不覆盖历史片段。相同文件全局去重不授予其他用户读取权限，也不能泄露首个上传者的私有文件名。

Java 向 `/internal/v1/parse` 传 `{fileName,contentBase64}` 和内部凭据/traceId，Python 返回 parserName、segments。浏览器不能指定文件系统路径。执行由 Java 保留 jobId/parseRunId/runToken 并做租约和条件回写；晚到旧任务不能覆盖新执行。

来源停用会影响证据、知识及个人中心可见性，因此停用不能作为 source 单模块操作验收。索引任务经 SourceJobs 委派给 IndexJobsAdmin，按 SQL 显示单路状态与双路就绪度。重试先校验权限，再按通道检查当前目标或冻结清理集合。来源失效同步清指针，后台删除不阻塞撤权。见[双路执行契约](../../contracts/qa-indexing.md)。

## 接口与测试

`/files`、`/files/{id}`、`/source-documents` 及 `{id}` 下 parse/segments/submit/withdraw/revise/suspend，`/admin/jobs` 与重试，精确路径和权限看 SourceController。

SourceWorkflowIntegrationTest、SourceView.test.ts、test_documents.py；共享回归 KnowledgeWorkflowIntegrationTest / PersonalCenterIntegrationTest；浏览器 stage-two.spec.ts 按需要执行。EPUB专项 frontend/e2e/epub.spec.ts 覆盖真实上传/解析/审核、章节顺序、纯文本、下载一致性及未审核来源的越权拒绝；可通过 EPUB_ACCEPTANCE_FILE 加入本机书籍，并用 runtime/epub-actual-expected.json 核对完整片段摘要。验证上传类型/大小、去重授权、他人对象、冻结、解析失败/重试、旧回写及停用影响。
