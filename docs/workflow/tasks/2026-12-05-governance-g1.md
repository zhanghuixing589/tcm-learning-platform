# G1开发与验收记录（2026-12-05，已完成）

## 最终交付

- 用户授权范围内的G1已完成：帖子/评论固定版本举报、本人记录/详情、同版本案件归并、当前细权限治理只读待办/详情。V27已应用，110业务表/27迁移；旧无版本举报保留LEGACY_UNBOUND。工作空间提供我的举报/治理待办，正文及可见评论提供举报入口。
- 边界：没有裁决、处罚、申诉命令、风险规则、普通用户建圈、旧ARTICLE新审核或文章转来源；G1仅举报受理，不称完整治理闭环。举报不消耗发帖额度，独立举报频率阈值未新增。
- 当前codex/governance-g1 / aed208bc，开始前7份计划/入口改动保留；未暂存、提交、推送。新增合成测试账号、帖子与举报留存，不清理旧账号/数据，不改变网络/TLS/凭据或MinIO原卷。

## 最终分次验证

| 检查 | 本次实际结果 | 日志（ignored runtime/governance-g1下） |
| --- | --- | --- |
| 增量选择 | PlanOnly -Base main要求全后端、全前端/构建、AI及workflow；missingCoverage为空 | plan-final.log |
| 完整后端 | 296项全部通过，0失败/错误/跳过，30:35 | backend-full.log |
| 自审NUL边界 | 原实现把首尾NUL规范化后接受，HTTP预期400实际201，真实RED；仅G1服务在规范化前拒绝，未改通用ContentSupport | nul-red.log |
| 最终后端补测 | G1集成6项＋真实并发/回滚3项共9项通过，59.558秒 | backend-delivery-followup.log |
| 前端 | 完整67文件316项通过；类型夹具/焦点修正后相关29项，最终原因文案调整后5项及vue-tsc/Vite通过 | frontend-full.log、frontend-final-followup.log、frontend-delivery-tests.log、frontend-delivery-build.log |
| AI | 62通过/10跳过，保留既有Starlette弃用提示；不代表真实模型或转换器专项验收 | ai.log |
| 工作流 | 73断言通过，新增共享消费者包含G1三个后端专项 | workflow.log |
| 打包 | JDK17 Maven -B -DskipTests package成功，7.270秒；此命令不执行业务测试 | package.log |
| 最终Edge | 3项一次全部通过，26.2秒：G1受理、P6旧token/refresh、P5圈子与置顶/撤权 | browser-final.log、browser-final-results.json |
| 运行与产物 | dev.ps1恢复5177/8085/8004三端readiness，重复start确认同一服务；248生产class逐字节匹配、V27匹配、462生产输入和225后端/测试输入保持最终验证版本 | services-start.log、jar-verification.json、final-runtime.json |

完整296项通过后，代码只增加G1举报说明的原始NUL校验，并补该HTTP用例；修改范围仅CommunityReportService与CommunityReportIntegrationTest，记录在post-full-scope.json，完整回归前指纹保留在*-full-inputs.json。最终9项补测覆盖当前G1服务，其他共享实现/依赖/迁移未变；不把分次结果改写成“最终297项一次全绿”。前端同理保留完整316项及后续专项证据。

首轮Edge中G1和旧token两项通过，圈子用例因同名主标题/延伸阅读标题触发严格定位冲突；截图/trace/JSON与browser.log保留。仅把既有用例标题定位限定level:1，未改业务逻辑；随后三项补验全部通过。新G1场景验证真实帖子/评论举报、本人隔离、同版本多人聚合、固定原文、旧表单409保留输入、ADMIN不自动获权、撤权旧token和页面拒绝。桌面/390px案件与冲突表单截图已目视检查，无整页横向溢出，页面异常收集为空。

最终JAR SHA256：67f87c570fda99885d8508973adf53bbacb97c237cf1629824a392bc6f49113f。没有新增全量E2E、真实模型调用、生产部署或全系统交付声明。

## 本次差异审查与交接

已核对账号升序→分区→资源→评论→案件锁序、当前权限与重放、固定版本/错对象复合外键、legacy兼容、独立分页、本人视图无他人材料/目标正文、无处置写路由、完整事务回滚、前端身份/权限/目标晚到响应、弹窗错误与焦点、迁移数量基线和契约/索引/策略同步。最终未发现剩余可操作问题。残余功能边界为G2—G6与专业增强，旧ARTICLE继续历史可读/裁决暂停。

运行入口：http://127.0.0.1:5177；已登录用户在帖子/评论举报，工作空间进入我的举报；拥有当前community:case:manage的用户进入治理待办。无默认新管理员或修改既有账号。下一包为G2a/G2b的决定、通知与申诉；本轮不自动开始。

---

以下保留实施中的检查点与首轮失败。

- 用户已明确开始开发G1。当前codex/governance-g1，基线main/aed208bc；保留开始前7份计划及入口文档，不提交推送。
- 范围：固定版本帖子/评论举报、本人记录、同版本案件、治理只读待办。无裁决/处罚/申诉命令，不开放建圈或旧ARTICLE审核。
- 已核对当前公开版与评论可见性、账号/分区/资源锁、幂等回执和V26细权限。先增加HTTP行为测试记录RED，再追加迁移与实现。
- 接口提案：POST /community/reports；GET /me/community/reports及/{id}；GET /community/governance/cases及/{id}。ID字符串、UTC时间、分页和错误沿既有契约。举报不消耗发帖额度，本包不擅自新增举报频率阈值；正文始终来自服务器固定已公开修订，不采信客户端快照。
- 本包后续开发/测试/失败/证据继续更新本记录；当前尚未验证实现，不计交付。

## 当前实现与分次证据

- V27已由测试应用到本地开发库及隔离迁移schema；只追加迁移，旧举报保留未绑定标记。新增cases/events两表后110业务表/27迁移，相关历史升级测试只更新“migrate latest”的数量断言，固定V25/V26检查保留。
- RED首轮夹具方法名post遮蔽MockMvc静态导入导致编译错误，重命名publishPost后HTTP用例真实失败（无举报路由）；前端按钮用例真实失败。日志red.log、red-http.log、frontend-red.log分别保留，不把编译错误当业务RED。
- 首轮后端5集成通过/迁移一项夹具外键失败；补齐新合成community_post_profiles后最终三个G1专项10项全通过（2:55），backend-followup.log。包括同版本两举报人并发、同键并发、全部写入后故障回滚及原键恢复。
- 前端4文件29项通过，完整67文件316项通过；随后vue-tsc发现测试中as never赋值后直接访问permissions的收窄错误，已改为替换用户快照；另自审修正提交错误后的焦点需先恢复控件可用状态。接下来定向补测与最终构建，不把完整316项称为修正后全量新跑。
- workflow73断言通过，AI62通过/10跳过（保留既有Starlette提示）。完整后端正在执行；G1 Edge场景已创建和发现，尚未执行。未打新JAR、不冒用旧服务验证新接口。
