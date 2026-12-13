# 温故（IntervalReminder）UI/交互重构验证报告 — Phase 5（验证与发布门槛）

- **执行日期**：2026-12-12
- **基线与覆盖范围**：覆盖 v0.9.0 基线 `b9eba38` 至 Phase 4b `797ea61` 全量重构（Phase 0–1 `57b3c6a`、Phase 2 `523c3c8`、Phase 3 `55179f7`、Phase 4a `2c8ee3f`、Phase 4b `797ea61`）。
- **本次范围**：执行 `docs/ui-refactor-plan.md` 的 **Phase 5（验证与发布门槛·验证部分）**——构建与测试全核查、`NativeSmoke` 断言与环境评估、`DESIGN.md §11` Break-UI 压测全矩阵、小米 15 真机验证清单、ThinkPad 模拟器总补拍清单、发布门槛核对；仅修复验证阶段新发现的 3 处重构范围内 Break-UI 缺陷；**不制作签名 release APK、不改版本号、不 push**。

---

## 1. 提交信息与本次验证修复（3 项）

| 阶段 | 提交说明 | 推送状态 |
|---|---|---|
| Phase 5 | `test: phase 5 verification — break-ui matrix and release gates (phase 5)` | 本地单提交（本报告随同提交），不 push |

### 验证中发现并修复的 3 项 Break-UI 缺陷

| 文件 | 发现的问题（对应 `DESIGN.md §11`） | 修复内容 |
|---|---|---|
| `app/src/main/java/com/example/reviewreminder/Sheet.java` | ① **系统深色模式 / OEM Force Dark**：`WordUi.systemBars` 已在 Activity 窗口设置 `setForceDarkAllowed(false)`，但 `Sheet` 的独立 `Dialog` 窗口漏设，HyperOS / MIUI 强制暗黑下可能将底部面板反色；② `Sheet.item(..., detail, ...)` 副文案走默认 `INK_3`（2.89:1）；③ `Sheet.addButton` 设 `maxLines=1` 但缺 `TruncateAt.END`，360dp @ 1.3× 长按钮文案会被硬截断字形。 | ① 在 `Sheet` 构造的 `Window` 配置中补充 `if (Build.VERSION.SDK_INT >= 29) w.getDecorView().setForceDarkAllowed(false);`；② 副文案升级 `Theme.INK_2`（6.36:1）；③ `addButton` 补充 `setEllipsize(TextUtils.TruncateAt.END)`。 |
| `app/src/main/java/com/example/reviewreminder/ReviewActivity.java` | **极端文案 · 空释义**：词卡 `chinese` 为空字符串时，中译英模式下正面呈现一片空白，英译中揭晓后背面无可见文本，用户无法分辨是否已翻面。 | 当中文释义为空时显示 `「暂无中文释义（长按可补充）」`（`Theme.INK_2`、`Theme.HEADLINE_SIZE`），不改变任何数据层或复习语义。 |
| `app/src/main/java/com/example/reviewreminder/SpellingActivity.java` | **极端文案 · 空释义**：拼写词卡 `chinese` 为空时卡片正文空白，缺少提示。 | 当中文释义为空时显示 `「暂无中文释义（可点朗读听词拼写）」`（`Theme.INK_2`、`Theme.T_HEADLINE`），不改变拼写判定规则。 |

---

## 2. 构建、单元测试与 `NativeSmoke` 核查

### 2.1 Clean 构建与单元测试证据

```text
> Task :app:clean
...
> Task :app:dexBuilderDebug
> Task :app:mergeProjectDexDebug
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug

BUILD SUCCESSFUL in 1m 40s
32 actionable tasks: 32 executed
ScheduleTest: 8 checks passed
CoreTest: 183 checks passed
NATIVESMOKE_COMPILE_OK
```

### 2.2 `NativeSmokeTest` 编译、断言逐行审计与待 ThinkPad 补跑说明

