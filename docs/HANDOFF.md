# 交接（v3.56 · HEAD = tag v3.56）

> 给「下一个接手的人（或 AI 会话）」：现在是什么样、为什么是这样、下一步做什么、哪些坑不能踩。
> 动手前先读 `README.md`（含**强制的 UI 规范**）和 `docs/COPY_STYLE.md`。
> 每个版本的细节看 `CHANGELOG.md`；这份文件只写**现状与决策**，不复述历史。

## 0. 先花 30 秒确认这份文件没过期

```bash
cd ~/workspace/minamo-ledger
git log --oneline --decorate -5        # 最新 tag 和 HEAD 是不是同一个
git rev-list --count v3.56..HEAD       # 0 = 没有未发版提交
```

**这份文件最容易过期**：上一手写「没有再未发版的提交」，实际憋了 8 笔才发 3.30。
**以命令输出为准，别抄文字里的数字。**

### 3.56（2026-12-19）交接速览

- 版本 **3.56 / versionCode 70**，tag `v3.56`；项目名 Minamo Ledger，包名 `com.kiokunominamo.ledger`
- 本地目录：`D:\Documents\deepseek-harness\default-workspace\minamo-ledger`
- 今天连发三版：**3.54 桌面小组件** + **3.55 科目自定义排序与隐藏** + **3.56 M3 Expressive 重做 Reports / 设置 → 关于**
- **3.56 重点**：Reports 从「一串同级标题 + 同款白卡」改成 hero（净资产）→ 两张 tonal 体检卡（试算 / 会计等式）→ 分组大号小计 + 下沉明细（账户余额）→ 两张 tonal 工具卡；关于改成品牌卡，GitHub 与 Changelog 并排为操作按钮，不再显示裸 URL。调研与映射见 `docs/M3E_NOTES.md`
- 手机：3.56 已覆盖安装；小组件仍在桌面第 5 页作验收样张（用户可自行移除）；真机数据 919 条，无预算 / 无周期规则，自检 22 项 PASS、`visible=919/919`、net=-34823.76（2026-12-19）
- 真机 App 语言写这份时是 **English**（验证脚本需要中文时会临时切换再切回）；测试期间临时改的预算 / 分类 / 语言均已还原
- **还没做的事都在 §8**：功能方向只剩 1 项（报表按维度看）+ 已知限制 + 待验的小尾巴

## 1. 这是什么

Android 端**纯本地**记账 App：SQLite 一本账一个文件，严格复式（凭证 ≥2 腿、借贷必平），
WebDAV 整包 JSON 同步，四语界面（中 / 英 / 日 / 拉丁语彩蛋）。

硬约束（别引入）：

- **不用 Gradle、不用 AndroidX、不用 Compose**。构建是 `aapt2 → javac(R) → kotlinc → d8 →
  zip → zipalign → apksigner`，见 `build.sh` / `build.ps1`。
- **UI 手搓**：M3 组件全部在 `Components.kt` 里用 `LinearLayout` 拼，尺寸只取 `Tokens.kt`。
- **金额永远是整数「分」**（`amount_minor`），显示才格式化。
- 界面文本四语齐备，`tools/check_i18n.py` 是唯一的保护（漏 key 会**把 key 显示到界面上**）。

## 2. 一分钟上手

手机 / Termux 里（仓库就在 `~/workspace/minamo-ledger`）：

```bash
cd ~/workspace/minamo-ledger
./build.sh                       # 产物 MinamoLedger-<versionName>.apk（约 11 MB）

# 纯逻辑断言（262 项）：编译器要的源文件清单必须写全，漏一个就编不过
kotlinc -nowarn -include-runtime -d ~/tmp/lt.jar \
  app/src/main/java/com/kiokunominamo/ledger/{Ledger,Vouchers,Calc,Money,Holidays,Currency}.kt \
  tools/LedgerTest.kt && java -jar ~/tmp/lt.jar

python tools/check_i18n.py       # 四语文案表齐平
```

装包与自检：

```bash
export TMPDIR=/data/data/com.termux/files/usr/tmp     # /tmp 在 Termux 不可写
adb connect 127.0.0.1:9999                            # 连不上见 §9「真机自动化」
adb install -r MinamoLedger-<版本>.apk
adb shell am start -n com.kiokunominamo.ledger/.MainActivity
# 设置页 → **长按**「Version x.y」那一行 → 22 项自检写进 logcat
adb logcat -d -s MinamoLedgerSelfTest
```

Windows 侧（工具链 `C:\ProgramData\minamo-ledger-toolchain`：Kotlin 2.4.21 / android-37.0 /
build-tools 36）：

```powershell
Set-ExecutionPolicy -Scope Process Bypass -Force
.\build.ps1                 # 构建
.\deploy.ps1 -NoShot        # 构建 + 推包 + 安装 + 启动 + 健康检查
.\tools\test_ledger.ps1     # 与上面 kotlinc 那条等价（262 项）
```

## 3. 当前状态

**版本**：`3.56 / versionCode 70`（tag `v3.56`）。本版内容：

| 内容 | 说明 |
| --- | --- |
| M3E Reports（3.56） | 主结论净资产占 `primaryContainer` 非对称大圆角 hero（TL/TR/BL 48、BR 16；DisplayMedium 强调字重 + 自动缩字 + tertiaryContainer 圆盘 + 全部校验状态）；试算 / 会计等式改为自带标题和状态的 `secondaryContainer` / `tertiaryContainer` 32dp 体检卡；等式先并排 `Assets−Liabilities = Equity+surplus` 再 2 列小网格；账户余额 = surfaceContainerLow 组卡 + 下沉 surfaceContainerHigh 明细面板（大号小计 + account count + 折算说明）；多币种 / 工具区同套容器 |
| M3E Tools / 关于（3.56） | 凭证流水 / 回收站收成两张并排 tonal 行动卡（32dp 圆角、圆形图标、计数，回收站为空不可点）；关于 = `surfaceContainerHigh` 品牌卡（ABOUT overline + 可长按版本胶囊 + launcher 图标 + TitleLarge 应用名 + BodyMedium 说明 + Changelog tonal / GitHub outlined 并排按钮 + 开源 caption）；原始 GitHub URL 只进 contentDescription / 失败 toast |
| M3E tokens / motion（3.56） | `Shape.LPlus 20 / XLPlus 32 / XXL 48`；`Size.heroOrb 56 / actionIconOrb 40 / actionTileMin 128 / brandMark 48 / sectionMarkW/H`；`Motion.expressiveSpatial = OvershootInterpolator(0.9)` + `MotionSpec.expressiveMs`；`m3Button` 与行动卡 `pressScale(0.97)` 弹性按压；成功状态 = on 色 10% 状态层 + 勾，失败才 errorContainer |
| 真机验证（3.56） | 浅色 / 深色、英文 / 中文 Reports 与 About 截图核对；版本胶囊长按 SelfTest 22 项 PASS；Changelog 打开、GitHub 拉起 GitHub App、Vouchers tile 进入流水页、回收站空态不可点；1216×2640 ColorOS Android 16 |
| 科目排序 | 账户与科目页：分组行固定在每类前面，可见科目按 `sort_order`，隐藏科目排最后；科目菜单 `上移 / 下移 / 重命名 / 隐藏 / 显示`；隐藏行变暗 + `已隐藏`；同类最后一个可见科目不可隐藏；`Db.setCategoryLayout` 单事务写回连续 rank |
| 编辑安全（3.55） | 旧凭证若挂在隐藏科目，编辑时把该隐藏科目保留在 chip 行末尾并保持选中；分类从分录真实 `accountId` 读回（自建科目不再塌成 "other"）；付款账户也从分录读回（不再沿用上次草稿把微信改成现金） |
| 选择器跟随（3.55） | 记账页 chip 按自定义顺序、默认选第一个可见；预算 / 周期选择器按顺序只列可见，但已设预算 / 已有规则挂着的隐藏科目仍保留；首页按科目预算卡片按新顺序；同步 merge 条件加 `sortOrder` |
| 真机验证（3.55） | 下移餐饮 → 交通/餐饮…；隐藏餐饮 → 变灰带 Hidden；新建默认交通且列表不含餐饮；编辑旧「餐饮 / 微信」记录仍选中两者，保存后 DB 两腿仍 account 11 + 4、现金未变；测试后恢复原库（919，排序 / 隐藏还原） |
| 桌面小组件 | `Widget.kt`：`LedgerWidgetProvider` + `RemoteViews`；3×2 / `resizeMode=horizontal\|vertical`、`updatePeriodMillis=30min`、`previewLayout`（31+）+ `previewImage`（26–30）；`onUpdate` / `onAppWidgetOptionsChanged` 用 `goAsync()` + 单线程后台队列，`onResume` / `onStop` 触发刷新；点击用不可变 `PendingIntent` 回 `MainActivity` |
| 小组件版面 | 品牌 + 月份、本月支出大字（24–36sp 自动缩）、预算行（短标签 Budget / Left / Over）、6dp 进度条；未设预算显示「设置月度预算」；超支进度条 / 文案用 error 色；深浅色、Android 12+ 动态色、四语跟随 App 内语言；整块合并一条 accessibility 摘要 |
| 预算口径共用 | `Ledger.budgetMeter()`（纯函数）+ `BudgetMeter`；首页 hero 与小组件同源：按科目设预算只比较已设预算科目，否则回落旧单一总额；未设额度 `over=false`、比例 0 |
| 日语旧名修复 | `LJp.kt` 的 `app_name` 从改名遗漏的「コインブック」改为 `Minamo Ledger`（影响 AppBar 与小组件品牌） |
| 真机验证 | 小组件在 ColorOS 桌面（1216×2640）实放 3×2：未设预算 / 预算 ¥300 剩余 ¥14.31 / 预算 ¥1 超支 ¥284.69 / 拉丁语与中文 / 覆盖安装后残留绑定与点击打开均通过；临时预算已清零还原 |
| 验证脚本 | `verify_smoke.ps1` 修「自检在页底 → 账本行找不到」、改 `motionevent` 长按；3.56 起 Reports 入口由「全部凭证」行改成 Tools 的「凭证流水」tile（脚本已同步）；3.54 / 3.55 / 3.56 真机 11/11 PASS。`verify_transfer.ps1` 修 SelfTest 旧日志正则与长按；**未整跑**（见 §8.3） |

