# 温故（IntervalReminder）UI/交互重构阶段报告 — Phase 3（等待与空状态）

- **执行日期**：2026-12-12
- **基线提交**：`523c3c8`（`main` 本地 HEAD，Phase 2 已验收并推送远程 `d42c46f`，v0.9.0 / versionCode 18）
- **本次范围**：严格执行 `docs/ui-refactor-plan.md` 的 **Phase 3（等待与空状态）**，不涉及 Phase 4–5 与深色模式。
- **执行环境**：Linux 无 KVM 环境（`$ANDROID_HOME=/home/hatch/workspace/tools/android-sdk`）；使用 `~/workspace/tools/build_loop.sh` 迭代、`gradle clean assembleDebug` 复核验收，并跑通 `ScheduleTest` + `CoreTest`；仅做本地单个 commit，不 push，不改/不提交 `local.properties`。

---

## 1. 提交信息（本地提交，未推送）

| 阶段 | 提交说明 | 推送状态 |
|---|---|---|
| Phase 3 | `feat: waiting states — AI skeletons, button loading, empty-state actions (phase 3)` | 本地单提交（本报告随同提交），不 push |

---

## 2. 改动文件清单及改动要点

共改动 **15 个 Java 源文件** + **1 个 XML 资源文件** + **3 个文档文件**（`DESIGN.md`、`docs/ui-refactor-plan.md`、本报告）：

