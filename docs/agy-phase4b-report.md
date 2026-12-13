# 温故（IntervalReminder）UI/交互重构阶段报告 — Phase 4b（模态流 / 录词与校对 / 计划·详情·关系·错题本 / 朗读·备份·权限）

- **执行日期**：2026-12-12
- **基线提交**：`2c8ee3f`（Phase 4a 本地提交，基于 `55179f7` / v0.9.0 / versionCode 18）
- **本次范围**：执行 `docs/ui-refactor-plan.md` 的 **Phase 4b（逐屏对齐：模态流家族 / 录词与校对 / 计划·详情·关系·错题本 / 朗读·备份·权限，含混合训练与手绘）**，每屏逐项过 `DESIGN.md §12` 与 `§11` break-ui 矩阵相关项；不触碰数据层与复习语义。
- **执行环境**：Linux 无 KVM 环境（`$ANDROID_HOME=/home/hatch/workspace/tools/android-sdk`）；经 `build_loop.sh` 与 `gradle clean assembleDebug` 全量复核，跑通 `ScheduleTest` + `CoreTest`；仅做本地 commit，不 push，不改/不提交 `local.properties`。

---

## 1. 提交信息（本地提交，未推送）

| 阶段 | 提交说明 | 推送状态 |
|---|---|---|
| Phase 4b | `style: per-screen alignment — modal flows, capture, plans, voice/backup (phase 4b)` | 本地单提交（本报告随同提交），不 push |

---

## 2. 改动文件清单及改动要点

共改动 **25 个 Java 源文件** + **3 个文档文件**（`DESIGN.md`、`docs/ui-refactor-plan.md`、本报告）：

