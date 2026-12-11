# 温故（IntervalReminder）UI/交互重构阶段报告 — Phase 2（手势完成度）

- **执行日期**：2026-12-11
- **基线提交**：`57b3c6a`（`main` 本地 HEAD，Phase 0/1 压平提交，v0.9.0 / versionCode 18）
- **本次范围**：仅执行 `docs/ui-refactor-plan.md` 的 **Phase 2（手势完成度）**，不涉及 Phase 3（AI 骨架屏 / 空状态）、Phase 4–5 与深色模式。
- **执行环境**：Linux 无 KVM 环境（`$ANDROID_HOME=/home/hatch/workspace/tools/android-sdk`）；使用 `~/workspace/tools/build_loop.sh` 与 `gradle clean assembleDebug` 验证，不改且不提交 `local.properties`；仅做本地单个 commit，不 push。

---

## 1. 提交信息（本地提交，未推送）

| 阶段 | 提交说明 | 推送状态 |
|---|---|---|
| Phase 2 | `feat: gesture completion — sheet drag, calendar follow, fling (phase 2)` | 本地单提交（本报告随同提交），不 push |

---

## 2. 改动文件清单及改动要点

共改动 **7 个 Java 源文件** + **2 个文档文件**（`docs/ui-refactor-plan.md` 与本报告）：

