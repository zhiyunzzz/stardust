# 星屑（Stardust）S8 Gate 1 规划：个人观测台美学引擎

> **状态**：`WAIT_PLAN_APPROVAL`（本文件只是 Gate 1 规划；未创建或修改任何业务文件、未新增依赖）  
> **日期**：2026-12-24  
> **基线**：`main @ 083fcef`，S1–S7 已封版；本轮只读核对仓库，工作区无改动  
> **联调真机**：备用机 `vivo V2279A`，ADB 序列号 `10AD5N2B0Z000SS`，Android 13 / API 33 / `360dp`；后续所有真机命令必须显式带 `-s 10AD5N2B0Z000SS` 或 `ANDROID_SERIAL=10AD5N2B0Z000SS`  
> **切口**：S8 拆成两个独立验收子阶段，先 `S8a`，再 `S8b`；未经人类放行不得实现  
> **硬红线**：不改 `AGENTS.md`、不改 Room schema、不触发 Migration；零 Emoji、零霓虹/光晕/呼吸灯爆闪、零 M3 默认紫、零鸡汤、零四角星符号；含文字层禁 `blur` / `backdrop-filter: blur()`；数字全开 `tnum` / `tabular-nums`；热区 `>= 48dp`；物理 `1px` 细线；L0 噪点 `256×256`、`TileMode.Repeated`、`FilterQuality.None`

---

## 0. [PLAN] 摘要

- **目标与边界**：为星图增加 L0/L1/L2 三层可平铺视差星空（S8a）；建立带版本与安全护栏的声明式 `ThemeSpec`，贯通 Android Compose、Ktor LAN 后端与 `assets/web/` 光学暗房工作台（S8b）。非目标：不改 Room 与既有星点数据、不做账号/云端/主题商店、不开放任意脚本或 CSS。
- **Gate 0 开源调研结论**：
  - 调研状态：`豁免（人类已指定架构与总体方案）`。
  - 依据：渲染、夜间模式、LAN 安全链路、JSON 编解码均复用仓库既有实现（Compose Canvas、S7 Ktor CIO、`StardustJson`）；新增的对比度计算按 W3C WCAG 2.1 相对亮度公式自研，不引入第三方库。本计划不引用未经核实的外部项目、Star 数或版本。
  - 复用决策：`仅借鉴标准与既有模式并自研` — 零新增依赖，行为完全可单测。
- **协同分工**：主 Agent（lead）负责方案与最终集成；规划审查由一个只读 `subagent` 按 `AGENTS.md` 充当 `plan-reviewer`，只允许读，不写工作区。进入执行后每次只放行一个切片；若委派多文件实现，须走隔离 worktree、文件集合零重叠。
- **依赖变更**：无。继续用 Android 内置 `org.json`（经 `StardustJson`）、现有 Ktor CIO、现有 Compose Canvas；不引入 DataStore、kotlinx.serialization、JSON Schema 第三方库或前端框架。
- **切片拆解**：
  - `S8a`：三层星空视差、无缝平铺、缩放阻尼、系统减弱动态/省电/S5 夜视降阶、缓存与零 GC 重绘；验证：纯 JVM 星场数学测试 + 真机帧率/视觉验收。
  - `S8b`：`ThemeSpec` Schema/校验/持久化 + Android 主题运行时与克制设置页 + Ktor 三个主题端点 + LAN 光学暗房；验证：纯 JVM 单测、真机四预设/导入导出、LAN 端到端烟雾。
- **回滚点**：当前仅新增本规划文件；删除本文件即可回滚规划。执行后按切片独立提交回滚，无数据库迁移需回退。

---

## 1. 目标、关键裁决与范围

### 1.1 两个子阶段

| 子阶段 | 交付 | 独立验收标准 |
| --- | --- | --- |
| **S8a 多层星空视差背景** | `StarfieldMath`、L0/L1 绘制层与缓存、L2 星图图元/线型/暗化/夜视联动；星图、S5 专注舞台、S6 星轨回放全部迁入同一新渲染器并清理旧光效 | 三层视差倍率正确；任意平移/缩放无缝不跳变；减弱动态/省电/NV 降阶生效；真机帧率达标且绘制热路径零新建对象；S5/S6 回归不崩溃、不回退到旧渲染 |
| **S8b 声明式主题引擎与 LAN 光学暗房** | `theme-spec.schema.json`、`ThemeValidator`、文件仓储、`ThemeRuntime`、设置页入口、三个 Ktor API、暗房 A/B + Undo/Redo + 三草稿槽 + 导入导出 | 合法主题原子落盘并 SSE 热更新；409 不覆盖；422 返回违反项与自动校准建议；四预设、导入导出、暗房冒烟全部通过 |

### 1.2 非目标（本 S8 不做）

- 不改 Room Entity/DAO/Database/`app/schemas/`，不把主题或草稿写入星点/分类表，不执行 Migration。
- 不新增依赖、不升级 Kotlin/AGP/Compose/Ktor、不改 `gradle/libs.versions.toml`、`.githooks/`、`AGENTS.md`。
- 不做亮色主题、定时自动切换、按星点单独设主题、主题商店/账号/云同步、多人协作 CRDT。
- 不做任意代码/表达式/CSS 注入、自定义字体加载、glow/blur/辉光/呼吸爆闪、四角星图元。
- 不重写 Web 端星图为 Android 3D 星图的像素级副本；暗房只做同源参数驱动的代表性预览。
- 不新增 `POST /api/theme/validate` 等第四个端点；Web 本地计算仅作预检，服务端 `PUT` 是唯一写入裁决。
- 不修改 S5 专注状态机、S7 鉴权重置/PIN 逻辑、Room 分类颜色；不把桌面快捷方式/磁贴图标配色纳入 S8。

### 1.3 需要 Gate 1 一并确认的取舍（推荐值已落入本文）

1. **低对比与锁定的 NV 基线冲突**：S5 夜视锁定 `nvTextMuted #834B47`（对 `#0F0404` 仅约 `2.95:1`）、`nvTextSecondary #9A5A55`（约 `3.82:1`），与 4.5:1 数学上不可同时成立。本方案：`appearance = standard` 的主题（含 Obsidian、Silver Gelatin、Amber Observatory 及所有自定义主题）强制执行 4.5:1；`appearance = nightVision` 与 S5 临时夜视覆写使用锁定低光基线，明确豁免 4.5:1 与 Chroma Guard，且任何自动调色都不得改动这些锁定值。若希望夜视也达到 4.5:1，必须由人类另行批准放宽/改写 `nvTextMuted` 锁值，不能由实现自行改。
2. **夜视覆写范围**：当主题 `appearance = nightVision`，或 S5 的 `FocusUiState.active.nightVision = true` 时，整页有效色板切换为锁定 `nightVision` 块，星点/尘粒/连线全部走红色 ramp；S5 状态机、计时、免打扰与持久化原样复用。相比当前生产只在星图/徽章上应用夜视，这是有意的统一；专注结束即回到已保存主题。
3. **星点分类矿物色的无迁移接入**：主题不改用户分类数据。仅当分类 `colorHex` 等于出厂 5 个种子色（`#DFC088 / #8AB4C8 / #A699C2 / #C6888A / #8BAEA2`，按序）时，运行时映射为当前主题 `palette.stars.minerals` 对应槽；用户自定义色保留原值；未分类/缺失用 `palette.stars.uncategorized`（标准模式固定 `#D8DCE4`）。夜视时所有星点统一按亮度 ramp，不区分是否自定义色。
4. **砖红描边锁定**：`palette.danger.stroke` 与 `nightVision.danger.stroke` 均以 schema `const` 锁定 `#A84440`，不可编辑、不参与文本 AA、永不进入自动校准；只有 `danger.text` 参与 4.5:1 并可被建议调整。
5. **重置也带乐观锁**：`POST /api/theme/reset` 要求 body `{ "expectedVersion": n }`，过期返回 `409`，避免“一键重置”静默覆盖他人刚保存的配置；Android 设置页会自动带当前版本，对用户仍是单击操作。
6. **`text.tick` 性质**：刻度/装饰性弱文字不阻断保存，仅给建议；正文与危险态文字纳入硬门槛。Web 的 `--text-muted` 从 `#5C6370` 统一到 Android 的 `#788296`，边框统一取主题线色 token，可能与旧 Web 有轻微观感差异。

### 1.4 Gate 0 与依赖复核

- 未引入任何新依赖；`JsonSchemaLite` 是仅覆盖本 schema 所用关键字的内部校验器（`$ref`、`type`、`required`、`properties`、`additionalProperties`、`enum`、`const`、数值上下界、数组长度、`pattern`）；遇到不支持的 schema 关键字必须启动即失败（fail-closed），禁止跳过校验。
- 参考的对比度定义仅为 W3C WCAG 2.1：相对亮度线性化与 `(L1 + 0.05) / (L2 + 0.05)`，门槛 `4.5:1`；不声称采用 APCA。

---

## 2. 文件改动清单

> 仅规划。所有路径位于 `:app` 单模块；包名 `com.stardust.app`。未列出的既有文件不动。

### 2.1 Android 端（含共享资产与纯逻辑）

**新增**

| 路径 | 用途 |
| --- | --- |
| `app/src/main/java/com/stardust/app/core/theme/ThemeSpec.kt` | 不可变 `ThemeSpec` 模型、枚举（`Appearance`、`StarGlyph`、`LinePattern` 等）、校验结果/违反项/自动校准建议类型 |
| `app/src/main/java/com/stardust/app/core/theme/ThemeJson.kt` | 基于 `StardustJson` 的严格主题编解码：`ThemeSpec`、存储信封、导出信封、API 请求/响应 DTO；拒绝重复键/尾随内容/非有限数 |
| `app/src/main/java/com/stardust/app/core/theme/JsonSchemaLite.kt` | 零依赖 JSON Schema 子集校验器，返回带 JSON Pointer 的错误；未知关键字 fail-closed |
| `app/src/main/java/com/stardust/app/core/theme/ThemeSchema.kt` | 从唯一 schema 资产加载默认值、字段边界与 `x-presets`，解析基线/四个预设的完整 spec，提供结构校验 |
| `app/src/main/java/com/stardust/app/core/theme/ColorMath.kt` | `#RRGGBB` / `#RRGGBBAA` 解析规范化、sRGB 线性化、WCAG 相对亮度与对比度、HSL 互转 |
| `app/src/main/java/com/stardust/app/core/theme/ChromaGuard.kt` | 矿石色域锁判定与结构化违反项 |
| `app/src/main/java/com/stardust/app/core/theme/AutoTune.kt` | 保色相自动亮度校准（固定 H0/S0 的连续可行区间 + 二分反解；离散阶段在 `L_k=k/1024` 规范网格上生成 8-bit 候选，对实际 RGB 无漂移复算对比度/色域锁/守卫并取最近合法候选） |
| `app/src/main/java/com/stardust/app/core/theme/ThemeValidator.kt` | 组合结构/锁定/色域/对比度校验，生成违反项与可应用建议；不写文件 |
| `app/src/main/java/com/stardust/app/core/theme/StarfieldMath.kt` | S8a 纯数学：平铺取模、层相位、缩放阻尼、L1 确定性格点、半径/暗化、夜视 ramp、减弱动态/省电/NV 降阶系数、像素线宽钳制、连接/星轨虚线模式；承载从旧 `StarMapBackdrop` 迁出的纯策略 `shouldAnimate(animatorScale, powerSave)` |
| `app/src/main/java/com/stardust/app/core/theme/ThemeFileStore.kt` | 本地 JSON 文件读取与原子替换（临时文件 + `fsync` + rename），损坏文件备份与诊断；无 Android 依赖，可纯 JVM 测试 |
| `app/src/main/java/com/stardust/app/core/theme/ThemeRepository.kt` | 单 `Mutex` 串行读改写、`StateFlow`、版本递增、apply preset/reset；仅落盘成功后更新内存状态 |
| `app/src/main/java/com/stardust/app/ui/theme/ThemeRuntime.kt` | `ThemeSpec` → `StardustPalette` / 星场参数 / 星点图元 / 有效外观的映射；S5 夜视与主题外观的合成；分类种子色→矿物色映射 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarfieldLayers.kt` | Canvas 中 L0/L1 屏幕空间层、裁剪、相位与层绘制顺序；L2 使用既有世界变换 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarfieldResources.kt` | 每主题配置一次的缓存：256 噪点 `ImageBitmap`/`ImageShader`/`Paint`、L1 预计算 `FloatArray` 分桶、图元/虚线/矩阵对象；禁止逐帧重建 |
| `app/src/main/java/com/stardust/app/ui/settings/ThemeSettingsBlock.kt` | Android 设置页克制主题区：四预设切换、恢复默认、主题包导入/导出与错误提示、无滑块编辑器 |
| `app/src/main/assets/theme/theme-spec.schema.json` | 唯一真相源 Schema（完整草案见 §3），同时供 Android 资产加载、Ktor 只读静态公开、Web `fetch` |

**修改**

