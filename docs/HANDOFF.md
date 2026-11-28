# 交接（复式记账重构 · 3.1 已发）

> 这份文档是给「下一个接手的人（或 AI 会话）」的：当前状态、已定决策、下一步、
> 以及这个仓库特有的坑。读完 `README.md` 与 `docs/COPY_STYLE.md` 再动手。

## 当前状态

- 版本 `3.4 / versionCode 18`，已打 tag `v3.4`；HEAD 见 `git log`
- 数据层是**严格复式**：SQLite（`coinbook.db`）schema 8，`accounts / entries / postings /
  projects / merchants / tags / entry_tags / budgets / recurring_rules` + `meta`
- v1 → v2 迁移已跑过：683 条旧记录 → 683 条两腿凭证，**逐月金额 diff 全为 0**
  （校验工具：`tools/verify_migration.py`）
- **转账已完成并真机验证**：入口在「账户与科目」页（点账户 → `转账到…` → 点另一个
  资产/负债账户 → 输金额），验证脚本 `tools/verify_transfer.ps1`
  - 资产→资产（银行卡→支付宝 500）、资产→负债（银行卡→信用卡 500，还款）各一轮
  - 两轮断言全绿：**净资产 −35,286.77 不变、凭证 +1**
- **期初余额向导已完成**：账户菜单 → `期初余额` → 输目标余额，差额进权益科目
  「期初余额」；目标值语义幂等（同一个数再存一次只提示「余额未变」）
- **报表页已完成**（底部导航第 3 项）：净资产 / 试算平衡 / 会计等式 / 账户余额 /
  回收站
  - 设备实测：借贷各 ¥58,002.65、差额 0、等式成立、净资产 −35,286.77
  - 只读页，同时是「账本体检」：两条不变式任一不成立就说明库里的数据坏了
- **维度已接 UI 并有管理入口与切片**（schema 已是 v3）：编辑器在「账户」下面有
  「项目 / 商户」两行（无 / 已有 / 新增），维度挂在**科目那条腿**上；「账户与科目」页
  底部新增「维度」分节，项目与商户都能新增 / 重命名 / 归档 / 恢复（归档后不出现在
  选择器里，但历史分录仍指向它）；记录列表第二行显示「维度 · 备注」，首页月份下面
  有维度筛选 chip，选中后本月支出/收入/结余与列表一起过滤（统计页暂不过滤）。
  同步整包已带 projects/merchants，导入接受 v2 旧包（维度为空属预期）
- **回收站已完成**：删除是红字冲销，原件还在库里 → 报表页底部「回收站」列出可恢复的
  记录，点一条即物理删掉红字、原件回到列表（这次真机自动化误删过一条真实记录，
  就是靠它撤回的）
- **预算按科目已完成**（schema 已是 v4）：`budgets` 表按 (科目, 月) 唯一；设置页
  「月度预算」先选科目再填当月额度（0 清除），首页 hero 的进度条按「已设科目的额度
  合计 / 这些科目的已花」算，另有一张「月度预算」卡按科目列进度；一个科目预算都没设
  时回落到旧的单一总额（老用户的数字不丢）。同步快照已带 budgets
- **周期/分期已完成**（schema 已是 v5，v1 只做「每月同一日」）：`recurring_rules`
  存科目/账户/金额/每月几号/期数/已记次数/下次到期日/启停；设置页「周期记账」可看
  列表、新增（名称选填）、暂停/恢复、删除（只删规则，已补记的凭证是账、保留）。
  补记在**启动时结算一次**，凭证日期取**到期日**，所以晚开几天也不会记错月份
- **多账本已完成**（3.2 已发）：一本账 = 一个 SQLite 文件，注册表在
  `files/books.json`；设置页「账本」可切换 / 新建 / 重命名 / 删除，切换后 `recreate`。
  现存 `coinbook.db` 自动成为「默认账本」，新账本是同结构的新文件；同步快照带 `book`
  id，导入时拒绝把别的账合并进来
- **CSV 按凭证导出/回导已完成**（3.4 已发）：`Vouchers`（纯逻辑）把一条凭证拆成 N−1 行，
  在 Sprouts 19 列后追加 `Entry ID`；回导按 Entry ID 分组重建成凭证、已存在则整条替换
  （幂等）。转账与期初各出 1 行 `type=Transfer`。SAF 选择器无法自动化，所以只做了单测
  （53 条）与装机验证
