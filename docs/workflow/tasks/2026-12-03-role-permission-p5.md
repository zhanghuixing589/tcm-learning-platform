# P5 社区细权限与圈子关系兼容接入

状态：2026-12-04已完成。12月3日执行中快照保留为历史，以本节最终验收为准。沿用既有角色设计和实施计划P5，不重开整体需求、不进入P6或G1—G6。分支codex/role-permission-p1，HEAD 5901aac6；保留P0—P4全部未提交修改。

## 最终验收（2026-12-04）

- P5五项完成，未进入P6或G1—G6；未新建全局角色、恢复普通用户建圈、改写文章正文或迁移账号角色。旧ARTICLE归属未核实，保留受控community:moderate及原审计，不直接撤除旧权限或创建科普资源。
- 12月3日正式完整后端runtime/workflow/20261203-144651-241-987530a7：37类279项277通过/1迁移数量基线失败/1环境错误（42分03秒）。基线24→25后，仅补IdentityIntegrationTest及RolePermissionMigrationTest#freshV19HasNoInventedProfessionalQualification，20项全部通过（3分51秒），backend-followup.log。新V24→V25用例及其余角色迁移已通过，原result.json保留failed。
- 前端完整runtime/workflow/20261203-150207-122-17b1035d：301项300通过/1旧管理用户用例5秒超时；不增超时，两worker定向13项通过（front-followup.log，5.81秒）。npm.cmd --prefix frontend run build通过（Vite32.60秒），ai-service虚拟环境pytest tests -q为62通过/10跳过（16.76秒），workflow65断言通过。均为12月3日证据，不伪称本日新跑或单次全量通过。
- 12月3日首次mvn -B -DskipTests package遇JAR重命名失败；Restart Manager只读确认本项目backend PID24768、启动时间及绝对JAR路径与服务记录匹配，按dev.ps1 stop释放占用后package-after-stop.log成功（6.492秒）。237个class与测试后编译产物逐字节一致，V25源码与JAR资源一致。此Java占用与InnoDB OS32不是同一已确认原因，未停止IDEA或未知进程、未修改成功迁移。
- 12月4日先查Git状态、分支/HEAD、相关差异与计划；428项followup-inputs、JAR哈希一致，依赖/锁文件/开发配置无新增Git差异，不重复全量。业务代码未变，只补浏览器测试加载断言。当前只读沙箱下对必要写入申请授权，未绕过权限限制。
- 首次dev.ps1 start拒绝过期记录；逐一比较PID/startedTicks均不匹配，PID12920被其他进程复用。确认Stop-ProjectProcess跳过不匹配进程后，按dev.ps1 stop清理记录，再start恢复5177/8085/8004并通过readiness；resume-20261204-stop-stale.log及resume-20261204-start-after-stale.log保留证据。
- E2E_BASE_URL=http://127.0.0.1:5177，在frontend执行npx.cmd playwright test e2e/community-role-permission.spec.ts --workers=1 --reporter=line --output=../runtime/role-permission-p5/playwright-20261204，1项总28.6秒通过（resume-20261204-browser.log）。但desktop截图仍为加载中，未将其算作有效UI验收，原图保留first-desktop-loading.png。补入子圈、撤权页标题及分区资料正向可见断言后，同专项output改为playwright-20261204-final，1项总21.3秒通过（resume-20261204-browser-final.log）。
- 末次Edge验证本圈profile/置顶、父圈关系不继承子圈、错误圈子对象404、无关系403、治理员独立全站置顶、PersonalCenter间接canPin、旧文章审核列表/平台配置/账号禁用403、撤权旧token和已开表单403且未误取消置顶、禁用解禁后负责人不恢复。全部账号/分区/正文为新建合成夹具，官方五目的不任命新负责人；旧文章仅建本轮合成投稿验证隔离。
- revoked-owner-desktop.png与revoked-owner-mobile.png已目视检查完整正文及分区资料，390px无横向溢出，采集页面异常为空。原community-experience.spec.ts强制5175的隔离保护保持，新专项承接相关场景，没有执行全量E2E。
- 末次verify_preservation.py确认891账号角色/状态及44来源的P0已记录字段差异0，verify_purposes.py确认五目的身份/负责人/状态不变；preservation.json为末次，preservation-first-20261204.json保留首轮。此保证不扩大到未记录字段或合成新增记录。
- 自审覆盖权限消费者、关系/账号锁、版本/事件、旧请求撤权、公开/私人边界、旧ARTICLE及配置隔离，没有发现阻止P5交付的新问题。契约、模块、索引、测试策略同步；最终链接/清单/源码与JAR核对见delivery-20261204.json，差异检查见resume-20261204-diff-check.log。保留P0—P4全部修改，未提交推送。
- 边界：P6仍需实际人员职责、来源用途和旧ARTICLE新归属；G1—G6案件/申诉/观察期/交接未实现业务继续按原计划验收。文档首次通过stdin写回遇编码错误，Python在解析时退出、未写文件，改用显式UTF-8文件脚本后完成，不涉及业务修改。

