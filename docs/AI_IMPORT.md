# 实验性：离线 AI 账单导入

> 状态：Experimental v1（协议 `schema_version: 1`），不改变账本 schema，仍为 18。
> 入口：`设置 → Import CSV` 页面底部的 **AI 账单导入 · 实验性** 区块。

## 1. 定位与边界

App **不内置、不调用任何 AI**。外部大模型（DeepSeek / Gemini / ChatGPT 等）只用来把
账单文本 / CSV / 截图整理成 JSON；Kioku 本地负责提取信封、严格校验、草稿预览，
经用户确认后才写入账本。因此模型幻觉只能影响被拒绝的草稿，不能绕过本地校验。

- **v1 只支持当前本位币**：提示词注入的账户列表只含本位币叶子账户，校验也只匹配
  这些账户；外币账单若没有本位币实付金额，请在 Prompt 约定的 `amount` 填 `null`，
  该条会被归入「待手动补全」，不会猜汇率。
- **逐条判定，不整批作废**：单条必填项残缺 / 未命中本地实体只拒绝该条；同批其他
  合法记录仍可勾选、导入。
- **不自动新建实体**：项目 / 商户 / 标签只有精确命中本地已有项才保留，未命中进入
  `ignored` 灰字提示；不会为了 AI 输出创建新账户 / 科目 / 商户。
- **`discount` 只作展示记录**（`entries.discount_minor` / `discount_note`），
  `amount` 必须是实付金额；不支持 AI 生成多腿 / 拆分凭证。
- **历史 App Changelog** 的 es / la 仍回落英文；这与 AI 导入无关。

## 2. 用户流程

1. Import 页 → **复制 AI 解析提示词**：弹窗内勾选要注入的本地上下文（支出科目、
   收入科目、账户默认勾选；项目、标签、商户默认不勾选；商户列表通常最长也最敏感）。
   提示词会写入系统剪贴板，由用户检查后自己发给外部模型。
2. 把提示词 + 账单文本 / CSV / 截图交给外部模型。
3. 把模型输出带回：
   - **系统分享**（推荐）：在外部 App 选择分享 → Kioku Ledger（`ACTION_SEND` +
     `text/plain`）。App 为 `singleTop`；已在前台时通过 `onNewIntent` 丢弃旧弹窗并
     开新草稿。
   - **从剪贴板导入**：复制外部 AI 输出后点此按钮。
   - **导入 AI JSON / TXT 文件**：系统文件选择器读取大体积输出；文件按 UTF-8
     解码，支持 `.json` / `.txt`。
4. 本地解析 → 草稿预览 → 用户调整 / 勾选 / 确认 → 批量入库。

分享 / 剪贴板 / 文件都会走同一个 `AiImportPage.startFromText`，不会因为入口不同
而放宽校验。

## 3. JSON 信封（schema_version: 1）

```json
{
  "schema_version": 1,
  "source": "alipay",
  "expected_total": "142.50",
  "records": [
    {
      "type": "expense",
      "amount": "18.00",
      "category": "Food",
      "account": "Cash",
      "date": "2026-12-24",
      "time": "12:30",
      "project": null,
      "merchant": "Corner Store",
      "tags": ["Lunch"],
      "not_in_budget": false,
      "discount": { "amount": "4.00", "note": "满减分摊" },
      "note": "三明治"
    }
  ]
}
```

### 顶层

| 字段 | 规则 |
| :--- | :--- |
| `schema_version` | 必填整数 `1`；缺失 / 其他数字 / 非数字都直接拒绝整批并提示 |
| `source` | 可选字符串，仅预览展示（会截到 120 字符） |
| `expected_total` | 可选金额字符串 / 数字；只有合法非负金额才参与对账比较，不阻断 |
| `records` | 必填非空数组；缺失 / 类型错 / 空数组分别有独立错误提示 |

### 单条字段与校验

