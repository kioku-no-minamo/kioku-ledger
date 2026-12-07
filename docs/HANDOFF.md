# 交接（3.16 已发 · 首页密度与快速筛选 / 退款折扣气泡 / 更多面板 / 拉丁语彩蛋 / 导出补分钟 / 表单可记时刻）

> 给「下一个接手的人（或 AI 会话）」：当前状态、已定决策、下一步、这个仓库特有的坑。
> 动手前先读 `README.md`（含**强制的 UI 规范**）与 `docs/COPY_STYLE.md`。

## 一分钟上手

Windows 侧（工具链在 `C:\ProgramData\coinbook-toolchain`）：

```powershell
Set-ExecutionPolicy -Scope Process Bypass -Force
.\build.ps1                 # 构建（产物 Coinbook-<version>.apk）
.\deploy.ps1 -NoShot        # 构建 + 推包到手机 + 安装 + 启动 + 健康检查
.\tools\test_ledger.ps1     # 纯逻辑断言（当前 239 项）
python tools\check_i18n.py  # 四语文案表齐平（漏 key 会直接显示到界面上）
```

**直接在手机 / Termux 里做**（本仓库就在 `~/workspace/coinbook`，不需要 Windows）：

```bash
cd ~/workspace/coinbook
./build.sh                                  # 产物 Coinbook-<version>.apk（约 11 MB）
kotlinc -nowarn -include-runtime -d ~/tmp/lt.jar \
  app/src/main/java/dev/m/coinbook/{Ledger,Vouchers,Calc,Money,Holidays}.kt tools/LedgerTest.kt \
  && java -jar ~/tmp/lt.jar                 # 纯逻辑断言（= test_ledger.ps1 的等价命令）
python tools/check_i18n.py                  # 四语文案表齐平
```

`/tmp` 在 Termux 里不可写，中间产物一律放 `~/tmp`；`adb` 需要先
`export TMPDIR=/data/data/com.termux/files/usr/tmp`。

- 真机自检：**长按**设置页「版本 x.y」→ `adb logcat -s CoinbookSelfTest`
- 手机通道：`ssh u0_a484@192.168.1.1 -p 8022`（key `~/.ssh/id_ed25519_agent`）→ `adb`
- 工具链：`C:\ProgramData\coinbook-toolchain`（Kotlin 2.4.21 + android-37.0 + build-tools 36），无 Gradle

## 当前状态

**版本**：`3.29 / versionCode 43`，tag `v3.29`；tag 与 HEAD 一致，**没有未发版提交**。
（上一手交接时说「没有未发版提交」，实际当时已经有 10 个未发版提交——**状态行最容易过期，
先跑 `git log --oneline --decorate` 和 `git rev-list --count v<tag>..HEAD` 再信这段文字**。）

**数据层**：严格复式，SQLite（每本账一个 db 文件），schema **13**：

```
meta / accounts / entries / postings / projects / merchants / tags / entry_tags
/ budgets / recurring_rules / rates   (+ books.json 账本注册表在 files/)

多币种的四列（schema 13）：`accounts.currency`、`entries.base_currency`、
`postings.orig_minor + orig_currency + rate_micro`、`rates(currency, rate_micro, updated_at)`
```

**设备账本实测（2026-12-06 20:00，默认账本，跑 3.11 自检得到）**：

| 项 | 值 |
| --- | --- |
| 凭证（entries） | 915（全部可见，红字 0） |
| 账户 | 32（叶子 27；资产：现金 / 微信 / 支付宝 / 银行卡 / ICBC / CCB / 各币种 Visa / Home / Lend…） |
| 商户 / 项目 | 87 / 1 |
| 带时刻（`time_min`）的凭证 | 781 |
| 挂了维度的分录 | 679 |
| 净资产 | −¥34,126.28（资产 −¥34,126.28 · 负债 0） |

> 与 3.10 交接时的 1063 / 29 / 85 不同：数一直在变（3.11 又修了 `Home` / `Lend` 的导入，
> 且账本可能被清理过）。**别把旧数字当断言**。

> 这组数字一直在长（12-01 那版是 842 凭证 / 19 退款 / 84 商户），**别把旧数字当断言**：
> 自检与冒烟只查不变量（平衡、无悬挂引用、schema 版本），不查具体条数。

**测试**：纯逻辑 **254 项全绿**（含金额、复式不变量、凭证 CSV 往返、CSV 切分、账户映射、
标签拆分、节假日、多选筛选 AND、退款匹配、红字冲销日期、导出侧 Sprouts 口径、`Date time` 分钟往返、
币种清单与小数位、`Ledger.convert` 缺汇率返回 null、双金额四类分录、`relabelEntry` 等比缩放与残差、
CSV 外币列往返（含残差腿、5 位小数汇率、跨币种转账）、`differs` 不比分录顺序）。
真机自检 17 项 `schema=13`；真机冒烟 `tools/verify_smoke.ps1` **11 项**（3.11 的几处 UI 改动
没过 Windows 侧那一轮，**下次在 Windows 上补跑一次**）。

## 3.9 包含什么（`v3.8..v3.9`，16 个提交）