| 文件 | 改动要点 |
|---|---|
| `app/src/main/res/values/ids.xml` | 新增按钮加载态标签 ID：`btn_idle_label`、`btn_idle_icon`、`btn_loading`，供 `WordUi.setLoading` 存取原文本与图标。 |
| `app/src/main/java/com/example/reviewreminder/Theme.java` | ① 新增静态骨架语义色令牌：`SKELETON = 0xFFECEAE4`（正文灰块）、`SKELETON_STRONG = 0xFFE2DFD8`（词头/徽标灰块）；② 新增圆角与时序令牌：`RADIUS_SKELETON = 6`（≤6dp 保持普通圆弧）、`SKELETON_DELAY_MS = 200`；③ 新增 `fieldErrorBackground(Context, int)`（陶红 1.5dp 聚焦 / 1.25dp 静止错误描边）。 |
| `app/src/main/java/com/example/reviewreminder/WordUi.java` | ① 新增统一按钮加载态 `setLoading(Button, boolean[, loadingLabel[, idleOverride]])`：按下立即禁用防重复提交、设定清晰可辨的 `0.62f` 工作态透明、取消残留按压缩放、支持进度文案覆盖并自动保存/恢复原始文案与前导图标；② 新增 200ms 防闪现延迟门控 `DelayedShow`（见 §4）；③ 新增静态骨架构建器（无扫光、无障碍屏蔽装饰块、阶段文案设 `ACCESSIBILITY_LIVE_REGION_POLITE`）：`skeletonBar`、`skeletonPill`、`skeletonWordCardGroup`、`skeletonGradeCard`、`skeletonSheetContent`、`skeletonExampleOverlay`；④ 新增内联字段错误原语 `fieldErrorView` + `setFieldError`（保留 EditText padding 切换陶红描边 + 内联红字 + 可选 `Motion.shake` + 轻振）；⑤ 将 `empty()` 内操作按钮触控高度提升至 `Theme.TOUCH`（48dp）。 |
| `app/src/main/java/com/example/reviewreminder/AiClient.java` | 仅改进错误呈现（不改请求体、提示词、供应商逻辑或 JSON 解析）：① `chat()` 捕获网络/超时/断流异常经新增 `explainChatError` 转走 `explainNetwork`（返回可行动中文提示而非裸 Java 异常栈），并对全部消息做密钥脱敏 `redact`；② `post()` 增加 `try/finally` 释放连接，非 2xx HTTP 统一走 `explainHttp(..., apiKey)`；③ 线程被 `cancel` 中断时静默返回，避免取消后误报错误。 |
| `app/src/main/java/com/example/reviewreminder/ImportActivity.java` | ① 拍照识词（`cloudRecognizeAll`）、AI 整理（`aiImport`）及相册读取（`onActivityResult`）移除居中转圈/不定长 `ProgressBar`，改用 `DelayedShow`（200ms 延迟）+ `skeletonWordCardGroup` 静态词卡骨架行 + live-region 阶段文案（保留「通常需要十几秒，请留在此页面」与「请留在此页面」语义，拍照分阶段从「正在准备 N 张照片…」更新至「正在识别 N 张照片…」）；② 保留取消/离开路径：底部固定「取消并返回」按钮，系统返回键在骨架态弹出 `Sheet.confirm` 确认中断并保留已选照片与词表；③ 「开始云端识别」与「AI 整理成单词卡」点击立即进入 `WordUi.setLoading` 并互斥禁用；④ 未配置 AI 统一走 `ui.error` Notice 呈现。 |
| `app/src/main/java/com/example/reviewreminder/CreateActivity.java` | ① 造句批改接入 `WordUi.setLoading(submit, true, "批改中…")` 与 200ms `DelayedShow`（跨旋转按 `GradeJob.startedAt` 扣除已耗时）+ `skeletonGradeCard`（对齐 `renderResult` 卡片版式，结果到达不跳版）；② 保留离开路径（批改进行中按返回直接退出并提示后台完成后自动记录）；③ 空输入提示改走 `WordUi.setFieldError`（陶红描边 + `Motion.shake` + 输入即清）。 |
| `app/src/main/java/com/example/reviewreminder/ExampleActivity.java` | ① 「AI 生成」改走 `WordUi.setLoading` + `aiBusy` 防重 + 200ms `DelayedShow` + `skeletonExampleOverlay` 叠放于 `FrameLayout` 包装的 `exampleInput` 之上（与输入框同尺寸零跳版，`advance`/`onDestroy` 自动取消）；② 空输入提示改走 `WordUi.setFieldError`（陶红描边 + `Motion.shake` + 输入即清）。 |
| `app/src/main/java/com/example/reviewreminder/TranslationActivity.java` | ① 「生成小批量题目」接入 `WordUi.setLoading` + 200ms `DelayedShow` + `skeletonWordCardGroup` + 48dp「取消」按钮；② 「保存并 AI 批改本题」与「一键 AI 批改全部已答题目」接入 `WordUi.setLoading` 互斥禁用（批量实时更新「批改中 (x/N)…」）+ 200ms `DelayedShow` + `skeletonGradeCard`（置于专属 `feedbackHost`，对齐参考/批改反馈卡尺寸，带取消路径）；③ `gradeSingle` 补齐 `AiSettings.ready` 前置检查；④ 空译文提示由裸 `answer.setError` 改为 `WordUi.setFieldError` + 输入即清；⑤ 历史题目为空升级为 `ui.empty` + 「生成小批量题目」按钮。 |
| `app/src/main/java/com/example/reviewreminder/WrongBookActivity.java` | ① 移除 `loadingSheet` 内的不定长 `ProgressBar`，AI 情景短文（短文版式骨架）、错题分析（3 段骨架）、词根对比（3 段骨架）统一改用 200ms `DelayedShow` + 静态骨架 Sheet（<200ms 直接落终态或 Notice 不闪现骨架 Sheet）；② 「AI 情景短文」按钮接入 `WordUi.setLoading`；③ Sheet 内错误展示同行提供「重试」按钮；④ 错题本为空补齐「去复习」按钮（有到期任务直达 `ReviewActivity`，否则跳回 `MainActivity` 主页）；⑤ 筛选状态为空升级为 `ui.empty` + 「查看全部错词」按钮。 |
| `app/src/main/java/com/example/reviewreminder/RelationActivity.java` | ① 全部空状态补齐下一步：词汇关系总览为空→「新建主题图」；分组列表为空→「添加分支词」（无词时→「去录词」）；单词相关词为空→「添加相关词」（无其他词时→「归入主题归纳」）；连线分类筛选为空→「查看全部连线」；② 「AI 整理词组」/「AI 整理导图」与「AI 建议关联」由裸 Toast 升级为按钮 `WordUi.setLoading` + 200ms 延迟静态骨架 Sheet + 「取消」与错误同屏「重试」。 |
| `app/src/main/java/com/example/reviewreminder/VoiceSettingsActivity.java` | ① 克隆音色为空补齐「导入音频」按钮（直达 `pickAudio()`），并将原下方重复的「添加克隆音色」移入非空分支；② 音色名称校验由 `name.setError` 改为 `WordUi.setFieldError` + `Motion.shake` + 输入即清。 |
| `app/src/main/java/com/example/reviewreminder/PlanDetailActivity.java` | ① 计划已不存在补齐「返回全部计划」按钮（`PlansActivity` + `FLAG_ACTIVITY_CLEAR_TOP \| FLAG_ACTIVITY_SINGLE_TOP`）；② 计划无词时目录空态升级为 `ui.empty` + 「添加单词卡」按钮（直达 `WordEditorActivity`）。 |
| `app/src/main/java/com/example/reviewreminder/PlansActivity.java` | 补齐筛选分类为空→「查看全部计划」、搜索无结果→「清空搜索」两个下一步按钮（0 计划原有「去录词」保持）。 |
| `app/src/main/java/com/example/reviewreminder/MainActivity.java` | ① AI 设置「测试连接」「获取模型」「测试并保存」统一走 `WordUi.setLoading`，增设 `aiPageTesting` 防止页面/Sheet 重复触发，关闭编辑 Sheet 或切页时自动取消在途请求；② AI 配置表单（Base URL / API Key / 模型）落地 `WordUi.fieldErrorView` + `WordUi.setFieldError`（陶红描边 + 内联文案 + `Motion.shake`），本地校验一次性标出全部错项、远端错误按地址/密钥/模型路由到对应字段，Notice 仅作汇总，且按「格式转合法 / 改离远端拒值 / 切换预设」改对即清；③ AI 配置列表为空升级为 `ui.empty` + 「添加配置」；④ 日历选中日无记录保留原精确文案「当天没有计划或完成记录」升级为 `ui.empty` + 「回到今天」/「去录词」。 |
| `app/src/main/java/com/example/reviewreminder/ReviewActivity.java` | 移除全库最后一处不定长 `ProgressBar`（`aiSummary` AI 本轮复盘），改走 200ms `DelayedShow` + `skeletonSheetContent` 静态骨架 Sheet + 取消与同屏「重试」。 |
| `app/src/main/java/com/example/reviewreminder/WordEditorActivity.java` | `setAiBusy` 收口至 `WordUi.setLoading`，与其他 AI 生成按钮状态一致。 |
| `DESIGN.md` | 同步 `Theme.java` 新增令牌（`SKELETON`、`SKELETON_STRONG`、`RADIUS_SKELETON`、`SKELETON_DELAY_MS`）及 §5/§6 骨架屏、按钮加载态与字段错误内联规格。 |
| `docs/ui-refactor-plan.md` | 勾选 Phase 3 全部四项并更新验收记录。 |