- **编译验证**：使用 `javac -cp "$CLS:$ANDROID_HOME/platforms/android-35/android.jar" tests/native/java/com/example/reviewreminder/NativeSmokeTest.java` 验证 **零编译错误（`NATIVESMOKE_COMPILE_OK`）**。
- **为什么本机未运行 `NativeSmoke` 仪器测试与 `./build_local.sh`**：
  1. 本机无 `/dev/kvm`（`ls: cannot access '/dev/kvm': No such file or directory`）且未安装 Android `emulator` 镜像；`adb devices` 连接设备列表为空。
  2. `./build_local.sh` 依赖 `/home/cudebug/Android/local-tools`（`aapt` / API 23 `android.jar` / `apksigner`），本机该目录不存在。
  - 以上两项如实登记为 **待 ThinkPad 模拟器（`IntervalReminder_API_35`）补跑**，不伪造通过结论。
- **本轮 Phase 0–4b 断言兼容性审计**：
  - 逐行核对 `NativeSmokeTest.java` 全部 264 行的文案查找、无障碍描述与反射字段：
    - `MainActivity`：`setupDialog` / `advanceSetup` / `setupStep`、`"返回设置目录"`（固定顶栏返回图标 `contentDescription`）、`"今天完成"`、`"当天没有计划或完成记录"`、`"完成第 1 轮"`、`"完成 1 轮"` 前缀、`"试听：记得"` / `"试听：忘记了"`、`"默认复习间隔"` / `"自定义间隔"` / `"启用第 8 轮"`、`"额外拼写本轮忘记的单词"` / `"复习后为忘记的词补充例句"`、`"添加提醒时间段"` / `"只在选择的时段内提醒"`、`"揭晓答案时自动朗读单词和例句"` / `"到期通知使用声音"`、`"yyyy年M月d日"` / `"下个月"` —— **全部保留未破坏**。
    - `ImportActivity` / `WordEditorActivity` / `WrongBookActivity` / `SpellingActivity` / `ExampleActivity` / `CreateActivity` / `SpeechSettings`（`dialog`/`rate`/`save`/`cancel` 及 `Segmented` 子视图索引 `getChildAt(1)`）/ `Feedback` —— **全部保留未破坏**。
  - **结论：本轮 Phase 0–4b 未引入任何需要修改的 `NativeSmokeTest` 文案/结构破坏**（故未改动 `NativeSmokeTest.java`）。
- **需提前告知 ThinkPad 跑测者的既有 v0.9.0 基线漂移（非本轮重构引入，基线 `b9eba38` 已存在）**：
  1. `NativeSmokeTest.java:58, 139`：检查首页 `"Lesson 1"` / `"打开校对"` / `"任意复习"`（v0.9.0 提交 `3942d47` 已从首页移除内置 Lesson 1 入口）。
  2. `NativeSmokeTest.java:92, 130`：检查 `"拍摄单词照片"`（v0.9.0 基线 `b9eba38` 已改为 `"拍摄单词或关系图照片"`）。
  3. `NativeSmokeTest.java:97-110, 129, 135, 220`：点击 `ReviewActivity` 的 `"显示答案"` / `"记得"` / `"忘记了"` 按钮并读取旧 `field("tts")` 与 `"朗读单词"` TextView（v0.9.0 基线 `b9eba38` 已改为手势卡片流 + `SpeechManager` + 顶部 `speakTop` 图标按钮）。
  - 建议 ThinkPad 补跑时记录该 3 处 v0.9.0 历史测试脚本陈旧点，另行安排测试脚本升级，不回退 v0.9.0 沉浸式复习体验。

### 2.3 全库静态规范与冻结文件零改动核查

