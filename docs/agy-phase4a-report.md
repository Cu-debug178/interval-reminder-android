# 温故（IntervalReminder）UI/交互重构阶段报告 — Phase 4a（主页 / 日历 / 我的与设置）

- **执行日期**：2026-12-12
- **基线提交**：`55179f7`（`main` 本地 HEAD，Phase 3 已验收推送远程 `0119b98`，v0.9.0 / versionCode 18）
- **本次范围**：执行 `docs/ui-refactor-plan.md` 的 **Phase 4a（逐屏对齐：主页 / 日历 / 我的与设置）**，每屏过 `DESIGN.md §12` 验收清单与 `§11` break-ui 矩阵相关项；不触碰数据层与复习语义。
- **执行环境**：Linux 无 KVM 环境（`$ANDROID_HOME=/home/hatch/workspace/tools/android-sdk`）；使用 `~/workspace/tools/build_loop.sh` 与 `gradle clean assembleDebug` 复核，跑通 `ScheduleTest` + `CoreTest`；仅做本地 commit，不 push，不改/不提交 `local.properties`。

---

## 1. 提交信息（本地提交，未推送）

| 阶段 | 提交说明 | 推送状态 |
|---|---|---|
| Phase 4a | `style: per-screen alignment — home, calendar, profile/settings (phase 4a)` | 本地单提交（本报告随同提交），不 push |

---

## 2. 改动文件清单及改动要点

