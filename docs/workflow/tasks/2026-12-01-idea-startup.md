# IDEA三端启动与网址访问排查

## 事实与原因

- 用户反馈IDEA启动三端失败且网页打不开。已核对真实监听、项目配置、脚本与IDEA窗口：没有已保存的项目RunManager/.run配置，IDEA当前使用底部PowerShell终端，顶部为Current File。
- 当前环境可复现`dev.ps1 start`直接失败：原脚本见runtime/dev-services.json便抛Project services are already recorded，即使三端健康也报失败；RED保留于runtime/idea-startup-fix/start-red.log。
- Java实际使用8085，但此前只在命令参数中指定；默认8084仍由Docker/WSL监听并返回Empty reply。未把该端口当Java、未停止Docker/WSL。
- IDEA窗口仍显示MySQL MEMORY 2038旧错误。当前重新执行python scripts/dev_mysql.py start成功，root TCP SELECT 1成功，实际项目隔离库53793监听；该旧错误本次未复现，不能据截图宣称数据库损坏或共享内存问题已永久修复。未清库、换库、改账户或修改dev_mysql.py。
- HTTP验证：127.0.0.1:5177与localhost:5177均200，Java8085 readiness200；AI8004不是网页首页，/health返回404是不存在的路由，实际内部鉴权readiness已验证UP。

## 修正

- 仅本机ignored runtime/dev-ports.json保存BackendPort8085/FrontendPort5177/AiPort8004，使IDEA/普通终端用统一入口时不再回退8084。
- Dev-Ports.ps1新增Test-DevServiceProcesses，检查三核心记录唯一、PID存在且启动时间一致。dev.ps1在已有记录时再检查配置端口确属已记录核心/子进程，前端HTTP、Java与鉴权AI健康均通过才复用；返回Already running，不重复启动、不改写记录、不结束进程。
- 复用初次误判AI未监听：Windows虚拟环境python.exe是启动父进程，真正uvicorn由已记录ai-child监听。只把启动时间匹配的已记录子进程纳入所有权集合后通过；未放宽到任意8004监听者。
- 过期/不完整记录、端口不匹配或健康失败仍明确拒绝；停止过程原PID/时间保护、启动锁和端口冲突保护不变，不做自动杀进程或换端口。
- README、08本地开发、workflow指南、MODULE_INDEX与platform模块同步入口、复用条件及独立npm不读本地profile的限制。

## 本次验证

日志均在runtime/idea-startup-fix：

- `./scripts/test-changed.ps1 -PlanOnly`：plan.log预览。本轮只改启动脚本/测试和本机端口，未重跑业务后端/前端/AI完整套件。
- `./scripts/tests/workflow.Tests.ps1`：最终workflow-final.log，54断言通过。包括缺失记录拒绝、活PID但启动时间不符拒绝、无关进程未被停止；其余既有端口/锁/配置规则通过。fake runner的预期failure不是业务测试失败。
- 使用原dev.ps1 stop后按本地profile无参数start成功，start-local-profile.log显示Ready 5177/8085/8004。原隔离MySQL和MinIO继续保留。
- 修正子进程识别后重复无参数start成功，reuse-final.log显示Already running；前后服务记录完全一致。显式BackendPort8084按预期拒绝（mismatched-port.log），全部原进程记录保持。
- `npx playwright test e2e/account-center-design.spec.ts --workers=1`：1专项通过，场景16.0秒/总18.8秒（browser.log），真实认证/页面与接口可访问，不只是TCP监听。
- IDEA窗口读取确认旧错误；尝试聚焦终端时工具检测持续用户输入，未强制抢鼠标或代输命令。启动命令在同项目PowerShell及原Python环境执行验证，不冒称已在IDEA终端手工运行成功。
- 目标脚本语法与diff检查、最终服务HTTP/鉴权AI健康及PID复用检查收尾。不提交推送。

## IDEA使用

底部Terminal，确认当前目录为项目根，然后执行`./scripts/dev.ps1 start`。看到Ready或Already running都表示本工作区已就绪；浏览器访问http://127.0.0.1:5177。需要真正重启时先stop再start。不要点Current File运行Markdown，也不要把Java/内部AI地址当门户网址。