- **冻结文件验证（`git diff --name-only b9eba38 -- ...`）**：`app/build.gradle`、`AndroidManifest.xml`、`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`SpellingSession`、`Mastery`、`WrongBook`、`BackupManager`、`ReminderReceiver`、`RestoreReceiver`、`WordGraph`、`Words`、`AiPrompts`、`AiSettings`、`AiSecrets` **全部 0 字节改动**。
- **硬编码色值**：非 `Theme.java` 全库 0 处颜色硬编码（仅余 `Alarms`/`ReminderReceiver` 的 `0x04000000` `FLAG_IMMUTABLE`）。
- **触感收口**：全库 `performHapticFeedback` 仅命中 `Feedback.java`。
- **旧错误气泡 & AlertDialog & 不定长转圈**：`EditText.setError` 0 处；`AlertDialog` 0 处；不定长 `ProgressBar` 0 处（仅余 `WordUi.progress(percent)` 确定进度条）；业务页裸 `.animate().setDuration` 0 处。

---

## 3. Break-UI 压测矩阵全项记录（`DESIGN.md §11`）

> 说明：因本机无 KVM，每项均以代码走查 + 精确 dp/sp/对比度/手势路径核算给出工程结论，并标明哪些项在 ThinkPad 模拟器上做最终视觉复核（`通过` = 代码与数值已完备待视觉抽检；`已修` = 本轮/Phase 5 发现并修复；`待补验` = 需依赖真实图形/设备运行确认）。

### 3.1 极端文案（7 项）

| # | 压测项 | 覆盖页面 | 截断/溢出/可达性核查证据 | 结论 |
|---|---|---|---|---|
| C1 | 超长英文词（`pneumonoultramicroscopicsilicovolcanoconiosis`，45 字符） | 复习/拼写纠错/义项/例句/造句/校对/计划详情/错题本 | 6 个模态页与 `WordEditor` 全部采用 `Theme.headwordSize(text, maxSp)`（>32 字降至 20–22sp），360dp 卡片内宽 272dp 可两行完整容纳无裁切；`PlanDetailActivity` 词表行 `enView` 改用 `WordUi.weight()` + `maxLines=2` 不挤掉右侧错词徽标；主操作钉底可达 | 已修（Phase 4b），待补拍 |
| C2 | 超长中文释义（100+ 字） | 复习/拼写/翻译/校对/计划详情 | `ReviewActivity` 主卡嵌套滚动且新增 `atScrollTop`（`scrollY==0`）守卫，向下读完长释义回滚不误触下滑忘记；`SpellingActivity` >36 字自动由 `T_TITLE` 降档 `T_HEADLINE` 且可滚；`TranslationActivity` 主动作 `ui.pinPair` 钉底不随长内容滚出屏；全部主操作可达 | 已修（Phase 4b），待补拍 |
| C3 | 单字母词（`a` / `I`） | 复习/拼写/义项/例句/造句/词表 | `Theme.headwordSize` 对短词保留 `maxSp`（32–40sp），`Gravity.CENTER` 居中且主卡具 `minHeight`（156–320dp），点击热区覆盖整张卡片或 48dp+ 整行，无热区塌缩 | 通过（待补拍） |
| C4 | 空释义（`chinese == ""`） | 复习/拼写/校对/词表 | Phase 5 修复 `ReviewActivity` 与 `SpellingActivity` 空释义空白态，分别展示 `「暂无中文释义（长按可补充）」` 与 `「暂无中文释义（可点朗读听词拼写）」`；`WordEditorActivity` 原已展示占位文案；不阻塞复习/拼写流程 | **已修（Phase 5）**，待补拍 |
| C5 | 100+ 轮计划 | 主页焦点卡/次行/任务详情 Sheet/计划详情/自定义间隔设置 | `total > 10` 时首页焦点卡与详情 Sheet 经 `WordUi.stageProgress` 自动切 `ProgressLine`（minWidth 48dp）+ `第 X / N 轮`（`singleLine` + `tnum`），`StageDots` 内部亦钳制 10 点+数字；`PlanDetailActivity` 隐藏 `StageDots` 仅留进度线+数字；360dp @ 1.3× 进度线仍有 ~133dp，零溢出 | 已修（Phase 1 & 4a），待补拍 |
| C6 | 9999 次错误计数 / 统计大数字 | 错题本 / 我的统计 / 计划详情 | `WrongBookActivity` 概览采用 `T_DISPLAY`（30sp `tnum`），行内芯片 `错误 9999 次` 用 `WRAP_CONTENT` + `tnum`；「我的」3 列统计改为 `T_TITLE`（24sp `tnum` `maxLines=1`），360dp @ 1.3× 每列 93.3dp、`9999` 占 ~72dp 无折行 | 已修（Phase 4a & 4b），待补拍 |
| C7 | 40 字词组名 | 主页/日历/全部计划/计划详情/错题本/复习完成页 | 主页焦点卡、`ui.item`、日历 `agendaRow`、书架卡（已去除 184dp 固定高度）、详情与错题分组头均支持 `maxLines=2` + `TruncateAt.END`，右侧 `dueLabel` / 时钟列 `singleLine` 不被挤出屏 | 已修（Phase 4a & 4b），待补拍 |

### 3.2 极端状态（6 项）

| # | 压测项 | 覆盖页面 | 核查证据（为什么空 + 下一步 + 恢复路径） | 结论 |
|---|---|---|---|---|
| S1 | 0 个任务 / 全部已完成 | 主页 / 全部计划 / 混合训练 | 统一 `ui.empty`（`INK_2` 说明 + 48dp「去录词」直达 `ImportActivity`） | 通过（待补拍） |
| S2 | 0 个错词 / 0 词汇关系 / 0 克隆音色 / 筛选空 / 计划已删 | 错题本 / 关系 / 朗读 / 计划 / 详情 / 日历 / 翻译历史 / AI 列表 | Phase 3 + 4b 共 19 处空态（含 Phase 4b 新增 `PlanDetail` 筛选空→「清空筛选」）100% 走 `ui.empty` 且全部提供可达下一步按钮（0 处 `action==null`） | 已修（Phase 3 & 4b），待补拍 |
| S3 | AI 未配置 | 录词 / 复习复盘 / 造句 / 例句 / 翻译 / 错题 / 关系 / 校对 | 全入口前置 `AiSettings.ready()` 短路（<1ms 不闪现骨架），Notice 精确指引缺失项；`ImportActivity` 未就绪横幅可点击直达 `MainActivity` `我的 › AI` | 已修（Phase 3 & 4b），待补拍 |
| S4 | AI 连接失败 / 断网 / 超时 | 全 AI 入口 + AI 配置表单 | `AiClient.explainChatError`/`explainNetwork`/`explainHttp` 统一中文可行动提示并脱敏密钥；200ms `DelayedShow` 防快失败闪骨架；按钮加载态自动解锁恢复、内容不丢、Sheet 同屏「重试」；AI 配置三字段内联错态+轻抖+改对即清 | 已修（Phase 3），待补验（断网/超时实操） |
| S5 | 通知 / 精确提醒权限未开 | 主页 / 设置权限页 / 首次向导 | 主页横幅直达 `Notifications.openNotifications` / `openExactAlarmSettings`（兼容 API 23–35，拉起失败 `Notice.error` 兜底）；设置页权限行同步直达系统设置 | 已修（Phase 4b），待补验（真机/模拟器系统设置跳转） |
| S6 | 草稿为空 / 草稿续作清空 | 录词 / 校对 | 无草稿隐藏横幅；有草稿经独立 `draftSlot` + `Motion.layout` 显示，选择 Sheet 提供「清空当前草稿」（带二次确认），`WordEditor` 持久化 `cursor` 不丢进度 | 已修（Phase 4b），待补拍 |

### 3.3 极端环境（7 项）

| # | 压测项 | 覆盖范围 | 核查证据 | 结论 |
|---|---|---|---|---|
| E1 | **360dp 窄屏** | 全部页面 | `PAGE_PAD = 20dp`（内容宽 320dp）；5 档 `Segmented`（`PlansActivity` / 语速）单格净宽 58.8dp 容 3 字中文不截断；日历头宽核算 276dp ≤ 292dp；音效试听双胶囊权重 `1:1.14`；`Sheet.addButton` 补 `TruncateAt.END` | 已修（Phase 4a/4b/5），待补拍 |
| E2 | **800dp 平板宽屏** | 全部页面 + `Sheet` | `WordUi.Column` 与 `MainActivity` 统一 `MAX_WIDTH = 600dp` 居中；`Sheet` 宽度在 `>600dp` 时锁 600dp 居中（含上拉白底延伸区对齐）；网格/书架自适应列宽不拉伸变形 | 通过，待补拍 |
| E3 | **横屏（Landscape）** | 模态流 / 主页 / 设置 / 关系 / 混合训练 / Sheet | `ReviewActivity` 横屏按视口动态下调主卡最小高度（`min(320dp, max(180dp, viewportH - 220dp))`）防挤出屏幕；所有 `WordUi.start` / `startModal` 页面滚动主体 + 固定底栏，旋转后 `MainActivity` / `PracticeSetup` / `Import` / `Spelling` / `Example` / `Create` 均保存关键状态；`Sheet.MaxHeight` 限 88% 屏高内部滚动 | 已修（Phase 4a/4b），待补拍 |
| E4 | **字体缩放 1.3×** | 全部页面 | 去除固定高度文本/卡片隐患：底栏 `WRAP_CONTENT + minHeight 56dp`、日历时钟列 `minWidth 52dp + WRAP_CONTENT`、热力图摘要与图例双行拆分、`PlansActivity` 去掉固定 184dp 书架卡高、`SpellingActivity` 输入框 `WRAP_CONTENT + minHeight 64dp`、`Sheet` 按钮加 `TruncateAt.END`、全应用关键按钮/分段/芯片触控热区 ≥48dp | 已修（Phase 4a/4b/5），待补拍 |
| E5 | **动画关闭（减动效）** | 全部页面与手势 | 应用内「界面动态效果」与系统 `ANIMATOR_DURATION_SCALE == 0` 双重尊重：`Motion` 全部原语（`enter`/`leave`/`leaveDown`/`press`/`shake`/`rotate`/`layout`/`navPill`/`animateFloat`/`springBack*`/`swipeOutX`/`fadeIn`/`dim`）均含 `!enabled` 直落终态分支；手势跟手仍可用且松手无残留、画布 fling 自动禁用、`Sheet` 窗口动画置 0 | 通过（代码全路径核对），待补验（模拟器开减动效复核） |
| E6 | **触感 / 音效关闭** | 全部交互控件与复习流 | 全库 `performHapticFeedback` 100% 经 `Feedback` 并受 `haptic` 偏好门控（`NativeSmokeTest.testHapticFeedback` 已覆盖开关逻辑）；音效受 `feedbackSound` 偏好与系统 `AudioManager` 静音/震动模式控制；朗读试听超时安全恢复不依赖音频硬件回调 | 已修（Phase 4a/4b），待补验（实机静音模式） |
| E7 | **系统深色模式（应用保持浅色）** | 全 Activity + `Sheet` + 系统栏 | `AppTheme` 与 `SheetDialog` 继承 `Theme.Material.Light.*`；`WordUi.systemBars` 与 Phase 5 补齐的 `Sheet` 窗口在 API 29+ 均调用 `setForceDarkAllowed(false)`，并显式配置浅色状态栏/导航栏与纸色/白面背景，杜绝系统深色或 OEM Force Dark 半反色 | **已修（Phase 4a & 5）**，待补验（API 35 模拟器 + 小米 15 开深色模式） |

---

## 4. 真机验证清单（小米 15，模拟器结论不替代）

> 依据 `AGENTS.md` 与 `docs/ui-refactor-plan.md Phase 5`：以下 4 类能力高度依赖真实硬件、系统闹钟调度器、厂商电源策略与 120Hz 高刷屏触控，必须在小米 15 真机上完成手测后才能结论放行。

| # | 真机验证领域 | 代码路径审计结论 | 小米 15 真机验证动作 |
|---|---|---|---|
| R1 | **相机拍照识词**（权限、照片落盘、跨进程恢复、多图识别） | `ImportActivity.camera()`（`:517-529`）通过私有 `PhotoProvider`（`content://com.example.reviewreminder.photos/capture-*.jpg`）授予读写权限与 `ClipData`，并在 `onSaveInstanceState` 保存 `cameraPhoto`/`pendingPhotos`/`sourceText`；`onActivityResult` 校验文件非空加入待识别队列；识别走 `AiClient` + 200ms 延迟静态骨架 + 「取消并返回」。 | ① 录词页点「拍摄单词或关系图照片」，实拍课本词表与手绘思维导图（单张 & 连拍 3 张）；② 触发相机期间旋转或切后台检验不丢已拍照片；③ 验证 200ms 延迟骨架展示、AI 识别入校对页及中途点击「取消并返回」保留照片；④ 验证断网/错 Key 时清晰错误恢复。 |
| R2 | **后台通知准点与重启恢复** | `Alarms.schedule()`（`:19-29`）调用 `setExactAndAllowWhileIdle(RTC_WAKEUP, ...)` 并在 `SecurityException` 回退 `setAndAllowWhileIdle`；`ReminderReceiver` 校验任务未完成且到点后经 `Notifications.channel()`（有声/静音双渠道）发通知；`RestoreReceiver` 监听 `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` / `TIME_SET` / `TIMEZONE_CHANGED` 重排全部未完成任务。 | ① 建 1 个 5 分钟间隔任务，锁屏息屏等待 5 分钟确认通知准点到达且声音遵循「到期通知使用声音」开关；② 点通知确认直达首页对应到期任务；③ 建 1 个 15 分钟任务后**重启手机**，确认 `RestoreReceiver` 恢复闹钟并准点响起；④ 在小米 15 系统「修改时区/时间」后确认未错乱。 |
| R3 | **厂商后台电池策略（HyperOS）** | 应用 targetSdk 28、minSdk 23，主页横幅与设置页直达系统通知/精确提醒设置（`Notifications.openNotifications` / `openExactAlarmSettings`），但 HyperOS 默认「智能省电」与自启动管理可能延迟息屏闹钟或拦截 `BOOT_COMPLETED`。 | ① 在小米 15 默认省电策略下观察 30 分钟/跨午夜时段提醒是否延误；② 测试应用设置中权限横幅点击是否准确拉起 HyperOS 通知设置与闹钟权限页；③ 将省电策略调为「无限制」+ 开启自启动，确认息屏与重启提醒稳定准点。 |
| R4 | **120Hz 真机手势帧感与打断手感** | Phase 2 全部 5 项手势（`Sheet` 下拉关闭与上拉橡皮筋、日历 `SwipeGrid` 横滑跟随与纵滑锁、`ReviewActivity` 下滑 76dp 橡皮筋/多指防护/`atScrollTop` 长卡滚动守卫、`WordMapView` & `ConnectionImageActivity` `OverScroller` fling、`DrawingView` 二次贝塞尔平滑）均只动合成器属性/矩阵，支持中途打断与速度交接；`ScreenActivity` 对非 Waydroid 开启 `FLAG_HARDWARE_ACCELERATED`。 | ① 在小米 15 120Hz 屏幕实测 5 项手势跟手度、掉帧与松手速度交接（重点检验 `Sheet` 650dp/s、`SwipeGrid` 480dp/s、`ReviewActivity` 560dp/s 阈值是否自然）；② 复习卡半途松手回弹时二次抓起打断、双指按下取消、长释义滚到底再回滚顶部确认不误判忘记；③ 测试系统深色模式下应用+Sheet 不反色、静音模式下复习不发声、触感开关即时生效。 |