### 共用层调用点核对范围

- **`WordUi.empty(...)`**：全库 `grep` 共 16 处调用（见 §6 核对表），已全部核对并确保 0 处 `action == null`；按钮触控高度统一提升至 48dp，且确认与 `NativeSmokeTest.java`（AI 设置「添加配置」、日历「当天没有计划或完成记录」等）完全兼容。
- **`WordUi.setLoading(...)`**：覆盖全库全部 10 处异步 AI/配置按钮（测试连接、获取模型、测试并保存、拍照识词、AI 整理词表、造句批改、例句生成×2、翻译出题、翻译单题/批量批改、情景短文、导图整理）；所有按钮禁用与恢复均成对检查，且含 `onDestroy` / 切页 / 取消分支清理。
- **`Theme.fieldErrorBackground` / `WordUi.setFieldError`**：仅用于输入表单校验错误，显式保存并恢复 `EditText` 四边 padding，无 API 23 高度跳变风险。
- **`ProgressBar`**：全库 `grep` 确认仅剩 `WordUi.progress(int percent)` 这一处确定进度条，**0 处不定长转圈/横条残留**。

---

## 3. Before / After 对照表

| 类别 | 项 | Before（Phase 2 基线） | After（Phase 3） | 依据规则 |
|---|---|---|---|---|
| 骨架屏 | 录词：拍照识词 / AI 整理 / 相册读取（`ImportActivity`） | 点击立即整页替换为居中图标 + 不定长 `ProgressBar`，快失败也会闪屏；无取消按钮，返回键仅弹「正在处理，请稍候」锁住用户 | 点击先锁按钮；200ms 后才切入静态词卡行骨架（`skeletonWordCardGroup`）+ 实时阶段文案（保留「请留在此页面」语义）；底部固定「取消并返回」，返回键弹出 `Sheet.confirm` 可中断并保留照片/词表 | `DESIGN.md §5`、`SKILL.md §5`、默认决策（静态灰块无扫光） |
| 骨架屏 | 造句批改（`CreateActivity`） | 等待区只显示单行灰字「正在批改…」，批改卡到达后整块撑开跳版 | 200ms 延迟（旋转按已耗时补偿）后显示对齐 `renderResult` 版式的静态批改卡骨架（徽标+评语+改写+问题），结果替换高度一致不跳版 | `DESIGN.md §5`、`SKILL.md §4 / §5` |
| 骨架屏 | 例句生成（`ExampleActivity`） | 仅按钮变「生成中…」，空白输入框无等待态感知 | 200ms 后在 `exampleInput` 原位叠放同高静态骨架层（阶段文案 + 2 行灰条），结果填入无缝切换且零布局位移 | `DESIGN.md §5`、`SKILL.md §4 / §5` |
| 骨架屏 | 翻译出题与单题/批量批改（`TranslationActivity`） | 出题仅按钮变灰无占位；单题/批量批改仅发 Toast「正在 AI 批改…」，按钮未禁用且无反馈区占位、无取消入口 | 出题 200ms 后展示静态题卡骨架 + 取消；单题/批量批改 200ms 后在 `feedbackHost` 展示同版式静态批改卡骨架 + 实时进度文案（「第 X / N 题」）+ 取消路径 | `DESIGN.md §5`、`SKILL.md §5` |
| 骨架屏 | 情景短文 / 错题分析 / 词根对比 / 本轮复盘 / 导图整理（`WrongBookActivity` / `ReviewActivity` / `RelationActivity`） | `WrongBook` 与 `Review` 立即弹出不定长 `ProgressBar` Sheet；`Relation` 仅发 Toast，无法取消且无重试入口 | 统一 200ms 延迟后展示匹配终态版式的静态骨架 Sheet（情景短文用标题+5 行段落骨架，分析/词根/复盘用 3 段骨架，导图用词卡组骨架），取消即中断请求，Sheet 内错态附同屏「重试」 | `DESIGN.md §5`、`SKILL.md §5` |
| 按钮加载态 | 测试连接 / 获取模型 / 测试并保存 / AI 生成类按钮（全库 10 处） | 样式与防重分散：有的 alpha 0.38、有的 0.6/0.72；翻译批改、情景短文、导图整理按钮点击后仍可重复点；获取模型期间「测试并保存」未锁 | 统一走 `WordUi.setLoading`（立即禁用 + `0.62f` 可读工作态 + 复位按压缩放 + 保存恢复原图标与文案），同表单/同组互斥锁，失败恢复可点并出 Notice / 内联重试 | `DESIGN.md §5 / §6`、`SKILL.md §2` |
| 空状态 | 词汇关系为空（`RelationActivity`） | 仅有说明文案，`action = null` | 补齐「新建主题图」按钮（直达 `createGroup(false)`）；同时补齐分组空态→「添加分支词/去录词」、相关词空态→「添加相关词/归入主题归纳」、筛选空态→「查看全部连线」 | `DESIGN.md §5`、Phase 3 清单 |
| 空状态 | 克隆音色为空（`VoiceSettingsActivity`） | 仅有说明文案，`action = null`，下方另挂重复按钮 | 空卡片内补齐「导入音频」按钮（直达 `pickAudio()`），非空时再显示「添加克隆音色」 | `DESIGN.md §5`、Phase 3 清单 |
| 空状态 | 错题本为空与筛选为空（`WrongBookActivity`） | 无错词时 `action = null`；状态筛选为空仅单行文字 | 无错词补齐「去复习」（有到期任务直入复习，否则返回主页）；筛选为空补齐「查看全部错词」 | `DESIGN.md §5`、Phase 3 清单 |
| 空状态 | 计划不存在 / 无词计划 / 计划筛选空（`PlanDetailActivity` / `PlansActivity`） | 计划不存在 `action = null`；无词目录仅单行文字；计划筛选/搜索空 `action = null` | 计划不存在补齐「返回全部计划」（`CLEAR_TOP\|SINGLE_TOP`）；无词计划补「添加单词卡」；筛选/搜索空分别补「查看全部计划」「清空搜索」 | `DESIGN.md §5`、Phase 3 清单 |
| 空状态 | AI 配置空 / 翻译历史空 / 日历无记录（`MainActivity` / `TranslationActivity`） | 单行灰字或无操作卡片 | 统一走 `ui.empty`（48dp 操作胶囊）：AI 配置空→「添加配置」、翻译历史空→「生成小批量题目」、日历无记录→「回到今天 / 去录词」 | `DESIGN.md §5 / §10` |
| 字段错误内联 | AI 配置表单（`MainActivity.showAiEditor`） | Base URL / API Key / 模型任一错误只显示在表单底部单条 `status` 文本中，无字段定位、无轻抖、改对后不消失，且逐个拦停 | 三字段各自配置 `WordUi.fieldErrorView` + `WordUi.setFieldError`（陶红描边 + 内联错误 + `Motion.shake` + 聚焦首错）；本地校验一次标全、远端错误按地址/密钥/模型路由回字段；Notice 仅作简短汇总；改对或切换预设即自动清除 | `DESIGN.md §6`、`SKILL.md §5`、Phase 3 清单 |
| 字段错误内联 | 造句 / 例句 / 翻译 / 音色名输入 | `TranslationActivity` 与 `VoiceSettingsActivity` 使用系统 `EditText.setError` 气泡；`CreateActivity` / `ExampleActivity` 无红描边 | 统一走 `WordUi.setFieldError`（陶红描边 + 内联文案 + `Motion.shake` + 输入有效内容即清） | `DESIGN.md §6`、`SKILL.md §5` |
| 错误呈现 | AI 聊天请求断网 / 超时 / HTTP 错误（`AiClient.chat`） | 直接抛 `e.getMessage()`，断网或超时向用户暴露英文原始异常（如 `Unable to resolve host` / `Read timed out`），HTTP 错误未脱敏密钥 | `explainChatError` + `explainNetwork` + `explainHttp` 统一输出可行动中文提示并脱敏 API Key，与连接检测错误口径一致 | `SKILL.md §5` |