| 路径 | 改动点 |
| --- | --- |
| `app/src/main/java/com/stardust/app/AppContainer.kt` | 组装 `ThemeRepository`（`filesDir/theme/theme.json` + schema 资产加载）并注入 `LanServerController`，供 Compose 与 LAN 共用同一实例 |
| `app/src/main/java/com/stardust/app/MainActivity.kt` | 根层收集主题与 S5 状态，应用动态 `StardustTheme`；不改变 Intent/入口路由 |
| `app/src/main/java/com/stardust/app/ui/theme/Theme.kt` | 增加动态 palette 的大主题入口；保留 `nightVision: Boolean` 重载供预览与兼容；有效色板由 `ThemeRuntime` 提供 |
| `app/src/main/java/com/stardust/app/ui/theme/Color.kt` | `StardustPalette` 映射器；`nightVisionStarColor` 改委托 `StarfieldMath` 的 ramp；旧 `DeepSpacePalette`/`NightVisionPalette` 只作预览兼容并在单测校验与 schema 一致，不再作为运行时真源；`StarSpectrum` 保留为 Room 种子兼容常量 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarMapCanvas.kt` | 成为唯一星图渲染入口：在世界变换（世界坐标即物理 px，无额外 density 缩放）前绘制 L0/L1；从有效主题读取图元/线型/半径/暗化/夜视参数；**删除**旧 `drawDust`、径向光晕、呼吸、环绕粒子/尖刺、着陆光带/粒子及其 `motionTimeNanos`/`motionEnabled`/`landingEffect`/`landingOrigin` 环境参数；星图、S5、S6 三处调用方在 S8a 一并改接，**不保留旧签名兼容层**；替换热路径临时对象 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarMapScene.kt` | 图元变体（DOT/RING/CROSSHAIR）、星点/连线颜色与夜视 ramp 由主题驱动；**删除**径向 halo 渐变、near-white core 混色、旧 `StarOrnament` 中的轨道粒子与尖刺绘制；保留星树/投影逻辑不变 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarDimRefresh.kt` | `THRESHOLD` 保持既有 `due + 1ms` 调度；`RAMP` 模式纳入分段刷新（RAW 叶节点跨 30 天窗口时约每 6 小时或至下一个边界，resume 时以当前时钟重建），保证渐变按窗口更新 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarRenderSnapshot.kt` | 半径使用主题参数（默认值精确复现基准公式）；新增 `dimBrightness`（默认 1）与暗化模式计算；`THRESHOLD` 的 `isDimmed`、`dimDueAtMillis`、RAW 叶节点限制与 `applyDimming=false` 重放旁路完全保留；快照仍只在数据/主题变化时重建 |
| `app/src/main/java/com/stardust/app/ui/starmap/StarMapScreen.kt` | 收集主题与 S5 状态，解析分类种子色→主题矿物色；接入 Reduce Motion/省电标记；删除 `rememberStarMapMotionTicks` 与向下的 `motionTimeNanos` 传参，移除 landing 视觉播放，不再为环境动画持续 `withFrameNanos` 重绘；`motionEnabled` 仅保留为星场冻结/动效策略输入；不改变手势/导航/快速录入流程 |
| `app/src/main/java/com/stardust/app/ui/focus/FocusHost.kt` | S5 专注舞台改接新渲染器：删除 `motionTimeNanos` 入参/透传；`motionEnabled` 仍用于 `FocusAntiBurnIn.shiftFor`、流星阶段与星场冻结，专注状态机/夜视开关/计时/DND 不变 |
| `app/src/main/java/com/stardust/app/ui/focus/FocusScreens.kt` | `FocusActiveScreen` 删除 `motionTimeNanos`/`rememberUpdatedState`，向 `StarMapCanvas` 传递有效夜视外观与减弱动态标记；专注 HUD、夜视切换入口与 anti-burn-in 位移保留 |
| `app/src/main/java/com/stardust/app/ui/timelapse/StarTimelapseScreen.kt` | S6 星轨回放改接新渲染器：删除 `rememberStarMapMotionTicks`/`motionTimeNanos` 与旧尘光时钟；`motionEnabled` 仅门控播放/暂停（Reduce Motion 下冻结播放、滑块仍可手动回看），`progress` 变化仍由快照重放驱动；`isReplayMotionEnabled` 改用 `StarfieldMath.shouldAnimate`；不增删回放交互 |
| `app/src/main/java/com/stardust/app/ui/settings/StardustSettingsScreen.kt` | 增加“外观”分区与 `ThemeSettingsBlock` 入口/内容；设置页不引入重型编辑控件 |

**删除**

| 路径 | 原因 |
| --- | --- |
| `app/src/main/java/com/stardust/app/ui/starmap/StarMapBackdrop.kt` | 旧 `generateStarDust`/`breathAlpha` 呼吸尘光不再被任何生产入口绘制；仅保留有测试的 `shouldAnimate` 过于耦合旧实现，迁为 `StarfieldMath.shouldAnimate` 后删除旧模块 |

### 2.2 Ktor 后端

**新增**

| 路径 | 用途 |
| --- | --- |
| `app/src/main/java/com/stardust/app/lan/LanThemeService.kt` | 三个主题操作的协议层：严格解析请求体、调用 `ThemeRepository`/`ThemeValidator`、映射业务码到响应 DTO；不自行加锁、不直接写文件 |

**修改**

| 路径 | 改动点 |
| --- | --- |
| `app/src/main/java/com/stardust/app/lan/LanHttpServer.kt` | 精确静态白名单增加 `/theme-core.js`、`/darkroom.js`、`/darkroom.css`、`/theme-spec.schema.json`；在既有 Host/Origin/Referer/会话/请求体上限链路内挂载 `GET /api/theme`、`PUT /api/theme`、`POST /api/theme/reset` |
| `app/src/main/java/com/stardust/app/lan/LanServerController.kt` | 接收共享 `ThemeRepository`，组装 `LanThemeService`；观察版本变化经既有 `sseHub.broadcast(..., expectedPinGeneration)` 推送 `theme.updated`；停止/换 PIN 时随既有生命周期清理 |
| `app/src/main/java/com/stardust/app/lan/LanServerService.kt` | 更新 `loadWebAsset`/静态资产提供器，使 4 个新 URL 读取 `assets/web/*` 与 `assets/theme/theme-spec.schema.json`；不复制 schema 文件 |

### 2.3 Web 端（`app/src/main/assets/web/`）

**新增**

| 路径 | 用途 |
| --- | --- |
| `theme-core.js` | 读取 `/theme-spec.schema.json`；管理主题状态与 `version`；将标准/NV 有效主题写入 CSS 自定义属性；本地预检（严格 JSON 词法扫描检测重复键、对比度、Chroma Guard、保色相亮度建议；无法确定时标注“仅服务端裁定”）；SSE `theme.updated` 版本去重；所有文本用 `textContent` |
| `darkroom.js` | 光学暗房交互：全屏 section 打开/关闭、保存/重置、A/B 作用域预览、Undo/Redo、内存草稿槽 A/B/C、导入/导出 `.stardust-theme.json`、粘贴校验框、409/422 呈现与明确重试、代表性预览绘制 |
| `darkroom.css` | 无模糊暗房布局、A/B 面板、字段组、状态条、预览卡、≥48px 热区、等宽数值、焦点态；`backdrop-filter`/`filter: blur` 零使用 |

**修改**

| 路径 | 改动点 |
| --- | --- |
| `index.html` | 增加“光学暗房”入口（文本按钮，非 Emoji）、隐藏的暗房 section 与预览容器、引入 `theme-core.js` / `darkroom.js` / `darkroom.css` |
| `app.js` | 登录/进入工作台后拉取并应用主题；在 `connectSse` 把 `theme.updated` 与重连 `connected` 交给 `theme-core.js`；打开/关闭暗房与现有 pin/workbench 视图切换、`resize` 协同；不改变星点编辑与 409 现有逻辑 |
| `style.css` | 现有语义变量对齐 ThemeSpec（`--bg-canvas`、`--bg-rail`、`--bg-surface`、`--text-*`、`--border-*`、`--danger-*`、`--star-default` 等）；补充强调/刻度/NV 所需变量；保留等宽数字基线 |

### 2.4 纯 JVM 单测

**新增**

| 路径 | 覆盖重点 |
| --- | --- |
| `ThemeSchemaTest.kt` | schema 资产关键字受支持（fail-closed）；类型/范围/枚举/未知字段/缺失字段/常量锁；版本不受支持拒绝；预设解析 |
| `ThemeCodecTest.kt` | 严格 JSON、重复键/尾随内容拒绝；spec、存储信封、导出/导入信封、API DTO 往返；畸形/超大/错误版本零写入 |
| `ColorMathTest.kt` | hex/alpha 解析与规范化、sRGB 线性化边界、相对亮度/对比度对称性、HSL 往返、已知黑白/灰阶对比值 |
| `ChromaGuardTest.kt` | 饱和阈值、赛博紫波段闭区间边界、灰色通过、关闭守卫放行、砖红锁定豁免、三标准预设通过 |
| `AutoTuneTest.kt` | 连续解固定 Hue/Saturation 求多背景最小 L；8-bit 规范网格输出按实际 RGB 复算对比度/Chroma Guard 并取最近合法候选，按定义验证回退；非退化样本回归量化漂移上界；无解返回空；砖红永不被调 |
| `ContrastPolicyTest.kt` | 25 个标准受检对；三标准预设全部 ≥4.5；NV 基线/exempt 路径；`danger.text` 可建议、`danger.stroke` 不参与；`tick` 仅提示 |
| `StarfieldMathTest.kt` | 负/大偏移取模、跨 tile 连续、s^d 阻尼、L1 确定性/密度/均匀度/接缝、半径默认公式、30 天暗化 `THRESHOLD` 旧语义与 `RAMP` 曲线、`worldWidthPx = max(widthDp * density, 1 / s)` 屏幕厚度 >=1 物理 px、图元枚举、虚线模式、夜视 ramp 端点/alpha、夜视/省电/减弱动态降阶、`shouldAnimate`（从旧 `StarMapBackdropTest` 迁移的 animator scale/省电组合） |
| `ThemeRepositoryTest.kt` | 首次落盘、重启恢复、连续版本；同版本并发一胜一 `409`；写失败内存与磁盘均不变；重置写回基线并增版本；损坏文件备份+回落+诊断、无临时文件残留 |
| `ThemePresetsTest.kt` | `x-presets` 解析出完整 spec；基线=Obsidian；旧预览色常量的共同 token 与 schema 默认/NV 块一致（新增 accent 字段由基线补齐）；Web 所需预设元数据完整 |

**修改（既有测试，受 S8a 视觉硬红线替换影响；位于 `app/src/test/java/com/stardust/app/ui/starmap/`）**

| 路径 | 改动点 |
| --- | --- |
| `StarMapSceneTest.kt` | 删除/改写旧 `StarOrnament`、halo 半径/alpha、coreMix、呼吸/轨道粒子断言；改为新 `DOT/RING/CROSSHAIR`、无光晕、无近白核心、线宽公式与本机 night ramp 的断言 |
| `StarRenderSnapshotTest.kt` | 保留既有 30 天 `isDimmed`/严格 `>`/RAW 叶节点/`applyDimming=false` 断言；新增 `dimBrightness` 的 `THRESHOLD` 与 `RAMP` 用例及默认参数兼容性 |
| `StarDimRefreshTest.kt` | `THRESHOLD` 既有调度断言不变；新增 `RAMP` 分段刷新边界/上限（6 小时）与 30 天后不再调度用例 |

**删除（随 S8a 旧渲染清理，同一切片内完成引用替换）**

| 路径 | 原因 |
| --- | --- |
| `app/src/test/java/com/stardust/app/ui/starmap/StarMapBackdropTest.kt` | 旧尘粒/呼吸断言随实现删除；`shouldAnimate` 组合用例迁入 `StarfieldMathTest`；`StarMapSceneTest` 增清理断言 |

---

## 3. `ThemeSpec` JSON Schema 完整草案

### 3.1 约定

- **Schema 文件**：`app/src/main/assets/theme/theme-spec.schema.json`，`draft 2020-12`；`$id` 仅作标识，不发起网络请求。所有字段 `required`；`default` 是标注与基线来源，API 不接受缺字段的“半成品”（导入与 PUT 都必须给完整 `spec`），因此不需要服务端补默认值。
- **颜色表示**：实色 `#RRGGBB`；带透明叠层如 `hairline` / `scrim` / `danger.surface` 用 `#RRGGBBAA`（CSS 顺序，末两位为 alpha）。schema 接受大小写十六进制，解析后统一规范化为大写；输出始终大写。
- **版本**：`schemaVersion` 当前只允许 `1`；未知版本返回 `SCHEMA_VERSION_UNSUPPORTED`，S8 不做迁移。运行时乐观锁 `version`（`Long`）存于文件信封与 API 包层，**不放进 `ThemeSpec`**，因此 spec 是纯粹的视觉声明。
- **外观模式**：`standard` 使用 `palette` 并受 4.5:1 / Chroma Guard 约束；`nightVision` 使用锁定的 `nightVision` 块，`palette` 仍保留（供切回标准模式时恢复），但运行时不使用且不做 AA 阻断。
- **预设**：`x-presets` 为注解元数据，保存完整 `paletteOverrides`（NV 无 override，使用 Obsidian 存储色板但不生效）。服务端从默认 ThemeSpec 替换 `palette` 并设置 `appearance` 解析出完整预设 spec，`GET /api/theme` 返回完整预设列表，前端无需自行拼默认值。
- **`x-step`**：给 Web 滑块步长用的注解；服务端结构校验忽略未知 `x-*` 注解，Kotlin 仍会校验正式关键字。

