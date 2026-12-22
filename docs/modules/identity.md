# 身份与权限

## D61 / M7

IdentityService 和 IdentityMapper 记录账号状态、实际角色变化及贡献资格决定。ProfessionalAuthorizationService 按授权 ID 与锁版本记录专业授权变化，不复制核验材料。 见[消息契约](../../contracts/messaging.md)。

## D58 / M3

SecurityConfiguration 只为开启消息能力且 Origin 受信、无查询参数的 GET /ws/messages 放行握手。认证 REST 取票复用已验证的 sid、凭据版本和账号。消息连接复查 activeFamily 及账号状态，退出或失效时关闭。见[消息模块](messaging.md)。

## 2026-12-18 第一阶段流程优化

AuthView 和 PortalLayout 使用 authTarget，在登录、注册切换和注册成功后保留经 safeRedirect 校验的站内目标、查询参数与锚点。注册仍需手工登录，不在 URL 传入用户名或密码。

## Q1第三批接入（2026-12-14，本批验收完成）

IdentityService.status保留管理权限、不能自禁用、会话撤销与社区处理；状态实际变化后以credential_version构造同事务索引事件，禁用撤旧指针，启用生成新epoch重核，重复相同状态不重复投递。 证据见[第三批记录](../workflow/tasks/2026-12-14-q1-batch-three.md)。

## P6最终切换（2026-12-04，D38）

本地数据已由用户确认为开发测试数据，按显式清单迁移。V26停用REVIEWER全部权限模板及contribution:submit/community:moderate宽授权，保留字典、账号关系与历史。新增community:article:history只给内容运营；专业授权管理仅接受PROFESSIONAL_REVIEWER，不再兼容旧身份。角色映射、幂等和冲突保护由scripts/role_permission_cutover.py完成，源码/测试入口scripts/tests/test_role_permission_cutover.py；不猜测新资质或扩大范围。下方仅核实记录为旧检查点，当前验收见[P6切换](../workflow/tasks/2026-12-04-role-permission-p6-cutover.md)与[契约](../../contracts/role-permission-cutover.md)。

## P6核实执行边界（2026-12-04）

真实账号不自动映射高权限，旧REVIEWER不自动转专业审核员，ADMIN不默认具备专业审核权限；具体专业操作/领域/期限与资质仍须人工核验。现有角色、专业记录和历史参与仅为清单线索。职责规则、逐账号及专业记录、建议映射与人工事项集中在[P6核实清单](../superpowers/plans/P6-migration-verification.md)，本轮不执行真实迁移或删旧权限。

## P4 专业科普任务接入（2026-12-02）

ProfessionalAuthorizationService沿用SCIENCE_REVIEW操作、专业目录及核验授权，新增SCIENCE/SCIENCE_TASK目标、精确任务主题归类、科普风险/运营/争议原参与者回避。发布和恢复复验授权快照及当前有效范围；专业结论仍绑定冻结修订。ADMIN只协调独立任务，禁止自授权及医学决定捷径；无新全局角色。见[科普流程契约](../../contracts/science-workflow.md)。

## P2专业授权（2026-12-01）

ProfessionalAuthorizationService集中处理独立领域、用户/领域/操作授权、有效期、核验依据/核验人、状态/版本及决策快照。ADMIN＋system:role:manage可管理，禁止自授权；新专业角色绑定knowledge:review后仍逐请求核验有效范围。后台AdminProfessionalView入口/admin/professional，AdminUsersView提供入口；无自助专业申请新流程。

V19不改旧账号或历史决定；V20扩展现有review_events记录主题补充/确认。Clock控制[start,expires)；授权与角色修改复用账号锁，审核事务重查并锁定实际授权。契约、测试及当前验收状态见[专业审核契约](../../contracts/professional-review.md)、[P2记录](../workflow/tasks/2026-12-01-role-permission-p2.md)。P1下方“尚未绑定”仅描述当时阶段。

## P1角色权限基础（2026-12-01，已实现并验收）

V18追加CONTENT_OPERATOR/PROFESSIONAL_REVIEWER/COMMUNITY_MODERATOR及11项细权限字典/模板，不更改既有用户角色。IdentityDtos扩展角色筛选和最多7角色兼容输入；IdentityService.roles禁止向此前未持有者新授REVIEWER，允许原持有者保留/移除，旧权限保留。新专业角色尚不持有knowledge:review，范围门禁在P2接入时再启用，未实现业务不开放。

AdminUsersView、shared/roles.ts、ProfileHero与贡献资格卡同步职责名称；同账号管理权限变化清理旧列表和编辑器，权限未变的refresh保留输入，角色写入403关闭失效操作并reload本人权限，不重放写请求。公开身份继续使用原白名单，JWT/会话期限及数据库每请求读取权限不变。契约见[基础兼容契约](../../contracts/role-permission-foundation.md)，新迁移测试RolePermissionMigrationTest覆盖空库/V17升级/重复执行与旧任务关联。分次完整/定向验收、失败历史与限制见[P1记录](../workflow/tasks/2026-12-01-role-permission-p1.md)。

## 新角色职责设计（2026-12-01，D34，待实施）

