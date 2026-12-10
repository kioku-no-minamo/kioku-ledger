# 交接（3.29 · 多币种 P0–P2 / 汇率表页 / CSV 按行带币种）

> 给「下一个接手的人（或 AI 会话）」：当前状态、已定决策、下一步、这个仓库特有的坑。
> 动手前先读 `README.md`（含**强制的 UI 规范**）与 `docs/COPY_STYLE.md`。
> 历史版本细节看 `CHANGELOG.md`；这份文件只写「现在是什么样」和「为什么是这样」。

## 0. 先花 30 秒确认这份文件没过期

```bash
cd ~/workspace/coinbook
git log --oneline --decorate -5        # 最新 tag 和 HEAD 是不是同一个
git rev-list --count v3.29..HEAD       # 0 = 没有未发版提交
```

**交接文档最容易过期**：上一手说「没有未发版提交」，实际当时已经有 10 个。
这份文档写的时候 `v3.29` 之后还有两笔：`656ba51`（补 Windows 侧测试脚本的编译清单）
和这次重写本文件本身。**以 `git rev-list --count` 的输出为准**，别抄文字里的数字。

## 1. 这是什么

Android 端**纯本地**记账 App：SQLite 一本账一个文件，严格复式（凭证 ≥2 腿、借贷必平），
WebDAV 整包 JSON 同步，四语界面（中 / 英 / 日 / 拉丁语彩蛋）。

硬约束（别引入）：

- **不用 Gradle、不用 AndroidX、不用 Compose**。构建是 `aapt2 → javac(R) → kotlinc → d8 →
  zip → zipalign → apksigner`，见 `build.sh` / `build.ps1`。
- **UI 手搓**：M3 组件全部在 `Components.kt` 里用 `LinearLayout` 拼，尺寸只取 `Tokens.kt`。
- **金额永远是整数「分」**（`amount_minor`），显示才格式化。
- 界面文本四语齐备，`tools/check_i18n.py` 是唯一的保护（漏 key 会直接显示 key）。

## 2. 一分钟上手

直接在手机 / Termux 里做（仓库就在 `~/workspace/coinbook`）：

```bash
cd ~/workspace/coinbook
./build.sh                       # 产物 Coinbook-<versionName>.apk（约 11 MB）

# 纯逻辑断言（254 项）：编译器要的源文件清单在下面，漏一个就编不过
kotlinc -nowarn -include-runtime -d ~/tmp/lt.jar \
  app/src/main/java/dev/m/coinbook/{Ledger,Vouchers,Calc,Money,Holidays,Currency}.kt \
  tools/LedgerTest.kt && java -jar ~/tmp/lt.jar

python tools/check_i18n.py       # 四语文案表齐平
```

装包与自检：

```bash
export TMPDIR=/data/data/com.termux/files/usr/tmp     # /tmp 在 Termux 不可写
adb connect localhost:9999                            # 连不上见 §9「真机自动化」
adb install -r Coinbook-3.29.apk
adb logcat -c; adb shell am start -n dev.m.coinbook/.MainActivity
# 设置页 → 长按「版本 x.y」→ 19 项自检写进 logcat
adb logcat -d -s CoinbookSelfTest
```

Windows 侧（工具链 `C:\ProgramData\coinbook-toolchain`，Kotlin 2.4.21 + android-37.0 +
build-tools 36）：

```powershell
Set-ExecutionPolicy -Scope Process Bypass -Force
.\build.ps1                 # 构建
.\deploy.ps1 -NoShot        # 构建 + 推包 + 安装 + 启动 + 健康检查
.\tools\test_ledger.ps1     # 与上面 kotlinc 那条等价
```

## 3. 当前状态

**版本**：`3.29 / versionCode 43`，tag `v3.29`；HEAD 上另有 1 个未发版的提交（见 §0）。

**数据层**：严格复式，SQLite（每本账一个 db 文件），schema **14**：

```
meta / accounts / entries / postings / projects / merchants / tags / entry_tags
/ budgets / recurring_rules / rates / rate_history   (+ books.json 账本注册表在 files/)
```

多币种引入的四列（schema 13）：

| 位置 | 列 | 含义 |
| --- | --- | --- |
| `accounts` | `currency` | 账户币种（费用/收入科目恒为本位币） |
| `entries` | `base_currency` | **这张凭证记账时**的本位币（切本位币后不重算，见 §5） |
| `postings` | `orig_minor` / `orig_currency` / `rate_micro` | 原币金额 / 币种 / 汇率快照；本币腿 `orig_minor = amount_minor`、币种空串 |
| `rates` | `currency` / `rate_micro` / `updated_at` | 1 单位外币 = rate/1e6 单位**当前**本位币 |

