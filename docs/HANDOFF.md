# 交接（v3.91 · M3E 全项目版）

> 给下一个接手的人 / AI：现状、命令、不能破的不变量、坑、下一步。
> 动手前先读 [README](../README.md) 的 UI 规范、[M3E_NOTES](M3E_NOTES.md)（强制）和 [COPY_STYLE](COPY_STYLE.md)。
> 历史细节看 [CHANGELOG](../CHANGELOG.md)；本文件只保留 **HEAD 仍然成立的事实**，不写逐版本流水账。

## 0. 30 秒确认

```bash
git log --oneline --decorate -5     # 最新 tag 与 HEAD 应一致
git describe --tags --always        # 应为 v3.91
git status --short                  # 应为空
python tools/check_i18n.py
python tools/check_m3e.py
python tools/check_fonts.py
```

- 项目：**Minamo Ledger**（`minamo-ledger`），作者 / 版权：**kioku-no-minamo（記憶の水面）**；包名 `com.kiokunominamo.ledger`。
- 版本：**3.91 / versionCode 105**（tag `v3.91`）。schema **16**；四语（zh / en / ja / la）。
- 硬约束：**无 Gradle、无 AndroidX、无 Compose、无 Material Components、无第三方运行时依赖**。手写 framework View；构建 `aapt2 → javac(R) → kotlinc → d8 → zipalign → apksigner`。
- 目标设备状态（2026-12-20）：ColorOS / Android 16，1216×2640，真机数据 919 条 / 1838 postings / 32 账户 / 5 标签 / 87 商户 / 无预算 / 无周期规则，schema 16，App 语言 **English**，3.91 已覆盖安装；深色 / 当前；**wm size 默认（override reset）/ density 476 / font_scale 0.9 / 竖屏**；桌面第 5 页还留着 3.54 小组件样张。3.89 的临时 `ZZTEST` 支出与红字冲销已清理；3.87/3.88 的临时备注搜索凭证 / 退款 / 折扣备注已清理，3.85 的临时子分类 / 预算 / USD 规则也已还原。
- 还没做的事在 §11。3.89 搜索页 / 任意凭证编辑、3.90 字体 / Mincho 与 3.91 联动 / 下钻的实测记录在 §10。

## 1. 这是什么

纯本地 Android 复式记账 App：SQLite 一本账一个库，严格复式（凭证 ≥2 腿、借贷必平），WebDAV 整包 JSON 同步，四语界面。名字来自「水面 / 記憶の水面」；品牌母题是 **Minamo Drop · 一滴 · 二重波**。

## 2. 构建、测试、真机

Windows（本工作区）：`Set-ExecutionPolicy -Scope Process Bypass -Force; .\build.ps1`（约 30s，69 源文件 / 257 类，APK 11,312 KB）。3.82 起 `build.ps1` 用 `-A` 把 `app/src/main/assets` 打进 APK；Kotlin 源文件用相对路径（cmd.exe 8K 限制）。

- Termux：`./build.sh`（工具链见 README；必须用 Termux 原生 arm64 `aapt2`，SDK 里的 x86_64 版会 `Exec format error`）。
- Windows 工具链默认 `C:\ProgramData\minamo-ledger-toolchain`：kotlinc、`android-37.0/android.jar`、`build-tools/36.0.0`、与设备同签名的 debug keystore。`build.ps1` / `build.sh` 两边参数要同步（`aapt2 compile --dir`、d8 参数、minSdk / targetSdk / jvm-target）。
- 真机安装 / 截图：`.\deploy.ps1` / `.\deploy.ps1 -SkipBuild -NoShot`。adbd 在手机 Termux 内 `localhost:9999`，Windows 侧通过本机 SSH 配置的端口转发驱动；**地址、密钥路径、VPS 不写进公开仓库**，用本机脚本参数 / 环境变量。
- 测试：

```powershell
.\tools\test_ledger.ps1        # 纯 JVM（含 SpringCurve）；Windows 脚本会带齐所有纯逻辑源
python tools\check_i18n.py      # 四语齐平 + 占位符
python tools\check_m3e.py       # M3E 静态守卫
python tools\check_fonts.py     # 四语 CJK 主字体 / fallback / Mincho 子集（3.90 新增）
.\tools\verify_smoke.ps1        # 真机 11 项；**按用户要求暂停，不要运行**
```

- 真机自检：设置 → 关于 → **长按版本胶囊** → `adb logcat -d -s MinamoLedgerSelfTest`（22 项）。
- 截图：`adb shell screencap -p /data/local/tmp/x.png` → pull → scp 到 `shots/`（gitignore）。测试期间改过的预算 / 规则 / 语言要还原；数据操作前先备份 DB（root `su`）。

## 3. 当前基线（2026-12-20 · v3.91 实测）

- 纯逻辑：**473 passed, 0 failed**（3.91 +14：`StatsDrillMatch` 的 all / categoryKey / expenseAccounts / weekday / flow / dateRange / distinct；3.89 的 +23 与 3.87 的 `NoteSearch` 26 项仍保留）。
- SelfTest（真机）：**22 项 PASS**，schema 16，`visible=919/919`（3.90 装好后复跑，以测试时数据为准）。
- i18n：四语 **`zh=en=ja=la=488`，`used=420`**；3.91 新增 12 个 stats key（period_range / range_prev / range_next / range_pick / trend_daily~yearly / drill_title / drill_expenses_only / tap_drill / drill_all_hint），并改 `stats_tap_enlarge`（点图形看凭证 · 空白放大）与 `stats_no_data`（No expenses in this range / 该区间暂无支出）；3.90 未动 key。
- `check_m3e.py`：hard failures 0，warnings 0。
- 字体守卫：`python tools/check_fonts.py` 通过——主字体 zh 514 / en 7 / ja 469 / la 0 缺字 0；Changelog **1290** / hardcoded 243 fallback 缺字 0；Mincho cmap 5 字 / 4,228 bytes。当前真机账本 941 个 CJK 字全部在 Noto Sans SC 内。
- 字体文件：`noto_sc_regular.ttf` 1,216,364 bytes / `noto_sc_medium.ttf` 1,215,760 bytes（各比 3.89 +~10KB，含 30 个 `MODERN_EXTRA`）；`noto_jp_*.otf` 不变；`minamo_mincho.ttf` 4,228 bytes（Noto Serif JP Medium 5 字，About 专用）；Roboto 不变。
- 构建：**69 源文件 / 257 类 / `MinamoLedger-3.91.apk`**（11,312 KB / 11,583,685 bytes；SHA-256 `9C210446E06F612A9BD7198E20A4FB89000917F3711CE84A7EFD077CCAD2ACF`；assets 2 个 TSV，约 202KB raw / 100KB APK 内压缩）。
- `verify_smoke.ps1`：**按用户要求暂停**（不再运行；旧 3.57 记录保留在历史里）。
- `verify_transfer.ps1`：只做了脚本维护，未整跑。
- 真机截图：`shots/final-357-*.png`（3.57 全页）+ `shots/bookdlg2.png`、`shots/filter2.png`、`shots/recur.png`、`shots/stress.png`（3.58）+ `shots/rateauto.png` / `ratebase.png` / `ratebase100.png` / `aftersave3.png`（3.59）+ `shots/cal2.png` / `cal-expanded.png` / `cal-collapse2-sheet.png`（3.60）+ `shots/final-361-home.png` / `cal361-amounts2.png`（3.61）+ `shots/split1.png` / `split4.png` / `fx-legs.png` / `after-split-save.png` / `after-salary.png` / `after-fx.png` / `stats-split2.png`（3.62）+ `shots/stats-sankey2.png` / `stats-chord2.png` / `stats-heat2.png` / `stats-radial2.png`、`stats-light-sankey.png` / `stats-light-heat.png` / `stats-light-radial2.png`、`stats-year.png`（3.63）+ `shots/home-compact.png`（3.65 Home 紧凑栈）、`stats-compact.png`、`reports-compact.png`、`backups-compact.png`；`chord-total.png`（3.64 Chord Total 胶囊）；`ret.mp4` / `ret-f07.png`（3.66 修复前返回重影）与 `ret2.mp4` / `ret2-f06.png` / `ret2-f10.png` / `ret2-frames-a.png`（3.66 修复后）；`ret5.mp4` / `ret5-f14.png`（3.67 修复前：黑块停 FAB 下方）、用户截图 `user-return-ghost.jpg`、`ret6.mp4` / `ret6-f10.png` / `ret6-f20.png` / `ret6-f28.png`（坐标修复后普通路径）、`ret7.mp4` / `ret7-f20.png`（坐标修复后 stale 路径）；`ret8.mp4` / `ret8-f20.png` / `ret8-f26.png` / `after-edit-return.png`（3.68 编辑行返回：落点回原行 + 恢复滚动）；`ret9.mp4` / `ret9-f10.png` / `ret9-f12.png` / `ret9-f14.png` / `ret9-f20.png` / `ret9-frames.png`（3.69 container 收尾 incoming 行快照 + 无空板）；`preview/icon_*.svg`。

## 4. 账务模型（不变量；改任何东西都不能破）

- **严格复式**：每张凭证 `Σ balanceSign(type)·amount = 0`（`Ledger.balanced` / `validate` 唯一判据）。
  不是 `Σ amount = 0`：每条腿按自身正常方向为正（收入两条腿都正）。
