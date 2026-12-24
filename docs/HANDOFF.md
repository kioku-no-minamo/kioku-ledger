# Kioku Ledger 工程交接（main · schema 18 · 五语界面）

> 更新：2026-12-24。当前 `main` 在最新发布 tag **v3.95**（versionCode 109、schema 17）
> 之后继续开发，尚未重新发版 / 打 tag。旧版细节与逐版本验证记录已移到
> [archive/HANDOFF-v3.95.md](archive/HANDOFF-v3.95.md)（其中路径与数字只代表当时）。
>
> 当前 `main` 的主要未发布改动：schema **18** 信用卡模型、WebDAV 首次同步修复、
> Android 预测式返回、完整 App **西班牙语**、实验性离线 **AI 账单导入**、五语 README、
> 文档与许可元数据整理。

## 0. 30 秒确认

- 包名 `com.kiokunominamo.ledger`，`minSdk 26` / `targetSdk 36`，单 Activity + 手写 View。
- 最新 tag：`v3.95`（versionCode 109，schema 17）。工作树仍是 versionName `3.95` /
  versionCode 109，但数据库 schema 是 18，`main` 上的构建不可降级到 3.95 发布包。
- 设计内核：[kioku-design](https://github.com/kioku-no-minamo/kioku-design) v0.1.1，
  git submodule 在 `shared/`；Android 侧无 Gradle / AndroidX / Compose。
- 三个远端：`github` / `aliyun` / `termux`；发布时三端 `main` 必须同一提交。
- 当前验证基线（2026-12-24，本工作树）：
  - `tools/test_ledger.ps1`：**555 passed / 0 failed**
  - `tools/table_parser_test.ps1`：**98 passed**
  - `shared/tools/test_design.ps1`：**29 passed**
  - `tools/check_i18n.py`：五表各 **682** key，代码使用 606，0 缺口 / 0 占位符差异
  - `tools/check_m3e.py`：0 hard failures / 0 warnings
  - `tools/check_fonts.py`：五语主表 + fallback + Mincho 全部通过
  - `build.ps1`：**86 源文件 / 375 类**，`KiokuLedger-3.95.apk` 约 11.6 MiB

## 1. 架构速览

- **入口**：`MainActivity.kt` 只做壳：AppBar、导航、FAB、页面切换、输入法 insets、
  返回分发与面板挂载。业务页面各为独立 Kotlin 类（`HomeView`、`StatsView`、
  `ReportsPage`、`SettingsView`、`EditorView`、二级页等）。
- **状态**：草稿字段、页面 id、筛选、编辑器返回页、split 标记等都在 `MainActivity`；
  页面类每次构建读取并写回这些字段，不引入 ViewModel / 数据绑定。
- **数据**：`Store` 门面 → `Db`（SQLite）；`Ledger` 是纯逻辑记账校验 / 汇总入口；
  `KiokuImport` / ImportDraft / ImportTable 管导入；`Sync` / `WebDav` 管同步。
- **设计**：`shared/src/com/kiokunominamo/design/` 是共享纯 Kotlin 内核；
  `Palette.kt` / `Motion.kt` 是 Android 薄适配。规范见 `shared/docs/`。
- **详细模块地图**：见 [archive/HANDOFF-v3.95.md](archive/HANDOFF-v3.95.md) §8，
  路径（如 `licenses/`）已变更，账务 / 动效 / 导入的工程说明仍有参考价值。

## 2. 账务与数据不变量

详见 [DATA_AND_PRIVACY.md](DATA_AND_PRIVACY.md)，改账务前必读。核心：

- `Σ balanceSign(type) · amountMinor = 0` 必须对每张凭证成立；`Ledger.kt` 校验。
- 账户 `type` / `balanceSign` 固定；账户分组只影响展示。schema 18：
  `groupKey=credit` 的叶子账户以信用方向（`LIABILITY`）记账，报表性质由
  `Account.statementType(balance)` 按余额派生：欠款→负债、溢缴→资产。
- 删除是红字冲销；旧 JSON 备份 / WebDAV（schema <18）与旧同步端直接拒绝。
- 多币种用记账时汇率快照；改汇率不重写历史。
- 导入前自动备份；Kioku 包整张凭证合并（可排除、不可逐笔改复杂结构），
  按 UID + 内容签名比较；外部来源按稳定指纹去重。
- **schema 17→18 迁移**在 `Db.onUpgrade`，只处理已经归入 credit 组的旧 `ASSET`
  账户，逐腿取反并改 `LIABILITY`；已经是 `LIABILITY` 的不动。

## 3. Android 返回键

- API 33+ 的系统返回 / 手势由 `MainActivity.registerSystemBack()` 的
  `OnBackInvokedCallback` 接入 `handleBack()`；AndroidManifest 设置了
  `enableOnBackInvokedCallback=true`。API≤32 仍走 `onBackPressed()`；Esc 走同一入口。
- 纯逻辑在 `BackPolicy.kt`（有 9 项断言）。优先级：
  **BottomSheet → 过渡动画 → 编辑页 → 宽屏右栏 → 首页选中 → 二级页来路 → 退出**。
- 编辑页：内置金额键盘先收起，再按才关闭；`draftSplitFromSimple=true` 时返回撤销
  回进入前保留的单腿草稿（即使多腿当前不平衡）；直接打开的复杂多腿凭证才关闭。
- `MdDialog` 在 API 33+ 用 `PRIORITY_OVERLAY` 的 `OnBackInvokedCallback`：
  `AmountPad` 在对话框内时先收面板，再按才关对话框；旧版走 `OnKeyListener`。
- `BottomSheet` 的 `isShowing()` 含退场动画中的 `hiding`，连按返回不会穿透退页。
- 二级页来路非法 / 缺失时安全回 Home；`pageOrigin` 只记一层来源。

## 3.1 实验性 AI 账单导入

完整协议 / 流程 / 验收清单见 [AI_IMPORT.md](AI_IMPORT.md)。

- **纯逻辑**：[`AiImport.kt`](../app/src/main/java/com/kiokunominamo/ledger/AiImport.kt)
  手写严格 JSON parser + 宽松信封提取 + `BigDecimal` 金额精度 + 日期 / 时间 +
  本地实体精确匹配 + `AiPrompt` + `expected_total` + 疑似重复。
  `LedgerTest.kt` 有 22 项 AI 断言（`test_ledger.ps1` 533 → 555）。
- **UI / 状态**：[`AiImportPage.kt`](../app/src/main/java/com/kiokunominamo/ledger/AiImportPage.kt)
  管理 `AiImportSession`（与旧 `ImportSession` 分开）。入口在 `ImportPage` 的
  「AI 账单导入 · 实验性」区块：复制 Prompt（6 个上下文开关）、剪贴板、SAF `.json`
  / `.txt`；`MainActivity.onCreate` 消费 `ACTION_SEND` text/plain，`onNewIntent` +
  `singleTop` 覆盖 App 已在前台 / 后台任务时的分享，会关闭旧弹窗再开新草稿。
- **数据边界**：v1 仅当前本位币；只注入 / 匹配本位币叶子账户与活动实体；
  不自动新建账户 / 科目 / 项目 / 商户 / 标签；不生成多腿 / 退款 / 手续费。
  `discount` 只记录展示，`amount` 是实付；`time` / `discount` / `not_in_budget` /
  维度非法或未命中只进入 `ignored`，不影响该行合法性。
- **逐条拒绝**：`AiRecord.reasons` 用枚举而不是裸字符串；UI 按当前语言格式化。
  缺 date / account 等均保留已合法字段，可「去手动填写」→ `RightPane.openEditor`
  的 `prefill` + `viaTransform=false` 打开现有 New record（`returnPage=12`），
  不绕过原表单校验。合法行可点开微调后重新计算疑似重复。
- **批量入库**：确认弹窗 → `backupJson("import")` → 单事务逐条 `Ledger` 构造 +
  `Ledger.validate` → `store.addEntry` + tags；任何异常回滚。成功后清 session，
  结果弹窗无论 OK / 返回都在 dismiss 时离开失效预览页。
- **疑似重复**：`(date, type, amount, accountId)`；transfer 用 from；不阻断。
  `expected_total` 对账也是非阻断顶部警告（sum 包含所有可解析金额）。
- **Changelog / 文案**：新增 53 条 `ai_*` 五语 key（总计 682）。Prompt 模板固定
  中文（模型输入协议）；UI / 错误 / 理由五语。历史 App Changelog 的 es / la
  仍回落英文。

## 4. 本地化（中文 / English / 日本語 / Español / Latina）

- 表：`L.kt` 的 `zh`（约 55%）与 `eng`；`LJp.kt`（jp）、`LEspanol.kt`（es）、
  `LLa.kt`（拉丁语彩蛋）。五表必须 682 key 全齐；缺 key 会直接露出 key 字符串。
- `L.t`：zh / en / ja / es / la；`ES` 与 `LA` 缺条目时回落英文。`L.account` 同理读
  `ES_ACCOUNTS`（11 个内置账户名）。`L.cat` 走 `cat_*` key。
- `resolveLanguage(pref, systemLanguage)`（`LocaleRules.kt`）：显式偏好优先；跟随
  系统时 zh→中文、ja→日本語、es→Español，其余→English；拉丁语只能应用内选。
  `Store.lang` 调它；语言菜单 `MainDialogs.askLanguage()` 选项：
  `Sistema / 中文 / English / 日本語 / Español / Latina`。
- 日期：`L.monthLabel`（es：`diciembre de 2026`）、`shortMonth`、`dateShort`、
  `dayLabel` 均有 es 分支；`DatePicker` 的星期表头 / 一周起点按界面语言 locale，
  西语用 `ES_WEEK_NARROW = L M X J V S D`（周一开始）。
- 金额：`L.moneyLocale()` 返回 `es-ES`（千位点、小数逗号、符号后置）。
- `res/values-es/strings.xml` 提供小组件 / launcher 的系统资源；应用内文本走 `L`。
- **App 内历史 Changelog 仍是中 / 英 / 日，Español 与 Latina 回落英文**（新增的
  `Changelog.Item` 也没有 es 字段）；这一点在 README 和本文件明示，不算 UI 漏译。
  新的周期摘要句子在 `RecurringPage.scheduleText` 有 es 分支，避免英文词序拼接。
- 新增 / 修改文案后必须跑 `python tools/check_i18n.py` 与
  `python tools/check_fonts.py`；只有 en 在 `L.kt` 的 `eng` 区，zh 的索引在
  `private val eng =` 之前。ES 里的 `$` 占位符要写成 `\$`。
- 五语 README：根 `README.md` 为 English；`README.zh.md` / `README.ja.md` /
  `README.es.md` / `README.la.md` 镜像。新增事实要五份同步。
- ★ 下一版如果增加新 key：先改 `eng` 和 `zh`，再同步 `LJp.kt` / `LEspanol.kt` /
  `LLa.kt`；`check_i18n.py` 的占位符规则与 `check_fonts.py` 会强制检查。

## 5. 设计与品牌

- **强制的 M3 Expressive 规范**：[shared/docs/M3E_NOTES.md](../shared/docs/M3E_NOTES.md)；
  文案：[shared/docs/COPY_STYLE.md](../shared/docs/COPY_STYLE.md)；intake 约束：
  [shared/docs/INTAKE_STYLE.md](../shared/docs/INTAKE_STYLE.md)。
- 注意：`shared/` 固定在 kioku-design v0.1.1，其中 COPY_STYLE / M3E_NOTES 仍写
  “四语”并引用旧 `licenses/`；这是上游文档待同步项，不影响 Ledger 的五语表与
  `legal/` 治理。下次 bump submodule 时一并更新。
- 内容 token、颜色、主题预设、弹簧在 `shared/`；Android 适配在 `Palette.kt` / `Motion.kt`。
- 图标由 `tools/fetch_material_icons.py` 生成，不手改 `res/drawable/ui_*.xml`。
- 品牌：Kioku Drop · 一滴 · 二重波；About 的「記憶の水面」用 Noto Serif JP 5 字
  子集（`kioku_mincho.ttf`）；不要复用该子集排正文，也不要往里面加字。
- 改 UI / 动效后跑 `python tools/check_m3e.py`；不要引入 Gradle / AndroidX /
  旧 `Motion.emphasized*` / 裸时长 / 静态 launcher 位图。

## 6. 许可与仓库元数据

- 项目自身代码和品牌资产：根 `LICENSE` = **MIT**（© 2026 kioku-no-minamo）。
- 第三方资产：Roboto + Material Symbols Rounded（Apache-2.0）；Noto Sans SC / JP、
  Noto Serif JP 子集（OFL-1.1）。**原文只放 `legal/`，不是根 `licenses/` 或
  `LICENSES/`**。GitHub 会扫描许可证目录并误把第三方 Apache 文本当成仓库级第二
  许可证；2026-12-24 已将 `licenses/` 迁到 `legal/` 并删除重复的
  `Roboto-LICENSE.txt`，同步更新 `THIRD_PARTY_NOTICES.md`、App raw notices、
  `check_m3e.py` 与字体脚本。新增第三方许可时保持 `legal/` 路径并更新
  `THIRD_PARTY_NOTICES.md`，不要再把许可塞进 repo 根或大写 `LICENSES/`。
- `THIRD_PARTY_NOTICES.md` 是组件级说明；`app/src/main/res/raw/third_party_notices.txt`
  是 App 内 Licenses 对话框原文，两者要与 `legal/` 同步。
- 阅读表来源与 CC BY-SA / MIT 声明在 `docs/READING_TABLES.md`。

## 7. 构建、测试、发版

- 构建 / 测试 / 设备安装：见 [BUILDING.md](BUILDING.md)。核心命令：
  `.\build.ps1`、`.\tools\test_ledger.ps1`、`.\tools\table_parser_test.ps1`、
  `.\shared\tools\test_design.ps1`、三个 Python 守卫。
- 真机：PLZ110（OnePlus 15T）/ Android 16；本次安装候选版（versionName 3.95）后
  验证了西班牙语 Home / Settings / 语言切换、日期与货币格式；此前验证了返回链、
  编辑器键盘先收、WebDAV 同步与信用卡 UI。旧数据基线：Home 支出 ¥1,070.79 /
  收入 ¥200.02 / 结余 −¥870.77 不变（数据以设备当前为准）。
- 发版步骤：
  1. `AndroidManifest.xml` versionCode +1 / versionName；`AppInfo.FALLBACK_VERSION` 同步。
  2. `CHANGELOG.md` 顶部 + `Changelog.kt`（zh / en / ja；es / la 回落英文）同步。
  3. 五份 README 的版本 / 事实同步；本文件、DATA、BUILDING 更新；旧细节归档。
  4. 全量测试 + 三个守卫 + 构建 + 安装 + 关键路径验证 + `git diff --check`。
  5. 更新 tag 时：annotated tag → 推三个 remote 的 `main` + `--tags`；推完核对
     `git status` 与 `git ls-remote`；`verify_smoke.ps1` 仍暂停，不运行。
  6. **提交作者 / 提交者只能是作者本人，不追加任何 AI / 工具 / 模型的
     Co-Authored-By 或其它 trailer。**
- 本次（2026-12-24）未打新 tag：main 是 v3.95 后的未发布开发状态，README 已明确
  标注；不能把 schema 18 的 main 表述成 v3.95 发布包。

## 8. 已确认暂不处理 / 当前差距

- Android UI 组件层共享、旧格式 / 旧备份兼容、Kioku ZIP 预览逐笔改结构、
  `Tokens.kt` 中少量账本专用 token 拆分：明确暂不处理。
- 搜索关键字只搜备注；结果 80 条、下钻 400 条；无备注拼音 / 模糊 / 正则。
- not in budget 只在支出凭证显示；旧 Sprouts CSV 不带；周期生成默认计入预算。
- 子分类一层、无拖拽；自定义科目无独立图标选择器。
- 外观偏好不随同步 / 备份 / 导出迁移；API<31 无 Dynamic Color。
- 手写 dialog / sheet / picker 未做完整 TalkBack 审计；宽屏每页截图未全验。
- 旧 `verify_smoke.ps1` 暂停；`verify_transfer.ps1` 只做过编译级维护。
- App 历史 Changelog 的 es / la 翻译不做；新语言增加时回落英文。
- 完整旧坑清单（键盘 / IME / 动画 / 搜索 / 导入 / 多腿等）在
  [archive/HANDOFF-v3.95.md](archive/HANDOFF-v3.95.md) §9，改动对应区域前值得翻。

## 9. 文档维护约定

- 当前文档入口：[docs/README.md](README.md)。README 五种语言；维护文档中文。
- 当前事实以 `main` 代码、测试与守卫输出为准；版本号 / 测试数等易变数字不要复制到
  太多地方。旧归档不追改，只在归档头部与索引说明“仅供历史参考”。
- 文档清理原则：稳定说明放 README；历史记录放 CHANGELOG；可复现步骤放
  BUILDING；数据 / 隐私 / 限制放 DATA_AND_PRIVACY；工程不变量 / 模块 / 坑放
  HANDOFF；专题算法（READING_TABLES）单独保留。
- 过时路径 / 已暂停脚本 / 已改语言数等，发现即修；不再把“尚未提交”“四语”等
  临时状态写进长期文档。README 最后更新日期与发布状态要同步。
