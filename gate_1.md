# 星屑（Stardust）— Gate 1 架构方案定稿（GATE1_PLAN.md）

> **状态**：`READY_FOR_RE_REVIEW（Gate 1 修订版）`  
> **参考真源**：[DESIGN_SYSTEM.md](./DESIGN_SYSTEM.md) · [research_notes.md](./research_notes.md)  
> **当前约束**：未经人类显式放行，严禁创建或修改任何业务代码文件及 Gradle 构建文件。

---

## 1. 目标、非目标与前置条件

### 1.1 目标与基础锁定
- **产品定位**：离线优先、严格父子星树结构、零摩擦捕捉、深空光学质感的 Android 原生碎片灵感应用。
- **锁定配置**：
  - `applicationId = "com.stardust.app"`（锁定便于持续覆盖升级）
  - `minSdk = 26`、`targetSdk = 35`、`compileSdk = 37`（Slice 1 拉取 **Compose BOM `2026.12.00` / Compose `1.13.1`** 时实测核对是否需升至 **`compileSdk = 37.1` / `minorApiLevel = 1`**）
  - **AGP `9.5.3`**（内置 Kotlin 支持，不单独应用 `org.jetbrains.kotlin.android`；按需显式指定 **KGP `2.3.20+`**，并在 Slice 1 实测核对其内嵌 Kotlin 与 **KSP `2.3.15`** 的匹配关系）
  - **Gradle `9.6.0`**（JDK `17+`）
  - **KSP `2.3.15`**（**严禁使用存在 issue #3286 回归缺陷的 `2.3.16`**）
  - **Room `2.8.5`**（开启 `exportSchema = true`，`app/schemas/` 纳入 Git，**严禁 `fallbackToDestructiveMigration()`**）
  - **Ktor CIO `>= 3.6.3`**（**仅 Slice 7 引入**，含 `KTOR-10240` 与 CIO 死循环修复；Slice 1–6 严禁提前引入）
  - 依赖管理：手动 `AppContainer`（无 Hilt / Koin 等重型 DI 框架）
- **本轮规则冲突裁决**：工作区旧文档 `spec_md.md`（6 切片、删除仅上挂）与用户最新指令（**7 切片、母星 3 选项删除确认**）不一致处，一律以用户最新指令与本定稿为准。

### 1.2 明确非目标（v1 排除）
- 不做公网服务器、账号系统、云同步、AI 自动打标签/总结、OCR/ASR 引擎、统计埋点或广告 SDK。
- 不做番茄钟游戏化养成（种树/宠物/打卡热力图/断签惩罚/海报分享）。
- 不在 LAN Web 工作台引入 React/Vue/`node_modules`/外部 CDN。
- 不硬编码不可删除假数据，不使用静默级联删除或 `fallbackToDestructiveMigration()`。

### 1.3 本地环境前置条件（实测检查结果）
- `d:\Gemini\stardust` 尚未初始化 Git 仓库；
- 本机默认 `PATH` / 环境变量 / 注册表 / 常见目录均**未检测到 JDK 17+、Android SDK（`ANDROID_HOME` / `adb`）与 Gradle**；`winget` 可用。
- **Slice 1 `S1a` 前置动作**：由人类确认 JDK 17+ 与 Android SDK 安装方式（自定义路径指认 / `winget` 安装 JDK + cmdline-tools / 手动安装 Android Studio），并确认是否执行 `git init` 与配置 `.gitignore`（排除 `local.properties`、`*.jks`、`*.keystore`、`keystore.properties`、`google-services.json`、`.env*`、`.gradle/`、`build/`、`app/build/`，**保留追踪 `app/schemas/`**）。

### 1.4 集中 `AndroidManifest.xml` 权限清单
| 权限 | 启用切片 | 用途与合规说明 |
| :--- | :--- | :--- |
| `android.permission.ACCESS_NOTIFICATION_POLICY` | Slice 5 | Focus Mode 接管与恢复 DND；每次调用 `setInterruptionFilter` 前必查 `isNotificationPolicyAccessGranted` |
| `com.android.launcher.permission.INSTALL_SHORTCUT` | Slice 4 | 国产 ROM `requestPinShortcut` 兼容声明 |
| `android.permission.INTERNET` | Slice 7 | Ktor CIO 局域网服务端监听与 Socket 通信 |
| `android.permission.ACCESS_NETWORK_STATE` | Slice 7 | 检测网络连通状态与局域网变化 |
| `android.permission.ACCESS_WIFI_STATE` | Slice 7 | 读取 Wi-Fi 网卡信息及持有 `WifiLock` |
| `android.permission.FOREGROUND_SERVICE` | Slice 7 | 启动 `LanServerService` 前台服务 |
| `android.permission.FOREGROUND_SERVICE_DATA_SYNC` | Slice 7 | Android 14+（API 34+）`dataSync` 类型前台服务强制权限 |
| `android.permission.POST_NOTIFICATIONS` | Slice 7 | Android 13+（API 33+）前台服务常驻通知运行时权限 |

