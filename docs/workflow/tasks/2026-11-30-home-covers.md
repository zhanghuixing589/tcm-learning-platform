# 首页发现好知封面 / 2026-11-30

状态：本轮封面实现与浏览器检查完成，等待用户查看。用户认可首页其他布局，本轮不进入知识中心等下一模块；不提交推送，已有修改保留。

## 原因与处理

首页HomeContent统一写死botanical-chrysanthemum图片，FORMULA另有CSS content覆盖，因此同类型三条中医概念记录完全同图。现有列表API没有逐条封面字段，但knowledge/herbImages.ts已有用户许可的黄芪/陈皮照片精确canonicalName映射，首页此前未复用。

新增homeCovers.ts复用准确药材配图；其余条目按类型优先分配独立生成的book/scroll/herbarium/mortar主题图，并避免当前最多四项的主题图重复。按资源ID排序解决冲突，因此同一集合的显示顺序不影响分配。不绑定测试数据库ID，不修改真实数据、不额外读取会记录历史的详情接口。

HomeKnowledgeCover负责图片尺寸/alt/主题标签及失败回退；图片失败时显示类型图形与提示，正文和详情链接仍可用；图片来源变化后恢复加载。移除旧FORMULA CSS content覆盖，避免覆盖准确配图。仅改封面，不改首页布局、筛选/权限/请求并发或D21资格入口归属。

## 重要边界

这些是明确标注的主题插画，不是实际药物鉴别照片或真实古籍封面，也不是后端永久逐条封面。真实准确图片优先；同一药材的不同记录允许复用其正确照片。缺图插画分配在当前四项集合内去重，集合改变时可能重新分配；不声称全站每个资源都有永久唯一图片。将来逐条封面上传/编辑需要另外设计数据和接口，本轮未扩展。

## 素材出处

四张均使用本次内置ImageGen原创生成，暖纸色/草本绿水彩风格；不是总设计稿裁切，也没有外部下载素材。原PNG位于C:/Users/86150/.codex/generated_images/01a22a0d-466d-7181-ab1a-36e6449079fb/：

| 项目文件 | 原生成PNG |
|---|---|
| public/images/home-covers/book.webp | exec-3d00838a-c39a-4034-a1aa-f58d2c5599b5.png |
| public/images/home-covers/scroll.webp | exec-6996a71c-17e0-4702-b465-7fdec2d6d3f3.png |
| public/images/home-covers/herbarium.webp | exec-e53a8b76-eca7-4aa0-9d7b-d830830aeb9c.png |
| public/images/home-covers/mortar.webp | exec-00b85cb8-cb3e-4da7-b20c-b3457a913d72.png |

保留原PNG，项目压缩为960×600左右WebP，约143–179KiB/张，均已目视检查。首轮古卷素材未获得可用结果，改用竹简/古籍/砚台的书案构图生成成功，不推断失败原因。

## 验证范围

- 先运行scripts/test-changed.ps1 -PlanOnly，runtime/home-covers-plan.log。保守计划含前轮未提交后端/契约，本轮只有首页展示和静态素材，选择相关account前端、既有知识卡片消费者和构建、真实浏览器。不复跑无改动的后端/AI或全业务E2E。
- RED runtime/home-covers-red.log：helper未实现且三图重复，1项行为失败/10项既有通过，加缺模块导致2文件失败。实现后4文件24项通过；补图片失败恢复后home-covers-tests.log四文件25项通过（4.91秒），包含HomeContent原请求独立性、退出/换号旧回写、分类与重试回归。
- 所有素材保存且最终alt确定后再运行npm run build，runtime/home-covers-final-build.log中vue-tsc/Vite通过（12.54秒）；早期build发生在素材生产期，不作为最终资产包依据。最终dist四张素材齐全，git diff --check通过。
- 真实内置浏览器使用既有开发库真实知识列表：当前3条中医概念分别显示herbarium/scroll/book，均complete且naturalWidth>0；方剂空分类→全部，配图恢复且社区保持。没有写库或创建新账号。
- 1440/390宽无横向溢出，图片无失败，浏览器error日志为空。桌面知识区裁切及手机完整页面均已保存并目视核对：runtime/home-covers/cards-desktop.jpg、home-desktop.jpg、home-mobile.jpg。保持标题、版本与来源链接，未以构建替代视觉检查。
- 本轮新文件和相邻调用者自审：药材图片只准确匹配HERB canonicalName，不将别名/同名概念误匹配；summary-only无名称兼容；当前最多四项不重复；不引入新接口/权限/迁移或假内容。无本轮未处理问题。

## 下一步

用户查看封面效果后，只按首页反馈调整。首页整体已获认可，不擅自改其他布局或进入下一模块。