## 本轮范围与验收

| 消费者 | P5映射与兼容 |
|---|---|
| 分区/帖子canPin与置顶命令 | 独立community:post:pin；COMMUNITY_MODERATOR承担全站社区维护。旧REVIEWER追加同一细权限保留原有置顶能力，不用旧宽权限OR兜底 |
| 圈子简介、圈规及本圈置顶 | 保留精确owner_id关系；账号锁、分区锁和有效状态重查，不继承到父/子/其他圈子。禁用清除关系，解禁不恢复 |
| 旧ARTICLE审核、通用reviews及审计 | 仍用community:moderate；新治理/运营/专业角色不自动获得。归属未映射，阻止P6撤除此兼容项，不迁移正文或创建科普对象 |
| PersonalCenter/Article/Post的Grantee | 只传递独立置顶能力，不把治理身份扩展为私人稿件读取或旧审核权限 |
| 分区配置、文本政策、话题、额度 | 仍由各既有管理权限控制；文本政策继续复用community:section:manage。ADMIN配置权不自动变治理裁决权，新角色不整包继承 |
| 案件、申诉、观察期、生命周期 | 已有角色细权限供后续治理计划消费，本轮不新增接口、委员会、多人管理员或建圈入口 |

追加V25仅拆出置顶模板映射，不改sys_user_roles、账号状态、owner_id、文章正文或审核历史；V18—V24成功迁移保持不变。五目的目录和旧内容路径保留。

接口方法/路径、DTO、ID、分页、乐观锁与错误码不变：PUT /community/sections/{sectionId}/posts/{resourceId}/pin改用本圈负责人或独立置顶权限；跨分区对象仍404、无授权403、过期lockVersion409。GET分区、posts及resources中的canPin与命令使用同一权限来源。profile继续仅本圈负责人；旧reviews没有授予新治理角色。所有写入仍在事务内重查实时权限。

## 执行与验证

- 初始git状态、计划与P4交接已核对；先运行test-changed.ps1 -PlanOnly。为避免后台worker与测试争抢队列，按dev.ps1停止本项目三端，隔离MySQL/MinIO保留，最终按同入口恢复。
- 先补CommunityWorkflowIntegrationTest的独立置顶/旧宽权限拒绝、间接资源能力及撤权旧请求回归，CommunityArticleIntegrationTest补新治理角色不能审旧文及旧审核审计回归；先运行置顶两项RED，结果后补。
- 后续：确认RED原因→最小实现与追加迁移→真实MySQL升级/角色/关系/并发/旧文章回归→合并增量全栈验证→最终JAR与Edge相关专项→原数据核对、差异审查与进度更新。Maven只串行，不默认全量E2E。

### 14:56运行检查点（未完成声明）