- **多腿 / 拆分（3.62）**：`SplitLedger.kt`（纯 Kotlin）+ `SplitEditorPage.kt`（UI）。`SplitLeg(accountId, amountMinor, debit, currency, rateMicro)` 用「该腿币种下的正金额 + 借/贷」描述；落库时 `sign = (if debit +1 else -1) × account.type.balanceSign`，外币腿 `amountMinor = baseOf(origMinor, rate)` 并写 `origMinor/origCurrency/rateMicro`。`check` 按本位币汇总 debit/credit（腿数→账户→金额→汇率→平衡），`buildEntry` 只在 `check.ok` 时生成 Entry；`fromEntry` 保留方向/原币/汇率；`simpleDraft` 真的用单腿工厂重建 postings 逐项比较，能一致才允许切回单腿 / 视为旧单腿凭证。`Record.parts` 把所有损益腿并成首页一行、统计按科拆分；详情逐腿列示。
- **删除 = 红字冲销**：`reversalOf` 指向原件、沿用原日期；原件仍在库，回收站可恢复。已冲销凭证不参与余额 / 报表 / 流水（`visibleEntries`）。
- **期初余额**：输入目标值，差额进权益「期初余额」；幂等。
- **转账**：资产→资产 / 资产→负债 / 负债→资产等；净资产不变（借入/还债方向需核对）；支持跨币种残差。
- **退款 / 折扣**：退款从原支出反向生成（`refundOf`）；折扣是单独 Transfer/Discount 行，不改原支出金额；`Ledger` 纯逻辑有断言。
- **周期 / 多币种（3.85）**：`firstDue` / `advance` / `finalState` 纯函数；支持 monthly / weekly / biweekly / yearly / workday。`Recurring.dueEntries(today, rules, accounts, baseCurrency, rateOf)` 的规则 `amountMinor` 始终按**账户币种**；外币调用 `Ledger.expenseFx/incomeFx`（账户腿 orig/currency/rate，科目腿折本位币）。缺汇率返回 0 → 该规则不记、`postDueRules` 只推进真正生成凭证的规则；Recurring 行显示 `recurring_missing_rate`。使用记账时最新汇率，无 per-rule 币种 / 汇率字段。
- **预算**：`Ledger.budgetMeter()` 与 widget / 首页共用；按科目预算时只比较已设预算科目（合计使用额度）；未设科目预算回落旧单一总额；未设额度 `over=false`、ratio=0。**3.85**：`budgetMeter` 加可选 `budgetExpenseMinor`（旧总额用），Home / Widget 传 `budgetExpenseOf()` / `subjectSpendOf(..., includeNotInBudget=false)`；`subjectSpendOf` 跳过 `notInBudget` 凭证并把 child 花费同时累加到 root（父级预算汇总子分类）。退款继承 `notInBudget`。
- **科目排序 / 隐藏 / 子分类**：`CategoryOrder.kt`（categoryParent / roots / children / active / hidden / display / pickerChoices / move / hide / show / ranks / needsSync）。子分类复用 `parent_id`（只一层），继承父 `legacyKey`；`active` 按「父 → 子 → 下一个父」顺序。隐藏只影响选择；子分类隐藏自己，隐藏父级则整棵子树从 active 消失（子项 archived 不写，父恢复后回来）；最后一个可见 root 不可隐藏；move 只在同级（root 子树跟随）；Show 追加到末尾。New record 的 top-level / Subcategory 两行选择由 `EditorView.refreshCats` 实现；预算 / Recurring 用 `categoryPathLabel`（`父 · 子`）。
- **搜索 / 备注 / 搜索页（3.87 → 3.89）**：`NoteSearch.kt` 纯逻辑；字段 = 主备注 `memo` + `discountNote` + 关联退款凭证的 `memo`（重复退款备注去重，退款凭证不单独显示）。空白分词 AND（可跨字段）、`"..."` / `“...”` 短语、全角 ASCII / 全角空格 / 小写折叠（长度不变 → 高亮可映射回原文）；原文子串匹配，不做备注拼音 / 模糊。关键字只搜备注（含转账 / 期初的 memo）；项目 / 商户 / 标签 / 账户 / 科目名称由条件选择器的 `DimSearchEngine` 搜索。`DimFilter`（`Ledger.kt`）除 isProject / isTag / day / kind / note 外，3.89 增 `isAccount`、`isCategory`、`fromDate`、`toDate`、`amountMinMinor`、`amountMaxMinor`、`entryKind`；`isDim` 仍只区分 day / kind 非 dim。`matchesFilters` 对这些分支一律 AND：date 闭区间（ISO 可空端）、amount 闭区间、entryKind、accountIds 命中任一 posting、categoryIds（`SearchFacts.categoryIds`：损益腿 + top-level 父科目；选父级命中子分类）。`Store.matches` 只在对应条件存在时用 `SearchFacts.entryKind/amountMinor/categoryIds` 算事实；`filterContext` 在 kind / entryKind / account / category / amount 时取一次 `accountMap()`；`refundNotesByEntry()` 为 public，供搜索页高亮与 `matches` 复用。`SearchPage.kt` 是独立整页（页面 id 10，`SECONDARY_PAGES`，入口 `MainActivity.openSearchPage()`）：关键字输入 140ms debounce；条件都以 chip 呈现，点 chip 编辑 / × 删除 / Clear 全清 / `+ Add condition` 九类菜单；Date 用两次 `MiniDatePicker`；Type 支出收入写 `kind`（Home `chosenKind` 兼容）、转账期初写 `entryKind`；Account / Category / Project / Merchant 复用 `DimensionPickerDialog(showNone=false, showAdd=false)`（含归档 / 隐藏选项）；Tags 多选一次生成多个 AND chip；Amount 对话 min/max 本位币（仅单边可，自动交换）；同类型 Date / Amount / Type / Keyword 只保留一条，项目 / 商户 / 账户 / 科目可多个。结果取 `entriesMatching(filters)` 后排除 refund / fee 自身，跨全部月份、日期新→旧，最多渲染 `SearchPage.RESULT_LIMIT=80` 条并提示总数；行内含原币 / 本位币金额、日期、账户（转账 from→to）、项目 / 商户 / 标签、备注高亮。条件仍写回全局 `act.dimFilters`：Home hero / 预算 / 列表 / 日历、Stats、Reports、Vouchers 全沿用；Home chip 主体一律进搜索页；进页时把 `day` 换算成绝对日期 range；回 Home 时 `showPage` 若见日期 range 把 `month` 切到 fromDate（无则 toDate）所在月。点任意结果 → `RightPane.openEditorEntry(id, row)`：`editorReturnPage=10`，无 Record 投影时从 Entry 还原草稿，单腿转账用 `SplitLedger.simpleDraft` 回填 `draftTransfer / draftToAccountId / amount`，多腿 / 期初走 `SplitEditorPage`；关闭 / 保存 / 退款 / 删除后按 `editorReturnPage` 回搜索页。`showPage` 记录来源时排除 page==3，避免搜索页再返回回编辑页。**关键坑**：`FilterSheet` 在 3.89 已删除；`Store.searchNotes/NoteHit` 同时移除；`NoteSearch` 仍被 `matchesFilters` 与 `SearchPage` 使用。
- **报表**：`net = assets − liabilities`；`equity + surplus = equity + (income − expense)`；试算 `Σ debit == Σ credit`；报表 hero / trial / equation 都是本位币全账口径；账户明细行显示原币；多币种汇总只按币种列，不相加。
- **金额**：内部一律 Long minor（分）；`moneyText` / `Currencies.format` 负责显示；`HALF_UP`。

## 5. 数据 / 币种 / 同步 / 备份

- schema **16**：`meta / accounts / entries / postings / projects / merchants / tags / entry_tags / budgets / recurring_rules / rates / rate_history`（`books.json` 账本注册表在 `files/`）。v15 新增 `accounts.group_key`；**v16 新增 `entries.not_in_budget INTEGER NOT NULL DEFAULT 0`**（支出可选 Not in budget；只影响预算口径，不改分录 / 报表；README / 备份 JSON 带 `notInBudget`）。子分类不加列，复用 `accounts.parent_id`。
- 多币种关键列：`accounts.currency`；`entries.base_currency`（记账时本位币，切本位币不重算）；`postings.orig_minor/orig_currency/rate_micro`；`rates.currency/rate_micro`；`rate_history`。改汇率不重写历史；`relabel` 重标历史会写快照。
- **同步**：`bundleJson` 整包；`importBundle` 按 `id` + `updatedAt` 取新（同时间墓碑优先）；账户合并必须用 `CategoryOrder.needsSync`（name / archived / sortOrder / parentId / groupKey），否则排序 / 分组 / 子分类同步不过去；凭证带 `notInBudget`。冲突弹提示但只保留最新覆盖、无冲突副本保留。删除用 90 天墓碑；`sync_conflict` 文案 / 逻辑在 `Store` + `MainDialogs`。**3.87 备注搜索不加列、不同步**：全部读已有 `memo` / `discount_note` / 退款 `memo`，内存扫描。
- **CSV**：见 README；`Vouchers.kt` 导 / 回导带 `Entry ID` 与 `Base amount`；Sprouts 行解析在 `SproutsCsv.kt`；导入幂等按 `Entry ID`，无 ID 时按出现次数保留真实重复；多行备注 RFC4180 简化切分。**3.85 起 CSV 不携带 `notInBudget`，也不回写子分类 id（仍按 `Record.category` = legacyKey 导出）**；重导时 `keepTime` 保留本地 flag，`Ledger.differs` 比较 flag。需要完整属性用同步 / 备份 JSON。
- **备份**：`BackupsPage` + `Store` / `Db`；整本 JSON 快照存 `files/`，恢复前自动快照当前状态；schema / 账本不匹配拒绝恢复。
- **桌面小组件**：`Widget.kt` + `res/layout/widget_ledger.xml` + `res/xml/ledger_widget_info.xml` + `values/widget_*`；3×2、`previewLayout`（31+）+ `previewImage`（26–30）；`onUpdate` / options changed 用 `goAsync()` + 单线程队列；品牌行带 16dp `brand_minamo_mark`，运行时 `setColorFilter(c.primary)`；预览样例数字必须固定、不能放真实账务数据。

## 6. M3E、动效、图标、品牌（3.57 重点）

