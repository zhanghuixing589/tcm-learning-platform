# 当前阶段

## Q4 能力声明

问答页面开放状态由 Java /api/v1/capabilities 提供。内部探针只报告依赖配置与最近探测结果。真实生成通过[独立浏览器测试](../docs/workflow/tasks/2026-12-16-q4.md)验证。

## Q3 内部流式生成

POST /internal/v1/generate-stream 通过内部令牌鉴权，固定 AI_MODEL_BASE_URL、AI_MODEL_NAME、AI_MODEL_API_KEY。每进程最多五路，禁止自动重试。见[协议](../contracts/qa-generation.md)。

## Q2 检索

POST /internal/v1/retrieve 使用内部鉴权。只查询 Java 绑定的 Q1 存储范围，Chroma 查询显式调用现有嵌入配置，Neo4j 使用只读会话和固定模板。没有生成调用。见[接口](../contracts/qa-retrieval.md)和[验收](../docs/workflow/tasks/2026-12-16-q2-retrieval.md)。

## Q1 双路执行

内部 v2 indexes 的 upsert、seal、remove 已接入 executor。仅消费 Java 授权的当前物理范围，图谱只操作三种 Projection 标签。seal 由 Java 回调返回固定批次，读回失败不生成成功回执。应用不直连业务 MySQL。运行前核对 BACKEND_URL、AI_INTERNAL_TOKEN、嵌入配置、独立 Chroma/Neo4j 与 AI_INDEX_NAMESPACE。详见[契约](../contracts/qa-indexing.md)和[测试](../docs/workflow/README.md)。

## Q1第五批向量组件（2026-12-15）

app/indexes/vector_projection.py新增正式隔离投影与受控Chroma REST，覆盖单条嵌入、重放对账、完整读回封存与精确删除。组件需接收可信Java授权及固定expected_batches，尚未安装HTTP编排/Work，既有写入口仍503。`runtime/qa-q0/verified/Scripts/python.exe scripts/run_q1_vector_acceptance.py`（项目根）显式创建/清理带runId标签的独立固定镜像Chroma，不使用主站集合、不调用真实模型；普通pytest的真实项保持条件skip。完整结果和摘要定义见[第五批记录](../docs/workflow/tasks/2026-12-15-q1-batch-five.md)。

## Q1第四批内部边界（2026-12-15，组件验收完成）

app/index_api.py安装GET /internal/v2/indexes/config及POST upsert/seal/remove；写入口应用认证、runToken格式与实际流2MiB限制在正文解析前，随后经index_execution固定Java validate回调核活任务。回调trust_env=false、禁止重定向、响应16KiB、超时/错误脱敏。默认无正式store执行器，校验后明确503 INDEX_EXECUTOR_NOT_INSTALLED，不进行模型/store调用或返回成功清单。后续任务7—9接入正式执行。见[第四批](../docs/workflow/tasks/2026-12-14-q1-batch-four.md)。

## Q0基础（2026-12-11）

最终依赖补验：用户配置Key后，qwen-plus生成、text-embedding-v4/1024维嵌入真实小样通过（2026-12-11 16:49，runId17ce5feb-6d7b-42b0-a3e6-c794385dd619）。结合此前双store写读删，Q0基础验收完成。能力仍不开放正式检索/生成业务，后文“真实模型后置”为历史过程；具体边界与证据见执行记录。

新增qa_contracts、providers、indexes、dependency_probe/probe_api；实际路由和字段见[Q0内部契约](../contracts/qa-internal.md)。默认无模型也可解析，依赖配置可选；GET能力不调用模型，显式探针成功也不开放正式问答。

Chroma使用现有httpx直接实现REST v2薄客户端，Neo4j驱动5.28.8；Python仍固定3.11，具体版本由requirements.lock决定。本次用uv 0.13.14保留原锁约束解析新依赖，并在独立干净环境安装锁、检查兼容及import。锁头保留实际生成命令；重新生成时在仓库根运行同一命令并把输出核验后移入正式lock，不直接升级正在运行的主站venv。