### 2.1 共用层增强（6 个文件）

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/Theme.java` | 新增 `Theme.headwordSize(String, int)`：对词卡超长英文词按 >13 / >22 / >32 字符梯级下调字号，保证 45 字符极端长词在 360dp / 1.3× 下不挤爆卡片。 |
| `app/src/main/java/com/example/reviewreminder/Motion.java` | 新增 `Motion.fadeIn(View)` 与 `Motion.dim(View, float)`，消除业务页面散写的裸 `.animate().setDuration(...)`（含减动效直落终态与先 `cancel()` 可打断不变量）。 |
| `app/src/main/java/com/example/reviewreminder/WordUi.java` | ① `startModal(...)` 统一模态页顶栏标题样式（`CALLOUT_SIZE` / `MEDIUM` / `INK_2` / `tnum`）与正文边距令牌（`PAGE_PAD, SPACE_2, PAGE_PAD, SPACE_24`）；② 新增 `touchChip(value, selected, fill, fg, strokeColor)`，以 `Theme.applyInsetRipple(..., 0, 7dp)` 实现 48dp 触控热区 + 34dp 视觉芯片；③ `choice()` 副文案由 `INK_3` 升至 `INK_2`（6.36:1）。 |
| `app/src/main/java/com/example/reviewreminder/Segmented.java` | 5 选项分段（`options.length >= 5`）水平内边距由 `4dp` 调整为 `2dp`，确保 5 个 3 字中文标签（`全部 / 进行中 / 未开始 / 已完成 / 已归档`）在 360dp @ 1.3× 字体下不截断主词。 |
| `app/src/main/java/com/example/reviewreminder/Notifications.java` | `openNotifications` / `openExactAlarmSettings` / `openAppDetails` 补齐 API 23–25 兼容 extras（`app_package` / `app_uid`）与返回 `boolean`，系统无法拉起时经 `Notice.error` 兜底提示。 |
| `app/src/main/java/com/example/reviewreminder/SpeechManager.java` | 新增 `SpeechManager.Listener`（`onState` / `onDone` / `onError(msg, fellBack)`）与 6 参 `speak(...)` 重载（既有 2/5 参签名不变）；挂载 `UtteranceProgressListener`、`MediaPlayer` 完成/错误回调与 `20s` 超时安全兜底（`PREVIEW_SAFETY_MS`），保证音色试听按钮可靠进入加载态并在完成/失败/厂商引擎漏回调时必然恢复。 |

### 2.2 模态流家族（6 个文件）

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/ReviewActivity.java` | 主卡圆角由 `24dp` 统一为 `Theme.RADIUS_CARD`（`20dp`）、进度行与卡组间距统一 `SPACE_20`；横屏下按视口自适应最小高度防主卡压扁；长词走 `Theme.headwordSize`；主卡内长释义向下滚后，新增 `atScrollTop`（`scrollY == 0`）守卫避免用户回滚顶部时误触「下滑忘记」（Phase 2 下滑阻尼/速度交接/多指防护在顶部 100% 保持）；长按编辑触感由裸 `performHapticFeedback` 收口至 `Feedback.longPress`；编辑弹窗校验走 `WordUi.setFieldError`；完成页数字 `tnum` + `INK_2`、下次复习时间走 `WordUi.relativeTime`、AI 复盘未配置走 `ui.error`。 |
| `app/src/main/java/com/example/reviewreminder/SpellingActivity.java` | `tally` 升级 `INK_2`；长中文释义（>36 字）自适应降档 `T_HEADLINE`；输入区改为 `minHeight = 64dp` + `WRAP_CONTENT` 防 1.3× 截字；空提示走 `WordUi.setFieldError`；纠错正确拼写走 `Theme.headwordSize`；完成页 `tnum` + `INK_2`。不改独立答对与错词两次连对规则。 |
| `app/src/main/java/com/example/reviewreminder/SenseQuizActivity.java` | 主卡圆角由 `24dp` 统一为 `RADIUS_CARD`（`20dp`）；词头走 `Theme.headwordSize`；错误选项弱化由裸 `.animate().alpha(.45f).setDuration(...)` 收口至 `Motion.dim(row, .45f)`；完成页副文案 `INK_2`。 |
| `app/src/main/java/com/example/reviewreminder/ExampleActivity.java` | 词头走 `Theme.headwordSize`；完成页统计说明 `INK_2`。Phase 3 骨架层与按钮加载态保持。 |
| `app/src/main/java/com/example/reviewreminder/CreateActivity.java` | 造句目标词头走 `Theme.headwordSize`；已记录提示 `INK_2`。Phase 3 批改骨架与按钮加载态保持。 |
| `app/src/main/java/com/example/reviewreminder/TranslationActivity.java` | ① 配置页固定 `generateBtn` 于底部操作区、`INK_2` + `tnum`；② 练习页对齐统一模态解剖（`ProgressLine` + `SPACE_20`、`barTitle` 显示 `第 X / N 题` `tnum`、顶栏新增 48dp `‹` / `›` 切题按钮）；③ 双朗读胶囊升级 48dp `quietActionPill`；④ **修复双主按钮缺陷**：自评已选状态由 `primaryButton` 改为 `tonalButton`，每屏仅保留一个实心松绿主操作；⑤ 将主动作（上一题/下一题 + 批改本题）固定于 `ui.footer`（`ui.pinPair`），长题干/批改反馈/软键盘下按钮始终可达；Phase 3 骨架与批量批改加载态保持。 |