---

## 4. 骨架 200ms 延迟逻辑说明（防快请求闪现）

全部 AI 等待区共享同一门控原语 `WordUi.DelayedShow`（`WordUi.java:415-442`），延迟时长取唯一令牌 `Theme.SKELETON_DELAY_MS = 200`：

1. **点击即反馈、骨架延后 200ms**：
   - 用户触发异步请求（`t = 0ms`）时，触发按钮立即进入 `WordUi.setLoading(btn, true, ...)`（禁用防重复提交），同时调用 `skeletonDelay.schedule(showSkeleton)` 在主线程 `Handler` 上排入一个 200ms 延迟任务。
2. **200ms 内完成/失败不闪现**：
   - 若请求在 `t < 200ms` 内返回结果或失败（例如未配置、快速本地校验/解析异常、即时断网 DNS 失败、低延迟响应），回调第一时间读取 `boolean wasShown = skeletonDelay.shown()`（为 `false`）并调用 `skeletonDelay.cancel()`：
     - `MAIN.removeCallbacks(pending)` 移除未触发任务，同时置 `pending = null`（即便任务已被 Looper 出队，其内建的 `if (pending != this) return;` 仍阻止二次执行）。
     - 页面/Sheet 直接渲染终态或弹 Notice，**骨架从未挂载到视图树，零闪现**；`ImportActivity` 在 <200ms 失败时甚至无需重建着陆页，滚动位置与已输入词表完全不动。
