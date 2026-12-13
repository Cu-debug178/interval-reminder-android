# 页面与交互重构计划（v0.9.0 → 下一版）

> 目标：在不触碰数据层与复习语义的前提下，把 2026-12 收录的 UI 设计经验（连续曲率圆角、液态玻璃分层、六个界面零件、Emil 交互原则）落到全部页面。规则依据：根目录 `DESIGN.md` 与 `.agents/skills/interval-interaction/SKILL.md`；强制红线见 `AGENTS.md`。
>
> 本计划基于对 v0.9.0 代码的审计（2026-12-11）：`Theme`/`WordUi`/`Motion`/`Feedback`/`Sheet` 共用层已较完整，纸与墨身份成立；差距集中在圆角轮廓、个别零件误用、手势完成度与 AI 等待态。重构是「补齐与统一」，不是推倒重做视觉身份。

## 审计结论速览

**已达标（保持，勿回退）**

- 令牌集中在 `Theme.java`；`Sheet` 已取代全部 AlertDialog；`Notice` 结果必达且离页有 Toast 兜底。
- 按压反馈统一（涟漪+0.97 收缩+按下轻振，`pressHold` 防二次振动）；减动效双开关（应用内+系统）齐全。
- 标签栏常驻三页；模态流（复习/拼写/义项/例句/造句）解剖统一，揭晓预留布局不挤按钮。
- 复习下滑手势已有 1:1 跟随、阈值触感、速度判定（76dp / 42dp+560dp/s）、可打断回弹。
- 空状态组件 `ui.empty` 已覆盖多数页面；数字多处已用 `tnum`；平板 600dp 最大宽度与底部防误触武装期已有。

**待修（本计划处理）**

1. 圆角全是普通圆弧（`GradientDrawable`），接口曲率跳变——「硬」的来源。
2. `StageDots` 无上限：自定义间隔可达 100+ 轮，圆点宽度线性溢出且数不清（违反页面指示器 ≤10 规则）。
3. `Segmented` 总高 42dp（36+padding 6），低于 48dp 触控标准。
4. AI 等待是居中转圈+进度条，无骨架占位；个别空状态缺下一步按钮（词汇关系、克隆音色、错题本为空时只有文案）。
5. `Sheet` 不能拖拽关闭；日历横滑切月是阈值触发、无跟随；导图/图片画布无松手惯性；复习下滑阈值后仍线性阻尼、无多指防护。
6. 硬编码色值散落：`Notice` 图标/文字色、`WordMapView` 分支色、`DrawingActivity` 笔色（紫色笔与纸墨调色板关系未登记）。
7. 错误轻抖在三处重复实现；`README.md` 动效表数值与代码不一致（已在本计划落地时先行同步，见 Phase 0）。
8. 异步按钮（测试连接、保存 AI 配置等）无统一加载态，存在重复提交窗口。

## Phase 0 — 基线（半天）

- [ ] 模拟器截取 v0.9.0 全页面基线：360dp 与 800dp 各一套（主页/日历/我的/复习/拼写/录词/校对/计划详情/错题本/关系/设置各类别），存 `tests/output/baseline-v0.9.0/`。（截图基线待 ThinkPad 补：当前执行机无 KVM 与模拟器镜像；已以 `assembleDebug` + `ScheduleTest` 8/8 + `CoreTest` 183/183 作为基线证据）
- [x] 同步 `README.md` 动效表到代码现值（按压 90/210、进入 240、退出 120、Sheet 280），后续每阶段改时长同提交更新。
- 验收：基线截图齐全；后续每阶段交付附与基线的同屏对比。

## Phase 1 — 基础层（Theme / Motion / 小组件）

文件：`Theme.java`、`Motion.java`、`StageDots.java`、`Segmented.java`、`Notice.java`、`WordMapView.java`（色值登记）、`DrawingActivity.java`（笔色登记）。