- **CJK 字体链（3.90）**：`Ui.kt` 的 `Font.of` — API 29+ `CustomFallbackBuilder` = Roboto → 主 CJK → 另一套打包 CJK（`jp = L.lang == "ja"`；日语 JP→SC，其余 SC→JP）。主 CJK 权重映射 400/500（请求 700 时 CJK 仍落 500）；拉丁 400/500/700 = Roboto regular/medium/bold。API 26–28 没有多家族 fallback，只加载主 CJK 单字体。Noto Sans SC 子集由 `tools/subset_cjk_font.py`（源 `NotoSansSC[wght].ttf`，不提交）生成：GB2312 level-1 + 符号 + `MODERN_EXTRA` 30 字（来自当前账本真实备注与 Changelog；加字前先跑 `check_fonts.py`）。Noto Sans JP 是完整 OTF（~4.5 MB/weight）。**About「記憶の水面」**：`AppInfo.BRAND_JP` 5 字由 `tools/subset_minamo_mincho.py`（源 `NotoSerifJP[wght].ttf`，不提交；wght=500；改名 Minamo Mincho）生成 `res/font/minamo_mincho.ttf`；`Font.mincho(ctx)` 加载；`SettingsView` 用 `styledSubstring(L.t("about_credit"), AppInfo.BRAND_JP, Font.mincho(ctx))` 仅对该 span 换字体（`TypefaceOnlySpan`）。**Mincho 子集只含 5 字，不能用于正文**；brand string 改动要同步 `AppInfo.BRAND_JP` + 重跑字体脚本 + `check_fonts.py`。About 牌面在中文 / 英文 / 日文界面渲染像素一致（都是同一 span，拉丁前缀 Roboto）；拉丁语界面仍是 `facies memoriae`（无品牌日文，不换字体）。`tools/check_fonts.py` 是这项改动的回归守卫，发版必跑。
- **规范**：[M3E_NOTES](M3E_NOTES.md) 是强制的。一屏一个 primaryContainer hero；组卡 28 / tonal 卡 32 / 嵌面板 16 / hero 48 非对称；section = primary 竖条 + TitleLarge；M3E emphasized 字重（≥22sp→500，<22sp→700；body emphasized 用 `medium=true`）；connected button group 取代 segmented；M3E chip（12↔FULL）；full-round fields；expressive list（2dp gap / 外 16 内 4 / 选中 secondaryContainer + 非颜色线索）。
- **Motion**：`Spring.kt`（纯 JVM，13 项断言：token、过冲、effects 不过冲、settle、缓存）→ `Motion.kt`（`SpringInterpolator`、`MotionSpec`、`runSprings/spatial/effects`）。旧 `Motion.emphasized* / standard* / SHORT/MEDIUM/LONG / PathInterpolator` **已删除**，不要再加回来；`check_m3e.py` 会拦。
  - spatial = 位置 / scale / rotation / 圆角 / 高度；允许过冲；effects = alpha / color；ζ=1 永不过冲。`runSprings` 同时驱动两种曲线。
  - **不要双倍缩放系统动画倍率**：`Motion.scaled` 不再乘 `ANIMATOR_DURATION_SCALE`；framework 自己做。`Motion.enabled` = `ValueAnimator.areAnimatorsEnabled()`；减少动态效果直接落终态。
  - 新过渡先 cancel 旧 animator（`navMotion/fabMotion/pillMotion`）；移除视图用 `runSprings.onEnd`，不用 `postDelayed` 猜时长。
  - 页面 / dialog / bottom sheet / keypad / nav / FAB / 列表 / FAB press morph（16→20dp）已迁移。**编辑页 ↔ 首页接回 `MorphContainer`**：clip rect + 圆角从来源记录行 / FAB 展开到全屏，关闭反向收回；`lastMorphRect` 保存起点（关闭时回到同一行 / FAB）；首次 `setMorph` 在 `addView` 之前避免闪帧。
- **图标**：全部 Material Symbols Rounded，由 `tools/fetch_material_icons.py` 生成：`cat_*` filled + `cat_*_line` outline；`ui_*` + `ui_*_fill`；`ic_*`（含 `ic_home_fill` / `ic_stats_fill` / `ic_reports` / `ic_reports_fill` / `ic_close` 等）。改图标语言先改生成器，不要手改 XML。语义映射：accounts=`ui_accounts`、recurring=`ui_recurring`、books=`ui_books`、backups=`ui_backups`、clear=`ui_delete_forever`、vouchers=`ui_vouchers`、Changelog=`ui_history`、recycle=`ui_delete`、GitHub=`ui_open_in_new`。`legacyKey` 不改；自定义科目仍共享 `cat_other`（more_horiz）——独立图标需要 schema 字段。
- **品牌**：Minamo Drop（bead + 两条圆头弧）在 `brand_minamo_mark.xml`；启动图标 `ic_launcher_foreground/background/monochrome` 是水色渐变 + 浅水盘 + 靛蓝 drop/ripples（不含 ¥ / 文字）；About 用动态色圆盘 + mark，写 `kioku-no-minamo · 記憶の水面`；首页空状态 / Reports hero orb / widget 有克制细节。预览 SVG 在 `preview/icon_{circle,mono,safezone}.svg`。
- **Flexible nav**：64dp 高、56×32 指示器、active label `secondary` 700、active icon filled；rail 仍 80dp 宽。`pageBottomInset=124`、`fabBottomMargin=70`；改 nav 高度时这几个一起改并真机看 FAB / 滚动到底。
- **AppBar**：AB_EXPANDED 120 / AB_COMPACT 100 / AB_COLLAPSED 64；标题 DisplaySmall / TitleLarge（500），副标题 TitleMedium 500；滚动 0..40dp 收栏并 `mix(surface → surfaceContainer)`。
- **授权**：`LICENSE` MIT（© 2026 kioku-no-minamo）；`licenses/Apache-2.0.txt`（Roboto / Material Symbols）；`licenses/OFL-1.1.txt`（Noto）；`THIRD_PARTY_NOTICES.md`；`res/raw/third_party_notices.txt`（App 内 Licenses 对话框）；About caption `Open source · MIT License` 可点开 Licenses。`Roboto-LICENSE.txt` 保留以免旧引用断链。

## 7. 发版流程

1. `AndroidManifest.xml`：versionCode +1 / versionName；`AppInfo.FALLBACK_VERSION` 同步。
2. `CHANGELOG.md` 顶部 + `Changelog.kt` 顶部 Entry（中 / 英 / 日；la 回落英文）同版本同日期。
3. 更新 README（当前版本 / 功能 / 限制 / 许可）与 HANDOFF §0/§3/§10–§12 的数字；`docs/M3E_NOTES` 只在规范变化时改。
4. 全量验证：`test_ledger.ps1`、`check_i18n.py`、`check_m3e.py`、`check_fonts.py`、`build.ps1`、装机、SelfTest、截图、`git diff --check`。`verify_smoke.ps1` **按用户要求暂停，不要运行**（3.57 的 11/11 仅是历史记录）。
5. `git add -A && git commit`（不得含 `Co-Authored-By: Claude`）→ annotated tag `v3.91` → 推 `aliyun` / `termux` / `github`（三个 remote 都要 `main` + `--tags`；remote 地址 / SSH 细节走本机，不写进公开文档）。推完 `git status`、`git rev-list --count v3.91..HEAD` = 0。
6. 本次 schema 仍为 16，未新增迁移。若 Termux `adb connect localhost:9999` 被拒（设备端 adbd 掉了），先 `su -c "setprop service.adb.tcp.port 9999; stop adbd; start adbd"` 再连；重启 adbd 后系统 IME 可能被切回 Gboard，结束前用 `adb shell ime set com.baidu.input_oppo/.ImeService` 恢复。

## 8. 关键文件

| 文件 | 职责 |
| --- | --- |
| `MainActivity.kt` | 壳：AppBar、导航条 / 轨、FAB、页面切换（fade-through / shared-axis / container scale）、keyboard/insets、`navMotion/fabMotion/pillMotion`；不承载业务 |
| `Spring.kt` / `Motion.kt` | M3E spring tokens + 闭式曲线（纯 JVM）/ Android 适配、`MotionSpec.runSprings` |
| `Tokens.kt` / `Type.kt` / `Palette.kt` | Space/Size/Elev；15 个类型角色 + `emphasizedWeight`；Colors / Shape |
| `Components.kt` / `Ui.kt` | M3E 组件工厂（button、connected group、chip、section、card、list、pressScale/pressMorph）/ 通用 View + `DonutView`/`TrendView` + `Font`（Roboto→CJK→CJK fallback、`Font.mincho`、`styledSubstring`） |
| `HomeView` / `HomeHelpers` / `HomeCalendar` / `HomeDetail` | 首页与记录详情 |
| `StatsView` / `ReportsPage` | 统计（四口径范围栏 + 自适应趋势 + 全部图元下钻）/ 报表 |
| `StatsCharts.kt` / `StatsChartViews.kt` | Stats「更多视角」纯数据层（flows / slices / heat / weekday）+ 四张 Canvas 自绘图（Sankey / Chord / Heatmap / RadialBar；3.91 增 `ChartTapHandler` + 节点 / 丝带 / 格子 / 星期环命中） |
| `StatsDrill.kt` / `StatsDrillPage.kt` | 下钻纯匹配（分类 legacyKey / 费用科目 / 星期 / 精确 flow 配对 / 日期区间）；下钻凭证页 id 11（复用 VouchersPage，`returnPage=11`） |
| `EditorView` / `Keypad` / `AmountPad` / `ToggleRow` | 记账表单（含 top-level / Subcategory 两行 chip 与 Not in budget 勾选）+ 内置键盘 + 金额面板 + 通用勾选行 |
| `SplitLedger.kt` / `SplitEditorPage.kt` | 多腿凭证纯逻辑（check / buildEntry / fromEntry / simpleDraft）+ 拆分编辑器（更多 → 拆分为多腿） |
| `SettingsView` / `AccountsPage` / `RecurringPage` / `VouchersPage` / `RatesPage` / `BackupsPage` | 设置与二级页面；3.91 `VouchersPage` 增可选 `entries / header / bannerText / onOpen`（旧调用默认行为不变） |
| `SearchPage.kt` / `SearchFacts.kt` | 搜索独立整页（条件 chips / 菜单 / 选择器 / 日期·金额 / 结果行 / 编辑返回） / 搜索事实纯逻辑（entryKind、amountMinor、categoryIds） |
| `Dialogs` / `MainDialogs` / `DatePicker` / `TimePicker` / `MoreSheet` / `BottomSheet` / `RightPane` | 对话框、选择器、面板、右栏（FilterSheet 已在 3.89 删除） |
| `Ledger.kt` / `Vouchers.kt` / `SproutsCsv.kt` / `CategoryOrder.kt` / `NoteSearch.kt` / `SearchFacts.kt` / `Currency.kt` / `Holidays.kt` | 纯逻辑（不依赖 Android）；`NoteSearch` = 备注字段 / 分词 / 匹配 / snippet 高亮；`SearchFacts` = 搜索类型 / 金额 / 科目汇总 |
| `Store.kt` / `Db.kt` / `Sync.kt` / `RateFetch.kt` | 数据门面 / SQLite schema 16 / WebDAV / 汇率拉取 |
| `Widget.kt` + `res/layout/widget_ledger.xml` | 桌面小组件 |
| `Changelog.kt` / `SelfTest.kt` / `L*.kt` | 更新日志 / 真机自检 / 四语表 |
| `tools/check_i18n.py` / `check_m3e.py` / `check_fonts.py` / `test_ledger.ps1` / `verify_smoke.ps1` / `fetch_material_icons.py` / `davserver.py` | 守卫（含 CJK 字体覆盖）、测试、图标生成、联调 |
| `tools/subset_cjk_font.py` / `subset_minamo_mincho.py` / `res/font/minamo_mincho.ttf` | Noto Sans SC 子集重建（GB2312 L1 + 30 现代字）/ Noto Serif JP 5 字 Mincho 子集重建 / About 专用明朝体 |
| `docs/M3E_NOTES.md` / `COPY_STYLE.md` / `THIRD_PARTY_NOTICES.md` / `licenses/` | 设计规范 / 文案 / 归属 |

## 9. 坑（踩过的）