六类角色及圈子关系授权见[角色权限设计](../superpowers/specs/2026-12-01-role-permission-design.md)。运营发布、专业准入、社区治理和系统管理分开，多角色仍遵守本人回避与对象范围；旧REVIEWER须逐账号核实迁移。本节保留设计阶段说明，角色字典/接口基础已由上方P1更新；专业范围和独立科普流程仍待后续实施，旧账号职责未批量迁移。

2026-12-01 D32：公开/users/{id}/profile对本人/他人均仅返回公开角色；内部ADMIN/REVIEWER只保留在本人/me/profile-summary，不改变实际授权。资格入口移为/account?section=qualification，旧资格锚点兼容，申请/审核服务不变。账号安全/隐私页没有改密或配置API时明确未开放，不新增假提交；所有私人服务仍由Principal定位主体。

## 资格入口归属（2026-11-30，D21）

个人资格统一从/account身份与权限区域进入/applications；本人申请记录、详情和重新申请接口保持。管理员审核仍在/admin/applications，system:user:manage与禁止自审保持。仅显示层根据当前CONTRIBUTOR角色及最新本人申请决定状态，不改审批状态机。ContributionQualification/qualificationState及ApplicationsView复用既有/me和/me/role-applications；未知历史不臆测撤销。前端专项及本次真实流程见docs/workflow/tasks/2026-11-30-qualification-entry.md。

2026-11-27用户查询：AdminUsersView支持用户名/昵称搜索、role/status组合筛选、重置和准确总数，切换条件回第一页，更新角色/状态保留条件，空尾页回有效页；换账号/卸载隔离旧响应及弹窗。AdminIdentityController接受UserRoleFilter/UserStatusFilter和q，IdentityService约束/转义q并只读事务查询，Mapper.USER_WHERE由列表/count共用，角色EXISTS避免多角色重复。LEARNER按实际基础角色匹配，界面有其他角色时不重复显示其基础标签。旧分页、管理权限、自身修改禁止及授予角色规则不变，无迁移。IdentityIntegrationTest覆盖真实SQL/分页/通配符字面/权限，AdminUsersView.test覆盖请求、重置、旧响应与换号，e2e/user-search.spec.ts使用新合成账号验证角色更新与状态恢复后保留筛选。

状态：已实现；当前入口与测试见 MODULE_INDEX 的 identity 行。详细既有依据：`docs/07-第一阶段验收.md`、`contracts/README.md`；界面遵循 PRODUCT / DESIGN。

## 职责与实现

- AuthController → IdentityService / TokenService / IdentityMapper：注册、登录、刷新轮换和退出。
- AccountController 处理本人资料/贡献资格申请，AdminIdentityController 处理用户、角色及资格审批。前端 AuthView、ApplicationsView、modules/admin 与 session store 消费这些接口。
- 主要表为 sys_users、角色/权限关联、sys_role_applications、auth_refresh_tokens；会话绝对期限由 V3 扩展，字段以当前迁移及 Mapper 为准。
- 资格申请：ApplicationsView/RoleApplicationDetails提供本人记录详情、明确申请人/编号和状态刷新；AdminApplicationsView复用详情并按ALL/PENDING/PROCESSED服务端筛选、同步分页总数与审批后页码。筛选参数定义在IdentityDtos.ApplicationFilter；Mapper的APPLICATION_WHERE由列表与count共用。ApplicationsView.test覆盖详情、换号清理、筛选页码及异步旧结果；IdentityIntegrationTest覆盖真实SQL筛选/总数/归属/无权/无效参数。
- 管理列表可保留本人申请供只读查看；AdminApplicationsView按userId与session.user.id识别本人，禁用本人待处理记录的处理入口、显示其他管理员处理提示，详情也不提供自审动作，select/decide仍防御性校验。审批错误保留在审核弹窗内并滚动/聚焦提示、保留处理意见；AdminUsersView的角色保存错误同样在角色弹窗内展示。两页以类型明确的计算属性/格式化函数读取选中用户名、说明和状态。ApplicationsView.test覆盖本人禁用及两个弹窗的失败提示；e2e/applications.spec.ts包含合成只读列表/409/403界面响应验证与真实新申请审批回归，后端自审409由IdentityIntegrationTest专项验证。

## 必须保持的规则

注册分配 LEARNER；贡献资格可申请，REVIEWER/ADMIN 显式授权；管理员不自动具备专业审核权。密码规则查看 PasswordPolicy 与前端 passwordPolicy.ts，不能只调整页面提示。

短期 JWT 由内存客户端持有，刷新令牌以 HttpOnly Cookie 传输、数据库保存哈希并轮换；固定登录链最长30天。refresh/logout 校验 Origin 与 CSRF 请求头；禁用、轮换重放等涉及令牌即时失效，不能只检查 JWT 签名。

## 契约与回归

接口组：`/auth/{register,login,refresh,logout}`、`/me`、`/me/role-applications`、`/admin/users`、`/admin/role-applications`；精确方法/字段看三个 Controller 和 IdentityDtos。

修改此模块影响全部需要鉴权的业务。验证普通用户越权、他人对象、自身角色修改限制、刷新重放、边界到期、跨账号旧请求及双标签状态。Java 四个身份测试类、前端 client/access/passwordPolicy 测试是直接入口；浏览器按场景选择 account.spec.ts 与 personal-center.spec.ts。身份代码变更使用全业务自动回归计划，历史通过数不代替本次验证。
