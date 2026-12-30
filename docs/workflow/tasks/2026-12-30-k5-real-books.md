# K5 四本实书导入与来源审核验收（2026-12-30）

main / 316f008a，沿用 [K5](2026-12-29-k5.md) 与既有未提交工作区。用户指定四本 EPUB，本次仅限本机隔离验收，未声明版本可公开或可作医学依据。

## 环境与入口

- 本地 Edge、前端生产构建、随机端口 Spring Boot、项目 Python 解析服务、临时 QA MySQL 库、仅绑定回环地址且数据写入 tmpfs 的临时 MinIO。按本项目脚本启动原先未监听的隔离 MySQL，使用本机 Docker Desktop 和已有镜像。未迁移开发库、未运行主站发布或模型调用。
- 在 frontend 执行 npm run build，从根目录执行 ./scripts/test-real-books.ps1 -BookDirectory <四本原书目录>。入口设置仅本进程生效的实书开关，通过 test-qa-isolated.ps1 运行 BookImportBrowserTest。上传四本原件，逐本核对书名、单独声明本机测试用途，关闭阅读、下载、引文和 RAG 公开用途。临时审核账号仅在 QA 库取得来源准入范围，审批为 REFERENCE_ONLY。脚本不创建科普稿，不赋予日常账号权限。
- 修改入口 scripts/test-real-books.ps1、BookImportBrowserTest.java、frontend/e2e/book-import-live.cjs，补充 Test-Policy、workflow.Tests、MODULE_INDEX、来源模块和阅读契约。原合成用例仍通过 TCM_BOOK_BROWSER 独立启用。

## 故障与修复

- 首轮真实上传、书名匹配及确认 4/4。首本处理状态为 PARTIAL_SUCCESS，验收停止，未送审。对四份 EPUB 只读解析并核对 spine，每本第一单元均只有一张图片，无文本。图片已转换成资源，但没有阅读模式，文字阶段误计一次失败，四本均受影响。
- ai-service/app/processing.py 使可靠可重排 EPUB 中含已转换图片且没有文本块的单元只使用 STRUCTURED，跳过该单元的文字阶段，不添加虚构正文或引用能力。ai-service/tests/test_processing.py 覆盖成功及损坏图片两种情况。重新解析四本，均为 SUCCEEDED，阅读模式为空的单元为 0，处理警告为 0，正文块数未变。
- 第二轮首本解析成功，脚本尝试在 browser.newPage 的单页面上下文打开新标签失败，改为显式 browser.newContext 后创建页面。首两轮均确认主库指纹一致，临时库和临时 MinIO 清理完毕。见 runtime/k5-books-live.log、k5-books-first-step.log、k5-books-verified.log、k5-books-second-step.log。

## 回归

- ./scripts/test-changed.ps1 -PlanOnly（runtime/k5-books-final-plan.log）包含 K1 至 K5 累计差异。上轮 V54 完整 Java 及前端结果见 K5 记录。本轮运行受影响的实书测试、解析全量、阅读与审核前端专项，未重复全站 E2E 或全量 Java。工作流自检 121 项通过，前端生产构建通过。
- ai-service 内 ./.venv/Scripts/python.exe -m pytest tests -q，173 通过、12 跳过、1 警告。frontend 下 Vitest 单 worker 运行 ReaderAst、SourceReaderView、readerModes、BookImportView、SourceWizardView、ReviewView，6 文件 25 项通过。见 runtime/k5-books-ai.log、k5-books-ui.log、k5-books-build.log、k5-books-workflow.log。

## 最终结果

第三轮 BookImportBrowserTest 通过，1 项、0 失败、0 错误、0 跳过。4 本元数据书名匹配，原件 SHA-256 与 file_objects 一致。浏览器核对首图实际宽度大于 0，解析结果均为 SUCCEEDED 且无警告。逐本提交、确认专业范围、领取并批准，数据库核对审核账号和冻结版本。均为 REFERENCE_ONLY，普通学习者的阅读与下载请求全部被拒绝。

| 书名 | 单元 | 正文块 |
| --- | ---: | ---: |
| 本草纲目 | 878 | 4004 |
| 黄帝内经 | 163 | 3310 |
| 脉经 | 12 | 1464 |
| 伤寒论 | 25 | 930 |
| 合计 | 1078 | 9708 |

证据见 runtime/k5-books-final.log、k5-live-step.log、qa-q0/qa_q0_57a45e9ebae347cda8efd263cb24e927-isolation.json（均在 runtime 下）。临时库和私有存储已移除，开发库指纹一致。无其他连接后关闭本次启动的项目隔离 MySQL。Docker Desktop 仍有其他运行中的容器，未关闭。未保留正式入库记录。本次验证流程和结构，不代表人工通读、专业医学认定、版权核验或公开许可。未提交推送。