**设备账本实测（2026-12-07，默认账本 `Default book`，跑 3.29 自检）**：

| 项 | 值 |
| --- | --- |
| 凭证（entries） | 919（全部可见，红字 0） |
| 账户 | 32（叶子 27） |
| 商户 / 项目 | 87 / 1 |
| 带时刻（`time_min`） | 784 |
| 挂了维度的分录 | 682 |
| 外币分录腿 | 8（只有 USD：用户自己把 `ICBC Visa Dollars` 按 6.6805 重标过） |
| `rates` | 1 条真实汇率（USD = 6.6805）+ 本位币自身一行 |
| 净资产 | **−¥34,823.76**（资产 −¥34,823.76 · 负债 0） |

> **别把条数当断言**：这些数一直在变（用户天天记账）。自检只查不变量
> （平衡、无悬挂引用、schema 版本、导出回导一致），不查具体条数。

**测试基线**：

```
纯逻辑（kotlinc + java）   260 passed, 0 failed
SelfTest（真机）           20 项 PASS，schema = 14（含导出回导 added=0 / updated=0）
check_i18n.py              zh=en=ja=la=350，used=306
```

## 4. 记账模型（不变量，改任何东西都不能破）

- **严格复式**：每张凭证 Σ `sign(type)·amount = 0`；`Ledger.balanced` / `validate` 是唯一判据。
- **符号按「自身正常方向为正」**：资产/费用借正，负债/权益/收入贷正。
- **删除 = 红字冲销**（`reversalOf` 指向原件、**沿用原件日期**），原件仍在库里，回收站可撤回。
- **期初余额**：输入目标值，差额进权益「期初余额」，可重复执行（幂等）。
- **转账**：借 to / 贷 from，净资产恒不变；跨币种走 `Ledger.transferFx`（原币记在币种不同的那一侧）。
- **折扣**：`discount_minor` + `discount_note`，**只记录不进分录**；退款是独立镜像凭证（`refundOf`）。
- **报表**：净资产 / 试算平衡 / 会计等式是硬断言，不平就红着显示——这一页同时是「账本体检」。
- **标签**是凭证级（`entry_tags`）；**项目 / 商户**挂在分录上（本库习惯挂在科目腿）。
- **筛选语义**：多选 = AND（`Ledger.matchesFilters`）；「某一天 / 只看支出」与维度筛选共用一个
  `DimFilter` 列表，但**顶部三个数字只跟维度 + 某一天走**，方向筛选只作用于列表。

## 5. 多币种：走到哪一步了

方案是**双金额 + 本位币不重算（R2）**：

- `postings.amount_minor` **恒为记账本位币**，平衡与所有报表只认它；
- 另存 `orig_minor` + `orig_currency` + `rate_micro`（记账那一刻的快照）；
- 每张凭证记 `base_currency`，**报表按 `rates` 表两级折算**（凭证本位币 → 当前本位币）；
- 缺汇率**不按 1.0 兜底**：`Ledger.convert` 返回 null，报表显式报「N 笔缺汇率」。

已发版：

| 阶段 | 版本 | 内容 |
| --- | --- | --- |
| P0 地基 | 3.23 | schema 13、迁移（老数据一律本位币 / 汇率 1.0）、`Ledger.convert` |
| P1a 币种与账户 | 3.24 | 9 个币种清单（`Currency.kt`，JPY/KRW 0 位小数）、账户可设币种、有分录则拒改 |
| P1b 外币记账 | 3.25 | 记账页汇率行（记住上次）、先按原币输入、列表按原币、缺汇率拒存 |
| P1c 重标历史 | 3.26 | 有历史的账户改币种：填一次性汇率 → 预演 → red 确认 → 自动整包快照 |
| P2 报表口径 | 3.27 | 账户行按原币、组小计标注「本位币折算」、新增「按币种」汇总卡 |
| 汇率表页 | 3.28 | 设置 → 汇率：逐币种看 / 改 / 删（留空即删） |
| CSV 外币 | 3.29 | 导出按行写 `Currency` / `Amount`(原币) / `Currency rate`(快照) + 第 21 列 `Base amount` |

**P3 本位币切换（已完成，未发版）**：

- 设置 → 本位币：选币种 → **预演**（要折算多少条 / 净资产 `¥→$` / 缺哪些汇率 / 几条会掉出报表）
  → red 确认 → 切换；切换前自动落 `backup-base-*`