**数据层**：严格复式，SQLite（每本账一个 db 文件），schema **14**：

```
meta / accounts / entries / postings / projects / merchants / tags / entry_tags
/ budgets / recurring_rules / rates / rate_history   (+ books.json 账本注册表在 files/)
```

多币种相关列（schema 13 引入，schema 14 只多了 `rate_history`）：

| 位置 | 列 | 含义 |
| --- | --- | --- |
| `accounts` | `currency` | 账户币种（费用 / 收入科目恒为本位币） |
| `entries` | `base_currency` | **这张凭证记账时**的本位币（切本位币后不重算，见 §5） |
| `postings` | `orig_minor` / `orig_currency` / `rate_micro` | 原币金额 / 币种 / 汇率快照；本币腿 `orig_minor = amount_minor`、币种空串 |
| `rates` | `currency` / `rate_micro` / `updated_at` | 1 单位外币 = rate/1e6 单位**当前**本位币（主键是币种，只存当前值） |
| `rate_history` | `currency` / `rate_micro` / `updated_at` / `source` | 每次改动留一条；source = manual / fetch / base / relabel / migrated |

**设备账本实测（2026-12-11，默认账本 `Default book`）**：

| 项 | 值 |
| --- | --- |
| 凭证 `entries` | 919（全部可见，红字 0） |
| 账户 | 32（叶子 27） |
| 商户 / 项目 | 87 / 1 |
| 外币分录腿 | 8（只有 USD：用户把 `ICBC Visa Dollars` 按 6.6805 重标过） |
| `rates` | CNY 1.0 + USD ≈ 6.6805 |
| `rate_history` | 4 条（USD 三次改动 + CNY 迁移基线） |
| 净资产 | **−¥34,823.76**（资产 −¥34,823.76 · 负债 0） |

> **别把条数当断言**：用户天天记账，这些数一直在变。自检只查不变量
> （平衡、无悬挂引用、schema 版本、导出回导一致），不查具体条数。

**测试基线**（§12 有同一份数字，改完请两边一起改）：

```
纯逻辑（kotlinc + java）   297 passed, 0 failed
SelfTest（真机）           22 项 PASS，schema = 14（含导出回导 added=0 / updated=0、老格式外币折算）
                           3.56 实测：visible=919/919 failures=0 OK，net=-34823.76（log tag MinamoLedgerSelfTest）
check_i18n.py              zh=en=ja=la=371，used=325
verify_smoke.ps1（真机）   11 项 PASS（2026-12-19 于 3.56；App 临时切中文跑，跑完还原 English）
```

## 4. 记账模型（不变量，改任何东西都不能破）

- **严格复式**：每张凭证 `Σ balanceSign(type)·amount = 0`；`Ledger.balanced` / `validate` 是唯一判据。
  注意**不是 `Σ amount = 0`**：每条腿按「自身正常方向为正」，收入凭证两条腿都是正数。
- **删除 = 红字冲销**（`reversalOf` 指向原件、**沿用原件日期**），原件仍在库里，回收站可撤回。
- **期初余额**：输入目标值，差额进权益「期初余额」，可重复执行（幂等）。
- **转账**：借 to / 贷 from，净资产恒不变；跨币种走 `Ledger.transferFx`（原币记在币种不同的那一侧）。
- **折扣**：`discount_minor` + `discount_note`，**只记录不进分录**；退款是独立镜像凭证（`refundOf`）。
- **报表**：净资产 / 试算平衡 / 会计等式是硬断言，不平就红着显示——这一页同时是「账本体检」。
- **标签**是凭证级（`entry_tags`）；**项目 / 商户**挂在分录上（本库习惯挂在科目腿）。
- **筛选语义**：多选 = AND（`Ledger.matchesFilters`）；顶部三个数字只跟「维度 + 某一天」走，
  「只看支出 / 收入」只作用于列表。
- **币种跟着账户走**：账户币种是唯一真相，凭证记的是账户的原币金额。**不要**给单张凭证
  一个独立于账户的币种下拉（会造出「账户是 CNY、凭证却按 USD」的脏数据）。

## 5. 多币种：全貌

方案是**双金额 + 本位币不重算（R2）**：

- `postings.amount_minor` 恒为**记账那一刻的本位币**，平衡与所有报表只认它；
- 另存 `orig_minor` + `orig_currency` + `rate_micro`（记账时的快照）；
- 每张凭证记 `base_currency`，报表按 `rates` **两级折算**（凭证本位币 → 当前本位币，
  `Store.convertForReport`）；
- 缺汇率**不按 1.0 兜底**：`Ledger.convert` 返回 null，那些凭证不进报表，
  汇率页顶部显式写「有 N 条凭证缺汇率」。

**已发版**：

| 阶段 | 版本 | 内容 |
| --- | --- | --- |
| P0 地基 | 3.23 | schema 13、迁移（老数据一律本位币 / 汇率 1.0）、`Ledger.convert` |
| P1a 币种与账户 | 3.24 | 9 个币种（`Currency.kt`，JPY/KRW 0 位小数）、账户可设币种、有分录则拒改 |
| P1b 外币记账 | 3.25 | 记账页汇率行（记住上次）、先按原币输入、列表按原币、缺汇率拒存 |
| P1c 重标历史 | 3.26 | 有历史的账户改币种：填一次性汇率 → 预演 → red 确认 → 自动整包快照 |
| P2 报表口径 | 3.27 | 账户行按原币、组小计标注「本位币折算」、新增「按币种」汇总卡 |
| 汇率表页 | 3.28 | 设置 → 汇率：逐币种看 / 改 / 删（留空即删） |
| CSV 外币 | 3.29 | 导出写 `Currency` / `Amount`(原币) / `Currency rate`(快照) + 第 21 列 `Base amount` |
| P3 本位币 | 3.30 | 预演 → 切换：历史金额不动、汇率表按新基准缩放、报表两级折算 |
| 汇率历史 | 3.30 | schema 14、每次改动留痕、对话框看最近 5 条、批量拉取 ECB 参考价 |
| 备份与恢复 | 3.30 | 快照列表 / 预演 / 替换式恢复（恢复前自动备份当前） |
| 符号表 | 3.31 | `isoCurrency` 认 9 个符号 → ISO（`JP¥ / HK$ / S$ / NT$`） |
| 老格式导入外币 | 3.31 | 读行级 `Currency` / `Currency rate` → 外币分录；缺汇率跳过并计数 |

**3.30 的四个机制（看代码前先知道）**：

- **P3 本位币切换**：设置 → 本位币 → 预演（要折算多少条 / 净资产 `¥→$` / 缺哪些汇率 /
  几条会掉出报表）→ red 确认 → 切换，切换前自动落 `backup-base-*`。
  **历史金额一个数都不动**，变的是折算目标；切换时**整张 `rates` 按新基准缩放**
  （`new = old × 1e6 / r`）——汇率是「1 外币 = 多少**当前**本位币」，换基准后每行含义都变了。
- **CSV 的 `Base currency` 列**：导出写文件本位币；回导时若 ≠ 当前本位币，按当前汇率折算
  `Base amount`（缺汇率整条跳过，不兜底）；老文件没这列 → 行为不变（按当前本位币理解）。
- **汇率历史 + 批量拉取**：`Db.setRate` 值变化时自动记历史（source 区分来源）；汇率页对话框
  里能看最近 5 条、点一条填回；底部「批量拉取」从 frankfurter.app 拉 ECB 参考价，
  只覆盖拉得到的币种。
- **记账页币种符号**：点它解释「这一笔为什么是这个币种」（点名付款账户、说明币种跟着账户走）。

**缺口**：3.47 起这张表清空了——批量拉取有缓存 + 重试；老格式导入新建的账户会带上行币种
（`ensureAccount(name, type, currencyIso)`，只对**新建**的账户生效；已有同名账户不动）。

> **已知的数据事实**：用户把 `ICBC Visa Dollars`（id 25）按 6.6805 重标了 8 条分录，
> 净资产从 −¥34,126.28 变成 −¥34,823.76。这是**改账**，不是 bug。

## 6. 加列 / 改 schema 的规矩

- **必须同时改三处**：`Db.onCreate` 的建表 SQL、`Db.onUpgrade` 的分支、`Ledger.SCHEMA` 常量。
  漏改 SCHEMA 会启动崩 `no such column`（踩过两次：`discount_minor`、`accounts.channel`）。
