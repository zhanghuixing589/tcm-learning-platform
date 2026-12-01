# 知识中心目录页还原 / 2026-11-30

状态：实现、内部视觉检查、测试与交接记录已完成，等待用户确认。仅/knowledge，不进入科普中心。main/c7ae7079，保留前轮未提交修改，未提交推送。

## 范围与实现

用户已认可首页，授权按首页→知识中心→科普中心逐页推进，当前页交付后停下。按总览图02知识中心还原左类型导航、古籍横幅、六类快捷入口、知识列表与右阅读栏，使用真实HTML组件和独立素材，禁止整张设计稿背景或假业务数据。

- KnowledgeListView复用原search/typeQuery/refresh与stageApi.knowledge/categories/tags。六类快捷入口和侧栏同源，保留关键词/跨类型tagId，切类型清categoryId/page；全部隐藏专属目录，原目录/标签失败提示、重试、空态、useWorkspace旧请求隔离保持。
- 列表分页仍每页12项，最近更新由后端固定；没有热门/推荐API就不造可点击假排序。所有名称、别名、类型目录、版本、摘要、药材/方剂结构化事实、组成、出处、标签、关联、依据和比较动作保留。
- KnowledgeCatalogCard增加可选compact/illustration展示参数。精确HERB canonicalName的既有药材图优先；缺图用明确标注的文化主题图，轮换四图供列表装饰，不是每条资源永久唯一封面或实际鉴别照片。图片失败保留文字、链接和比较动作，换图后恢复。
- 右栏本页选读直接复用items，阅读与探索只链接原比较台和当前已有evidence的依据；没有新增列表外详情请求或自动写浏览记录。用户主动点知识详情时沿用原有阅读行为。
- knowledge-center.css限定knowledge-design-v3及本页专属类，复用现有tokens、KnowledgeTypeIcon、WorkspaceState、PaginationBar与FormulaSelectionBar。全局头部高度只对当前目录页调整，详情/比较/首页不受本页样式覆盖。
- 未修改后端、API契约、数据库、身份与权限、审核规则、路由守卫、来源有效性或既有账号。没有重新添加D21移除的资格入口。

## 素材与视觉迭代

独立横幅由内置ImageGen生成并编辑为适配浅横幅的构图，不使用设计稿像素。原文件在C:/Users/86150/.codex/generated_images/01a22a0d-466d-7181-ab1a-36e6449079fb/：首版exec-f3727dc6-ddc1-4fee-8c2f-001d21e9fbc9.png；最终版exec-eb212e04-0894-49af-926c-b5873735cbce.png。最终项目素材public/images/knowledge-library-hero-v2.webp为2172×724、135854字节；原PNG保留。知识缩略图和探索卡复用已生成的home-covers图，来源见同日home-covers任务记录；准确药材图沿用项目既有许可素材。

首轮真实页面发现古籍被浅横幅过度裁切，改为书/研钵集中在中间高度区域的第二版；并排对照又发现侧栏偏窄、字和缩略图偏小，调整为200px左栏、280px右栏、42px主标题、20px条目标题、100px缩略图。手机使用单列、横向类型导航、三列快捷卡与14px搜索输入。改后重新截图并比对，不以构建替代视觉验收。

目标只提供1536×1024整站总览，02面板裁切约482×412，不能对原字号、图标轮廓或色彩作像素级完全一致保证。独立插画保留古籍、草本、研钵与远山，构图不复制原稿。当前数据为3条开发库历史合成中医概念，长英文名称/来源不同于设计中的示例中药。没有热门统计/编辑推荐/专题API，使用真实本页选读、方剂比较和依据入口替代；六类型沿用现有CONCEPT/HERB/FORMULA/EFFECT/SYMPTOM/MERIDIAN，不擅改业务分类。

## 验证证据

