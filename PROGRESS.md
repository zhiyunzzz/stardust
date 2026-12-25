# PROGRESS — 星记（Stardust）

- **Current State**：`main` @ `f2f587c`（图标居中；S8a 封版 `9f09e4a`、品牌改名 `ba11ccf` 已提交）。**S8b（主题运行时 + 光学暗房）八条驳回必改项已修复并完成全量验证，plan-reviewer 复审 PASS；现停 S8b Gate 2，等待人类验收，尚未提交。** 工作区为 S8b 完整未提交实现（17 个已跟踪改动 + 新增主题核心/主题资源/暗房 Web/测试/计划文档）；`tmp/` 已清空，无遗留后台任务。
- **Completed Slices**：S1–S7；S8a 分层视差渲染器（性能门限已由人类确认）；`ba11ccf` 品牌改名；`f2f587c` 自适应图标指向居中资源。S8b 待验收内容：四预设运行时主题、ThemeSpec/资源校验、局域网 `/api/theme*`（GET/PUT/重置/SSE）、暗房工作台、重置与对比度守卫等 T1–T5。
- **S8b 八项修复（均已复审确认）**：
  1. 4.5:1 边界：`ThemeValidator` 用未舍入原始对比度过滤/判定，仅 DTO 三位小数；补 `#00827F/#000000` 临界拒绝测试。
  2. `reset(expectedVersion)` 锁内校验版本，冲突 `409 VERSION_CONFLICT` 带最新 version/spec，不改盘不广播；`POST /api/theme/reset` 严格要求 JSON body 仅含非负整数 `expectedVersion`；设置页与 `darkroom.js` 同步并处理 409，旧测更新、补冲突/非法用例。
  3. `AutoTune` 对可行明度区间交集求最近 L* 再 1024 级量化，支持两端不可行而中段可行的解；`hueDeltaDeg` 可空（DTO/JS 呈现一致），`deltaLightness` 取绝对值。
  4. `theme-core.js` 与 `darkroom.js effectivePalette` 移除 `meta.origin === 'nightVision'` 豁免，仅以 `spec.appearance === 'nightVision'` 为真源。
  5. `paletteFromThemeSpec` 夜视模式强制 `line.link = nightVision.accent.primary`，不再读存储的 `palette.line.link`。
  6. `StarMapScene` 按 `sortOrder/createdAt/id` 排序后映射 `palette.starMinerals[index % size]`（空表回落 `starUncategorized`），不再解析 Room `colorHex`；连线常量对齐 0.24–0.72（dim 0.10/0.35），端点精确、线性插值。
  7. 暗房 `state.editOpen` 保证一次编辑会话只打一次快照（Chromium 中 range 可能先 input 再 focus），`pointerdown` + 捕获 `focus` 打快照，range/number `change` 统一提交历史，undo/redo/reset/logout 复位；不复位会让一次拖动产生多个撤销步。
  8. `darkroom.css` 全部可见交互控件命中区 ≥48px（顶栏/返回 48、按钮、summary、输入/滑块/色块、自绘 48 命中盒 18px checkbox；700px 下顶栏 96px）；反馈按钮允许换行。
- **验证（2026-12-25，本次真实执行）**：
  - `./gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` → **BUILD SUCCESSFUL in 3m 5s**（exit 0）；单测 **47 suites / 326 tests / 0 failures / 0 errors**；`lintDebug` **0 errors / 6 warnings**（均既有：2×MonochromeLauncherIcon、UseKtx、3 项版本/目标提示）；assembleDebug 通过。
  - `node --check`：`app.js`、`darkroom.js`、`theme-core.js` 全部通过；`git diff --check` 与未跟踪变更文件空白检查通过。
  - 定向单测：ThemeValidatorTest、ThemeColorMathTest、ThemeStorageTest、LanThemeRoutesTest、StardustPaletteTest、StarMapSceneTest、StarfieldMathTest 均通过。
- **暗房真实 Chromium 定向实测（headless Edge + 真实 assets + 临时 mock server，脚本已随 tmp 清理）**：
  - 桌面 1414、平板 960、手机 390/360 四视口：全部可见交互目标命中区终值 **minW=48 / minH=48，failures=0**（先测出 `.dr-back` 48×47，改为显式 48×48 后复测通过）；截图目检版式未破坏。
  - 真实鼠标拖 range `starfield.grain.opacity` 0.025→0.056：拖动/未松手 undo=false，松手 change 后 undo=true；undo 回 0.025 且 number peer 同步，redo 回 0.056。真实点击 number 输入 `starfield.grain.seed` 24317→12345：change 后 undo 回 24317，opacity 仍 0.056（未多退），redo 恢复；仅键盘 focus 的 number/range（ArrowRight）同样可撤销/重做。
- **真机定向复测（vivo V2279A，`-s 10AD5N2B0Z000SS`，API 33 / 360dp）**：
  - 新 debug 包经 `adb install -r` + vivo 同版本重装确认后安装成功（`lastUpdateTime=2026-12-25 11:05:47`；`installDebug` 因等待该弹窗超时，安装结果以包更新时间与重启实测为准），冷启动首屏正常（曜石、0 颗星）。
  - 新建测试父星 + zz（存 `#DFC088`）与 yy（存 `#C0FFEE`）两个分类子星；Obsidian 下 yy 子星显示为矿物调色板蓝 `#8AB4C8` 而非 Room 原始亮青 `#C0FFEE`，证明星图读取 `palette.starMinerals`；zz 为 `#DFC088`、未分类父星银白。
  - 切到暗红夜视：`theme.json` `revision=20, origin=nightVision, appearance=nightVision`，存储 `palette.line.link=#D8DCE4`、`nightVision.accent.primary=#B85E58`；星图两条父子连线为暗红光带（不是灰白），星体全红，红线项直观验证通过。
  - **恢复空库**：测后 `pm clear com.stardust.app` 并重启，首屏「星记 · 0 颗星 / 轻点底栏落星」曜石空星图；测试数据已清除。
  - **NOT_RUN**：真机浏览器内的暗房 Web UI（尺寸/拖动撤销）与真机 reset 409 未重跑；暗房以桌面+移动视口 Chromium 实测替代，reset 409 以 ThemeStorageTest/LanThemeRoutesTest 单测为准。
- **Review**：只读 `plan-reviewer` 复审 **PASS**（8 项逐条确认已解决，无新增 Blocker；审查者本轮未复跑 Gradle/Chromium/真机，引用主 Agent 实测证据）。非阻断提醒：`darkroom.js` 若先有有效中间输入使 draft 变化、随后最终 hex 值非法，change 提前返回会保留 `editOpen=true`，下次编辑可能合并前一段未提交草稿的撤销步；不影响正常 range/number 与有效输入路径，留作后续打磨。
- **Known Issues / Constraints**：严禁改 Room schema/事务/外键、`AGENTS.md`、构建依赖、已封版 S8a 核心视差管线（本轮均未改）；仅保留 Obsidian/Silver Gelatin/Amber Observatory/Night Vision，Night Vision 严格豁免自动调色；四套主题、暗房与单测全部通过。6 条 lint warnings 为既有项。S8b 全部改动未提交（遵守不自行提交/tag/push 约定）。
- **Next Exact Step**：等待人类在 S8b Gate 2 验收；放行后按显式文件清单 `git add`（禁止 `git add -A`，排除 `app/build/` 等产物）提交，建议 commit：`feat(theme): add runtime theme system and optical darkroom (S8b)`（不自行打 tag/push）。
