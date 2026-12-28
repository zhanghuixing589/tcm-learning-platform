# 阅读后自测

/api/v1/learning 下均需登录。ID 为字符串，时间 UTC，沿用统一响应和错误。旧知识接口不变。
- POST /questions 接收 revisionId、type（SINGLE、MULTIPLE、TRUE_FALSE）、stem、options 文本数组、correct 键数组（A 起）、explanation。knowledge:submit 投稿，返回题目版本 id。
- GET /questions?queue=mine 或 review，按本人或专业范围查看独立题库。POST /questions/{id}/decision 接收 approve、note，需知识专业范围，不能自审。一次决定，重复冲突。
- GET /available/{revisionId} 返回 count。POST /attempts 接收 revisionId、requestKey（UUID）、可选 retryOf（本人已提交记录，仅错题）。同账户同键重放。返回 id、revisionId、resourceId、title、items（id、stem、type、options）。每次最多三题。
- POST /attempts/{id}/submit 接收 answers（作答项 ID 到选项键数组），原子判分，重复返回原结果。提交后才返回 selected、correct、explanation、score。GET /attempts/{id} 本人查看。GET /history?page=1 每页 20 条，按提交倒序。失效时保留历史分数，不再返回题文。
- 无效输入 400，权限不足 403，他人记录 404，状态或版本冲突 409。题库列表同样按 page 从 1 开始。

题库和历史均直接返回数组，每页最多 20 条。题库项含 id、resourceId、revisionId、title、status、note、prompt（type、stem、options）和 solution（correct、explanation），仅本人投稿及有权审核者可读。通过或驳回必须填写 note。题干至多 500 字、解析 1500 字、选项 2–6 个，每项至多 300 字，不重复，判断题固定为“正确”“错误”。多选标准答案至少两个。
历史项含 id、resourceId、revisionId、title、submittedAt、score、total、retryOf、active。作答详情另含 items，提交后 selected、correct、explanation 位于每个作答项内。作答示例为 {"answers":{"32":["A","C"]}}。提交须答全，换版后不能提交，失效历史 active=false 且 items 为空。