- 先预览scripts/test-changed.ps1 -PlanOnly，runtime/knowledge-design-plan.log。工作区包含前轮后端/契约未提交修改，但本轮只改目录展示、卡片展示及素材，未触达鉴权/后端/迁移/依赖；执行完整前端、直接消费者、真实浏览器与匿名接口烟测，不重跑前轮全部Java/AI。
- RED knowledge-design-red.log：新六类快捷入口行为失败。初次knowledge-design-green.log与knowledge-design-build.log由于图片文件尚未落盘，Vite无法解析hero路径而失败；保留失败，不冒充通过。素材落盘后knowledge-design-green-ready.log三文件12项通过。
- knowledge-design-frontend-full.log：npm test -- --maxWorkers=1，51文件236项全部通过，97.12秒。随后补分页测试与最终展示调整，knowledge-design-final-tests.log中KnowledgeListView/KnowledgeCatalogCard/formulaShelf/FormulaCompareView/KnowledgeDetailView五文件21项通过，11.75秒；不宣称最终237项同命令整套重跑。
- 最后只细调CSS比例/字号后npm run build，knowledge-design-final-build.log：vue-tsc/Vite通过，11.06秒，dist最终横幅与public源文件哈希一致。
- 组件回归覆盖快捷类型保留q/tag、切类型清目录/page、旧目录URL归一、空目录与无匹配区分、旧响应覆盖防护、无详情补数请求、分页保持筛选、六类型字段和比较、主题图失败后仍可比较、准确药材照片优先；详情/比较消费者测试保持。
- 真实浏览器：搜索1795744388296后真实3项缩为1项；快捷中医概念保留关键词并显示真实专属目录；阴阳五行目录无匹配时正确空态，清除筛选恢复3项；来源链接进入原/knowledge/682#knowledge-read-evidence并显示原出处与引文；比较入口进入原/formulas/compare，当前无正式方剂故显示真实空态。
- 当前库只有3条/无正式方剂，没有为验收写假业务数据，也没有新增账号或改既有账号。浏览器未验证真实跨页/多方剂比较结果，相关能力由组件/既有消费者测试覆盖；没有运行全业务E2E、后端/AI回归。
- 1440、1280、768、390下均无页面横向溢出，图片失败0，浏览器error日志为空。匿名GET /api/v1/knowledge为401。页内不展示/applications入口。

## session-resume收尾

用户要求继续早上未完成工作。核对main/c7ae7079、当前范围diff和既有日志，确认旧DEVELOPMENT_STATE仅记录到首页封面，漏记知识中心；没有据旧状态撤销已实现代码。恢复期间只完成差异审查和文档，不再改生产代码或重跑全量测试。

浏览器休眠后旧句柄失效；按可用surface清单重绑原2号浏览器/1号知识中心标签页恢复，未切换控制技术或浏览器。恢复后当前页面3条/六类入口/0破图/0个人资格链接、1440宽无溢出、error为空。前端/后端/最终横幅HTTP200、匿名知识401；22个必要源码/依赖文件与素材SHA256、产物一致性保存在runtime/knowledge-design/final-manifest.json。

## 截图、自审与下一步

已目视检查runtime/knowledge-design/knowledge-desktop.jpg、knowledge-mobile.jpg和comparison-final.jpg；恢复后最新桌面截图knowledge-desktop-resumed.jpg。design-qa.md当前轮次记录视觉对照与业务差异，旧首页检查保留历史快照。

本次新增CSS、卡片和目录差异及相邻调用者已自审，未发现本次范围未处理的可操作问题；查询和权限边界未变，主题图不伪装真实鉴别图，失败/空态不造数据，旧响应/分页保持。MODULE_INDEX、DESIGN、DECISIONS、知识模块和根状态已同步；既有knowledge前端策略覆盖新测试，无Test-Policy特例。git diff --check通过。

当前入口http://127.0.0.1:5177/knowledge。只等用户确认或对本页提出调整；不自动开始科普中心、知识详情或比较工作台的视觉重构，未提交推送。
