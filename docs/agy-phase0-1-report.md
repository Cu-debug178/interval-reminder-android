# 温故（IntervalReminder）UI/交互重构阶段报告 — Phase 0 & Phase 1

- **执行日期**：2026-12-11
- **基线提交**：`b9eba38`（`main`，v0.9.0 / versionCode 18）
- **本次范围**：仅执行 `docs/ui-refactor-plan.md` 的 **Phase 0（基线）** 与 **Phase 1（基础层）**，不涉及 Phase 2（手势完成度 / Sheet 拖拽）、Phase 3（AI 骨架屏 / 空状态）、Phase 4–5 与深色模式。
- **执行环境**：Linux 无 KVM 环境（`$ANDROID_HOME=/home/hatch/workspace/tools/android-sdk`，未安装模拟器与 AVD 镜像）；使用 `~/workspace/tools/build_loop.sh` 本地离线仓库构建，不改且不提交 `local.properties`。

---

## 1. 提交清单（本地提交，未推送）

| 阶段 | 提交哈希 | 提交说明 | 推送状态 |
|---|---|---|---|
| Phase 0 | `bd5f9e4` | `docs: verify v0.9.0 baseline and sync motion table (phase 0)` | 本地已提交，未推送（由编排者负责） |
| Phase 1 | 本报告随 Phase 1 一并提交 | `style: continuous-curvature corners and foundation fixes (phase 1)` | 本地提交，未推送（由编排者负责） |

---

## 2. 改动文件清单及改动要点

### Phase 0（3 个文件）

| 文件 | 改动要点 |
|---|---|
| `README.md` | 同步「动效」表到代码现值：按钮按下 90ms / 回弹 210ms、进入 240ms（ease-out）/ 退出 120ms（ease-in）、底部面板 Sheet 滑入 280ms、词卡切换退出 120ms / 进入 240ms、折叠展开 220ms。 |
| `README.en.md` | 同步英文版 `Motion and Accessibility` 动效表与中文版保持一致。 |
| `docs/ui-refactor-plan.md` | 勾选 Phase 0 动效表同步项，注明基线构建+单元测试证据及「截图基线待 ThinkPad 补」。 |