---

## 5. ThinkPad 模拟器总补拍与补测清单（可直接照表执行）

> 目标模拟器：`IntervalReminder_API_35`（分别在 **360dp 竖屏** 与 **800dp 平板宽屏** 下截取，另加关键项的 **横屏** / **字体 1.3×** / **减动效** / **系统深色** 抽检）。

### 5.1 必跑自动化补测

1. **离线构建脚本复核**：在 ThinkPad 执行 `./build_local.sh`，确认 `build/interval-reminder-debug.apk` 生成并通过 `apksigner verify`。
2. **`NativeSmoke` 独立 QA 包实跑**：按 `README.md` 命令构建并安装 `com.example.reviewreminder.qa` 跑 `NativeSmokeTest`，拉取 `results.txt` 与截图（注意 §2.2 中已标注的 3 处 v0.9.0 历史脚本漂移）。

### 5.2 分阶段可直接照拍的截图清单

| 序号 | 所属阶段 | 页面 / 组件 | 宽度规格 | 需覆盖的状态与验收焦点 | 建议存放目录 / 文件名 |
|---|---|---|---|---|---|
| 01 | **Phase 0 基线** | 全量 11 屏（切回 `b9eba38`） | 360dp & 800dp | 主页、日历、我的、设置各分类、复习、拼写、录词、校对、计划详情、错题本、词汇关系（作为后续同屏前后对比基线） | `tests/output/baseline-v0.9.0/<screen>-{360,800}.png` |
| 02 | **Phase 1 圆角放大** | 卡片 / 主按钮 / Sheet 顶部 / Segmented | 360dp（局部放大对比） | 与 `b9eba38` 普通圆弧并排放大对比 `SquircleDrawable` 接口平滑度；核对真圆豁免（`StageDots`、圆形 `+`、开关滑钮、进度线端头） | `tests/output/phase1-squircle-zoom.png` |
| 03 | **Phase 1 & 4a** | 主页（常规 & 100+ 轮 & 空态） | 360dp & 800dp + 1.3× | ① 焦点卡（单主操作、`T_TITLE`、≤10 轮圆点 vs 100+ 轮进度线+数字）+ 次行 + 之后安排相对时间 + 已完成展开/折叠态；② 0 任务空态；③ 新建任务 Sheet 字段内联错态 | `tests/output/after/home-{normal,100rounds,empty}-{360,800}.png` |
| 04 | **Phase 2 & 4a** | 日历 | 360dp & 800dp + 1.3× | ① 今天且选中（双圈靶心）；② 选中他日+今天（空心松绿环）+ 待复习实心点 vs 已完成空心墨环 + 底部图例；③ 选中日空态（回到今天/去录词）；④ 横滑切月跟手中间帧 | `tests/output/after/calendar-{today,other,empty,swipe}-{360,800}.png` |
| 05 | **Phase 4a** | 我的 & 设置分类 | 360dp & 800dp + 1.3× | ① 我的页（统计 24sp `tnum`、热力图双行摘要与图例）；② 「复习计划」与「声音与触感」固定顶栏滚动发丝线 + 48dp 控件 + 试听双胶囊；③ 「AI」三字段内联错态（陶红描边） | `tests/output/after/profile-settings-{home,plan,sound,ai-err}-{360,800}.png` |
| 06 | **Phase 2 & 3** | Sheet 拖拽与 AI 静态骨架 | 360dp & 800dp | ① 菜单类 Sheet 下拉跟手半透明遮罩帧 + 上拉橡皮筋无缝白底（含 800dp 600dp 宽对齐）；② 录词词卡骨架、造句/翻译批改骨架、情景短文/错题分析骨架 Sheet（验证静态暖灰无扫光） | `tests/output/after/sheet-drag-and-skeletons-{360,800}.png` |
| 07 | **Phase 4b & 5** | 模态流家族（复习 / 拼写 / 义项 / 例句 / 造句 / 翻译） | 360dp & 800dp + 横屏 + 1.3× | ① 6 页统一顶栏/进度线/20dp 主卡/固定底栏解剖；② 复习卡 45 字符超长词 + 超长释义滚动 + 空释义占位 + 下滑阻尼态；③ 翻译练习页顶栏切题 + 自评 `tonalButton`（无双主按钮）+ 钉底操作；④ 完成页层级 | `tests/output/after/modals-{review,spelling,sense,example,create,translation}-{360,800,land}.png` |
| 08 | **Phase 4b** | 录词与校对 | 360dp & 800dp | ① 录词着陆页（拍照「推荐」标 + 粘贴/AI + 手动添加 + 草稿横幅 + AI 未就绪可点横幅）；② 校对快速确认（`tnum` 可点页码）与逐卡编辑内联错态 | `tests/output/after/capture-{import,editor}-{360,800}.png` |
| 09 | **Phase 4b** | 全部计划 / 计划详情 / 词汇关系 / 错题本 | 360dp & 800dp + 1.3× | ① 全部计划 5 档 48dp `Segmented`（360dp @ 1.3× 不截断）+ 自适应书架卡；② 计划详情超长词不挤错词徽标；③ 词汇关系导图 ↔ 列表切换选中高亮连续性 + 画布 fling；④ 错题本 4 档 `Segmented` + 空态按钮 | `tests/output/after/manage-{plans,detail,relation,wrong}-{360,800}.png` |
| 10 | **Phase 4b & 5** | 朗读 / 备份 / 权限 / 手绘 / 系统深色 | 360dp & 800dp + 深色模式 | ① 朗读设置 & 系统 TTS Sheet 试听加载态；② 备份页加载态与结果 Notice；③ 主页通知/精确提醒横幅；④ 手绘色板选中外环 + 贝塞尔曲线；⑤ 系统深色模式下主页与 Sheet 保持纸墨浅色不反色 | `tests/output/after/util-{voice,backup,draw,sysdark}-{360,800}.png` |

