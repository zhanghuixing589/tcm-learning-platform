# 社区只保留五个目的分区

2026-11-30，用户明确只保留图片中的知识讨论、学习心得、资源分享、学习求助、文化随谈。

## 实现与兼容

- V15追加迁移，将LEGACY分区设为ARCHIVED/active=0并增加版本号；不删除任何资源、修订、成员、事件或原分区外键。旧链接仍可阅读，不能新发讨论/文章/回复；旧内容不猜目的、不自动重分类。
- CommunitySectionRepository.list改为PURPOSE；社区首页、sectionTree、讨论SectionSelect和文章选择器共享API，仅显示五目的。详细读取保留旧ID。
- CommunitySectionsAdminView移除新增表单及按钮，保留现有五区资料/启用/排序维护。旧管理员创建API暂保留契约兼容，新建LEGACY不在当前目录展示；不将此轮声称为旧治理API全面下线。
- 话题后台五目的说明更新。独立话题页与版本化Tag仍属下一批。
- 原测试发布夹具从study改为purpose-discussion；保留专门的旧分区只读断言及历史迁移study数据。

## 验收

预览runtime/community-purpose-plan.log；变更仅触及社区目录/迁移与关联发布调用者，不重跑无关来源存储或AI。保留全部前轮修改，未提交推送。

### 本次证据

- 首轮目录/话题和身份5项通过；扩展4类59项中52通过、7失败，定位隐藏容器状态冲突。失败日志community-purpose-regression.log保留。
- 修复V16后同命令覆盖话题、身份、讨论、文章、知识和个人中心：64项全部通过，零失败/错误/跳过，4分58秒；runtime/community-purpose-final-backend.log。
- 前端初轮4文件30项通过；最终管理页/分区概览2文件3项通过，最终vue-tsc/Vite构建通过（Vite46.43秒）。日志runtime/community-purpose-{frontend,frontend-final,build-final}.log，不拼成单次完整前端通过。
- 实际计数：五个PURPOSE启用，九个LEGACY归档，一个隐藏内部容器停用且FORMAL。community-purpose-section-counts.txt。
- resourceId<=1085范围的187资源、198修订和153帖子档案与前批部署前SHA及数量一致；community-purpose-data-after.json对比community-topics/data-after-deploy.json。分区本身状态/版本按本次要求变化，不宣称全库不变。
- 未重复全AI、完整后端或全量空库建表；实际既有库14到15到16升级成功。此前Windows空库独立表文件占用不在本次声称修复范围。
- JDK17 Maven -DskipTests package成功（23.063秒，仅打包不计测试），dev.ps1恢复5177/8084/8004成功；community-purpose-{package,start}.log。
- npm --prefix frontend run test:e2e -- e2e/community-five-sections.spec.ts：独立headless Edge，1项通过（30.4秒）。导航含全部内容+五目的、知识讨论跳转、发布选择器精确五目的且可选学习心得、1440/390无页面溢出、pageerror为空。未发布内容或修改账号。用户IAB已在登录页，没有代输凭据。
- 自审确认目录消费者、写入守卫、归档兼容及内部身份校验；V16只恢复精确系统容器，不放宽保留身份检查。git diff --check退出0。旧管理员创建API保留是明确兼容边界，不宣称旧治理全面下线。

## 回归发现与修复

初轮目录/话题/身份5项通过，但扩展回归发现隐藏的legacy-content内部容器被V15一起归档。CommunityArticleRepository.systemLegacy严格要求FORMAL/active=0，故文章草稿返回409；这是本次迁移影响，不归因环境。V15已执行，遵守追加迁移约束，不回改它；新增V16仅恢复精确系统身份（BINARY编码/名称、parent/owner/creator为空）的隐藏容器FORMAL。不将用户相似名称的分区当系统容器。其他LEGACY保持归档。失败日志community-purpose-regression.log保留。