- **同步包已带周期规则**（3.4 已发）：`bundleJson` 的 `recurring` 数组含 `updatedAt`，
  导入按新者胜；自检新增「周期规则的科目/账户必须存在」。标签表**还没进**：
  `posting_tags` 的键是 DB 自增 posting id，跨设备不稳定，等标签 UI 时把键改成
  `(entry_id, account_id)`
- 设备账面上有 4 条转账验证凭证 + 2 条期初余额验证凭证（都两两对冲、净额 0，
  且不投影成记录）+ 4 条测试凭证与其红字（在回收站里）→ 条目 711、visible 689（多出的都是验证时建了又删的凭证与红字，全在回收站），
  **迁移基线仍是 683**；两个测试维度 `renox` / `testmerchant` 已归档（不进选择器）
- **周期支持每周/每年 + 可编辑**（3.4 已发）：表单有「频率」行，按频率切换
  「几月 / 几号 / 星期几」；行菜单有「编辑」，排期没变时保留原 `nextDate`
- **凭证流水页已完成**（3.4 已发）：报表页「凭证流水 → 全部凭证」进 `VouchersPage`（第 7 页），
  按日期倒序列全部可见凭证；转账/期初的路线用账户类型符号位判断方向（期初两腿同为正）
- **统计页已跟随筛选**（3.4 已发）：`monthRecords(month, dimFilter)`，维度/标签筛选后统计同步变化
- **凭证级标签已完成**（未发版，schema 已是 7）：`entry_tags(entry_id, tag_id)` 替代
  按自增 posting id 的 `posting_tags`（旧表保留但不再写入）；记账页维度卡有「标签」行
  （多选 + 新建），首页记录行显示 `#标签`，维度筛选里多出「标签 · 名字」且只列用过的；
  同步包带 `tags` 与 `entryTags`（数组对）
- **预算可沿用上月**（3.4 已发）：预算对话框末尾「沿用上月预算…」，只补本月还没设的科目，已有设置不覆盖
- **真机冒烟脚本已就位**（3.4 已发）：`pwsh tools/verify_smoke.ps1` 跑 11 项端到端检查
  （自检 / 多账本建删 / 按科目预算设与清 / 周期规则建删 / 凭证流水页），每项自带清理，
  跑完账本数字与检查前一致；`-SkipBooks` 可跳过切账本那项
- **build.sh 与 build.ps1 的 d8 入参已统一**为「先打 classes.jar 再喂 d8」
- **记账页内置数字键盘 + 四则运算 + 括号**（3.4 已发）：金额是「显示 + 键盘」，不再弹系统输入法。
  键盘 4×5：`C × ÷ ⌫` / `7 8 9 −` / `4 5 6 +` / `1 2 3 [=]` / `( ) 0 . [=]`（等号跨两行），
  顶栏是「货币符号 + 算式」（符号可点，留作多币种入口）。输入的是表达式（`2*(3+4)`），
  保存时 `Calc.eval` 求值一次、落库的是结果；实时显示「= ¥14.00」，按 = 折成结果。
  备注仍用系统输入法，聚焦时键盘让位，点键盘顶栏要回键盘- **标签管理已完成**（3.4 已发）：账户与科目页「标签」区可新增 / 重命名 / 删除，
  列表带用量（`N 张凭证`）；删除会连同 `entry_tags` 一起清掉并在确认框里写明影响面
- **CSV 带维度与标签**（3.4 已发）：导出填 `Project` / `Merchant` / `Tags` 三列
  （Tags 用 `;` 分隔）；导入按名字映射回项目/商户 id（落科目腿）并把标签找/建后挂上，
  没有标签的行不会清空已有标签- **折扣与退款**（schema 已是 8，未发版）：金额栏左边显示实付、后面跟小字「Orig price: 原价」
  （原价 = 实付 + 折扣），实付左对齐；折扣只记录、不参与分录。退款是**独立凭证**
  （`entries.refund_of` 指回原凭证，分录是原凭证的镜像），编辑已有记录时才有「退款」行- **AFWall+（或同类防火墙）会拦住侧载 App 的局域网访问**：`iptables -L -n -v` 里
  `afwall` 链按 uid 放行，被拦的 App 在放行规则上命中计数是 `0 0`，包直接落到
  `afwall-vpn-reject` 之类的 REJECT 链 —— 现象是「Termux curl 能通、App 连不上」。
  排查顺序：先看 `iptables -S | grep uid-owner <appuid>` 与各链计数，再去怀疑 VPN 或代码
