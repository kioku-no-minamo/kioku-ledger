# Material 3 Expressive（M3E）调研与落地笔记

> 3.56 的 Reports / 设置 → 关于重做依据。给下一手：改这些界面前先看这一页，别只把圆角调大就当 M3E。

## 查过的资料

官方（Material Design 3 / Android）：

- [Start building with Material 3 Expressive](https://m3.material.io/blog/building-with-m3-expressive)：M3E 的 expressive tactics——用色彩、字号、字重、间距、containment 建立层级；在一屏里混合 primary / secondary / tertiary 容器来突出主结论；强调型排版用于关键信息。
- [Material 3 Expressive: Design with emotion](https://m3.material.io/)：官方总览——vibrant color、intuitive motion、adaptive components、flexible typography、contrasting shapes。
- [Typography](https://m3.material.io/styles/typography)：15 个 baseline + 15 个 emphasized 样式；emphasized 通过更高字重 / 字距调整强调标题、标签与选中态。
- [Shape](https://m3.material.io/styles/shape)：35 个新形状 + shape morph；M3E 圆角阶梯扩到 4 / 8 / 12 / 16 / 20 / 28 / 32 / 48 / full。
- [Motion overview](https://m3.material.io/m3/pages/motion-overview/) / [Motion physics](https://m3.material.io/styles/motion/overview/how-it-works)：以 spring（damping + stiffness）替代固定 duration/easing；expressive scheme 用于 hero 与关键交互，允许 spatial 过冲。
- [Usability](https://m3.material.io/foundations/usability/overview)：先用 color / size / spacing / placement / containment 建立强层级；用 contrasting color 突出重点；分组用 subtle containers；shape morph 用于成功 / 进度 / 状态反馈。
- [Material Design 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3)：M3E 是 M3 的扩展；在 Android 上包含更新主题、组件、动效与排版（本项目不能用 AndroidX，只借设计原则）。

社区令牌参考（非官方，用来核对具体数值）：

- [M3 Expressive Web — Typography](https://m3e.kyralabs.dev/foundations/typography/)：display-large 57/64、display-medium 45/52、display-small 36/44、title-large 22/28、title-medium 16/24（emphasized 700）、title-small 14/20（700）、body 16/24 / 14/20 / 12/16（emphasized 500）、label 14/20 / 12/16 / 11/16（700）。
- [M3 Expressive Web — Shape](https://m3e.kyralabs.dev/foundations/shape/)：`large-increased 20`、`extra-large 28`、`extra-large-increased 32`、`extra-extra-large 48`、`full` pill；支持逐角不同的 partial shape。
- [M3 Expressive Web — Motion](https://m3e.kyralabs.dev/foundations/motion/)：expressive spatial spring（如 fast 0.6/800、default 0.8/…、slow …），spatial 可过冲；effects spring 不用于位移。
- [M3 Expressive Web — Layout](https://m3e.kyralabs.dev/foundations/layout/)：断点按 window size class（compact 0–599、medium 600–839、expanded 840–1199、large 1200–1599、extra-large 1600+）。

## 本项目实际采用的 M3E 原则

1. **一屏一个主结论，其余让位**
   - Reports 顶部只让「净资产」占 primaryContainer hero：`DisplayMedium` 强调字重（45sp 上限，按宽度自动缩）+ 非对称大圆角 + `tertiaryContainer` 强调圆盘；不再把净资产、试算、等式摆成三张同款卡。
   - Trial balance 用 `secondaryContainer`、Accounting equation 用 `tertiaryContainer`：各自自带标题与状态，不再套相同的 section 标题。颜色承担「这是哪一类体检」的区分。
2. **Containment 做层级，而不是靠分割线**
   - 账户余额外层 `surfaceContainerLow`（28dp 圆角），组头用大号小计 + 色点，明细放进 `surfaceContainerHigh` 的圆角内嵌面板；「账户余额」用 22sp 强调标题 + primary 竖条。
   - 页尾把凭证 / 回收站收成两张并排 tonal 行动卡（32dp 圆角、圆形图标、计数），不再两段标题 + 白卡行。
3. **排版：emphasized 不是全都 700**
   - 大标题 / hero 使用 700（项目只有 400/500/700 三档字体）；section = TitleLarge 22 / 700；体检卡标题 = TitleMedium 16 / 700；指标标签 = BodySmall / LabelSmall；数值用 500–700。
   - 长金额用 API 26 原生 autoSize 预设字号，避免手机窄屏 / 右栏面板里换行或裁切。
4. **形状：有对比才叫 Expressive**
   - hero 使用逐角不同的大圆角（TL/TR/BL 48、BR 16），体检 / 工具卡 32，分组 / 关于 28，内嵌面板 / chip 16；不是所有卡统一 16。
   - 新增 `Shape.LPlus 20 / XLPlus 32 / XXL 48`，旧 `XS/S/M/L/XL/FULL` 保留，避免大规模回归。
5. **色彩：容器角色互相衬托**
   - hero = primaryContainer；trial = secondaryContainer；equation = tertiaryContainer；tools = secondaryContainer + tertiaryContainer；账户分组用中性 surface 阶梯，只有色点取 primary / secondary / tertiary。
   - 状态 chip：成功用当前容器 on 色的 10% 状态层 + 勾；失败才用 errorContainer。不要把所有 chip 都做成同一个实心 secondaryContainer。
6. **操作分组 / 按钮组**
   - 关于卡的 Changelog（tonal）与 GitHub（outlined）并排成同一组动作；版本胶囊长按仍跑自检。GitHub 只保留 caption 说明，完整 URL 只做 contentDescription 与失败 toast，不再作为设置行的 value。
7. **动效：轻量近似 spatial spring**
   - `Motion.expressiveSpatial = OvershootInterpolator(0.9f)`，按压释放 300ms；`m3Button` 与新行动卡走 `pressScale(0.97f)`。遵守系统 animator scale（`Motion.enabled / scaled`）。
   - 没有引入 androidx.dynamicanimation；没有在页面里写裸 duration/interpolator。

## 没有照搬的部分（硬约束）

- 没有 Gradle / AndroidX / Compose / Material Components；一切仍是 framework View 手搓（`LinearLayout` / `FrameLayout` / `ImageView` / `TextView`）。
- 没有 Google Sans Flex / Roboto Flex；继续用项目内置的 Roboto 400/500/700 + Noto Sans（中文 / 日文）。
- 没有 MaterialShapes 的 35 个多边形 / 真正的 shape morph 动画（要 drawable / 自定义 Path 插值；本轮先用逐角圆角 + 状态层 + 弹性按压表达「expressive」）。
- 未改首页 / 统计 / 编辑页的整体布局；本轮只重做被点名的 Reports 与 Settings → About，并新增共享的 shape / motion / token 供后续页面使用。