- [x] **连续曲率圆角**：`Theme` 内实现连续曲率 Drawable（Path 缓存、涟漪 mask 同轮廓），`shape()`/`topRounded()` 切换实现，调用点零改动；半径按 DESIGN.md §3 目标表上调（卡 20、组 18、钮 16、字段 14、chip 12、Sheet 26）；真圆豁免逐项核对（圆点、图标涟漪、开关滑钮、进度线）。
- [x] **StageDots 上限**：total >10 时调用点改 `ProgressLine`+「第 X / N 轮」；`StageDots` 构造内加断言式钳制（>10 仍被调用时只画压缩点阵+数字兜底，不溢出）。核对首页、计划详情与任务详情 Sheet 调用。
- [x] **Segmented 触控**：标签高 36→42dp、总高 ≥48dp；滑块半径随轨道同心调整（14−3=11dp）；5 标签（语速分段与计划筛选 chip）在 360dp 下核对不截断主词。
- [x] **色值登记**：`Notice` 的图标/文字色、`WordMapView` 分支色进 `Theme`；手绘笔色登记为内容调色板并在 DESIGN.md 例外条款注明（紫色笔保留，属绘画内容色）。
- [x] **Motion 收口**：新增 `Motion.shake(view)` 合并三处重复轻抖；把散写的回弹/淡出/按压/滑块时长收进 `Motion` 命名方法（`pressDown`/`pressUp`/`springBack`/`fadeOut`/`slideX`）。
- [x] **tnum 补齐**：复习计数、拼写计数、统计数字、热力图数字统一 `tnum`（新增 `Theme.tnum` 并在 `Motion.count` 强制生效）。
- 验收：放大截图对比圆角（卡片/按钮/Sheet 顶部与普通圆弧并排）；100 轮计划首页不溢出；分段触控热区 ≥48dp；`assembleDebug`+三套测试通过；与基线同屏对比无布局漂移。（注：模拟器视觉放大截图对比与 NativeSmoke 实跑待 ThinkPad 补测）

## Phase 2 — 手势完成度

文件：`Motion.java`、`Sheet.java`、`MainActivity.java`（SwipeGrid）、`ReviewActivity.java`、`WordMapView.java`、`ConnectionImageActivity.java`、`DrawingView.java`。

- [x] **Sheet 拖拽关闭**：面板下拉跟手（遮罩同步变淡）、速度/位移判定关闭、上拉橡皮筋；点外与返回键语义不变；含输入框/可滚动内容的 Sheet 拖拽只认顶部把手区（标题区，≥48dp），不与输入/滚动冲突。
- [x] **日历横滑跟随**：月份网格横拖 1:1 位移、松手按速度/位移翻月或回弹；与纵向滚动的方向锁保持；左右按钮等价路径保留。
- [x] **复习下滑升级**：阈值后渐进阻尼（橡皮筋）；多指防护（active pointer id，第二指按下取消判定）；回弹/提交动画全程可打断复核。
- [x] **画布惯性**：导图与图片查看器松手 fling（速度衰减+边界钳制）；双击缩放打断行为保持。
- [x] **绘图平滑**：笔迹中点二次贝塞尔平滑（含历史采样点、圆形线帽/拐角与单指追踪）。
- 验收：按交互 skill §8 清单逐项自检并附 Before/After 表（见 `docs/agy-phase2-report.md`）；`clean assembleDebug` + `ScheduleTest` 8/8 + `CoreTest` 183/183 全过；减动效下手势仍可用且落位无动画残留。（注：模拟器录屏/连帧截图与小米 15 真机跟手帧感待 ThinkPad / 真机补测）

## Phase 3 — 等待与空状态

文件：`ImportActivity.java`、`CreateActivity.java`、`ExampleActivity.java`、`TranslationActivity.java`、`WrongBookActivity.java`（AI 情景短文）、`RelationActivity.java`、`VoiceSettingsActivity.java`、AI 设置相关（`MainActivity` aiSettings）及共用层（`Theme.java`、`WordUi.java`、`AiClient.java`）、`PlanDetailActivity.java`、`PlansActivity.java`、`ReviewActivity.java`、`WordEditorActivity.java`。

- [x] **AI 骨架屏**：拍照识词/AI 整理/造句批改/翻译批改与出题/情景短文/错题分析/词根对比/例句生成/导图整理/本轮复盘的等待区统一改静态灰块骨架（`Theme.SKELETON`/`SKELETON_STRONG`，无扫光，`WordUi.DelayedShow` 200ms 延迟防闪烁，减动效静态）+ live-region 阶段文案；保留取消/离开路径与「请留在此页面」提示语义。
- [x] **按钮加载态**：测试连接、获取模型、测试并保存、拍照识词/AI 整理、造句批改、例句生成、翻译出题/单题/批量批改、情景短文、导图整理按钮统一 `WordUi.setLoading` 禁用+进行中态，防重复提交；失败恢复可点并 Notice/内联重试。
- [x] **空状态补下一步**：词汇关系为空→「新建主题图」；克隆音色为空→「导入音频」；错题本为空→「去复习」；计划详情不存在→「返回全部计划」；其余空状态（筛选空、分组空、相关词空、无词计划、翻译历史空、AI 配置空、日历无记录）全部核对并补齐可达下一步按钮。
- [x] **字段错误内联**：AI 配置表单（Base URL / API Key / 模型）本地与远端字段错误统一走 `WordUi.setFieldError`（陶红描边 + 内联文案 + `Motion.shake`），Notice 只作汇总，改对即清；同步覆盖造句/例句/翻译/音色名内联表单错误。
- 验收：`clean assembleDebug` + `ScheduleTest` 8/8 + `CoreTest` 183/183 全过；断网/未配置/超时三路错误、200ms 延迟防闪烁与空状态按钮去向经代码路径全量走查（见 `docs/agy-phase3-report.md`）；模拟器截图与小米 15 真机手感待补测。