核对Chroma SDK 1.5.9时确认其默认timeout=None、HttpClient覆盖自定义传输且拒绝自定义API类；最终不引入该SDK，改为chroma_http显式HTTP超时/响应体上限并真实补验。probe超时按每次网络请求计，不承诺首次导入和多次store调用的总时长为10秒。未配置的生成/嵌入明确报MODEL_NOT_CONFIGURED；真实模型验收按用户要求后置。

本轮干净验证环境在ignored runtime/qa-q0/verified，未替换主站.venv；新依赖的本地验收命令可用`./scripts/probe-qa.ps1 -Python runtime/qa-q0/verified/Scripts/python.exe -Mode IsolatedSmoke -Components chroma,graph`。实际开发运行前将已验证lock安装到对应环境，并通过scripts/dev.ps1管理应用，不能以旧运行进程当新代码验收。

配置步骤与真实证据见[Q0执行记录](../docs/workflow/tasks/2026-12-11-core-mainline-q0.md)。普通pytest中的容器专项跳过仍按下文说明，不记为通过。

2026-11-26来源阅读V2：新增process_api/processing/reader/conversion及受限转换容器，精确协议见contracts/source-reading-v2.md。当前`TCM_CONVERTER_TESTS=1 python -m pytest -q`71项通过、0跳过（runtime/source-reader-design/v2-ai-all-real.log），包含真实DOC、扫描PDF、6种媒体和隔离预算；这不替代具体图书和前后端链路验收。XML单元在构造树之前限制8MiB；EPUB局部超限保留失败位置和其余可靠单元，Word超限XML安全拒绝。复杂版式/扫描页不虚构可引用文字，完整质量边界见infra/converter/README.md。

独立 Python3.11 / FastAPI 服务，依赖锁定在 `requirements.lock`。已实现配置验证、内部凭据校验、traceId、健康、能力状态及第二阶段确定性文档解析。

```powershell
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\python.exe -m uvicorn app.main:create_app --factory --host 127.0.0.1 --port 8000
```

必须配置至少32字符的 `AI_INTERNAL_TOKEN`。内部请求带 `X-Internal-Token`；内部端点不对浏览器公开。未配置模型密钥时健康正常、生成能力明确不可用；即使配置密钥，也不声称生成能力已实现。检索、索引和生成在第四阶段实施。

`POST /internal/v1/parse` 接收 Java 受控读取后的 `{fileName,contentBase64}`，返回统一响应内 `{parserName,segments:[{segmentNo,pageLabel,headingPath,body}]}`。不接收文件路径，不抓取URL，不连接业务库，不执行OCR或模型抽取。TXT必须UTF-8；DOCX用安全XML读取正文和标题；PDF必须有文本层，页码来自实际页面。TXT/DOCX只有段落定位，绝不伪造页码。

限制：原文件非空且不超过10MB，流式HTTP请求最多14MB，DOCX最多2000项/32MB解压/200倍压缩比，PDF最多500页并限制解压及解析工作量。所有格式最多200万字符/1万片段，同时最多2个解析线程。坏文档返回脱敏的 `DOCUMENT_INVALID`，请求字段错误返回 `VALIDATION_ERROR`；内部鉴权优先于解析请求体。Java负责创建不可变解析批次、90秒任务租约、45秒完整HTTP响应期限和runToken条件回写。失败尝试保留在Java任务历史中。

开发验证使用真实生成的DOCX和有文本层PDF，覆盖尺寸、坏格式、解压炸弹、加密/空PDF、路径拒绝及鉴权。命令同上，无需模型密钥或付费服务。

来源阅读扩展：解析响应保留原 `parserName` 和 `segments`，并返回 `reading:{schemaVersion:1,format,metadata,outline,chapters,assets,warnings}`。EPUB 按 spine 排序并读取 OPF 书目、EPUB3 nav 或 EPUB2 NCX；DOCX 保留标题、可识别列表、表格、基本行内格式和包内图片；TXT 连续阅读；PDF 每个物理页对应一个 chapter，空白页仍保留页码。PDF 正文来自同一次受限文本提取，页面图形由前端使用经鉴权的原 PDF 呈现。

