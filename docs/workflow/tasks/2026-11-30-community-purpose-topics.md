# 社区目的分区与独立话题：分批实施检查点

## 第一批已完成：目的目录与话题后台（2026-11-30，20:45）

- 用户批准根据设计草案分步实施，随后要求session-resume继续下午未完成工作。按推荐方案采用平台维护话题，五个官方目的目录；main/c7ae7079，开始前修改全部保留，未提交推送。
- 第一批实际能力：V14、CommunityTopicService/Controller、独立管理权限、普通启用目录/归档详情、管理员创建/编辑/分页/归档、NFKC规范名唯一、版本锁与审计。后台/admin/community/topics与导航/守卫接入；前端输入保留、重名可直接改正，过期版本需显式核对后采用版本号，旧核对结果不污染新表单。
- 五目的通过/community/purposes独立读取，旧sections列表继续LEGACY，既有资源/版本/分区/成员没有猜分类或删除。帖子topicIds、版本关联、独立前台聚合、统计/知识关联和历史整理尚未完成，进入第二/三批。
- 精确API见[community-topics契约](../../../contracts/community-topics.md)；批次顺序见[实施计划](../../superpowers/plans/2026-11-30-community-purpose-topics.md)。

### 修改文件

- 后端新增：community/api/CommunityTopicController.java、application/CommunityTopicService.java；V14__community_purposes_and_topics.sql；CommunityTopicIntegrationTest.java。
- 后端修改：CommunitySectionRepository.list只对旧目录取LEGACY；CommunityMigrationTest与IdentityIntegrationTest的表数/迁移数断言更新96/14，不覆盖上述文件原有修改。
- 前端新增：topicApi.ts、CommunityTopicsAdminView.vue、topic-admin.css及4项组件测试、community-topics-admin.spec.ts。AdminLayout/PortalLayout/router仅追加话题权限入口与路由；不更改既有业务权限。
- 同步contracts/README与community-topics、PRODUCT/DESIGN、D27、MODULE_INDEX、community模块文档、开发状态和design-qa。Test-Policy既有迁移/新增Java全后端及共享前端规则覆盖新入口，无测试豁免。

### 验证命令与证据

以下日志除AI工作流外均在runtime/community-topics/。JDK17、Node22、MySQL8.0.42、既有锁文件未变。

| 命令 | 结果与精确适用范围 |
|---|---|
| test-changed -PlanOnly | plan.log；保守计划包含开始前其他任务，未把计划当执行成功。 |
| test-backend.ps1 -TestPattern CommunityTopicIntegrationTest | RED缺路由失败，backend-red.log；下午初版4项在整套中通过。晚上修正测试角色编码长度后再次4项全部通过，backend-resumed-topic.log，31.919秒。 |
| test-backend.ps1 -TestPattern '*' | 首轮222项：219通过、2个旧表/迁移基线失败、1个Windows文件占用错误；backend-all.log，21分53秒。不能记为完整222项通过。 |
| test-backend.ps1 -TestPattern 'CommunityTopicIntegrationTest,CommunityMigrationTest#emptySchemaCreatesElevenTablesPolicyContractAndOnlyExplicitAdminCapabilities,KnowledgeTaxonomyMigrationTest,IdentityIntegrationTest#flywayCreatedCompleteSchemaAndPaginationRejectsOversizedRequests' | 下午补验7项中5通过、2错误，backend-final-affected.log。身份的96/14基线和知识目录旧数据升级均已通过；错误是临时空库文件占用与新测试角色编码47字符超过VARCHAR(32)。没有因测试夹具问题扩宽真实角色字段，已将测试码缩短后4项话题补验通过。 |
| python runtime/community-topics/resume-migration-test.py | 晚上只补空库迁移方法，1项通过、26.534秒，backend-resumed-migration.log；配置/恢复证据migration-test-environment.json。配置差异见下文，不声称默认独立表文件模式已无环境问题。 |
| npm --prefix frontend test -- --maxWorkers=1 | 55文件250项通过、218.35秒，frontend-all.log；这是补充两项用例与细化冲突类型前的完整快照。 |
| npm --prefix frontend test -- --maxWorkers=1 src/modules/community/CommunityTopicsAdminView.test.ts src/app/PortalLayout.test.ts src/router/access.test.ts | 最终3文件9项通过（后台4、门户2、访问3），frontend-final-focused.log，5.25秒；不合计成最终55文件252项同命令全跑。晚间仅改手机按钮CSS和测试夹具，无逻辑变动。 |
| scripts/test-module.ps1 -Module all -Layer ai | 62通过、10跳过、1依赖弃用提示，9.54秒；runtime/workflow/20261130-154704-662-5f2f7087/ai.log及result.json。跳过不计通过。 |
| npm --prefix frontend run build | 最终vue-tsc/Vite退出0，build-delivery.log，Vite31.34秒。 |
| mvn -f backend/pom.xml -B -DskipTests package（JDK17） | package-resumed.log，退出0，36.729秒；用于打包已补验源码，skipTests不作为测试成功。 |
| scripts/dev.ps1 -Action start | dev-start-resumed.log显示Ready：5177/8084/8004；实际后端readiness=UP，前端HTTP200。 |
| npm --prefix frontend run test:e2e -- e2e/community-topics-admin.spec.ts | 最终1项通过、6.7秒，e2e-delivery.log。独立headless Edge上下文，既有测试账号正常登录，未改变用户当前浏览器cookie、密码或角色。验证管理员创建、重名输入保留、实际远端并发更新/409/核对保留输入/归档，普通账号403、公开选择列表隐藏归档且详情可读、五目的目录及1440/1024/768/390无页面溢出，pageerror为空。创建的2条验收话题均已归档，没有物理删除或公开冒充业务话题。 |
| git diff --check | 最终退出0，diff-check-delivery.log；旧LF/CRLF提示不计作错误。 |

