# 星屑（Stardust）— Gate 1 架构方案定稿（GATE1_PLAN.md）

> **状态**：`APPROVED（Gate 1 已获人类放行；S1a、S1b、S1c、S2a、S2b 已通过 Gate 2 验收；S3 已放行，进行中，待 Gate 2）`
> **参考真源**：[DESIGN_SYSTEM.md](./DESIGN_SYSTEM.md) · [research_notes.md](./research_notes.md)  
> **当前约束**：仅推进已放行的 Slice 3（S3）；Slice 4–7 未另行确认前不得越界。

---

## 1. 目标、非目标与前置条件

### 1.1 目标与基础锁定
- **产品定位**：离线优先、严格父子星树结构、零摩擦捕捉、深空光学质感的 Android 原生碎片灵感应用。
- **锁定配置**：
  - `namespace = "com.stardust.app"`、`applicationId = "com.stardust.app"`（锁定便于持续覆盖升级）
  - `minSdk = 26`、`targetSdk = 35`、`compileSdk = 37.1（minorApiLevel = 1）`（Slice 1 实测核对 **Compose BOM `2026.12.00` / Compose `1.13.1`** 的 AAR metadata：`minCompileSdk = 37`、`minCompileMinorSdk = 1`，故必须用 minor 37.1，并安装 `platforms;android-37.1`；AGP `9.5.3` 支持）
  - **AGP `9.5.3`**（内置 Kotlin 支持，不单独应用 `org.jetbrains.kotlin.android`；内置默认 KGP `2.2.10`，但 **KSP `2.3.15` 要求 KGP `2.3.20–2.4.x` 且 AGP ≥ `8.13.0`** → 顶层 `buildscript` 显式声明 `org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.20`，并让 `org.jetbrains.kotlin.plugin.compose` 与之对齐 **`2.3.20`**；Slice 1 以真实 `assembleDebug` 验证此组合）
  - **Gradle `9.6.0`**（JDK `17+`）
  - **KSP `2.3.15`**（**严禁使用存在 issue #3286 回归缺陷的 `2.3.16`**）
  - **Jetpack Compose BOM `2026.12.00`**（自定义深空/夜视 `ColorScheme`，彻底剥离默认 Material 3 紫调）
  - **Room `2.8.5`**（开启 `exportSchema = true` 并配套 `androidx.room` Gradle 插件或 KSP `room.schemaLocation`，`app/schemas/` 纳入 Git，**严禁 `fallbackToDestructiveMigration()`**）
  - **JSON 序列化**：Slice 1–6 默认使用 Android 内置 `org.json`（零额外依赖）；Slice 7 若需引入 `kotlinx.serialization`，须同步在 `libs.versions.toml` 获批并配置 R8 `-keep` 规则
  - **Ktor CIO `>= 3.6.3`**（**仅 Slice 7 引入**，Ktor 相关制品统一锁 `>= 3.6.3`，含 `KTOR-10240` 与 CIO 死循环修复；Slice 1–6 严禁提前引入）
  - 依赖管理：手动 `AppContainer`（无 Hilt / Koin 等重型 DI 框架）
- **本轮规则冲突裁决**：工作区根目录 `AGENTS.md` §2 与 `spec_md.md` 的旧描述（`ext/` 目录、6 切片、LAN 在 Slice 6、删除仅上挂）与用户最新指令（**`core/` 预留契约、7 切片、LAN 在 Slice 7、母星 3 选项删除确认**）不一致处，一律以用户最新指令与本定稿为准。

### 1.2 明确非目标（v1 排除）
- 不做公网服务器、账号系统、云同步、AI 自动打标签/总结、OCR/ASR 引擎、统计埋点或广告 SDK。
- 不做番茄钟游戏化养成（种树/宠物/打卡热力图/断签惩罚/海报分享）。
- 不在 LAN Web 工作台引入 React/Vue/`node_modules`/外部 CDN。
- 不硬编码不可删除假数据，不使用静默级联删除或 `fallbackToDestructiveMigration()`。

### 1.3 本地环境前置条件（实测检查结果）
- `d:\Gemini\stardust` 尚未初始化 Git 仓库；
- 本机默认 `PATH` / 环境变量 / 注册表 / 常见目录均**未检测到 JDK 17+、Android SDK（`ANDROID_HOME` / `adb`）与 Gradle**；`winget` 可用。
- **Slice 1 `S1a` 前置动作**：由人类确认 JDK 17+ 与 Android SDK 安装方式（自定义路径指认 / `winget` 安装 JDK + cmdline-tools / 手动安装 Android Studio），并确认是否执行 `git init` 与配置 `.gitignore`（排除 `local.properties`、`*.jks`、`*.keystore`、`keystore.properties`、`google-services.json`、`.env*`、`.gradle/`、`build/`、`app/build/`，**保留追踪 `app/schemas/`**）。

