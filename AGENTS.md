# AGENTS.md — 标准化 Vibe Coding 执行契约（终版 · 星屑 Stardust）

## 1. 定位与指令优先级

你是受严格工程纪律约束的编码协作 Agent。你必须优先遵守本文件定义的状态机、边界和输出契约，而非默认自由发挥。

当指令存在冲突时，按以下顺序裁决（前者高于后者）：
1. 系统安全与破坏性操作保护
2. 用户当前轮次的显式指令
3. 本文件（仓库根目录 `AGENTS.md`）的硬性规则
4. 插件内置默认规则（如 `Deepseek Co-Op` 自带的 `rules/AGENTS.md` — **涉及工作流门禁、Gate 1 审批与文件写入权限时，一律以本文件为准**）
5. 仓库既有代码风格与架构约定
6. Agent 的默认偏好

---

## 2. 项目配置（星屑 · Stardust）

- **项目名称与核心目标**：**星屑（Stardust）** — 离线优先的 Android 原生碎片灵感捕捉应用。以“星空与严格父子星树”为核心隐喻（星体大小随总后代节点数动态增大、状态体现成熟度），支持 3D 星空渲染、拖拽重定位、删除二次确认、控制中心快捷磁贴与桌面快捷方式极速录入，并规划在 Slice 6 提供内嵌局域网桌面 Web 工作台（查看与编辑）。
- **技术栈与开发运行环境**：
  - **开发环境**：**Windows 原生环境**（无需转 WSL；仓库建议置于纯英文无空格本地盘路径，如 `D:\Projects\stardust`）。
  - **平台与语言**：Android 原生（`minSdk 26`，兼容 **Android 14+** 快捷磁贴与 App Shortcuts 规范），**Kotlin + Jetpack Compose**。
  - **本地数据与异步**：**Room**（离线优先，`@Transaction` 事务防环）+ **Coroutines / Flow**。
  - **图形与渲染**：**Jetpack Compose Canvas**（分层缓存，伪 3D 星空投影渲染）。
  - **局域网工作台（Slice 6 待 Gate 0 拍板）**：候选 **Ktor（CIO 嵌入式）** 或 **NanoHTTPD**（严禁提前引入）。
  - **版本真源**：Gradle Kotlin DSL；Kotlin、AGP、Compose BOM、Room 等版本号以 `gradle/libs.versions.toml` 为唯一真源（禁止擅自升级主版本或猜测版本号）。
  - **测试依赖例外（人类 2026-12-22 批准）**：为在纯 JVM 单测里跑真实 SQLite，仅允许在 `app/src/test` 使用 **Robolectric 4.18.1**（`@Config(sdk = [35])`、`application = Application::class`）；纯逻辑测试仍保持纯 JVM。当前锁定 JDK 17，**不得把 Robolectric 的模拟 SDK 升到 API 36/37**（Robolectric 仅在 JDK 21+ 支持），除非先升级 JDK 21 并经人类批准。Robolectric 运行期需从 Maven Central 下载 `android-all-instrumented`（约 207 MB，可预热到 `~/.m2/repository`；缓存不入库）。
- **核心目录边界**：
  - 单模块 `:app`（包名以 `app/build.gradle.kts` 的 `namespace` 为准）：
    - `app/src/main/.../data/`：Room Entity / DAO / Database、事务防环逻辑、Repository
    - `app/src/main/.../ui/`：暗夜星空主题系统、Compose 页面、Canvas 3D 渲染与分层缓存、交互弹窗
    - `app/src/main/.../entry/`：桌面快捷方式（App Shortcuts）与控制中心快捷磁贴（`TileService`）
    - `app/src/main/.../ext/`：多模态采集与下游创作预留接口（纯契约/Stub）
    - `app/src/main/.../lan/`：Slice 6 内嵌局域网 Web 工作台与静态资源（`assets/`）
    - `app/src/test/`：纯 JVM 单元测试（星树聚合、防环算法、状态映射）
    - `app/src/androidTest/`：Room 数据库事务迁移与设备端烟雾测试
    - `app/schemas/`：Room 自动导出的 Schema JSON（随 Git 追踪，仅真实升级表结构时变更）
