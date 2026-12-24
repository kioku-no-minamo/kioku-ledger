# 更新日志

版本号规则：`versionName` 采用 `MAJOR.MINOR`，每次发布 `versionCode` +1。

## [未发布] — schema 18 · 信用卡模型 · 返回键 · 西班牙语 · AI 账单导入 · 许可/文档整理

- **模型**：`groupKey=credit` 表示信用卡工具，不再表示静态资产 / 负债。该组叶子账户统一按信用方向记账（`type=LIABILITY`，正数欠款、负数溢缴）；`Account.statementType(balance)` 逐账户派生报表性质：欠款进负债，溢缴款进资产，零余额金额为 0。`ledgerType` / `balanceSign` 固定，不随余额穿过零点翻转。
- **分录**：`Ledger.expense` / `income` / `refund` / `fee`（含 FX）加入账户方向；单腿刷卡消费、退款、手续费、周期记账与外部导入按 `ledgerType` 生成账户腿；`Vouchers` 旧 CSV 导出 / 回导先将 postings 换成经济方向再序列化，修复信用方向账户刷卡行变成正数 Expense、转入信用卡被当成没有转入腿的问题。原有资产 / 负债普通账户的调用结果不变。
- **列报**：`Ledger.statementTotals` / `netAssets` / `typeTotal` 按余额派生性质汇总；Reports 的账户分组与金额把溢缴信用卡列入 Assets、欠款信用卡列入 Liabilities；按币种汇总按账户净贡献符号计算；SelfTest / 拆分编辑器标签同步使用派生性质。
- **账户页**：新增虚拟的 Credit cards 组，整组信用卡始终放在一起，不随余额正负换区；行副标题根据余额显示 `Credit card · Asset`（溢缴）或 `Credit card · Liability`（欠款），金额显示正数欠款 / 溢缴额。普通资产、信用卡、其他负债分块；新增账户的 Add 菜单直接提供 Credit card（`LIABILITY + credit`）。
- **期初余额输入**：`AmountPad.applyKey` 在允许负数的期初余额面板按 `=` 时保留负号（普通金额面板仍按正数处理）；溢缴款可直接输入负数并保存，不再被等号归一成欠款。模拟器实测欠款显示 `Credit card · Liability`、溢缴显示 `Credit card · Asset`。
- **WebDAV 首次同步 / 地址栏**：`WebDav.fetch` 将 GET 的 404 / 409 都视为远端文件不存在（坚果云等在父目录未建时 GET 返回 409），随后 PUT 的 409 走 MKCOL 逐级建目录并重试。`DavEndpoint.normalize` 接受目录地址并自动补默认文件 `kioku-ledger.json`，支持省略 `https://`；`SyncEngine` 不再把无效 / 旧 schema / 别的账本的远端内容当 0 条变化覆盖，而是中止同步。WebDAV 地址框改用 URI 输入类型 + 关闭联想 / 个性化学习 / 自动填充，真机 Gboard 不再出现电话号码候选；密码字段在单行设置后恢复 `PasswordTransformationMethod` 掩码。
- **Android 返回键**：API 33+ 的系统返回 / 手势改由 `OnBackInvokedDispatcher` 接入统一 `handleBack()`，不再被系统默认 finish 绕过（旧代码只覆盖已废弃的 `onBackPressed()`，Android 17 上各页一按返回就退 App）。新增纯逻辑 `BackPolicy`：底部面板→过渡动画→编辑页→右栏→首页选中→二级页来路→退出。编辑页内置键盘先收起、再按才关闭表单；从单腿进入拆分后返回会撤销回进入前的单腿草稿（即使拆分当前不平衡），直接打开的复杂多腿凭证才关闭；嵌套 `AmountPad` 在 `MdDialog` 中先收面板，`BottomSheet` 退场中也持续消费返回，连按不穿透；二级页来路缺失时安全回 Home。
- **西班牙语 / 五语界面**：新增 `LEspanol.kt`（当前 629 个 es key，五表最终各 682 key）与 `ES_ACCOUNTS`；`LocaleRules.resolveLanguage` 支持跟随系统 zh / ja / es（否则 en），语言菜单加入 Español，Settings 显示当前语言。月份 / 短月 / 短日期 / 星期与 `DatePicker` 一周起点、星期表头按界面语言本地化；`moneyLocale` 使用 `es-ES`（1.070,79 ¥）。`values-es/strings.xml` 提供小组件 / launcher 文案；`RecurringPage` 的西语周期摘要用独立语序分支。拉丁语仍是应用内彩蛋。App 内**历史 Changelog 的 es / la 回落英文**（新增 `Changelog.kt` 条目仍只写 zh/en/ja）。
- **实验性离线 AI 账单导入**：新增 `AiImport.kt` 与 `AiImportPage.kt`（见 [docs/AI_IMPORT.md](docs/AI_IMPORT.md)）。App 不内置 / 不调用 AI：Import 页「AI 账单导入 · 实验性」可勾选六类本地上下文复制中文 Prompt；外部模型输出可由 `ACTION_SEND` text/plain 分享 / 剪贴板 / SAF `.json` / `.txt` 文件进入，统一走同一套严格 JSON 信封解析（`schema_version:1`、手写 RFC8259 parser + 代码围栏 / 前后说明 / BOM 宽松定位）。逐条校验 `type / amount / date / category / account / from_account / to_account`，`amount` 用 `BigDecimal` 精确匹配本位币精度；`time / discount / not_in_budget / project / merchant / tags / note` 非法或未匹配只进 `ignored` 不拒行；v1 仅本位币、不自动新建实体。草稿预览分「可导入（默认勾选，可逐条微调）」与「待手动补全（禁用批量勾选，显示准确原因，可去手动填写并预填合法字段）」，含 `expected_total` 非阻断对账警告与 `(date,type,amount,account/from)` 疑似重复角标。确认后自动备份、单事务逐条 `Ledger` 构造 + `validate` 入库（折扣 / Not in budget / 时间 / tags / 信用卡方向均保留），失败回滚；`singleTop` + `onNewIntent` 处理 App 已打开时的分享。53 条 `ai_*` 五语文案（含 ja / es / la）。
- **文档 / 许可元数据整理**：根 README 改为简洁英文主文档，新增 `README.zh.md` / `README.ja.md` / `README.es.md` / `README.la.md`（结构对齐 kioku-hotspot 的英文主 + 四语镜像，不再把整本 CHANGELOG 塞进 README）。新增 `docs/README.md` 索引、`docs/BUILDING.md`、`docs/DATA_AND_PRIVACY.md`；重写当前 `docs/HANDOFF.md` 与根 `HANDOFF.md`，旧 97 KB 详细交接归档到 `docs/archive/HANDOFF-v3.95.md`。修正过时网络说明（用户主动拉取汇率也会联网，不只 WebDAV）、credit 分组会计语义、小组件语言、`posting_tags` 与测试 / 源文件数字。第三方许可目录 `licenses/` → **`legal/`**，删除与 `legal/Apache-2.0.txt` 重复的根 `Roboto-LICENSE.txt`，避免 GitHub 把 Apache-2.0 识别成仓库级第二许可证；同步 `THIRD_PARTY_NOTICES.md`、App raw notices、`check_m3e.py` 与字体 / 图标脚本。新增 `legal/CC-BY-SA-4.0.txt` 并把 Kanjidic2 / pinyin-data / jieba 读音表归属写入 `THIRD_PARTY_NOTICES.md` 与 App 内 Licenses。
- **迁移（schema 17→18）**：不改表结构。`Db.onUpgrade` 查找 `group_key=credit`、`is_group=0` 且旧 `type=ASSET` 的账户，逐账户把其 postings 的 `amount_minor` / `orig_minor` 取反、`type` 改为 `LIABILITY`，刷新所属 entries 的 `updated_at`（供同步）；已经是 `LIABILITY` 的信用账户历史保持不动。把资产型账户从账户页加入 Credit card 组时执行同类转换。旧版 JSON 备份 / WebDAV 快照（schema `<18`）与旧同步端直接拒绝；Kioku 无损包在读取 / 校验前拒绝旧 schema，并对有效信用卡账户统一按信用方向校验、导入时规范化 type，不做旧格式兼容。
- **验证**：`tools/test_ledger.ps1` **555 passed**（信用卡模型 26 + WebDAV 6 + 返回优先级 9 + locale 解析 2 + AI 导入 22）；`tools/table_parser_test.ps1` **98 passed** + 真实样本 SKIP；`shared/tools/test_design.ps1` **29 passed**；`check_i18n.py` 五表各 **682** key / used 606、占位符一致；`check_fonts.py` 五语主表 + fallback + Mincho 通过；`check_m3e.py` 0/0；Android `build.ps1` 成功（**86 源文件 / 375 类**，`KiokuLedger-3.95.apk` 11,858,262 bytes / SHA-256 `729C139B…444DB7`）。Android 17 模拟器实测 AI 导入：Prompt 上下文默认三项 / 可勾选项目 / 标签 / 商户并复制；说明文字 + ```` ```json ```` 围栏信封可提取；5 条混合信封 3 条合法、2 条被拒（缺 date / account；expense 用 income 科 Salary），拒绝行保留合法字段并可预填 New record（金额 ¥12 / Food / Cash / 备注 / Today），补齐保存后从草稿移除并更新合计；合法行可微调并更新合计；`expected_total` 不等显示非阻断横幅；再次分享同信封命中疑似重复角标；确认导入后单事务写入并回到 Home（支出 ¥43.50 / 收入 ¥120.00 / 结余 ¥76.50），折扣、时间、Not in budget 等字段保留；`.json/.txt` 文件入口与剪贴板 / 分享失败提示均通过；切西班牙语后实验区块五语文案正常。真机 PLZ110（Android 16）部署最终候选并保持原有余额基线；原返回链 / WebDAV / 信用卡验证不回归。**未发新 tag（main 在 v3.95 之后继续开发）；已对齐三端 main 并部署候选构建到真机。**

## [3.95] — 2026-12-22 · versionCode 109 · schema 17（未变）

### 重构：设计内核抽到 `kioku-design` submodule（无界面改动）

- **共享仓库**：[kioku-no-minamo/kioku-design](https://github.com/kioku-no-minamo/kioku-design)（`v0.1.0`），以 **git submodule** 挂在 `shared/`；纯 Kotlin、无 Android import、无 Gradle / 无新依赖。
- **共享内容**：`Type.kt`（`TypeRole`）、`Tokens.kt`（`Space` / `Size` / `Elev` / `Shape` / `StateLayer`）、`Appearance.kt`（`ColorMode` / 7 套 `ThemePreset` / `AppearanceRules` / `AmoledColors`）、`Colors.kt`（`Colors` 角色、纯 ARGB/HSV/线性光混色/合成色阶、`ThemeResolver.resolve`）、`Spring.kt`（`M3ESpring` / `SpringSpec` / `SpringCurve` / `SpringCurves`）。
- **Android 侧只留薄适配**：`Palette.kt` 保留 `AppTheme.dynamicRamps(ctx)`（API 31+ 读 system_accent*/system_neutral* 交共享 `Ramps`）、旧的 `AppTheme.of(...)` 签名与账本专属 `categoryColor*`；`MotionSpec` / `SpringValue` / 页面组件不动。`android.graphics.Color` 依赖从共享颜色数学中移除，改为纯 bit/HSV 实现。
- **风格文档随库走**：`M3E_NOTES.md`、`COPY_STYLE.md` 移到 `shared/docs/`（单一来源）；`README` / `HANDOFF` / `check_m3e.py` 指向该路径。`shared/README.md` 说明共享边界与 submodule 接入方式。
- **构建 / 测试**：`build.ps1` / `build.sh` 自动编译 `shared/src/**/*.kt`；`test_ledger.ps1` 加共享 5 源（ledger 测试仍 490）；共享仓库独立 `tools/test_design.ps1` → 29 passed（色彩数学 / 色阶 / ThemeResolver / 外观规则 / M3E 弹簧）。
- **UI 不变的证据**：抽出前与抽出后（同一默认状态：Dynamic / Follow system / Kioku / AMOLED off / English / 深色）的 Home、Appearance 以及 Sakura 预设页面，裁剪状态栏后的 App 内容区逐像素 diff 均为 **0**；schema 17 与设备数据 919 / 1838 不变。

## [3.94] — 2026-12-22 · versionCode 108 · schema 17（未变）

### 外观设置：Theme 预设 / Dynamic Color / Color Mode / AMOLED Dark Mode

- **新二级页**：`设置 → 偏好 → 外观`（`AppearancePage`，页面 id 13）。顶部是当前外观预览（名称 + 当前生效色片）。
- **Theme（7 套预设）**：Kioku（默认）/ Sakura / Matcha / Ocean / Amber / Lavender / Graphite。预设只换 seed（色相与彩度），Material 角色结构、色阶明度映射与版式完全不变；一套 2 列色片卡片，选中态用 `secondaryContainer` + 勾选。
- **Dynamic Color**：Android 12（API 31）及以上且系统提供 system accent / neutral 色阶时默认开启，使用系统 Material You 配色；关闭或设备不支持时退回所选 Theme 预设。点选任一预设会自动关闭 Dynamic Color（立即可见），之后可随时重新打开。Android 11 及以下该行走禁用态并说明不支持，只使用预设。
- **Color Mode**：`跟随系统`（默认）/ `浅色` / `深色`。`跟随系统` 读系统 night 配置；`浅色` / `深色` 强制覆盖，影响整个 App 的 `Colors`、系统栏图标与桌面小组件。系统深/浅色变化仍由 Activity 重建处理，不会回退用户强制值。
- **AMOLED Dark Mode**：默认关闭；仅在生效的深色模式下把 `surface` / `surfaceContainerLowest` 设为 `#000000`，`Low / Container / High / Highest` 压到 `#080808 / #0D0D0D / #151515 / #1D1D1D`，保留卡片层级；浅色模式下不生效。
- **持久化与边界**：外观偏好只写入本机 `SharedPreferences("kioku-ledger")`：`theme_preset` / `dynamic_color` / `color_mode` / `amoled_dark`；不进入账本、同步 JSON、Kioku CSV 包或备份。无 schema 变更（仍 17）。切换后 `recreate()` 并回到外观页（`reopenAfterRecreate`），不丢当前设置入口。新增 `ui_theme`（palette）/ `ui_theme_fill` 图标（Material Symbols Rounded，Apache-2.0），`tools/fetch_material_icons.py` 映射同步。
- **验证**：真机（Android 16 / API 36，English、深色、density 476、font 0.9）检查 7 套预设色片与选中态（实测 Sakura 切换 → Dynamic Color 自动关 → 重开 → Light / Dark / Follow system → AMOLED → 恢复默认 → force-stop 重启持久化）；页面在 1216×2640 下无截断；schema 17、账本数据不变。见 README 3.94 验证。

## [3.93] — 2026-12-22 · versionCode 107 · schema 17（未变）

### 改名 Kioku Ledger（原 Minamo Ledger）

- **对外显示**：App 名、Launcher、About、小组件、四语界面与导出文件统一为 **Kioku Ledger**；`Kioku Ledger · kioku-no-minamo · 記憶の水面` 保留作者署名。
- **内部标识全部改为 Kioku**：`KiokuBundle` / `KiokuImport` / `KiokuEntryPlan` / `KiokuImportPlan` / `KiokuAction` / `KiokuApplyResult`、`Kioku CSV 包`（`format=kioku-ledger-csv`）、`readKiokuCsv`、`kioku_mincho` / `brand_kioku_mark`、`Theme.KiokuLedger`、`KiokuLedgerSelfTest` / `KiokuLedgerWidget` / `KiokuLedgerMigration`、`exportKind=kioku`、`import_source_kioku` / `imp_kioku_*` 等 key。
- **数据与工具链**：默认库 `kioku-ledger.db`，多账本 `kioku-ledger-<id>.db`，`SharedPreferences("kioku-ledger")`，同步包 `app=kioku-ledger`，WebDAV 示例 `kioku-ledger.json`，User-Agent `KiokuLedger/…`，导出 `KiokuLedger_*.zip` / `.csv`，APK `KiokuLedger-3.93.apk`，工具链 `C:\ProgramData\kioku-ledger-toolchain` 与环境变量 `KIOKU_TOOLCHAIN`。
- **保留**：包名 `com.kiokunominamo.ledger`、图标视觉（仅资源改名 `brand_kioku_mark`；Minamo Drop / 水纹 motif 仍在）、作者 `kioku-no-minamo`、域名 `kiokunominamo.com`、GitHub 仓库 URL `kioku-no-minamo/minamo-ledger`。`README` 当前文档用新名；历史 Changelog 与旧版本验证记录保留旧名。
- **不向前兼容**：旧 `minamo-ledger-csv` 包、旧 `minamo-ledger.db` / `minamo-ledger-<id>.db` / prefs 名不会被自动识别；未做迁移代码。当前设备的库、books.json、prefs 已按新命名迁移，919 entries / 1838 postings 完整保留；导入去重引用为空（`import_refs` / `import_batches` 0）。
- **验证**：schema 17 未改；真机升级到 3.93 后 Home baseline、账本、备份、语言 / 字体 / 密度等设置保持；见 README 的 3.93 验证记录。

> **发布后维护（2026-12-22，无新 APK）**：三个远端仓库路径统一改为 `kioku-ledger`——GitHub `kioku-no-minamo/kioku-ledger`、Aliyun `/home/git/repositories/kioku-ledger.git`、Termux `~/workspace/kioku-ledger`（Termux 的 `origin` / `backup` 与 backup bare 仓库同步改名）。本地三个 remote、README / HANDOFF / `SettingsView.GITHUB_URL` 与 notices 全部指向新路径；GitHub 旧 URL 自动跳转，Aliyun / Termux 旧路径不再存在。v3.93 APK 的 About 链接原本已写成新 GitHub 地址，**无需重装**；版本、schema 与设备数据未变。

## [3.92] — 2026-12-21 · versionCode 106 · schema 17

### 导入 / 导出体系 + 稳定 UID

- **Minamo 无损 CSV 包（.zip）**：`设置 → Export CSV` 新增。包内为 `manifest.csv`（format / format_version=1 / schema=17 / app_version / exported_at / base_currency / book_name）+ `files.csv`（行数、SHA-256）+ 13 张 UTF-8 RFC4180 CSV：`accounts` / `entries` / `postings` / `tags` / `entry_tags` / `posting_tags` / `projects` / `merchants` / `budgets` / `recurring_rules` / `rates` / `rate_history` / `settings`。包含归档 / 隐藏账户、隐藏与冲销凭证、退款 / 手续费 / 冲销链接、标签、预算、周期规则、汇率历史与旧预算；不含 WebDAV 凭据、语言、主题、多账本等设备偏好。读取时校验版本、行数、SHA-256、UID、外键与按账户 `balanceSign` 的复式平衡。
- **回导合并 / 恢复**：按稳定 UID 合并——同 UID 同内容 SAME；包侧 `updatedAt` 较新才 UPDATE；本地较新 KEEP_LOCAL；只有空账本（无凭证）会清种子数据后完整恢复；本位币不一致直接拦截。预览按整张凭证列出 ADD / UPDATE / SAME / KEEP_LOCAL，ADD / UPDATE 可取消整笔；多腿 / 拆分类结构保持原样，复杂编辑请导入后在凭证编辑器修改。
- **Sprouts 兼容纯 CSV**：`设置 → Export CSV → Sprouts-compatible CSV`。UTF-16LE + BOM、Tab、CRLF，固定 19 列；不再输出 `Entry ID` / `Base amount` / `Base currency`。保留原币、汇率、折扣行、退款与转账；旧 3.91 hybrid CSV 导入与 JSON 备份路径保持可用。
- **统一导入页**（`设置 → Import CSV`，页面 id 12）：
  - 四来源：Minamo CSV 包、Sprouts CSV、支付宝交易明细 CSV（GB18030）、微信支付账单 XLSX（当前样本无加密；Excel 日期序列转 `yyyy-MM-dd HH:mm:ss`）。
  - **预览**：分页 25 行、跨页勾选、全选筛选结果 / 清空、全部 / 纳入 / 跳过 / 已导入 / 待处理筛选；点按单笔编辑全部字段（日期、时间、类型、金额、账户、转入账户、分类、商户、项目、标签、备注、是否纳入）；批量改账户 / 分类（仅支出）/ 商户 / 项目、加 / 移除 / 清空标签、纳入 / 跳过、清空维度；撤销与全部重置。
  - **账户映射**：每个来源账户可映射到已有账户或新建；新账户可编辑名称 / 类型 / 分组 / 币种 / 显式汇率。微信 / 支付宝默认 CNY，改外币时要求显式汇率，不按 1:1；`零钱` 与 `微信零钱` 合并映射。
  - **策略**：微信提现 / 充值生成转账候选，默认关闭，预览里显式开启「把内部转账一起导入」后才纳入（两侧账户都需映射）；退款默认配对原交易（本批或旧账本已有，找不到则待处理跳过）；支付宝不计收支 / 关闭 / 待付款默认跳过；`&` 组合支付按主账户并提示；Sprouts 折扣折入同日同商户支出、正数 Expense 作为退款；逐笔保存原币 / 汇率快照；缺汇率、跨币种不兼容、账户缺失、金额无效等就地提示并按待处理跳过，不猜汇率。Sprouts 旧支出 / 收入 / 转账按指纹识别为已导入；新导入也写 `import_refs`，同文件再导自动去重。
  - 导入前自动生成 `backup-import-*.json`；提交在单事务内逐行校验，仅写纳入、非重复、无阻断警告的行；新建账户 / 科目 / 商户 / 项目 / 标签、支出 / 收入 / 转账 / 跨币种转账 / 退款都在同一事务；结果对话框显示各类数量、重复跳过、错误数与新建维度数。
- **schema 17**：accounts / entries / postings / projects / merchants / tags / budgets / recurring_rules / rate_history 增加 `uid TEXT NOT NULL DEFAULT ''`（32 位小写 hex；迁移从旧数据 `randomblob(16)` 回填，唯一索引 + AFTER INSERT 触发器补空）；新增 `import_refs(source, external_id, entry_uid, file_hash, imported_at)` 与 `import_batches(...)`。旧 JSON 备份 / 恢复暂不携带 UID。
- **真机实测**：schema 迁移成功；Minamo 导出 919 entries / 1838 postings 等，回导 919 unchanged；空账本恢复逐表一致；Sprouts 882 duplicate / 143 imported（含 18 转账、18 退款）/ 4 条跨币种转账不猜并归待处理；微信 723 imported（485 支出 / 221 收入 / 17 退款）、226 中性跳过；支付宝 277 imported（197 / 71 / 9 退款）、11 跳过、45 待处理。临时书与测试数据已清理，默认账本保持 919 / 1838。

## [3.91] — 2026-12-20 · versionCode 105 · schema 16（未变）

### Stats：时间范围联动 + 所有视图点击下钻

- **时间范围（Stats 页）**：
  - 口径选择从「月 / 周 / 年」扩为 **月 / 周 / 年 / Range**；四种口径共用一条范围栏
    `‹ [Dec 2026 / 2026-12-14 – 2026-12-20] ›` + 搜索筛选入口，替代只在月模式出现的 monthSwitcher。
    点范围栏中间随时弹出 `MiniDatePicker` 起止日期选择（同 Search 页交互，结束早于开始用
    positiveGuard 拦下）；取消不改口径。
  - 周 / 年现在可以真正浏览：左右箭头按周 ±7 天 / 按年 ±1 年；自定义范围按自身跨度平移；
    月箭头仍改 `act.month`（并清掉旧的单日 `day` 筛选）。周 / 年 / 自定义用绝对
    `statsFrom` / `statsTo`（MainActivity 新字段）；从月切周以「当前月→今天，其它月→该月 1 日」
    所在周为锚点，切年取 `month.year`。
  - **趋势图改为跟随所选范围自适应分桶**（不再固定近 6 月 / 8 周 / 5 年）：≤14 天按日、
    ≤62 天每 7 天、≤400 天按自然月、更长按自然年；柱子合计 = hero 总额；标题变为
    Daily / Weekly / Monthly / Yearly spending；超长范围稀疏显示标签但整列仍可点。
    同时修掉旧月趋势用 `store.expenseOf(m)`、忽略 dimFilters 的问题。
  - 空态英文从 “No expenses this month” 改为 “No expenses in this range”（zh/ja/la 已通用）；
    日均天数按周 7 / 年已过天数 / 自定义实际天数。
- **所有 Stats 视图点击下钻**（同一口径：当前范围 + 当前 dimFilters + 仅支出）：
  - **Hero**：整卡可点（ripple + 提示）→ 当前范围全部支出凭证；
  - **Donut**：切片、中心（最大分类）、图例单元格、分类明细行（加 chevron）→ 该 legacyKey 分类；
  - **趋势**：整列柱 → 该柱自己的日期区间；
  - **Sankey**：节点条 / 标签、丝带；**Chord**：圆环弧（账户 / 分类）、丝带 + 底部两栏图例；
    `ChartNode.accountIds` 记录真实账户 / 科目 id，Other 聚合项展开为全部被合并 id；
    丝带下钻用 `StatsCharts.expenseFlows(listOf(e))` 的精确配对（拆分类 / 多来源只出现在实际配到的流）；
  - **Heatmap**：格子（分类 × 星期）、行标签（分类全部星期）、星期表头（全部有支出的分类）；
    `HeatRow.accountIds` 让 `Other +N` 行展开底层科目；
  - **Radial Bar**：星期环（按离手指最近的一环命中，避免 5dp gap 被 10dp 容错抢到外圈）、星期图例单元格；
  - 点击空白处：四张「更多视角」卡片仍放大图表（现有 BottomSheet）；图内元素点击优先于放大；
    放大面板里图形元素同样可点，命中即收起 BottomSheet 并跳下钻页；页面/卡片 hint 已更新。
  - 新纯逻辑 `StatsDrill.kt`：`StatsDrillMatch`（all / categoryKey / expenseAccounts / weekday /
    flow / dateRange / distinct）把「点哪个图元」映射到凭证 id；+14 项 JVM 断言。
- **下钻凭证列表（新页面 id 11，`StatsDrillPage`）**：
  - `StatsDrill(title, detail, entryIds)` 存 Activity；列表复用 `VouchersPage` 的日期分组、
    金额 / 科目 / 备注 / 长按删除，新增可选参数 `entries / header / bannerText / onOpen`；
    banner 写明 `范围 · Expenses only · 额外条件（Category / Tue / Account → Category）· 当前筛选`。
  - 点行 → `RightPane.openEditorEntry(id, row, returnPage=11)`；编辑关闭 / 保存 / 删除后回下钻页
    （`editorReturnPage=11`）；下钻页返回键 → pageOrigin = Stats；Stats 的周期、自定义范围、
    图表 tab 与筛选保留（Activity 字段）。`showPage` 的 pageOrigin 排除 page==3 仍生效。
  - 空结果不下钻（toast no_match）；下钻 id 是点击瞬间按图表同一批 `expEntries` 算好的，
    因此列表不会混入其它月份 / 收入 / 转账。
- **无 schema / 数据变更**；i18n 新增 12 个 key 并改 `stats_tap_enlarge` / `stats_no_data` 文案
  （476→488 keys，used 420）。`check_fonts.py` 继续通过。

### 验证（真机 ColorOS / Android 16，1216×2640，English，深色，Baidu IME）

- 时间范围：Month 范围栏 Dec 2026 → ‹ → Nov 2026（date range Nov 1–30）；Week → Dec 14–20（空态）
  → ‹‹ → Nov 30–Dec 6（hero 恢复数据）；Range tab → 开始 Dec 1 → 结束 Dec 6 → 自定义
  `2026-12-01 – 2026-12-06`，Range 选中、hero / 分类 / 趋势同步；Year → 2026-01-01 – 2026-12-31，
  trend 标题 Monthly spending；Week 下 trend 标题 Daily spending（7 根柱）；
  空态文案 “No expenses in this range”。
- 下钻实测：**Hero** → Expenses 38 entries / banner `2026-12-01 – 2026-12-31 · Expenses only`；
  **分类行 Food** → 26 entries / `… · Category`；**趋势柱 12/1** → 8 entries / `2026-12-01 – 2026-12-01`；
  **Donut 切片 Other** → 10 entries / `… · Category`；
  **Chord 面板内丝带** → `ICBC Visa Dollars → Other` 44 entries / `… · Account → Category`
  （从卡片中心空白点击先验证进放大面板，再从面板丝带下钻）；
  **Sankey 丝带** → `ICBC → Other` 44 entries；**Heatmap Leisure × Tue** → 2 entries / `… · Tue`；
  **Radial 第二圈（Tue）** → 8 entries（修前误中 Mon）；`Radial 星期图例` / `Sankey 节点` /
  `Chord 弧` / `Donut 图例` 回调已接线（未逐项点测）。
- 下钻页行点击 → Edit record → 返回回下钻页 → 返回回 Stats；Chord 放大后丝带下钻回 Stats 时
  周期（Week）、范围（Nov 30–Dec 6）、图表 tab（Chord）都保留；Stats 筛选图标进入 SearchPage
  添加 Account Cash 后返回仍回 Stats，范围保留、无匹配显示新空态；清除后恢复。
- SelfTest 22 项 PASS（schema 16，visible 919/919，failures=0）；DB 919 entries / 1838 postings；
  Home baseline ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month；恢复 476 / 0.9 / 竖屏 / English /
  深色 / Home / Baidu IME。**473 passed**（459+14）；i18n **488 / 420**；`check_m3e.py` **0/0**；
  `check_fonts.py` 通过；**69 源文件 / 257 类**；
  `MinamoLedger-3.91.apk`（**11,312 KB / 11,583,685 bytes**；SHA-256 `9C2104…D2ACF`）。
  `verify_smoke.ps1` 仍按用户要求暂停未运行。

## [3.90] — 2026-12-20 · versionCode 104 · schema 16（未变）

### About 品牌署名「記憶の水面」改用明朝体 + CJK 字体体检

- **About「記憶の水面」→ Noto Serif JP Medium 子集（Minamo Mincho）**：
  - 新增 `res/font/minamo_mincho.ttf`（**4,228 bytes**），只含 `記 / 憶 / の / 水 / 面` 五个字形；
    由 Noto Serif JP 可变字体按 `wght=500`（Medium）实例化后子集并改名 Minamo Mincho
    （`tools/subset_minamo_mincho.py`，从 `AppInfo.BRAND_JP` 读字符表）。
  - `SettingsView` 的 About 署名仍是一行 `kioku-no-minamo · 記憶の水面`，只对 `記憶の水面`
    这一段加 `TypefaceOnlySpan`（`Ui.kt` 的 `styledSubstring` + `Font.mincho`）；拉丁前缀仍走 Roboto；
    拉丁语界面 `kioku-no-minamo · facies memoriae` 不变。字号 / 颜色 / 行高 / 位置保持
    （中文 / 英文 / 日文 About 署名的截图裁剪像素完全一致）。
  - **根因**：中文 / 英文界面原本用 Noto Sans SC 子集，它没有「記 / 憶」这两个繁体字 →
    这两个字掉到 ROM 系统字体，而「の水面」来自 SC，整段变成多套字形混排（日文界面虽然
    5 字齐全，也仍是黑体）。专用子集后这 5 字完全不走 fallback。
