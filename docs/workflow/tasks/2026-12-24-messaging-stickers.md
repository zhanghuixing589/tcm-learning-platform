
# 私信系统表情验收

## 范围与方案

在未提交的 M8 至 M11 工作区继续，未更改原迁移和开发库。V49 复用 ChatImages、dm_attachments 和 DirectMessageService.deliver。文件类型 SYSTEM 与用户 TEMP/BOUND 分开，允许平台内置资源无上传账号。表情包、表情、个人收藏分别存元数据与关联。静态 PNG 和六帧 GIF 各两张，96×96，解码验证两张动图分别包含 2 与 4 个不同画面。

- 本人收藏使用联合主键，消息只关联表情。管理员上传需独立权限，管理修改带版本。正常下架时禁止新发、转发与新增收藏，历史仅对可见成员开放。违规屏蔽对普通读取生效，独立案件证据继续保留。
- 首联只支持文字，沿用现有账号锁、拉黑、配额、事件、阅读与历史清理。表情被屏蔽时历史仍能举报。后台与用户端按私信开关控制。
- 入口和协议见 [模块](../../modules/messaging.md) 和 [契约](../../../contracts/messaging.md)。Test-Policy 现有迁移和消息规则已选择跨层全套，无需专门分支。

## 验证边界

test-changed -PlanOnly 指向全量。runtime/stickerqa 采用独立 MySQL、单行哨兵主库、QA 临时账号和独立 schema，复用原源码与前端，隔离回执仅针对哨兵主库。仅临时 MySQL 进程使用 innodb_flush_log_at_trx_commit=2，不作为断电持久性验证。未执行完整后端或项目全量 E2E，未启外部对象存储或 Redis。

- stick1.log 两项 MessagingMigrationTest 通过，含旧版本升级、空库和重入。stick3.log 五个后端测试类 66 项，64 通过，2 跳过（TCM_M11 混合负载、TCM_M3_REDIS 实例测试）。31 项私信集成含首联、恶意混用权限防护、重复发送与收藏、包下架、管理上传与排序、过期版本、他人越权、历史屏蔽和案件取证。身份 19、治理通知 6 通过。未逐一复测其他模块历史迁移类。
- stickfront.log 86 文件 422 项通过，之后补充用例与调整入口，stickv.log 消息、导航和访问专项 55 项通过。stickbuild2.log 生产构建通过，新增测试后 vue-tsc --noEmit 通过。stickai.log 171 通过、12 跳过。
- stick2.log 浏览器完成收藏、发送、保留草稿、对方实时接收。后续 M5 个人主页分享选择收件人超时，未记录 HTTP 错误。补充等待主页与发布列表请求完成，并对分享候选接口增加显式断言，未修改站内分享业务规则。

- stick4.log 通过个人主页分享，不能据此认定首次超时根因。后续浏览器用例在退出前累计检查时发现一次 /read 400。原脚本未记录该请求触发阶段。代码检查发现延迟 120ms 的可见队列可能包含已经撤回或隐藏的消息，后端拒收非活动消息。DirectThread.flush 增加当前历史和发送方复核，仍保留服务端约束。浏览器记录失败时的阶段，并在引用撤回场景先等待接收方本人的可见上报成功，不给对方显示阅读状态。未证明这就是该次 400 的唯一成因，服务端状态仍可能在请求途中发生变化。

- 最终 stickbuild3.log 构建通过，stickv3.log 消息专项 47 项通过。stick5.log DirectMessageBrowserTest 通过，覆盖桌面与手机、基础表情插入、收藏动图、保留草稿、私信实时收发、主页分享、离线恢复、引用撤回、阅读、拉黑、举报、运营及手机后台预览和新建表情包。Surefire 将 Node 的输出记录在 dumpstream，含 Sticker favorite, draft and delivery passed 与 Sticker administration passed。上架和屏蔽流程以 API 集成为主，未做真实跨设备验收。五次隔离回执均 cleaned=true、mainUnchanged=true，临时 MySQL 已停止，目录连接已移除。

自动审批策略拒绝递归删除 runtime/stickerqa，约 199 MiB 的临时实例文件、构建产物及验收回执保留在 Git 忽略目录。