### 文件占用定位与隔离测试配置

- 下午两次迁移失败均在未修改的V1，而非V14。MySQL日志出现MY-012611操作系统错误32、MY-012615“另一个程序使用InnoDB文件”；具体占用进程没有确认，不能指认杀毒软件。重启隔离MySQL后知识目录迁移已通过，但社区空库测试仍在另一个表上复现，因此晚上没有原样重跑相同环境。
- 参照[MySQL 8.0官方变量说明](https://dev.mysql.com/doc/refman/8.0/en/innodb-parameters.html)，本次只在项目隔离实例上，临时将innodb_file_per_table设为OFF，令新建的一次性测试表采用系统表空间，改变已复现的独立表文件重命名路径；不修改V1、不禁用系统防护、不影响系统MySQL服务。
- 包装器校验实例的数据目录在当前项目runtime下，读取原值1并在finally恢复1。现有tcm_stage_one/community_topics的SPACE_TYPE前后均Single，现有表未重建。恢复和补验退出码0见migration-test-environment.json。
- 该补验验证空库逻辑与96表/14版本，不能代替声称Windows默认文件布局故障已永久修好。实际现有库按默认Single布局执行V14、话题接口与UI测试已通过；后续如再次跑空库回归，需记录同一环境限制，不删除或改写历史迁移。

### 数据保留、视觉和审查

- 对部署前已存在且resourceId<=1085的187个资源、198个修订、153个帖子档案，以及10个LEGACY分区逐行计算指纹；部署后行数和SHA均一致。证据data-before-deploy.json/data-after-deploy.json；只保存摘要，不输出正文。该范围与全库/所有账号不同，不扩大为完整数据库逐字节不变的声明。
- admin-desktop.jpg/admin-mobile.jpg为最终完整页面截图，已目视检查；修正手机编辑按钮折行。表单/列表/五目的预览为真实API数据。前台社区仍兼容D26，尚未替换为新目的导航或实现话题聚合。
- 自审新增/本批差异：管理权限分离、归档身份保留、SQL白名单/参数化、唯一约束、事务与版本冲突、前端输入和晚到响应隔离均有行为证据；无发现本批剩余可操作问题。原有账户、首页、导航、知识等未提交修改保留。
- 下一条动作：执行第二批的版本化topicIds，先接讨论与文章发布/修订/审核，再做独立话题聚合与真实统计/知识关联；旧内容仍通过可审核清单处理，不自动猜目的。整体需求尚未完成，不自动把本批后台当作全量功能交付。

## 设计阶段历史检查点（已由用户批准进入上述实施）

- 日期：2026-11-30；基线main/c7ae7079。沿用户四张参考图调整功能模型，不是D26纯视觉追加。
- 用户已明确：社区分区按发布目的，知识领域/对象由Tag管理；独立话题聚合页承载介绍、跨目的内容、真实统计与正式知识关联。
- 已完成：核对当前DTO/帖子查询/版本快照、文章与讨论编辑器、知识标签管理权限、原自建分区设计冲突；形成[完整设计草案](../../superpowers/specs/2026-11-30-community-purpose-topics-design.md)。
- 当时提问：话题由平台维护还是允许用户创建。后来用户已要求根据草案开始，按推荐的平台维护分批实施；旧自治衔接保留到后续批次。
- 当时仅设计文档，非当前实施状态；开始前所有修改保留，未提交推送。
- 验证：本轮没有运行业务测试或构建，因为未改运行代码；D26的54文件248项/构建结果仅属于上轮视觉任务，不代表新模型已实现。
- 下一条具体动作：用户回答话题创建方式后，沿设计第9节逐项确认冲突规则，定稿精确契约、迁移与验收计划，再实施。
