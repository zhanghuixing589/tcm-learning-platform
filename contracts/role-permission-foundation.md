# P1角色权限基础兼容契约

2026-12-01。对应角色权限设计D34与实施计划P1；本契约只描述本阶段实际变更。

## 角色接口

- `GET /api/v1/admin/users`的role保留ALL/LEARNER/CONTRIBUTOR/REVIEWER/ADMIN，新增CONTENT_OPERATOR/PROFESSIONAL_REVIEWER/COMMUNITY_MODERATOR。q/status、分页、总数和权限保持不变。
- `PUT /api/v1/admin/users/{id}/roles`仍接收`{roles:string[]}`，最多7个唯一角色（六个目标角色及一个兼容旧角色）。服务端始终保留LEARNER，未知/null/空集合返回400；无角色管理权限403；修改本人管理角色仍409。
- REVIEWER仅允许原本持有者保留或移除，不能通过此接口给此前未持有者新授该角色，返回400 VALIDATION_ERROR且整次操作不写入。旧字典、权限与既有账号不由迁移批量删除或重新授权。
- 返回User.roles/User.permissions继续string[]；本人资料显示完整职责名称，公开用户资料维持LEARNER/CONTRIBUTOR白名单。

## 权限模板与阶段门禁

V18只追加三个角色及11项细权限、角色模板映射，不修改sys_user_roles。旧CONTRIBUTOR新增source:submit/knowledge:submit/science:submit作为待接入权限；原contribution:submit与旧文章投稿兼容不变。新运营者、治理员和专业审核员只获得对应新字典权限。

P1不把现有knowledge:review、community:moderate或system管理权限授给新职责角色。尤其knowledge:review尚未叠加专业范围，新PROFESSIONAL_REVIEWER对该权限的目标映射在P2范围门禁接入时才激活；source/science新权限本阶段没有对应新增业务入口，不代表可审核、可投稿或可发布。

## 会话和客户端

继续使用当前每请求读取数据库权限，不向JWT写入角色。角色撤回后旧access token对受限操作返回403，正常登录会话与refresh保持有效并返回最新权限，30天绝对期限不延长。

管理页面在同账号权限变更时丢弃旧列表请求并关闭/清空角色编辑器。角色写入403不重试、不自动刷新重放写请求，关闭失效编辑器并重新读取本人权限；普通400/409等失败继续在弹窗内显示并保留输入。跨账号与退出的旧请求继续由现有会话epoch隔离。

本阶段不增加专业授权申请、科普实体、治理案件或圈子管理员全局角色。