- **编辑页不要同时开两套键盘**（3.59 修）：内置 Keypad 是自绘 View，不会因为系统 IME 出现而自动隐藏。任何会弹系统输入法的对话框（`askRate` / 新标签 / `askDimensionName` / `pickTime`）打开前先 `hideKeypadForDialog()`（立刻 GONE + 复位高度 + `act.hideKeyboard()`），记录原本是否可见，`onDismiss` 用 `restoreKeypadAfterDialog()` 恢复。否则 IME 顶起窗口、编辑页滚到「Save 贴状态栏 + 下半屏空白」。
- **IME 还开着时不要整页重建 editor**（3.59 修）：在带 `EditText` 的对话框 positive 里直接 `showPage(3, NONE)` 会把新 editor 放进被旧 IME inset 压扁的 host。汇率保存改为**原地更新**（`rateValueView.text = rateText(); refreshAmount()`），保留滚动位置；标签 / 维度仍需重建时，`MdDialog` 关闭里 `decorView.requestApplyInsets()` 重发 insets（已验新建项目后布局正常）。改别的编辑页对话框时照此办理。
- **EditText 的 `setSingleLine(true)` 会重置 `minHeight`**（3.58 修）：内部 `setLines(1)` 把 mMinMode 切到 LINES，之前设的 56dp 被丢掉，输入框塌成一行。顺序必须是先 `setSingleLine` / `isSingleLine = true`，**再** `minHeight = dp(Size.textField)`。涉及 `MainDialogs.fieldInput`、`AccountsPage.styleField`、`RatesPage.rateInput`、`RecurringPage.field`、`FilterSheet` 搜索框。改任何单行 EditText 后，用 `uiautomator dump` 看 EditText bounds 是否 167px（56dp @ 1216×2640）；多行备注（Editor / AmountPad）不要加 `setSingleLine`。
- **高度裁切动画不要在结束时换内容**（3.60 修）：Home 日历收起曾保留整月内容把高度缩到一行，结束才换成锚点周——卷帘时看到表头 / 第一周，最后突然跳到 13–19。现在用**不透明色板** overlay（星期表头 + 锚点周）盖住顶部，只让色板里的内容 effects 淡入，同时 body 高度走 spatial 弹簧，`onEnd` 同帧替换后再移除 overlay。注意 overlay 必须不透明（只 fade 内容），否则下面的旧行 / 金额会透上来形成重影；overlay 还要吞掉点击，避免收起到一半误选日期。
- **垂直留白要量 box，不要只看 padding**（3.61 修）：Home 日历收起面板 80dp 时，上边界→星期表头 4dp、日期→下边界 24dp（空金额槽 16dp + 行底 4dp + 面板底 4dp）。锚点周无金额时走 compact 周条（不画金额槽，日号在 40dp 触达格内居中，内容 padding 上 8dp / 下 0dp）→ 上 / 表头→日期 / 下均 12dp；有金额周仍留金额槽（内容上 4 / 下 4，去掉行底 4）→ 上下各 8dp。两种形态总高都 84dp。改完用 uiautomator 量 TextView bounds，别只减底部 padding 掩盖空槽。
- **Home 统计卡等高（3.86 修）**：`statTile` 的 head 是水平 LinearLayout；右卡 chevron 18dp（54px）比单行 label（44px）高，会让 Balance tile 单独高 10px，标题 / 金额基线跟着下移 5 / 10px。现在 head 统一 `minimumHeight = dp(Size.iconSmall)`；以后给单边 tile 加更大的 trailing 图标 / 按钮时，要让两侧 head 共用 min height，别靠 WRAP 内容自行对齐。
- **FilterSheet 备注搜索与键盘（3.87；FilterSheet 已被 3.89 SearchPage 取代，BottomSheet 的 IME 让位仍对 AmountPad 生效）**：BottomSheet overlay 挂在 `android.R.id.content`，不在 MainActivity 会缩的 `host` 里；Android 15+ 必须在 overlay 自己用 `WindowInsets.Type.ime()` 加底部 padding，否则搜索框 / 结果 / Clear/Apply 都在键盘底下。搜索中隐藏 hint 和 All 行、列表上限 38% → 21%（`fitScroller` 按 `rootWindowInsets` IME 重算）；改 ScrollView layoutParams 后必须补一轮 `post { requestLayout() }`，只改一次在 layout 回调里会被吞（真机 `scroller.height` 仍 1097 而非 554 的坑）。`key()` 已按 `q:/d:/k:/t:/p:/m:` 分命名空间，别退回 `prefix+id`（day=6 与商户 id=6 会互相覆盖）。
- **搜索页 → 编辑页的 IME / 内置键盘（3.89 修）**：从搜索框（系统键盘开）点结果直接 `containerTransform` 建编辑页，会把编辑页建在被旧 IME inset 压扁的宿主里，随后内置金额键盘按压缩高度定高 → 编辑页只剩金额、ScrollView 只有 ~530px，页面无法滚到 Note / Save。现在 `SearchPage.resultRow` 先 `flushSearchNow()`、`hideKeyboard()`（必须在 `clearFocus()` 之前，否则 `hideKeyboard()` 取不到 `currentFocus.windowToken` 直接 return）、再延迟 320ms 等 IME 真正退场后才 `openEditorEntry`；`MainActivity.resetImeInset()` 在 `showPage` / `openEditor` 立刻复位 host 底部 padding；`editorPage` 里仍要保留正常 keypad 高度（修后 ScrollView [0,135][1216,1590]）。`showPage` 切页也调 `hideKeyboard + resetImeInset`，避免其它路径带 IME 切页压扁。别把延迟去掉，也不要把 `clearFocus` 放到 `hideKeyboard` 前面。`EditorView` 的 `keypadFullHeight` 是按下述高度捕获的，压扁后会被放大并固化。
- **搜索条件 / Home 联动（3.89）**：条件仍写回 `act.dimFilters`，所以改 `DimFilter` 时 `Store.matches` / `filterContext` 的「是否需要 accountMap」判断要一起改（漏了会 silently 不命中）；`SearchFacts.categoryIds` 的父级是 `parent.leaf` 的 top-level 科目（子分类挂在其下；根「支出/收入」是 is_group 不参与）。Home 日历的 `day` 是相对当月的，`openSearchPage()` 先换算成绝对 `fromDate/toDate`，否则跨月会错日；Home chip 主体现在一律进搜索页，`toggleDay` / `toggleKind` 分别会替换日期 range / Type 条件。回 Home 时 `showPage(0)` 若此前是搜索页且有日期 range，会把 `month` 切到 fromDate 所在月，避免「搜到了回 Home 却空」；只有回 Home 的 `showPage` 才做，不影响从其它页进 Home。搜索页结果上限 80，别以为漏数据（有 `search_show_limited` 提示）。
- **任意凭证编辑 / 返回搜索页（3.89）**：`openEditorEntry(id, origin)` 设置 `editorReturnPage=10`；`openEditor` 无 Record 时要从 Entry 还原草稿：单腿走 `SplitLedger.simpleDraft`（转账必须设 `draftTransfer/draftToAccountId/amountText=numText(simple.amountMinor/100.0)`，否则会落成 0 元支出表单，3.89 首版踩过），多腿 / 期初走 `SplitEditorPage`。退出路径分散在 `RightPane.closeEditor`、`EditorView.saveEntry`、`EditorView` 退款、`SplitEditorPage.save`、`MainDialogs.confirmDeleteById`，新增退出路径时必须各自消费并清零 `editorReturnPage`。`showPage` 里 `if (p in SECONDARY_PAGES && page !in SECONDARY_PAGES && page != 3)` 的 `page != 3` 不能去掉：editor 回搜索页时若把 pageOrigin 记成 3，搜索页再返回会回到编辑页。`onConfigurationChanged` 展开编辑时，底页要按 `editorReturnPage` 选搜索页而不是固定 0。
- **BottomSheet 下拉 vs 列表滚动（3.88 修）**：`DragHolder.onInterceptTouchEvent` 只要向下超过 slop 就抢手势，曾导致已滚动列表无法向下滑回顶部（直接拖走 / 收起 sheet）。现在 `ACTION_DOWN` 时用 `scrollableAt(rawX, rawY)` 找触摸点下最深的可垂直滚动子 View，并记录 `scrollGesture = scrollable.canScrollVertically(-1)`：列表不在顶部则本次手势不拦截，交给 ScrollView；列表到顶后的下拉才拖 sheet。另加 `|dy| > |dx|` 防横滑误触。以后 BottomSheet 里加 ScrollView / 多行 EditText 都不用额外处理；**别只靠 dy > slop 判断**。列表顶部下拉收起是保留行为。
- **多腿不能只加几个输入框**（3.62）：①符号：借/贷不是按账户类型自动决定（货基申赎 / 换汇是资产↔资产），必须显式 `debit`，落到 `Posting.amountMinor = base × balanceSign × ±1`；②外币腿必须自带原币 + 汇率，才能做出 `USD $1000 @7.2 贷 7200 + CNY 7150 借 + 损失 50 借` 这种汇兑损益；③校验用与保存完全相同的 `SplitLedger.check` 汇总本位币（避免 UI 说平衡、落库却差 1 分）；④`Record/Stats/HomeDetail/openEditor` 原来都只认第一条损益腿：必须用 `Record.parts` 拆统计、用 `fromEntry` 回填、并真用单腿工厂重建 postings 比对（`simpleDraft`）决定走单腿还是多腿——否则打开旧的 3 腿凭证会被截断，拆分类在统计里会少算；⑤`save` 时表单单腿外币金额要取 `r.origAmount`，不能取 `r.amount`（base）。
- **四张 Stats 图的坑**（3.63）：①Sankey / Chord 的流只收「纯支出凭证」（借方全是费用、贷方全是资产/负债/权益）；FX 汇兑带损失同时借资产账户，必须排除，否则把 7200 的换汇当成 7200 的支出，合计会大于 hero；两图合计小于总支出是预期，卡片描述写 `Pure expense vouchers`；②Sankey 要给每个节点最小 32dp 高度（`max(raw, minH)` 后压回可分配总高），否则底部 `Other` 小节点两行标签会和上一行叠字；③Heatmap 空格的 alpha 不能在 `cellPaint.alpha = 255` 里覆盖——必须先保留 `emptyCellColor` 自带的 9% alpha，再乘 `reveal`，否则空格比低金额格还亮、色阶反了；④Radial 7 圈要留出中心孔：高度 272dp / 环 8dp / 缝 5dp，中心 `TitleLarge` 占比 + `LabelSmall` 星期/合计才不重叠；⑤四图切换别 `showPage`（会跳回顶部）：在 `StatsView` 里重建 tab group、只切四张卡的 `visibility`；`statsChartMode` 放 Activity；⑥色阶/文字对比用 `Color.luminance(bg)` 在 `onSurface` / `onPrimary` 中选更远的，动态色深浅都能读。
- **别在 Chord 圆心压色板**（3.64）：圆心 Total 圆盘会截断穿过中心的丝带；Total 放卡片标题行右侧 tonal 胶囊，ChordView 只画弧 + 丝带 + 图例，中心留空。
- **hero 的「空」是行结构问题，不是 padding**（3.64→3.65）：56dp 品牌圆盘与 15dp 标签同排 `CENTER_VERTICAL` → 标签上下各被逼出约 21dp，金额又排在圆盘行之后，于是标签到顶 37dp、标签到金额 29dp。`gravity=TOP` 试过更糟（标签到金额 ~49dp，已撤回）；只动顶 padding 的折中（3.64）也只能收 8dp。**3.65 方案 A（最终）**：四个 hero（Home / Stats / Reports / Backups）改成 `FrameLayout`；`body` 左栈 = 顶 16dp → 标签 → 8dp → 金额；56dp 圆盘用 `Gravity.TOP or Gravity.END` 浮在右上（顶 16 / 右 24dp），**不参与行高**；标签与金额 `rightMargin = Size.heroOrb + Space.m`（68dp）避让，金额仍 `autoAmountTxt` / `autoAmount`。Home 实测：hero 143→101dp、标签到顶 37→16dp、标签到金额 29→8dp、金额到底 24dp；外层 top margin 回 12dp。改动时保留 hero 点击 / 勾选态 / 预算圆钮 56dp 点击区 / `budgetBlock`。
- **页面过渡只能跟踪 `pageView`，不能 `host.getChildAt(0)`**（3.58 修）：过渡期间旧页会延迟到动画 `onEnd` 才移除；若此时再切页，childAt(0) 会拿到更早的旧页，当前页就成了永久僵尸（Reports→Settings 直接叠加）。`showPage` 现在先 `cancelPageTransition()`（取消旧 animator / appBar fade、移除全部非 `pageView` 子视图、复位保留页），`val old = pageView`，移除旧页写进新过渡的 `onEnd`（检查 `old !== pageView`）；fade-through 和 shared-axis 都给新页 `setBackgroundColor(c.surface)`。container transform 也同步维护 `pageView`（开 → editor，关 → 新 home）并在开始时先收页面过渡。
- **container transform 返回时序别用 fast effects**（3.66 修，3.57 弹簧化回归）：返回时 `editor.alpha = 1 - ef`（fast effects）会在一开始就透明，Home 从裁剪矩形里透出重影；`fab.alpha = ef` 让 FAB 一开始就浮在键盘 `=` 上；`buildPage(0)` 还会立刻把 AppBar 切成 `Minamo Ledger` 盖住 `New record`；底下的新 Home 会重播列表 stagger。现在：editor 保持不透明，只在 **spatial 0.60→1** 淡出；FAB 在 **0.80→1** 淡入；`appBar.alpha=0` 后在 **0.25→0.60** 淡入（`onEnd` 复位 1）；`HomeView` 行入场判断 `&& !transforming`。改返回动画时用 `su -c "screenrecord ..."`（adb shell 直接写 `/data/local/tmp` 会 Permission denied；root 录完 `su -c cp` 到 Termux home 再 pull）逐帧核对，别只看结束截图。
- **container transform 返回落点别用保存的 `lastMorphRect`**（3.66 修，旧 2.x `bc58aa9`/`f8fa1ef` 回归）：打开时 saved rect 可能带 FAB 的滚动收起 `translationY`（下滑后立刻点 FAB：open origin y=2418–2585、ty=201；关前 ty=238），返回朝它收拢会停在 FAB 下方。现在 `lastMorphFromFab` 标记 FAB 来源；`closing` 在 `transforming=true` **前**调 `resetFabScroll()`（否则会早退），终点用 live `rectInHost(fab)`（实测 2217–2384 = FAB 布局矩形）；记录行来源仍回 saved row；`onEnd` 清标记。改动画后按「下滑让 FAB 收起 → 立刻点 FAB → 返回」造 stale 情形，并看日志 `open origin/ty` 与 `close saved/live/target`。
- **MorphContainer 的坐标空间要减 host padding**（3.67 修，3.57 重写回归）：`host` 是 FrameLayout，有 `paddingTop = 状态栏 inset`（本机 ~135px / 45dp；rail 还有 paddingLeft）。`MorphContainer` 是 host 子视图，`(0,0)` 在 host 内容区左上角；`rectInHost()` 返回 host 窗口坐标，直接 `morph.setMorph(rect)` 会把整个裁剪矩形下移一个状态栏高度——返回最后的黑底停在 FAB 下方（FAB y=2217–2384 → 画面 y≈2352–2519），前进起点也偏下。修法：`padL=host.paddingLeft; padT=host.paddingTop; fullRect=(-padL,-padT,hostW-padL,hostH-padT)`；target/start 在 setMorph 前 `offset(-padL,-padT)`；`lastMorphRect` 仍存 host 坐标（关闭时再转 local）。用录屏看 FAB 下方有没有黑块（不要只看日志坐标，两者都在 host 空间时无法暴露这个偏移）；普通与 stale 路径都要看。
- **编辑一条 entry 返回：落点 + 滚动**（3.68 修）：`lastMorphRect` 是**滚动后的屏幕坐标**；返回时 `buildPage(0)` 若从顶部重建，同一 y 位置就变成了第一条 → 永远落在第一条。现在：`RightPane.openEditor` 在手机路径记 `homeScrollRestoreY = homeScrollY`；`HomeView` 等在首次 layout 后 `scrollTo(0, restore)`，同步 `lastScroll/homeScrollY` 并 `applyAppBarHeight(actualY)`；恢复点 > `topBarCollapsed` 时 `hideFabImmediately()`（直接收好 FAB，不播位移）；container 收尾按 `hideFabAtEnd` 选 `hideFabImmediately` / `resetFabScroll`，收拢 callback 里 `fab.alpha` 也保持 0；`transforming` 时 scroll listener 不调 `setFabScrolled`；从编辑返回（含保存的 `showPage(0)`）不播列表 stagger。普通切 tab / 换月 / 筛选仍顶部开始。注意 `homeScrollRestoreY` 是一次性消费，HomeView 每次 build 先 `-1` 再判断 `fromEditorReturn`。
- **container transform 的容器里必须有 incoming 内容**（3.69 修，M3E 结构）：返回时若容器里只有 editor，`editor.alpha` 到 0 后 `MorphContainer` 仍画不透明 `c.surface`，直到 onEnd 才能移除 → 末段出现纯黑/纯白空板（不是坐标问题）。现在打开记录行时 `snapshotRow(origin)` 存下行 Bitmap（`lastRowSnapshot`）；返回时把它作为 incoming ImageView 贴在 target local rect，editor 到 spatial 0.78→1 才淡出；FAB 来源无快照，整块 morph 0.92→1 淡出交回 FAB。用录屏看收尾帧（`ret9-f10/f12/f14/f20.png`），不能只看结束截图。
- **Spring 时长以官方 Web conversion 表为准**（3.69）：`Spring.kt` 的 settleMs 改成官方近似：expressive/standard spatial fast/default/slow = 350/500/650（standard slow 750）；effects = 150/200/300。阻尼/刚度仍与 `ExpressiveMotionTokens` 一致。**仍然不是完整 B**：`runSprings` 还是预采样曲线 + 固定 ValueAnimator；value+velocity 实时状态机 / retarget 未落地。
- **B 的实时弹簧 `SpringValue`**（3.70）：`SpringValue.kt` 保存 value+velocity，用带初速度的阻尼弹簧闭式解；再次 `animateTo` 从当前 value+velocity retarget；按振幅缩放的位移/速度阈值收敛；30s 线性 ValueAnimator 只作时间基（尊重系统 scale / `Motion.enabled`）。已迁移 **FAB 滚动显隐**（`fabTySpring` + `fabAlphaSpring`，`resetFabScroll/hideFabImmediately` 要 `snap` 同步，container 直写 fab.alpha 前后也 snap）与 **pressScale / pressMorph**（局部 SpringValue，scale/radix 两条）。**未迁移**：页面/tab 切换、bottom sheet、日历展开、nav indicator、container 进度仍走 `runSprings`；别把 3.70 当完整 B。
- **B 第二阶段（3.71）**：**页面/tab 切换**（FADE_THROUGH 旧 alpha / 新 alpha+scale / 顶栏 alpha；shared-axis 旧位移+alpha / 新位移）→ SpringValue；`pageFadeMotion` / `pageAppBarMotion` 在 `cancelPageTransition` 一起取消；**nav indicator** pill scale/alpha → SpringValue，切换复位旧 pill；**BottomSheet** show/dismiss/onRelease → SpringValue，拖拽 release 传 `vy` 初速度，onDrag 用 `snap` 同步。**仍未迁移**：HomeCalendar（chevron/body/overlay）与 container transform 进度。
- **B 完成（3.72）**：HomeCalendar chevron（持久 SpringValue 保角速度）/ body 高度 + alpha / overlay；container transform 打开（spatial+effects）与关闭（spatial）改 SpringValue；**`MotionSpec.runSprings` 改为实时 `springSolve` + 阈值收敛**（剩余一次性调用点自动实时，不再预采样固定时长）；keypad springPress、AppBar 淡出也改 SpringValue。`SpringCurve`/`SpringInterpolator` 仅保留为兼容旧 API 定义，当前不在主运动路径上。
- **快速连点 / 返回回归**：改页面过渡后必测：Reports→Settings（等 1.5s 后 uiautomator 不应出现 Reports 节点）、Home→Reports→Settings→Home→Stats 五连点、正常返回（Reports→Home）、Settings→Accounts→返回。`MotionSpec.runSprings` 取消时不会调 `onEnd`，清理旧页必须靠 `cancelPageTransition`，不要只依赖回调。
- **gradle / androidx 一律不加**；没有 `ViewBinding`、没有 `RecyclerView`（列表是 ScrollView 里的 LinearLayout，注意行数多了的性能；首页列表已限制 / 分页由数据层控制）。
- **`txt()` 的 heavy 按字号阈值**：≥22sp→500，<22sp→700；LabelLarge 14 与 BodyMedium 14 在 `snap()` 后都是 14，所以不要再用 `heavy` 指望去区分 Body 500（用 `medium=true`）。不要在页面里 `Font.of(..., 700)` 绕过（旧 dlg helper 已清理）；`tools/check_m3e.py` 会查裸字号。
- **Spring 不要用错属性**：alpha 不能用 spatial（会 >1 过冲）；translation/scale/radius 可用 spatial；effects ζ=1。取消动画要 cancel 字段；`runSprings` 被取消不会调 `onEnd`，移除 View 的逻辑不要漏。
- **系统动画倍率只缩一次**：`Motion.scaled` 不乘系统倍率；`ValueAnimator`/`ViewPropertyAnimator` 自己乘。减少动态效果时 `Motion.enabled` false → 直接终态。
- **`roundBgCorners` 顺序 TL,TR,BR,BL**；非对称 hero 是 `[XXL, XXL, L, XXL]`；`clipToOutline=true` 才会裁子视图。
- **m3Button / pressScale / pressMorph**：`pressScale` / `pressMorph` 是 `Components` 的成员扩展，页面里用 `with(Components) { ... }`；`pressMorph` 需要 RippleDrawable 包 GradientDrawable 才生效（FAB 是），否则退回 pressScale。Touch listener 返回 false，不能吃掉点击 / 滚动。
- **设置 / 首页 / 报表列表布局改动后**：`verify_smoke.ps1` 里依赖文本「全部凭证 / 凭证流水」的入口 3.56 已改「凭证流水」；再改工具卡文案要同步脚本。SelfTest 长按位置是版本胶囊（`android.widget.TextView` 点 960,1510 一带），若 About 布局移动要更新脚本 / 手动验证。
- **真机改数据的自保**：先 `su -c` 备份 DB；测完 `am force-stop` → 拷回 → 删 journal/wal/shm → 重启 App；App 运行时直接覆盖 DB 会被旧连接写回。测试语言后确认 prefs `lang=en`。
- **Stats 时间范围 / 全图下钻（3.91）**：①状态在 Activity：`statsPeriod` 0 月 / 1 周 / 2 年 / 3 自定义，`statsFrom`/`statsTo`（ISO），`statsDrill`；`StatsView.ensureRange()` 是唯一解析入口——周必须 7 天，年必须 Jan 1–Dec 31，自定义任意合法起止。月仍由 `month` 派生。切周锚点「当前月→今天，其它月→该月 1 日」，切年取 `month.year`；月箭头仍改 `act.month` 并清 `day` 筛选；自定义按跨度平移。**不要**在 `selectPeriod(3)` 里先改 `statsPeriod` 再弹 picker——取消必须保持原口径；Range 标签直接 `pickStatsRange(ensureRange())`，Apply 才设 3。②趋势 `buildTrend` 用已筛过的 `exp`（Record）按日期分桶：≤14 天日、≤62 天每 7 天、≤400 天自然月、更长自然年；桶和必须 = hero 总额；旧 `fillTrend`/`expenseOf(m)` 已删（它忽略 dimFilters）。桶覆盖 range，标签稀疏时整列仍按索引下钻。③`StatsDrillMatch` 入参必须是当前同一批 `expEntries`（`exp.mapNotNull { byId[it.id] }`）——分类按 `account.legacyKey` 的任何费用腿命中（拆分类整张凭证在分类下出现一次）；`byExpenseAccounts` 按费用腿 accountId；`byFlow` 对每条 Entry 单独跑 `StatsCharts.expenseFlows(listOf(e), accMap)` 再按 source/target 命中（空集 = 不限），所以一张凭证可能进多条丝带结果，和整图贪心配对同口径；Other 节点 / Heat 行的 `accountIds` 必须带上全部被合并 id。④`ChartNode.accountIds` / `HeatRow.accountIds` 都有默认空集，别丢；`ChartTapHandler` **总是**装在四个 Canvas 图 + Donut + Trend 上，命中返回 false 时走 `onMissTap` → 卡片放大（focus 里为 null）；`onTouch` 只认 slop 内抬起，纵向拖动交给 ScrollView。Radial 命中要选**最近一圈**（环 gap 5dp + slop 10dp 会重叠；第一版按「首个在容差内」导致第二圈误中 Mon）。⑤下钻页 id 11 在 `SECONDARY_PAGES`、buildPage、AppBar；`StatsDrillPage` 复用 `VouchersPage(entries, header, bannerText, onOpen, onReload)`，这些可选参数必须放在 `onReload` **之前**（否则 `{ showPage(7) }` 尾随 lambda 失效）；row 里用 `this` 传给 `onOpen`，不要引用自身初始化变量 `line`。⑥`RightPane.openEditorEntry` 已有 `returnPage` 参数，默认为搜索页 10；下钻传 `StatsDrillPage.PAGE_ID`（11），编辑关闭 / 保存 / 删除后经 `editorReturnPage` 回 11，再返回由 pageOrigin=1 回 Stats；`showPage` 的 `page != 3` 保护仍不能动。⑦放大面板内点图形：`openDrill` 先 `if (BottomSheet.isShowing()) BottomSheet.dismiss()` 再 `showPage(11, SLIDE_FORWARD)`（已实测 Chord 丝带），否则 sheet 会盖住下钻页。⑧空态英文已由 “this month” 改 “in this range”，别改回；下钻列表上限 400（`VouchersPage.LIMIT`），下钻页 banner 的 `· Category / · Tue / · Account → Category` 由 extra 传入。⑨重启 Termux adbd 后 IME 会被切回 Gboard：结束前 `adb shell ime set com.baidu.input_oppo/.ImeService`。
- **`check_i18n.py`**：新增 key 必须四语齐；`%1$d` 占位符集合一致；英文不要写 you/your（3.57 已清完三处）；中文不要「你 / 您」。
- **emoji**：不要用 emoji 当图标或装饰（`L.emoji` 已 dead；分类图标走 `cat_*`）。
- **CSV / 账本口径**：`Record.category` 是 `legacyKey ?: "other"`，不是 account id；编辑旧凭证取真实 accountId 用 `discEntry.postings`；付款 / 收款账户也取 posting，不要沿用上次草稿。`importBundle` 合并账户用 `CategoryOrder.needsSync`。
- **`aapt2 compile --dir`**：`res/raw/third_party_notices.txt`、字体、drawable 都随 `--dir` 进资源；不要退回只编 XML。
- **CJK 字体 / About Mincho（3.90）**：① 根因：中文 / 英文的 `about_credit` 走 Noto Sans SC 子集，而 SC 子集没有「記 / 憶」→ 2 字掉到 ROM 系统字体、「の水面」仍是 SC → 一行三套字形（日语界面虽是整套 JP 但仍是黑体）。现在 `SettingsView` 只给 `AppInfo.BRAND_JP` 这段加 `TypefaceOnlySpan`（`Ui.kt` `styledSubstring` + `Font.mincho(ctx)`），字体是 `minamo_mincho.ttf`（Noto Serif JP Medium 子集，cmap 只有 5 字，4,228 bytes）。**不要**把它放进正文 fallback 链，也**不要**往这个文件里加别的字；`BRAND_JP` 变了就改 `AppInfo.kt` 后重跑 `tools/subset_minamo_mincho.py` + `check_fonts.py`。`about_credit` 的 L 文案仍保留「記憶の水面」全串（span 只会命中一次）；拉丁语界面没有该子串，原样返回。② fallback 链（API 29+）：`Font.of` = Roboto → 主 CJK → 另一套 CJK；日语 JP→SC，其余 SC→JP。`CustomFallbackBuilder.addCustomFallback` 可多次调用；不要退回单一 CJK（会让日文界面的简体店名和中文界面的日文汉字掉到系统字体）。**API 26–28 只有单 CJK**（平台限制）。③ SC 子集字符表在 `tools/subset_cjk_font.py`：GB2312 level-1 + 符号 + `MODERN_EXTRA` 30 字；源 `NotoSansSC[wght].ttf` 不进仓库；重新生成会重写两个 `noto_sc_*.ttf`（各 ~1.2 MB）。新增中文文案/真实数据若出现缺字，`check_fonts.py` 会报——补进 `MODERN_EXTRA` 重新生成，别只依赖 ROM fallback。④ 当前账本 941 个 CJK 字、Changelog 1282 字全部被 SC / SC∪JP 覆盖；用户以后输入的生僻字仍按 Android 逐字回退，这是预期。⑤ Noto Serif JP 的许可/署名在 `licenses/NotoSerifJP-OFL.txt`、`THIRD_PARTY_NOTICES.md`、`res/raw/third_party_notices.txt`；本地子集改名 Minamo Mincho，不沿用上游 family name。⑥ 字体素材下载源：`google/fonts` 的 `ofl/notosanssc/NotoSansSC[wght].ttf`、`ofl/notoserifjp/NotoSerifJP[wght].ttf`（不提交，放 `%TEMP%/noto/` 或传参给脚本）。
- **`res/font` 名称**：`roboto_regular/medium/bold`、`noto_sc_*`、`noto_jp_*`、`minamo_mincho`；删字体会导致 `R.font` / `Ui.kt` 崩。
- **桌面小组件**：`previewImage` 是固定样例（不能真实数字）；改 widget 品牌行 / 版式后要重生成 `widget_preview.png`；RemoteViews 不能用自定义 View，颜色用 `setInt(..., "setColorFilter", ...)` / `setTextColor`。
- **深色 / 中文切系统**：不要忘记恢复 `cmd uimode night no` 与 `lang=en`；自动截图前看当前页面（语言切换会 `recreate()` 回首页）。