- **`davUrl` 是「bundle 文件」的完整 URL，不是目录**：同步就是把整个 JSON PUT 到这个地址，
  填 `…/dav/` 会得到 `PUT /dav/ → 409`。设置页的地址对话框里已经有这句提示- 纯逻辑断言 88 条全绿：`pwsh tools/test_ledger.ps1`（含凭证 CSV 往返与维度/标签、金额四则运算与括号）
- 真机自检 12 项全绿（schema=8）；端到端另有 `tools/verify_smoke.ps1` 11 项：长按设置页版本号 → `adb logcat -s CoinbookSelfTest`
  （含维度与周期规则的引用检查，日志里打 book / schema / 维度 / 规则计数）

## 已定决策（改动前先看，别推翻）

| 项 | 决定 |
| --- | --- |
| 记账法 | 严格复式：凭证 ≥2 腿，`Σ sign(type)·amount = 0` |
| 符号 | 各账户按**自身正常方向为正**（资产/费用借正，负债/权益/收入贷正） |
| 存储 | SQLite；同步仍走 WebDAV **整包 JSON 快照**，合并单位 = 凭证 |
| 金额 | 整数**分**（`amount_minor`），展示层再格式化 |
| 币种 | 单币种（预留 currency/rate 字段） |
| 删除 | **红字冲销**，不物理删除；列表里原件+红字折叠成一条 |
| 已冲销可编辑 | 允许（连带重算红字）—— 尚未实现 |
| 科目 vs 账户 | 数据层同一张 `accounts` 表（5 类 type），**UI 分两组**呈现 |
| 转账 | 借 to / 贷 from，两条腿按**各自账户的正常方向**带符号：资产→资产 +/−，资产→负债（还款）两边都减，负债→资产（借入）两边都增；净资产恒不变 |
| 转账交互 | 两步点击（先「转账到…」，再点目标账户）；转出账户存在 `MainActivity` 上，因为页面每次重建都换实例 |
| 期初余额 | 输入**目标值**（不是增量），delta 进权益「期初余额」；幂等，重复同一值不产生凭证 |
| 报表 | 只读；试算平衡（借方合计 = 贷方合计）与会计等式（资产 − 负债 = 权益 + 收支结余）都是硬断言，不平就显示红色而不是四舍五入 |
| 维度 | `projects` / `merchants` 独立两张表（v3），分录上用 `projectId / merchantId` 指过去，挂在**科目那条腿**上；不参与平衡，删维度只归档（归档不进选择器，历史分录仍指向它） |
| 回收站 | 恢复 = 物理删掉那条红字凭证（原件从未被删过，所以在库里就能撤回来） |
| 预算 | 按 (科目, 月) 存 `amount_minor`，0 = 不设；进度只拿**已设预算的科目**比，别用全月支出；一个都没设时回落到旧的单一总额 |
| 周期/分期 | 同一张 `recurring_rules`，`totalCount` 区分（0 = 永久）；只做「每月同一日」+ 启动补记，凭证日期用到期日；删规则不删已补记的凭证 |
| CSV | 按凭证导出：两腿 1 行、多腿 N−1 行 + `entryId`；回导按 entryId 合并；带项目/商户/标签（Tags 用 `;` 分隔） |

## 下一步（按优先级）

1. 可选：**转账入口搬进编辑器**（分段控件加第三段）。耦合约五处，改动面大
2. 下一个功能方向：桌面小组件（本月支出 + 预算进度）／分类自定义排序／报表按维度看
   （3.3 已发，之后每个功能独立发小版本即可）

## 这个仓库的坑（都踩过）

