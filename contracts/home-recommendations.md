# 首页推荐

登录态，/api/v1 前缀，使用统一响应、字符串 ID、UTC。保留原社区列表、知识接口和访客首页。

- POST /recommendations 传 requestKey（UUID）。从登录主体取用户，按本人和键幂等生成 DISCOVER 批次，返回 requestId、items（id、reason、post，复用社区列表的公开字段）。相同键只回放仍可用的原版本。请求不算曝光。
- POST /recommendation-items/{id}/exposures、/clicks、/feedback 均传 resourceId。卡片在前台实际可见至少一半时记录首曝，用户主动打开已显示卡片时先确认曝光。只有本人已曝光的同一资源才可点击或反馈。重复点击只产生一次 RECOMMEND_CLICK。反馈“不感兴趣”按本人和资源隐藏，DELETE /recommendation-items/{id}/feedback 撤销。反馈不改变公共目录。
- GET /recommendations/history?page=1 按本人首曝倒序查最近可读推荐，每页 20 条。GET /recommendations/metrics 仅 recommendation:configure 可查按策略版本汇总的真实首曝、首击和描述性 CTR，无曝光时 CTR 为空。无随机分组，不作效果提升结论。
- 400 请求格式错误，401 未登录，403 无统计权限，404 他人、资源不匹配或版本失效，409 未曝光或策略不可用。列表只含当前公开的 ARTICLE 与 POST。主页不展示画像明细、不改变社区列表排序。
