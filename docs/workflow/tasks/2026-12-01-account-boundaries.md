# 公开主页与私人个人中心职责调整（D32）

## 授权、基线与范围

- 用户十五条要求为最终范围：统一公开主页、个人中心私人化、五项头像菜单、后端隐私边界、同步之前页面设计文档。覆盖实施中的D31仪表盘方向；不改变全站视觉或无关模块。
- main/c7ae7079，开始前大量未提交修改全部保留；目标基线保存在runtime/account-boundaries。未提交推送。中间D31旧测试只记录在旧任务，不当本版本证据。
- 计划：../../superpowers/plans/2026-12-01-account-boundaries.md。本轮单代理，无额外外部服务、无迁移或凭据/生产数据变更。

## 最终实现与兼容

- AccountView只呈现小型本人标识、侧栏和单一业务内容。默认收藏，包含历史/发表/点赞/圈子/资格/资料/安全/隐私；无大名片、公开流、社交统计、数量快捷卡和学习仪表盘。
- AccountContent只读取/me私人列表，保留原搜索/分页/状态过滤/收藏点赞撤销/历史清理/稿件管理。收到的赞仍可从本人公开页或我的发表进入；不是删掉原功能。
- PublicProfileView保持本人/他人同组件；本人编辑和管理分别指向profile/publications，他人关注/取消关注与私信占位不变。公开关系列表继续RelationshipList，个人中心不再复制。
- /account/settings兼容重定向profile；旧section=home转本人公开页，following/followers转本人公开关系页并保留有效q/page；旧资格hash转qualification。默认解析改bookmarks。原五标签旧home移出，四私人分类保留tab/panel和方向键/Home/End。
- AccountSettingsView以embedded复用头像/资料，新增onBeforeRouteUpdate拦截未保存query切换，原离页提示和API保持。资格复用ContributionQualification与/applications；AccountCircles复用joinedOnly并保护旧主体响应；AccountPreferences不伪造改密/隐私写接口。
- 头像固定我的主页/个人中心/个人知识库/学习与测验/退出五项；同日按用户精修删除前两项职责辅助说明，保留图标和名称；保留原收起/键盘/退出保护。后两项是独立requiresAuth占位路由，明确未开放，不宣称已完成业务。
- 中间AccountShortcuts.vue及其测试为此前本轮新建的未交付重复仪表盘组件，已移出；原四私人列表均保留。没有删除已有业务。

## 后端边界检查及收紧

- PersonalCenterController私人列表与PATCH /me通过Principal取主体；稿件详情由服务校验owner。公开发表取有效正式指针，草稿/审核最新版本不覆盖公开版本。joinedOnly在服务端以actor成员关系过滤。
- 发现旧/users/{本人}/profile会返回ADMIN/REVIEWER内部角色。先改断言复现RED（旧返回LEARNER/REVIEWER/ADMIN），再增加PersonalCenterService.publicSummary，由公开Controller调用；即使本人访问也仅公开角色。/me/profile-summary仍保留完整角色，权限/实际授权/认证/CSRF/状态机不变。
- 前端公开身份过滤只是呈现防御，不能替代服务端；Java测试与新JAR实际管理员请求都确认公开角色被限制，私人角色保留。无接口路径/DTO字段或迁移变化，仅收窄公开roles的自访问旧行为，contracts已同步。

## 验证记录

全部日志位于runtime/account-boundaries，以下数字分别对应所列命令/版本。