- 迁移分支按 `oldV < N` **升序**写，每段末尾 `UPDATE meta SET value='N'`（顺序错乱过一次，
  把 `meta.schema` 写成了 11）。
- **新表也要在 `onCreate` 里建**（`createRateHistoryTable` 这种抽成函数，`onCreate` 与迁移共用），
  迁移里顺手给老数据补一条基线（v14 把 `rates` 抄进 `rate_history`），别让用户看到空历史。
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
| CSV 导出 | 按凭证拆行 + `Entry ID` + `Base amount` + `Base currency`；回导按 Entry ID 幂等替换 |
| 导入预览 | 与真正导入同一套解析（`Vouchers.entryOf`），预览数字就是结果 |
| 维度筛选 | 多选 = AND |
| 三个数字 | 顶部支出/收入/结余只跟维度 + 某一天；方向筛选只筛列表 |
| 首页密度 | 首页的问题是「一屏能看到几条账」，不是美化：大标题 120dp / 收起 40dp、月份条与筛选同一行、hero 卡 16dp、日历默认收起一行 |
| 日历形态 | 默认收起成一行（今天或选中日那一周），点表头展开；**别改成走 `showPage`**（会弹回顶部）；周起始是**周日** |
| 结余 tile | 不是筛选，是**导航**（去报表页），带 `>` |
| 账本名 | 用户数据（`books.json`），**不走 `L.t()`**；内置那本存空串 = 出厂默认，显示时取 `book_default` |
| 时刻 | 可选（`entries.time_min`）；**新记一笔默认不记**，`00:00` 是占位符不是午夜 |
| 二级页返回 | 回到**进来的那一页**（`SECONDARY_PAGES` + `pageOrigin`），底栏高亮同口径 |
| 记账法 / 删除 | 严格复式；删除 = 红字冲销，物理不删 |
| 汇率 | 只存「对当前本位币」的 micro 值（1e6 = 1.0），改汇率**不改历史凭证**；每次改动进 `rate_history` |
| 备份 | 快照只在本机 `files/`，不参与 WebDAV；**恢复 = 替换**（先自动备份当前，再清空整本按快照写回） |
| 危险操作 | 改币种 / 切本位币 / 恢复快照：都走「预演 → red 确认 → 整包快照」同一套骨架 |
| 宽屏 | ≥600dp 用 NavigationRail；**普通页铺满**（只留 16dp 页边距）、表单 640、面板 640；≥840dp 两列（首页 / 设置 / 报表 / 统计），设置 ≥1200dp 三列；**断点只写 `Adaptive.kt`** |
| 右栏 | ≥840dp：二级页（设置 → 4/6/8/9）贴右栏，底页减列；面板开着时 `reserveWidthDp` 让底页按「窗口 − 面板」断点 |
| 首页交互 | ≥840dp 是 list-detail：点行只**选中**、右栏看详情；编辑是**贴右边的面板**（占右栏位置，列表在左侧仍可滚）。手机点行直接进全屏编辑 |
| 键鼠 | 编辑页物理键盘输金额 / 回车 / Esc；宽屏 ↑↓ 靠**焦点导航**换选中（不要拦 DPAD DOWN）；行右键 = 编辑 / 删除 |
| 配置变更 | `configChanges` 已声明，所以旋转/分屏**不会重建 Activity**：必须在 `onConfigurationChanged` 手动重建骨架，否则停在旧布局 |

## 8. 下一步 / 还没做的事（2026-12-19，v3.56 之后整理）

> 这一节就是给下一手的待办。做完一条就把它删掉 / 标上版本号，别让它变成历史书。

### 8.1 功能方向（README Roadmap 里还没勾的）

| # | 事 | 现状 / 动手前的提示 |
| --- | --- | --- |
| 1 | **报表按维度看** | 没开始（不在 README Roadmap 上，是上一手记的点子）。现在 `ReportsPage` 只接首页的 `dimFilters` 筛「凭证数」；净资产 / 试算平衡 / 会计等式是**全账**口径（有意不随维度，见 §4 的「三个数字」）。要做得先定口径——别把全账体检数字改坏。 |

### 8.2 已知限制 / 技术债（README「已知限制」列的，都还没动）

- 签名用 `~/.android/debug.keystore`（`C:\ProgramData\minamo-ledger-toolchain\keystore`）：**只能自己装**；要分发需自建 keystore
- 科目表可增删改名、自定义排序与隐藏，但还没有自定义图标（分类图标是内置的 `cat_*.xml`；自建 / 改名后按 `legacyKey ?: "other"` 用默认图标）
- 科目自定义顺序只作用于管理页、记账 / 预算 / 周期选择器、首页按科目预算卡片；统计页分类明细仍按金额降序（有意），报表的全账科目汇总不按自定义顺序排
- 隐藏的科目在管理页仍然列出（变暗 + `已隐藏`），不能物理删除；有历史 / 预算 / 周期规则引用的科目继续保留这些数据
- 既有口径：统计页按 `Record.category`（`legacyKey ?: "other"`）聚合，自建科目 / 改名后的科目会归到「其他」；3.55 只在编辑页改为按真实 `accountId` 取回，没有改统计聚合
- M3E 落地范围：本轮只重做 Reports 与 Settings → About，并新增共享 shape / motion / press tokens；首页、统计、编辑页的旧 M3 版式没有整体迁移。没有 Google Sans Flex / Roboto Flex，也没有 MaterialShapes 多边形与真正的 shape morph（靠非对称圆角 + 状态层 + 轻量 overshoot 近似）
- 对话框 / 日历是手写组件，没有 Material Components 那套完整无障碍语义
- 手机横屏（高度 <480dp）时内置键盘占满内容区，按 `=` 收起才看得到表单；平板不受影响
- `Changelog.kt` 与 `CHANGELOG.md` 是两份独立文案，发版要手动同步
- WebDAV：密码明文存 prefs（`minamo-ledger`，仅本机私有目录）；同步整包、无增量；冲突「时间新者胜」，没有逐字段合并 / 冲突提示界面
- container transform 是自绘：没有跨 Activity 共享元素、没有 elevation 动画；过渡期间点击会被忽略、不能反向打断
- Android 11- 没有动态取色 → 只能用种子近似色阶
- 桌面小组件是 `RemoteViews` 静态布局：字体只能系统 `sans-serif`（不能走 `Type.kt` 自定义字体链）；周期刷新最短 30 分钟、跨月可能晚约 30 分钟（`onResume` / `onStop` 会立即补）；最小宽度 250dp（不能缩成 2 列，防止预算行挤坏）；不提供 configuration Activity
- 还没有 LICENSE（README 结尾建议 MIT）

### 8.3 待验证 / 小尾巴

- **`tools/verify_smoke.ps1` 已在 3.54 / 3.55 / 3.56 真跑 11/11 PASS**（2026-12-19）：修了 Self-Test 后停在页底导致找不到「账本」、300ms fling 跳过中间行、版本号长按改用 `motionevent`；3.56 把 Reports 入口从「全部凭证」改成 Tools 的「凭证流水」tile；App 临时切中文验证，跑完切回 English。
- `tools/verify_transfer.ps1` 已修两处已知失效（`PASS entries readable count=` 的新日志、版本号长按 `motionevent`），但**还没在 3.54 / 3.55 整跑**（它会在真实账本里转两笔再反向转回，跑前确认可接受 / 先备份）。
- 3.55 科目排序 / 隐藏的真机验证覆盖：下移、隐藏、显示、新建时隐藏项不出现且默认顺序生效、编辑旧隐藏科目保留选中、编辑旧记录保留付款账户；测试通过后**从 SQLite 备份恢复了原库**。预算 / 周期挂在隐藏科目上的分支只做了代码走查 + 纯逻辑，未逐一真机点；跨设备同步的 `sortOrder` 只测了 `needsSync` 纯逻辑，未真机双端同步。
- 3.56 Reports / 关于的真机验证是 1216×2640 竖屏，覆盖浅色 / 深色、英文 / 中文；宽屏 / 右栏面板没有重新截图复验（沿用 3.55 分支，但新工具卡 / 等式对照在 380dp 面板里未真机看过）；日语 / 拉丁语 Reports 只靠四语表齐平，未截图。屏幕阅读器 / 大字模式未验。
- 小组件每月跨月刷新只验了 `YearMonth.now()` 纯逻辑、30 分钟周期 + App 前后台触发；没有改系统日期做跨月真机试验。Android 8–11 的静态预览 / 静态进度 tint 只做源码与 `aapt2` 校验，真机是 Android 16。
- UI 文案在拉丁语下也过了一遍：小组件短标签 / 预算行都放得下；中文真机也截图验过。日语 / 普通 Android 11 颜色分支未单独截图。
- 3.53 的 IME 修复只在**手机竖屏 + 英文**下验过（New record / Edit record 都验了：点备注 → note 与 Save 都在键盘上方）。
  宽屏 / 横屏、中文拼音输入法、别的输入法都没验。
- 手机上旧包 `dev.m.coinbook` 还在（数据是当时的一份拷贝）。新包自检 919/919，旧包可以随时卸载（不影响新包）。
- 4 个共用小 helper（`monthSwitcher` / `iconButton` / `sectionLabel` / `emptyCard`）仍留在 `HomeHelpers.kt`，是 `MainActivity` 扩展
  （当时有意留下，很小）——不算待办，真想去掉也行。