- **CJK 字体链体检（发现并修复其它问题）**：
  - `Font.of`（API 29+）从「Roboto → 单一 CJK」升级为 **Roboto → 主 CJK → 另一套已打包 CJK**：
    日语界面 `JP → SC`，中 / 英 / 拉丁界面 `SC → JP`。此前日语界面显示简体中文店名 / 备注
    （当前账本 941 个 CJK 字中 228 个）、中文界面显示日文汉字（17 个）会掉到 ROM 字体；
    现在先由另一套打包字体接住（API 26–28 平台无多家族 fallback API，仍只能用主 CJK）。
  - Noto Sans SC 子集从 GB2312 level-1（3,755 字）补 **30 个现代常用字**（`subset_cjk_font.py`
    的 `MODERN_EXTRA`，来自当前账本真实备注与 Changelog）：ー呱哔啰喱嗨嗲怡杞枸栀榻橘淇睿笠茉莓蛳豚遛饨馄馍馨鮐鮨鲲鳕阈。
    此前当前账本有 **29 个 CJK 字**（咖喱、嗨、哔哩哔哩、馄饨、螺蛳粉、栀栀、鳕、馍 等）不在 SC 子集，
    会逐字回退系统字体；补完后 941 字全部在 SC 内，SC 两个 weight 各只增加约 10 KB
    （regular 1,206,028→1,216,364 bytes；medium 1,205,432→1,215,760 bytes）。
  - 新增 **`tools/check_fonts.py`**：四语 L 表按主字体检查（排除 About 品牌语）、Changelog /
    硬编码字符串按 SC∪JP fallback 链检查、验证 Mincho 子集只含 5 字且 About 确实走
    `styledSubstring(AppInfo.BRAND_JP, Font.mincho(ctx))`；当前输出：
    `primary zh 514 / en 7 / ja 469 / la 0 missing=0`，`Changelog 1282 / hardcoded 243 missing=0`，
    `Mincho chars=5 size=4228`。
  - `THIRD_PARTY_NOTICES.md` / `res/raw/third_party_notices.txt` / `legal/NotoSerifJP-OFL.txt`
    补齐 Noto Serif JP 署名与 OFL；README / HANDOFF 同步。
- **无 schema / 数据变更**；纯逻辑 / i18n 不变。

### 验证（真机 ColorOS / Android 16，1216×2640，English / 深色 / Baidu IME）

- About（英文、日本語、中文三种界面）截图：`kioku-no-minamo · 記憶の水面` 中 5 个日文字全部为
  Mincho 衬线；三种语言裁剪后的署名区域 SHA-256 完全一致（`13223A6B…`）；浅色模式同样正常
  （`cmd uimode night no` 验证后恢复深色）。Version 3.90 / About 布局 / 位置不变。
- CJK 真实数据抽查：英文界面 Home 的「原切猪排咖喱蛋包饭」、日文界面同一批简体中文备注
  （「咖喱」等）都由打包字体渲染；日文界面 About / Home / 菜单正常；切回英文后 Home baseline
  恢复（Dec 2026 / ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month）。
- Changelog 3.90 在 App 内正常显示；**SelfTest 22 项 PASS**（schema 16，visible 919/919）；
  DB 919 entries / 1838 postings；`check_fonts.py` 通过；**459 passed**；i18n **476 / 411**；
  `check_m3e.py` **0/0**；**67 源文件 / 247 类**；
  `MinamoLedger-3.90.apk`（**11,280 KB / 11,550,917 bytes**；SHA-256 `709365…BF264`）。
  设备恢复 476 / 0.9 / 竖屏 / English / 深色 / Home / Baidu IME；`verify_smoke.ps1` 仍暂停未运行。

## [3.89] — 2026-12-20 · versionCode 103 · schema 16（未变）

### 搜索重构为独立整页 + 多条件 AND，每个条件都是 chip

- **新页面**：新增 `SearchPage.kt`（页面 id 10，`SECONDARY_PAGES`），从 Home 月份条右侧搜索按钮 / 筛选 chip 主体
  `SLIDE_FORWARD` 进入；大标题 `Search`，底部导航仍高亮 Home，系统返回回 Home。旧 931 行的
  `FilterSheet.kt` 底部面板删除；`BottomSheet` 仍服务 AmountPad / MoreSheet，3.88 的滚动手势修复保留。
- **关键字实时搜备注**：顶部输入框（140ms debounce，IME Search 立即生效）搜主备注 / 折扣备注 / 关联退款备注，
  跨全部月份、**含转账与期初**；结果带 2 行高亮片段（`Note ·` / `Discount ·` / `Refund ·`）；退款凭证本身不单列，
  退款备注挂原凭证。`NoteSearch` 的空白分词 AND / 引号短语 / 全角半角与大小写归一规则不变。
- **条件即 chip，全部 AND**：`DimFilter` 扩展（`isAccount` / `isCategory` / `fromDate` / `toDate` /
  `amountMinMinor` / `amountMaxMinor` / `entryKind`），`matchesFilters` 增加对应纯分支，`Store.matches` /
  `filterContext` 按条件存在才计算事实。新 `SearchFacts.kt`（纯逻辑）提供 `entryKind`、`amountMinor`、
  `categoryIds`（损益腿 + top-level 父科目，选父级命中子分类）。条件类型：
  - **Date range**：`MiniDatePicker` 先选开始、再选结束；两端都包含；结束早于开始用 `positiveGuard`
    留在对话框并 toast；同一天显示 `Date · YYYY-MM-DD`；可只删除 / 重选。
  - **Type**：支出 / 收入 / 转账 / 期初；支出 / 收入写回既有 `kind`（Home 顶部 tile 的 `chosenKind` 仍可识别），
    转账 / 期初写 `entryKind`。Home `toggleKind` 会替换掉任意 Type 条件。
  - **Project / Merchant / Account / Category**：复用 `DimensionPickerDialog`（新增 `showNone=false, showAdd=false`
    开关，仍保留搜索框与拼音 / 罗马字 / typo 引擎），选项**含归档 / 隐藏**并标 `· Archived`；
    点 chip 编辑 = 替换该条件，`×` 删除；同类同值不重复添加；账户为资产 / 负债叶子（排除收支 / 权益根）；
    科目为损益叶子并按父级汇总。选择器 hint 恢复通用的 `Search…`。
  - **Tags**：多选 picker（无 None / Add，Done 应用）；一次勾选多个标签生成多个 chip，彼此 AND。
  - **Amount range**：min / max 两个数字输入（本位币，可只填一边；自动交换 min > max；非法留在对话框）；
    匹配 `SearchFacts.amountMinor`（损益取支出腿 / 全部损益腿的绝对额，转账 / 期初取借方正腿），
    chip 显示 `Amount · ¥10.00 – ¥20.00` / `≥` / `≤`。
  - **Keyword**：输入框内容自动成为 `Keyword · “…”` chip；点 keyword chip 聚焦输入框；点 `×` 同步清空输入框。
  - `+ Add condition` 菜单含全部类型；点条件 chip 可编辑，`Clear` 清除全部（含输入框）；chip 行用
    `ChipFlow` 自动换行；`m3InputChip` 的关闭图标补 `contentDescription`。
- **结果区**：跨全部月份 `entriesMatching` 后排除退款 / 手续费自身，按日期新→旧、id 大→小；标题 / 原币或本位币金额 /
  日期 / 账户（转账显示 `From → To`）/ 项目 / 商户 / 标签 / 备注都在行内；最多渲染 80 条，超出显示
  `Showing first 80 of N — add conditions to narrow`；空态 `No entries match these filters`。结果计数用
  `vouchers_count`。结果列表实时随条件 / 关键字刷新。
- **全局条件联动**：条件仍写回 `act.dimFilters`，Home（hero / 预算 / 列表 / 日历）、Stats、Reports、Vouchers
  自动沿用；Home 筛选 chip 主体现在**一律**进搜索页（旧 day / kind 快速筛选也在搜索页里编辑）；Home 日历选日后
  打开搜索页会把当月日号换算成绝对日期 range；返回 Home 时若日期 range 生效，月份跳到 range 起始（或仅有结束）的月份。
  旧 `Day ·` 相对日号在搜索页不再出现；`toggleDay` 会替换日期 range。
- **任意凭证可编辑并回搜索页**：新增 `RightPane.openEditorEntry(entryId, origin)` →
  记录 `act.editorReturnPage = 10`；`openEditor` 在无 `Record` 投影时从 `Entry` 还原草稿
  （金额 / 分类 / 账户 / 日期 / 备注 / 维度 / 标签 / 折扣 / Not in budget / 时刻 / 汇率），
  单腿转账通过 `SplitLedger.simpleDraft` 还原 `draftTransfer / draftFrom / draftTo / amount`，
  多腿 / 期初走 `SplitEditorPage`。`RightPane.closeEditor`、`EditorView.saveEntry`、退款、
  `SplitEditorPage.save`、`MainDialogs.confirmDeleteById` 都按 `editorReturnPage` 回搜索页；
  `showPage` 记录来源时排除 editor(3)，避免搜索页再返回时回到编辑页；`onConfigurationChanged`
  展开编辑时也把底页保持为搜索页。
- **IME 修复**：从带系统键盘的搜索框点结果时，先 `flushSearchNow()`、`hideKeyboard()` 再清焦点，
  并等 320ms 让 IME 真正退场再建编辑页（否则内置金额键盘按压缩后的宿主高度定高，编辑页只剩金额）；
  `MainActivity.resetImeInset()` 在 `showPage` / `openEditor` 立刻复位残留的 host 底部 padding；
  `hideKeyboard` 顺序修正为「先 hide 再 clearFocus」。三个退出点（关闭 / 保存 / 删除）均实测
  回搜索页并保留条件；带键盘开结果走 320ms 延迟后编辑页完整（ScrollView 1216×1455）。
- **无 schema / 数据迁移**；新增 14 个多语 key（`search_hint`, `search_and_hint`, `search_cond_keyword`,
  `search_cond_type`, `search_add_condition`, `search_conditions`, `search_results`, `search_show_limited`,
  `search_date_from/to/invalid`, `search_amount_min/max/hint`）；`filter_title` 改为 `Search`；删除旧 FilterSheet 后
  实际使用 key 411 / 总 476。`noteFilterLabel` 改 `Keyword · “…”`。

### 验证（真机 ColorOS / Android 16，1216×2640，English，深色，Baidu IME）

- 打开搜索页显示 919 entries（退款 / 手续费已排除后的全部可见凭证）；Account 搜索 / 选择 USD 账户 → 8 条；
  再 + Type=Transfer → 5 条；再加 Date 2026-12-01 → 2 条；加 Keyword “VPN” → 0 条（AND 生效）；Clear → 919。
- 关键字 `VPN` → 2 条（AstrillVPN 原币 −$49.89 / −$40.00，高亮片段）；点结果打开编辑页；返回 / 保存 / 删除均回搜索页并保留
  `Keyword · “VPN”` 与结果数。带系统键盘时点结果：320ms 延迟后编辑页完整（ScrollView 1216×1455，含 Category / Account / 金额键盘正常高度）；
  关闭 / 保存 / 删除三种路径均回搜索页。
- 条件逐项：Account 8 / Cash 10 / ICBC 789（编辑 chip 替换）；Category Food 438；Amount ¥10–20 → 191；
  Merchant `Astrill` picker 搜索 → 2；Tags AI → 1（trip 无使用 0；trip+外卖 AND 0；取消一个后 0；改 AI 1）；
  Type Expense 732 / Transfer / Opening 0（真机无期初数据）；Archive project picker 显示 `renox · Archived`；
  Date 2026-12-01 → 2；Home 日 20 → 搜索页 `Date · 2026-12-20` 0 条，回 Home 显示 Date chip 并自动可重进。
- 搜索页条件在 Reports 显示 `Filtered by »Account · Cash«…`；Home 筛选 chip（Keyword / Type / Date）点主体均回到搜索页；
  2640×1216 强制横屏下搜索页重建、Account · Cash chip 与 10 条结果保留；恢复竖屏 / 476 / Home。
- 临时 `ZZTEST` 支出（¥12.34，ICBC，Food）经搜索 → 编辑 → 保存（更新原记录，无重复）→ 删除（生成红字冲销）后清理；
  DB 回到 919 entries / 1838 postings / schema 16；Home baseline ¥1,070.79 / ¥200.02 / −¥870.77 / 41 · this month。
  设备恢复 1216×2640 / density 476 / font_scale 0.9 / 竖屏 / English / 深色 / Home；Baidu IME。
- **459 passed**（+23：SearchFacts 10 项 + 日期 / 账户 / 科目 / 金额 / 类型 filter 13 项）；i18n **476 / 411**；
  `check_m3e.py` **0/0**；**67 源文件 / 246 类**；
  `MinamoLedger-3.89.apk`（11,260 KB / 11,530,365 bytes；SHA-256 `26DC261B…BEBB50C`）。

## [3.88] — 2026-12-20 · versionCode 102 · schema 16（未变）

### 修复：Search & filter 列表内向下滑动会收起面板

- **现象**：在已滚动的备注结果 / 维度列表里向下滑动（想滚回顶部），整个 BottomSheet 会被拖动并收起，而不是滚动列表。
- **根因**：`BottomSheet.DragHolder.onInterceptTouchEvent` 只要检测到向下超过 touchSlop 就拦截，完全没看触摸点下是否有可滚动的
  `ScrollView`；列表不在顶部时，下拉本应优先还给列表。
- **修复**（`BottomSheet.kt`）：
  - 新增 `scrollableAt(rawX, rawY)`：按屏幕坐标找最深、可垂直滚动的子 View（覆盖 FilterSheet 结果 / 维度列表，也适用于其他
    BottomSheet 内的滚动区域）；
  - `ACTION_DOWN` 记录 `scrollGesture = scrollable != null && scrollable.canScrollVertically(-1)` —— 手势起点处列表还能向上滚，
    则本次手势完全不拦截，交给 ScrollView 滚回顶部；
  - 只有列表到顶（`canScrollVertically(-1) == false`）或起点不在滚动区时，向下超过 slop 才拖动面板；
  - 同时要求 `|dy| > |dx|`，横向滑动不误拖；向上滑动 / 点击行为不变。
- **回归**：真机用 `e` 查询（90 条 Notes，列表可滚），收起键盘后向上滑到 `Show all 90` / `Filter entries` 区，再向下滑 → 列表回到
  `Notes` 顶部，**面板保持打开**；在顶部继续向下滑 → 仍正常收起面板；DB / 设置未变（919 entries / schema 16 / 0.9 / 476 / 竖屏 / English）。
  纯逻辑 **436 passed** 不变；i18n 462/408 不变；`check_m3e.py` 0/0；66 源文件 / 247 类 / `MinamoLedger-3.88.apk`（11,248 KB）。

## [3.87] — 2026-12-20 · versionCode 101 · schema 16（未变）

### Search & filter：备注搜索大升级

- **搜索框直接搜备注**：`Search & filter`（原 Filter by dimension）输入即出现 **Notes** 结果区，覆盖：
  - 主备注 `entries.memo`；
  - 折扣备注 `entries.discount_note`；
  - 关联退款凭证的备注（`refund_of = 原凭证.id` 的 `memo`；退款凭证本身仍不单独显示，命中时挂到原凭证并标 **Refund**）。
- **Notes 结果行**：分类图标 + 科目名（`recordTitle`，支持自定义 / 子分类名）+ 日期 + 金额（原币 / 本位币，收入色）+ 命中字段摘要；
  摘要围绕首个命中截断并加省略号，命中的词用 primary 淡底 + 粗体高亮；`Note ·` / `Discount ·` / `Refund ·` 标出字段来源。
  点一条结果：收起面板并直接打开该凭证（`onOpen` → `panes.openEditor`）。结果先按日期新→旧、再按 id 大→小；最多先显示 6 条，超过时给 **Show all N / Show fewer**（可滚动）。
- **按备注筛选**：结果末尾有 `Filter entries by “关键词”` 整行开关（48dp；选中态 secondaryContainer + 勾）。勾选后按 Apply：
  - 生成 `DimFilter(note = 关键词, label = "Note · “关键词”")`，与维度 / 日期 / 方向 **AND** 叠加；
  - 复用统一筛选状态：Home hero / 预算 / 列表 / 日历、Stats、Reports、Vouchers 全链路生效；
  - Home 显示 `Note · “关键词”` chip（点主体重开面板并回填关键词；× 清除）；Reports / Vouchers banner 同样显示；
  - 已有备注筛选时继续编辑关键词 = 原地更新；清空搜索 = 去掉备注筛选；未勾选时只做预览，不会把「只是搜维度」误变成备注 AND；
  - 键盘 Search（IME action）直接把当前关键词勾成备注筛选并收起键盘。
- **匹配规则**（全新纯逻辑 `NoteSearch.kt`，JVM 可测）：
  - 空白分词，**所有词 AND**；词可以分散在不同字段（如主备注一个词 + 退款备注另一个词）；
  - 双引号 `"..."` 或弯引号 `“...”` 包住的是短语（内部空格不拆）；未闭合引号按普通词处理；
  - 大小写不敏感；全角 ASCII / 全角空格按半角归一（逐字符折叠、长度不变，高亮区间可映射回原文）；
  - 原文连续子串匹配，不做拼音 / 模糊（维度搜索才用读音引擎）。
- **维度搜索升级**：FilterSheet 内项目 / 商户 / 标签改用与 DimensionPicker 同一套 `DimSearchEngine`
  （拼音全拼 / 首字母、日语假名 / 汉字罗马字、typo、无匹配相似度）；有 q 时只显示有命中的分组，不再展示三个「No matches」空面板。
- **键盘弹起时的布局**（真机重点修复）：
  - `BottomSheet` 在 Android 15+ 监听 `WindowInsets.Type.ime()`，给 overlay 底部 padding = IME 高度，面板整体贴到键盘上方
    （之前通过 `android.R.id.content` 挂载，edge-to-edge 下搜索框 / 结果 / Clear / Apply 会落在键盘底下）；
  - 搜索中隐藏引导文案与「全部凭证」行，列表上限 38% → **21% 屏高**；0.9 下 Notes + 2 条结果左右 + Clear / Apply 都在键盘上方；
    收起键盘后列表恢复到 38%（1003px），可看完整 3 条结果；
  - `fitScroller` 按 `rootWindowInsets` 的 IME 状态重算上限；修改 layoutParams 后补一轮 `post { requestLayout() }`（在 layout 回调里首次 request 会被吞）；
  - 已验证 font_scale 0.9 / 1.3 的紧凑态，以及 1.3 下列表 / Clear / Apply 完整。
- **无 schema / 数据迁移**：备注全部读已有列；`DimFilter` 新增可空 `note` 字段；`Store.searchNotes` 内存扫描（919 条量级即时）。
  `matchesFilters` 新增 `noteFields` 参数；`filterContext` 只在带备注筛选时取退款备注；`key()` 修复 day / kind / note 的命名空间冲突
  （此前 `day=6` 与商户 id=6 可能互相覆盖）。

### 验证

- 纯逻辑 **436 passed**（+23：NoteSearch 字段 / 分词 / 引号 / 全半角大小写 / 跨字段 AND / 退款去重 / 区间映射 / snippet 高亮 / 筛选分支）。
- i18n **462 keys / used 408**（+5：`filter_notes`、`filter_notes_empty`、`filter_note_use`、`filter_notes_show_all`、`filter_notes_show_less`；
  改 `filter_title` / `filter_and_hint` / `filter_search*` 文案）；`check_m3e.py` 0/0；**66 源文件 / 247 类 / `MinamoLedger-3.87.apk`（11,248 KB）**。
- 真机临时数据（3 原凭证 + 1 退款）：`SEARCHNOTE` → Notes 3 条（主 / 折扣 / 退款字段高亮）；`REFU` → 仅 `Refund · SEARCHNOTE_REFUND 包装破损` 命中原凭证；
  点结果打开对应 Edit record；`REFUND` 备注筛选 → Home 1 条 / hero ¥15.00 / count 1 / chip `Note · “REFUND”`；重开 chip 回填；
  Clear + Apply 还原（Home ¥1,118.13 / 44）；`xingba` → 星巴克（拼音维度）。
- 临时条目已删：entries 919 / postings 1838 / accounts 32 / budgets 0 / rules 0 / tags 5 / merchants 87 / rates 8 / schema 16；
  恢复 476 / 0.9 / 竖屏 / English / 深色 / Home；临时 DB 备份已删。

## [3.86] — 2026-12-20 · versionCode 100 · schema 16（未变）

### Home Income / Balance 统计卡等高

- 现象：Home 两张 supporting tile 高度不一致（1216×2640 / 476 dpi / 0.9 下，左卡 221px、右卡 231px）；
  Balance 的标题和金额分别比 Income 低 5px / 10px，右卡显得更重。
- 根因：`statTile` 的 head 行高度跟随内容。Income 只有单行 label（44px）；Balance 多了 18dp chevron（54px），
  把 head 撑高 10px，并把标题垂直居中下移 5px、金额随 head 下移 10px；两张 tile 都是 `WRAP` 高，没有等高约束。
- 修复：`statTile` 的 head 统一 `minimumHeight = dp(Size.iconSmall)`（18dp = 54px），与 chevron 等高；
  两张卡的标题在 head 内垂直居中；箭头保留（Balance → Reports 的入口），不给 Income 加额外图标。
- 验证：0.9 下两张 tile 均 `231px`（[48,1061][596,1292] / [620,1061][1168,1292]），
  Income / Balance 标题同为 y=1114–1158，金额同为 y=1175–1244；font_scale 1.3 下两卡同为 `261px`；已恢复 0.9。
- 仅布局改动，无 schema / 数据 / i18n 变化；413 passed；i18n 457/403；m3e 0/0；
  **65 源文件 / 238 类 / `MinamoLedger-3.86.apk`（11,232 KB）**；真机仍 919 entries / schema 16 / English / 深色 / Home。

## [3.85] — 2026-12-20 · versionCode 99 · schema 16

### Not in budget（每笔支出的可选属性）

- **`entries.not_in_budget INTEGER NOT NULL DEFAULT 0`**（schema 15 → 16）；`Entry.notInBudget: Boolean = false`。
  New record / Split entry 的 More 区新增 **Not in budget** 勾选行（标题 + 说明，整行可点，右侧 20dp 复选框）；
  编辑旧凭证会回填，保存 / 删除后重置。
- **口径**：仍计入本月支出、收支、报表、统计、日历；只从预算口径排除：
  - Home hero 大数字不变，预算条 / budgetBlock / 预算卡改用排除后的 `subjectSpendOf(..., includeNotInBudget = false)`；
  - 旧版单一总额预算用新增 `budgetExpenseOf()`（全部支出但跳过 Not in budget）——`budgetMeter` 加可选 `budgetExpenseMinor`；
  - 桌面小组件同一口径；按科目预算的 used 不含被标记凭证；
  - 退款凭证继承原凭证的 flag；红字冲销本来就是隐藏凭证，不影响预算。
- **展示**：Home 记录行显示 **Not in budget** 中性气泡；单腿标题优先用真实科目 / 子分类名（不再只显示 legacyKey 的 Other）。
- **持久化**：`bundleJson` / `importBundle` / `bundleEntries` 带 `notInBudget`；同步合并沿用 `updatedAt` 冲突规则。
  CSV 本轮未加列（现有 CSV 仍以 legacyKey 导出，自定义 / 子分类会丢失 identity）；重导 CSV 时 `keepTime` 保留本地已有 flag，不会被默认 false 抹掉。
  `Ledger.differs` 比较 flag，flag-only 变化也参与同步冲突判定。只对支出显示开关；收入 / 转账本来不算预算，不显示。

### 二级子分类（复用 parent_id，无需新增列）

- **添加**：`Accounts & categories` → 点任意 top-level 支出 / 收入科目 → **Add subcategory**；新条目
  `parent_id = 父科目.id`，继承父级 `legacy_key`（图标 / 色 / 统计 legacy 归类），只支持一层。
- **管理**：科目列表缩进显示子分类并在名称下显示父级；隐藏父级会连同子树从选择器消失（子项 archived 状态保留，父级恢复后回来）；
  上移 / 下移只在同级内进行，移动父级时子树跟随；同步比较新增 `parentId`。
- **New record**：科目 chip 只显示 top-level；当前父级有子分类时出现 **Subcategory** 行，父 chip 保持选中态；
  点子分类记账到 child id，点父 chip 记到父级自身。Recurring / 预算对话框用 `父 · 子` 路径标签区分。
- **预算**：父级预算自动汇总子分类花费（`subjectSpendOf` 同时累加 child 与 root）；也可单独给子分类设预算。
- **统计 / 报表**：子分类继承父 legacyKey，按父级归类（现有自定义科目仍并入 Other 的边界不变）；Home / 详情 / 右键菜单显示实际子分类名。
- **限制**：只一层；CSV / Sprouts 导出按 legacyKey，不回写子分类；暂不支持子分类的拖拽排序（沿用上移 / 下移）。

### Recurring 多币种修复

- 根因：`Recurring.dueEntries` 以前无论账户币种都调用 `Ledger.expense/income`，把规则金额当成本位币数字直接记；
  USD 账户会被扣「人民币数字」，且没有原币 / 汇率快照；Recurring 表单与行也一直按 `store.currency` 显示。
- 现在：规则金额始终按**账户币种**理解与显示；到期时若账户币种 ≠ 当前本位币，用**记账时最新汇率**调用
  `Ledger.expenseFx/incomeFx`：账户腿带 `origMinor / origCurrency / rateMicro`，科目腿折算为本位币；CNY 规则行为不变。
- **缺汇率**：本轮跳过该规则（不生成凭证、不推进 doneCount / nextDate），Recurring 行显示
  `Missing USD rate — set it in Rate; this rule will post after that.`；补上汇率后下次启动补记。
  `Store.postDueRules` 只推进真正生成凭证的规则（外币缺汇率不会把到期日吃掉）。
- Recurring 表单的金额标题 / 内置键盘按所选账户币种显示（例如 `Amount · USD`），账户行 / 规则行显示币种；
  币种跟随账户，规则无单独币种字段；切本位币后旧规则仍按其账户币种记账。
- 明确边界：使用**最新汇率**而非规则创建时的汇率快照；如需固定汇率，应改为给规则加 rate 字段（本轮未做）。

### 验证

- 纯逻辑 **413 passed**（+21：子分类层级 / 同级移动 / 隐藏与恢复 / 父预算、Not in budget 退款继承 / 同步比较 / legacy budget、Recurring FX / 缺汇率）。
- i18n **457 keys / used 403**（+5：`not_in_budget`、`not_in_budget_hint`、`subcategory`、`add_subcategory`、`recurring_missing_rate`）；
`check_m3e.py` 0/0；**65 源文件 / 238 类 / `MinamoLedger-3.85.apk`（11,228 KB）**。
- 真机 schema 15 → 16：entries 919 / accounts 32 / tags 5 / merchants 87 / budgets 0 / recurring 0 保持；`not_in_budget=0`。
  - 临时 Food 子分类 + Not in budget 支出：DB `not_in_budget=1`、category=child、Home 显示子分类名 + 气泡；
    Food 预算 used 285.69 不含被标记的 50.00，改回 in-budget 后 335.69（含子分类 50.00），验证父预算汇总。
  - 临时 USD 规则：到期生成 account leg −$15.00 @ 6.703761 → base −¥100.56，规则推进到 2027-01-20；Recurring 行显示 `USD15.00`；
    临时移除 USD 汇率 → 不记、不推进，行显示 Missing USD rate；恢复汇率 / 删除测试规则与凭证 / 删除临时子分类 / 预算后基线还原。
- 设备恢复：density 476 / font_scale 0.9 / 竖屏 / English / 深色 / Home；DB 919 entries、0 budgets、0 recurring、USD 6.703761、schema 16。

## [3.84] — 2026-12-20 · versionCode 98 · schema 15

### 账户分组

- **账户新增分组字段** `accounts.group_key`（schema 14 → 15）。固定 6 个常用组 + Other：
  **Cash / Debit card / Credit card / Online payment / Account receivable / Account payable / Other**。
- **手动选择**：`Accounts & categories` 点任意资产 / 负债账户 → 菜单第一项 **Account group** → 单选；当前组会高亮。
  账户列表每行名称下方显示当前组（如 WeChat · Online payment、ICBC · Other）。
- **新建账户**：保存名字后自动弹出 Account group 选择（选完 reload；取消则账户保留在 Other）。
- **老库无损迁移**：`ALTER TABLE accounts ADD COLUMN group_key TEXT NOT NULL DEFAULT ''`，只回填明确种子：
  现金→Cash、微信/支付宝→Online payment、银行卡→Debit card（已归档也保留分组）、信用卡→Credit card、
  Lend→Account receivable、借入款→Account payable。ICBC / CCB / ICBC Visa* / Home 等保持 Other，由用户手动选；
  不猜、不改余额 / 分录 / 报表。
- **New record 的 Account**：存在多个非空组时，显示一行带勾选的分组 tab（`m3InputChip`）＋当前组账户 chip；
  只有一组（例如全部 Other）时保持原有单行 chips，不增加高度。
  - 切组 tab 自动选该组第一个账户；切换后**保持编辑页滚动位置**（`rebuildEditorKeepingScroll`），不会刚点完就跳回顶部；
  - 当前账户所在组默认高亮；手动点账户 chip 仍按原逻辑切换；
  - **转账 From** 同样分组；**To** 保持原来的平铺 chips（两组分组 tab 会把 To 挤到数字键盘后面），避免回归。
- **同步 / 备份**：`bundleJson` / `importBundle` / `bundleAccounts` 读写 `groupKey`；`CategoryOrder.needsSync`
  把分组变化纳入合并判断；旧包缺字段按 `""`（Other）处理。CSV 不变（不含账户定义）。
- **明确限制**：分组是固定 6 组 + Other，暂不支持用户自定义组名；只用于资产 / 负债叶子账户；Split entry 的账户选择器
  仍按类型排序、未分组。分组纯展示 / 查找，不参与任何账务口径。

### 验证
- schema 14 → 15 真机迁移：`entries 919 / tags 5 / merchants 87` 不变；回填结果
  `3 现金 cash, 4 微信 online, 5 支付宝 online, 6 银行卡 debit(archived), 8 信用卡 credit, 9 借入款 payable, 32 Lend receivable`，
  其余为空（Other）。
- 真机 411dp / 0.9 / English：New record Account 分组 tab（Cash / Debit card / Credit card / Online payment /
  Account receivable / Account payable / Other 横向滚动）、切 Online payment 自动选 WeChat 且保持滚动位置；
  Accounts & categories 每行显示组名；ICBC → Account group → Debit card 后列表显示 Debit card、New record 出现 Debit card tab；
  新建余额账户保存后自动弹分组选择、选 Debit card 后 DB group_key=debit；临时账户与测试分组已删除 / 还原（ICBC → Other）。
- 纯逻辑 **392 passed**（+7：AccountGroups 顺序 / normalize / sync 检测组变化）；i18n **452 / used=398**
  （+9 个 acct_group*）；`check_m3e.py` 0/0；**64 源文件 / 237 类 / `MinamoLedger-3.84.apk`（11,220 KB）**；
  设备恢复 476 / 0.9 / 竖屏；DB 919 / 0 / 0 / tags 5 / merchants 87 / 账户 32。

## [3.83] — 2026-12-20 · versionCode 97

### New record 两处 UI 修正