3. **超过 200ms 展示静态骨架与旋转补偿**：
   - 当请求耗时 `≥ 200ms`，延迟任务置 `shown = true` 并展示与最终结果同版式的静态灰块（`Theme.SKELETON` / `SKELETON_STRONG`，无扫光动画；减动效 `!Motion.enabled()` 下同样直接静态呈现）。
   - `CreateActivity` 在屏幕旋转重建后通过 `GradeJob.startedAt` 计算 `remaining = max(0, 200 - elapsed)` 传入 `schedule(remaining, ...)`，若已等待超过 200ms 则立即呈现骨架，避免旋转后空白。
4. **生命周期与取消不变量**：
   - 所有持有 `DelayedShow` 的页面（`ImportActivity`、`CreateActivity`、`ExampleActivity`、`TranslationActivity`、`WrongBookActivity`、`RelationActivity`、`ReviewActivity`）在用户点取消、切卡/切页与 `onDestroy()` 中均递增代数令牌并调用 `skeletonDelay.cancel()` + `AiClient.cancel(pending)`，杜绝窗口销毁后弹出骨架 Sheet（`BadTokenException`）或异步回调串台。

---

## 5. 断网 / 未配置 / 超时三路错误代码路径走查结论

> 本机无 KVM 无法启动模拟器网络控制面板，以下按真实执行路径对三类错误逐入口代码走查并核对每一步状态恢复。

| 错误场景 | 触发条件与代码路径 | 用户所见提示文案 | 骨架是否闪现 | 按钮与恢复路径 |
|---|---|---|---|---|
| **路径 1：未配置 AI** | ① 页面前置检查：`AiSettings.ready(this)` 为 `false`（`ImportActivity:482/521/652/766`、`CreateActivity:221`、`ExampleActivity:208`、`TranslationActivity:130/419/464`、`WrongBookActivity:430/482/568`、`RelationActivity:934/952/1045`、`ReviewActivity:1107`、`WordEditorActivity:534`）直接短路，不发网络请求；② 兜底路径：`AiClient.chat:52` 检查 `!AiSettings.ready(app)` 抛 `IllegalStateException(AiSettings.notReadyMessage(app))` → `explainChatError` 原样透传。 | 按实际缺失项精准指引：`「请先在「我的 > AI」开启 AI 功能」` / `「请先在「我的 > AI」添加并通过连接检测的配置」` / `「请先在「我的 > AI」填写 API Key」` / `「请先在「我的 > AI」选择模型」`。 | **否**（前置短路耗时 <1ms，未启动 `DelayedShow`；即便走 `AiClient` 兜底亦 <5ms 返回，200ms 门控已取消）。 | 按钮保持可点（未进入卡死加载态）；Notice 错误胶囊清晰提示入口。 |
| **路径 2：断网 / 无法连接** | ① AI 聊天请求（拍照识词/AI 整理/造句/例句/翻译/错题/情景/导图/复盘）：`AiClient.post` 抛 `UnknownHostException` / `ConnectException` / `SocketException` / `EOFException` → `AiClient.chat:78` 调 `explainChatError` → `explainNetwork`（`AiClient.java:225-232, 299-313`）；② AI 设置连接检测/获取模型：`AiClient.request` 捕获同异常 → `explainNetwork` → `MainActivity.routeAiFormError` / `testAiConfig`。 | `「网络不可用或域名无法解析」` / `「网络连接失败」` / `「网络连接中断，请检查网络后重试」`（不暴露英文堆栈或密钥）。 | 若系统无网立即抛出（<200ms）：**不闪现骨架**，直接弹 Notice；若 DNS 耗时 ≥200ms：展示静态骨架并在失败时平滑退出/切换错误态。 | 所有加载按钮均经 `WordUi.setLoading(..., false)` 恢复可点；表单内容、已选照片、已写译文/造句均完整保留；Sheet 内错误提供同屏「重试」按钮，翻译生成按钮文案变为「重试生成」；AI 配置 Sheet 在 `status` 与 Notice 同时呈现原因。 |
| **路径 3：请求超时** | ① AI 聊天请求：`HttpURLConnection` `connectTimeout = 25s` / `readTimeout = 120s` 触发 `SocketTimeoutException`（或 `InterruptedIOException`）→ `AiClient.explainChatError` 映射为 `explainNetwork`；② AI 设置探测/模型列表：`connectTimeout = 12–15s` / `readTimeout = 20–30s` 触发 `SocketTimeoutException` → `explainNetwork`。 | 统一返回 `「连接超时」`（翻译批改附加 `「；你的答案已保留，可重试」`，出题附加 `「；已有题目和答案未改动」`）。 | 超时远大于 200ms，等待期间显示静态骨架 + 阶段文案，用户可随时点击「取消 / 取消并返回」或关闭 Sheet 主动中断（触发 `AiClient.cancel` 中断线程并抑制迟到错误）。 | 超时回调取消门控、解除 `busy` 守卫、恢复按钮可点；`ImportActivity` 退回着陆页保留照片/词表，`WrongBook`/`Relation`/`Review` Sheet 原位给出「连接超时」+「重试」按钮，`MainActivity` 配置表单解锁供直接重测。 |