共改动 **6 个 Java 源文件** + **3 个文档文件**（`DESIGN.md`、`docs/ui-refactor-plan.md`、本报告）：

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/Theme.java` | 新增 `applyInsetRipple(View, Drawable, int, int, int)`：在 `RippleDrawable` 内部同时对内容与精确 squircle/正圆 mask 施加 `InsetDrawable`，让 36–40dp 视觉尺寸的紧凑胶囊/圆形按钮拥有完整的 48dp Android 触控热区，且外层保持 `RippleDrawable` 不被 `Motion.press` 二次包裹。 |
| `app/src/main/java/com/example/reviewreminder/Feedback.java` | 新增 `tickToggle(View, boolean)`（用于「卡片交互触感」开关自身开启时的非触摸/键盘切换触感，消除页面中裸调 `performHapticFeedback`）与 `longPress(View)`（尊重 `haptic` 偏好，供 Phase 4b 复查收敛）。 |
| `app/src/main/java/com/example/reviewreminder/Motion.java` | ① `rotate(View, float)` 补齐起播前与减动效分支的 `animate().cancel()`，连续点按展开/收起可从当前角度平滑反转；② `layout(ViewGroup)` 补齐小子树打断与减动效 `endTransitions` 不变量；③ 新增 `navPill(View, boolean, boolean)` 收口底栏选中丸动画，严格从 `scaleX = 0.95f` 起步（符合 `DESIGN.md §8`「最小 0.95 起」与非对称 240/120ms 时序）。 |
| `app/src/main/java/com/example/reviewreminder/WordUi.java` | ① `systemBars()` 在 API 29+ 设置 `decorView.setForceDarkAllowed(false)`，防系统深色/OEM 强制反色破坏纸墨浅色；② `section()` / `item()` / `switchRow()` / `empty()` 次级可读文案由 `INK_3`（2.89:1）提升至 `INK_2`（6.36:1 WCAG AA），并补齐 `section` / `item` / `chip` / `banner` 的 `Theme.tnum`；③ `switchRow` 补 `setMinimumHeight(56dp)`，`textButton` 提升至 `48dp`，`banner` 保底 `48dp`，新增 `actionPill` / `quietActionPill`（48dp 触控 + 36dp 视觉胶囊）；④ `stageProgress` 补 `count.setSingleLine(true)` 与 `ProgressLine` 最小宽 48dp 防 100+ 轮窄屏挤压；⑤ 新增共享相对时间格式化 `WordUi.relativeTime(long)`（`今天/明天/后天/昨天/周X HH:mm · M月d日 · yyyy年M月d日`）。 |
| `app/src/main/java/com/example/reviewreminder/TimeWindowPicker.java` | 时间胶囊触控高由 40dp 提升至 48dp（`applyInsetRipple` 垂直内缩 4dp 保持 40dp 视觉）；空态与时长说明改用 `INK_2` 并补齐 `Theme.tnum`。 |
| `app/src/main/java/com/example/reviewreminder/MainActivity.java` | ① **主页**：焦点卡标题走官方 `T_TITLE`（24sp，去掉裸 `setTextSize(20)`）、大卡按压缩放对齐 `.99f`、唯一实心松绿主按钮保持、头部日期/状态/胶囊补 `tnum` 与 48dp 触控（`录词` 与 `+`）；待复习次行与「之后安排」显示 `第 X / N 轮` 且相对时间统一走 `WordUi.relativeTime`（同步收敛延期 Notice）；已完成折叠改用独立小子树 `completedWrap` / `completedBody` 驱动 `Motion.layout`（不波及整页、快速点按可打断）、动态更新 `contentDescription`、计数补 `tnum`；新建/重命名 Sheet 字段校验改走 `WordUi.setFieldError`；② **日历**：月份标题 `tnum`、`今天` / `<` / `>` 与日期行高全达 48dp；三态非纯色冗余编码——**今天（未选）**1.5dp 松绿空心环、**选中（非今天）**实心松绿圆盘、**今天且选中**双圈靶心（外松绿环+内实心盘）、**待复习** 5dp 实心松绿点、**已完成** 5dp 空心墨环，并新增底部图例行；移除点选日期的 8dp 跳动入场、保留 `yyyy年M月d日` 无障碍与 `cell.setSelected`；`agendaRow` 补 `INK_2` / `tnum` / 两行标题与 1.3× 不换行时钟列；Phase 2 `SwipeGrid` 横滑跟随完整保留；③ **我的与设置**：新增 `statsCountPlayed` 保证统计计数只首次进入「我的」播放，切页重进与刷新不重播；统计数字走 `T_TITLE`（24sp `tnum`，去裸 `28sp`）；热力图摘要（保留 `完成 N 轮` 前缀兼容 `NativeSmokeTest`）与图例拆为清晰两行、`INK_2` 可读且 0 轮方块加发丝描边；设置类别顶部栏固定在滚动区上方（`← 返回设置目录` + 滚动发丝线）、`onBackPressed` 与底栏返回路径统一（类别→回「我的」并恢复滚动位，「我的」/「日历」→回「主页」，移除历史遗留的「保存设置并退出？」弹窗）、`onSaveInstanceState` 保留页面/分类/日期/筛选状态；自定义间隔行高与输入/删除按钮达 48dp、折叠走 `extraGroup` 小子树；触感开关回调走 `Feedback.tickToggle`、音效试听按钮加权排布防 360dp @ 1.3× 截断；底栏 `paintNav` 收口至 `Motion.navPill` 且行高自适应 1.3× 字体。 |
| `DESIGN.md` | 同步 `WordUi.actionPill` / `quietActionPill`、日历三态冗余编码与图例、「我的」统计首播与固定返回栏规格。 |
| `docs/ui-refactor-plan.md` | 勾选 Phase 4a 的主页、日历、我的与设置三项并注明截图待 ThinkPad 补拍。 |

### 共用层调用点核对范围

- **`WordUi.item` / `section` / `switchRow` / `empty` / `textButton` / `chip` / `banner`**：全部调用点经无破坏增强（仅提升可读对比度 `INK_3 → INK_2`、启用 `tnum`、将 `textButton`/`banner` 最小高度规范到 48dp、不改变签名与子 View 顺序），`pill()` / `quietPill()` 原签名保持向后兼容，新增 `actionPill()` / `quietActionPill()` 供 48dp 触控热区调用点使用。
- **`Motion.layout` / `rotate` / `navPill`**：全部 `Motion.layout` / `rotate` 调用点签名兼容；`MainActivity` 底栏与折叠动画零残留裸 `.animate().setDuration(...)`。
- **`Feedback`**：全库 `MainActivity` 零裸调 `performHapticFeedback`，全部收敛经 `Feedback` 并受 `haptic` 开关控制。

---

## 3. Before / After 对照表

| 页面/项 | Before（Phase 3 基线） | After（Phase 4a） | 依据 |
|---|---|---|---|
| 主页焦点卡与头部触控 | 焦点卡标题裸写 `setTextSize(20)`；大卡缩放 `.985f`；头部 `录词` 与 `+` 按钮仅 36dp 高；日期/状态缺 `tnum` | 标题用官方 `T_TITLE`（24sp）、唯一实心松绿主操作、大卡缩放 `.99f`；`录词`/`+` 经 `applyInsetRipple` 实现 48dp 触控 + 36dp 视觉；日期/状态/芯片全部 `tnum` | `DESIGN.md §2 / §8 / §10` |
| 主页「之后安排」相对时间 & 100+ 轮 | 「之后安排」仅显示「第 X 轮」、`INK_3` 对比度 2.89:1；`diff==2` 显示周几而 `applySnooze` 用绝对 `date()`；次级行看不出总轮次 | 统一 `WordUi.relativeTime`（今天/明天/后天/昨天/周X/M月d日）且 `INK_2`（6.36:1）+ `tnum`；焦点卡 `stageProgress`（>10 轮用 `ProgressLine` + `第 X / N 轮`）与次行 `第 X / N 轮` 一致表达 100+ 轮，零溢出 | `DESIGN.md §2 / §5`、Phase 4a 清单 |
| 主页已完成折叠 | `Motion.layout(content)` 动画整个页面；`chevron` 旋转未 `cancel()`；`header` 的 `contentDescription` 永不更新；计数缺 `tnum` | 改为独立小子树 `completedWrap` / `completedBody` 驱动 `Motion.layout`，`Motion.rotate` 先 `cancel()` 可打断；同步更新展开/收起 `contentDescription`；保留移除子视图兼容 `NativeSmokeTest` | `SKILL.md §4 / §6`、`DESIGN.md §8` |
| 日历三态编码与触控 | 今天且选中时被实心圆覆盖无法辨认是今天；待复习/已完成均是 4dp 实心圆点仅靠颜色区分；`<` `>` 44dp、日期格 46dp；点日期时数字 8dp 跳动 | 今天=1.5dp 松绿空心环、选中=实心盘、今天且选中=双圈靶心；待复习=5dp 实心松绿点、已完成=5dp 空心墨环 + 底部图例；`<` `>`/`今天`/日期格全达 48dp；移除点选跳动；月份标题 `tnum`；Phase 2 `SwipeGrid` 零回退 | `DESIGN.md §9 / §10`、Phase 4a 清单 |
| 「我的」统计首播与热力图 | 每次切换回「我的」标签 `navigate()` 调 `renderPage(true)` 均重播统计计数；数字裸写 `28sp`；360dp @ 1.3× 下摘要与图例挤在一行且用 `INK_3` | `statsCountPlayed` 锁定计数动画仅首次进入「我的」播放；数字走 `T_TITLE`（24sp `tnum`）；摘要（保留 `完成 N 轮` 前缀）与 `最近 12 周 + 少…多` 图例分两行、`INK_2` 高对比、0 轮格加发丝描边 | `DESIGN.md §2 / §7.1`、`SKILL.md §1.4` |
| 设置行高、开关触感与返回路径 | 触感开关回调裸调 `performHapticFeedback`；分类顶栏随滚动消失；在「我的」按系统返回弹旧版「保存设置并退出？」直接退出 App；旋转丢当前页与设置分类；间隔输入 42dp / 删除 44dp；底栏选中丸从 `scaleX 0.55` 冒出 | 触感全走 `Feedback.tickToggle`；所有行 ≥56dp、输入/删除/试听按钮 ≥48dp；分类页固定顶部返回栏 + 滚动发丝线，顶部 `←` / 系统返回 / 重按「我的」统一保存并返回目录原滚动位，「我的」/「日历」系统返回统一回主页；`onSaveInstanceState` 保状态；底栏收口至 `Motion.navPill`（≥0.95 起） | `DESIGN.md §6 / §7.1 / §8 / §10`、Phase 4a 清单 |

---

## 4. 构建与测试证据

### 4.1 迭代构建（`~/workspace/tools/build_loop.sh`）

```text
=== attempt 1 ===
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect UP-TO-DATE
> Task :app:assembleDebug