### 3.2 JSON Schema 草案

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "https://stardust.local/schemas/theme-spec-v1.json",
  "title": "星屑 ThemeSpec v1",
  "description": "星屑主题的单一真相源：色彩语义、S8a 星空物理材质、星点图元、S5 夜视锁定覆写与创作护栏。draft 2020-12；x-step / x-presets 为注解。",
  "type": "object",
  "additionalProperties": false,
  "required": ["schemaVersion", "meta", "appearance", "palette", "nightVision", "starfield", "starGeometry", "guards"],
  "properties": {
    "schemaVersion": { "type": "integer", "const": 1, "default": 1, "description": "ThemeSpec 结构版本；S8 只接受 1。" },
    "meta": { "$ref": "#/$defs/meta" },
    "appearance": { "type": "string", "enum": ["standard", "nightVision"], "default": "standard", "description": "standard 使用 palette 并受 AA/Chroma 约束；nightVision 使用锁定的 nightVision 块。" },
    "palette": { "$ref": "#/$defs/palette" },
    "nightVision": { "$ref": "#/$defs/nightVision" },
    "starfield": { "$ref": "#/$defs/starfield" },
    "starGeometry": { "$ref": "#/$defs/starGeometry" },
    "guards": { "$ref": "#/$defs/guards" }
  },
  "$defs": {
    "hex": { "type": "string", "pattern": "^#[0-9A-Fa-f]{6}$" },
    "hexAlpha": { "type": "string", "pattern": "^#[0-9A-Fa-f]{8}$" },
    "meta": {
      "title": "主题元信息",
      "type": "object",
      "additionalProperties": false,
      "required": ["name", "origin"],
      "properties": {
        "name": {
          "type": "string", "minLength": 1, "maxLength": 48,
          "pattern": "^[^\\u0000-\\u001F\\u007F]+$",
          "default": "曜石",
          "description": "展示名；只表示来源，不参与信任判定。"
        },
        "origin": {
          "type": "string",
          "enum": ["obsidian", "silverGelatin", "amberObservatory", "nightVision", "custom"],
          "default": "obsidian"
        }
      }
    },
    "palette": {
      "title": "标准色板（语义 Token）",
      "description": "实色为 6 位；带透明叠层为 8 位 #RRGGBBAA。",
      "type": "object",
      "additionalProperties": false,
      "required": ["background", "surface", "line", "text", "accent", "danger", "stars"],
      "properties": {
        "background": {
          "type": "object", "additionalProperties": false,
          "required": ["canvas", "top", "mid", "bottom"],
          "properties": {
            "canvas": { "$ref": "#/$defs/hex", "title": "画布底", "default": "#07080B" },
            "top": { "$ref": "#/$defs/hex", "title": "背景上层", "default": "#07080B" },
            "mid": { "$ref": "#/$defs/hex", "title": "背景中层", "default": "#090A0E" },
            "bottom": { "$ref": "#/$defs/hex", "title": "背景下层", "default": "#0B0D12" }
          }
        },
        "surface": {
          "type": "object", "additionalProperties": false,
          "required": ["sheet", "elevated", "scrim"],
          "properties": {
            "sheet": { "$ref": "#/$defs/hex", "title": "面板/侧栏", "default": "#101218" },
            "elevated": { "$ref": "#/$defs/hex", "title": "抬升表面/卡片", "default": "#15171E" },
            "scrim": { "$ref": "#/$defs/hexAlpha", "title": "遮罩叠层", "default": "#0506098F" }
          }
        },
        "line": {
          "type": "object", "additionalProperties": false,
          "required": ["hairline", "hairlineStrong"],
          "properties": {
            "hairline": { "$ref": "#/$defs/hexAlpha", "title": "物理 1px 细线", "default": "#FFFFFF0D" },
            "hairlineStrong": { "$ref": "#/$defs/hexAlpha", "title": "强调细线", "default": "#FFFFFF1A" }
          }
        },
        "text": {
          "type": "object", "additionalProperties": false,
          "required": ["primary", "secondary", "muted", "tick"],
          "properties": {
            "primary": { "$ref": "#/$defs/hex", "title": "主文字", "default": "#E8EAEE" },
            "secondary": { "$ref": "#/$defs/hex", "title": "次文字", "default": "#8B92A0" },
            "muted": { "$ref": "#/$defs/hex", "title": "辅助文字（受检）", "default": "#788296" },
            "tick": { "$ref": "#/$defs/hex", "title": "装饰刻度（仅提示）", "default": "#4D5769" }
          }
        },
        "accent": {
          "type": "object", "additionalProperties": false,
          "required": ["primary", "onPrimary"],
          "properties": {
            "primary": { "$ref": "#/$defs/hex", "title": "强调色", "default": "#E8EAEE" },
            "onPrimary": { "$ref": "#/$defs/hex", "title": "强调色上的文字", "default": "#0B0D12" }
          }
        },
        "danger": {
          "type": "object", "additionalProperties": false,
          "required": ["stroke", "text", "surface"],
          "properties": {
            "stroke": { "type": "string", "const": "#A84440", "default": "#A84440", "title": "危险描边（锁定砖红，不接受修改）" },
            "text": { "$ref": "#/$defs/hex", "title": "危险文字（受检）", "default": "#CC625D" },
            "surface": { "$ref": "#/$defs/hexAlpha", "title": "危险叠层", "default": "#A844401F" }
          }
        },
        "stars": {
          "type": "object", "additionalProperties": false,
          "required": ["uncategorized", "minerals"],
          "properties": {
            "uncategorized": { "type": "string", "const": "#D8DCE4", "default": "#D8DCE4", "title": "未分类银白（锁定）" },
            "minerals": {
              "title": "矿物色槽（Daily / Development / Writing / Video / Reference）",
              "type": "array", "minItems": 5, "maxItems": 5,
              "items": { "$ref": "#/$defs/hex" },
              "default": ["#DFC088", "#8AB4C8", "#A699C2", "#C6888A", "#8BAEA2"]
            }
          }
        }
      }
    },
    "nightVision": {
      "title": "暗红夜视锁定覆写（S5 与 Night Vision 预设共用）",
      "description": "所有值均锁定；运行时整块生效，星色不由 palette.stars 直接取色，而按下表 starRamp 映射。",
      "type": "object",
      "additionalProperties": false,
      "required": ["background", "surface", "line", "text", "accent", "danger", "starRamp"],
      "properties": {
        "background": {
          "type": "object", "additionalProperties": false, "required": ["canvas", "top", "mid", "bottom"],
          "properties": {
            "canvas": { "type": "string", "const": "#050101" },
            "top": { "type": "string", "const": "#050101" },
            "mid": { "type": "string", "const": "#050101" },
            "bottom": { "type": "string", "const": "#050101" }
          }
        },
        "surface": {
          "type": "object", "additionalProperties": false, "required": ["sheet", "elevated", "scrim"],
          "properties": {
            "sheet": { "type": "string", "const": "#0F0404" },
            "elevated": { "type": "string", "const": "#180606" },
            "scrim": { "type": "string", "const": "#0401018F" }
          }
        },
        "line": {
          "type": "object", "additionalProperties": false, "required": ["hairline", "hairlineStrong"],
          "properties": {
            "hairline": { "type": "string", "const": "#2A0C0C40" },
            "hairlineStrong": { "type": "string", "const": "#2A0C0C73" }
          }
        },
        "text": {
          "type": "object", "additionalProperties": false, "required": ["primary", "secondary", "muted", "tick"],
          "properties": {
            "primary": { "type": "string", "const": "#C77A74" },
            "secondary": { "type": "string", "const": "#9A5A55" },
            "muted": { "type": "string", "const": "#834B47" },
            "tick": { "type": "string", "const": "#4F2B2A" }
          }
        },
        "accent": {
          "type": "object", "additionalProperties": false, "required": ["primary", "onPrimary"],
          "properties": {
            "primary": { "type": "string", "const": "#B85E58" },
            "onPrimary": { "type": "string", "const": "#120606" }
          }
        },
        "danger": {
          "type": "object", "additionalProperties": false, "required": ["stroke", "text", "surface"],
          "properties": {
            "stroke": { "type": "string", "const": "#A84440" },
            "text": { "type": "string", "const": "#CC625D" },
            "surface": { "type": "string", "const": "#A844401F" }
          }
        },
        "starRamp": {
          "type": "object", "additionalProperties": false,
          "required": ["low", "high", "luminanceMin", "luminanceMax"],
          "properties": {
            "low": { "type": "string", "const": "#8C3F3A" },
            "high": { "type": "string", "const": "#CB6F68" },
            "luminanceMin": { "type": "number", "const": 0.3 },
            "luminanceMax": { "type": "number", "const": 0.72 }
          }
        }
      }
    },
    "starfield": {
      "title": "星空物理与材质参数（S8a 联动）",
      "type": "object",
      "additionalProperties": false,
      "required": ["grain", "l1", "parallax", "zoomDamping", "starSize", "dormancy", "orbit", "link"],
      "properties": {
        "grain": {
          "title": "L0 远景噪点 / 深空微尘",
          "type": "object", "additionalProperties": false, "required": ["opacity", "seed"],
          "properties": {
            "opacity": { "type": "number", "minimum": 0, "maximum": 0.08, "default": 0.025, "title": "grainOpacity", "x-step": 0.001 },
            "seed": { "type": "integer", "minimum": 0, "maximum": 65535, "default": 24317, "title": "噪点种子", "x-step": 1 }
          }
        },
        "l1": {
          "title": "L1 中景暗星",
          "type": "object", "additionalProperties": false, "required": ["density", "uniformity", "opacity", "seed"],
          "properties": {
            "density": { "type": "number", "minimum": 0, "maximum": 0.6, "default": 0.22, "title": "占据率密度", "x-step": 0.01 },
            "uniformity": { "type": "number", "minimum": 0, "maximum": 1, "default": 0.65, "title": "均匀度（1=贴近格心）", "x-step": 0.01 },
            "opacity": { "type": "number", "minimum": 0, "maximum": 0.6, "default": 0.32, "title": "暗星不透明度", "x-step": 0.01 },
            "seed": { "type": "integer", "minimum": 0, "maximum": 65535, "default": 43197, "title": "L1 种子", "x-step": 1 }
          }
        },
        "parallax": {
          "title": "L0/L1 平移视差倍率（L2 恒为 1.0）",
          "type": "object", "additionalProperties": false, "required": ["l0", "l1"],
          "properties": {
            "l0": { "type": "number", "minimum": 0.04, "maximum": 0.12, "default": 0.08, "title": "L0 视差倍率", "x-step": 0.01 },
            "l1": { "type": "number", "minimum": 0.15, "maximum": 0.35, "default": 0.25, "title": "L1 视差倍率", "x-step": 0.01 }
          }
        },
        "zoomDamping": {
          "title": "L0/L1 缩放阻尼指数（L2 恒为 1.0）",
          "type": "object", "additionalProperties": false, "required": ["l0", "l1"],
          "properties": {
            "l0": { "type": "number", "minimum": 0.04, "maximum": 0.12, "default": 0.08, "title": "L0 缩放耦合", "x-step": 0.01 },
            "l1": { "type": "number", "minimum": 0.15, "maximum": 0.35, "default": 0.25, "title": "L1 缩放耦合", "x-step": 0.01 }
          }
        },
        "starSize": {
          "title": "L2 主星等大小缩放系数（基准 r = min(11.5, 3.0 + 2.85*ln(1+n)) dp）",
          "type": "object", "additionalProperties": false, "required": ["baseDp", "logCoefficient", "maxDp"],
          "properties": {
            "baseDp": { "type": "number", "minimum": 2.2, "maximum": 4.0, "default": 3.0, "title": "基础半径 dp", "x-step": 0.1 },
            "logCoefficient": { "type": "number", "minimum": 1.8, "maximum": 4.0, "default": 2.85, "title": "对数系数", "x-step": 0.05 },
            "maxDp": { "type": "number", "minimum": 8.0, "maximum": 14.0, "default": 11.5, "title": "最大半径 dp", "x-step": 0.1 }
          }
        },
        "dormancy": {
          "title": "30 天未动暗化曲线",
          "description": "THRESHOLD 为既有二值规则（RAW 叶节点、applyDimming 开启、严格超过 30 天后亮度 0.35），是默认且行为不变；RAMP 才启用 floor/exponent 连续衰减。两者都只对 RAW 叶节点生效。",
          "type": "object", "additionalProperties": false, "required": ["mode", "windowDays", "floor", "exponent"],
          "properties": {
            "mode": { "type": "string", "enum": ["THRESHOLD", "RAMP"], "default": "THRESHOLD", "title": "暗化模式（THRESHOLD 保留旧行为 / RAMP 分段曲线）" },
            "windowDays": { "type": "integer", "const": 30, "default": 30, "title": "固定观察窗（天）" },
            "floor": { "type": "number", "minimum": 0.15, "maximum": 0.8, "default": 0.35, "title": "RAMP 终点及 THRESHOLD 暗化亮度系数", "x-step": 0.01 },
            "exponent": { "type": "number", "minimum": 0.5, "maximum": 2.0, "default": 1.0, "title": "RAMP 曲线指数（THRESHOLD 模式忽略）", "x-step": 0.05 }
          }
        },
        "orbit": {
          "title": "星轨 / 测绘环线型",
          "type": "object", "additionalProperties": false, "required": ["widthDp", "pattern"],
          "properties": {
            "widthDp": { "type": "number", "minimum": 0.4, "maximum": 1.6, "default": 0.7, "title": "线宽 dp（换算物理 px 后钳制 >= 1 物理 px）", "x-step": 0.05 },
            "pattern": { "type": "string", "enum": ["SOLID", "DASHED", "DASH_DOT"], "default": "SOLID" }
          }
        },
        "link": {
          "title": "星点连线线型",
          "type": "object", "additionalProperties": false, "required": ["widthDp", "pattern"],
          "properties": {
            "widthDp": { "type": "number", "minimum": 0.4, "maximum": 2.0, "default": 0.75, "title": "线宽 dp（换算物理 px 后钳制 >= 1 物理 px）", "x-step": 0.05 },
            "pattern": { "type": "string", "enum": ["SOLID", "DASHED", "DASH_DOT"], "default": "SOLID" }
          }
        }
      }
    },
    "starGeometry": {
      "title": "星点成熟度图元变体",
      "description": "仅三种测绘图元；不存在四角星或对角尖刺选项。",
      "type": "object",
      "additionalProperties": false,
      "required": ["RAW", "INCUBATING", "LANDED"],
      "properties": {
        "RAW": { "type": "string", "enum": ["DOT", "RING", "CROSSHAIR"], "default": "DOT" },
        "INCUBATING": { "type": "string", "enum": ["DOT", "RING", "CROSSHAIR"], "default": "RING" },
        "LANDED": { "type": "string", "enum": ["DOT", "RING", "CROSSHAIR"], "default": "CROSSHAIR" }
      }
    },
    "guards": {
      "title": "创作护栏",
      "type": "object", "additionalProperties": false,
      "required": ["chromaGuard"],
      "properties": {
        "chromaGuard": { "type": "boolean", "default": true, "title": "矿石色域锁（默认开启，可手动解锁）" }
      }
    }
  },
  "x-presets": {
    "obsidian": {
      "label": "曜石", "summary": "默认基线：中性曜石、克制微光、零默认紫。",
      "order": 0, "baseline": true, "appearance": "standard"
    },
    "silverGelatin": {
      "label": "冷调银盐暗房", "summary": "冷灰蓝银盐层次，低饱和矿物星色。",
      "order": 1, "baseline": false, "appearance": "standard",
      "paletteOverrides": {
        "background": { "canvas": "#0B0D10", "top": "#0C0F13", "mid": "#10151A", "bottom": "#131A20" },
        "surface": { "sheet": "#171E25", "elevated": "#1F2831", "scrim": "#06090C8F" },
        "line": { "hairline": "#E6EDF214", "hairlineStrong": "#E6EDF22E" },
        "text": { "primary": "#E6EDF2", "secondary": "#A9B7C2", "muted": "#8C9BA7", "tick": "#5E6E7A" },
        "accent": { "primary": "#DCE7EE", "onPrimary": "#0A1116" },
        "danger": { "stroke": "#A84440", "text": "#D47870", "surface": "#A844401F" },
        "stars": {
          "uncategorized": "#D8DCE4",
          "minerals": ["#C9B58C", "#8FAFBF", "#A9A3BC", "#C09A9C", "#92AEA7"]
        }
      }
    },
    "amberObservatory": {
      "label": "暖琥珀微光", "summary": "暖琥珀台灯与旧纸张温度，低亮度仍清晰。",
      "order": 2, "baseline": false, "appearance": "standard",
      "paletteOverrides": {
        "background": { "canvas": "#0C0906", "top": "#0D0A07", "mid": "#120D09", "bottom": "#17110C" },
        "surface": { "sheet": "#1B140E", "elevated": "#251B13", "scrim": "#0704028F" },
        "line": { "hairline": "#F0E7D914", "hairlineStrong": "#F0E7D92E" },
        "text": { "primary": "#F0E7D9", "secondary": "#C0B09A", "muted": "#A8947A", "tick": "#7A6851" },
        "accent": { "primary": "#E8C48A", "onPrimary": "#1A1208" },
        "danger": { "stroke": "#A84440", "text": "#D67B6E", "surface": "#A844401F" },
        "stars": {
          "uncategorized": "#D8DCE4",
          "minerals": ["#E3BC84", "#A8B8B8", "#BDA9C0", "#D1998C", "#9EAEA0"]
        }
      }
    },
    "nightVision": {
      "label": "夜视基线", "summary": "与 S5 联动的锁定暗红低光基线；不参与 4.5:1 与 Chroma Guard。",
      "order": 3, "baseline": false, "appearance": "nightVision"
    }
  }
}
```

### 3.3 预设与实测对比度

四套预设共用星空物理默认值，差异只在标准 `palette`（Night Vision 切换为锁定 `nightVision` 块）。以下标准模式最小对比度为按 6 个文字承载面（`background.canvas/top/mid/bottom` + `surface.sheet/elevated`）与 `onPrimary vs accent.primary` 计算并四舍五入到两位小数的规划值，实施时由单测复算：

| 预设 | `meta.origin` / `appearance` | `text.primary` 最小值 | `text.secondary` 最小值 | `text.muted` 最小值 | `danger.text` 最小值 | `onPrimary` 对比度 | Chroma Guard | 4.5:1 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Obsidian（默认） | `obsidian` / `standard` | 14.86 | 5.73 | 4.63 | 4.66 | 16.14 | 通过 | 通过 |
| Silver Gelatin | `silverGelatin` / `standard` | 12.63 | 7.28 | 5.24 | 4.78 | 15.12 | 通过 | 通过 |
| Amber Observatory | `amberObservatory` / `standard` | 13.77 | 7.97 | 5.77 | 5.56 | 11.19 | 通过 | 通过 |
| Night Vision | `nightVision` / `nightVision` | 6.06 | 3.72（锁定） | 2.87（锁定） | 5.13 | 4.53 | 豁免（锁定） | 明确豁免 |

- `text.tick` 在三套标准预设中均低于 4.5:1（装饰刻度），不阻断保存，仅在暗房显示提示。
- Night Vision 的 `nvTextMuted #834B47` 与 `nvAccentPrimary #B85E58` / `#120606`、`nvDangerMuted #A84440` 均为 schema 常量；其低对比是故意锁定的低光取舍，不能由自动校准或解锁 Chroma 绕过。

