# 星屑（Stardust）Antigravity 专属开发配置

> 本文件**仅适用于星屑（Stardust）仓库**，记录项目级 Skill 启用策略、Windows 原生开发约定、Deepseek Co-Op 分流策略与专属防踩坑规则。  
> 全局 MCP（`github` / `context7`）、通用安全底线与跨项目模板，见个人全局文档 `~/antigravity-toolkit/antigravity-global-setup.md`。

---

## 1. 开发环境定稿：Windows 原生

**星屑全程留在 Windows 原生环境开发，不转 WSL**：
- 真机插线直接 `adb devices` 与 `installDebug`，免折腾 `usbipd-win` 转发。
- 避开 WSL 跨 `/mnt/` 访问海量 Gradle 小文件的 I/O 慢与换行/权限冲突。
- 仓库建议放在纯英文无空格本地盘路径（如 `D:\Projects\stardust`）。
- 平时在 PowerShell 或 Antigravity 终端直接 `git commit` 即可自动触发 `.githooks/pre-commit`（Git for Windows 自带 POSIX `sh.exe`）。

---

## 2. 本仓库启用资产清单

| 资产 | 存放路径 | 是否启用 | 说明 |
| :--- | :--- | :--- | :--- |
| **`UI/UX Pro Max`** | `.agents/skills/` | **必装**（Slice 1–6） | 支持 Jetpack Compose 与 Web 双端配色/排版/反模式 |
| **`mobile-design`** | `.agents/skills/mobile-design/` | **按需**（Slice 2–5） | 仅作触控热区与移动端交互 Markdown 指南（脚本不扫 Kotlin） |
| **`frontend-design`** | `.agents/skills/frontend-design/` | **Slice 6 再装** | 局域网桌面 Web 工作台反 AI 味打底 |
| **`Impeccable`** | `.agents/skills/` | **Slice 6 可选** | 局域网 Web 工作台最终评审与 slop 检测 |
| **调研类 Skill** | — | **默认不重复装** | 终版 `AGENTS.md §4.6` 已内置 Gate 0 调研纪律 |
| **Deepseek Co-Op** | 全局插件（`~/.gemini/config/plugins/deepseek-co-op`） | **已装（v0.2.0, MIT）** | 替代自定义 `ask-deepseek.py`；密钥存隔离目录 `~/.dsh-headless/.env` |

---

## 3. 按切片调用策略（Gate 0 – Slice 6）

| 切片阶段 | 优先调用的 MCP / Skill / 后端 | 星屑专属聚焦点 |
| :--- | :--- | :--- |
| **Gate 0 全景调研** | `github` + `context7` MCP | Ktor CIO vs NanoHTTPD、Room 邻接表 vs 闭包表、Compose Canvas 伪 3D 分层缓存、Android 14+ `TileService` BAL 限制 |
| **Slice 1（骨架 + Room）** | `context7` + Deepseek Co-Op | 仅查 Room / Compose 最新 API；复杂实现走 `dsh-*`，单测清单推演优先走 `lms-*`（`mode: "chat"`） |
| **Slice 2–3（3D 星空 + 交互）** | `UI/UX Pro Max` + `mobile-design` | 默认银白原星、可选分类星色、天球坐标刻度、暗红夜视模式、手机端分层收纳去 AI 味；后代计数禁放每帧绘制重算 |
| **Slice 4–5（磁贴 + 专注模式）** | `context7` + `mobile-design` | Android 14+ `PendingIntent` 后台启动限制、桌面快捷方式直达录入页、飞行模式检测与免打扰联动 |
| **Slice 6（局域网 Web 工作台）** | `frontend-design`（+ 可选 `Impeccable`） | 围绕 **6 位 PIN、24 小时会话信任、星树编辑、星座展平大纲** 做克制、无廉价渐变的桌面端界面 |
| **每个切片 Gate 2 验收** | Deepseek Co-Op（只读盲审） | 审查非敏感 `git diff`，配合 `.\gradlew.bat assembleDebug lintDebug testDebugUnitTest` 真实输出 |

---

## 4. 星屑专属 `.gitignore` 追加项

在通用基线之外，本仓库额外确保排除以下 Android 本机文件（**保留追踪** `app/schemas/`）：

```gitignore
local.properties
keystore.properties
google-services.json
.gradle/
app/build/
```

---

## 5. 星屑常用命令与 Deepseek Co-Op 派单口令

### 5.1 Windows 原生构建与验收
```powershell
.\gradlew.bat assembleDebug lintDebug testDebugUnitTest
# 连接真机后检查在线状态：
adb devices
```

### 5.2 Gate 2 跨模型盲审（云端 DSH 只读审查 `git diff`）
```text
切片已写完，暂不提交。请调用 Deepseek Co-Op（run_dsh_task，backend: "deepseek"，严禁修改任何文件、排除 local.properties/.env*/凭证文件）对当前非敏感 git diff 做独立盲审，重点核查：1) Room 移动节点是否在同一 @Transaction 内防环；2) 15 层深树是否会死循环或栈溢出；3) 删除母星是否严格走「优先上挂父星或升格根星」且无静默级联误删；4) 是否擅改 gradle/libs.versions.toml 或遗留空 catch/假数据/跳过测试。审查完成后与本地 .\gradlew.bat assembleDebug lintDebug testDebugUnitTest 实测输出一并汇报。
```

### 5.3 本地 LM Studio 隐私 / 单测推演（零写权限）
```text
请调用 Deepseek Co-Op（run_dsh_task 或异步 dispatch_dsh_task，backend: "lmstudio"，mode: "chat"），仅基于 StarRepository 的非敏感接口签名，生成针对移动防环、总后代节点数聚合、30 天旧碎片暗化与复燃状态切换的 JVM 单元测试用例清单。主 Agent 审阅后再决定写入测试文件。
```