| 提交 | 内容 |
| --- | --- |
| `9e07957` | 金额输入面板改成 **M3 bottom sheet**（28dp 顶圆角 + 拖拽条 + titleLarge + outlined 输入框 + 右对齐按钮），折扣/退款备注一起生效 |
| `7d42aae` | 把「严格按 M3 规范写 UI」写进 `README.md`（UI 规范·强制）与本文件（UI 铁律） |
| `eb68a80` | **返回键先收底部面板**（AmountPad/FilterSheet 是 overlay，不属于页面栈） |
| `f6b2380` | **多维度同时筛选**：四段折叠（全部/项目/商户/标签）+ 搜索 + 多选，语义 **AND** |
| `4d7d458` | **Sprouts 退款导入**：Sprouts 用「正数 Expense」表示退款 → 对接本库内置退款凭证 |
| `3c280bf` | 导入结果从 Toast 改成 **M3 对话框**（Toast 只能显示 ~2 行） |
| `3262578` | **转账导入**：`Payment account → Account receivable` |
| `7792b8d` | **银行卡拆成独立账户**（ICBC / CCB / 各币种 Visa 各自一个资产账户，导入时自动建） |
| `b652511` | 报表页账户余额分层级（组头小计 titleMedium / 明细缩进 / 细分隔线），校验状态改 tonal 胶囊 |
| `8bb8ce9` | 校验胶囊与分隔线拉开间距（上 12dp / 下 8dp） |
| `8638078` | 重写本文件（3.8 现状口径） |
| `1ee7148` | **红字冲销沿用原件日期**：原来用「今天」，删上月凭证会让上月照算、本月莫名变少 |
| `a2a5a72` | **修「新账本 / 全新安装第一次启动必崩」**（`onCreate` 里递归 `getDatabase`）+ 手续费科目列名 `group_flag` → `is_group` |
| `dbb08e0` | **周期规则表单改 M3 全屏对话框**：金额面板原来渲染在对话框背后，`保存` 点不到，规则建不出来 |
| `6407343` | 冒烟脚本改用内置键盘驱动（预算 / 周期两项从「脚本坏了」恢复为 PASS） |

## 3.29 包含什么（`v3.28..3.29`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **CSV 按行带币种**：`Currency` 写原币、`Amount` 跟 `Currency` 走（外币腿是原币）、`Currency rate` 写**记账那一刻的快照**（6 位小数，`0.04755` 不被截断）；末尾追加第 21 列 `Base amount`（本位币分）——重标残差补过的那条腿 `amount × rate ≠ amount`，只靠前两列回导会差一分 |
| `(本次)` | 回导：外币腿按自家汇率折回本位币并把原币三项写回分录；没有这几列的老文件 / 第三方 Sprouts 文件行为不变（`idx()` 取不到列就回落） |
| `(本次)` | `Ledger.differs` 改成分录**按内容比、不比顺序**（CSV 一行一个账户，回导时科目腿总在最前）；否则重复导入每次都报「更新 72 条」 |
| `(本次)` | 真机自检 +2 项：`csv export keeps foreign amounts`（逐条比对整组分录，实测 `legs=8 bad=0`）与 `re-importing our own export changes nothing`（实测 `added=0 updated=0 same=919`） |

## 3.28 包含什么（`v3.27..3.28`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **汇率表页**（设置 → 汇率，新建 `RatesPage.kt`）：除本位币外的 8 个币种列出当前汇率 + 上次填写时间，逐行可改；**留空保存 = 删除**（`Db.clearRate` / `Store.clearRate`，不按 1.0 兜底）；设置页那行右侧 `3 / 8`；新图标 `ui_rate`（Material `currency_exchange`，已登记进 `tools/fetch_material_icons.py`） |
| `(本次)` | 顺手：**二级页返回回到来源页**（`SECONDARY_PAGES` = 4/6/7/8 + `pageOrigin`），底栏高亮也跟着来源走；以前从设置进账户页、返回却掉回首页 |
| `(本次)` | 真机自检 +1 项（汇率值必须为正），并 LOG 出「外币分录里哪些币种已经没有汇率了」 |

## 3.27 包含什么（`v3.26..3.27`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **多币种 P2**：报表页账户余额按原币、组小计标注「本位币折算」、「按币种」汇总卡 |

## 3.26 包含什么（`v3.25..3.26`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **多币种 P1c**：`Ledger.relabelEntry`（整凭证等比缩放 + 残差补最后一条腿）、`Store.relabelPlan/relabelHistory/backupJson`、账户页「选币种→填汇率→预演→确认」流程 |

## 3.25 包含什么（`v3.24..3.25`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **多币种 P1b**：`Ledger.expenseFx/incomeFx/transferFx` + `baseOf/origOf`、记账页汇率行与 `≈` 参考值、列表按原币、账户余额用 `Σ origMinor`、缺汇率拒绝保存 |

## 3.24 包含什么（`v3.23..3.24`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **多币种 P1a**：`Currency.kt`（9 币种 / 符号 / 小数位）、账户菜单加「账户币种」（有分录的拒绝）、设置页 Currency 改只读、`Money.format` 支持小数位 |

## 3.23 包含什么（`v3.22..v3.23`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **多币种 P0**：schema 13（账户币种 / 凭证本位币 / 分录双金额 / `rates` 表）+ 迁移 + `Ledger.convert` + 同步包字段 + 8 条折算测试；顺手修 `onUpgrade` 分支顺序错乱 |

## 多币种：做到哪了、怎么继续（**接手先读这节**）

方案是 **R2：严格不重算历史**。四条定死的决策：

