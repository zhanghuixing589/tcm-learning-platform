# 视觉素材来源

- 2026-12-01：`frontend/public/images/profile-landscape.svg`为项目内编写的装饰向量山水，用于公开用户主页低矮封面；不使用整站参考图截图，不对应真实山川、药材或作者资料。背景以浅草绿退化，不影响内容加载；SVG不含脚本、外链或字体依赖。

- 文件：`frontend/public/images/botanical-chrysanthemum.webp`。
- 2026-11-24 使用内置 image_gen 生成植物意象插画，未使用网站截图或第三方原画作为输入。
- 用途：首页品牌主视觉；图注明确“AI 植物意象插画 · 非鉴别图谱”，不能用于药材鉴定或充当数据库条目封面。
- 原始 PNG 留存于生成工具目录，项目内保存 WebP（质量88，保留比例）以减少首屏传输。
- 生成提示词：refined editorial botanical art for a modern Chinese herbal knowledge website; portrait single delicate flowering chrysanthemum with green leaves, thin stems, ivory flowers, ochre centers and root details; colored pencil and translucent watercolor on warm ivory paper; generous margin; no text, labels, border, watermark, pots or medical claims.
- 候选公有领域图版：[Blanco Chrysanthemum](https://commons.wikimedia.org/wiki/File:Chrysanthemum_morifolium_Blanco2.290.jpg)；许可页面可读取，但实际文件下载返回429，未集成。
- ContentGlyph / 品牌叶片为项目内 SVG 线条图形，表示内容类型，不表示特定药材。
- 参考截图位于 `docs/design/screenshots/`，只供调研，不参与前端构建。
