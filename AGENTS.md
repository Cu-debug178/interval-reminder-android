# 温故 IntervalReminder — Workspace Instructions

原生 Android 间隔复习应用「温故」：间隔提醒、拍照/文本录词、逐卡校对、快速复习、拼写与 AI 学习助手（可选，默认关闭）。纯 Java Views 程序化构建界面，**零第三方运行时依赖**。

## Quick Context

- **GitHub Repo（公开）**：`Cu-debug178/interval-reminder-android`，生产分支 `main`
- **包名**：`com.example.reviewreminder`；minSdk 23 / targetSdk 28 / compileSdk 35；Java 8
- **当前版本**：0.9.0（versionCode 18）。升级沿用同一签名密钥（`build/release.keystore`），**禁止**把密钥、API Key 或任何凭据提交进仓库
- **本机工程路径**：`~/AndroidStudioProjects/IntervalReminder`；模拟器 `IntervalReminder_API_35`
- **构建**：`./gradlew assembleDebug`（AGP 8.6.1 + Gradle 8.7 需要 JDK 17/21，JBR 25 不可用）；离线脚本 `./build_local.sh`
- **测试**：`tests/ScheduleTest.java`、`tests/CoreTest.java`、`tests/native/`（NativeSmoke 独立 QA 包，不读写正式数据）

## 必读文件（按任务类型）

本文件是每轮自动加载的强制规则；细节在下面两个文件里，**动手前必须打开对应文件**，不要凭记忆：

1. **任何视觉/页面工作** → 先读仓库根目录 `DESIGN.md`（设计令牌、圆角、零件映射、页面结构、验收清单）。`Theme.java` 是数值的代码唯一来源；两者不一致时改 `DESIGN.md`。
2. **任何交互/动效/手势工作** → 先读 `.agents/skills/interval-interaction/SKILL.md`（Android 版交互技能：动效决策、手势两阶段、打断与速度衔接、评审格式）。
3. **页面与交互重构任务** → 按 `docs/ui-refactor-plan.md` 的阶段推进，不要跳阶段、不要顺手改数据层。

## 产品与业务红线（UI 重构不得触碰）

1. **离线优先**：未配置 AI 时全部复习链路可用；AI 请求只在用户开启并主动触发时发出。API Key 经本机密钥库加密、只显示掩码，永不进日志/仓库/聊天。
2. **间隔快照不可变**：改默认间隔/提醒时段只影响新建任务，已有任务保留创建时的快照；间隔从上一轮实际完成时间起算，支持跨午夜时间窗。
3. **复习语义不变**：「记得」提升掌握度、「忘记了」记入错题本并降低掌握度；拼写的「独立答对」判定（提示/揭晓/跳过不计）与错词两次连对规则不得在 UI 改动中被稀释。
4. **数据结构冻结**：`Store` / `LocalStore`（SQLite v3）/ `Schedule` / `Alarms` / `ReviewSession` 的结构与算法不在 UI 重构范围内；确需改动时单独提出并说明迁移方案。
5. **每屏一个主操作**：实心松绿主按钮每屏至多一个；其余操作降级为 secondary / tonal / 文字按钮 / ⋯ 菜单。危险操作用陶红，永不与主操作同色同级。

## 工程规则

1. **技术栈锁定**：纯 Java + Android Views 程序化 UI。不引入 Compose、Material Components、RecyclerView 或任何新依赖，除非用户明确批准并说明离线构建影响（`build_local.sh` 依赖零依赖前提）。
2. **令牌唯一来源**：所有颜色/字号/间距/圆角/时长只从 `Theme.java` 取。禁止在 Activity 里硬编码 `0xFF…` 色值；确属数据可视化的分类色（如思维导图分支色）也必须先登记进 `Theme` 再引用。
3. **组件只走共用层**：
   - 按钮/行/分组/空状态/横幅 → `WordUi` 的 helper（`primaryButton`、`item`、`group`、`empty`、`banner`…）；直接 `new` 的可点控件必须显式补 `Motion.press`。
   - 弹窗/菜单/确认/选择 → `Sheet`；禁止新增 `AlertDialog`。
   - 结果提示 → `ui.toast` / `ui.error`（`Notice`）；禁止裸 `Toast.makeText`（`Notice` 内部的离页兜底与后台任务除外）。
   - 动效 → `Motion`；触感/音效 → `Feedback`。禁止在页面里散写新的 `.animate()` 时长与曲线，缺的原语先加进 `Motion` 再调用。
4. **注释写「为什么」**：非显然的状态、时序、布局约束必须有简短注释说明不变量（如 `Motion.press` 的 startDelay 重置、`Feedback.releasePress` 的双重振动防护），防止后续迭代踩回去。UI 文案保持干净，不写填充式副标题。
5. **无障碍与系统设置**：触控目标 ≥48dp；可点控件有 contentDescription 或可达文本；触感走 Android haptic API 并受应用内开关控制；音效受偏好与系统静音控制；动效受「界面动态效果」开关与系统动画时长缩放控制，关闭时状态立即呈现。