### 8.4 已经做完的（别再当待办）

- **真页面类化 3.44 → 3.51**：`StatsPage` / `SettingsPage` / `RightPane` / `HomePage` / `EditorPage` / `MainDialogs` 都是独立类；
  MainActivity 只持 `home` / `editor` / `panes` / `dialogs` 实例。写法：`class XPage(private val act: MainActivity)`，
  方法体 `act.run { ... }` 借宿主成员；状态字段仍在 Activity（见 §11 / §9）。
- **token 收尾（3.47）**：`dp(<字面数字>)` 清零（只剩 `dp(2 * Space.xl)` 这种拼出来的）。
- **老格式导入新建账户带币种（3.47）**：`ensureAccount(name, type, currencyIso)` 只对新建账户生效。
- **批量拉取汇率缓存 + 重试（3.47）**：`Store.cachedRates / saveCachedRates`；6h TTL 在 `RatesPage.CACHE_TTL_MS`；
  `RateFetch.fetch` 连接异常重试 3 次（400 / 800ms）。
- **3.43 的「报表面板点全部凭证没反应」= 不是 App 的 bug**（3.52 查明：`wm size` 模拟宽屏时底部 y ≳ 1255 被 SystemUI 手势区吃了，见 §9「真机自动化」）。
- **3.53**：改名 Minamo Ledger（`com.kiokunominamo.ledger`）+ Optional note 的 IME 遮挡修复 + 设置 → 关于 GitHub 链接。
- **3.54**：桌面小组件（本月支出 + 预算进度；`LedgerWidgetProvider`、`budgetMeter` 共用口径、动态色 / 深浅色 / 四语、预览图、后台刷新 / 点击回 App）；修日语旧应用名；修 `verify_smoke.ps1` 并真机 11/11；`verify_transfer.ps1` 正则 / 长按修正（未整跑）。
- **3.55**：科目自定义排序与隐藏（`CategoryOrder.kt`、`AccountsPage` 菜单 / 分组置前 / 隐藏行、`Db.setCategoryLayout` 单事务、记账 / 预算 / 周期选择器跟随）；编辑旧凭证保留隐藏科目 / 实际分类 / 付款账户；`importBundle` 合并 `sortOrder`；无 schema 变更；纯逻辑 297 项。
- **3.56**：M3E 重做 Reports（hero → 两张 tonal 体检卡 → 分组余额 → tonal 工具卡）与设置 → 关于（品牌卡 + 并排 Changelog / GitHub 按钮）；`Shape.LPlus/XLPlus/XXL`、`Motion.expressiveSpatial`、`pressScale` 弹性按压；`docs/M3E_NOTES.md`；`verify_smoke.ps1` 同步 Reports 新入口并 11/11。

### 8.5 如果还想做（低优先，没排期）

- 桌面小组件（3.54）、科目排序 / 隐藏（3.55）、M3E Reports / 关于（3.56）都已做完；README Roadmap 只剩「报表按维度看」这个口径待定的点子。若继续推进 M3E：首页 / 统计 / 编辑页的 tonal 层级与按压缩放还没整体重做，旧页与新 Reports 的「expressive 程度」目前不完全一致。
- 其它：WebDAV 增量 / 冲突提示 UI、release keystore、无障碍语义、小屏横屏的键盘布局。

## 9. 这个仓库的坑（都踩过）

### 输入法 / edge-to-edge

- **targetSdk 35+ 在 Android 15+ 上强制 edge-to-edge → `adjustResize` 不再缩窗口**：IME 只以 `WindowInsets` 来
  （`WindowInsets.Type.ime().bottom`，实测 1089px）。3.53 起在 `OnApplyWindowInsetsListener` 里把它加进
  `host` 的底部 padding（`Build.VERSION.SDK_INT >= 35` 才加，低版本系统自己会缩），页面的 ScrollView 才会变矮。
  只把它写进 nav / FAB 的 padding 没用（之前就是这样：备注 + Save 被键盘盖住）。
- 输入法刚弹出（IME bottom 0 → 非 0）时调 `editor.scrollToBottom()`（`sv.post { fullScroll(FOCUS_DOWN) }`），
  备注和 Save 才会一起露出来；每次 insets 回调都滚会跟用户滚动打架，所以只在 0→非0 那一下滚。
- 旧的 `insets.systemWindowInsetBottom` 在键盘弹出时也等于 IME 高度 → `navInset` 会临时变成 1089 这类大值
  （只在键盘可见时）；页面底部留白用的是 `pageBottomInsetPx()`，不受它影响。

### 真机自动化

- **`wm size` 模拟宽屏时，屏幕底部一条会被系统手势劫持**：2560×1600 下逻辑 **y ≳ 1255** 的触摸到不了 App
  （`OnTouchListener` 收不到，logcat 有 `action_down is in interception region ... homegesture_displayid_0`，
  SystemUI `NoBackGesture-->Start gesture`；整页报表那一行、右下角 FAB 都中招，不是面板 / 布局的问题）。
  验证点击时点元素**上面那半**（y < 1255），或先把这张 dump 的 bounds 看一遍再算 y；
  真机全屏使用没这个问题。
- **`adb` 起不来先看 TMPDIR**：报 `cannot open /tmp/adb.<pid>.log` 就
  `export TMPDIR=/data/data/com.termux/files/usr/tmp`。
- **adbd 不监听 9999**（`adb connect` 被拒）：`su -c 'setprop service.adb.tcp.port 9999;
  stop adbd; start adbd'`，几秒后再连。机器有 root（KernelSU）。
- **`adb: more than one device/emulator`**：`127.0.0.1:9999` 和 `localhost:9999` 同时挂着。
  `adb disconnect` 之后只 `adb connect 127.0.0.1:9999`。
- **别硬记坐标**：「设置 → 版本 x.y」那一行的 y 随**界面语言**变；按死坐标会点到下面的段落，
  长按毫无反应且**不报错**。每次先 `uiautomator dump` 取 `bounds`。
- **同名的 AppBar 标题 / 底栏标签**（如两处 "Settings"）：按 `bounds` 的 y 过滤
  （底栏 `y > 2200`，页面内容 `300 < y < 2200`），否则会点错。
- **长按用 `input motionevent DOWN` → `sleep 1` → `UP`**；`input swipe x y x y 1500`
  有时被 ScrollView 吃掉。
- **键盘弹起后对话框整体上移**，按钮坐标跟着变：先截一张再点。
- **设置页最后一行会压在底栏上**（y≈2393），点之前先往上滑一点。
- SAF 的「打开 / 保存」选择器驱动不了 → 导入 / 导出端到端只能人工点。
- 中文无法用 `input text`（拼音候选吃掉）；纯字母 + 回车最稳。
- 截图：`adb exec-out screencap -p > ~/x.png`（Termux 侧写文件），别用 PowerShell 重定向接二进制。
- **首页的预算入口是图标按钮**（3.15 之后）：`设置月度预算` 只在 `content-desc` 里，`uiautomator dump`
  的 `text` 是空的。按文本找会永远「找不到」，要按 `content-desc` 找（`verify_smoke.ps1` 的 `Tap-Desc`）。
- **一次 300ms 的 swipe 带惯性**：`input swipe 600 1900 600 900 300` 会直接滚到底，设置页首屏的
  「周期记账」会被顶出屏幕。要找首屏项，先 `Scroll-Up` 把页顶拉回来。

### 设备上跑脚本（真出过事故）

- **永远不要用命令名当 shell 函数名**。写过 `head() { … | head -3; }`——函数体里的 `head -3`
  调的是它自己，无限递归、每层还 fork 四五个进程，几秒塞满进程表。表现是
  `uiautomator` 报 `UiAutomationService already registered`、`screencap` 拿到旧文件、
  ssh 被 reset、冒烟随机失败——**当时全以为是 App 的 bug**。
- 辅助函数一律加前缀（`dump_titles`），外部命令写全名，脚本套 `timeout 20`，跑完 `rm -f`。
- 脚本崩了先看 `cat /proc/loadavg`、`ps -A | wc -l`，别急着怀疑 App。

### 构建 / 批量替换

- `build.ps1` **只能写英文注释**（无 BOM + PowerShell 5.1 按 ANSI 解码，中文会吞掉下一行）。
- **中文别内联进 PowerShell 命令 / 字符串**：会乱码、打断解析（尤其带 `$`、引号、`|` 时）。
  改用 `edit` 工具，或把脚本写成文件再用 `python` / `sh` 跑。
- **用 `edit` 工具改过的文件会变成 CRLF**：改完 `git status` 会看到一堆「修改」但 `git diff` 为空，
  这是 stat 缓存；`git checkout -- <file>` 刷一遍即可（索引里是 LF）。
- **批量替换用 Python 逐条 `assert old in text`**：PowerShell 嵌套数组只有一个元素时会被展平，
  曾对整份文件做了字符级替换（`Posting` → `Poeting`）。
- Python 写 Kotlin 源码时 `$` 要转义：`L.kt` 里是 `%1\$d` 形态；`write_text(...)` 在 Windows 上
  默认会写 CRLF，记得 `newline="\n"`。