| 文件 | 改动要点 |
|---|---|
| `app/src/main/java/com/example/reviewreminder/Motion.java` | 新增手势与速度衔接共用原语，避免业务页散写裸 `.animate()`：① `rubberBand(offset, maxOffset, initialSlope)` 与精确逆函数 `inverseRubberBand(...)`（在起点处 C¹ 连续、渐进阻尼、零分配）；② `settleDuration(distancePx, velocityTowardTargetPx, minMs, maxMs)` 速度感知落位时长计算；③ `animateFloat(c, from, to, dur, interp, onUpdate, onEnd)` 可打断耦合数值动画（仅正常结束时触发 `onEnd`，被再次抓起取消时不误触发，减动效直落终态）；④ `leaveDown(v, velocityYPx, next)` 速度交接版（带下行速度时改 `EASE_OUT` + 速度缩短时长，不先刹停再加速）；⑤ `springBack(v, velocityYPx)`、`springBackX(v, velocityXPx)`、`swipeOutX(v, targetX, velocityXPx, next)` 速度感知回弹/滑出，均带减动效直落分支。 |
| `app/src/main/java/com/example/reviewreminder/Sheet.java` | 全量 `Sheet` 支持下拉拖拽关闭（默认决策：全部 Sheet 可拖）：① 在静止坐标系 `Scrim` 上同时承接点外关闭与面板拖拽（避免 `sheetView` 位移干扰 `VelocityTracker` 测速）；② 下拉 1:1 跟手并同步按进度线性淡出窗口遮罩 `dimAmount`（嵌套 Sheet 保持 `baseDim=0` 不叠加，微差节流防高频 binder IPC）；③ 越过面板高 1/3 触发一次 `Feedback.tick` 阈值轻振；松手按「位移 > 面板高 1/3 或 下行速度 ≥ 650dp/s（且位移 > 12dp）」关闭（上甩取消不误关，`ACTION_CANCEL` 必回弹）；关闭动画结束后临时清 `windowAnimations=0` 再 `dialog.cancel()` 防止重播 `sheet_out.xml` 双重动画，同时隐藏软键盘；④ 上拉走 `Motion.rubberBand(..., 28dp, 0.35)` 橡皮筋阻尼，并在 `Scrim.dispatchDraw` 绘制无缝白底延伸区（对齐 600dp 平板宽度），杜绝上拉时底部露黑缝；⑤ 动态检测 `hasInput(panel)`（`EditText`/`SeekBar`/`NumberPicker`）或 `scroll.canScrollVertically(±1)`：含输入或可滚动内容的 Sheet 仅允许从顶部把手/标题区（≥48dp 热区）起拖，且横向主导手势自动让位给子控件（`HorizontalScrollView`、`Segmented`）；⑥ 落位/关闭动画进行中再次按下可立即打断并从当前 `translationY` 接住；双指按下取消拖拽回弹；点外关闭（`closeOnTouchOutside`）与返回键（`cancelable`）语义原样保留。 |
| `app/src/main/java/com/example/reviewreminder/MainActivity.java` | 升级日历 `SwipeGrid`：① 月历卡启用 `card.setClipToOutline(true)` 使横滑网格在连续曲率圆角内裁剪；② `SwipeGrid` 改为 1:1 横向跟随（`setTranslationX` + 轻微渐隐，屏幕坐标喂入 `VelocityTracker`）；③ 保持纵滑方向锁（竖向先超 slop 即锁 `lockedVertical`，绝不抢父 `ScrollView` 纵向滚动）；④ 松手按「位移 ≥ min(84dp, 28% 宽) 或 同向速度 ≥ 480dp/s（位移 ≥ 20dp）」翻月（反向急甩取消翻月），通过 `Motion.swipeOutX` 速度衔接滑出后调用 `shiftMonth(delta)` 进入新月，未达标走 `Motion.springBackX` 回弹；⑤ 回弹或滑出提交动画全程可打断，双指按下取消回弹；⑥ 顶栏 `<` / `>` 左右按钮与「今天」胶囊等价路径完整保留。 |
| `app/src/main/java/com/example/reviewreminder/ReviewActivity.java` | 升级复习卡下滑手势：① 76dp 阈值前维持 0.86 跟随，阈值后接 `Motion.rubberBand(extra, 68dp, 0.86)` 实现 C¹ 连续渐进橡皮筋阻尼（无折点、无硬墙）并叠加轻微缩放权重；② 新增多指防护：记录 `activePointer` id，`ACTION_POINTER_DOWN` 立即取消长按与拖拽/按压并回弹，直至所有手指抬起期间屏蔽点击与误提交；③ 屏幕坐标喂入 `VelocityTracker`，修复卡片自身 `translationY` 导致测速衰减的问题，提交时把下行速度 `vy` 交给 `Motion.leaveDown(cardView, vy, next)` 实现速度衔接，未达标交 `Motion.springBack(view, vy)`；④ 回弹动画被打断时按 `Motion.inverseRubberBand` 反算起点偏移，从当前 `translationY` 无跳变续接；`deck.onInterceptTouchEvent` 在 `changing == true` 的提交滑出期收到 `ACTION_DOWN` 时立即 `finishPendingTransition()` 切换下一张卡，入场 `Motion.enter` 期间按下也即刻归位，实现提交/回弹/入场全程可打断。 |
| `app/src/main/java/com/example/reviewreminder/WordMapView.java` | 导图画布补齐松手惯性与边界钳制：① 新增 `OverScroller` + `postOnAnimation` 驱动的 `onFling` 速度衰减惯性；② 新增 `computePanBounds` / `clampTranslation`（保证画布至少留出可读边距 `min(35%视口, 96dp)` 在屏幕内，缩放、拖拽、fling 三路统一钳制，绝不把导图甩丢出屏）；③ `cancelAnim()` 同时取消双击缩放 `ValueAnimator` 与 `OverScroller` fling，`ACTION_DOWN`、`onScaleBegin`、`onDoubleTap`、`onDetachedFromWindow` 均即时打断，双击缩放打断行为保持；④ 复用预分配 `matrixValues` 数组消除 `onDraw` 帧内分配。 |
| `app/src/main/java/com/example/reviewreminder/ConnectionImageActivity.java` | 连接图查看器补齐松手惯性与一致性：① 接入 `OverScroller` + `postOnAnimation` 驱动的 `onFling`（复用已有边界钳制逻辑，速度衰减至图像边缘自然停驻）；② 平移统一收口到 `GestureDetector.onScroll` 并与 `ScaleGestureDetector` 协调，消除双指抬起一指时的跳变；③ `ACTION_DOWN`、`onScaleBegin`、`onDoubleTap`、`fit`、`onDestroy` 统一调用 `cancelAnimations()`，双击缩放与 fling 全程可打断；④ 替换原裸 `new PathInterpolator(.2f,0,0,1)` 为 `Motion.EASE`，为 `scaleLabel` 补齐 `Theme.tnum` 与 `Theme.RADIUS_CARD`。 |
| `app/src/main/java/com/example/reviewreminder/DrawingView.java` | 手绘笔迹升级为中点二次贝塞尔平滑：① 画笔启用 `Paint.Cap.ROUND` 与 `Paint.Join.ROUND`（笔宽保持恒定 `5dp`，不随速度变化）；② `ACTION_MOVE` 遍历 `getHistorySize()` 历史批采样点与当前点，以相邻采样中点为锚点、前一点为控制点调用 `Path.quadTo`；③ 过滤 `<1px` 抖动，短点轻触补 `0.1px` 落点避免圆点丢失；④ 增加 `activePointerId` 追踪，主笔指抬起（`ACTION_POINTER_UP`）即收笔，避免多指误触拉出跨屏直线。 |
| `docs/ui-refactor-plan.md` | 勾选 Phase 2 全部五项清单并标注模拟器连帧/小米 15 真机帧感待补测。 |

