# K1 结构化导入、K2 个人整理与 K3 方剂组成

统一前缀 `/api/v1/knowledge-imports`。沿用 ApiResponse、登录态与 knowledge:submit。每次校验当前权限，批次和原始字段仅创建者可见。无权限 403，他人或不存在的批次、行 404，参数或文件错误 400，状态冲突 409。所有主键为字符串，时间为 UTC，分页从 1 开始，每页 20 条。

| 请求 | 输入 | data |
| --- | --- | --- |
| POST /preview | multipart file | headers、sample（前五条字符串数组）、total。解析不保存 |
| POST 根路径 | multipart file、type、fields（按列顺序重复参数） | id、reused。按账号、解析后的字段/数据与映射指纹去重，重试返回原批次 |
| GET 根路径 | page | items（id、filename、createdAt、total）、total，按新到旧排序 |
| GET /{id} | page、issue、q（导入名称或建稿名子串） | filename、headers、mapping、全批 stats、筛选后 total 和 items（rowNo、kind、name、issue、cells、draftId、draftName、originalIssue、version、canDraft，可确认行另含 body） |
| GET /{id}/rows/{no}/formulas | page | 本批同名方 items（rowNo、issue、draftName、composition、body、reference）、total 和当前可见同名 published（id、title） |
| POST /{id}/rows/{no}/decision | action、expectedVersion 及下述参数 | rowNo、version、draftId。重复或旧版本操作 409，重新读取后再决定 |
| GET /formula-drafts/{resourceId} | 方剂资源 ID | 本人批次生成、仍由本人持有且最新版本是草稿时返回 batchId、rowNo、composition、reference。其他情况返回空对象，不区分资源是否存在 |
| POST /formula-preview | JSON text，exact 默认 false | 普通模式返回 items，精确药名复核模式返回 matches。均只读、无模型调用 |
| POST /{id}/drafts | JSON `{"rows":[1,2]}`，1 至 50 个正整数 | ids，按去重后的行号升序，已转行返回原资源 ID，整次事务成功或回滚 |

## K3 组成预览与依据绑定

预览以投稿权限为前提。组成文本最多 16384 字符，按括号外的逗号、顿号、分号、中文句号和换行分隔。最多 100 项，每项最多 160 字符。空输入、括号不配对或超限返回 400。exact=true 时按完整药名或别名匹配，长度最多 160 字符。

items 每项含 raw、name、doseText、doseValue、doseUnit、checkDose 和 matches。候选沿用 K2 公开范围与去重规则。只将可明确识别的单个正数和原单位拆为数值字段，其他数量描述保留文字。checkDose 提示需要进一步核对，所有项目均须本人确认。括注保留，不跨药味分配“各”的剂量，不推断角色。更改匹配药名后，前端将该项的 raw 写入原文用量栏，避免改名导致炮制和部位描述丢失。

原始出处不会成为引文。前端可将书名填入来源搜索框，用户选择或添加本稿依据。追加时保留已有组成顺序，新增项按预览顺序绑定 herbResourceId、herbRevisionId、role=UNSPECIFIED、原文用量和从零开始的 evidenceIndex。沿用原知识创建或 PATCH 草稿、expectedVersion、来源权限和专业审核。重复药材、无效目标或越界依据由原写接口拒绝。预览、重新匹配和追加均不写库，不保存未勾选的待选状态。

## 文件和映射

表头必需，UTF-8（可带 BOM），CSV 支持双引号转义和跨行，TSV/TXT 按制表符分隔。ZIP 只流式读一个根目录 CSV、TSV 或 TXT，不落盘解压。压缩前后各最多 32 MiB、2–32 列、表头单列最多 80 字符、单记录最多约 16 Ki 字符、最多 50000 条。rowNo 是去掉表头和空行后的记录序号，不能用作文件物理行号。

type 是默认知识类型代码，支持 CONCEPT、HERB、FORMULA、EFFECT、SYMPTOM、MERIDIAN。fields 中 name 必选，body 与 composition 至少选一，type、title、reference 可选，上述字段各最多一次。extra 把列名与值追加到正文，skip 仅在私有批次保留原值，二者可重复。标题为空时使用名称。原始单元格与映射分开保存，正文中的组成和出处均为待核对文本，不生成药材关系或引用。

## 检查与重试

- 按原始列去首尾空白判定完全重复，保留第一次，后续标 DUPLICATE。WIDTH、TYPE、NAME、EMPTY 分别提示列数、类型、名称或标题、正文或组成异常。
- 同批有效非重复行按类型与名称（忽略字母大小写）分组，有多个版本的整组标 CONFLICT。与可见正式知识或本人最新稿件同名标 EXISTING 或 OWN。状态统计是导入时快照，转换前再检查当前同名情况。其他用户的私有稿件不参加检查。
- 勾选转换依据 canDraft。成功标 DRAFT 并关联资源，此标记表示已生成，不跟踪之后审核状态。批量转换可原样重试，字段异常需核对原文件后另建批次。单批多次写入在一个事务中完成，无后台任务。普通 CSV 草稿入口和原知识投稿、专业审核接口保持不变。

## K2 整理规则

- 新增可选映射 aliases，最多一次。按逗号、顿号、分号、竖线或换行分隔，去空值、同名和重复。单个别名最多 160 字符，最多 50 项，超限标 ALIASES。HERB 名称与别名使用 NFKC、清理首尾和连续空白、忽略大小写比较。保留原始 cells，不删除部位、炮制或括注。新稿携带整理后的别名。
- 药材用导入名称及别名对照有效公开版本的名称与别名，按版本去重。单一和多个候选的导入快照分别为 MATCH、AMBIGUOUS。详情实时给出 aliases、matches（resourceId、revisionId、canonicalName、input、matchedBy 为 NAME 或 ALIAS）。匹配结果可能随公开版本改变。READY、MATCH、AMBIGUOUS 仅在当前无候选且通过建稿检查时允许新建。批量转换后端复核，任一行失效整次回滚。
- LINK 需 revisionId 字符串，目标必须是本行当前候选。关联后显示 LINKED，linked 返回选中的候选。目标不再有效时 linked 为空，不返回失效版本内容，须先解除。不自动创建或改写知识、组成、出处或审核记录。
- SKIP 保留原始记录并标 SKIPPED。RESTORE 撤销跳过或解除关联，恢复原检查状态。已生成稿件不能再处理，已跳过或关联的记录只能 RESTORE。
- VARIANT 需 name。仅供通过字段检查的非重复方剂，另名不得等同原名、与批内已有方名或独立草稿名重复。再检查本人最新稿件及公开名称，写入独立草稿，并保留建稿名和原始单元格。普通同名冲突仍不可直接批量转换。各操作校验批次归属、行版本和当前状态，只有本人可操作，无跨批次读取。