| 决策 | 内容 |
| --- | --- |
| 记账模型 | **账户级币种**，禁止同一账户混币；跨币种凭证靠汇率折算 |
| 双金额 | `postings.amount_minor` = **记账本位币**（平衡/报表只认它）；`orig_minor` + `orig_currency` + `rate_micro` = 原币与快照汇率 |
| 本位币 | 可切换，但**历史不重算**。所以每张凭证记 `base_currency`，报表按 `rates` 把「凭证本位币 → 当前本位币」折一次（两级汇率） |
| 缺汇率 | **不用 1.0 兜底**：`Ledger.convert` 返回 null，报表页要显示「N 笔缺汇率，未计入」并给填汇率的入口 |

- **P0 已完成（3.23）**：数据结构、迁移、`convert`、同步包。老库迁移后报表数字逐位相等
- **P1a 已完成（3.24）**：币种清单、账户币种（仅空账户）、本位币只读
- **P1b 已完成（3.25）**：外币记账（汇率行 / 双金额 / 列表原币 / 详情 ≈ / 缺汇率拒绝）
- **P1c 已完成（3.26）**：有历史的账户「重标历史」（预演 + 备份 + red 确认）
- **P1c 待做（需要拍板）**：给**已有历史**的账户「重标历史」——选一个汇率，把该账户历史分录的
  `orig_currency` 改标为新币种、`amount_minor` 按汇率重算。这**会改报表数字**，要危险提示 + 自动备份。
  用户的 `ICBC Visa Yen/Dollars`、`SGD` 那几个账户就卡在这一步
- **P2 待做**：报表加「按币种小计」；账户余额显示原币；净资产/试算走折算层
- **P3 待做**：本位币切换（危险动作：提示 + 自动备份）；CSV 的 `Currency` / `rate` 两列按行写；汇率表维护页
- 只要本位币不动，第二级汇率恒为 1.0 —— **P1/P2 可以按「单一位币」写**，两级折算到 P3 才真正生效

## 3.22 包含什么（`v3.21..v3.22`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 日历表头放**本周净额**（`weekStart/weekNet/showsThisWeekNet`），只在锚点周 == 今天那周时显示 |

## 3.21 包含什么（`v3.20..v3.21`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 去掉日历表头重复的当月净额（与 Balance tile 同数）；删掉只服务它的 `signedMoney` / `currency` |

## 3.20 包含什么（`v3.19..v3.20`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 日历周末表头着色（`homeCalendar.headerColor()` = `tertiary`；日期选择器同口径） |

## 3.19 包含什么（`v3.18..v3.19`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 默认账本名跟随界面语言：`Book.name` 空串 = 出厂默认，显示取 `book_default`；老注册表历史默认名自动归一 |

## 3.18 包含什么（`v3.17..v3.18`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 拉丁语五处漏翻：`app_name`、月份改属格、`dayLabel` 分支、日期选择器星期首字母、趋势图月份缩写 |

## 3.17 包含什么（`v3.16..v3.17`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 设置页卡片内一致化：`cardHeader`（TitleSmall / onSurfaceVariant，与图标列同左沿）、行间线 inset 36→56、About 去掉全宽线、版本号移到标题右侧 |

## 3.16 包含什么（`v3.15..v3.16`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | 列表里的退款 / 折扣气泡（`Components.m3StatusPill`、`Store.discountMap`）；修 `MdDialog` 量高度用错宽度（最后一个输入框被切）；About 版本号左沿对齐 |

## 3.15 包含什么（`v3.14..v3.15`）

| 提交 | 内容 |
| --- | --- |
| `8e74614` | **日历默认收起成一行**（今天/选中日那一周），点表头展开；`HomeCalendarCard` 自己管形态，不走 `showPage` |
| `(本次)` | **密度重排**：月份条 + 筛选入口并成一行（FrameLayout 让月份真正居中）、hero 卡内边距 24→16 且预算入口改成金额右侧图标按钮、大标题 148→120dp 且收起距离固定 40dp |

## 3.14 包含什么（`v3.13..v3.14`）

| 提交 | 内容 |
| --- | --- |
| `(本次)` | **首页快速筛选**：`DimFilter` 加 `day` / `kind`，日历点格子 / 点支出卡片 / 点收入 tile 都能筛，结余跳报表页；`Store.filterContext` 按查询取表；测试 202 项 |

## 3.13 包含什么（`v3.12..v3.13`）

| 提交 | 内容 |
| --- | --- |
| `79d7d02` | **首页只读月历**：`HomeCalendar.kt` + `Store.dailyNet`，日号 + 当天净额、周日开头、今天标记 |
| `8a2aa2d` | 日历版式重排（对齐 / 层级 / 今天标记） |
| `80015ce` | 日历改周日为周首；今天不画圈，只用主色 + 加粗 |
| `(本次)` | 修 `HomeCalendar.kt` 两处字面量 `\n`（补丁脚本留下）与一处缩进；切 3.13 (27) |
| `(本次)` | 修 CHANGELOG：日历条目原来误挂在 3.11 下，且口径与最终实现不符（「标题右侧当月净额」并没有做） |

## 3.12 包含什么（`v3.11..v3.12`）

| 提交 | 内容 |
| --- | --- |
| `3b6f0ee` | **记账表单补上「时刻」**：日期下面一行 → 两列滚轮（时 / 分），默认落在当前时刻；`time_none` 一键清除；转账同样带时刻。新增 `TimePicker.kt`，四语文案 +4 条 |
| `3b6f0ee` | **修关闭编辑页后 FAB 停在底栏盖住「设置」**：收尾分支不走 `showPage`，`translationY` 没人复位 |
| `(本次)` | 文档跟上：CHANGELOG / `Changelog.kt` / README / 本文件 |

## 3.11 包含什么（`v3.10..v3.11`，11 个提交）