补充核查（AI 配置字段级错误）：
- 地址非法（`AiSettings.validateBase` 或远端 404/405「接口地址不正确」）→ `base` 陶红描边 + 内联文案 + `Motion.shake` + Notice 汇总；改为合法 URL 即清。
- API Key 缺失或远端 401/403「密钥被拒绝…」→ `key` 陶红描边 + 内联文案 + `Motion.shake` + Notice 汇总（密钥脱敏）；输入新 Key 即清。
- 模型为空或远端 400/404「模型不可用，请检查模型名」→ `model` 陶红描边 + 内联文案 + `Motion.shake` + Notice 汇总；修改或从列表点选模型即清。

---

## 6. 全应用空状态按钮去向核对表（16 / 16 全部覆盖）

| # | 页面与位置 | 空状态标题（为什么空） | 按钮文案 | 目标去向与可达性核对 |
|---|---|---|---|---|
| 1 | `MainActivity.java:679`（主页全部完成） | 全部复习完成 | 去录词 | `Motion.open → ImportActivity`（已有，可达） |
| 2 | `MainActivity.java:680`（主页无任务） | 暂时没有复习任务 | 去录词 | `Motion.open → ImportActivity`（已有，可达） |
| 3 | `MainActivity.java:1122`（日历选中日无记录） | 当天没有计划或完成记录 | 回到今天 / 去录词 | 非今天调用 `jumpToToday()` 切回今日并刷新日程；今天无记录打开 `ImportActivity`（本次补齐，可达且兼容 `NativeSmokeTest`） |
| 4 | `MainActivity.java:1848`（AI 已添加配置为空） | 还没有检测通过的配置 | 添加配置 | 打开 `showAiEditor(null)` 添加配置 Sheet（本次升级，兼容 `NativeSmokeTest`） |
| 5 | `PlanDetailActivity.java:68`（计划不存在） | 计划已不存在 | 返回全部计划 | `Motion.replace → PlansActivity`（`FLAG_ACTIVITY_CLEAR_TOP \| FLAG_ACTIVITY_SINGLE_TOP`，无论从书架或通知进入均可直达并关闭失效页；本次补齐） |
| 6 | `PlanDetailActivity.java:151`（计划无词卡） | 这个计划还没有单词卡 | 添加单词卡 | `Motion.open → WordEditorActivity(taskId)`（`WordEditorActivity` 自动补建首张空白卡，可达；本次补齐） |
| 7 | `PlansActivity.java:202`（0 个计划） | 还没有学习计划 | 去录词 | `Motion.open → ImportActivity`（已有，可达） |
| 8 | `PlansActivity.java:202`（搜索无匹配） | 没有找到匹配的计划 | 清空搜索 | 清空 `searchField` 与 `searchQuery` 并刷新列表（本次补齐，可达） |
| 9 | `PlansActivity.java:202`（分类筛选空） | 这个分类下还没有计划 | 查看全部计划 | 重置 `filter = 0` 并刷新列表（本次补齐，可达） |
| 10 | `PracticeSetupActivity.java:52`（混合训练无词组） | 还没有词组 | 去录词 | `Motion.open → ImportActivity`（已有，可达） |
| 11 | `RelationActivity.java:199`（词汇关系总览为空） | 还没有词汇关系 | 新建主题图 | 调用 `createGroup(false)` 打开新建关联图 Sheet（本次补齐，可达） |
| 12 | `RelationActivity.java:249`（连线按分类筛选空） | 这个分类下还没有连线 | 查看全部连线 | 重置 `overviewKindFilter = 0` 并刷新（本次补齐，可达） |
| 13 | `RelationActivity.java:357`（分组列表为空） | 这组词汇关系还没有词 | 添加分支词 / 去录词 | 词库有词时调 `pickMember(true)` 选词；词库为空时打开 `ImportActivity` 避免死路（本次补齐，可达） |
| 14 | `RelationActivity.java:415`（单词相关词为空） | 还没有相关词 | 添加相关词 / 归入主题归纳 | 有其他词时调 `addLinkFrom`；仅此一词时调 `addToGroup()` 避免死路（本次补齐，可达） |
| 15 | `TranslationActivity.java:107`（翻译历史为空） | 还没有翻译练习记录 | 生成小批量题目 | 调用 `startGenerate()` 触发同一防重生成链路（本次补齐，可达） |
| 16 | `VoiceSettingsActivity.java:63`（克隆音色为空） | 还没有克隆音色 | 导入音频 | 调用 `pickAudio()` 打开系统音频文档选择器（本次补齐，可达） |
| 17 | `WrongBookActivity.java:80`（错题本为空） | 还没有错词 | 去复习 | 调用 `goReview()`：有到期词组直入 `ReviewActivity(taskId)`，否则 `Motion.replace → MainActivity` 主页（`CLEAR_TOP \| SINGLE_TOP`）（本次补齐，可达） |
| 18 | `WrongBookActivity.java:117`（错题筛选状态为空） | 当前筛选下没有错词 | 查看全部错词 | 重置 `statusFilter = 0` 并刷新（本次补齐，可达） |

