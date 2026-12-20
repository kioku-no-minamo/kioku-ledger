# Material 3 Expressive 设计规范（强制）

> **v3.57 起，整个 App 的新增 / 修改 UI 必须按这份规范做。** 不再是「Reports 和关于先试试」。
> 代码约束：无 Gradle / AndroidX / Compose / Material Components；全部用 framework View 手写。
> 发现旧页面仍是 M3 基线（12dp 同款卡、扁平列表、灰色小标题、基线 segmented button），就重构它。
> 提交前跑 `python tools/check_m3e.py` 与 `python tools/check_i18n.py`。

## 1. 查过的资料

官方 Material 3 / Android：

- [Start building with Material 3 Expressive](https://m3.material.io/blog/building-with-m3-expressive)：用 color / size / spacing / placement / containment 建立层级；混用 primary / secondary / tertiary 容器突出主结论。
- [Material 3 Expressive 总览](https://m3.material.io/)：vibrant color、intuitive motion、adaptive components、flexible typography、contrasting shapes。
- [Typography](https://m3.material.io/styles/typography)：15 个 baseline + 15 个 emphasized 角色；大字号 emphasized 仍用 500，小标题与标签用 700，body emphasized 500。
- [Shape](https://m3.material.io/styles/shape)：M3E 形状阶梯扩展到 20 / 28 / 32 / 48 / full，支持逐角形状与 shape morph。
- [Motion — how it works](https://m3.material.io/styles/motion/overview/how-it-works) / [Motion overview](https://m3.material.io/m3/pages/motion-overview/)：弹簧物理（damping / stiffness），spatial 可过冲、effects 不过冲。
- [Button groups](https://m3.material.io/components/button-groups/overview)：connected button group 取代基线 segmented button；2dp 间隙、圆外端 / 小内角、选中项 morph 成胶囊。
- [Chips](https://m3.material.io/components/chips/overview)：未选 12dp，选中 full；shape 参与表达状态。
- [Text fields](https://m3.material.io/components/text-fields/overview)：expressive 样式改为 full-round、去 active indicator、label 与 filled 对齐。
- [Navigation bar](https://m3.material.io/components/navigation-bar/overview)：flexible navigation bar，更矮；active label 改用 secondary。
- [Material Symbols](https://fonts.google.com/icons) / [Icons](https://m3.material.io/styles/icons/overview)：Rounded 风格、weight / fill / optical size / grade / roundness 轴；未选 outline、选中 filled。
- [Button groups 规范](https://m3.material.io/components/button-groups/specs)、[Icon buttons](https://m3.material.io/components/icon-buttons/overview)。

社区令牌参考（非官方）：

- [M3 Expressive Web — Typography](https://m3e.kyralabs.dev/foundations/typography/)
- [M3 Expressive Web — Shape](https://m3e.kyralabs.dev/foundations/shape/)
- [M3 Expressive Web — Motion](https://m3e.kyralabs.dev/foundations/motion/)：spring 表（见 §8）。
- [ExpressiveCSS](https://www.expressivecss.com/button-groups.html)：connected group 的 2dp / inner corner 细节。

## 2. 层级：每屏一个主结论

- **先问「这一屏的主结论是谁」**：给它 `primaryContainer` hero（非对称大圆角 48/48/16/48 或 32/16）。一屏只允许一个 primaryContainer hero。
- 次结论用 `secondaryContainer` / `tertiaryContainer` 的 tonal 卡（例如 Reports 的试算 / 会计等式），不要每张都是同一种 `surfaceContainer`。
- 中性分组卡用 `surfaceContainerLow` + 28dp；里面再嵌 `surfaceContainerHigh` + 16dp 明细面板或分段行，形成 containment，而不是靠 hairline 分隔。
- 区块标题用 **primary 4×20 竖条 + `TitleLarge` 22sp emphasized + 右侧计数**（`Components.m3SectionHeader` / Reports 的 `section`）；不要再用 14sp 灰色 TitleSmall 当大区块标题。子标题才用 `TitleMedium` 700 / `TitleSmall` 700。
- 组内留白紧凑（8–12dp），组间 24–32dp；不要给每张卡都套同一个 gap 与同一个圆角。

## 3. 排版：emphasized 不是「一律 700」

项目本地正文字体只有 400 / 500 / 700 三档（Roboto + Noto SC/JP）；另有一个仅 5 字（記憶の水面）的 Noto Serif JP Medium 子集，**只**用于 About 品牌署名这一处（见 3.90）。M3E 的 emphasized 映射：

| 角色 | emphasized 字重 | 项目实现 |
| --- | --- | --- |
| Display Large/Medium/Small、Headline L/M/S、TitleLarge | **500** | `txt(..., heavy = true)`，字号 ≥22sp |
| TitleMedium / TitleSmall | **700** | `txt(..., heavy = true)`，<22sp |
| LabelLarge / LabelMedium / LabelSmall | **700** | 按钮、chip、状态胶囊、导航 label 用 `heavy = true` |
| Body Large/Medium/Small | **500** | `txt(..., medium = true)` |

- `txt(s, TypeRole.X.size, color, medium = bool, heavy = bool)` 的 `heavy` 按**字号阈值**判断（`TypeRole.emphasizedWeight()`）：≥22sp → 500，<22sp → 700。原因：历史 API 接收 Float 字号，`TypeRole.snap()` 会丢掉 14sp LabelLarge / 16sp TitleMedium 的角色 identity；不要为此回到裸字号。
- **禁止裸字号**（`11.5f/12.5f/13f/15f/16sp` 等）；一律 `TypeRole.*.size`。新增文案优先选对 role，不要靠 `snap` 凑。
- 大金额：`ReportsPage.autoAmount()` / `setAutoSizeTextTypeUniformWithPresetSizes`（API 26+），最大走 role 字号，窄屏自动缩；不要用 `setAutoSizeTextTypeUniformWithConfiguration(Float,…)`（签名要 int+unit，编译不过）。
- `TypeRole.emphasizedWeight()` 不是「重要就 700」的开关；大标题 700 会显笨重。

## 4. 形状：语义角色，不是全局改数字

`Shape`（`Palette.kt`）：`XS 4 / S 8 / M 12 / L 16 / LPlus 20 / XL 28 / XLPlus 32 / XXL 48 / FULL`。
**不要全局改 `Shape.M/L/XL`**（FAB、chip、按钮各自依赖）。用语义：

| 用途 | 形状 / 容器 |
| --- | --- |
| 页面主结论 hero | `primaryContainer` + `roundBgCorners([XXL, XXL, L, XXL])`（TL/TR/BR/BL）或 32/16；`clipToOutline = true` |
| tonal 体检 / 工具卡 | `XLPlus 32` |
| 页面分组卡 / About 卡 / hero 次级卡 | `XL 28`，`surfaceContainerLow`（About 用 `surfaceContainerHigh`） |
| 内嵌面板 / 分段行 / 输入框 | `L 16` 或 `FULL`（M3E text field 用 full-round） |
| Chip | 未选 `M 12`；选中 `FULL`（形状参与状态） |
| Connected button group | 组内 2dp 间隙；外端 `FULL`，内角 `S 8`；选中项变 `FULL` 胶囊 |
| FAB | `L 16`；按压 morph → `LPlus 20`（`pressMorph`） |
| Dialog / Bottom sheet | `XL 28`（不要 raw `28f`） |
| 导航指示器 | `FULL`，56×32（flexible bar） |

- `roundBgCorners(fill, floatArrayOf(TL, TR, BR, BL))`：顺序是 TL,TR,BR,BL，别写反。
- 不要「所有卡都 48」「所有标题都 700」——M3E 的对比来自受控的层级。

## 5. 颜色与状态

- 只用 `Colors` 角色 + `withAlpha` / `mix`；不要字面量色值（Palette 兜底、透明/遮罩除外）。
- Hero = `primaryContainer`；支持 / 选中 = `secondaryContainer`；真正不同的辅助结论 = `tertiaryContainer`；中性分组 / 数据表用 surface 阶梯。
- 状态成功：用当前容器 on 色的 10% 状态层 + 勾（不要压在 tonal 卡上再放实心 secondaryContainer）；失败才 `errorContainer` / `onErrorContainer`。
- 状态层统一 `StateLayer.*`；`rippleBg` / `rippleOutlineBg` / `rippleBgCorners`。
- 动态色优先；深浅色都要截图检查对比度。分类色用 `categoryColor*` / `categoryContainer`，不要绕过。

## 6. 列表、按钮、组件

- **Expressive list（分段行）**：行间 2dp；一组外端 16dp、内角 4dp；选中 `secondaryContainer` + 非颜色线索（check / 3dp 指示条 / filled icon）；行高 56/72dp、触摸目标 ≥48dp。设置页、账户页、周期、凭证、汇率、备份、首页记录都用这一语言。数据密集只读表（Reports 账户明细）可用 48dp 行 + 嵌面板。
- **按钮**：`m3Button`，40dp 高、FULL、`LabelLarge` 700、前置图标 20dp、`pressScale(0.97)`；Filled / Tonal / Outlined / Text。Dialog 动作、Editor Save/Delete 也走工厂或等价样式。
- **Connected button group**：`m3ConnectedButtonGroup`（旧 `m3SegmentedButton` 已 deprecated）。仅用于互斥选择；不要一行动作按钮用它。
- **Chip**：`m3InputChip`（未选 12dp outline，选中 FULL + secondaryContainer + 勾）；关闭用 `ic_close` 图标，不再用「✕」文字。
- **FAB**：56dp、primaryContainer、16dp 圆角、press morph 16→20dp；长按更多；`contentDescription = new_entry`。
- **Top app bar**：大标题 DisplaySmall 500；收起 TitleLarge 500；副标题 TitleMedium 500；滚动 0..40dp 内高度 120/100→64dp，同时背景 `surface` → `surfaceContainer`（`mix`）。
- **Flexible navigation bar**：64dp 高、56×32 指示器；active label `secondary` 700；active icon 用 **filled** 变体、inactive 用 outline；rail 仍 80dp 宽、同套语义。
- **Dialog / sheet**：28dp；标题 HeadlineSmall 500 / TitleLarge；正文 BodyMedium；动作 LabelLarge 700；sheet 标题也按角色；不要基线 14sp 灰按钮。
- **Text fields**：M3E full-round filled/outlined；去基线 4dp 方框；输入文字 BodyLarge/16（或字段角色），不要 15sp 裸值。
- **Pickers**：日期格 / 箭头触摸 ≥48dp（视觉可 40）；选中用 primaryContainer/FULL；月份切换可加 spatial/effects。Time picker 用 M3E 时间输入或明确 M3E 的选中带，不要基线滚轮样式原样留着。

## 7. 图标与品牌

- **统一 Material Symbols Rounded**（`tools/fetch_material_icons.py` 生成）：普通 outline `wght=500`；选中 / 激活 `FILL=1`。不再手写旧 Material Icons 路径、不再混用 Outlined。
- 固定命名：`ic_home / ic_home_fill / ic_stats / ic_stats_fill / ic_reports / ic_reports_fill / ic_settings / ic_settings_fill / ic_add / ic_back / ic_check / ic_close / ic_chevron_left/right / ic_filter`；`ui_*` + `ui_*_fill`；`cat_*`（filled，首页徽章 / 选中 chip）+ `cat_*_line`（outlined，未选 chip）。
- 语义映射：预算 `ui_budget`；账户 `ui_accounts`；周期 `ui_recurring`；账本 `ui_books`；备份 `ui_backups`；清空 `ui_delete_forever`；流水 `ui_vouchers`；Changelog `ui_history`；回收站 `ui_delete`；GitHub `ui_open_in_new`；状态 `ui_check_circle_fill` / `ui_error_fill`。不要再拿一个图标硬兼三职。
- 分类图标：`categoryIconRes`（filled）/ `categoryIconLineRes`（outline）。`legacyKey` 不改；自定义科目共享 `cat_other`（`more_horiz`），独立图标需 schema 字段，属未来工作。
- 图标按钮触摸目标 ≥48dp；纯装饰 ImageView 设 `importantForAccessibility = NO`；图标按钮必须有 `contentDescription`（FAB 用 `new_entry`；返回用 `back`；月份用 `a11y_prev_month/a11y_next_month` 等）。
- **品牌母题 Minamo Drop · 一滴 · 二重波**（`kioku-no-minamo` = 記憶の水面；项目 `minamo-ledger`）：一滴「记忆」落在水面，两圈涟漪。应用图标 = 深靛蓝→水青渐变 + 浅水色圆盘 + 靛蓝 bead/双涟漪；不含 ¥、不含文字、不押注货币。`ic_launcher_monochrome` 用同一几何的线描。`brand_minamo_mark.xml` 是 24dp 单色可 tint 版本，用于 About 品牌圆盘、Reports hero orb、空状态水印、小组件品牌行。About 写 `kioku-no-minamo · 記憶の水面`；README / LICENSE / 版权归属用 kioku-no-minamo；仓库 `github.com/kioku-no-minamo/minamo-ledger`。

## 8. 动效：物理弹簧，不是时长表

**3.57 起删除了 `Motion.emphasized*` / `standard*` / SHORT/MEDIUM/LONG 与所有 cubic-bezier 过渡。** 只允许：
`M3ESpring`（纯 Kotlin，`Spring.kt`）+ `MotionSpec` / `MotionSpec.runSprings`（Android 适配，`Motion.kt`）。不引入 AndroidX DynamicAnimation。

### 8.1 令牌（M3E motion tokens）

| token | expressive ζ / k | settle ms | standard ζ / k | settle ms |
| --- | --- | --- | --- | --- |
| fast-spatial | 0.6 / 800 | 420 | 0.9 / 1400 | 229 |
| default-spatial | 0.8 / 380 | 475 | 0.9 / 700 | 324 |
| slow-spatial | 0.8 / 200 | 655 | 0.9 / 300 | 496 |
| fast-effects | 1 / 3800 | 149 | 同 expressive | 149 |
| default-effects | 1 / 1600 | 230 | 同 expressive | 230 |
| slow-effects | 1 / 800 | 326 | 同 expressive | 326 |

- 作用域：**spatial** = translation / scale / rotation / corner radius / 形状 / 高度（可过冲）；**effects** = alpha / color / elevation（ζ=1，永不过冲）。
- 默认使用 **expressive** scheme；不为单个调用点临时换 scheme。需要更安静的状态过渡可用 standard spatial 令牌（`M3ESpring.standard*`），但 `MotionSpec` 预置入口是 expressive。
- 实现：`SpringCurve` 用闭式阻尼响应（1ms 采样 + 插值）；`SpringInterpolator` 包成 `TimeInterpolator`；`MotionSpec.runSprings(ctx, spatial, effects, startDelayMs, onEnd) { sp, ef -> }` 同时驱动两套曲线。
- **不要再用固定 duration/cubic-bezier 表达运动。** `MotionSpec.*Ms(ctx)` 只用于 `ViewPropertyAnimator` 的 spring settle 时长或延迟；`MotionSpec.runSprings` 自己处理时长。
- 系统动画倍率由 framework 应用；`Motion.scaled` **不再**乘 `ANIMATOR_DURATION_SCALE`（否则 0.5× 被双乘成 0.25×）。`Motion.enabled` 用 `ValueAnimator.areAnimatorsEnabled()`；减少动态效果时 `runSprings` 立即落终态。
- 取消与竞争：新的过渡先 cancel 旧 animator（`navMotion/fabMotion/pillMotion` 等），`onEnd` 只在非取消时触发；移除视图用 `runSprings` 的 `onEnd`，不用 `postDelayed` 猜时长。
- 手势（BottomSheet 拖动）用 `VelocityTracker` 判收/回弹；回弹用 fast spatial（从当前位移出发），不要瞬跳回 0。

### 8.2 动效语义

| 场景 | spatial | effects |
| --- | --- | --- |
| FAB / 按钮按压 | fast spatial（scale + FAB radius 16→20） | — |
| 底部导航指示器 / 同 tab 脉冲 | fast spatial（scale） | fast effects（alpha） |
| FAB 滚动收起 / 出现 | fast / default spatial（translationY） | fast / default effects（alpha） |
| Dialog 进出 | default / fast spatial（scale .9→1 / →.94） | default / fast effects（alpha） |
| BottomSheet 进出 / 回弹 | default / fast spatial（translationY） | default / fast effects（scrim alpha） |
| Fade-through 页面切换 | default spatial（scale .92→1） | old fast / new default effects；app bar 随 new effects |
| Shared-axis X 页面切换 | old fast / new default spatial（±16/24dp） | old fast effects；新页必须不透明底 |
| Container transform（编辑页） | default spatial（裁剪矩形 + 圆角，`MorphContainer`）；返回时 editor / FAB / AppBar 的 alpha 按 spatial 进度晚段淡出 / 淡入 | 进入：fast effects 展开 editor；返回不可用 fast effects 从第一帧淡出 editor（会透出 Home） |
| Keypad 展开 / 收起 | default / fast spatial（height，clamp） | fast effects（alpha） |
| 列表进入 | fast spatial（translationY 12dp，stagger ≤ 8 行 / 22ms） | fast effects（alpha） |
| Dialog / 列表项 / chip 选中 | fast spatial（scale / shape） | fast effects（color / alpha） |
| Charts（如实现 reveal） | default spatial（clamp 0..1） | fast effects |

> Container transform 用 `MorphContainer` 真正裁剪目标页（内容按最终尺寸布局，clip rect 从来源记录行 / FAB 展开到全屏，圆角 16→0）；不是整页缩放。来源坐标用 window→host 换算并 clamp；关闭时回到保存的起点。
>
> **返回方向（3.66 修）**：editor 收拢期间保持不透明，spatial **0.60→1** 才淡出；FAB 只在 **0.80→1** 淡入（不能一开始就浮在键盘上）；Home AppBar 在 host 之外，`buildPage(0)` 后先 `alpha=0`，spatial **0.25→0.60** 淡入（`onEnd` 复位 1），否则 `Minamo Ledger` 会立刻盖住 `New record`；`transforming` 期间 `HomeView` 的行 stagger 跳过，避免返回后列表重新入场。用 root `screenrecord` 逐帧看，不要只看结束截图。
>
> **返回落点**：FAB 来源别用打开时保存的 `lastMorphRect`（可能带滚动收起位移）。`lastMorphFromFab` 标记来源；`closing` 在 `transforming=true` 前 `resetFabScroll()` 复位位移，终点取 live `rectInHost(fab)`；记录行来源仍回原行。
>
> **坐标空间（3.67 修）**：`MorphContainer` 是 `host` 的子视图，`host` 有 `paddingTop=状态栏 inset`（本机 ~135px，rail 还有 left padding）；`rectInHost()` 是 host 窗口坐标。`morph.setMorph` 前必须减 `host.paddingLeft/Top`（`fullRect` 也要用 local 的 `(-padL,-padT,hostW-padL,hostH-padT)`），否则整张裁剪矩形下移一个状态栏高度，返回黑底停在 FAB 下方。日志里的 rect 都在 host 空间、看着对齐也可能画面偏；必须录屏看 FAB 下方是否有黑块。
>
> **编辑行返回要恢复滚动**（3.68 修）：`lastMorphRect` 是滚动后的屏幕坐标；重建 Home 若从顶部开始，落点就跑到第一条。`openEditor` 记 `homeScrollY`，HomeView 首次 layout 后 `scrollTo` 恢复，并同步 `applyAppBarHeight` 与 FAB 收起态（`hideFabImmediately()`；container 收尾用 `hideFabAtEnd` 决定是否 `resetFabScroll`）；`transforming` 期间 scroll listener 不抢 `setFabScrolled`；恢复滚动 / 从编辑保存返回不播行 stagger。普通切 tab / 换月 / 筛选仍从顶开始（`homeScrollRestoreY` 一次性消费）。
>
> **容器里必须有 incoming 内容**（3.69 修）：返回只把 editor 放进 `MorphContainer` 时，editor alpha 到 0 后只剩不透明 `c.surface` 空板（黑/白矩形），直到 onEnd。打开行时 `snapshotRow(origin)` 保存行 Bitmap；返回时作为 incoming ImageView 贴在 target local rect，editor 到 spatial 0.78→1 才淡出；FAB 路径整块 morph 0.92→1 淡出。**不要用“把 editor alpha 提前淡到 0”解决重影**——那是 3.66 的错路。
>
> **官方时长（3.69）**：`Spring.kt` 的 settleMs 以 M3 Web conversion 表为准：spatial 350/500/650（standard slow 750），effects 150/200/300；阻尼/刚度与 `ExpressiveMotionTokens` 一致。**注意**：`runSprings` 仍是预采样 + 固定 ValueAnimator，中断零速度重启；真正的 value+velocity 状态机/retarget 尚未落地（B 未完成）。
>
> **SpringValue（3.70–3.72，B 完成）**：`SpringValue.kt` 保存 value+velocity，带初速度阻尼弹簧闭式解，再次 `animateTo` 从当前速度 retarget，阈值收敛（30s 线性钟仅作时间基；`startDelayMs` 走 Motion.scaled）。已迁移：FAB 滚动、pressScale/pressMorph、keypad springPress、页面/tab、nav indicator、BottomSheet vy、HomeCalendar chevron/body/overlay、container transform、AppBar 淡出。`MotionSpec.runSprings` 已改写为实时 `springSolve` + 阈值收敛（剩余一次性调用点全部实时，无固定预采样时长）；`SpringCurve`/`SpringInterpolator` 仅留旧 API 定义，不在主路径。
>
> **Home 数字抬头（3.73）**：hero label = TitleMedium 16sp / 700 / 满色；Income / Balance tile label = LabelLarge 14sp / 700 / alpha 0.92（chevron 同步 0.92）；英文 tile 用短词 `Income`（复用 `income` key），`Balance` 保持；金额 45 / 22 不动。tile 文本宽约 153dp，`Income this month` 12sp 已占 ~148dp，14sp 必须缩短文案，否则英文截断。
>
> **Expressive 卡片（3.74）**：只给真实动作。Stats More views 四张图卡 ripple + pressScale(0.985) + expand 提示 → BottomSheet 放大图；Reports 试算平衡 / 会计等式 → 展开解释（SpringValue alpha/shift/rotation）；账户分组卡 → Accounts & categories（滚到 Assets 区，`accountsOpenAtAccountsSection` / `focusAccounts`）；By currency → Rates；hero / filter banner 等纯展示卡不装按钮。新增 key：stats_tap_enlarge / report_trial_hint / report_equation_hint。
>
> **无障碍 / 对比度（3.75）**：`View.a11yState(text)`（API30+ stateDescription）+ isSelected：Home hero / Income tile / 日历选日 / m3InputChip / m3ConnectedButtonGroup。Reports 小字全部 12sp+、满色；深色实测 7.18 / 5.99 / 5.83:1。Home hero 预算按钮 56dp 独立节点；Reports status 焦点节点 + chevron 48dp 独立按钮；三枚通过胶囊去掉底色；6 格网格收进展开区。`Ramp.at` 线性光混色；日历格 48dp（实测≈50×48dp）；Donut 全分类图例 + 摘要；三处计数标口径；Settings Sync 无 WebDAV 禁用 + Rate/Sync 读屏 + About 按钮同 TONAL；CSV 预览写明合并语义。

## 9. 页面模板

- **Home**：primaryContainer 非对称 hero = 本月支出（auto 金额 + 预算入口）；收入 / 结余为次级 tonal tile；月切换 rounded bar；cal 28dp 卡；`m3SectionHeader` 的最近记录；记录为分段行（选中 secondaryContainer + 非颜色提示）。
- **Stats**：总支出 hero → 环图 / 趋势（28dp 卡 + 嵌面板）→ 分类分段行；connected group 选周期。
- **Reports**：净资产 hero → trial / equation tonal 体检卡（宽屏并排）→ 账户分组（大号小计 + 下嵌明细）→ 按币种 → 两张 tonal 工具卡。
- **Editor**：金额 hero + 收支 connected group → 一组 details → 一组 meta → note；M3E full-round fields；Save/Delete 用按钮工厂；keypad 弹性。
- **Settings**：偏好 / 账本管理 / 数据 / WebDAV 四组（`settings_group_*` 标题），28dp 组 + 分段行 + 图标井；About 品牌卡（Minamo Drop、`kioku-no-minamo · 記憶の水面`、版本胶囊长按自检、Changelog/GitHub、MIT caption）。
- **二级页**：Accounts / Recurring / Vouchers / Rates / Backups 都按分组卡 + 分段行 / 嵌面板；Backups 当前状态 hero；空状态 28dp + brand 水印。
- **Overlay**：Dialog 28dp + 角色化标题/动作；BottomSheet 拖拽 + spring；DatePicker 48dp 日期格；TimePicker M3E 输入；Filter / More 用 M3E 列表与 chip。

## 10. 提交前检查

```bash
python tools/check_m3e.py       # 静态检查：旧 motion / deprecated 组件 / 裸 duration / 硬编码 28f 等
python tools/check_i18n.py      # 四语表齐平 + 占位符
.\tools\test_ledger.ps1         # 纯逻辑（含 SpringCurve token 断言）
.\build.ps1                     # 构建 + 真机安装/截图按 HANDOFF §2
```

逐条自问：

1. 这一屏唯一的 hero 是谁？有没有和它抢的同重量卡？
2. 大标题是 500 吗？标签/按钮是 700 吗？有没有到处 700？
3. 顶部/分组卡是否用了 28/32/48 的层级，而不是全 16？
4. 选中态是否有形状 / 图标 / 勾等非颜色线索？
5. 动效是否全部走 `M3ESpring` / `MotionSpec`？alpha 有没有用 spatial（会过冲）？
6. 图标是否全是 Rounded + FILL 状态？有没有拿同一个图标表达三个概念？
7. 新文案四语齐？无 you/your、无感叹号、无 emoji 当图标？
8. 深色 / 浅色都看过了吗？48dp 触摸与 contentDescription？

### 实现陷阱（3.58 回归后补）

- **单行输入框高度**：`EditText` 先设 `minHeight`、再 `setSingleLine(true)` / `isSingleLine = true` 会被内部 `setLines(1)` 重置，56dp 字段会塌成一行。顺序：`setSingleLine` → `minHeight = dp(Size.textField)`；多行备注不要 `setSingleLine`。验证用 uiautomator 看 EditText bounds（1216×2640 上 56dp = 167px）。
- **页面过渡**：只跟踪 `pageView`，不要 `host.getChildAt(0)`；新跳转先取消旧 animator、移除所有非当前页，旧页在新过渡的 `onEnd` 移除；fade-through 新页也要有不透明 `c.surface` 底。容器过渡同样维护 `pageView`。
- **编辑页与系统输入法**：记账页的内置 Keypad 不会自动让位给系统 IME。任何带 `EditText` 的对话框（汇率 / 新标签 / 新维度 / 时间）打开前先 `hideKeypadForDialog()`，`onDismiss` 再恢复；保存值优先**原地更新**（如汇率行 + `refreshAmount()`），不要在 IME 未收完时 `showPage(3, NONE)` 整页重建，否则新 editor 会被旧 IME inset 压扁；必须重建时在对话框 dismiss 里 `decorView.requestApplyInsets()`。
- **多模式输入**：汇率这类「可填 A 或可填 B」的字段用 M3E connected button group 切换，而不是两个并排输入框或让用户心算；切换模式互相预填，但要区分「用户真的改过」与「只是切换」（避免 2 位小数回算丢精度）；用 `MdDialog.positiveGuard` 做就地校验、不通过不关窗。
- **裁切卷帘的收尾**：高度从 A 缩到 B 时，若 A 的内容和 B 的内容不同，不要在动画结束才换内容（会先看到 A 顶部再闪到 B）。用一个不透明的 B 快照 overlay 淡入盖住顶部，同时把 A 的高度卷到 B 的高度，结束同帧替换；overlay 必须不透明、只 fade 内部内容，否则 A 会透上来变重影（HomeCalendar 收起态即此模式；见 `shots/cal-collapse2-sheet.png`）。
- **收起行要算上“空槽”**：固定金额槽保证对齐，但收起周条没有金额时，16dp 空槽 + 行底 + 面板底会让日期到下边界远大于表头到上边界（Home 日历 3.60 的 4 / 24dp）。无金额的收起行单独走 compact（只画日号并在触达格内垂直居中），有金额才保留金额槽；两种形态总高相同（84dp），避免换月高度跳。改完用 uiautomator 量真实 bounds，不要只调一个 padding。
- **高级功能藏在“更多”里**：多腿分录（3.62）没有改默认单腿表单的任何一步，只在「更多」加一行 `拆分为多腿`，并复用现有 `m3Button` / `m3ConnectedButtonGroup` / `m3Card` / `AmountPad` / 账户 picker / `MdDialog`；多腿页顶部 hero 显示借方合计 + 状态胶囊，行下再放一条实时横幅（编辑下方行时不用滚回顶部）。不要给每条腿再造一套内联 EditText + 自绘键盘；金额点 `AmountPad`，汇率用 `MdDialog.fieldInput`。
- **自绘 Canvas 图的规范**（3.63 Stats 四图）：颜色只从 `Colors` 角色取（分类用 `categoryColorChart`），文字用 `Font.of` + `TypeRole` 字号；不要引入图表库。入场走 `RevealableChart.reveal`（与 donut / trend 同一接口）；tab 切换只在原视图里切 visibility，不要 `showPage`。Canvas 的 `Paint.alpha` 会覆盖颜色自带 alpha，画低透明度空格时要用 `Color.alpha(color) * reveal` 而不是写死 255；色块上的字用亮度差在 `onSurface` / `onPrimary` 里挑；Sankey 小节点留最小标签高度，Radial 留足中心孔。图的选择存在 Activity（`statsChartMode`），和 `statsPeriod` 一样跨重建保留。
- **hero 别再让 56dp 圆盘撑起标签行**（3.65 方案 A）：`paddingTop + CENTER_VERTICAL` 对照圆盘会让 15dp 标签上下各空约 21dp（标签到顶 37dp、到金额 29dp），`gravity=TOP` 只会把空白挪到标签和金额之间（~49dp）。最终四个主 hero（Home / Stats / Reports / Backups）统一：`FrameLayout` + 左侧紧凑栈 `16dp → 标签 → 8dp → 金额 → 24dp 底`；56dp 圆盘 `Gravity.TOP or Gravity.END` 浮在右上（顶 16 / 右 24dp），不参与行高；标签与金额 `rightMargin = Size.heroOrb + Space.m`（68dp）避让，金额继续 `autoAmount`。Home 实测 101dp 高、16 / 8 / 24dp；保留 hero 点击、勾选态、56dp 预算圆钮、`budgetBlock`。chord 的 Total 仍放标题行胶囊，别用圆心色板挡丝带。
- **M3E 不是“越粗越像”**：`setSingleLine` 这类 framework 行为、旧页叠加这类过渡状态 bug，比圆角大小更影响观感；改完逐页 + 快速切换 + 返回都验一遍。

## 11. 刻意保留的近似与不引用的部分

- 不引入 AndroidX `EdgeToEdge` / Compose / `androidx.dynamicanimation`；弹簧用闭式阻尼采样实现，够用且能跑纯 JVM 测试。
- 没有 Google Sans Flex / Roboto Flex；正文沿用打包 Roboto + Noto SC/JP；About「記憶の水面」用 5 字 Noto Serif JP Medium 子集（Minamo Mincho，不是正文 fallback 链的一部分）。
- 没有 MaterialShapes 的 35 个多边形与真正 shape morph 动画；用逐角圆角、connected button group 形状切换、FAB corner radius morph 表达。
- 旧 `m3SegmentedButton` 仅保留 deprecated 兼容名；新代码用 `m3ConnectedButtonGroup`。
- `Shape.M` 等旧值保留原名以免破坏 FAB / chip 依赖；通过语义表而不是改全局数值迁移。