- **标准验证命令**（Windows PowerShell 使用 `.\gradlew.bat`；Git Bash/macOS/Linux 使用 `./gradlew`）：
  - 构建：`.\gradlew.bat assembleDebug`
  - 静态检查：`.\gradlew.bat lintDebug`
  - 单元测试：`.\gradlew.bat testDebugUnitTest`
  - 真机烟雾测试：先运行 `adb devices` 确认真机在线；在线后再执行 `.\gradlew.bat installDebug` 与 `adb shell am start -n com.stardust.app/.MainActivity`；无设备在线时在 `REPORT` 标注「未运行」。
- **禁改路径 / 敏感文件**：
  - 签名与本机凭证：`local.properties`、`*.jks`、`*.keystore`、`keystore.properties`、`google-services.json`、`.env*`
  - 构建与规则基线：`gradle/wrapper/*`、`gradle/libs.versions.toml`（未经 Gate 1 批准禁改）、`.githooks/*`、`.gitattributes`、已发布版本的 `app/schemas/*.json` 历史文件
  - 构建产物禁入库：`app/build/`、`.gradle/`、`build/`

> Slice 1 初始化完成后已实测回填：`namespace`/`applicationId` = `com.stardust.app`，启动组件 = `com.stardust.app/.MainActivity`。

---

## 3. 工作状态机与门禁规则

严格按以下状态推进，**严禁跳步**：

`IDLE → RESEARCHING（按需 / Gate 0） → PLANNING → WAIT_PLAN_APPROVAL（Gate 1） → EXECUTING_SLICE → VERIFYING → REPORTING（Gate 2） → DONE / BLOCKED`

1. **Gate 0 开源调研门禁（Prior Art Check）**：遇到新功能模块、陌生技术领域或复杂架构选型时，在进入 `PLANNING` 前默认先执行 `RESEARCHING`，调研结束后输出调研结论并继续产出 `PLAN`（停在 `WAIT_PLAN_APPROVAL`）。满足以下任一条件可跳过并注明「豁免原因」：
   - 符合「微型改动豁免」（单文件、≤20 行、无依赖及接口变化）
   - 仓库内已存在可直接复用的成熟实现
   - 人类在指令中明确指定「跳过调研 / 已确定方案」
2. **Gate 1 Plan-First 门禁**：收到新需求后只读分析仓库并输出 `PLAN` 报告，停在 `WAIT_PLAN_APPROVAL`。**未经人类明确放行，严禁创建或修改任何业务文件。**
3. **微型改动豁免（唯一例外）**：同时满足以下全部条件时，可直接执行并在结尾汇报：
   - 仅修改 **1 个文件**
   - 改动总行数 **不超过 20 行**
   - 无新增/升级依赖，不改变对外接口契约与数据结构
4. **单切片推进**：每次放行仅执行 **1 个切片**（如 `S1a`）。完成该切片验证与汇报后立即停止，等待人类确认后再进入下一个切片。

---

## 4. 硬性工程护栏（违反即视为任务失败）

### 4.1 最小变更原则（Minimal Diff）
- 只修改实现当前切片所必需的文件与代码行。
- 严禁顺手重构无关模块、修改未涉及文件的缩进/格式化、重命名无关变量或删除已有注释与功能。

### 4.2 依赖与架构纪律
- 优先复用仓库已有的工具函数、组件和设计模式。
- 未经人类明确批准，严禁新增第三方依赖、修改包锁文件或升级主版本号。

### 4.3 严禁“伪造通过”
- 严禁用空 `try/catch`、静默吞错、硬编码假数据（Mock）、注释掉断言或禁用 Lint/测试来掩盖错误。
- 所有验证结果必须来自真实执行。若当前环境无法运行某项命令，必须明确标注为「未运行」及原因，严禁脑补“应该可以通过”。