| 提交 | 内容 |
| --- | --- |
| `8a67359` | 三个 bottom sheet（金额 / 筛选 / 更多）抽成公共 `BottomSheet`：遮罩、滑入、跟手下拉、返回键收面板 |
| `74aeaa7` | 「更多」面板支持下拉关闭；弹入不再先闪一帧在最终位置 |
| `428967b` | **FAB 长按出「更多」面板**：转账 / 往来 / 报销 / 期初，每行显示待还 / 待收 |
| `71ef3dd` | **拉丁语彩蛋**（`LLa.kt`，251 条），内置账户与科目也跟着翻译 |
| `71794ad` | 修掉**英文界面露出 11 个 i18n key** |
| `97f8a76` | Sprouts 导入三条兜底：`Home` / `Lend` 建独立账户、折扣无商户按日期兜底、转账来源为空按现金 |
| `4deed45` | `tools/check_i18n.py` 四语体检，进提交前自检 |
| `666b884` | **导出补 `Date time` 的分钟**；`00:00` 明确当占位符；导入不回退已有 `time_min`；编辑不再抹掉时刻；自检 +1 项 |
| `a59be5b` | `BarView` 去掉 M3 基线的写死颜色（硬编码颜色 10 → 8，只剩 error 角色兜底） |

## 3.10 包含什么（`v3.9..v3.10`，3 个提交）

| 提交 | 内容 |
| --- | --- |
| `7d6bc55` | **导出侧按 Sprouts 的约定写**：转账写 `Account receivable`（`Account` 留空）、折扣多出一行 `Type=Transfer`+`Category=Discount`、退款保持「正数 Expense」；回导同口径。顺带修掉多行备注被按行切碎、同名科目（两个「其他」）回读串类 |
| `c448b2c` | 真机自检加 3 条「导出 / 回导自洽」检查（12 → 15 项），真实账本 1063 条全过 |
| `904bb5e` | 文档跟上：Sprouts 一节补导出对照表，坑清单加「CSV / 导入导出」 |

## Sprouts 导入的完整契约（改之前先读）

一份 Sprouts 导出（UTF-16LE、Tab 分隔、19 列）的字段含义与处理：

| Sprouts 列 / 特征 | 处理 |
| --- | --- |
| `Type=Expense` 且金额**为负** | 普通支出 |
| `Type=Expense` 且金额**为正** | **退款** → `Ledger.refund` 镜像凭证，挂 `refund_of`；匹配规则见下 |
| `Type=Income` 金额为正 | 收入 |
| `Type=Transfer` 且 `Category=Discount` | **折扣行** → 加到对应支出的 `discount_minor`（只记录、不进分录） |
| `Type=Transfer` 其他 | **转账**：`Payment account`（转出）→ `Account receivable`（转入） |
| `Account` | 付款账户：Cash→现金、WeChat→微信、Alipay/Yu 'E Bao→支付宝；ICBC/CCB/各币种 Visa、**Home / Lend 保留原名**并各建一个资产账户；Bank card→内置「银行卡」。仍认不出且名字非空 → 支出回落现金并计进「未映射」 |
| `Project` / `Merchant` / `Tags` | 按名字找或建维度/标签，挂到科目腿与凭证 |
| `Date time` | 日期 + **分钟**（`entries.time_min`） |
| `Note` | 多行完整保留（解析用 `Vouchers.splitRecords`，与 Python `csv` 逐字节对照过） |

**退款匹配规则**（`Ledger.matchRefunds`，纯函数、有单测）：候选 = 可见支出凭证；
同商户（退款无商户时只按金额+日期）、金额 ≤ 原支出、原支出日期 ≤ 退款日期、
每笔原支出只用一次、多个候选取日期最近。

**折扣匹配规则**：先按「日期 + 商户」找刚插入的支出；折扣行的**商户为空**时按当天那笔支出兜底
（Sprouts 的折扣行经常不带商户，只按日期+商户的话这类折扣永远挂不上，实测漏过 ¥500 的）。

**转账规则**：两侧都要能映射到本库账户且不是同一账户；`Payment account` 为**空**时按现金记
（Sprouts 记「借出」会留空），`Account receivable` 为空或认不出才跳过并计数
（同一钱包内部划转如 Yu 'E Bao ↔ Alipay 会被跳过）。

**去重键**：`日期|收支|金额|分类|备注`（备注为空时用商户名）——保证同一文件重复导入幂等。

**导入结果**：M3 对话框逐行列出「导入/重复数、折扣、退款、转账、未映射账户」。
**SAF 选择器 adb 点不了**，所以「选文件 → 预览 → 导入」这一整段端到端只能人工验证。

**导出侧（`7d6bc55` 起，按 Sprouts 约定写）**：

| 情形 | 写出来是什么样 |
| --- | --- |
| 普通支出 / 收入 | `Expense` 负数 / `Income` 正数，`Account` = 付款账户 |
| 退款凭证 | `Expense` 且金额**正数**（Sprouts 的退款表示） |
| 转账 / 期初 | `Transfer`，`Payment account` 转出、`Account receivable` 转入，`Account` 留空 |
| 有折扣的支出 | 金额行之外**多一行** `Transfer` + `Category=Discount`（金额 = 折扣额），共用 `Entry ID` |

回读两种写法都认（`Account receivable` 优先，老文件写在 `Account` 也认）；折扣行不进分录，
只还原 `discountMinor` / `discountNote`。**还没对齐的**：`Date time` 一律写 `00:00`，
分钟级时刻（`entries.time_min`）不回导。