### 3.4 标准主题受检对与锁定值

- **25 个受检对**：`palette.text.primary`、`palette.text.secondary`、`palette.text.muted`、`palette.danger.text` 各自对 `palette.background.{canvas,top,mid,bottom}` 和 `palette.surface.{sheet,elevated}`（4 × 6 = 24），再加 `palette.accent.onPrimary` 对 `palette.accent.primary`（1）。
- **明确不参与硬门槛**：`palette.text.tick`（装饰，仅建议）、`palette.danger.stroke`（锁定非文本 `#A84440`，只检查“是否仍为锁定值”）、所有带 alpha 的叠层（`scrim`、`hairline`、`hairlineStrong`、`danger.surface`）。
- **`appearance = nightVision`**：跳过上述 25 对与 Chroma Guard；不修改锁定 `nightVision` 块。`palette` 仍按结构 schema 校验并原样保存，以切回标准模式时恢复。

---

## 4. 算法与光学实现细节

### 4.1 S8a 三层结构与坐标

- **L2 主星图（1.0×）**：沿用既有世界变换 `screen = world * s + viewport.offset`（含既有 3D 投影/手势逻辑与缩放范围），只替换图元、材质参数和颜色来源，不重写交互模型。
- **L0 远景噪点 / 深空微尘**：256×256 噪声纹理，屏幕空间平铺；平移倍率 `p0 = parallax.l0`（默认 0.08），缩放耦合 `d0 = zoomDamping.l0`（默认 0.08）。
- **L1 中景暗星**：确定性伪随机格点表，屏幕空间平铺；`p1 = parallax.l1`（默认 0.25），`d1 = zoomDamping.l1`（默认 0.25）。
- **任意视口下公式**（C 为画布中心像素，offset 为既有 viewport 平移像素，s 为当前缩放）：
  - 缩放阻尼（对数空间）`S_l = s^{d_l}`。它不是时间弹簧/缓动动画，不新增 `Animatable`；手势落点即结果，因此不产生持续动画帧，也不会因系统动画倍率改变操作延迟。L2 等价于 `d=1`，不被该式改写。
  - L0/L1 层内坐标 `u` 到屏幕：`screen = C + (u - C) * S_l + viewport.offset * p_l`。
  - 平铺相位：`phase = floorMod(C * (1 - S_l) + viewport.offset * p_l, tilePeriod_l * S_l)`；tile 周期在 L0 为 256 物理 px（纹理纹素 1:1），在 L1 为 `1024dp * density` 转成的物理 px。先取模再变换，避免长距离拖动后浮点相位变大、跨 tile 时精度抖动；`floorMod` 保证负偏移也在 `[0, period)`。
  - `s = 1, p = 1, d = 1` 时公式退化为 L2 的 `world + offset`，三层无缝衔接；实际 p、d 由主题 clamp 到 schema 范围。
- **接缝/不露边证明要点**：L0 使用 `TileMode.Repeated`（X/Y 双向）+ `FilterQuality.None`，噪声图生成时四边按同一 256 周期取哈希，重复接缝两侧像素来自连续周期；L1 每个格点由 `(tileX mod 32, tileY mod 32, seed)` 确定性生成，边界格点以模 32 环绕，绘制时按 phase 平铺覆盖视口加一列/一行冗余，不会在 tile 交界出现“突变/空洞”。拖到任意整数倍周期，实际只换相位，不重建资源。
- **绘制顺序**：背景底色/渐变（现有 → 主题 `background`）→ L0 噪点（shader `drawRect`）→ L1 暗星点阵 → L2 世界层（变换后画星轨/连线/星点/文本）→ 交互 overlays。L0/L1 不在 L2 的缩放 canvas 变换内画，避免世界缩放影响其屏幕空间阻尼。

### 4.2 L1 确定性伪随机与参数含义

- **网格**：一个 tile 固定 `1024dp × 1024dp`，`32 × 32` 个 `32dp` 单元（共 1024 格）；tile 大小/格大小是引擎常量不暴露为 Token，避免高密度或超大 tile 造成不可控绘制量。
- **哈希**：对 `(seed, cellX, cellY, salt)` 使用 SplitMix64 混合后取高位转 `[0,1)` 的 `hash01`；同一主题/密度/种子在任意设备、任意 JVM 进程得到同一序列（纯整数位运算，不依赖 `java.util.Random` 实现细节或时间）。
- **占据**：`hash01(seed, cx, cy, 0) < density` 决定该格是否有暗星；`density` 是格占据率，最大 0.6 防止过密。
- **位置与均匀度**：`x = (cx + 0.5 + (hash01(...,1) - 0.5) * (1 - 0.75 * uniformity)) * cell`，y 同理用 salt 2；`uniformity=1` 时抖动幅度只有 25%（靠近格心、近规则测绘点阵），`uniformity=0` 时保留完整格内随机抖动；两端都仍保持每格至多一颗，得到可预测的密度上限。
- **明暗/大小分级**：另两个 hash 决定 3 档半径（`0.55 / 0.80 / 1.05dp`，以物理 px 绘制并最低 1px 可见）与 alpha 档（`opacity * 0.55..1.0`）；颜色由有效 `stars.uncategorized`/`nightVision.starRamp.low` 派生，L1 是“暗星”，永不使用主星满亮度。
- **L0 噪点**：每像素 SplitMix64 生成 alpha 掩码 `alpha = grain.opacity * (hash/255)`，RGB 为白（由有效色板的星尘色/夜视红经缓存的 `ColorFilter` 着色）；256×256 生成一次约 65K 次哈希，仅初始化/改 seed 时付费，不逐帧执行。

### 4.3 Canvas 缓存、失效与零 GC 策略

| 层 | 缓存内容 | 何时构建/失效 | 绘制期禁止事项 |
| --- | --- | --- | --- |
| **L0** | 256×256 `ImageBitmap`（A8/ARGB 噪声 alpha 掩码）、`ImageShader(TileMode.Repeated, TileMode.Repeated)`、`Paint`（`filterQuality = FilterQuality.None`）、着色 `ColorFilter`、`Matrix` | 首次及 `grain.seed` 变化时重建位图；颜色/alpha 系数变化只改缓存 Paint 的 `colorFilter`/`alpha`；不因视口平移重建 | 不重新生成像素、不新建 Shader/Paint/Matrix、不使用 `FilterQuality.Low/Medium/High` 或 `TileMode.Clamp` |
| **L1** | 预计算的 `FloatArray` 分桶（按尺寸档 × alpha 档，x/y 成对排好）、各桶 `Paint`（圆点、round cap）、tile 点数；有效密度/均匀度/种子/屏幕 density/省电或夜视降阶系数为缓存 key | key 不变跨帧复用；主题编辑保存、密度/种子变化、屏幕密度变化、省电/夜视模式翻转时一次性重建；普通手势/帧变化不重建 | 不在 draw 里遍历 1024 格、`List<Offset>` 临时装箱、`mutableListOf`/`ArrayList` 扩展、`random()`、字符串格式化；用原生 `drawPoints` 写预分配数组，必要时以 `canvas.save/translate/scale` 复用同一批点表 |
| **L2** | 既有 `StarRenderSnapshot`、星点/连线几何列表；新增按主题的图元模板与 `PathEffect`、线 `Paint` 缓存；渐变/背景用 `drawWithCache` | 数据、星图尺寸或主题变化才重建 snapshot/cache；手势只改 viewport | 不为每颗星 `Path()`/`Brush`/`Stroke()`/`Color` 包装对象；不每帧重算暗化/半径（在 snapshot/主题映射阶段算）；不使用每帧 `saveLayer`（避免分配离屏层） |

- **L2 不做离屏位图缓存**：主星图随缩放/3D 投影/文本清晰度变化，位图会糊且失效条件复杂；L2 保留直接硬件加速绘制，只缓存对象与几何，保证缩放清晰。
- **失效边界**：视口（平移/缩放）只更新绘制参数，不触发资源重建；手势回调写入既有 viewport state，一帧一次绘制；主题保存/SSE 新版本仅当有效字段（星场/图元/颜色/模式）变化才生成新缓存 key，纯文案/非视觉 meta 变化不重建星场缓存。Compose 层用 `remember`/`derivedStateOf` 持有资源，在 `DrawScope` 外初始化；不把大对象放入每帧生成的 `State`。
- **GC 抖动验收思路**：绘制回调不分配堆对象（除 Compose/系统内部）；真机用 Android Studio Memory/Allocation 或可用的 Perfetto/ART 日志观察拖动 60 秒无周期性 GC 锯齿；JVM 侧只测纯数学无共享可变状态，不以脆弱的“分配字节数”作唯一门槛。

### 4.4 系统模式、夜视与 S5 联动

| 条件 | 背景视差/缩放 | L0 / L1 强度 | 装饰动画 | 颜色 |
| --- | --- | --- | --- | --- |
| 默认 | `p,d` 取主题值 | 取主题值 | 无（S8a 删除旧呼吸/环绕/闪烁/发光） | 主题 palette / 星色 |
| 系统「减弱动态效果」或 animator scale = 0 | 冻结 L0/L1：`p*=0, d*=0`（S=1、不随视口移动）；L2 仍可手动拖动/缩放（直接操纵不是装饰性动效） | 强度仍取主题 | 无（本已无环境动画，保留输入反馈所需状态变化） | 不变 |
| 系统省电模式（未减弱动态） | 同上，背景不跟随；不做持续重绘 | `grain.opacity *= 0.5`、`l1.density *= 0.5`（档位重算一次） | 无，仅交互时重绘 | 不变 |
| S5 夜视（`active.nightVision=true`）或主题 `appearance=nightVision` | `p,d` 各乘 `0.5`；可选择同时减弱动态则按上两行 | `grain.opacity *= 0.6`、`l1.density *= 0.55`、`l1.opacity *= 0.55`；上限不溢出 | 无；保留 S5 既有专注计时/状态机 | 整页 `nightVision` 块；所有星点/连线/L0/L1 只走 `#8C3F3A..#CB6F68` 红 ramp，**零白星/白尘** |

