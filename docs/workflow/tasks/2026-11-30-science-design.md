# 科普中心目录重构

- 授权：用户要求使用 session-resume 继续科普中心，并提供全平台设计图第03页；此前状态“不能自动进入科普中心”由本次明确授权更新。
- 基线：main / c7ae7079。开始前已有大量账户、首页、知识中心、导航等未提交修改，保留；不提交推送。
- 范围：新增 /science 阅读目录和导航入口；左栏、草本横幅、书籍/视频/文档快捷入口、真实目录卡片、搜索/类型过滤/分页。复用已审核有效来源与既有书目/阅读页面，不重构首页、知识中心或阅读器。
- 数据边界：BOOK为书籍，PAPER/WEB/COMMUNITY/OTHER归入文档资料；沿用现有来源类型。没有视频服务、热度或推荐模型，视频禁用并标待开放；按现有 createdAt,id 倒序显示“最新入库”，不冒称最近审核/更新。无真实封面/大小字段，采用明确的书目排版而非伪造书影、时长、文件大小。
- 契约：GET /api/v1/source-documents 新增可选 sourceTypes（逗号分隔既有类型），在COUNT与分页前过滤；默认行为兼容，身份/审核/停用/归属逻辑不变。页面恒传 approved=true，阅读授权仍由原阅读服务逐次校验。
- 验收：分类与搜索共同过滤并重置分页；翻页保留条件；直接链接/返回恢复；旧响应不覆盖新条件；错误可重试、空态可清除；无公开阅读授权只提供书目入口；桌面/手机无横向溢出；从站内导航进入、书目与阅读链接真实可达；测试、构建、差异审查及状态更新。
- 验证计划：已预览 runtime/science-design/plan-before.log。工作区计划包含旧任务身份/后端变更，本轮新增只读列表过滤及前端路由，运行来源/阅读/共享可见性相关Java回归、全前端测试与构建，并做真实浏览器验收；不跑全量业务E2E或启动额外外部服务。
- 进度：本轮实施与验证完成，待用户视觉验收；未自动进入后续模块。

## 完成项与文件

- 新增ScienceCenterView.vue、science-center.css、ScienceCenterView.test.ts；复用现有菊花图鉴横幅，书目卡片采用真实标题/作者，三列桌面、两列手机。分类与搜索共同作用，路由恢复、过期页回退、晚到响应隔离、加载/失败/空态均已实现。
- PortalLayout.vue新增导航，portal-navigation.css仅将展开菜单适配四项并避免文字折行；PortalLayout.test.ts补跨页入口。router/index.ts新增requiresAuth的/science。
- SourceController、SourceService.list、前端api.ts SourceListQuery补可选sourceTypes。后端COUNT与items共用参数化条件，原调用兼容，来源权限/审核/有效状态不变。SourceWorkflowIntegrationTest新增隔离与分页场景。
- 浏览器发现旧公开书目返回工作台：SourceOverviewView.vue按公开/sources与操作/contribute路径显示不同返回入口，新增SourceOverviewView.test.ts。不重构详情主体或阅读器。
- 同步PRODUCT/DESIGN/DECISIONS D25/MODULE_INDEX、source/platform模块文档、contracts/README、design-qa及根开发状态。既有Test-Policy已覆盖所有新入口，无需增加例外。

## 本次验证与失败历史

以下命令均在当前根目录执行，日志位于runtime/science-design/；本地JDK17、Node22、隔离MySQL53793，应用5177/8084/8004。未修改锁文件/配置/迁移，不泄露凭据。