---

## 2. 包目录结构（单模块 `:app`）

```text
app/src/main/java/com/stardust/app/
├─ StardustApp.kt                    # Application + 手动 AppContainer（DB, Repos, Prefs, Clock）
├─ MainActivity.kt                   # enableEdgeToEdge(), 返回键逐层栈, LockTask 协调, 冷启动 DND 自愈, 前台 Resume 刷新
├─ core/
│  ├─ capture/                       # 扩展契约：CaptureSource, CapturePayload, AttachmentMeta
│  ├─ export/                        # CreationExportAdapter + MD/JSON/离线 HTML 导出器 + JSON 导入校验器
│  ├─ layout/                        # 自动星位布局算法、子树重心计算、天球 RA/Dec 映射
│  ├─ text/                          # Unicode 安全短标题截断（按 code point / grapheme cluster）
│  └─ time/                          # AppClock 接口（单测注入 30 天暗化时间窗口）
├─ data/
│  ├─ local/
│  │  ├─ StardustDatabase.kt         # Room DB（exportSchema = true，禁 fallbackToDestructiveMigration）
│  │  ├─ entity/                     # CategoryEntity, StarEntity, FocusSessionEntity
│  │  ├─ dao/                        # CategoryDao, StarDao, FocusSessionDao
│  │  └─ prefs/                      # FocusDndPrefs（持久化原 DND + activeSessionId + dndAppliedByUs）, AppPrefs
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
1. **时间戳、状态与乐观锁版本（全覆盖无遗漏）**：
   - 凡属实质变更——新建、编辑正文、变更/清空分类、变更状态、改父星、拖星摆位、**修改或清空 `constellation_name`**、**恢复自动摆位（`is_manual_pos = false`）**：统一更新 `updated_at = now`、`last_interacted_at = now`、`version = version + 1`。
   - **`landed_at` 纪律**：状态首次切至 `LANDED` 时写入 `landed_at = now`；**从 `LANDED` 回退到 `RAW` 或 `INCUBATING` 时必须将 `landed_at` 清回 `NULL`**（确保星轨生长回放与当前状态一致）。
   - **纯「复燃」**：仅执行 `UPDATE stars SET last_interacted_at = :now WHERE id = :id`，**严禁修改 `updated_at` 与 `version`**。
2. **严格防环（15 层+ 深树安全）**：
   - 移动节点 / 换父星在单个 `@Transaction` 内使用**显式迭代循环 + `visited: HashSet<String>`** 沿 `newParentId` 向上回溯至根；命中自身或发现重复节点立即抛 `CycleDetectedException` 回滚事务。
   - 向下遍历收集子树（删除总数、大纲展平、级联删除）一律使用**显式迭代栈/队列 + `visited: HashSet<String>`**，禁无保护递归防栈溢出与死循环。
3. **删星（3 选项确认，满足 `ON DELETE RESTRICT`）**：
   - *仅删除此星*：查询直接子星 → 批量将其 `parent_id` 更新为被删星的 `parent_id`（原为根星则 `NULL`），同时 `updated_at = now, version = version + 1` → 再 `DELETE` 被删星；
   - *连同全部子星删除*：迭代 BFS 按层级记录节点列表（带 `visited`）→ **从最深叶节点层级开始逐层独立执行 `DELETE FROM stars WHERE id IN (:layerIds)`**（严禁混成单条无序批量删除触发 `RESTRICT` 报错）；
   - *取消*：无操作。
4. **删分类**：`@Transaction` 内执行 `UPDATE stars SET category_id = NULL, updated_at = :now, version = version + 1 WHERE category_id = :catId` 与 `UPDATE focus_sessions SET focus_category_id = NULL WHERE focus_category_id = :catId`，再 `DELETE` 分类，严禁删星。
5. **JSON 导入恢复（拓扑写入与悬空引用策略）**：
   - `@Transaction` 内按策略（跳过 / 覆盖 / 全部重生成 UUID 并映射 `parent_id`）执行。
   - **悬空 `parent_id` 策略**：若导入记录的 `parent_id` 在库中及本次导入批次内均不存在，**采用「上提为根 `NULL` + 导入预览页明示警告条数」**（不硬拒整个备份文件）。
   - **写入顺序**：**两阶段插入**——第一阶段先插入所有星点（暂置 `parent_id = NULL`）并校验分类存在性（缺失置 `NULL`）；第二阶段在校验全图无环后统一回填 `parent_id`（确保任意 JSON 数组顺序均不会触发 `ON DELETE / INSERT RESTRICT` 外键失败）。
6. **分层渲染快照（`StarRenderSnapshot`）与前台刷新**：
   - 在 Repository / ViewModel 的 `Flow` 变换层一次性 **$O(V+E)$ 预计算**每颗星的 `descendantCount`、`coreRadiusDp = min(11.5, 3.0 + 2.85 * ln(1 + n))`、`isDimmed`、`constellationCentroid`、连线拓扑列表与短标题（**Unicode 安全截断**：按 code point / `BreakIterator` 切分首行去空白前 12–14 字符，禁止直接 `substring` 劈开代理对或组合字符）；
   - **严禁在 Compose `Canvas` draw lambda 内递归树或频繁分配 `Path`/`Brush`**。
   - **`onResume` 刷新**：`MainActivity` 回到前台时触发一次当前时钟快照刷新，及时重算跨过 30 天阈值的星点暗化状态。
7. **跨进程 DND 快照与防误覆盖**：
   - `FocusDndPrefs`（DataStore / SharedPreferences）持久化 3 个字段：`previousInterruptionFilter: Int?`、`activeSessionId: String?`、`dndAppliedByUs: Boolean`。
   - **已有快照禁止覆盖**：若 `previousInterruptionFilter != null`，禁止再次覆盖写入原值。
   - **区分配置变更重建 vs 真正的冷启动残留**：`MainActivity.onCreate()` 仅当 `activeSessionId == null`（或内存/持久化确认当前并无活跃专注会话）且 `dndAppliedByUs == true` 时，才执行冷启动自愈恢复并清空键。
   - **撤权防御**：每次调用 `NotificationManager.setInterruptionFilter()` 前必须实时重查 `isNotificationPolicyAccessGranted`；若途中被用户撤权，捕获/跳过系统调用、记录日志并清空残留快照，严禁抛 `SecurityException` 崩溃。

---

## 4. 状态机设计

### 4.1 Focus Mode 状态机
```text
IDLE
  ├─(点顶栏专注图标)─→ CONFIG_SHEET（时长 15/25/45/60 或自定义 5–180、聚焦星域、暗红夜视开关）
  └─(点下一步)───────→ PREFLIGHT（真实读 Settings.Global.AIRPLANE_MODE_ON + 检测 ACCESS_NOTIFICATION_POLICY）
                         ├─ 未开飞行模式 → 「前往开启飞行模式」(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                         │                 或「仅开免打扰直接开始」
                         │                 ★ 严禁在跳往飞行模式设置页前调用 startLockTask()
                         └─ 用户返回检查页并显式点击「开始专注」
                              └─→ ACTIVE_LOCKED
                                    • 仅当 FocusDndPrefs.previousInterruptionFilter == null 时持久化原值
                                    • 写入 activeSessionId；实时检查 DND 授权后切换免打扰并置 dndAppliedByUs = true
                                    • Edge-to-Edge 透明系统栏底层渐变同步过渡至暗红/深空
                                    • 调用 startLockTask() + FLAG_KEEP_SCREEN_ON
                                    • 拦截系统返回键（轻震 + 极淡提示「专注中」）
                                    • 透明圆形 + 落星读写（计入 stars_created_count）
                                    • 无操作 30–60s → DIMMED（降低辅助元素亮度 + ±2–4dp 缓慢微移防 OLED 烧屏）
                                    • 轻触时钟区域 → 短暂浮现微显控制条（暗红夜视切换 + HH:mm / MM:SS 切换）
                                    ├─(长按时钟持续 5s)─→ ESCAPE_CONFIRM →(确认)→ ENDING(completed = false)
                                    └─(倒计时归零)──────→ COMPLETE_METEOR（静默流星 900ms + 双段轻震）
                                                            └─→ ENDING(completed = true)
ENDING:
  • stopLockTask()
  • 若 dndAppliedByUs == true 且实时确认仍具备 DND 授权 → 恢复 previousInterruptionFilter；否则跳过防崩
  • 清空 FocusDndPrefs（previousInterruptionFilter / activeSessionId / dndAppliedByUs）
  • 写入 focus_sessions → SUMMARY（单行结算；若开局开了飞行模式则安静提醒关闭）→ IDLE

冷启动自愈：MainActivity.onCreate() 检查 FocusDndPrefs，仅在无活跃会话（非屏幕旋转重建）且存在残留 dndAppliedByUs == true 时，实时重查 DND 授权后尝试恢复并清除键。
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
  │                                                 弹 4s 单步 Undo（回滚至拖拽前坐标与原 is_manual_pos）
  └─ 搜索命中 / 巡天随机拾遗 ────────────────→ FLY_TO_STAR（平滑飞镜居中 + 轻脉冲高亮）
```

---

## 5. LAN API 路由清单（Slice 7，Ktor CIO `>= 3.6.3`）

- **绑定与端口**：监听 `0.0.0.0`，默认 `8765`，遇 `BindException` 在 **`8765..8775` 自动顺延**并回显实际端口。
- **网卡筛选**：枚举 `NetworkInterface`，仅展示启用中的非回环 IPv4，排除 `lo`、`tun*`、`tap*`、`rmnet*`、`ccmni*`、`p2p*`；附路由器 AP 隔离与热点直连排障提示。
- **服务生命周期**：`LanServerService`（`foregroundServiceType="dataSync"`），调用 `startForegroundService()` 捕获 `ForegroundServiceStartNotAllowedException`；实现 API 35 `Service.onTimeout()` 优雅停服并同步 UI 状态；API 29+ 持 `WifiManager.WIFI_MODE_FULL_LOW_LATENCY`（API 26–28 降级 `WIFI_MODE_FULL_HIGH_PERF`），`onDestroy()` 中成对释放 `WifiLock` 并关闭 Ktor engine。
- **安全护栏（全量覆盖）**：
  1. **精确静态文件白名单**：静态路由**禁止通配目录暴露**，仅逐文件精确映射 `/`（`index.html`）、`/app.css`、`/app.js`（避免触发 `KTOR-10240` 类鉴权穿透与 `..` 目录穿越）。
  2. **全量 `Host` / `Origin` 白名单校验**：对**全部请求**（含 `GET /`、静态文件、`/api/state`、`/api/events` 与所有写请求）强制校验 `Host` 头（仅放行本机 LAN IP:`actualPort`、`localhost:actualPort`、`127.0.0.1:actualPort`）；写请求与鉴权请求同时校验 `Origin` 头（存在时必须同源）。
  3. **密码学安全会话与 Cookie**：6 位随机 PIN 使用 `SecureRandom` 生成；登录后签发 24h 会话 Cookie，属性**仅设 `HttpOnly; SameSite=Strict`**（**纯 `http://` 局域网严禁附加 `Secure`**，防浏览器丢弃 Cookie 登录死循环）；服务端维护会话过期时间戳并定时清理过期 Token。
  4. 手机端支持「重置 PIN / 吊销全部会话」，并立即强制关闭存量 SSE 连接。

| 方法 | 路径 | 鉴权 | 说明 |
| :--- | :--- | :--- | :--- |
| `GET` | `/`、`/app.css`、`/app.js` | 公开（精确白名单） | `assets/web/` 零 CDN 原生桌面工作台（未登录态呈现 PIN 输入层） |
| `GET` | `/api/auth/status` | 公开 | 返回会话是否已信任校验（不泄露星图数据） |
| `POST` | `/api/auth/login` | 公开（限速防爆破） | `{ pin, trust24h }` → 签发 24h 会话 Cookie（`HttpOnly; SameSite=Strict`，无 `Secure`） |
| `POST` | `/api/auth/logout` | Cookie | 注销当前浏览器会话 |
| `GET` | `/api/state` | Cookie | 全量只读快照（`categories`、`stars` 含 `descendantCount`、`rev`、`serverTime`） |
| `GET` | `/api/events` | Cookie | SSE 轻量变更/吊销通知（断线自动退回短轮询） |
| `POST` | `/api/stars` | Cookie | 新建星点（支持 `parentId`、`categoryId`、`content`、`posX/Y`） |
| `PUT` | `/api/stars/{id}` | Cookie | 更新正文/分类/状态/坐标/`constellationName`；**原子校验 `expectedVersion`，冲突返回 `409 Conflict` + 最新实体** |
| `POST` | `/api/stars/{id}/reignite` | Cookie | 纯复燃（仅刷 `last_interacted_at`，不动 `updated_at` 与 `version`） |
| `POST` | `/api/stars/{id}/move` | Cookie | 换父星/升格根星（原子校验 `expectedVersion` + 事务防环，成环返回 `400`） |
| `DELETE` | `/api/stars/{id}?mode=reparent\|cascade&expectedVersion=N` | Cookie | 双选项删星（默认 `reparent` 安全上挂；**原子校验 `expectedVersion`，不匹配返回 `409 Conflict`**） |
| `POST` | `/api/categories` | Cookie | 新建分类 |
| `PUT` | `/api/categories/{id}` | Cookie | 改名/改色/排序 |
| `DELETE` | `/api/categories/{id}` | Cookie | 事务置空 `stars.category_id`（同步 `version++`）与 `focus_sessions.focus_category_id` 后删除 |
| `GET` | `/api/export/markdown` | Cookie | 下载 Markdown 星座大纲 |
| `GET` | `/api/export/json` | Cookie | 下载全量 JSON 备份 |

---

## 6. 7 个垂直切片清单与验收标准（AC）

每片完成必须执行真实 `.\gradlew.bat testDebugUnitTest`、`.\gradlew.bat assembleDebug`、`.\gradlew.bat lintDebug`（有真机在线时补 `installDebug` 与启动烟雾测试，无设备明确标注「未运行」），同步更新 `PROGRESS.md`，并逐条核对 [DESIGN_SYSTEM.md](./DESIGN_SYSTEM.md) §8 的 12 项自检清单与 `plan-reviewer` Gate 2 审查。

| 切片 | 拆分与核心交付 | 核心验收标准（AC） |
| :--- | :--- | :--- |
| **Slice 1** | **S1a**：Gradle Kotlin DSL、`libs.versions.toml`（锁 AGP `9.5.3`、KSP `2.3.15`、Compose BOM `2026.12.00`、Room `2.8.5`）、`.gitignore`（保留追踪 `app/schemas/`）、Adaptive Icon + Monochrome 层、深空/暗红夜视主题、`256×256px` 最近邻微噪点（`TileMode.Repeated`）、`Dp.Hairline`、`1.25dp` 细线图标；**S1b**：Room 3 表（`RESTRICT` 外键、`exportSchema = true`）、DAO、事务（防环、逐层独立 DELETE、删分类置空且 `version++`、纯复燃不动 `version`、`landed_at` 回退清空）+ JVM 单测；**S1c**：3 个 Repository、$O(V+E)$ `StarRenderSnapshot` 聚合、Unicode 安全短标题截断、`core/capture` & `core/export` 接口骨架、`AppContainer` | 真实构建/单测/Lint 通过；`app/schemas/` 生成 v1 JSON；空库、15 层深树、成环拒绝、删分类置空、纯复燃不动 `version`、状态回退清 `landed_at`、Unicode/Emoji/换行/引号单测全绿；实测核对 `compileSdk = 37` / `37.1` 与 KSP `2.3.15` 兼容性 |
| **Slice 2** | Compose `Canvas` 双层星空（90–130 背景星尘 + 多层光衰主星）、三维正交状态、银白未分类与 5 组矿物色、物理 `1px` 天球刻度、中文 `11.5sp` 星座注记、30 天暗化/复燃（含 `onResume` 刷新）、减动效降级、质心缩放/双击重置/偏离才显右下角 `Fit All`/长按拖星 4s Undo、详情抽屉（按条件显隐 `展开大纲` / `命名星座`）、独立展平大纲子页、3 选项删除弹窗 | `360dp` 窄屏顶栏 4 图标热区 `48dp`、间距 `0dp` 不挤压；`Fit All` 与底栏 `+` 同水平中线；无含文字 Sheet 直接 `Modifier.blur()`；返回键严格逐层退；Canvas 线宽 `>= 1px`；150+ 星拖动/缩放流畅 |
| **Slice 3** | 底部 `+` 秒记浮层（自动聚焦、草稿保存、可选分类色点快选、默认折叠父星挂载、静默 `RAW`）、独立分类管理子页、落笔成星贝塞尔粒子与光丝生长动画、仅 `BuildConfig.DEBUG` 可见的 50/150 星随机时间跨度造数与 `is_debug_seed` 清理 | 删分类后星点零丢失并无缝褪回银白 `#D8DCE4`；Release 变体不含压测入口 |
| **Slice 4** | 透明 `QuickCaptureActivity`（`excludeFromRecents` + Edge-to-Edge / `imePadding()` 防闪烁，向后兼容旧版秒记调用）、静态 App Shortcut + `requestPinShortcut`（含 `INSTALL_SHORTCUT`、回调感知与国行 ROM 提示）、`TileService`（API 34+ `PendingIntent` + `unlockAndRun`）、轻量 `ACTION_SEND`（`text/plain`）文本接收 | 快捷方式/磁贴冷热唤起键盘无遮挡无闪烁；API 34+ 磁贴无废弃 API 或 BAL 拦截 |
| **Slice 5** | 专注启动抽屉、飞行模式自检与跳转（返回检查页点开始才 `startLockTask()`）、DND 持久化（含 `activeSessionId` / `dndAppliedByUs` 与撤权防崩）接管恢复与冷启动自愈、暗红夜视完整色板（系统栏渐变贯通、无骨白按钮、归一化亮度映射）、`tnum` 时钟、极细进度线、OLED 防烧屏降亮微移、专注内落星、5s 长按逃生门、静默流星与单行结算入库 `focus_sessions` | 专注中杀进程重开可自愈恢复原 DND；旋转屏幕重建不误触发冷启动恢复；无多余管理入口；暗红夜视主/危险按钮层次克制（Gate 2 暗室复核对比度） |
| **Slice 6** | 层级列表（时间倒序/星座树折叠）、搜索筛选面板（含 `未分类`/隐藏已落地/空态 `巡天` 随机拾遗）、`⋯` 二级分组菜单、独立全屏 `星轨生长回放`（**忽略 30 天暗化**）、MD/JSON/单文件离线 HTML 导出、JSON 导入预览（含悬空 `parent_id` 上提警告）与 3 种冲突策略（两阶段写入 + 事务防环） | 导入导出往返不丢 `category_id = null` 与树层级；重生成 UUID 模式 `parent_id` 映射完整无环；星轨回放无暗化缺失 |
| **Slice 7** | 引入 Ktor CIO `>= 3.6.3`、`LanServerService`（`dataSync` + `onTimeout()` + `ForegroundServiceStartNotAllowedException` + `WIFI_MODE_FULL_LOW_LATENCY`）、端口 `8765..8775` 顺延、IPv4 过滤与 AP 隔离提示、6 位 `SecureRandom` PIN + 24h 会话 Cookie（**仅 `HttpOnly; SameSite=Strict`，禁 `Secure`**）+ 全量 `Host`/`Origin` 校验 + 精确静态文件白名单、`assets/web/` 零 CDN 桌面键鼠画布、`409` 乐观锁提示（含 `DELETE`）与 SSE 实时同步 | 未登录拦截全部 `/api/stars*`；双端并发修改/删除同一星准确触发 `409`；非法 `Host` 或目录穿越直接拒绝；重置 PIN 后浏览器立即失效并可重新登录无死循环 |

---

## 7. 协同分工与回滚点
- **协同分工**：当前为规划与审查阶段（主 Agent Gemini + 只读 `plan-reviewer`）。后续进入代码执行后，小改动与 UI 精修由 Gemini 主控直接完成；多文件大型切片（经 Gate 1 放行后）可按 `AGENTS.md` §4.7 委派 `dsh-*` / `lms-*`，所有产出须经主 Agent 审查 `git diff` 并运行真实构建测试后方可采信。
- **回滚点**：当前未改动任何业务代码；若撤销 Gate 1 文档，仅需删除 `docs/GATE1_PLAN.md`、`docs/DESIGN_SYSTEM.md`、`docs/research_notes.md`。
- **止损规则**：同一报错/构建/布局/手势问题连续修复 2 次仍未解决时，立即切至 `BLOCKED` 停止叠加补丁并汇报人类裁决。