## 10. 验证基线（2026-12-20 · v3.91 实测）

```
纯逻辑                 473 passed, 0 failed（3.91 +14：StatsDrillMatch；3.89 +23 与 NoteSearch 26 项保留）
check_i18n.py          zh=en=ja=la=488，used=420
check_m3e.py           hard failures 0；warnings 0
check_fonts.py         primary zh 514 / en 7 / ja 469 / la 0 缺字 0；fallback Changelog 1290 / hardcoded 243 缺字 0；Mincho 5 字 4,228 bytes
SelfTest（真机）       22 项 PASS，schema 16，visible=919/919（3.91 复跑，failures=0）
verify_smoke.ps1       按用户要求暂停（未运行；旧 3.57 的 11/11 仅历史）
build.ps1              MinamoLedger-3.91.apk；69 源文件 / 257 类 / 11,312 KB / 11,583,685 bytes
设备                   1216×2640，ColorOS / Android 16；浅 / 深色 + 英文 / 中文截图
3.58 回归              输入框 56dp（New book EditText 167px、FilterSheet / 周期表单同）；页面过渡矩阵无残留
3.59 回归              汇率弹窗两模式（$12→¥80.45 / ¥100→8.333333）；非法输入留窗；取消恢复键盘；原地更新保持滚动位置；新建项目后不压扁
3.60 回归              收起态星期表头 + 锚点周；screenrecord 10fps 收起无重影 / 无结束跳行（不透明 overlay）；展开 / 收起 / 4 连点正常
3.61 回归              收起面板 84dp；无金额周：Sun 顶离面板顶 12dp / 日期 13 底离面板底 12dp / 表头→日期 12dp；有金额周（Dec 1）：上 / 下各 8dp，选中胶囊 40dp
3.62 回归              拆分类 60+40/100（首页 / 统计 / 编辑）、工资 3000+5000/8000（3 腿）、换汇 7150+50 / $1000@7.2（DB orig/rate 正确）；实时 off by、Add/Remove、Back to single、$12 外币编辑、smoke 11/11
3.63 回归              四图深色/English + Heat/Sankey/Radial 浅色；Month / Year；Year 切换后 Chord 仍选中；Sankey 源合计 1118.56（纯支出）、labels 不叠字；Heat 空格变暗、0.01/333/1.1k 正常；Radial 中心 Tue 54% / ¥1.1k
3.64 回归              Home 标签距卡顶 36dp（原 44）、hero 142dp，orb / label / amount 屏幕位置 ±1px 不动；Chord 无圆心遮挡、Total ¥1.1k 在标题行胶囊；Stats / Reports / Backups 恢复原布局；smoke 11/11
3.65 回归              四主 hero 紧凑左栈：Home 101dp / 标签顶 16dp / 标签→金额 8dp / 金额底 24dp；orb 56dp 右上 16/24dp；选择态、预算圆钮、budgetBlock；Stats 日期 + 面板、Reports chip 行、Backups 账本行无碰撞；smoke 11/11
3.66 回归              stale FAB：open origin y=2418–2585 (ty=201)、关前 ty=238、saved 2418–2585、live/target 2217–2384；普通路径 origin=live=target 2217–2384；screenrecord 返回帧：editor 不透明到 spatial 0.60、FAB 0.80 才出现、AppBar 0.25→0.60 淡入、Home 行不再 stagger；编辑行返回、Home→Stats→Home；smoke 按要求暂停
3.67 回归              MorphContainer 坐标 -host.paddingTop：ret6 普通 / ret7 stale 两路返回最后一帧 FAB 下方无黑块；ret6-f10 裁剪围绕 FAB 收缩、ret6-f20/f28 干净；修复前 ret5-f14/f20 黑块停 FAB 下一个状态栏高度（~135px）；smoke 暂停
3.68 回归              滚动到 Recent entries（y=316 / 第一行 y=556–660 / 第二行 y=776–880）→ 点第二行 → Edit record → 返回：bounds 完全一致、ret8-f20/f26 morph 停在第二行、AppBar 收起、FAB 隐藏、底栏出现；FAB 路径 ret6/ret7 保持；smoke 暂停
3.69 回归              ret9 点第一条 → Edit record → 返回：f10/f12 编辑页→行快照、f14/f20 完全 Home，末段无黑矩形 / 空板；spring 断言 350/500/650、150/200/300；smoke 暂停
3.70 回归              FAB 下滑隐藏（uiautomator FAB 节点 0）→ 回顶恢复（1）；快速下滑→上滑 retarget 正常；FAB→New Record→返回、entry→Edit→返回正常；无 crash；smoke 暂停
3.71 回归              快速 tab Home→Stats→Reports→Settings→Home、Reports→Home 后只剩最终 Home；MoreSheet 长按打开 → 拖拽 400px 松手回弹仍在 → 返回两次回 Home；无 crash；smoke 暂停
3.72 回归              日历展开 has31=true → 快速双点 → 收起 has31=false / count 43 无 overlay；container FAB/row 返回、tab、MoreSheet 正常；无 FATAL；smoke 暂停
3.73 回归              英文 Home：hero label 16sp / tile labels 14sp、alpha 0.92；`Income`/`Balance` 单行；日筛选 `Income on Dec 16` 等单行无省略；i18n 427/379；smoke 暂停
3.74 回归              Stats Money flow / Chord / Radial 放大 sheet 正常；Reports Trial/Equation 展开 & 收起；Liabilities 账户卡 → Accounts & categories 并滚到 Assets 区；By currency → Rates；无 FATAL；smoke 暂停
3.75 回归              Home selected：hero→hero、Income→Income tile、12/16→日期格（149×143px≈50×48dp）；Reports 对比度 7.18/5.99/5.83:1、独立 status + 48dp chevron；Donut 摘要 5 分类；Settings Sync disabled / Rate 读屏 / Export scope；无 FATAL；smoke 暂停
3.76 回归              FAB 只在 Home：Home New record 节点 1；Stats/Reports/Settings 0；FAB→New Record→返回 Home 后仍 1；无 FATAL；smoke 暂停
3.77 回归              font 1.15：Home 日历圆角/计数/hero/tiles、New record 2 列分类全名；font 1.3：Home 完好；恢复 0.9；无 FATAL；smoke 暂停
3.78 回归              font 1.3：Reports 状态第二行/标题单行；New record 2 列+keypad；MoreSheet 4 行；budget 对话框全部可见；Stats/Settings 正常；恢复 0.9；smoke 暂停
3.79 回归              font 1.3：日期行金额避开 FAB；FilterSheet/DatePicker/TimePicker 完整；font 1.5：Home 完好；恢复 0.9；smoke 暂停
3.80 回归              360dp 1.0/1.3 Home/Stats/Reports/Settings；914dp 1.0/1.3 Home/Stats/Reports/Settings；800dp、1280dp、888×409dp Home；恢复 476/0.9；smoke 暂停
3.81 回归              font 1.5：Stats / Reports hero（修后上下两行）/ New record / Settings 审计完成；恢复 0.9；smoke 暂停
3.82 回归              三个 picker 统一布局 / mashan / qingdap / zzzz / google / Add 预填 / 标签原地多选 1→2→3、过滤保留、None 清空、重开保持、Done 滚动不跳；360dp 1.3 + 411dp 1.5 搜索键盘 Done 完整；恢复 476 / 0.9 / 竖屏；DB 919 / 0 / 0 / USD 6.703761
3.83 回归              New record：Split 改为标题+副标题两行（无 FX 孤字）；Note 改 56dp 居中胶囊（提示/光标居中，多行自动长高）；Split entry 备注同步；411dp 0.9 / 1.5；恢复 476 / 0.9
3.84 回归              schema 14→15：entries 919 / tags 5 / merchants 87 不变；种子回填 cash/online/debit/credit/receivable/payable；Account 分组 tab / 切组选首项且滚动保持；账户菜单 Account group / 行内组名 / 新建账户分组弹窗；转账 From 分组、To 平铺；临时账户删除、ICBC 还原 Other；恢复 476 / 0.9 / 竖屏
3.85 回归              schema 15→16：entries 919 / accounts 32 / tags 5 / merchants 87 / budgets 0 / recurring 0 保持，not_in_budget=0；Add subcategory（Food → DiningDining）列表缩进 + 父级副标题；New record Subcategory 行（父 chip 选中 → 子 chip 选中）；Not in budget 勾选保存 → DB flag=1、Home 子分类名 + 气泡、Food 预算 285.69（不含 50.00）→ 改 in-budget 335.69（含子分类）；USD 规则到期 −$15.00 @ 6.703761 → −¥100.56、规则推进 2027-01-20、行显示 USD15.00；临时移除 USD 汇率 → 不记 / 不推进 / Missing USD rate 提示；恢复 USD 6.703761 / 删除测试子分类 / 凭证 / 预算 / 规则后 DB 与 Home 总额复原；恢复 476 / 0.9 / 竖屏 / English
3.86 回归              Home 统计卡等高：0.9 下修前 Income 221px / Balance 231px、标题差 5px、金额差 10px；修后两卡均 `[48,1061][596,1292]` / `[620,1061][1168,1292]` h=231px，标题同 y=1114–1158、金额同 y=1175–1244；font_scale 1.3 下两卡同 h=261px；恢复 0.9 / density 476 / 竖屏；SelfTest 22 项 PASS（schema 16，visible 919/919）；DB 未变
3.87 回归              Search & filter：临时 3 原凭证 + 1 退款（主备注 / 折扣备注 / 退款备注）；`SEARCHNOTE` → 3 条 Notes（Note / Discount / Refund 高亮）、`REFU` → 仅 Refund 命中原凭证；点结果打开 Edit record；`REFUND` 备注筛选 → Home 1 条 / ¥15.00 / `Note · “REFUND”`；重开 chip 回填 / Clear+Apply 还原；`xingba` → 星巴克；键盘弹起 0.9 与 1.3 下结果与 Clear/Apply 均在键盘上方，收起键盘列表恢复 38%；临时数据已删（919 / 1838 / 32 / 0 / 0 / 5 / 87 / 8），恢复 476 / 0.9 / 竖屏
3.88 回归              真机 `e` 查询 90 条 Notes → 收起键盘 → 上滑到 `Show all 90` / `Filter entries by “e”` → 下划回到 `Notes` 顶部且面板保持打开（修前会收起）；列表顶部继续下划 → 正常收起；恢复 476 / 0.9 / 竖屏 / English / Baidu IME / Home；DB 未变（919 / schema 16）
3.89 回归              搜索页 919 entries；Account USD → 8 / + Transfer → 5 / + Date 2026-12-01 → 2 / + Keyword VPN → 0；Clear → 919；Keyword VPN → 2（AstrillVPN 高亮）；点结果 → Edit record（普通 / 转账 / 带键盘 320ms 延迟）→ 返回 / 保存 / 删除均回搜索页；Category Food 438、Amount 10–20 191、Merchant picker 搜索 Astrill 2、Tags AI 1（trip 0）、Type Expense 732、Date 12-01 2、Account 编辑替换 Cash→ICBC 789、Archive project `renox · Archived`；Home day 20 → `Date · 2026-12-20` 0 条；Date range 2026-11-01–12-20 → 346 条，回 Home 自动切 Nov 2026 且 chip 保留；Reports banner `»Account · Cash«`；强制横屏 2640×1216 后 chip / 10 条保留；临时 ZZTEST ¥12.34 保存更新原记录、删除生成红字冲销后清理；DB 919 / 1838 / schema 16；Home ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month；SelfTest 22 项 PASS；恢复 476 / 0.9 / 竖屏 / English / 深色 / Home / Baidu
3.91 回归              Month Dec→Nov / Week Dec14–20(空态)→‹‹ Nov30–Dec6 / Range Dec1–6 / Year 2026；趋势 Daily / Monthly spending；Hero 38 entries、Food 26、12/1 8、Donut Other 10、Chord 面板内丝带 ICBC Visa Dollars→Other 44、Sankey ICBC→Other 44、Heat Leisure×Tue 2、Radial 第二圈 Tue 8（修前误中 Mon）；编辑/返回/下钻/Stats 保态；Search 筛选往返；空态新文案；SelfTest 22 项 PASS；DB 919 / 1838 / schema 16；Home ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month；恢复 476 / 0.9 / 竖屏 / English / 深色 / Home / Baidu；`verify_smoke.ps1` 仍暂停
3.90 回归              About 署名在 English / 日本語 / 中文三套界面均为 5 字明朝体（裁剪 SHA-256 相同 `13223A6B…`）；浅色 / 深色正常并恢复深色；日文界面 Home 的简体「咖喱」与英文界面「原切猪排咖喱蛋包饭」由打包字体渲染；Changelog 3.90 显示正常；字体守卫全绿（主字体 0 缺字，当前账本 941 CJK 全部在 SC）；SelfTest 22 项 PASS；DB 919 / 1838 / schema 16；Home ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month；恢复 476 / 0.9 / 竖屏 / English / 深色 / Home / Baidu；`verify_smoke.ps1` 仍暂停
```

