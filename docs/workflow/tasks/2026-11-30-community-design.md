# 科普社区目录重构

- 授权：用户要求“继续下一个科普社区页面的重构”，沿用本聊天全站设计图第04页及已认可首页/知识/科普中心风格。
- 基线：main/c7ae7079。开始前账户、导航、首页、知识、科普中心与社区等已有未提交修改全部保留；本轮不提交推送。runtime/community-design/baseline.diff为社区既有改动快照。
- 边界：/community发现首页，紧凑三栏、分区导航、类型标签与发布、搜索排序、连续内容流、真实分区话题和本页分享者。不更改后端/API/权限/迁移，不重构分区治理、编辑器或阅读详情；PostFeed/PostCard的紧凑呈现用可选参数隔离，默认分区消费者保持。
- 设计取舍：移除旧欢迎横幅。原图推荐/关注流/热门榜尚无接口，改用现有全部内容/科普文章/学习讨论及最新发布/最近回复。右侧按实际分区顺序显示话题与成员数，不把它称热榜；作者仍明确来自当前页，不添加虚假关注关系、角色或封面。
- 真实环境：浏览器当前146条内容、9个根分区，与旧记忆“2条”不同；以本次实际页面为准，不清理或改写数据。
- 验收：原有类型/搜索/排序/分页、筛选失败重试与晚到响应不回归；分区/作者/评论/阅读入口可达；权限控制发起讨论与文章工作空间；资格入口不恢复。桌面/手机无整页横向溢出，大量分区可搜索/局部滚动；错误和空态可识别。
- 测试：已运行test-changed -PlanOnly，runtime/community-design/plan-before.log。工作区计划含旧任务全栈变更，本轮只涉及前端呈现和已有请求消费者；运行相关前端行为测试、完整前端与生产构建，浏览器真实跨页/分区及五尺寸。无需启动外部服务或跑全后端/AI/全业务E2E。
- 进度：本轮实施、验证及差异审查完成，待用户视觉验收，不自动进入后续页面。

## 修改与兼容

- CommunityListView.vue：新增community-design-v4范围、紧凑标题、发布slot及CommunityTopics；保留原sectionTree/latestRequest/权限检查及D21工作空间入口。此前CommunityListView已有资格入口调整，本轮保留，没有按HEAD恢复旧申请入口。
- PostFeed.vue：新增可选compact和actions插槽，labels包裹span以便紧凑视图保留无障碍名称，compact搜索按钮为“搜索”；实际form/submitted/load/requestedPage与旧响应保护原样保留。
- CommunityPostCard.vue：新增可选compact，在作者行显示实际内容类型；置顶信息保留；原头像/昵称主页链接、PLAIN_TEXT/MARKDOWN摘要、互动与分区链接保留。该文件此前头像链接等改动没有覆盖，不计作本轮新增。
- 新增CommunityTopics.vue：复用已经读到的groups，前四个根分区与真实成员数，加载/失败/空态，全部分区锚点。未新增请求，不读取额外作者资料，不伪造关注按钮。
- 新增community-center.css：仅community-page.community-design-v4作用域。桌面174px/弹性流/232px；1100以下辅助栏下移；768以下导航局部横向滚动和单列，500以下搜索独行。没有修改旧community.css/community-experience.css或全站页头，分区/编辑器/阅读器默认呈现保留。
- CommunityListView.test.ts扩展原有资格两态与紧凑配置；新增CommunityTopics.test.ts两项；communityUi.test.ts补compact插槽/搜索/排序/分页联动，其余历史用例保留。
- 同步DECISIONS D26、PRODUCT/DESIGN/MODULE_INDEX、docs/modules/community、根开发状态和design-qa；无新API/表/测试策略依赖，contracts及Test-Policy不变。

## 命令与结果

命令工作目录均为项目根；日志位于runtime/community-design/。复用原5177/8084/8004服务，无重启/外部服务启动。Node22、现有锁文件/配置不变。

