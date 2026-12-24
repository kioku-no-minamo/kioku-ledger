# Kioku Ledger · 記憶の水面

**Kioku Ledger**（仓库 `kioku-ledger`，包名 `com.kiokunominamo.ledger`）是一个纯本地、严格复式的 Android 记账 App：用 Kotlin 手写 View，**不需要 Gradle / AndroidX / Compose**，在 Termux 里几条命令就能编译出 APK。

> Kioku（記憶）· kioku-no-minamo（記憶の水面）—— 记忆落在水面上，两圈涟漪；每一笔账，都是水面上的一滴。
> 品牌标记 **Kioku Drop · 一滴 · 二重波**（原 Minamo Drop，图形不变）由 `kioku-no-minamo` 设计：不含货币符号、不含文字。

**GitHub**：<https://github.com/kioku-no-minamo/kioku-ledger> · **作者**：kioku-no-minamo（記憶の水面）

> **快速交接**：[HANDOFF.md](HANDOFF.md)（简版） · **详细交接**：[docs/HANDOFF.md](docs/HANDOFF.md)

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/version-3.95-6750A4)
![license](https://img.shields.io/badge/license-MIT-2EA44F)
![design](https://img.shields.io/badge/design-M3%20Expressive-6750A4)

---

## 未发布工作区 · schema 18

**信用卡账户模型重构（尚未发版）。** `Credit card` 是支付工具分组，不是静态会计性质：该组叶子账户统一以信用方向记账（落库 `type=LIABILITY`，正余额为欠款、负余额为溢缴款），报表按每个账户的余额派生性质——欠款进 Liabilities，溢缴款按资产列示。单腿消费、退款、收入、手续费、周期、导入与 CSV 已按账户方向处理；账户页把全部信用卡放在独立 Credit cards 组并标注当前性质。schema **18** 的迁移会把 `credit` 组旧 `ASSET` 型账户的历史 postings 金额取反并改为 `LIABILITY`。详见 [CHANGELOG.md](CHANGELOG.md) 顶部条目。

同一工作区还包括 WebDAV 首次同步 / 地址栏修复，以及 Android 系统返回键修复：API 33+ 通过 `OnBackInvokedDispatcher` 接入统一返回优先级；底部面板、对话框嵌套金额面板、编辑页内置键盘与拆分回单腿、二级页来路都能逐层返回，连按不会穿透。

## 当前版本 · v3.95

**versionCode 109**。完整历史见 [CHANGELOG.md](CHANGELOG.md)，App 内「设置 → 关于 → Changelog」也有。

**3.95（重构：设计内核抽到 `kioku-design` submodule · 无界面改动）**
- 纯 Kotlin 设计内核移到共享仓库 [kioku-no-minamo/kioku-design](https://github.com/kioku-no-minamo/kioku-design)（当前 `v0.1.1`），以 **git submodule** 挂在 `shared/`：`TypeRole`、`Space / Size / Elev / Shape / StateLayer`、`ColorMode / 7 套 ThemePreset / AppearanceRules / AmoledColors`、纯颜色数学与 `ThemeResolver`、`M3ESpring` 弹簧。
- Android 侧只留薄适配：`Palette.kt` 的 `AppTheme.dynamicRamps(ctx)`（API 31+ 读 system accent → 共享 `Ramps`）、旧 `AppTheme.of(...)` 签名与账本专属 `categoryColor*`；页面组件 / `MotionSpec` / `SpringValue` 不动。`M3E_NOTES.md`、`COPY_STYLE.md` 移入 `shared/docs/`，作为两个 Kioku App 的单一风格来源。
- `build.ps1` / `build.sh` 自动编译 `shared/src/**/*.kt`（80 源文件 = 75 ledger + 5 shared）；`tools/test_ledger.ps1` 纳入共享源（仍 490），共享仓库独立 `tools/test_design.ps1` → 29 passed。仍无 Gradle / AndroidX / 新依赖。抽出前后 Home / Appearance（Dynamic）/ Sakura 预设的 App 内容区逐像素 diff **0**；schema 17、设备数据不变。

**3.94（外观设置：Theme 预设 / Dynamic Color / Color Mode / AMOLED Dark Mode）**
- `设置 → Preferences → Appearance` 新增二级页（id 13）：顶部当前外观预览 + 7 套 **Theme** 预设（Kioku / Sakura / Matcha / Ocean / Amber / Lavender / Graphite；只换 seed，角色结构 / 明度映射 / 版式不变）。
- **Dynamic Color**：Android 12+ 支持时默认开启（系统 Material You 色阶）；关闭或设备不支持时用所选预设。点预设会自动关闭 Dynamic Color 并立即生效，之后可再开。**Color Mode**：Follow system（默认）/ Light / Dark（强制覆盖系统深浅色，页面 / 状态栏 / 小组件同步）。**AMOLED Dark Mode**：默认关闭，仅在深色模式把 surface / 容器压到纯黑—近黑（`#000000` / `#080808` / `#0D0D0D` / `#151515` / `#1D1D1D`）。
- 外观偏好只存本机 `SharedPreferences("kioku-ledger")`（`theme_preset` / `dynamic_color` / `color_mode` / `amoled_dark`），不进账本、同步或导出包；无 schema 变更（仍 17）。

**3.93（改名 Kioku Ledger）**
- 应用名、Launcher、About、小组件、四语界面与导出文件统一为 **Kioku Ledger**；署名保留 `kioku-no-minamo · 記憶の水面`。图标视觉不变（仅品牌资源改名 `brand_kioku_mark`）。
- **原 Minamo 无损 CSV 包 → Kioku 无损 CSV 包**；**内部标识同步改为 Kioku**：`KiokuBundle` / `KiokuImport` / Kioku CSV 包（`format=kioku-ledger-csv`）/ `kioku_mincho` / `Theme.KiokuLedger` / `KiokuLedgerSelfTest` / `KiokuLedgerWidget`；数据库默认名 `kioku-ledger.db`（多账本 `kioku-ledger-<id>.db`）、prefs 与同步包标识 `kioku-ledger`、User-Agent、导出与 APK 文件名全部改 Kioku。
- **保留**：包名 `com.kiokunominamo.ledger`、作者 `kioku-no-minamo`、域名 `kiokunominamo.com`（3.93 发布时 GitHub 仓库 URL 仍为 `minamo-ledger`，随后已统一改为 `kioku-ledger`）；历史 Changelog / 旧版本验证记录保留旧名。
- **不做向前兼容**：旧 `minamo-ledger-csv` 包、旧数据库与旧 prefs 不自动识别；本机数据已手动迁移到 Kioku 命名（919 entries / 1838 postings 完整保留，导入去重表 0/0）。schema 仍为 **17**。详见 [CHANGELOG.md](CHANGELOG.md) 3.93。

**维护更新（2026-12-22，APK 仍为 v3.93 / 107，无需重装）**：三个远端路径统一改成 `kioku-ledger`——GitHub `kioku-no-minamo/kioku-ledger`、Aliyun `git@8.133.191.135:/home/git/repositories/kioku-ledger.git`、Termux `~/workspace/kioku-ledger`（Termux 本机还有 `backup` remote 的 bare 仓库同名改好）；本地三个 remote 已同步指向新路径，旧 Aliyun / Termux 路径已不存在，GitHub 旧 URL 由 GitHub 自动跳转。v3.93 APK 的 About GitHub 链接与 notices 已指向新 GitHub 地址；本次只改远端与文档，未重新打包。

**3.92（导入 / 导出体系 + schema 17 稳定 UID）**
- **Export CSV 两种格式**：Minamo 无损 CSV 包（`.zip`：`manifest.csv` + `files.csv` + 13 张表 accounts / entries / postings / tags / entry_tags / posting_tags / projects / merchants / budgets / recurring_rules / rates / rate_history / settings，含隐藏与冲销凭证、归档账户、预算、规则、汇率历史，带 SHA-256、引用与复式平衡校验）；或纯 Sprouts 兼容 19 列 CSV（UTF-16LE / Tab，保留原币与汇率、折扣、退款、转账，不再输出 Minamo 私有列）。旧 hybrid CSV 与 JSON 备份保留。
- **统一 Import CSV 页**：Minamo 包按稳定 UID 合并或对空账本完整恢复（本位币不一致会拦截），预览可排除整笔；Sprouts / 支付宝 GB18030 CSV / 微信 XLSX 四来源统一预览：分页、跨页勾选、单笔全字段编辑、批量改账户 / 分类 / 商户 / 项目 / 标签 / 纳入状态、账户映射（类型 / 分组 / 币种 / 显式汇率）、转账开关、撤销 / 重置、导入前自动 JSON 备份、单事务写入。
- **整包导入策略**：微信 / 支付宝默认 CNY 可改；微信提现 / 充值默认跳过，显式开启后才作为内部转账；退款默认配对原交易（可挂本批新凭证或旧账本已有凭证）；支付宝不计收支 / 关闭交易默认跳过；Sprouts 折扣折入原支出、正数 Expense 转为退款；逐笔保留原币 / 汇率；组合支付 / 缺汇率 / 跨币种不匹配会提示或跳过，不猜汇率。
- **schema 17**：accounts / entries / postings / projects / merchants / tags / budgets / recurring_rules / rate_history 增加稳定 UID（旧数据自动回填）；新增 `import_refs` / `import_batches`，同一文件再导入自动去重；旧 Sprouts 账本按支出 / 收入 / 转账指纹识别。旧 JSON 备份 / 恢复暂不携带 UID。

**3.91（Stats 时间范围联动 + 全图点击下钻）**
- Stats 口径条新增 **Range**：月 / 周 / 年 / Range 共用一条范围栏（‹ › 平移 + 点中间选自定义开始 / 结束日期 + 搜索筛选入口）；周 / 年可翻周 / 翻年，自定义按跨度平移，月仍跟随 Home 月份。趋势图改为跟随所选范围自适应分桶（日 / 7 天 / 月 / 年），柱子合计 = hero，修掉月趋势忽略筛选的旧问题。
- 所有视图可点击下钻到「当前范围 + 当前筛选 + 仅支出」的凭证列表：Hero 全部、Donut 切片 / 中心 / 图例 / 分类行 → 分类；趋势柱 → 该日期段；Sankey 节点 / 丝带、Chord 弧 / 丝带 → 账户→分类流；Heatmap 格子 / 行 / 星期表头、Radial 星期环 / 图例 → 科目 / 星期。放大面板内同样可点（命中即收起面板并下钻），点空白仍是放大。
- 新下钻页（id 11，Matching vouchers）按日期分组并显示条件 banner；点凭证可编辑，关闭 / 保存 / 删除回下钻页，返回键回 Stats 并保留周期 / 范围 / 图表 tab / 筛选。新增 `StatsDrillMatch` 纯逻辑与 14 项断言。无 schema 变更。

**3.90（About「記憶の水面」明朝体 + CJK 字体体检）**
- About 署名里的 **「記憶の水面」改用 Noto Serif JP Medium 明朝体**：新增仅含这 5 个字的 `minamo_mincho.ttf` 子集（4,228 bytes，改名 Minamo Mincho），只通过 span 替换该段；拉丁前缀 `kioku-no-minamo` 与拉丁语署名不变。根因是中文 / 英文界面用的 Noto Sans SC 子集没有「記 / 憶」，这两个字掉到 ROM 系统字体造成混排；专用子集后不再 fallback。
- **CJK fallback 链**：API 29+ 从 Roboto → 单一 CJK 改为 **Roboto → 主 CJK → 另一套已打包 CJK**（日语界面 JP→SC，其余 SC→JP），中文店名 / 日文备注不再掉到系统字体；**Noto Sans SC 子集补 30 个现代常用字**（咖喱、嗨、哔哩哔哩、馄饨、螺蛳粉、栀栀、鳕、馍、阈等，来自真实账本与 Changelog），当前账本 941 个 CJK 字全部覆盖。
- 新增 **`tools/check_fonts.py`** 守卫（四语主字体 + fallback + Mincho 5 字）；`THIRD_PARTY_NOTICES` / `licenses/NotoSerifJP-OFL.txt` / App 内许可同步。无 schema 变更。

**3.89（搜索页重构 + 多条件 AND 搜索）**
- 搜索从底部面板重构为**独立整页**：入口仍是 Home 月份条右侧搜索按钮与筛选 chip 主体；Home / Stats / Reports / Vouchers / 日历继续共用同一套条件。
- 关键字实时搜全部凭证的**备注**（主备注 / 折扣备注 / 退款备注；含转账 / 期初），带高亮片段；**每个条件都是可编辑 chip** 且全部 AND：日期 range（起止日期选择器）、类型（支出 / 收入 / 转账 / 期初）、项目、商户、标签（多选）、账户（含归档）、科目（父科目汇总子分类）、金额 range（本位币，可只填一边）。`+ Add condition` 添加、点 chip 编辑、`×` 删除、`Clear` 全清。
- 结果跨全部月份，含转账 / 期初（退款凭证不单列）；最多渲染 80 条并提示；点结果可编辑任意凭证（含转账 / 期初），关闭 / 保存 / 删除后回搜索页。Home 的日 / 收支快速筛选进搜索页时转为 Date / Type 条件；日期 range 生效时回 Home 会切到起始月。
- 修复从带系统键盘的搜索框进编辑页时，IME inset 残留把内置金额键盘拉高、编辑页只剩金额的问题。无 schema 变更。

**3.88（Search & filter 滚动手势修复）**
- 已滚动的 Notes 结果 / 筛选列表里向下滑，不再误拖整个 BottomSheet：手势起点在未到顶的滚动列表时交给列表滚回顶部；只有列表到顶后下拉才收起面板；横向滑动不误触。

**3.87（Search & filter：备注搜索大升级）**
- 搜索框可直接搜索**主备注 / 折扣备注 / 退款备注**：覆盖全账全部凭证，输入即显示 Notes 结果（日期、科目、金额、高亮片段）；点结果直接打开凭证；退款 / 折扣字段分别标 `Refund` / `Discount`。
- 可把当前关键词显式勾成**按备注筛选**并与维度 / 日期 / 方向 AND 叠加，Home 显示 `Note · “关键词”` chip；支持空格分词 AND、`"引号短语"`、全角半角 / 大小写归一。维度搜索升级为拼音 / 罗马字 / typo。
- 键盘弹起时面板自动收成紧凑结果布局（BottomSheet 让出 IME 高度，结果与 Clear/Apply 都在键盘上方）；收起键盘恢复完整列表。

**3.86（Home 两张统计卡等高）**
- Income / Balance 标题行统一最小高度 18dp（与 Balance 的 chevron 等高）；右卡不再被箭头撑高 10px，两张卡高度一致、标题与金额基线对齐。仅布局调整，schema / 数据不变。

**3.85（Not in budget + 二级子分类 + Recurring 多币种修复 · schema 16）**
- 每笔支出可选 **Not in budget**（New record / Split entry → More）：仍计入本月支出 / 报表 / 统计，但不计入 Home 预算条、按科目预算、小组件与预算卡；退款继承；Home 行带气泡。
- 科目支持**二级子分类**：Accounts & categories → top-level 科目 → Add subcategory；New record 选中父级后出现 Subcategory 行；父级预算汇总子分类花费，子分类也可单独设预算；隐藏父级 / 移动父级时子树跟随。
- **Recurring 多币种**：规则金额按账户币种显示 / 记账；外币到期按最新汇率生成含原币与汇率快照的凭证；缺汇率时该规则不记、不推进并显示 Missing rate，补汇率后下次启动补记。

**3.84（账户分组 · schema 15）**
- 账户可在 `Accounts & categories → 点账户 → Account group` 选择 Cash / Debit card / Credit card / Online payment / Account receivable / Account payable / Other；New record 的 Account 按组 tab 过滤并由组内 chips 选择，切组保持滚动位置；只影响展示，不改余额 / 分录 / 报表。

**3.83（New record 两处 UI 收尾）**
- Split into multiple legs 改为标题 + 副标题两行，不再把 FX 挤成孤字；Note 的 Optional note 改为 56dp 居中胶囊，提示 / 光标垂直居中，多行仍自动长高（Split entry 同步）。

**3.82（维度选择器统一 + 搜索 + 标签原地多选）**
- Project / Merchant / Tags 共用一个选择器：`搜索 → None → Add → 列表`；标签勾选不再重建编辑页 / 重开弹窗，滚动与选中保持；搜索支持拼音全拼+首字母、日语假名/汉字罗马字、typo 与无匹配相似度排序。读音表来源 / 许可 / 算法见 [docs/READING_TABLES.md](docs/READING_TABLES.md)。

**3.81（1.5 字体收尾）**
- 411dp + 1.5 下 Reports hero 公式与状态改上下两行；1.5 Stats / New record / Settings / Reports 审计完成。

**3.80（多屏幕 / 多倍率审计）**
- 新增 360dp / 411dp / 800dp / 914dp / 1280dp / 横屏 888×409dp 矩阵审计；修复 360dp 下 Reports 标题与 hero 公式换行问题（窄屏条件 + 上下两行）。

**3.79（FAB 安全区 + 1.3 弹层 / 1.5 Home 审计）**
- 底部留白 124→136dp，大字体日期行加 72dp FAB 安全区；FilterSheet / DatePicker / TimePicker 1.3 走查完整；Home 在 1.5 字体仍完整。

**3.78（Reports 头部自适应 + 1.3 审计）**
- `fontScale > 1.05` 时体检卡状态移到标题下方第二行（仍是独立 TalkBack 节点），`Accounting equation` 保持单行；0.9/1.0 仍紧凑单行。1.3 下 New record / MoreSheet / Set monthly budget / Stats / Settings / Reports 已走查。

**3.77（小屏 / 标准字体适配）**
- 日历收起态去掉盖住圆角的方形底色；Home 计数 `41 · this month` 改到标题下一行左侧，FAB 不再遮挡；New record 分类 chip 在字体放大时改 2 列（Transport / Shopping / Education 不再省略）。按 font_scale 0.9 / 1.0 / 1.15 / 1.3 实测，恢复 Small 0.9。

**3.76（FAB 只保留在 Home）**
- 「记一笔」FAB 不再全局悬浮：只有 Home 显示；Stats / Reports / Settings / Accounts / Recurring / Vouchers / Rates / Backups 均隐藏。Home 滚动收起、container transform、滚动恢复不变。

**3.75（P0 无障碍 + P1 打磨）**
- 筛选选中态 `isSelected` + 本地化 `stateDescription`（Home hero / Income tile / 日历选日 + 通用 chip / segmented group）；Reports 小字 12sp / 满色，深色实测对比度 7.18 / 5.99 / 5.83:1；Home hero 预算按钮独立 56dp 节点、Reports status 与 48dp chevron 独立节点；取消 3 枚通过胶囊；等式网格收进展开区。
- 深色主题线性光混色；日历触摸目标约 50×48dp；Donut 全分类图例 + 内容摘要；三处计数标口径；Settings Rate/Sync 读屏、Sync 禁用、About 按钮统一、CSV 合并说明。

**3.74（Expressive 卡片交互）**
- Stats 四张「More views」图卡整卡可按 → BottomSheet 放大图（常驻「点按放大图表」提示）；Reports 试算平衡 / 会计等式卡可按展开解释；账户分组卡 → Accounts & categories 并滚到 Assets 区；By currency 卡 → Rates。纯展示卡不加按压。

**3.73（Home 数字抬头排版）**
- Hero「Expenses this month」→ TitleMedium 16sp；tile「Income」「Balance」→ LabelLarge 14sp，alpha 0.92；英文 `Income this month` 收成 `Income`，去掉重复的 month。金额字号与布局不动。

**3.72（B 完成）**
- HomeCalendar 展开/收起与 container transform 进度迁到 `SpringValue`；`MotionSpec.runSprings` 重写为实时弹簧解算，剩余一次性调用点全部不再预采样固定时长；keypad 按压 / AppBar 淡出也换 SpringValue。

**3.71（B 第二阶段）**
- 页面 / tab 切换、nav indicator、BottomSheet（含拖拽释放 vy 初速度）迁到 `SpringValue`。仍未迁移：HomeCalendar 展开/收起、container transform 进度。

**3.70（B 第一阶段）**
- 新增 `SpringValue` 实时弹簧（value + velocity，闭式解带初速度，retarget 保留速度，阈值收敛）；已迁移 **FAB 滚动显隐** 与 **pressScale / pressMorph**。页面 / tab、sheet、日历、nav indicator、container 进度仍为旧 `runSprings`，B 尚未完成。

**3.69（container transform 收尾 + 官方弹簧时长）**
- 返回容器加入**目标行快照**作为 incoming 内容，编辑页到 spatial 0.78→1 才淡出；末段不再出现 `c.surface` 的纯黑矩形，FAB 路径整块 morph 淡出交回 FAB。
- 按 M3 官方 Web conversion 表校准 spring 时长：spatial 350/500/650（standard slow 750）、effects 150/200/300。**B 的 value+velocity 实时状态机尚未实现**（当前仍是预采样曲线 + 固定 ValueAnimator）。

**3.68（编辑 entry 返回）**
- 点列表里任意一条 entry 进 `Edit record` 再返回：**落点回到被点的那一行**（不再是第一条），并**恢复打开前的滚动位置**；AppBar 收起高度、FAB 收起态一起恢复，不重播列表 stagger。

**3.67（返回落点偏移真因）**
- `MorphContainer` 是 `host` 的子视图，`host` 顶 padding = 状态栏 inset（约 135px），但 `rectInHost` 给的是 host 窗口坐标——整个裁剪矩形被下移了一个状态栏高度，所以黑块停在 FAB 下方。现在 `fullRect / start / target` 全部减去 `host.paddingLeft/Top` 换成 MorphContainer 本地坐标，前进 / 返回两个方向一起修；3.66 的 live FAB 与返回时序保留。

**3.66（New Record → Home 返回动画）**
- **返回落点修复**：从 New Record 返回时改为落到**当前真实 FAB 矩形**（`lastMorphFromFab` + 关前复位 FAB 滚动位移），不再用打开时保存、可能带 201–238px 下滑位移的 stale `lastMorphRect`；从记录行打开的仍回原行。
- 同时修正返回容器变换时序：编辑页收拢期间不再提前透明（Home 不再重影）；FAB 等裁剪落位才淡入；Home 顶栏随裁剪淡入，不再先盖住 `New record`；morph 期间 Home 列表不再重播 stagger 入场。

**3.65（Hero · 紧凑左栈）**
- Home / Stats / Reports / Backups 四个主 hero 统一为 **紧凑左栈 + 右上浮盘**：标签 → 8dp → 金额，56dp 品牌圆盘浮在右上角、不再撑起标签行。Home hero 高 143→101dp，标签到卡顶 37→16dp，标签到金额 29→8dp；仍保留选择态、预算圆钮与点击区域。

**3.64（细节打磨）**
- **Chord**：去掉压住丝带的圆心 Total 圆盘，Total 改放卡片标题行右侧 tonal 胶囊，丝带完整穿过中心。
- **Home hero 顶边距**：保留标签与 56dp 品牌圆盘垂直居中；只把卡片顶边下移 8dp（顶 padding 24→16 + 外层 margin 12→20，标签 / 圆盘 / 金额屏幕位置不动）→ 标签到卡顶 44→36dp、hero 150→142dp。Stats / Reports / Backups 保持原样。

**3.63（Stats · 更多视角）**
- 统计页新增 **Sankey / Chord / Heatmap / Radial Bar** 四张原生 Canvas 图：账户→分类资金流向、账户 × 分类弦图、星期 × 分类热力图、周一到周日径向柱；用 M3E connected group 在「More views」区块内切换，不拉长页面，选中项跨周期 / 筛选 / 切页保留。
- 深 / 浅色与动态色均已实机核对；数据来自当前区间 + 维度筛选的支出凭证（`StatsCharts` 纯逻辑 + 10 项 JVM 断言）。

**3.62（多腿分录 · 拆分为多腿）**
- 默认记账不变；入口在记账页 **更多 → 拆分为多腿**。每腿可选科目 / 账户、金额、借 / 贷；外币腿可单独填原币与汇率；动态加腿 / 删腿；**借方合计 / 贷方合计 / 差额实时校验**，不平 / 缺科目 / 缺金额 / 缺汇率时 Save 禁用并就地提示。
- 覆盖：工资分账户、消费拆分类、货基申购 / 赎回带收益、多币种换汇带汇兑损益；能无损还原时可「切回单腿」。
- 多腿凭证在首页 / 统计 / 详情 / 编辑中按全部损益腿正确投影（拆分类各自进统计与预算，详情逐腿列示）；已有 3+ 腿凭证直接进多腿编辑器，不再被单腿表单截断；顺带修复单腿外币编辑金额显示为本位币的问题。

**3.61（首页日历留白）**
- 修正收起态上轻下重：没有金额的锚点周不再空占 16dp 金额槽，日号在 40dp 触达格里垂直居中，「上边界→表头 / 表头→日期 / 日期→下边界」统一 12dp；有金额的周仍显示金额，上下各 8dp；两种形态同为 84dp 高，切换不跳。

**3.60（首页日历）**
- 收起态补上**星期表头**（Sun…Sat），不再是一排没有上下文的 13…19；外卡 / 内嵌面板 / 本周净额 / 今天强调保持。
- **收起动画重做**：不再把整月卷成一行后突然跳到锚点周；改为不透明色板淡入「星期表头 + 锚点周」，同时展开内容用 spatial 弹簧卷起，结束同帧替换，无重影、无跳变；快速连点稳定。

**3.59（汇率 / 折算 + 编辑页显示）**
- **汇率对话框二选一**：`填写汇率`（实时预览 外币 → 本位币）或 `填写本位币金额`（自动反推折算汇率）；切换模式不丢原汇率精度；非法输入在对话框内提示，不关闭。
- **编辑页双键盘损坏修复**：打开汇率 / 新标签 / 新维度 / 时间对话框前先收起内置键盘，只留系统输入法；保存汇率原地更新汇率行与折算参考值，不再在 IME 未收完时整页重建；对话框关闭后恢复内置键盘与 insets。

**3.58（回归修复）**
- **输入框塌陷**：`EditText` 先设 `minHeight` 再 `setSingleLine(true)` 会被 `setLines(1)` 重置 → 新建 / 重命名账本、汇率、周期规则、筛选搜索、账户 / 科目重命名的字段统一恢复 56dp M3E 胶囊（顺序改到 `setSingleLine` 之后）。
- **切页残留叠加**：页面过渡改跟踪 `pageView`；新跳转前取消旧动画 / 清除非当前页；fade-through 新页补不透明底；旧页由过渡 `onEnd` 移除而不是 `postDelayed`。Reports→Settings 与快速连点多个 tab 只保留目标页，返回也不再留下僵尸页。

**3.57（全项目 M3E + 弹簧动效 + 品牌 + MIT）**
- **全 App Material 3 Expressive**：统一到一套共享设计系统（hero / tonal 卡 / 28dp 分组 / 嵌面板 / 分段列表 / connected button group / M3E chips / 弹性 press / Rounded 图标）。
- **动效改为物理弹簧**：新增纯 Kotlin `Spring.kt` + `Motion.kt`；spatial 与 effects 分开驱动，删除旧 cubic-bezier / 固定时长令牌；FAB 按压缩放 + 圆角 morph；页面、Dialog、BottomSheet、keypad、列表、导航、FAB 全部迁移。
- **图标体系重做**：所有界面图标统一为 **Material Symbols Rounded**（weight 500；选中 / 激活换 `FILL=1`）；修正设置 / 报表里一个图标兼职多个概念的问题；分类 chip 未选 outline、选中 filled。
- **新品牌 / 应用图标**：Minamo Drop（一滴 · 二重波）；About 改为动态色品牌标记 + `kioku-no-minamo · 記憶の水面`；小组件 / 空状态 / 报表 hero 都有克制的品牌细节。
- **MIT License**：新增 [LICENSE](LICENSE)、[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与完整第三方许可（Roboto / Material Symbols = Apache-2.0；Noto SC/JP = SIL OFL 1.1）。
- **文档整理**：README / HANDOFF / M3E_NOTES / COPY_STYLE / CHANGELOG 全部按 3.57 现状重写，移走过时版本表、旧运维信息与不再成立的限制描述。

**3.95 验证**：`shared/` submodule 指向 kioku-design `v0.1.0`（`0f78423`）；`build.ps1` **80 源文件 / 327 类**（75 ledger + 5 shared）；抽出前（v3.94）与抽出后（v3.95）同状态（Dynamic / Follow system / Kioku / AMOLED off / English / 深色）的 **Home、Appearance、Sakura 预设** 页面，跳过状态栏后 App 内容区逐像素 diff **0**；ledger **490 passed** + kioku-design **29 passed**（独立 `tools/test_design.ps1`）；i18n 626/552；m3e 0/0；字体通过（zh 556 / en 7 / ja 512 / la 0；Changelog 1312；Mincho 4,220）；真实样本清理后 `table_parser_test` 合成 98；真机安装 3.95 / 109，Home Dec 2026 ¥1,070.79 / ¥200.02 / −¥870.77 / 41；DB 919 / 1838 / 32 / 5 / 87 / 1 / 8 / 11，refs / batches 0；SelfTest 22 PASS（`KiokuLedgerSelfTest`）；**`KiokuLedger-3.95.apk` 11,484 KB / 11,759,958 bytes**，SHA-256 `10375ACEDA460A79CFC426B6CDD7ABC90F4B4C9F9508CD09E5FFF59C54463437`。

**3.94 验证**：真机 ColorOS / Android 16（API 36），1216×2640，English / 深色 / density 476 / font 0.9 / Baidu IME——Settings → Preferences 新增 Appearance 行（摘要 Dynamic · Follow system）；进入 Appearance 二级页无截断、无 crash；默认 Dynamic Color 开 / Follow system / Kioku / AMOLED 关。点 **Sakura**：停留在 Appearance，实时换粉调、选中卡 / 色片 / 导航更新，`dynamic_color=false`，`theme_preset=sakura`；重新打开 Dynamic Color 即回系统 Material You（预设仍为 sakura）。**Color Mode**：Light → 浅色页面与深色状态栏图标；Dark → 深色；Follow system → 回系统深色。**AMOLED**：开启后背景像素 `(0,0,0)`、分组容器 `(13,13,13)` 仍分层，当前卡显示 Dark · AMOLED；再切回 Kioku / Dynamic on / Follow system / AMOLED off，Settings 摘要恢复 Dynamic · Follow system；force-stop 重启后仍为默认动态深色，DB **919 entries / 1838 postings** 与 `import_refs` / `import_batches` 0 未变；SelfTest **22 项 PASS**（`KiokuLedgerSelfTest`）；**490 passed**（+8 appearance）；i18n **626/552**；m3e **0/0**；字体守卫通过（zh 556 / en 7 / ja 512 / la 0；Changelog 1307；Mincho 4,220）；`table_parser_test` 合成 98 passed；**79 源文件 / 325 类**；`KiokuLedger-3.94.apk`（**11,484 KB / 11,759,958 bytes**，SHA-256 `262628016363B1F1CF465776FA04D993B173B5F2A162F2D9090C0458D2A4A3DD`）。

**3.93 验证**：真机 ColorOS / Android 16，1216×2640，当前语言 中文 / 深色 / Baidu IME / density 476 / font 0.9——数据库、books.json 与 prefs 从 `minamo-*` 迁移为 `kioku-ledger.db` / `kioku-ledger.xml`，app 数据目录 grep 无 `minamo` 残留；升级 3.93 后 Home 2026年12月 **¥1,070.79 / ¥200.02 / −¥870.77 / 41 · 本月**；DB **919 entries / 1838 postings / 32 accounts / 5 tags / 87 merchants / 1 project / 8 rates / 11 rate_history / import_refs 0 / import_batches 0**；About 显示 **Kioku Ledger**、版本 3.93（versionCode 107）、`kioku-no-minamo · 記憶の水面`；APK badging `application-label: Kioku Ledger`；SelfTest **22 项 PASS**（`KiokuLedgerSelfTest`，failures=0）；**482 passed**；i18n **600/534**；`check_m3e.py` 0/0；字体守卫通过（Changelog 1301，Mincho 重新生成为 Kioku Mincho，4,220 bytes）；`table_parser_test` 合成 98 passed（真实样本副本已清理）；**77 源文件 / 316 类**；`KiokuLedger-3.93.apk`（**11,468 KB / 11,743,427 bytes**，SHA-256 `8B3679AAB2A17AD7F1D602F0C871985FD8FFFFAA64DEB72F2534194B7E0BBD77`）。

**3.92 验证**：真机 ColorOS / Android 16，1216×2640，English / 深色 / Baidu IME——schema 16→17 迁移成功（accounts 32/32 有 32 位 UID，entries 919/919 有 UID；`import_refs` / `import_batches` 建表，UID 触发器存在）。**Minamo 导出**：`.zip` 118,167 bytes，15 个条目（manifest / files + 13 表），919 entries / 1838 postings / 32 accounts / 5 tags / 34 entry_tags / 87 merchants / 8 rates / 11 rate_history；回导预览 **0 new / 0 update / 919 unchanged**。**空账本恢复**：新建临时书 → 预览 919 new、+32 accounts、+93 维 / 商户 / 标签 → Import 919，DB 计数与基线逐表一致（919 / 1838 / 32 / 5 / 87 / 1 / 8 / 11）。**Sprouts**（1133 行 → 1042 draft）：旧账本识别 882 行已导入；提交 143 行（104 支出 / 3 收入 / 18 转账 / 18 退款，退款挂旧交易成功）；4 条 CNY 行跨外币账户的转账在补上币种校验后归待处理（不落账）。**微信**（951 行）：723 纳入 / 226 中性跳过 / 2 待处理；提交 723 行（485 支出 / 221 收入 / 17 退款）、0 失败、新建 3 账户 + 87 商户；`零钱` 与 `微信零钱` 已合并映射到微信。**支付宝**（784 行）：277 纳入 / 11 跳过 / 45 待处理，另提示 38 关闭 / 413 不计收支；提交 277 行（197 支出 / 71 收入 / 9 退款）、0 失败、新建 2 账户 + 1 科目 + 99 商户。预览交互：单笔全字段编辑、全选 1042、批量改商户 → Undo 恢复、账户映射、分页均实测；临时书 / 测试备份 / 测试文件已删除，默认账本恢复 919 / 1838 / 0 refs / 0 batches 与 Home ¥1,070.79 / ¥200.02 / −¥870.77 / 41。**482 passed**（+9 bundle）；**ImportTableTest 171 passed**；i18n **600/534**；`check_m3e.py` 0/0；`check_fonts.py` 通过（Changelog 1300 CJK 全覆盖）；SelfTest 22 项 PASS（entries 919，failures=0）；**77 源文件 / 316 类**；`MinamoLedger-3.92.apk`（**11,468 KB / 11,743,429 bytes**，SHA-256 `7F7F2867A4DECE76AC466A282CA83FDB166AD0FDFEEE921BC3AD0911FEBE2C66`）。

**3.91 验证**：真机 ColorOS / Android 16，1216×2640，English / 深色 / Baidu IME——Month 范围栏 Dec 2026 ‹ → Nov 2026；Week → Dec 14–20（空态 “No expenses in this range”）‹‹ → Nov 30–Dec 6（有数据）；Range → 起止选择 Dec 1–Dec 6 → 自定义 chip / Range 选中；Year → 2026-01-01–12-31 且 trend 标题 Monthly spending；Week 下 Daily spending。下钻：Hero 38 entries；分类行 Food 26；趋势 12/1 8；Donut Other 10；Chord 面板内丝带 `ICBC Visa Dollars → Other` 44；Sankey 丝带 `ICBC → Other` 44；Heatmap Leisure×Tue 2；Radial 第二圈 Tue 8（修前误中 Mon）。下钻页行 → 编辑 → 返回 → 下钻 → 返回 Stats，周期 / 范围 / 图表 tab 保留；筛选从 SearchPage 返回仍回 Stats 且范围保留；清除后恢复。**473 passed**；i18n **488/420**；`check_m3e.py` 0/0；`check_fonts.py` 通过；SelfTest 22 项 PASS（919/919，failures=0）；DB 919 / 1838 / schema 16；**69 源文件 / 257 类**；`MinamoLedger-3.91.apk`（**11,312 KB / 11,583,685 bytes**）。

**3.90 验证**：真机 ColorOS / Android 16，1216×2640，English / 深色 / Baidu IME——英文、日本語、中文三种界面的 About 署名 `kioku-no-minamo · 記憶の水面` 中 5 个日文字全部为明朝衬线，三种语言裁剪后的署名区域 SHA-256 完全一致；浅色模式（`cmd uimode night no` 后恢复深色）同样正常；英文 Home「原切猪排咖喱蛋包饭」与日文 Home 的同一批简体中文备注均由打包字体渲染。`check_fonts.py`：zh 514 / en 7 / ja 469 / la 0 主字体缺字 0，Changelog 1282 / hardcoded 243 fallback 缺字 0，Mincho 5 字 4,228 bytes；当前账本 941 个 CJK 字全部由 SC 覆盖（修前 29 字缺、SC+JP 仍缺 12 字）。App 内 Changelog 3.90 显示正常；SelfTest 22 项 PASS（schema 16，visible 919/919）；DB 919 entries / 1838 postings；Home baseline 恢复（Dec 2026 / ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month）；**459 passed**；i18n **476/411**；m3e **0/0**；**67 源文件 / 247 类**；`MinamoLedger-3.90.apk`（**11,280 KB / 11,550,917 bytes**）。

**3.89 验证**：真机 ColorOS / Android 16，1216×2640，English / 深色 / Baidu IME——搜索页 919 entries；Account USD → 8 / + Type Transfer → 5 / + Date 2026-12-01 → 2 / + Keyword VPN → 0；Clear → 919；Keyword `VPN` → 2 条 AstrillVPN（高亮片段）；点结果打开 Edit record（含转账 / 带键盘 320ms 延迟路径），返回 / 保存 / 删除均回搜索页并保留条件；Category Food 438、Amount ¥10–20 → 191、Merchant picker 搜索 `Astrill` → 2、Tags AI → 1、Type Expense 732、Account Cash → 10 / 编辑替换 ICBC → 789、Category 父级纯逻辑断言、Archive project `renox · Archived`；Home 日 20 → `Date · 2026-12-20` 0 条；回 Home 的日期 range → 自动切到起始月 Nov 2026（346 条）；Reports banner `»Account · Cash«`；强制横屏 2640×1216 后搜索页条件 / 10 条结果保留；临时 `ZZTEST` ¥12.34 保存更新原记录、删除生成红字冲销后清理。DB 919 entries / 1838 postings / schema 16；Home ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month；SelfTest 22 项 PASS；恢复 476 / 0.9 / 竖屏 / English / 深色 / Home / Baidu IME；**459 passed**（+23）；i18n **476/411**；m3e **0/0**；**67 源文件 / 246 类**；`MinamoLedger-3.89.apk`（11,260 KB / 11,530,365 bytes）。

**3.88 验证**：真机 `e` 查询 90 条 Notes，列表向上滚到 `Show all 90` / `Filter entries` 后向下滑 → 回到 `Notes` 顶部且面板保持打开；列表顶部继续向下滑 → 正常收起；0.9 / 476 / 竖屏 / English / Baidu 输入法 / Home；DB 仍 919 entries / schema 16；436 passed；i18n 462/408；m3e 0/0；66 源文件 / 247 类 / MinamoLedger-3.88.apk（11,248 KB）。

**3.87 验证**：临时 3 笔主备注 + 1 笔退款凭证（主备注 / 折扣备注 / 退款备注）真机走查：`SEARCHNOTE` → 3 条 Notes（Note / Discount / Refund 字段高亮）、`REFU` → 仅退款备注命中原凭证；点结果命中打开对应 Edit record；按备注筛选 chip → Home 仅 1 条、hero ¥15.00、count 1；重开 chip 回填关键词；Clear + Apply 恢复；`xingba` → 星巴克（拼音维度搜索）；键盘弹起时 0.9 / 1.3 下 Notes + Clear/Apply 都在键盘上方，收起键盘列表回到 38% 上限；临时条目已删（entries 919 / postings 1838 / accounts 32 / budgets 0 / rules 0 / tags 5 / merchants 87 / rates 8）。436 passed；i18n 462/408；m3e 0/0；66 源文件 / 247 类 / MinamoLedger-3.87.apk（11,248 KB）；设备恢复 476 / 0.9 / 竖屏 / English / 深色 / Home。

**3.86 验证**：0.9 下 Home 两张统计卡均高 231px（修前 221 / 231px），Income / Balance 标题同为 y=1114–1158、金额同为 y=1175–1244；font_scale 1.3 下两卡同为 261px；恢复 0.9 / density 476 / 竖屏 / English / 深色 / Home；413 passed；i18n 457/403；m3e 0/0；65 源文件 / 238 类 / MinamoLedger-3.86.apk（11,232 KB）；DB 仍 919 entries / schema 16。

**3.85 验证**：schema 15→16 真机迁移（entries 919 / accounts 32 / tags 5 / merchants 87 / budgets 0 / recurring 0 保持）；Add subcategory → 子分类行、父 chip 保持选中、父级预算汇总子分类（285.69 → 335.69，含子分类 50.00）；Not in budget 勾选保存后 DB `not_in_budget=1`、Home 气泡、预算不含该笔（285.69 不含 50.00）；临时 USD 规则到期生成 −$15.00 @ 6.703761 → −¥100.56 且规则推进，缺汇率时不记 / 不推进并显示 Missing 提示；测试数据 / 规则 / 子分类 / 预算 / 汇率均已还原；413 passed；i18n 457/403；m3e 0/0；65 源文件 / 238 类 / MinamoLedger-3.85.apk（11,228 KB）；设备恢复 476/0.9/竖屏 / English / 深色 / Home。

**3.84 验证**：schema 14→15 真机迁移（entries 919 / tags 5 / merchants 87 保持）；Account 分组 tab / 切组保持滚动 / 新账户分组弹窗 / 账户菜单与行内组名；ICBC 测试后还原 Other；临时账户已删；392 passed；i18n 452/398；m3e 0/0；64 源文件 / 237 类 / MinamoLedger-3.84.apk（11,220 KB）；设备恢复 476/0.9/竖屏。

**3.83 验证**：411dp 0.9 / 1.5：Split 两行入口、Note 居中胶囊、Split entry 点击 / Note 聚焦 / 多行输入；构建 63 源文件 / 235 类 / MinamoLedger-3.83.apk（11,216 KB）；385 passed；i18n 443/389；m3e 0/0；恢复 476 / 0.9。

**3.82 验证**：385 passed（+31 search）；i18n 443/used 389；m3e 0/0；63 源文件 / 235 类 / MinamoLedger-3.82.apk（11,212 KB）；411dp 1.0 三个 picker + mashan/qingdap/zzzz/google + Add/None/标签原地多选；360dp 1.3 与 411dp 1.5 搜索 + 键盘 Done 完整；恢复 476 / 0.9 / 竖屏；DB 919 / 0 / 0 / USD 6.703761（临时 project/tag 已删）。

**3.80 验证**：360dp density540 1.0/1.3（Home/Stats/Reports/Settings）；914dp expanded 1.0/1.3（Home/Stats/Reports/Settings）；800dp 平板、1280dp wide（含 3 列 Settings）、888×409dp 横屏（1.0 / 1.3）Home；360dp 1.3 Reports 窄屏修复（标题单行、状态第二行）与 hero 公式上下两行；FilterSheet 1.3 短 hint 完整。构建 `60` 源文件 / `217` 类 / `MinamoLedger-3.80.apk`（11,092 KB）；纯逻辑 354 passed；i18n 441 / used=386；m3e 0/0；恢复 wm size reset / density 476 / font 0.9；DB 未变（919 / 0 / 0 / USD 6.703761）。

近期版本：`3.94` 外观设置（Theme 预设 / Dynamic Color / Color Mode / AMOLED Dark Mode）→ `3.93` 改名 Kioku Ledger（内部标识 / 数据文件 / 工具链同步改名）→ `3.92` 导入 / 导出体系（Kioku 无损 CSV 包 + Sprouts / 支付宝 / 微信预览与合并）+ schema 17 稳定 UID → `3.91` Stats 时间范围联动（月/周/年/Range + 自适应趋势）+ 全图点击下钻 / 下钻凭证页 → `3.87` Search & filter：备注 / 退款备注 / 折扣备注搜索 + 维度拼音搜索 → `3.86` Home 统计卡等高 → `3.85` Not in budget + 子分类 + Recurring 多币种（schema 16）→ `3.84` 账户分组（schema 15）→ `3.83` New record Split / Note 修正 → `3.82` 维度选择器统一 + 搜索 → `3.81` 1.5 字体收尾 → `3.80` 多屏幕 / 多倍率审计 → `3.79` FAB 安全区 + 1.3 弹层 / 1.5 Home 审计 → `3.78` Reports 头部自适应 + 1.3 审计 → `3.77` 小屏/标准字体适配 → `3.76` FAB 只保留在 Home → `3.75` P0 无障碍 + P1 打磨 → `3.74` Expressive 卡片交互（Stats 放大图 / Reports 展开 / 导航） → `3.73` Home 数字抬头排版 → `3.72` B 完成：日历/container + 实时 runSprings → `3.71` SpringValue 页面/nav/sheet 迁移 → `3.70` SpringValue 实时弹簧 + FAB/press 迁移 → `3.69` container 收尾 incoming + 官方时长 → `3.68` 编辑 entry 返回：落点回原行 + 恢复滚动 → `3.67` 返回落点坐标空间修正 → `3.66` 返回动画落点 / 时序修复 → `3.65` Hero 紧凑左栈 + 浮盘 → `3.64` Chord Total 移出圆心 → `3.63` Stats 更多视角（Sankey / Chord / Heatmap / Radial） → `3.62` 多腿分录 / 拆分为多腿 → `3.61` 首页日历垂直留白 → `3.60` 首页日历收起态 / 动画 → `3.59` 汇率折算 / 编辑页显示修复 → `3.58` 输入框 / 切页修复 → `3.57` 全项目 M3E / 弹簧动效 / Kioku Drop / MIT → `3.56` M3E Reports / About → `3.55` 科目排序与隐藏 → `3.54` 桌面小组件。更早历史全部在 [CHANGELOG.md](CHANGELOG.md)。

## 功能

| 分类 | 内容 |
| --- | --- |
| 记账 | 默认单腿：支出 / 收入；内置支出 / 收入科目 + 可手动新增、排序、隐藏，并支持**二级子分类**；每笔支出可勾选 **Not in budget**（仍计入支出 / 报表，但不进预算进度）；金额、日期、可选时刻、备注、标签。高级：**更多 → 拆分为多腿**，动态加行、借 / 贷、每腿外币原币与汇率、实时借贷平衡校验（工资分账户 / 消费拆分类 / 货基申赎带收益 / 换汇损益） |
| 非常规记录 | 长按右下角「+」→ 更多：转账（账户之间）、往来（借入 / 借出）、报销（从已有支出生成退款）、期初余额、折扣；每行显示当前状态（待还 / 待收） |
| 科目 / 账户 | 科目可增删改名、自定义排序与隐藏（隐藏只影响选择，历史 / 预算 / 报表保留；同类至少留一个可见）；账户可管理、可设币种、可重标历史汇率 |
| 首页 | 本月支出主卡、收入 / 结余、按科目预算进度、可展开月历（每天净额、今天标记、点某天筛选）、按天分组的最近记录 |
| 搜索 / 筛选 | **搜索页**（独立整页，Home 搜索按钮 / 筛选 chip 进入）：关键字实时搜备注（主 / 折扣 / 退款，全账、高亮片段）；每个条件是一个可编辑 chip 且全部 AND——日期 range、类型（支出 / 收入 / 转账 / 期初）、项目、商户、标签、账户、科目、金额 range；结果跨全部月份（含转账 / 期初），点结果编辑任意凭证并回搜索页；条件同时作用于 Home / Stats / Reports / Vouchers / 日历 |
| 统计 | **时间范围联动**：月 / 周 / 年 / Range 四口径 + 统一范围栏（‹ › 平移、点按选自定义起止日期、搜索筛选入口）；趋势随所选范围自适应按日 / 7 天 / 月 / 年分桶；环形占比、分类金额 / 百分比、日均与笔数。**全部可点击下钻**到同一范围 + 筛选 + 仅支出的凭证列表：Hero、Donut 切片 / 图例 / 分类行、趋势柱、Sankey 节点 / 丝带、Chord 弧 / 丝带、Heatmap 格子 / 行 / 星期、Radial 星期环 / 图例；放大面板同样可点。**更多视角**：Sankey 资金流向、Chord 账户 × 分类、Heatmap 星期 × 分类、Radial Bar 星期支出（原生 Canvas，随主题 / 筛选 / 周期） |
| 预算 | 按科目月度预算（没设科目预算时回落旧单一总额）；超支 / 剩余提示；填 0 清除 |
| 周期记账 | 每月、每周、每两周、每年、按工作日（跳过周末与法定节假日，调休算工作日）；支持暂停 / 次数 / 自动补记 |
| 报表 | 净资产 hero、试算平衡、会计等式（两项体检卡）、按类型分组的账户余额、按币种、凭证流水 / 回收站工具卡 |
| 凭证流水 / 回收站 | 所有凭证（含转账 / 期初 / 周期）可查看；删除是红字冲销，可在回收站恢复 |
| 导入 / 导出 | 两种导出：**Kioku 无损 CSV 包**（`.zip`，整本账本含预算 / 规则 / 汇率历史 / 隐藏凭证，可回导合并或空账本完整恢复）与 **Sprouts 兼容 19 列 CSV**。统一导入页支持 Kioku 包、Sprouts、支付宝 GB18030 CSV、微信 XLSX：分页可编辑预览、跨页多选、批量维度 / 纳入状态、账户映射与币种 / 显式汇率、内部转账开关、退款配对、先预览再事务写入、导入前 JSON 备份；同文件重导 / 旧 Sprouts 账本去重 |
| 数据管理 | 单账本 SQLite；多账本；本地快照备份 / 预览 / 恢复；JSON 整包 WebDAV 同步；同步冲突提示（时间新者胜） |
| 外观 | `设置 → Preferences → Appearance`（id 13）：**Theme** 7 套预设（Kioku / Sakura / Matcha / Ocean / Amber / Lavender / Graphite；只换 seed，角色 / 结构 / 明度不变）、**Dynamic Color**（Android 12+ 默认开，跟随系统 Material You；点预设自动关闭，可再开）、**Color Mode**（Follow system / Light / Dark）、**AMOLED Dark Mode**（默认关；深色下纯黑 surface + 近黑容器）；当前外观预览；只存本机偏好，不进账本 / 同步 / 导出 |
| 桌面小组件 | 3×2：本月支出 + 预算进度（与首页同口径）；跟随主题预设 / Dynamic Color / Color Mode / AMOLED；四语 / 可缩放；点按回 App |
| 语言 | 中文 / English / 日本語 应用内实时切换；另有 Latina（拉丁语）彩蛋 |
| 字体 | 正文 Roboto + Noto Sans SC / JP（API 29+ 两套 CJK 互为 fallback；中文子集含 30 个现代常用字）；About「記憶の水面」专用 Noto Serif JP Medium 5 字明朝子集；`tools/check_fonts.py` 守卫 |
| 设计 | **Material 3 Expressive 是全项目强制规范**，不是只做某一页；规范与文案风格在共享仓库 [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) / [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md) |

## M3 Expressive 设计系统（强制）

> 改 UI 前先读 [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md)。它是规范，不是灵感板。

- **层级**：每屏一个 `primaryContainer` hero（非对称大圆角 48/48/16/48 或 32/16）；辅助结论用 secondary / tertiary tonal 卡；分组用 `surfaceContainerLow` 28dp + 内嵌 `surfaceContainerHigh` 16dp；section = primary 竖条 + `TitleLarge`。
- **排版**：M3E emphasized —— Display / Headline / TitleLarge 用 500；TitleMedium / TitleSmall / Label* 用 700；Body emphasized = 500。金额自动缩字；无裸字号。
- **形状**：`Shape` 阶梯 4/8/12/16/20/28/32/48/full；语义角色而不是全局放大：hero 48、组卡 28、tonal 卡 32、内嵌 16、chip 12↔full、dialog 28。
- **组件**：`m3Button`（40dp / pill / 20dp icon / label 700）、`m3ConnectedButtonGroup`（替代基线 segmented）、M3E chips、分段列表（2dp gap / 外 16 内 4 / 选中 secondaryContainer + 非颜色线索）、full-round fields、M3E picker、弹性 FAB。
- **颜色**：只用 `Colors` 角色 + `withAlpha` / `mix`；主结论 primaryContainer、支持 / 选中 secondaryContainer、第三结论 tertiaryContainer、中性 surface 阶梯；动态取色 + 深浅色都验证。
- **动效**：**物理弹簧**，不是时长表。`shared/src/com/kiokunominamo/design/Spring.kt` 实现闭式阻尼响应；`M3ESpring` 提供 expressive / standard 的 fast / default / slow spatial & effects 令牌；`MotionSpec.runSprings` 同时驱动 spatial（位置 / 尺寸 / 圆角，可过冲）与 effects（alpha / 颜色，不过冲）。见 [§8 of M3E_NOTES](shared/docs/M3E_NOTES.md)。
- **图标**：Material Symbols Rounded（weight 500 / 选中 FILL=1）；`cat_*` / `cat_*_line`、`ui_*` / `ui_*_fill`、`ic_*` 由 `tools/fetch_material_icons.py` 生成。
- **品牌**：Kioku Drop · 一滴 · 二重波；`brand_kioku_mark.xml` 跟随动态色，用于 About 品牌盘、Reports hero orb、空状态与小组件；应用图标为靛蓝→水青渐变 + 浅水圆盘 + 靛蓝 bead / 双涟漪（不含 ¥ 与文字）。

静态守卫：`python tools/check_m3e.py`（禁止旧 motion / 裸 duration / 已废弃 segmented button / 静态 launcher 位图嵌 About 等）。

## 构建

先拉 submodule（共享设计内核 `shared/` → [kioku-design](https://github.com/kioku-no-minamo/kioku-design)）：

```bash
git submodule update --init --recursive
```

### Termux（设备本地）

```bash
pkg install openjdk-21 kotlin aapt2 d8 zipalign zip unzip
# Android SDK: platforms/android-35/android.jar + build-tools 35.0.0（apksigner / d8）
cd ~/workspace/kioku-ledger
./build.sh
```

产物 `KiokuLedger-<versionName>.apk`（约 11.0 MiB）。Termux 必须用其自带的原生 arm64 `aapt2`；Android SDK 里的 x86_64 `aapt2` 在手机上会 `Exec format error`。

### Windows（不依赖设备）

```powershell
cd kioku-ledger
.\build.ps1                # 产出 KiokuLedger-<versionName>.apk
.\build.ps1 -KeepWork      # 保留 build/ 中间产物
```

Windows 默认工具链：`C:\ProgramData\kioku-ledger-toolchain`（`kotlinc` + `android-37.0/android.jar` + `build-tools 36.0.0` + 与手机同一把 debug keystore）。可用 `KIOKU_TOOLCHAIN` / `ANDROID_SDK_ROOT` / `ANDROID_HOME` / `ANDROID_PLATFORM` / `ANDROID_BUILD_TOOLS` 覆盖。

- **keystore 必须与已装包一致**：换签名会 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`；Windows 侧用的是从设备复制的调试密钥。
- `build.sh` 与 `build.ps1` 是同一链路的两份实现（`aapt2 compile --dir` → link → javac(R) → kotlinc → d8 → zipalign → apksigner），改参数时两边同步。
- `deploy.ps1` 用于本机联调（构建 / 安装 / 启动 / 截图 / logcat）；具体 SSH / adb 地址走本机脚本参数，不写进公开文档。
- 测试：`tools/test_ledger.ps1`（纯 JVM 逻辑断言；含 `shared/src` 的 5 个设计内核源与 spring / appearance 断言，共 490 项）、`shared/tools/test_design.ps1`（共享仓库独立测试，29 项）、`tools/table_parser_test.ps1`（ImportTable 解析；真实样本副本已清理，当前合成 98 项，清理前真实样本+合成 171 项）、`python tools/check_i18n.py`、`python tools/check_m3e.py`、`python tools/check_fonts.py`（四语 CJK 主字体 + fallback + Mincho 子集守卫）。真机 `tools/verify_smoke.ps1` **按用户要求暂停**（旧 3.57 的 11/11 仅历史记录）；`verify_transfer.ps1` 仍只做过编译级维护、未整跑。
- 快速安装：`adb install -r KiokuLedger-<version>.apk`；或 `.\deploy.ps1 -SkipBuild -NoShot`。

### 为什么不用 Gradle

- 零依赖解析：离线可构建，无 AGP / AndroidX / Kotlin 插件 / 第三方库坐标。
- 构建透明：每一步都在 `build.sh` / `build.ps1` 里，约 25 秒产出。
- 代价：UI 只能手写 framework View；没有 Material Components、没有 Compose、没有 `androidx.dynamicanimation`（所以有 `Spring.kt`）。
- 如果未来引入依赖，合理方向是迁回 Gradle；`app/src/main` 的目录结构可以原样复用。

## 数据与隐私

- 默认完全离线；只有主动配置 WebDAV 同步才联网；Manifest 只申请 `INTERNET`，无存储权限、无统计 / 广告 SDK。
- 每个账本一个 SQLite 库（`files/books/…` + `files/books.json` 注册表）；当前 schema **18**：
  `meta / accounts / entries / postings / projects / merchants / tags / entry_tags / budgets / recurring_rules / rates / rate_history / import_refs / import_batches`。accounts / entries / postings / projects / merchants / tags / budgets / recurring_rules / rate_history 有稳定 32 位 hex UID（旧行自动回填；INSERT 触发器补空值），供 Kioku 包按 UID 合并与导入去重。
- **信用卡的记账方向与列报（schema 18）**：`groupKey=credit` 的叶子账户按信用方向记账（`type=LIABILITY`，正数欠款、负数溢缴）；`Account.statementType(balance)` 逐账户派生当前性质，溢缴款列作资产，不改变其固定记账方向。消费 / 退款 / 收入 / 手续费 / 周期 / 导入都按付款账户方向生成分录；旧 `ASSET` 型信用卡历史在打开数据库时由 schema 18 迁移取反并转为信用方向。
- 旧版 `records.json` 首次启动迁移为凭证，保留 `records.v1.json` 快照。
- 设置（语言、旧预算、WebDAV、外观 `theme_preset` / `dynamic_color` / `color_mode` / `amoled_dark`）在 `SharedPreferences("kioku-ledger")`；密码明文保存（本机私有目录）。外观偏好是设备级设置，不进账本、同步 JSON 或导出包。
- **删除 = 红字冲销**：原件保留，回收站可撤回；WebDAV 删除用 90 天墓碑防旧设备复活。
- **严格复式**：每证 `Σ balanceSign(type)·amount = 0`；`Ledger` 是唯一校验与聚合入口，纯 JVM 可测。
- **多币种**：每笔凭证保存记账时的本位币、原币金额 / 汇率快照；改汇率不重写历史；报表同时看本位币与账户原币。
- **账户分组**：资产 / 负债账户可手动归入 Cash / Debit card / Credit card / Online payment / Account receivable / Account payable / Other；New record 的 Account 按组 tab 展示，Accounts & categories 行内显示当前组。只影响展示与查找，不参与余额 / 分录 / 报表口径。
- **备份**：整本 JSON 本地快照（`files/`，不参与同步）；恢复前自动备份当前状态。导入前也会自动写 `backup-import-*.json`。旧 JSON 备份 / 恢复暂不携带 schema 17 UID。

### 导出 / 导入

**Kioku 无损 CSV 包**（`设置 → Export CSV → Kioku CSV bundle (.zip)`）：`manifest.csv`（format / format_version=1 / schema=18 / app_version / exported_at / base_currency）+ `files.csv`（行数与 SHA-256）+ 13 张 UTF-8 RFC4180 CSV（accounts / entries / postings / tags / entry_tags / posting_tags / projects / merchants / budgets / recurring_rules / rates / rate_history / settings）。包含归档 / 隐藏账户、隐藏与冲销凭证、标签关联、退款 / 冲销 / 手续费链接、预算、周期规则、汇率历史与旧预算；不含 WebDAV 凭据、语言、主题、多账本等设备偏好。读取时校验格式版本、行数 / SHA-256、UID、外键与按账户类型的复式平衡。回导按 UID 合并：内容相同的凭证跳过、包侧较新才更新、本地较新保留本地；空账本会清空种子数据后完整恢复；本位币不一致直接拦截。包内按整张凭证合并，预览可排除整笔；多腿 / 拆分类凭证需导入后在凭证编辑器修改。

**Sprouts 兼容 CSV**：UTF-16LE + BOM、Tab 分隔、CRLF，19 列（Type / Currency / Amount / Currency rate / Project / Category / Parent Category / Account / Payment account / Account receivable / Merchant / Address / Date time / Tags / Author / Note / Image 1~3）；不再输出旧 `Entry ID` / `Base amount` / `Base currency` 私有列。转账写 `Payment account → Account receivable`；折扣单独 `Transfer / Discount` 行；退款是正数 Expense；原币与汇率逐笔保留。旧 3.91 hybrid CSV 导入路径继续保留。

**统一导入页**（`设置 → Import CSV`）：

- **Kioku ZIP**：整本导入（见上）。
- **Sprouts CSV**：折扣行折入同日同商户原支出；正数 Expense 按退款配对；旧账本已有支出 / 收入 / 转账按稳定指纹识别为「已导入」；转账需两侧账户，外币转账保留原币 / 汇率；无法判定汇率的跨币种行归待处理。
- **支付宝 CSV**（GB18030，header 前有说明行）：支出 / 收入纳入；交易关闭 / 等待付款 / 其他与「不计收支」默认跳过；退款按订单号前缀 / 已有引用配对原交易，未配对为待处理；`&` 组合支付取主账户并提示；退款整笔与原交易冲减。
- **微信 XLSX**（当前无加密样本格式，支持内联 / 共享字符串与 Excel 日期序号）：支出 / 收入纳入；`/` 中性行跳过；零钱提现 / 充值生成转账候选，默认关闭，预览里显式开启「把内部转账一起导入」后才要求两侧账户；退款收入按原交易配对；`零钱` / `微信零钱` 合并映射到微信；手续费只保留在来源字段，不自动生成手续费凭证。
- **预览**：分页 25 行、跨页勾选、全选筛选结果 / 清空、按全部 / 纳入 / 跳过 / 已导入 / 待处理筛选；点按单笔编辑日期、时间、类型、金额、账户、转入账户、分类、商户、项目、标签、备注与纳入状态；批量设置账户 / 分类（仅支出）/ 商户 / 项目、加 / 移除 / 清空标签、纳入 / 跳过、清空维度；撤销与全部重置；账户映射（已有或新建，新账户可改名称 / 类型 / 分组 / 币种 / 显式汇率）；币种不匹配 / 缺汇率 / 金额无效 / 组合支付等就地提示。导入前自动 JSON 备份；写入在单事务内逐行校验，重复行补写引用不重复落账。
- 旧 3.91 hybrid CSV（带 Entry ID 的幂等替换）与 JSON 备份 / WebDAV 未删除；新导入页不接管旧 hybrid CSV 的旧入口行为。

### WebDAV

`设置 → WebDAV 同步`：填 bundle 文件地址或 WebDAV 目录（如 `https://dav.example.com/kioku-ledger.json` 或 `https://dav.example.com/dav/`；目录会自动落为其中的 `kioku-ledger.json`），以及账号、密码。

- 整包 JSON（含墓碑）单文件同步，非增量；目录缺失自动 `MKCOL`。
- 首次同步时 GET 的 404 / 409 视为文件尚不存在（坚果云等对缺少父目录的 GET 返回 409），随后 PUT 遇 404 / 409 会逐级 `MKCOL` 再重试。远端为不兼容 schema、无法解析或属于别的账本时中止同步，不覆盖远端；地址栏使用 URI 输入类型并关闭联想，密码在设置后恢复掩码。
- 合并按 `updatedAt` 取新（同时间墓碑优先）；冲突会弹提示并保留双方条数，但只做「时间新者胜」，没有逐字段合并，也不保留被覆盖副本——同步前可导出 CSV。
- 本地联调：`python tools/davserver.py 8765`（只实现 GET/PUT/MKCOL/PROPFIND + Basic）。公网请用 HTTPS。

## 项目结构（概览）

```
kioku-ledger/
├── LICENSE / THIRD_PARTY_NOTICES.md / licenses/   # MIT + Apache-2.0 + OFL-1.1
├── README.md / CHANGELOG.md / docs/               # 当前说明、历史、HANDOFF（M3E / COPY_STYLE 已移入 shared/docs）
├── shared/                                          # git submodule → kioku-design（v0.1.1）：纯 Kotlin 设计内核 + 风格文档
├── build.sh / build.ps1 / deploy.ps1               # 无 Gradle 构建 / 本机部署
├── tools/                                          # 纯逻辑测试、i18n / M3E / 字体守卫、字体子集、图标生成、真机冒烟、davserver
├── preview/                                        # Kioku Drop 启动图标预览（SVG）
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/              # 75 个 Kotlin 文件（MVVM 无、单 Activity + 自绘 View）
    │   ├── MainActivity.kt                         # 壳：AppBar / 导航 / FAB / 页面与容器过渡 / 面板
    │   ├── Motion.kt                               # 弹簧的 Android 适配（曲线 / token 在 shared/src/.../Spring.kt）
    │   ├── Palette.kt                              # AppTheme Android 适配（Dynamic Color 读系统资源）+ 账本分类色
    │   ├── AppearancePage.kt                       # 外观二级页（id 13；预设 / 模式 / AMOLED 规则在 shared/src）
    │   ├── Components.kt / Ui.kt                   # 组件工厂 / 通用 View 与自绘图表
    │   ├── Ledger.kt / Vouchers.kt / CategoryOrder.kt / Currency.kt / Holidays.kt   # 纯逻辑
    │   ├── Store.kt / Db.kt / Sync.kt / RateFetch.kt  # 数据门面 / SQLite schema 18 / WebDAV / 汇率
    │   ├── HomeView.kt / StatsView.kt / StatsDrillPage.kt / StatsDrill.kt / ReportsPage.kt / SettingsView.kt / EditorView.kt
    │   ├── AccountsPage.kt / RecurringPage.kt / VouchersPage.kt / RatesPage.kt / BackupsPage.kt
    │   ├── ImportPage.kt / ImportDraft.kt / ImportStore.kt / ImportTable.kt   # 导入 UI / 统一草稿模型 / 提交与去重 / 表格解析
    │   ├── KiokuBundle.kt / KiokuImport.kt / LedgerCsv.kt / SproutsExport.kt # 无损包格式 / 合并与恢复 / 导出 / Sprouts 纯 CSV
    │   ├── Dialogs.kt / MainDialogs.kt / DatePicker.kt / TimePicker.kt
    │   ├── AmountPad.kt / MoreSheet.kt / BottomSheet.kt / Keypad.kt / SearchPage.kt / SearchFacts.kt
    │   ├── Widget.kt / HomeCalendar.kt / HomeDetail.kt / RightPane.kt / SelfTest.kt / Changelog.kt
    │   └── L.kt / LJp.kt / LLa.kt                  # 四语（zh+en / ja / la）
    ├── shared/src/com/kiokunominamo/design/         # submodule：Type.kt / Tokens.kt / Appearance.kt / Colors.kt / Spring.kt（纯 Kotlin）
    ├── shared/docs/                                 # submodule：M3E_NOTES.md / COPY_STYLE.md（规范单一来源）
    └── res/
        ├── drawable/                               # Rounded 图标 + Kioku Drop 启动图标 / 品牌 mark
        ├── drawable-nodpi/widget_preview.png       # 小组件预览（固定样例数字）
        ├── font/                                   # Roboto 400/500/700、Noto SC/JP 400/500、Kioku Mincho 5 字子集
        ├── layout/ + xml/                          # 小组件布局与 appwidget-provider
        ├── raw/third_party_notices.txt             # App 内许可原文
        └── values*/ + mipmap-anydpi-v26/           # 颜色 / 字符串 / 主题 / adaptive icon
```

> 行数 / 类数等数字是易过期的：以构建输出与 `HANDOFF.md` 的最终基线为准，不要把这棵树的注释当断言。

## 已知限制

- debug keystore 签名，只适合自用；分发需自建 keystore。
- 账户分组只有固定的 6 组 + Other，暂不支持自定义组名；只适用于资产 / 负债叶子账户；Split entry 的账户选择器与转账 To 行仍是平铺 chips（To 行是为了避免被数字键盘遮住）。
- **搜索**：关键字只搜备注文本（主备注 / 折扣备注 / 关联退款备注；原文子串，空白分词 AND、`"引号短语"`、大小写 / 全角半角归一，不做拼音 / 模糊匹配）。项目 / 商户 / 标签 / 账户 / 科目通过各自条件选择器搜索（拼音 / 罗马字 / typo）。所有条件 AND；日期 / 金额 range、Type、Keyword 各只保留一个，项目 / 商户 / 账户 / 科目可各加多个（AND），标签一次多选；日期 / 金额 range 可只填一边；金额按**本位币**、支出与收入绝对额都参与（只看支出请再加 Type = Expense）；转账 / 期初金额取借方腿。结果跨全部月份、最多渲染 80 条；条件同时作用于 Home 当月 / 日历 / Stats 区间 / Reports / Vouchers；Home 回退时若日期 range 生效会跳到其起始月。
- **CJK 字体**：正文主字体：中日文用 Noto Sans SC 子集 / Noto Sans JP（400/500），拉丁用 Roboto；API 29+ fallback 链为 Roboto → 主 CJK → 另一套 CJK，所以中 / 英文界面里的日文汉字、日文界面里的简体中文店名都尽量留在打包字体（API 26–28 无多家族 fallback，只能用主 CJK）。Noto Sans SC 只覆盖 GB2312 level-1 + 30 个现代常用字（不是全量汉字）；用户输入的更生僻字、emoji 仍按 Android 规则逐字回退系统字体。About「記憶の水面」用仅含 5 字的 Noto Serif JP Medium 子集（Kioku Mincho，4,220 bytes），**只用于这个品牌署名**，不能拿来排正文。桌面小组件走 RemoteViews，仍是系统 sans-serif 字体。
- **信用卡（schema 18）**：仅 `groupKey=credit` 的叶子账户使用固定信用方向与按余额派生的列报；其他资产 / 负债仍按静态 `type`。零余额信用卡按正常信用方向归入负债（金额为 0）。迁移只处理已经归类为 Credit card 的账户；名似信用卡但分组不是 `credit` 的账户不会自动迁移。schema 18 不兼容未升级的旧同步端；旧 JSON 备份 / WebDAV 快照（schema `<18`）直接拒绝，本轮未做真机升级验证。
- **外观（3.94）**：Theme 7 套预设只换 primary / secondary / tertiary 的 seed 色相与彩度（neutral 随 primary 色相低彩度合成），不提供自定义 seed / 取色器；分类固定色、错误红、图表色不随主题变。Dynamic Color 依赖 Android 12+ 的 system accent / neutral 资源；Android 11 及以下该开关禁用并只用预设（未在 API<31 真机复验，纯逻辑已测回退分支）。预设与 Color Mode / AMOLED 修改会 `recreate()` Activity 并回到 Appearance 页（滚动位置回到顶部）；外观偏好只在本机 prefs，不随同步 / 备份 / 导出迁移，也不含 per-book 主题。AMOLED 只替换深色 surface / 容器五个层级，浅色下无效；小组件随下次刷新（App 退到后台 / 前台 / 30 分钟周期）更新，未做单独的 widget 截图审计。
- **Stats 联动 / 下钻**：所有下钻都只列**支出**凭证，范围 / 筛选与当前图表相同；拆分类凭证按费用腿计图表，但下钻列表展示整张凭证（可在分类下出现一次）。Chord/Sankey 的 Other 聚合项、Heatmap `Other +N` 行点开时展开为底层账户 / 科目；丝带按 `StatsCharts.expenseFlows` 的精确配对，一张多来源凭证可能出现在多条相关丝带的结果里。下钻页最多渲染 `VouchersPage.LIMIT = 400` 条；趋势分桶阈值固定（14 / 62 / 400 天）；自定义范围不保存为预设，每次切回 Range 默认带当前范围；周 / 年切回时按锚点重置（不记忆上次浏览）；Stats 页没有筛选 chip（通过范围栏右侧搜索图标进 SearchPage，返回仍回 Stats）。
- **Not in budget** 目前只在支出凭证显示（收入 / 转账本来不算预算）；只随同步 / 备份 JSON 走，CSV 导出 / 导入暂时不携带该属性；周期规则自动生成的凭证默认计入预算。
- **导入 / 导出边界**：Kioku 包只看账本数据，不含 WebDAV 凭据、语言、主题、多账本等设备偏好；Kioku 包按整张凭证合并，预览只能排除、不能逐笔改多腿 / 拆分类结构；未解析加密 XLSX / 旧 `.xls`，只适配当前提供的微信 `.xlsx` 与支付宝 CSV 样本格式；支付宝「不计收支」没有转账开启开关；微信提现服务费只留在备注字段，不自动生成手续费凭证；退款跨旧账本时只能匹配已识别到旧凭证或本批原交易，找不到的原交易默认跳过；旧 JSON 备份 / 恢复暂不携带 schema 17 UID（恢复后 re-import 去重可能退化为旧指纹匹配）。
- **子分类**只支持一层；暂不支持为子分类单独选图标（继承父级 legacyKey 的图标 / 色）、拖拽排序或 CSV 回写；Statistics 仍按 legacyKey 归类，自定义科目 / 子分类会并入 Other。父级预算自动汇总子分类花费，也可单独给子分类设预算。
- **Recurring 多币种**按**记账时最新汇率**折算（不是创建规则时的汇率快照）；缺汇率时该规则不记、不推进，并在 Recurring 行提示，补齐后下次启动补记。规则没有单独币种字段，金额跟随账户币种。
- 科目可增删改名 / 排序 / 隐藏，但**自定义科目没有独立图标选择器**：按 `legacyKey`，自建 / 改名后的科目与 `other` 共用图标与分类色；独立图标需要 schema 字段。
- 对话框 / 日期 / 时间 / 键盘是手写组件：行为完整，但无障碍语义、焦点顺序不如 Material Components 完整；本轮为 FAB / 返回 / 月份等主要图标按钮补了 contentDescription，未做全量 TalkBack 审计。
- 手机横屏（高度 <480dp）顶栏收成 64dp；编辑页内置键盘占满内容区，输完按 `=` 收起。
- 周期记账的「按工作日」使用内置中国法定节假日 / 调休表；其它地区按普通工作日判断。
- `Changelog.kt`（App 内）与 `CHANGELOG.md` 是两份文案，发版时需手动同步（中 / 英 / 日；拉丁回落英文）。
- WebDAV 密码明文存 `SharedPreferences`；整包同步、无增量；冲突仅提示 + 时间新者胜，无字段级合并、无覆盖副本。
- 无 AndroidX；container transform 用自绘 `MorphContainer` 做**裁剪矩形 + 圆角形变**（从来源记录行 / FAB 展开到全屏，反向收回）；不是 Compose 的完整共享元素实现，没有跨 Activity 共享元素与 elevation 动画。
- 动效是自实现 spring 采样（`Spring.kt`）而非 AndroidX DynamicAnimation；快速反复中断时按当前值重启，不保留手势速度（BottomSheet 回弹读取释放位移；容器过渡有 `transforming` 锁）。
- 桌面小组件走 `AppWidgetProvider`：最短 30 分钟刷新（打开 / 退出 App 会立即刷新）；RemoteViews 字体用系统 sans-serif，不接 `Type.kt`。
- 无动态取色的 Android 11- 用种子近似色阶；启动图标是静态品牌色，不随 Monet 变化。
- 宽屏 / 右栏布局按代码分支保留；3.89 真机补测了 2640×1216 横屏搜索页（导航轨 + 条件保留），平板逐页截图仍未做全。
- 仍未做：在 Reports 页内直接编辑搜索条件（现需从 Home 搜索按钮 / chip 进搜索页）；自定义科目独立图标；完整 TalkBack 审计。
- 旧 `verify_transfer.ps1` 未整跑（转账路径由纯逻辑断言 + 手工验证覆盖）。

## License

本项目以 **MIT License** 发布，Copyright (c) 2026 **kioku-no-minamo**（記憶の水面）。全文见 [LICENSE](LICENSE)。

随附第三方资产不适用 MIT，各自保留原许可：

- **Roboto** 400/500/700 与 **Material Symbols Rounded**（生成的 `res/drawable` 图标）：Apache License 2.0，见 [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt)。
- **Noto Sans SC / Noto Sans JP**：SIL Open Font License 1.1，见 [licenses/OFL-1.1.txt](licenses/OFL-1.1.txt)；Noto Sans SC 的 3.90 子集增补 30 字见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- **Noto Serif JP（Kioku Mincho 子集）**：仅用于 About「記憶の水面」的 5 字 Medium 子集，SIL Open Font License 1.1，见 [licenses/NotoSerifJP-OFL.txt](licenses/NotoSerifJP-OFL.txt) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 完整归属、修改说明与文件清单见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)；App 内「设置 → 关于 → Licenses」也可查看。

**品牌**：Kioku Ledger / kioku-ledger、Kioku Drop 标记与启动图标为 kioku-no-minamo 的原创作品，随项目按 MIT 发布。

## Acknowledgements

开发过程中使用了 DeepSeek 协助；本项目使用了 AI 辅助开发（AI-assisted development），包括代码、测试与文档的编写与审阅。所有设计决策、数据与最终发布由作者负责。

Development was assisted by DeepSeek and used AI-assisted development for code, tests and documentation; all design decisions, data and final releases remain the author's responsibility.

同时感谢 Roboto / Material Symbols / Noto 的 Google、Adobe 与开源字体社区；没有 AndroidX 与 Compose，所有界面都是手写 View。