| 命令/阶段 | 结果与证据 |
|---|---|
| `./scripts/test-changed.ps1 -PlanOnly`（前后两次） | 退出0；plan-before.log、plan-final.log。工作区包含旧任务身份/契约修改，保守全栈计划不能计作本轮执行；本轮只读类型过滤未改变审核/阅读/解析链，选择下面共享回归，前端覆盖全部消费者。 |
| backend RED：`powershell -NoProfile -File scripts/test-backend.ps1 -TestPattern SourceWorkflowIntegrationTest#catalogTypesFilterBeforePaginationWithoutExposingPrivateOrSuspendedSources` | 失败符合预期：类型被旧接口忽略，预期1实际4，backend-red.log。 |
| `powershell -NoProfile -File scripts/test-backend.ps1 -TestPattern SourceWorkflowIntegrationTest,SourceReadingIntegrationTest,SourceValidationV2Test,KnowledgeWorkflowIntegrationTest,KnowledgeProposalIntegrationTest,PersonalCenterIntegrationTest` | 退出0，70项，无失败/跳过，4分11秒；backend-tests.log。覆盖类型/分页、匿名、私有/停用、书目与阅读授权、共享知识及个人可见性。 |
| 首次前端与修复 | frontend-red.log记录页面模块未创建；frontend-focused.log记录分页规范化误清page，已修复。首次整套frontend-all.log为241通过/1项ApplicationsView既有用例5000ms超时；backend测试和构建同时运行，资源争用为假设。移除并行重负载后该文件与新页隔离12项通过，frontend-isolated.log；未放宽超时或改动申请页。 |
| `npm --prefix frontend test -- --maxWorkers=1` | 退出0，52文件243项，112.02秒，frontend-final.log。这是补书目返回链接之前的完整前端快照，不能合计成最终53文件245项整套。 |
| 书目返回RED与测试修正 | source-return-red.log成功复现公开入口错误；第一次补验frontend-last.log因手动挂载组件跳转后仍检查旧文案失败，已将文案断言移至跳转前，再校验目标路由。 |
| `npm --prefix frontend test -- --maxWorkers=1 src/modules/knowledge/ScienceCenterView.test.ts src/modules/knowledge/SourceOverviewView.test.ts src/modules/knowledge/SourceView.test.ts src/modules/knowledge/KnowledgeProposalView.test.ts src/app/PortalLayout.test.ts src/router/access.test.ts` | 最终退出0，6文件18项，38.02秒，frontend-last-fixed.log；覆盖最后返回链接与新页/共享路由消费者。 |
| `npm --prefix frontend run build` | 最终vue-tsc/Vite退出0，Vite27.72秒；build-final.log。 |
| Maven打包与恢复 | `$env:JAVA_HOME='D:\develop\Java\jdk-17'; & D:\develop\apache-maven-3.9.9\bin\mvn.cmd -f backend/pom.xml -B -DskipTests package` 初次因运行JAR锁定失败（backend-package.log）。dev.ps1 stop后同命令退出0（backend-package-after-stop.log，8.637秒），skipTests仅用于已测源码打包，不作为测试通过。 |
| 应用启动 | dev-start-failed.log/backend-start-failed.log保留第一次数据库TLS握手中断；原DB真实SQL与独立Java JDBC探针成功（jdbc-probe.log），具体中断原因未确认。识别并停止本轮仍等待就绪的启动器，再dev.ps1 stop/start恢复，dev-start-recovered.log显示Ready。未改网络/TLS/DB配置，未重建数据库、未开启新外部服务。 |
| `git diff --check` | 退出0；仅git已有LF/CRLF提示保存在diff-check-warnings.log。 |

## 真实浏览器验收

- 通过现有登录态在知识页→科普中心进入；新后端部署后全部12、书籍10（仅BOOK）、文档2（WEB）与原目录一致。搜索两端空白归一，唯一标题命中1项、未匹配空态及清除筛选恢复12项，搜索条件与类型共同保留。
- 实际打开合成EPUB328的阅读器，目录/阅读单元加载；无阅读版本/授权的书目75进入原概览，其返回科普中心已验证。浏览器后退可恢复上次分类。未打开/记录私人书正文，未改账户/权限/生产记录。
- 1440/1280/1024/768/390对应client宽1425/1265/1009/753/375，scroll与client相同，header亦无溢出，viewports.json。viewport连续切换过快时截图曾失败且第一次390测量为旧768；改为分步切换、读取已稳定DOM后才保存上述结果，没有把旧测量算通过。
- 手机展开菜单四项文字完整，账户/工作空间保留；知识与科普页站内往返后页面正常。图片失败0，最终dev.logs error为空，browser-errors.json。浏览器默认尺寸已恢复，保留/science供查看。
- 已目视对照原图与science-desktop.jpg、science-mobile.jpg、science-mobile-nav.jpg；布局、颜色与横幅方向沿用第03页。素材为既有菊花图鉴，非原设计资产；无原书封面用书目排版，当前库主要为原有合成验收标题，未改名伪装图中经典。

## 审查与未验证项

- 限定本轮diff及新增文件完成自审：权限条件沿用、类型白名单与SQL参数化、计数/分页同条件、旧调用兼容、旧响应隔离、错误重试与返回归属一致；未发现本轮可操作问题。开始前全部未提交修改保留，未提交推送。
- 没有运行全量后端/AI/全业务E2E；没有测试视频/推荐/热度（未实现）。真实目录只有12项，未为翻页造库，分页由Java过滤后分页与前端切页/过期页测试覆盖；浏览器没有真实跨页验收。没有单独清空浏览器登录态进行游客流程，requiresAuth由既有守卫测试/代码及后端匿名401回归覆盖。
- 下一条动作：用户查看http://127.0.0.1:5177/science，对本页给反馈后定向调整；不自动进入社区或重构阅读器。