`chapters[].nodes` 是白名单 AST，没有 HTML、事件属性或可执行样式；`blocks[].localId` 对应其节点 id，`text` 是该块的规范可见文本。嵌套容器不重复收录子块文字，偏移使用 Unicode 码点，不做兼容字符替换。节点/块 id 只在当前不可变阅读版内使用。最多 25000 节点、10000 块、64 层正文、32 层目录、200万规范文本字符；reading JSON 最多8MiB，含旧 segments 的完整解析结果最多11MiB。

图片仅输出 `{ref,path,mimeType}`，仅候选 PNG/JPEG、包内 manifest/关系白名单；不输出 base64，不获取外部资源。Java 必须从同一已校验原始包重新提取图片，校验真实 MIME、字节数和像素上限后再入私有存储，不能直接把 path 当作系统路径或公开 URL。不支持的图片会产生阅读警告。

`tests/test_reader.py` 覆盖规范块/emoji/组合字符、书目与 nav/NCX、嵌套文本不重复、富文本清洗、包内资产、DOCX 编号及上下标、PDF 空白物理页和 AST 数量限制。旧 EPUB 的 stored + data descriptor 兼容测试继续执行。

## V2 流式处理

`POST /internal/v2/process` 接收 `{jobId,runToken,fileName}`，沿内部凭据鉴权。只从配置 `BACKEND_URL`（也接受 `AI_BACKEND_URL`，默认 `http://127.0.0.1:8080`）的 `/internal/v1/source-inputs/{jobId}` 拉取原件，携带 `X-Internal-Token` 和 `X-Job-Run-Token`；禁止重定向，不接受调用者路径或 URL。原件流式写任务临时目录并计算 SHA256；有 `X-Content-SHA256` 时再比较预期摘要。实际字节和 Content-Length 均校验，下载和处理并发限制1。

响应为 StreamingResponse ZIP，包含 `result.json` 与所有 assets 声明的 `bundlePath` 实际二进制。清单根包含 `parserName,inputSha256,inputBytes,segments,reading`；不包含原图 base64。reading 的 `schemaVersion:2` 使用 `units`、`unitType`、每单元能力和实际已生成模式；outline 只反映实际目录，不为 TXT 或无标题 Word 伪造章节。阶段 metadata/conversion/preview/structure/text/media 分别包含 status/expected/succeeded/failed。局部文字/媒体/转换失败保留位置和警告，结果可为 PARTIAL_SUCCESS；无安全可用模式时 FAILED。路径逃逸、实体、CRC/解压预算等安全失败直接拒绝整个任务。

配置 `AI_PROCESS_MAX_BYTES`（默认50MiB）、`AI_PROCESS_MAX_EXPANDED`（200MiB）、`AI_PROCESS_MAX_ZIP_ITEMS`（5000）、`AI_PROCESS_MAX_RATIO`（200）、`AI_PROCESS_TIMEOUT_SECONDS`（600秒）、`AI_PROCESS_DOWNLOAD_TIMEOUT_SECONDS`（60秒）可下调。ZIP 逐项读取核对实际展开字节与 CRC。上述默认值是受控候选预算，不代表已验收50MiB真实教材；文字仍最多200万字符/1万块，AST 总数25000，清单32MiB，结果包及产物累计200MiB。

DOC 通过[隔离转换器](../infra/converter/README.md)生成真实 DOCX/PDF 衍生物后处理，原件仍声明 DOC。扫描 PDF 仅在实际 PNG 预览生成后才开放模式，不执行 OCR、搜索或引用。PNG/JPEG/GIF/WebP/SVG/BMP/TIFF 均经受限解码/静态转换，失败给出占位警告；浏览器只收到安全 PNG。普通 AI 测试不启动 Docker，真实转换专项通过 `TCM_CONVERTER_TESTS=1` 显式运行；未执行的容器专项不能宣称通过。