---

## 2. 包目录结构（单模块 `:app`）

```text
app/src/main/java/com/stardust/app/
├─ StardustApp.kt                    # Application + 手动 AppContainer（DB, Repos, Prefs, Clock）
├─ MainActivity.kt                   # enableEdgeToEdge(), 返回键逐层栈, LockTask 协调, 冷启动 DND 自愈
├─ core/
│  ├─ capture/                       # 扩展契约：CaptureSource, CapturePayload, AttachmentMeta
│  ├─ export/                        # CreationExportAdapter + MD/JSON/离线 HTML 导出器 + JSON 导入校验器
│  ├─ layout/                        # 自动星位布局算法、子树重心计算、天球 RA/Dec 映射
│  └─ time/                          # AppClock 接口（单测注入 30 天暗化时间窗口）
├─ data/
│  ├─ local/
│  │  ├─ StardustDatabase.kt         # Room DB（exportSchema = true，禁 fallbackToDestructiveMigration）
│  │  ├─ entity/                     # CategoryEntity, StarEntity, FocusSessionEntity
│  │  ├─ dao/                        # CategoryDao, StarDao, FocusSessionDao
│  │  └─ prefs/                      # FocusDndPrefs（持久化原 currentInterruptionFilter）, AppPrefs
│  └─ repository/                    # StarRepository, CategoryRepository, FocusRepository（显式 @Transaction）
├─ ui/
│  ├─ theme/                         # DeepSpace/NightVision 色板、tnum 排版、256px 最近邻噪点(TileMode.Repeated)、Dp.Hairline、1.25dp 细线图标
│  ├─ starmap/                       # Canvas 双层星空、StarRenderSnapshot、手势状态机、坐标刻度、星座注记、粒子/流星
│  ├─ capture/                       # 秒记浮层（可选分类色点、默认折叠父星挂载、草稿自动保存）
│  ├─ detail/                        # 节点详情抽屉、星座命名、3 选项删除弹窗、展平大纲独立子页
│  ├─ focus/                         # 启动抽屉、飞行模式/DND 预检页、锁定页、5s 逃生门、单行结算
│  ├─ list/                          # 层级列表（时间倒序 / 星座树缩进折叠）、搜索筛选、巡天
│  ├─ timelapse/                     # 独立全屏星轨生长回放（忽略 30 天暗化）
│  ├─ settings/                      # 分类管理子页、显示与快捷方式、LAN 控制面板、Debug 压测造数
│  └─ components/                    # 物理 1px 发丝线抽屉、单主按钮、4s Undo 条、确认弹窗
├─ entry/                            # QuickCaptureActivity（透明）, StardustTileService（API 34+）, Shortcuts, ShareReceiver
└─ lan/                              # （Slice 7 启用）LanServerService（dataSync）, Ktor CIO, PinAuthManager, NetworkUtils
app/src/main/assets/web/             # （Slice 7 启用）零外部 CDN 原生 HTML/CSS/JS 桌面工作台
app/schemas/                         # Room 自动导出 Schema JSON（随 Git 追踪）
```

---

## 3. 数据库 3 表 DDL、索引与事务策略

> **外键铁律**：`stars.parent_id` **锁死 `ON DELETE RESTRICT`**（严禁 `ON DELETE CASCADE` 或 `ON DELETE SET_NULL`，防止事务顺序失误静默删光或断开子树）；`stars.category_id` 使用 `ON DELETE NO ACTION` 并在删分类事务内显式置 `NULL`。