- **优先级**：系统减弱动态/省电 > 夜视降阶的叠加（乘法可交换）；主题 `appearance` 与 S5 临时夜视取或运算：`effectiveNightVision = themeSpec.appearance == nightVision || focusUiState.active?.nightVision == true`。S5 结束只撤销临时项，不写回/修改 ThemeSpec。
- **夜视星色公式**（与现有 S5 观感一致）：源 sRGB 线性化 → `L = 0.2126R + 0.7152G + 0.0722B` → `t = clamp((L - 0.30) / (0.72 - 0.30), 0, 1)` → `R = lerp(140, 203, t)/255`，`G = lerp(63, 111, t)/255`，`B = lerp(58, 104, t)/255`，alpha 保留。输出端点 `#8C3F3A` 与 `#CB6F68`。由于所有星/尘/线均经该映射或直接使用该色系，不存在白点；Night Vision 预设与 S5 临时夜视用同一函数，不再维护第二套 `nightVisionStarColor`。
- **S5 兼容**：不改 `FocusSessionController`、DND、前台服务、计时/通知；仅读取其 `state` 的 `active?.nightVision` 进入有效主题解析。`StardustTheme(nightVision = true)` 的旧预览重载保留，内部变为同一 NV 映射。
- **旧渲染清理（S8a 的硬前置，不是只换配色；三条生产入口全部迁移）**：`StarMapCanvas.kt` 的 RADIAL 光晕渐变、near-white 核心混色、RAW 2.5–4.5s 正弦呼吸、INCUBATING 环绕粒子、LANDED 尖刺、`drawLandingEffect` 的着陆光带/发光粒子与 `drawDust` 呼吸尘光全部删除；`StarMapScene.kt` 的 `coreColor` 直接取有效星色（不向 `STAR_CORE_NEAR_WHITE` 混色），旧 `StarOrnament` 不再绘制。事实核对：`StarMapCanvas` 有三个生产调用方——`StarMapScreen.kt`（星图）、`FocusActiveScreen`（经 `FocusHost`，S5 专注）、`StarTimelapseScreen.kt`（S6 星轨回放）；旧 `StarMapBackdrop` 只被 `StarMapCanvas` 的 `drawDust` 和两处 `shouldAnimate` 调用。因此**不保留旧签名或旧预览隔离层**：S8a 内同时修改三处调用方接入唯一的新渲染器（L0/L1 + 新 L2）。`StarMapScreen` 删除 `rememberStarMapMotionTicks` 与 `motionTimeNanos` 参数链（`StarMapScreen → FocusHost → FocusActiveScreen → StarMapCanvas`）；`StarTimelapseScreen` 删除旧尘光时钟与 `motionTimeNanos`，仅保留 `progress` 驱动的回放（暂停/恢复/拖动仍受 `motionEnabled` 控制），L0/L1 资源按主题缓存、不随快照重放重建；S5 专注继续使用 `motionEnabled` 做 `FocusAntiBurnIn.shiftFor` 与星场冻结，夜视通过有效外观进入同一渲染器。`StarMapBackdrop.kt` 与其 `StarMapBackdropTest.kt` 删除，唯一仍被回放门控和星图冻结需要的纯函数 `shouldAnimate(animatorScale, powerSave)` 迁入 `StarfieldMath.kt` 并测试。**验收**：`StarMapCanvas.kt`、`StarMapScene.kt` 中旧 `StarOrnament`/halo/breath/particle/glow 绘制零命中，`rememberStarMapMotionTicks`/`StarMapBackdrop` 引用零命中；真机按 §6.3 第 2、5、8 项验静止不重绘、夜视全屏无白点与 S5/S6 回归。结果：星图进入稳态后除拖动/缩放/主题或数据变化外不产生逐帧重绘，S5 仅保留专注自身计时/防烧屏位移。

### 4.5 L2 图元、线型、半径与暗化

- **坐标单位（先澄清现有事实）**：`StarMapCanvas` 的世界变换是 `translate(viewport.offset)` 后 `scale(s, pivot = Offset.Zero)`，没有额外乘 `density`；`StarMapScene` 已把 dp 位置与半径乘 `density` 写入世界坐标，所以世界坐标、radii 和世界空间 stroke 的单位都是**物理 px**（屏幕像素 = 世界 px × `s`）。
- **半径**：在默认参数下精确等于既有 `r = min(11.5, 3.0 + 2.85 * ln(1 + n))`（单位 dp，n 为总后代数/既有聚合输入；具体聚合数据不变）：`r(n) = min(starSize.maxDp, starSize.baseDp + starSize.logCoefficient * ln(1 + n))`，n 范围与既有约束一致；绘制前 `worldRadiusPx = r(n) * density`（与现状一致）。大小系数只改变这一公式的参数，不改变聚合数据。
- **30 天暗化（保留旧语义为默认，曲线是显式新模式）**：
  - `mode = THRESHOLD`（默认，行为与现状完全一致）：只有 `status == RAW && totalDescendants == 0` 的星点参与，且 `applyDimming = true`；到期时刻 `dimDue = lastInteractedAt + 30 天`；`now > dimDue`（严格大于）时 `dimBrightness = floor`（默认 0.35），否则 `1.0`；`isDimmed` 二值成立；`StarDimRefresh` 仍在 `dimDue + 1ms` 调度一次；快速录入/时光回溯等重放路径传 `applyDimming = false` 不受影响。`exponent` 在此模式被忽略；默认值不产生线性衰减，文档不再声称旧实现有曲线。
  - `mode = RAMP`（可选启用）：`ageDays = (now - lastInteractedAt) / 86_400_000.0`；`dimBrightness = 1 - (1 - floor) * clamp(ageDays / windowDays, 0, 1)^exponent`（`ageDays <= 0` → 1，`>= windowDays` → `floor`）。仍只作用于 `RAW` 叶节点且 `applyDimming = true`，`windowDays` 锁定 30。保留 `isDimmed = now > dimDue` 作为“是否跨过 30 天”的语义标志（例如未来交互/查询使用），但 RAMP 的视觉亮度只看 `dimBrightness`，因此恰好 30 天时为 `floor` 而标志仍为 false，这是明确契约。刷新由 `StarDimRefresh` 承担：`RAMP` 下在 `[now, dimDue]` 内至少每约 6 小时或下一个可见亮度量化边界重算快照（`next = min(due, now + 6h)`，`due` 后不再调度）；设备休眠恢复时按当前时钟立即重算一次，不新增后台任务。
  - 快照增加 `dimBrightness: Float = 1f`；`StarRenderSnapshot` 的亮度计算乘它。默认 `THRESHOLD` 下与旧快照逐点等价；`RAMP` 新增测试覆盖分段刷新与亮度。schema 的 `mode` 默认 `THRESHOLD`，使生成默认主题不会无意改变既有 30 天行为。
- **图元变体**（`starGeometry` 映射）：
  - `DOT`：实心圆点，半径 r，使用星点有效色。
  - `RING`：空心测绘环，中心留空、描边用星点有效色与 `orbit.widthDp`（低倍率物理 1px 钳制）。
  - `CROSSHAIR`：仅水平与垂直两轴、以 r 为基准的测绘准星，中心留缝（如臂长 1.35r、中心缺口 ±0.35r）；线端平直，绝不使用对角尖刺/四角星轮廓。
  - 星点主色：标准模式取分类有效色（种子色映射后的矿物色/自定义色/未分类银白）；夜视取 red ramp。`text` 标签/刻度一律使用有效 `palette.text` / `nightVision.text`，不使用白字；装饰刻度用 `text.tick`。
- **星轨/连线**：
  - `orbit.pattern` 控制星轨/测绘环路径，`link.pattern` 控制星点连线；`SOLID` 无 `PathEffect`；`DASHED` 使用 `[3w, 2w]`；`DASH_DOT` 使用 `[3w, 1.5w, 0.5w, 1.5w]`（w 为世界单位线宽，加 round/square cap；dash 周期按 w 同步缩放，缓存 `PathEffect`）。
  - **物理 1px 线宽钳制（按既有坐标定义）**：世界坐标即物理 px，变换仅 `scale(s)`；期望线宽 `widthDp` 先换算 `widthPx = widthDp * density`，再取**世界线宽** `worldWidthPx = max(widthDp * density, 1f / s)`。其在 Canvas 世界空间写入 `Stroke(width = worldWidthPx)`，在 `scale(s)` 下屏幕厚度为 `worldWidthPx * s = max(widthDp * density * s, 1f)`，因此任意 `s > 0` 和任意 density 下都至少 1 物理 px；低缩放时钳制分支给出 `worldWidthPx = 1/s`，屏幕厚度恰为 1px。对星轨、连线、测绘环、准星描边统一应用；不要用 dp 值直接当世界 stroke，也不要误用 `1/(density*s)`。`widthDp * density` 是 `px` 量，不是 dp；例如 density=2.625、widthDp=0.7、s=0.2 时 `worldWidthPx = 5px`、屏幕 1px；s=4 时 `worldWidthPx = 1.838px`、屏幕 7.35px。既有 `StarMapCanvas.minWorldStroke = hairlinePx / scale` 的 1px 思路保留，但单测与验收以本公式为准。
  - **星点线段在低倍率下的虚化**：线宽钳制与 dash 保持世界坐标定义，缩放变小时 dash 更短但不低于 1px 线厚，避免“消失的断线”；线宽/图元/相位不新增任何光晕、阴影或发光图层。

### 4.6 分类矿物色与夜视映射

- `palette.stars.minerals` 槽序与 `StarSpectrum.categoryColors` 既有出厂序一致：Daily、Development、Writing、Video、Reference。主题保存或切换后，`StarMapScreen` 的 `categoryColors` 生成规则：
  1. 标准外观：分类 `colorHex` 解析成功且**不等于**任一旧出厂种子色 → 保留用户自定义色；等于第 i 个旧出厂种子色 → 使用有效主题 `palette.stars.minerals[i]`；解析失败/缺失 → `palette.stars.uncategorized`（固定 `#D8DCE4`）。
  2. 夜视外观或 S5 临时夜视：先取上述标准模式下的解析色（等于原分类色或主题矿物色），再全部经 §4.4 ramp 映射为红系；未分类源色 `#D8DCE4` 同样映射。这样即使自定义分类是亮白/亮青，夜视下也不会出现白星。
- 此映射只发生在渲染/内存视图，不写回 `CategoryEntity.colorHex`，不改变分类管理页、导入导出备份或任何 Room schema。旧出厂种子色常量继续由 `CategoryRules` 保留，用于同值判定。

### 4.7 矿石色域锁（Chroma Guard）

- **作用范围**：仅 `appearance=standard` 且 `guards.chromaGuard=true` 时，检查 `palette` 内所有颜色（含 alpha token 的 RGB；alpha 不参与饱和度计算），但跳过锁定 `palette.danger.stroke`；`nightVision` 块是整块常量，不参与。`guards.chromaGuard=false` 时完全跳过本检查（手动解锁），仍受结构 schema、锁定值、对比度与 A/B 安全约束。
- **数学**：对最终将写入的 8-bit RGB（不是调色前的浮点中间值；alpha 丢弃）做 sRGB → HSL，`H∈[0,360)`、`S∈[0,1]`。判定为违反并拒绝保存若任一：
  1. `S > 0.72`：过高饱和度（霓虹类）；边界 `S = 0.72` 允许（比较用未四舍五入值）。
  2. `260 <= H <= 325` 且 `S > 0.40`：赛博紫波段（含两端边界；灰色 S≈0 永不命中）。
- **反馈**：每条违反返回 `{ path, code: "CHROMA_GUARD_VIOLATION", hue, saturation, chromaGuard: true }`；提示用户降低饱和度或关闭色域锁，**不会**通过自动亮度校准改 S/H 来“偷偷解锁”。
- **与 Auto-tune 的关系**：连续域里亮度校准固定 H、S；但 8-bit 量化后的 RGB 重新转 HSL 时 H/S 可能轻微漂移（低饱和/近灰时色相甚至不稳定）。因此最终建议必须把量化后的实际 RGB 再送入本守卫检查，不得仅在连续解上验一次就宣称通过。若量化候选触发守卫（例如贴边的紫色经量化后 S 越过阈值），丢弃该候选并继续沿固定 H0、S0 的合法候选搜索；不会通过放宽阈值绕过。
- **预设基线**：Obsidian/Silver/Amber 的所有色 token 均低于阈值（按上述公式验算）；默认守卫开启。阈值是提案，若 Gate 1 要求更宽松/更严格，只需调整 `ChromaGuard.kt` 常量并更新单测，不改 schema 字段。

### 4.8 保色相自动亮度校准（Auto-tune Luminance）

**目标**：仅对标准主题中未达到 4.5:1 的可编辑前景文字 token，提供确定性建议；不自动落盘，不修改砖红描边、装饰 `tick` 与锁定 NV 块。