## 已定决策（改动前先看，别推翻）

| 项 | 决定 |
| --- | --- |
| 记账法 | 严格复式：凭证 ≥2 腿，`Σ sign(type)·amount = 0` |
| 符号 | 各账户按**自身正常方向为正**（资产/费用借正，负债/权益/收入贷正） |
| 存储 | SQLite；同步走 WebDAV **整包 JSON 快照**，合并单位 = 凭证 |
| 金额 | 整数**分**（`amount_minor`），展示层按 locale 格式化 |
| 删除 | **红字冲销**，不物理删除；回收站可撤回 |
| 科目 vs 账户 | 数据层同一张 `accounts`（5 类 type），UI 分两组 |
| 转账 | 借 to / 贷 from，各按自身方向带符号；净资产恒不变 |
| 期初余额 | 输入目标值，差额进权益「期初余额」，幂等 |
| 报表 | 只读 + 账本体检：试算平衡与会计等式是硬断言，不平显示红色 |
| 维度 | projects / merchants 两张表，挂在**科目腿**上；标签是凭证级（`entry_tags`） |
| 预算 | 按 (科目, 月) 存；进度只拿已设预算的科目比 |
| 周期/分期 | 同一张 `recurring_rules`；启动时补记，凭证日期取到期日 |
| CSV 导出 | 按凭证拆行（两腿 1 行、多腿 N−1 行 + `Entry ID` + `Base amount`），回导按 Entry ID 幂等替换；外币腿写原币 / 币种 / 汇率快照 |
| **维度筛选** | **多选语义 = AND**（`Ledger.matchesFilters`）：选的每一条都要命中 |
| **退款** | 独立镜像凭证，不进记录列表，只在原凭证上标注 |
| **快速筛选** | 「某一天 / 只看支出 / 只看收入」与维度筛选**同一个列表、同一个 AND**（`DimFilter.day` / `.kind`）。日号只对当月有效，换月清掉 |
| **三个数字的口径** | 顶部支出 / 收入 / 结余只跟**维度 + 某一天**走；方向筛选只作用于列表，否则「只看收入」会把支出筛成 0 |
| **首页密度** | 首页是「一屏能看到几条账」的问题，不是美化问题：大标题 120dp / 收起 40dp、月份条与筛选共用一行、hero 卡 16dp 内边距、日历默认收起。加东西前先想「这会不会把最近记录再顶下去」 |
| **日历形态** | 默认**收起成一行**（今天或选中日那一周），公式：`((anchor-1)+lead)/7`；展开状态存在 Activity（`calendarExpanded`），卡片重建不丢。点表头切换，**别改成走 `showPage`**（会弹回顶部） |
| **结余 tile** | 不是筛选，是**导航**：点它去报表页（净资产 / 试算平衡 / 账户余额），带 `>` 箭头 |
| **账本名** | 是**用户数据**（`books.json`），不走 `L.t()`。内置那本用**空串 = 出厂默认**表示，显示时才取 `book_default` 跟随语言；改过名就存真名。别在创建时把当前语言的名字写进数据 |
| **时刻** | 可选维度（`entries.time_min`，`HH:mm`）。**新记一笔默认不记**，不自动填「现在」；`00:00` 视为占位符而非真实午夜；列表行有时刻才显示第二行 |
| **折扣** | 只记录（`discount_minor` + `discount_note`），不进分录 |
| **银行卡** | **每张卡一个资产账户**（保留 Sprouts 原名），渠道按名字推断（卡 → `CH_BANK`），提现手续费判定仍成立 |
| **UI** | 必须按 M3 规范（见 README「UI 规范（强制）」+ 本文末尾 UI 铁律） |
| **非常规记录的入口** | **FAB 长按 →「更多」sheet**：转账 / 往来 / 报销 / 期初。不占底栏（保持 4 tab）、**不加交易类型**——借入借出 = 转账、报销 = 退款、期初 = 原有逻辑 |

## 下一步（按优先级）

1. **收尾 token 化**：还剩 49 处一次性字面量（图表高度 150/210、dialog 宽 400、1dp 分隔线），
   M3 规范要求的语义值已全部 token 化。
2. 快速筛选目前**不跨页保留**：切到别的 tab 再回来还在（状态在 Activity 上），但换月会清掉「某一天」。
   日历选中某天后列表会回到顶部（`showPage(0)` 重建整页），要保留滚动位置得改成局部刷新。
3. 时刻选择器目前是**点选**（滚一格点一下），不支持「滚动吸附选中」。要改的话得自己做
   惯性 + 吸附 + 中心判定；不做也不影响，一分钟内最多点两下。
   另外：**新记一笔默认不记时刻**（不是「现在」），这是刻意的——见下面「已定决策」。
3. 维度筛选的多选结果在报表/统计页的口径提示可以更完整（当前用 ` + ` 拼接展示）。
4. 功能方向：桌面小组件（本月支出 + 预算进度）／分类自定义排序／报表按维度看。

## 这个仓库的坑（都踩过）

**在手机上跑临时脚本（真出过事故，把设备进程表炸了）**

- **永远不要用命令名当 shell 函数名**。曾经写过
  `head() { … | grep … | head -3; }` —— 函数体里的 `head -3` 调用的是它**自己**，
  无限递归，每层还 fork `adb`/`cat`/`sed`/`grep`，几秒就把进程表塞满，
  表现是 `uiautomator` 报 `UiAutomationService already registered`、`screencap`/`dump`
  拿到旧文件、ssh 会话被 reset、冒烟随机失败——**当时全以为是 App 的 bug**。
