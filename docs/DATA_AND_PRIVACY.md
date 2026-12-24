# 数据模型、同步与隐私

本文描述当前 `main`（schema 18，尚未发版）的数据与网络边界。最新已打 tag 的
v3.95 发布包仍是 schema 17；schema 18 不兼容旧同步端和旧 JSON 备份。

## 1. 本地数据

- 每个账本一个 SQLite 库：`files/books/…`，账本注册表为 `files/books.json`。
- 当前 schema **18** 的表：
  `meta / accounts / entries / postings / projects / merchants / tags / entry_tags /
  posting_tags / budgets / recurring_rules / rates / rate_history / import_refs /
  import_batches`（其中 `posting_tags` 是旧版遗留表；Kioku 包导出的是 13 张业务表）。
- account / entry / posting / project / merchant / tag / budget / recurring_rule /
  rate_history 有稳定 32 位 hex UID（旧行自动回填，INSERT 触发器补空值），用于
  Kioku 无损包按 UID 合并和导入去重。
- 旧版 `records.json` 在首次启动时迁移为凭证，保留 `records.v1.json` 快照。
- 设置（语言、预算、WebDAV、外观等）保存在本机
  `SharedPreferences("kioku-ledger")`。外观偏好是设备级设置，不进入账本、同步
  JSON 或 Kioku 包。WebDAV 密码明文保存在本机私有目录，未加密；请使用应用专用密码。

## 2. 复式记账不变量

- 每张凭证都满足 `Σ balanceSign(type) · amountMinor = 0`；`Ledger.kt` 是校验、
  聚合与报表的唯一入口，纯 JVM 可测。
- 删除 = 红字冲销：原凭证保留并隐藏，可在回收站恢复。WebDAV 用 90 天墓碑避免
  旧设备把已删除凭证复活。
- 多币种：凭证记录记账时的本位币、原币金额和汇率快照（`postings.orig_minor /
  orig_currency / rate_micro`、`entries.base_currency`）；改汇率不重写历史。
- 每个账户的 `type` 和 `balanceSign` 固定。除 `credit` 组外，账户分组只影响展示
  与筛选，不改变余额；`credit` 组具有信用方向的会计语义（见上）。

### 信用卡（schema 18）

`groupKey=credit` 是**支付工具分组**，不是静态资产/负债性质。该组叶子账户统一
以信用方向记账（落库 `type=LIABILITY`，正数欠款、负数溢缴）；报表按
`Account.statementType(balance)` 逐账户派生当前性质：欠款进负债，溢缴款进资产。
单腿消费、退款、收入、手续费、周期、导入和旧 CSV 导出顺序均按账户方向处理。

schema 17→18 迁移只处理 `group_key=credit` 且旧 `type=ASSET` 的叶子账户：逐腿
取反 `amount_minor` / `orig_minor`，改为 `LIABILITY`，并更新所属 entry 的
`updated_at`。已是 `LIABILITY` 的信用账户历史保持不动。未归入 Credit card 组
但名字像信用卡的普通账户不会被自动迁移；零余额信用卡仍按负债方向列报（金额 0）。

## 3. Kioku 无损 CSV 包

`Settings → Export CSV → Kioku CSV bundle (.zip)` 生成：

- `manifest.csv`：格式、版本、schema=18、app_version、导出时间、本位币；
- `files.csv`：每张表的行数与 SHA-256；
- 13 张 UTF-8 RFC4180 CSV：accounts / entries / postings / tags / entry_tags /
  posting_tags / projects / merchants / budgets / recurring_rules / rates /
  rate_history / settings。

包含归档 / 隐藏账户、隐藏与冲销凭证、标签、退款 / 冲销 / 手续费关联、预算、
周期规则、汇率历史与旧预算；**不含** WebDAV 凭据、语言、主题、多账本等设备偏好。

回导前校验格式版本、行数 / SHA-256、UID、外键和按账户类型的复式平衡。合并规则：

- 同 UID 且内容相同 → SAME；
- 包侧 `updatedAt` 更新 → 预览可 UPDATE，本地更新 → KEEP_LOCAL；
- 包内新凭证 → ADD，可逐笔排除；
- 空账本会清空种子数据后整包恢复；本位币不一致直接拦截。