- **Split into multiple legs**：原来 `Multi-account · split · FX` 放在 `insetRow` 的右侧值里，左标题把它挤成
  `Multi-account · split ·` / `FX` 的孤字换行。改成 **标题 + 副标题** 两行入口（`splitIntoRow`）：
  `Split into multiple legs` 为 BodyLarge medium 主行，`Multi-account · split · FX` 为 BodySmall 副行占满整行宽度；chevron 仍在右侧，
  Discount / Refund 等值行保持原样。360dp / 1.3、411dp / 1.5 下标题或副标题换行自然，不再出现单字孤行。
- **Note · Optional note**：备注字段原为 `minLines=2` + `Gravity.TOP`，提示贴在输入框上沿、下方留大片空白，位置看起来像错位。
  改为 `minLines=1` + `minHeight=Size.textField` + `Gravity.CENTER_VERTICAL` 的 56dp 胶囊：提示 / 光标垂直居中，和
  Project / Merchant / Tags 行内的文本输入一致；输入多行时仍自动长高（maxLines=12）。Split entry 页的备注字段同步改法。
- 验证：411dp / 0.9（`shots/audit/fixview.png`，对比修复前 `noteview.png`）、411dp / 1.5（`fix150b.png`）；
  Split 入口点击仍进入 Split entry；Note 聚焦 → 系统 IME 弹出，`hello world` / 多行输入字段高度正常；构建 63 源文件 / 235 类 /
  `MinamoLedger-3.83.apk`（11,216 KB）；纯逻辑 385 passed；i18n 443/389；m3e 0/0；恢复 476 / 0.9 / 竖屏。

## [3.82] — 2026-12-20 · versionCode 96

### 统一维度选择器 · 搜索 · 标签原地多选

- **一个对话框管三个维度**：Project / Merchant / Tags 共用 `DimensionPickerDialog`。
  结构固定为 `搜索 → None → Add → 列表`；None / Add 固定前两项，不随列表滚动。
  单选（Project / Merchant）点选项 / None 即选中并关闭；标签多选保留 Done。
- **Add 统一**：标签的 `+ New tag…` 改成同样的 `+ Add`；点 Add 会把当前搜索词
  预填进新建输入（project / merchant / tag 都是），同名已有项直接复用，不重复建。
- **标签不再重新加载**：勾选只更新该行 checkbox、`N selected` 计数和编辑页的
  标签行（`draftTagIds` 就地同步），**不重建编辑页、不重开弹窗**；保留滚动位置、
  选中的 tag 即使被过滤掉也仍勾着；重新打开时保持选中；None = 清空全部标签；
  Done / 返回关闭后编辑页滚动位置不跳、焦点不跑到 Note。
- **搜索**（`SearchCore.kt`，纯 Kotlin）：
  - 原文直接匹配（中文 / 假名 / 拉丁）＋中文拼音全拼 / 首字母（zh/ch/sh 与首字母
    都收，`mass`→马鞍山市）；
  - 日文假名→罗马字、Kanjidic2 per-character on/kun 罗马字；多字用 DP 对齐每个字
    的读音，支持前缀（`gakkou`/`gakkoo`→学校、`toukyou`/`tokyo`→東京、
    `tabehoudai`→食べ放題、`hanbaagaa`→ハンバーガー、`raamen`→ラーメン）；
  - 清浊 / 半浊统一、长音合并、Hepburn 变体统一；typo 与无匹配仍按编辑距离排序，
    无直接匹配且最小距离 > 1 时显示 `No exact match · closest names`；同分按常用度；
  - 不自动改写用户输入；None / Add 始终置顶，无匹配也能直接新增；
  - 搜索聚焦 + 键盘弹起时收起说明文字并把列表压到 14% 屏高，360dp + 1.3、
    411dp + 1.5 下 Done 仍完整可见。
- **读音表**（`tools/build_reading_tables.py` → `app/src/main/assets/dim_zh.tsv` /
  `dim_ja.tsv`）：Kanjidic2（EDRDG，CC BY-SA 4.0）3,120 字 / 11,521 读音；pinyin-data
  （MIT）7,909 字 / 10,473 读音（8105 常用字 + kHanyuPinyin 多音字）；jieba（MIT）单字
  频次用于常用度 tie-break。约 202KB raw / 100KB APK 内压缩。来源、哈希、许可与算法
  见 [docs/READING_TABLES.md](docs/READING_TABLES.md)。
- **构建**：`build.ps1` 用 `-A` 把 assets 打进 APK；Kotlin 源文件路径改相对路径
  （63 个文件的绝对路径会超出 cmd.exe 8K 限制）；APK 内 assets 平铺（Windows aapt2
  子目录会写反斜杠 entry，AssetManager 打不开）。
- **明确限制**：只做 per-character 读音，**不做日文汉字词 / 店名词级读音**；不收
  nanori；8105 以外的中文生僻字没有读音，只可原文直接搜。详见 READING_TABLES.md。

### 验证
- 纯逻辑 **385 passed**（+31 项搜索：拼音全拼 / 首字母 / 多音字 / typo、日语
  gakkou / gakkoo / toukyou / tokyo / hashi / kyou / taberu / shoku / tabehoudai /
  hanbaagaa / raamen、direct kana、无匹配 good=false 与按 distance 排序、空 query
  原序）；i18n **443 / used=389**（新增 `dim_closest`、`dim_selected_count`）；
  `check_m3e.py` 0/0；**63 源文件 / 235 类 / 11,212 KB**。
- 真机（411dp 1.0 English）：Project / Merchant / Tags 三个选择器统一布局；mashan
  → 马鞍山市…、qingdap → 青岛云裳…、zzzz → No exact match + 相似度排序、google →
  Google；Add 预填（Project mashan / Tag TestTag）与新建 / 同名复用；标签勾选
  “1 selected → 2 selected → 3 selected” 原地更新、过滤保留勾选、None 清空、重开
  保持、Done 后编辑页滚动不跳且标签行 `#慈善` 原地更新；临时 project / tag 已从 DB
  删除（entries 919 / budgets 0 / recurring 0 / tags 5）。
- 适配：360dp + 1.3（标签弹窗、搜索 + 键盘、Done 完整）与 411dp + 1.5（弹窗、搜索 +
  键盘、Done 完整）；截图 `shots/audit/*360*`、`*150*`、`pick-*`、`search-mashan3`、
  `merchant-zzzz`、`tag-*`、`project-*` 等。恢复 476 / 0.9 / 竖屏。

## [3.81] — 2026-12-19 · versionCode 95

### 1.5 字体收尾
- 411dp + font_scale 1.5：Reports hero 的 `Assets − liabilities` 仍被 `All checks pass` 挤成两行 → `stackBottom` 在 `fontScale > 1.35` 时也改上下两行（1.3 仍保持单行）。
- 1.5 主页面审计补全：Stats 正常；New record 2 列分类全名 + keypad 完全；Settings 行文字完整（Language / 语言 在 1.5 折成两行，可读）；Reports compare 标签在 1.5 允许折行。
- 验证：`shots/audit/st150.png`、`rp150.png`（修复前）、`se150.png`、`ed150.png`；构建 60 源文件 / 217 类 / `MinamoLedger-3.81.apk`；纯逻辑 354 passed；i18n 441/386；`check_m3e.py` 0/0；设备恢复 density 476 / font_scale 0.9。

## [3.80] — 2026-12-19 · versionCode 94

### 多屏幕规格 / 多字体倍率审计
- 新增验证矩阵：360dp 小屏（wm density 540，1.0 / 1.3）、411dp 手机（0.9 / 1.0 / 1.15 / 1.3 / 1.5）、800dp 平板（1.0）、914dp expanded（1.0 / 1.3）、1280dp wide（1.0）、888×409dp 横屏矮窗（1.0）。
- 新发现并修复：
  - **360dp 窄屏**：即使 fontScale=1.0，「Accounting equation + Equation holds + 48dp chevron」也放不下一行 → `stackStatus` 条件加上 `screenWidthDp < 390`，标题保持单行、状态第二行；
  - **360dp + 1.15/1.3 Reports hero**：`Assets − liabilities` 被右侧 `All checks pass` 挤成两行 → 窄屏 + 大字体时公式与状态改为上下两行。
- FilterSheet 搜索 hint：`fontScale > 1.1` 改用短提示 `Search…` / `搜索…` / `検索…` / `Quaere…`，不再在 1.3 下被输入框截尾；新增 `filter_search_short`（四语 key 441）。
- 审计结果：360dp/1.0 与 1.3 Home / Stats / Settings 正常；914dp expanded 1.0/1.3 Home（左列表 + 右概况）/ Stats / Reports / Settings 正常；800dp 平板、1280dp wide Home、888×409dp 横屏 Home 无截断（FAB 覆盖中段滚动行仍为 Material 默认）。
- 已补查：横屏 + 1.3 Home、1280dp 超宽 3 列 Settings、800dp / 914dp / 1280dp 各页；1.5 下其他页面仍未逐项走查。

### 验证
- 构建 60 源文件 / 217 类 / `MinamoLedger-3.80.apk`（11,092 KB）；纯逻辑 354 passed；i18n 441 / used=386（过滤搜索 hint 走动态分支）；`check_m3e.py` 0/0；设备恢复 wm size reset / density 476 / font_scale 0.9。

## [3.79] — 2026-12-19 · versionCode 93

### FAB 安全区 + 1.3 弹层审计 + 1.5 Home 审计
- `pageBottomInset` 124 → **136dp**：FAB 顶边 = `fabBottomMargin 70 + fab 56 = 126dp`，留 10dp 余量，列表滚到底时最后一行不会被 FAB 压住。
- `fontScale > 1.2` 时 Home 日期子标题行右侧留 FAB 安全区（72dp）：1.3 下 `Dec 6, Sun / -¥20.25` 的金额不再被 FAB 盖住（`shots/fabguard130.png`）。
- **1.3 弹层审计补全**：
  - FilterSheet：布局完整（搜索 hint 在 1.3 下单行截尾，属输入框 hint 的常规行为）；
  - DatePicker：月历、Cancel / OK 完整（`shots/dp130.png`）；
  - TimePicker：时 / 分滚轮、Cancel / OK 完整（`shots/tp130.png`）。
- **1.5 字体 Home 审计**：hero / tiles / 日历 / `41 · this month` / 日期行全部完整（`shots/home150.png`）。
- 仍保留 Material 默认行为：FAB 浮在滚动行之上（下滚收起），没有给每一行预留右侧 FAB 宽度；1.5 下其他页面未逐一走查。

### 验证
- 构建 60 源文件 / 217 类 / `MinamoLedger-3.79.apk`（尺寸见 README）；纯逻辑 354 passed；i18n 440/387；`check_m3e.py` 0/0；`verify_smoke.ps1` 暂停；设备恢复 `font_scale=0.9`。

## [3.78] — 2026-12-19 · versionCode 92

### Reports 头部自适应 + 1.3 大字体继续审计
- **Reports 体检卡**：`fontScale > 1.05` 时状态（`Balanced` / `Equation holds`）从标题同一行移到标题下方第二行；标题保持单行、48dp chevron 留在右上；状态仍是独立 focusable TalkBack 节点。0.9 / 1.0 仍是原来的紧凑单行。1.15 / 1.3 下 `Accounting equation` 不再折成两行。
- **1.3 审计**（font_scale 1.3）：
  - New record：分类 2 列全名、keypad 完整；
  - MoreSheet：四行全部可见；
  - Set monthly budget：8 个分类 + Copy last month's budgets + Cancel 全部可见；
  - Stats / Settings / Reports 正常；
  - 仍保留：FAB 浮动中段内容之上（Material 默认；下滚收起）；FilterSheet / DatePicker / TimePicker 等其余弹层 1.3 未逐项走查。
- 验证截图：`shots/r130.png`（Reports 1.3，状态换行、标题单行）、`shots/st130.png`、`shots/se130.png`、`shots/e130.png`、`shots/m130.png`、`shots/b130.png`。
- 构建 60 源文件 / 217 类 / `MinamoLedger-3.78.apk`；纯逻辑 354 passed；i18n 440/387；`check_m3e.py` 0/0；`verify_smoke.ps1` 暂停。

## [3.77] — 2026-12-19 · versionCode 91

### 小屏 / 标准字体适配
- 之前 UI 是按 Small（0.9）字体调的；Standard / Large 下暴露了硬伤：
  - **日历收起态**：`collapsedContent` 还铺着一层方形 `surfaceContainerHigh` 底色；3.75 把 panel 左右内衬归零后，这层方底盖住 16dp 圆角 → 移除，仅保留动画 overlay 的 `plate` 不透明色板，日历面板恢复圆角。
  - **Home 计数 / FAB**：`41 · this month` 从「Recent entries」标题右侧改到**标题下一行左侧**（`BodyMedium`，与标题文字左对齐）；右下 FAB 在标准 / 大字体 / 窄屏下不再压住计数。
  - **New record 分类 chip**：`fontScale > 1.05` 时 3 列改 **2 列**（小字体仍 3 列）；Transport / Shopping / Education 不再显示成 `Trans…` / `Shopp…` / `Educat…`。
- 按字体倍率实测：0.9（当前 Small）、1.0、1.15、1.3：
  - 1.15：Home hero / tiles 自动缩字仍单行；日历圆角完整、无裁切；计数在 FAB 安全区；New record 分类全名 2 列、keypad 完整；Stats / Settings 正常；Reports「Accounting equation」标题换两行但不截断。
  - 1.3：Home hero / tiles / 日历仍完整；FAB 浮动遮挡中段滚动内容仍属正常（可滚动）。
  - 已恢复设备 `font_scale=0.9`；数据未改。

### 验证
- 截图：`shots/std-home.png`（1.0 修复前）、`shots/s-stats.png` / `s-reports.png` / `s-settings.png`（1.15 审计）、`shots/edit115.png`（1.15 分类截断，修复前）、`shots/fix115.png` / `fix130.png`（修复后 Home）、`shots/edit115b.png`（1.15 分类 2 列）、`shots/fix09.png`（恢复 0.9）。
- 纯逻辑 354 passed；i18n 440 / used=387；`check_m3e.py` 0/0；构建 60 源文件 / 217 类 / `MinamoLedger-3.77.apk`（尺寸见 README）；`verify_smoke.ps1` 暂停。

## [3.76] — 2026-12-19 · versionCode 90

### FAB 只保留在 Home
- 之前 `showPage` 的规则是「除编辑页（p==3）外全部显示」，所以 Settings、Stats、Reports、Accounts、Recurring、Vouchers、Rates、Backups 都挂着一个「记一笔」FAB。现在改为 **只在 Home（p==0）显示**。
- Home 的滚动收起 / 放回、container transform 落回 FAB、`homeScrollY` 恢复不变；其他页面回 Home 即可记一笔。
- Accounts / Recurring 自带 Add 入口，不再有重复 / 遮挡列表右下角的悬浮按钮；Settings 的偏好、数据、同步区不再被无关的主操作压住。
- 验证：Home 有 `New record` 节点；Stats / Reports / Settings / Accounts / Rates / Vouchers 均无；Home FAB → New Record → 返回与 entry → Edit → 返回正常；无 FATAL。

## [3.75] — 2026-12-19 · versionCode 89

### P0 — 必须
- **筛选选中态可读**：新增 `View.a11yState(text)`（API 30+ 写 `stateDescription`，低版本保留 `isSelected`）与四语 `a11y_selected` / `a11y_not_selected`；Home hero（只看支出）、Income tile（只看收入）、日历选日都设 `isSelected` + `stateDescription`。`m3InputChip` / `m3ConnectedButtonGroup` 同样补上，覆盖统计期间、图表模式、编辑器分段等选择。
- **Reports 会计等式卡小字**：网格标签 `LabelSmall 11sp → BodySmall 12sp`；stat / compare / diff / grid 标签改为满色；`autoAmount` 最小不再低于 12sp（diff 11→12、compare 11→12、grid 11→12）。深色实测对比度：**Trial 标签 7.18:1、Accounting compare 5.99:1、展开网格 5.83:1**（均 ≥ 4.5:1）。
- **整卡可点时的 TalkBack 节点分离**：Home hero 整卡（只看支出）旁 56dp 预算按钮是独立 clickable 节点（contentDescription「Set monthly budget」，实测 56.4dp）；Reports 体检卡 status 改为独立 focusable 节点（本地化描述），chevron 为 **48dp 独立可点按钮**（Expand/Collapse explanation）；卡片本体的 click 仍可展开/收起。
- **两处重复**：三枚「通过」胶囊去掉底色/胶囊样式，只留图标 + 文字；会计等式 6 个网格 cell 从默认卡面移进展开区（收起时只剩等式对比）。

### P1 — 尽量
- 深色 `primaryContainer`：`Ramp.at` 改为**线性光混色**（相对亮度线性，tone30 不再 sRGB 中段偏亮偏艳）；主题色全部走同一插值。
- 日历日期格：`calendarRow=48dp`（日号 24 + 金额 16 在格内居中）、panel 左右内衬 0；实测触摸目标 **149×143px ≈ 50×48dp**（列宽也过 48dp）。
- 环形图：图例列出**全部分类**（含第 5 段）；`contentDescription` 给完整摘要（例：Other 38%, Food 24%, Leisure 19%, Shopping 8%, Transport 0%）。
- 三处计数标口径：Home「41 · **this month**」、Stats 指标「**Expense records**」、Settings 导出「804 · **visible vouchers**」。
- Settings：Rate 行读屏「Rate: 7 of 8 currencies registered」；Sync now 在 WebDAV 未配置时 `enabled=false`、不可点击（读屏含 last sync 与 disabled 原因）；About 两个按钮统一 TONAL 层级；CSV 导入预览弹窗补充「按 Entry ID 合并 / 原地更新 / 不整体覆盖或删除」。
- 新增 10 个四语 key（共 440 / used=387）；import_preview_body、stats_count 改写。

### 验证
- Home：点 hero → selected 节点切到 hero；点 Income → selected 切到 Income tile；点 12/16 → selected 节点含日期格；类别/日期筛选归零后 `41 · this month` 恢复。
- Reports：控制台/截图 `rep2.png`（默认：无胶囊、无网格、chevron 48dp）与 `eq2.png`（展开：网格 + 说明）；三个 status 节点 focusable、chevron `Expand/Collapse explanation`；网格收起时不存在。
- Stats：Donut `contentDescription` 摘要含 5 个分类；`Expense records` 显示；Settings：Rate/Sync 节点、disabled 状态、About 按钮、`804 · visible vouchers`。无 FATAL。
- 构建 60 源文件 / 217 类 / `MinamoLedger-3.75.apk`（尺寸见 README）；纯逻辑 354 passed；`check_m3e.py` 0/0；`verify_smoke.ps1` 暂停。

## [3.74] — 2026-12-19 · versionCode 88

### Expressive 卡片交互：只给真正有动作的卡片按压反馈
- **Stats · More views 四张图卡**：整卡 ripple + `pressScale(0.985f)`，新增 expand 图标 + 「点按放大图表」提示；点击用 BottomSheet 打开同数据同款式的**放大图**（Sankey/Chord 360dp、Heatmap 340dp、Radial 360dp，带标题 / 说明 / 关闭）。空数据卡不可点。共享 chart view 工厂，卡片与放大面板样式同源。
- **Reports · 试算平衡 / 会计等式卡**：ripple + pressScale + down→up 箭头；点按展开 / 收起解释（新 `report_trial_hint` / `report_equation_hint`），alpha（effects）+ 位移 / 箭头旋转（spatial）均由 SpringValue 驱动；再点收起。
- **Reports · 账户分组卡** → Accounts & categories 页，并直接滚到 Assets / 账户区（新增 `accountsOpenAtAccountsSection` / `focusAccounts`）；chevron + ripple + pressScale。
- **Reports · By currency 卡** → Rates 页（新增卡内「Rate ›」入口）；ripple + pressScale。
- 既有 Vouchers / Recycle `actionTile` 保持不变；hero、筛选 banner 及其他纯展示卡仍无按压动画——不做「按了没反应」的假按钮。
- 新增四语 key：`stats_tap_enlarge`、`report_trial_hint`、`report_equation_hint`（i18n 430 / used=382）。

### 验证
- Stats：点 Money flow 卡 → BottomSheet「Money flow」+ 完整说明（`shots/focus.png`）；切换 Chord / Radial 后同样打开「Accounts × categories」/「Spending by weekday」；返回可关闭。
- Reports：Trial balance 点按 → 解释文案出现（`shots/trial-expanded.png`），再点收起；Accounting equation 点按 → 等式说明出现；Liabilities 账户卡 → Accounts & categories 并滚到 Assets 区（Cash / Assets / WeChat…，`shots/acc2.png`）；By currency → Rates 页，返回 Reports；无 FATAL。
- 构建 60 源文件 / 217 类 / `MinamoLedger-3.74.apk`（尺寸见 README）；纯逻辑 354 passed；`check_m3e.py` 0/0；`verify_smoke.ps1` 暂停。

## [3.73] — 2026-12-19 · versionCode 87

### Home 数字抬头排版
- Hero「Expenses this month」：`LabelLarge 14sp` → **`TitleMedium 16sp`**（700 / 满色 onPrimaryContainer）。
- Income / Balance 两块：`LabelMedium 12sp` → **`LabelLarge 14sp`**；label 与 chevron 的 alpha `0.82 → 0.92`。
- 英文 `Income this month` → **`Income`**（月份已在切换条和 hero 说明，不再重复）；`Balance` 保持；复用已有 `income` key，删掉未使用的 `income_month`（四语 −1 key）。
- 金额字号（hero 45 / tile 22）、字号体系与布局结构未动；hero 行高 +4dp、tile label 行高 +4dp。

### 验证
- 英文普通 Home：`Expenses this month` 16sp、`Income` / `Balance` 14sp，单行无截断（`shots/home-type.png`）；bounds 显示三个 label 的 height 分别 50 / 44 / 44 px，金额字号未变。
- 日筛选（12/16）：`Expenses on Dec 16` / `Income on Dec 16` / `Balance on Dec 16` 全部单行、无省略号（`shots/home-day.png`）；i18n 四语 427 / used=379；`check_m3e.py` 0/0；纯逻辑 354 passed；构建 60 源文件 / 216 类 / `MinamoLedger-3.73.apk`（11,068 KB）。

## [3.72] — 2026-12-19 · versionCode 86

### B 完成：最后两处迁移 + runSprings 引擎换成实时解算
- **HomeCalendar**：chevron 用持久 `SpringValue`（连续展开/收起保留 rotation 与角速度）；body 高度用 default spatial SpringValue、内容 / overlay alpha 用 effects SpringValue，translation 绑定 height 的 spatial 进度；`bodyAnim` + `bodyFadeAnim` 一起取消。
- **container transform**：关闭进度用 spatial SpringValue（`applyCloseFrame`）；打开进度用 spatial + effects 两条 SpringValue（`applyOpenFrame`，onEnd 取消 effects）；不再走 `runSprings`。
- **`MotionSpec.runSprings` 重写为实时解算**：`springSolve` 实时求值，阈值（0.12% / 1.2% per s）收敛，单 ValueAnimator 句柄（取消同时停两路），`startDelayMs` 走 `Motion.scaled`；所有剩余一次性调用点（dialog / editor keypad / reveal / note / filter / charts / account / backup / date picker 等）自动切到实时弹簧，不再预采样固定时长。
- **Editor keypad** `springPress` 按视图用 SpringValue；**AppBar 淡出**也改为 SpringValue（`appBarHideMotion` 并在 cancel / fadeAppBarIn 取消）。
- 可中断 / retarget 路径（FAB 滚动、pressScale/pressMorph、页面/tab、nav indicator、BottomSheet vy、HomeCalendar chevron、container pair）继续使用显式 SpringValue 保留速度；其余一次性动效由统一实时 solver 驱动。

### 验证
- 真机 English / 深色：日历展开（dump has31=true）→ 快速双点（展开）→ 收起（has31=false，count 43）无残留 overlay；container FAB → New Record → 返回、entry → Edit → 返回正常；快速 tab 切换后只剩 Home；MoreSheet 拖拽回弹正常；无 FATAL / AndroidRuntime。
- 纯逻辑 354 passed；i18n 428/used=380；`check_m3e.py` 0/0；`verify_smoke.ps1` 暂停；构建 60 源文件 / 216 类 / `MinamoLedger-3.72.apk`（尺寸见 README）；数据 919 / 0 / 0 / USD 6.703761 未变，恢复 English / 深色 / Home 顶部。

## [3.71] — 2026-12-19 · versionCode 85

### B 第二阶段：页面 / nav / BottomSheet 迁到 SpringValue
- 新增 `SpringValue.animateTo(..., startDelayMs)`（`ValueAnimator.startDelay` 仍走 `Motion.scaled`），供依次淡入复用。
- **页面 / tab 切换**（`MainActivity.showPage`）：
  - FADE_THROUGH：旧页 alpha 用 fast effects SpringValue → 0；新页 alpha 用 default effects（`startDelayMs=outMs`）、scale 0.92→1 用 default spatial；顶栏 alpha 用 default effects（同 delay）；`fadeAppBarIn` 改为 SpringValue；
  - shared-axis：旧页 translationX（fast spatial）+ alpha（fast effects）、新页 translationX（default spatial）全部 SpringValue；
  - 新增 `pageFadeMotion` / `pageAppBarMotion`，`cancelPageTransition` 一并取消；快速连点不会再留下旧的 alpha / appBar 动画。
- **nav indicator**：`updateNav` 的选中 pill scale（0.6→1，fast spatial）+ alpha（0.4→1，fast effects）改用 SpringValue；切换时把上一个 pill 复位到 1；`pillAlphaMotion` 与 `pillMotion` 一起取消。
- **BottomSheet**：`show` / `dismiss` / `onRelease` 的 translationY 与 scrim alpha 改 SpringValue；跟手拖拽 `onDrag` 用 `snap` 同步；释放时把 `VelocityTracker` 的 **vy 作为初速度**交给位移弹簧（继续向下会先过冲再弹回），dismiss 也支持从当前速度继续；`motion` 句柄加 identity 保护。
- **仍未迁移**：HomeCalendar 展开/收起（chevron / body / overlay）与 container transform 的进度仍走 `runSprings` / `MotionSpec.spatial`。

### 验证
- 真机 English / 深色：连续快速 tab 切换 Home→Stats→Reports→Settings→Home、Reports→Home 后 uiautomator 只显示最终 Home（无旧页残留 / 无 crash）；FAB 长按开 MoreSheet → 拖拽 400px 松手回弹仍在 → 返回两次回 Home；无 AndroidRuntime 错误。
- 纯逻辑 354 passed；i18n 428/used=380；`check_m3e.py` 0/0；`verify_smoke.ps1` 暂停；构建 60 源文件 / 215 类 / `MinamoLedger-3.71.apk`（尺寸见 README）；数据 919 / 0 / 0 / USD 6.703761 未变，恢复 English / 深色 / Home 顶部。

## [3.70] — 2026-12-19 · versionCode 84

### B · SpringValue 实时弹簧 + 首批可中断路径迁移
- 新增 `SpringValue.kt`：保存 **value + velocity**，用带初速度的阻尼弹簧闭式解实时更新；再次 `animateTo` 直接从当前 value + velocity 重定向（retarget 保留速度）；以位移 / 速度阈值收敛，不靠固定 `settleMs` 时间表；`ValueAnimator` 30s 线性钟只作为时间基（尊重系统 animator scale / `Motion.enabled`）。`snap()` 用于复位 / 非动画写入同步。
- 迁移 **FAB 滚动收起 / 放出**（`MainActivity.setFabScrolled`）：`fabTySpring`（spatial）与 `fabAlphaSpring`（effects）两条 SpringValue；中途反向滚动时带当前速度重定向，不再 cancel 后零速度重开；`resetFabScroll` / `hideFabImmediately` 用 `snap` 同步值，container transform 直接写 `fab.alpha` 的前后也 snap 对齐。
- 迁移 **按压反馈**（`Components.pressScale` / `pressMorph`）：scale 与圆角 morph 用局部 SpringValue；按住 / 松手 / 再按快速交替时从当前值 + 速度重定向。
- **仍未迁移（如实记录）**：页面 / tab 切换、bottom sheet、日历展开、nav indicator、container transform 的进度仍走 `runSprings`（预采样 + 固定 ValueAnimator）；本版不是完整 B。

### 验证
- 真机 English / 深色：首页下滑 → uiautomator 无 FAB 节点；回到顶部 → FAB 节点恢复（1 个）；快速「下滑→立刻上滑」中途反向 retarget 后 FAB 正常；FAB → New Record → 返回、第一条 entry → Edit record → 返回均正常，无 crash / 无 AndroidRuntime 错误。
- 纯逻辑 `354 passed`；i18n `428 / used=380`；`check_m3e.py` 0/0；`verify_smoke.ps1` 按要求暂停未重跑；构建 60 源文件 / 215 类 / `MinamoLedger-3.70.apk`（尺寸见 README）；数据 919 / 0 / 0 / USD 6.703761 未变，恢复 English / 深色 / Home 顶部。

## [3.69] — 2026-12-19 · versionCode 83

### A · container transform 收尾：不再以空板结束
- 3.68 的最后一帧黑矩形根因：返回容器里只有 editor；`editor.alpha` 到 0 后 `MorphContainer` 仍画着不透明的 `c.surface`，直到 `onEnd` 才移除。
- 现在打开一条记录行时先 `snapshotRow(origin)` 抓下这一行的 Bitmap；返回时把它作为 **incoming 内容**贴在目标矩形（`lastMorphRect` 换算到 local）上，位于 editor 下方。editor 保持不透明到 **spatial 0.78→1** 才淡出，露出的就是那行本身；`onEnd` 再移除 morph（此时 `home` 背后那行与 snapshot 一致）。
- 没有行快照的路径（FAB 打开 New Record）：整块 morph 在 `0.92→1` 淡出交回 FAB；`fabIn` / `barIn` 仍由 spatial 进度控制。
- 已保留 3.66–3.68：live FAB 落点、`lastMorphRect` 减 `host.paddingLeft/Top`、`homeScrollY` 恢复 + FAB 收起、记录行返回回原行。

### B · 官方弹簧时长校准（stateful replay 仍待下一阶段）
- 对照 M3 官方 Web conversion 表调整 `Spring.kt`：
  - expressive spatial fast / default / slow = **350 / 500 / 650ms**；standard = 350 / 500 / 750ms；
  - effects fast / default / slow = **150 / 200 / 300ms**（两 scheme 相同）。
  - 阻尼 / 刚度与 AndroidX `ExpressiveMotionTokens` 一致（0.6/800、0.8/380、0.8/200；effects 1/3800、1/1600、1/800），不变。
  - 相应更新 `tools/LedgerTest.kt` 的 SpringSpec 断言。
- **未完成的部分（如实记录）**：`runSprings` 仍是把物理响应预采样进固定 `ValueAnimator` 的实现，中断时从零速度重启；"value + velocity 实时状态机 / retarget / 关键路径迁移" 尚未落地。3.69 只做了 A + token 校准 + 官方曲线对齐，不能称为完整 B。

