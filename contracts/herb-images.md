# 药材图片 V1

登录后访问 `/api/v1/knowledge/{id}/versions/{revision}/images`。知识列表、详情、草稿与专业审核中的 HERB 返回有序 imageIds 字符串数组，首项为封面。旧客户端可忽略新增字段，普通正文保存不改动图片。

- POST multipart/form-data 仅 knowledge:submit 本人最新 HERB 草稿。expectedVersion 为当前资源 lockVersion 整数。order 必传，为本版保留的图片 ID 以英文逗号连接，空串表示不保留。可重复传 files，按文件顺序追加。一次请求原子处理，返回标准 data 中的 imageIds 和递增后的 lockVersion。重放旧版本返回 409，刷新核对后再操作。
- GET 追加 `/{image}`，可选 thumbnail=true。图片必须属于指定资源的该版本。沿用版本读取权限，作者、具备该目标专业权限者或满足公开版本可见条件者可读。返回 image/jpeg 和 Cache-Control: no-store。大图、缩略图最长边分别 2400、480 像素，等比缩小，透明背景转白，不保留原始文件或元数据。
- 每版最多 8 张。JPEG、PNG 每张最多 5 MiB，最长边 10000 像素，总像素最多 1600 万。格式、类型、顺序或数量错误 400，超出单文件字节限制 413。未登录 401，缺投稿权限 403，非本人写入或不可见对象 404，非最新草稿、冻结或锁冲突 409。