```sql
CREATE TABLE IF NOT EXISTS `categories` (
    `id` TEXT NOT NULL,
    `name` TEXT NOT NULL,
    `color_hex` TEXT NOT NULL,
    `sort_order` INTEGER NOT NULL DEFAULT 0,
    `created_at` INTEGER NOT NULL,
    PRIMARY KEY (`id`)
);
CREATE INDEX IF NOT EXISTS `index_categories_sort_order` ON `categories` (`sort_order`);

CREATE TABLE IF NOT EXISTS `stars` (
    `id` TEXT NOT NULL,
    `content` TEXT NOT NULL,
    `category_id` TEXT DEFAULT NULL,
    `parent_id` TEXT DEFAULT NULL,
    `constellation_name` TEXT DEFAULT NULL,
    `status` TEXT NOT NULL DEFAULT 'RAW',          -- 'RAW' | 'INCUBATING' | 'LANDED'
    `pos_x` REAL NOT NULL DEFAULT 0.0,
    `pos_y` REAL NOT NULL DEFAULT 0.0,
    `is_manual_pos` INTEGER NOT NULL DEFAULT 0,    -- BOOLEAN (0/1)
    `version` INTEGER NOT NULL DEFAULT 1,
    `created_at` INTEGER NOT NULL,
    `updated_at` INTEGER NOT NULL,
    `last_interacted_at` INTEGER NOT NULL,
    `landed_at` INTEGER DEFAULT NULL,
    `attachment_meta_json` TEXT NOT NULL DEFAULT '{"schema":1,"items":[]}',
    `external_ref` TEXT DEFAULT NULL,
    `is_debug_seed` INTEGER NOT NULL DEFAULT 0,    -- BOOLEAN (0/1)
    PRIMARY KEY (`id`),
    FOREIGN KEY (`category_id`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
    FOREIGN KEY (`parent_id`) REFERENCES `stars`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE INDEX IF NOT EXISTS `index_stars_parent_id` ON `stars` (`parent_id`);
CREATE INDEX IF NOT EXISTS `index_stars_category_id` ON `stars` (`category_id`);
CREATE INDEX IF NOT EXISTS `index_stars_status_last_interacted` ON `stars` (`status`, `last_interacted_at`);
CREATE INDEX IF NOT EXISTS `index_stars_created_at` ON `stars` (`created_at`);
CREATE INDEX IF NOT EXISTS `index_stars_is_debug_seed` ON `stars` (`is_debug_seed`);

CREATE TABLE IF NOT EXISTS `focus_sessions` (
    `id` TEXT NOT NULL,
    `started_at` INTEGER NOT NULL,
    `ended_at` INTEGER DEFAULT NULL,
    `planned_minutes` INTEGER NOT NULL,
    `actual_minutes` INTEGER NOT NULL DEFAULT 0,
    `completed` INTEGER NOT NULL DEFAULT 0,        -- BOOLEAN (0/1)
    `focus_category_id` TEXT DEFAULT NULL,         -- 无强外键，防止删分类阻塞历史记录
    `stars_created_count` INTEGER NOT NULL DEFAULT 0,
    `airplane_mode_at_start` INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`)
);
CREATE INDEX IF NOT EXISTS `index_focus_sessions_started_at` ON `focus_sessions` (`started_at`);
```

### 事务、并发与分层快照规则
1. **时间戳与乐观锁版本（全路径强制覆盖）**：
   - 新建 / 编辑正文 / 变更分类 / 变更状态 / **`constellation_name` 命名、修改或清空** / 改父星 / 拖星摆位 / **恢复自动摆位（`is_manual_pos = false`）** / **拖星 4s Undo 回滚坐标与原 `is_manual_pos`**：全部统一执行 `updated_at = now`、`last_interacted_at = now`、`version = version + 1`（**Undo 严禁将 `version` 倒退回旧值**）。
   - **级联受影响行同步**：模式 A 删星上挂更新直接子星 `parent_id` 时、删分类将受影响星点 `category_id` 置 `NULL` 时，**受影响的每一行星点均须同步更新 `updated_at = now` 与 `version = version + 1`**（防局域网端持旧 `version` 绕过 `409 Conflict` 写回已删引用）。
   - `landed_at` 状态语义：首次进入 `LANDED` 写入 `landed_at = now`；从 `LANDED` 退回 `RAW`/`INCUBATING` 时清空 `landed_at = NULL`（确保星轨回放与当前成熟度一致）。
   - **纯「复燃」**：仅执行 `UPDATE stars SET last_interacted_at = :now WHERE id = :id`，**严禁修改 `updated_at` 与 `version`**（但仍触发本地/SSE 轻量变更通知刷新 `rev` 与暗化态）。
2. **严格防环（15 层+ 深树安全）**：
   - 移动节点 / 换父星在单个 `@Transaction` 内使用**显式迭代循环 + `visited: HashSet<String>`** 沿 `newParentId` 向上回溯至根；命中自身或发现重复节点立即抛 `CycleDetectedException` 回滚事务。
   - 向下遍历收集子树（删除总数、大纲展平、级联删除）一律使用**显式迭代栈/队列 + `visited: HashSet<String>`**，禁无保护递归防栈溢出与死循环。
3. **删星（3 选项确认，满足 `ON DELETE RESTRICT`）**：
   - *仅删除此星（模式 A）*：查询直接子星 → 批量将其 `parent_id` 更新为被删星的 `parent_id`（原为根星则 `NULL`）且同步 `updated_at = now, version = version + 1` → 再 `DELETE` 被删星；
   - *连同全部子星删除（模式 B）*：迭代 BFS 收集整棵子树并记录每节点深度（带 `visited`）→ **按深度逆序逐层执行 `DELETE`**（SQLite `RESTRICT` 为逐行即时校验，严禁单条无序 `DELETE ... WHERE id IN (...)`）；
   - *取消*：无操作。
4. **删分类**：`@Transaction` 内同时将受影响星点执行 `category_id = NULL, updated_at = now, version = version + 1`，并将 `focus_sessions.focus_category_id` 置 `NULL`，再 `DELETE` 分类，严禁删星。
5. **JSON 导入恢复（拓扑顺序 + 悬空引用处置）**：
   - `@Transaction` 内按策略（跳过 / 覆盖 / 全部重生成 UUID 并映射 `parent_id`）执行校验：缺失 `category_id` 统一置 `NULL` 并计入预览提醒；校验全图无环性（成环直接拒绝并回滚）。
   - **悬空 `parent_id`**（指向库内与导入包中均不存在的 UUID）：导入预览显式提示数量，确认后按「显式提根（置 `parent_id = NULL`）」执行（严禁直接插入触发 FK 失败）。
   - **拓扑写入顺序**：必须采用**两阶段写入**（阶段 1 按 `parent_id = NULL` 插入/更新所有星节点；阶段 2 校验通过后批量回填真实 `parent_id`），或严格按根星优先深度递增顺序插入，彻底杜绝启用外键时子先于父触发 `FOREIGN KEY constraint failed`。
6. **分层渲染快照（`StarRenderSnapshot`）**：
   - 在 Repository / ViewModel 的 `Flow` 变换层一次性 **$O(V+E)$ 预计算**每颗星的 `descendantCount`、`coreRadiusDp = min(11.5, 3.0 + 2.85 * ln(1 + n))`、`isDimmed`、`constellationCentroid`、连线拓扑列表与短标题（正文首行去空白前 12–14 字，**按 Unicode 代码点安全截断防切碎代理对**）；
   - **`isDimmed` 周期刷新**：除数据库变动外，须在 `AppForeground`/页面 `ON_RESUME` 与定时检查（如每小时或跨日）重新触发快照时间基准刷新；
   - **严禁在 Compose `Canvas` draw lambda 内递归树或频繁分配 `Path`/`Brush`**。
7. **跨进程 DND 与活跃专注状态托管**：
   - **活跃专注会话状态须托管于跨 Activity 重建存活的作用域**（`AppContainer` 单例状态 + 持久化 `active_focus_session` 标志），严禁仅存 Activity/Compose `remember` 状态；
   - 进入专注前须**同步落盘（`SharedPreferences.commit()` 或 `await` DataStore 写入）**原 `currentInterruptionFilter` 至 `FocusDndPrefs` 后，**才可调用 `setInterruptionFilter()`**；若 `FocusDndPrefs` **已存在残留快照严禁覆盖**（防二次崩溃丢失进入前的真实过滤级别）；
   - 恢复 DND 前**必须先检查 `NotificationManager.isNotificationPolicyAccessGranted`**（防专注期间用户撤权引发 `SecurityException`），无权限时优雅跳过并清除残留快照。

---

## 4. 状态机设计

### 4.1 Focus Mode 状态机
```text
活跃状态托管：FocusSessionController 位于 AppContainer 单例并持久化 active_focus_session，跨屏幕旋转/配置变更存活。
计时基准：使用 SystemClock.elapsedRealtime() 单调时钟，防 NTP 校时或手动改时间导致倒计时跳变。