### 验证
- 真机 English / 深色 / 1216×2640：`shots/ret9.mp4`（点第一条 entry → Edit record → 返回）逐帧：`ret9-f10.png` 编辑页/键盘淡出中、`ret9-f12.png` 目标行快照与 Home 重合、`ret9-f14.png` / `ret9-f20.png` 完全回到 Home；末段不再出现黑矩形；`ret9-frames.png` 为 98–145 帧总览。
- 纯逻辑 `354 passed`（含更新后的 spring token 断言）；i18n `428 / used=380`；`check_m3e.py` 0/0；`verify_smoke.ps1` 按要求暂停；构建 59 源文件 / 213 类 / `MinamoLedger-3.69.apk`（尺寸见 README）。

## [3.68] — 2026-12-19 · versionCode 82

### 编辑一条 entry 再返回：落点回到那一行 + 恢复滚动位置
问题：点列表里非第一条 entry 进 `Edit record` 再返回，
1. container transform 的落点总是第一条；
2. Home 滚动位置丢失，从头开始。

根因：
- 打开时 `lastMorphRect = rectInHost(row)` 记的是**滚动后**的屏幕坐标（例如第二行 y≈776–880）；
- 关闭时 `buildPage(0)` 重建 Home 并从顶部开始 → 同一屏幕 y 位置上坐着的是第一条（或其它行），morph 便落在错误行；
- HomeView 的 `ScrollView` 从未保存 / 恢复 `scrollY`。

修复：
- `MainActivity` 新增 `homeScrollY`（Home 实时滚动，HomeView 的 scroll listener 更新）与 `homeScrollRestoreY`（一次性恢复值，-1=不恢复）。
- `RightPane.openEditor` 在手机路径、`page == 0` 时记 `homeScrollRestoreY = homeScrollY`；返回值在 `buildPage(0)` 内消费。
- `HomeView.homePage()`：布局完成后用 `OnLayoutChangeListener` 首次 `scrollTo(0, restoreScroll)`（等内容高度就绪再滚）；同步 `lastScroll`、`homeScrollY`，`applyAppBarHeight(actualY)` 让 AppBar 直接处于收起高度；`!transforming` 时若 `actualY > topBarCollapsed` 调新的 `hideFabImmediately()`。
- `MainActivity.hideFabImmediately()`：直接置 `fabHiddenByScroll=true`、`translationY=高度+24dp`、`alpha=0`、不可点（不再播位移）；container 收尾按 `hideFabAtEnd` 选择 `hideFabImmediately()` / `resetFabScroll()`；收拢 callback 里 `fab.alpha` 也在 hide 时保持 0。
- morph 收拢期间 Home scroll listener 不调用 `setFabScrolled`（避免抢 FAB）；恢复滚动时把 `lastScroll` 预置为恢复值，避免误触发隐藏动画。
- 从编辑返回（container 收尾或保存的 `showPage(0)`）不再播列表 stagger（`fromEditorReturn`）；普通切 tab / 换月 / 筛选的 Home 仍从顶部开始并保留 stagger。
- 保存路径（`EditorView.saveEntry` → `showPage(0, FADE_THROUGH)`）也消费同一 pending 滚动值，恢复滚动 + 收起 AppBar/FAB。

真机验证（English / 深色 / 1216×2640，`shots/ret8.mp4`）：
- 滚动到 Recent entries 区域（`Recent entries` y=316；第一行 二食堂·白米粥 y=556–660；第二行 二食堂·鸡蛋炸酱面 y=776–880），点第二行 → `Edit record`（$9.00）→ 返回；
- 返回后 dump bounds 完全一致：`Recent entries` y=316、第一行 y=556、第二行 y=776–880；AppBar 收起为小标题（`Minamo Ledger` 64dp）、底栏出现、FAB 保持隐藏（列表仍在滚动位置）；
- 录屏逐帧：`ret8-f20.png` / `ret8-f26.png` 中黑色 morph 收拢块停在**第二行**（被点的那条），不是第一条；收尾后无残留；
- 未编辑数据；`Home → Stats → Home` 普通切页仍回顶部（未设置 pending），`ret6` / `ret7` 的 FAB 路径验证保持通过。

### 验证
- 纯逻辑 **354 passed**；i18n **428 / used=380**；`check_m3e.py` 0/0；`verify_smoke.ps1` 按要求暂停未重跑；构建 59 源文件 / 213 类 / `MinamoLedger-3.68.apk` 11,056 KB；数据 919 / 0 / 0 / USD 6.703761 未变，恢复 English / 深色 / Home 顶部。

## [3.67] — 2026-12-19 · versionCode 81

### 返回落点偏移的真因：MorphContainer 坐标空间 vs host padding
用户截图里 FAB 下方那块黑色圆角就是收拢动画最后的 `MorphContainer` 黑底（`c.surface`），不是 FAB 阴影。3.66 修了 stale `lastMorphRect`，但仍没修到它：
- `host` 是 `FrameLayout`，有 **top padding = 状态栏 inset**（本机约 **135px / 45dp**；rail 模式还带 left padding）。`MorphContainer` 作为 host 的子视图，它的 `(0,0)` 在 **host 内容区左上角**（窗口 y≈135）。
- `rectInHost()` 返回的是相对 **host 窗口左上角** 的坐标。直接 `morph.setMorph(rect)` 等于把整张裁剪矩形往右下偏一个 padding。
- 实测：FAB 窗口矩形 `y=2217–2384`，返回目标也确实是 `2217–2384`（3.66 的 live FAB 生效），但喂给 setMorph 后画在窗口 `y≈2352–2519` —— 底边比 FAB 低约 135px，正是截图黑块；前进起点同样偏下（只是展开时不易察觉）。
- 修复（`MainActivity.containerTransform`）：
  - 取 `padL = host.paddingLeft`、`padT = host.paddingTop`；
  - `fullRect` 改为 local 坐标 `(-padL, -padT, hostW-padL, hostH-padT)`；
  - 关闭目标 `target = targetHost.offset(-padL, -padT)`，打开起点 `start = startHost.offset(-padL, -padT)`；`lastMorphRect` 仍存 host 坐标供记录行返回复用；插值、圆角、`onEnd` 不变。
  - 前进 / 返回两个方向同时修正；rail 的左侧 padding 一并抵消；host 底部 IME padding 不影响原点。
- 验证录屏（修复后，English / 深色 / 1216×2640）：
  - 普通路径 `shots/ret6.mp4`：`ret6-f20.png` / `ret6-f28.png` 中 FAB 下方不再有黑块；黑底裁剪从全屏收敛到 FAB 本体（`ret6-f10.png` 还在围绕 FAB 收缩），之后才显示底栏。
  - stale 路径（下滑让 FAB 收起 → 立刻点 FAB）`shots/ret7.mp4`：`ret7-f20.png` 同样无残留黑块，FAB 落点正确。
  - 对照修复前 `shots/ret5.mp4` / `ret5-f14.png`、`ret5-f20.png`、用户截图 `shots/user-return-ghost.jpg`：黑块稳定停在 FAB 下方一个状态栏高度，直到 onEnd 才消失。
- 保留 3.66 的 live FAB 落点（`lastMorphFromFab` + 关前 `resetFabScroll`）与返回时序修正（editor 不透明收拢 / FAB 晚淡入 / AppBar 淡入 / Home 行不重播）。

### 验证
- 纯逻辑 **354 passed**；i18n **428 / used=380**；`check_m3e.py` 0/0；`verify_smoke.ps1` 按要求暂停未重跑；构建 59 源文件 / 212 类 / `MinamoLedger-3.67.apk` 11,056 KB；数据 919 / 0 / 0 / USD 6.703761 未变，恢复 English / 深色 / Home。

## [3.66] — 2026-12-19 · versionCode 80

### 返回落点 stale FAB（主因）
- 复现：Home 下滑一点让 FAB 收起（`translationY` 201→238px），在它还在滑动时点 FAB → `open origin=RectF(1001, 2418, 1168, 2585)`（`ty=201.38`，比真实 FAB 低 201px）；按返回后动画朝这份 `lastMorphRect` 收拢，**停在 FAB 下方**。前进方向的起点是用户实际点的位置，所以看起来是对的。
- 原因：3.57 重写 container transform 时把「返回终点」固定为打开时保存的 `lastMorphRect`，丢失了旧版 2.x 的两条修复（`bc58aa9` 对齐真实 FAB、`f8fa1ef` 两方向先复位 FAB 滚动位移）。
- 修复（`MainActivity`）：
  - 新增 `lastMorphFromFab`：从 FAB（或 `origin == null` 回退到 FAB）打开时记 true；
  - `closing` 在 `transforming = true` **之前**先 `resetFabScroll()`（它本来在 transforming 期间会早退），把 FAB 的滚动位移归零；
  - 终点：`lastMorphFromFab` → 用**当前 live FAB** `rectInHost(fab)`；从记录行打开 → 仍回 `lastMorphRect` 原行矩形；`onEnd` 清 `lastMorphFromFab`。
- 实测（临时日志，已移除）：`close beforeReset ty=238 hidden=true fabRect=[1001,2455,1168,2622]` → 复位后 `liveFab=[1001,2217,1168,2384]`；stale `saved=[1001,2418,1168,2585]`；`target` 取 `liveFab=[1001,2217,1168,2384]`，正好是 FAB 布局矩形。普通路径（未滚动）`open origin = liveFab = target = [1001,2217,1168,2384]`。从记录行打开 → 仍回原行。

### New Record → Home 返回动画（3.57 弹簧化后回归）
录屏逐帧定位（`shots/ret.mp4` 修复前 / `shots/ret2.mp4` 修复后；帧图 `ret2-frames-a.png`）：
- **编辑页提前透明 → Home 重影**：3.57 把 alpha 交给 `expressiveFastEffects`，`editor.alpha = 1 - ef` 在第一帧就开始掉；裁剪矩形还很大时 Home 就从编辑页里面透出来（旧 2.x 的「编辑页透出首页」问题在返回方向重演）。现在编辑页保持 **alpha=1**，只在 spatial 收拢进度 **0.60→1** 的末段淡出。
- **FAB 抢动画**：`fab.alpha = ef` 让 FAB 一开始就出现，直接浮在编辑页键盘的 `=` 键上（旧 4377208「FAB 抢动画」回归）。现在 FAB 只在 spatial **0.80→1** 才淡入，落位时才长出来。
- **顶栏提前切走**：`buildPage(0)` 在收拢第一帧就把 AppBar 变成 `Minamo Ledger`，盖住仍在的 `New record` 顶栏（host 之外，不参与裁剪）。现在收拢开始先把 `appBar.alpha = 0f`，spatial **0.25→0.60** 随 `Dec 2026` 一起淡入；`onEnd` 复位 `alpha=1`。
- **列表重新入场**：morph 底下新建的 Home 会播放列表 stagger（22ms×行 + 上浮 12dp），返回结束后整列记录再淡入/上浮一次。现在 `HomeView` 的行入场加 `&& !transforming`（container 收拢期间给最终态）；普通切页 / 进入 Home 仍保留 stagger。
- 改动：`MainActivity.containerTransform(closing)` 的 update 用 spatial 进度分三段（editor fade / FAB / AppBar），`onEnd` 复位 appBar；`HomeView` 行入场判断 `transforming`。不新增 key / token。

### 验证
- 修复前录屏 `ret-f07.png`：Home 文字与编辑页键盘在裁剪矩形里重叠、FAB 已满亮 + `=` 键共存、顶栏已变成 Minamo Ledger；修复后 `ret2-f06.png`：编辑页不透明、顶栏随 Home 淡入、FAB 未出现，`ret2-f10.png`：FAB 仅在裁剪快落到按钮时出现，Home 列表不再重播。
- 回归：编辑已有记录（点行 → Edit record → 返回）回到 Home 正常；Home → Stats → Home 顶栏与列表 stagger 正常；纯逻辑 **354 passed**；i18n 428/used=380；`check_m3e.py` 0/0；**`verify_smoke.ps1` 按用户要求暂停，未重跑**（3.65 为 11/11）；数据 919 / 0 / 0 / USD 6.703761 不变，恢复 English / 深色 / Home。

## [3.65] — 2026-12-19 · versionCode 79

### Hero · 「紧凑左栈 + 右上浮盘」（方案 A）
- 讨论决定：之前「空」不是 padding 不够紧，而是 **56dp 品牌圆盘撑起标签行**，让 15dp 高的标签上下各被逼出约 21dp 空白；金额又被排到圆盘行之后。3.64 的「顶边下移 8dp」只是折中，3.65 从结构上解决。
- **Home / Stats / Reports / Backups 四个主 hero 统一**：卡片改成 `FrameLayout`；左列 `body` 是紧凑栈 **顶 16dp → 标签 → 8dp → 金额**，底部 24dp；56dp 圆盘改为浮在**右上角**（顶 16dp / 右 24dp），**不再参与行高**。标签与金额右侧统一留 `Size.heroOrb + Space.m = 68dp`，不撞圆盘；金额继续走 `autoAmountTxt` / `autoAmount` 自动缩字。
- Home 实测（1216×2640，English / 深色）：hero 高 **143 → 101dp**（300px）；标签到卡顶 **37 → 16dp**；标签到金额 **29 → 8dp**；金额底到卡底保持 **24dp**；圆盘仍 56dp、右上 16dp / 24dp，点击区域不变；金额与后续内容上移约 50dp。外层 top margin 由 3.64 的 20dp 回到常规 **12dp**（卡片顶 743→719）。Home 支出 / 收入选择态（勾 + 描边）、预算圆钮点击、`budgetBlock` 都保留。
- Stats：标签 16dp、金额 8dp 紧随；日期行、日均 / 笔数面板照旧。Reports：标签 / 金额紧凑；`Assets − liabilities` + `All checks pass` chip 行不撞圆盘。Backups：Net assets / 金额 / 账本行正常；圆盘与 info 圆盘风格一致。
- 3.64 的 Chord 改动（Total 移出圆心到标题行胶囊）保留。

### 验证
- 纯逻辑 **354 passed**；i18n **428 / used=380**；`check_m3e.py` 0/0；真机 English 深色四页截图：`shots/home-compact.png`（hero 101dp / 16 / 8 / 24）、`stats-compact.png`、`reports-compact.png`、`backups-compact.png`；`verify_smoke.ps1` 11/11、SelfTest 22 项 PASS；数据未变（919 / 预算 0 / 规则 0 / USD 6.703761），恢复 English / 深色 / Home。

## [3.64] — 2026-12-19 · versionCode 78

### Chord · Total 不再遮丝带
- 去掉 `ChordView` 圆心的不透明色板与「Total / ¥1.1k」文字：丝带现在完整穿过圆心，不再被圆盘截断；圆周节点 / 丝带 / 图例不变。
- Total 改放到 `chordCard` 标题行右侧的 secondaryContainer tonal 胶囊：`Total ¥1.1k`（英文标题 `Accounts × categories` + 胶囊同排；窄屏 / 中文 / 日语均能放下）。卡内其余布局不变，`ChordView` 只保留 graph 字段。

### Home「Expenses this month」hero 顶边距（按反馈第二版）
- 3.64 最初尝试把标签与 56dp 品牌圆盘**顶端对齐**（顶 padding 16dp），但反馈说标题位置更奇怪、不如原来；因此**撤回顶端对齐，恢复标签与圆盘垂直居中**。
- 最终只动 Home 卡片顶边：顶部 padding **24→16dp**，同时把卡片外层 top margin **12→20dp** 补回来——标签 / 圆盘 / 金额的**屏幕位置不变**（实测 orb 790→791、label 851→852、amount 981→982，差值是 1px 像素取整），但卡片顶边下移 8dp、顶边到标签的空白 **44→36dp**；hero 高度 **150→142dp**，卡片底到金额底仍 24dp。月度条到卡片外间距 12→20dp。
- Stats / Reports / Backups 的 hero 完全恢复原布局（24dp 顶 padding、居中），不跟着改。用户若还想让标签更贴顶，可以继续把顶 padding 降到 12dp + 外层 margin 24dp（内容仍不动），但 16dp 是 M3E 常规内边距下限，先停在这里。

### 验证
- 纯逻辑 **354 passed**；i18n **428 / used=380**；`check_m3e.py` 0/0；真机深色：Home hero（`shots/home-hero3.png`）、Chord（`shots/chord-total.png`）截图核对；`verify_smoke.ps1` 11/11、SelfTest 22 项 PASS；数据未变（919 / 预算 0 / 规则 0 / USD 6.703761），恢复 English / 深色 / Home。

## [3.63] — 2026-12-19 · versionCode 77

### Stats · 「更多视角」四张图
- 在原有趋势卡之后新增 **More views / 更多视角** 区块，一个 M3E connected button group 在四张图间切换（选中项存在 `MainActivity.statsChartMode`，换周期 / 筛选 / 切页回来仍保留；切换只重绘 tab 与卡片显隐，不重走整页、不跳滚动位置）。四张全部原生 Canvas 自绘，不引入任何图表库。
- **Sankey · 资金流向**（`SankeyView`）：付款账户（左）→ 支出分类（右）。源取金额 top 3 + `Other +N`，目标取 top 4 + `Other +N`；节点/条带宽高正比金额，节点旁显示名称与金额，条带按目标分类着色。只画**纯支出凭证**（借方全是叶子费用科目、贷方全是资产 / 负债 / 权益），多腿拆分类按腿精确分叉；多来源 / 多目标按腿顺序贪心分配，源与目标总数严格守恒。节点至少留 32dp 标签高度，小节点不叠字（3.62 的 `SplitLedger` 多腿数据可直接出图）。
- **Chord · 账户 × 分类**（`ChordView`）：同一批纯支出流画成圆形：左半圈账户、右半圈分类，丝带连接并随目标分类着色；圆心盖住穿心丝带显示 `Total`，下方两栏图例列全部节点与紧凑金额（避免窄屏圆周文字碰撞）。
- **Heatmap · 星期 × 分类**（`HeatmapView`）：行 = top 4 支出分类 + `Other +N`，列 = Mon…Sun；每格是实际发生在该星期的金额，颜色在 `surfaceContainerHigh → primary` 间按 √(v/max) 5 档渐变，非零格内写紧凑金额（1.1k / 333 / 8.9 / 0.01），按背景亮度在 `onSurface` / `onPrimary` 里选对比更好的字色；底部 `Less … More` 色阶。空白格用 9% `onSurfaceVariant`，保持零值比低金额更轻（修过一次 Canvas `alpha` 覆盖导致空白格发亮的 bug）。
- **Radial Bar · 星期支出**（`RadialBarView`）：周一到周日七圈（外→内），弧长相对**花费最多的一天**（最多 320°、圆头），颜色 `primary → tertiary` 渐变；中心显示峰值星期、占比、区间合计；下方 4×2 周几 + 金额图例。没有再做一份「分类占比」径向柱——那会与已有 donut 重复；这里讲「哪一天花得最多」。
- 口径：四张图都使用当前 Stats 的**区间 + 维度筛选**，数据从当前 `exp`（`recordsIn` 非收入记录）映射回 `Entry` 后由新增纯逻辑 `StatsCharts` 计算：
  - `expenseFlows`（Sankey / Chord）只收纯支出凭证；FX 换汇带损失这种同时借资产账户的凭证不进入账户→分类流（仍进入 heatmap / radial 的费用腿），工资 / 转账 / 货基申购无费用腿也不进入——因此这两张图的合计可能小于 hero 支出；
  - `expenseSlices`（Heatmap 行）/ `expenseHeat` / `expenseByWeekday`（Radial）按叶子费用科目计，和现有支出总额同口径（含 FX 损失费用腿）。
  - 新增 `StatsCharts.kt`（纯 Kotlin，10 项 JVM 断言：拆分类两段流、信用卡来源、多来源分配守恒、salary / fund / FX 排除、slice / heat / weekday 合计）与 `StatsChartViews.kt`；`RevealableChart` 接口统一 donut / trend / 新图（新图卡片按现有 Stats 入场队列做卡片级 reveal）。

### 验证
- 真机 English / 深色 + English / 浅色，Month / Year；四 tab 一一截图核对（`shots/stats-sankey2.png`、`stats-chord2.png`、`stats-heat2.png`、`stats-radial2.png`、`stats-light-*.png`）；换到 Year 后仍保持 Chord 选中；Week 无支出时沿用原空状态；测试数据未变（919 条 / 预算 0 / 规则 0 / USD 6.703761），测试完恢复深色与 English。
- 纯逻辑 **354 passed, 0 failed**；i18n 四语 **428 / used=380**；`check_m3e.py` 0/0；`verify_smoke.ps1` 11/11、SelfTest 22 项；构建 59 源文件 / 212 类 / 11,048 KB（以最终 3.63 构建为准）。

## [3.62] — 2026-12-19 · versionCode 76

### 多腿分录（拆分记账）
- **为什么之前不能**：数据层早就是复式 `Entry → List<Posting>`，`Ledger.validate` 接受任意多腿，CSV 导入也有 3 腿回导测试；但**编辑器**只会按 支出/收入/转账 + 折扣/退款/手续费 生成固定的两腿（或特殊三腿），`Record` 投影 / 统计也只取第一条损益腿，编辑 3 腿凭证会被单腿表单截断。所以不是账本不能多腿，而是没有通用的分录入口与正确的展示口径。
- **入口保持克制**：默认仍是原来的单腿表单（金额 → 分类 → 账户，内置键盘）。只有展开记账页「更多」才出现 `拆分为多腿 / Split into multiple legs`（四语），日常路径不变。
- **多腿编辑器**（`SplitEditorPage` + `SplitLedger`，新增 57 源文件 / 195 类）：
  - 每腿：科目 / 账户（所有叶子账户，含损益 / 资产 / 负债 / 权益，带类型标注）、金额、借 / 贷；可「添加一腿」，≥3 腿时每腿可移除。
  - 外币腿可单独填**原币金额 + 该腿汇率**；行内显示 `≈ 本位币`，缺汇率会单独报错。这样换汇可按账面汇率记外币腿，再用损益科目吸收汇兑差。
  - **实时校验**：`SplitLedger.check` 严格按 `Posting` 符号 / 汇率折算后计算借方合计、贷方合计与差额；hero 显示合计与状态胶囊，行下方另有实时横幅。`缺科目 / 金额≤0 / 缺汇率 / 借贷不平 / 腿数<2` 时 **Save 禁用** 并显示具体原因；全部通过才可保存。
  - 从单腿草稿进入时自动带入金额 / 分类 / 账户 / 汇率（外币按原币金额 + 基期折算拆分）；金额为空时也保留账户骨架，由多腿页提示补全。
  - 能无损还原成单腿凭证时显示 `切回单腿`（用单腿工厂重建 postings 逐项比对后才显示）；复杂凭证不提供，避免静默丢腿。
  - 日期 / 时刻 / 项目 / 商户 / 标签 / 备注沿用原编辑器；日期、维度、标签变更走重建时保留多腿草稿。备注 / 汇率用系统键盘（无内置金额键盘冲突）；金额用现有 `AmountPad`。
- **已有凭证的往返**：`SplitLedger.fromEntry` 保留每腿借贷方向、原币金额、币种与汇率快照；`openEditor` 用 `isSimple` 判定——3+ 腿、两条损益腿、非标准符号等直接进多腿编辑器，简单 2 腿（含外币）仍进原表单。顺带修复单腿外币凭证编辑时 hero 误显示本位币金额（应为原币 `$12.00`）。

### 列表 / 统计 / 详情口径
- `Record` 新增 `parts`（损益腿拆解）；`Store.project` 把**所有**损益腿并成一行：支出优先（与 `kindOf` 一致），`amount` = 各腿之和，`parts` 记科目 key / 金额 / 显示名；单账户外币仍按原币显示，多账户 / 多币种按本位币合计显示。
- 首页行：拆分类显示 `Split · N categories / 拆分 · N 项`，第二行列出科目名；日合计 / 月合计从 postings 汇总，测试中拆 60+40 显示 -¥100、日头 -¥100。
- 统计：`StatsView` 按 `parts` 分科目计入环形图与分类卡（Food +60 / Transport +40 / Other +50 实测正确）；预算按 postings 统计本来就不受影响。
- 详情 `HomeDetail`：多腿凭证 hero 金额取所有损益腿之和、标题列多个科目；明细卡新增 `Legs` 块，逐腿显示 借/贷、账户、本位币金额、外币原币。

### 验证（真机深色 + English，测试 DB 已还原）
- 拆消费：Food 60 借 + Transport 40 借 / Cash 100 贷 → 实时 60→输入 100→加腿缺失提示→Transport 40→`✓ Debits = credits` → 保存；首页行 `Split · 2 categories` / `Food + Transport` / -¥100，月支出 1070.79→1170.79，日历 -100，统计 Food +60 / Transport +40；重开该行正确回填 3 腿。
- 工资分账户：Income Salary 8000 贷 / Cash 3000 借 + Bank card 5000 借；实时校验先 `Unbalanced — off by ¥5,000.00`，补腿后平衡；保存后首页 Income +¥8,000.00，DB postings 为 3 腿。
- 换汇损失：Bank card 7150 借 + ICBC Visa Dollars $1,000 @7.2 贷（≈¥7,200）+ Other expense 50 借；实时先 `off by ¥446.24`，改汇率 7.2 后 `off by ¥50.00`，补损失腿后平衡；保存后支出 +¥50；DB：`715000 CNY / -720000 orig -100000 USD rate 7200000 / 5000 CNY`，严格平衡。
- 界面路径：加腿 / 删腿 / AmountPad / 账户选择 / 每腿汇率 dialog / 借贷方向 / 返回单腿（$12 USD 拆再切回仍为 $12 @6.7038）/ 单腿外币编辑（$12.00，非 ¥80.45）全部实测。
- 纯逻辑 **344 passed, 0 failed**（新增 34 项 SplitLedger：四类场景、校验、fromEntry、isSimple、simpleDraft）；i18n 四语 **412 / used=363**；`check_m3e.py` 0/0；`verify_smoke.ps1` 11/11、SelfTest 22 项 PASS；schema 仍为 14，不迁移。

### 已知边界
- Sprouts CSV 的单行/转账模型无法无损表达「无损益腿的 3+ 腿纯资产调拨」（如货基申购由两个账户出钱）；有损益腿的多腿（工资 / 拆分类 / 赎回带收益 / 换汇带损益）按现有 `rowsOf` 可导出回导（subject 取第一损益腿，其余腿为 account 行）。纯 2 腿转账仍正常。
- 项目 / 商户维度在多腿模式下是整张凭证级：统一挂到所有损益腿（不逐腿选维度）；标签仍是凭证级。
- 逐腿同一账户可重复出现，不自动合并；总账仍严格平衡。多币种腿的原始币种换算不匹配任何现有账户时由用户选账户与汇率，不自动建账户。

## [3.61] — 2026-12-19 · versionCode 75

### 首页日历收起态：垂直留白对齐
- 3.60 补了星期表头，但收起面板 80dp 的垂直分配仍是「上 4dp / 下 24dp」：日期下面预留了 **16dp 空金额槽**（锚点周恰好没有每日净额时也没有内容）+ 行底 4dp + 面板底 4dp；上边界→表头只有面板 4dp，所以看着上轻下重。
- 修复：
  - 锚点周**没有任何非零每日净额**时走 compact 周条：不画金额槽，日号在 40dp 触达格里垂直居中；内容 padding 上 8dp / 下 0dp。最终「面板上边界→星期表头 = 12dp」「星期表头→日期 = 12dp」「日期→面板下边界 = 12dp」。
  - 锚点周**有每日净额**时仍显示「日号 + 金额」两行；去掉行底 4dp，内容 padding 上 4dp / 下 4dp。最终表头距上边界 8dp、金额距下边界 8dp；选中胶囊仍占满 40dp 触达高度。
  - 两种形态面板总高都是 **84dp**（3.60 为 80dp），换月 / 筛选 / 选日导致有无金额切换时高度不跳；`collapsedHasAmounts()` 与 `dayCell.hasData` 用同一口径（`net != null && != 0`）。
  - 展开态 / 收起动画不变（overlay 目标高度随 `collapsedContent()` 实测 84dp）；日期点击、选中、Today 强调不变。
- 真机实测（uiautomator，1216×2640）：无金额周 panel `[84,1671][1132,1921]` 高 250px=84dp；Sun 顶部 1707（离面板顶 36px=12dp），日期 13 底部 1885（离面板底 36px=12dp），Sun 底 1778→日期顶 1814=36px=12dp。选 Dec 1（有金额周）后：Sun 顶 1814（离面板顶 24px=8dp），-404 底 2016（离面板底 24px=8dp），选中日胶囊 40dp；再点 Dec 1 清掉筛选，恢复无金额周。

## [3.60] — 2026-12-19 · versionCode 74

### 首页日历收起态
- 收起态在日期行上方补回 **星期表头**（Sun…Sat / 日…六 / 日语 / 拉丁语随 `week_*`），不再是一排没有上下文的 `13 14 15 16 17 18 19`；仍保留本周净额胶囊、今天主色强调、有金额的格子显示净额。
- 面板仍为 `surfaceContainerHigh` 16dp 内嵌块 + `surfaceContainerLow` 28dp 外卡；收起 / 展开内容共用 `collapsedContent()` / `weekHeader()`，高度增加一行 24dp 星期槽，Recent entries 仍能在一屏内看到。

### 日历收起动画（根因 + 修复）
- 旧实现：收起时保留**整月**内容，把 `body` 高度从整月缩到锚点周一行；因为裁切从下往上，画面先显示表头+第 1 周，缩到最小时才 `buildBody(false)` 换成锚点周（如 13–19）→ **结束时内容突然跳一下**。
- 第一次修复尝试（透明 overlay 淡入）在录屏逐帧检查时发现：overlay 自己 alpha <1，下方整月日期 / 金额会透上来，出现**重影**（`shots/cal-frames`，已废弃）；因此最终方案：
  - 在 `panel`（改为 `FrameLayout`）上叠加一层**不透明** `surfaceContainerHigh` 色板，里面是「星期表头 + 锚点周」的收起态快照；
  - 色板始终 alpha=1，盖住顶部旧内容；只对色板里的内容做 `effects default` 淡入 + 4dp 上移；同时 `body` 高度用 `spatial default` 弹簧卷起，下面尚未收完的整月行依然可见；
  - `onEnd` 同帧把 `body` 换成与快照完全一致的收起内容、复位高度并移除 overlay，不会跳变；overlay 在动画期间吞掉日期点击，避免误选正在消失的日期；
  - 快速连点：`renderBody` 开始先 cancel 旧 animator、移除上一轮 overlay；展开 / 收起任意中断都从当前高度继续。
- 录制验证：`screenrecord` 10fps 逐帧看收起（`shots/cal-collapse2.mp4` / `cal-collapse2-sheet.png`）：不再有结束时跳行；不透明色板下无重影；收起、展开、4 连点后状态都正确；深色下正常。

### 验证
- 构建 55 源文件 / 185 类；纯逻辑 310 passed；i18n 389 / used=340；`check_m3e.py` 0/0；`verify_smoke.ps1` 11/11、SelfTest 22 项 PASS（中文跑完恢复 English）；数据未改（919 / 预算 0 / 规则 0 / USD 6.703761）。

## [3.59] — 2026-12-19 · versionCode 73

### 汇率 / 折算对话框重做（Editor）
- 旧版只有一个 `Rate: 1 $ = ? ¥` 输入框；现在提供两个 M3E connected group 选项：
  1. **填写汇率**（Enter rate）：`1 $ = ? ¥`，输入后实时预览 `$12.00 → ¥80.45` 与当前汇率；
  2. **填写本位币金额**（Enter base amount）：`$12.00 = ? ¥`，填本位币总额后自动反推 `折算汇率：1 $ = 8.333333 ¥`。
