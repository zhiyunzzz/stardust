# S8b 实施计划：ThemeSpec、LAN 光学暗房与构成主义收口

> Gate 1 已由人类于 2026-12-24 放行（S8a `9f09e4a`、改名 `ba11ccf`、图标 `f2f587c` 已封版）。
> 本切片只实现已批准的 S8b 方案，不修改 Room schema/事务/外键、`AGENTS.md`、S5/S6 契约，不返工 S8a 视差主路径，不扩编四套预设。

## 范围

1. **单一真相源** `app/src/main/assets/theme/theme-spec.schema.json`：`draft 2020-12`，`schemaVersion=1`，14 个语义色块 + 昼夜常量 + 星图物理参数 + 三成熟度几何变体 + `x-step`/`x-presets` 注解；Android 通过 `AssetManager` 读取，Web 通过静态白名单只读获取。
2. **纯 JVM 核心**：`JsonSchemaLite`（JSON Schema 子集 + defaults 生成）、`ThemeSpec`/`ThemeDefaults`/`ThemeValidator`、`ThemeColorMath`（HSL/sRGB、WCAG、Chroma Guard、二分+8-bit 复算 AutoTune）、`ThemeRepository`（StateFlow + Mutex + 版本 + 原子文件存储诊断）、主题包信封。
3. **LAN API & SSE**：`GET /api/theme`、`PUT /api/theme`、`POST /api/theme/reset`，复用 S7 会话/同源/Host/Origin/Referer/Cookie/静态白名单链路；版本冲突先判 `409`；结构/lock/守卫/对比度失败 `422` 给违反项与光学对齐建议；成功原子落盘（版本 +1）后广播 `theme.updated`。
4. **Android**：`ThemeRuntime` 将 `ThemeSpec` 映射为 Compose 色板/离线 `StarfieldParams`；`StardustTheme` 接受可选 palette；星图/专注/回放服从主题与 S5 临时夜视优先；`StardustGlassAddButton` 白尘/白 rim/白加号接夜视色板；设置页只保留四预设、恢复默认、导入/导出主题包（SAF）；`AppContainer` 装配仓库。
5. **LAN 光学暗房** `app/src/main/assets/web/`：无 CDN 纯静态 `darkroom.css`/`darkroom.js` 与 `theme-core.js`；不透明三栏（顶栏 44 / 左 240 可折 / 中 1fr min520 + 68ch / 右 300 且 <=1280 收起 / <=960 单栏与纯平抽屉）；A=已存、B=内存草稿双态实时对照；Undo/Redo 50 步、A/B/C 三槽内存草稿；字段控件由 schema 驱动；`5px` 六阶明度尺；`.stardust-theme.json` 导入/导出与严格词法粘贴校验；`tnum` 只绑定真实字段；危险态仅 `1px #A84440` 描边、`#CC625D` 文本；SSE 6px 静态点；全部无 blur/backdrop/emoji/glow/M3 紫。
6. **L0 构成主义收口**：经纬线 `alpha 0.06` 物理 `1px`，`56dp` 稀疏微十字点阵 `alpha 0.09` 预计算/合批复用（无每帧分配、无新增 ImageShader 全屏层）；选中星体物理 `1px` 断口测绘环 + 短标题 + 真实 `tnum` 后代数。保持 S8a 拖动性能门槛不回退。

## 关键设计

### 持久化与原子性
- 文件：`filesDir/theme/theme.json`，UTF-8 LF，信封 `{formatVersion:1,revision,spec}`；spec < 32KiB；canonical 大写 hex、固定键序。
- 写：同目录 `theme.json.tmp-<nonce>` → 写全 → `FileDescriptor.sync()` → `ATOMIC_MOVE + REPLACE_EXISTING` → 成功才更新内存/版本；失败清理 tmp，内存/版本均不变，不广播。
- 读：坏文件不静默覆盖，复制 `theme.corrupt.<timestamp>.json`（尽力）后回退默认 Obsidian、revision 0，并通过 `ThemeDiagnostic` 暴露；忽略 tmp。所有写操作经单一 `Mutex` 与版本 CAS；PUT 锁内复核 `expectedVersion` 防 TOCTOU。
- 版本：新安装 revision 0；每次成功 PUT/reset +1；`PUT/reset` 失败不减不增。reset 目标是默认 Obsidian（`origin=obsidian`, `appearance=standard`，preserve `guards.chromaGuard=true`）。

