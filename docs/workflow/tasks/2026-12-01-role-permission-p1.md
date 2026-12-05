# P1角色权限基础与客户端兼容

2026-12-01。状态：P1实现与必要验收完成，未进入P2。依据[计划P1](../../superpowers/plans/2026-12-01-role-permission-plan.md)及[既定设计](../../superpowers/specs/2026-12-01-role-permission-design.md)。

## 范围与实现

- 在codex/role-permission-p1分支工作；开始前所有设计、P0及索引文档改动保留，未提交推送。
- V18追加三职责角色、11细权限和模板，不迁移用户角色、不修改旧迁移、不扩大ADMIN。新专业角色不绑定现有knowledge:review，避免在P2范围门禁前暴露宽审核入口；此映射随P2再启用。
- 角色筛选与PUT角色集合扩为六目标角色加旧REVIEWER兼容；服务端禁止新授旧角色，允许已有者保留/移除。LEARNER自动保留、未知角色400、本人管理角色修改409、权限403均延续。
- 前端共享职责名称，私人资格显示真实角色、公开白名单不变；后台旧角色新授禁用，同账号撤权清空旧请求/编辑器，角色写403不重试并重读本人权限。
- 复用现有JWT身份、每请求DB权限和refresh，不修改认证、会话30天期限、知识来源、科普或社区业务代码。

## 验证及失败历史

- 后端初始RED：IdentityIntegrationTest两项实际返回400而预期200，证明新角色及六角色输入未支持，runtime/role-permission-p0/p1-backend-red.log。
- 前端初始RED：两项失败，缺新角色和同账号撤权后保留数据；同时新测试用ElementPlus表格按钮触发了不完整测试行，改以明确夹具调用编辑动作，生产表格没有因此改动。
- 前端首次实现后2文件7项中6通过/1失败：关闭ElementPlus弹窗保留内部DOM，追加权限v-if卸载后2文件7项通过。后续补充的权限/公开身份用例纳入完整检查。
- 新迁移测试首次因测试方法缺throws编译失败，补齐声明；修正后RED两项均为expected7/but4，覆盖空库与V17升级，runtime/role-permission-p0/p1-migration-red-corrected.log。不把编译失败当作业务RED。
- scripts/test-changed.ps1 -PlanOnly后执行完整选中计划。身份、迁移、contracts及新Java测试触发全后端/全前端/AI与前端构建，不缩减安全回归。证据由runtime/workflow自动保存。
- 构建早期通过vue-tsc/Vite（Vite37.73秒），后续改动需以最终完整检查或重新构建为准，不提前宣称最终版本通过。
- 完整后端229项228通过/1失败，唯一失败是CommunityConcurrencyTest仍通过API新授REVIEWER；按P1规则改夹具为CONTENT_OPERATOR，保留原并发锁序意图。最终该类15项全部通过（Maven2:13，用例119.8秒），没有再修改后端生产代码或原样重跑全量。完整运行结果保留failed，不将两次命令合写成单次229全通过。
- 前端首轮完整62文件278项中277通过/1旧名片角色名称断言失败；恢复ProfileHero旧REVIEWER文案后62文件278项全部通过。其后收尾自审用新用例复现权限未变的refresh会误关编辑器，watch改为多源值比较，AdminUsersView五项通过；最终完整62文件279项和vue-tsc/Vite通过。
- 首轮Edge专项因ElementPlus隐藏原生checkbox不可见超时，trace确认原因后改点可见label并断言勾选状态，未增加超时。随后专项通过1项（32.2秒）；最终watch修正后又通过1项（总1.7分钟），包含旧token403、失效编辑器关闭和跨标签刷新。首次关闭上下文的清理错误同时改为allSettled，保留原失败记录。
- 首次新JAR启动发生本地MySQL TLS通信失败；测试期间另观察到JDBC读取等待。保留日志/线程快照，有界独立探针PREFERRED成功568ms、DISABLED成功7ms后，按dev.ps1恢复5177/8085/8004且readiness UP。只在探针连接中对比模式，没有修改运行TLS、SQL模式、全局网络或生产配置；尝试核对旧测试schema的停滞连接时命中0条，没有关闭任何连接。根因未确定，不宣称永久修复环境。

## 验收证据

| 检查 | 当前结果与证据 |
|---|---|
| 完整后端 | runtime/workflow/20261201-143108-515-a70e24a3/backend.log：229项228通过/1旧夹具失败；其余类包括19身份、26个人中心、6社区迁移及2新角色迁移均通过 |
| 失败类复验 | runtime/role-permission-p0/p1-concurrency-final.log：15通过、BUILD SUCCESS；后端生产代码相对完整运行未再变更 |
| AI | p1-ai-all.log：62通过、10跳过，1既有弃用警告；未改AI代码/依赖，结果继续适用 |
| 前端当前版本 | p1-refresh-red.log复现误关、p1-refresh-green.log五项通过；p1-frontend-complete.log最终62文件279项全通过（313.05秒）；p1-build-complete.log最终vue-tsc/Vite通过（Vite38.55秒） |
| JAR与本地服务 | p1-package.log：BUILD SUCCESS，1:10；p1-start-after-probe.log：三端5177/8085/8004已就绪 |
| 最终真实Edge | p1-browser-complete.log：1通过（总1.7分钟）；新角色权限、隐私、撤权、双标签和390px无溢出；页面错误为空 |
| 已有数据范围核对 | p1-preservation.json：P0的891账号角色/状态与44来源已记录字段差异均0；只对这些ID/字段作保证，不扩大为全库不变 |

上述p1-*.log均位于runtime/role-permission-p0，为本轮延续使用的ignored任务证据目录；截图位于runtime/role-permission-p1，1280px桌面与390px手机已目视检查。p1-manifest.json保存生产文件指纹和分次验收口径；计划/契约/检查点链接与格式、git diff --check和本次差异自审通过，未发现未处理的P1代码问题。

## 专项与数据保护

新增role-permission.spec.ts使用独立rp_时间戳账号，仅seed-role-permission.py校验前缀和两个新ID后授予该次合成管理员。测试通过UI授予六角色，验证筛选、私人显示、公开白名单、旧token撤权、旧编辑器403关闭及跨标签refresh；不改既有账号，不通过给ADMIN附加专业权得到假通过。

下一阶段P2需落专业范围与来源/知识细权限；当前新角色不代表专业核验完成，也不代表科普/治理入口可用。

## 遗留与交接

P1无阻塞项。专业主题/操作/有效期、实际任命与职责材料等既定输入在P2或后续切换前核验，不由P1推定。当前新专业角色不持有knowledge:review；旧REVIEWER的已有权限继续兼容，未来收敛须按计划分包完成。MySQL偶发TLS通信的根因未定位，本次探针与服务恢复、各项验收成功不代表环境永久修复。

本次在codex/role-permission-p1保留全部前轮修改，未提交推送。JWT、session store、SecurityConfiguration、现有公开身份服务和来源/知识/社区生产代码均复用；仅在其相关测试补回归。下一条动作是按用户后续授权执行P2，不自动进入后续阶段。
