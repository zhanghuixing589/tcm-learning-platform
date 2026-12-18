# Q4 问答学习页

> [问答模块](../docs/modules/qa.md) · [验收](../docs/workflow/tasks/2026-12-16-q4.md)。citation.canRead 和方剂组成项 canRead 表示当前审核阅读版是否允许公开阅读。false 时只展示合格引用片段。原文链接带 editionId、unitId、blockId、start、end 和 ranges，由阅读器独立校验权限。

沿用 [Q3](qa-generation.md) 的身份、归属、错误和字符串 ID。/api/v1/qa 下新增以下接口，无 DDL 变动。

- POST /sessions/{id}/messages 可选 revisionId。服务端只使用该正式知识版本当前合格的依据，版本不可用返回 404。同键异版本冲突。未传时沿用 Q2 多路检索。
- GET /messages/{id} 增加 invalidKeys、rating、comment、saved、run。run 仅提供本人运行编号、路线、状态、模型、耗时、用量和命中数。失效引用只返回键，不返回引用片段。
- POST /messages/{id}/feedback 接收 rating（HELPFUL、UNHELPFUL、INCORRECT）与可选 comment。POST /messages/{id}/saved 接收布尔 saved。仅对本人已完成助手回答操作，状态不符 409。返回最新详情。
- GET /saved 返回最近保存的 100 条未归档回答，含 id、sessionId、question。取消保存不删除消息，归档后随原会话隐藏。