| 命令/检查 | 结果与边界 |
|---|---|
| `./scripts/test-changed.ps1 -PlanOnly` | 前后各一次，退出0，plan-before.log/plan-final.log。当前工作区有开始前身份/后端/契约变更，保守全栈计划不当作本轮执行；本次仅前端展示及其消费者，运行完整前端，未改安全/迁移逻辑。 |
| `npm --prefix frontend test -- --maxWorkers=1 src/modules/community/CommunityListView.test.ts src/modules/community/CommunityTopics.test.ts` | RED符合预期：旧欢迎标题和缺少Topics组件，red.log。 |
| `npm --prefix frontend test -- --maxWorkers=1 src/modules/community/CommunityListView.test.ts src/modules/community/CommunityTopics.test.ts src/modules/community/communityUi.test.ts` | focused.log中13通过/2失败；失败来自stub仅声明props数组，Boolean compact被保留为空字符串。改为compact:Boolean后用下方完整套件验证，实际组件本来已有Boolean类型；未改生产逻辑来迎合stub。 |
| `npm --prefix frontend test -- --maxWorkers=1` | 退出0，54文件248项，122.60秒；frontend-all.log。其后仅改CSS，不重复全量单元测试。 |
| `npm --prefix frontend run build` | 最终CSS修复后vue-tsc/Vite退出0，Vite17.50秒，build.log。 |
| `git diff --check` | 退出0，diff-check.log；仅既有LF/CRLF提示，不是格式失败。 |

## 浏览器验收与发现

- 从原科普页进入社区，读取真实146条内容与9个根分区。旧记忆仅2条不适用于当前库；未清理、改名或用新假内容替换既有记录。用户原标签转到基础知识分区后，另开独立验收标签，未将原标签回退。
- 真实上一页/下一页：第1/8页→第2/8页；类型切换回第一页。学习讨论当前为空，文章有内容；搜索“第24篇”去除两端空白后实际命中6条同名验收文章，分页1/1，最近回复可选，改不匹配词后空态且本页分享者清空。最初验收假定唯一标题，等待1条失败；实查六条不同ID同名，修正为实际6条，不算产品失败。
- 分区搜索“方剂”只剩全部内容/方剂学习，未知分区词显示无匹配；我的分区当前无加入，显示尚未加入，取消后恢复。话题卡片/分区入口通往真实基础知识页，默认compact=false，原分区布局未污染。
- 文章1085评论链接进入原详情并存在community-comments-1085锚点，作者主页2948可达；发起讨论打开原编辑器，未填写/提交。文章工作空间权限与路由由组件两态测试覆盖；没有发布、点赞、收藏、加入分区或修改账号权限。科普中心→社区往返正常。
- 手机初版复现旧CSS冲突：community.css的nav > div display:contents使flex实际子项仍为可压缩链接，文字挤成竖排；旧sidebar两列分配使搜索输入很窄，field:first-child grid-column跨列影响筛选。mobile-before-fix.jpg与浏览器computedStyle证据定位了确切规则。只在新页面增加作用域优先级及必要display/grid重置；最终导航高56px、链接至少74px、输入248px，手机可正常横向浏览分区。
- 最终390/768/1024/1280/1440的client/scroll分别375/753/1009/1265/1425，无整页溢出，viewports.json。手机分区scrollWidth1321>client335为设计中的局部横向滚动。截图community-mobile.jpg/community-desktop.jpg已目视对稿；浏览器默认尺寸恢复，独立/community标签保留供用户查看。
- 最终浏览器error日志为空（browser-errors.json），资格申请链接0；真实图像只有已有头像，不抽取或伪造封面。自动化精确label选择排序未命中时，依已观察DOM定位原select完成选择；不计为页面异常。

## 差异审查、未验证和下一步

- 对照baseline.diff、当前差异及新增组件/样式完成自审。既有PostFeed消费者使用默认参数，HTTP调用/分页/竞态逻辑未改；紧凑参数和CSS只用于发现首页。右栏复用当前数据且明确来源，原资格归属及权限条件保留；未发现本轮可操作问题。
- 未运行后端/AI/全业务E2E，未验实际发布、评论提交、治理、修改账号权限或未实现的推荐/关注流；这些不属于本轮展示改造。请求失败/重试/旧回写由原communityUi及新Topics状态测试覆盖，浏览器未人为中断服务。无修改依赖/配置/迁移，历史测试报告未刷新为本轮结果。
- 全部开始前修改保留，未提交推送。下一条动作：用户查看http://127.0.0.1:5177/community后给出本页反馈，仅定向调整；不自动重构用户主页、编辑器或治理。
# 2026-12-01 后续范围修正

D33按用户要求将社区改为帖子信息流和推荐/关注/最新/热门四标签。下文D26类型导航保留为历史快照，当前规则与验收见[本次任务](2026-12-01-community-social-tabs.md)。