- **i18n 插 key 的脚本要按「第 1 个 / 第 2 个锚点」分别定位**：`L.kt` 有 zh、en 两张表，
  用同一个锚点会插进同一张表（重复 key 被覆盖，另一张表什么都没有）。

- **3.53 全局改名**：`dev.m.coinbook` → `com.kiokunominamo.ledger`、`Coinbook` → `MinamoLedger`、`coinbook` → `minamo-ledger`。
  AndroidManifest 的 package、源码目录、`build.ps1` 的 mainClass 路径、`tools/check_i18n.py` 的 SRC、`tools/test_ledger.ps1`
  的源文件清单、`deploy.ps1` / `verify_*.ps1` 的 Package / Activity、工具链目录与 `MINAMO_TOOLCHAIN`、数据文件名 /
  prefs 名 / `books.json` 的 `file` 字段 全都跟着换了。
  **包名换了 = 另一款 App**：旧包的数据目录不会自动跟过来。这次是 root 手动把旧包
  `/data/data/dev.m.coinbook` 复制到新包 `/data/data/com.kiokunominamo.ledger`（`coinbook.db`→`minamo-ledger.db`、
  `coinbook.xml`→`minamo-ledger.xml`、`records*.json` + `backup-*.json`、chown 给新 uid），`books.json` 用新包自成的
  （它的 `file` 已经是 `minamo-ledger.db`）。以后再改包名 / 数据文件名：先备份；`books.json` 的 `file` 字段、
  prefs 文件名、`Db.NAME` 三处必须一致。
- 改名后 `tools/check_i18n.py` 的 `SRC` 曾被替换成不存在的 `dev/m/minamo-ledger`（脚本找不到 L.kt）——要写成
  `"com" / "kiokunominamo" / "ledger"`。类似地，任何按路径段拼的字符串 / 常量（build.ps1 的 mainClass、test_ledger.ps1 的源文件）
  都要按新包路径过一遍。

### CSV / 导入导出

- **多行备注必须用 `Vouchers.splitRecords`**，按 `\n` 硬切会把记录拆碎、后面列全部错位。
- **账户名不是主键**：库里有两个「其他」（`other` / `other_in`），回读索引是
  `Map<String, List<Account>>`，按 `Type` 选类型对的。
- **`Date time` 的 `00:00` 是占位符**：回读当「没有时刻」；导入不能用空时刻覆盖库里的
  `time_min`（`Store.keepTime`）。
- **外币不能只写本位币金额**（3.29 修的）：`Amount` 跟 `Currency` 走，`Currency rate` 写快照；
  重标残差补过的腿 `amount × rate ≠ amount`，所以还要第 21 列 `Base amount`。
- **一份文件的本位币必须写进文件**（3.30）：第 22 列 `Base currency`；否则切过本位币之后，
  USD 账导出的文件导进 CNY 账会把 −$5,212 记成 −¥5,212。
- **`Ledger.differs` 不比分录顺序**（3.29 改的）：CSV 一行一个账户，回导时科目腿总在最前，
  比顺序会让重复导入每次都报「更新 72 条」。
- **符号反查 ISO 要全等匹配**（3.31）：`JP¥` / `¥` 只差一个前缀，用 `startsWith` 或首字符猜
  会把日元记成人民币；统一走 `Currencies.isoOfSymbol`。
- **老格式外币行缺汇率要整条跳过**（3.31）：不能按 1.0 兜底，否则静默把 `$10` 记成 `¥10`；
  跳过的条数在导入结果里单独说。
- 自检里有四条端到端不变式：导出分组数 = 可见凭证数、回导后每条都平衡、
  **自己的导出再导入必须 added=0 / updated=0**、老格式外币行按行汇率折算（含缺汇率跳过）。

### 数据库

见 §6，另外：

- **`db.rates()` 会在内存里补一个本位币行**（`putIfAbsent`）。拿它判断「本地已有这条汇率」
  会让本位币的 1.0 **永远写不回库**（新账本、快照恢复后都少一行）。判断存在性要用
  `db.rateRows().keys`（物理行）。
- **整包快照要带归档维度**：`bundleJson` 曾用「只取未归档」的项目 / 商户，恢复和换设备同步
  会把归档的那些悄悄丢掉（实测丢过 1 项目 + 1 商户）。用 `allProjects()` / `allMerchants()`。
- **`importBundle` 是合并，不是恢复**：它按 `updatedAt` 取新、不删本地多出来的。
  快照恢复必须「清空整本（`Db.wipeBook`）→ 再 `importBundle`」，否则快照之后新记的凭证会留下来。
- **折算/缩放吃残差要按 `balanceSign`**：`Σ amount = 0` 是错的（收入两条腿都是正数），
  按它吃残差会把收入腿翻成负数（实测首页收入一度显示 −$29.94）。

### UI / 覆盖层

- `AmountPad` / `FilterSheet` / `MoreSheet` 共用 `BottomSheet.kt`（预测量 + 跟手下拉 + 返回键收），
  `addView` 到 Activity content，**不属于页面栈**：`onBackPressed` 里要先收（判一次 `BottomSheet.isShowing()`）。
- **面板第一帧会闪**：一定要「先 measure、先 `translationY = 高度` 再 addView」，别在 `post {}` 里设初值。
- **`MdDialog` 是独立窗口**，永远压在 content 之上；要弹金额面板的表单必须 `fullscreen()`。
- **`MdDialog` 量高度必须按内容真实宽度**（窗口 `min(屏宽−48dp, 400dp)` − 左右各 24dp）。
- **卡片内只有一条左沿**：卡内边距 16 + 行内边距 16 = 32dp 是图标列，文字列 72dp；
  分隔线 inset 传 **56**，没有前置图标的列表（汇率页）传 **16**。
- **日号槽 / 金额槽要固定高度**（日历）：没有金额的格子不占位，日号会比同一行低一截。
- 动画只用 `MotionSpec.*`；元素几何别手算。
- **汇率输入框回填必须用 6 位**（micro 全精度）：用 4 位的显示值回填，JPY 的 `0.041406`
  会被截成 `0.0414`（差 0.6‰），打开对话框不改再保存就悄悄改数。
- **拉丁语月份必须用属格**（主格 Sep–Dec 与英文同形，看着像没翻译）；`shortMonth` 用 `take(4)`。
- `LA_MONTHS` / `app_name` 这类是**值**不是 key，`check_i18n.py` 看不出来，要人眼过。
- **旋转 / 分屏不会重建 Activity**（manifest 声明了 `configChanges`）：只要布局依赖窗口宽度，
  就必须在 `onConfigurationChanged` 里重建骨架。只在窗口尺寸变了时重建——否则点输入框弹键盘
  也会重建页面、丢焦点。
- **页面宽度只在一个地方加**：`showPage()` 的 `pageParams()`。二级页不要自己再包一层宽度，
  否则平板上会双重留白、手机上也会差 1px。普通页**铺满可用宽度**，只有表单列走
  `contentWidthPx(form = true)`；想给某页限宽就在那一页内部收，别改全局。
- **编辑页根视图保持全屏**：container transform 用 `hostW/hostH` 算缩放，页面变窄会把落点算歪；
  收窄的是里面的表单列和内置键盘。
- **`BottomSheet` 的宽度上限改的是 holder 的测量宽度**：`先 measure → 先 translationY = h → addView`
  这个顺序不能动，否则第一帧会闪。
- **导航轨单项高度要按内容算**：32 指示器 + 4 间隙 + 12sp 标签（CJK 还带 font padding）+
  上下内边距，72dp 会切掉标签下半截；现在是 80dp + 上下 8dp。改 `Size.railItem` 前先量一遍。
- **首页 list-detail 的选中是 Activity 字段**（`selectedEntryId` / `selectedRecord`），
  `rowViews` 在每次 `homePage()` 重建时清空重填；换页**不清**选中（刻意保留），
  但手机（`splitMode=false`）会清。删除后靠「记录还在不在」自动回概况。
- **平板编辑是「贴右边栏的 overlay」，不是 page 3**：面板是 `host` 的第二个 child（`editorPane`），
  宽度 = `homePaneWidthPx() + 16dp`（正好盖住 home 右栏），`topMargin = abExpanded`。
  所以 `page` 一直是 0，`onBackPressed` 靠 `editorOpen` 收面板；`showPage(3)` 在面板开着时
  只重建面板（`showEditorPane()`）。**任何 `showPage(p != 3)` 调用（换月、筛选、导航）都会先
  收面板并清掉编辑状态**——这是刻意的，别让旧面板留在新页上。
- **不要在编辑面板打开时 `setNavVisible(false)`**：`host` 的左边距是固定的轨道宽，
  隐藏轨道只会留一条空带；轨道留着，点其它页等于取消编辑。
- **右栏二级页用 `Adaptive.reserveWidthDp` 给底页减宽**：设了它以后 `isExpandedWindow / isWideWindow /
  contentWidthPx` 都按「窗口 − 面板」算，设置页自动 3 列→2 列、2 列→1 列；`contentGutterPx()` 在
  有预留时返回 0（底页贴左 + AppBar 标题贴左）。**所有页面重建必须 try/finally 复位**，
  `onConfigurationChanged` 开头和 `onDestroy` 也要清 0，否则其它页面会一直以为窗口变窄了。