- 模式切换会互相换算：从汇率切到本位币用当前外币金额预填；从本位币切回汇率会反推；**只切换不改值不会因 2 位小数回算而丢掉原汇率精度**（6.703761 不会漂成 6.704167）。
- 输入为空 / 0 / 非法：`MdDialog.positiveGuard` 拦截保存，对话框保持打开并就地显示 `请输入大于 0 的金额`；外币金额为 0 时本位币模式提示先在记账页输入金额（汇率模式仍可只保存汇率）。
- 新增 6 个四语 key；字段统一 56dp M3E 胶囊字段；打开时自动聚焦并弹系统输入法（`SOFT_INPUT_STATE_ALWAYS_VISIBLE` + `postDelayed showSoftInput`），关闭后恢复之前的内置键盘。

### 编辑页显示 bug（双键盘 / 保存后布局错位）
- 原因：记账页原本显示内置键盘；打开带 `EditText` 的对话框（汇率 / 新建标签 / 新增项目 / 新增商户 / 时间）时，系统输入法弹出后**两套键盘并存**，窗口被 IME 顶起，编辑页滚到「Save 贴到状态栏、下方大片空白」的怪异状态（用户截图）。保存汇率时还在对话框 + IME 未收完时调用 `showPage(3, NONE)` 整页重建，新 editor 被旧的 IME inset 压扁。
- 修复：
  - 新增 `EditorPage.hideKeypadForDialog()`：打开这些对话框前立刻收起内置键盘（取消防抖 / 复位高度 / `hideKeyboard`），并记录是否原本可见；对话框关闭后 `restoreKeypadAfterDialog()` 用 spring 恢复。
  - 汇率保存改为**原地更新**：只改 `rateValueView` 与 `refreshAmount()`（外币参考值），不整页重建，保留滚动位置 / 分类 / 账户；`rateValueView` 随每次重建重置。
  - `MdDialog` 关闭后 `requestApplyInsets()` 重发一次 insets，修复标签 / 维度新增后重建时 host 残留 IME padding 的风险。
  - `pickTime()`、`askDimensionName()`、`askTags()` 新建标签都先让位内置键盘；时间 / 维度取消时恢复键盘。
  - 真实链路复测：`$12` → USD 账户 → 汇率行 → 弹窗（系统键盘自动出现，内置键盘不再显示）→ 切本位币 → 改 100 → 保存：汇率行原地变 `1 $ = 8.3333 ¥`、hero 变 `≈ ¥100.00`、页面滚动位置不跳；取消后内置键盘恢复；非法输入拦截留在弹窗；新建项目后页面布局正常（无压扁 / 空白）。

### 验证
- 纯逻辑 310 passed；i18n 四语 389 / used=340；`check_m3e.py` 0/0；SelfTest 22 项、`verify_smoke.ps1` 11/11 PASS（中文跑完恢复 English）；测试用 DB 已还原（919 条 / 无预算 / 无规则 / 原汇率 6.703761）；App 语言恢复 English。

## [3.58] — 2026-12-19 · versionCode 72

3.57 发布后的两个回归修复。

### 输入框高度
- 修复 “New book…” / “Rename this book…” / 汇率编辑 / 周期规则 / 筛选搜索 / 账户·科目·维度·标签重命名里的输入框塌成一条细线：
  - 原因：`EditText` 先设 `minHeight = 56dp`，再 `setSingleLine(true)` / `isSingleLine = true`，内部 `setLines(1)` 把 `mMinMode` 切回 LINES，之前的高度被重置（Android TextView 的行为）。
  - 修复：把 `minHeight = dp(Size.textField)` 移到 `setSingleLine(true)` 之后（`MainDialogs.fieldInput`、`AccountsPage.styleField`、`RatesPage.rateInput`、`RecurringPage.field`、`FilterSheet` 搜索框）；统一为 56dp M3E 胶囊字段。
  - 真机实测：`New book…` EditText bounds `[142,1276][1073,1443]`（167px ≈ 56dp），FilterSheet 搜索 `[71,1234][1145,1401]`、周期表单 4 个字段均 167px。
  - 其余多行备注（Editor / AmountPad）本来就不走 `setSingleLine`，保持 auto-size 多行；时间选择器的数字框由容器定高，不受影响。

### 页面过渡残留叠加
- 症状：从 Reports 切到 Settings（以及其它快速切页）时，Settings 直接叠在 Reports 上；其它页也偶发类似“旧页还在下面”。
- 原因：页面过渡期间旧页会延迟移除（最长 ~660ms）；过渡中用 `host.getChildAt(0)` 取 “旧页”，快速连点时它其实是更早的旧页，于是真正的当前页永远不会被移除，成为僵尸页。
- 修复（`MainActivity`）：
  - 引入 `pageView` 作为唯一“当前展示页”，不再用 child index；新跳转前 `cancelPageTransition()` 取消旧 animator / appBar fade、移除所有非 `pageView` 子视图并复位保留页；
  - 旧页移除改由新过渡 `runSprings` 的 `onEnd` 驱动（不再 `postDelayed`），被取消的过渡不会误删；
  - fade-through 也给新页铺 `c.surface` 不透明底（不再只在 shared-axis 铺），杜绝淡入期透出旧页文字；
  - container transform 也接上 `pageView`（开启 → editor；关闭 → 新 home），并在开始时先清理页面过渡；
  - `MotionSpec` 旧 `enter/exit/pageOut/pageIn` 时长 API 已不再用于页面切换，全部显式 `M3ESpring`。
- 回归测试：
  - Reports→Settings：UI dump 只剩 Settings（`reports=0, settings=3`）；
  - Settings→Reports→Settings 与 Settings→Reports→Settings→Reports→Settings 连点：只剩最后目标页；
  - Reports→返回：只剩 Home；
  - Home→Reports→Settings→Home→Stats 五连点：只剩 Stats；
  - Settings→Accounts（shared-axis slide）→返回：只剩 Settings，无僵尸 Accounts；截图 `shots/stress.png`。
- `verify_smoke.ps1`：Self-Test 在滚动后先等 700ms、重新取一次「版本 *」节点中心再长按（两颗 fling 惯性可能让旧坐标落空，属脚本稳定性，不是功能回归）。

### 验证
- 纯逻辑 310 passed；i18n 383 / used=334；`check_m3e.py` 0/0；构建 55 源文件 / 183 类 / `MinamoLedger-3.58.apk` 10,984 KB。
- `verify_smoke.ps1` 11/11 PASS（临时中文 → 恢复 English）；SelfTest 22 项 PASS；数据 919 / 预算 0 / 规则 0；English 已恢复。

## [3.57] — 2026-12-19 · versionCode 71

**全项目 Material 3 Expressive + 物理弹簧动效 + Minamo Drop 品牌 + MIT License。** 仍无 Gradle / AndroidX / Compose；所有界面继续用 framework View 手写。

### 全 App M3E 重构
- 统一设计系统（`docs/M3E_NOTES.md` 改为**强制规范**）：
  - 每屏一个 `primaryContainer` hero（非对称 48/48/16/48 或 32/16）；辅助结论用 `secondaryContainer` / `tertiaryContainer` tonal 卡；
  - 页面分组卡 28dp `surfaceContainerLow` + 16dp `surfaceContainerHigh` 内嵌面板 / 分段行；section = primary 4×20 竖条 + TitleLarge emphasized；
  - **emphasized 字重修正**：Display / Headline / TitleLarge → 500，TitleMedium / TitleSmall / Label* → 700，Body emphasized → 500；不再一律 700；
  - 设置页四组改为分段列表 + 40dp tonal 图标井，新增「偏好 / 账本管理 / 数据」分组标题；About 保留品牌卡；
  - 首页：本月支出非对称 hero、月切换 / 日历 / 记录列表分段化、只读详情与空状态带 Minamo Drop 水印；
  - 统计：总支出 hero + 环图 / 趋势 / 分类分段行；环图 sweep 与柱状增长接入 M3E reveal 弹簧；
  - 记账页：金额 hero、收支 connected button group、分组表单、全圆输入框、M3E chips、按钮工厂化 Save / Delete、keypad 弹簧按压；
  - 账户 / 周期 / 流水 / 汇率 / 备份：28dp 组卡、分段行、M3E 动作按钮；Backups 当前状态提升为 hero；空状态统一水印；
  - Dialog / BottomSheet / DatePicker / TimePicker / FilterSheet / MoreSheet / RightPane：M3E 标题 / 动作层级、48dp 日期格与箭头、全圆字段、connected group、spring slide / scale。
- 组件：新增 `m3ConnectedButtonGroup`（2dp gap / 圆外端 8dp 内角 / 选中 morph 成 FULL pill，取代基线 segmented）；实现 `m3Card` 28dp 与 M3E section header；`m3InputChip` 未选 12dp、选中 FULL，关闭用 Rounded `ic_close`；`m3Button` 20dp icon + LabelLarge 700；新增 `pressMorph`（FAB 按压缩放 + 圆角 16→20dp）；`m3ListItem` / `m3CheckRow` 等基线组件降级或按页面替换。
- 导航 shell：flexible navigation bar 64dp（56×32 指示器）、active label `secondary` 700、active icon 换 filled 变体；rail 同步语义；pageBottomInset 124 / FAB bottom 70；TopAppBar 滚动时背景 `surface` → `surfaceContainer`，副标题 TitleMedium 500。

### 动效：M3 Expressive spring（不再是 cubic-bezier 时长表）
- 新增 `Spring.kt`（纯 Kotlin）：`M3ESpring` expressive / standard 的 fast / default / slow spatial + effects 令牌；`SpringCurve` 以闭式阻尼响应 1ms 采样；`SpringInterpolator` 接入 framework。
- `Motion.kt` 重写：`MotionSpec.runSprings` 同时驱动 spatial（可过冲）与 effects（ζ=1 不过冲）；`spatial` / `effects` 快捷入口；减少动态效果直接落终态；**修复系统动画倍率被双乘**（不再手动乘 `ANIMATOR_DURATION_SCALE`）。
- 迁移：页面 fade-through / shared-axis（旧 fast spatial + fast effects / 新 default spatial + default effects）、Dialog、BottomSheet（+ drag release）、keypad、nav / rail、FAB 滚动、导航指示器、press scale / pressMorph、同 tab 脉冲、列表 stagger、日历 chevron、图表 reveal、时间 / 日期切换。
- 旧 `Motion.emphasized* / standard* / SHORT/MEDIUM/LONG`、`OvershootInterpolator` 与页面里的裸 duration / interpolator 全部删除；新增 `tools/check_m3e.py` 守卫。
- 编辑页 ↔ 首页接回 **`MorphContainer`**：目标页按最终尺寸布局，clip rect + 圆角从来源记录行 / FAB 展开到全屏（返回反向收回），spatial 弹簧驱动裁剪、effects 驱动内容 alpha；不再是整页缩放。

### 图标与品牌
- `tools/fetch_material_icons.py` 改为 **Material Symbols Rounded**（weight 500；选中 `FILL=1` / `wght500fill1`）；重生成全部 `cat_*` / `ui_*` / `ic_*`，新增 `_line`、`_fill` 成对资源；固定图标不再手写旧 Material Icons 路径（`ic_filter` 由漏斗改为 `filter_list`，`ic_settings` 由 tune 改为 settings 齿轮，`ic_stats` 用 bar_chart，Reports 用 balance）。
- 语义不再一图多用：预算=`ui_budget`、账户=`ui_accounts`、周期=`ui_recurring`、账本=`ui_books`、备份=`ui_backups`、清空=`ui_delete_forever`、流水=`ui_vouchers`、Changelog=`ui_history`、回收站=`ui_delete`、GitHub=`ui_open_in_new`；状态改用 `ui_check_circle_fill` / `ui_error_fill`。
- 分类重映射：`transport→commute`、`fun→interests`、`bonus→redeem`、`other→more_horiz`、`other_in→payments`；首页徽章 / 选中 chip = filled，未选 chip = outline。
- **Minamo Drop · 一滴 · 二重波**：新应用图标（靛蓝→水青渐变 + 浅水圆盘 + 靛蓝 bead / 双涟漪；无 ¥、无文字；monochrome 同几何）；`brand_minamo_mark.xml` 动态色 mark 用于 About 品牌圆盘、Reports hero orb、空状态水印、小组件品牌行；About 写 `kioku-no-minamo · 記憶の水面`；`AppInfo.AUTHOR = "kioku-no-minamo"`；preview SVG 更新。

### License / 文档 / 品牌归属
- 新增 MIT `LICENSE`（© 2026 kioku-no-minamo）；`legal/Apache-2.0.txt`、`legal/OFL-1.1.txt`、`THIRD_PARTY_NOTICES.md`、`res/raw/third_party_notices.txt`；App 内「关于 → Licenses」可查看；About caption 改 `Open source · MIT License · Licenses`（可点开）。
- README / HANDOFF 重写：删除过时 44 行版本表、失效 remote / SSH 运维信息、旧图标 / 旧字体 / 旧构建数字与不再成立的限制；HANDOFF 从 66KB 压到可交接的现状版；`M3E_NOTES` 重写为强制设计规范（含 spring 令牌表与反模式）；`COPY_STYLE` 明确 record/entry 分工、品牌名不翻译、法务文本例外，并清掉英文 you/your 三处。
- `Changelog.kt` 注释修正（中 / 英 / 日 + 拉丁回落英文）；版本 3.57 / versionCode 71。

### 验证
- 纯逻辑：310 passed, 0 failed（297 + 13 项 SpringCurve：令牌、过冲 / 不过冲、settle、缓存）；i18n `zh=en=ja=la=383 / used=334`；`check_m3e.py` hard failures 0 / warnings 0。
- 构建：55 源文件 / 183 类 / `MinamoLedger-3.57.apk`（10,984 KB）。
- 真机（1216×2640，ColorOS / Android 16）：装机、SelfTest 22 项、`verify_smoke.ps1` 11/11（临时中文 → 恢复 English）；浅 / 深色、英文 / 中文逐页截图（Home / Stats / Reports / About / Editor / Accounts / Backups / Rates / More / Filter / Date / Time / Licenses）；MorphContainer 编辑页展开 / 收回、FAB 长按 More、日期 / 时间选择器、许可证对话框均逐项点过；数据恢复 919 条 / 无预算 / 无规则。

## [3.56] — 2026-12-19 · versionCode 70

**M3 Expressive 视觉重做**：Reports 的信息层级 + 设置 → 关于的品牌 / GitHub 区。仍然手搓 framework View，不引入 AndroidX / Compose。

### Reports
- 主结论 **净资产**：`primaryContainer` + 非对称大圆角（TL/TR/BL 48dp、BR 16dp）+ `DisplayMedium` 强调字重大数字（自动缩字）+ `tertiaryContainer` 强调圆盘；底部一行放公式与「全部校验通过 / 需要检查」内联状态
- **试算平衡** / **会计等式**：不再是「同级 section 标题 + 同款白卡」。二者是自带标题、`secondaryContainer` / `tertiaryContainer` 的 32dp 大圆角体检卡：
  - 试算平衡先给 Debits / Credits 两列大数字，再给差额条；
  - 会计等式先给 `Assets − liabilities = Equity + surplus` 的并排对照，再把 6 个明细压成 2 列小网格
- **账户余额**：`surfaceContainerLow` 外层 + `surfaceContainerHigh` 下沉明细面板；组头 = type 色点 + `TitleMedium` 强调标题 + `HeadlineSmall` 大号小计，下方 account count / 本位币折算说明；组间留白加大
- **按币种**：沿用同一套下沉面板，不再是孤零零一张白卡
- **Tools**：原「凭证流水」「回收站」两段标题 + 白卡行收成两张并排 tonal 行动卡（`secondaryContainer` / `tertiaryContainer`、32dp 圆角、圆形图标、计数），回收站为空时只展示状态不可点
- 筛选提示改成 `tertiaryContainer` tonal banner；区块标题 = primary 竖条 + `TitleLarge` 强调字重

### 设置 → 关于
- 改为品牌卡：`surfaceContainerHigh` + 28dp 圆角；顶部 `ABOUT` 小标题（primary）+ 版本胶囊（长按仍跑 22 项自检）
- 品牌行 = 真实 launcher 图标（裁成圆角方块）+ `TitleLarge` 应用名；下方正文改 `BodyMedium`
- `Changelog`（tonal）与 `GitHub`（outlined）并排成同一组操作按钮；GitHub 不再显示整条 URL，改为一句 caption「Open source · source code & releases」，URL 只留在 accessibility 描述与点击行为里