### Phase 1（21 个代码/文档文件 + 本报告）

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/Theme.java` | ① 新增单一实现 `SquircleDrawable`（~60% 平滑度精确 G2 连续曲率轮廓：`onBoundsChange` 缓存 `Path`、`draw` 零分配、`asMask()` 供 `RippleDrawable` 精确同轮廓裁剪、`getOutline` 用圆角矩形保证 API 23–35 `setClipToOutline` 硬件裁剪、半径 ≤6dp 保持普通圆弧、窄胶囊自动退回平滑半圆）；② `shape()` / `topRounded()` 切换为 `SquircleDrawable`（返回 `Drawable`），`oval()` 保持 `GradientDrawable.OVAL`（真圆豁免）；③ 按 `DESIGN.md §3` 上调半径：`RADIUS_CARD` 18→20、`RADIUS_GROUP` 16→18、`RADIUS_BUTTON` 14→16、`RADIUS_FIELD` 12→14、`RADIUS_CHIP` 10→12、`RADIUS_SHEET` 24→26；④ 收敛全部硬编码色值到令牌：`NOTICE_BG/FG/OK_ICON/ERR_ICON`、`BRANCH_INK/SOFT`、`MAP_SHADOW`、`DRAW_PURPLE/DRAW_PALETTE`、`BADGE_SCRIM`、`RIPPLE_DANGER`；⑤ 补充动效时长令牌（`PRESS_DOWN_MS=90`、`SPRING_BACK_MS=200`、`SHAKE_MS=260`）及 `Theme.tnum(TextView)` 辅助方法。 |
| `app/src/main/java/com/example/reviewreminder/Motion.java` | 新增 `shake(View)`（260ms 水平轻抖，`WeakHashMap` 防重入漂移，尊重减动效）；收敛命名原语 `pressDown`（90ms）、`pressUp`（210ms）、`springBack`（200ms EASE_OUT）、`fadeOut`（短 EASE_IN 淡出）、`slideX`（240ms 滑块平移）；`count()` 内强制应用 `Theme.tnum`。 |
| `app/src/main/java/com/example/reviewreminder/StageDots.java` | 新增 `MAX_DOTS = 10`；保持正圆绘制（豁免超椭圆）；当调用方仍以 `total > 10` 构造时触发兜底钳制——压缩为 10 点比例映射阵 + 右侧 `tnum` 数字 `done/total`（预配置 Paint、绘制期零分配，100+ 轮不溢出）。 |
| `app/src/main/java/com/example/reviewreminder/Segmented.java` | 标签行高 `36dp → 42dp`，总高达到 `48dp`（含上下 3dp 轨道内边距，并设 `minHeight = 48dp`）；滑块圆角保持同心 `RADIUS_FIELD - 3`（14−3=11dp）；5 项分段横向内边距缩为 4dp 防 360dp / 1.3× 字体下截断；文字应用 `Theme.tnum`；滑块动画改走 `Motion.slideX`。 |
| `app/src/main/java/com/example/reviewreminder/WordUi.java` | 适配 `Theme.shape` 返回 `Drawable`（`bg()` 与 `check()` 复选框改用 5 参重载）；`dangerTextButton` 涟漪色改用 `Theme.RIPPLE_DANGER`；新增 `stageProgress(total, done, alert)`：≤10 轮返回 `StageDots`，>10 轮切换为 `ProgressLine` + 「第 X / N 轮」（`tnum`，逾期陶红）。 |
| `app/src/main/java/com/example/reviewreminder/Notice.java` | 全部硬编码色值切换至 `Theme.NOTICE_BG / NOTICE_FG / NOTICE_OK_ICON / NOTICE_ERR_ICON`；圆角改用 `Theme.RADIUS_BUTTON`（16dp）；退出动画收敛到 `Motion.fadeOut`。 |
| `app/src/main/java/com/example/reviewreminder/WordMapView.java` | `BRANCH_INK` / `BRANCH_SOFT` 指向 `Theme.BRANCH_INK / BRANCH_SOFT`（单一来源）；节点投影硬编码色 `0x121B2220` 改用 `Theme.MAP_SHADOW`。 |
| `app/src/main/java/com/example/reviewreminder/RelationActivity.java` | 词组预览 chip 分支色改为直接引用 `Theme.BRANCH_INK / Theme.BRANCH_SOFT`。 |
| `app/src/main/java/com/example/reviewreminder/DrawingActivity.java` | 画笔色板改用 `Theme.DRAW_PALETTE`（保留紫色画笔作为绘画内容色）。 |
| `app/src/main/java/com/example/reviewreminder/ImportActivity.java` | 照片缩略图删除按钮底圆硬编码色 `0xB31B2220` 改用 `Theme.BADGE_SCRIM`。 |
| `app/src/main/java/com/example/reviewreminder/MainActivity.java` | 首页焦点卡及任务详情 Sheet（有词/无词两处）将 `StageDots` 改用 `ui.stageProgress(...)`，100+ 轮自动切换进度线+轮次文案；补齐焦点卡轮次/词数掌握度与热力图摘要的 `tnum`。 |
| `app/src/main/java/com/example/reviewreminder/PlanDetailActivity.java` | 头部轮次超过 `StageDots.MAX_DOTS`（10）时不渲染圆点行，直接复用紧随其后的「第 X / N 轮」`tnum` 文本与 `ProgressLine`（逾期时进度线着陶红）；补齐创建日期与提醒元数据 `tnum`。 |
| `app/src/main/java/com/example/reviewreminder/PlansActivity.java` | 5 个计划状态筛选 chip 补齐 `Theme.tnum` 并将圆角硬编码 `12` 改为 `Theme.RADIUS_CHIP`；清理未使用的 `GradientDrawable` 导入。 |
| `app/src/main/java/com/example/reviewreminder/CreateActivity.java` | 删除重复 `nudge(View)` 实现与 `ObjectAnimator` 导入，改为调用 `Motion.shake(sentence)`。 |
| `app/src/main/java/com/example/reviewreminder/ExampleActivity.java` | 删除重复 `nudge(View)` 实现与 `ObjectAnimator` 导入，改为调用 `Motion.shake(exampleInput)`。 |
| `app/src/main/java/com/example/reviewreminder/SpellingActivity.java` | 删除重复 `nudge(View)` 实现与 `ObjectAnimator` 导入，改为调用 `Motion.shake(answerInput)`；补齐完成页统计数字 `Theme.tnum`。 |
| `app/src/main/java/com/example/reviewreminder/ReviewActivity.java` | 复习卡按压、回弹、保存失败回弹及「忘记」提示胶囊淡出收敛到 `Motion.pressDown / pressUp / springBack / fadeOut`（未改手势阈值与拖拽逻辑，留待 Phase 2）。 |
| `app/src/main/java/com/example/reviewreminder/WordEditorActivity.java` | 逐卡校对页顶部计数 `x / N 张` 补齐 `Theme.tnum`。 |
| `app/src/main/java/com/example/reviewreminder/WrongBookActivity.java` | 错题本概览数字、待掌握摘要、状态筛选计数 chip、连续独立正确 `x/2` 记录与「错误 N 次」chip 统一补齐 `Theme.tnum`。 |
| `DESIGN.md` | 同步 §2 新增色值令牌与绘画内容色例外说明、§3 连续曲率现行半径表与同心嵌套数值、§6 `Segmented` 48dp 现状、§8 `Motion.shake` 状态。 |
| `docs/ui-refactor-plan.md` | 勾选 Phase 1 六项任务并标注模拟器放大截图与 NativeSmoke 待 ThinkPad 补测。 |

---

## 3. Before / After 对照表

| 项 | Before（v0.9.0 基线） | After（Phase 0 + Phase 1） | 依据 |
|---|---|---|---|
| 圆角轮廓 | 全部使用 `GradientDrawable` 普通圆弧，直线与圆弧接口曲率突变 | `Theme.SquircleDrawable` 精确 G2 连续曲率轮廓（~60% 平滑度），Path 按 bounds 缓存；`applyRipple` 复用同轮廓 mask；半径上调一档（20/18/16/14/12/26）；真圆（圆点/oval/开关/进度线）与 ≤6dp 小圆角豁免 | `DESIGN.md §3` |
| `StageDots` 上限 | 无上限，100 轮自定义间隔宽度线性溢出 | 调用点（首页焦点卡、任务详情 Sheet、计划详情）在 `total > 10` 时切换为 `ProgressLine` + 「第 X / N 轮」；`StageDots` 内部兜底钳制为 10 点阵 + `done/total` 数字 | `DESIGN.md §5` |
| `Segmented` 触控高度 | 标签行 36dp + 上下 3dp = 总高 42dp（低于 48dp） | 标签行 42dp + 上下 3dp = 总高 48dp（`minHeight = 48dp`）；滑块圆角同心 11dp（14−3）；5 选项（语速）减侧边距为 4dp 防 360dp 截断 | `DESIGN.md §6 / §10` |
| 硬编码色值 | `Notice`、`WordMapView`、`DrawingActivity`、`ImportActivity`、`WordUi` 散落 10+ 处十六进制色值 | 全库非 `Theme.java` 零硬编码色值（仅余 `Alarms`/`ReminderReceiver` 的 `PendingIntent` 标志位 `0x04000000`）；绘画紫色笔明确登记为 `Theme.DRAW_PURPLE` 内容色 | `AGENTS.md 工程规则 2`、`DESIGN.md §2` |
| 动效收口与错误轻抖 | 3 处完全重复的 `nudge()` 轻抖；`ReviewActivity`/`Notice`/`Segmented` 散写多处裸 `.animate()` | `Motion.shake(view)` 统一 3 处轻抖并防重入漂移；新增 `pressDown`/`pressUp`/`springBack`/`fadeOut`/`slideX` 收敛散写时长与曲线；`README.md` 动效表同步现值 | `SKILL.md §0 / §1`、`DESIGN.md §8` |
| 等宽数字（`tnum`） | 部分统计与计数器缺失 `tnum`（拼写完成页统计、热力图摘要、错题本概览与计数、逐卡校对计数、首页焦点卡轮次等） | 新增 `Theme.tnum`，`Motion.count` 自动启用 `tnum`，补齐拼写/热力图/错题本/首页/计划/校对/分段数字等宽 | `DESIGN.md §2 / §10` |

---

## 4. 共用层调用点核对范围

- **`Theme.shape` / `Theme.topRounded` / `Theme.oval` / `WordUi.bg`**：全库 `grep` 共 50+ 调用点。除 `WordUi.bg` 与 `WordUi.check`（原声明为 `GradientDrawable`，已顺畅调整为 `Drawable` 及 5 参重载）外，所有业务页面调用点零改动；`Theme.oval` 保持 `GradientDrawable.OVAL`，所有圆点/图标光环/无边界圆形涟漪/日历圆环均未误改为超椭圆。
- **`StageDots`**：全库 `grep` 全部 7 处调用点——3 处为固定 5 级掌握度（`ReviewActivity`、`PlanDetailActivity` 词表、`WrongBookActivity`），保持 `StageDots`；4 处为任务轮次（`MainActivity` 首页焦点卡 + 任务详情 Sheet 两处、`PlanDetailActivity` 头部），均已适配 `total > 10` 切换。
- **`Segmented`**：全库 `grep` 全部 8 处使用点（主页已完成 4 项、自定义间隔单位 3 项、卡片正面 3 项、默认拼写 3 项、AI 供应商 3 项、自由练习范围 3 项、系统语音弹窗语速 5 项、朗读设置页语速 5 项）；确认子 View 顺序（0=`thumb`、1=`labels`）与 `NativeSmokeTest.java:228` 兼容。
- **`Motion`**：全库 `grep` 全部 `ObjectAnimator` / `nudge(` 调用点（3 处已合并）；核对 `ReviewActivity`、`Notice`、`Segmented` 的 `.animate()` 收口均保留 `setStartDelay(0)` 与减动效直落终态不变量。

---

## 5. 构建与测试证据

### 5.1 基线构建与单元测试（Phase 0，commit `b9eba38`）

- 构建命令：`source ~/workspace/tools/android-env.sh && ~/workspace/tools/build_loop.sh`
- 构建结果：
  ```text
  === attempt 1 ===
  > Task :app:packageDebug UP-TO-DATE
  > Task :app:createDebugApkListingFileRedirect UP-TO-DATE
  > Task :app:assembleDebug UP-TO-DATE

  BUILD SUCCESSFUL in 25s
  31 actionable tasks: 31 up-to-date
  LOOP_SUCCESS
  ```
- 单元测试输出：
  ```text
  === ScheduleTest ===
  ScheduleTest: 8 checks passed
  === CoreTest ===
  CoreTest: 183 checks passed
  ```

### 5.2 Phase 1 构建与单元测试（修改完成后）

- 构建命令：`source ~/workspace/tools/android-env.sh && ~/workspace/tools/build_loop.sh`
- 构建结果：
  ```text
  === attempt 1 ===
  > Task :app:packageDebug
  > Task :app:createDebugApkListingFileRedirect UP-TO-DATE
  > Task :app:assembleDebug

  BUILD SUCCESSFUL in 1m 7s
  31 actionable tasks: 4 executed, 27 up-to-date
  LOOP_SUCCESS
  ```
- Debug APK 路径：`app/build/outputs/apk/debug/app-debug.apk`（1.2M）
- 单元测试输出：
  ```text
  === ScheduleTest ===
  ScheduleTest: 8 checks passed
  === CoreTest ===
  CoreTest: 183 checks passed
  ```
- 硬编码色值复查：`grep -rn "0x[0-9A-Fa-f]\{6,8\}" app/src/main/java/ | grep -v "Theme\.java"` 仅命中 `Alarms.java:13` 与 `ReminderReceiver.java:21` 的 `PendingIntent` 标志 `0x04000000`，零颜色硬编码残留。

---

## 6. 与 `docs/ui-refactor-plan.md` 清单逐项对照

| 阶段 | 计划条目 | 状态 | 说明 |
|---|---|---|---|
| Phase 0 | 模拟器截取 v0.9.0 全页面基线（360dp / 800dp） | 未完成（待补） | **截图基线待 ThinkPad 补**：当前执行机无 KVM 且未安装 Android 模拟器镜像；已用 `assembleDebug` + `ScheduleTest` 8/8 + `CoreTest` 183/183 作为基线证据。 |
| Phase 0 | 同步 `README.md` 动效表到代码现值 | 已完成 | 已同步 `README.md` 与 `README.en.md`（commit `bd5f9e4`）。 |
| Phase 1 | 连续曲率圆角（`Theme` 单一实现、Path 缓存、涟漪 mask 同轮廓、半径上调、真圆豁免） | 已完成 | `Theme.SquircleDrawable` 落地，半径 20/18/16/14/12/26，真圆全部保留；视觉放大对比截图待 ThinkPad 补。 |
| Phase 1 | `StageDots` 上限（total >10 调用点改 `ProgressLine` + 文案、组件内兜底钳制） | 已完成 | 覆盖首页焦点卡、任务详情 Sheet、计划详情，及 `StageDots` 内部 10 点+数字兜底。 |
| Phase 1 | `Segmented` 触控（标签 36→42dp、总高 ≥48dp、同心半径、5 标签 360dp 核对） | 已完成 | 总高 48dp、滑块 11dp 同心；5 选项语速控件 360dp 宽度核算为 62.8dp/项（含 4dp 内边距可宽裕容纳 `1.15×`）；计划筛选 5 标签为可横滑 chip 栏无截断。 |
| Phase 1 | 色值登记（`Notice`、`WordMapView` 分支色、手绘笔色进 `Theme` 并更新 `DESIGN.md`） | 已完成 | 全库零色值硬编码残留，`DESIGN.md §2` 已同步更新。 |
| Phase 1 | `Motion` 收口（`Motion.shake` 合并 3 处轻抖 + 散写回弹/淡出收进 `Motion`） | 已完成 | 3 处 `nudge` 合并为 `Motion.shake`；`pressDown/pressUp/springBack/fadeOut/slideX` 收口完成。 |
| Phase 1 | `tnum` 补齐（复习/拼写/统计/热力图等统一 `tnum`） | 已完成 | 新增 `Theme.tnum`，`Motion.count` 内强制开启，补齐各屏计数/统计/日期。 |
| Phase 1 验收 | `assembleDebug` + 三套测试 + 模拟器对比截图 | 部分完成 | `assembleDebug`、`ScheduleTest`、`CoreTest` 全绿；`NativeSmoke` 仪器测试与 360/800dp 放大圆角对比截图待 ThinkPad 模拟器补跑。 |

---

## 7. 自检清单（`SKILL.md §8` & `DESIGN.md §12`）

### 交互技能 `SKILL.md §8`

1. 进入 ease-out、退出更短、时长 90–280ms 带内：**通过**（`pressDown` 90ms、`pressUp` 210ms、`springBack` 200ms EASE_OUT、`fadeOut` 100–180ms EASE_IN、`shake` 260ms EASE、`slideX` 240ms EASE）。
2. 只动 translation/scale/alpha、不从 scale 0 冒出：**通过**（本次新增/收口原语仅操作 `translationX/Y`、`scaleX/Y`、`alpha`）。
3. 按压反馈在 `ACTION_DOWN` 开始、无二次振动：**通过**（`Motion.press` 与 `ReviewActivity` 保留原 `Feedback.press` / `releasePress` 防重振协议）。
4. 动画可打断、松手速度交接、取消能回弹：**通过**（`Motion.shake` / `springBack` / `fadeOut` / `slideX` 均先 `cancel()` 再起新动画，无排队；手势速度交接升级属 Phase 2 范围，本次未回退）。
5. 高频操作未加装饰动画、页内刷新不重播入场：**通过**（未新增高频装饰动画，未改动 `renderAtScroll`）。
6. 减动效分支齐全、手势有等价按钮、触控 ≥48dp：**通过**（全部新增 `Motion` 原语检查 `Motion.enabled()` 并直接落终态；`Segmented` 提升至 48dp）。
7. 加载/空/错三态与布局不跳（`tnum`）：**通过**（本阶段补齐 `tnum` 与 `Motion.shake`；AI 骨架与空状态按钮属 Phase 3）。
8. break-ui 矩阵与模拟器截图：**待 ThinkPad 补测**（代码层已保证 100+ 轮不溢出与 5 标签不截断，实机/模拟器渲染待复核）。

### 视觉清单 `DESIGN.md §12`

1. 连续曲率单一实现、半径偏移、同心嵌套、真圆豁免：**通过**。
2. 色值/字号/间距全走 `Theme`，`DESIGN.md` 同提交同步：**通过**。
3. 主操作唯一、危险陶红、无卡套卡、内容层无玻璃：**通过**（未改纸墨身份与层级）。
4. 圆点 ≤10 规则落地：**通过**（空状态与骨架屏属 Phase 3）。
5. 触控 ≥48dp、`tnum`、错误轻抖统一：**通过**。
6. `assembleDebug` + `ScheduleTest` + `CoreTest`：**通过**（模拟器 360/800dp 截图与 `NativeSmoke` 待 ThinkPad 补）。
7. `DESIGN.md` 与 `README.md` 同步：**通过**。

---

## 8. 决策记录与红线声明

### 执行决策

1. **Squircle 几何选型**：采用精确 G2 三段式（直线→三次贝塞尔过渡→中央圆弧→三次贝塞尔过渡），平滑度 60%（`s = 0.6`），经 Python 数值验证直线接口曲率 `0.0000`、圆弧接口曲率与圆弧精确相等 `1.0000`、`p > xP1 > x2 > x1` 全区间严格有序，无自交、无每帧分配。
2. **`getOutline` 硬件裁剪兼容**：`SquircleDrawable.getOutline()` 使用 `outline.setRoundRect(...)` 而非 `setConvexPath`，原因是在 Android API 23–32 上 `Outline.setConvexPath` 的 `canClip()` 为 `false` 会导致 `WordUi.group().setClipToOutline(true)` 失效；而 `RippleDrawable` 遮罩直接绘制 `SquircleDrawable.asMask()` 的精确 squircle `Path`，因此涟漪裁剪与子 View 裁剪在 API 23–35 均无损生效。
3. **`PlanDetailActivity` >10 轮布局去重**：计划详情页头部在 `StageDots` 下方原本就有「第 X / N 轮」`tnum` 文案与 `ProgressLine`，因此 `total > 10` 时直接隐藏 `StageDots` 并在逾期时为已有 `ProgressLine` 着陶红，避免出现两条重复进度线。

### 红线核查声明

- **未改数据层与复习语义**：`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`Mastery`、`WrongBook` 零改动。
- **未加第三方依赖**：`app/build.gradle` 的 `dependencies { }` 保持为空，纯 Java Views 零依赖未破。
- **未改纸墨视觉身份**：暖白纸面、近黑墨色、唯一松绿强调、衬线词头、Medium 标题全部保持。
- **未制作 release APK、未改版本号**：`versionCode 18` / `versionName '0.9.0'` 未动。
- **未改且未提交 `local.properties`**：已被 `.gitignore` 覆盖，`git status` 干净。

---

## 9. 遗留问题与待 ThinkPad / 真机验证项

1. **待 ThinkPad 模拟器补测（`IntervalReminder_API_35`）**：
   - 补截 v0.9.0 基线全页面截图（360dp / 800dp，存 `tests/output/baseline-v0.9.0/`，可切回 `b9eba38` 截取）。
   - 截取 Phase 1 同屏对比图与连续曲率圆角放大对比图（卡片、主按钮、Sheet 顶部、Segmented 48dp、100 轮自定义计划在首页/任务详情 Sheet/计划详情中的表现）。
   - 安装并运行 `tests/native/` 独立 QA 包的 `NativeSmokeTest`（确认所有断言全绿）。
   - 顺跑 `./build_local.sh`（本机无 `~/Android/local-tools`，在 ThinkPad 上复核离线脚本兼容）。
2. **待真机验证（小米 15，模拟器结论不替代）**：
   - 相机拍照识词、后台通知准点到达、重启后通知恢复、厂商电池策略与真实触控/动画帧感。
3. **后续工作（本次范围外）**：
   - Phase 2（手势完成度：Sheet 下拉拖拽、日历横滑跟随、复习下滑橡皮筋与多指防护、画布 fling、绘图贝塞尔平滑）。
   - Phase 3（AI 静态骨架屏、异步按钮加载态、空状态补下一步、AI 表单内联错误）。
   - Phase 4–5（逐屏对齐、break-ui 全矩阵验证、发布前审阅与版本号提升）。
   - 深色模式：按默认决策本轮不做，留作独立阶段整表重映射 `Theme` 令牌。
