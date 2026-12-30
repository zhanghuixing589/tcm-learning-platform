# K5 古籍导入与独立科普书稿

## 批量导入

登录且有 `source:submit` 的投稿人在 `/contribute/sources/books` 多选文件。页面顺序调用原有上传接口，失败单独重试，按返回的文件 ID 在当前队列内去重。同书不同版本可以分别核对。书名相同不合并。批量选择没有新增服务端批次或自动送审接口。

每本书复用 [来源阅读 V2](source-reading-v2.md) 的书目建议、保存、确认、处理及审核。类型固定为 BOOK。原件可复用，书目、授权、确认请求键和来源 ID 逐本独立。授权默认关闭。确认并解析后进入来源概览核对处理结果，由投稿人主动送审。审核结论与授权共同约束使用范围。REFERENCE_ONLY 不授予精确文字引用。

## 从来源创建科普书稿

`POST /api/v1/science/resources/from-source/{sourceId}`。沿用登录、字符串 ID 和标准响应。sourceId 是来源 ID。仅本人当前有效且审核通过的 BOOK 可关联，有原件且具备 science:submit 及原件上传权限。读取授权、专业审核资格或知道文件 ID 均不能代替这些条件。

JSON 请求包含以下字段。

| 字段 | 要求 |
| --- | --- |
| requestKey | 客户端本次建稿 UUID，同账号重复请求返回 409 |
| expectedVersion | 来源的整数 lockVersion，写入前锁定来源并比对 |
| draft | [科普新稿](science-foundation.md) 的 fileId、title、rights 和可选 metadata。fileId 必须与来源一致。版权来源和授权范围必填，按科普用途另行声明 |

成功 200，返回新科普资源详情。首版为 DRAFT，catalogKind 为 BOOK，未发布。仅投稿本人可见 originSourceId，其余返回 null。记录的是最初建稿来源，后续修订沿用科普自身文件与版本规则。文件处理继续调用 `POST /api/v1/science/resources/{id}/process`，处理失败可对同一稿件重试。按[科普工作流](science-workflow.md)独立送审与发布。来源记录不受此请求修改，原件共用不会附赠任何新授权。

无效请求、权利声明或已授权但与来源不符的文件返回 400。未认证 401，缺科普投稿权限 403，非本人来源、来源不存在或无原件使用权 404，版本过期、来源未审或停用、非书籍、无原件及重复请求键 409。新接口不改变原有来源和科普建稿请求。