## Phase 4 — 页面逐屏对齐

每屏过 DESIGN.md §12 清单 + §11 break-ui 矩阵相关项，交付同屏前后对比截图。

- [x] **主页**：焦点卡层级（一主操作）、之后安排相对时间文案、已完成折叠动画（小子树可打断）、100+ 轮任务的进度表达。（Phase 4a 代码对齐与单测通过，360/800dp 前后对比截图待 ThinkPad 补拍）
- [x] **日历**：今天/选中/有轮次三态可辨（双圈靶心/实心盘/空心环与实心点/空心环+图例，不只靠颜色）、月份标题 tnum、选中日详情空态。（Phase 4a 完成，截图待补）
- [x] **我的与设置**：热力图图例与数字（tnum、两行高对比）、统计计数只首播（重进不重播）、设置行高与开关触感全走 Feedback、类别固定顶栏与返回路径一致。（Phase 4a 完成，截图待补）
- [x] **模态流家族**（复习/拼写/义项/例句/造句/翻译）：顶栏/进度/主卡/底部操作解剖逐屏对齐；完成页下一步层级；长词/长释义下主卡滚动与按钮可达。（Phase 4b 代码对齐完成，360/800dp 截图待 ThinkPad 补拍）
- [x] **录词/校对**：三条录入路径等权呈现（拍照为主推荐但不双主按钮）、草稿横幅、校对页码（tnum）与逐卡编辑返回路径（cursor 持久化不丢进度）。（Phase 4b 完成，截图待补）
- [x] **计划/详情/关系/错题本**：筛选分段（48dp 触控、5 标签不截断）、词表行信息密度一致、导图与列表双视图切换连续性、错题分组标题与计数（tnum）。（Phase 4b 完成，截图待补）
- [x] **朗读/备份/权限**：权限横幅动作直达系统设置、备份结果 Notice（含离页 Toast 兜底）、音色试听加载态与超时恢复。（Phase 4b 完成，截图待补）

## Phase 5 — 验证与发布门槛

- [ ] `assembleDebug` 零错误；ScheduleTest、CoreTest、NativeSmoke 全过（断言随文案变化同步更新）。（`clean assembleDebug` 零错误、`ScheduleTest` 8/8、`CoreTest` 183/183、`NativeSmokeTest` 编译零错误且本轮 Phase 0–4b 零断言破坏均已验证；`NativeSmoke` 运行时实跑与 `./build_local.sh` 待 ThinkPad 模拟器补跑，见 `docs/agy-phase5-report.md §2`）
- [ ] break-ui 矩阵全项记录（DESIGN.md §11），360/800dp、横屏、字体 1.3、减动效各一轮。（代码与数值核算全矩阵已完成并修掉 3 项验证缺陷；360/800dp、横屏、字体 1.3× 与减动效模拟器视觉实拍待 ThinkPad 补验，见 `docs/agy-phase5-report.md §3 & §5`）
- [ ] 真机清单：相机拍照识词、通知准点与重启恢复、后台电池策略、真机手势帧感——模拟器结论不替代。（代码路径审计与小米 15 逐项手测步骤已登记，待真机执行，见 `docs/agy-phase5-report.md §4`）
- [ ] 用户审阅预览截图后，才制作签名 release APK（沿用 AGENTS.md 门槛）；版本号与 README 同步更新。（保持未制作 release APK、版本号维持 0.9.0 / versionCode 18，发布前待办清单见 `docs/agy-phase5-report.md §6`）

## 待决策（重构开始前确认，不阻塞 Phase 0–1）

1. **深色模式**：做还是不做？做则整表重映射 `Theme` 深色令牌（纸墨夜间版），工作量独立成阶段；不做则在 DESIGN.md 明确「保持浅色」并处理系统深色下的系统栏协调。
2. **Sheet 拖拽范围**：全部 Sheet 可拖，还是仅菜单类可拖、含表单的 Sheet 只点外关？
3. **骨架扫光**：静态灰块（克制）还是带扫光动画（更「在加载」）？默认静态+阶段文案，扫光需单独批准。

## 明确不改

- 数据结构与调度算法（`Store`/`LocalStore`/`Schedule`/`Alarms`/`ReviewSession`）、AI 提示词与供应商逻辑、通知渠道语义。
- 纸与墨视觉身份（配色、衬线词头、Medium 标题）；不引入新依赖；不加下拉刷新；内容层不上玻璃。