BUILD SUCCESSFUL in 1m 22s
31 actionable tasks: 4 executed, 27 up-to-date
LOOP_SUCCESS
```

### 4.2 Clean 验收构建（`gradle clean assembleDebug`）

```text
> Task :app:clean
...
> Task :app:dexBuilderDebug
> Task :app:mergeProjectDexDebug
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug

BUILD SUCCESSFUL in 1m 31s
32 actionable tasks: 32 executed
```

### 4.3 单元测试（`ScheduleTest` + `CoreTest`）

```text
ScheduleTest: 8 checks passed
CoreTest: 183 checks passed
```

### 4.4 静态规范复核

- 硬编码色值：`grep -rn "0x[0-9A-Fa-f]\{6,8\}" app/src/main/java/ | grep -v "Theme\.java"` 仅命中 `Alarms.java:13` 与 `ReminderReceiver.java:21` 的 `PendingIntent` 标志位 `0x04000000`，零颜色硬编码。
- `MainActivity` 开关触感：`grep -rn "performHapticFeedback" app/src/main/java/com/example/reviewreminder/MainActivity.java` 零命中，100% 走 `Feedback`。
- `AlertDialog`：零新增。

---

## 5. `DESIGN.md §12` 与 `§11` Break-UI 矩阵逐项结论（Phase 4a 范围）

### 5.1 `DESIGN.md §12` 验收清单

1. **连续曲率与真圆豁免**：**通过**（`applyInsetRipple` 对 `SquircleDrawable` 复用 `asMask()`，对正圆 `+` 按钮、日历圆环/圆盘/点标均保持 `Theme.oval` 正圆豁免）。
2. **令牌来自 `Theme` 并同步 `DESIGN.md`**：**通过**（清除 `MainActivity` 中 20sp / 28sp 裸字号，`DESIGN.md` 同提交同步）。
3. **每屏至多一个实心松绿、无卡套卡、内容层无玻璃**：**通过**（主页仅焦点卡一个 `primaryButton`；日历与「我的」均无双主按钮；全部白卡/分组单层无嵌套）。
4. **空状态与指示器上限**：**通过**（主页无任务/全完成给「去录词」、日历选中日空态给「回到今天/去录词」；100+ 轮任务走 `ProgressLine` + `第 X / N 轮`）。
5. **按压反馈、Notice、字段内联、触控 ≥48dp、`tnum`**：**通过**（`create()`/`renameTask()` 升级为 `setFieldError`；全部图标/胶囊/文本按钮/日期格/时间胶囊达 48dp；全部数字/日期/计数 `tnum`）。
6. **`clean assembleDebug` + 单元测试 + §11 核查**：**编译与单测通过；360/800dp 模拟器截图待 ThinkPad 补拍**。
7. **文档同步**：**通过**（`DESIGN.md` 与 `docs/ui-refactor-plan.md` 同步更新）。

### 5.2 `DESIGN.md §11` Break-UI 核查（代码走查 + 数值核算）

| 维度 | 核查项 | 数值/代码证据 | 结论 |
|---|---|---|---|
| 极端文案 | 40 字词组名（主页焦点卡/待复习行/之后安排/日历日程） | 焦点卡 `T_TITLE` `maxLines=2` `END`；`ui.item` 与 `agendaRow` 标题 `maxLines=2` `END`；右侧 `dueLabel` 与 `when()` `singleLine` 不被挤掉 | 代码通过（待补拍） |
| 极端文案 | 100+ 轮任务（主页焦点卡 / 次行 / 详情 Sheet） | `stageProgress` 当 `total > 10` 切换 `ProgressLine(minWidth 48dp)` + `第 X / N 轮`（`singleLine`、`tnum`），360dp @ 1.3× 卡片内宽 280dp − 标签 ~135dp − 12dp = 133dp 进度线，零溢出 | 代码通过（待补拍） |
| 极端文案 | 9999 统计数字（我的） | `stat()` 采用 `T_TITLE`（24sp `tnum` `maxLines=1`），360dp @ 1.3× 每列宽 93.3dp，`9999` 占 ~72dp，无折行溢出 | 代码通过（待补拍） |
| 极端状态 | 0 任务 / 仅已完成 / 日历无记录 / AI 0 配置 | 全部走 `ui.empty`（`INK_2` 可读说明 + 48dp 下一步按钮） | 代码通过（待补拍） |
| 极端环境 | 360dp / 800dp 与横屏 | `WordUi.Column` 限制阅读最大宽 600dp 居中；`MainActivity` `onSaveInstanceState` 旋转不丢当前页/设置分类/选中日期；日历头宽核算 276dp ≤ 292dp；音效试听双胶囊按 `1f:1.14f` 权重分配防 1.3× 截断 | 代码通过（待补拍） |
| 极端环境 | 字体缩放 1.3× | 底栏标签 `WRAP_CONTENT` + `minHeight 56dp` 不裁切；日历时钟列 `minWidth 52dp + WRAP_CONTENT` 不换行；热力图摘要与图例分两行不挤压 | 代码通过（待补拍） |
| 极端环境 | 减动效 / 触感关 / 系统深色 | `Motion.navPill` / `rotate` / `layout` 均有 `!enabled` 即时分支；全触感走 `Feedback` 遵循 `haptic` 偏好；`setForceDarkAllowed(false)` + 浅色系统栏护航系统深色模式 | 代码通过（待补拍） |

---

## 6. 决策记录

1. **`INK_3` 对比度治理**：`#959B97` 在白底上对比度仅 2.89:1，不符合 `DESIGN.md §2`「禁止用 `INK_3` 承载必须读到的内容」。本阶段统一把 `ui.item` 副标题与尾注、`ui.switchRow` 说明、`ui.empty` 原因说明、热力图摘要/图例、日历完成时间/日程副标题升级为 `Theme.INK_2`（6.36:1），`INK_3` 仅留作占位符、未选中图标、非本月淡化日期、箭头装饰与脚注。
2. **紧凑胶囊 48dp 触控热区方案**：新增 `Theme.applyInsetRipple` 与 `WordUi.actionPill` / `quietActionPill`，保持视觉高度 36dp 不显臃肿的同时提供真实 48dp 触控边界，且外层仍是 `RippleDrawable`，与 `Motion.press` 零冲突。
3. **「我的」系统返回统一回主页**：移除历史遗留的 `confirmExit()`（「保存设置并退出？」——因所有设置分类离开时已自动保存，该弹窗既冗余又打断导航预期），使「日历」与「我的」按系统返回一致回到「主页」，分类页按顶部 `←`、系统返回与重按「我的」三路统一回到「我的」目录原滚动位。
4. **设置分类固定顶部返回栏**：将分类页顶栏从滚动体 `content` 提升至 `root` 顶部的 `categoryBar`（配合滚动发丝线），保证长设置页（复习计划 / AI）滚动到底部时返回入口与当前位置依然常驻可见。