- 铁律：辅助函数一律加前缀（`dump_titles`、`x_head`），用到外部命令时写全名；
  任何可能跑飞的设备脚本都套 `timeout 20`；跑完 `rm -f` 掉，别留在 `~/`。
- 设备脚本崩了先看 `cat /proc/loadavg` 和 `ps -A | wc -l`，
  别急着怀疑 App——这次就是负载 24、7300 线程。

**构建 / 工具链**

- `build.ps1` **只能写英文注释**：无 BOM + PowerShell 5.1 按 ANSI 解码，中文注释会吞掉下一行
- d8 的输入必须是 jar（`build.ps1`/`build.sh` 都是先打 `classes.jar`），否则命令行超长
- 每个新会话先 `Set-ExecutionPolicy -Scope Process Bypass -Force`
- 中文不要内联进 PowerShell 命令／字符串替换（会乱码、打断解析）；改用 **Python 脚本**
  或 `edit` 工具。Python 脚本写 Kotlin 源码时注意 Kotlin 字符串里的 `$` 要写成 `\$`
  （`L.kt` 里是 `%1\$d` 这种形态，直接匹配会 miss）

**批量替换脚本（真出过事故）**

- 用 PowerShell 嵌套数组做「旧串 → 新串」映射时，**只有一个元素的嵌套数组会被展平**，
  于是 `$pair[0]` 取到字符串首字符、`$pair[1]` 取到第二个字符 → 对整份文件做了字符级
  替换（`VouchersPage.kt` 被全局 `s → e`，`Posting` 变 `Poeting`，编译直接炸）。
  已 `git checkout` 还原。**结论：批量替换用 hashtable 并断言匹配串长度 > 10**，
  或者直接写 Python 脚本逐条 `assert old in text`。

**CSV / 导入导出**

- **多行备注必须用 `Vouchers.splitRecords` 切记录**，不能按 `\n` 硬切：带引号的备注里
  有换行，硬切会把一条记录拆成几条、后面列全部错位（真实账本 1123 行导回去只剩 1025 行）
- **账户名不是主键**：库里有两个「其他」（支出 `other` / 收入 `other_in`）。
  回读索引是 `Map<String, List<Account>>`（`Vouchers.accountIndex`），按凭证 `Type`
  选类型对的那个——用 `Map<String, Account>` 会互相覆盖，支出被解析成收入科目、
  整张凭证不平（踩过，123 条）
- 端到端没法自动化（SAF），所以不变式放进真机自检：导出分组数、回导后平衡、
  写成字节再读回的行数、带 `time_min` 的凭证往返后时刻不变
- **`Date time` 列有「占位符」语义**：3.11 之前的导出把这一列写死 `00:00`，所以回读时
  `00:00` 一律当「没有时刻」（`Vouchers.timeOf`）。改这一列之前想清楚：
  如果要支持真实的午夜记账，得换一种占位写法（例如留空），不能直接改回去
- 导入时**不能**用文件里的空时刻覆盖库里已有的 `time_min`（`Store.keepTime`）：
  否则一次「导出 → 再导入」就把 Sprouts 导入的分钟抹了
- **时刻的单一来源是表单的 `draftTime`**：3.11 之前靠「保存时把原值读回来兜底」，
  3.12 起表单自己回填（`openEditor` 里 `draftTime = discEntry?.timeMin`），
  所以 `saveEntry` 不再查库；改这块时别再把它变回两处来源
- `MiniTimePicker` 的滚轮**不做「滚动即选中」**：`ScrollView` 没有吸附，滑过头就改值是坏事；
  选中态只由点击触发，居中靠 `post { scrollTo }`（依赖布局完成后才有高度）
- 时刻行复用 `dimensionRow` 那套结构（左标题 / 右值 / 箭头），值弱化色 = 「没有」
- **container transform 收尾的 FAB 状态**：关闭编辑页那条分支不走 `showPage`，
  所以 `resetFabScroll()` 不会被顺带调用；FAB 的 `translationY` / `isClickable` 必须在那条
  `onAnimationEnd` 里显式复位（踩过：FAB 停在底栏、正好压住第 4 个 tab）

**数据库 / schema**

- 加列时**必须同时改三处**：`Db.onCreate` 的建表 SQL、`Db.onUpgrade` 的分支、
  **`Ledger.SCHEMA` 常量**。漏改 SCHEMA 会启动崩 `no such column`（踩过两次：
  discount_minor、accounts.channel）。
- 迁移分支按 `oldV < N` 顺序写，别忘了 `UPDATE meta SET value='N'`。
- **`onCreate` / `seed` 里只能用传进来的 `db` 句柄**，不能调 `setChannel()` / `insertXxx()`
  这类走 `writableDatabase` 的成员函数：那时 `onCreate` 还没返回，SQLiteOpenHelper 会抛
  `IllegalStateException: getDatabase called recursively`。**老库看不到这个崩**——只有
  新账本、以及全新安装的第一次启动会踩到（踩过一次：渠道属性回填）。
- **列名笔误也只有真机建库才炸**：`insertExpenseSubject` 写过 `group_flag`（真名是
  `is_group`），提现手续费那条路径一用就 `no such column`。改 SQL 时对着
  `onCreate` 的建表语句核一遍列名，别凭印象。

**UI / 覆盖层**

- `AmountPad`、`FilterSheet` 是直接 `addView` 到 Activity contentRoot 的 **overlay**，
  **不属于页面栈**：返回键必须在 `onBackPressed` 里显式先收（`isShowing()/dismiss()`），
  否则会出现「页面退了、面板还浮着」。