1. **输入**：失败的前景 token `fg`（例如 `palette.text.muted`）及其全部相关背景：四个 `palette.background.*` 与 `palette.surface.sheet/elevated`；对 `accent.onPrimary` 只对 `accent.primary`。将 fg 转 HSL，取出 `H0, S0, L0`。
2. **连续域保持色相与饱和度（不是 8-bit 相等承诺）**：连续候选只改变 `L∈[0,1]`：`fg(L) = hslToRgb(H0, S0, L)`。`L→Y(L)`（WCAG 相对亮度）对固定 H,S 连续且严格单调递增（HSL 定义下各通道随 L 单调，加权和单调），从 `Y(0)=0` 到 `Y(1)=1`。**仅连续解**保证 H、S 数值不变；把结果量化成 8-bit RGB 后再转回 HSL，色相和饱和度会因通道舍入而漂移（越接近灰/黑/白越不稳定），因此不把“Hue/Saturation 逐位不变”当作离散输出的验收条件；离散阶段用下面的显式候选定义与实际 RGB 复算来裁决。
3. **每个背景的可行亮度**：背景相对亮度 `Yb`。4.5:1 要求前景 `Y` 不在禁止带 `(low, high)` 内，其中 `low = (Yb + 0.05) / 4.5 - 0.05`，`high = 4.5 * (Yb + 0.05) - 0.05`。若 `Y <= low` 则前景更暗仍达标；若 `Y >= high` 则更亮达标；两者与 `Yb` 的相对关系由公式自然涵盖，无需假设置身“深色主题”。
4. **多背景交集**：把所有相关背景的禁止带裁剪到 `[0,1]`，求并集 `F`；可行亮度集合 `A = [0,1] \ F`（一组闭区间，边界按 `>=4.5` 视为可行）。例如背景都在暗部时通常 `A=[high_max,1]`；若前景同时叠在明暗悬殊的背景上，`A` 可能为空或只剩细窄区间，按真实数学判定。
5. **反解到 L**：对每个可行亮度区间 `[a,b]`，在 `L∈[0,1]` 上用二分搜索求 `L_a = min{L | Y(L) >= a}`、`L_b = max{L | Y(L) <= b}`（固定 H,S 下 `Y(L)` 单调；32 次迭代到 `<1e-7`，对 `a=0`/`b=1` 用端点 0/1）。所有可行 L 区间中选距 `L0` 最近的点 `L*`（两端距离并列时优先不改变方向、再取较小 L，保证确定性）；若 `L0` 本来就在可行区间直接返回“无需调整”。这一步就是“锁定 Hue，只微调 Lightness”。
6. **离散候选与确定性量化（取代“按 1/255 通道步进”）**：
   - **规范映射** `Q(H,S,L)`：标准 HSL→sRGB（普通 HSL，不是 OKLCH），输出 `c ∈ [0,1]`；每通道量化为 `q(c) = floor(clamp(c, 0, 1) * 255 + 0.5)`（四舍五入，整数 0..255），`toHexUpper` 输出 `#RRGGBB`。`H0,S0` 固定为输入色连续 HSL 值，只有离散 `L_k = k / 1024 (k = 0..1024)` 变化。
   - **候选集合** `C`：对 `k=0..1024` 依次应用 `Q(H0,S0,L_k)`，按 24-bit RGB 去重，保留每个唯一颜色首次出现（最小 k）的顺序；这是契约规定的规范可达集合，不依赖随机数/平台色彩管理。`k` 单调增大意味着沿固定 H,S 射线从黑到白移动。
   - **离散判定**：对每个候选的实际 hex，重新计算 `Y8`（8-bit sRGB→线性化→`0.2126R+0.7152G+0.0722B`），并对全部相关对计算 `minContrast8`，同时可等价检查 `Y8` 不在任一背景的禁止带内；另把该 hex 送 Chroma Guard（若守卫开启）。只有 `minContrast8 >= 4.5` 且色域锁通过（结构/锁定约束此处不涉及）的候选才是合法候选。
   - **选择**：令 `k0 = round(clamp(L0, 0, 1) * 1024)`（k0 为原色连续明度在网格上的最近格点）。在所有合法候选中取首次 k 使 `|k - k0|` 最小的；若两候选距离相等，优先 `k` 与连续解 `L*` 同侧（`(k - k0)` 与 `(L* * 1024 - k0)` 同号），仍并列则取较小 k，保证确定性。若候选 `k` 就是原色（`after == before`）且原色本已通过对比度，不属于“调整”；本流程只对失败前景运行，原色必非法，所以合法候选必与原色不同。
   - **不过度调整（回退一步定义）**：设选中候选的首次 k 为 `k*`，在按首次 k 升序的去重候选序列中取朝 k0 方向紧邻的候选 j（`k* < k0` 时取下一个更大 k 的候选；`k* > k0` 时取前一个更小 k 的候选；`k* == k0` 时看两侧紧邻项）。若 j 存在且 `|j - k0| < |k* - k0|`（即它确实更接近原色），则 j 必须不是合法候选（至少对比度 `<4.5` 或触犯守卫）；否则按“合法集中取最近”选择规则就会选 j。若 j 跨过 k0 后距离反而更大或不存在紧邻项，则没有更近的回退候选，该断言不适用。此定义避免把“跨过 k0 但更远”的候选误当作回退；单测逐项验证此不变量，防止“超过 4.5 很多”的过调结果。
   - 若连续可行集为空，或 `C` 中没有任何合法候选，进入第 7 步无解；不会无限步进、不会随机扰动通道、不会为了达标去降低守卫阈值。
7. **无解处理**：可行集合 `A` 为空，或规范候选集 `C` 中无可同时满足实际对比度与色域锁的 8-bit 颜色时，不改变 H/S 硬凑；违反项 `autoTune: null`，`reason: "UNRESOLVABLE_AT_FIXED_HUE"`，提示用户调整背景或解锁/改前景色。不得自动把颜色推成纯白或切换色相。
8. **输出与验收口径**：每个建议 `{ path, before, after, beforeMinContrast, afterMinContrast, requiredRatio: 4.5, hueBefore, hueAfter, hueDeltaDeg, saturationBefore, saturationAfter, deltaLightness, quantized: true, guardPassed: true }`；其中 `hueAfter/saturationAfter` 是从 `after` 实际 8-bit RGB 重算的 HSL，`hueDeltaDeg` 是环差绝对值（仅当输入与输出有彩度、色相可定义时给出；灰色可为 null），`deltaLightness` 为 `|L_after - L_before|`（8-bit 后重算的 L 差）。`hueBefore/hueAfter` 不是相等证明，只是让用户与测试看到量化漂移。服务端返回前用完整校验器（结构+色域锁+对比度）再次校验 `after`，且断言 `after != before`、`afterMinContrast >= 4.5`、所有相关对重算达标、色域锁（若开启）通过；建议本身不写盘，输入与原色不被修改。JVM 测试对连续域断言 H/S 精确保持（容差 1e-9）；对离散输出只断言实际 RGB 的对比度/守卫/最近性，另对**非退化样本**（`S0>=0.25`、`0.15<=L0<=0.85`，且 `before` 与 `after` 各自 8-bit RGB 的 `max−min >= 32/255`）回归断言 `hueDeltaDeg <= 3°`、`|saturationAfter - S0| <= 0.02` 作为量化偏差保护；不把这个容差推广到近灰/低彩度颜色，因为深暗色与近灰像素的 8-bit 色相本身不稳定。
9. **UI**：422 响应携带违反项与建议；暗房“光学对齐”按钮把建议应用到草稿 B，再实时显示新对比度（仍以保存时服务端复核为准）。`palette.danger.stroke` 永远不进入候选路径；若有人把它改成其他颜色，schema `const` 直接报结构错误，而不是进入调亮。

**复杂度**：连续段每个失败 token 至多 6 个背景，禁止带并集 O(k log k)，二分 O(k × 32)；离散段固定 1025 个网格点，每点至多 6 次对比度计算与一次守卫计算，O(1025 × 6)，无 I/O、无随机数、无平台色彩管理（sRGB 假定）。规范网格是产品契约的一部分，跨端只允许严格双精度实现差异在舍入边界导致候选不同时以服务端结果为准。

---

## 5. 并发、安全与热更新设计

### 5.1 本地持久化与原子落盘

- **位置**：`filesDir/theme/theme.json`（应用私有文件，不存外置存储、不进 Git、不放 Room）。首次启动无文件时状态为 `revision = 0` + schema 默认 Obsidian 基线，不写盘；首次 PUT/reset/导入成功才创建。
- **文件信封**：
  `{ "formatVersion": 1, "revision": <long>, "spec": <ThemeSpec> }`。`formatVersion` 是存储格式版本，`revision` 是乐观锁版本；两者都不与 `spec.schemaVersion` 混用。写入前编码为 UTF-8，统一 LF、大写 hex，进行大小上限保护（spec 小于 32 KiB，API body 沿用 128 KiB 上限）。
- **原子写步骤**（`ThemeFileStore`，一次一个写者）：
  1. 在 `theme/` 同目录生成唯一临时文件 `theme.json.tmp-<nonce>`；写完整 JSON 字节并关闭/`FileDescriptor.sync()` 刷盘。
  2. 以 `ATOMIC_MOVE` + `REPLACE_EXISTING` 替换 `theme.json`（不支持时记录 `ATOMIC_RENAME_UNSUPPORTED` 诊断并按平台能力走安全 rename；不得静默把降级伪装成原子成功）。
  3. 成功后才让仓库发布内存 `StateFlow` 与版本递增；任何一步失败：删除临时文件、旧 `theme.json` 与旧状态保持不变、revision 不递增，向 API 映射 `500 THEME_STORE_FAILED`（不泄漏路径/堆栈）。
  4. 启动读取仅接受 `theme.json`；残留 `*.tmp-*` 不参与读取并在下一次成功写入前清理（清理失败仅诊断）。不调用破坏性迁移或清空数据。
- **损坏恢复**：文件存在但无法解析/schema 不合法/`formatVersion` 不支持时，**不静默覆盖**：尽力将原文件复制为同目录 `theme.corrupt.<timestamp>.json`，状态回落默认 Obsidian（`revision=0`）并在 `ThemeState.diagnostic` 与日志中暴露错误码；Android 设置页/LAN 可显示“已使用安全默认主题”，后续显式保存方才覆盖主文件。不因坏主题阻塞启动/LAN 服务。
- **并发**：所有写（preset、reset、导入、PUT）都走 `ThemeRepository` 单 `Mutex`；Android 设置操作与 LAN HTTP 不各自读写文件。锁内完成“比较版本 → 写临时/替换 → 更新内存”，因此不会出现磁盘为 vN+1 而内存仍 vN 的可见窗口；读 `state.value` 无锁、快照不可变。

### 5.2 版本与 `409` 乐观锁语义

- `revision`（API 中叫 `version`）从 0 开始；每次成功的 PUT/reset 令 `revision += 1`，即使 reset 写回的是与当前相同的默认主题也递增，确保版本严格单调，避免“内容相同的并发写”混淆。失败的写不递增。
- 请求处理顺序：
  1. 鉴权（S7 session）、Host/Origin/Referer、Content-Type/长度、严格 JSON 解析。
  2. 读取当前快照并比较 `expectedVersion`；**过期立即 `409`，不做 schema/对比度校验，不写盘**。
  3. 结构 schema → 锁定值 → Chroma Guard → 对比度/建议；任何违反返回 `422`，无写入、无广播、版本不变。
  4. 重新进入 `Mutex` 做最终 compare-and-write（防止校验期间另一写者抢先）；若此时过期仍返回 `409`；否则原子落盘成功后才切换状态。
- `409` 响应：`{ "error": "VERSION_CONFLICT", "message": "...", "version": <current>, "spec": <current spec> }`；不覆盖当前主题，不自动重试。
- 单进程内 `LanServerController` 与 UI 共享同一 `ThemeRepository`；S7 前台服务与 Activity 同进程，不引入跨进程文件锁。S5 临时夜视不写主题文件、不增版本。

### 5.3 HTTP 合同（复用 S7 安全链路）

| 路由 | 鉴权与请求 | 成功响应 | 失败响应 |
| --- | --- | --- | --- |
| `GET /api/theme` | 现有会话 Cookie 校验；沿用 Host/Origin/Referer 白名单 | `200 { version, spec, baseline, presets: [{ id, label, summary, order, baseline, spec }] }`，全部来自同一快照 | `401`、`403`、`500` |
| `PUT /api/theme` | 会话；`Content-Type: application/json`；body `{ expectedVersion: integer>=0, spec: ThemeSpec }` | `200 { version, spec }`（新版本）；SSE 异步广播 | `400 INVALID_JSON`、`401`、`403`、`409 VERSION_CONFLICT`、`413 BODY_TOO_LARGE`、`415 UNSUPPORTED_MEDIA_TYPE`、`422 THEME_INVALID`、`500` |
| `POST /api/theme/reset` | 会话；body `{ expectedVersion: integer>=0 }` | `200 { version, spec }`，`spec` 为解析后的 schema 默认 Obsidian 基线，`appearance=standard` | `400`、`401`、`403`、`409`、`413`、`415`、`500` |

- 复用既有 `LanHttpServer` 的 `requireSession`、证书/Origin/Referer 严格校验、路由写方法限制、body 大小限制与 `StardustJson` 错误码风格；不新增任何 CORS 放行、不改变 Host 校验、不新增网络监听。
- `422 THEME_INVALID` 体：`{ "error": "THEME_INVALID", "violations": [ { "path": "/palette/text/muted", "code": "CONTRAST_BELOW_AA", "message": "...", "pairs": [{ "against": "/palette/surface/elevated", "ratio": 4.12, "required": 4.5 }], "autoTune": { ... } | null } ] }`。结构错误 `SCHEMA_INVALID`、字段锁定 `LOCKED_VALUE`、色域锁 `CHROMA_GUARD_VIOLATION`、版本 `SCHEMA_VERSION_UNSUPPORTED`。不把内部异常原文、文件路径或安全细节返回客户端。
- **静态资源精确白名单**：`GET /`、`/index.html` 等现有项之外只新增 `/theme-core.js`、`/darkroom.js`、`/darkroom.css` 与 `/theme-spec.schema.json`；最后一项映射到唯一 `assets/theme/theme-spec.schema.json`，禁止通配静态路由。`LanHttpServer` 现有静态过滤器与 `LanServerService.loadWebAsset` 同步，未知文件名一律 404。

### 5.4 SSE 热更新与收敛

- **服务端**：`LanServerController` 订阅 `themeRepository.state`（仅版本变化后发射）；以既有 `sseHub.broadcast("theme.updated", payload, expectedPinGeneration)` 推送。`payload = { event: "theme.updated", version, spec, serverTime }`，发送**完整新 spec** 而非差量，便于丢事件/重连恢复。Hub 若合并/丢弃中间事件，最终状态仍以最后版本全量送达；慢客户端重连后 GET 一次即可收敛。
- **顺序**：`PUT/reset` 先原子落盘并更新 StateFlow，HTTP `200` 与新状态一致；SSE 随后（或客户端先收到 SSE 再由响应确认）按 `version` 去重。客户端只应用 `version > appliedVersion` 的事件；相同版本忽略，较低版本忽略或等待重取。
- **重连补漏**：既有 SSE `connected` 后在服务端/客户端进行 `GET /api/theme`（或由 `theme-core.js` 主动拉取），确保连接间隙的更新不丢。主题事件独立于星点 `refreshEvents`，不触发 `loadSnapshot(true)`，避免整页星点刷新打断暗房草稿。
- **认证吊销**：沿用 S7 `expectedPinGeneration` 与 session hub；重置 PIN 时旧 SSE 连接被关闭、旧 Cookie 立刻 401，不新增旁路；主题事件不携带 PIN/Cookie/敏感信息。
- **失败广播**：若 SSE hub 已关闭或换代，不重试已过期的广播；新连接通过 GET 获取当前版本；HTTP 写结果不回滚（落盘已成功），只记录诊断。