## 视觉护栏（细则见 DESIGN.md）

1. **纸与墨身份不变**：暖白纸面 `#F6F5F1`、近黑墨色、唯一松绿强调 `#1F5A4C`。禁止蓝紫渐变、霓虹/AI 味配色、粗体标题（用 Medium 500）、重阴影与描边卡片堆叠。
2. **一层视觉盒子**：禁止卡片套卡片。层级靠字重、字号、留白与发丝线，不靠边框和阴影。
3. **玻璃只许操作层、且默认不用**：内容层（词卡、列表、分组）永不放玻璃/模糊；操作层（底部标签栏、固定操作区、Sheet）默认实心。确要用半透明，只许一层、必须保证滚动内容衬底下图标可辨，并给低端设备实心兜底。
4. **圆角走连续曲率**：所有圆角面经 `Theme.shape()` / `topRounded()` 的单一实现产出连续曲率（squircle）轮廓，禁止各页面自绘圆角路径；真圆（圆点、圆形图标涟漪、开关滑钮、进度线端头）保持正圆。半径按 DESIGN.md 的偏移表取值，嵌套时同心（内半径 ≈ 外半径 − 内边距）。
5. **数字用等宽数字**：计数器、计时、日期、统计数字设置 `tnum`，避免跳动时宽度抖动。

## 交互护栏（细则见交互 skill）

1. **按压即时反馈**：所有可点控件手指按下即有涟漪 + 轻压缩放（`Motion.press`，大面积卡片用更小的缩放）；有意义的复习动作经 `Feedback` 给出与动作相称的触感/音效，导航点击不发声、不滥振。
2. **动效四问**：新增任何动画前先答——该不该动（高频操作不加动画）、目的（反馈/空间/连续性）、曲线（进入 ease-out，禁止 ease-in 进入；退出可短 ease-in）、时长（UI 动效 90–280ms 档位内）。只动 `transform`/`opacity` 类属性（translation/scale/alpha），不动画布局尺寸（小子树展开/收起的 `Motion.layout` 除外）。
3. **可打断**：任何动画被新手势/新状态打断时，从当前值续接，不跳变、不排队等播完；手势松手时把速度交给后续动画（velocity handoff），不硬停。
4. **结果必达**：保存成功/失败、已安排时间、AI 错误都必须可见（`Notice` 或字段内联错误）；AI 等长等待要有阶段文案与骨架占位，不许只剩一个转圈。
5. **零件用对名字**：骨架屏（整页/整卡等待）、下拉刷新（本应用不设，数据本地自动更新）、标签页 Tabs（页内分组，用 `Segmented`）、标签栏 Tab Bar（顶层三页，常驻）、页面指示器（圆点 ≤10 个，超过改进度线+数字）、空状态（说清为什么空 + 给下一步按钮）。映射表见 DESIGN.md。

## 改动联动清单（Impact Checklist）

1. **改 `Theme` 令牌**：同步更新 `DESIGN.md` 对应表与 `README.md` 动效表（如涉及时长）；跑模拟器截图对比首页/复习/设置三屏。
2. **改 `WordUi` 组件**：`grep` 全部调用点逐个核对（签名、内边距、涟漪、触控高度）；新增组件先想能否复用现有 helper。
3. **改 `Motion`/`Feedback` 时序**：核对 `ReviewActivity` 手势阈值与 `Feedback.pressHold` 防重振逻辑；README 动效表同步。
4. **改 `Sheet` 行为**：核对全部菜单/确认/选择调用点的取消语义（点外取消、返回键、危险确认不可误触）。
5. **改 `StageDots`/`Segmented` 语义**：圆点上限与触控高度规则见 DESIGN.md；改后在首页、计划详情、错题本三处截图核对。
6. **新页面/新流程**：先在 DESIGN.md 的页面清单登记其类型（外壳页/模态流/详情页）与主操作，再写代码。

## 验证与发布门槛

1. 改完先跑 `./gradlew assembleDebug`（零错误）与现有测试（ScheduleTest、CoreTest、NativeSmoke）。
2. UI/交互改动必须部署 debug 版到 `IntervalReminder_API_35` 模拟器，截取受影响页面/流程（360dp 与 800dp 宽度各一）供用户审阅；**用户确认预览前不制作、不发布 release APK**。
3. 涉及手势/动效的改动，额外按交互 skill 的评审清单逐项自检，并在交付说明里用 Before/After 表列出关键改动。
4. 真机相关项（相机、后台通知准点、重启恢复、厂商电池策略）模拟器结论不算数，交付时明确标注待真机验证。