- 底部面板用「遮罩 + 面板两层 LinearLayout」而不是 FrameLayout+gravity，
  后者命中测试不稳（看着在、点不到）。
- 动画时长/曲线只用 `MotionSpec.*`；元素几何别手算（编辑页 ↔ FAB 的容器变换曾因
  手算 FAB 矩形错位，换成 View 的 pivot/scale 之后才对）。
- **`MdDialog` 是 `android.app.Dialog`，也就是独立窗口**，永远压在 Activity content 之上。
  `AmountPad` 挂在 content 上，所以「对话框里的金额框」点开面板会被对话框整个盖住
  （只有最下面两行键盘露出来，面板自己的「保存」点不到）。要弹面板的表单必须
  `MdDialog.fullscreen()`——全屏时 `AmountPad` 会挂进对话框自己的窗口（`MdDialog.hostFor`）。
- **拉丁语月份必须用属格**：主格 `September/October/November/December` 与英文**同形**，
  界面上看着像没翻译（用户就是这么报的）。`LA_MONTHS` 现在是属格，12 个月全不同形；
  `shortMonth` 用 `take(4)`，`take(3)` 会撞上英文缩写（Oct/Nov/Dec）
- **`LA_MONTHS` / `app_name` 这类不是 key 而是值**：`check_i18n.py` 只查 key 齐平与占位符，
  值等于英文它看不出来。改拉丁语文案时要**人眼过一遍**（尤其是 Sep–Dec、Coinbook 这类）
- **卡片内的左沿只有一条**：卡内边距 16 + 行内边距 16 = 32dp（这是图标列）；
  文字列再 +24 图标 +16 间距 = 72dp。标题/正文要对齐 32，分隔线 inset 要传 **56**
  （相对卡内容盒）——传 36 线头会扎在图标右半边，传 0 就是全宽线，同屏出现两种线最显杂
- **`MdDialog` 量内容高度必须按「内容真实宽度」量**：窗口宽是 `min(屏宽−48dp, 400dp)`，
  再减掉对话框左右各 24dp 的内边距。原来拿 88% 屏宽去量，提示文字按更宽的行宽折行、
  量出来偏矮，定高后最后一个输入框就被切掉一半（WebDAV 设置对话框踩过）
- 面板进了对话框窗口后，**返回键先被对话框吃掉**：要在 `setOnKeyListener` 里先收面板，
  否则按一下返回连表单和已填内容一起没了。

**真机自动化**

- SAF 的「打开/保存」选择器驱动不了 → 导入/导出端到端只能人工点
- `uiautomator` 里 **状态栏也有可点节点**：按文本/坐标点之前先按 `bounds` 过滤
  （例如只取 `y > 1000` 的节点），否则会点到「1 device connected」弹热点设置
- **长按要用 `input motionevent DOWN/UP`**：`input swipe x y x y 1500` 有时会被
  ScrollView 吃掉（版本号长按触发自检时踩过，连试两次都没反应）；`motionevent` 中间
  `sleep 1.5` 再 UP 才稳
- **别硬记坐标**：「设置 → 版本 x.y」那一行的 y 坐标随**界面语言**变（英文 1812 /
  拉丁语 1762，因为 About 那段说明文字的换行数不同），按死坐标会点到下面的段落、
  长按毫无反应还不报错。每次先 `uiautomator dump` 取 `text="Version ..."` 的 `bounds`
- 中文无法用 `adb shell input text` 输入；纯字母 + 回车最稳；`input text` 里字母后跟数字
  会被拼音候选吃掉
- 截图验证流程：`adb exec-out screencap -p > ~/x.png`（Termux 侧写文件）→ `scp` 回 Windows
  → 用 `read_image` 看；**不要**用 PowerShell 重定向接二进制
- 设备侧 `screenrecord` 写 `/data/local/tmp` 会 permission denied（除非有 root），
  抓动画改用「降低 `animator_duration_scale` 再连拍 screencap」
- 手机屏幕会锁：先 `input keyevent 224`；整轮前 `svc power stayon true`
- **手机侧 adb server 起不来 = TMPDIR 不可写**：报 `cannot open /tmp/adb.<pid>.log`，
  先 `export TMPDIR=/data/data/com.termux/files/usr/tmp` 再跑 adb
- **adbd 不监听 9999 时**（`adb connect localhost:9999` → Connection refused）：
  `su -c 'setprop service.adb.tcp.port 9999; stop adbd; start adbd'`，等两秒再
  `adb connect localhost:9999`。机器有 root（KernelSU），这招比去设置里开无线调试快
- **`tools/verify_smoke.ps1` 的前提**：文件必须存成 **UTF-8 with BOM**（改完一定要
  补 BOM，否则 PowerShell 5.1 按 ANSI 解码，中文全乱码）；App 语言必须是**中文**
  （`shared_prefs/coinbook.xml` 里 `lang=en` 时底部导航找不到「设置」，整轮直接失败——
  root 下把 `en` 改成 `zh` 再 force-stop 重启即可）
- **金额输入改成内置键盘后，脚本不能再 `input text`**：要点键盘按键。同一个窗口里
  表单自己也有 `1` / `0` / `保存` 这些同名节点，所以用键盘左上角的 `C` 当锚点：
  数字取「C 下方」的，`保存` 取「C 上方最近」的

**网络 / 环境**