- **历史金额不动**，报表按 `entries.base_currency` + `rates` 两级折算（`Store.convertForReport`）；
  切到 USD 时整张 `rates` 按新基准缩放（`new = old × 1e6 / r`）
- 缺汇率不兜底：汇率页顶部显示「有 N 条凭证缺汇率」
- **踩过的坑**：平衡是 `Σ sign(type)·amount = 0`（收入凭证两条腿都是正数），折算吃残差必须
  按 `balanceSign` 带符号算，否则会把收入腿翻成负数；新建凭证要在插入时按当前本位币打标
  （`Store.tagBase`），`Ledger.expense/income` 的构造器不知道本位币

**CSV 的文件本位币（已补）**：导出末尾追加第 22 列 `Base currency`；回导时文件本位币 ≠
当前本位币就按当前汇率把 `Base amount` 折过来（缺汇率跳过，不兜底）；老文件没这列 → 行为不变。

**汇率历史 + 批量拉取（已补，schema 14）**：`rate_history` 表在 `Db.setRate` 里自动追加
（值变化才写，source = manual/fetch/base/relabel/migrated）；汇率页对话框里能看最近 5 条并
点一条填回；底部「批量拉取」从 frankfurter.app 拉 ECB 参考价（只覆盖拉得到的币种）。

**还没做的**：没有（多币种这一块按 §5 的清单已经清完）。

**已知的数据事实**：用户自己把 `ICBC Visa Dollars`（id 25）按 6.6805 重标了 8 条分录，
所以净资产从 −¥34,126.28 变成 −¥34,823.76。这是**改账**，不是 bug。

**多币种还剩的具体缺口（2026-12-07 盘点，别当成已做完）**：

| 缺口 | 现状 | 影响 |
| --- | --- | --- |
| ~~报表没调用 `Ledger.convert`~~ | **已补**：`Store.convertForReport` + `balanceSign` 带符号吃残差 | 切换本位币后报表口径正确 |
| ~~「N 笔缺汇率」没有 UI~~ | **已补**：汇率页顶部「有 N 条凭证缺汇率」 | 不按 1.0 兜底这件事真的报出来了 |
| CSV 的 `Currency rate` 相对**文件当时**的本位币 | 导入时当成本位币是当前的 | 切过本位币后，旧文件里的汇率不能直接用 |
| `SproutsCsv.isoCurrency` 只有 5 个符号 | `¥ $ € £ ₩`，没有 `JP¥ / HK$ / S$ / NT$`，兜底是 `CNY` | 本位币若成 JPY，导出会把本币行写成 `CNY`（真 bug） |
| **老格式导入完全不读 `Currency` / `rate`** | `SproutsCsv` 的 Record 只有金额 | 第三方 Sprouts 文件里的外币账全部按本位币入账（3.29 只修了自己的凭证 CSV） |
| 汇率表没有「本位币变了汇率就失效」的提示 | 页面只显示当前值 + 更新时间 | 切本位币那天，用户不会知道表里的数全换了含义 |

## 6. 加列 / 改 schema 的规矩

- **必须同时改三处**：`Db.onCreate` 的建表 SQL、`Db.onUpgrade` 的分支、`Ledger.SCHEMA` 常量。
  漏改 SCHEMA 会启动崩 `no such column`（踩过两次：`discount_minor`、`accounts.channel`）。
- 迁移分支按 `oldV < N` **升序**写，每段末尾 `UPDATE meta SET value='N'`（顺序错乱过一次，
  会把 `meta.schema` 写成 11）。
- `onCreate` / `seed` 里只能用传进来的 `db` 句柄，不能调走 `writableDatabase` 的成员函数
  （会抛 `getDatabase called recursively`；**只有新账本和全新安装首启**会踩到）。
- 列名笔误同样只有真机建库才炸（写过 `group_flag`，真名 `is_group`）。改 SQL 时对着建表语句核一遍。

## 7. 已定决策（改动前先看，别推翻）