## 11. 下一步 / 已知差距

- **Stats 联动 / 下钻（3.91）**：下钻仅支出、最多 400 条（VouchersPage.LIMIT，无分页 / 虚拟列表）；下钻列表按整张凭证展示，拆分类凭证在对应分类下出现一次但图表按费用腿计；一张多来源凭证可能出现在多条相关丝带结果里（按配对，不是集合去重）。Chord / Sankey 仅纯支出凭证，图合计 < hero 是预期；Other 聚合节点 / 行下钻会展开全部底层账户 / 科目。趋势分桶阈值固定 14 / 62 / 400 天，不支持用户自定义桶；自定义范围不保存为预设，切回 Range 默认带当前范围；周 / 年没有「上周 / 去年」记忆，切换口径按锚点重置；月范围仍跟随 Home 的 `month`（改 Stats 月也会改 Home 月，与旧 monthSwitcher 一致）。四图 Canvas 图元对 TalkBack 仍是整体 contentDescription（已写「点按图形下钻」提示），无逐图元可访问节点；图例 / 分类行 / 下钻凭证列表是真实可点 View。Range / Donut / Trend 的自定义点按区域没有逐像素全量 fuzz；窄屏 360dp + 大字号、横屏、拉丁语界面本轮未逐页复验（411dp 0.9 英文已验）。
- **BottomSheet 拖拽（3.88；3.89 起搜索已改为整页，此行为只关系 AmountPad / MoreSheet）**：列表在顶部时继续向下拖仍会收起面板（标准 modal bottom sheet 行为）；只有「列表不在顶部」时下拉优先滚列表。拖到一半松手回弹 / 快速甩动收起沿用旧逻辑。
- **搜索页（3.89）**：关键字只搜备注文本（主 / 折扣 / 退款；原文子串、空白分词 AND、引号短语、大小写 / 全半角归一），不做备注拼音 / 模糊 / 正则 / 排除词；名称（项目 / 商户 / 标签 / 账户 / 科目）通过条件选择器搜索。条件 9 类：Keyword、Date range、Type、Project、Merchant、Tag、Account、Category、Amount range；Keyword / Date / Amount / Type 各只保留一条，项目 / 商户 / 账户 / 科目可多个 AND。结果跨全月、最多渲染 80 条，无分页 / 虚拟列表 / 搜索历史 / 保存搜索；退款凭证不单列，备注挂原凭证。日期 range 无快捷预设；金额按本位币绝对额（支出 + 收入都参与），转账 / 期初取借方腿；Category 仅汇总一层子分类；选项目 / 商户 / 账户 / 科目时含归档，但项目 / 商户 / 账户档案暂无快速筛选。条件写全局 dimFilters 后，Home 仍是当月视图（回 Home 会跳到 range 起始月），Stats 区间 / Reports / Vouchers 各自沿用旧口径；无「仅搜索页生效」模式。
- **Not in budget（3.85）**：只在支出凭证显示开关（收入 / 转账本来不在预算口径）；只随同步 / 备份 JSON 走，CSV 暂不携带；周期规则生成凭证默认 in budget；退款继承 flag；红字冲销是隐藏凭证。若以后要给周期规则也加 flag，需要再扩规则表 / UI。
- **子分类（3.85）**：只支持一层；只能从 top-level 科目菜单 Add subcategory，不能再给子分类加子分类；暂无删除科目（沿用隐藏）；继承父 legacyKey 的图标 / 颜色；Stats / 报表行仍按 legacyKey（自定义 / 子分类并入 Other）；CSV / Sprouts 不回写子分类；子分类排序仅同级上移 / 下移，无拖拽；隐藏父级时子树暂不显示（子项 archived 不写，父恢复后回来）。
- **Recurring 多币种（3.85）**：使用记账时**最新汇率**，不是规则创建时快照，也无 per-rule 汇率编辑；缺汇率时整条规则不记、不推进，行内提示，补齐后下次启动补记；规则没有币种字段，金额跟随账户币种；到期自动生成凭证的 `notInBudget` 为 false。旧的跨币种规则金额以前被当本位币数字、现在按账户币种解释（与历史上写进外币账户的数字一致）。
- **账户分组（3.84）**：固定 6 组 + Other，暂无自定义组名 / 组排序 / 组拖拽；只给资产 / 负债叶子账户；转账 To 行与 Split entry 的账户选择器保持平铺（To 为避数字键盘；Split entry 为保持原布局）；分组只影响展示，不改余额 / 分录 / 报表。改组后编辑器打开时会跟随当前账户组（draftAccountGroup 在 openEditor 重置）。