| 字段 | 规则 |
| :--- | :--- |
| `type` | 必填；只接受 `expense` / `income` / `transfer`（trim 后不区分大小写）；其他值拒绝 |
| `amount` | 必填；字符串或 JSON 数字，`BigDecimal` 精确解析，严格 `> 0`、符合本位币小数位；0 / 负 / 多小数位 / 非数字拒绝 |
| `date` | 必填；严格 `YYYY-MM-DD` + 合法日历日期（`2026-02-30` 拒绝）；缺失 / 非法不默认今天 |
| `category` | expense / income 必填；须精确匹配**对应类型**的可见科目（英文显示名 / 原名片 / 子分类路径均可，NFC + 大小写归一）；不匹配或跨类型拒绝 |
| `account` | expense / income 必填；须精确匹配本位币可见叶子账户；重名时接受 `分组名 / 账户名`（或原始 groupKey），裸名歧义拒绝 |
| `from_account` / `to_account` | transfer 必填；都匹配本位币叶子账户且不能相同（按账户 id 判断） |
| `time` | 可选；严格 `HH:mm`（00:00–23:59）；非法 / 非字符串只忽略，不改记录合法性 |
| `discount` | 仅 expense；对象 `{amount, note?}`；`amount` 合法 `> 0` 才保留，0 / 负 / 非数字 / 非对象整块忽略；`note` 非空字符串 trim 保留 |
| `not_in_budget` | 仅 expense；必须是 JSON 布尔；其他类型 / 非法值忽略（默认 false） |
| `project` / `merchant` | 可选；仅精确命中本地活动的项目 / 商户才保留，否则忽略；transfer 不显示 / 不保留这两个维度 |
| `tags` | 可选字符串数组；逐项精确命中本地标签，未命中 / 非字符串只忽略 |
| `note` | 可选字符串；trim，最多 2000 字符；非字符串忽略 |

校验对每条记录同时收集多条 `reasons`（例如缺 date 与 account 都会显示）；只要有任一
原因就进入「待手动补全」。`ignored` 单独记录被忽略的可选值，在卡片上显示灰字。

### 宽松信封提取

