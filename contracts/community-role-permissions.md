# 社区角色权限兼容（P5）

## P6最终切换补充

2026-12-04 V26停用REVIEWER全部业务权限及community:moderate模板；ARTICLE历史查询改为内容运营的community:article:history，领取/裁决仍409暂停。独立置顶与本圈关系继续有效。下方P5旧角色兼容为阶段历史。见[最终契约](role-permission-cutover.md)。

2026-12-04 P6过渡更新：用户确认ARTICLE一般审核归内容运营、医学内容须专业复核；新流程接入前暂停旧领取与裁决，保留历史查询。适用下表当前行为；角色字典和旧权限未删除。

沿用统一`/api/v1`、字符串ID、Envelope、UTC和原分页/认证机制；既有DTO与路径不变。无新增建圈、案件、申诉或下架端点。

| 方法/路径或消费者 | 实时权限与归属 |
|---|---|
| PUT /community/sections/{sectionId}/posts/{resourceId}/pin | 精确本圈owner_id，或community:post:pin；账号有效、分区可写、帖子当前公开且属于该分区。正文作者不因拥有帖子获得跨圈维护权 |
| GET /community/sections及/{id} | canPin使用相同来源；canEditProfile仅本人负责人且分区可写，canManage仍按community:section:manage |
| GET /posts及/{id}、/resources/{id}内community、/me/articles的公开部分 | canPin使用独立置顶权限与精确圈子关系；Grantee.pinManager不代表旧文章审核或私人稿件访问权 |
| PATCH /community/sections/{id}/profile | 仍仅精确本圈负责人；description/rulesText/lockVersion，不开放重命名、任命、跨圈配置 |
| GET /reviews及旧ARTICLE详情 | 保留community:moderate受控查询及本人回避；不自动授予新角色历史私稿访问权 |
| POST /reviews/{id}/claim、/decisions（ARTICLE） | 原授权及本人回避校验后409 ARTICLE_REVIEW_PAUSED；已领取/旧表单/合法批准与退回均暂停，无任务/事件/版本写入。既有非法输入仍按原校验拒绝；来源/知识/科普流程不受此暂停分支影响 |
| /admin/community/sections、文本政策、话题及额度 | 保留community:section:manage（含文本政策）、community:topic:manage、community:quota:manage；配置权与治理权分离 |

置顶请求仍为`{pinned:boolean,lockVersion:int}`；成功返回原PinView，版本只在实际改变时递增。同状态且当前版本重复命令不增加事件；旧版本409。跨圈对象404，无关系/细权限403，认证失效401。服务端在账号和分区锁下重查关系与当前权限，旧JWT权限声明不能代替数据库授权；角色撤销、负责人撤销或禁用后旧表单失败。账号解禁不自动恢复负责人/成员关系。

V25只新增community:post:pin，并赋予COMMUNITY_MODERATOR及旧REVIEWER模板；后者用于保持原有置顶能力，未迁移账号。旧宽权限不再作为置顶OR兜底。ADMIN没有因此获得全站置顶或旧文审核，治理角色也不默认成为五个目的分区的负责人。

旧ARTICLE业务归属已确认，但逐账号映射与完整新流程尚未验收；旧权限保留且不得绕过暂停。分区/文本政策/话题/额度不因角色名字相近重新分配。既有文章不转为科普资源，审核历史不改写。完整G1—G6另按原治理计划实施，当前三项治理权限字典不表示对应业务端点已开放。逐项核实及准入见[P6清单](../docs/superpowers/plans/P6-migration-verification.md)。
