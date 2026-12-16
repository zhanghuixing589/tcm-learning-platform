# 本机基础服务

Q1第二批真实投递故障入口为`runtime/qa-q0/verified/Scripts/python.exe scripts/run_q1_dispatch_acceptance.py`，创建独立UUID Redis项目/卷及MySQL库；停止/重启、缓存淘汰与队列OOM只操作此夹具，临时probe权限不改变下方本地应用实例。outbox/relay默认关闭，运行边界与证据见[第二批记录](../docs/workflow/tasks/2026-12-13-q1-batch-two.md)和[配置说明](../docs/workflow/q1-redis-configuration.md)。

Q1第一批Redis已实际接入（2026-12-11）：qa-redis-cache与qa-redis-streams归本项目，127.0.0.1:16379/16380、两进程/独立策略，Redis7.4.9固定镜像；`python scripts/dev_redis.py start/status/stop`仅管理这两个服务，密钥/哈希ACL由ignored runtime文件生成复用。Java连接和降级验收见[第一批记录](../docs/workflow/tasks/2026-12-11-q1-batch-one-redis.md)，配置/验证步骤见[运行说明](../docs/workflow/q1-redis-configuration.md)。这只实现基础设施/客户端，没有outbox消费者/业务缓存；下方“尚未创建服务”保留为此前设计快照。

用户确认将MinIO和未来需要的Redis归为Docker Desktop中的同一个`tcm-learning-platform`项目；每个服务各用独立容器和数据卷。既有MinIO项目保持不变；Q0另增可选qa profile，检索依赖验收使用独立临时项目，未自动并入现有运行项目。

Q1 Redis设计（2026-12-11，尚未创建服务）：计划增加qa-redis profile，两个独立Redis进程分别为cache（回环16379、LRU/64MiB、无持久化）和streams（回环16380、noeviction/128MiB、AOF everysec/独立卷）。本地沿上述tcm-learning-platform项目分独立容器，故障测试才用独立runId临时项目；不能用同一Redis的两个逻辑DB代替内存/淘汰隔离。Redis补丁版本/镜像digest实施首步实际核定，不用latest。凭据拟放ignored runtime/index-redis.env，ACL与BLOCK连接独立，真实验收仅清理自有namespace/组，禁止清空共享Redis。详见[Q1方案](../docs/superpowers/specs/2026-12-11-q1-index-execution-design.md)与[计划](../docs/superpowers/plans/2026-12-11-q1-index-execution.md)；本轮没有修改compose或启动命令，下面仍只适用于已存在服务。

项目根目录执行：

```powershell
python scripts/dev_minio.py start
python scripts/dev_minio.py status
python scripts/dev_minio.py stop
```

API：http://127.0.0.1:19000；控制台：http://127.0.0.1:19001；私有桶：`tcm-learning-sources`。

根账号仅初始化，应用身份只能访问本项目桶。凭据保存在被Git忽略的`runtime/minio.env`；`runtime/dev-minio.json`仅记录非秘密连接信息和凭据文件位置，不在聊天或文档中复制凭据。不要把`docker compose config`的完整渲染输出贴入日志，它可能包含环境变量值。

使用本机已存在并核实的MinIO RELEASE.2025-09-07T16-13-09Z镜像，compose固定digest；不是对“最新版本”的声明。数据卷为`tcm-learning-platform_minio-data`，不复用D:/minio/data或其他项目的卷。停止服务保留数据；不使用down -v或prune。已有卷而凭据文件丢失时，脚本拒绝自动重置。

启动会用应用身份写入、读回并删除本次健康探针，验证匿名对象访问403。其他对象和其他项目容器不变。

本设施部署不代表现有Java后端已切换MinIO。接入、历史文件校验拷贝和按fileId保留授权的迁移属于来源阅读改造后续实施；在完成前，当前站点仍沿原本地文件存储工作。


## Q0检索依赖profile（2026-12-11）

compose.infra.yml新增qa-chroma/qa-neo4j与独立卷，镜像按实拉摘要固定，端口仅127.0.0.1:18006/17687；不暴露Neo4j HTTP控制台。Chroma最终采用现有httpx实现REST v2薄客户端（1.5.9 SDK仅用于协议核对，不是最终依赖）；实际服务get_version返回1.0.0，这个API字段不当作镜像版本，镜像身份以digest为准；Neo4j实际版本见探针报告。

本次验收项目名tcm-qa-q0，只启动这两个服务，不管理既有MinIO/转换器。重启验收依赖前，在本地从runtime/qa.env载入AI_NEO4J_PASSWORD（不得回显），然后执行：

```powershell
. ./scripts/Import-DevEnvironment.ps1
docker compose -p tcm-qa-q0 -f infra/compose.infra.yml --profile qa config --quiet
docker compose -p tcm-qa-q0 -f infra/compose.infra.yml --profile qa up -d qa-chroma qa-neo4j
./scripts/probe-qa.ps1 -Mode IsolatedSmoke -Components chroma,graph -Python runtime/qa-q0/verified/Scripts/python.exe
# 只停止本次验收服务，保留其数据卷
docker compose -p tcm-qa-q0 -f infra/compose.infra.yml --profile qa stop qa-chroma qa-neo4j
```

不配置密码不能启动图谱认证服务；不使用NEO4J_AUTH=none。正式开发合并到既有基础服务项目时先确认端口与卷，不同时启动两套同端口服务。模型配置说明见[Q0配置补验](../docs/workflow/qa-model-configuration.md)。