- RED：red.log为治理员canPin=false的预期失败，另有夹具code超过32字符的错误；缩短随机编码后red-legacy.log正确复现仅旧community:moderate却canPin=true。两个业务预期均已见真实失败，再实施最小权限拆分；未放宽DDL或既有角色校验。
- GREEN：`pwsh -NoProfile -File scripts/test-backend.ps1 -TestPattern CommunityWorkflowIntegrationTest,CommunityArticleIntegrationTest`，24项全部通过，2分52秒，green-targeted.log。前端`npm.cmd --prefix frontend run test -- src/modules/community/CommunityReader.test.ts src/modules/community/communityUi.test.ts src/modules/community/CommunitySectionsAdminView.test.ts src/modules/community/SectionPanel.test.ts --maxWorkers=2`，4文件24项通过，73.89秒，front-targeted.log。
- Test-Policy把已实现community与尚未实现qa/learning/recommendation分开，community继续全后端/前端/AI；共享资源组补CommunityWorkflow/Article/WriteGuard/Concurrency。workflow65断言通过；完整计划再次自检65通过，missingCoverage为空。未将G1—G6未实现流程计作现有测试已覆盖。
- 当前唯一Maven由`./scripts/test-changed.ps1`串行执行，exec session34089，正式证据runtime/workflow/20261203-144651-241-987530a7，阶段索引日志runtime/role-permission-p5/full-plan-execution.log。已完成CommunityArticle15及CommunityConcurrency16项，后者含新增并发置顶版本竞争与撤权竞争；当前在CommunityMigration隔离升级场景。运行中不宣称完整后端通过，不并行打包/另一个Maven。
- 428项生产/测试/脚本输入哈希已保存在runtime/role-permission-p5/verification-inputs.json，目前未变。只读核对P0记录的891账号角色/状态与44来源字段差异0（preservation.json）；官方五目的身份/负责人/状态保存为purpose-baseline.json，最终浏览器后重查。历史P4证据没有覆写。
- 新浏览器专项发现1项通过编译发现，browser-discovery.log；尚未执行真实浏览器。现有community-experience.spec.ts强制旧5175及独立acceptance root，本轮不绕过其隔离保护；新增community-role-permission.spec.ts复用严格合成账号引导，仅建本轮测试分区/内容，覆盖本圈与子圈隔离、全站细权限、旧token/表单撤权、禁用解禁关系及官方五目的不变。待完整回归和最终JAR后用dev.ps1恢复再执行。

## 兼容遗留

15:30完整运行已结束：backend-first-summary.json记录37类279项，277通过/1失败（身份迁移数量）/1环境错误（freshV19空库OS32），42分03秒；其余来源/知识/个人中心/科普及社区类全部完成。原正式result.json保留failed，不伪称整轮成功。只读确认失败roles_migration_2b7560c6825641e59371ecf673528321已被本方法AfterEach清理，未手工删库、未改迁移；后续使用新GUID schema。当前唯一Maven：`pwsh -NoProfile -File scripts/test-backend.ps1 -TestPattern 'IdentityIntegrationTest,RolePermissionMigrationTest#freshV19HasNoInventedProfessionalQualification'`，exec session17028，backend-followup.log，等待20项末次结果。完整前端301项300通过/1超时后13项补测通过，vue-tsc/Vite成功（32.60秒）、AI62通过/10跳过（16.76秒），续跑命令exit0。下一步补验结果→JAR→dev恢复→P5 Edge→原字段及官方目的核对→最终审查/进度。

15:17环境排查：RolePermissionMigrationTest共5项4通过/1环境错误；新增upgradesV24SplitPinWithoutMigratingAccountsOwnersOrLegacyReviews已通过。失败仅freshV19HasNoInventedProfessionalQualification在V1第1310行重命名question_knowledge_links时SQL1025/errno168，MySQL server.log同刻明确记录Windows OS error32（文件共享冲突）；不是V25 SQL失败。C/D可用空间充足，未修改MySQL、网络/TLS或安全软件，未对成功迁移repair。后续新隔离库已越过V1并成功完成V25；具体占用进程未确认。role-migration-first-results.json逐方法保存结果，完整后端继续科普共享链；结束后在新的本方法隔离schema补验，不重跑已通过的4项或整套迁移。

15:05验收更新：正式完整后端仍在运行，17类189项中仅IdentityIntegrationTest的迁移数量断言失败（expected24/actual25），已补正为25；本轮业务代码及其他测试输入未变，完整运行结束后只补该类。frontend/AI单独完整计划位于runtime/workflow/20261203-150207-122-17b1035d，前端301项300通过/1个AdminUsersView既有用例5秒超时，构建与AI因此未执行。未增加超时，改为两worker定向AdminUsersView+CommunityReader，13项全通过（5.81秒）；随后构建与AI正在执行，日志front-followup.log/front-build.log/ai.log，exec session85298。源哈希差异严格只有IdentityIntegrationTest的数量断言，补正后的基线为followup-inputs.json。保留两份失败的正式结果，不冒充单次全量全部通过。

旧ARTICLE的最终新职责归属和平台业务配置权限仍未重新分配；保留受控旧路径与具体权限，不能因六角色存在就宣称P6切换完成。全站置顶独立于旧文章审核和圈子负责人任命。现有profile只有简介/圈规字段，不虚构独立公告或未实现治理入口。
