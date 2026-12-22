# SPEC — 星屑（Stardust）启动契约（Gate 0 全景调研 + Gate 1 Slice 1 规划）

> 当前阶段：**Gate 0（`RESEARCHING`）→ Gate 1（`PLANNING` / `WAIT_PLAN_APPROVAL`）**。  
> 未经人类显式放行，**严禁创建或修改任何业务代码文件**。

- **任务简称与分支**：`feat/s1-foundation-room-core`
- **整体目标与背景**：
  构建离线优先的 Android 原生碎片灵感捕捉应用 **星屑（Stardust）**，将碎片化灵感组织为一棵严格的父子星树。全周期按 6 个垂直切片推进：
  - **Slice 1（本轮规划与待放行目标）**：项目骨架、暗夜星空主题系统、Room 数据库（星树表结构、`@Transaction` 事务防环校验、总后代节点数聚合）、Repository 层，以及 `ext/` 多模态采集与下游创作预留接口（纯契约/Stub）。
  - **Slice 2–5（后续切片，本轮仅做 Gate 0 预研、严禁编码）**：Compose Canvas 3D 星空渲染与分层缓存（星体大小随总后代节点数增大、星体状态体现成熟度、默认银白原星+可选分类星色、天球坐标刻度与星座命名、静默流星结束动效、暗红夜视模式、巡天随机拾遗、星轨生长回放、30 天旧碎片暗化与复燃、手机端分层收纳去 AI 味）、手动拖拽重定位与删除二次确认、视图筛选与星座展平大纲视图、桌面快捷方式与 Android 14+ 控制中心快捷磁贴、支持读写灵感与防退出的番茄钟式专注模式（含飞行模式状态检测与免打扰联动）。
  - **Slice 6（后续切片，本轮仅做 Gate 0 选型对比、严禁编码）**：内嵌局域网桌面 Web 工作台（查看与编辑星树、6 位 PIN 与 24 小时会话信任、星座展平大纲）。

- **上下文与入口路径**：
  - 工程形态：Android 原生 Gradle 工程（若当前目录尚为空骨架，先在 `PLAN` 中列出初始化的最小目录与 Gradle 文件清单）
  - 平台目标：`minSdk 26`，兼容 **Android 14+** 快捷磁贴与 App Shortcuts 行为限制
  - 开发环境：**Windows 原生环境** + Google Antigravity IDE + Android 真机（`adb` 调试）
  - 协同工具：`github` / `context7` MCP + **Deepseek Co-Op**（`TomJens/agy-deepseek-co-op`，`deepseek` 与 `lmstudio` 双后端）

- **开源参考 / Gate 0 要求**：
  - 单方向收敛评估 **最多 2–3 个**高相关、近 1 年活跃的开源项目；仅接受 **MIT / Apache-2.0 / BSD / ISC** 等宽松协议（GPL/AGPL 或无 License 仅标红提示，禁复用源码）。
  - 本轮必查 4 个调研主题：
    1. **嵌入式 LAN HTTP 服务选型（Slice 6）**：对比 **Ktor（CIO 嵌入式）** vs **NanoHTTPD** 在 Android 上的 APK 增量体积、Coroutines 兼容性、静态 Web 资源托管、明文 HTTP/局域网权限与生命周期释放坑点，给出推荐结论。
    2. **Room 自引用树结构与防环校验（Slice 1）**：邻接表 vs 闭包表（Closure Table）在百/千级灵感节点规模下的查询、插入、移动子树、事务防环与总后代节点数聚合权衡。
    3. **Compose Canvas 3D 星空渲染与拖拽性能（Slice 2–3）**：无第三方 3D 引擎下，纯 Compose `Canvas` 实现伪 3D 透视投影、分层缓存与手势拖拽的帧率优化经验。
    4. **Android 14+ `TileService` 与 App Shortcuts 坑点（Slice 4）**：`PendingIntent` 启动 Activity 的后台启动限制（BAL）与无感直达录入页做法。
  - 离线降级：若当前环境无法联网检索 GitHub，**严禁编造仓库名、链接、Star 数或版本细节**；改为输出精准的 GitHub 搜索词交由我检索后贴回。

- **非目标与硬约束**：
  - **不做（MVP 均排除）**：云端账号/登录/远程同步、AI 多模态推理本体、下游内容创作管线本体（仅在 `ext/` 定义接口契约）、跨平台框架迁移、大型 3D 引擎（Unity / Filament 等）。
  - **不做（仅限本轮 Slice 1）**：不写 3D 星空绘制循环、不做手势拖拽、不实现 `TileService` 与快捷方式 UI、不接入 Ktor 或 NanoHTTPD 依赖、不写 Web 前端。
  - **硬约束**：
    - 未经批准严禁修改 `gradle/libs.versions.toml` 或新增任何非 Slice 1 必需的第三方依赖；
    - UI 与数据层严格解耦，遵循“UI 分层缓存”原则（后代计数与树聚合不在每帧绘制中重算）；
    - 所有数据库节点移动操作必须在单个 Room `@Transaction` 事务内完成防环校验。

- **验收标准（AC — 针对本轮 Gate 0 报告与 Slice 1）**：
  1. **Gate 0 交付**：输出 4 个主题的调研结论与 Ktor vs NanoHTTPD 明确对比表（标注已核实仓库、License、维护状态与高频 Issue 坑点，或声明离线并给出搜索词）。
  2. **Gate 1 切片规划**：将 Slice 1 拆分为 2–3 个可独立编译验证的小切片（如 `S1a` 工程骨架与主题系统 → `S1b` Room 表/DAO/防环事务与单测 → `S1c` Repository 与 `ext/` 扩展接口），每步附带精确验证命令与协同分工。
  3. **数据与树约束（Slice 1 目标）**：
     - 正常场景：新建根星与子星、读取星树结构、准确返回任意星体的**总后代节点数**、更新星体状态与坐标字段；**删除母星仅走「优先上挂父星或升格根星」**，无静默级联误删。
     - **防环边界**：将星体 A 的父节点修改为 A 自身或其任意后代 B/C 时，事务原子拒绝并返回明确业务错误，原树结构保持完好。
     - **深层与空库边界**：空库查询返回空集合不崩溃；连续 15 层嵌套星树的后代计数与防环检测使用迭代或安全 SQL，不死循环、不栈溢出。
     - **字符兼容**：星体标题与正文含中文、Emoji、换行符与引号时，存取无乱码无截断。
  4. **验证命令**：Slice 1 完成后，`.\gradlew.bat assembleDebug`、`.\gradlew.bat lintDebug`、`.\gradlew.bat testDebugUnitTest` 均须给出真实终端输出。

- **本轮授权**：`仅执行 Gate 0（调研）与 Gate 1（输出 PLAN 与 Slice 1 拆分），严禁创建或修改任何业务文件。`