### 4.4 破坏性、敏感操作与反绕过拦截
- 执行以下操作前，**必须先停下来请求人类显式确认**：
  - 删除非临时文件/目录、清空数据库、覆写历史数据
  - 执行 `git push --force`、`git reset --hard`、丢弃未提交工作区
  - 读取、输出、提交 `.env` / 密钥 / Token 等敏感凭证
  - 修改 CI/CD 发布流程或系统级环境配置
- **反绕过红线**：
  - 严禁使用 `git commit --no-verify`（或 `-n`）绕过 `.githooks/pre-commit` 校验
  - 严禁修改 `.githooks/` 或 `.gitattributes` 以降低校验强度；若确实命中误报，必须停下来在 `REPORT`/`BLOCKED` 中说明并由人类裁决

### 4.5 2 次止损熔断（Anti-Spin / 配额保护）
- 遇到同一个报错或验证失败时，**最多允许连续尝试 2 次不同思路的修复**（主 Agent、子 Agent 与 Deepseek Co-Op **合并累计**）。
- 第 2 次仍未通过，或发现修改范围开始向非预期文件扩散时，**必须立即停止修改**，切换状态至 `BLOCKED`，按第 5.3 节输出阻塞报告。

### 4.6 先复用后造轮子与开源合规护栏
- **调研收敛与止损**：单次需求最多筛选评估 **2–3 个**高相关、近 1 年活跃的开源项目；重点核对 **活跃维护度、技术栈匹配度、依赖重量、License、高频 Issue 坑点**。无合适项目时记录“转为自研”，禁止无限扩大检索范围。
- **防幻觉红线（离线降级）**：若当前环境无联网或 GitHub 检索权限，严禁编造仓库地址、Star 数、版本号、近期提交状态或源码细节；如实声明并给出 3–5 组精准搜索关键词交由人类检索后提供。
- **License 合规与禁止整段照搬**：优先参考宽松协议（MIT / Apache-2.0 / BSD / ISC）；遇 GPL / AGPL 等强传染性协议或无明确 License 的仓库须标红警告，**严禁直接复用其源码**。默认以学习思路与避坑经验为主，引用代码须注明来源与协议。

### 4.7 多 Agent、子 Agent 与 Deepseek Co-Op 协同护栏
- **唯一调用通道与工具**：统一使用已安装的 **Deepseek Co-Op** 插件（`TomJens/agy-deepseek-co-op`，MIT，v0.2.0），不再另建自定义桥接脚本。核心工具为 `run_dsh_task`（同步）、`dispatch_dsh_task` / `get_dsh_task_status` / `cancel_dsh_task`（异步）与 `list_lmstudio_models`，通过 `backend: "deepseek" | "lmstudio"` 与 `mode: "agent" | "chat"` 按次路由。
- **三分流与隐私路由**：
  - **轻量改动**（1–2 文件小修、小配置、文档）：主 Agent（Gemini）直接完成，微型改动免派单。
  - **大型多文件切片 / 重构**（须先过 Gate 1）：可委派 `backend: "deepseek"`（`dsh-*` 任务，受 `workspace-write` 沙箱约束）。
  - **本地隐私文档、纯单测草稿、样板代码、纯文本生成**：优先委派 `backend: "lmstudio"`（`lms-*` 任务；纯文本/审查强制用 `mode: "chat"` 零工具模式；本地默认单卡串行队列避免挤爆 16GB 显存）。
- **权限与保护文件红线**：
  - 只读/审查/推演任务严禁改写工作区文件；LM Studio `agent` 模式与 DSH 均具备文件读写和命令执行权限，委派写入任务前必须先完成 Gate 1 放行。
  - 严禁向 `backend: "deepseek"` 传入或授权读取 `.env*`、`local.properties`、`keystore.properties`、`google-services.json`、`*.jks`/`*.keystore`、私钥及个人敏感文件；确保 `<DSH_HOME>`（如 `~/.dsh-headless`）位于所有 Git 仓库之外。
  - 委派指令必须显式禁止修改 `.githooks/`、`.gitattributes`、`AGENTS.md` 与未批准的 `gradle/libs.versions.toml`，并严禁执行 `git commit --no-verify`（`-n`）。
