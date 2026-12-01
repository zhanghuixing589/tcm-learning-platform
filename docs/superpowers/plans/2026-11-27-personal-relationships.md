# 个人主页与人物关系实施计划

目标：按已确认方案完善人物关系；本会话直接实施，不提交、不推送，不启动子代理。

## 顺序与验证

- [x] 后端：PersonalCenterIntegrationTest 新增第三人查看关系、相对访问者状态、隐私/登录/分页/失效账号测试，先验证新路由返回404；PersonalCenterController 新增 /users/{userId}/{following|followers}，PersonalCenterService 分离 viewer/owner 并保留 /me 兼容。
- [x] 前端：增加 FollowButton.vue、RelationshipList.vue 及行为测试；复用现有 PublicUser、分页和 latestRequest。验证回关、自己不显示按钮、末页归零、切主页/账号时丢弃旧回写。
- [x] 页面：AccountView 与 PublicProfileView 接入共同关系面板；ProfileHero 紧凑布局与关系入口，公开发表继续只读正式版本；社区作者头像补链接。
- [x] 样式：沿现有 tokens 调整 account.css，压缩名片、减少未开放预告、优化桌面与390px布局；不改全站首页。
- [x] 验证：scripts/test-changed.ps1 -PlanOnly 后执行合并必要计划；前端 npm test 与 npm run build，后端全部测试由契约/测试变更保守选择。定向浏览器核验三账号关系链、隐私、失败、返回与移动端。
- [x] 交付：自审diff与调用者；同步contracts、模块索引/文档、DESIGN、DECISIONS与DEVELOPMENT_STATE，准确记录通过、失败及缺口。

契约：新增GET沿既有PageResult与Relationship DTO，page=1/pageSize=20/q可选、ID字符串。须登录且owner有效，关系布尔值相对于viewer；不增加表、不开放私人资源、不更改关注写入的幂等/锁顺序。错误沿400/401/404，旧/me接口兼容。