### 2.3 录词与校对（2 个文件 + `MainActivity` 跳转直达）

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/ImportActivity.java` | ① 三条录入路径等权清晰呈现：拍照/选图区补「推荐」松绿软底标识而不出现双主按钮、粘贴/AI 整理区清晰并列、将「手动添加单词卡」直接置于着陆页（同时保留「更多录入方式」兼容 `NativeSmokeTest`）；② AI 未就绪横幅变为可点，直达 `MainActivity` 的 `我的 › AI` 分类；③ 草稿横幅升级 `T_HEADLINE` + `tnum` + `maxLines=2`、出现/消失经独立容器 `draftSlot` 走 `Motion.layout`、续作选择 Sheet 补「清空当前草稿」（带二次确认）明确去向与消失时机；④ 照片张数/行数补 `tnum` + `INK_2`，缩略图渐显收口至 `Motion.fadeIn`。 |
| `app/src/main/java/com/example/reviewreminder/WordEditorActivity.java` | ① 逐卡确认页码（`x / N 张`）补 `Theme.tnum` 并支持 48dp 触控点击跳卡目录；② 词卡正面英文走 `Theme.headwordSize`；③ 在草稿 JSON 持久化当前校对页码 `cursor`（`commit` 清空草稿时自动清除，新草稿默认 0），从着陆页重新点「继续校对草稿」或离开再进精准续接原进度不回第 1 张；④ 清除全部 5 处旧 `EditText.setError` 气泡，改走 `WordUi.setFieldError`；⑤ 词义/例句/关联/图片 5 处操作胶囊升至 48dp `quietActionPill`；⑥ 重建界面时同步保留 `aiButton` 加载态。 |

### 2.4 计划 / 详情 / 关系 / 错题本 + 混合训练 / 手绘（7 个文件）

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/PlansActivity.java` | ① 30dp 状态筛选芯片改为 48dp 5 档 `Segmented`（`全部 / 进行中 / 未开始 / 已完成 / 已归档`），同步提供清晰分组计数头（`tnum`）；② 搜索框升至 48dp 触控高；③ 书架卡片移除固定 `184dp` 高度与多余描边（改为 `WRAP_CONTENT` / `FILL_VERTICAL` 适应 1.3× 字体），清除 `16sp`/`20sp` 裸字号改用 `T_HEADLINE`/`T_TITLE`；④ 到期文案统一走 `WordUi.relativeTime`。 |
| `app/src/main/java/com/example/reviewreminder/PlanDetailActivity.java` | ① 修复超长英文词把错词徽标挤出屏的隐患（`enView` 改用 `WordUi.weight()` + `maxLines=2` + `tnum`）；② 朗读按钮、筛选输入框、分类芯片、范围筛选全部达 48dp 触控高；③ 筛选无匹配升级为 `ui.empty(..., "清空筛选")`；④ 重命名弹窗校验走 `WordUi.setFieldError`；⑤ 下次复习时间统一走 `WordUi.relativeTime` + `INK_2`。 |
| `app/src/main/java/com/example/reviewreminder/WordMapView.java` | ① 长按节点触感由裸 `performHapticFeedback` 收口至 `Feedback.longPress`（至此全库 100% 触感收口至 `Feedback`）；② 暴露 `getSelectedId()`、`getViewTransform()`、`restoreViewTransform(float[])` 支持导图与列表双视图切换连续性。 |
| `app/src/main/java/com/example/reviewreminder/RelationActivity.java` | ① **导图 ↔ 列表双视图连续性**：维护 `selectedNodeId`、`savedMapTransforms`（按分组记录缩放/平移）与 `savedListScrollY`，切入列表时高亮选中词并恢复滚动位（若刚在导图选中新词则自动滚到该行），切回导图时恢复原选中节点与画布视口位置，不跳回初始视口；② 总览按钮、全部分类筛选芯片（`ui.touchChip`）、视图切换与画布悬浮操作全部升至 48dp 触控高；③ 预览卡补 `tnum` + `INK_2`；④ 新建/重命名分组弹窗改走 `WordUi.setFieldError`。 |
| `app/src/main/java/com/example/reviewreminder/WrongBookActivity.java` | ① 30dp 状态筛选芯片升级为 48dp 4 档 `Segmented`（`全部 / 未掌握 / 学习中 / 已掌握`）；② 清除 `34sp`/`19sp` 裸字号（概览用 `T_DISPLAY` 30sp、词条标题用 `T_HEADLINE` 17sp，与 `PlanDetailActivity` 词表信息密度一致）；③ `scenarioButton` 升至 48dp `quietActionPill`；④ 补齐分组标题/练习按钮/错误记录与历史时间的 `tnum` 与 `INK_2`；Phase 3 空态按钮去向全部保持。 |
| `app/src/main/java/com/example/reviewreminder/PracticeSetupActivity.java` | 补齐已选词计数与词组复选框 `Theme.tnum`；`onSaveInstanceState` 保持筛选范围；`translationOnly` 固定底栏设置 `Notice.setBottomOffset(this, 84)` 防遮挡。 |
| `app/src/main/java/com/example/reviewreminder/DrawingActivity.java` | 提示文字升级 `T_CAPTION` + `INK_2`；为画笔色板补齐非纯色选中态（外环+内缩色点+`（当前）` 无障碍描述）与 `Feedback.tick`；保存失败升级 `ui.error`。 |