- AFWall+ 之类防火墙会拦侧载 App 的局域网访问：`iptables -L -n -v` 看 `afwall` 链的
  uid 命中计数，现象是「Termux curl 通、App 连不上」
- `davUrl` 是 **bundle 文件的完整 URL**，不是目录（填目录会 `PUT /dav/ → 409`）
- GitHub raw / release CDN 直连不通，用手机代取或 `ssh -D` 动态转发

**文案**

- 用户可见文本按 `docs/COPY_STYLE.md`；新增文案必须中/英/日 + **拉丁语**（`L.kt` zh/en、
  `LJp.kt` ja、`LLa.kt` la）四语齐备，`Changelog.kt` 的条目只需中/英/日（拉丁语回退英文）
- **加完文案跑 `python tools/check_i18n.py`**：纯字符串表没有编译期保护，
  `L.t()` 找不到 key 时**直接把 key 显示到界面上**。3.9 就是只往 zh / ja 加了
  统计口径与导入预览的文案，英文界面露出 11 个 `stats_period_month` 这样的 key
- **拉丁语是彩蛋**（`LLa.kt`，`lang = "la"`）：Android 的系统 locale 里没有 `la`，
  所以它只出现在 App 内的语言菜单最后一项（`Latina`），不会跟随系统；
  `L.t()` 缺条目时回落英文，货币格式化用 `Locale.forLanguageTag("la")`（ICU 无此 locale，
  实际按「点作小数点」的通用形态输出）

## 验收基线（别让这些数字变差）

```
纯逻辑（kotlinc + java）   254 passed, 0 failed
SelfTest（真机）           19 项 PASS，schema = 13
check_i18n.py              zh=en=ja=la=309，used=269
verify_smoke.ps1（真机）   11 项 PASS（自检 / 多账本 / 预算 / 周期 / 凭证流水）
设备账本（2026-12-07）      entries 919 / 红字 0 / 账户 32 / 带时刻 784 / 汇率 1 条（USD 6.6805）
自检输出                   all entries balanced · 净资产 −¥34,823.76（资产 −¥34,823.76 / 负债 0）
```

## UI 铁律（3.8 起）

新增/修改 UI **必须严格按 M3 规范**，完整条款见 `README.md` 的「UI 规范（强制）」。
最容易犯的三条：

1. 尺寸/间距只用 `Tokens.kt` 的 `Space.* / Size.*`；字号只用 `TypeRole.*`；圆角只用 `Shape.*`
2. 组件只用 `Components.kt` 的工厂（chip / assist chip / 按钮四变体 / card / listItem /
   sectionHeader / segmentedButton / pressScale / m3CheckRow），**缺什么先往工厂加一个方法**
3. 动效只用 `MotionSpec.*`；状态层只用 `StateLayer.*`；可点元素必须有 ripple，
   FAB/图标按钮额外 `pressScale()`

提交前跑 README「提交前自检」里的四条 grep（裸尺寸 / 裸字号 / 硬编码颜色 / 裸时长）。

## 关键文件地图

| 文件 | 职责 |
| --- | --- |
| `MainActivity.kt` | 页面骨架、底栏/FAB、编辑器、导入导出入口、约 3000 行（下一步可拆） |
| `Ledger.kt` | 纯逻辑：凭证构造/校验、复式不变量、退款/手续费、周期、筛选匹配、退款匹配 |
| `Store.kt` | 数据门面：查询、统计、导入（Sprouts / 凭证 CSV）、同步快照、预算、维度 |
| `Db.kt` | SQLite schema（12）、迁移、CRUD |
| `Vouchers.kt` | 凭证 CSV 导出/回导、CSV 切分、Sprouts 账户映射 |
| `SproutsCsv.kt` | Sprouts 导出解析（Record / Discount / Refund / TransferRow） |
| `Components.kt` | M3 组件工厂（唯一允许拼 UI 的地方） |
| `L.kt` / `LJp.kt` / `LLa.kt` | 文案表：zh+en（`L.kt`）、ja（`LJp.kt`）、la（彩蛋，`LLa.kt`）；`L.t()` 走这四张表 |
| `Tokens.kt` | `Space` / `Size` / `Elev` 设计 token |
| `Type.kt` / `Palette.kt` / `Motion.kt` | 字阶 / 颜色与形状 / 动效（`MotionSpec`） |
| `AmountPad.kt` / `FilterSheet.kt` | 两个 M3 bottom sheet（金额输入、维度筛选） |
| `BottomSheet.kt` | 三个 bottom sheet 的公共骨架：遮罩 + 预测量滑入 + 跟手下拉关闭 + 返回键收面板 |
| `HomeCalendar.kt` | 首页的只读月历（每天净额 + 今天标记），数据走 `Store.dailyNet`，跟随维度筛选 |
| `MoreSheet.kt` | FAB 长按的「更多」面板：转账 / 往来 / 报销 / 期初（全部复用现有凭证模型，无新 schema） |
| `Dialogs.kt` | `MdDialog`（长列表自动包 ScrollView、28dp 圆角、标题 24sp） |
| `ReportsPage.kt` / `AccountsPage.kt` / `RecurringPage.kt` / `VouchersPage.kt` | 二级页面 |
| `HomeCalendar.kt` | 首页只读月历（日号 + 当天净额；数据来自 `Store.dailyNet`） |
| `TimePicker.kt` / `DatePicker.kt` | 手搓的 M3 时刻 / 日历选择器（对话框内容，不是 Dialog 本身） |
| `tools/test_ledger.ps1` + `tools/LedgerTest.kt` | 纯逻辑断言（171 项） |