输出前可带解释文字、Markdown ```` ```json ```` 围栏、BOM。`AiImport.extractObject`
依次尝试整段、围栏内容、逐个配对的花括号片段，再用**严格 JSON parser**（RFC 8259：
不接受尾逗号 / 注释 / 单引号 / 未转义控制字符）解析；失败给出「没有找到可解析的
JSON 对象」，不会崩溃或猜测。JSON 语法严格 + 字段宽松忽略是可预期的两层边界。

## 4. 对账与疑似重复（均不阻断）

- `expected_total`：与 `records` 中所有可解析 `amount` 之和比较（包括被拒绝记录里
  已合法解析的金额，便于提示「明细合计 ≠ 预期总额」）；不一致时预览顶部红色提示。
- 疑似重复：以 `(date, type, amount, accountId)` 匹配本地已有有效凭证；transfer 以
  `from_account` 匹配。命中的合法草稿卡片显示「疑似重复」角标，仍默认勾选，由用户
  决定是否跳过。转账的 from 取当前 App 插入顺序最后一条 balance 腿（先 to 后 from）。
- 这两个提示都不阻止批量导入，也不修改记录字段。

## 5. 预览与编辑

- **可导入（Valid）**：默认全选；显示来源、类型、金额、科目、账户、日期 / 时间、
  折扣、Not in budget、项目 / 商户 / 标签、备注、忽略项、疑似重复角标。
  点卡片或 Edit 打开「调整 AI 记录」：可改类型（切换会自动重建对应字段）、金额、
  日期、时间、科目、账户 / 转入转出、项目、商户、标签、折扣、Not in budget、备注。
  保存后重新计算疑似重复与合计。
- **待手动补全（Rejected）**：禁止批量勾选；每条显示拒绝原因（缺必填项 / 值无效 /
  未匹配 / 歧义 / 转出转入相同 / 记录不是对象）。「去手动填写」打开现有 New record，
  预填已合法的字段（类型、金额、日期、时间、科目、账户、维度、标签、折扣、
  Not in budget、备注），缺失字段用编辑器默认值（日期为 Today、账户为 Cash 等），
  由用户补齐后手动保存。保存成功后从 AI 草稿移除该行并更新合计，返回预览不会再次
  出现；若只是返回 / 取消，则原拒绝行保留。保存后的凭证仍走 New record 原有校验与
  入库流程，不占 AI 批量导入的名额。
- 选择变更 / 编辑后预览重建保留 `scrollY`，不会跳回顶部。

## 6. 批量入库

1. 只处理「合法 + 已勾选」的行；0 行时提示没有可导入记录。
2. 确认弹窗明确记录数量；写入前 `store.backupJson("import")`（与现有 CSV 导入同）。
3. 单 SQLite 事务逐条：
   - expense / income：`Ledger.expense` / `Ledger.income`，使用账户
     `account.ledgerType`（信用卡按信用方向）；写入 `discount`、`not_in_budget`、
     `timeMin`、`baseCurrency`；标签通过 `entry_tags` 关联。
   - transfer：`Ledger.transfer(from, to)`，保留时间 / 备注；不做手续费自动推断。
   - 入库前再跑 `Ledger.validate`；任何异常回滚整个事务并提示失败，账本保持原样。
4. 成功后 `aiImportSession=null`；完成弹窗无论 OK 还是返回都离开失效预览页，避免
   旧闭包重复导入。回到来源页（Home / Settings）。

AI 记录不写 `import_refs` / 导入指纹（那是 CSV 导入的去重）；重复导入风险由预览的
疑似重复角标提示。事务 / 备份 / 校验逻辑和现有导入保持同一边界。

## 7. 安全与隐私

- App 自身没有 AI 网络请求；唯一的联网仍是用户主动配置的 WebDAV 同步与汇率页的
  汇率拉取。Prompt、分享文本、剪贴板内容都在本机内存中处理，不上传。
- 提示词上下文只包含**本地名称**（科目 / 账户 / 项目 / 标签 / 商户）和本位币，不含
  金额、凭证、备注或凭据；但复制到剪贴板后系统 / 输入法 / 其他 App 可能看到，用户
  应在发送前检查，敏感商户列表默认**不注入**。
- 分享 Intent 的 `EXTRA_TEXT` / `EXTRA_SUBJECT` 不写日志；解析失败只显示通用错误。
- 剪贴板只在用户点「从剪贴板导入」时读取当前主 clip；不监听剪贴板变化。
- DSH / build 产物里不包含用户数据；测试样本放在临时目录 / 模拟器，不提交。

## 8. 实现地图

| 文件 | 职责 |
| :--- | :--- |
| `AiImport.kt` | 严格 JSON parser + 宽松信封提取 + `BigDecimal` 金额 / 日期 / 时间校验 + 本地实体匹配 + Prompt builder + 疑似重复 |
| `AiImportPage.kt` | Prompt 上下文弹窗、预览 / 编辑 / 手动预填 / 确认 / 事务入库 / 错误提示 |
| `ImportPage.kt` | 来源选择页实验性区块、剪贴板 / 文件入口、页 id 12 的 AI 分支 |
| `MainActivity.kt` | `ACTION_SEND` 消费、`onNewIntent`、`singleTop`、`aiImportSession` 生命周期 |
| `RightPane.kt` | `openEditor(prefill, viaTransform=false)` 用于 rejected 行预填 |
| `L.kt` / `LJp.kt` / `LEspanol.kt` / `LLa.kt` | 新增 53 条 `ai_*` 文案，五表 682 key |
| `tools/LedgerTest.kt` | 22 项 AI 纯逻辑断言（解析 / 架构 / 跨类型 / 精度 / 忽略 / 对账 / 重复 / prompt） |

## 9. 已知限制

- 只接受单腿 expense / income 与双腿 transfer；多腿 / 拆分 / 折扣分摊后的多商品仍会
  落成多条单腿 expense（符合设计「按商品拆分」），不生成复杂多腿凭证。
- 不自动识别退款 / 手续费；模型若给出无法确定类型或科目的退款行应填 `null` 被拒绝。
- 未能自动匹配的本地实体不会新建；如需使用新商户 / 标签，先在对应管理页创建。
- 金额 / 折扣 / `expected_total` 精度跟随**当前本位币**；v1 不处理外币；外币账户
  不会出现在 Prompt 的账户列表，也不会被匹配。
- 重复检测是启发式（日期 + 类型 + 金额 + 账户 / 转出账户），不比较备注 / 分类，
  可能误报或漏报；始终可手动取消勾选。
- 输入上限 2,000,000 字符；超大内容请用 `.json` / `.txt` 文件入口。分享 / 剪贴板
  仍受 Android Binder 大小限制。
- 历史 App Changelog 的 es / la 回落英文（整个实验功能 UI 已五语）。
- 未做真机多厂商 ROM 的分享面板 / 文件选择器适配；本机 Android 16 与 Android 17
  模拟器验证见 `CHANGELOG.md`。
