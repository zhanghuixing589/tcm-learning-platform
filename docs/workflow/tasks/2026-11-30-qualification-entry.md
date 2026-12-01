# 贡献资格入口与页面归属 / 2026-11-30

状态：本轮调整、测试与浏览器验证完成，待用户查看。main/c7ae7079，前轮未提交修改全部保留，未提交推送。

## 需求与方案

按D21与PRODUCT：知识中心查知识、科普中心读书看视频、社区交流、个人中心处理个人事务、工作空间承担业务操作。本轮只做贡献资格入口及相关布局；不重构下一模块，不新增后端能力，不改变审批/权限规则。

- HomeView移除整个底部共建区域及其状态分支；PortalLayout移除Footer共建链接和工作空间个人资格菜单项。Footer保留品牌和平台说明、补齐左右留白。
- 社区浏览页原“成为内容贡献者”长期入口同样移除；有文章贡献权限的入口前往工作空间。原发起讨论及其权限判断保留。
- AccountView复用个人侧栏，以ContributionQualification显示身份与权限；个人/applications路由保持，增加个人中心返回路径与当前资格状态。申请说明、提交、分页、详情弹窗、审核意见、进度和重新申请保持。
- 我的发表中新内容入口前往/contribute，工作台新增链接到原/account/articles/new；已有稿件管理和编辑路由保持。未获资格者主动进入工作台时，提示回/account#identity-permissions申请，支持锚点滚动。
- 管理审核继续/admin/applications；没有与本人/applications混合。AdminLayout、AdminApplicationsView与所有后端文件本轮未修改。

## 真实状态与边界

qualificationState.ts仅负责显示，不作为授权判断。当前/me角色持有CONTRIBUTOR优先显示已获得资格；否则最新本人申请PENDING为审核中、REJECTED为审核未通过、APPROVED且当前角色已无CONTRIBUTOR为资格已撤销；没有记录或已撤回可申请。当前已获得资格优先于旧拒绝记录，按钮业务能力继续检查原permission。

卡片并行读取/me与本人最新申请，显式loading/error/retry，序号+actor校验丢弃换号/卸载旧响应。角色和申请读取失败不冒充“未申请”。ApplicationsView在记录翻页时单独读取最新申请，避免第二页旧审批覆盖当前状态或开放重复申请；失败时禁用提交，保留填写内容。后台原申请/自审/授权规则不变。

现有接口不返回完整角色授权/撤销审计历史：如果用户只有直接授权且无获批申请，角色撤销后无法区分从未获批，不凭空显示撤销。当前显示所需的常规申请获批后撤销场景已真实验证；不为补该历史状态扩展后端契约。

## 验证选择与自动测试

- 先预览scripts/test-changed.ps1 -PlanOnly，runtime/qualification-entry-plan.log。工作区包含前轮后端/契约修改，脚本保守选择全层；本轮只改前端页面、导航、显示状态与文档，未改router/access、session/client、权限检查、后端、依赖和迁移，因此选择完整前端+真实浏览器业务及API权限烟测，不重跑前轮所有后端/AI。
- RED runtime/qualification-entry-red.log：新组件/映射缺失与首页仍有CTA导致预期失败；补实现后qualification-entry-green.log四文件21项通过。后增分页、重新申请与菜单回归。
- runtime/qualification-entry-frontend.log：49文件226项全部通过，maxWorkers=1，96.59秒；首次类型/Vite构建通过。该结果发生在最后社区浏览CTA清理之前，不宣称最终50文件整套同命令重跑。
- 社区CTA回归先RED：qualification-entry-community-red.log两项失败；移除常驻申请、文章入口转工作空间后，最终qualification-entry-final-tests.log六文件26项通过（9.66秒），涵盖首页、全局菜单/Footer、社区两态、五类资格、申请详情/翻页/重新申请、管理端原自审与弹窗错误回归，以及换号隔离和失败状态。
- 最终npm run build：qualification-entry-final-build.log，vue-tsc/Vite通过（13.59秒）。git diff --check通过。新增account/app/community测试沿既有策略自动覆盖，无需Test-Policy特例。
- personal-center.spec.ts同步“发表内容→工作空间→写科普文章”的新入口链，原保存与提交逻辑断言保留。本轮未运行完整Playwright E2E；该入口链通过真实内置浏览器到原编辑器验证，不冒充脚本整套通过。

## 真实浏览器与API

创建本次独立qentry_合成账号，仅对该新账号进行申请与管理员API操作，不修改既有用户或历史申请。管理凭据与token未输出或写入交付文档。

1. 个人中心初始显示申请资格，进入原申请页，提交申请143后显示审核中，详情保留完整申请编号、本人、说明和待处理进度；返回个人中心同步审核中。
2. 经原管理API拒绝143，个人中心刷新显示审核未通过及处理意见；进入原页重新申请144，143与144均保留。
3. 经原管理API通过144，刷新显示已获得资格且表单阻止重复申请；个人中心进入工作空间，添加来源/知识草稿/批量导入保留，写科普文章能打开原Markdown编辑器，未创建业务稿件。
4. 经原管理角色API仅撤销新账号贡献角色，个人中心及申请页显示资格已撤销，可重新申请。主动访问贡献工作台没有提交按钮，保留回个人中心申请引导。测试后通过原API恢复该新账号贡献角色。
5. 普通贡献者GET /me=200、本人申请列表=200，GET /admin/role-applications=403；本人记录顺序APPROVED、REJECTED。证据runtime/qualification-entry/api-checks.json，不输出token。
6. 最终社区DOM个人/applications链接0，发起讨论保留，文章业务入口指向工作空间。首页.home-contribute不存在，个人/applications链接0，Footer只有品牌链接。管理员菜单/路由在单元回归保持，无权限提升。
7. 1440和390宽度页面无横向溢出（scrollWidth分别1425和375）；手机申请流程单列、详情/状态/表单/意见可读，Footer没有悬空按钮或残留空卡片。error日志为空。已检查首页底部留白和分割线，未采用构建替代视觉验收。

## 截图与审查

runtime/qualification-entry/account-final.jpg、account-mobile.jpg、applications-mobile.jpg、home-final.jpg与account-{pending,rejected,granted,revoked}.jpg、application-details.jpg。最终个人中心和手机申请页已目视检查；部分中间viewport截图处于滚动位置，最终account-final为scrollY=0的完整截图。

差异审查覆盖本轮新增文件和直接调用者：无后端/数据库/契约删除；申请/业务/审核三个归属分离；真实角色优先级、最新状态与分页、加载失败不误导、旧账号响应隔离、既有权限和编辑路由保持。未发现本轮未处理的可操作问题。残余边界是无审计历史时不能精确标记直接授权撤销，以及未重跑后端/AI/全业务E2E；不声称这些通过。

## 下一步

入口http://127.0.0.1:5177/account。等用户查看布局与入口后，只做反馈范围内调整；本轮不自动进入知识中心或科普中心重构。