| 项 | 决定 |
| --- | --- |
| 存储 / 同步 | SQLite 每本账一个文件；WebDAV 整包 JSON 快照，合并单位 = 凭证 |
| 金额 | 整数「分」；显示按 locale，JPY/KRW 0 位小数，JPY 符号是 `JP¥` 区分人民币 |
| 科目 vs 账户 | 数据层同一张 `accounts`（5 类 type），UI 分「科目」「账户」两组 |
| 预算 | 按 (科目, 月) 存；进度只拿已设预算的科目比 |
| 周期 | 同一张 `recurring_rules`；启动时补记，凭证日期取到期日 |
| CSV 导出 | 按凭证拆行（两腿 1 行、多腿 N−1 行）+ `Entry ID` + `Base amount`；回导按 Entry ID 幂等替换 |
| 导入预览 | 与真正导入同一套解析（`Vouchers.entryOf`），所以预览数字就是结果 |
| 维度筛选 | 多选 = AND |
| 三个数字 | 顶部支出/收入/结余只跟维度 + 某一天；「只看支出/收入」只筛列表 |
| 首页密度 | 首页的问题是「一屏能看到几条账」，不是美化：大标题 120dp / 收起 40dp、月份条与筛选同一行、hero 卡 16dp、日历默认收起一行 |
| 日历形态 | 默认收起成一行（今天或选中日那一周），点表头展开；**别改成走 `showPage`**（会弹回顶部） |
| 结余 tile | 不是筛选，是**导航**（去报表页），带 `>` |
| 账本名 | 是用户数据（`books.json`），**不走 `L.t()`**；内置那本存空串 = 出厂默认，显示时取 `book_default` |
| 时刻 | 可选（`entries.time_min`）；**新记一笔默认不记**，`00:00` 是占位符不是午夜 |
| 二级页返回 | 回到**进来的那一页**（`SECONDARY_PAGES` + `pageOrigin`），底栏高亮同口径 |
| 记账法 / 删除 | 严格复式；删除 = 红字冲销，物理不删 |

## 8. 下一步（按优先级）

1. **P3 本位币切换**（最大的一块）：两级折算、预演 + 快照、CSV 汇率口径（见 §5）。
2. ~~备份回灌~~ **已完成**：设置 → 备份与恢复（`BackupsPage.kt`）。恢复是**替换**语义，
   先预演（加回 / 删除 / 改回），恢复前自动落 `backup-before-restore-*`。
   同时修掉整包快照的两个漏项（归档维度、本位币汇率行，见 §9）。P3 可以直接复用它的
   「预演 + 整包快照」这套骨架。
3. `MainActivity.kt` **3522 行**待拆（页面骨架 / 记账表单 / 导入导出 / 同步各自成文件）。
4. **55 处**一次性 `dp(<数字>)` 字面量（图表高度 150/210、dialog 宽 400、1dp 分隔线）收尾 token 化。
5. 快速筛选是内存态：换月会清掉「某一天」；选中某天后列表回顶部（整页重建）。
6. 功能方向：桌面小组件（本月支出 + 预算进度）、分类自定义排序、报表按维度看。

## 9. 这个仓库的坑（都踩过）

### 真机自动化

- **`adb` 起不来先看 TMPDIR**：报 `cannot open /tmp/adb.<pid>.log` 就
  `export TMPDIR=/data/data/com.termux/files/usr/tmp`。
- **adbd 不监听 9999**（`adb connect` 被拒）：`su -c 'setprop service.adb.tcp.port 9999;
  stop adbd; start adbd'`，两秒后再连。机器有 root（KernelSU）。
- **别硬记坐标**：「设置 → 版本 x.y」那一行的 y 随**界面语言**变（英文 1812 / 拉丁语 1762，
  About 说明文字换行数不同）。按死坐标会点到下面的段落——长按毫无反应且**不报错**。
  每次先 `uiautomator dump` 取 `text="Version ..."` 的 `bounds`。
- **长按用 `input motionevent DOWN` → `sleep 1` → `UP`**；`input swipe x y x y 1500`
  有时被 ScrollView 吃掉。
- **键盘弹起后对话框整体上移**，按钮坐标跟着变：先截一张再点（表单对话框里点 Save
  点空了一次，被当成点遮罩、直接关掉了）。
- SAF 的「打开/保存」选择器驱动不了 → 导入/导出端到端只能人工点。
- `uiautomator` 里**状态栏也有可点节点**：先按 `bounds` 过滤（例如 `y > 1000`）。
- 中文无法用 `input text`（拼音候选吃掉）；纯字母 + 回车最稳。
- 截图：`adb exec-out screencap -p > ~/x.png`（Termux 侧写文件），别用 PowerShell 重定向接二进制。

### 设备上跑脚本（真出过事故）

- **永远不要用命令名当 shell 函数名**（写过 `head() { … | head -3; }`，无限递归、
  几秒塞满进程表，表现像「App 的 bug」）。辅助函数一律加前缀，外部命令写全名，
  可能跑飞的脚本套 `timeout 20`。
