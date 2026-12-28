# 私人个人中心排版与恢复验收

基线 main 2d74593f，沿用 D32 私人管理和公开展示边界。按截图解决左栏过长、正文过短。保留用户另行修改的 README、docs/01–05、08 和 Java 注释。

## 实现

- AccountView.vue、account-center.css 按内容、社区、账号与学习分组。短屏桌面四个分类变为两列，手机同排，次要入口可展开。桌面正文至少与导航等高，长内容自然增长。
- AccountContent.vue 空收藏提供 /knowledge 入口。搜索空结果仍能清除筛选。AccountView.test.ts 和 frontend/e2e/account-center-design.spec.ts 校验归组、权限、页面高度、分类溢出和手机导航。设计记录在 DESIGN.md 的私人个人中心排版章节。
- 恢复时发现 PersonalCenterController.relationships 的分页参数被行内注释拆成 p 和 age。只将其合回 page，保留注释。当前五个改动 Java 文件去掉注释和空白后的词元与 HEAD 一致。未改接口、数据库或权限。

## 验收与边界

1. 12 月 24 日运行 scripts/test-changed.ps1 -PlanOnly，前端 npm.cmd test -- --maxWorkers=4，86 文件 424 项通过（runtime/center-all.log），最终 npm.cmd run build 通过（runtime/center-final-build.log）。布局独立用例 playwright test account-center-design.spec.ts -g "compact account" --trace=off 通过，模拟空收藏数据。常用库没有帖子，原跨账号用例缺少他人帖子，首次失败见 runtime/center-browser.log。
2. 12 月 25 日脚本 ai-service/.venv/Scripts/python.exe scripts/qa_isolation.py --test-pattern PersonalCenterIntegrationTest 遇到 UnicodeDecodeError，未完成后端集成测试。独立实例 runtime/centerqa-1225 使用 dev_mysql.py start，独立后端与 Vite preview，python seed.py 创建两个临时账号和一条他人帖子，仅写入临时实例。临时 frontend 下 node check.mjs 运行与项目哈希一致的 playwright test account-center-design.spec.ts --trace=off。两项均通过，证据为 runtime/centerqa-1225/browser.log 和 runtime/centerqa-1225/runtime/account-boundaries/browser-summary.json。1440、1280、1024、768、390、320 像素均无横向溢出，5 项匿名请求、4 项他人私人资源拒绝访问，管理员公开角色边界通过。该项使用当时的后端 JAR。临时进程已不在运行，node_modules 连接已移除，临时实例文件和日志保留于忽略目录。
3. 12 月 28 日恢复核对，前端代码无新变化，复用上述证据。scripts/test-changed.ps1 -PlanOnly 因工作区另有后端公共文件变化列出全栈。本次针对注释导致的语法问题，在 backend 下执行 mvn.cmd -B -DskipTests compile，242 个源文件编译通过（runtime/center-resume-compile.log）。未重跑全栈、未做真机验收。下一步按个人中心实际使用反馈微调，若再使用通用 QA 脚本，需先排查指纹读取编码。
4. 12 月 28 日用 scripts/dev.ps1 恢复原开发服务。5177 实站复测 playwright test account-center-design.spec.ts -g "compact account" --trace=off 通过，见 runtime/center-resume-layout.log。