- **右栏二级页是 `host` 的第二个 child**：底页贴左（`pageParams` 在面板开着时用 `Gravity.START`），
  面板宽 = `homePaneWidthPx() + 16dp`，reserve 与面板宽必须用同一个 px 值，否则中间会漏一条缝。
  面板里的二级页用 `build(inPane = true)`（单列、小内边距）；面板刷新（改名/新增）只重建面板。
- **拆到其它文件的页面函数是 `internal fun MainActivity.xxx()` 扩展函数**：不是成员，也不是
  真正的类拆分——字段仍在 Activity 上、改成了 `internal`。搬函数时注意三点：
  ① 原来 `this@MainActivity` 要改成外层接收者（lambda 里 `this` 已经变成 View，用 `val act = this`
  存一份）；② 嵌套类型（`PageAnim`）要提到顶层，否则扩展函数里看不见；
  ③ 新文件需要各自 import（直接复制主文件的 import 集即可）。
- **右栏面板的宿主分两种**：设置(2) / 报表(5) 做宿主时底页用 `reserveWidthDp` 减列；**首页(0) 做宿主时
  不要减列**——首页自己就是 list-detail，面板直接盖住它的右栏（与编辑面板同一套几何）。
  `openSecondaryPane` 内部会 `showPage(parent)`，必须用 `paneOpening` 包住，否则 `showPage(5)` 会
  又命中「开面板」分支无限递归。`openReports()` 只给首页结余 tile 用；导航轨的报表避开面板分支（`p != 5`）。
- **面板下钻用 `paneTrail`**：报表(5) 面板里再开凭证(7) 时把 5 压栈，返回先弹栈重画面板；
  栈空才关面板并 `showPage(parent)`。`closeSecondaryPane(rebuild=false)`（切页时）清栈。
- **面板内页面的底边距**用 96dp（`inPane`）；用 24dp 时最后一两行贴着屏幕底，不好点也不好读（报表面板）。
- **`SLIDE_FORWARD` / `SLIDE_BACK` 的新页必须有不透明底色**：页面根（ScrollView / FrameLayout）本身是透明底，
  之前新页 alpha 0→1 淡入 + 旧页同时淡出，两页重叠的那 ~150ms 里旧页文字会透出来（设置 → 备份 / 汇率 的「重影」）。
  现在 `v.setBackgroundColor(c.surface)` + 只做 translationX 24dp→0（不再 alpha 动画）。
  以后如果给页面根加背景色，注意别用透明色 / 带 alpha 的 surface 变体，否则重影会回来。
- **物理键盘的方向键不要试图在 `dispatchKeyEvent` 里拦 DPAD_DOWN**：焦点系统会先吃掉 DOWN，
  Activity 只看得到 UP。做法是让列表行 `isFocusable`，**焦点变化 = 选中**；键盘输入
  （数字 / 回车 / 退格）仍然走 `dispatchKeyEvent`，但要先判断 `currentFocus` 不是 EditText。

### 桌面小组件（3.54）

- **`RemoteViews` 不是普通 View**：只能用系统控件（`FrameLayout` / `LinearLayout` / `TextView` / `ImageView` / `ProgressBar`），
  不能塞 `BarView`、`Components.kt` 或自绘 View；字体用系统 `sans-serif` / `sans-serif-medium`。
  尺寸 / 字号 / 预览色住 `res/values/widget_dimens.xml`、`widget_styles.xml`、`widget_colors.xml`（+ `values-night`），是小组件的 token 层；
  不要在这里写裸 `dp` / `sp` 之外的私有数字。
- **背景圆角 + 动态色**：`widget_root` 的静态背景（`@color/widget_surface`，给选择器预览）之外，运行时把 `widget_surface`
  ImageView 设为 visible，用 `setInt(id, "setColorFilter", c.surfaceContainerHigh)` 给纯白圆角 shape 上色。
  别用 `setInt(id, "setBackgroundColor", …)`：会把圆角 drawable 换掉。
- **进度条动态 tint 必须 guards**：`RemoteViews.setColorStateList(...)` 是 API 31+；26–30 没有 `setProgressTintList` 便捷 API。
  所以布局里两条 ProgressBar（正常 `widget_primary` / 超支 `widget_error`，颜色来自 `values-night`），按状态切 visible；
  API 31+ 再 `setColorStateList(id, "setProgressTintList", …)`，用 AppTheme 动态色覆盖。别照网上「RemoteViews 有 setProgressTintList」改——api 26–30 会崩。
- **线程**：`onUpdate` / `onAppWidgetOptionsChanged` 用 `goAsync()`；`WidgetUpdater` 是单线程 daemon executor，串行读 `Store`、算完 `updateAppWidget`，
  `finally` 里 `db.close()` 与 `pending.finish()`。`onResume` / `onStop` 也走同一队列。不要在 provider 主线程碰 SQLite。
- **口径**：小组件「本月支出」= `store.expenseOf(YearMonth.now())`（整月、不跟筛选）；预算进度 = `budgetMeter(expenseMinor, budgetsOf, subjectSpendOf, legacy)`。
  按科目预算时 `used` 只算已设预算的科目（与首页 hero 一致），所以可能出现「总支出 > 预算但没超支」——这是按科目预算的既定语义，不是 bug。
- **生命周期**：`requestRefresh` 查 `AppWidgetManager.getAppWidgetIds`，无 widget 立即 return（onResume 不碰 DB）。`onEnabled` / `onDeleted` 无需状态清理（不按 appWidgetId 存数据）。
  周期最短 30 分钟（`updatePeriodMillis=1800000`）；跨月精确切换没做 alarm，靠 onResume / onStop + 周期。
- **预览**：`previewLayout` 是 API 31+；26–30 用 `drawable-nodpi/widget_preview.png`（固定样例 ¥1,234.56 / ¥5,000.00，**绝不能放真实账务数字**）。
  改布局后可以用临时 `showWhenLocked` Activity 渲染 `RemoteViews.apply` 生成截图（3.54 做过，已删）；发布包不能留这种 Activity。
- **选择器里的位置**：ColorOS 搜索不索引第三方小组件；要在「小组件 → 全部 → 最底部 # / Home screen widgets → M / Minamo Ledger」里找。
  放置后出现在桌面第 5 页（当时所在页）；桌面 host 会把 widget 内容再内缩，实际卡片约 261×168dp，短标签（Budget / Left / Over）就是按这个宽度定的。

### 科目排序 / 隐藏（3.55）

- **不要加 schema / 新列**：`accounts.sort_order` + `archived` 早就存在；排序用 `CategoryOrder` 纯逻辑算，一次 `Db.setCategoryLayout(activeIds, hiddenIds)` 事务把可见排 0..n-1、隐藏接后面；对科目 `archived` 统一叫「隐藏」，资产 / 负债账户仍是「归档」。
- **不要把隐藏过滤加到 `Store.accounts()` / `accountMap()`**：历史报表、预算、周期生成、CSV、同步都要看到全部；只有**选择器**用 `CategoryOrder.active` / `pickerChoices` 过滤。`ensureAccount` / Sprouts 导入映射也不动。
- **分组行固定在前**：种子数据里「支出」`sort_order=3` 夹在叶子中间；`CategoryOrder.display` 按 type 先放 group，再 visible leaves，再 hidden leaves。不要用 `accounts()` 原始顺序直接渲染管理页。
- **编辑旧凭证的坑（3.55 修）**：
  - `Record.category` 是 `legacyKey ?: "other"`，**不是** account id：自建科目全塌成 `other`；必须从 `discEntry.postings` 找第一个 `isExpenseSide && type == draft 类型` 的 `accountId`。
  - 付款 / 收款账户同样要从 `discEntry.postings` 找 `isBalanceSide` 的 `accountId`；旧代码沿用上次草稿的 `draftAccountId`，实测编辑一笔「餐饮 / 微信」会把它改成「餐饮 / 现金」。
  - `refreshCats` 不能把未知 `draftCatId` 一律改成第一项：用 `pickerChoices(accounts,type,draftCatId)`，把「当前选中的已隐藏旧科目」追加到末尾并保持选中。
- **最后一项不可隐藏**：`CategoryOrder.hide` 在该 type 仅剩 1 个可见科目时返回 null；`Store.setCategoryHidden` 返回 false，UI toast `category_keep_one`。旧库若本来就全是 archived，不强行恢复。
- **同步**：`bundleJson` 已写 `sortOrder`；`importBundle` 的账户合并条件必须用 `CategoryOrder.needsSync`（name / archived / sortOrder），否则拖动排序永远同步不过去。账户没有逐字段时间戳，仍是远端覆盖本机、无冲突 UI。
- **预算 / 周期保留隐藏项**：预算列表 = `active(EXPENSE)` + 有预算的 hidden；周期列表 = `active(EXPENSE)+active(INCOME)` + 当前规则挂着的 hidden；否则改旧预算 / 旧规则时会被迫换科目。
- **真机改数据的自保**：验证排序 / 隐藏前用 root 把 `databases/minamo-ledger.db` 备份到 Termux home；测完 `am force-stop` → 拷回 → 删 `-journal/-wal/-shm` → `chown u0_a508` → 重启 App 验证余额 / 排序还原。App 运行时直接覆盖 DB 会被旧连接写回。
- **验证坐标**：Accounts 页菜品菜单行高约 149px，可见第一项菜单是 `Move down / Rename / Hide`（无 Move up）；隐藏后在「Expenses」组末尾、变暗并带 `Hidden`；重新 Show 追加到可见末尾，不会回到原位（要恢复原顺序需手动上移或还原备份）。