IDLE
  ├─(点顶栏专注图标)─→ CONFIG_SHEET（时长 15/25/45/60 或自定义 5–180、聚焦星域、暗红夜视开关）
  └─(点下一步，替换当前层防叠双 Sheet)─→ PREFLIGHT（真实读 Settings.Global.AIRPLANE_MODE_ON + 检测 ACCESS_NOTIFICATION_POLICY）
                         ├─ 未授 DND 权限 → 提供跳转 Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS 与无 DND 降级开始路径
                         ├─ 未开飞行模式 → 「前往开启飞行模式」(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                         │                 或「仅开免打扰直接开始」
                         │                 ★ 严禁在跳往飞行模式设置页前调用 startLockTask()
                         └─ 用户返回检查页并显式点击「开始专注」
                              └─→ ACTIVE_LOCKED
                                    • 若 FocusDndPrefs 无残留快照，同步 commit()/await 持久化原 currentInterruptionFilter（禁覆盖残留）
                                    • 写入 active_focus_session = true；若已授权 DND 则切换免打扰
                                    • Edge-to-Edge 透明系统栏（isAppearanceLightStatusBars = false, isAppearanceLightNavigationBars = false）底层渐变同步过渡
                                    • 调用 startLockTask() + FLAG_KEEP_SCREEN_ON
                                    • 拦截系统返回键（轻震 + 极淡提示「专注中」）
                                    • 透明圆形 + 落星读写（计入 stars_created_count）
                                    • 无操作 30–60s → DIMMED（柔和降低时钟/辅助元素亮度 + ±2–4dp 微移防 OLED 烧屏；兼容减动效降级）
                                    • 轻触时钟区域 → 短暂浮现微显控制条（暗红夜视切换 + HH:mm / MM:SS 切换，与时钟本体长按解耦）
                                    ├─(长按时钟持续 5s)─→ ESCAPE_CONFIRM（诚实提示亦可经系统屏幕固定手势解除）→(确认)→ ENDING(completed = false)
                                    └─(倒计时归零)──────→ COMPLETE_METEOR（静默流星 900ms + 双段轻震）
                                                            └─→ ENDING(completed = true)
ENDING:
  • 先检查 ActivityManager.lockTaskModeState != LOCK_TASK_MODE_NONE 再调用 stopLockTask()（防用户已通过系统手势退出抛异常）
  • 检查 isNotificationPolicyAccessGranted == true 后，从 FocusDndPrefs 恢复原 DND 并清除快照与 active_focus_session
  • 写入 focus_sessions → SUMMARY（单行结算；若当前 AIRPLANE_MODE_ON == 1 则安静提醒关闭飞行模式）→ IDLE

冷启动自愈：MainActivity.onCreate() 仅在 `AppContainer.focusController` 与持久化均显示**无活跃专注会话**且 `FocusDndPrefs` 存在残留快照时，检查 DND 授权后恢复原过滤级别并清键（严禁因配置变更重建 Activity 而误还原正在进行的专注）。
```

### 4.2 星图手势状态机
```text
投影真源：screen = world * scale + offset
Canvas withTransform 顺序：先 translate(offset.x, offset.y)，再 scale(scale, scale, pivot = Offset.Zero)
若改用 Modifier.graphicsLayer：必须显式设置 transformOrigin = TransformOrigin(0f, 0f)
质心缩放公式（newScale 钳制 0.4f..4.0f，禁旋转）：
  val afterPan = offset + pan
  val newOffset = afterPan + (centroid - afterPan) * (1f - newScale / scale)
Canvas 细线保护：所有光学细环/连线/刻度线宽须执行 coerceAtLeast(1f)（px 钳制），防低密屏断线。

IDLE
  ├─ 单指 Tap 命中星点（热区 >= 48dp 等效）─→ SELECTED（高亮整棵子树 + 弹详情抽屉）
  ├─ 单指 Tap 空白处 ────────────────────────→ 取消 SELECTED / 收起浮层
  ├─ 双击空白处 ─────────────────────────────→ ANIMATED_RESET（平滑回默认视野，隐藏 Fit All）
  ├─ 单指拖空白处 ───────────────────────────→ PAN（偏离默认视野后右下角淡入 Fit All，与底栏 + 同水平中线）
  ├─ 双指捏合（pointerCount >= 2）───────────→ PINCH_ZOOM（按上述质心公式围绕双指质心缩放）
  ├─ 长按命中星点（触感震动 + 放大光晕）─────→ DRAG_STAR（delta / scale 更新 pos_x/pos_y）
  │                                              └─ 松手：落库 is_manual_pos=true, updated_at=now, version++
  │                                                 弹 4s 单步 Undo（回滚至拖拽前坐标与原 is_manual_pos，且仍更新 updated_at=now, version++，禁回退 version）
  └─ 搜索命中 / 巡天随机拾遗 ────────────────→ FLY_TO_STAR（平滑飞镜居中 + 轻脉冲高亮）
```

---

## 5. LAN API 路由清单（Slice 7，Ktor CIO `>= 3.6.3`）

- **Manifest 必需权限清单**：
  - Slice 4：`com.android.launcher.permission.INSTALL_SHORTCUT`
  - Slice 5：`android.permission.ACCESS_NOTIFICATION_POLICY`
  - Slice 7：`android.permission.INTERNET`、`android.permission.ACCESS_NETWORK_STATE`、`android.permission.ACCESS_WIFI_STATE`、**`android.permission.WAKE_LOCK`**（`WifiLock` 必配）、`android.permission.FOREGROUND_SERVICE`、`android.permission.FOREGROUND_SERVICE_DATA_SYNC`、`android.permission.POST_NOTIFICATIONS`（`usesCleartextTraffic` 保持默认不开启）
- **绑定与端口**：监听 `0.0.0.0`，默认 `8765`，遇 `BindException` 在 **`8765..8775` 自动顺延**并回显实际端口。
- **网卡筛选**：枚举 `NetworkInterface`，仅展示启用中的非回环 IPv4，排除 `lo`、`tun*`、`tap*`、`rmnet*`、`ccmni*`、`p2p*`；附路由器 AP 隔离与热点直连排障提示；网络变更时动态刷新允许的本机 IPv4 白名单。
- **服务生命周期**：`LanServerService`（`foregroundServiceType="dataSync"`），使用 `ServiceCompat.startForeground()`；启动捕获 `ForegroundServiceStartNotAllowedException`；实现 API 35 `Service.onTimeout(startId, fgsType)` 快速释放 `WifiLock` 与 Ktor engine 并优雅停服同步 UI 状态；API 29+ 持 `WifiManager.WIFI_MODE_FULL_LOW_LATENCY`（API 26–28 降级 `WIFI_MODE_FULL_HIGH_PERF`），`onDestroy()` 成对释放与关停。
- **安全护栏**：
  1. **精确静态路由白名单（防 `KTOR-10240`）**：**禁止使用 Ktor 通配 `staticResources` / `staticFiles`**，仅硬编码注册 3 条精确映射（`GET /`、`GET /app.css`、`GET /app.js` 直读 `assets/web/`），与 `/api/*` 彻底分离。
  2. **全量 `/api/*` 的 `Host` / `Origin` 白名单校验**：**所有 `/api/*` 请求（含 `GET /api/state`、`GET /api/events`、`GET /api/export/*`、鉴权与全部写请求）**均校验 `Host` 严格匹配动态刷新后的 `<本机 LAN IPv4>:<actualPort>` 或 `localhost:<actualPort>` / `127.0.0.1:<actualPort>`；带 `Origin` 的写/鉴权请求须匹配同源。
  3. **PIN 与会话安全**：`SecureRandom` 生成 6 位随机 PIN 与 256-bit 会话 Token，校验使用常量时间比对，登录连续失败 5 次冷却 30–60s；Cookie 属性**仅设 `HttpOnly; SameSite=Strict`**（**纯 `http://` 局域网严禁附加 `Secure`**，防浏览器丢弃 Cookie 登录死循环）；`trust24h = true` 设 `Max-Age=86400`，`false` 为会话级 Cookie（无 `Max-Age`）；`logout` 下发 `Max-Age=0`。
  4. **吊销与 XSS 防护**：手机端支持「重置 PIN / 吊销全部会话」，并同步关闭存量 SSE 连接；`assets/web/` 与离线 HTML 导出渲染用户输入须严格 HTML 转义 / 使用 `textContent`（禁未转义 `innerHTML`）。

| 方法 | 路径 | 鉴权 | 说明 |
| :--- | :--- | :--- | :--- |
| `GET` | `/`、`/app.css`、`/app.js` | 公开 | 硬编码精确白名单直读 `assets/web/`（零 CDN，未登录呈现 PIN 输入层） |
| `GET` | `/api/auth/status` | 公开 | 返回会话是否已信任校验（不泄露星图数据） |
| `POST` | `/api/auth/login` | 公开（5 次失败冷却） | `{ pin, trust24h }` → 签发会话 Cookie（`HttpOnly; SameSite=Strict`，无 `Secure`） |
| `POST` | `/api/auth/logout` | Cookie | 注销当前会话并下发 `Max-Age=0` |
| `GET` | `/api/state` | Cookie | 全量只读快照（`categories`、`stars` 含 `descendantCount`、`rev`、`serverTime`） |
| `GET` | `/api/events` | Cookie | SSE 仅推轻量失效事件（`changed` 含 `rev` / `revoked`，无敏感正文）+ 心跳保活，断线退回轮询 |
| `POST` | `/api/stars` | Cookie | 新建星点（`categoryId`/`parentId` 不存在返回 `400`/`404`，非 FK `500`） |
| `PUT` | `/api/stars/{id}` | Cookie | 原子 CAS 更新 `WHERE id = :id AND version = :expectedVersion`（冲突返回 `409` + 最新实体；忽略/拒绝 `parentId`，强制走 `/move`；缺失 `categoryId` 返回 `400`/`404`） |
| `POST` | `/api/stars/{id}/reignite` | Cookie | 纯复燃（仅刷 `last_interacted_at`，不动 `updated_at` 与 `version`，同步推轻量 `rev`） |
| `POST` | `/api/stars/{id}/move` | Cookie | 换父星/升格根星（事务内校验 `expectedVersion`，冲突 `409`，成环/非法目标 `400`/`404`） |
| `DELETE` | `/api/stars/{id}?mode=reparent\|cascade` | Cookie | 双选项删星（默认 `reparent`；非法 `mode` 返回 `400`，星不存在 `404`，支持可选 `expectedVersion` 校验冲突 `409`） |
| `POST` | `/api/categories` | Cookie | 新建分类 |
| `PUT` | `/api/categories/{id}` | Cookie | 改名/改色/排序 |
| `DELETE` | `/api/categories/{id}` | Cookie | 事务置空 `stars.category_id`（同步 `updated_at`/`version++`）与 `focus_sessions.focus_category_id` 后删除 |
| `GET` | `/api/export/markdown` | Cookie | 下载 Markdown 星座大纲 |
| `GET` | `/api/export/json` | Cookie | 下载全量 JSON 备份 |

---

## 6. 7 个垂直切片清单与验收标准（AC）

每片完成必须执行真实 `.\gradlew.bat testDebugUnitTest`、`.\gradlew.bat assembleDebug`、`.\gradlew.bat lintDebug`（有真机在线时补 `installDebug` 与启动烟雾测试，无设备明确标注「未运行」），同步更新 `PROGRESS.md`，并逐条核对 [DESIGN_SYSTEM.md](./DESIGN_SYSTEM.md) §8 的 12 项自检清单与 `plan-reviewer` Gate 2 审查。

| 切片 | 拆分与核心交付 | 核心验收标准（AC） |
| :--- | :--- | :--- |
| **Slice 1** | **S1a**：Gradle Kotlin DSL、`libs.versions.toml`（锁 AGP `9.5.3`、KSP `2.3.15`、Compose BOM `2026.12.00`、Room `2.8.5`）、`.gitignore`（保留追踪 `app/schemas/`）、Adaptive Icon + Monochrome 层、深空/暗红夜视自定义 `ColorScheme`（剥离默认 M3 紫调）、固定种子 **`256×256px` 最近邻微噪点（`TileMode.Repeated`、`FilterQuality.None` / `isFilterBitmap = false`、Alpha `0.025`，仅启动生成一次缓存）**、`Dp.Hairline`、`1.25dp` 细线图标；**S1b**：Room 3 表（`RESTRICT` 外键、`exportSchema = true` + `room.schemaLocation`）、DAO、事务（防环、逆深度分层删星、上挂与删分类同步 `updated_at`/`version++`、纯复燃不动 `version`）+ JVM 单测；**S1b 提前落地（已获人类确认）**：3 个 Repository（`StarRepository` / `CategoryRepository` / `FocusRepository`）；**S1c**：$O(V+E)$ `StarRenderSnapshot` 聚合（含 Unicode 代码点安全截断）、`core/capture` & `core/export` 接口骨架、`AppContainer` | 真实构建/单测/Lint 通过；`app/schemas/` 生成 v1 JSON；空库、15 层深树、成环拒绝、逆深度批删、上挂/删分类 `version++`、纯复燃不动 `version`、Unicode/Emoji/换行/引号单测全绿；实测验证 `compileSdk = 37.1（minorApiLevel = 1）` 与 KSP `2.3.15` 兼容性 |
| **Slice 2** | Compose `Canvas` 双层星空（90–130 背景星尘 + 多层光衰主星）、三维正交状态、银白未分类与 5 组矿物色、物理 `1px` 天球刻度、中文 `11.5sp` 星座注记、30 天暗化/复燃（含前台恢复/周期刷新）、减动效降级、质心缩放/双击重置/偏离才显右下角 `Fit All`/长按拖星 4s Undo（仍 `version++`）、详情抽屉（**`展开大纲` 仅 `n >= 1`、`命名星座` 仅 `n >= 3`**）、独立展平大纲子页、3 选项删除弹窗 | `360dp` 窄屏顶栏 4 图标热区 `48dp`、间距 `0dp` 不挤压；`Fit All` 与底栏 `+` 同水平中线；`tnum` 覆盖顶栏总数/后代计数/时长/刻度/时钟；无含文字 Sheet 直接 `Modifier.blur()`；返回键严格逐层退；Canvas 线宽 `>= 1px`；150+ 星拖动/缩放流畅 |
| **Slice 3** | 底部 `+` 秒记浮层（自动聚焦、与 `QuickCaptureActivity` 共用草稿防双提交、可选分类色点**默认全不选/再点取消/尾端 `+` 新建分类且不叠 >2 层 Sheet**、默认折叠父星挂载、静默 `RAW`）、独立分类管理子页、落笔成星贝塞尔粒子与光丝生长动画、仅 `BuildConfig.DEBUG` 可见的 50/150 星随机时间跨度造数与 `is_debug_seed` 清理 | 删分类后星点零丢失、`version++` 且无缝褪回银白 `#D8DCE4`；Release 变体不含压测入口 |
| **Slice 4** | 透明 `QuickCaptureActivity`（`excludeFromRecents` + `enableEdgeToEdge()` + `windowSoftInputMode="adjustResize"` + `navigationBarsPadding()`/`imePadding()` union 防双重 padding）、静态 App Shortcut + `requestPinShortcut`（含 `INSTALL_SHORTCUT`、回调感知与国行 ROM 提示）、`TileService`（API 34+ `PendingIntent` + `FLAG_IMMUTABLE` + `unlockAndRun`，API `< 34` 兼容回退）、轻量 `ACTION_SEND`（`text/plain`）文本接收 | 快捷方式/磁贴冷热唤起键盘无遮挡无闪烁无双留白；API 34+ 磁贴无废弃 API 或 BAL 拦截 |
| **Slice 5** | 专注启动抽屉（替换进预检层不叠双 Sheet）、飞行模式自检与跳转（返回检查页点开始才 `startLockTask()`）、DND 同步持久化接管恢复与跨重建 `AppContainer` 状态托管/冷启动自愈、暗红夜视完整色板（系统栏 `isAppearanceLightStatusBars/NavigationBars = false` 渐变贯通、无骨白按钮、`nvDangerMuted` 仅纯文字或物理 `1px` 细描边并与 `#B85E58` 拉开距离、`[0.30, 0.72]` 线性亮度归一化映射）、`elapsedRealtime()` 单调计时与 `tnum` 时钟、极细进度线、OLED 防烧屏降亮微移、专注内落星、5s 长按逃生门（提示亦可系统手势退出）、静默流星与单行结算入库 `focus_sessions`（`AIRPLANE_MODE_ON == 1` 时提醒关闭） | 专注中旋转屏幕不误恢复 DND、杀进程重开可自愈恢复原 DND、撤权或手势解固定不崩溃；无多余管理入口；暗室复核夜视对比度 |
| **Slice 6** | 层级列表（时间倒序/星座树折叠）、搜索筛选面板（含 `未分类`/隐藏已落地/空态 `巡天` 随机拾遗）、`⋯` 二级分组菜单、独立全屏 `星轨生长回放`（**忽略 30 天暗化**）、MD/JSON/单文件离线 HTML 导出（严格 HTML 转义防 XSS）、JSON 导入预览与 3 种冲突策略（两阶段拓扑写入 + 悬空 `parent_id` 提示提根 + 事务防环） | 导入导出往返不丢 `category_id = null` 与树层级；悬空/成环不崩溃；重生成 UUID 模式 `parent_id` 映射完整无环；星轨回放无暗化缺失 |
| **Slice 7** | 引入 Ktor CIO `>= 3.6.3`、`LanServerService`（`dataSync` + `ServiceCompat.startForeground` + `onTimeout(startId, fgsType)` + `ForegroundServiceStartNotAllowedException` + `WIFI_MODE_FULL_LOW_LATENCY`）、端口 `8765..8775` 顺延、IPv4 过滤与 AP 隔离提示、3 条精确静态路由白名单（禁通配 `staticResources`）、全量 `/api/*` `Host`/`Origin` 校验、6 位 `SecureRandom` PIN + 256-bit 会话 Cookie（**仅 `HttpOnly; SameSite=Strict`，禁 `Secure`**）、`assets/web/` 零 CDN 键鼠画布（遵守 `DESIGN_SYSTEM.md` 零 Emoji/霓虹、`tabular-nums`、`textContent` 防 XSS）、`409` 乐观锁提示、轻量 SSE 同步、R8/ProGuard `-keep` 规则与 `assembleRelease` 验证 | 未登录拦截全部 `/api/stars*`；双端并发修改同一星准确触发 `409`；重置 PIN 后浏览器立即失效并断开 SSE、重登无死循环；`assembleRelease` 通过且局域网工作台可用 |

---

## 7. 协同分工与回滚点
- **协同分工**：当前为规划与审查阶段（主 Agent Gemini + 只读 `plan-reviewer`）。后续进入代码执行后，小改动与 UI 精修由 Gemini 主控直接完成；多文件大型切片（经 Gate 1 放行后）可按 `AGENTS.md` §4.7 委派 `dsh-*` / `lms-*`，所有产出须经主 Agent 审查 `git diff` 并运行真实构建测试后方可采信。
- **回滚点**：当前未改动任何业务代码；若撤销 Gate 1 文档，仅需删除 `docs/GATE1_PLAN.md`、`docs/DESIGN_SYSTEM.md`、`docs/research_notes.md`。进入代码阶段后按**单切片独立 commit** 回滚，且已发布版本的 `app/schemas/*.json` 历史文件严禁篡改。
- **止损规则**：同一报错/构建/布局/手势问题**跨 Agent 合并累计连续修复 2 次**仍未解决时，立即切至 `BLOCKED` 停止叠加补丁并汇报人类裁决。
