# 我的主页并入个人中心标签

后续规则（2026-12-01，D32）：/account改为默认私人收藏；旧section=home转本人统一公开页。本历史home标签方案已失效，下方旧结果保留，新验收见[职责调整](2026-12-01-account-boundaries.md)。

用户要求把侧栏“我的个人主页”与收藏等入口放到同一组，并默认显示主页。本轮将“我的主页”置于收藏/历史/发表/点赞之前，默认/account读取既有公开发表接口；我的发表继续管理草稿/审核状态，私人记录保持原接口。侧栏删除我的个人主页块，主页标签内保留查看公开主页入口。

实现入口：personalCenter.ts的home分组与默认解析，AccountContent.vue的同组标签、公开列表与只读详情，AccountView.vue删除重复侧栏。未新增接口、迁移、权限或关注内容流。已有section=bookmarks等URL继续有效。

验证顺序：先用test-changed -PlanOnly预览；personalCenter.test.ts与AccountContent.test.ts先复现旧默认收藏/没有主页标签，再实现默认主页、私人标签保留与旧响应隔离。按实际调用者补齐原有个人中心E2E的显式收藏入口，并在真实账号上核验默认主页、公开/私有列表分离、URL返回/刷新和手机标签滚动。

## 验证记录

- runtime/profile-home-red.log：两文件6项中3失败/3通过，确认旧默认bookmarks与缺少home标签/公开请求；实现后完整前端runtime/profile-home-frontend.log，45文件208项全部通过（maxWorkers=1，110.55s）。
- runtime/profile-home-build.log：vue-tsc/Vite通过，最终Vite14.65s。运行时空闲内存快照约450MiB，因此前端、构建与浏览器串行，未调整测试断言或超时。
- test-changed保守计划见runtime/profile-home-plan-before.json；工作区仍含上一轮已验证后端/契约，核对其源码哈希未变，复用此前216项基线而不重复执行24分钟后端回归。既有认证、client/store、依赖、迁移和配置无本轮修改，范围依据见runtime/profile-home-validation-scope.json。
- 浏览器首轮runtime/profile-home-browser.log：4通过、2失败。旧收藏脚本从资源详情返回/account后直接找取消收藏，新默认应先选择收藏；新主页脚本误用收藏的固定排序，公开发表沿既有发布时间/ID倒序，已核对SQL和截图。只修正测试选择/顺序预期并补截图前加载等待，不改变业务排序；两项定向复验profile-home-browser-final.log全部通过（23.0s），未把多次命令混称一次六项全部通过。

## 交付

真实账号覆盖无公开内容/24条公开内容、20+4分页、收藏24条与主页0条隔离、草稿不出现在主页、返回与刷新、键盘切换、查看公开主页及390/768px无整页横向溢出，pageerror=0；仅新增合成账号。runtime/profile-home-browser桌面/手机截图已目视核对。代码、公开/私有调用者、旧响应和默认URL兼容已自审，无未处理的本次范围问题，git diff --check通过。当前/account热更新生效，无服务重启；源码/产物及健康见runtime/profile-home-final.json。

保护上一轮全部未提交改动，不提交或推送；根开发状态已更新。
