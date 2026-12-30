# 中医科普学习平台

具备来源投稿权限时，从贡献工作台进入[古籍导入](docs/modules/source.md)，逐本核对书目、授权及解析结果后送审。应用 V54 后，符合条件的来源投稿人可在已审书籍来源概览中[关联创建科普书稿](contracts/book-import.md)，复用原件，独立审核发布。

具备知识投稿权限时，可在贡献工作台进入[结构化导入](docs/modules/knowledge.md)，将 CSV、TSV、制表符 TXT 或单文件 ZIP 保存为个人批次，核对异常、确认药材别名匹配或对照同名方剂后生成草稿。应用至 V53 后，保存药材草稿即可[管理多图和封面](contracts/herb-images.md)，随版本审核后公开。

打开方剂草稿可解析组成原文，逐味核对公开药材与来源引文，再追加到稿件。允许只整理部分药味，保存草稿后才写库。原始出处仅供查找来源，用量照录原文。

平台把中医知识条目、科普阅读、社区讨论和带引用的 AI 问答连在一起。学习者可以从知识详情追溯原文，也可以围绕当前版本提问。贡献者提交来源和知识草稿，审核人员按授权范围审核，发布后的内容才能进入正式知识检索流程。

[本地开发](docs/08-本地开发.md) · [项目架构](docs/01-项目架构设计.md) · [模块索引](MODULE_INDEX.md) · [接口契约](contracts/README.md) · [阶段与验收](docs/05-开发顺序与验收.md)

## 功能与入口

以下为 2026-12-25 仓库实现范围。路径相对前端站点，实际可用功能取决于登录身份、权限、服务配置和数据状态。

| 使用场景 | 页面 | 可以做什么 |
| --- | --- | --- |
| 查找内容 | `/search` | 登录后搜索知识、书籍、文档、文章、帖子和用户，按类型查看可见结果 |
| 学习知识 | `/knowledge`、`/formulas/compare` | 按类型、分类和标签浏览，查看药材、方剂与中医概念，比较方剂、定位版本证据 |
| 阅读科普 | `/science`、`/sources/:id/read` | 阅读书籍和文档，续读科普内容，按来源授权查看原文 |
| 知识问答 | `/qa` | 普通提问、围绕指定版本提问、解析药材和比对方剂，查看引用、评价和保存回答 |
| 社区交流 | `/community`、`/community/circles` | 参与五个目的分区、话题和独立专题圈，发讨论、评论、举报或申诉 |
| 消息中心 | `/messages/notifications`、`/messages/chats` | 查看互动、系统和业务通知。开启私信后支持陌生人请求、图片、表情与收藏、引用、转发、撤回和站内分享 |
| 个人空间 | `/account`、`/users/:userId`、`/applications` | 管理个人资料、关注、收藏与历史，查看公开主页，申请资格 |
| 贡献与审核 | `/contribute`、`/reviews`、`/science/contributions` | 上传和解析来源、提交知识版本、投稿科普内容，按资格和专业范围处理审核 |
| 治理与运营 | `/admin/users`、`/admin/jobs`、`/messages/operations`、`/admin/stickers` | 分权管理用户、任务、公告、投递、规则与表情。个人可在 `/messages/settings` 设置偏好、在 `/messages/cases` 查看本人案件 |

**阅读自测**在有合格题目的知识正文后提供 1–3 道可选题，个人菜单可查记录与再练。[独立题库](docs/modules/learning.md)按权限投稿与审核。

**[首页推荐](docs/modules/recommendation.md)** 在登录后的社区动态中按近期兴趣和热度推荐文章与讨论，可切换最新或隐藏推荐。

**尚未开放**的功能包括独立个人知识库。社区 G5/G6 和专业高敏感案件最终处理仍待后续。科普中心已移除视频入口，旧社区文章保留阅读，书籍和文档投稿走科普中心。

## 使用前确认

- **问答**需要 `qa:ask`。生成依赖模型配置和合格证据。方剂组成重合度仅供学习比较，不能作为诊断概率。[问答说明](contracts/qa-learning.md)
- **索引**执行器默认关闭。向量与图谱索引需配置 Redis Streams、ChromaDB、Neo4j 和匹配的 AI 配置。启用后可能产生嵌入费用。[索引运行记录](docs/workflow/tasks/2026-12-15-q1-completion.md)
- **私信**默认关闭，登录通知独立可用。查看 `GET /api/v1/capabilities` 返回的 `data.directMessages`。已读只影响自己的未读数，对方看不到已读、送达、在线状态或最后上线时间。[消息契约](contracts/messaging.md)
- **来源文件**的新上传依赖私有 MinIO。三端启动成功后，仍需分别检查对象存储和模型等外部依赖。

