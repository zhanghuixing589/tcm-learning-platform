# 头像菜单与重复入口精简

后续规则（2026-12-01，D32）：头像菜单现为我的主页、个人中心、个人知识库、学习与测验、退出五项；原两项菜单为历史约定。键盘/退出保护保持，新验收见[职责调整](2026-12-01-account-boundaries.md)。

用户明确要求删除公开主页侧栏人物关系、底部账户设置，并将导航个人中心改为头像下拉，仅含个人中心和退出登录。本人侧栏重复关注/粉丝链接一并精简，保留名片统计、编辑资料与公开主页入口。

## 实现与边界

- app/AccountMenu.vue复用现有UserAvatar、profile-summary和session.logout；个人头像失败回退昵称首字，换账号或卸载后丢弃旧头像回写。只读头像请求按账号/页面变化和打开菜单更新，不为关系筛选的query变化重复请求。
- PortalLayout移除原头像加文字链接；头像置于折叠导航外，手机保持可见，打开时收起工作空间/移动导航。Tab使用原生链接/按钮，Escape返回头像焦点，外部点击/焦点移出到其他元素/路由变化收起。
- 退出失败不清会话、菜单内保留错误和重试；禁用按钮触发的无目标失焦不关闭菜单。退出清会话导致组件卸载后，仍完成登录页跳转。
- 未改变后端、API/DTO、认证/store/client、权限、迁移、依赖或配置，不修改既有账号、不提交推送。DESIGN与模块入口同步。

## 验证

先用test-changed -PlanOnly预览；由于工作区包含上一轮未提交后端/契约，保守计划仍覆盖全部层。runtime/avatar-menu-reuse.json核对上一轮后端改动源码哈希一致，认证传递依赖、配置、锁和迁移无本轮修改，复用刚完成的后端216项及AI62通过/10跳过；本轮以test-module -Module all -Layer frontend运行完整前端并补浏览器链路。

初次AccountMenu组件缺失测试RED（avatar-menu-red.log），实现后两项通过（avatar-menu-green.log）；后续增加换号头像与会话清除卸载场景。完整前端首轮44文件205项及构建通过（runtime/workflow/20261127-152550-137-96dd8c4b）。

浏览器首轮avatar-menu-browser.log：原关系链通过，菜单验收失败。退出按钮禁用引发focusout且relatedTarget为空，菜单提前收起，失败提示不可见；avatar-menu-focus-red.log复现后修正，focus-green三项通过。第二轮avatar-menu-browser-final.log已到真实退出，因菜单随session.user清空卸载，alive保护阻止显式登录跳转；avatar-menu-logout-red.log新增条件父组件复现（1失败/3通过），修正成功分支。以上失败均保留，未原样重试。

末次默认并行回归runtime/workflow/20261127-153031-945-eab6515b中44文件206项，204通过、ApplicationsView两项触发原5000ms超时；其源码/测试、shared/store/client及依赖配置本轮diff为空。其他并行任务结束后单独执行ApplicationsView与AccountMenu，10项通过（runtime/avatar-menu-targeted-final.log，5.89s），两项原超时用例约365/406ms；未改业务、断言或超时。最终以maxWorkers=2运行完整44文件206项全部通过（avatar-menu-low-concurrency-final.log，87.63s）；未永久改变默认并发配置。低并发下通过符合负载相关超时表现，未另做系统性能诊断。

最终npm run build（vue-tsc/Vite）通过，runtime/avatar-menu-build-verified.log，Vite55.12s。代码/调用者已自审，无未处理的本次范围问题，git diff --check通过；前端热更新已生效，无服务重启。最终源码哈希、dist与健康证据见runtime/avatar-menu-final.json。

最终菜单浏览器runtime/avatar-menu-browser-verified.log通过（36.4s），验证真实头像、桌面/390px、Tab/Escape/外部点击/换页、打开头像收起手机导航、删除重复区域、退出失败保持与真实退出/受保护页重定向，pageerror=0。此前人物关系链avatar-menu-browser.log通过，复用其本轮结果。截图runtime/avatar-menu-browser/已目视检查。仅用新增avatar_menu前缀合成账号，注入503只验证UI错误，不声称真实服务发生该故障。