- **维度搜索（3.82）**：只做 per-character 读音，不做日文汉字词 / 店名词级读音；不收 Kanjidic2 nanori；中文限 8105 常用字（扩展 B / 生僻字只可原文搜）；DP + 编辑距离 + 常用度是启发式排序，不是输入法级；读音表来源 / 哈希 / 许可 / 算法见 [READING_TABLES.md](READING_TABLES.md)。搜索聚焦时说明文字会收起且列表压到 14% 屏高（给 IME 让位）；360dp + 1.3、411dp + 1.5 已验 Done 完整，但超宽 / 横屏 picker 未逐项复验。

- **container transform 的边界**：已用 `MorphContainer` 实现 clip-rect + 圆角 morph，但不是 Compose 的完整共享元素（无 elevation 动画 / 跨 Activity / 手势中断）；快速点返回时 `transforming` 锁会忽略（和之前一致）。改布局后要真机看首帧、关闭落点、行位置变化。
- **完整 TalkBack / 大字模式审计**：本轮给 FAB / 返回 / 月份 / 图标按钮补了主要 contentDescription 与 48dp 触达，但手写 dialog / sheet / picker 的焦点顺序与语义仍不完整；未做逐页 TalkBack。
- **宽屏 / 右栏**：分支保留；3.89 真机补测了 2640×1216 横屏搜索页（nav rail、条件保留），但平板 `inPane=true` 页面 / 逐页截图未复验；nav rail 与 `inPane` 的 28dp 卡在新 token 下要再看。
- **CJK 字体（3.90）**：Noto Sans SC 仍是「GB2312 level-1 + 30 个现代常用字」，不是全量汉字；更多生僻字 / emoji 按 Android 规则逐字回退系统字体（不崩，但字形可能不一致）。当前账本 941 字已全包；换一本含大量新字的账本后先导出文本跑覆盖审计，再决定是否补 `MODERN_EXTRA`（`--full` 会每 weight +~1MB，未采用）。API 26–28 没有多 family fallback，只能用主 CJK（日语界面中的简体字 / 中文界面中的日文汉字会走系统字体）；真机 Android 16 已走双 fallback。Mincho 子集只有 5 字，只用于 About 品牌署名；不要复用到别处。`check_fonts.py` 只检查文案表 / 源码，不读用户账本；桌面小组件 RemoteViews 仍用系统 sans-serif。拉丁前缀与 Mincho 的视觉字重：拉丁 700 / Mincho 500（与全站中日文 500 一致；若以后要更重，可改子集 wght 重生成，但需重新目检）。
- **日语 / 拉丁语**：四语表齐；3.90 真机截图覆盖英文 / 中文 / 日文 About；拉丁语页面仍未逐页复验，长文案（拉丁语尤其）可能换行 / 截断，发版前可跑一次。
- **自定义科目 / 子分类独立图标**：仍按 `legacyKey`（子分类继承父级）；需要 schema 字段 + 图标选择 UI。
- **报表 / 搜索口径**：Reports / Vouchers 读同一套全局 `dimFilters`（banner 可见条件），但页内没有筛选编辑入口（需回 Home 搜索按钮 / chip 进搜索页）；日期 range 跨月时 Home 只展示起始月，其它月需在搜索页查看或换月。
- **WebDAV**：无字段级合并、无覆盖副本；整包同步；密码明文 prefs。
- **图表 reveal**：`DonutView` / `TrendView` 已有 `reveal`（0..1），Stats 用 spatial 驱动并 clamp；改图表时保持 `reveal` 在 0..1（spatial 会过冲，画弧 / 柱前必须 clamp）。
- **统计区间文案**：Stats hero / 趋势用 ISO 日期区间（`2026-12-01 – 2026-12-31`），尚未本地化成「12月1日 – 12月31日」；改时用现有 `L.shortDate` / `L.dayLabel`，别新增裸格式。
- **Backups 快照计数**已补单数 key（`backup_count_one`）；其他动态计数如出现 “1 items” 同理补单数 key。
- **`verify_transfer.ps1`**：仍未整跑；转账纯逻辑 + 手工路径已验证，脚本两处旧失效已修。
- **多腿 CSV 边界**：Sprouts 的 transfer 只有单行（一个转出 / 一个转入），所以**无损益腿的 3+ 腿纯资产调拨**（如货基申购由两个账户出钱）导出时会丢腿；有损益腿的多腿（工资 / 拆分类 / 赎回带收益 / 换汇带损益）可以按现有 `rowsOf`（subject=第一损益腿，其余腿=account 行）导出回导。后续可在导出前对此类凭证给出提示或扩展格式。
- **多腿维度粒度**：项目 / 商户是整张凭证级，统一挂到所有损益腿，未做逐腿维度 / 逐腿标签；逐腿同一账户可重复，不自动合并。
- **Stats 新图边界**：Sankey / Chord 只收纯支出凭证 → FX 损失（含借资产腿）不在其中，合计可能小于 hero；Heatmap / Radial 含 FX 费用腿但不含转账 / 收入。新图是纯展示，无点击下钻 / tooltip；Heatmap 只列 top 4 分类 + Other，Radial 只按星期；宽屏 / 平板未专门截图，日语 / 拉丁语长文案未逐页复验。
- 其他限制见 README「已知限制」。