### 共用层调用点核对范围

- **`Sheet`**：全库 `grep -rn "new Sheet\|Sheet\." app/src/main/java/` 共覆盖 55+ 调用点（`BackupActivity`、`CreateActivity`、`DrawingActivity`、`ExampleActivity`、`ImportActivity`、`MainActivity`、`PlanDetailActivity`、`PlansActivity`、`PracticeSetupActivity`、`RelationActivity`、`ReviewActivity`、`SpeechSettings`、`SpellingActivity`、`VoiceSettingsActivity`、`WordEditorActivity`、`WrongBookActivity`）。核对全部 `cancelable` / `setCanceledOnTouchOutside` 调用：全库仅 `MainActivity.java:446`（首次设置向导 `setupSheet`）设 `setCanceledOnTouchOutside(false)`，`cancelable` 仍为 `true`；点外关闭与返回键语义 100% 保持，无任何调用方直接依赖 `Scrim` 内部实现。
- **`Motion`**：全库核对所有 `leaveDown`、`springBack`、`leave` 调用点，原重载签名全部向后兼容；对本阶段涉及的 6 个页面/控件 `grep "\.animate()"` 确认零新增裸 `.animate().setDuration(...)`（仅余用于即时打断的 `.animate().withEndAction(null).cancel()`）。

---

## 3. Before / After 对照表

| 项 | Before（Phase 1 基线） | After（Phase 2） | 依据规则 |
|---|---|---|---|
| Sheet 拖拽关闭 | 仅支持点外与返回键关闭；顶部把手仅为装饰条，不能下拉跟手，也不支持上拉反馈 | 全部 Sheet 支持下拉 1:1 跟手、遮罩同步变淡；位移 > 1/3 面板高（触发一次轻振）或下行速度 ≥ 650dp/s 速度衔接关闭；上拉渐进橡皮筋（无缝白底延伸）；含输入框/可滚动内容仅认顶部把手/标题区（≥48dp）；点外/返回键/嵌套无重复遮罩语义不变；动画中可再次抓起打断 | `DESIGN.md §5`、`SKILL.md §3.1 / §3.2`、Phase 2 默认决策 |
| 日历横滑跟随 | `SwipeGrid` 仅在 `ACTION_UP` 判定 `|dx| > 48dp` 后突变切月，拖动手势期间网格纹丝不动，无速度判定与回弹 | 月份网格 1:1 横向跟随（在卡片连续曲率轮廓内裁剪），纵滑先超 slop 即锁方向不抢页内滚动；松手按位移（≥28% 宽或 84dp）或同向速度（≥480dp/s）速度衔接滑出切月，否则速度衔接回弹；双指取消、动画全程可打断；左右 `<` `>` 按钮等价路径保留 | `DESIGN.md §7.1`、`SKILL.md §3.1 / §3.2 / §7` |
| 复习下滑手势 | 阈值前后全程固定 `0.86` 线性阻尼；无多指防护；`VelocityTracker` 受自身 `translationY` 衰减；回弹重抓会跳回 0；`changing == true` 提交动画期间吞掉触摸 | 76dp 阈值前保持 `0.86` 跟随，阈值后切入 C¹ 连续渐进橡皮筋（`Motion.rubberBand`，上限 +68dp）；记录 `activePointer` id，第二指按下立即取消并回弹；屏幕坐标测速 + `Motion.leaveDown(..., vy)` 速度衔接；重抓回弹按逆函数无跳变续接，`deck` 拦截 `ACTION_DOWN` 即时完成提交切换，回弹/提交/入场全程可打断 | `SKILL.md §3.1 / §3.2`、`docs/ui-refactor-plan.md Phase 2` |
| 画布惯性（导图 & 连接图） | `WordMapView` 与 `ConnectionImageActivity` 松手即硬停，无 fling 惯性；`WordMapView` 无平移边界钳制可拖丢出屏；连接图在 `animateMatrix` 裸建 `PathInterpolator` | 两画布统一接入 `OverScroller` + `postOnAnimation` 速度衰减 fling 与边界钳制（导图保留可读边距不丢屏、图片钳制在视口内），`ACTION_DOWN` / 缩放 / 双击缩放即时打断所有动画与惯性；连接图插值器统一至 `Motion.EASE` 并补齐缩放读数 `tnum` | `SKILL.md §0 / §3.3`、`DESIGN.md §2` |
| 绘图平滑 | `DrawingView` 在 `ACTION_MOVE` 直接 `lineTo` 折线连接，缺圆帽/圆拐角与历史采样，快速手绘呈明显折角且多指会拉出跨屏线 | 启用 `Cap.ROUND` + `Join.ROUND` 恒定 `5dp` 笔宽；遍历 `getHistorySize()` 历史点与实时点按中点二次贝塞尔（`quadTo`）平滑连接；轻触保留圆点；`activePointerId` 隔离多指干扰 | `SKILL.md §3.3` |