- **构建**：Windows 侧 `.\build.ps1`，装机 `.\deploy.ps1`；设备侧 `./build.sh`。
  工具链在 `C:\ProgramData\coinbook-toolchain`（Kotlin 2.4.21 + android-37.0 + build-tools 36）
- **`build.ps1` 只能写英文注释**：它没有 BOM，PowerShell 5.1 按 ANSI 解码，中文注释会
  变成乱码并把**下一行吞掉**（症状极其误导：`Join-Path` 返回空、`Test-Path` 报 Path 为空）。
  要么全英文注释，要么把文件重存成 UTF-8 with BOM
- **d8 的输入是 jar（两边都是）**：类数一多，Windows 8191 字符的命令行上限会被顶掉（
  `The command line is too long`），所以 `build.ps1` 与 `build.sh` 都是先把 `classes`
  打成 `classes.jar` 再交给 d8。加输入文件时别再退回逐个 `.class`
- **设备侧 `build.sh` 曾经跑不通，根因是 aapt2 compile 只挑 `*.xml`**：`res/font/*.ttf`
  从没进资源表 → `R.java` 没有 `R.font` → kotlinc 报 `unresolved reference 'font'`。
  已改成 `aapt2 compile --dir <res> -o res.zip`（与 `build.ps1` 一致），链接直接把 zip
  交给 `aapt2 link`。手机出包用的是 Termux 自带的 `aapt2`/`d8`，SDK 里的 `aapt2` 是
  x86_64 二进制、手机上跑不了（`exec format error`），别去调它
- **执行策略**：这台 Windows 的 `CurrentUser` 是 `RemoteSigned`，仓库里的 `.ps1`
  仍会被拒（「未对文件进行数字签名」）。每个新会话先
  `Set-ExecutionPolicy -Scope Process Bypass -Force`，或
  `powershell -ExecutionPolicy Bypass -File .\build.ps1`
- **网络**：GitHub release CDN 与 PyPI 直连不通；用 SSH 动态转发
  （`ssh -D 17890 u0_a484@192.168.1.1`）后 `curl --proxy socks5h://127.0.0.1:17890`
- **拉 Material Symbols 图标**：Windows 侧访问 `raw.githubusercontent.com` 不通，
  用手机代取：`ssh u0_a484@192.168.1.1 'curl -s <url>'`，URL 模板见
  `tools/fetch_material_icons.py` 的 `BASE`
- **PowerShell 5.1**：外部命令写 stderr 会被当异常 → 用 `Start-Process` + 文件重定向
- **带中文的 .ps1 存成 UTF-8 with BOM**：5.1 对无 BOM 的文件按 ANSI 解码，中文账户名
  变乱码，所有文本匹配同时失效（`tools/verify_transfer.ps1` 就是 BOM 的）
- **远程脚本走 `ssh host 'bash -s'`**：PS 5.1 管道会补 `\r`，脚本末尾要留空行；
  `adb shell` 会吞掉后续 stdin，每条都要加 `< /dev/null`
- **远程命令里别放双引号**：PS 传参时会把它们剥掉，远端 zsh 于是把 `|` 当管道。
  `uiautomator` 的筛选一律拉回 Windows 再做（见 `verify_transfer.ps1` 的 `Dump` / `Get-Nodes`）
- **中文不要塞进 PowerShell 的字符串替换**：引号会把解析器打断，改用 `edit` 工具
- **`Get-Content` 读仓库里的 .md/.kt 会变乱码**：文件是 UTF-8 无 BOM，5.1 按 ANSI 读；
  用 `read` 工具或 `-Encoding UTF8`
- **UI 脚本必须冷启动**：`am force-stop` + `am start` 后再跑，别假设上一个脚本的界面状态
- **手机屏幕会锁**：锁屏时 `uiautomator` 抓到的是锁屏，断言会莫名全红。跑之前
  `input keyevent 224`（唤醒）+ `wm dismiss-keyguard`，整轮前 `svc power stayon true`
- **手机走 Wi-Fi，SSH 会偶发 connect timeout（exit 255）**：验证脚本对 255 重试两次
- **页面每次重建都换实例**：`showPage` 每次都 `new` 一个页面对象，跨两步交互的状态
  （如转账的转出账户）必须挂在 `MainActivity` 上，否则「点完第一步就没了」
