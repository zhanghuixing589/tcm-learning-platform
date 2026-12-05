# P6 开发测试数据正式切换

## 授权与方案

2026-12-04 用户确认当前本地库全部为开发测试数据，允许保留部分。保留全部账号、密码、内容、文件、来源/知识证据和审核历史，避免无必要清理。此前逐项待核实不再作为本开发测试库的切换阻塞；不把此授权用于其他环境。

- 旧 REVIEWER 保留字典/历史身份，撤除全部业务权限；既有账号通过明确的本地管理命令补 CONTENT_OPERATOR。只有已有有效专业授权且有旧/新专业角色的账号才补 PROFESSIONAL_REVIEWER，不扩领域、不延长期限、不生成资质。
- 所有历史来源选择 SOURCE：原授权、阅读、引用/RAG标记不改，不自动新增科普对象。已有独立科普对象继续独立工作。
- V26 追加旧 ARTICLE 历史查询细权限，仅内容运营持有；撤除旧 REVIEWER 模板与 contribution:submit 宽授权。旧 ARTICLE 领取/裁决继续显式暂停，学习/医学分类标准/完整治理未实现处继续显式关闭，不计作新流程交付。
- API 路径、DTO 和状态码不变；历史读取权限改用 community:article:history；专业授权管理不再接受 REVIEWER 代替专业角色；菜单/路由/资格显示同步。
- 本地工具先生成不可覆盖的完整账号/来源ID映射与基线摘要，再校验预期角色/状态/专业范围并事务执行、审计；重复执行无重复授权。角色映射回退要求当前角色仍与执行结果一致，绝不恢复旧权限模板、不删除新增业务与审计。

## 验收

先验证迁移用例 RED，再追加迁移与消费者改动。执行 test-changed -PlanOnly 并审查共享调用者，完成所选后端/前端/AI/workflow及工具验证；隔离MySQL验证切换/幂等/冲突/回退，真实本地库停写前后摘要只允许计划内角色与审计变化；最终JAR与浏览器验证旧token/refresh、历史只读、来源知识/科普及圈子边界。更新唯一P6清单、模块/契约/决策/计划与状态。不提交推送。

## 进度

- 实现、实际切换与最终验收全部完成；实施计划P6六项已勾选。当前开发测试库P0—P6完成。
- V26已应用。1422账号清单中112个旧审核测试账号补内容运营，0个新增专业身份；原有专业身份/领域/期限原样保留。68来源全部明确选择SOURCE，不创建新科普资源。字典与全部历史账号保留。
- 显式首轮apply/重复apply、rollback/重复rollback通过；原角色关系完整恢复，只新增226条审计，不恢复旧权限模板。生成新批次最终apply/重复apply通过，新增112条角色关系和113条审计，所有实际角色与清单一致。
- 41表基线19,828行；首轮演练后20,053行，回退后20,054行，最终切换后20,279行。最终39表完全一致；角色表仅新增112行，审计仅新增113行，无原行改写/删除。回退与首轮前基线比较40表一致，仅审计新增226行。保证范围是停写窗口内列出的41表，不把浏览器后续新增合成夹具算成零变化。
- 当前V26、REVIEWER业务权限0、contribution:submit/community:moderate映射0，剩余p6_cutover/p6_rehearsal专用schema为0。
- 最终JAR SHA256 `734d8dce0a5d15b1cc947614bacfbe15d44c4a5f16f7c08ceb67c4604b025e9c`，241个生产class匹配、source/science旧根包0、V26一致、447项生产输入指纹未变。通过dev.ps1恢复5177/8085/8004，MinIO19000保留；服务就绪。
- 真实跨切换会话：切换前已签发令牌原403，补目标角色后旧令牌与refresh均取得当前历史读取权限；API撤权后新旧令牌即时403，按目标角色恢复后可读，原密码仍可登录。临时令牌/密码/cookie文件已删除，只留不含凭据的结果。

## 本轮自动化证据

证据集中在ignored `runtime/role-permission-p6-cutover/`，分次命令，不声称一次全量通过。