---

## 4. 构建与测试证据

### 4.1 迭代构建（`build_loop.sh`）

```text
=== attempt 1 ===
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect UP-TO-DATE
> Task :app:assembleDebug

BUILD SUCCESSFUL in 2m 58s
31 actionable tasks: 5 executed, 26 up-to-date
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

BUILD SUCCESSFUL in 1m 20s
32 actionable tasks: 32 executed
```

### 4.3 单元测试（`ScheduleTest` + `CoreTest`）

```text
=== ScheduleTest ===
ScheduleTest: 8 checks passed
=== CoreTest ===
CoreTest: 183 checks passed
```

### 4.4 规范静态复核

- 硬编码色值复查：`grep -rn "0x[0-9A-Fa-f]\{6,8\}" app/src/main/java/ | grep -v "Theme\.java"` 仅命中 `Alarms.java:13` 与 `ReminderReceiver.java:21` 的 `PendingIntent` 标志 `0x04000000`，零颜色硬编码。
- 裸 `.animate().setDuration(...)` 复查：本次改动的全部文件中零新增裸时长动画，所有落位/回弹/滑出动画均经 `Motion` 原语调度。

---

## 5. 交互技能 `SKILL.md §8` 逐项自检与减动效代码路径

### 5.1 `SKILL.md §8` 八项清单逐项结论

1. **进入曲线是 ease-out？退出更短？时长在 90–280ms 带内？** — **通过**
   - `Sheet` 拖拽关闭落位 `110–220ms`（`EASE_OUT` 速度交接）、回弹 `140–200ms`（`EASE_OUT`）；`SwipeGrid` 滑出 `90–150ms`（`EASE_OUT` 速度交接）、回弹 `140–200ms`（`EASE_OUT`）；`ReviewActivity` 下滑提交 `100–160ms`（带速度 `EASE_OUT`，静止 `EASE_IN`）、回弹 `140–200ms`（`EASE_OUT`）；全部位于 `90–280ms` 带内。画布 fling 走 Android 原生 `OverScroller` 物理衰减。
2. **只动 translation/scale/alpha？没从 scale 0 冒出？** — **通过**
   - `Sheet` 只动 `sheetView.translationY` 与窗口 dim；`SwipeGrid` 只动 `translationX`/`alpha`；`ReviewActivity` 只动 `translationY`/`scaleX/Y`/`alpha`（最小缩放 ≥0.95）；画布只动 `Matrix`；零布局尺寸动画、零从 scale 0 冒出。
