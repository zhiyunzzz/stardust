# 星屑（Stardust）— Gate 0 开源调研与工程避坑笔记

> **说明（严格防编造）**：本环境未接入 GitHub API / 无法直接抓取仓库 `LICENSE`、`stargazers_count` 与最新提交时间。以下仅记录本次 `search_web` 实际返回的公开项目名称、官方技术文档结论与工程避坑点；未核实的 Star 数、SPDX 许可证与最近提交日期统一标注为 `待核实`，严禁凭记忆补全或直接照搬源码。

---

## 1. 调研主题总览

| 主题 | 调研状态 | 复用决策 | 关键结论 |
| :--- | :--- | :--- | :--- |
| 1. Compose Canvas 星图 / 思维导图与手势 | 已检索（仓库元数据待核实） | 仅借鉴思路，核心自研 | 用 `detectTransformGestures` 围绕手势 `centroid` 缩放，分层绘制与预计算树聚合，避免每帧重算 |
| 2. Room 自引用树结构与防环校验 | 官方 SQLite / AndroidX 文档已验证 | 自研（邻接表 + 事务防环） | 百至千级节点选 **邻接表 + `@Transaction` 迭代/带路径防环 SQL**，无需引入重型闭包表 |
| 3. 专注锁机（`startLockTask` / DND / 防烧屏） | 官方 Android 文档已验证 | 原生 API 自研 | 普通 App 无静默 Kiosk 权限；走用户级屏幕固定 + `ACCESS_NOTIFICATION_POLICY` 接管/恢复 + 降亮微移防 OLED 烧屏 |
| 4. 极速记录入口（`TileService` / 快捷方式 / IME） | 官方 Android 14/15 文档与社区 Issue 已验证 | 原生 API 自研 | API 34+ 必用 `PendingIntent` 版 `startActivityAndCollapse`；国行 ROM `requestPinShortcut` 需声明旧权限并带回调与设置引导 |
| 5. 内嵌 LAN HTTP 服务选型（Slice 7） | 官方 Ktor / Android 文档已验证 | **推荐引入 Ktor CIO** | NanoHTTPD 长期失修且阻塞线程模型老旧；Ktor CIO 原生协程非阻塞，配合 Foreground Service（处理 API 34 类型与 API 35 `dataSync` 6 小时超时） |

---

## 2. 主题 1：Jetpack Compose Canvas 星图 / 节点图与手势消冲突

### 检索命中候选仓库（仅列本次检索返回项）
| 仓库 | License | 活跃度 / Star | 借鉴点 |
| :--- | :--- | :--- | :--- |
| `bikebot/Compose-Canvas-Pan-Zoom` | 待核实 | 待核实 | 最小化 Compose Canvas 平移/缩放与可选元素交互参考 |
| `khnychenkoav/CanvasLauncher` | 待核实 | 待核实 | 无限 2D 画布平移缩放结构参考 |
| `panpf/zoomimage` | 待核实 | 待核实 | 复杂缩放边界与手势状态管理思路参考（不直接引入，避免依赖膨胀） |

### 工程避坑点
1. **围绕质心缩放（Focal Zoom）与变换顺序**：禁止只修改 `scale` 或以左上角为锚点缩放。正确公式：
   ```kotlin
   val afterPan = offset + pan
   val newOffset = afterPan + (centroid - afterPan) * (1f - newScale / scale)
   ```
   并将 `newScale` 钳制在合理区间（如 `0.4f..4.0f`）。
   - **变换顺序强约束**：对应屏幕投影 `screen = world * scale + offset`；在 Canvas `withTransform` 中必须先 `translate(offset.x, offset.y)` 再 `scale(scale, scale, pivot = Offset.Zero)`。若改用 `Modifier.graphicsLayer`，**必须显式设置 `transformOrigin = TransformOrigin(0f, 0f)`**，否则默认中心锚点会与质心公式冲突导致星图漂移。