### 设计系统（M3E）
- `Shape` 增加 M3E 阶梯：`LPlus 20 / XLPlus 32 / XXL 48`；新增 `Tokens.kt` 的报表 / 关于尺寸 token
- 新增 `Motion.expressiveSpatial`（轻量 `OvershootInterpolator` 近似 spatial spring）+ `MotionSpec.expressiveMs`；`m3Button` 与新的 tonal 行动卡增加弹性按压缩放（尊重系统动画倍率）
- 状态胶囊：成功用当前容器文字色的 10% 状态层 + 勾，失败才用 `errorContainer`；取代原来在 tonal 卡上不协调的实心 chip
- 调研与映射见 `docs/M3E_NOTES.md`；设计来源：[M3 Expressive 官方介绍](https://m3.material.io/blog/building-with-m3-expressive)、[Typography](https://m3.material.io/styles/typography)、[Shape](https://m3.material.io/styles/shape)、[Motion overview](https://m3.material.io/m3/pages/motion-overview/)、[Usability](https://m3.material.io/foundations/usability/overview)

### 验证
- 纯逻辑断言仍 **297 passed, 0 failed**；四语表 `zh=en=ja=la=371`，`used=325`；SelfTest 22 项 PASS、`visible=919/919`
- 真机（1216×2640，ColorOS / Android 16）浅色 / 深色、英文 / 中文截图核对；版本胶囊长按自检、Changelog、GitHub（拉起 GitHub App）、Vouchers 工具卡均逐项点过；回收站为空时不可点

## [3.55] — 2026-12-19 · versionCode 69

**科目自定义排序与隐藏**：不改 schema；复用已有的 `accounts.sort_order` 与 `archived`。顺手修了编辑旧凭证的两个数据正确性问题。

### 账户与科目页
- 科目区加说明；分组行（「支出」/「收入」）固定在每类前面，其后按自定义顺序列可见科目，最后列已隐藏科目
- 点科目菜单：`上移` / `下移`（同类可见项内，越界不显示）、`重命名`、`隐藏` / `显示`；隐藏科目变暗并带 `已隐藏` 标签
- `隐藏` 只影响选择器：历史记录、预算、周期规则、报表、CSV、多账本 / 同步都保留；同一类型至少保留一个可见科目
- 隐藏的科目重新显示时追加到可见列表末尾；`显示 / 隐藏 / 移动` 在 `Db.setCategoryLayout` 一个事务里写回连续 `sort_order`

### 选择器与编辑安全
- 记账页的科目 chip 按自定义顺序显示；新建默认选第一个可见科目，不再默认到已隐藏的科目
- 编辑旧凭证时，若原科目已隐藏，会把该科目临时保留在 chip 行末尾并保持选中 —— 旧版 `refreshCats` 会把它悄悄改成第一项
- 编辑旧凭证时分类从**分录真实的 accountId** 读回，不再从 `Record.category`（`legacyKey ?: "other"`）反推：自建科目编辑后不会变成「其他」
- 编辑旧凭证时付款 / 收款账户也从分录读回：原样点 Save 不会再沿用上一次草稿的默认账户（实测曾把微信支出改到现金）
- 预算设置 / 周期规则选择器按自定义顺序显示可见科目；已设预算 / 已有规则挂在隐藏科目上时，该科目仍保留在选项里，能继续编辑或清零
- 首页按科目预算卡片的顺序跟随科目排序

### 同步与数据
- `bundleJson` 早已带 `sortOrder`；`importBundle` 合并条件补上 `sortOrder`（以及仍比较 name / archived），两台设备之间的排序终于能同步
- **没有 schema 变更**（仍 14）：`sort_order` + `archived` 在 3.24 之前就已存在，旧备份、旧版本同步包仍可导入
- 新增 `CategoryOrder.kt`（纯逻辑）：active / hidden / display / pickerChoices / move / hide / show / ranks / needsSync
- 纯逻辑断言 275 → **297**（+22）；四语 key 357 → **364**，used 315 → **322**

### 真机验证（2026-12-19，ColorOS，Android 16）
- 把「餐饮」下移一位 → 顺序变 交通、餐饮…；隐藏后变暗并带 `Hidden`，收入分组仍固定在收入科目之前
- 新建记账：chip 为 交通、购物、休闲、居住、医疗、教育、其他（餐饮已隐藏），默认选中 交通
- 编辑旧「餐饮 / 微信」支出：隐藏的 餐饮 chip 仍在且选中，WeChat 仍选中；保存后数据库两条腿仍是 account 11 + account 4，现金余额未变
- 预算选择器不再列出隐藏且未设预算的 餐饮；隐藏且有预算 / 周期规则的分支由代码与纯逻辑覆盖
- 测试前的数据库已恢复（排序 / 隐藏 / 编辑均还原到原样，919 条）

## [3.54] — 2026-12-19 · versionCode 68

**桌面小组件**：本月支出 + 预算进度；顺手修了日语界面遗留的旧应用名。

### 桌面小组件（`LedgerWidgetProvider`）
- 3×2 默认尺寸（`minWidth 250dp / minHeight 150dp`），可横向 / 纵向缩放；`RemoteViews` 只用系统控件（`TextView` / `LinearLayout` / `ImageView` / `ProgressBar`），不引入 Gradle / AndroidX / Compose
- 标准 AppWidget 入口：`AndroidManifest.xml` 的 `<receiver>` + `res/xml/ledger_widget_info.xml`；支持 30 分钟周期刷新、放置 / 缩放 / 重启后更新；Android 12+ 用 `previewLayout`，Android 8–11 用随包 `previewImage`（固定样例预览，不含真实账务数据）
- 版面：品牌 + 月份、本月支出大字（随宽度自动缩字号）、预算合计 / 剩余或超支、进度条；未设预算时显示「设置月度预算」入口；超支时进度条与文案转 error 色
- 颜色跟 `AppTheme`：Android 12+ 动态取色（surface / 文字 / 进度条），Android 8–11 用兜底 M3 色；深浅色跟随系统；四语跟 App 内语言（含拉丁语彩蛋）
- 数据口径：抽 `Ledger.budgetMeter()` 纯函数，首页 hero 与小组件共用——按科目设预算时只比较已设预算的科目，未设时回落旧单一月度总额；当月支出仍取整月 `expenseOf`
- 刷新：`goAsync()` + 单线程后台队列（不阻塞主线程、不并发读库），`onResume` / `onStop` 触发刷新；`Migration.run` 加同步锁，避免首次迁移与小组件后台刷新并发重复导入
- 点击整块小组件用不可变 `PendingIntent` 打开 `MainActivity`；Accessibility 合并为一句金额 / 预算摘要

### 遗留修复
- 日语 `app_name` 还是改名前的「コインブック」→ `Minamo Ledger`（3.53 全局改名漏掉的这一处，已同步 AppBar 与小组件品牌）
- 新增 13 条纯逻辑断言覆盖预算口径（空额度、按科目、超支边界、比例限幅）；总数 262 → 275

## [3.53] — 2026-12-19 · versionCode 67

项目改名 **Minamo Ledger**（minamo-ledger，包名 `com.kiokunominamo.ledger`）；修了备注输入法遮住备注与 Save 的 bug；About 里加了 GitHub 链接。

### 改名
- 包名 `dev.m.coinbook` → `com.kiokunominamo.ledger`；源码目录 `app/src/main/java/com/kiokunominamo/ledger/`
- App 名（`strings.xml` 与 `app_name`）→ **Minamo Ledger**；主题 `Theme.Coinbook` → `Theme.MinamoLedger`
- 自检 log tag → `MinamoLedgerSelfTest`、迁移 log tag → `MinamoLedgerMigration`、CSV 文件名 → `MinamoLedger_*.csv`、User-Agent → `MinamoLedger/...`、APK → `MinamoLedger-*.apk`
- 数据文件：`coinbook.db` → `minamo-ledger.db`、多账本 `minamo-ledger-<id>.db`、prefs 名 → `minamo-ledger`、WebDAV 示例 → `minamo-ledger.json`
- 工具链目录 → `C:\ProgramData\minamo-ledger-toolchain`、环境变量 → `MINAMO_TOOLCHAIN`
- 本地目录 / termux remote 路径 → `.../minamo-ledger`；GitHub 仓库 `kioku-no-minamo/minamo-ledger`
- 手机上的旧包数据（919 条）用 root 复制到新包目录并按新文件名改好；自检 919/919 通过

### 输入法不再盖住 Optional note 与 Save
- Android 15+ 强制 edge-to-edge 后 `adjustResize` 不再缩窗口（targetSdk 36）；`host` 的底部内边距一直为 0，点备注弹出输入法后，备注和 Save 都压在键盘下面
- 现在 `OnApplyWindowInsetsListener` 把 `WindowInsets.Type.ime()` 的高度让给 host 的底部内边距（API 35+）→ 页面的 ScrollView 真的变矮
- 输入法刚弹出（0 → 非 0）时编辑页滚到底：备注和它下面的 Save 一起露在键盘之上（新记账 / 编辑同一个 editorPage）

### 设置 → 关于：GitHub 链接
- 新行「GitHub · github.com/kioku-no-minamo/minamo-ledger」，图标 `ui_link`（Material Symbols "link"），点击用系统浏览器打开；没有浏览器则 toast 地址
- `tools/fetch_material_icons.py` 的 UI_ICONS 加了 `link`

### 文档
- README「已知限制」清掉已经过时的条目（备份/恢复、多账本、周期编辑、维度多选、CSV 时刻、自绘键盘）
- HANDOFF §5 的「还开着的缺口」表（3.47 已补上）清空，改成已解决的说明

## [3.52] — 2026-12-18 · versionCode 66

3.43 的遗留查清了：**不是 App 的 bug**，是 `wm size` 模拟宽屏时系统手势拦截区错位，把屏幕底部一条的触摸吃掉了。

- 现象：宽屏（`wm size 2560x1600` / 240dpi）报表面板里点「全部凭证」没反应，`OnTouchListener` 也收不到事件
- 证据：点 y=1356 时 logcat 有 InputDispatcherExtImpl 的 `action_down is in interception region
  {[homegesture_displayid_0][0,1535][2560,1600]}` + SystemUI 的 `NoBackGesture-->Start gesture`；
  把同一行滚到 [1744,1220][2512,1292] 后点它的**上沿 y=1235**（逻辑 y<1255）→ 立刻打开了 Vouchers 面板
- 同一现象在整页报表的同一行、右下角 FAB 上也能复现 → 与报表面板 / 布局无关
- 应用侧没有代码改动（临时加的 OnTouchListener 日志已删）；HANDOFF §8/§9 记了宽屏模拟时避开底部那一条

## [3.51] — 2026-12-18 · versionCode 65

真页面类化最后一块：`MainDialogs.kt` 的 21 个扩展函数变成独立的 `MainDialogs` 类。

- `MainDialogs(act)`：语言 / 本位币切换（`askLanguage` / `askBaseCurrency` / `confirmBaseSwitch`）、
  预算 / 账本（`askBudget` / `askBooks` / `askBookName` / `askSubjectBudget`）、`fieldInput`、
  删除与清空确认（`confirmDelete` / `confirmDeleteById` / `confirmClear`）、`showChangelog`、
  WebDAV（`askDav` / `runSync` / `lastSyncText` / `fmtDateTime` / `davLabel`）、CSV（`exportCsv` / `importCsv` / `writeCsv` / `readCsv`）
- MainActivity 持 `dialogs: MainDialogs`；`confirmDelete` / `writeCsv` / `readCsv` 三个调用点改 `dialogs.`
- 设置页 12 处 `act.xxx()` → `act.dialogs.xxx()`；`EditorPage` / `HomePage` 方法体里裸调用 → `dialogs.xxx()`
- 方法体 `act.run {}`；`fieldInput` / `lastSyncText` / `fmtDateTime` 三个表达式体单独包成 `act.run { … }`
- 至此 **MainActivity 上不再有 `internal fun MainActivity.xxx` 的页面扩展**（除 `HomeHelpers.kt` 的 4 个共用小 helper）
- 真机验过：设置 → 语言对话框、设置 → 更新日志对话框、汇率页 USD 汇率对话框（EditText）、自检 22/22

## [3.50] — 2026-12-16 · versionCode 64

真页面类化第五步：记账表单从 MainActivity 的扩展函数变成独立的 `EditorPage` 类（最大的一块，34 个函数）。

- `EditorPage(act)`：`editorPage()`、键盘 `onKeypad` / `setKeypadShown` / `appendKey` / `refreshAmount` / `segControl` /
  `toAccountRow` / `accountRow`、分类 / 维度 / 标签 / 折扣 / 退款 / 手续费、`pickDate` / `pickTime` / `askRate`、
  `saveEntry` / `saveButton`
- MainActivity 持 `editor: EditorPage`；`buildPage(3)`、`dispatchKeyEvent` 的 `onKeypad` / `setKeypadShown` 改走 `editor.`
- `RightPane` 里两处：`editor.editorPage()`、`editor.numText(...)`
- 方法体 `act.run {}`；草稿字段（`amountText` / `draftXxx`）仍在 Activity——`openEditor` 填草稿、旋转重建、键盘都要用
- 行为不变：手机点行 → 编辑页 → 物理键盘输入 → Esc 返回；宽屏编辑面板都真机验过

## [3.49] — 2026-12-16 · versionCode 63

真页面类化第四步：首页从 MainActivity 的扩展函数变成独立的 `HomePage` 类。

- `HomePage(act)`：`homePage()`、月份条 / 筛选 chip / 列表行 / 日头、选中与详情（`selectEntry` / `clearSelection` /
  `showDetailPane` / `refreshRowPaint` / `setRowHover`）、概况卡片（`statTile` / `budgetCard` / `budgetBlock`）、
  `toggleDay` / `toggleKind`
- 共用小 helper（`monthSwitcher` / `iconButton` / `sectionLabel` / `emptyCard`）留在新文件 `HomeHelpers.kt`，
  继续是 `MainActivity` 的扩展函数（统计页、右栏面板也要用）
- MainActivity 持 `home: HomePage` 实例；4 个调用点改 `home.xxx()`
- 方法体用 `act.run {}` 借用宿主；首页状态字段（月份、筛选、选中、视图缓存）仍在 Activity
- 行为不变：手机点行 → 编辑 → Esc；宽屏点行 → 详情；点结余 tile → 报表面板 都真机验过

## [3.48] — 2026-12-16 · versionCode 62

真页面类化第三步：右栏面板引擎从 MainActivity 的扩展函数变成独立的 `RightPane` 类。

- `RightPane(act)`：`openEditor` / `closeEditor`；编辑面板（`showEditorPane` / `dismissEditorPane` / `editorWidthPx` / `homePaneWidthPx`）；
  二级页面板（`openReports` / `openSecondaryPane` / `showSecondaryPane` / `closeSecondaryPane` / `secondaryTitle`）；
  页面工厂（`ratesPage` / `backupsPage` / `accountsPage`）
- MainActivity 持有 `panes` 实例；方法体用 `act.run {}` 借用宿主成员，面板状态字段仍留在 Activity
- `rateCountText()` 移到 `SettingsPage` 私有方法（它是设置页的文案，不属于右栏）
- 行为不变：手机点行 → 全屏编辑；平板首页 → 编辑面板；设置 → 账户面板；Esc 关闭都真机验过

## [3.47] — 2026-12-16 · versionCode 61

第 3 项三件事：token 收尾、老格式导入建账户带币种、批量拉取加缓存。

### token 收尾
- 全项目 `dp(<字面数字>)` 清零（原来 47 处）：分隔线 → `Size.hairline`、18dp 图标 → `Size.iconSmall`、
  面板宽 → `Size.paneMin / paneMax`、对话框 → `Size.dialogMax / dialogEdge / dialogContentMin`、
  图表 → `Size.donutChart / trendChart / statsChartsMax / legendDot`、面板底边距 → `Size.paneBottomInset` 等
- 新增 `Size.checkbox` / `Size.dateNavPad` / `Size.fieldCompact`；账户页两列阈值 → `Adaptive.accountsTwoColMinDp`
- 只剩一处 `dp(2 * Space.xl)`（由 token 算出来的，不是字面数字）

### 老格式导入：新建账户带上行币种
- `ensureAccount(name, type, currencyIso)` / `ensureAssetAccount(name, currencyIso)`：**只对新建的账户**生效
- Sprouts 外币行（支出 / 收入）和**外币转账的转出账户**：新建账户直接是该行币种，不再建出「CNY 账户装 USD」
- 已有的同名账户不动（它可能已经在用别的币种）；不认识的币种照旧按本位币

### 批量拉取汇率：缓存 + 重试
- 成功结果按本位币缓存到 prefs（时间戳 + iso→micro）；**6 小时内的缓存直接用**，不再打网络
- 网络失败但有旧缓存 → 退回旧缓存，并提示缓存时间；没有缓存才弹错误对话框
- 连接 / 超时异常最多重试 3 次（400ms / 800ms 间隔）；HTTP 错误不重试
- 新文案 `rates_fetch_cached` 四语齐（zh / en / ja / la）

## [3.46] — 2026-12-16 · versionCode 60

修复：设置 → 备份（以及设置 → 汇率）进入页面时，两页的文字叠在一起、像加载卡住。

- **原因**：`SLIDE_FORWARD` 同时做「旧页淡出 + 新页 alpha 0→1 淡入」，而页面根是透明底；
  重叠的那约 150ms 里，旧设置页的文字透在新页下面，看起来一团重影
- **改法**：新页铺不透明底色（`c.surface`），只做 24dp 位移，不再 alpha 淡入；旧页照旧淡出 + 左移
- `SLIDE_BACK`（返回设置）是同一段代码，一起修好；`FADE_THROUGH` / 编辑页容器变换未动
- 真机抓到了修复前的中间帧（`shots/adapt/trans1.png`：Backups 与 Settings 两页文字重叠）

## [3.45] — 2026-12-16 · versionCode 59

真页面类化第二步：设置页从 MainActivity 的扩展函数变成独立的 `SettingsPage` 类。

### 改了什么
- `SettingsPage(act)`：`build()` + 私有 `cardBox` / `cardHeader` / `divider` / `settingRow`
- 行为不变：三列 / 两列 / 单列断点，语言 / 币种 / 预算 / 账本 / 备份 / 同步 / 关于入口照旧（真机验过窄屏与宽屏）
- 仍共享：月份 `month`、各对话框动作（`act.askLanguage()` 等）仍在 Activity / MainDialogs
- 统计页（3.44）、设置页（3.45）已类化；剩下 `HomeView` / `EditorView` / `RightPane` / `MainDialogs`

## [3.44] — 2026-12-16 · versionCode 58

真页面类化第一步：统计页从 MainActivity 的扩展函数变成独立的 `StatsPage` 类。

### 改了什么
- `StatsPage(act)`：自己的 `build()` + 两个私有行渲染（statLine / catRow），不再挂在 MainActivity 上
- 跨页状态（`statsPeriod` / `month` / `dimFilters`）仍由 Activity 持有；渲染 helper（`pageScroll` / `lpw` /
  `monthSwitcher` / `emptyCard` / `sectionLabel` / `money`）还是调宿主——真正的解耦接口留到后面
- 行为不变：月 / 周 / 年切换、环形图、分类明细、趋势图照旧（真机点过 Week / Month 切换）

### 还没做
- `SettingsView` / `HomeView` / `EditorView` 仍然是扩展函数，下一版继续一个一个搬

## [3.43] — 2026-12-15 · versionCode 57

报表 / 凭证进右栏。

### 首页 → 报表
- ≥840dp 点首页的「结余」tile：不再整页跳报表——**报表贴在右栏**（盖住本月概况 / 详情的位置），首页列表留在左边
- 报表面板里试算平衡 / 会计等式**单列**排（面板窄，不再强行并排）；导航轨的整页报表照旧两列
- 返回（面板箭头 / 系统返回 / Esc）只收面板、回首页；窄窗口（<840dp）点 tile 仍是整页报表
- 导航轨的「报表」仍是整页顶层目的地

### 报表 → 凭证
- 整页报表里点「全部凭证」：报表按 reserve 减列留在左边，**凭证贴在右栏**（带返回箭头 + 标题）
- 面板内下钻有来路栈（`paneTrail`）：返回先回上一层面板
- 面板里报表 / 凭证自己的 `showPage` 刷新只重建面板
- 面板内页面的底边距放宽到 96dp（不贴屏幕底）

### 实现
- `SUBPAGES` 扩到 4/5/6/7/8/9；`paneParentOf(p)`：5←0、7←5、其余←2
- 首页做宿主时是 **overlay**（不减列，正好盖住首页右栏）；设置 / 报表做宿主时用 `reserveWidthDp` 减列
- `openReports()` 只给首页结余 tile 用；`paneOpening` 防止内部 `showPage(parent)` 再触发开面板
- 二级页统一 `build(inPane = true)`：报表、凭证也加了 `inPane` 参数

## [3.42] — 2026-12-15 · versionCode 56

账户与科目页拆两列。

### 两列（内容可用宽度 ≥ 520dp）
- **科目和账户各占一列**：左「科目」、右「账户」（账户带余额）；下面的「维度 / 标签」仍然整行
- 判定按**内容实际宽度**：在右栏面板里按面板宽算（1706dp 时面板 576dp → 两列）；
  缩到 853dp（面板 396dp）自动回单列；整页打开时按整页宽度算（667dp 整页 → 两列）
- 没改 3.40 的面板宽度和 reserve 机制，只是面板里的内容排版更紧凑

### 实现
- `AccountsPage.build(inPane, paneWidthPx)`：新增面板宽参数；两列时左右各一个 `LinearLayout`（权重 1，间隔 16dp）
- `RightPane.showSecondaryPane` 把面板宽传进来

## [3.41] — 2026-12-14 · versionCode 55

拆 `MainActivity`：4342 行 → 7 个文件，行为不变。

### 拆法

`MainActivity` 只留字段、生命周期、页面骨架、导航、页面过渡、键盘 / 返回、右侧面板的挂载；
其余按页面拆成扩展函数（同一个类、同一个实例，只是换文件住）：

| 文件 | 行数 | 内容 |
| --- | --- | --- |
| `MainActivity.kt` | 1290 | 壳 / 导航 / 生命周期 / 右侧面板挂载 |
| `HomeView.kt` | 787 | 首页、列表行、月条、筛选 chip、本月概况 |
| `StatsView.kt` | 199 | 统计页 |
| `SettingsView.kt` | 231 | 设置页 + 设置行 / 卡片 / 分隔线 |
| `RightPane.kt` | 211 | 打开编辑 / 右栏面板开关与宽度 |
| `EditorView.kt` | 1189 | 记账表单、内置键盘、维度 / 折扣 / 退款 / 标签 / 日期 / 保存 |
| `MainDialogs.kt` | 553 | 各种对话框 + 导入导出 CSV |

### 细节
- 纯搬家，不改逻辑
- 成员函数 → `internal fun MainActivity.xxx()` 扩展函数；原来 `private` 的字段 / 方法改 `internal`
- `PageAnim` 提到顶层
- 编译器直接抓出了三处 `this@MainActivity` 在扩展函数里变成错的接收者（lambda 里 `this` 是 View），已用局部 `val act = this` 修掉

### 验证
真机：首页详情 / 编辑面板 / 汇率面板 / 手机竖屏逐像素（只差状态栏）、自检 22/22、冒烟 11/11、262 断言、四语 353·310

## [3.40] — 2026-12-14 · versionCode 54

平板：二级页也进右栏（设置 → 账户 / 周期 / 汇率 / 备份）。

### 右栏二级页（≥840dp）
- 从设置点「账户与科目 / 周期 / 汇率 / 备份」：不再整页替换——设置页按「窗口 − 右栏」重排在左
  （3 列自动降到 2 列，2 列降到 1 列），二级页贴在右栏面板里
- 面板自带返回箭头 + 标题；面板里改名 / 新增后的刷新**只重画面板**，左侧设置不动
- 返回（箭头 / 系统返回 / Esc）：面板关闭，设置恢复原列宽
- 窗口变窄（<840dp）：二级页变整页；再变宽又自动贴回右栏
- 其它导航（首页 / 统计 / 报表 / 设置）会先收面板再切页
- **手机不变**

### 实现
- `Adaptive` 增加 `reserveWidthDp`：面板开着时底页按「窗口 − 面板」重新断点，重建后立刻复位
- 四个二级页 `build(inPane = true)`：单列 + 小内边距，不再套 AppBar 的 112dp 顶部留白

## [3.39] — 2026-12-12 · versionCode 53

平板第三步（3 → 2 → 1 的最后一步）：编辑从「居中弹窗」搬进**右栏面板**。

### 右栏编辑（≥840dp）
- 点「编辑」/ FAB：编辑表单贴着屏幕右边出现，宽度 = 首页右栏 + 右侧页边距，**正好盖住详情/概况的位置**
- 列表完整留在左边，可继续滚动浏览；没有遮罩，AppBar 和导航轨也还在
- 表单里改账户 / 类型 → **只重建右栏面板**，列表不动
- 返回 / Esc：面板消失，原来的详情与选中原样回来（不重建首页，滚动位置保留）
- 保存：面板关闭后刷新首页（金额 / 月份变了要重排列表）
- 窗口变窄（<840dp）：自动换成全屏编辑页；再变宽又贴回右栏
- **手机不变**：仍是全屏 container transform

3.37 的居中 modal 被这个面板取代，面板内部还是同一套表单 + 内置键盘。

## [3.38] — 2026-12-12 · versionCode 52

键盘与鼠标：让 WSA / 接了键盘的平板能像桌面应用一样用。

### 物理键盘
- 编辑页：数字、`+ - * / ( ) . =` 直接进金额；退格删字符；**回车 = 键盘上的 `=`**（求值并收起键盘）
- **Esc**：和返回键同一条路——先收面板、再取消选中、再关编辑 modal；对话框里 Esc 也能关（含全屏表单）
- 首页（宽屏）：方向键在列表里移动选中（焦点 = 选中），右栏详情跟着换；回车打开选中项的编辑
- 备注输入框有焦点时不抢按键，交给输入法 / 文本框

### 鼠标
- 行悬停高亮（3.36 已有）
- **行右键**：编辑 / 删除 菜单
- 滚轮沿用系统滚动

### 一个实现上的坑
方向键走的是 Android 的焦点导航：DPAD 的 **DOWN 经常被焦点系统先吃掉**，`dispatchKeyEvent` 只看得到 UP。
所以列表行是 `isFocusable` + 「焦点变化 = 选中」，而不是靠拦键。

## [3.37] — 2026-12-12 · versionCode 51

平板第二步：编辑不再整页盖住列表，改成**居中 modal**（宽度 = 表单列 640dp）。

### 编辑 modal（≥840dp）
- 点「编辑」或 FAB：表单以 640dp 宽的卡片浮在列表上，列表在后面变暗但**仍然可见**
- 卡片高度 = 屏幕 − 64dp（矮窗口 16dp），表单在卡片里滚动；内置键盘仍固定在卡片底部
- 表单里改账户 / 类型会重建编辑页 → **只换卡片**，底下的列表不动
- 返回 / 保存：卡片淡出，回到原来的列表与选中——**不重建首页**，滚动位置和选中都保留
- 旋转 / 改窗口：先重建底页，再把 modal 叠回去
- **手机不变**：仍然是 FAB → 全屏的 container transform

## [3.36] — 2026-12-12 · versionCode 50

平板适配的第一刀：首页从「一条列表」变成「列表 + 详情」。前面几个版本只是排版，这次开始动交互。

### 首页在 ≥840dp 是 list-detail
- 左栏：月份条 + 最近记录列表
- 右栏：默认「本月概况」（支出 / 预算 / 收入结余 / 日历）；**点一行 → 右栏换成详情**
- 详情：金额（外币显示原币 + ≈ 本位币）、日期 / 时刻、账户、商户、项目、标签、备注、折扣，
  操作按钮：**编辑 / 删除 / 返回概况**
- 再点同一行、点详情里的返回箭头、或按返回键 → 回到概况；从编辑页返回会**保留选中**
- 编辑仍然走全屏编辑页（3.37 再搬进右栏 / 居中 modal）
- 鼠标悬停行有 6% 高亮（WSA / 桌面）
- **手机完全不变**：点一行仍然直接进编辑页

### 顺带
- `recordRow` 的点击从「硬编码打开编辑页」改成按 `splitMode` 分流
- 详情面板放进新文件 `HomeDetail.kt`，不再往 3800 行的 `MainActivity` 里塞

## [3.35] — 2026-12-12 · versionCode 49

按「大屏不留白」重排：页面铺满可用宽度，宽屏用多列把空间用掉，而不是居中一条 840dp 的窄栏。

### 普通页不再限制 840dp
- 删掉内容列 840dp 的上限：普通页宽度 = **窗口宽 − 导航轨**，只留左右 16dp 页边距
- 表单（记账页）仍收在 640dp，输入框不跟着拉宽
- AppBar 标题、FAB 跟着铺满后的内容列对齐

### 首页
- 月份条 / 筛选 chip 移进左栏，右栏列表从顶部开始——不再是一条横跨 1500dp 的控件
- 左「本月概况」/ 右「最近记录」两栏随窗口宽度伸缩

### 统计
- 左栏（≤480dp）：口径切换 + 月份 + 环形图 + 趋势；右栏：分类明细
- 环形图不再躺在一张 800dp 宽、中间一个小圆的空卡里

### 设置
- ≥1200dp 排 **三列**（语言 / 数据 | 管理 / WebDAV | 关于），840–1199 两列，<840 单列

### 列表页（凭证 / 账户 / 汇率 / 备份 / 周期）
- 跟着铺满，行变成「左信息 / 右金额」的表格式；手机上布局不变

## [3.34] — 2026-12-12 · versionCode 48

两个宽屏上的收尾：导航轨标签被切掉、首页在大屏上还是单栏。

### 导航轨标签不再被切掉下半截
导航轨单项原来是 72dp：32dp 指示器 + 4dp 间隙 + 12sp 标签 + 上下各 12dp 内边距 = 76dp，
比容器高 4dp；CJK 的 TextView 还带 font padding，实际把「首页 / 统计 / 报表 / 设置」的下半截裁掉了。
单项高度改成 **80dp**、上下内边距 12→8dp，标签完整显示；字体放大到 1.3× 也放得下。

### 首页在 ≥840dp 分两栏
- 左栏「本月概况」：支出 hero、预算、收入 / 结余、日历
- 右栏「最近记录」：区块标题 + 按天分组的列表
- **月份条与筛选 chip 横跨两栏**（它们是全局控件，不属于某一栏）
- 两栏共用同一个 ScrollView（一起滚），FAB 仍钉在内容列右下角
- <840dp 保持原来的单栏顺序，手机竖屏不变

## [3.33] — 2026-12-12 · versionCode 47

宽屏的内容层：从「不刺眼」到「用得上」。窄屏（<840dp）的顺序与以前完全一致。

### 设置 / 报表 / 统计在 ≥840dp 排两列
- 设置页：左列「语言 / 币种 / 汇率 / 预算」+「导出 / 导入 / 备份 / 清空」，
  右列「管理」+「WebDAV」+「关于」
- 报表页：「试算平衡」与「会计等式」并排——这两张卡都是全账体检，放一起对照更方便
- 统计页：环形图与分类明细并排，趋势图仍然独占一行（不再是一张 210dp 的图横在 840dp 里）
- 两列只在 M3 expanded（≥840dp）出现；平板竖屏 800dp、分屏 600–839dp 仍是单列

### 字体 1.3× 检查
- 系统字体放大到 1.3× 过了一遍首页 / 设置：行高由内容撑开，没有裁切

## [3.32] — 2026-12-12 · versionCode 46

第一次给宽屏做适配。**手机竖屏像素级不变**是硬约束，回归用截图逐像素比（状态栏以下 0 像素差异）。

### 宽屏地基：内容列、导航轨、面板宽度
- 新增 `Adaptive.kt`：宽度 ≥600dp 改用左侧 NavigationRail（4 个顶层目的地），否则仍是底栏；
  高度 <480dp（手机横屏）顶栏收成 64dp、不显示副标题
- 普通页内容列最多 **840dp**、表单（记账页）**640dp**，居中；AppBar 标题与 FAB 都对齐到内容列
- 底部面板（金额 / 筛选 / 更多）在宽屏上最多 **640dp 居中**，不再横贯整屏
- 二级页的顶部 / 底部留白跟着「矮窗口 / 有导航轨」变：横屏不再被 112dp 的顶栏留白吃掉半屏
- 记账页的内置键盘跟表单同宽居中
- 旋转 / 分屏 / 拖动窗口：`onConfigurationChanged` 重建骨架，但保留页面、月份、筛选、记账草稿；
  只在窗口尺寸真的变了时重建（焦点、键盘、语言不触发）

### 验收
- 手机竖屏：首页 / 统计 / 设置 与 3.31 逐像素一致
- 1706 / 853 / 600 / 533dp 四档 + 手机横屏 887×409dp，用 `wm size` / `wm density` 实机逐档看过
- 262 断言 / 22 项自检 / 11 项冒烟 / 四语 353·309 全绿

## [3.31] — 2026-12-11 · versionCode 45

两个问题都出在「别人家的数据」上：导出的币种符号只认 5 个，第三方 Sprouts 文件里的外币列被整列忽略。

### `SproutsCsv.isoCurrency` 补齐 9 个币种符号
以前只认 `¥ $ € £ ₩`，其余一律兜底 `CNY`。本位币一旦是 JPY / HKD / SGD / TWD，
导出文件里的 `Currency` 列就会把本币行标成 `CNY`——金额没变、币种错了，回导之后账就串了。
现在按 `Currencies.ALL` 的符号表反查 ISO；`JP¥` / `HK$` / `S$` / `NT$` 是多字符符号，
不做首字符猜测。认不出来才兜底 `CNY`。

### 老格式导入开始读 `Currency` / `Currency rate`
第三方 Sprouts 文件走 19 列老格式（没有 `Entry ID` / `Base amount` / `Base currency`），
`SproutsCsv.read` 以前只取金额、把币种两列整列丢掉，于是文件里的 `-$10.00` 会按 `-¥10.00` 入库。

- 行级币种：`Currency` 与当前本位币不同时，按这一行的 `Currency rate` 折成本位币，
  原币金额与汇率快照留在 `Record` 上，导入时走 `Ledger.expenseFx` / `incomeFx`
- 转账同理：外币转账走 `transferFx`（行金额是转出账户的原币侧）
- 退款 / 折扣用折算后的本位币金额（匹配原凭证按本位币比对）
- **缺汇率不兜底**：外币行没有可用汇率就整条跳过，导入结果里单独写「外币记录 N 条缺汇率，已跳过」
- 老文件没有这两列 / 是空值 → 行为完全不变；文件本位币仍按**当前**本位币理解
  （老格式没有文件本位币字段，切过本位币的账本要注意这一点）

### 顺带
- 导入的凭证现在显式打上**当前本位币**。以前只在 CNY 账本上碰巧正确：本位币切到 USD 之后，
  老格式导入的凭证会被当成 CNY 凭证再折算一次
- 自检 +2：老格式外币行折算（`71.0` / `10 USD` / 缺汇率跳过）、9 个币种符号 → ISO

## [3.30] — 2026-12-11 · versionCode 44

这一版把多币种的最后两块补齐（本位币切换、汇率历史），并补上「备份与恢复」页。
本位币切换不改任何历史金额，只改折算目标；汇率表第一次有了可回滚的历史。

### 记账页点币种符号：从死文案改成真解释
多币种做完之后，记账页金额栏那个 `¥` 点下去还在弹「多币种稍后支持，先在设置页切换显示符号」——
这是在说谎。现在改成解释**这一笔为什么是这个币种**：点名付款账户、说明「币种跟着账户走」，
要记外币就去账户页改那个账户的币种（改币种会走 P1c 的重标流程）。

有意**没做**「在这里直接选币种」：账户币种是唯一真相，凭证记的是账户的原币金额，
给一个独立于账户的币种下拉会造出「账户是 CNY、凭证却按 USD」的脏数据。
### 汇率历史（schema 14）+ 批量拉取
汇率表以前只有「当前值」：改一次，旧值就没了。三个月后想核对某笔外币账到底是按几折算的，
无处可查——而汇率正是那张凭证快照的解释依据。

- 新增 `rate_history(currency, rate_micro, updated_at, source)`；`Db.setRate` 在**值变化时**
  自动追加一条（值没变不写，避免反复保存刷屏），`source` 记 manual / fetch / base / relabel / migrated
- 汇率页点某个币种：输入框下面列出最近 5 条历史（值 + 日期），**点一条直接填回输入框**
- 迁移（v13 → v14）把当前 `rates` 原样抄进历史，别让用户开页就看到「一片空白的历史」
- 汇率页底部新增**批量拉取**：从 frankfurter.app 拉 ECB 参考价，一次性填满所有外币；
  只覆盖拉得到的币种（TWD 接口不支持，保持原样），旧值留在历史里可回滚；失败会弹具体原因
- 自检 +1：每条当前汇率都必须有历史（`every rate has a history entry`）

### 顺手修掉一个会悄悄改数的精度问题
汇率输入框原来用「4 位小数的显示值」回填，打开对话框什么都不改再保存，JPY 的
`0.041406` 会被截成 `0.0414`（差 0.6‰）。现在输入框和历史填回都用 **6 位（micro 全精度）**，
列表仍然按 4 位显示。
### P3 本位币切换：口径跟着本位币走，历史不动
之前本位币只是 `meta` 里一行字符串：改它，报表数字一分都不变（因为报表直接吃
`amount_minor`，而那是「记账那一刻的本位币」）。这一版把两级折算真正接上。

- 设置 → 本位币：9 个币种任选，**先预演**再切——要折算多少条、净资产 `¥ → $` 多少、
  缺哪些汇率、有几条会因此退出报表
- 切换**不改任何历史金额**：每张凭证仍记着记账那一刻的 `base_currency`，
  报表按 `rates` 两级折算；切换前自动落 `backup-base-*` 整包快照
- **整张汇率表按新基准缩放**（`new = old × 1e6 / r`）：汇率是「1 单位外币 = 多少**当前**
  本位币」，换基准后原来每一行的含义都变了，不缩放会把所有折算算错
- 报表口径统一折算：首页支出/收入/结余、日历、预算进度、报表页净资产与试算、
  账户余额都走 `Store.convertForReport`
- 缺汇率**不按 1.0 兜底**：折算不出来的凭证不进报表，汇率页顶部显示
  「有 N 条凭证缺汇率，折算不出来」——补上汇率就回来

### CSV 补一列 `Base currency`：切过本位币的文件不会再被按当前本位币硬读
`Base amount` 是**文件本位币**的金额，但文件里没写它属于哪个账。切过本位币之后，
把一份 USD 账导出的文件导进 CNY 账，−$5,212 会被当成 −¥5,212 记进来。

- 导出末尾追加第 22 列 `Base currency`（导出那一刻的本位币 ISO）
- 回导时若文件本位币 ≠ 当前本位币：按**当前汇率**把 `Base amount` 折过来，
  原币腿的汇率快照同步改成「原币 → 当前本位币」的实际汇率，保证 `orig × rate = 本位币`
- 缺汇率**不兜底**：折不出来的那条直接跳过（宁可少一条，也不记错金额）
- 老文件没有这一列 → 行为完全不变（按当前本位币理解）
- 自检加 4 项：跨本位币折算、折算后仍平衡、缺汇率跳过、老文件不变

### 三处踩坑修正（都出在「符号/余额」这类最容易想当然的地方）
- **平衡是 `Σ sign(type)·amount = 0`，不是 `Σ amount = 0`**：收入凭证两条腿都是正数，
  按 `Σ amount` 吃残差会把收入腿翻成负数（实测首页收入变成 −$29.94）。折算时按
  `balanceSign` 带符号吃残差，末腿承担舍入
- **新建凭证要按当前本位币打标**：`Ledger.expense/income` 的构造器不知道本位币，
  切到 USD 后新记的账会被标成 CNY。`Store.tagBase` 在插入时补齐
- 汇率往返有极小漂移：`CNY→USD→CNY` 后 USD 从 6680500 变成 6680518（相对 3e-6），
  来自 micro 精度；对分位金额没有可见影响
### 备份与恢复：快照不再是死文件
P1c 重标历史时每次都会落一份 `files/backup-*.json`，但只有「写」没有「读」——真出问题的时候
只能手动 adb 拷库。这一版补上入口：设置 → 备份与恢复。

- 列出本机所有快照（时间 / 凭证数 / 大小 / schema / 来源：重标前·恢复前·手动），可随时手动存一份
- 点开一份先**预演**：现在多少条、快照多少条、会**加回几条 / 删除几条 / 改回几条**、
  两边净资产、本位币是否不同——确认框里写清「会丢掉 N 条」，不是一句「确定恢复吗」
- 恢复是**替换**语义（不是合并）：清空整本后按快照全量写回，连本位币也切回去
- 恢复前**自动**给当前状态再存一份 `backup-before-restore-*`，点错了还能回来
- 别的账本的快照、schema 不兼容的包直接拒绝（`backup_other_book` / `backup_bad_schema`）
- 实测：919 条 / 32 账户 / 1838 分录 / 480 标签关联 / 87 商户 / 1 项目 / 2 条汇率，
  备份→恢复后**十张表逐表一致**

### 顺手修掉两个整包快照的漏项（同步也受益）
- **归档的项目 / 商户没有进包**：`bundleJson` 用的是「只取未归档」，于是恢复（以及换设备同步）
  会把归档的维度悄悄丢掉。实测丢过 1 个项目（`renox`）和 1 个商户（`testmerchant`）
- **本位币的 1.0 汇率行写不回库**：`importBundle` 拿 `db.rates()` 判断「本地已存在」，
  而它在内存里会 `putIfAbsent` 一个本位币行——于是这行**永远**不会被写进库。
  改成按物理行（`db.rateRows().keys`）判断；新账本 / 恢复后不再缺这行
## [3.29] — 2026-12-07 · versionCode 43

### CSV 按行带币种：外币账不再是「导出一次就变人民币」
导出只写本位币金额，外币信息在文件里不存在——导出的文件再导回来，一笔 10 美元的账就
变成一笔人民币账（金额还是对的，币种没了）。这一版把每行的币种写进文件。

- `Currency` 列：外币腿写原币 ISO（USD / JPY …），本币腿照旧写本位币
- `Amount` 列：**跟 `Currency` 走**——外币腿写原币金额（`-$10.00`），本币腿写本位币
- `Currency rate` 列：写这一笔**记账那一刻的汇率快照**（不是当前汇率），最多 6 位小数，
  `0.04755` 不会被截成 `0.0476`
- 末尾追加第 21 列 **`Base amount`**（本位币金额）：重标历史时残差会补到某条腿上，
  那一条的 `Amount × rate` 跟真实的本位币金额差一分，只靠前两列会把账改歪
- 回导：外币腿按自家汇率折回本位币、并把原币金额与汇率一起写回分录；
  没有这几列的老文件（含第三方 Sprouts 导出）行为完全不变

### 顺手
- `Ledger.differs` **不再把分录顺序当成「变了」**：CSV 一行只带一个账户，回导时科目腿一定
  排在最前，而库里有些凭证（两条腿都是收入/支出科目的）原本第一腿是另一条。顺序不影响
  平衡、报表、筛选，拿它判「变了」只会让重复导入每次都报「更新了 72 条」
- 真机自检 +2 项：①导出→回导后逐条比对整组分录（金额 / 原币 / 币种 / 汇率）；
  ②把自己的导出再导入一次，必须 `added=0 updated=0`（实测 919 条全 same）

## [3.28] — 2026-12-07 · versionCode 42

### 汇率表页：能看清「现在登记的是几比几」
记账页的汇率输入框只解决「这一笔怎么折」，记完就变成凭证上的快照，于是没有任何地方能
看见**下次记账会带出什么默认值**——可能是三个月前那笔留下的。这一版把那张表本身摆出来。

- **设置 → 汇率**：除本位币外的 8 个币种逐个列出**当前汇率 + 上次填写时间**，没填的写「未设置」
- 点一行改：**留空保存 = 删除这条汇率**（缺就是缺，不按 1.0 兜底）
- 设置页那一行右侧直接显示 `3 / 8`（已登记 / 外币总数），不点进去也知道差几个
- 页面顶部说明「改汇率不改历史」：每张凭证各自带着记账那一刻的汇率

### 顺手
- **二级页面（账户 / 定期 / 凭证 / 汇率）返回键回到进来的那一页**：从设置进的回设置、
  从报表进的回报表，不再一律掉回首页；底栏高亮也跟着来源页走

## [3.27] — 2026-12-07 · versionCode 41

### 多币种 P2：报表口径分离
- **账户余额按账户币种显示原币**（外币账户是 `$166.34`，不是折算后的数）
- **组小计仍按本位币**，但只要这一组里有外币账户，就在后面标 **`· 本位币折算`**——
  否则「资产小计」和下面明细行的原币数字对不上，看着像算错
- 新增**「按币种」汇总卡**：跨币种的余额不能相加，所以按币种列出来（只有一种币种时不显示）
- 净资产 / 试算平衡 / 会计等式不变（本来就是本位币口径）

## [3.26] — 2026-12-07 · versionCode 40

### 多币种 P1c：有历史的账户可以「重标」
3.24 里这种账户是被硬拦住的（余额是旧币种的数、标签写新币种就自相矛盾）。现在给了
一个明确的危险动作：

- 账户菜单 →「账户币种」→ 选新币种 → 填**当时用的汇率** → 看预演 → 确认
- **预演**会明说：影响几条凭证、净资产会从多少变到多少（用 red 按钮确认）
- 执行前**自动落一份整包快照**（`files/backup-relabel-<ts>.json`），出问题可以手工回灌
- 折算规则（`Ledger.relabelEntry`，纯函数、有单测）：账户腿的原币 = 折算前的数字、
  整张凭证**所有腿等比缩放**（否则不平）、逐腿舍入的**残差补到最后一条腿**，Σ 严格为 0
- 账户币种同时改过去，并记住这个汇率供以后记账使用

> 这是**改账**：报表数字会变（变得更准，但确实是变）。所以有预演 + 备份 + red 按钮三重挡。

## [3.25] — 2026-12-07 · versionCode 39

### 多币种 P1b：可以按外币记账了
- 选中外币账户后，**金额面板与金额区都按该币种**（`$10.00`），表单里多一行
  **`1 $ = 7.1000 ¥`**：手工填、**记住上次**、点一下可改
- 金额区下面给一行 `≈ ¥71.00`（折成本位币的参考值）——列表里不显示 `≈`，只在这看
- 保存时写**双金额**：账户腿存原币（`origMinor`/`origCurrency`/`rateMicro`），
  科目腿存折算后的本位币；两腿共用同一个折算结果的正负，所以不会差一分钱
- **跨币种转账也支持**：转出是外币就按转出原币记；只有转入是外币时，输入的是本位币，反算转入原币
- **缺汇率一律拒绝保存**（`请先填写汇率`），绝不按 1:1 兜底把美元当人民币记进去
- 账户页余额改用**原币**累计（`Σ origMinor`），外币账户才显示得对；净资产/报表仍按本位币
- 纯逻辑测试 219 → **232**（外币支出/收入/转账的平衡、原币落在账户腿、汇率快照、HALF_UP 舍入、反算）

## [3.24] — 2026-12-07 · versionCode 38

### 多币种 P1a：能选币种了（记账还没变）
- **币种清单**（`Currency.kt`）：`CNY / USD / JPY / EUR / GBP / HKD / SGD / TWD / KRW`，
  只允许从清单里选，不接受自定义符号——符号能乱填的话，CSV、Sprouts 的 `Currency` 列、余额会全是脏值
- **JPY / KRW 是 0 位小数**：内部仍按「分」存，只有显示时取舍（`Money.format` 加了 `decimals`）。
  JPY 的符号用 `JP¥`，免得和人民币的 `¥` 撞在一起分不清
- **账户管理页**：资产/负债账户的菜单里多了「账户币种」，选完行内金额按该币种格式化
- **有分录的账户一律拒绝**并说明原因：历史金额是按旧币种记的，改完余额和标签就自相矛盾。
  「重标历史」（选汇率把该账户历史折算到新币种）会作为单独的危险动作，后续版本提供
- **设置页「Currency」改成只读**：显示 `CNY · ¥` + 一段说明。以前那个「只换符号」的开关会让
  数字和单位对不上，已下线；真正的本位币切换要折算历史（P3）
- 纯逻辑测试 210 → **219**（币种符号/小数位/未知 ISO 回落/JPY 不显示小数）

## [3.23] — 2026-12-07 · versionCode 37

### 工程：多币种地基（P0，界面完全无变化）
多币种分四步走，这一版只做数据层，**用户看不到任何变化**，但后面三步都站在它上面。

- **schema 12 → 13**，四处新增：
  - `accounts.currency`（账户币种，默认 CNY）
  - `entries.base_currency`（**这张凭证记账时的本位币**——本位币可切但历史不重算，所以必须逐笔记住）
  - `postings.orig_minor / orig_currency / rate_micro`（**双金额**：`amount_minor` 是折成本位币后的数，
    平衡校验和报表只认它；原币金额单独留一份给显示）
  - `rates` 表（1 单位某币 = `rate_micro/1e6` 单位当前本位币；本位币自己恒为 1e6）
- **迁移等价性**：老数据一律按本位币处理（币种 CNY、汇率 1.0、原币 = 本位币金额），
  所以迁移前后净资产、试算差额、各类型合计**逐位相等**——在真机上对比过：
  `−3,414,653 分` 迁移前后一致，919 张凭证 / 1838 条分录一条不少
- `Ledger.convert()`：任意两币交叉折算，`BigDecimal` + HALF_UP，
  **缺汇率返回 null 而不是按 1.0 兜底**（兜底等于把美元当人民币进报表，且看不出错）
- 同步包带上 `baseCurrency` / `rates` / 每条的 `origMinor` 等；旧包缺字段按「本位币、1.0」还原
- 顺手修掉 `onUpgrade` 里 10/11/12 三个分支的**顺序错乱**（12 排在 11 前面，会把 `meta.schema` 写成 11）
- 纯逻辑测试 202 → **210**（折算的 8 条：同币、双向、交叉、缺汇率、负数、半分进位）

## [3.22] — 2026-12-07 · versionCode 36

### 首页日历：表头改成本周净额
- 上一版把重复的「本月净额」删了，表头只剩标题；这次放**本周净额**（`This week −¥20.25`）——
  它跟**收起态看到的那一行**是同一周，不像月净额那样和 Balance tile 撞车
- **只在锚点周 == 今天那一周时显示**：切到别的月份、或选中了别的周的日子，就不挂「本周」这个词
  （挂着也是错的）。这时表头退回只有标题 + 折展箭头
- 周界跟着日历走：**周日开头**，跨月的那几天不计（日历上没有格子，硬算会凭空多出金额）
- 四语文案补 `this_week`（本周 / This week / 今週 / Haec hebdomas）

## [3.21] — 2026-12-07 · versionCode 35

### 修复：日历表头与 Balance tile 语义重复
- 日历表头右侧原来挂着当月净额（`-¥587.37`），而正上方的 Balance tile 就是**同一个数**
  （收入 − 支出，同一套维度/日筛选）。摆两遍既占地方，也容易让人怀疑哪个才是准的
- 现在表头只剩 `Calendar` + 折展箭头；日历只负责「哪天花了多少」
- 顺带删掉 `HomeCalendarCard` 里只服务于这个数字的 `signedMoney()` / `currency` 字段

## [3.20] — 2026-12-07 · versionCode 34

### 首页日历：周末表头单独着色
- 展开态星期表头里 **Sun / Sat 用 `tertiary`**，工作日仍是 `onSurfaceVariant`——
  一眼能看出哪两列是周末
- **只给表头着色，日期格不动**：格子里的颜色已经在表达「今天 / 选中 / 有记录 / 空」四种状态，
  再叠一层周末色会跟它们打架
- 编辑页的日期选择器同一个口径（按 `DayOfWeek` 判断，不受「一周从周几开始」影响）
- 想要传统日历那种周末红：`HomeCalendar.headerColor()` 里把 `c.tertiary` 换成 `c.error` 即可

## [3.19] — 2026-12-06 · versionCode 33

### 修复：默认账本名不跟随界面语言
- 账本名是**用户数据**（`files/books.json`），不走 `L.t()`；内置那本在首次启动时按当时的
  界面语言写死了一个名字，之后切语言就固定显示「默认账本」（英文界面里也是中文）
- 现在 **`name` 为空串 = 出厂默认**：显示时取 `book_default`（`Default book` /
  `既定の帳簿` / `Codex praedefinitus`），新建与重建默认账本都只存空串；
  用户改过名就照旧尊重数据（`Book.displayName()`）
- 老注册表里的历史默认名（四种语言那四个）在 `Books.load` 时归一成空串，不用手动迁移；
  设置页、账本列表、重命名预填、自检日志统一走 `displayName()`

## [3.18] — 2026-12-06 · versionCode 32

### 拉丁语（Latina 彩蛋）补齐五处漏翻
用户截图里两处露了英文，顺着查出来一共五处：

- **应用名**：`app_name` 在 `LLa.kt` 里就是 `"MinamoLedger"`（等于没翻）。改成 **`Codex nummorum`**
  （「钱币之书」，与副标题 `Codex privatus · singulae syngraphae` 同调）
- **月份名**：原来用主格 `September / October / November / December` —— 这四个词在拉丁语里
  和英语**同形**，界面上看着像根本没翻。改成**属格**（`Septembris / Octobris / Novembris /
  Decembris`），12 个月全部与英文不同形；`6 Decembris` 也正是罗马记日法的写法
- **日期分组**：`dayLabel` 原来只有 en / else 两条分支，拉丁语会掉进中文格式（`12月6日 Lun`）。
  现在 `3 Decembris, Iov`
- **日期选择器的星期表头**：走的是系统 locale 的窄名（英文 `S M T W T F S`）。
  拉丁语改从文案表取首字母：`S L M M I V S`
- **趋势图的月份缩写**：`take(3)` 会得到 `Oct / Nov / Dec`，跟英文缩写同形；改成 `take(4)`
  （`Octo / Nove / Dece`）

## [3.17] — 2026-12-06 · versionCode 31

### 设置页：把「说不清的奇怪」拆成四条具体的错
用户的原话是「感觉这里的 UI 奇奇怪怪的，但描述不出来」。拆开看是四个各自成立的小毛病：

- **卡片标题有两种规格**：WebDAV 卡用 `LabelMedium`（12sp 灰）、About 卡用 `BodyMedium`
  （14sp 白），明明是同一层的东西，看着像两级标题。现在统一 `cardHeader`：`TitleSmall` +
  `onSurfaceVariant`，与首页「最近记录」那类区块标题同口径
- **标题与正文吊在最左**：行有 16dp 内边距，标题和段落没有，于是卡片左边一条线上只有
  两段文字、其余都缩进。现在标题、正文、行图标都在同一条「内容左沿」上（卡内边距 16 + 行内边距 16）
- **分隔线扎进图标中间**：行间线的 `inset` 原来是 36dp，而文字列在 56dp（16 行内边距 +
  24 图标 + 16 间距）——线头正好切过图标右半边。现在 56dp，从文字列开始
- **About 里有两种线**：段落→行之间那条是全宽线，行与行之间是缩进线。现在只保留行间线，
  段落与行之间靠留白分组（间距与 WebDAV 卡「标题→第一行」对齐）
- **版本号孤零零挂在卡底**：挪到 About 标题行右侧（`Version 3.x`），长按跑真机自检的手势不变；
  Changelog 行不再重复同一个版本号

## [3.16] — 2026-12-06 · versionCode 30

### 新增：列表里直接看见退款与折扣
- 首页每笔账下面多一排**气泡**：`Refund ¥47.85`（secondaryContainer）、
  `Discount ¥0.25`（tertiaryContainer）。以前退款只在副行末尾拼一句「已退款 ¥x」，
  折扣干脆不显示——要打开编辑器才知道这笔有没有优惠
- 两个都有时并排显示（Sprouts 里「有折扣又退款」的烧烤那笔就是这种情况）
- `Components.m3StatusPill` 是新加的工厂方法：24dp 高、FULL 圆角、LabelSmall、**不可点**
  （标注不是按钮，所以不给 ripple）

### 修复：对话框最后一个输入框被切掉一半
- `MdDialog` 的「先量内容再定高」拿 **88% 屏宽**去量，而真实内容宽度是
  「窗口宽（`min(屏宽−48dp, 400dp)`）− 左右各 24dp」。提示文字按更宽的行宽折行，
  量出来偏矮 → 定高后内容溢出 → WebDAV 设置里 Password 只露出半截、还得滚动几像素
- 现在按内容真实宽度 `EXACTLY` 量，并把高度上限 0.62 → 0.72 屏高（内容本来就装得下时不会再出现小滚动条）

### 修复：About 卡的版本号没和说明文字对齐
- 「Version 3.16」多缩了 8dp，跟上面那段说明文字差一格；去掉后左沿一致

## [3.15] — 2026-12-06 · versionCode 29

### 首页：日历默认收起成一行
- 首页信息密度太低了——展开的六行月历把「最近记录」整个顶到屏幕外，连最近两笔都看不到
- 现在**默认收起**：表头（Calendar + 当月净额 + 箭头）下面只留**一行**，就是今天所在的那一周；
  选了某天就跟着那一天走（不然收起形态会把人误导）
- **点表头展开**成整月，再点收起。切换只重建卡片内部，**不走 `showPage`**——
  否则整页重建会把列表滚回顶部，展开一下就被弹回去
- 收起后省下 ~230dp（5 行 + 星期表头），列表能多露出 4–5 条
- 展开状态存在 Activity 上，筛选、换页导致的重建都不会把它重置

### 首页：把省下来的一行一行抠回来
- **月份条与筛选入口并成一行**：`‹  Dec 2026  ›  ▣`。月份落在这一行的正中（FrameLayout
  定位，不用权重拼——右侧有两个按钮，权重会把月份挤偏一格）；筛选 chip 只在真的选了东西
  时才另起一行，空的「Dimensions」占位 chip 删掉（入口已经在月份条上了）
- **hero 卡瘦身**：内边距 24 → 16；「Set monthly budget」从 32dp 的 chip 换成金额右侧的
  图标按钮（`ui_budget`）——一个动作不值得占一整行，预算进度条仍然只在设过之后才出现
- **大标题 148 → 120dp，收起距离固定 40dp**（原来按「栏高差」算，要划 84dp 标题才让开）。
  收尾时栏高与内容最多差 16dp，两段都是同一个 `surface`，看不出来
- 三处合计再省约 110dp：首页从「看不到最近记录」变成一屏能看到 **3–4 条**

## [3.14] — 2026-12-06 · versionCode 28

### 新增：首页的快速筛选（点日历 / 点数字）
- **点日历的某一天** = 只看那一天（列表 + 统计 + 报表 + 流水页都跟着），再点一次取消；
  换月自动清掉——日号只对当月有意义，留着会变成「下个月 6 日」的隐身筛选
- **点「本月支出」卡片 = 只看支出**，**点「收入」tile = 只看收入**，再点一次取消。
  两者互斥（切一个就换掉另一个），选中状态用 2dp 描边，不靠数字表达
- **点「结余」= 跳到报表页**（净资产 / 试算平衡 / 账户余额），tile 上带一个 `>` 箭头
- 三种筛选（维度 / 某一天 / 方向）共用**同一份状态与同一排 chip**：`DimFilter` 里加了
  `day` / `kind`，语义仍是 **AND**，chip 点主体或 ✕ 都能取消
- **顶部三个数字只跟维度 + 「某一天」走**，方向筛选只作用于下面的列表：
  否则「只看收入」时支出会变成 0、结余变成 −支出，数字自己打自己
- 选了某一天，三个数字的抬头会跟着换成「Dec 5 支出 / 收入 / 结余」，不用靠 chip 猜
- 筛选后没剩下记录时给专门文案（原来会显示「还没有记录 / 点 + 新建」，
  在筛选状态下这句话是错的）
- 只有快速筛选时，chip 行末尾那个按钮不再说「按维度筛选」

### 工程
- `Ledger.FlowKind` + `kindOf(entry, accounts)`：有叶子支出腿 = 支出、有收入腿 = 收入，
  转账与期初余额**两边都不算**（退款仍算支出、提现手续费也算支出）
- `Store.filterContext`：标签表、账户表各按查询取一次（账户表只在带方向筛选时才取），
  不在每条凭证上重算
- `HomeCalendar` 的格子改成可点：选中态用整格 `secondaryContainer` 圆角底 + `on 色`日号，
  不给今天再套一个圈（两种圆会打架）
- 纯逻辑测试 **187 → 202**（日 / 方向 / 三者 AND / `kindOf` 五类凭证）
- 四语文案 **+6**：`only_expense` / `only_income` / `expense_on` / `income_on` / `balance_on` / `no_match`

## [3.13] — 2026-12-06 · versionCode 27

### 新增：首页日历
- 首页在「预算卡」与「最近记录」之间多了一块**只读月历**：每格 = 日号 + 当天**收支净额**，
  抬头是 Calendar；一周从**周日**开始（`week_7, week_1 … week_6`）
- 今天不画圈，直接用主色 + 加粗（实心圆像「选中」、描边圈像「未选」，都不如颜色和字重直接）；
  有记录的日子日号 `onSurface`，空日期退到 `onSurfaceVariant`
- 金额压缩到一格放得下：只留整数元，小于 1 元保留一位小数；负数红、正数蓝；
  **净额为 0 的日子不写数字**
- 口径与首页大数字一致：跟随月份切换、跟随维度筛选。`Store.dailyNet` 只认**叶子**收支科目，
  转账 / 期初余额 / 提现手续费都进不了日历（净额 0 的凭证直接不进结果）
- **只读**，不响应点击：点某天跳到那天的记录还没做，不做假的点击反馈
- 版式：日号槽与金额槽都是**固定高度**、没有金额也占位。否则「今天没记录」那格只有一行，
  日号会比同排其它数字低一截，整行看着是歪的

### 工程
- 新增 `HomeCalendar.kt`（`object` 单例，纯 View 拼装，只依赖 `Store.dailyNet`）；
  新增 `Size.calendarDay` / `calendarAmount` / `calendarRow` 三个 token
- 四语文案补 `home_calendar`（274 条齐平）
- 修掉两处补丁脚本留下的字面量 `\n`（混在 `HomeCalendar.kt` 的 KDoc 里）与一处缩进错位
- 修掉 CHANGELOG 里误挂在 3.11 下的「首页日历」条目（那几条口径也和最终实现不符）

## [3.12] — 2026-12-06 · versionCode 26

### 新增：记账表单里的「时刻」
- 日期下面多一行 **时刻**，点开是两列滚轮（时 / 分），选中的那格填 `primaryContainer`；
  打开时落在**当前时刻**（改已有凭证则落在它自己的 `time_min` 上）
- 时刻**可选**：默认「不记时刻」，列表行也就保持原来的单行样式；
  已经有值时可一键「不记时刻」清除，不用退出去重来
- 转账也带时刻（转账同样是凭证，`Date time` 列本来就能表达）
- 与 3.11 的导出打通：表单里填的分钟随凭证 CSV 写出、也能被导回来

### 修复
- **关闭编辑页后 FAB 可能停在底栏上、盖住「设置」**：进来前首页被滚动过（FAB 已下滑收起）时，
  关闭编辑页这条动画分支不走 `showPage`，`translationY` 没人复位。现在收尾统一 `resetFabScroll()`

### 工程
- 新增 `TimePicker.kt`（`MiniTimePicker`）：和 `DatePicker.kt` 一样是手搓的 M3 对话框内容，
  不用框架的 `TimePickerDialog`（灰底方角，跟 `Colors` 不搭）；滚轮**点选**而不是「滚动即选中」，
  避免滑过头改值
- 四语文案补 `time` / `hour` / `minute` / `time_none`（273 条齐平）
- 表单的 `time_min` 不再靠「保存时把原值读回来兜底」，改由表单单一来源决定

## [3.11] — 2026-12-06 · versionCode 25

### 新增：「更多」面板（长按右下角 +）
- 把「非常规记录」收进一个 M3 bottom sheet：**转账 / 往来 / 报销 / 期初余额**
- 每一行带当前状态：待还 / 待收直接从「借入款」「借出款」账户余额算，不用打开才知道
- **没有新增交易类型，也没有动 schema**：借出/借入 = 转账（资产 ↔ 负债），报销 = 现有退款凭证，期初 = 现有期初逻辑
- 借出时自动复用已有的「借出款」账户（含 Sprouts 导入生成的 `Lend`），没有才新建
- 底栏仍是 4 个 tab；返回键先收面板；**支持下拉关闭**（跟手、松手过 30% 就收，遮罩同步变淡）
- 弹入动画改成「先量高度、放到屏幕下方再滑上来」，不再先闪一帧在最终位置

### 彩蛋：拉丁语界面
- 语言菜单多了一项 **Latina**（拉丁语）：251 条界面文案全量翻译（`LLa.kt`），
  按钮用命令式（Serva / Dele / Cancella），术语取古典/中世纪拉丁：
  syngrapha（凭证）、arca（账户）、impensa（支出）、reditus（收入）、
  aes alienum（负债）、reliquum（余额）、provisum（预算）、remissio（折扣）
- 内置账户与科目也跟着翻译（Nummi / Charta argentaria / Cibus / Vectura…），
  月份用罗马历法名（Ianuarius…December），星期用 Lun / Mar / Mer / Iov / Ven / Sat / Sol
- Android 的系统 locale 没有 `la`，所以它不会跟随系统，只出现在 App 内菜单；
  缺条目回落英文；更新日志仍显示中/英/日条目
- 顺带：周期记账的星期名改走文案表（`week_1..7`），日语界面此前会显示「周一」

### 修复（Sprouts 导入）
- **`Home` / `Lend` 两个账户不再被忽略**：保留原名、各建一个资产账户。此前 Home 的支出
  会静默落进「现金」（实测 25 笔、含学费与 1.3 万的笔记本），`Lend` 的转账被跳过
- **折扣行没带商户时按当天那笔支出兜底**：匹配键原来是「日期 + 商户」，而 Sprouts 的折扣行
  经常不带商户，这类折扣永远挂不上（实测漏 1 条 ¥500）
- **转账的 `Payment account` 为空时按现金记**：Sprouts 记「借出」会留空，此前整笔跳过

### 修复
- **英文界面露出 11 个 i18n key**：统计页的 `stats_period_month` / `stats_period_week` /
  `stats_period_year` / `stats_range` / `stats_trend_week` / `stats_trend_year`，
  以及导入预览的 `import_preview` / `import_preview_body` / `import_confirm` /
  `import_discounts` / `import_unmapped`。这批文案只加进了中文与日文，英文表缺失，
  而 `L.t()` 找不到 key 时会把 key 原样显示
- 补齐英文文案：`Month` / `Week` / `Year`、`2026-12-01 – 2026-12-31`、
  `Expenses, last 8 weeks` / `last 5 years`、`Import preview` 等 11 条

### 导出 / 导入：`Date time` 补上分钟
- 凭证 CSV 的 `Date time` 列不再写死 `00:00`：凭证带 `time_min` 就写真实时刻（`2026-11-21 18:18`），
  回读再挂回 `entries.time_min`。此前「导出 → 再导入」一次，Sprouts 导入时记下的分钟就全丢了
- `00:00` 明确当作**占位符**：3.10 及以前的导出全写这个值，回读不会把它当成真实的午夜记账，
  导入也不会用它覆盖库里已有的 `time_min`
- 转账凭证同样带时刻（走的是另一条导出分支）
- 编辑已有凭证不再抹掉 `time_min`：只有改金额/备注也会把导入的分钟清零
- 真机自检新增「导出保留时刻」检查（15 → 16 项），纯逻辑测试 182 → 187 项

### 工程
- 三个 M3 bottom sheet（金额 / 维度筛选 / 更多）抽成公共的 `BottomSheet`：遮罩、滑入、**跟手下拉关闭**、
  返回键收面板统一在一处；顺带修掉「第一帧先闪在最终位置再滑上来」和「筛选面板不响应返回键」
- 冒烟脚本的 `Dump` 加失败重试与卡死清理（uiautomator 偶发 `already registered` 时会拿到旧文件），
  `Tap-Nav` 失败时打印当前可见文本，新建账本对话框改成「点到消失为止」

## [3.10] — 2026-12-06 · versionCode 24

### 导出：按 Sprouts 的约定写
- 转账：`Payment account` 转出、`Account receivable` 转入，`Account` 留空
  （以前把转入账户写在 `Account`，Sprouts 读不到转入方）
- 折扣：金额行之外多写一行 `Type=Transfer` + `Category=Discount`，与金额行共用 `Entry ID`
- 退款：保持 Sprouts 的「正数 `Expense`」表示，补断言钉住符号
- 回导同口径：`Account receivable` 优先、老文件写在 `Account` 也认；折扣行不进分录，只还原 `discountMinor` / `discountNote`
- 结果：导出的文件可以被 Sprouts 直接读回。真实账本 1063 条凭证导出 1123 行（含 60 行折扣），全部能原样拼回

### 修复
- **多行备注的凭证导出后再导入会被拆碎**：`Vouchers.read` 原来按 `\n` 硬切记录，
  带引号的换行把一条记录拆成几条、后面列全部错位（真实账本 1123 行导回去只剩 1025 行）。
  改用 RFC4180 简化版切分
- **同名科目回读串类**：库里有两个「其他」（支出 `other` / 收入 `other_in`），
  回读索引从 `Map<名字, 账户>` 改成 `Map<名字, 候选账户>`，按凭证 `Type` 选类型对的那个
  （此前 123 条支出的科目腿被换成收入科目，整张凭证不平）

### 工程
- 真机自检新增 3 条「导出 / 回导自洽」检查（12 → 15 项）：导出分组数、回导后逐条平衡、
  写出字节再读回行数一致
- 纯逻辑测试 172 → 182 项

## [3.9] — 2026-12-06 · versionCode 23

### 金额输入
- 金额面板改成 M3 bottom sheet：28dp 顶部圆角、32×4 拖拽条、`titleLarge` 标题、outlined 输入框、右对齐的取消与保存；折扣与退款备注在同一面板填写
- 返回键先收面板：`AmountPad` / `FilterSheet` 是 overlay，不属于页面栈，此前会出现「页面已退出、面板仍浮着」
- 周期规则表单改成 M3 全屏对话框（full-screen dialog）：字段多、要弹金额面板的表单不再塞进小对话框

### 筛选
- 多维度同时筛选：项目 / 商户 / 标签四段折叠、可搜索、可多选，语义为 **AND**（选中的每一条都要命中）
- `Ledger.matchesFilters` 是纯函数，单测覆盖「全部命中 / 缺一项即失败 / 空筛选全通过 / 同一维度选两个值不可能命中」

### Sprouts 导入
- 退款：`Type=Expense` 且金额为正 → 内置退款镜像凭证并挂 `refund_of`。匹配规则：同商户（退款无商户时按金额 + 日期）、金额 ≤ 原支出、原支出日期 ≤ 退款日期、每笔原支出只用一次、多个候选取日期最近
- 转账：`Payment account → Account receivable`，两侧都能映射且不是同一账户才导入，否则跳过并计数
- 银行卡拆成独立账户：ICBC、CCB、各币种 Visa **保留原名**各建一个资产账户，渠道按名字推断（卡 → `CH_BANK`）
- 导入结果改成 M3 对话框逐行列出：导入 / 重复 / 折扣 / 退款 / 转账 / 未映射账户

### 报表
- 账户余额分层级：组头小计（`titleMedium`）、明细缩进、细分隔线
- 试算平衡状态改成 tonal 胶囊，与上方分隔线间距上 12dp / 下 8dp

### 修复
- **红字冲销按原件日期记账**：删除旧凭证后该月合计归零。此前按当天记账，被删月份照算、当月金额无故减少；同时修掉单测 `reversal nets to zero` 的定时炸弹（它只在 11 月跑得通）
- **新建账本 / 全新安装首次启动闪退**：`Db.onCreate → seed → setChannel` 递归开库，抛 `getDatabase called recursively`。影响 3.5–3.8 的所有新装用户
- **提现手续费科目无法创建**：SQL 里写成 `group_flag`，真实列名是 `is_group`
- **周期规则的金额面板被表单盖住**、`保存` 点不到：`MdDialog` 是独立窗口，金额面板必须挂进对话框自己的窗口

### 工程
- 冒烟脚本改为按内置键盘按键驱动（预算 / 周期两项），修掉 3.6 之后没再跑通的检查；11 项全 PASS
- 交接文档与 README 跟到当前口径：设备实测数字、新增 6 条坑

## [3.8] — 2026-11-29 · versionCode 22

### 设计 token（观感层）
- 新增 `Tokens.kt`：`Space`（4dp 网格 + 页面/卡片/区块语义名）、`Size`（图标/按钮/chip/FAB/顶栏/底栏/对话框/列表行/按键的 M3 规范尺寸）、`Elev`（层级语义）
- 硬编码尺寸从 528 处降到 49 处（-91%），token 引用 494 处；剩余仅图表尺寸（210/150/300/400）与 1dp 分割线
- 间距全部吸附到 4dp 网格：原先散落的 3/6/7/9/10/11/14/18/20/22 等非网格值统一到 4/8/12/16/24
- 同一类元素不再各自调数值：页面留白 16、卡片间距 12、区块间距 24、列表行 56/72

### 组件（按规范重做）
- 底栏：80dp 高、上下内边距 12/16、指示器 64×32、图标 24dp、label labelMedium(12/500)
- 交互 chip：32dp、8dp 圆角、选中态 secondaryContainer + 18dp 勾选图标 + 关闭 ✕
- 分段按钮：40dp、FULL 圆角、选中段带勾选
- 列表项：单行 56dp / 双行 72dp、水平 16dp、前置图标 24dp 且间距 16dp
- 对话框：标题 headline small(24sp)、菜单项 48dp、文本按钮 40dp
- 图标按钮：40dp 容器 + 24dp 图标；区块标题 titleSmall(14/500) + onSurfaceVariant

### 动效（交互层）
- 新增 `MotionSpec` 三类语义入口：容器变换（MEDIUM4 + emphasizedDecelerate）、页面切换（退出 90ms 加速 / 进入 MEDIUM2 减速）、状态变化（SHORT4）
- 16 处调用点迁移到语义入口；FAB 的 40 行内联触摸动画收进 `Components.pressScale`

### 页面模板（结构层）
- 首页三级文字层级：大标题 32sp → 区块标题 14sp 次级色 → 列表项 16sp 主色
- 四个 Tab 与二级页面共享间距节奏；账户页/报表页/周期页/凭证页顶部让出 AppBar 的留白用 `Size.pageTopInset`

### 修复
- 批量替换脚本导致 `VouchersPage.kt` 被字符级误替换（`Posting` → `Poeting`），已还原并改用逐条精确替换
## [3.7] — 2026-11-29 · versionCode 21

### Sprouts 导入
- 账户按名称映射：Cash → 现金、WeChat → 微信、Alipay / Yu 'E Bao / 余额宝 → 支付宝、ICBC / CCB / BOC / ABC / CMB → 银行卡，认不出的记入提示
- 商户、项目按名字找或新建，挂到科目腿；标签拆分后挂到凭证
- `Date time` 保留到分钟（新增 `entries.time_min`，schema 11）
- 多行备注完整保留：解析与 Python `csv` 逐字节对照一致（898 行、每条 Note 内容相同）
- Sprouts 的 `Transfer + Discount` 行按折扣口径挂到对应支出（只记录、不进分录），导入提示报「已挂到 N 笔，M 笔未找到」
- 备注不再在为空时借用商户名；去重键在备注为空时仍用商户名比较，保证重复导入幂等

### 记账与统计
- 统计页支持月 / 周 / 年口径，趋势图跟随切换；周口径按 ISO 周一开始
- 内置 2026 年法定节假日与调休，「按工作日」的周期记账会跳过假期
- 折扣支持可选备注（如「满 100 减 10」），折扣行显示 `¥3.00 · 满 100 减 10`（schema 12）
- CSV 导入前预览：新增 / 更新 / 未变一次看清，确认后才写入

### 界面
- 首页下滑收起右下角「+」，上滑或回到顶部再出现
- 维度筛选：✕ 直接清除筛选；长列表弹窗可滚动，且不再「落定后往下缩一下」
- 底栏：点击当前页不再重载，只保留按压反馈；去掉每次切页重复播放的「落下回弹」
- 编辑页进入/返回动画重写：以右下角按钮为 pivot 缩放，落位精确对齐；切页时顶栏与内容同步淡入
## [3.6] — 2026-11-28 · versionCode 20

### 新增：周期记账多了两种节奏

- **每两周**：到期日 +14 天，落在周末就顺延到周一；仍按「星期几」锚定
- **按工作日**：周一到周五，自动跳过周六周日；首期与后续推进同样顺延
- 频率选择从三项变五项，选「按工作日」时日期与星期字段自动隐藏

### 新增：维度筛选贯通统计与报表

- 首页筛选（项目 / 商户 / 标签）现在也作用于**统计页**、**报表页的凭证流水**
- 净资产、试算平衡、会计等式仍是**全账口径**（它们是账本自洽检查），
  有筛选时页面顶部会显示一条说明，避免把局部数字误读成整体

### 新增：同步冲突提示

- WebDAV 合并仍然「按修改时间取新」，但两边都改过同一条记录时会弹窗说明：
  共几条、其中几条保留了远端、几条保留了本机，并提醒被覆盖的一份没有留存
- 冲突判定只认「同一条记录内容不同且双方都在上次同步之后改过」，
  只有一方改过属于正常同步，不会误报

### 改进：日语更完整

- 同捆 **Noto Sans JP**（Regular / Medium），日语界面的汉字改用日文字形
- 更新日志的 3.5 / 3.4 两条补上日文，更早版本回退英文

### 改进：金额输入全部统一

- 期初余额、周期规则的金额也改用底部面板式内置键盘
- 至此 App 内所有金额输入都是同一块键盘（记账、折扣、退款、预算、期初、周期）

### 改进：设置页的 WebDAV 提示

- 服务器地址对话框里说明「填到文件而非目录，例如 `https://host/dav/minamo-ledger.json`」，
  填目录会得到 409

### 其它

- 交接文档补两条排查经验：防火墙（AFWall+）会拦侧载 App 的局域网访问；
  `davUrl` 必须指向 bundle 文件
- APK 由 2.9 MB 增至 10.3 MB，主要是两档日文字体
## [3.5] — 2026-11-28 · versionCode 19

### 新增：转账内建与提现手续费

- 记账页的类型从「支出/收入」扩成「支出 / 转账 / 收入」；选转账后隐藏分类，
  账户卡变成「从账户 / 到账户」两行，保存即生成一张两腿的转账凭证
- 微信/支付宝 → 银行卡的转账多一个「手续费」行：按 0.1% 计（微信最低 ¥0.01、
  支付宝最低 ¥0.10），可用内置键盘改；记成一张独立的支出凭证并挂回转账，
  列表里不单独出现，只在转账那行标注「手续费 ¥x」
- 账户新增「支付渠道」属性（普通账户 / 微信 / 支付宝 / 银行卡），手续费按属性判定，
  不再看账户名；老库在升级时按名字一次性回填
- 凭证流水支持长按删除（红字冲销），转账终于能删；删除时连带清掉手续费与退款凭证

### 新增：退款与折扣

- 新建/编辑记录可填「折扣」：只记录原价，不参与分录；金额栏左对齐显示实付，
  后面跟小字「原价：¥x」
- 「退款」生成一张独立的镜像凭证并指回原记录；记录列表不单独展示，
  只在原记录副行标注「已退款 ¥x」；同一记录下可再记一笔或删除已记录的退款

### 改进：金额输入统一走内置键盘

- 新增底部面板式金额输入（像系统 IME 一样撑起下半屏），折扣、退款、单科目预算都改用它
- 金额按 locale 格式化：符号位置、千分位与小数点跟随语言（跟随系统时用系统 locale），
  始终保留 2 位小数；存储、键盘算式与 CSV 仍是纯 ASCII

### 新增：日本語

- 第三种界面语言，202 条词条按日本家计簿/会计习惯（仕訳 / 赤伝 / 開始残高 / 試算表 / 純資産）
- 语言设置四项：跟随系统 / 中文 / English / 日本語

### 改进：正文文案与首页

- 科目名改为「显示时翻译」：种子科目跟随语言，改过名的尊重用户文本
- 首页去掉常驻的「维度 · 全部」chip，筛选收进月份行右侧的图标，生效后才显示 chip

### 修复

- 折扣没有真正落库（保存时用了不带元数据的凭证）
- 金额面板按键看似无响应（算式没有刷新）
- 冲销备注前缀与手续费科目名硬编码中文
- 改 schema 时漏改 `Ledger.SCHEMA`，导致迁移不触发（踩了两次，已记入交接文档）
## [3.4] — 2026-11-28 · versionCode 18

### 新增：记账键盘

金额不再弹系统输入法，记账页底部固定一块自绘键盘；输入的是一条**算式**，
保存时求值一次，落库的永远是结果：

- 键盘 `C ÷ × ⌫` / `7 8 9 −` / `4 5 6 +` / `1 2 3 [=]` / `( ) 0 . [=]`，
  等号跨后两行；顶栏是「货币符号 + 算式」，右侧实时显示 `= ¥14.00`
- 支持 `+ - * /` 与**括号**（`2*(3+4)`、嵌套、一元负号）；`=` 把算式折成结果
- 算式里显示 `×` `÷` `−`，键值与内部表达式仍是 ASCII
- 非法输入（括号不配对、结尾是运算符、除零、连续运算符、空括号）判为金额无效，
  不会悄悄当成 0
- 记账时按上下文插入左/右括号，并挡掉 `2(`、`)3` 这类隐式乘法
- 备注仍走系统输入法，聚焦时键盘让位；点键盘顶栏可把键盘要回来
- 顶栏的货币符号是**多币种的接口位**：当前点击给出「之后支持」的提示，
  切换显示符号仍去设置页

### 新增：标签管理

「账户与科目」页新增「标签」区：可新增、重命名、删除，每行显示挂了多少张凭证。
删除会连同凭证上的引用一起清掉，确认框里写明影响范围（凭证本身保留）。

### 变更：CSV 带上维度与标签

按凭证导出的 CSV 现在填上 `Project` / `Merchant` / `Tags` 三列（标签用 `;` 分隔）；
回导按名字映射回项目与商户（落在科目腿上），标签按名字找或新建后挂到凭证上。
CSV 里没有标签的行不会清空该凭证已有的标签。

### 修复：设备侧出包

`build.sh` 的 aapt2 编译改成 `aapt2 compile --dir`：此前只挑 `*.xml` 逐个编译，
`res/font/*.ttf` 从未进资源表，`R.java` 里没有 `R.font`，手机上的 kotlinc 直接报
`unresolved reference 'font'`。现在手机可以独立出包（Termux 自带的 aapt2/d8 +
SDK 的 android.jar），产物与 Windows 侧同一把调试密钥、可互相覆盖安装。

## [3.3] — 2026-11-28 · versionCode 17

### 新增

- **凭证级标签**：记账时可给一张凭证打多个标签（也可就地新建），首页记录行显示
  `#标签`，维度筛选里多出「标签 · 名字」。标签挂在凭证上（`entry_tags`），
  不是挂在自增的分录行上——后者换台设备就对不上，同步会错位
- **凭证流水页**：报表页「凭证流水 → 全部凭证」，按日期倒序列出**所有**可见凭证。
  转账、期初余额、周期补记出来的凭证以前在首页列表里看不到，现在一目了然
- **周期支持每周 / 每年**：规则表单多了「频率」，按频率切换「几月 / 几号 / 星期几」；
  季末、年费这类不再是只能按月记
- **周期规则可编辑**：行菜单新增「编辑」。排期没改动时保留原来的下次到期日，
  改个金额不会把已经补记的期数重置
- **预算沿用上月**：预算对话框末尾「沿用上月预算…」，只补本月还没设的科目

### 变更

- **CSV 改成按凭证导出**：两腿凭证 1 行、多腿凭证 N−1 行，在 Sprouts 19 列之后追加
  `Entry ID`；回导按 Entry ID 合并，重复导入幂等。转账与期初余额也进 CSV 了
- **周期规则进同步包**：整包快照多了 `recurring` 数组，同一 id 取 `updatedAt` 较新的
  那份，换设备后规则跟着走
- **统计页跟随筛选**：首页选了项目 / 商户 / 标签后，统计的支出与分类占比同步收窄
- 同步包同时带上 `tags` 与 `entryTags`

### 修复

- 新建账本会重复迁移旧记录（3.2 已修，此处一并说明）
- 凭证流水里转账/期初的路线方向按账户类型的符号位判断，期初（两腿同为正）不再显示成
  「微信 → —」

### 工程

- 新增 `tools/verify_smoke.ps1`：真机 11 项端到端冒烟（自检 / 多账本建删 / 预算设与清 /
  周期建删 / 凭证流水页），每项自带清理
- `build.sh` 与 `build.ps1` 的 d8 入参统一为「先打 classes.jar 再喂 d8」

## [3.2] — 2026-11-28 · versionCode 16

### 新增：多账本

一本账 = 一套完整的账户、科目与凭证，各自独立成库（`minamo-ledger-<id>.db`）。
设置页「账本」可切换、新建、重命名、删除：

- 现有数据自动成为「默认账本」，新账本从空账开始（账户与科目按默认树重建）
- 切换即换库，各账本的报表、预算、周期规则互不影响
- 删除账本会连库文件一起删除；删到一本不剩时重建默认账本
- 同步快照带上账本 id，导入时拒绝把别的账本的数据合并进来

### 修复

- **新建账本会重复迁移旧数据**：v1 一次性迁移的标记原本存在每本库的 `meta` 表里，
  新建的库标记为空、于是又把 `records.json` 导入了一遍（实测重复 683 条）。
  标记改为全局保存，并兼容读取旧库里的标记
- **报表页「账户余额」的英文**：分组标题用了单数（`Asset` / `Liability`），
  内置账户名仍是中文；现在是 `Assets` / `Liabilities` / `Equity` 与
  `Cash` / `WeChat` / `Alipay` / `Bank card` / `Credit card` / `Loan` / `Opening balance`
- **空账本的自检误报**：自检原本要求凭证非空，新账本必然为空、会亮 FAIL；
  改为只验证可读，并在日志里带上当前账本名

## [3.1] — 2026-11-28 · versionCode 15

### 变更：账本从「一行记录」改成严格复式

存储从单文件 JSON 换成 SQLite，每条记录都是一张**借贷平衡的凭证**，账户余额和净资产
从分录算出来，账本第一次可以自我核对。旧数据在首次启动时一次性迁移，逐月金额无一变动
（683 条记录，diff 0）。

- **账户与科目**：数据层同一张 `accounts` 表、五类科目，界面上分成「科目」（支出/收入）
  与「账户」（资产/负债）两组；可改名、归档，有分录引用时不物理删除
- **转账**：两个账户之间直接划转（借转入 / 贷转出），两侧同时变化、净资产不变；
  资产→负债（还信用卡）两边都减，负债→资产（借入）两边都增
- **期初余额**：给资产/负债账户输入**目标余额**，差额计入权益「期初余额」；同一个数重复
  保存不产生凭证
- **报表**（底部导航新增一项）：净资产、试算平衡（借方合计 = 贷方合计）、会计等式
  （资产 − 负债 = 权益 + 收支结余）、账户余额；两条不变式不成立会直接标红
- **维度**：记账时可标注项目与商户（挂在科目那条分录腿上），首页可按维度筛选，
  「账户与科目」页可新增、改名、归档、恢复
- **按科目预算**：每个支出科目可有自己的月度额度，首页进度按「已设科目的额度合计 /
  这些科目的已花」计算，另有一张按科目的进度卡；一个都没设时沿用旧的单一总额
- **周期记账**：每月固定收支到期自动补记（凭证日期取**到期日**），支持分期（期数记满即
  停）、暂停与删除
- **回收站**：删除仍是红字冲销，被冲销的原件可在报表页「回收站」里撤回
- **金额格式**：负号统一放在货币符号前（`-¥1,027.69`）

### 已知限制

- 周期规则只支持「每月同一日」，没有每周/每年，也不能编辑（只能删了重建）
- 维度同时只能筛一个值；统计页与报表还没跟维度筛选联动
- CSV 仍是按「记录」导出，按凭证导出/回导（带 `entryId`）留到下一版

## [3.0] — 2026-11-27 · versionCode 14

### 变更：文案风格基线

用户可见文本统一为「硬核、克制、去人称、术语化」，规则落成 `docs/COPY_STYLE.md`：

- **去人称**：不出现「你 / 您 / you / your」。操作提示用动词短语
  （`点击 + 新建记录` / `Tap + to create one`），不写「你可以…」这类叙事句
- **术语化**：`记一笔` → `新建记录`、`本地` → `离线`、`地址` → `服务器地址 / endpoint`、
  `没填` → `未配置`；分类名同步升级（娱乐→休闲、居家→居住、健康→医疗、学习→教育；
  Fun/Home/Health/Learning → Leisure/Housing/Medical/Education）
- **节奏**：短句、名词化、中英句数一一对应；中文不用感叹号，英文句首大写（非 Title Case）
- **错误提示陈述事实**，不命令用户：`金额无效` / `Invalid amount`
- **关于页**按新风格重写成「标题 + 两句」，中英严格对应：
  数据仅保留于本设备；网络访问严格限于 WebDAV 同步，且仅连接已配置的服务器地址

历史更新日志保留原貌（作为开发记录），新条目按本风格撰写。

## [2.9] — 2026-11-27 · versionCode 13

### 变更

- **「关于」文案去掉第二人称**：中文改为「数据默认只存在这台设备上；只有配置 WebDAV
  同步后才会联网，且只连填写的地址。」；英文改成被动语态、不出现 you
  （`Networking is enabled only when WebDAV sync is set up, and only to the address
  that was entered.`）。空状态里的 `Tap + to add your first one` 一并改为
  `Tap + to add the first one`

## [2.8] — 2026-11-27 · versionCode 12

### 变更

- **金额输入框聚焦时收起 `0.00` 占位**：它是 38sp 的提示文字，和输入内容同尺寸，
  光标进来后还留在中间，和闪烁的光标互相打架。现在获得焦点即隐藏，
  失焦且内容仍为空时再放回来（卡片高度不变，空输入框仍按一行字高测量）

## [2.7] — 2026-11-26 · versionCode 11

### 修复

- **收支分段按钮的「双弧」**：选中段的填充原来内缩在 1dp 描边里，外框圆弧（20dp）与
  填充圆弧（19dp）成了两道同心弧，中间还夹一条白缝——放大看就是"一个胶囊塞进另一个胶囊"，
  两端各有两圈线，所以怎么调颜色都觉得怪。
  M3 的做法是填充与描边**贴齐**、描边压在填充之上。改成 `FrameLayout`：底层是两段文本行，
  上层是只画描边的 View，填充可以贴到边而外框仍是清晰一条线；填充圆角与容器同值（20dp），
  两侧各只剩一条弧，靠中线一侧仍是直角

## [2.6] — 2026-11-26 · versionCode 10

### 变更：层级与形状语法

2.5 解决了「字体对不对」，这一版解决「层级够不够」——上一版整页只有一种字号重量、
一种容器色、一种圆角，看起来平。

- **可收起的 LargeTopAppBar**：展开 148dp（带副标题）/ 112dp（仅标题），收起 64dp；
  标题 DisplaySmall 36 → 22，副标题在前 40% 淡出。AppBar 与底部导航一样是
  叠在内容上的浮层，收起时不会引起重排（滚动 72dp 完成收合）
- **补回 700 字重**：`txt(..., heavy = true)`；hero 金额 45/700、列表金额 16/700、
  大标题 700。M3 的正文角色里没有 700，所以做成显式开关而非默认
- **首页 hero 卡片**：M(12) → **XL(28)** 圆角、内边距 24dp、金额升到 DisplayMedium；
  「设置预算」从一段正文改成 **AssistChip**（32dp、8dp 圆角、1dp 描边、按下缩放反馈）
- **动态色多用了两族**：收入 / 结余拆成两块 tonal tile
  （`secondaryContainer` / `tertiaryContainer`）。之前全 App 只有 primary 与 secondary
- **列表三行结构**：88dp 行高（headline 16/500、supporting 14/400、trailing 16/700），
  日期栏 12→14 且从 `onSurfaceVariant` 提到 `onSurface`
- **形状梯度**：月份切换器 FULL→M(12)、设置卡片 M(12)→L(16)，
  与 chip S(8)、FAB L(16)、对话框 XL(28) 形成可辨的五档

## [2.5] — 2026-11-26 · versionCode 9

### 新增

- **中文界面有了自己的字体**：打包 Noto Sans SC（GB2312 一级字库 3755 字 + 标点 + 货币符号，
  400/500 两档）。之前 Roboto 没有 CJK 字形，中文会回退到系统 `sans-serif`，
  而这台设备的 `fonts.xml` 把它指向 ROM 自带的 `SysFont`——中英文像两个 App 拼在一起。
  实现上 API 29+ 用 `Typeface.CustomFallbackBuilder` 串成「Roboto → Noto Sans SC」，
  拉丁取 Roboto、缺字回退 Noto；API 26–28 没有多家族回退 API，直接用 Noto
- **设置页加上前置图标**（语言 / 货币 / 预算 / 导出 / 导入 / 清空 / 服务器 / 同步 / 更新日志），
  全部来自 Material Symbols Outlined，分隔线按 M3 习惯从文字起点缩进

### 修复

- **launcher 上的应用名不跟随系统语言**：`values/strings.xml` 里 `app_name` 直接写死
  了「记账本」，系统语言是 en 时拿到的仍是中文。现在默认 `MinamoLedger`，
  `values-zh` 提供「记账本」
- **分段按钮的圆角不对**：选中段的胶囊两端都做了圆角，还骑在 1dp 描边外面，看起来"糊了一层"。
  M3 的规矩是只在外侧跟随胶囊、靠分隔线一侧是直角，且整体内缩在描边里

### 变更

- **首页列表改成平铺**：原来每笔账都是一个圆角卡片，整页像一堆积木叠在一起，
  又碎又重。现在不给单行套容器，靠 72dp 行高 + 留白分隔，颜色只留在分类徽章上
- APK 1.1 MB → **2.7 MB**，增量基本是中文子集字体（2.3 MB）

### 工具

- `tools/subset_cjk_font.py`：用 fontTools 把 Noto Sans SC 变量字体实例化 + 子集化
  （字符集 = GB2312；`--full` 可带上二级字库）。只在改字表时需要跑一次
- `tools/fetch_material_icons.py`：分类图标与 UI 图标统一从 Material Symbols 生成
- `tools/crop_region.py`：截图局部放大，用来核对 1dp 级别的渲染细节

## [2.4] — 2026-11-26 · versionCode 8

### 变更：一次「像不像 Material You」的返工

2.0 说「按规格生成」，但实际只有颜色和形状对上了；**字体、组件度量、图标**这三处仍是"照着样子拼"。
这版从观感层重做：

- **字体**：把 Roboto 400/500 打进 APK（`res/font/`），不再依赖系统 `sans-serif`。
  这台设备的 sans-serif 被 ROM 换成了 `SysFont`，跟 Google 手机上看到的不是同一套字，
  M3 的观感有一半落在这里
- **字重**：M3 的强调是 Medium(500)，不是 Bold(700)。原来 Title/Label 全渲染成 700，
  那是 Material 2 的粗黑；现在只有 Title M/S 与 Label* 用 500，Display/Headline/Body 一律 400
- **组件度量**：
  - 类型切换 → 真正的 M3 segmented button（1dp 描边 + 段间分隔线 + `secondaryContainer` 选中，40dp 高）
  - filter chip 36→**32dp**、标签改 LabelLarge(14/500)、图标 16→18dp、选中去掉描边
  - 列表行最小高度 **72dp**；对话框输入框 **56dp**（原约 44dp）
  - 月份切换从"自带底色的长胶囊"改成 **outlined** 容器，视觉焦点让给金额
  - 图标按钮触摸区 38×34 → 40×40（图标 24dp）
  - 底部导航选中标签改用 `onSurface`（M3 规范；`onSecondaryContainer` 是给指示器图标的）
- **编辑页改成全屏目的地**：底部导航在编辑页收起——M3 里 bottom nav 只属于顶层目的地。
  导航栏同时改为**叠在内容上的浮层**（原来占一行高度），因此隐藏它不会引起内容重排，
  容器变换的几何也保持稳定
- **图标**：12 个分类图标换成 **Material Symbols Outlined**，由
  `tools/fetch_category_icons.py` 从官方仓库生成（960 网格 → Android vector）。
  原来「学习」是个实心方块、「其他」是个四角星，一眼就是占位图
- **分类色**：
  - 徽章底色改成**不透明**的 tone 90/30 容器色。原来是前景色 14% 透明度叠上去，
    在深色底上发灰发脏
  - 图表（环形图 / 占比条）另取更亮的一档 tone 60/70：tone 40 的橙在 HSV 里就是棕色，
    大面积填色会显得浑浊

### 代价

- APK 从 750 KB 涨到 **1.1 MB**，增量全部是字体（Roboto 两个静态字重）；
  PyPI 不通，做不了字形子集，等有网了可以把中文/西里尔字形裁掉，能省 2/3

## [2.3] — 2026-11-26 · versionCode 7

### 修复

- **2.2 的致命崩溃（编辑页进不去）**：从 FAB 或记录行打开编辑页，过渡动画播完那一刻必崩：

  ```
  java.lang.IllegalStateException: The specified child already has a parent.
  You must call removeView() on the child's parent first.
      at com.kiokunominamo.ledger.MainActivity$containerTransform$2.onAnimationEnd(MainActivity.kt:439)
  ```

  原因：`containerTransform` 结束时先把 `MorphContainer` 从 `host` 摘下，但被裁切的页面
  （`moving`）仍是 `morph` 的子 View，父子关系没解除；紧接着 `host.addView(moving)` 就抛异常。
  结果是 2.2 里**「加一笔」这个主流程完全不可用**（长按删除、点记录编辑同样走这条路径）。

  修复：重新挂载前先把自己从 `morph` 上摘下来（`(moving.parent as? ViewGroup)?.removeView(moving)`）。

  验证：装机后 FAB 打开编辑页、返回，进程 PID 不变、`logcat -s AndroidRuntime:E` 无输出。

### 其他

- **新增 Windows 侧构建链**（`build.ps1`）：与 `build.sh` 同一套 8 步（aapt2 → javac →
  kotlinc → d8 → zip → zipalign → apksigner），产物同为约 750 KB，单次约 19 秒；
  工具链放在机器级目录 `C:\ProgramData\minamo-ledger-toolchain`（无需管理员，所有用户可用），
  详见 README「Windows 构建」

## [2.2] — 2026-11-26 · versionCode 6

### 变更：container transform 重做

2.1 的实现其实是"缩放一个色块"的障眼法，有三个硬伤：目标内容在动画前半段根本不存在、
非等比缩放把 16dp 圆角压成椭圆、源元素瞬间消失。这次换成真正的做法：

- 新增 `MorphContainer`（`Morph.kt`）：子 View 按**最终尺寸**正常布局，`dispatchDraw` 里用
  `Path.addRoundRect` + `clipPath` 逐帧裁切
- 矩形**四边与圆角独立插值**，不再用 `scaleX/scaleY`，圆角不会被缩放放大（也不需要除以缩放来抵消）
- 目标内容在 `t 0.25 → 0.70` 淡入，源元素（FAB / 记录行）在 `t 0 → 0.3` 淡出
- 返回时裁切的是当前编辑页，缩小到 FAB 位置、内容淡出后露出首页

### 其他

- FAB 增加按压缩放反馈（按下 0.94，抬起回弹）
- 过渡期间重复点击会被忽略，避免叠层

### 验证

慢放 8 倍（400ms × 8）下打点记录几何量：

```
t=0.00 rect=[995,2169→1162,2336] r=47.6(=16dp) content=0.00
t=0.43 rect=[570,1243→1185,2356] r=27.3        content=0.55
t=1.00 rect=[0,0→1216,2384]      r=0.0         content=1.00
```

起始矩形正是 FAB 的 167×167px（56dp），圆角 47.6px（16dp）线性收敛到 0，全程无非等比形变。

## [2.1] — 2026-11-26 · versionCode 5

### 新增

- **M3 motion tokens**（`Motion.kt`）：四条规范缓动曲线
  （`emphasized` / `emphasizedDecelerate` / `emphasizedAccelerate` / `standard*`）
  + 时长阶梯（100/150/200/250/300/400ms），替换掉原来 `DecelerateInterpolator(1.6f)` + 220ms 这种估出来的值
- **Container transform**：FAB 或记录行 → 编辑页，从该矩形"长"成全屏；返回时缩回 FAB。
  三路插值：缩放、圆角（16/12dp → 0，并除以当前缩放抵消 view 缩放对圆角的影响）、配色（primaryContainer → surface）
- **Fade through**（Tab 切换）：旧页 90ms 淡出，新页延后 90ms 以 92% → 100% 放大淡入
- **Shared axis X**（前进/后退）：新页 24dp 横向进入，旧页反向退 16dp
- **对话框**：淡入 + 90% → 100% 放大（300ms emphasized decelerate），退出 150ms 加速淡出
- **微交互**：导航指示器 0.6 → 1 缩放入场、分类 chip 选中脉冲、记录列表 22ms 级联淡入（上限 240ms）
- **无障碍**：尊重系统「移除动画」开关（`ANIMATOR_DURATION_SCALE = 0` 时全部退化为瞬切），
  时长也按系统倍率缩放（部分 ROM 的 0.5x/2x 会生效）

### 验证

用 `ValueAnimator` 打点实测 container transform：`t` 从 0 → 1 用时 **427ms**（目标 400ms），
缩放 0.137 → 1.0，圆角 346px（视觉 16dp）→ 0，帧间隔呈现"起步快、收尾慢"，符合 emphasizedDecelerate。

## [2.0] — 2026-11-26 · versionCode 4

一次「M3 一致性」重做。1.x 的问题是：**照着 Material You 的样子拼，而不是按规格生成**。

### 变更

- **色板：真动态取色**
  - Android 12+ 读系统 Monet 色阶（`system_accent1/2/3_*`、`system_neutral1/2_*`，共 65 档），
    **按亮度反推 tone**（不猜资源名与 tone 编号的对应关系），再映射到 15 个 M3 角色；
    11 及以下用种子色相合成色阶兜底
  - 颜色从此跟随壁纸：换壁纸，App 主色跟着变
  - 验收：日志实测 tone 30 → `#003FA4`，与 M3 蓝种子深色的 `#00429B` 基本一致
- **排版：21 种字号 → 15 个角色**，并套上 M3 行高与字距（`Type.kt`，旧调用点用 `snap()` 吸附）
- **形状：7 种半径 → 4/8/12/16/28**。卡片 12（原 26）、FAB 16、对话框 28、chip 8、输入框 4
- **层次：surface 扩到 5 级**（lowest/low/container/high/highest），靠色调差而非阴影
- **状态层**统一到规范值（pressed 10%、drag 16%），涟漪不再随手写 0.08/0.18
- **组件重做**
  - 分类选择：垂直「色块 + emoji」→ 横向 **8dp filter chip**（图标 + 文字，选中 `secondaryContainer`）
  - 输入框：四周 16dp 圆角 → **4dp outlined field**（1dp 描边）
  - 主按钮：52dp → **40dp 胶囊**
  - 对话框：24sp 标题 + 主色文字按钮 + 28dp 圆角
  - 底部导航：指示器 58×30 → **64×32**，标签 12sp，**选中不再加粗**（那是 M2 习惯）
- **图标**：12 个分类 emoji 全部换成 24dp 矢量图标；`‹ › ✓` 文字符号换成 chevron/check 图标
- **动效**：页面切换加入淡入 + 10dp 上移（简易 shared axis）

### 修复

- FAB 遮挡设置页最后一行（底部留白 110 → 140dp）
## [1.2] — 2026-11-26 · versionCode 3

### 新增

- **CSV 兼容 Sprouts 格式**：UTF-16LE + BOM、制表符分隔、19 列固定表头、金额形如 `-¥14.9`。
  导入时自动识别编码（UTF-16LE/BE、UTF-8+BOM）与分隔符（tab/逗号），并跳过 `Transfer` 行。
  分类按关键词映射（餐饮/交通/购物/… 中英文词表），认不出来的归「其他」。
- **WebDAV 双向同步**：`设置 → WebDAV 同步`，填服务器地址 + 账号密码即可。
  - 合并策略：同一记录按 `updatedAt` 取较新的一份
  - 删除用**墓碑**（`deleted: true`，保留 90 天），避免旧设备把删掉的记录同步回来
  - 上传遇到 404/409 会自动逐级 `MKCOL` 建目录
- **数据层**：`Record` 增加 `updatedAt` / `deleted`；老数据自动迁移（用 `id` 当时间戳）
- 拆分 `Model.kt`（纯模型，无 Android 依赖），便于脱离设备做单元测试

### 修复

- 导入去重从「键存在即跳过」改为**按出现次数计数**：同一天买两杯同样的奶茶是两笔真实记录，
  原逻辑会把它们吃掉（实测少 27 条）。改后 683 条、金额合计 54002.65 与源文件一致，且重复导入仍幂等。
- 修复 `HttpURLConnection` 不接受 `MKCOL` 方法（抛 `ProtocolException`）导致自动建目录静默失效的问题，
  改为裸 socket 手写请求（支持 http/https，含 SNI）。

### 已知取舍

- 导出时「时间」取自记录 id（毫秒时间戳），导入的历史数据没有真实时刻，统一写 `00:00`
- WebDAV 密码以明文存在 `SharedPreferences`（仅本机应用私有目录）
- 同步冲突只有「时间新者胜」，没有逐字段合并界面

## [1.1] — 2026-11-26 · versionCode 2

### 新增

- **自绘日历选择器**（`DatePicker.kt`）：替换系统 `DatePickerDialog`。原版是方角灰底 + 大写 `CANCEL/OK`，与 App 的 Material You 风格割裂；新版为 28dp 圆角、主色圆形高亮选中日、‹ › 切换月份，并按系统 locale 决定每周从周几开始
- **应用内更新日志**：设置 → 关于 → 更新日志，可查看各版本改动，中英双语随界面语言切换

### 变更

- **全部弹窗改为 Material You 样式**（`Dialogs.kt`）：28dp 圆角、surfaceHigh 色调容器、21sp 标题、圆角填充输入框、主色文字按钮；删除/清空等危险操作用 error 红色
- 语言、货币选择改为带 ✓ 的单选列表
- 深色模式下 `surfaceContainer` / `surfaceHigh` 提亮约一档，改善卡片与背景的层次

### 修复

- 修复保存按钮高度被压成一行文字的问题（`addView` 传入的 `WRAP` 覆盖了按钮自身的 52dp 高度）
- 修复系统切换深/浅色后界面颜色不刷新的问题（`configChanges` 声明了 `uiMode` 却未处理，改为让 Activity 重建）
- 修复日历格子宽度塌成 0 不显示的问题（`gridBox` 漏设 `orientation = VERTICAL`）
- 修复「关于」页版本号与 Manifest 可能不一致的问题，改为运行时从 `PackageManager` 读取

## [1.0] — 2026-11-26 · versionCode 1

### 新增

- 首个版本：支出/收入记账，8 个支出分类 + 4 个收入分类
- 首页：本月支出汇总、收入/结余、按月切换、按天分组的账单列表
- 月度预算：进度条 + 剩余/超支提示，填 0 关闭
- 统计：分类环形图（自绘 Canvas）、分类占比、近 6 个月柱状趋势、日均支出
- CSV 导出（走系统「保存到」，无需存储权限）、中英双语切换、自动深色模式
- Material You 风格：动态取色（Android 12+ 读系统主题色）、圆角卡片、底部导航 + FAB
- 自适应图标：渐变背景 + 硬币前景 + Android 13 单色主题图标
