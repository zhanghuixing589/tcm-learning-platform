# 全站搜索

登录后调用 `GET /api/v1/search`。沿用 ApiResponse 信封和现有身份校验。未认证返回 401，参数非法返回 400。

| 参数 | 规则 |
| --- | --- |
| q | 去除首尾空白，1 至 100 个 UTF-16 单元。按数据库排序规则做字面子串匹配，百分号和下划线没有通配含义 |
| type | 默认 ALL，或 KNOWLEDGE、BOOK、DOCUMENT、ARTICLE、POST、USER |
| page | 默认 1，范围 1 至 100000，ALL 只接受 1 |
| pageSize | 默认 12，范围 1 至 100。ALL 固定每类最多展示 3 条 |

`data.total` 是可见匹配总数。综合模式依上表顺序返回六组，单类只返回对应组。空组保留，单类页码超过结果时 items 为空。

```json
{"total":1,"groups":[{"type":"BOOK","results":{"page":1,"pageSize":12,"total":1,"items":[{"id":"17","title":"合成书目","revisionId":"19","subtitle":null}]}}]}
```

ID 均为字符串。subtitle 可空，知识显示规范名，社区显示作者公开昵称。用户不返回修订号。前端按类型构造详情路由，书籍和文档使用公开修订号进入书目页，阅读权限由原详情和阅读接口判定。

- 知识按正式版本标题、规范名、别名及有效标签匹配，校验来源与引用展示资格。
- 书籍与文档按科普目录分类和正式标题匹配，复用 ScienceVisibility。
- 文章和帖子按正式标题、正文匹配，复用 PublishedResourceAccess.AVAILABLE 的发布、作者、审核及治理限制。响应不含正文。
- 用户只按 ACTIVE 账号的公开昵称匹配。登录名、手机号、权限和个人列表均不参与。
- 查询不写入阅读记录。原模块列表接口和参数不变，个人收藏等仍走本人接口。