---

## 6. 发布门槛核对（Release Gates — 当前未制作 release APK）

依据 `AGENTS.md` 与 `docs/ui-refactor-plan.md Phase 5`，在制作并发布下一版签名 release APK 之前，仍需依次完成以下门槛项：

| # | 发布门槛项 | 当前状态 | 剩余待办动作 |
|---|---|---|---|
| G1 | 代码重构与本地构建/单元测试 | **已通过** | `clean assembleDebug` 零错误、`ScheduleTest` 8/8、`CoreTest` 183/183、冻结数据层零改动、静态合规 100% 达标。 |
| G2 | 模拟器补拍与用户视觉审阅 | **未完成（阻塞发布）** | 在 ThinkPad `IntervalReminder_API_35` 按 §5 清单截取 360dp / 800dp / 横屏 / 1.3× / 减动效 / 深色模式对比图，提交用户逐项审阅确认。 |
| G3 | 离线构建与 `NativeSmoke` 复核 | **未完成** | 在 ThinkPad 跑通 `./build_local.sh` 与 `tests/native/` QA 包（并按 §2.2 决定是否同步更新 3 处 v0.9.0 历史脚本断言）。 |
| G4 | 小米 15 真机验证 | **未完成（阻塞发布）** | 完成 §4 全部 4 项真机验证（相机拍照识词、通知准点与重启恢复、HyperOS 电池策略、120Hz 真机手势帧感）。 |
| G5 | 版本号与文档终版同步 | **刻意保留未改** | 待用户审阅通过后，再统一提升 `app/build.gradle` 与 `AndroidManifest.xml` 的 `versionCode`（当前 `18`）与 `versionName`（当前 `0.9.0`），同步更新 `README.md` / `README.en.md` 版本标题与新版亮点（动效表已同步无需重改）。 |
| G6 | 签名 Release APK & GitHub Release | **刻意未执行** | 沿用本地 `build/release.keystore` 签名并校验覆盖安装兼容性与 SHA-256，切勿提交任何密钥或凭据入库。 |

---

## 7. 红线总声明（Phase 0–5 全程）

- **数据层与复习语义 100% 冻结**：`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`SpellingSession`、`Mastery`、`WrongBook`、`BackupManager`、`ReminderReceiver`、`RestoreReceiver`、`WordGraph`、`Words`、`AiPrompts`、`AiSettings`、`AiSecrets` 全程 0 改动。
- **零第三方运行时依赖**：`app/build.gradle` 全程 0 改动。
- **纸与墨视觉身份与共用层纪律**：暖白纸面 `#F6F5F1`、近黑墨色、松绿强调 `#1F5A4C`、衬线词头、Medium 标题全部保持；令牌 100% 取自 `Theme.java`；弹窗 100% 走 `Sheet`；动效 100% 走 `Motion`；触感 100% 走 `Feedback`；结果提示走 `Notice`。
- **发布安全**：未制作 release APK、未改版本号（保持 `0.9.0` / `versionCode 18`）、未改/未提交 `local.properties`、未执行 `git push`。