## 本机启动

在项目根目录使用 PowerShell。首次运行先按[环境说明](docs/08-本地开发.md)准备 JDK 17、Maven、Node.js、Python 3.11 虚拟环境、项目依赖和 MySQL 8。启动助手使用独立的本地验收 MySQL，不连接或修改已有 MySQL 服务。

```powershell
# 首次构建，含真实 MySQL 集成测试
.\scripts\test-backend.ps1

# 启动三端（后台隐藏进程，日志在 runtime/）
.\scripts\dev.ps1 start

# 显式创建一个管理员；交互输入用户名与密码，无默认账号
.\scripts\create-admin.ps1
```

访问 http://127.0.0.1:5177。主工作区默认后端8084、AI8004，三端固定绑定127.0.0.1。MinIO宿主机端口19000/19001（容器内部9000/9001）。普通用户可自行注册；资格审批与角色授权需要相应管理权限。管理员不自动拥有专业审核权限。

IDEA 中请在底部 Terminal、项目根目录运行 `.\scripts\dev.ps1 start`，不要用“Current File”运行 Markdown。已有本项目三端且进程身份、端口及健康检查均通过时，重复启动会显示 `Already running` 并复用原进程；失效记录仍需先 `dev.ps1 stop` 再启动。浏览器访问前端5177，不是Java8084/8085。

若8084被Docker/WSL占用，可在忽略的`runtime/dev-ports.json`保存`{"BackendPort":8085,"FrontendPort":5177,"AiPort":8004}`，使IDEA终端和普通终端后续启动一致；不用停止Docker或改系统数据库。直接npm启动前端不会读取此配置，三端应使用统一脚本。

隔离工作区须配置独立的 `runtime/dev-ports.json` 或显式传入三个端口；缺少配置会拒绝启动，端口占用不会自动跳号。既有stage-three-batch-one工作区预留前端15178、后端18085、AI18005；旧5174/8081/8001为历史验收入口。配置与命令见 [开发工作流](docs/workflow/README.md#开发端口与多工作区)。停止时使用对应工作区的 `dev.ps1 stop`。

```powershell
# 停止应用，再停止独立数据库；保留数据目录供后续重启
.\scripts\dev.ps1 stop
python scripts\dev_mysql.py stop
```

不同机器的 JDK/Maven 路径可通过脚本参数传入。首次安装依赖、手动配置真实开发库与运行检查见 [本地开发](docs/08-本地开发.md)。`runtime/` 保存本机随机凭据与临时数据，已加入忽略规则，不能提交或分享。

## 数据库和开发资料

当前迁移链为 **V1–V54**，迁移测试预期 **177 张业务表**，不计 Flyway 历史表。V1 的 69 张表和原始 95 项功能映射用于追溯初版设计。各环境实际版本以该库的 Flyway 历史为准。

由 Java 启动时统一执行 [SQL 迁移](backend/src/main/resources/db/migration/) 和 [V7、V8 Java 迁移](backend/src/main/java/db/migration/)。新库使用空库，旧库升级前备份，禁止改写或跳过已执行迁移。MySQL DDL 失败后需先核查实际结构。

- 查数据结构与业务规则可从[字段字典与迁移索引](docs/02-数据库字段字典.md)、[关系与规则](docs/03-数据库关系与业务规则.md)、[功能映射](docs/04-功能与数据库映射.md)进入。另有[领域 ER 图](docs/diagrams/README.md)和[检索投影设计](database/检索投影设计.md)。
- 开发前查看[项目约定](AGENTS.md)、[开发工作流](docs/workflow/README.md)与[开发状态](DEVELOPMENT_STATE.md)。先运行 `./scripts/test-changed.ps1 -PlanOnly` 预览受影响的测试，再结合实际依赖补充验证。
- [原始数据库验证报告](docs/validation-report.json)及 `scripts/validate_mysql.py` 用于早期结构验证。当前版本请查[分阶段验收记录](docs/05-开发顺序与验收.md)及对应迁移测试。
