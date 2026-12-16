# Q1第一批Redis运行与配置

第四批（2026-12-14）：已加入双流消费者、SQL租约/心跳/重试/恢复、PEL接管与Lua安全裁剪；正式store/提交执行器尚未安装。两个jobs开关仍默认关闭；即使开启，当前也只运行relay/SQL意图维护，只有后续提供IndexScheduler.Work才启动执行消费。不得把运输成功或Python索引边界已存在当成产物READY。验收见[第四批](tasks/2026-12-14-q1-batch-four.md)。

新生成ACL增加固定脚本所需EVAL/EVALSHA/SCRIPT LOAD/TIME，Lua位于backend/src/main/resources/redis/trim-index-stream.lua。只有已知单group才执行Redis7 MINID近似有界裁剪，边界取24小时/last-delivered/最旧PEL的最小值；未知group返回-1。XAUTOCLAIM每次COUNT不超过两个空闲执行槽、min-idle 120秒，运输接管不会改变SQL活lease。参考[Redis XAUTOCLAIM命令](https://redis.io/docs/latest/commands/xautoclaim/)。本轮只在自有UUID容器生成新ACL，未刷新/重启本机正式实例，runtime/index-redis.env保持原样。

第三批接入说明（2026-12-14，本批验收完成）：业务批准/失效现在只在MySQL事务内保存意图；无代次不创建dispatch、不访问Redis。现有INDEX_JOBS_ENABLED仍默认false，本轮不改runtime环境文件或启用主站。后续显式启用双jobs开关时，IndexIntentMaintenance以独立线程每30秒规范化最多50条到期历史/等待意图，与relay及SourceScheduler独立；它不构建snapshot或执行模型/store写入。快照prepare供后续worker调用。完整进度见[第三批](tasks/2026-12-14-q1-batch-three.md)。

2026-12-11接入基础设施和Java连接层；2026-12-14第二批增加执行账本与SQL outbox→Streams投递组件（验收中）。仍无Streams消费者、业务缓存或索引worker；不能把运输成功当作任务完成。

## 本机使用

Docker Desktop引擎运行后，在项目根执行：

```powershell
python scripts/dev_redis.py start
python scripts/dev_redis.py status
```

start只启动tcm-learning-platform项目的qa-redis-cache与qa-redis-streams，不会启动/停止MinIO、转换器或其他服务。已有本地密钥复用，缺失时才生成；不输出密码。cache回环16379，streams回环16380；两进程/卷独立，后者AOF everysec、noeviction，缓存LRU/无持久化。镜像固定Redis7.4.9 linux/amd64摘要，ARM环境须先核对应平台镜像并补验。

```powershell
# 仅停止两个Redis容器，保留消息卷。
python scripts/dev_redis.py stop
```

不要用docker compose down清理整个项目，也不要用FLUSHDB/FLUSHALL操作已有实例。端口被其他程序占用时启动应失败，先核归属，不自动抢端口。

## 本地文件与应用接入

ignored runtime/index-redis.env保存AI_INDEX_NAMESPACE及两类INDEX_REDIS_*应用配置；runtime/index-redis/{cache,streams}.acl只有密码哈希。probe诊断密码也只在本地文件，环境导入明确排除PROBE_PASSWORD，不进入Java。不要发文件正文或密钥到聊天，不提交runtime。

Import-DevEnvironment.ps1按白名单导入，现有进程值优先。纯代码默认INDEX_REDIS_CACHE_ENABLED=false、INDEX_REDIS_STREAMS_ENABLED=false，不产生Redis连接；start生成的本地文件会把这两个连接开关设true，供下次dev.ps1启动加载。它们不等于INDEX_JOBS_ENABLED，当前没有消费代码。

修改本地连接密码后，先stop再start使Redis重新读取生成的ACL，再按scripts/dev.ps1重启需要加载新环境的应用进程；只编辑env文件不会更新正在运行的连接。不要删除Streams数据卷来轮换密码。

Java提供cacheConnectionFactory、streamCommandsConnectionFactory、streamBlockingConnectionFactory及对应StringRedisTemplate，调用者须显式Qualifier；BLOCK连接不共享native连接，不占缓存/控制通道。连接超时1秒、命令2秒、请求队列32，共享有界Netty资源。非回环Redis要求TLS，两类端点不能指向同一实例。IndexRedisStatus.check为显式有界诊断，不自动在业务读取/公共健康中探测。

本批未重启运行中主站JAR、未对主站库应用Q0的V34。后续开发通过scripts/dev.ps1管理应用，必须明确数据源与迁移范围，不能把旧运行实例当作当前新代码。当前Java接入以真实Redis连接测试及UUID库Spring上下文验证。

## 增量与真实验收入口

```powershell
# 预览保守覆盖，不启动服务。
./scripts/test-changed.ps1 -PlanOnly

# 显式真实Redis基础设施验收：会创建/重启/清理独立UUID项目，不重启本地正式Redis。
$env:TCM_Q1_REDIS_TESTS='1'
runtime/qa-q0/verified/Scripts/python.exe -m unittest discover -s scripts/tests -p test_qa_redis_infrastructure.py -v

# 应用上下文测试必须隔离MySQL，不直接运行旧test-backend入口。
./scripts/test-qa-isolated.ps1 -TestPattern 'cn.tcm.platform.qa.IndexRedisConfigurationTest,cn.tcm.platform.qa.IndexRedisConnectionsIntegrationTest,cn.tcm.platform.qa.RedisApplicationAvailabilityIntegrationTest'
```

真实Java连接测试只在本地连接实例写入UUID合成键并精确删除，不重启它们。基础设施故障测试用临时项目/随机宿主端口，重启后重新查询端口，清理仅自有项目/卷。未设置真实Redis测试开关时skip不计验收通过；完整记录、失败/补验及主库指纹见[本批记录](tasks/2026-12-11-q1-batch-one-redis.md)。业务重放/PEL与SQL lease/缓存SQL收益仍属于后续Q1。

## 第二批outbox与relay（2026-12-14）

IndexOutbox必须在调用者的业务事务中使用，写async_jobs和dispatch，不连接Redis。IndexDispatchRepository短事务先锁job再锁dispatch，发布租约30秒；释放事务后publisher创建从0开始的组并XADD，再按owner/version/有效租约确认SENT。失败按1/2/4/8/16/30秒退避；到期未领取的SENT或发布租约过期可重发，修复缺槽时用SQL state_version生成递增通知版本。它们不增加业务attempt，不负责执行/ACK。

INDEX_JOBS_ENABLED默认false，本批仅控制relay；还需JOBS_ENABLED=true、INDEX_REDIS_STREAMS_ENABLED=true及INDEX_CONFIG_HASH明确匹配SQL代次/namespace。INDEX_RELAY_DELAY_MS默认1000（1—60000毫秒）。这些字段可放ignored runtime/index-redis.env，导入时进程值优先，probe密钥仍禁止导入。当前没有安装config或代次管理HTTP路由，也没有接发布/失效入口，不要求你填写INDEX_CONFIG_HASH；本轮保留本地开关与模型Key原值，不启主站relay。后续代次服务准备好后再通过dev.ps1按审核过的配置运行。

真实运输故障验收使用专用入口：

```powershell
runtime/qa-q0/verified/Scripts/python.exe scripts/run_q1_dispatch_acceptance.py
# 完整后端覆盖，同样自动创建/清理独立Redis项目与MySQL库。
runtime/qa-q0/verified/Scripts/python.exe scripts/run_q1_dispatch_acceptance.py --test-pattern '*'
```

该入口临时给自有UUID夹具probe账号增加CONFIG SET，仅用于noeviction OOM和缓存淘汰隔离注入；不改变本地应用/probe ACL，也不把密码放argv。Java重启仅允许此UUID项目，动态端口重查；错误/中断前的XADD允许重复，SQL意图保留。结果见[第二批记录](tasks/2026-12-13-q1-batch-two.md)。V35/V36仅在隔离库验收，主站尚未迁移。

缓存淘汰隔离用例同样只给私有cache夹具probe临时增加CONFIG SET，调整内存后恢复，确认独立Streams记录仍保留。原生Windows MySQL的OS32/errno168迁移错误需按[工作流说明](README.md#原生windows迁移出现os32errno168时)使用专用Linux迁移补验入口，不反复重启本地Redis或修改历史DDL。