> 注：`PlansActivity.java:202` 一处 `ui.empty` 覆盖 3 种空态分支（总计 16 处调用、18 个空态场景），全部给出「为什么空 + 可达下一步按钮」，按钮触控高度统一为 48dp。

---

## 7. 构建与测试证据

### 7.1 迭代构建（`~/workspace/tools/build_loop.sh`）

```text
=== attempt 1 ===
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect UP-TO-DATE
> Task :app:assembleDebug

BUILD SUCCESSFUL in 1m 21s
31 actionable tasks: 4 executed, 27 up-to-date
LOOP_SUCCESS
```

### 7.2 Clean 验收构建（`gradle clean assembleDebug`）

```text
> Task :app:clean
...
> Task :app:dexBuilderDebug
> Task :app:mergeProjectDexDebug
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug

BUILD SUCCESSFUL in 43s
32 actionable tasks: 32 executed
```

### 7.3 单元测试（`ScheduleTest` + `CoreTest`）

```text
=== UNIT TESTS ===
ScheduleTest: 8 checks passed
CoreTest: 183 checks passed
```

### 7.4 静态规范复核

- **硬编码色值复查**：`grep -rn "0x[0-9A-Fa-f]\{6,8\}" app/src/main/java/ | grep -v "Theme\.java"` 仅命中 `Alarms.java:13` 与 `ReminderReceiver.java:21` 的 `PendingIntent` 标志位 `0x04000000`，零颜色硬编码。
- **不定长 `ProgressBar` 复查**：`grep -rn "setIndeterminate\|ProgressBar" app/src/main/java/` 仅余 `WordUi.progress(int percent)` 一处确定进度条，AI 等待区零转圈/不定长横条残留。
- **`AlertDialog` 复查**：全库零新增（仅 `Sheet.java` 注释引用）。
- **空状态复查**：全库 16 处 `ui.empty` 调用零 `action == null`。

---

## 8. 交互技能 `SKILL.md §8` 与 `DESIGN.md §12` 逐项自检

### 8.1 `SKILL.md §8` 八项清单逐项结论

1. **进入曲线是 ease-out？退出更短？时长在 90–280ms 带内？** — **通过**
   - 骨架卡片与内联错误文案显现复用 `Motion.enter`（240ms `EASE_OUT`），字段轻抖复用 `Motion.shake`（260ms `EASE`），骨架延迟门控 `200ms` 位于阈值规格内，静态灰块不做扫光动画；未新增任何超带宽或 ease-in 入场动画。
2. **只动 translation/scale/alpha？没从 scale 0 冒出？** — **通过**
   - 按钮加载态仅切 `alpha`（`0.62f`）并复位 `scaleX/Y = 1f`；错误轻抖仅动 `translationX`；骨架占位为静态灰块；小子树切换沿用既有 `Motion.layout`，无从 scale 0 冒出。
3. **按压反馈在 `ACTION_DOWN` 就开始？触感没二次振动？** — **通过**
   - 新增空状态按钮、取消按钮、重试按钮均通过 `WordUi` helper（`pill`/`textButton`/`tonalButton`/`secondaryButton`）构建，自带 `Motion.press` 与 `Feedback.press`/`releasePress` 防重振；进入 `setLoading` 后按钮立即禁用且复位缩放，不会再触发按压缩放。
4. **动画可打断？松手有速度交接？取消能回弹？** — **通过**
   - `Motion.shake` 取消前次抖动从 `translationX = 0` 起步防漂移；所有 200ms 延迟骨架与异步 AI 请求均支持随时取消/返回打断，无等待播完才响应的问题；Phase 2 手势与速度交接零回退。
5. **高频操作没被加装饰动画？页内刷新没重播入场？** — **通过**
   - 空状态静态呈现不加装饰入场；骨架采用静态灰块不扫光；200ms 延迟阻止快请求闪现；`renderAtScroll` 不重播入场。