3. **按压反馈在 `ACTION_DOWN` 就开始？触感没二次振动？** — **通过**
   - 现有 `Motion.press` / `Feedback.press` / `releasePress` 防重振机制完整保留；`Sheet` 截获拖拽时 Android 派发 `ACTION_CANCEL` 自动释放子行按压与 `pressHold`；`ReviewActivity` 拖拽激活与多指取消均显式调用 `Feedback.releasePress(view)`；阈值轻振（`Sheet` 1/3 高、`ReviewActivity` 76dp）仅在状态翻转跨过时单次 `Feedback.tick`，跨回不重振。
4. **动画可打断？松手有速度交接？取消能回弹？** — **通过**
   - `Sheet`：`ACTION_DOWN` 取消 `dragAnim` 并重置 `dismissing = false`，从当前 `translationY` 续接；关闭与回弹均经 `Motion.settleDuration` 交接 `vy`；`ACTION_CANCEL` 与上甩取消必回弹。
   - `SwipeGrid`：`ACTION_DOWN` 立即结束未完提交或接住回弹中的 `translationX`；翻月与回弹均交接 `vx`；`ACTION_CANCEL` 与反向急甩必回弹。
   - `ReviewActivity`：`deck.onInterceptTouchEvent` 即时完成 `changing` 期过渡，回弹期重抓经 `Motion.inverseRubberBand` 无跳变续接；提交与回弹均交接屏幕坐标 `vy`；多指与 `ACTION_CANCEL` 必回弹。
   - `WordMapView` & `ConnectionImageActivity`：`ACTION_DOWN` / `onScaleBegin` / `onDoubleTap` 均即时取消双击缩放动画与 `OverScroller` fling。
5. **高频操作没被加装饰动画？页内刷新没重播入场？** — **通过**
   - 未给翻面揭晓、点击、绘图笔迹等高频操作增加任何装饰动画；`fillMonth(0)` 与 `renderAtScroll` 不重播入场。
6. **减动效分支齐全？手势有等价按钮？触控 ≥48dp？** — **通过**
   - 减动效分支见 §5.2；全部手势均有等价路径（Sheet 点外/返回键/取消按钮、日历左右箭头按钮、复习可随时通过底部/点击与菜单操作、连接图与导图保留缩放/适应按钮）；`Sheet` 顶部拖拽热区保底 `Theme.TOUCH`（48dp）。
7. **加载/空/错三态齐全？布局没跳（预留/骨架/tnum）？** — **通过**
   - 复习保存失败仍走 `ui.error` + `Motion.springBack`；连接图缩放标签补齐 `Theme.tnum`；本阶段所有手势仅动合成器属性与矩阵，零布局跳动（AI 骨架与空状态按钮属 Phase 3）。
8. **break-ui 矩阵（`DESIGN.md §11`）相关项过？模拟器截图齐？** — **待补测**
   - 逻辑层已覆盖 600dp 平板 Sheet 白底延伸宽度、长内容可滚动 Sheet 与输入框 Sheet 仅认顶部把手区、100+ 轮与超长内容；因本机无 KVM，模拟器录屏/连帧截图与小米 15 真机手感列为待补测项（见 §6）。

### 5.2 减动效（`!Motion.enabled(ctx)`）手势可用性与零动画残留代码路径说明

当应用内「界面动态效果」关闭或系统 `ANIMATOR_DURATION_SCALE == 0` 时，`Motion.enabled(ctx)` 返回 `false`：

1. **`Sheet` 拖拽关闭**：
   - 跟手阶段为手指直接驱动，仍可 1:1 下拉、遮罩同步变淡、上拉橡皮筋。
   - 松手释放进入 `Motion.animateFloat(...)`（`Motion.java:112-117`）：检测 `!enabled(c)` 后**不创建 `ValueAnimator`**，同步执行 `onUpdate.accept(to)` 与 `onEnd.run()`，直接落终态（关闭时瞬移 `panelH`、清 `dim=0`、设 `windowAnimations=0` 并 `dialog.cancel()`；取消时瞬回 `translationY=0`、`dim=baseDim`），零动画残留。
