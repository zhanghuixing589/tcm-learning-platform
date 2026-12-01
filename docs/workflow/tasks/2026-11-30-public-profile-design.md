# 用户主页设计

## 后续职责调整（2026-12-01，D32）

本统一公开组件继续负责公开展示，编辑/内容管理指向私人profile/publications栏目；服务端公开角色对本人也只返回公开身份。私信/视频和窄屏按钮保留。此前分次结果是历史快照，新版本命令及验收见[职责调整](2026-12-01-account-boundaries.md)。

## 2026-12-01 同日追加：视频栏目

按用户指出的图05栏目缺失，讨论后增加可切换的视频标签。用本页type=VIDEO表示占位状态，独立解析而不改变共享类型枚举；进入时废弃旧列表请求、清旧结果与错误，不调用发表API。空态明确视频内容暂未开放，隐藏搜索/计数/分页；刷新可恢复，切回真实栏目沿原接口。无视频发布/播放/后端/API/依赖/迁移变更。

test-changed预览video-plan.log；新增有意义回归video-red.log为1失败/5通过（原实现缺视频标签），修正后PublicProfileView/Relationships/AccountContent三文件15项通过、9.01秒（video-tests.log）。Edge既有专项增加点击视频/刷新保留/不出现搜索，再切回真实文章/讨论；1项通过（9.9秒场景/16.2秒总计，video-browser.log），7种宽度无溢出、pageerror=[]，新390px截图已目视检查视频标签完整。最终vue-tsc/Vite构建通过、Vite20.77秒（video-build.log），定向差异检查通过；未重复全前端/后端/AI，保留全部既有修改、未提交推送。

## 2026-12-01 同日修正：手机关注/私信对齐

用户截图显示操作区沿昵称缩进，固定最小宽度的关注/私信在窄视口或缩放后贴边。确定原因是78px左缩进叠加116px+96px按钮最小宽度，操作区自身又不可收缩。仅修改public-profile.css：手机操作区flex-basis/width为100%、取消缩进，两列minmax(0,1fr)，解除局部按钮最小宽度和关注组件120px上限；本人编辑区保持原样。

test-changed预览见buttons-plan.log；现有Edge专项扩大至1440/1024/768/450/390/360/320，增加按钮在名片边界内、手机两按钮等宽且顶部对齐、私信禁用断言。1项通过（场景8.4秒/总14.6秒，buttons-browser.log），无整页溢出、pageerror为空；390px新截图已目视确认，不以无页面溢出代替控件边界检查。未重复后端/AI/全前端，未新增业务逻辑或接口；vue-tsc/Vite构建通过，Vite12.75秒（buttons-build.log），本次定向diff及差异检查通过，未提交推送。

## 2026-12-01 同日追加：私信按钮占位

用户明确要求即使没有接口也先放前端按钮，替代原隐藏约定。仅改PublicProfileView与局部CSS：他人主页关注旁放置带消息图标的描边私信按钮，原生disabled、常显暂未开放并关联说明；本人保留原编辑入口。手机操作区仍独立成行，没有接口请求、会话或数据变化。相关设计/产品/决策/模块说明已同步。

预览test-changed计划见message-plan.log；仅可逆呈现调整，不新增镜像测试、不重复后端/AI/完整前端。复用公开页Edge专项通过1项（16.1秒/总33.2秒，message-browser.log），四宽度无溢出、本人入口及既有功能通过，pageerror为空。最新profile-desktop.png与profile-mobile.png已目视确认私信按钮和说明可见、手机昵称正常。vue-tsc/Vite构建通过，Vite32.14秒（message-build.log）；本次差异检查通过，没有提交推送。

- 请求：继续用户主页设计，参考本轮全平台图05。
- 基线：main / c7ae7079；开始前存在大量未提交修改，全部保留，不提交推送。
- 本轮完成：核对 PublicProfileView/ProfileHero/AccountView、资料与公开列表类型、既有公开发表过滤接口、DESIGN对应规则，形成可审阅设计草案。
- 方案：[用户主页设计草案](../../superpowers/specs/2026-11-30-public-profile-design.md)。重点为山水封面、白色资料、文章/讨论服务端筛选、公开内容双栏；不增加私信/访客/兴趣等无接口字段。
- 设计阶段状态（2026-11-30）：只完成草案，没有修改页面或运行产品测试。2026-12-01用户已明确要求按完整草案实施。

## 2026-12-01 实施结果

- 已完成PublicProfileView.vue：封面、白色资料区、本人编辑资料/管理入口、真实获赞/收藏、关于作者与分享说明。全部分享/文章/讨论传既有服务端type，不在前端筛选当前分页；q/type/page可恢复，清搜索/空页回退不丢类型，未传私有status。
- public-profile.css所有共享组件覆盖均限定公开页，profile-landscape.svg为本地装饰向量且有背景失败退化。ProfileHero.vue、AccountView.vue、account.css与本轮开始前哈希一致，证据runtime/public-profile-design/shared-before.json。
- 新增PublicProfileView.test.ts五项，覆盖类型/搜索/分页/URL与历史、本人/他人入口、独立列表失败重试、空页/搜索清除及作者/登录主体/筛选变化的旧响应。专项e2e/public-profile-design.spec.ts读取runtime手测账号，使用真实已有公开内容，不写关注、文章、收藏、资料或私人历史；不输出凭据。
- 已同步D30、DESIGN、PRODUCT、MODULE_INDEX、account模块、素材来源、design-qa和本状态。根AGENTS优先于通用技能的默认分工/工作区/提交建议，本轮单代理在原工作区继续，保留所有先前未提交修改。