2. **手势消冲突**：空白处拖动平移、双指捏合缩放、双击空白重置、单击选星、长按拖星摆位；应避免在同一 `pointerInput` 中无状态地混用互相抢事件的检测器，须通过显式手势状态机区分“空闲 / 选星长按拖拽 / 双指缩放 / 空白平移”。
3. **帧率与分配优化（150+ 星点）**：
   - 后代计数、星座重心、30 天暗化标记、连线拓扑必须在 Repository / ViewModel 层预先聚合为不可变渲染快照（`StarRenderSnapshot`），**严禁在 `Canvas` draw lambda 内遍历递归整棵树或创建大量 `Path` / `Brush` 对象**。
   - 光学星体多层光晕优先复用 `drawCircle`（或缓存径向渐变表），背景星尘层 90–130 颗微星只做纯点/微圆低开销绘制。
   - 系统关闭动画缩放（`ANIMATOR_DURATION_SCALE == 0`）或开启省电模式时降级为静态渲染，避免无意义重绘耗电。
4. **天球坐标刻度性能**：顶/左边缘物理 `1px`（`Dp.Hairline` / `with(LocalDensity.current) { 1f.toDp() }`）刻度尺按当前可视世界坐标边界动态裁剪，仅绘制视口内主/副刻度与等宽 `tnum` 标签，避免离屏绘制大量文字。

---

## 3. 主题 2：Room 自引用树结构、防环与总后代计数

### 方案对比：邻接表 vs 闭包表（Closure Table）
| 维度 | 邻接表（`parent_id` + `@Transaction`） | 闭包表（`star_ancestors` 双表） |
| :--- | :--- | :--- |
| 表结构复杂度 | **低**（单表自引用 FK + `INDEX(parent_id)`） | 高（需额外维护所有祖先-后代映射与深度） |
| 新增 / 改父星 / 删星上挂 | **极快、逻辑直观**（仅更新受影响行 `parent_id`） | 复杂（移动子树需批量删改重建大量闭包行） |
| 读取全量星树与后代计数（150–2,000 星） | **毫秒级**（内存邻接表 O(V+E) 一次拓扑聚合，或 SQLite `WITH RECURSIVE`） | 极快（直查免递归），但写入维护成本高 |
| 防环校验 | 事务内沿 `parent_id` 向上回溯（带 `visited` 集合保护，上限/防死循环）或递归 CTE `INSTR(path, ',' \|\| id \|\| ',') = 0` | 检查 `newParent` 是否在 `node` 的子树映射中 |
| 迁移与备份导出 | **极干净**（JSON 直接映射 `stars.parent_id`） | 需重建或额外同步导出闭包表，易漂移 |

**结论**：星屑定位为个人碎片灵感应用，典型规模 50–1,000 颗星，**邻接表 + 显式 `@Transaction` 迭代防环 + 内存分层快照聚合**是最稳健、最少 bug、最易备份恢复的方案。

### 关键工程坑点
1. **严格防环与 15 层+ 深树安全**：禁止用无深度/访问集保护的纯递归函数。向上回溯 `parent_id` 检查环路和向下遍历收集子树（用于删除总数、大纲展平、级联删除）一律采用**显式迭代栈/队列 + `visited: HashSet<String>`**，杜绝栈溢出和脏数据死循环。
2. **外键 `onDelete` 策略（严格锁死）**：`stars.parent_id` 外键**必须锁死为 `RESTRICT` 或 `NO_ACTION`，严禁使用 `ON DELETE CASCADE` 或 `ON DELETE SET_NULL`**（避免事务顺序失误时静默删光子树或静默断开父子关系）。所有删星操作必须由 Repository 显式事务执行：
   - 模式 A（仅删除此星）：先查询其直接子星，批量将其 `parent_id` 改为被删星的 `parent_id`（原为根星则为 `null`），再删除该星；
   - 模式 B（连同全部子星删除）：迭代收集全部后代 UUID，由底向上或在显式事务内安全批量删除。