### 2.5 朗读 / 备份 / 权限（4 个文件）

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/MainActivity.java` | 主页通知权限横幅动作直达 `Notifications.openNotifications(this)`，精确提醒缺失时另提供直达 `Notifications.openExactAlarmSettings(this)` 的横幅（不再绕回设置页二次点按）；新增 `openSettingsCategory` Intent extra 支持 `ImportActivity` AI 横幅一键直达 `我的 › AI`。 |
| `app/src/main/java/com/example/reviewreminder/BackupActivity.java` | ① 替换为共享静态单线程 `WORKER`（移除 `onDestroy` 的 `shutdownNow()`），离页不中断在途 JSON 导出或 SQLite 恢复且串行防并发；② 导出成功/失败、读取校验失败、恢复成功/警告/失败**一律**发 `Notice.show` / `Notice.error`（离页自动触发 `Notice` 的系统 Toast 兜底，结果必达不丢）；③ 按钮接入 `WordUi.setLoading`（「正在导出…」「正在校验…」「正在合并…」「正在替换…」）并互斥禁用其余控件；④ 复选框改走 `ui.check`（48dp + Paper & Ink 样式），状态区补 `tnum` + `ACCESSIBILITY_LIVE_REGION_POLITE` + 错误态陶红；⑤ 文件选择器异常改走 `ui.error`。不改 `BackupManager` 格式与恢复逻辑。 |
| `app/src/main/java/com/example/reviewreminder/VoiceSettingsActivity.java` | ① 「试听」与克隆音色试听接入 `SpeechManager.speak(..., Listener)` + `previewing` 防重复触发 + `WordUi.setLoading(previewBtn, true, "准备中…"/"合成中…"/"朗读中…")`；② 试听完成、失败、MiMo 失败回退系统语音、页面暂停/重建及 20s 安全兜底均自动恢复可点；③ 空试听文本走 `WordUi.setFieldError`；④ 语速说明与缓存释放按钮补 `tnum` + `INK_2`，设置 `Notice.setBottomOffset(this, 84)`。 |
| `app/src/main/java/com/example/reviewreminder/SpeechSettings.java` | ① 系统 TTS Sheet 的「试听」按钮升级 48dp `quietActionPill`，初始化完成前禁用防误触；② 挂载 `UtteranceProgressListener` + 8s 超时兜底 + `previewing` 防重 + `WordUi.setLoading(preview, true, "试听中…")`，完成/失败（内联错误提示）/关闭均自动恢复；③ 状态与语速说明升级 `INK_2` + `tnum`；保留 `dialog`/`rate`/`save`/`cancel` 字段名兼容 `NativeSmokeTest` 反射。 |

---

## 3. Before / After 对照表

| 组别 / 屏 | Before（Phase 4a 基线） | After（Phase 4b） | 依据 |
|---|---|---|---|
| 模态流统一解剖（6 页） | `Review`/`SenseQuiz` 主卡圆角 `24dp` 偏离令牌；各页 `barTitle` 与 `body` 边距不齐；`TranslationActivity` 无进度线、缺顶部切题、底部无固定区、自评选中态用第二个 `primaryButton` 出现双主按钮 | `WordUi.startModal` 统一顶栏与边距；全族主卡 `RADIUS_CARD`（20dp）、长词走 `Theme.headwordSize`；`TranslationActivity` 补齐 `ProgressLine`+48dp 切题+`ui.pinPair` 固定底栏、自评降级 `tonalButton` 消除双主按钮；`ReviewActivity` 增 `atScrollTop` 守卫防长卡回滚误判忘记 | `DESIGN.md §1 / §3 / §7.2` |
| 录词与校对（`Import` / `WordEditor`） | 着陆页把「手动添加」藏进二级菜单、拍照路径缺推荐标识；AI 未就绪横幅不可点；重进「继续校对草稿」总回到第 1 张丢进度；5 处 `EditText.setError` 气泡；校对页码缺 `tnum` | 三条路径着陆页等权清晰（拍照加「推荐」软标不双主按钮，手动添加直达，保留「更多录入方式」）；AI 横幅一键直达 `我的 › AI`；草稿横幅走 `Motion.layout` 且 Sheet 可清空；持久化校对 `cursor` 续接不丢进度；页码 `tnum` 可点跳卡；0 处 `EditText.setError` | `DESIGN.md §6 / §7.3` |
| 计划 / 详情 / 关系 / 错题本 | 计划/错题筛选芯片仅 30dp 高；书架卡固定 184dp 高 1.3× 易截字；详情长词把错词标签挤出屏；导图 ↔ 列表切换重置选中词与视口；错题本含 `34sp`/`19sp` 裸字号；`WordMapView` 裸调 `performHapticFeedback` | 计划（5 档）/错题（4 档）升级 48dp `Segmented`（360dp @ 1.3× 不截断）；书架卡自适应高度；详情长词 `weight + maxLines=2` 保右侧标签；关系双视图切换完整保留选中词、画布变换与列表滚动位；错题本对齐详情词表密度与官方字号；全库 0 处裸触感 | `DESIGN.md §2 / §6 / §7.4 / §10` |
| 朗读 / 备份 / 权限 | 主页权限横幅只跳设置页不直达系统设置；`BackupActivity` 离页 `shutdownNow` 中断写入且丢弃导出/失败 Notice、用系统默认 `CheckBox`；`VoiceSettings` / `SpeechSettings` 试听无加载态可重复点且无失败恢复 | 权限横幅直达系统通知/精确提醒设置；`BackupActivity` 静态单线程串行执行、全路径 `Notice`（含离页 Toast 兜底）+ `WordUi.setLoading` + `ui.check`；音色与系统 TTS 试听统一禁用+阶段文案+失败与超时自动恢复 | `DESIGN.md §5 / §7.4`、`AGENTS.md` |

---

## 4. 构建、测试与静态规范证据

### 4.1 迭代构建（`~/workspace/tools/build_loop.sh`）

```text
=== attempt 1 ===
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect UP-TO-DATE
> Task :app:assembleDebug