### 5.5 Android 与 Web 使用面

**Android 设置页（克制）**
- 在设置增加“外观”区：四个预设单选/列表（Obsidian、Silver Gelatin、Amber Observatory、Night Vision）、恢复默认、导入主题包、导出主题包。选中预设/重置在应用内带当前 `revision` 调仓库，成功后由 `StateFlow` 立即切换，不重启；导入读取 SAF 文件（沿用 `StardustJson` 与大小限制），走 `ThemeValidator` 校验后原子写；导出用 SAF 写 `.stardust-theme.json` 信封。无滑块、无字段编辑、无 Undo/Redo；错误以明确文字提示，不清空数据。
- 专注中 S5 临时夜视优先于已存主题外观；退出专注恢复已存主题。切换预设不清空星点、分类、专注记录；不修改 Room 数据。

**Web 光学暗房（`assets/web/`）**
- **入口与范围**：登录后工作台顶栏/侧栏文本入口“光学暗房”，打开 `index.html` 内的隐藏全屏 section（不是新页面、不增加登录入口）；未登录不可用，所有写操作仍靠会话 Cookie。
- **A/B 预览**：A = 当前已保存生效主题（服务端版本），B = 内存草稿。A/B 预览只在暗房预览容器内通过作用域 CSS 变量/小 canvas 绘制，不把未保存 B 污染全局工作台。页面宽屏并排 A/B，窄屏（含 360px）上下堆叠，无横向滚动。保存成功才把 B 提升为新 A 并应用到全局。
- **编辑控件**：字段从 schema 读取 min/max/default/x-step 与枚举；颜色用 hex 文本输入 + 原生颜色选择控件（值经校验后写 CSSOM 变量），数值/hex 全部 `tabular-nums` / 等宽字体。分段时间轴：dragging 更新草稿 B 预览不压栈，change/pointerup 提交一次 Undo 快照；**Undo/Redo** 最多 50 步，新编辑清空 Redo 栈。**Variant A/B/C 槽**是三个内存草稿快照槽（保存当前草稿/载入/清空），与预览 A/B 区分命名；不写 localStorage、不落盘，刷新即失，范围仅本次会话。
- **实时护栏**：`theme-core.js` 做本地预估（对比度、Chroma Guard、保色相建议；数值算法与 §4.8 规范 L 网格对齐，结果标注“预估”）用于滑杆旁即时反馈；所有正式写入必须经 `PUT`，以服务端 422/200 为准。遇到本地与服务端在 8bit 边界不一致，显示服务端结果并采用之，不静默地以本地值保存。JSON 粘贴/导入/本地“校验预览”先经过独立词法扫描器（扫描字符串转义后检查对象层重复键、递归深度与尾部非空字符），**不能只靠 `JSON.parse`**（重复键会静默取末值）；扫描器与服务端同一组拒绝用例（重复键、尾随内容、非法转义、未闭合结构）保持一致，无法解析时给明确错误且不更新 B/保存按钮状态。
- **“光学对齐”**：点击对当前失败项应用服务端/local 建议色到 B，然后重算；保存时若仍不合规由服务端 422 呈现，不强行写入。砖红描边显示“锁定，不可校准”。
- **409**：显示冲突条，保留 B 与 Undo/Redo 栈，A 更新为服务端当前版本；用户可“载入最新放弃草稿”或显式“基于最新版本保存我的草稿”（用最新 `version` 重发 PUT）。绝不自动覆盖或自动重放保存。
- **文件导入/导出**：导出下载 `stardust-theme.stardust-theme.json`（或用户自选名）含 `{ kind: "stardust-theme", schemaVersion: 1, exportedAt, spec }`；导入接受该信封或原生 `ThemeSpec`（若作为粘贴 JSON），先做大小/格式/版本/结构/护栏校验失败显示逐项原因，不修改当前主题；成功后写仓库。粘贴框提供“校验并预览”（仅本地校验/显示，不写盘）与“应用到草稿/保存”。`exportedAt` 只作元数据，不参与校验；未知字段/重复键/尾随内容拒绝。
- **视觉红线**：暗房面板和所有含文字层使用不透明 surface、1px hairline、无 `filter: blur()`/`backdrop-filter`、无渐变光晕/发光、无 Emoji 图标、无 M3 紫；按钮/输入命中区至少 `48×48px`；错误、状态、版本号、“未保存/已冲突”均有文本，不仅靠颜色；焦点可见，Tab 顺序合理，支持 Escape 关闭。数值全部等宽并防止跳动；颜色预览也显示 hex 文本。

### 5.6 安全与防御清单

- **输入**：所有 API 与导入入口过大小上限（沿用 128 KiB HTTP body；主题文件额外限制 32 KiB 内容）、严格重复键拒绝、有限数字、有限数组长度、hex 正则白名单、名称长度/控制字符校验。失败无部分落盘。
- **注入**：导入的 `meta.name`、错误消息、枚举值只用 `textContent` 写入 DOM；颜色只在校验为 `#RRGGBB(AA)` 后赋给 CSS 自定义属性，禁止 `innerHTML`、`eval`、动态 `url()`、内联事件处理器或用户提供的 CSS 字符串。错误响应不泄漏堆栈/文件路径/会话信息。
- **CSRF/Origin/Host**：主题三个端点完全复用 S7 的 Host/Origin/Referer 白名单会话链路；Cookie 仍 `HttpOnly; SameSite=Strict`、禁 `Secure`（局域网 HTTP 现状）；写操作不提供 GET 形式，不接受跨源简单表单（Content-Type 校验+Origin 校验）。
- **越权/S5/S7**：主题 API 不暴露敏感凭据；重置 PIN 由 S7 执行，自动令旧会话/SSE 失效；主题 Reset 与 PIN Reset 命名区分，避免把主题恢复误写成安全重置。服务端无调试后门/测试路由。
- **DoS/资源**：schema 数组上限、L1 最大密度 0.6、噪点固定 256²、自动校准固定少量背景、超大 body 413；SSE 推全量但 spec 上限 32 KiB，复用既有 hub。
- **不静默吞错**：文件损坏/写入失败/不支持 schema 关键字/SSE 断开均有诊断或用户可见错误；不伪造保存成功或测试通过。

---

## 6. Gate 2 分步验证计划（批准 S8a / S8b 后执行，目前均未运行）

### 6.1 构建与静态检查（各切片完成后）

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat lintDebug
```

- 仅使用仓库既有工具与版本真源；不更改 `gradle/libs.versions.toml`、不新增测试依赖。若新增 JVM 测试读取 schema 资产，按测试 working directory 读取同一 `app/src/main/assets/theme/theme-spec.schema.json`，不复制第二份。
- 完成后按 `AGENTS.md` 更新 `PROGRESS.md`（<=50 行），提交前走既有 `pre-commit`；不 `--no-verify`。

### 6.2 纯 JVM 单测清单

| 测试文件 | 必过断言 |
| --- | --- |
| `ThemeSchemaTest` | 默认 spec 通过；`schemaVersion=2` 拒绝；缺字段、未知字段、错误类型、范围外数值拒绝；修改任意锁定 `nightVision` 值或 `danger.stroke` / `stars.uncategorized` 拒绝；`starGeometry` 非 DOT/RING/CROSSHAIR 拒绝；未知关键字 fail-closed |
| `ThemeCodecTest` | 重复键/尾随垃圾/非法 JSON 拒绝；spec、存储、导出、导入、API 信封往返稳定；导入未知 `kind`/版本拒绝；名称控制字符拒绝；超限无写入 |
| `ColorMathTest` | `#000/#FFF = 21:1`；`#767676` 对白约 4.54、`#777777` 约 4.48（标准参考边界）；线性化阈值 `0.04045` 两侧连续；alpha token 解析正确；RGB↔HSL 往返在量化容差内 |
| `ChromaGuardTest` | `S=0.721` 拒绝、`S=0.72` 通过；H=260/325 且 S>0.40 拒绝，H=259/326 放行；纯灰通过；`guards.chromaGuard=false` 放行任意在 schema 内的颜色；`danger.stroke` 永不被阈值误报；三标准预设全部通过 |
| `ContrastPolicyTest` | Obsidian/Silver/Amber 全部 25 对 >=4.5（最小比值与 §3.3 一致，使用未四舍五入比较）；Night Vision `appearance` 不因锁定低对比被 422；`danger.stroke` 改值只报 schema；`tick` 仅提示；标准外观下任意一对 <4.5 产生明确路径与 `pairs` |
| `AutoTuneTest` | 连续解：构造低于 4.5 的前景（深/浅多背景各一）→ 解使全部 >=4.5，固定 H、S 仅 L 变，连续域 `hueAfter==hueBefore`、S 不变（1e-9）；8-bit 离散解：对实际 `after` hex 复算全部对比度 >=4.5、开启守卫时实际 RGB 过守卫、`after != before`、在规范候选集 `C` 内首次 k 对 `k0` 最近（并列规则确定）、按 §4.8 回退定义中若紧邻回退候选更近则它不合法；对 `S0>=0.25 且 0.15<=L0<=0.85` 且 before/after 的 8-bit `max−min>=32/255` 的非退化样本回归 `hueDeltaDeg <= 3°` 且 `|saturationAfter-S0|<=0.02`；**不**断言离散后 H/S 精确相等；无解组合返回 `UNRESOLVABLE_AT_FIXED_HUE`；输出通过完整校验器；输入对象未被修改；`danger.stroke` 不在建议路径中 |
| `StarfieldMathTest` | `floorMod` 对负/大偏移返回合法相位；相位跨整周期连续（差值在浮点容差内）；`s^d` 在 s=0.4/1/4 时符合定义，p/d 为 0 时冻结；L1 同 seed/密度/均匀度逐点相等、不同 seed 不等、密度单调、uniformity=1 时点靠格心、跨越 tile 边界无空洞；半径默认对 n=0,1,10,1000 匹配基准式且不超 max；暗化 `THRESHOLD` 默认：RAW 叶节点、applyDimming=true、due 时刻仍不暗、`due+1ms` 变 floor、非 RAW 叶或 applyDimming=false 不变；`RAMP`：age=0→1、30 天→floor、超 30 不变、exponent 单调且默认 mode 不启用曲线；线宽对 s=0.2/density=2.625/widthDp=0.7 得世界 5px、屏幕 1px，对 s=4 得世界 1.8375px、屏幕 7.35px，任意 s>0 屏幕厚度 `max(widthDp*density*s,1) >= 1px`；夜视 ramp 端点精确为 `#8C3F3A/#CB6F68`、alpha 保留、输出颜色红分量最高且不白；夜视/省电/减弱动态降阶系数符合 §4.4；图元枚举与虚线模式无非法值 |
| `StarDimRefreshTest` | `THRESHOLD` 仍只在 `due+1ms` 调度一次且与旧行为一致；`RAMP` 分段调度不超过 now+6h、越过 due 后不再调度、resume 时立即重建亮度、RAW 叶与 applyDimming 过滤不变 |
| `ThemeRepositoryTest` | 首次保存 revision 1 并验证磁盘 JSON；新实例读取恢复；同版本并发两写仅一个成功、另一个 `409`、最终磁盘与内存一致；版本过期不写；注入写失败时旧文件和内存状态均不变、无临时残留；损坏文件备份并回落默认且带诊断；reset 版本递增并等于基线 spec；preset apply 原子保存 |
| `ThemePresetsTest` | schema `x-presets` 解析出四预设；Obsidian 为默认基线；Silver/Amber `paletteOverrides` 完整；NightVision appearance；旧 `DeepSpacePalette`/`NightVisionPalette` 的既有 token 与 schema 基线/NV 块逐 token 相等（仅预览兼容，防止双源漂移），新增 `accent` 相关字段由基线补齐而不要求旧常量已有该字段 |

### 6.3 `vivo V2279A`（`10AD5N2B0Z000SS` / API 33 / `360dp`）真机验收

**环境与安装**（每一步显式指定序列号）

```bash
adb devices
adb -s 10AD5N2B0Z000SS shell getprop ro.build.version.sdk      # 期望 33
adb -s 10AD5N2B0Z000SS shell wm size
adb -s 10AD5N2B0Z000SS shell wm density                       # 结合 size 验证宽度 360dp
ANDROID_SERIAL=10AD5N2B0Z000SS ./gradlew installDebug
adb -s 10AD5N2B0Z000SS shell am start -n com.stardust.app/.MainActivity
```