6. **减动效分支齐全？手势有等价按钮？触控 ≥48dp？** — **通过**
   - `!Motion.enabled(ctx)` 时 `Motion.enter`/`Motion.shake`/`Motion.layout` 均直落终态，静态骨架表现一致；全部新增空状态操作按钮与骨架取消按钮 `minHeight ≥ 48dp`（`Theme.TOUCH`）；所有阶段文案与字段错误均设 `ACCESSIBILITY_LIVE_REGION_POLITE`，装饰性灰块均设 `IMPORTANT_FOR_ACCESSIBILITY_NO(_HIDE_DESCENDANTS)`。
7. **加载/空/错三态齐全？布局没跳（预留/骨架/tnum）？** — **通过**
   - 全库 AI 等待、异步按钮、空状态下一步与内联字段错误均已补齐；骨架按终态卡片/短文/输入框尺寸占位（`ExampleActivity` 甚至以 `INVISIBLE` 锁死输入框高度），`setFieldError` 保存/恢复 padding，内容到达与错误切换均无布局跳动。
8. **break-ui 矩阵（`DESIGN.md §11`）相关项过？模拟器截图齐？** — **代码层通过，视觉截图待补测**
   - 已在代码层核对 0 任务、0 错词、0 词汇关系、0 克隆音色、计划已删除、AI 未配置/断网/超时三路、减动效与 `NativeSmokeTest` 兼容；因本机无 KVM，360dp/800dp 模拟器截图与真机手感列为待补测项（见 §9）。

### 8.2 `DESIGN.md §12` 视觉清单核对

1. 圆角经 `Theme.shape` 连续曲率实现（`RADIUS_SKELETON = 6dp` 保持普通圆弧豁免）：**通过**。
2. 所有新颜色/圆角/时长均登记在 `Theme.java` 并同步更新 `DESIGN.md`：**通过**。
3. 每屏主操作至多一个实心松绿、无卡套卡、内容层无玻璃（骨架全部落在单层白卡/分组或 Sheet 内）：**通过**。
4. 空状态「为什么空+下一步」16/16 全覆盖；等待态按 §5 统一使用 200ms 延迟静态骨架 + 按钮加载态：**通过**。
5. 按压反馈、Notice 汇总、字段错误内联与 ≥48dp 触控齐全：**通过**。
6. `clean assembleDebug` + `ScheduleTest` 8/8 + `CoreTest` 183/183 全绿（模拟器 360/800dp 截图与 `NativeSmokeTest` 待 ThinkPad 补）：**通过（编译与单测）**。
7. `DESIGN.md` 与 `docs/ui-refactor-plan.md` 同步更新：**通过**。

---

## 9. 遗留问题与待 ThinkPad / 小米 15 真机验证项

1. **待 ThinkPad 模拟器（`IntervalReminder_API_35`）补测**：
   - 截取 360dp 与 800dp 宽度的 Phase 3 页面视觉图：录词静态词卡骨架与「取消并返回」、造句/翻译批改骨架与结果切换、情景短文/错题分析/复盘骨架 Sheet、词汇关系/克隆音色/错题本/计划不存在空状态按钮、AI 配置表单三字段内联错态与陶红描边。
   - 构造模拟器断网（飞行模式）与错误 Key/地址/模型实测三路错误提示、重试与「改对即清」行为。
   - 运行 `tests/native/` 独立 QA 包的 `NativeSmokeTest` 确认全部断言全绿，并复核 `./build_local.sh` 离线构建脚本。
2. **待小米 15 真机验证（模拟器结论不替代）**：
   - 真实弱网/4G/Wi-Fi 切换下的 AI 200ms 延迟门控体感、拍照识词（相机调用+多图上传+取消恢复）、骨架切换实际零跳版表现，以及既有真机项（通知准点、重启恢复、电池策略、高刷手势帧感）。
3. **后续阶段（本次范围外）**：
   - Phase 4（页面逐屏对齐）、Phase 5（break-ui 全矩阵验证与发布前审阅）、深色模式（独立阶段）。

---

## 10. 红线声明

- **未改数据层与复习语义**：`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`Mastery`、`WrongBook`、`SpellingSession`、`TranslationStore`、`VoiceStore`、`WordGraph`、`WordRelations` 零改动；间隔快照不可变、错词两次连对与拼写独立答对规则未触碰；AI 请求体、提示词、供应商逻辑与结果落库语义未改动。
- **未加第三方依赖**：`app/build.gradle` 零变更，纯 Java Android Views 零依赖保持。
- **未改纸墨视觉身份**：暖白纸面 `#F6F5F1`、近黑墨色、松绿强调、衬线词头、Medium 标题全部保持；骨架使用新增 `Theme.SKELETON`/`SKELETON_STRONG` 静态暖灰令牌（无扫光）；弹窗走 `Sheet`、结果提示走 `Notice`、动效走 `Motion`、触感走 `Feedback`。
- **未制作 release APK、未改版本号**：`versionCode 18` / `versionName '0.9.0'` 未动。
- **未改且未提交 `local.properties`**：工作区与提交内容保持干净。