整张凭证合并，预览只能排除整笔；多腿 / 复杂凭证导入后再编辑。旧 schema / 旧
同步端不兼容。旧 JSON 备份 / 恢复（`bundleJson` / `importBundle`）不携带 schema 17
UID，schema `<18` 的快照在 v18 直接拒绝。

## 4. Sprouts / 支付宝 / 微信导入

统一导入页支持：

- **Sprouts CSV**：UTF-16LE + Tab；折扣行折入同日同商户原支出；正数 Expense 按
  退款配对；旧账本按稳定指纹识别为已导入；外币转账保留原币 / 汇率。
- **支付宝 CSV**：GB18030；支出 / 收入纳入；交易关闭 / 等待付款 / 不计收支等按
  规则跳过；退款按订单号 / 已有引用配对；组合支付提示主账户。
- **微信 XLSX**：无加密样本格式；支持内联 / 共享字符串与 Excel 日期序号；提现 /
  充值默认作为内部转账候选、不自动纳入；不解析加密 XLSX 或旧 `.xls`。
- **预览**：分页、跨页勾选、按状态筛选、逐笔编辑日期 / 时间 / 类型 / 金额 / 账户 /
  分类 / 商户 / 项目 / 标签 / 备注 / 纳入状态；批量维度与账户映射；撤销 / 重置。
  写入前自动生成 JSON 备份；提交在单事务中逐行校验，重复指纹不会重复落账。

## 5. WebDAV

`Settings → WebDAV sync` 填单文件 URL 或目录 URL（自动补 `kioku-ledger.json`）、
账号和密码。整包 JSON 单文件同步，非增量；App 不强制 TLS，公开网络请自行使用
HTTPS 端点（本地联调可用 `python tools/davserver.py 8765`）。

- GET 的 404 / 409 视为远端文件不存在（部分 WebDAV 在父目录缺失时 GET 返回 409）；
- PUT 404 / 409 会逐级 `MKCOL` 建父目录再重试；
- 远端 schema 不兼容、解析失败或账本标识不匹配时中止同步，不覆盖远端；
- 合并按 `updatedAt` 取新（同时间墓碑优先），冲突弹提示；只保留较新版本，没有
  字段级合并或覆盖副本，冲突前建议先导出；
- 删除使用 90 天墓碑；
- 地址栏使用 URI 输入类型并关闭联想 / 个性化学习 / 自动填充；密码字段保持
  `PasswordTransformationMethod` 掩码。

## 6. 隐私与安全边界

- 默认离线；Manifest 只申请 `INTERNET`，没有统计、广告或追踪 SDK。
- 只有用户主动配置并触发 WebDAV 同步，或在汇率页主动拉取汇率
  （`https://api.frankfurter.app`）时才联网。
- 不申请存储权限；导入 / 导出文件通过系统文件选择器访问。
- 本地备份、导入前备份均保存在 App 私有目录；分享日志或截图前请删除敏感信息，
  不要把 WebDAV 密码写进日志 / issue / README。
- 同步不是端到端加密。设备丢失且锁屏不可信时，明文 WebDAV 密码和账本数据仍可能
  被读取；请保护设备锁并定期导出。

## 7. 当前成文的限制

- 无 AndroidX / Compose / Gradle；手写 View、dialog、sheet、picker 和弹簧，完整
  TalkBack 审计尚未完成。
- 账户分组固定、不参与记账；自定义科目无独立图标选择器；子分类只支持一层。
- 搜索关键字只搜备注（主 / 折扣 / 退款；不做备注拼音 / 模糊 / 正则）；结果最多
  80 条；下钻列表最多 400 条。名称维度搜索用离线拼音 / 罗马字读音表，详见
  [READING_TABLES.md](READING_TABLES.md)。
- `Not in budget` 只在支出凭证显示；旧 Sprouts CSV 不携带该字段；Kioku 包会携带。
- Stats 下钻只列支出凭证；Chord / Sankey 只统计纯支出凭证；自定义范围不保存预设。
- 周期记账的按工作日使用内置中国法定节假日 / 调休表，其它地区按普通工作日。
- 多腿凭证的项目 / 商户 / 标签是整张凭证级，不支持逐腿维度或标签。
- 外观偏好不随同步 / 备份迁移，也没有 per-book 主题；API<31 无 Dynamic Color。
- 桌面小组件使用系统 sans-serif 字体；内文跟随 App 语言（`L.lang`），launcher
  资源随系统语言；主题 / 色彩模式在刷新时读取。
