# Q0模型配置与后续补验

最新验收（2026-12-11 16:49）：用户确认Key完成后，ReadOnly返回两项MODEL_CALL_REQUIRED（预期），随后IsolatedSmoke两项READY/OK。text-embedding-v4返回1024维，耗时842ms；qwen-plus返回非空响应，耗时860ms，提供商返回输入16/输出6/总22 Token。嵌入用量未采集，费用未估造。证据runtime/qa-q0/17ce5feb-6d7b-42b0-a3e6-c794385dd619/probe.json；没有输出Key、向量或回答正文。本次仅验证依赖连通与响应结构，不证明检索/答案质量或业务首字性能。下文配置准备快照保留，待填Key状态已由本次验收取代。

2026-12-11：用户已确认阿里云百炼北京地域按量付费方案：生成qwen-plus（默认非思考模式），嵌入text-embedding-v4、1024维、cosine。非密钥参数已写入ignored runtime/qa.env；两个Key字段原本已有非空值，本轮原样保留，由用户自行核对或替换。用户完成Key配置并通知后才继续真实验收，本轮未发起模型调用，不把配置就绪记为验收通过。

## 1. 先确定两类模型

生成模型根据检索证据组织回答；嵌入模型将资料片段与问题转成向量。当前选型作为项目首版基线，尚未证明在用户中医资料上的效果最优；后续仍须评估检索命中、引用与拒答。两类模型使用同一北京地域、业务空间的按量付费API Key即可，也可分别配置Key。

在[百炼控制台](https://bailian.console.aliyun.com/)选择华北2（北京），开通服务后进入API Key管理，创建本项目的Key，确保可访问两个模型。使用按量付费Key，不混用Token Plan的Key及域名。Key创建后立即本地保存，不发聊天。[官方Key说明](https://help.aliyun.com/zh/model-studio/get-api-key)、[接入地址](https://help.aliyun.com/zh/model-studio/base-url)、[思考模式](https://help.aliyun.com/zh/model-studio/deep-thinking)、[嵌入参数](https://help.aliyun.com/zh/model-studio/text-embedding-synchronous-api)已于本轮选型时查阅；价格与可用性以后以控制台为准。

## 2. 本地填写

打开仓库根`runtime/qa.env`，仅核对或替换两个API_KEY字段。该文件已在Git忽略范围；只在本机编辑，不把真实密钥发到聊天或写进.env.example。已有Chroma/Neo4j和内部认证配置保留。当前模型参数如下，两个空Key在示例中仅为占位，不表示覆盖现有本地值：

```dotenv
AI_MODEL_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
AI_MODEL_NAME=qwen-plus
AI_MODEL_API_KEY=
AI_EMBEDDING_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
AI_EMBEDDING_MODEL=text-embedding-v4
AI_EMBEDDING_API_KEY=
AI_EMBEDDING_DIMENSIONS=1024
AI_EMBEDDING_DISTANCE=cosine
AI_PROBE_TIMEOUT_SECONDS=30
```

保存为UTF-8，名称和值不加引号、等号两侧无空格，同名字段只保留一行。两个Key可以填相同值。项目读取AI_MODEL_API_KEY与AI_EMBEDDING_API_KEY，仅设置DASHSCOPE_API_KEY无效。不要填入前端环境变量。

当前共享域名仍受支持；若采用控制台的业务空间专属API Host，可将两个Base URL统一替换为`https://你的业务空间ID.cn-beijing.maas.aliyuncs.com/compatible-mode/v1`，Key须归属对应空间。代码自行追加`/chat/completions`和`/embeddings`，地址不要重复这些结尾。已有进程环境变量优先于文件；修改后通过新CLI进程验证，运行应用要用dev.ps1按归属管理重启。当前不重启应用，避免未确认Key影响运行实例。

## 3. 执行补验

在根目录执行，Python环境必须已按ai-service/requirements.lock安装。当前本轮干净验证环境为`runtime/qa-q0/verified/Scripts/python.exe`：

```powershell
# 仅读取配置/状态，不向模型发送请求
./scripts/probe-qa.ps1 -Mode ReadOnly -Components embedding,generation -Python runtime/qa-q0/verified/Scripts/python.exe

# 显式发起每类一次合成小样；会产生提供商实际用量
./scripts/probe-qa.ps1 -Mode IsolatedSmoke -Components embedding,generation -Python runtime/qa-q0/verified/Scripts/python.exe
```

先由用户完成Key并通知，再执行上述命令。这里只选两个模型，不要求QA的Chroma/Neo4j容器已启动。只读时模型显示MODEL_CALL_REQUIRED、退出码1属于预期，不是实调通过。实调必须两个组件都READY/OK，嵌入实际维度1024、生成返回非空真实响应。报告只保存脱敏模型名/维度/状态/耗时/用量，缺失用量为unknown/null，费用不编造；完整证据在runtime/qa-q0/对应runId/probe.json。

缺配置、401/403、429、超时、错误维度要分别修复后补验，不自动无限重试。成功后仍不能说完整RAG已上线：Q1—Q4还要验正式索引、检索、资格重验、真实回答/拒答与引用。

## 4. 对索引代次的影响

首次模型和维度冻结后，按Q1建立真实代次。以后更换嵌入模型/维度/距离/切块规则必须新建代次并重建；AI_INDEX_GENERATION只是本地候选配置，MySQL活动head才是业务权威，不可只改环境变量就混用旧向量。