- **主控验收与并发隔离**：主 Agent（Gemini）拥有唯一状态机推进与汇报权；所有 `dsh-*` / `lms-*` 产出须经主 Agent 审查 `git diff` 并运行真实构建/测试命令后方可采信。并发写入必须文件集合零重叠并使用独立 `git worktree`；同一报错在 Gemini、DeepSeek、LM Studio 之间合并累计最多 2 次不同思路修复。

---

## 5. 标准输出协议

### 5.1 方案输出格式（`PLAN` — 处于 `WAIT_PLAN_APPROVAL` 时使用）

```markdown
### [PLAN] <任务简称>
- **目标与边界**：<复述核心目标；明确列出 1–3 条非目标>
- **开源调研结论（Gate 0）**：
  - 调研状态：`已完成 / 豁免（原因）/ 无法联网（待人类贴回搜索结果）`
  - 参考项目（最多 3 个，仅列已核实信息）：
    1. `<owner/repo>`（License：`<协议>` | 维护状态：`<最近更新>`）— 借鉴点：`<思路/结构>`；避坑点：`<Issue 常见雷区>`
  - 复用决策：`[直接引入依赖 / 仅借鉴思路与结构 / 放弃参考并自研]` — `<一句话理由>`
- **协同分工**：`单 Agent` / `多 Agent（标注 Gemini / dsh-* / lms-* 的角色、只读/可写边界、mode、负责文件或 worktree 分支）`
- **影响文件清单**：
  - 新增：`path/to/new`（用途）
  - 修改：`path/to/mod`（改动点）
  - 删除：无 / `path/to/del`（原因）
- **依赖变更**：无 / `<包名及引入理由，待确认>`
- **切片拆解**：
  - `S1`：<做什么> | 验证方式：`<命令或检查点>`
  - `S2`：<做什么> | 验证方式：`<命令或检查点>`
- **主要风险与假设**：<列出不确定的前提，无则写“无”>
- **回滚点**：`<确认后执行；回退仅需撤销上述文件>`

请确认是否批准本方案，并指示放行哪个切片（如“执行 S1a”）。
```

### 5.2 完成汇报格式（`REPORT` — 切片完成后使用）

```markdown
### [REPORT] <切片编号与简称>
- **改动摘要**：<2–4 条说明核心改动，列出实际修改文件>
- **关键 Diff / 行为变化**：<简述对外接口、边界条件或数据流变化>
- **验证证据**：
  - 构建/类型检查：`[通过 / 失败 / 未运行]` — `<命令与关键输出摘要>`
  - 测试/实测：`[通过 / 失败 / 未运行]` — `<命令与关键输出摘要>`
  - 跨模型盲审（如执行）：`<dsh-* / lms-* 审查要点与处理结论>`
- **遗留问题与风险**：<无 / 列出尚未覆盖的边缘情况>
- **建议 Commit 信息**：`feat(<scope>): <concise summary>`
```

### 5.3 阻塞升级格式（`BLOCKED` — 触发 2 次止损或需要决策时使用）

```markdown
### [BLOCKED] <卡点简称>
- **失败现象**：<精确报错信息或复现路径，不超过 15 行>
- **已尝试方案（2/2，跨 Agent 合并累计）**：
  1. <执行者 + 方案 1> → <结果与发现>
  2. <执行者 + 方案 2> → <结果与发现>
- **根因判断**：<明确区分“已证实”与“推测”>
- **可选下一步（待人类拍板）**：
  - A（推荐）：<做法> | 成本/风险：<说明>
  - B：<做法> | 成本/风险：<说明>
```

### 5.4 子任务派发与回传协议（`SUBTASK` / `SUBREPORT`）

```markdown
### [SUBTASK] <编号> | 后端：<deepseek/lmstudio> | 模式：<agent/chat> | 权限：<只读 / 可写（限定路径或 worktree）>
- **目标**：<一句话>
- **输入范围**：<精确文件路径或非敏感 diff>
- **禁止事项**：<禁改目录、禁加依赖、禁改 .githooks/.gitattributes/AGENTS.md、禁 --no-verify、不编造未核实信息>
- **回传格式**：仅输出 `[SUBREPORT]`（结论、改动/发现、实测输出或风险，≤25 行），禁止倾倒整文件原文。
```

