# 项目进度与关键流程检查（2026-12-05）

## 项目进度

结论：当前已实现的来源/知识、独立科普、社区基础及权限链路可跑通；不等于整个毕业设计系统已完成。

- 当前分支 codex/role-permission-p1，HEAD 5901aac6；既有大量未提交改动全部保留。本次不修改业务代码、不提交推送。
- 第一阶段身份权限、第二阶段来源与知识、第三阶段社区基础已有实现；角色权限P0—P6已完成本地开发测试库切换，当前数据库26个成功迁移、最新V26，旧REVIEWER权限数0。
- 独立科普已接入运营审核、范围专业审核、显式发布与下架复核。它不代表社区治理G1—G6或块级专业意见复用全部完成。
- 待开发/关闭：完整举报裁决申诉与圈子生命周期等G1—G6、旧ARTICLE新审核流程、学习内容医学审核与医学分类标准确认、RAG问答、学习测验、个性化推荐。个人知识库及社区关注/热门仍为待开放入口。
- 当前qa/learning/recommendation后端只有占位包；前端learning/personal-library使用StatusView。AI capabilities.generation返回available=false、MODEL_NOT_CONFIGURED；补模型密钥本身不能补齐尚未实现的RAG。

## 系统流程验证

### 环境与版本

- 首次误用dev.ps1 status被参数校验拒绝（脚本仅支持start/stop）；随后start发现进程记录失效。未原样重试，核对脚本按PID和启动时间识别进程的保护后，用dev.ps1 stop清理本项目记录，再start成功。没有发现业务代码故障。
- 最终入口 http://127.0.0.1:5177，后端8085、AI8004；前端HTTP200、后端readiness UP、鉴权AI readiness UP。原MySQL实例和MinIO存储继续使用，未改网络/TLS/凭据。
- 与12月4日验收manifest对比：447项生产输入完整集合一致（新增/删除/修改均0），JAR SHA256仍为734d8dce0a5d15b1cc947614bacfbe15d44c4a5f16f7c08ceb67c4604b025e9c。本次没有重新打包。
- 已运行scripts/test-changed.ps1 -PlanOnly，missingCoverage为空。计划对既有全部未提交改动保守要求全层回归；本次是进度和运行核查，生产输入未变，仅重新运行下列真实浏览器链路，不把计划预览算作测试通过，不宣称本次全后端/前端/AI套件通过。

### 本次Edge结果

在frontend目录执行：

```powershell
$env:E2E_EVIDENCE_ROOT='../runtime/progress-check-2026-12-05/browser-evidence'
npx playwright test e2e/source-reading.spec.ts e2e/science-workflow.spec.ts e2e/community-role-permission.spec.ts e2e/role-permission-final.spec.ts e2e/community-social-tabs.spec.ts --workers=1 --output=../runtime/progress-check-2026-12-05/playwright
```

6项全部通过，3.0分钟，退出码0：

| 场景 | 本次结果 |
| --- | --- |
| 本圈负责人、独立全站置顶、撤权与旧文章控制 | 通过，28.6秒 |
| 社区只展示帖子，关注/热门待开放不沿用旧列表 | 通过，5.7秒 |
| 旧角色无权，旧token随角色变更，refresh不能恢复已撤权限 | 通过，6.5秒 |
| 科普投稿→运营审核→专业复核→显式发布→阅读→下架→独立复核→显式恢复 | 通过，36.2秒 |
| PDF/DOCX/TXT真实混合处理、阅读单元能力、仅预览公开访问 | 通过，42.7秒 |
| 精确摘录持久化、六类知识表单保存、独立提案发布且不污染作者草稿 | 通过，41.6秒 |

范围：创建新合成账号/资料，已有demo_learner仅用于信息流登录浏览；没有为验证重置或改写既有账号。新增合成数据未清理。截图和移动端断言由现有场景产生，本次未进行全站视觉审计。

### 未执行与限制

- 未重跑全量单元/集成测试、全量E2E、构建或真实模型调用；12月4日历史后端首轮286项285通过/1夹具失败、修正后12项补测通过，不能改称本次全量全绿。
- 未提供SOURCE_DOC_ACCEPTANCE_FILE，本次不主张真实二进制DOC验收；也未重新验收所有EPUB/压缩包边界。
- 未重新逐项验证全部个人中心、资格申请、通知和后台页面；当前6项通过只证明所列命令、输入、版本及本地环境。
- 社区治理、问答、学习和推荐的设计表/路由/权限不等于对应业务已实现。下一业务阶段按既定计划从社区治理G1开始，后续再进入检索问答、学习与推荐；本次不自动开发。

## 证据与交接

本次原始日志与无凭据摘要：ignored runtime/progress-check-2026-12-05/{browser.log,playwright-results.json,start.log,health.json,database-check.json,artifact-check.json,input-comparison.json}。PlanOnly输出为runtime/progress-check-plan.log。信息流固定截图目录为runtime/community-social-tabs，其余截图在本次browser-evidence。

本次仅新增本检查文档并在DEVELOPMENT_STATE顶部建立入口；不改旧验收日期及事实。差异审查限本次文档，未扩大为全部遗留修改的代码审查。