- **`adb shell input text` 只用 ASCII，且中文输入法会吞掉它**：拼音会停在候选区
  （截图里能看到候选条），必须紧跟 `input keyevent 66`（回车）提交；要输成段英文
  可以用 `ime set com.google.android.inputmethod.latin/...` 切到 Gboard 再切回
  `com.baidu.input_oppo/.ImeService`。中文文字无法用 adb 输入，真机脚本里一律用 ASCII
- **`input text` 里字母后面跟数字会被拼音候选吃掉**：`m1` 出来是 `没1`（`1` 选了候选）。
  纯字母 + 回车才稳定；数字开头直接提交，不受影响
- **删记录别按坐标猜**：先 dump 出目标行的 `bounds`，再核对同一行的金额文字，然后长按
  （`input swipe x y x y 900`）。曾经因为列表多了一行就错删了一条真实记录
- **多账本之后，WebDAV 端点要按账本分开**：快照里带了 `book` id，导入时会拒绝别的账的包
  （不会串账），但同一个端点仍然会被两本账轮流覆盖/合并，建议每本账填不同的 endpoint
- **迁移标记必须全局**：放在库的 `meta` 里时，新建账本会把 `records.json` 再导一遍
  （真机上重出 683 条）。现在标记在 SharedPreferences，且兼容读取旧库 meta
- **SAF 的「保存到」选择器驱动不了**：这个 ROM 上 `ACTION_CREATE_DOCUMENT` 只渲染一行
  存储位置、没有任何可点的文字节点，`uiautomator` 抓不到保存按钮 → 导出/导入 CSV 的
  端到端验证只能人工点一次；格式正确性靠 `tools/test_ledger.ps1` 的往返断言
- **手机连本机 WebDAV 会被防火墙挡住**（`New-NetFirewallRule` 需要管理员），
  变通办法是把 `tools/davserver.py` 推到 Termux 里跑（`DAV_HOST=0.0.0.0` 已经支持），
  再用 `http://127.0.0.1:8765/dav/book.json` 作为端点
- **adb 输入 URL 会被拼音输入法改写**：`input text http://…` 里的冒号、斜杠会被当成
  候选键，落到输入框里变成全角符号与汉字（`HTTP：／／…`）。要么先切到纯拉丁输入法，
  要么别在真机上输 URL
- **一个对话框里塞多个输入框时，adb 点第一个框拿不到焦点**：焦点会停在别的框上，
  `input text` 于是输到错的字段。真机验证时把「名称」做成选填（默认用科目名）绕开了；
  做 UI 时尽量给每个输入框一个合理默认值，别让用户（或脚本）非填不可
- **坐标别靠截图目测**：用 `uiautomator dump` 取 `bounds` 再点，最好直接按文本找节点
- **文案**：所有用户可见文本按 `docs/COPY_STYLE.md`（去人称、术语化、中英句数对应）

## 验收基线（别让这些数字变差）

```
tools/test_ledger.ps1        45 passed, 0 failed
tools/verify_migration.py    683 条，逐月 diff = 0，unbalanced none
tools/verify_transfer.ps1    12 checks（单轮）/ 24 checks（+ 反向还原）
SelfTest（真机）              11 项 PASS，visible = 总条数 − 红字对数
报表页（真机）                借贷各 58,002.65 · 差额 0 · 等式成立 · 净资产 −35,286.77
```
## UI 铁律（3.8 起）

新增/修改 UI **必须严格按 M3 规范**，完整条款见 `README.md` 的「UI 规范（强制）」。三条最容易犯的：

1. 尺寸/间距只用 `Tokens.kt` 的 `Space.*` / `Size.*`；字号只用 `TypeRole.*`；圆角只用 `Shape.*`
2. 组件只用 `Components.kt` 的工厂（chip / button / card / listItem / sectionHeader / segmentedButton / pressScale），不要在页面里手拼形状与内边距
3. 动效只用 `MotionSpec.*` 三类语义入口；状态层只用 `StateLayer.*`，可点元素必须有 ripple，FAB/图标按钮额外 `pressScale()`

提交前跑 README 「提交前自检」里的四条 grep，没有例外说明就不许提交。