3. **30 天暗化复燃不污染同步时间戳**：`last_interacted_at` 独立于 `updated_at` 与 `version`；仅“复燃”操作只更新 `last_interacted_at`，避免触发局域网 `409` 版本冲突。

---

## 4. 主题 3：专注锁机（`startLockTask` / DND / 防 OLED 烧屏）

### 工程避坑点
1. **非 Device Owner 的 `startLockTask()` 真相与触发时机**：
   - 未通过 MDM/ADB 授权为 Device Owner 时，`startLockTask()` 触发的是 **Android 系统级“屏幕固定（Screen Pinning）”**，系统会弹出确认提示，用户仍可通过系统固定手势（如上滑停顿或同时长按返回+多任务）退出。
   - **禁止伪造“绝对无法退出”或要求 Root**；在专注页 5s 长按逃生门文案中诚实提示用户亦可经由系统手势解除屏幕固定。
   - **触发时机强约束**：**严禁在打开飞行模式设置页前就调用 `startLockTask()`**；必须在用户从系统飞行模式设置页返回、且在启动前检查页显式点击「开始专注」后才触发锁定。
2. **飞行模式权限真相**：
   - 普通非系统 App **无权静默切换飞行模式**。只能读取 `Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0)`，未开启时跳转 `Settings.ACTION_AIRPLANE_MODE_SETTINGS` 并提供「仅开免打扰直接开始」降级选项。
3. **DND 免打扰接管与跨进程持久化恢复**：
   - 需在 Manifest 声明 `android.permission.ACCESS_NOTIFICATION_POLICY`。
   - 开启前检查 `NotificationManager.isNotificationPolicyAccessGranted`；未授权则跳转 `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`。
   - **必须将进入专注前的 `currentInterruptionFilter` 持久化到 `DataStore` / `SharedPreferences`**（而非仅存内存变量），防止专注期间 App 进程被系统回收或崩溃后设备永久卡死在免打扰态；在专注结束、5s 逃生门退出、及下次冷启动自愈检查时精准还原原过滤级别并清除快照，严禁硬编码恢复成 `ALL`。
4. **防 OLED 烧屏（Anti-Burn-in）**：
   - 专注页保持 `FLAG_KEEP_SCREEN_ON` 时，静态 `HH:mm` 时钟与极细进度线若长期不动存在烧屏风险。
   - 做法：① 无操作一段时间（如 30–60 秒）后柔和降低时钟与辅助线亮度（Alpha）；② 定时对时钟/微显元素施加极小像素偏移（`±2–4dp` 缓慢轨道微移 / Pixel Shifting）；③ 提供哑光黑红夜视模式（`#0A0404`）进一步降低蓝色子像素功耗。

---

## 5. 主题 4：极速记录入口（Edge-to-Edge / IME / `TileService` / 国产 ROM 快捷方式）

### 工程避坑点
1. **Android 14+（API 34+）`TileService` 后台启动限制**：
   - `startActivityAndCollapse(Intent)` 已在 API 34 废弃并可能抛异常/被 BAL 拦截。
   - **必须按 API 分支**：`API >= 34` 构造 `PendingIntent.getActivity(..., FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE)` 后调用 `startActivityAndCollapse(pendingIntent)`；锁屏态需判断 `isLocked` 并包裹 `unlockAndRun { ... }`。
2. **Android 15+（API 35+）Edge-to-Edge 与 IME 防闪烁/防双重 Padding**：
   - `targetSdk >= 35` 默认强制 Edge-to-Edge；`QuickCaptureActivity` 与 `MainActivity` 均须显式调用 `enableEdgeToEdge()`。
   - 避免在已应用 Scaffold `innerPadding` 的外层再无脑叠加 `imePadding()` 导致键盘上方出现多余导航栏留白；透明 `QuickCaptureActivity` 建议直接针对底部输入浮层应用 `navigationBarsPadding()` + `imePadding()` 的 `union`（或 `safeDrawingPadding()` + 独立 IME 处理）。
   - Manifest 配合 `android:windowSoftInputMode="adjustResize"` 与 `excludeFromRecents="true"`。
