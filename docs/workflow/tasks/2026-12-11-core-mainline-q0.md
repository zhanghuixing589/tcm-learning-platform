# 核心主线接续与Q0现状核验

日期：2026-12-11。决策D43：用户明确先完成核心主线，其他工作后续完善。分支codex/governance-g4，HEAD aed208bc；保留全部既有修改，不提交推送。

## 范围与顺序

按[交付计划Q0—Q4](../../12-后续开发与软件交付计划书.md)推进检索、方剂文本识别、真实问答，再学习测验、推荐与必要集成交付。G5/G6及完整专业治理增强延后，需求未取消；既有专业待处理、私有权限、固定版本及来源资格规则继续生效。方剂识别沿原文本解析/别名/规则候选设计，不自动扩展为图片OCR。

## 本次已经核对的代码事实

| 入口 | 当前事实 |
| --- | --- |
| backend/.../qa与frontend/src/modules/qa | 后端只有分层目录，前端只有.gitkeep，没有问答业务或页面 |
| SourceJobs.claim | 当前领取PARSE、BUILD_READER、SCIENCE_PROCESS；VECTOR_INDEX/GRAPH_SYNC/REMOVE_INDEX未被该链路消费 |
| ai-service/app/main.py | capabilities始终返回generation.available=false；配置密钥也不能代表生成链路已实现 |
| ai-service/app/core/settings.py | 已有模型名、密钥及超时配置入口；尚无完整嵌入维度、集合代次配置 |
| ai-service/pyproject.toml及requirements.in/requirements.lock | Python要求>=3.11,<3.12，依赖使用in/lock；不存在requirements.txt，本次未修改依赖 |
| database/检索投影设计.md | 已定义Chroma代次/版本元数据及Neo4j证据边、受控Cypher；这些是设计，尚未核验实例可用 |

## 下一条具体动作与验收条件

1. 定向读取现有问答/内部契约、qa/async_jobs/索引与证据表、PublishedKnowledge有效性入口，明确现有模型能否支持固定版本引用和索引任务。
2. 形成Q0具体设计与实施计划：Java负责身份/任务/证据复核，Python负责索引/检索/生成；独立索引worker、租约/旧回写防护、代次切换和故障状态写清楚。
3. 核验本地配置是否存在及服务可用性，仅记录配置状态，不输出凭据；确定模型、嵌入维度、集合代次、Chroma/Neo4j实际连接和依赖锁。未知输入单列，不伪造默认已可用。
4. 进入实现时先预览test-changed -PlanOnly；接口同步contracts/DTO/前端类型，新增测试纳入策略。最小验收覆盖有效发布→实际索引→检索→服务端证据重验，随后真实生成、引用、拒答与停止；不以固定回复或健康检查替代。

## 当前验证边界

本次仅完成开发顺序调整和只读代码核验，未实现索引/检索/生成，未安装依赖、调用模型、启动外部服务或新增迁移；不把历史G4测试转记为Q0通过。文档引用与差异格式单独检查，后续实际命令和失败/阻塞记录追加于此。
