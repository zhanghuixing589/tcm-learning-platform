# P6 开发测试库切换契约

2026-12-04，D38。此前P1—P5记录保留为阶段历史；最终规则以本契约为准。

- V26只追加迁移，不更改旧版本：保留REVIEWER字典/账号历史身份，但其权限模板清空；所有角色不再经contribution:submit或community:moderate获权。旧权限字典保留供历史审计，不作为运行兜底。
- 旧ARTICLE列表/详情改为community:article:history，默认仅CONTENT_OPERATOR持有。专业/治理/ADMIN不默认取得该权限。领取/决定仍返回409 ARTICLE_REVIEW_PAUSED；历史可读不等于可裁决。作者仍按自己的对象权限读取投稿。
- 专业授权管理只接受PROFESSIONAL_REVIEWER身份；来源/知识/科普继续叠加操作、领域、状态、有效期与回避检查。过渡REVIEWER不能代替专业身份。ADMIN仍不能自授权。
- 贡献入口仅识别source:submit、knowledge:submit、science:submit及独立community:article:submit；旧宽权限不提供前端可操作能力。路由和导航同步新历史权限。
- HTTP路径、请求/响应DTO、分页、版本参数不变；无新业务写API。旧ARTICLE新流程、学习审核和医学分类标准确认保持显式未实现，由原后续业务承接。

## 显式本地命令

`scripts/role_permission_cutover.py plan --plan runtime/<本轮目录>/mapping.json` 生成不覆盖的SHA256清单，含全部账号ID、现角色、预期目标角色、状态/角色关系/专业范围摘要，以及全部来源的SOURCE保留决定，不含凭据、用户名、正文或材料原文。

`apply --plan <同一文件> --actor <未被映射的ACTIVE管理员ID> --confirm-test-data` 仅在本项目私有MySQL及停写后执行，要求V26已成功。只给既有REVIEWER补内容运营；已有当前有效专业范围时补专业身份，不修改授权记录。保留其他角色及密码。每个账号和批次均审计；事务内按账号锁、摘要和预期状态校验，过期计划失败回滚，不部分执行。同批次重复执行为无操作，不覆盖后续撤权。

`rollback` 参数相同。仅移除本批补入且关系摘要仍未改变的角色；若此后禁用、修改专业范围、重新授撤角色，则拒绝整个回退，不恢复已撤权能力。保留内容、专业/业务决定、审计、新表和权限字典，不恢复旧权限模板。已回退批次不可重新apply，须生成新计划。该回退允许临时减少可写能力，并不是撤销已发生的业务决定。

真实部署环境没有得到本次开发测试数据授权；不得照搬账号映射。