3. **国产 ROM `requestPinShortcut` 静默丢弃坑点**：
   - 小米（MIUI / HyperOS）、OPPO（ColorOS）、vivo（OriginOS）等系统桌面对 `requestPinShortcut()` 常依赖旧版权限检查与独立“桌面快捷方式”权限开关。
   - 必做 3 件事：① Manifest 显式声明 `<uses-permission android:name="com.android.launcher.permission.INSTALL_SHORTCUT" />`；② 传入带 `PendingIntent` 的 `intentSender` 回调感知提交结果；③ 在「固定秒记到桌面」按钮下方低调附注国行 ROM 需在系统应用权限管理中开启“桌面快捷方式”权限的提示（并提供跳转应用详情页入口）。

---

## 6. 主题 5：内嵌 LAN HTTP 服务选型（Ktor CIO vs NanoHTTPD，Slice 7）

| 评估维度 | **Ktor CIO（推荐）** | NanoHTTPD |
| :--- | :--- | :--- |
| 语言与并发模型 | 纯 Kotlin 原生协程非阻塞 I/O（`Coroutine-based IO`） | 老旧 Java，每连接一线程（Blocking I/O） |
| 维护状态与安全 | JetBrains 积极维护（**必须锁定 `>= 3.6.3`**，含 `KTOR-10240` 静态资源鉴权穿透修复及 CIO 死循环修复） | 长期缺乏官方维护，存在未修补安全与兼容性隐患 |
| 静态资源托管与路由 | 原生支持简洁 Routing、静态资源流式响应、JSON 编解码、Header/Cookie 会话鉴权、SSE/长轮询 | 需手写大量 URI/Header/Body 字符串解析与 `serve()` 分发 |
| APK 体积影响 | 较 NanoHTTPD 更大（引入 ktor-io / http / coroutines 等），开启 R8 `isMinifyEnabled = true` 与合理 `-keep` 规则后可控 | 极小（单文件/极简 jar） |
| R8 / ProGuard 风险 | 需维护 Ktor / `kotlinx.serialization` keep 规则并在 Release 包实测 | 极低 |
| Android 14/15 兼容性 | 良好，协程生命周期与 Service `onDestroy()` 协同清晰 | 阻塞 Socket 关闭与线程清理需格外小心 |

**选型结论**：**推荐在 Slice 7 引入 `Ktor CIO`（锁定 `>= 3.6.3`）**（Slice 1–6 **严禁提前引入**）。

