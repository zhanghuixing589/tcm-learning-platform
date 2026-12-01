# 头像同步与公开主页留白（2026-12-01）

## 需求与根因

用户截图：上传头像后全局正确，私人侧栏仍为初始字头像；公开主页资料区过大。AccountView原仅传nickname未传url；编辑上传只有局部状态，AccountMenu独立取元数据，稳定头像URL不能仅靠重复赋同一字符串更新。

## 实现与边界

新增account/avatarState.ts，去重并发元数据请求；AccountView与AccountMenu共享url/revision，AccountSettingsView上传成功更新共享状态与局部预览。版本key重新创建UserAvatar，使相同地址再次取图；latestRequest与actor校验丢弃旧请求/旧账号上传结果，退出/换号清空。沿用/me/profile-summary与头像上传，不改session、后端缓存或授权。

公开页本页CSS封面144→88px、头像72px、昵称24px、统计同行、本人操作横排；240px作者栏合并信息和原入口。手机封面72px/头像56px、按钮独占行，三项统计等宽；空态最小高220px。未删除发表/关系/本人管理入口，视频和私信保持原待开放约定。未改其他模块视觉、后端/API/权限/迁移/依赖。

## 验证

先执行scripts/test-changed.ps1 -PlanOnly，见runtime/avatar-profile-polish/plan.log；account/app共享消费者采用完整前端覆盖，安全边界未变，无需重复后端/AI。

- 初始RED为新增store文件尚不存在导致加载失败，不声称3条行为断言失败；red.log留存。
- 定向4文件17项通过，targeted.log；含菜单/私人页/公开页及store3项，覆盖并发复用、同URL更新、旧元数据和换号隔离。
- npm --prefix frontend test -- --run：62文件272项通过，265.75秒，frontend-all.log。
- 最终CSS后npm --prefix frontend run build：vue-tsc与Vite通过，Vite25.71秒，build-final.log。
- frontend目录npx playwright test e2e/avatar-sync.spec.ts e2e/public-profile-design.spec.ts --workers=1：2项通过，55.7秒，browser-final.log。前者新建独立合成账号，连续上传两张纯色PNG，以canvas像素确认顶部/侧栏/预览立即同步，切栏目/刷新/公开页保持；后者验证他人页真实筛选、关系、私信按钮边界及私人往返。未修改既有账号头像。
- avatar-summary.json：桌面资料区223.984375px，1440/1024/768/390/320无整页横向溢出；他人页另覆盖360/450，pageerror为空。own-desktop.png/own-mobile.png目视复核，最终截图在CSS调整后重生成。

夹具最初注册400：合成密码超过现有10–12位限制。首次仅缩短用户名未解决；检查PasswordPolicy后换成符合规则的夹具密码，未改接口或密码规则。browser.log、avatar-browser-fixed.log保留失败历史；avatar-browser-valid-fixture.log为首次有效夹具通过，不将失败运行冒称通过。

## 自审与交接

按code-review检查共享消费者、同URL重取、错误回退、旧回写、换号和本人/他人/手机操作区，未发现需阻断问题。store仅呈现信息，不承担授权；元数据失败保留当前本人头像或字头像回退，图片仍走原UserAvatar安全/失败逻辑。

本地服务5177/8085/8004；未执行全业务E2E/后端/AI。相关文档、索引与DEVELOPMENT_STATE同步，测试选择规则无需新增例外。未提交推送，保留全部先前修改。