## 验证命令与结果

日志目录均为runtime/public-profile-design，不提交。

| 命令/证据 | 本次结果与准确边界 |
|---|---|
| `./scripts/test-changed.ps1 -PlanOnly` / plan-before.log | 完成保守预览；计划包含前轮后端/身份/契约等未提交变更。本轮只改公开页前端及装饰素材，运行完整前端，不把旧变更当本轮重新验证 |
| `npm --prefix frontend test -- src/modules/account/PublicProfileView.test.ts --maxWorkers=1` / red.log | RED：5项中4失败/1通过，复现无类型入口、无作者栏/本人编辑入口、导航丢类型；延迟筛选夹具因原实现未传type而无法取得回调，属旧功能缺失证据 |
| `npm --prefix frontend test -- src/modules/account/PublicProfileView.test.ts src/modules/account/Relationships.test.ts src/modules/account/AccountContent.test.ts --maxWorkers=1` / targeted.log | 3文件14项通过，18.87秒；现有关系测试有未stub的/community路由警告，不是本轮浏览器异常 |
| `npm --prefix frontend test -- --maxWorkers=1` / frontend-all.log | 完整59文件262项通过，189.77秒；后续仅修公开页CSS及浏览器脚本，未冒称最终CSS后又重复整套 |
| `npm --prefix frontend run build` / build.log → build-final.log → build-verified.log | 首次因新增测试get()返回类型无exists及Axios params推导为{}而失败；只修测试类型后通过。最终CSS后vue-tsc与Vite通过，Vite14.71秒 |
| `npx playwright test e2e/public-profile-design.spec.ts --workers=1` / browser.log | 首次5177未运行，ECONNREFUSED，未进入产品验收；下方恢复环境后才重试 |
| 同上 / browser-ready.log | 真实作者只有24篇文章、没有讨论，脚本错误假设POST必有标题而超时；页面正确呈现讨论空态。修改脚本按真实非空类型搜索，未加长超时、未造数据 |
| 同上 / browser-data-fixed.log | 专项通过。截图复核仍发现390px昵称挤压，不能以无溢出断言代替目视验收；随后修CSS |
| 同上 / browser-final.log、browser-summary.json | 最终1项通过，场景10.6秒/总13.9秒。公开作者2948真实24项，第二页/刷新、类型、搜索/空态/清除、关注粉丝面板、本人编辑与管理、私人收藏标签往返均通过；四宽度无整页溢出，增加390px资料区>=200px断言，pageerror=[] |
| 共享文件哈希、目标diff及`git diff --check` | 共享名片/私人页面/账户样式未被本轮改写；检查本轮目标diff与新增文件，未发现剩余可操作问题 |

## 环境恢复与问题处理

1. 原5177无监听；8084为Docker/WSL转发（非本次Java进程），HTTP不可用，不停止原进程或改变网络模式。使用dev.ps1显式选择后端8085，前端仍5177、AI8004。
2. 第一次启动失败（dev-start.log）：dev_mysql记录的PID11944被ChatGPT.exe复用，53793无监听且共享内存不可用；脚本仅检查PID存在，误报数据库进程仍在运行。只备份runtime/dev-mysql.json到runtime/public-profile-design/dev-mysql.before.json，并在验证进程身份/端口未占用后修正失效PID，交由既有dev.ps1重新启动同一隔离库。未终止ChatGPT、未换库/清库/改账户。脚本长期PID归属校验问题仍未修改，不声称已永久修复。
3. 第二次dev.ps1启动成功（dev-start-repaired.log），5177/8085/8004就绪，真实认证/公开查询与浏览器已验。运行中JAR沿用已有构建，本轮没有后端代码变化。
4. 手机排版确定原因：公开页flex:1把原手机资料区的calc宽度覆盖为0，昵称与关注按钮一起占用同一行。改为flex:1 0 calc(100% - 78px)，按钮移入下一行；另消除旧rail-section底边距、重复内容边框与说明背景优先级影响。最终截图profile-desktop.png与profile-mobile.png已目视确认。

## 未执行项与下一步

- 未重复后端/AI、数据库迁移、全量业务E2E；无此轮变更触达的后端、API、迁移或授权规则。前端测试不代表这些整套已本轮重跑。
- 浏览器使用只读关系面板与既有关注状态；没有为验收修改既有关注关系。关注变更失败/回关/重复提交/换主体保护由本轮Relationships组件回归覆盖。
- 未声称新增私信/访客/兴趣/最近活跃或视频能力；未提交推送。用户可从http://127.0.0.1:5177/users/2948查看实际公开主页（需登录）。
- 本轮完成，下一步仅按用户对此页反馈定向调整；不自动进入图06私人中心或其他模块。


## 2026-12-01 后续留白调整

按用户反馈收紧封面/资料/统计与作者栏；原验收为历史快照，当前尺寸和证据见[头像与主页精修](2026-12-01-avatar-profile-polish.md)。