### Android 14/15 Foreground Service 与 LAN 必踩坑点
1. **API 34+ 强制 `foregroundServiceType` 与启动异常捕获**：Manifest 与 `startForeground(id, notif, type)` 均需显式声明，局域网同步/编辑工作台适用 `dataSync`（需权限 `FOREGROUND_SERVICE_DATA_SYNC` 与 `POST_NOTIFICATIONS`）。调用 `startForegroundService()` 必须捕获 **`ForegroundServiceStartNotAllowedException`**（API 31+）并优雅降级提示用户回到前台重试。
2. **API 35 `dataSync` 6 小时超时红线**：Android 15 起 `dataSync` 类型在 24 小时内累计运行上限为 6 小时，超时后系统会回调 `Service.onTimeout(startId, fgsType)`，必须在数秒内 `stopSelf()`，否则触发 `RemoteServiceException` 崩溃。**必须实现 `onTimeout()` 优雅停服并通知 UI 更新状态**。
3. **端口顺延（`8765..8775`）与网卡筛选**：绑定 `0.0.0.0`（而非 `127.0.0.1`），默认尝试端口 `8765`，遇到端口占用（`BindException`）时在 **`8765..8775`** 范围内自动顺延并将实际端口回显至 UI；展示地址须枚举 `NetworkInterface`，仅保留启用中的非回环 IPv4 地址，并排除 `lo`、`tun*`、`tap*`、`rmnet*`、`ccmni*`、`p2p*` 等虚拟/蜂窝接口；无局域网 IP 时提示连接同一 Wi-Fi 或开启手机热点直连，并附路由器 AP 隔离（Client Isolation）排障说明。
4. **Wi-Fi Lock 适配与释放**：API 29+ 优先使用 **`WifiManager.WIFI_MODE_FULL_LOW_LATENCY`**（API 26–28 降级为 `WIFI_MODE_FULL_HIGH_PERF`），`onDestroy()` 中必须成对释放 `WifiLock` 并停止 Ktor engine。
5. **明文 HTTP 与安全防护基线**：
   - 纯局域网访问走 `http://<LAN-IP>:<port>`；App 作为服务端监听不依赖 `usesCleartextTraffic`。
   - **安全鉴权**：除 `/` 与静态入口资源外（避免触发 `KTOR-10240` 类静态路径穿透，静态路由与 API 路由须分离校验、禁止目录穿越 `..`），所有受保护 API 须校验 6 位随机 PIN 换取的 24h 会话 Cookie，属性强制仅设 **`HttpOnly; SameSite=Strict`**（**纯 `http://` 局域网严禁附加 `Secure` 属性**，否则浏览器会直接丢弃 Cookie 导致登录死循环）；
   - **防 DNS Rebinding 与 CSRF**：对写请求与鉴权接口执行 **`Host` / `Origin` 头白名单校验**（仅放行当前本机 LAN IP:`port` 与 `localhost`/`127.0.0.1`），并配合 `version` 乐观锁（`409 Conflict`）。

---

## 7. 待核实与推荐 GitHub 精准检索词

若需进一步核实开源参考项目的 Star 数、License 与近期 Issue，可使用以下检索词：
1. `jetpack compose canvas mindmap pan zoom gesture detectTransformGestures`
2. `android room recursive CTE cycle detection adjacency list kotlin`
3. `android startLockTask screen pinning ACCESS_NOTIFICATION_POLICY anti burn in`
4. `android TileService startActivityAndCollapse PendingIntent API 34 unlockAndRun`
5. `ktor server cio android foreground service dataSync onTimeout API 35`
6. `requestPinShortcut MIUI HyperOS ColorOS OriginOS INSTALL_SHORTCUT`

---

## 8. 依赖版本锁定快照（供 Gate 1 `libs.versions.toml` 参考）

以下版本结合本次检索与审查修订（**由于当前机器尚未安装 Gradle / JDK / Android SDK，实际拉取验证将在环境就绪后的 Slice 1 执行**）：
- **Android SDK Levels**：**`compileSdk = 37`**（注意：拉取 **Compose BOM `2026.12.00` / Compose `1.13.1`** 时需实测核对是否要求 **`compileSdk = 37.1`（`minorApiLevel = 1`）**）、`minSdk = 26`、`targetSdk = 35` 或 `36`（维持 Edge-to-Edge 与 API 34/35 行为适配）
- **Android Gradle Plugin (AGP)**：**`9.5.3`**（内置 Kotlin 支持，无需单独应用 `org.jetbrains.kotlin.android`；注意 AGP 9 内置 Kotlin 默认 KGP 版本警告，按需显式升级 **KGP `2.3.20+`**，并在 Slice 1 拉取时核对 **AGP `9.5.x` 内嵌 Kotlin 版本与 KSP `2.3.15` 的匹配关系**）
- **Gradle**：`9.6.0`（满足 AGP 9.5.3 要求，JDK `17+`）
- **KSP**：**`2.3.15`**（**严禁使用存在 issue #3286 回归缺陷的 `2.3.16`**）
- **Jetpack Compose BOM**：`2026.12.00`（官方 2026-12-02 稳定版）
- **AndroidX Room**：`2.8.5`
- **Ktor (CIO 引擎，仅 Slice 7 引入)**：**`>= 3.6.3`**（必含 `KTOR-10240` 静态资源鉴权穿透修复及 CIO 死循环修复）