### 校验与 422
- 顺序：鉴权 → `application/json`（否则 415）→ 128KiB 限长严格解析（`StardustJson` 已拒绝重复键/尾随/非有限数）→ 读当前快照，若版本过期直接 `409 {error:"VERSION_CONFLICT",message,version,spec}` → 结构 Schema + 锁定常量 + ChromaGuard → 25 对 WCAG AA `>=4.5`（`danger.stroke` 不进自动校准；Night Vision 严格豁免全部自动调色；tick 仅建议不阻断）。
- 422 格式：`{error:"THEME_INVALID", violations:[...]}`，path 形如 `$.palette.text.muted`；codes：`SCHEMA_INVALID`、`SCHEMA_VERSION_UNSUPPORTED`、`LOCKED_VALUE`、`CHROMA_GUARD_VIOLATION`、`CONTRAST_BELOW_AA`；`CONTRAST_BELOW_AA` 带 `pairs:[{foreground,background,ratio,required}]` 和真实可用的 `autoTune`。
- `/api/theme` 返回 `{version,spec,baseline,presets:[{id,label,summary,order,baseline,spec}]}`；presets 固定顺序 Obsidian、Silver Gelatin、Amber Observatory、Night Vision。

### Chroma Guard 与 AutoTune
- sRGB `[0,1]` → HSL（标准公式）；`max>min` 时 `S=(max-min)/(1-|max+min-1|)`，色相 H 按标准六段并取模 360。`Chroma Guard`：仅 standard 且 `guards.chromaGuard=true`，检查全部 palette 颜色（跳过第 3 方锁定 `danger.stroke`），`S>0.72` 或 `260<=H<=325 且 S>0.40` 即违反；只读 H/S 不改色相/饱和度，不做自动解禁。
- AutoTune 只处理 standard 且非锁定的可编辑前景（`text.primary/secondary/muted`、`danger.text` → 对 6 个背景 `canvas,top,mid,bottom,sheet,elevated`；`accent.onPrimary` → 对 `accent.primary`），固定原始 H0/S0。WCAG：通道 <=0.03928 取 /12.92 否则 `((c+0.055)/1.055)^2.4`，Y=`0.2126R+0.7152G+0.0722B`，`contrast=(Yhi+0.05)/(Ylo+0.05)`，红/绿/蓝系数与背景作为亮方/暗方按实际计算。
- 连续二分：对每个背景要求对比度 >=4.5，导出可行明度区间（暗前景取 `(0, (Yb+0.05)/4.5-0.05)`；亮前景取 `(4.5*(Yb+0.05)-0.05, 1)`），与所有背景交集，二分 32 次找离原 L0 最近且满足的 L*；无区间返回 `autoTune:null, reason:"UNRESOLVABLE_AT_FIXED_HUE"`。
- 离散 8-bit 复算：候选 `L_k=k/1024, k=0..1024`，H0/S0 经 HSL→sRGB 后 `floor(clamp(c,0,1)*255+0.5)` 转 `#RRGGBB` 去重，逐个用真实 8-bit 颜色重算对比度与守卫（std 开启时），选合法且 k 最接近 `round(L0*1024)`（与原连续解同侧/小 k 破平），必须 `after>=4.5` 且 `after!=before`；输出 `{path,before,after,beforeMinContrast,afterMinContrast,requiredRatio:4.5,hueBefore,hueAfter,hueDeltaDeg,saturationBefore,saturationAfter,deltaLightness,quantized:true,guardPassed:true}`。并重新结构校验/守卫复核；示例 Obsidian `#C7C9D1→#9698A0`、Amber `#B0A69C→#8C8279`。

### 星图联动
- `StarfieldParams` 映射：`grainOpacity=starfield.grain.opacity`；L1 `density/uniformity/opacity/seed`；`parallaxL0/L1`、`zoomDampingL0/L1`；`StarSizeParams(baseDp,logCoefficient,maxDp)`；`DormancyParams(mode,windowDays,floor,exponent)`；`linkWidthDp`、`orbitWidthDp`、`linkPattern`、`orbitPattern`；`StarGeometryParams` 三态 shape。星等半径基准保持 `min(maxDp, baseDp + logCoefficient*ln(1+n))`；`StarfieldParams` 现有字段为真源，不改 S8a 视差/缓存主结构。
- 星图配色来自运行时 `StardustPalette`（普通取 spec palette；夜视取锁定 NightVision 常量或 S5 临时 `nightVision` 优先）；`StarSpectrum.uncategorized` 取 `palette.stars.uncategorized` 保持 `#D8DCE4`，矿色从 `palette.stars.minerals` 顺序映射；夜视星点由 `StarfieldMath.nightVisionArgb` 映射。连线色用户口径：普通星点色相 + `alpha 0.24–0.72`（当前常量 base .22/highlight .70，需按新锚点把高亮/基线落在 0.24–0.72；dimmed 不高于 base，仍满足 S8a 暗化预算）。可见时应用：S8a 原有连线/刻度/星形缓存结构不重写。
- L0 `MicroCrossGrid` 以 56dp 网格生成极淡十字点（alpha 0.09、物理 `1px`），在 `rememberStarfieldResources` 中预计算为 FloatArray/Points 批次，每帧仅 `drawPoints` 一笔（native canvas + 单 Paint 复用），不创建新对象/不全屏叠 Shader；只有经纬网格新增一 drawLines 批次（alpha 0.06），都在世界屏空间固定层。低倍率由现有 `minWorldStroke` 钳制物理 `>=1px`。
- 选中星体：在 glyph 绘制后按 `selectedBranchIds` 选中主星绘制 `1px` 断口测绘环（用预计算分段 Path/Points 或缓存 PathEffect，低倍率按 `minWorldStroke` 钳制为 1 物理 px），外加一条引出短线和单行短标题/真实 `tnum` 后代数 `n`；不得用假编号/假遥测，不新增 emoji/星形 ✦，绘制保持每次 draw 不分配大对象。