2. **日历 `SwipeGrid` 横滑**：
   - 跟手阶段仍可 1:1 横拖；松手提交调用 `Motion.swipeOutX`（`Motion.java:187-190`）检测 `!enabled()` 后立即归零 `translationX=0, alpha=1` 并同步调用 `shiftMonth(delta)`（`fillMonth` 内的 `Motion.enter` 同样直接归位）；取消调用 `Motion.springBackX`（`Motion.java:177-180`）立即归位 `translationX=0, alpha=1`，零动画残留。
3. **`ReviewActivity` 复习下滑**：
   - 跟手阶段仍保持 0.86 + 渐进橡皮筋跟随与实时提示胶囊；松手提交调用 `Motion.fadeOut`（直置 `alpha=0`）与 `Motion.leaveDown`（`Motion.java:68-70` 直接复位 `translationY/scale/alpha` 并同步调用 `next.run()` 显示下卡）；取消调用 `Motion.springBack`（`Motion.java:167-170`）与 `Motion.fadeOut(..., this::resetForgetCue)` 立即归位并重置提示，零动画残留。
4. **`WordMapView` & `ConnectionImageActivity` 画布**：
   - 单指平移、双指缩放、双击缩放/适应均保持可用；`onFling` 检测 `!Motion.enabled(...)` 直接返回 `false`（松手即停、无惯性滑行残留）；双击缩放/按钮缩放的 `animateMatrix` 检测 `!Motion.enabled(...)` 直接应用目标矩阵并刷新，零动画残留。
5. **`DrawingView` 手绘平滑**：
   - 纯直接操纵曲线拟合，无动画组件，减动效下行为完全一致。

---

## 6. 遗留问题与待 ThinkPad / 小米 15 真机验证项

1. **待 ThinkPad 模拟器（`IntervalReminder_API_35`）补测**：
   - 补录/截 Phase 2 五项手势的连帧或录屏（360dp 与 800dp 平板）：Sheet 拖拽（菜单类全区拖、含输入框/长列表仅把手区拖、上拉橡皮筋与 600dp 宽白底延伸）、日历横滑跟随与纵滑锁冲突验证、复习下滑阈值前后阻尼与多指取消、导图/图片 fling 钳制、手绘贝塞尔平滑。
   - 补跑 `tests/native/` 的 `NativeSmokeTest` 确认全部仪器断言全绿，并复核 `./build_local.sh` 离线构建脚本。
2. **待小米 15 真机验证（模拟器结论不替代）**：
   - 120Hz 高刷屏下 5 项手势的实际跟手帧感、速度交接手感（`Sheet` 650dp/s、`SwipeGrid` 480dp/s、`ReviewActivity` 560dp/s 阈值实测微调余地）、高采样率触控下 `DrawingView` 历史采样曲线平滑度，以及打断瞬间的零卡顿表现。
   - 既有真机验证项：相机拍照识词、通知准点与重启恢复、厂商电池策略。
3. **后续阶段（本次范围外）**：
   - Phase 3（AI 静态骨架屏、异步按钮加载态、空状态补下一步、AI 表单内联错误）。
   - Phase 4–5（页面逐屏对齐、break-ui 全矩阵验证、发布前审阅与版本号提升）。

---

## 7. 红线声明

- **未改数据层与复习语义**：`Store`、`LocalStore`、`Schedule`、`Alarms`、`ReviewSession`、`Mastery`、`WrongBook` 零改动；间隔快照不可变、错词两次连对与拼写独立答对规则未触碰。
- **未加第三方依赖**：`app/build.gradle` 零变更，纯 Java Android Views 零依赖保持。
- **未改纸墨视觉身份**：暖白纸面、近黑墨色、松绿强调、衬线词头、Medium 标题全部未动；令牌仅从 `Theme` 取；弹窗走 `Sheet`、动效走 `Motion`、触感走 `Feedback`。
- **未制作 release APK、未改版本号**：`versionCode 18` / `versionName '0.9.0'` 未动。
- **未改且未提交 `local.properties`**：工作区保持干净。