### M3 Expressive（3.56）

- **先读 `docs/M3E_NOTES.md`**：里面记了查过的官方 M3 页面（Expressive tactics、Typography、Shape、Motion、Usability）与每条原则落到哪个文件。别只把圆角放大就说是 M3E。
- **层级靠对比，不靠堆标题**：Reports 一屏只留一个 hero（净资产 primaryContainer）；试算 / 会计等式直接做成自带标题+状态的 tonal 卡（secondary / tertiaryContainer），不再各套一个灰色 section 标题。账户区才用大号 section title（primary 竖条 + TitleLarge 700）。新增 / 改页面先问「这一屏的主结论是谁」。
- **容器关系**：hero = primaryContainer；trial = secondaryContainer；equation = tertiaryContainer；tools = secondaryContainer + tertiaryContainer；账户组 = surfaceContainerLow 外层 + surfaceContainerHigh 明细。状态成功不要用实心 secondaryContainer（跟卡片同色会看不见）——用 on 色 10% 状态层 + 勾；失败才 errorContainer。
- **形状**：`Shape.LPlus 20 / XLPlus 32 / XXL 48` 是 M3E 扩展（`Palette.kt`）。hero 用 `roundBgCorners` 做非对称：`[XXL, XXL, L, XXL]`（TL/TR/BR/BL）；32 用于体检 / 工具卡，28 用于分组 / 关于卡。`roundBgCorners` 参数顺序是 TL,TR,BR,BL，别写反。hero / About 的 `clipToOutline = true` 才能让圆角裁掉内部图形。
- **排版**：`txt(..., heavy = true)` = 700，只给 hero 金额、section / card 标题、状态和关键数值；标签用 `medium = true`。金额长数字用 `autoAmount()`（`setAutoSizeTextTypeUniformWithPresetSizes`，API 26+）——**不要**用 `setAutoSizeTextTypeUniformWithConfiguration(minSp: Float, ...)`，它要的是按 unit 换算后的整数，传 Float 编译不过。窄屏 / 大金额已靠它避免换行。
- **GitHub 入口**：3.56 起 About 是品牌卡，Changelog（tonal）+ GitHub（outlined）并排按钮；不再把 URL 当 settingRow 的 value。URL 只在 contentDescription（「GitHub · https://…」）和启动失败 toast 里。版本号是右上 tonal 胶囊，**长按**仍触发 `SelfTest.run(store)`；别把长按监听搬丢。
- **按钮 / 工具卡按压**：`m3Button` 与 action tile 用 `pressScale(0.97f)`——`pressScale` 是 `Components` 的成员扩展，在页面里要 `with(Components) { pressScale(...) }`；release 用 `MotionSpec.expressiveMs` + `OvershootInterpolator(0.9f)` 近似 M3E spatial spring，尊重系统动画倍率。不要在页面另写裸 duration。
- **About 品牌图标**：`ImageView.setImageResource(R.mipmap.ic_launcher)` + `clipToOutline = true` 在 API 26+ 可显示自适应图标；实测 ColorOS 正常。若某 ROM 不渲染 adaptive icon，退回 `ic_launcher_foreground` 画在 primaryContainer 圆块上。
- **Reports 测试入口已变**：`verify_smoke.ps1` 的 Vouchers 检查从 `Tap-Text "全部凭证"` 改为点 Tools 的 `"凭证流水"` tile（3.56 已同步并 11/11）。再改 Reports 时记得同步脚本。
- **深色 / 中文核对过**：`cmd uimode night yes` → 截图 → `cmd uimode night no`；中文切回英文后确认 prefs `lang=en`。宽屏 / 右栏未复验，见 §8.3。

### 文案

- 新增文案必须中 / 英 / 日 / 拉丁四语齐备（`L.kt` zh+en、`LJp.kt` ja、`LLa.kt` la）；
  `Changelog.kt` 只要中 / 英 / 日（la 回落英文）。
- **提交前必跑 `python tools/check_i18n.py`**：它同时查「四表齐平 / 代码里用到但表里没有 /
  占位符集合一致」。少了占位符会在运行时抛 `MissingFormatArgumentException`（崩）。
- 改完 `L.kt` 记得确认没有变成 CRLF（见 §9 构建）。

## 10. 发版流程（五步，别漏）

1. `AndroidManifest.xml`：`versionCode` +1、`versionName` 改成 `MAJOR.MINOR`
2. `AppInfo.FALLBACK_VERSION` 同步
3. 三份文档：`CHANGELOG.md`、`Changelog.kt`（App 内更新日志）、`README.md`（badge + 版本表 + 「当前发布版本」）
4. `docs/HANDOFF.md`：标题、§3 状态行与未发版清单、§12 基线数字
5. `build.ps1` → `deploy.ps1`（安装 + 启动）→ 长按版本号跑自检 → `python tools/check_i18n.py`
   → `tools/test_ledger.ps1` → 提交 → `git tag -a vX.YZ` → 推三个 remote：
   - `git push aliyun main --tags`（= 原来的 `origin`，2026-12-19 改名；本地 `core.sshCommand` 指向 `id_ed25519_deepseek_harness`，直接能用）
   - `git -c core.sshCommand='ssh -i "C:/Users/Meng/.ssh/id_ed25519_agent" -o IdentitiesOnly=yes' push termux main --tags`
   - `git -c core.sshCommand='ssh -i C:/Users/Meng/.ssh/id_ed25519_deepseek_harness -o IdentitiesOnly=yes' push github main --tags`
     （GitHub = `kioku-no-minamo/minamo-ledger`，公开仓库；**第一次推很慢**：`--progress` 看得到远端的 resolving deltas，完事要等几分钟，别以为卡死）
   remote 名：`aliyun`（主 / 上游，`branch.main.remote=aliyun`）、`termux`（手机工作区 `~/workspace/minamo-ledger`）、`github`。

提交前再跑一遍 README「提交前自检」里的四条 grep（裸尺寸 / 裸字号 / 硬编码颜色 / 裸时长）。

## 11. 关键文件（按「改什么找谁」）