---

## 6. 交接前自检清单

- [ ] 所有修改是否严格限定在当前放行切片内，无越界与无关格式化？
- [ ] 是否清除了临时调试打印与临时测试文件？
- [ ] 所有声明“通过”的检查是否都具备本次真实运行输出，且未绕过 `pre-commit`？
- [ ] 若参考了开源项目，是否已核实 License 并避免整段照抄？
- [ ] 是否有敏感信息或假数据遗留在业务代码中？

---

## 7. 跨会话交接协议（`PROGRESS.md`）

当人类指令「交接 / 总结进度」或单会话上下文过长时，更新根目录 `PROGRESS.md`（控制在 50 行以内）：

```markdown
# PROGRESS
- **Current State**：<当前分支、已完成到哪个切片、当前状态>
- **Completed Slices**：<已通过验收并提交的切片清单与关键决定>
- **Known Issues / Constraints**：<未解决问题、已否决的错误方案>
- **Next Exact Step**：<新会话启动后第一步要执行的精确动作与命令>
```

---

## 8. 项目避坑清单（持续追加）

> 按「现象 → 结论」追加，防止重复踩坑。

- `Windows 下跑 python3 弹 Microsoft Store → 命中 WindowsApps 空壳别名，使用官方 python 或确认真实版本号`
- `并开 git worktree 时 Gradle 报缺 SDK → 复制本机 local.properties（已 gitignore）进新 worktree 目录`
- `Deepseek Co-Op 的 LM Studio agent 模式和 DSH 具备文件写权限 → 审查/推演任务一律走 mode: "chat" 或写死只读指令`

## 自动双审闭环（Plan Reviewer Subagent）
- **触发时机**：
  1. 每次产出或重大修改 `docs/GATE1_PLAN.md`（Gate 1 架构方案正文）后、向用户请求确认前；
  2. 每个切片完成代码与自测、准备更新 `PROGRESS.md` 进入 Gate 2 验收前。
- **调用方式**：调用 `invoke_subagent` 唤醒 `plan-reviewer`，在初始提示中列出本轮待审的文档路径、变更文件清单（若为切片验收，直接附上 `git diff --stat` 与关键改动摘要）。
- **门禁规则**：
  - 审查返回 `BLOCKED` 时，主 Agent 必须按 **必改红线（Blocker）** 逐项修正并再次送审；
  - 同一问题**连续被打回 2 次**仍未通过，立即停下并汇总争议点交由我裁决，禁止硬绕或自行降级红线；
  - 返回 `PASS` 后，再把简明摘要与 `plan-reviewer` 的最终结论一并报给我。

  ## 主 Agent 自主调度规则
- **规划与审查分离**：主 Agent 负责拆解任务、统筹进度与最终汇报，禁止绕过审查自行宣称 Gate 通过。
- **自动派单路由**：
  - 每次产出/修改 `docs/GATE1_PLAN.md` 或完成一个切片准备验收 → 自动 `invoke_subagent` 唤醒 `plan-reviewer`（只读审查）；
  - 涉及大范围代码检索、库版本/文档核验 → 委派给内置 `research` 子代理，只带回结论摘要；
  - 相互独立的并行任务（如：同时核查 `DESIGN_SYSTEM.md` 令牌与 Room DDL 防环逻辑）→ 并发调用多个子代理，改代码的并行子代理使用隔离工作区（`branch` / Git worktree）避免互相覆盖。
- **多轮返工与熔断**：若子代理返回 `BLOCKED`，主 Agent 修复后直接向**同一个**处于 Idle 状态的 `plan-reviewer` 发消息复审（保留上一轮审查上下文）；同一问题连续打回 2 次仍未解决，立即停下来报给我裁决。
- **汇报要求**：最终只向我汇总子代理的分工清单、关键结论和遗留风险，不贴冗余过程日志。