- 脚本崩了先看 `cat /proc/loadavg`、`ps -A | wc -l`，别急着怀疑 App。

### 构建 / 批量替换

- `build.ps1` **只能写英文注释**（无 BOM + PowerShell 5.1 按 ANSI 解码，中文会吞下一行）。
- d8 的输入必须是 jar；中文不要内联进 PowerShell 字符串，改用 Python 脚本。
  Python 写 Kotlin 源码时 `$` 要注意：`L.kt` 里是 `%1\$d` 形态。
- **批量替换用 Python 逐条 `assert old in text`**：PowerShell 嵌套数组只有一个元素时会被
  展平，曾对整份文件做了字符级替换（`Posting` → `Poeting`）。

### CSV / 导入导出

- **多行备注必须用 `Vouchers.splitRecords`**，按 `\n` 硬切会把记录拆碎、后面列全部错位。
- **账户名不是主键**：库里有两个「其他」（`other` / `other_in`），回读索引是
  `Map<String, List<Account>>`，按 `Type` 选类型对的。
- **`Date time` 的 `00:00` 是占位符**：回读当「没有时刻」；导入不能用空时刻覆盖库里的
  `time_min`（`Store.keepTime`）。
- **外币不能只写本位币金额**（3.29 修的）：`Amount` 跟 `Currency` 走，`Currency rate` 写
  记账那一刻的快照；重标残差补过的腿 `amount × rate ≠ amount`，所以还要第 21 列 `Base amount`。
- **`Ledger.differs` 不比分录顺序**（3.29 改的）：CSV 一行一个账户，回导时科目腿总在最前，
  库里有些凭证原本第一腿是另一条；比顺序会让重复导入每次报「更新 72 条」。
- 自检里有三条端到端不变式：导出分组数 = 可见凭证数、回导后每条都平衡、
  **自己的导出再导入必须 added=0 / updated=0**。

### 数据库

见 §6。

- **`db.rates()` 会在内存里补一个本位币行**（`putIfAbsent`），拿它判断「本地已有这条汇率」
  会让本位币的 1.0 **永远写不回库**：新账本、快照恢复后都少一行。判断存在性要用
  `db.rateRows().keys`（物理行）。
- **整包快照要带归档维度**：`bundleJson` 曾经用「只取未归档」的项目 / 商户，恢复和换设备
  同步会把归档的那些悄悄丢掉（实测丢过 1 项目 + 1 商户）。用 `allProjects()` / `allMerchants()`。

### UI / 覆盖层

- `AmountPad` / `FilterSheet` / `MoreSheet` 是 `addView` 到 Activity content 的 **overlay**，
  **不属于页面栈**：返回键要在 `onBackPressed` 里先收。
- **`MdDialog` 是独立窗口**，永远压在 content 之上；要弹金额面板的表单必须
  `fullscreen()`（面板才会挂进对话框自己的窗口）。
- **`MdDialog` 量高度必须按内容真实宽度**（窗口 `min(屏宽−48dp, 400dp)` − 左右各 24dp）；
  按 88% 屏宽量会把最后一个输入框切掉（WebDAV 设置踩过）。
- **卡片内只有一条左沿**：卡内边距 16 + 行内边距 16 = 32dp 是图标列，文字列 72dp；
  分隔线 inset 传 **56**。**没有前置图标的列表（如汇率页）要传 16**，否则线头扎在文字右边。
- 动画只用 `MotionSpec.*`；元素几何别手算。
- **拉丁语月份必须用属格**（主格 Sep–Dec 与英文同形，看着像没翻译）；`shortMonth` 用 `take(4)`。
- `LA_MONTHS` / `app_name` 这类是**值**不是 key，`check_i18n.py` 看不出来，要人眼过。

### 文案

- 新增文案必须中/英/日/拉丁四语齐备（`L.kt` zh+en、`LJp.kt` ja、`LLa.kt` la）；
  `Changelog.kt` 只要中/英/日（la 回落英文）。
- **提交前必跑 `python tools/check_i18n.py`**：找不到 key 会**把 key 显示到界面上**（3.9 泄露过 11 个）。

## 10. 发版流程（五步，别漏）

