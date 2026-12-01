# 个人主页与人物关系交付记录

## 范围与实现

用户确认先完善人物关系，关注内容流后续再做；其他登录用户可查看公开主页的关注/粉丝列表，私人收藏、历史、点赞继续仅本人可读。设计见docs/superpowers/specs/2026-11-27-personal-relationships-design.md，决策D19。

- PersonalCenterController增加GET /users/{userId}/{following|followers}，Service分离访问者与列表归属；旧/me接口、关注写入、自关注限制、幂等与行锁顺序兼容，无迁移。
- FollowButton统一关注/回关/已关注/互相关注、自身行、错误及操作版本保护；RelationshipList共用搜索/分页/空状态、回退有效页、列表与统计刷新和换号/换主页的旧响应隔离。
- 本人页默认收藏，公开页默认正式发表并支持搜索；紧凑白色资料区保留全站配色，压缩未开放预告，社区作者头像补齐主页入口。
- contracts、MODULE_INDEX、模块文档、DESIGN与DECISIONS同步；新前端测试位于account目录，既有通配规则覆盖，无Test-Policy调整。

## 验证证据

- 后端专项RED：runtime/relationships-backend-red.log，新增测试预期200实际404。GREEN：runtime/relationships-backend-green.log，1项通过，覆盖第三人相对关系、原接口兼容、搜索/分页/登录/失效目标和私有路径未开放。
- 前端专项RED：runtime/relationships-frontend-red.log，新组件缺失。GREEN：runtime/relationships-frontend-green.log，4项通过；后续再增加错误重试、公开统计链接两项，最终结果按完整回归记录。
- 初次独立构建runtime/relationships-build-initial.log通过；该结果不覆盖后续清理及修正，最终构建结果单独核对。
- 初次测试文件生成的相对路径错误、一次PowerShell管道编码错误没有生成文件，不计验证通过；后续统一用明确工作目录/绝对路径patch及UTF8修正。后端完整回归的迁移日志含预期负例，不能仅按ERROR行判断整体失败；逐库创建耗时期间线程/数据库状态确认仍在执行，未重复启动同一套测试。
- 完整回归runtime/workflow/20261127-145255-115-f902d8ca/result.json为selected-checks-passed：后端216项零失败/零跳过、前端43文件202项通过，vue-tsc/Vite通过（最终Vite构建15.95s）。最终契约扩大计划runtime/relationships-plan-final.json的AI层单独补验runtime/workflow/20261127-145608-643-53a27e98，62通过、10既有条件跳过。未将跳过算通过，也未将分开的命令称为一次全层执行。
- 新JAR由当前已编译后端类通过jar:jar与spring-boot:repackage打包，runtime/relationships-package.log通过；dev.ps1安全停止并恢复应用，runtime/relationships-start.log就绪5177/8084/8004。数据库及MinIO未停止。
- 浏览器首轮runtime/relationships-browser.log：6项中4通过、2失败。旧文章脚本的标题/正文定位与保存状态未跟随既有编辑器更新；新关系脚本的登录多传nickname，被400拒绝。按实际DOM与契约修正脚本，未修改业务以迎合测试；runtime/relationships-browser-recheck.log两项定向复验通过（32.4s）。最终手机导航靠左的CSS调整后，关系专项另以runtime/relationships-browser-final.log复验。
- 仅使用新增合成账号，覆盖第三人视角、回关/互关/取消、自己无关注按钮、搜索清除、统计同步、私有路径404、游客401与局部失败保留；390/768/1440px无页面横向溢出，pageerror=0。截图runtime/relationships-browser/和runtime/screenshots/personal-center-desktop.png已目视检查。注入失败仅验证UI错误，不声称真实服务出现该故障。
- 最终关系专项runtime/relationships-browser-final.log：1项通过（1.8m），覆盖最后手机导航CSS；首轮通过的另外四项及文章定向复验结果保留，不把多次命令合称一次六项全通过。

## 审查与边界

后端归属与公开字段、旧接口兼容、分页/昵称转义、前端操作回写及共享组件调用者已自审，无未处理的本次范围问题；完整回归、必要浏览器链路及截图验收完成，git diff --check通过。关系查询保留既有逐行查询方式，不宣称消除N+1；本轮未做关注内容流、通知、私信或粉丝治理。最终服务健康、JAR及源码哈希见runtime/relationships-final.json。不提交或推送。