---

## 7. 待 ThinkPad 模拟器补拍清单（Phase 4a，360dp & 800dp）

1. 主页（含到期焦点卡 + 次行 + 之后安排 + 已完成展开/折叠态；以及 100+ 轮任务焦点卡）。
2. 主页空态（0 任务 / 全完成）与「新建任务」Sheet 内联字段错误态。
3. 日历（今天且选中双圈靶心、选中他日+今天空心环、待复习实心点 vs 已完成空心环 + 底部图例、选中日空态）。
4. 「我的」页（统计 24sp `tnum`、热力图双行摘要与图例）与「复习计划」/「声音与触感」设置分类（固定顶栏滚动发丝线、48dp 触控控件、1.3× 字体缩放）。

---

## 8. 红线声明

- **未改数据层与复习语义**：`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`Mastery`、`WrongBook` 零改动；相对时间仅改文案呈现不改调度计算；间隔快照不可变。
- **未加第三方依赖**：`app/build.gradle` 零变更，保持纯 Java Views 零依赖。
- **未改纸墨视觉身份**：纸色 `#F6F5F1`、墨色、松绿强调、衬线词头、Medium 标题全部保持；令牌仅取自 `Theme.java`；弹窗只走 `Sheet`，动效只走 `Motion`，触感只走 `Feedback`。
- **未制作 release APK、未改版本号、未改/未提交 `local.properties`**。