### Android 设置页入口
- `StardustSettingsScreen` 新增「主题观感」区（48dp+ 热区、tnum、无 blur）：四个预设选项显示中文副标（曜石·星记 / 银盐·星记 / 琥珀·星记 / 暗红夜视·星记），当前生效高亮；`恢复默认曜石`；`导入主题包`/`导出主题包`（SAF `OpenDocument`/`CreateDocument`，MIME `application/json`）。点击预设/重置/导入均调用 `ThemeRepository`，失败显示真实错误不静默。主题仓在 `StardustAppContainer` 以 applicationContext 初始化一次。
- 主题包格式：导出信封 `{kind:"stardust-theme",schemaVersion:1,exportedAt:Long,spec}`，导入接受该信封或裸 ThemeSpec；严格解析/限 32KiB/完整校验（导入夜间预设按 nightVision 豁免规则）。导入导出不触碰 Room。
- 所有页面使用 `StardustThemeRuntime` 生成的 palette；`StardustTheme(nightVision:Boolean=false, palette:StardustPalette?=null, content)` 向后兼容，默认仍是当前 `DeepSpacePalette/NightVisionPalette`。S5 active focus 的临时夜视优先级最高，结束时回主题默认。

### Web 光学暗房
- `index.html` 顶栏“光学暗房”入口（登录后显示）打开全屏应用内 `<section id="darkroom">`（不是新 URL/新登录）。`darkroom.css` 全作用域 `.darkroom-*` + CSS 变量，无 backdrop-filter/blur/emoji/glow/M3紫；全部不透明面板；仅危险态 `1px solid #A84440` 无填充 + `#CC625D` 文案；SSE 仅 6px 静态点；5px 高 6 阶纯 CSS 明度梯尺；tnum 数字绑定真实字段（version、star 数 n、坐标、port 等）。
- `darkroom.js` 加载 `/theme-spec.schema.json`（通过 `/theme-core.js` 共享纯函数做本地预估/严格词法）与服务端 `GET /api/theme`；状态：A=已存 `appliedSpec`、B=草稿 `DraftState`；B 改动不自动 PUT；A 宽度≥1280 三栏并排窄屏上下；“应用并保存”PUT `{expectedVersion:applied.version,spec:B}`；成功更新 A=server spec、applied.version、baseDraft、Undo/Redo 清空？按常规保留可撤销；401 回登录；409 保留 B/Undo，A 更新当前版本，弹出选择（载入最新放弃草稿 / 基于最新版本显式重存）不自动覆盖；422 逐违反项显示 + 有 suggestion 的“光学对齐”按钮应用建议到 B 后实时重估（以服务 200 为新版本）。
- Undo/Redo 最多 50 快照：控件 change/pointer-up 入栈，拖动过程只预览不入栈；新编辑清 Redo。草稿快照槽 A/B/C 仅内存（不放 localStorage），点击保存/载入/删除，名称只做固定标签不带假编号。所有字段控件由 schema properties/default/min/max/x-step/enum 驱动（颜色 token 使用 hex 输入 + `<input type=color>`，数值使用 range+number，枚举 select，bool checkbox）；JSON 粘贴区使用严格词法扫描（重复键、转义、深度、尾随、大小上限），本地解析/预估失败不写盘；导出下载 `.stardust-theme.json` 信封；导入文件同样严格校验。用户文本仅 textContent。
- 安全/接口：静态资源白名单添加 `/theme-core.js`,`/darkroom.js`,`/darkroom.css`,`/theme-spec.schema.json`（后者映射 assets/theme/）。GET/PUT/reset 必须 session；写请求同源/Cookie 由既有安全链处理；CSP 保持 `default-src 'self'` 无 inline script。