**S8a 必验项**
1. **三层调制与无缝**：四方向长拖、越过多个 tile 周期、缩放回弹低位/高位（覆盖现有最小/最大缩放），看不到 L0/L1 接缝、边缘空白、跳变或相位突然重置；拖动时 L0 最慢、L1 次之、L2 跟手；缩放时 L0/L1 阻尼明显小于 L2，L2 清晰度与触控命中不退化。
2. **帧率/卡顿与稳态不重绘**：滚动 `dumpsys gfxinfo` 基线后连续拖动+缩放 60s，采集 `adb -s 10AD5N2B0Z000SS shell dumpsys gfxinfo com.stardust.app framestats`；按设备当前刷新率（`dumpsys display`/系统设置确认，不猜具体 Hz）算帧预算，预热后稳态验收：**janky frames < 5%**、**p95 帧耗时 <= 1.25× 帧预算**、无持续 >2× 预算的尖峰；`meminfo` 重复采集 PSS 稳态无持续增长，Allocation/GC 观察无逐帧新建对象造成的周期性 GC 抖动。另在星图空闲静止 60s（屏幕保持常亮、不触摸）用 `dumpsys gfxinfo ... framestats` 的帧数与 `dumpsys SurfaceFlinger --latency` 对照，确认没有持续逐帧重绘/呼吸动画；若厂商 ROM 裁剪 gfxinfo，如实记“未运行”并用设备可用的 Android Studio Profiler/Perfetto 替代，禁止填假数据。
3. **Reduce Motion**：系统关闭动画/开发者选项 animator scale=0（或辅助功能移除动画）后重新进星图：L0/L1 不随拖动缩放移动；星图无任何呼吸/环绕/粒子装饰；L2 手动拖动/缩放仍可用；恢复系统设置后视差回来。
4. **省电模式**：开启系统省电，背景冻结且 L0/L1 密度/透明度减半，无持续重绘；退出恢复；无崩溃、无 ANR。
5. **S5 夜视与 NV 主题**：开启专注并开暗红夜视、以及设置里选 Night Vision 预设：星点（含星点核心与标签）、星尘、L0 噪点、L1、星轨/连线、星图上的全部装饰性元素均为红系，无白星/白尘/白线/白核心；全页应用内界面（星图、设置、弹层）选取 `nightVision` 块而非仅星图局部覆写；系统通知栏/桌面图标不在范围内。全屏截图逐区核对端点色域 `#8C3F3A..#CB6F68`（允许抗锯齿/透明混合导致的中间值），确认无旧 radial halo、landing 发光与旧呼吸尘光残留；降阶系数生效、计时/DND/退出恢复不受影响；退出专注回到已存主题外观。对“RAW/INCUBATING/LANDED 任一图元 + 任意 L0/L1/星点”截图做白点检测：星点/尘/线/图元渲染层不得出现近中性白（R/G/B 三通道接近且明显高于红系端点）或 G/B 高于 R 的像素；白色 UI 文字仅允许来自 `nightVision.text` 约定 token，不得来自星点图元。
6. **图元与线型**：切换预设/修改导出的 spec 或调试样例验证新主题下 RAW/INCUBATING/LANDED 分别显示圆点/测绘环/十字准星；缩到最小倍率星轨/连线/测绘环/准星描边仍至少 1 物理 px（用截图像素测厚，而非只读 dp）；实线/虚线/点划线清晰、无“隐形断线”；任何画面不存在对角四尖/四角星图元、径向光晕、near-white 核心或环绕粒子。
7. **低倍率细线/触摸与缓存**：新建/进入设置页主题区和暗房无关；设置页新增预设/导入导出控件命中区 >=48dp（uiautomator dump 或像素换算核对），360dp 宽不溢出；旋转/重建后视觉不闪回旧主题。L0 噪点在系统截图中 256×256 无缝重复且为最近邻采样（无平滑插值糊块）；放大 L0 缓存后内存不随视口平移抖动。
8. **S5/S6 共用新渲染器回归**：S5 专注激活态由新渲染器绘制，进入/退出专注、切换暗红夜视、横竖屏或重建均无崩溃、无空白、无旧尘光/光晕；`FocusAntiBurnIn` 位移在 `motionEnabled` 开/关下仍按既有规则工作，专注计时/DND/结束流程不变。S6 星轨回放用种子数据从 0→1 播放、暂停、拖动再回到末尾：进度/时间戳与快照星数随进度变化，画面在 0、中点、末尾均非空；`motionEnabled=false` 时播放冻结而滑块仍可手动回看，恢复设置后重新进入可继续播放；整页遵循当前主题（含 Night Vision 预设），无旧 dust/呼吸/环绕粒子/landing 发光残留，返回星图与再次进入均正常；不新增回放编辑能力。

**S8b 必验项**
1. 四预设切换热更新不重启；`force-stop` 后重进保持上次主题与版本；重启后 S5 未激活时不误套夜视。
2. 设置页恢复默认回 Obsidian；导出文件包含完整信封，重新导入成功；导入非法文件/错误版本/锁值篡改显示明确错误且原主题、revision 不变。
3. 将 `theme.json` 人为破坏（仅测试应用私有主题文件）后重启：显示安全默认、保留 `theme.corrupt.*` 备份并记录诊断，不崩溃、不改动星点数据。
4. S5 中打开/结束专注与主题切换交错：临时夜视退出后恢复此前存储的主题，不写回临时 NV。

### 6.4 LAN 光学暗房端到端烟雾（桌面浏览器 + 真机服务）

前置：同一局域网、真机 LAN 服务在运行并显示 PIN/地址；桌面 Chrome 用 PIN 登录 `http://<设备局域网地址>:8765/`；两个标签页 A/B 分别登录。全程开启 DevTools Console/Network。

1. **首屏与安全**：登录后页面的 CSS 变量与 `GET /api/theme` 的 `spec/baseline/presets/version` 一致；未登录直接访问主题 API 得 401；带错误 `Origin`/`Referer`/`Host` 的请求被既有校验拒绝（403/拒绝连接，与 S7 一致）；新静态文件均 200，未知 `/theme-spec.schema.json.bak` 404；Console 无 CSP/脚本错误。
2. **暗房基本交互**：通过文本入口打开暗房；宽屏 A/B 并排、360px 窄视口上下堆叠无横向滚动。改 B 的滑块/颜色/线型，仅 B 预览变化，A 与页面其他区域不变；数值使用等宽字体且不跳宽；Undo/Redo 能逐步还原/重做，Variant A/B/C 槽保存/载入/清空正常；刷新后内存槽与 Undo 栈清空（预期）。
3. **低对比与光学对齐**：把某正文文字改为对某表面 <4.5 的颜色并保存 → `422 THEME_INVALID`，返回明确路径、各背景比值与 `autoTune` 建议；草稿和当前 A 均未被覆盖，版本不变。点“光学对齐”应用建议 → 计算路径固定 H0/S0、只在规范 L 候选网格上改变明度；最终 8-bit 结果允许 §4.8 的量化漂移并在 UI 展示前后 hex、实测对比度与色相/饱和度漂移，按最终实际 RGB 重新计算所有相关对均 >=4.5、开启守卫时通过矿石色域锁（不得在产品文案或验收里断言 8-bit 后 hue 严格不变）；保存 200，`version` +1；保存后刷新仍生效。
4. **砖红锁定**：尝试把 `danger.stroke` 改成其他色（导入或粘贴）→ 结构/锁定错误，不出现调亮建议；`danger.text` 低对比时可被校准。
5. **Chroma Guard**：输入高饱和霓虹青/品红/紫色 → 422 并指出字段与饱和度/波段；关闭 `guards.chromaGuard` 后可保存该颜色（手动解锁）；重新开启并保存同值 → 422；Night Vision 预设不被守卫误拦。
6. **SSE 热更新**：标签 A 保存 Silver Gelatin 后，标签 B 在 2 秒内通过 SSE `theme.updated` 更新全局 CSS 变量与暗房 A，B 的未保存草稿不被覆盖；重连/刷新后终态与 `GET /api/theme` 一致。再测同时挂起的两个标签：以相同 version 几乎同时保存，一成功一 409；409 一侧无自动覆盖、无自动重试，磁盘与页面终态均为胜者；旧版本标签随后显式基于最新版本保存才能覆盖。
7. **重置**：带正确当前版本 `POST /api/theme/reset` → 200，回到 Obsidian 基线、version +1，所有在线标签收 SSE；过期版本 reset → 409、不改动主题。
8. **导入/导出/粘贴**：导出 `.stardust-theme.json` 能重新导入；导入非法 JSON、重复键（含粘贴框本地预检：严格词法扫描必须在弹出预览前拒绝，不能依赖 `JSON.parse` 静默取末值）、未知字段、未知 schemaVersion、超限内容分别显示错误且不改变版本/磁盘；粘贴合法 JSON 先“校验预览”不写盘，保存后才落盘；Silver/Amber/NightVision 预设导出再导入后视觉一致。
9. **PIN 吊销联动**：暗房打开且有 SSE 连接时在 Android 重置 LAN PIN：旧页面下一次 API 立即 401、SSE 断开并提示重新登录；重登后工作台与暗房正常，无死循环。
10. **视觉/可用性审计**：暗房与所有含文字弹层/抽屉的计算样式无 `backdrop-filter`、无 `filter: blur`；无霓虹/发光、无 Emoji、无默认 M3 紫；所有输入/按钮命中区至少 48px；数值 `tabular-nums`；键盘可完成打开暗房、编辑/Undo/保存/冲突确认，焦点可见；有效对比度符合上述断言。
11. **S5 与主题切换隔离**：真机先处于专注中且开启暗红夜视，在桌面暗房保存一个标准主题（如 Amber）：真机专注页面仍保持夜视、计时不中断、DND 不被改写，星图不闪回标准色；结束专注后立即恢复刚保存的 Amber 主题且版本仍是桌面保存时的版本（不产生 NV 写回）。反向在 Night Vision 预设下开始/结束专注，结束后仍为 Night Vision 预设；桌面保存重置主题不改变正在进行的专注状态。

### 6.5 每个切片的 Gate 2 停止条件

- `S8a` 仅在纯 JVM 星场测试、真机 1–8 项（含帧率/夜视/减弱动态/省电证据，以及第 8 项 S5 专注与 S6 星轨回放共用新渲染器回归）真实通过并汇报后停止；不顺手接主题 API 或暗房。
- `S8b` 仅在 schema/校验/仓库/安全单测、真机主题项与 §6.4 全流程真实通过后停止；任何未运行项如实标注原因，不伪造通过。完成后更新 `PROGRESS.md` 并等待人类确认下一阶段。

---

## 7. 范围边界与延后项

- **本 S8 明确不做**：Room schema/实体/数据迁移；分类管理页编辑体验改造；亮色主题/自动昼夜主题；Web 端 3D 星图完整重绘；APCA 对比度；任意 JSON Schema 全量支持；主题 schemaVersion 迁移框架；活动协作/版本历史/服务端草稿；持久化暗房草稿或 Variant 槽（明确仅内存、刷新即失）；主题包签名/加密/公共商店；系统磁贴/快捷方式/通知栏/应用图标的主题化；字体和排版体系重做；任何新增网络端口、CORS 放宽或新鉴权方式；`POST /api/theme/validate` 端点。
- **延后候选**（需新 Gate 1 单独放行）：主题 JSON Schema 更高版本迁移；导入导出包的校验和/签名；更丰富预设（季节/时间自动）；按星点分类的自定义主题覆盖策略 UI；L2 更多图元；APCA/感知色域模型替换 HSL；Web 与 Android 共享同一预编译色彩内核；调色板导出 PNG/视觉回归基线。
- **本次明确保留的既有行为**：星树聚合/父星删除规则、S5 专注状态机与 DND、S6 导出导入、S7 LAN 会话/PIN/星点写入 409/SSE 语义、现有导航与快速录入入口均不改。

---

## 8. 风险、假设与回滚点

### 8.1 主要风险与缓解

| 风险/假设 | 缓解 |
| --- | --- |
| Night Vision 锁定低对比无法同时满足 AA | 已在 §1.3 明确豁免并由 schema 锁死；若人类要求 NV 也 AA，需先改变锁值承诺，不在实现中暗改 |
| HSL 连续解保持 H/S 不等于感知等色，8-bit 量化后 H/S 还会漂移，极端 L 可能显灰白或近灰 | 只对失败正文给建议；连续解固定 H/S 求 L，离散候选只在规范网格内选择并用实际 8-bit RGB 复算对比度/Chroma Guard，输出前后 hex/对比度/漂移量供审阅；非退化样本设回归上界；APCA/OKLCH 延后；不自动保存，由用户确认 |
| Web 本地预检与 Kotlin 服务端在 8bit/浮点边界不一致 | 服务端是唯一写入裁决；422 返回权威坐标；UI 显示“预估”并在保存后采用服务端结果；JVM 测试向量覆盖边界 |
| 种子色判定把用户恰好选成出厂色的分类当作主题色槽 | 只在颜色等于 5 个精确出厂 hex 时替换，且仅渲染层内存映射、不改数据；用户自定义任何其他 hex 保留；Gate 1 可改为更保守默认仅未分类走主题 |
| 主题错写导致半文件或临时文件残留 | 同目录临时+fsync+原子 rename；Mutex 串行；失败保持旧文件/旧版本；启动不读临时文件；损坏备份并回退诊断 |
| SSE 丢中间事件或重连错版本 | 推送全量 + 严格递增 version + 客户端去重 + 重连 GET 补漏；409 保留草稿并显式确认 |
| 厂商 ROM 限制 gfxinfo/GC 观测 | 真机验收允许明确标注未运行原因；优先用设备可用工具，绝不编造帧率；必要时以 Perfetto/Profiler 替代 |
| schema 扩展后 JsonSchemaLite 不支持新关键字 | 校验器遇到未知/不支持关键字 fail-closed，schema 单测锁定支持清单，升级 schema 必须同步改校验器与测试 |
| Web 主题化改变既有颜色观感（muted/边框/危险色） | 单源统一是 S8b 目标；在 Gate 2 做视觉对照与 WCAG 复查；必要的兼容由 `style.css` 语义映射处理，不在 JS 硬编码第二套色值 |

### 8.2 回滚点

- 当前阶段：除本规划文档外无任何改动；撤销规划只需删除本文件。
- `S8a`：仅动星图背景/图元参数与纯数学；可单独 revert 该切片提交，回退后即回到旧静态背景/星图；不触碰 Room 或持久化文件。
- `S8b`：主题状态是私有 `filesDir/theme/theme.json`，无数据库迁移；回退代码后旧主题文件变为未使用文件（或手动清除应用数据）。基线重置由 `POST /api/theme/reset`/设置页“恢复默认”幂等回到 Obsidian。不得通过删除数据库来“回滚主题”。
- 任何构建/测试失败按 `AGENTS.md` 2 次止损熔断；不在 Gate 1 批准前创建实现文件或写代码。

### 8.3 待办与审查

- [ ] 人类审核本规划并明确放行 `S8a` 或 `S8b`（一次只放行一个切片）。
- [x] 规划阶段已对文档内 Schema JSON 块做解析检查，并对四条预设的对比度/色域锁静态复算（仅文档校验，不等同于实现验收；真实单测在放行后执行）。
- [x] `plan-reviewer` 只读复核：三轮均已按 Blocker 修订并复审，最终结论 **PASS**（确认 S8a 停止条件纳入真机第 8 项 S5/S6 回归，无数值或安全红线遗留阻断）。

---

**请确认是否批准本方案，并指示放行哪个切片（推荐先“执行 S8a”）。**
