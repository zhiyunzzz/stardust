# S6 计划 — 层级列表、巡天、星轨回放与离线导入导出

- **范围**：只做 S6；不做 S7 局域网、不引入网络/序列化依赖、不改 Room schema/版本/AGENTS.md。
- **实现分区**：
  - `core/export/`：无依赖 JSON 编解码、备份 schema v1（归档星点/分类/专注记录；导入只恢复星点与分类，专注记录仅随备份留存）、Markdown/JSON/离线 HTML 适配器、导入规划器（SKIP/OVERWRITE/REGENERATE_IDS、悬空父星提根、缺失分类置 null、成环拒绝）。
  - `data/repository/ImportRepository.kt`：事务内读取/规划/两阶段拓扑写入；分组分类先写，星点先以 parent_id=null 写入/更新，再写最终 parent_id。
  - `ui/list/`：时间倒序与星座树折叠、分类/状态筛选、搜索、随机拾遗；点击星点自动收起列表并用 `StarMapViewportPolicy.focusOn` 飞镜居中（至少 1.25x、不缩小已更近镜头、受可见区钳制）。
  - `ui/timelapse/`：独立全屏回放，按 created_at 出现、landed_at 落地，applyDimming=false 满亮度忽略 30 天暗化。
  - `ui/export/`：三格式 SAF 导出；JSON 选择→预览→策略→确认导入；`⋯` 二级分组菜单与设置页入口。
- **测试**：纯 JVM 覆盖导出转义与往返、导入策略/防环、列表筛选/树、回放边界、飞镜居中；Robolectric SQLite 覆盖往返、覆盖、重生成、悬空父星、缺失分类、成环拒绝无写入。
- **验证**：`testDebugUnitTest`、`assembleDebug`、`lintDebug`、真机 API33/360dp 烟雾并恢复空库、只读 plan-reviewer、更新 PROGRESS.md、Gate 2。