### LAN 后端接入
- `LanServerController` 增 `themeRepository`，收集 `themeRepository.state` 的版本变化（`.distinctUntilChangedBy{it.version}`）→ `sseHub.broadcast("theme.updated", {event,version,spec,serverTime}, pinGeneration)`；Repository 确认原子写成功后 StateFlow 才更新，SSE 从 StateFlow 驱动，reset 同理；失败不广播。SSE 重连先 GET 全量，客户端忽略 `version<=appliedVersion`。PIN 重置沿用 authManager 吊销会话+断 SSE，不绕过。
- 新 `LanThemeRoutes.kt`（或等价独立文件）只复用现有 request/security helpers，不重写服务器；`LanServerService` 资产白名单/映射改动精确最小；`LanWorkbench` 已有登录门禁保持不变。

## 文件清单
- 新增：`app/src/main/assets/theme/theme-spec.schema.json`；`core/theme/JsonSchemaLite.kt`、`ThemeSpec.kt`、`ThemeColorMath.kt`、`ThemeValidator.kt`、`ThemeFileStore.kt`、`ThemeRepository.kt`、`ThemePackCodec.kt`；`ui/theme/ThemeRuntime.kt`；`lan/LanThemeRoutes.kt`；`assets/web/darkroom.css`、`darkroom.js`、`theme-core.js`；对应纯 JVM/Compose/Robolectric 单测。
- 修改：`lan/LanServerController.kt`、`lan/LanHttpServer.kt`、`lan/LanServerService.kt`；`StardustApp.kt`（容器装配主题仓库）、`MainActivity.kt`/`Theme.kt`/`StarMapScreen.kt`/`StarfieldResources.kt`/`StarfieldLayers.kt`/`StarMapCanvas.kt`、`StardustGlassAddButton.kt`、`StardustSettingsScreen.kt`、`index.html`/`app.js`/`style.css`。
- 不改：`AGENTS.md`、`app/schemas/`、Room entity/DAO/Database/Migration、`gradle/libs.versions.toml`、S8a 已封版视差数学/缓存核心、S5/S6 公共契约。

## 分步执行与验证
1. **T1 核心契约**：先写 schema + JsonSchemaLite + ThemeSpec/defaults/validator/color math+单元测试；`gradlew testDebugUnitTest --tests 'com.stardust.app.core.theme.*'`。验收：Schema 结构、四预设精确锚点、锁定值、25 pair、ChromaGuard、AutoTune 二分+8bit、样例回归。
2. **T2 持久化**：ThemeFileStore/Repository/ThemePackCodec + temp 同目录原子写、写失败回滚/损坏备份回退、Mutex/version、诊断隐藏内部路径、测试。
3. **T3 LAN**：Routes/Controller/Service 资产白名单 + SSE + 409/415/422/鉴权/静态白名单测试（复用 S7 实时 server 测试风格，实际开 CIO 端口或注入接口）。
4. **T4 Android 集成**：Runtime→Theme/星图/AddButton/Settings/Container + 不破坏既有 nightVision S5/S6；L0 经纬/微十字合批、选中测绘环/短标题。
5. **T5 Web 暗房**：darkroom.css/js/theme-core.js + index/app/style 集成；`node --check app.js darkroom.js theme-core.js`、本地浏览器或静态检查；逐项 A/B、Undo/Redo、A/B/C、导入导出、严格词法、409/422/SSE。
6. **T6 验证**：`.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug -Pksp.incremental=false --console=plain`（真实成功、0 error、不新增阻断 warning），`git diff --check`；release 重签安装 vivo V2279A `10AD5N2B0Z000SS` API33/360dp，验收四预设切换、夜视锁定/不露白、GET/PUT/reset、409、422+光学对齐、SSE、导入导出与空库恢复（0 stars/categories/focus_sessions），60 秒往返拖动性能不回退（目标 janky<5%、p95<=20.83ms）；只读 `plan-reviewer` 复审并修复 Blocker；更新 `PROGRESS.md`，输出 `[REPORT] S8b` 停 Gate 2，不自动提交/打 tag/push。

## 风险
- 4 套预设 anchor 与旧计划部分数值不同（最新用户消息优先）；自动亮度/夜视常量严格单测锁死。
- 旧 `StardustTheme` 无参调用测试可能多，需保持默认兼容；`assets` 打包与纯 JVM 测试从工作区读同一 schema 要在测试中确认。
- 设备 adb 无捏合注入→双指捏合仍 `MANUAL_PENDING`；vivo 安装同版本会弹“重新安装/云端检测”需人工/坐标等待，避免阻塞工具；屏幕 30s 自动熄灭，真机测试前需唤醒。
- 60s 持续拖动必须从 Fit All 开始上下往返 600ms `input touchscreen swipe`（单向 3 次会撞 viewport clamp 造成假停止）；S8b 新 L0 微十字若实现不慎重可能使 GPU 回退，必须实测对照。