| 命令/日志 | 结果与边界 |
|---|---|
| `./scripts/test-changed.ps1 -PlanOnly` / plan-before.log | 已预览；工作区含前轮身份/社区/迁移等未提交改动，保守计划不等于本轮全仓重跑。本次共享路由/菜单完整前端，后端聚焦公开身份与私人归属回归 |
| `npm --prefix frontend test -- src/modules/account/AccountView.test.ts --maxWorkers=1` / red.log | 3项全部RED，复现旧默认home/重复仪表盘/关系未迁移 |
| 定向5文件 / targeted.log | 19项通过、9.47秒。其后追加圈子及公开角色测试，最终由下方完整套件验证 |
| `npm --prefix frontend test -- --maxWorkers=1` / frontend-all.log | 中间60文件266项通过、139.57秒；不当最终新增圈子/公开角色测试结果 |
| 同上 / frontend-final.log | 最终61文件269项全部通过，233.97秒；包含圈子归属/失败/旧账号响应，公开身份、菜单/退出、路由与私有列表回归 |
| `./scripts/test-backend.ps1 -TestPattern PersonalCenterIntegrationTest` / backend.log | 收紧公开角色之前26项通过，不能作为修正后的结果 |
| 同脚本指定`PersonalCenterIntegrationTest#summaryAndPublicProfileProtectPrivateFields` / public-role-red.log | 1项按预期失败：本人公开roles仍有ADMIN/REVIEWER，52.086秒；不是编译或环境失败 |
| 同脚本完整PersonalCenterIntegrationTest / backend-final.log | 修改后26项全部通过，测试66.53秒/Maven1:54；覆盖私有/公开资料、稿件归属、公开/待审版本、关系和来源可见性 |
| `npm --prefix frontend run build` / build.log、build-fixed.log、build-final.log | 初次发现已归一化section不可能为home的冗余比较导致TS2367，删除死分支后通过。最终vue-tsc/Vite通过，Vite23.38秒 |
| `npx playwright test e2e/account-center-design.spec.ts` / browser.log | 真实发表状态下拉存在，但隐式label精确定位超时；增加明确aria-label，未改变过滤逻辑或增加等待时间 |
| 同上 / browser-fixed.log | 私人/公开职责专项1项通过（17.6秒/总25.2秒）；当时服务尚未更新，新公开角色规则不以该轮宣称生效 |
| `npx playwright test e2e/account-center-design.spec.ts e2e/public-profile-design.spec.ts --workers=1` / browser-final.log | 新JAR恢复后2项通过（17.5/10.7秒，总38.1秒）。实际管理员/me有ADMIN，公开profile无ADMIN/REVIEWER；匿名5私人接口401，他人3私人路径/1稿件详情404；默认/全部私人栏目/旧URL/未保存拦截/菜单/公开往返通过 |

最终browser-auth-final.log：2项全部通过，私人19.3秒、公开7.9秒、总33.8秒；进一步复验个人资料/知识库/学习三条页面匿名跳登录，browser-summary.json确认adminRoleBoundaryChecked=true、5个私人接口匿名401、4项他人私有路径/稿件404、3页匿名重定向，pageerror为空。此为最后浏览器版本证据。

## 运行环境与视觉

- 通过既有dev.ps1停止本项目进程后Maven `-B -f backend/pom.xml -DskipTests package`打包成功（23.254秒），不冒充再次运行测试；dev.ps1恢复5177/8085/8004，未改变原Docker/WSL8084或网络模式。新角色规则已由真实管理员请求确认。
- private-desktop.png、private-mobile.png、menu-mobile.png已目视检查；1440/1280/1024/768/390/320无整页溢出。公开页专项继续验证7种宽度、关注/私信边界、视频占位/刷新、内容分页，公开视觉保持。
- 浏览器只读取现有手测账号数据，编辑只是未保存后丢弃，没有提交资料、修改关注、收藏、稿件或圈子。测试凭据仅从runtime读取，不输出。

## 文档、审查及限制

- PRODUCT/DESIGN/D32/契约/account/identity/platform/MODULE_INDEX同步；公开页完整草案及其私信/视频/响应式任务追加D32索引，旧home标签和两项头像菜单历史任务标记失效边界。D31中间计划/任务明确已被替代，不篡改旧日期或把旧结果算成本次。
- 原浏览器个人中心、主页、关系、头像菜单脚本按新入口适配，保留原头像/互动/文章操作场景；本次只执行两个直接相关只读专项，没有声称全业务E2E通过。
- 未重跑全部后端/AI/空库迁移；身份/会话/权限写规则、依赖与迁移没有本轮变化。剩余能力：改密、可调整隐私开关、个人知识库与学习业务、私信/视频服务均未实现且明确标注。
- 交付前审查本轮目标diff与新增文件、链接和差异检查，不覆盖开始前其他修改；未提交推送。

同日菜单辅助文案精修：仅删除公开展示/私人管理文字与闲置CSS，test-changed预览menu-label-plan.log；AccountMenu原4项回归通过（2.86秒，menu-label-tests.log），定向差异检查通过。无路由/API/权限或交互变化，未重复构建/全套测试。
