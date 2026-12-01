# 用户管理查询与本人角色显示

用户要求修正管理员名片仍标学习者，并为用户管理增加搜索/筛选。本轮本人名片从服务端本人资料读取当前真实角色，有其他角色时隐藏基础学习者标签；他人读取公开资料不扩大后台角色公开范围。用户管理按用户名/昵称包含搜索，按实际授予角色和账号状态组合筛选，服务端列表/count共享条件及只读快照，保留既有分页、权限与修改本人限制。

契约：GET /admin/users 保留page/pageSize，新增可选q（最多100字、trim、SQL通配符字面匹配）、role（ALL/LEARNER/CONTRIBUTOR/REVIEWER/ADMIN）、status（ALL/ACTIVE/DISABLED）；默认ALL兼容旧请求。角色按实际授权关系匹配，LEARNER仍为基础角色；界面不重复展示基础标签不等于撤销其授权。无新表/迁移/权限，返回UserView及UTC时间/字符串ID不变。无效参数400、未登录401、无权403。

实现顺序：补后端真实SQL/权限/总数测试和前端角色/查询/旧响应测试，先RED再实现；完整增量计划预览后执行身份变更的必要全层回归，最后合成账号浏览器验收与本次差异审查。账号筛选后保存角色/状态沿现条件重载，空尾页回有效页；换号/卸载丢弃旧回写。保护前轮未提交改动，不提交推送。

## 2026-11-30恢复核对

根状态漏记了本任务，代码和契约已实现但尚未完成部署与交付。上次RED/GREEN日志user-search-backend-{red,green}.log、user-search-frontend-{red,green}.log保留：后端新增查询旧实现总数730而预期4，前端缺少筛选/误显示学习者；实现后后端2项和前端15项专项通过。

上次完整后端runtime/workflow/20261127-160610-827-5390fca2/result.json为failed，217项中197通过、18失败/2错误；所有失败属于SourceReadingIntegrationTest/SourceWorkflowIntegrationTest/SourceObjectStoreTest，证据是MinIO 127.0.0.1:19000连接失败及上传503。本次MinIO已经healthy，不重建或清理数据；预览user-search-resume-plan-20261130.json后补验失败3类及身份/个人中心安全类，记录user-search-backend-recheck-20261130.log，未原样重跑33分钟整套。未改迁移、测试依赖或配置，历史纯迁移结果作为当次证据保留，不冒充本次整套重新通过。

本次完整前端使用maxWorkers=1并后接vue-tsc/Vite，日志user-search-frontend-full-20261130.log及user-search-build-20261130.log；新后端从当前已编译类打包，经dev.ps1更新应用，日志user-search-package-20261130.log/user-search-start-20261130.log。浏览器只用新建uf_前缀合成账号，数据库fixture严格校验目录及新账号标识，不改写既有账号。

## 2026-11-30交付与验证结果

- 后端定向补验67项全部通过，零失败/零跳过（user-search-backend-recheck-20261130.log，3分49秒），覆盖此前全部失败类及身份/个人中心；不称上次217项失败命令通过，也不称本次重新跑了纯迁移组。
- 前端完整46文件211项通过（user-search-frontend-full-20261130.log，单worker309.84s）；vue-tsc/Vite通过（user-search-build-20261130.log，Vite29.63s）。AI runtime/workflow/20261130-091409-519-e4cfa10c为selected-checks-passed，62通过/10既有条件跳过。
- 浏览器首轮user-search-browser-20261130.log在注册fixture时400，确认旧脚本密码长度超过既有10–12位规则。只改测试密码为合规值；user-search-browser-recheck-20261130.log真实流程通过（36.1s）。首张桌面截图角色标签处于过渡帧，补角色文本/可见等待并仅在截图时禁用动画，user-search-browser-final-20261130.log再次通过（11.7s，命令14.0s），截图已目视核对，无业务代码变动。
- 覆盖：25条服务端分页、角色/状态/关键词组合、通配符字面搜索、恢复账号后保留筛选、保存角色后保留查询、本人从学习者变为平台管理员且不重复基础标签、他人读取仍隐藏后台角色、普通用户403/游客401、重置和390px无整页横向溢出，pageerror=0。
- 自审：只读事务与共享USER_WHERE保证列表/count查询一致，多角色EXISTS不重复用户；权限与禁止修改本人不变，LEARNER仍实际授权；本人角色从数据库刷新而不依赖旧会话缓存，公开身份范围不扩大；换号/卸载/旧请求不会覆盖新页面，写入后空尾页回有效页。无未处理的本次范围问题，git diff --check通过。

MODULE_INDEX、契约、模块文档、DESIGN和根状态已同步，既有测试策略包含新测试路径，无迁移/新权限/依赖变化。新JAR及开发服务已更新，/admin/users和/account可刷新查看。最终源码/产物哈希、健康及证据索引见runtime/user-search-final-20261130.json。未提交推送。