BUILD SUCCESSFUL in 1m 3s
31 actionable tasks: 4 executed, 27 up-to-date
LOOP_SUCCESS
```

### 4.2 Clean 验收构建与单元测试（`gradle clean assembleDebug` + `ScheduleTest` + `CoreTest`）

```text
> Task :app:clean
...
> Task :app:dexBuilderDebug
> Task :app:mergeProjectDexDebug
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug

BUILD SUCCESSFUL in 1m 7s
32 actionable tasks: 32 executed
ScheduleTest: 8 checks passed
CoreTest: 183 checks passed
```

### 4.3 静态合规复核

- **硬编码色值**：`grep -rn "0x[0-9A-Fa-f]\{6,8\}" app/src/main/java/ | grep -v "Theme\.java"` 仅命中 `Alarms.java:13` 与 `ReminderReceiver.java:21` 的 `PendingIntent` 标志位 `0x04000000`，**0 处颜色硬编码**。
- **触感收口**：`grep -rn "performHapticFeedback" app/src/main/java/` **仅命中 `Feedback.java`**，全库 100% 收口。
- **旧版错误气泡**：`grep -rn "\.setError(" app/src/main/java/` **0 命中**。
- **`AlertDialog`**：**0 处使用**（仅 `Sheet.java` Javadoc 提及）。
- **裸 `Toast.makeText`**：仅余 `Notice.java`（离页兜底）、`CreateActivity.finishJob`（后台离页兜底）与 `SpeechManager.toast`（无 UI 监听器兜底），全部合规。
- **业务页裸 `.animate()`**：仅余 `MainActivity` 与 `ReviewActivity` 中用于即时打断清理的 `.animate().cancel()`，**0 处散写动画时长/曲线**。

---

## 5. `DESIGN.md §12` 与 `§11` Break-UI 逐项结论（Phase 4b 范围）

### 5.1 `DESIGN.md §12` 验收清单

1. **连续曲率与真圆豁免**：**通过**（全族卡片回归 `RADIUS_CARD` 20dp、`touchChip` 复用 `applyInsetRipple` 精确 squircle mask、画笔选中环走 `RADIUS_CHIP` 同心嵌套）。
2. **令牌来自 `Theme` 并同步 `DESIGN.md`**：**通过**（清除 `PlansActivity` / `WrongBookActivity` 裸字号，新增 `Theme.headwordSize`，同提交同步 `DESIGN.md`）。
3. **每屏至多一个实心松绿、无卡套卡、内容层无玻璃**：**通过**（修复 `TranslationActivity` 自评双主按钮；拍照推荐用软底徽标不增主按钮）。
4. **空状态与等待态**：**通过**（Phase 3 全部 18 处空态按钮去向零回退，补齐 `PlanDetailActivity` 筛选空态「清空筛选」；新增备份与音色试听 `WordUi.setLoading`）。
5. **按压反馈、Notice、错误内联、≥48dp、`tnum`**：**通过**（全库 0 处旧 `setError`、全部筛选/工具/切题/朗读控件 ≥48dp、全部页码/计数/时间戳 `tnum`）。
6. **Clean 构建 + 单元测试 + §11 核查**：**编译与单测通过；360/800dp 模拟器截图待 ThinkPad 补拍**。
7. **文档同步**：**通过**（`DESIGN.md` 与 `docs/ui-refactor-plan.md` 同步更新）。

### 5.2 `DESIGN.md §11` Break-UI 核查（代码走查 + 数值核算）

| 维度 | 核查项 | 数值/代码证据 | 结论 |
|---|---|---|---|
| 极端文案 | 45 字符超长英文词（`pneumonoultramicroscopicsilicovolcanoconiosis`） | 6 个模态页 + `WordEditor` 全部走 `Theme.headwordSize`（>32 字降至 20–22sp），`PlanDetail` 词表 `enView` 改用 `weight(1) + maxLines=2` 不挤掉右侧错词徽标 | 代码通过（待补拍） |
| 极端文案 | 超长中文释义 / 批改反馈（模态流） | `ReviewActivity` 主卡嵌套滚动且 `scrollY==0` 守卫下滑；`Spelling` 输入框 `WRAP_CONTENT` + 长释义降档 `T_HEADLINE`；`Translation` 主动作 `ui.pinPair` 钉底始终可达 | 代码通过（待补拍） |
| 极端文案 | 5 标签分段（360dp @ 1.3×） | `PlansActivity` 5 档 `Segmented` 可用宽 `360 - 40 - 6 = 314dp`，每格 `62.8dp`，`sidePad = 2dp` 后净宽 `58.8dp`，3 字中文 `12sp * 1.3 * 3 ≈ 46.8dp < 58.8dp`，不截断 | 代码通过（待补拍） |
| 极端状态 | 0 计划 / 0 错词 / 0 关系 / AI 未配置 / 权限未开 / 草稿空 | 全路径 `ui.empty` 带下一步；`ImportActivity` AI 横幅直达 `我的 › AI`；主页权限横幅直达系统设置；草稿清空走二次确认 | 代码通过（待补拍） |
| 极端环境 | 360dp / 800dp / 横屏 / 1.3× / 减动效 | `WordUi.Column` 600dp 居中；`ReviewActivity` 横屏自适应卡高；`PlansActivity` 移除固定 `184dp` 书架卡高；`Motion.fadeIn`/`dim` 具备 `!enabled` 即时分支 | 代码通过（待补拍） |

---

## 6. 决策记录

1. **计划与错题本筛选升级为 `Segmented`**：`PlansActivity`（5 项）与 `WrongBookActivity`（4 项）均属 `DESIGN.md §5` 规定的 2–5 项同层页内分组，原先 30dp 横滑芯片既低于 48dp 触控门槛又与分段规范割裂；改为 48dp `Segmented`（5 项侧边距缩至 `2dp`）并在下方分组头展示精确计数（`tnum`），同时解决触控热区、语义规范与 360dp @ 1.3× 不截断三项问题。
2. **保留 `ImportActivity`「更多录入方式」兼容 `NativeSmokeTest`**：把「手动添加单词卡」直接提到着陆页做到三条路径等权可见，同时保留「更多录入方式」二级入口（含本地解析、内置 Lesson 1 等），既改善首屏清晰度又不破坏 `NativeSmokeTest.java:130` 断言。
3. **校对草稿持久化 `cursor` 字段**：仅在草稿临时文件 `word-draft.json` 中记录当前校对下标（提交建任务时随草稿清除，不触碰 `Store`/`LocalStore` 任何正式数据结构），确保用户退出续作不丢校对位置。
4. **`BackupActivity` 改用共享静态单线程执行器**：避免用户在导出或恢复耗时写入期间按返回触发 `worker.shutdownNow()` 中断 I/O；配合 `Notice` 离页自动降级系统 Toast 的原生机制，保证成功与失败结果 100% 必达。

---

## 7. 待 ThinkPad 模拟器补拍清单（Phase 4b，360dp & 800dp）

1. **模态流家族**：复习卡（含超长英文词 & 长释义滚动）、拼写、义项、例句、造句、翻译练习页（顶栏切题 + 进度线 + 自评 tonal + 固定底栏）及完成页。
2. **录词与校对**：录词着陆页（三条路径 + 拍照推荐标 + 草稿横幅 + AI 未就绪横幅）、校对快速确认页（`tnum` 页码）与逐卡编辑内联错态。
3. **计划 / 详情 / 关系 / 错题本**：全部计划（5 档 48dp `Segmented` + 自适应卡片）、计划详情（超长词不挤标签）、词汇关系（导图 ↔ 列表切换选中连续性）、错题本（4 档 `Segmented` + 统一行密度）。
4. **朗读 / 备份 / 权限**：朗读设置试听加载态、系统语音 Sheet 试听态、数据备份与恢复页（导出/恢复按钮加载态 + Notice）、主页权限横幅与手绘色板选中态。

---

## 8. 红线声明

- **未改数据层与复习语义**：`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`Mastery`、`WrongBook`、`SpellingSession`、`BackupManager` 格式与恢复逻辑零改动；间隔快照与拼写独立答对/错词两次连对规则未触碰。
- **未加第三方依赖**：`app/build.gradle` 零改动。
- **未改纸墨视觉身份**：令牌仅取自 `Theme.java`；弹窗只走 `Sheet`，提示只走 `Notice`，动效只走 `Motion`，触感只走 `Feedback`。
- **未制作 release APK、未改版本号、未改/未提交 `local.properties`**。