1. `scripts/test-backend.ps1 -TestPattern 'RolePermissionMigrationTest#finalCutoverRetiresLegacyTemplatesWithoutRewritingUsersOrHistory'`：RED明确旧模板4条未退役；首次GREEN在旧V1建表发生OS32文件占用，尚未执行V26。日志保留。停止本项目服务、用dev_mysql停止并重新启动原私有数据目录后，同用例1项通过（3:11）。未修改系统MySQL/网络/TLS，也未修改旧迁移。
2. `scripts/test-changed.ps1 -PlanOnly`：身份/迁移/契约要求完整后端、完整前端/构建、AI、workflow及工具，missingCoverage为空。完整后端`-TestPattern '*'` 286项285通过/1旧community:moderate正向夹具失败（42:04）；改为新历史权限并增加旧宽权限拒绝断言后，KnowledgeWorkflowIntegrationTest 12项全通过（4:56）。仅后续测试源码修改，生产代码未改；包含6项角色迁移、P6隔离演练、专业与科普/来源/会话/并发回归。
3. 前端完整`npm run test -- --maxWorkers=2` 65文件309项通过；补新增旧权限拒绝及旧身份标签后，相关2文件12项通过；最终vue-tsc/Vite通过（32.24秒）。新增E2E TypeScript检查和两项测试发现通过。
4. AI：`ai-service/.venv/Scripts/python.exe -m pytest ai-service/tests -q` 62通过/10跳过。workflow最终72断言通过。`P6_MYSQL_TESTS=1 python -m unittest discover -s scripts/tests -p 'test_role_permission_*.py'`最终19项通过，包括专用MySQL执行/幂等/回退、整批失败回滚、停用管理员、后续撤权/范围变化冲突、清单篡改/批次替换与目标字典缺失。
5. JDK17 Maven `-B -DskipTests package`成功（51.082秒）；不是重复执行测试。verify_artifact.py核对JAR与生产输入，不能用打包替代前述业务测试。
6. 最终Edge命令选择role-permission-final、legacy-article-pause、role-cutover-rehearsal、role-permission、professional-review、source-reading、science-foundation、science-workflow、community-role-permission九个文件，`--workers=1`，10项一次全部通过（10.2分钟，browser.log）。覆盖真实文件处理/摘录、六类知识与提案、专业范围/回避/撤权、科普运营→专业→显式发布→阅读→下架复核→显式恢复、圈子局部与置顶、旧ARTICLE只读/暂停、旧角色无权和新旧token/refresh。390px角色卡与专业管理截图已目视检查，测试断言无横向溢出；未进行首页或其他界面重构。
7. 最终final-verification.json：原清单1422账号及68来源仍保留且角色全部符合目标；旧角色权限/旧宽模板/残留专用schema均0，447项生产输入和JAR未变；5177/8085/8004 readiness通过，临时明文文件不存在。新增浏览器合成夹具不被算作“全库零变化”。git diff --check通过，未提交推送。

## 本次差异审查

核对新权限的列表/详情/私有稿件消费者与前端导航/路由、贡献入口的细权限、专业身份授予门禁、追加V26及历史目标/字典保留；旧ARTICLE写门禁仍在锁/事件前。映射仅显式本地开发库执行，按账号升序锁、前置状态/角色关系/专业范围摘要和批次SHA校验；重复执行不复活后续撤权，冲突整批回滚；目标字典缺失拒绝，安全回退不恢复旧权限或删除业务决定。契约、模块索引、测试策略及workflow同步。没有发现剩余可操作问题；残余范围为下面明确关闭的后续业务，不将其隐瞒或算作完成。

## 实际本地切换与证据入口

1. 最终JAR启动后仅注册本轮两个新合成账号，准备旧会话；停服务后执行`role_permission_cutover.py plan --plan runtime/role-permission-p6-cutover/mapping-rehearsal.json`并捕获`before-cutover.json`。清单包括全部账号现角色/预期角色/授权摘要及全部来源SOURCE决定；不输出用户名/密码/材料。
2. 对该清单运行`apply/rollback --actor <未变更的本轮管理员ID> --confirm-test-data`，每个动作重复验证幂等；所有命令校验停写、项目私有数据库、V26及摘要。变更前后的41表摘要及verify_snapshot.py验证结果分别保存为preservation-rehearsal.json、preservation-rollback.json。
3. 新清单mapping-final.json SHA256 `83157ba50a5fa29be4764b644756a6b1fab3633d882142dd0d411e140a6cf110`；最终apply批次`p6-7f852414452e4b8d873979ceb7d1104d`，重复apply无操作。preservation-final.json及cutover-state.json验证112条关系/113条审计和角色矩阵。原演练批次不可重新apply，须新建计划。
4. 启动相同JAR后运行cutover_probe.py verify，probe-result.json验证真实跨切换令牌、refresh及撤权恢复；凭据未输出且临时明文已删除。

## 保留边界

旧ARTICLE仅历史查询，领取/裁决仍409；其新审核流程、学习内容医学审核、医学分类标准专业确认、完整G1—G6和未实现RAG执行继续由各自计划承接。本轮移除了旧授权消费者并保持这些写入口关闭，不能据角色切换称其业务闭环完成。开发测试账号统一映射不得复制到真实部署环境；不重置密码、不删除内容、不自动发布、不提交推送。
