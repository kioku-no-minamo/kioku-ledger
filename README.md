# Minamo Ledger · 记账本

一个极简的**纯本地**记账 Android App，用 Kotlin 写成，**不需要 Gradle**，在 Termux 里几条命令就能编译出 APK。

> A tiny offline ledger for Android, written in Kotlin — built with a hand-rolled
> `aapt2 → kotlinc → d8 → apksigner` toolchain instead of Gradle.

**GitHub**：<https://github.com/kioku-no-minamo/minamo-ledger>

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/version-3.56-6750A4)
![license](https://img.shields.io/badge/license-TBD-lightgrey)

---

## 功能

| 分类 | 内容 |
| --- | --- |
| 记账 | 支出 / 收入两种类型，8 个支出分类（餐饮、交通、购物、娱乐、居家、健康、学习、其他）与 4 个收入分类（工资、奖金、理财、其他），金额、日期、**时刻（可选）**、备注齐全 |
| 管理 | 点记录即可编辑，长按删除，月度切换（‹ ›） |
| 科目 | 支出 / 收入分类可增删改；**自定义上移 / 下移与隐藏**（隐藏只影响选择，历史 / 预算 / 报表保留；同类至少留一个可见分类） |
| 非常规记录 | **长按右下角「+」**打开「更多」：转账（账户之间）、往来（借入 / 借出）、报销（从已有支出生成退款）、期初余额；每行显示当前状态（待还 / 待收） |
| 首页 | 本月支出大字汇总、收入 / 结余、预算进度条（超支变红）、**日历（每天收支净额 + 今天标记，点格子只看那天）**、**点卡片 / tile 只看支出或收入**、按天分组的最近记录 |
| 桌面小组件 | 3×2 小组件：本月支出 + 预算进度（口径与首页一致）；浅色 / 深色、动态取色、四语跟随 App、可缩放，点按直接回 App；未设预算时显示设置入口 |
| 统计 | 环形占比图（自绘 Canvas）、分类金额与百分比、近 6 个月支出柱状趋势、日均支出与笔数 |
| 预算 | 每月一个预算额度，进度条 + 剩余/超支提示，填 0 即关闭 |
| 数据 | 一键导出 CSV（走系统「保存到」文件选择器，**不需要存储权限**），一键清空 |
| 导入 | 兼容 Sprouts 的 CSV 导入，自动识别编码/分隔符，按出现次数去重（重复导入幂等） |
| 同步 | WebDAV 双向同步：按修改时间取新、两边都改过时弹「同步冲突」提示、删除用墓碑（90 天）防旧设备复活，目录缺失自动 MKCOL；服务器地址要填到 bundle 文件（如 `…/dav/minamo-ledger.json`），填目录会 409 |
| 界面 | Material You / **M3 Expressive** 风格：动态取色（Android 12+ 读系统主题色，低版本回退紫色）、tonal 容器与非对称大圆角、强调排版、底部导航 + FAB、自动深色模式；Reports 与 设置 → 关于 已按 M3E 重做 |
| 图标 | 自适应图标（adaptive icon）：渐变背景 + 硬币前景；另含 Android 13+ 单色主题图标（monochrome） |
| 语言 | 中文 / English / 日本語 应用内实时切换（`recreate()` 生效）；另有 **Latina**（拉丁语）作为彩蛋 |

## 版本记录

当前发布版本 **3.56**（versionCode 70）。完整记录见 [CHANGELOG.md](CHANGELOG.md)，App 内「设置 → 关于 → 更新日志」也能看到。

| 版本 | code | 主要内容 |
| --- | --- | --- |
| 3.56 | 70 | **M3 Expressive 重做**：Reports 改为 hero → tonal 体检卡 → 分组余额 → tonal 工具卡的层级；关于卡品牌化，GitHub 收入按钮组；新增 M3E shape / 轻量 spring press |
| 3.55 | 69 | **科目自定义排序与隐藏**：账户与科目页上移 / 下移 / 隐藏 / 显示；编辑旧凭证保留隐藏科目与付款账户；预算 / 周期选择器跟随顺序；同步 `sortOrder`；无 schema 变更 |
| 3.54 | 68 | **桌面小组件**：本月支出 + 预算进度（3×2 / 可缩放 / 深色与动态取色 / 四语）；与首页共用预算口径；顺手修日语旧应用名「コインブック」 |
| 3.53 | 67 | **改名 Minamo Ledger**（包名 `com.kiokunominamo.ledger`）+ 修 Optional note 输入法遮住备注 / Save（IME insets 让位 + 自动滚到底）+ 关于页 GitHub 链接 |
| 3.52 | 66 | **旧遗留查明**：宽屏模拟下点「全部凭证」没反应是 `wm size` 下系统手势区错位吃触摸，不是 App 的 bug（零代码改动） |
| 3.51 | 65 | **真页面类化收官**：`MainDialogs` 变成独立类；MainActivity 上只剩 4 个共用小 helper（`HomeHelpers.kt`） |
| 3.31 | 45 | **币种符号补齐**：导出的 `Currency` 列认得全部 9 个币种（`JP¥ / HK$ / S$ / NT$` 不再兜底成 `CNY`）；**老格式 Sprouts 导入读 `Currency` / `Currency rate`**：外币行按行汇率折成本位币并保留原币金额与汇率快照，缺汇率的行整条跳过并在导入结果里说明；导入凭证显式打当前本位币 |
| 3.30 | 44 | **本位币切换（P3）**：预演影响件数与净资产变化后切换，历史金额一个数不动、整张汇率表按新基准缩放，报表按 `base_currency` 两级折算；**CSV 加 `Base currency` 列**，跨本位币回导按当前汇率折算；**汇率历史（schema 14）+ 批量拉取**（ECB 参考价，留空即删、可回滚）；**备份与恢复页**（预演 + 替换式恢复 + 恢复前自动备份）；记账页币种符号改为解释「这一笔为什么是这个币种」 |
| 3.29 | 43 | **CSV 按行带币种**：外币腿写原币金额 + `Currency` + 记账时的汇率快照，末尾追加 `Base amount`（本位币金额）；回导按行折回本位币并还原原币信息（只写本位币金额的话，导出的文件再导回来外币账就变人民币账）；`differs` 不再把分录顺序当成「变了」，重复导入 919 条全判「无变化」 |
| 3.28 | 42 | **汇率表页**：设置 → 汇率，除本位币外的 8 个币种逐个显示当前汇率 + 上次填写时间，留空保存即删除（不按 1.0 兜底）；设置页那行右侧显示 `3 / 8`。顺手修：二级页（账户/定期/凭证/汇率）返回回到进来的那一页，不再一律掉回首页 |
| 3.27 | 41 | **多币种 P2（报表口径）**：账户余额按账户币种显示原币；组小计在有外币时标注「本位币折算」；新增「按币种」汇总卡（跨币种不能相加，按币种列出） |
| 3.26 | 40 | **多币种 P1c：重标历史**——有历史的账户改币种时，填一次性汇率，把该账户全部历史按它折成本位币（整张凭证等比缩放、残差补最后一条腿），预演里显示「影响几条 + 净资产怎么变」，动手前自动落整包快照 |
| 3.25 | 39 | **多币种 P1b（记账侧）**：外币账户记账时金额按原币输入、表单多一行「1 $ = 7.1000 ¥」手工汇率（记住上次），保存写双金额；列表显示原币，详情页显示 `≈ 本位币`；缺汇率拒绝保存 |
| 3.24 | 38 | **多币种 P1a**：币种清单（9 个，含 JPY/KRW 0 位小数）、账户管理页可设账户币种（**有分录的账户一律拒绝**并说明）、设置页「Currency」改成本位币只读 + 说明 |
| 3.23 | 37 | **多币种地基（P0，界面无变化）**：schema 13 —— `accounts.currency`、`entries.base_currency`、`postings` 双金额（原币 `orig_minor` + 本位币 `amount_minor` + 汇率快照 `rate_micro`）、`rates` 表；老数据一律本位币、汇率 1.0，迁移前后报表数字逐位相等 |
| 3.22 | 36 | **日历表头放「本周净额」**：收起态看到的就是这一周，和屏幕上的行对得上；只有锚点周正好是今天那一周才显示（别的月份、选中别的周都不挂「本周」这个词） |
| 3.21 | 35 | **去掉日历表头重复的当月净额**：它和正上方的 Balance tile 是同一个数（收入 − 支出），只留 Calendar + 折展箭头 |
| 3.20 | 34 | **周末表头着色**：日历的 Sun / Sat 用 `tertiary`，与工作日（`onSurfaceVariant`）分开；日期格不动（格子里的颜色已经在表达今天/选中/有记录/空） |
| 3.19 | 33 | **默认账本名跟随界面语言**：账本名是数据、不参与 `L.t()`，内置那本现在存空串 + 显示时取 `book_default`（`Default book` / `既定の帳簿` / `Codex praedefinitus`），老注册表里的历史默认名自动归一 |
| 3.18 | 32 | **拉丁语补齐**：应用名 `Codex nummorum`、月份改属格（`Decembris`，主格的 Sep–Dec 与英文同形）、日期分组用 `3 Decembris, Iov`、日期选择器星期首字母、趋势图月份缩写取 4 字 |
| 3.17 | 31 | **设置页卡片内一致化**：卡片标题统一（TitleSmall / onSurfaceVariant）并与图标列对齐、行间分隔线 inset 36→56 落在文字列、About 去掉「段落→行」的全宽线、版本号从卡片底部移到标题右侧 |
| 3.16 | 30 | **列表里的退款 / 折扣气泡**（`m3StatusPill`，标注金额）；修复：**容器类对话框按错误宽度量高度**导致最后一个输入框被切掉（WebDAV 设置）、About 卡版本号与说明文字左沿差 8dp |
| 3.15 | 29 | **首页密度重排**：日历默认收起成一行（点表头展开）、月份条与筛选入口并成一行（月份居中）、hero 卡内边距 24→16 且预算入口改成金额右侧图标按钮、大标题 120dp 并在滚动 40dp 内收起 |
| 3.14 | 28 | **首页快速筛选**：点日历某天 = 只看那天（换月自动清）、点支出卡片 / 收入 tile = 只看该方向、点结余跳报表页；三种筛选共用同一排 chip 与 AND 语义；顶部三个数字只跟维度 + 某天走 |
| 3.13 | 27 | **首页只读月历**：每格显示日号 + 当天收支净额，周日开头，今天主色加粗；跟随月份与维度筛选，只算叶子收支科目（转账 / 期初不进日历），只读不可点 |
| 3.12 | 26 | **记账表单补上时刻**：日期下方一行，点开是时/分两列滚轮（默认落在当前时刻），时刻可选、可一键清除；转账同样带时刻，并与 3.11 的 `Date time` 导出打通 |
| 3.11 | 25 | **「更多」面板**（长按 +：转账 / 往来 / 报销 / 期初，带待还待收）、**拉丁语彩蛋**、**导出补 `Date time` 的分钟**（`00:00` 当占位符，不再覆盖已有 `time_min`）、底部面板抽成公共 `BottomSheet`。修复：英文界面露出 11 个 i18n key、日语界面星期显示成中文、`Home` / `Lend` 导入被忽略、折扣行无商户时挂不上 |
| 3.10 | 24 | **导出侧对齐 Sprouts 约定**：转账写 `Payment account → Account receivable`、折扣单独一行 `Transfer` + `Discount`、退款保持正数 `Expense`，导出文件可被 Sprouts 读回。修复：**多行备注的凭证导出后再导入会被拆碎**、**同名科目（两个「其他」）回读串类** |
| 3.9 | 23 | **金额面板改 M3 bottom sheet**（返回键先收面板）；**多维度同时筛选**（四段折叠 + 搜索 + 多选 AND）；**Sprouts 退款与转账导入**、**银行卡拆成独立账户**、导入结果对话框；报表页账户余额分层级。修复：**红字冲销按原件日期**、**新建账本/全新安装首启闪退**、**提现手续费科目无法创建**、**周期规则金额面板被表单盖住** |
| 3.8 | 22 | **Material 3 系统性重做**：设计 token（4dp 网格 / 组件规范尺寸 / 层级语义）；组件按规范重做（底栏 80dp + 64×32 指示器、chip 带勾选、分段按钮带勾选、列表项 56/72dp、对话框 24sp 标题 / 48dp 项、图标按钮 40dp）；动效三类过渡语义化；页面模板与间距节奏统一 |
| 3.7 | 21 | **Sprouts 导入补齐**（账户映射、商户/项目/标签、日期到分钟、多行备注、discount 行按折扣挂账）；**CSV 导入预览**；**统计按月/周/年**（趋势跟随）；**2026 法定节假日与调休**；**折扣备注**；**FAB 下滑收起**；维度筛选 ✕ 直接清除、长列表可滚；底栏点当前页不重载；**编辑页过渡动画重写**（以按钮为 pivot 缩放，落位精确） |
| 3.6 | 20 | **周期新增「每两周」「按工作日」**（周末顺延）；**维度筛选贯通统计/报表/凭证流水**（净资产与试算平衡保持全账并标注）；**同步冲突提示**（两边都改过时说明覆盖情况）；**同捆 Noto Sans JP**（汉字用日文字形）+ 更新日志 3.5/3.4 日语化；期初与周期金额改用内置键盘；WebDAV 地址提示「填到文件而非目录」 |
| 3.5 | 19 | **转账内建**（支出 / 转账 / 收入三段，从账户 → 到账户）；**提现手续费**（微信/支付宝 → 银行卡，0.1%，记独立凭证并挂回转账）；**账户渠道属性**（普通/微信/支付宝/银行卡，手续费按属性判定）；**退款与折扣**（镜像凭证 + 只记原价）；**金额输入统一用底部面板式内置键盘**；**金额按 locale 格式化**；**日本語**（第三种界面语言，语言可跟随系统）；科目名显示时翻译；首页去掉常驻维度 chip |
| 3.4 | 18 | **内置记账键盘**：不弹系统输入法，金额输入的是算式，支持 `+ - * /` 与括号，顶栏实时显示结果、`=` 折叠；**标签管理页**（增删改 + 用量）；CSV 带上项目/商户/标签；设备侧 `build.sh` 修好 aapt2 资源编译，手机可独立出包 |
| 3.3 | 17 | **凭证级标签**（记账时打、首页按标签筛）、**凭证流水页**（转账/期初/周期凭证终于可见）、周期支持**每周/每年**且可编辑、预算**沿用上月**；CSV 改成按凭证导出（带 `Entry ID`，回导幂等）、周期规则进同步包、统计跟随筛选（schema v7） |
| 3.2 | 16 | **多账本**：一本账一个库文件，设置页可切换/新建/重命名/删除，同步包带账本 id 防串账；修复新建账本重复迁移旧数据、报表页「账户余额」的英文与空账本自检误报 |
| 3.1 | 15 | 账本改成**严格复式**：SQLite + 冻结的旧数据迁移（逐月 diff 0）；账户/科目管理页、转账、期初余额、报表（净资产/试算平衡/会计等式）、维度（项目/商户 + 首页筛选）、按科目预算、周期记账、回收站；金额格式统一为 `-¥1,027.69` |
| 3.0 | 14 | 文案风格基线：全部用户可见文本改为「硬核克制、去人称、术语化」，规则见 docs/COPY_STYLE.md |，不再和光标叠在一起 |：选中段填充与描边贴齐，外框圆弧不再与填充圆弧重影 |：可收起 LargeTopAppBar、700 字重、hero XL(28dp)+AssistChip、收入/结余 tonal tile、三行列表 |（GB2312 子集，400/500）；设置页前置图标；launcher 名跟随系统语言；分段按钮圆角修正；首页列表改平铺 |：打包 Roboto 400/500、字重回到 500 规范、组件度量对齐（segmented button / 32dp chip / 72dp 列表行 / 56dp 输入框）、编辑页改全屏目的地、分类图标换 Material Symbols、分类色改容器色 |
| 2.2 | 6 | container transform 换成真实现（路径裁切 + 四边/圆角独立插值，消除缩放失真）；FAB 按压反馈 |
| 2.1 | 5 | 动效重做：M3 motion tokens、container transform（FAB/记录行 → 编辑页）、fade through、shared axis X、弹窗进出场、微交互、尊重系统「移除动画」 |
| 2.0 | 4 | M3 一致性重做：真动态取色（读系统 Monet 色阶）、15 个排版角色、形状量表、5 级 surface、filter chip、矢量图标、页面切换动效 |
| 1.2 | 3 | CSV 兼容 Sprouts 格式（导入/导出）、WebDAV 双向同步（墓碑防复活）、MKCOL 自动建目录 |
| 1.1 | 2 | 弹窗与日历改造为 Material You；修复保存按钮高度、深色切换不刷新、日历格子不显示；新增应用内更新日志 |
| 1.0 | 1 | 首个版本：记账 / 分类 / 预算 / 统计图表 / CSV 导出 / 中英双语 / 自适应图标 |

发版流程（就三步）：

1. `AndroidManifest.xml` 改 `android:versionCode` 和 `android:versionName`
2. 在 `CHANGELOG.md` 和 `Changelog.kt` 各加一条
3. `./build.sh` → 产出 `MinamoLedger-<versionName>.apk`

## 环境要求

只用 Termux 里现成的东西：

```bash
pkg install openjdk-21 kotlin aapt2 d8 zipalign zip unzip
# 还需要 Android SDK：platforms/android-35/android.jar
#                     build-tools（apksigner、zipalign、d8）
```

本项目在下面这套组合上验证通过：

- Termux + `aarch64` (arm64-v8a)
- OpenJDK 21.0.13、Kotlin 2.4.21（`kotlinc`）
- Termux 版 `aapt2`（2.20-android-16.0.0_r4，原生 arm64 二进制）
- `build-tools/35.0.0` 的 `apksigner` + `d8`（Java 实现，可跨架构运行）
- `platforms/android-35/android.jar`

> 注意：Termux 里 `$HOME/android-sdk/build-tools/*/aapt2`、`dexdump` 是 x86_64
> 二进制，执行会报 `Exec format error`。所以脚本里用的是 **Termux 仓库自带的原生
> `aapt2`**，别改成 SDK 里那个。

## 构建

```bash
cd ~/workspace/minamo-ledger
./build.sh
```

产物：`./MinamoLedger-<versionName>.apk`（文件名跟随 Manifest 里的 `versionName`，约 10.4 MB，debug 签名）。
输出文件名和 `versionName` 都直接取自 `AndroidManifest.xml`，改一处即可。

## Windows 构建（不依赖设备）

设备侧 `build.sh` 照旧可用；Windows 侧用 `build.ps1`，**链路完全相同**（同样 8 步，同样不吃 Gradle）：

```powershell
cd minamo-ledger
.\build.ps1               # 产出 MinamoLedger-<versionName>.apk
.\build.ps1 -KeepWork     # 保留 build/ 中间产物，便于排查
```

单次构建约 26 秒，产物与设备构建同为约 10.4 MB（2.7 MB 是 3.5 之前的数字，同捆 Noto Sans JP 之后涨上来的）。

### 一键装机 + 截图

改完代码想立刻在手机上看效果，用 `deploy.ps1`——它把「构建 → 推 APK → `adb install -r` →
启动 → 截图拉回 → 查 PID 与 logcat」串起来：

```powershell
.\deploy.ps1                   # 全流程，截图落在 shots\deploy.png
.\deploy.ps1 -SkipBuild         # 只装已有的 APK（改的都是 shell 之外的东西时快很多）
.\deploy.ps1 -Tap "603,2520"    # 装完额外点一下（例如切到统计页再截图）
.\deploy.ps1 -NoShot            # 只要构建 + 装机
```

最后会打印进程 PID 和 `AndroidRuntime` 错误摘要，**空输出才算验证通过**。

为什么走 SSH 而不是 `adb connect`：手机上的 adb server 只监听 Termux 内部的
`localhost:9999`，Windows 侧连不上。所以 `deploy.ps1` 把 APK 用 scp 推上去，
再通过 SSH 在 Termux 里驱动 adb——不需要无线调试配对。

### 工具链位置

全部放在机器级目录 `C:\ProgramData\minamo-ledger-toolchain`，**不需要管理员权限**、任何用户可读：

| 路径 | 内容 | 来源 |
| --- | --- | --- |
| `kotlin\kotlinc\lib\*.jar` | Kotlin 2.4.21 编译器（含 `kotlinx-coroutines`） | 从设备 `$PREFIX/opt/kotlin/lib` 复制，**与设备同版本** |
| `android-sdk\platforms\android-37.0\android.jar` | 编译用 platform（仅 41 MB） | Android SDK |
| `android-sdk\build-tools\36.0.0\` | `aapt2` / `d8` / `zipalign` / `apksigner` | Android SDK |
| `keystore\debug.keystore` | 签名密钥 | 从设备 `~/.android/debug.keystore` 复制 |

查找顺序：工具链根目录可被 `MINAMO_TOOLCHAIN` 覆盖；SDK 依次找
`ANDROID_SDK_ROOT` → `ANDROID_HOME` → `C:\ProgramData\minamo-ledger-toolchain\android-sdk`
→ `%LOCALAPPDATA%\Android\Sdk`。platform 与 build-tools 版本可分别用
`ANDROID_PLATFORM` / `ANDROID_BUILD_TOOLS` 覆盖。

四个工具在 Windows 上都能原生执行（`aapt2` 与 Termux 版同为 2.20，`d8` 8.10.9，
`apksigner` 0.9），只有 `kotlinc` 需要一份 JVM 实现——用的是设备同版本的编译器 jar。

### 两个必须知道的点

- **keystore 必须和装机包一致**：Android 只接受同签名覆盖安装。若在 Windows 上另生成
  debug.keystore，`adb install -r` 会报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，
  只能卸载重装、数据一起丢失。所以这里是复制的，不是新生成的。
- **`build.sh` 与 `build.ps1` 需要同步维护**：改任一侧的编译参数（minSdk、`-jvm-target`、
  压缩方式等）时，另一侧也要改，否则两边产物行为会漂移。d8 的入参两边都是
  「先打 `classes.jar` 再喂 d8」（Windows 的 8191 字符命令行上限顶不住逐个 `.class`）。
- **aapt2 compile 必须用 `--dir`**：早先设备侧只挑 `*.xml` 逐个编译，`res/font/*.ttf`
  从来没进资源表，`R.java` 里就没有 `R.font`，kotlinc 报 `unresolved reference 'font'`。
  现在两侧都是 `aapt2 compile --dir <res> -o res.zip`，链接直接把 zip 交给 `aapt2 link`。
- **设备侧用的是 Termux 自带的那套 `aapt2` / `d8`**（`/data/data/com.termux/files/usr/bin`），
  SDK 只提供 `android.jar`：SDK 里的 `aapt2` 是 x86_64 Linux 二进制，在手机上报
  `exec format error`，别去调它。两侧 keystore 是**同一把调试密钥**（证书摘要
  `1673e7dd…`），所以手机出的包能直接覆盖装到已有的安装上、数据不丢。

`build.ps1` 里 `classes.dex` 用 Deflate 压缩（等价于 `zip -u`），所以产物大小与设备一致；
若改用不压缩存储（可被 `mmap`，冷启动略快），APK 会涨到约 2.4 MB。

## 安装 / 调试

```bash
adb install -r MinamoLedger-1.0.apk
adb shell am start -n com.kiokunominamo.ledger/.MainActivity
adb logcat -s AndroidRuntime | grep minamo-ledger     # 看崩溃
```

有 root 的话也可以：

```bash
su -c "pm install -r $(pwd)/MinamoLedger-1.0.apk"
```

## 为什么不用 Gradle

不是因为讨厌 Gradle，而是这个项目的约束就是「手机本地、离线、可重复」：

- **零依赖解析**：全程不联网，不需要 AGP、AndroidX、Kotlin 插件那一堆坐标
- **秒级构建**：21 个 class 编译到 dex，整条链几秒钟跑完
- **透明**：每一步做什么、用了哪个工具，全在 `build.sh` 的 80 行里
- 代价：不能用 AndroidX / Compose / 第三方库；UI 全部用 framework 的 View 手写

另一个副作用是**弹窗**：框架的 `AlertDialog` 跟随 `Theme.Material` 的 `alertDialogTheme`，
出来是方角灰底 + 旧式文本按钮，跟运行时算出的 `Colors` 完全不搭；
`DatePickerDialog` 同理。没有 AndroidX 的 `MaterialAlertDialogBuilder` 可用，
所以对话框和日历都是自己用 `LinearLayout` 拼的（`Dialogs.kt` / `DatePicker.kt`），
好处是样式和 App 内部完全统一，代价是没有系统级的无障碍语义。

如果哪天要加依赖，正确的做法还是迁回 Gradle —— 那时 `app/src/main` 这套目录结构可以原样复用。

## 构建流程

`build.sh` 做的事，按顺序：

| 步骤 | 命令 | 作用 |
| --- | --- | --- |
| 1 | `aapt2 compile` | 把 `res/**/*.xml` 编译成 `.flat` 资源中间产物 |
| 2 | `aapt2 link` | 链接资源 + Manifest，生成未签名 APK，同时输出 `R.java` |
| 3 | `javac` | 编译 `R.java` 成 class（Kotlin 需要它来引用资源） |
| 4 | `kotlinc` | 编译全部 `.kt`，`-classpath` 挂上 `android.jar` 和 R |
| 5 | `d8` | 我们的 class + `kotlin-stdlib.jar` 一起转成 `classes.dex` |
| 6 | `zip` | 把 `classes.dex` 塞进 APK |
| 7 | `zipalign` | 4 字节对齐（否则部分系统装不上） |
| 8 | `apksigner` | 用 debug keystore 签名并校验 |

**关键点**：`kotlin-stdlib.jar` 必须一起进 dex，否则运行时会 `NoClassDefFoundError: kotlin.jvm.internal.Intrinsics`。脚本里已经处理了。

## 项目结构

```
minamo-ledger/
├── build.sh                        # 构建脚本（80 行，无 Gradle）
├── build.ps1                       # 同一套链路的 Windows 版（PowerShell）
├── deploy.ps1                      # Windows 一键装机：构建 → scp → adb install → 截图
├── .gitignore                      # 忽略 build/、*.apk、preview/*.png
├── .gitattributes                  # 统一换行符（LF）
├── README.md
├── MinamoLedger-3.0.apk                # 构建产物（文件名跟随 versionName）
├── CHANGELOG.md                    # 更新日志（应用内也会显示）
├── docs/COPY_STYLE.md              # 文案风格约定（所有用户可见文本）
├── docs/M3E_NOTES.md               # M3 Expressive 调研 + 项目落地映射
├── preview/                        # 图标预览渲染（SVG/PNG，不打进 APK）
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/
    │   │   ── 纯逻辑（不依赖 Android，`tools/LedgerTest.kt` 直接跑）
    │   ├── Ledger.kt               # 凭证/分录、平衡校验、转账、期初、退款、试算平衡、周期、筛选匹配
    │   ├── CategoryOrder.kt         # 科目自定义排序 / 隐藏 / 选择器保留 / 同步判等（纯逻辑）
    │   ├── Vouchers.kt             # 凭证 CSV：导出/回导、RFC4180 切分、账户名→账户索引
    │   ├── SproutsCsv.kt           # Sprouts 格式的读入（Record / Discount / Refund / TransferRow）
    │   ├── Calc.kt                 # 金额输入的四则运算求值
    │   ├── Money.kt                # 金额格式化（唯一显示出口，按 locale）
    │   ├── Currency.kt             # 币种清单（ISO / 符号 / 小数位）与按币种格式化
    │   ├── Holidays.kt             # 2026 法定节假日与调休
    │   ├── Model.kt                # 1.x 的 Record 模型 + mergeRecords（迁移与兼容用）
    │   │   ── 设计 token 与组件
    │   ├── Tokens.kt               # `Space.*` / `Size.*` / `Elev.*`
    │   ├── Type.kt                 # 15 个排版角色 + 400/500 字重 + 字号吸附
    │   ├── Palette.kt              # Material You 色板：系统 Monet 色阶 → 15 个角色（含兜底合成）
    │   ├── Motion.kt               # `MotionSpec` 四类过渡的时长与曲线 + 无障碍降级
    │   ├── Morph.kt                # container transform 的裁切揭示实现
    │   ├── Components.kt           # M3 组件工厂（chip / 按钮 / card / listItem / segmented…）
    │   ├── Ui.kt                   # 通用视图工具 + 字体入口 + 自绘 BarView/DonutView/TrendView
    │   │   ── 页面与外壳
    │   ├── MainActivity.kt         # 页面壳：导航骨架、底栏 / FAB、顶栏与转场（1342 行）
    │   ├── HomeCalendar.kt         # 首页的只读月历（日号 + 当天净额，周日开头）
    │   ├── AccountsPage.kt         # 账户与科目管理（含维度管理）
    │   ├── ReportsPage.kt          # 报表：净资产 / 试算平衡 / 会计等式 / 账户余额 / 回收站
    │   ├── RecurringPage.kt        # 周期记账规则页
    │   ├── VouchersPage.kt         # 凭证流水页（含转账 / 期初 / 周期凭证）
    │   ├── RatesPage.kt            # 汇率表（逐币种当前值 + 上次填写时间，留空即删）
    │   │   ── 半屏面板
    │   ├── BottomSheet.kt          # 三个 bottom sheet 的公共骨架（遮罩 / 滑入 / 下拉关闭 / 返回键）
    │   ├── AmountPad.kt            # 金额输入面板（内置键盘 + 算式）
    │   ├── Keypad.kt               # 面板里的键盘本体
    │   ├── FilterSheet.kt          # 维度筛选面板（四段折叠 + 搜索 + 多选 AND）
    │   ├── MoreSheet.kt            # FAB 长按的「更多」：转账 / 往来 / 报销 / 期初
    │   ├── Dialogs.kt              # 手搓的 M3 对话框（长列表自动滚、28dp 圆角）
    │   ├── DatePicker.kt           # 手搓的 M3 日历选择器
    │   ├── TimePicker.kt           # 手搓的 M3 时刻选择器（时 / 分两列滚轮）
    │   │   ── 数据与系统
    │   ├── Db.kt                   # SQLite schema 14、迁移、CRUD、汇率表
    │   ├── Store.kt                # 数据门面：查询、统计、导入、同步快照、预算、维度
    │   ├── Books.kt                # 多账本注册表（books.json，每本一个 db 文件）
    │   ├── Sync.kt                 # WebDAV（GET/PUT/裸 socket MKCOL）+ 同步编排与墓碑
    │   ├── Migration.kt            # 1.x records.json → 复式凭证的一次性迁移
    │   ├── SelfTest.kt             # 真机自检（长按设置页版本号，结果进 logcat）
    │   ├── Widget.kt               # 桌面小组件（AppWidgetProvider + RemoteViews，后台刷新）
    │   ├── AppInfo.kt              # 版本信息（运行时读 PackageManager）
    │   ├── Changelog.kt            # 应用内更新日志（中/英/日）
    │   ├── L.kt                    # 文案表：zh + en
    │   ├── LJp.kt                  # 日本語
    │   └── LLa.kt                  # Latina（彩蛋，缺条目回落英文）
    └── res/
        ├── drawable/               # 图标（分类图标为 Material Symbols 生成的 vector）+ 小组件底图
        ├── drawable-nodpi/         # 小组件旧版预览图（Android 8–11 选择器用）
        ├── font/                   # Roboto 400/500/700 + Noto Sans SC 400/500
        ├── layout/                 # 小组件 RemoteViews 布局（只用系统控件）
        ├── mipmap-anydpi-v26/      # 自适应图标描述（adaptive-icon）
        ├── values/                 # 浅色主题 + app_name + 小组件 token / 预览色
        ├── values-night/           # 深色主题 + 小组件预览色
        ├── values-zh/ values-ja/   # 系统语言下的启动器 / 小组件名称
        └── xml/                    # appwidget-provider 元数据
```

代码量约 19622 行（54 个 Kotlin 文件）。`MainActivity.kt` 已经拆到 1342 行（只留壳 / 导航 / 生命周期），
首页 / 统计 / 设置 / 表单 / 右侧面板 / 对话框各住一个文件（`HomeView` / `StatsView` / `SettingsView` /
`EditorView` / `RightPane` / `MainDialogs`）；其余页面也已经按文件拆开（`AccountsPage` / `ReportsPage` /
`RecurringPage` / `VouchersPage`）；
账务规则全在 `Ledger.kt` + `Vouchers.kt`，不依赖 Android，所以 `tools/test_ledger.ps1` 能直接跑断言。

## UI 规范（强制）

> **从 3.8 起，所有新增/修改的 UI 必须严格按 Material 3 规范实现，不接受「看着像 M3」。**
> 3.8 之前的问题正是「照样子拼」：528 处硬编码尺寸、21 种字号、7 种圆角，整体像却不成体系。

### 四条硬性约束

1. **尺寸与间距只允许用 token**（`Tokens.kt`）
   - 间距用 `Space.*`（4dp 网格：`xxs 2 / xs 4 / s 8 / m 12 / l 16 / xl 24 / xxl 32`，语义别名 `page / card / cardGap / listGap / sectionGap`）
   - 组件尺寸用 `Size.*`（`icon 24 / iconSmall 18 / button 40 / chip 32 / fab 56 / touchMin 48 / navBar 80 / listRowMin 56 / listRowTwoLine 72 / pageTopInset 112 / pageBottomInset 140` …）
   - **禁止**在页面里写裸 `dp(13f)` 这类数字。确实是一次性数值（图表高度 150/210、1dp 分割线）时，必须就地注释为什么不能 token 化。
2. **字号只允许用排版角色**（`Type.kt`）
   - 用 `TypeRole.HeadlineSmall.size` / `TypeRole.BodyMedium.size` 这类显式角色，**禁止**裸 `14f`、`13.5f`
   - 强调用 `txt(..., medium = true)`（500）；700 只给大标题与 hero 金额
3. **组件只允许用组件工厂**（`Components.kt`）
   - 可选：`m3InputChip` / `m3AssistChip` / `m3Button`（FILLED/TONAL/OUTLINED/TEXT）/ `m3Card` / `m3ListItem` / `m3SectionHeader` / `m3SegmentedButton` / `pressScale`
   - **禁止**在页面里手拼这些组件的形状、内边距与状态层；缺什么就先往工厂里加一个方法，再在页面调用
4. **颜色 / 圆角 / 状态层 / 动效只允许用既有常量**
   - 颜色：`Colors` 的 15 个角色 + 5 级 surface 容器；混色用 `mix()`、透明度用 `withAlpha()`，**禁止**字面量色值
   - 圆角：M3 基础 `Shape.XS(4) / S(8) / M(12) / L(16) / XL(28) / FULL` + M3E 扩展 `LPlus(20) / XLPlus(32) / XXL(48)`；先看 `docs/M3E_NOTES.md`
   - 状态层：`StateLayer.PRESSED(0.10) / HOVER(0.08) / FOCUS(0.10) / DRAG(0.16)`
   - 动效：只用 `MotionSpec.*` 三类语义入口 —— 容器变换（`containerMs`）、页面切换（`pageOutMs/pageInMs` + `pageOut/pageIn` 曲线）、状态变化（`stateMs` + `enter/exit`）；**禁止**在新代码里写裸 `300L` 与自定义插值器

### 页面模板

| 场景 | 约定 |
| --- | --- |
| 大标题页（首页） | 展开 120dp / 收起 64dp；滚动 **0–40dp** 之间平滑收起；标题 `TitleLarge`、副标题 `BodyLarge` |
| 列表页 / 二级页 | 顶部让出 `Size.pageTopInset`，底部让出 `Size.pageBottomInset`；左右 `Space.page` |
| 区块标题 | `m3SectionHeader`：`titleSmall` + `onSurfaceVariant`，右侧计数 `BodyMedium` |
| 列表项 | 单行 56dp / 双行 72dp；水平 16dp；前置图标 24dp 且间距 16dp；箭头 24dp |
| 底部输入面板 | M3 modal bottom sheet：28dp 顶圆角 + 32×4 拖拽条 + `TitleLarge` 标题 + outlined 输入框（56dp）+ 右对齐 text/filled 按钮 |
| 层级 | 靠 surface 容器（`Elev.page/card/raised/overlay`）表达，不靠阴影 |

### 宽屏（平板 / 横屏）

断点只写在一个文件里：`Adaptive.kt`（宽度 ≥600dp 用导航轨；高度 <480dp 是「矮窗口」）。
页面不自己判断 dp，只问 `contentWidthPx()` / `pageTopInsetPx()` / `pageBottomInsetPx()`。

| 项 | 手机竖屏 | 平板 / 横屏 |
| --- | --- | --- |
| 导航 | 底栏 80dp | 左侧 NavigationRail 80dp（宽度 ≥600dp） |
| 内容列 | 铺满 | **普通页铺满**（窗口宽 − 导航轨，只留 16dp 页边距）；表单 ≤640dp |
| 顶部留白 | 112dp | 112dp；矮窗口 64dp + 8dp |
| 底部留白 | 140dp（底栏 + FAB） | 96dp（只有 FAB） |
| 底部面板 | 铺满 | ≤640dp 居中 |
| 两列内容 | 无 | 首页（列表 / 详情或概况）、设置、报表（试算 + 等式）、统计（图表 / 明细）在 ≥840dp 排两列；账户与科目页在内容宽 ≥520dp 时左科目 / 右账户 |
| 首页交互 | 点行 → 编辑页 | ≥840dp 点行 → **右栏详情**（选中态）；编辑是**右栏面板**（贴右边，列表仍可滚）；手机仍全屏 |
| 键鼠 | 无 | 编辑页数字 / 运算符 / 退格 / 回车 / Esc 走物理键盘；宽屏方向键换选中、回车开编辑；行右键菜单 |
| 二级页 | 整页替换 | ≥840dp 设置 → 账户 / 周期 / 汇率 / 备份 开在**右栏面板**，设置留在左侧并自动减列；窄窗口回整页 |
| 报表 / 凭证 | 整页 | ≥840dp 首页「结余」→ **报表面板**（列表留左）；整页报表「全部凭证」→ **凭证面板**；返回逐层退回 |
| 三列内容 | 无 | 设置页在 ≥1200dp 排三列（短行列表）；统计左栏限宽 ≤480dp |
| 顶栏 | 120dp 大标题 | 矮窗口收成 64dp，不显示副标题 |

约定：

- **600 / 840 / 1200 / 480 只出现在 `Adaptive.kt`**，页面里不写断点数字
- 内容宽度只从 `contentWidthPx()` 拿；页面根视图的宽度在 `showPage()` 里统一加，二级页不要自己再包一层
- 普通页铺满（不设上限）；**只有表单列**用 `contentWidthPx(form = true)` 收窄
- 编辑页根视图保持全屏（container transform 按整页算缩放）；收窄的是里面的**表单列**和**内置键盘**
- `onConfigurationChanged` 重建骨架前先 `BottomSheet.dismiss()`；页面 / 月份 / 筛选 / 草稿都是 Activity 字段，
  不要搬进页面（搬进去就丢了）
- 只在窗口尺寸变化时重建；焦点、键盘、语言变化不触发

### 提交前自检

```powershell
# 1) 裸尺寸（应为 0 或仅剩已注释的一次性值）
Select-String -Path app/src/main/java/com/kiokunominamo/ledger/*.kt -Pattern 'dp\([0-9.]+f\)'
# 2) 裸字号
Select-String -Path app/src/main/java/com/kiokunominamo/ledger/*.kt -Pattern '\btxt\([^,]+, *[0-9.]+f'
# 3) 硬编码颜色（允许：Palette 的兜底种子色、遮罩 0x66000000、透明 0x00000000）
Select-String -Path app/src/main/java/com/kiokunominamo/ledger/*.kt -Pattern '0x[0-9A-Fa-f]{8}'
# 4) 裸时长/插值器
Select-String -Path app/src/main/java/com/kiokunominamo/ledger/*.kt -Pattern 'setDuration\([0-9]+'
# 5) 文案三语齐平（漏 key 会直接把 key 显示到界面上）
python tools/check_i18n.py
```

现状（3.11）：裸尺寸 **49**（仅图表高度 150/210、dialog 宽度 400、1dp 分割线等一次性值）、裸字号 **0**、裸时长 **0**、组件工厂 **9 个**（`m3InputChip` / `m3AssistChip` / `m3ListItem` / `m3SectionHeader` / `m3SegmentedButton` / `m3Button` / `m3Card` / `m3CheckRow` / `pressScale`）、`MotionSpec` 调用 **25 处**、硬编码颜色 **8**（全是调色板 error 角色的兜底种子色；遮罩 `0x66000000` 与透明 `0x00000000` 不计）。
## 界面实现（Material 3 一致性）

没有 AndroidX/Compose，全部是 framework View 手工拼装。1.x 的问题很具体：**照着 M3 的样子拼，而不是按规格生成**
（21 种字号、7 种圆角、只借系统色相）。2.0 按规格重做了颜色/排版/形状，2.4 又补了一轮

### 颜色：真动态取色

```
壁纸 → 系统 Monet 色阶 → (亮度反推 tone) → 15 个 M3 角色
```

- Android 12+ 直接读 `system_accent1/2/3_*`、`system_neutral1/2_*` 共 **65 档**
- 关键点：**不猜测资源名与 tone 编号的对应关系**，而是把目标 tone 换算成 CIE 亮度，
  在色阶里找包夹它的两档做插值 —— 资源命名怎么变都不影响正确性
- 角色映射：`primary=40/80`、`primaryContainer=90/30`、`onPrimaryContainer=10/90`、
  `surface=98/6`、`surfaceContainerLow..Highest=96/94/92/90 · 10/12/17/22`
- Android 11 及以下没有动态取色，用种子色相合成 17 档色阶兜底（`syntheticRamp`）

验收方式：临时打日志确认 `tone 30 → #003FA4`，与 M3 蓝种子深色 `#00429B` 基本一致。

### 排版：15 个角色 + 打包 Roboto

`Type.kt` 定义 `Display/Headline/Title/Body/Label × S/M/L`，含字号、行高、字重、字距。
旧的 `txt(str, 15.5f, ...)` 这类调用点通过 `TypeRole.snap()` 一次吸附到位，不必逐个改。

2.4 补上了两块之前漏掉的：

- **字体**：Roboto 400/500 打进 `res/font/`。系统 `sans-serif` 不可靠——这台设备的
  `fonts.xml` 把 sans-serif 指向 ROM 自带的 `SysFont`，跟 Google 手机上的观感差很远。
  缺字（中文）由系统按字形回退，不影响 CJK
- **字重**：M3 的强调是 **Medium(500)**；M3 Expressive 的 emphasized 样式把标题 / 标签抬到 700、正文抬到 500。
  项目内置 400 / 500 / 700 三档：`txt(..., medium = true)` = 500，`txt(..., heavy = true)` = 700。
  Reports / 关于的标题、状态、hero 数字按 M3E 使用 700，正文仍 400；不要全页都在 heavy。

### 形状：M3 5 档 + M3E 扩展

`Shape.XS(4) / S(8) / M(12) / L(16) / XL(28)` 是 M3 基础；M3E 再扩 `LPlus(20) / XLPlus(32) / XXL(48)`（见 `Palette.kt`）。
输入框 4、chip 8、卡片 12、FAB 16、对话框 28；Reports 的 hero 用 `XXL 48` 的非对称四角，体检卡 / 工具卡用 `XLPlus 32`，
分组卡 / 关于卡用 `XL 28`。**不要把所有卡都改成 48**——M3E 的对比来自大小 / 颜色 / 受控的层级，不是均匀放大。

### 层次：5 级 surface + 规范状态层

页面 `surface`、卡片 `surfaceContainer`、列表行 `surfaceContainerLow`、对话框 `surfaceContainerHigh`；
`StateLayer.PRESSED = 0.10`，涟漪不再随手写 0.08/0.18。**靠色调差分层，不靠阴影。**

### 组件

| 组件 | 之前 | 现在 |
| --- | --- | --- |
| 分类选择 | 竖向色块 + emoji | **filter chip**：32dp 高、8dp 圆角、1dp `outlineVariant` 描边、18dp 图标、LabelLarge 标签，选中填 `secondaryContainer` 并去掉描边 |
| 收支切换 | 带底色的胶囊 + 内部滑块 | **segmented button**：1dp `outline` 包整组、40dp 高、段间 1dp 分隔线、选中段 `secondaryContainer` |
| 输入框 | 四周 16dp 圆角 | **4dp outlined field**，56dp 高，1dp 描边 |
| 主按钮 | 52dp 全圆角 | **40dp 胶囊** |
| 对话框 | 28dp 圆角（前两版手搓） | 28dp + 24sp 标题 + 主色文字按钮 |
| 列表行 | — | 最小 **72dp**（双行），12dp 圆角 |
| 月份切换 | 自带 `surfaceContainer` 底色的长胶囊 | **outlined** 容器（1dp `outlineVariant`），焦点让给金额 |
| 底部导航 | 58×30 指示器，选中加粗 | **64×32** 指示器，12sp 标签，选中标签 `onSurface`；**编辑页收起**（bottom nav 只属于顶层目的地） |
| 图标 | emoji + `‹ › ✓` 文字 | **Material Symbols Outlined**（分类 + 设置页图标，`tools/fetch_material_icons.py` 生成）+ chevron/check |
| 分类色 | HSV 随手取色 | 徽章 = 不透明 **tone 90/30** 容器色；图表 = 更亮的 **tone 60/70** 一档 |

### 动效

`Motion.kt` 定义 M3 的四条缓动曲线与时长阶梯，四种过渡各用一套组合：

| 场景 | M3 过渡类型 | 实现 |
| --- | --- | --- |
| FAB / 记录行 → 编辑页 | **container transform** | `MorphContainer`：目标页面按最终尺寸布局，用 `clipPath` 画的圆角矩形逐帧裁切揭示；四边与圆角独立插值，返回时缩回 FAB |
| Tab 切换 | **fade through** | 旧页 90ms 淡出 → 新页 92%→100% 放大淡入（300ms） |
| 前进 / 后退 | **shared axis X** | 新页 24dp 横向进入（300ms emphasized decelerate），旧页反向退 16dp |
| 弹窗 | fade + scale | 淡入 + 90%→100% 放大 300ms，退出 150ms 加速淡出 |
| 微交互 | — | 导航指示器 0.6→1 缩放、chip 选中脉冲、列表 22ms 级联淡入 |

三个容易踩的点：

- **别用 `scaleX/scaleY` 做 container transform**：FAB 是 56dp 方形、屏幕是长条形，非等比缩放会把
  圆角压成椭圆，看起来"糊"。正确做法是让目标内容按最终尺寸布局，只对**裁切路径的矩形和圆角**做插值
- **内容要参与裁切**：目标页面从第一帧就该存在（被裁掉大半），到 `t≈0.25` 起淡入，
  否则前半段只是一块纯色矩形，"长出来"的感觉是假的
- **必须尊重无障碍设置**：读 `Settings.Global.ANIMATOR_DURATION_SCALE`，为 0 时全部退化为瞬切，
  非 0 时按时长倍率缩放（ROM 的 0.5x / 2x 会生效）

实测（慢放 8 倍 + 每帧打点）：

```
t=0.00 rect=[995,2169→1162,2336] r=47.6(=16dp) content=0.00   ← 正是 FAB 的 167×167px
t=0.43 rect=[570,1243→1185,2356] r=27.3        content=0.55
t=1.00 rect=[0,0→1216,2384]      r=0.0         content=1.00   ← 全屏、圆角归零
```

正常速度下总时长 400ms（emphasized decelerate），帧间隔起步快、收尾慢。

## 文案风格

界面里所有用户可见文本（标签、空状态、Toast、对话框、更新日志、启动器名称）
统一按 `docs/COPY_STYLE.md` 撰写：**硬核、克制、去人称、术语化**。

- 不出现「你/您」「you/your」；操作提示用动词短语（`点击 + 新建记录` / `Tap + to create one`）
- 术语替代口语：`新建记录`（不是「记一笔」）、`端点`（不是「地址」）、`未配置`（不是「没填」）
- 中英文案句数一一对应，短句、名词化；不用感叹号
- 错误提示陈述事实：`金额无效` / `Invalid amount`

改文案前先读那份文档——里面的对照表和检查清单是判定标准。

## 数据与隐私

- 账本存在**应用私有目录**的 SQLite 库 `files/minamo-ledger.db`：`accounts` / `entries`（凭证）/
  `postings`（分录）/ `projects` / `merchants` / `budgets` / `recurring_rules` 等表；
  旧版的 `records.json` 在首次启动时迁移成凭证，并留一份 `records.v1.json` 快照
- 设置（语言、货币、旧版单一预算、WebDAV）在 `SharedPreferences("minamo-ledger")`
- 权限只有 `INTERNET`（仅用于你主动配置的 WebDAV 同步）；没有存储权限、没有统计 SDK
- 默认完全离线：不配置 WebDAV 就永远不会发任何网络请求
- 卸载 App 数据即消失；换机前建议先配置 WebDAV 同步或导出 CSV

### CSV 格式

与 **Sprouts** 记账 App 的导出格式对齐，两边可以互导：

- **UTF-16LE + BOM**，**制表符**分隔，**LF** 换行
- 19 列固定表头：`Type / Currency / Amount / Currency rate / Project / Category / Parent Category / Account / Payment account / Account receivable / Merchant / Address / Date time / Tags / Author / Note / Image 1~3`；本库导出时在末尾追加 `Entry ID` 与 `Base amount`（本位币金额）
- 金额列带符号和货币符号：支出 `-¥14.90`，收入 `¥12000.00`；**外币腿按原币写**（`-$10.00`），
  `Currency` 写原币 ISO、`Currency rate` 写这一笔记账时的汇率快照
- **导出按 Sprouts 的约定写**：转账用 `Payment account → Account receivable`（`Account` 留空）；
  折扣单独写一行 `Type=Transfer` + `Category=Discount`；退款写成**正数**的 `Expense`
- **导入**：`Expense` 且金额为正 → 退款；`Transfer` + `Category=Discount` → 折扣（商户为空时按当天那笔支出挂）；
  其余 `Transfer` → 转账（`Payment account` 为空按现金记）；分类按关键词映射，认不出来归「其他」；
  `Author` 列（Sprouts 里常是乱码）不参与解析
- **第三方文件的币种列会读**：`Currency` 与当前本位币不同时按 `Currency rate` 折成本位币，
  原币金额与汇率快照留在分录上；缺可用汇率的行整条跳过并计入导入结果
  （老格式里没有「文件本位币」字段，按**当前**本位币理解）
- **账户**：Cash / WeChat / Alipay（含 Yu 'E Bao、余额宝）合并到内置的钱包；ICBC、CCB、各币种 Visa、
  `Home`、`Lend` 保留原名并各建一个资产账户（`Home` 是放在家里的现金、`Lend` 是借出的钱）；
  其余认不出的账户按现金记并在导入结果里列出
- 回导按 `Entry ID` 幂等替换；没有 `Entry ID` 列的文件按 Sprouts 原生格式解析
- 多行备注原样保留（引号包裹，按 RFC4180 简化版切分）

导入**不去重掉真实重复**：同一天、同金额、同分类、同备注的多笔记录会按「第几次出现」逐条比对，
所以「一天买两杯同样的奶茶」不会被吃掉；而重复导入同一个文件是幂等的。

### WebDAV 同步

`设置 → WebDAV 同步` 填地址（如 `https://dav.example.com/minamo-ledger.json`）、账号、密码，点「立即同步」。

- 单文件同步：整包 JSON（含墓碑），不是增量协议 —— 数据量在万级以内足够
- 合并：同一 `id` 取 `updatedAt` 较新者；时间相同时墓碑优先
- 删除：打 `deleted: true` 墓碑并保留 90 天，之后清理。这样离线设备重连也不会把删除的记录拉回来
- 目录不存在（404/409）时自动逐级 `MKCOL`
- 账号密码以 Basic 认证发送，密码明文存 `SharedPreferences`；**建议用配了 HTTPS 的 WebDAV，别用裸 http 公网地址**

联调时可以用仓库里的最小 WebDAV 服务（只实现 GET/PUT/MKCOL/PROPFIND + Basic 认证）：

```bash
python3 tools/davserver.py 8765      # 账号 u / p，根目录 ~/davroot
# App 里填 http://127.0.0.1:8765/dav/minamo-ledger.json
```

## 自定义

**改分类**：`L.kt` 里的 `EXPENSE_CATS` / `INCOME_CATS`（key → emoji），中文名在 `zh` 表加 `cat_xxx`，英文名在 `eng` 表加同名 key；颜色在 `Palette.kt` 的 `CAT_HUE` 里给个色相即可。

**改配色**：`Palette.kt` 的 `AppTheme.of()`，所有颜色都由一个种子色相 + 饱和度/明度推导。想让 App 固定某个主题色，把 `seedHue()` 的返回值改掉（默认 `262f` 是紫色）。

**改默认货币**：`Store.kt` 里 `currency` 的默认值 `"¥"`。

**改图标**：三层结构，在 `res/drawable/` 里分别改
`ic_launcher_foreground.xml`（前景，内容须留在中心 66dp 安全区内）、
`ic_launcher_background.xml`（背景，可换渐变色）、
`ic_launcher_monochrome.xml`（Android 13+ 主题图标，纯描边，系统会统一着色）。
改完可以用 `preview/` 里的方式检查：

```bash
rsvg-convert -w 432 -h 432 preview/icon_safezone.svg -o preview/icon_safezone.png
```

安全区参考图里青色虚线是 66dp 安全区（r=33），红色是启动器最大裁切（r=36）。

**改包名**：`AndroidManifest.xml` 的 `package`、源码的 `package com.kiokunominamo.ledger`、`build.sh` 里检查的 `classes/com/kiokunominamo/ledger/` 路径，三处要一起改。

## 版本控制

**远端**：两个裸仓库 + 一个设备侧工作副本。

| 名称 | 地址 | 角色 |
| --- | --- | --- |
| `origin` | `git@8.133.191.135:/home/git/repositories/minamo-ledger.git` | VPS，主远端 |
| `backup` | `../remotes/minamo-ledger.git` | 本机裸仓库，离线备份（仅设备侧） |
| `termux` | `ssh://u0_a484@192.168.1.1:8022/data/data/com.termux/files/home/workspace/minamo-ledger` | 设备侧仓库，仅 Windows 工作区有，用来把改动同步给设备 |

```bash
git push              # 推 VPS（origin）
git push --tags       # 推版本标签
git push backup       # 再推一份本机备份（设备上执行）
git push termux main  # Windows 上把改动同步到设备仓库
```

**两个工作副本的分工**：Windows 工作区（本仓库）负责改代码、构建、装机验证；
设备上的 `~/workspace/minamo-ledger` 是同一仓库的另一份 working copy，用于在手机上构建、
装机和抓日志。设备侧开了 `receive.denyCurrentBranch=updateInstead`，
所以从 Windows `git push termux` 会直接更新设备的工作树，不用手动 checkout。

服务器侧仓库由 `git` 用户持有（`/home/git/repositories/minamo-ledger.git`，属主 `git:git`），
本机 `admin` 对该目录没有权限，所以推送只能走 `git@` 账号。

**密钥坑**：默认密钥 `id_ed25519` 没登记在服务器上，实际可用的两台机器不一样——

| 机器 | 可用密钥 | 备注 |
| --- | --- | --- |
| 设备（Termux） | `~/.ssh/id_ed25519_rikka_hub` | 连设备用 `id_ed25519_agent` |
| Windows 工作区 | `~/.ssh/id_ed25519_deepseek_harness` | 连设备用 `id_ed25519_agent` |

git 只认 `core.sshCommand`——**不支持**
`remote.<name>.sshCommand`（设了会被静默忽略，然后推送时莫名其妙地 Permission denied），
所以两边仓库各自配了（仓库级配置，**不会随 clone 带走**）：

```bash
# 设备上
git config core.sshCommand "ssh -i ~/.ssh/id_ed25519_rikka_hub -o IdentitiesOnly=yes"
# Windows 上
git config core.sshCommand 'ssh -i "C:/Users/Meng/.ssh/id_ed25519_deepseek_harness" -o IdentitiesOnly=yes'
```

需要临时换密钥时用 `-c` 覆盖（`core.sshCommand` 的优先级高于 `GIT_SSH_COMMAND`）：

```bash
git -c core.sshCommand='ssh -i "C:/Users/Meng/.ssh/id_ed25519_agent"' push termux main
```

**提交信息**用中文 + 前缀，一条提交做一件事：

| 前缀 | 用途 | 示例 |
| --- | --- | --- |
| `feat:` | 新功能 | `feat: 记账页分类支持横滑` |
| `fix:` | 修 bug | `fix: 日历格子宽度塌成 0` |
| `ui:` | 纯界面/样式调整 | `ui: 弹窗改用 surfaceHigh 容器` |
| `docs:` | 文档 | `docs: 补充构建链说明` |
| `chore:` | 构建、版本号、依赖 | `chore: 版本号 1.1 (2)` |

**发版流程**（和 `CHANGELOG.md` 对齐）：

```bash
# 1. 改 Manifest 的 versionCode / versionName
# 2. CHANGELOG.md 和 Changelog.kt 各加一条
./build.sh                                   # 3. 出包并装机自测（Windows 上换成 .\build.ps1）
git commit -am "chore: 版本号 1.2 (3)"        # 4. 提交
git tag -a v1.2 -m "1.2：<一句话小结>"         # 5. 打标签（与 versionName 一致）
git push && git push --tags                  # 6. 推送
git push termux main --tags                  # 7. Windows 上再同步给设备仓库
```

标签名与 `versionName` 保持一致（`v1.1` ↔ `1.1`），这样 `git tag` 列表就是发版历史。

## 已知限制

- 用的是 `~/.android/debug.keystore` 签名，**只能自己装**；要分发需自建 keystore 并妥善保管
- 科目表可在 App 内增删改名、自定义排序与隐藏，但图标仍是内置的（分类图标按 `legacyKey`，自建 / 改名后的沿用默认图标）
- 对话框与日历是手写组件，行为正确但没有 Material Components 那套完整无障碍语义
- 手机横屏（高度 <480dp）顶栏收成 64dp；记账页的内置键盘会占满内容区，输完金额按 `=` 收起才看得到表单
  （平板高度够，不受影响）
- `Changelog.kt` 与 `CHANGELOG.md` 是两份独立文案，发版时需要手动同步
- WebDAV 密码明文存 `SharedPreferences`（仅本机私有目录）；同步仅支持整包，无增量协议
- 同步冲突是「时间新者胜」，没有逐字段合并或冲突提示界面
- container transform 是自绘实现（路径裁切），已无非等比失真；但仍不等同 Compose 的完整实现：
  没有跨 Activity 共享元素、没有 elevation 动画；过渡期间的点击会被忽略（未实现可反向打断）
- 无动态取色的旧系统（Android 11-）只能用种子近似色阶，颜色不会跟随壁纸
- 桌面小组件走系统 `AppWidgetProvider`：周期刷新最短 30 分钟（跨月最多可能晚约 30 分钟；打开 / 退出 App 会立即刷新）。
  RemoteViews 只能用系统控件，因此小组件字体用系统 `sans-serif`，不从 `Type.kt` / `Components.kt` 取；布局尺寸在 `res/values/widget_dimens.xml`
- M3 Expressive 先落在 Reports 与 设置 → 关于：没有 Google Sans Flex / Roboto Flex，也没有 MaterialShapes 多边形与真正的 shape morph（用逐角圆角 + 状态层 + 轻量 overshoot 近似）；首页 / 统计 / 编辑页仍以 M3 基础版式为主。调研见 [docs/M3E_NOTES.md](docs/M3E_NOTES.md)

## Roadmap

- [x] 周期记账 / 固定支出模板（3.1，仅「每月同一日」）
- [x] 多账本（3.2：一本账一个库文件，可切换/新建/重命名/删除）
- [x] 标签管理（3.4：新增 / 重命名 / 删除，带用量）
- [x] 凭证流水页（3.3：转账/期初/周期补记的凭证也能在列表里看到）
- [x] 真机冒烟脚本（`tools/verify_smoke.ps1`，11 项端到端检查）
- [x] 记账页自绘数字键盘（3.4：算式输入、四则运算与括号）
- [x] CSV 按凭证导出 / 回导（带 `entryId`，两腿 1 行、多腿 N−1 行）
- [x] 按标签筛选（3.3：凭证级标签，记账时可打、首页可筛）
- [x] 桌面小组件（3.54：本月支出 + 预算进度）
- [x] 分类自定义排序与隐藏（3.55：上移 / 下移、隐藏 / 显示、编辑保留隐藏科目、同步 `sortOrder`）

## License

尚未添加开源协议。如需公开，建议补一个 [MIT](https://choosealicense.com/licenses/mit/)。