| 文件 | 职责 |
| --- | --- |
| `MainActivity.kt` | **只留壳**：字段、生命周期、AppBar / 导航 / FAB、`showPage` 与页面过渡、键盘 / 返回、右栏面板挂载、`onConfigurationChanged`、IME insets；**1342 行** |
| `HomeView.kt` | `HomePage(act)`：首页（月条 / 筛选 chip / 列表 / 本月概况）、`recordRow`、详情选中模型、悬停、toggleDay / toggleKind（3.49 起独立页面类） |
| `HomeHelpers.kt` | 首页与统计页共用的小 helper：`monthSwitcher` / `iconButton` / `sectionLabel` / `emptyCard`（MainActivity 扩展） |
| `StatsView.kt` | `StatsPage(act)`：统计页（口径、环形图、趋势、分类明细）——3.44 起是独立页面类，不再是扩展函数 |
| `SettingsView.kt` | `SettingsPage(act)`：设置页 + `cardBox` / `cardHeader` / `divider` / `settingRow` / `rateCountText`（3.45 起独立页面类）；3.56 起 About 为 `aboutCard()` 品牌卡（版本胶囊长按自检、Changelog/GitHub 按钮组、`brandMark()`、`openGithub()`） |
| `RightPane.kt` | `RightPane(act)`：编辑面板与二级页面板的挂载 / 收起 / 宽度、页面工厂（rates / backups / accounts）；3.48 起独立类，MainActivity 里是 `panes` |
| `EditorView.kt` | `EditorPage(act)`：记账表单、内置键盘、分类 / 账户 / 维度 / 折扣 / 退款 / 标签 / 日期 / 时刻 / 汇率 / 保存（3.50 起独立页面类） |
| `MainDialogs.kt` | `MainDialogs(act)`：语言 / 本位币 / 预算 / 账本 / fieldInput / 删除确认 / 更新日志 / WebDAV / CSV 导入导出（3.51 起独立类） |
| `HomeDetail.kt` | 首页右栏的凭证详情（金额 / 账户 / 商户 / 项目 / 标签 / 备注 / 折扣 + 编辑 / 删除 / 返回）；只读，编辑仍走全屏页 |
| `Adaptive.kt` | 宽屏断点与尺寸：rail ≥600dp、矮窗口 <480dp、普通页铺满 / 表单 640 / 面板 640、页面留白；`reserveWidthDp` 给右栏面板开时的底页减宽 |
| `Ledger.kt` | 纯逻辑：凭证构造与校验、复式不变量、退款/手续费、周期、筛选匹配、`convert` / `baseOf` / `origOf` / `relabelEntry`、`budgetMeter`；`SCHEMA` 常量 |
| `CategoryOrder.kt` | 纯逻辑：科目 `active` / `hidden` / `display` / `pickerChoices` / `defaultCategory` / `move` / `hide` / `show` / `ranks` / `needsSync`（3.55） |
| `Store.kt` | 数据门面：查询、统计、报表折算（`convertForReport`）、导入（Sprouts / 凭证 CSV）、同步快照、预算、维度、汇率与历史、重标、备份与恢复、本位币切换；3.55 加 `moveCategory` / `setCategoryHidden`、同步合并 `sortOrder` |
| `Db.kt` | SQLite schema 14、迁移、CRUD（含 `rates` / `rate_history`、3.55 `setCategoryLayout` 单事务写排序 / 隐藏）、`wipeBook` |
| `Vouchers.kt` | 凭证 CSV 导出 / 回导、RFC4180 简化切分、账户名映射、外币列 `Base amount` / `Base currency` |
| `SproutsCsv.kt` | Sprouts 导出解析（Record / Discount / Refund / TransferRow）；行级 `Currency` / `Currency rate` → 外币纪录 |
| `Currency.kt` | 9 个币种清单、符号、小数位、按币种格式化（不依赖 `L`，可在纯逻辑测试里跑） |
| `RateFetch.kt` | 批量拉取汇率（frankfurter.app / ECB，后台线程 + 主线程回调） |
| `Components.kt` | M3 组件工厂（唯一允许拼 UI 的地方）；3.56 `m3Button` 加 `pressScale(0.97)`；`pressScale` release 改 M3E 弹性回弹 |
| `L.kt` / `LJp.kt` / `LLa.kt` | 四语文案：zh+en / ja / la（彩蛋） |
| `Tokens.kt` | `Space` / `Size` / `Elev`（含 rail / 内容列 / 面板宽度）；3.56 加 `heroOrb / actionIconOrb / actionTileMin / brandMark / sectionMarkW/H` |
| `Type.kt` / `Palette.kt` / `Motion.kt` | 字阶 / 颜色与形状（3.56 加 `Shape.LPlus/XLPlus/XXL`）/ 动效（3.56 加 `expressiveSpatial` + `expressiveMs`） |
| `RatesPage.kt` | 汇率表页（逐币种看 / 改 / 删 / 历史 / 批量拉取 / 缺汇率提示） |
| `BackupsPage.kt` | 备份与恢复页（快照列表 / 预演 / 恢复 / 手动备份） |
| `ReportsPage.kt` / `AccountsPage.kt` / `RecurringPage.kt` / `VouchersPage.kt` | 二级页面（都支持 `build(inPane = true)` 进右栏：小内边距、底边距 96dp；`AccountsPage` 另有 `paneWidthPx` ≥520dp 时两列；3.55 起科目区带排序提示、隐藏标签与 `categoryMenu`，`RecurringPage` 选择器按 `CategoryOrder` 过滤并保留当前隐藏项）；3.56 起 `ReportsPage` 为 M3E 重写（hero / trialCard / equationCard / accountGroupCard / currencyCard / actionTile / filterBanner；`autoAmount` / `statusInline` / `section`） |
| `HomeCalendar.kt` | 首页只读月历（日号 + 当天净额，数据来自 `Store.dailyNet`） |
| `Dialogs.kt` | `MdDialog`（28dp 圆角、24sp 标题、长列表自动滚、`fullscreen()`） |
| `DatePicker.kt` / `TimePicker.kt` | 手搓的日历 / 时刻选择器（对话框内容，不是 Dialog 本身） |
| `AmountPad.kt` / `FilterSheet.kt` / `MoreSheet.kt` / `Keypad.kt` / `BottomSheet.kt` | 三个半屏面板（金额 / 筛选 / 更多）+ 键盘本体 + 公共骨架 |
| `Sync.kt` | WebDAV（`HttpURLConnection`；MKCOL 走裸 socket 绕开方法白名单） |
| `Changelog.kt` | App 内更新日志的文案表（中 / 英 / 日） |
| `SelfTest.kt` | 真机自检 22 项（不平衡、悬挂引用、导出回导、外币往返、老格式外币折算、汇率表与历史） |
| `Widget.kt` | 桌面小组件 `LedgerWidgetProvider`：`onUpdate` / options changed / `goAsync` + 单线程队列、`RemoteViews` 构建、`requestRefresh`；布局 / provider 元数据在 `res/layout/widget_ledger.xml`、`res/xml/ledger_widget_info.xml`、`res/values/widget_*.xml` |
| `tools/LedgerTest.kt` + `tools/test_ledger.ps1` | 纯逻辑断言 297 项（含预算口径 13 项、科目排序 / 隐藏 22 项；Windows 侧脚本要带 `Currency.kt` 与 `CategoryOrder.kt`） |
| `tools/check_i18n.py` | 四语文案表齐平 + 占位符一致性 |
| `tools/verify_smoke.ps1` | 真机冒烟 11 项（**前提**：UTF-8 with BOM、App 语言必须中文；3.54 修了设置页滚动定位与长按，3.56 同步 Reports 的「凭证流水」tile；3.54 / 3.55 / 3.56 均 11/11） |
| `tools/verify_transfer.ps1` | 真机转账两轮；3.54 修了自检 entries 日志正则与长按（未整跑） |

## 12. 验收基线（别让这些数字变差）

```
纯逻辑（kotlinc + java）   297 passed, 0 failed
SelfTest（真机）           22 项 PASS，schema = 14（含导出回导 added=0 / updated=0）
                           3.56 实测：visible=919/919 failures=0 OK，net=-34823.76
check_i18n.py              zh=en=ja=la=371，used=325
verify_smoke.ps1（真机）   11 项 PASS（2026-12-19 于 3.56；设置页滚动 / 长按 + Reports tile 已修）
3.56 build                  build.ps1 成功（54 源文件 / 169 类 / MinamoLedger-3.56.apk）
3.56 Reports / About        浅色 / 深色 + 英文 / 中文截图；hero / trial / equation / account groups / By currency / Tools 全链路；
                           版本胶囊长按 SelfTest 22 项 OK；Changelog 打开、GitHub 拉起 GitHub App、Vouchers tile 进流水、
                           回收站空态不可点；测试后 App 语言 English、数据 919 / 预算 0 / 规则 0
3.55 build                  build.ps1 成功（54 源文件 / 169 类 / MinamoLedger-3.55.apk）
3.55 科目排序 / 隐藏        管理页下移餐饮 → 交通、餐饮…；隐藏 → 变暗带 Hidden；新建默认交通、列表无餐饮；
                           编辑旧餐饮 / 微信记录仍选中两者，保存后 DB 两腿 account 11 + 4、现金余额 -¥149.00 不变；
                           测试后从备份恢复原库（919、排序 0..7、无隐藏、现金 -¥149.00）
3.54 build                  build.ps1 成功（53 源文件 / 167 类 / MinamoLedger-3.54.apk，10864 KB）
3.54 桌面小组件             3×2 真机放置于桌面第 5 页；无预算 → 预算 ¥300（剩 ¥14.31）→ 预算 ¥1（超支 ¥284.69）→ 清零；
                           浅色 / 深色、拉丁语 / 中文、预览图选择器、覆盖安装后仍绑定；点按 → MainActivity；onResume / onStop 各刷新 1 次
3.54 预算口径               纯逻辑 13 项（legacy 回落 / 按科目 / 忽略未设预算科目 / 超支边界 / 比例限幅 / 空额度）；首页与 widget 共用
3.53 Optional note IME     手机竖屏英文：New record 与 Edit record 点备注 → 键盘上沿 ~1512，note（如 666–792）与 Save（899–1018）在它上方；返回收起后布局正常
3.53 GitHub 链接           设置 → 关于 → GitHub → 系统「打开 GitHub」→ 浏览器进 kioku-no-minamo/minamo-ledger
3.53 数据迁移              旧包 dev.m.coinbook → 新包 com.kiokunominamo.ledger（root 拷贝 + 改名 + chown）；首页数字与 919 条自检都一致
宽屏（真机模拟）           1706 / 853 / 600 / 533dp + 手机横屏 887×409dp；两列 ≥840dp、设置三列 ≥1200dp
首页 list-detail           1706dp 选中 / 取消 / 编辑返回保留选中都验过；手机点行仍进编辑页
右栏编辑                   1706dp 打开 / 改类型重建 / 列表滚动时面板不动 / 返回保留详情；
                           变窄 853×533 与 667dp 都退到全屏编辑，再变宽贴回右栏
右栏二级页                 1706dp 账户 / 汇率 / 备份：设置 3 列→2 列、面板刷新、返回恢复整列；
                           1000×800（667dp）退整页、变宽自动贴回；标题贴左
账户与科目两列             1706dp 面板（576dp）里左科目 / 右账户两列；853dp 面板 396dp 回单列；667dp 整页两列
报表面板                   1706dp 首页结余 tile → 报表面板（Net assets / 试算 / 等式单列，Recycle bin 也在）
凭证面板                   1706dp 整页报表「全部凭证」→ 报表减列 + 凭证面板；返回回到报表整页
键鼠                       手机模拟宽屏：方向键换选中 / 回车开编辑 / Esc 关面板 / 数字与退格进金额；WSA 验过回车求值
拆分后回归                 首页详情 / 编辑面板 / 汇率面板 / 手机竖屏（只差状态栏）都重跑过
导航轨                     rail 单项 80dp；中文标签 + 字体 1.3× 不裁切
设备账本（2026-12-11）      entries 919 / 红字 0 / 账户 32 / 外币腿 8 / rates 2 / 历史 4
自检输出                   all entries balanced · 净资产 −¥34,823.76（资产 −¥34,823.76 / 负债 0）
```
