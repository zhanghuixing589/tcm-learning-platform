# 首页设计稿还原 / 2026-11-30

状态：已实施并完成本次验证，等待用户视觉确认；不得开始知识中心或科普中心。

## 范围

用户确认的整站图01首页为目标。保留搜索/分类、知识正式版本与来源依据、社区作者/互动、贡献资格及登录权限。独立插画+真实组件，不使用整图背景、设计稿示例数据或假进度。

修改HomeView、HomeContent、HomeContent.test、新增home-design.css，以及PortalLayout首页顶部搜索。前轮未提交修改保留。复用tokens.css和AccountIcon、ContentGlyph、UserAvatar。首页专用样式通过home-design-v3和:has限定；顶部搜索v-if route.path为/。无后端/API/迁移/依赖变更。

HomeContent真实筛选复用stageApi.knowledge({page:1,type})，最多4项；社区保留原2项。latestRequest隔离分类/会话旧响应，知识和社区独立失败/重试/空状态。右侧链接到原收藏与历史，贡献资格路由逻辑保持。

## 素材出处

横幅2026-11-30由内置ImageGen独立生成，包含远山、草本、古籍、研钵，无设计稿像素或第三方下载。原图在C:/Users/86150/.codex/generated_images/01a22a0d-466d-7181-ab1a-36e6449079fb/exec-7d3a3594-2463-4e9d-8570-0292e7509dfc.png；项目保存WebP。旧菊花插画复用现有项目素材。均为装饰意象，不作为药材鉴别、实际图书封面或医学依据。

## 验证

- scripts/test-changed.ps1 -PlanOnly：runtime/home-redesign-plan.log。保守计划包含前轮后端/契约未提交改动；本次只触达首页和头部，不改认证/API/后端/依赖/迁移，因此执行完整前端和浏览器消费者验收，未将旧改动计为本次新增后端通过。
- RED home-redesign-red.log：新分类行为1失败、旧9项通过。首轮green中新增筛选竞态通过，但旧重试测试误点新增“全部”筛选，1失败/13通过；定位后改为明确.text-button，保留原重试断言。
- runtime/home-redesign-frontend-full.log：46文件212项通过，maxWorkers=1，96.05秒。其后布局和顶部搜索最终补验home-redesign-final-tests.log：3文件18项通过。最后纯字号精修后home-redesign-final-build.log：vue-tsc/Vite通过，13.51秒。不宣称最终所有测试同命令重跑。
- 真实内置浏览器：游客搜索菊花→登录→保留q；独立新建home_ui_合成账号，未修改既有账号。首页读取现有3条知识/2条社区；方剂空分类→全部，社区内容保持；我的收藏进入/account?section=bookmarks；顶部搜索方剂进入/knowledge?q=方剂。没有伪造响应或新建业务内容。
- 1440/768/390下scrollWidth为1425/753/375，无横向溢出；图片失效0；error日志为空。截图runtime/home-redesign/home-{desktop,mobile}.jpg、home-desktop-viewport.jpg；已目视检查并与设计稿裁切比较。
- 第一轮截图发现旧flex交叉轴导致社区区块宽度不足，以及额外分类横幅增加长度；改stretch/紧凑社区布局/移除重复横幅，补顶部真实搜索后重新截图。
- 本次差异和调用者自审：原权限路由、贡献资格、受保护读取、独立错误/空状态与旧响应隔离均保留。未跑后端/AI和全业务E2E。git diff --check通过，细节见design-qa.md。

## 差异

附件1536x1024为整站总览，首页约500px宽，不能对微小字体/图标承诺像素级一致。原创插画保留文化元素而不复制原图。现API没有图书/视频首页聚合、个人学习进度、关注内容流/推荐：使用真实知识/社区/收藏/历史，未补新业务。卡片当前3条且有英文标题，来自开发库历史测试数据；不会补第四张假数据。社区保留原2条最新预览与互动，不冒充关注流。侧栏保留原4个学习分类；底部保留原贡献与未开放说明，因此页面较参考更长。通知等未实现能力不画假按钮。

## 下一步

用户查看首页并反馈后，只定向调整本页。确认通过并要求继续后再开始知识中心。未提交推送。