1. `AndroidManifest.xml`：`versionCode` +1、`versionName` 改成 `MAJOR.MINOR`
2. `AppInfo.FALLBACK_VERSION` 同步
3. 三份文档：`CHANGELOG.md`、`Changelog.kt`（App 内更新日志）、`README.md`（badge + 版本表 + 「当前发布版本」）
4. `docs/HANDOFF.md`：状态行、最新版本小节、测试基线数字
5. `./build.sh` → `adb install -r` → 长按版本号跑自检 → 提交 → `git tag -a vX.YZ` → `git push origin main --tags`

提交前再跑一遍 README「提交前自检」里的四条 grep（裸尺寸 / 裸字号 / 硬编码颜色 / 裸时长）。

## 11. 关键文件（按「改什么找谁」）

| 文件 | 职责 |
| --- | --- |
| `MainActivity.kt` | 页面骨架（0 首页 / 1 统计 / 2 设置 / 3 编辑 / 4 账户 / 5 报表 / 6 周期 / 7 凭证 / 8 汇率）、底栏 / FAB、记账表单、导入导出入口；**3522 行**，**该拆** |
| `Ledger.kt` | 纯逻辑：凭证构造与校验、复式不变量、退款/手续费、周期、筛选匹配、`convert` / `baseOf` / `origOf` / `relabelEntry` |
| `Store.kt` | 数据门面：查询、统计、导入（Sprouts / 凭证 CSV）、同步快照、预算、维度、汇率、重标与备份 |
| `Db.kt` | SQLite schema 13、迁移、CRUD（含 `rates`） |
| `Vouchers.kt` | 凭证 CSV 导出 / 回导、RFC4180 简化切分、账户名映射、**外币列与 `Base amount`** |
| `SproutsCsv.kt` | Sprouts 导出解析（Record / Discount / Refund / TransferRow） |
| `Currency.kt` | 9 个币种清单、符号、小数位、按币种格式化（不依赖 `L`，能在纯逻辑测试里跑） |
| `Components.kt` | M3 组件工厂（唯一允许拼 UI 的地方） |
| `L.kt` / `LJp.kt` / `LLa.kt` | 四语文案：zh+en / ja / la（彩蛋） |
| `Tokens.kt` | `Space` / `Size` / `Elev` |
| `Type.kt` / `Palette.kt` / `Motion.kt` | 字阶 / 颜色与形状 / 动效 |
| `RatesPage.kt` | 汇率表页（逐币种看 / 改 / 删 / 历史 / 批量拉取） |
| `RateFetch.kt` | 批量拉取汇率（frankfurter.app / ECB，后台线程 + 主线程回调） |
| `BackupsPage.kt` | 备份与恢复页（快照列表 / 预演 / 恢复 / 手动备份） |
| `ReportsPage.kt` / `AccountsPage.kt` / `RecurringPage.kt` / `VouchersPage.kt` | 二级页面 |
| `HomeCalendar.kt` | 首页只读月历（日号 + 当天净额，数据来自 `Store.dailyNet`） |
| `Dialogs.kt` | `MdDialog`（28dp 圆角、24sp 标题、长列表自动滚、`fullscreen()`） |
| `DatePicker.kt` / `TimePicker.kt` | 手搓的日历 / 时刻选择器（对话框内容，不是 Dialog 本身） |
| `AmountPad.kt` / `FilterSheet.kt` / `MoreSheet.kt` / `Keypad.kt` / `BottomSheet.kt` | 三个半屏面板（金额 / 筛选 / 更多）+ 键盘本体 + 公共骨架 |
| `SelfTest.kt` | 真机自检 19 项（不平衡、悬挂引用、导出回导、外币往返、汇率表） |
| `tools/LedgerTest.kt` + `tools/test_ledger.ps1` | 纯逻辑断言 260 项（Windows 侧脚本要带 `Currency.kt`） |
| `tools/check_i18n.py` | 四语文案表齐平 + 占位符一致性 |
| `tools/verify_smoke.ps1` | 真机冒烟 11 项（**前提**：UTF-8 with BOM、App 语言必须中文） |

## 12. 验收基线（别让这些数字变差）

```
纯逻辑（kotlinc + java）   260 passed, 0 failed
SelfTest（真机）           20 项 PASS，schema = 14（含导出回导 added=0 / updated=0）
check_i18n.py              zh=en=ja=la=350，used=306
verify_smoke.ps1（真机）   11 项 PASS（自检 / 多账本 / 预算 / 周期 / 凭证流水）
设备账本（2026-12-07）      entries 919 / 红字 0 / 账户 32 / 带时刻 784 / 外币腿 8 / 汇率 1 条
自检输出                   all entries balanced · 净资产 −¥34,823.76（资产 −¥34,823.76 / 负债 0）
```
