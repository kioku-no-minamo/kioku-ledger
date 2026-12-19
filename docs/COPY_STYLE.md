# 文案风格（Copy Style）

适用于**所有用户可见文本**：界面标签、空状态、按钮、Toast、对话框、更新日志、
应用名与启动器标签、README 里面向用户的描述。

一句话概括：**硬核、克制、去人称、术语化。**

---

## 1. 去人称化

不出现「你 / 您 / 你的」，英文不出现 `you / your / You`。

| 拒绝 | 采用 |
| --- | --- |
| 点这里设置预算 | 设置月度预算 |
| 请先填写 WebDAV 地址 | 请先配置 WebDAV 服务器地址 |
| 填 0 表示关闭预算提醒 | 输入 0 关闭预算提醒 |
| Tap + to add your first one | Tap + to create one |
| Set the WebDAV URL first | Configure the WebDAV endpoint first |

操作提示允许**动词短语**（「点击 + 新建记录」/ `Tap + to create one`）——
命令式不算人称，但绝不写「你可以…」「我们会…」这类叙事句。

## 2. 词汇升级

用术语替代口语，用精确名词替代泛称。

| 口语 | 术语 |
| --- | --- |
| 记一笔 / 这笔账 | 新建记录 / 该记录 |
| 本地 | 离线（offline）/ 本设备（on this device） |
| 地址 | 服务器地址 / endpoint |
| 没填 | 未配置 |
| 填 | 配置 / 输入 |
| 娱乐 / 居家 / 健康 / 学习 | 休闲 / 居住 / 医疗 / 教育 |
| Fun / Home / Health / Learning | Leisure / Housing / Medical / Education |

英文偏好：`configured`、`endpoint`、`retained / remains`、`restricted to`。避免 `a tiny…`、`awesome`、`simply`、`just` 这类修饰。

**record / entry 的分工**（3.57 明确）：

- 单条记录、新建 / 编辑动作：`record`（`New record`、`Edit record`、`%d recurring records posted`）。
- 凭证流水 / 账簿集合 / 条数统计：`entry / entries`（`Recent entries`、`Vouchers`、`919 entries`、`%d entries need converting`）——这里是会计意义上的「凭证条目」，不是普通记录。
- 同一句里不要混用；中文一律「记录」，凭证页标题用「凭证流水」。

## 3. 句式节奏

- **短句**。一句一个信息，超过 30 字（英文 18 词）就拆开。
- **名词化**。`已导入 12 条记录，跳过 3 条重复` 比 `导入了 12 条，有 3 条重复所以跳过了` 好。
- **结构对称**。中英文案**句数一致、语序对应**，便于校对与排版（见下方示例）。
- **标点**：中文用「，」「。」「；」，不用「！」；英文用句点，不用感叹号。
  `·`（中点）只用于并列短语，如 `离线账本 · 逐笔记录`。
- **省略号**只用于「进行中」状态：`同步中…` / `Syncing…`。不用来表示语气拖尾。

## 4. 克制

- 不自我评价（「极简」只有在陈述产品定义时出现，如 `A minimal, offline-first ledger.`）。
- 不卖萌、不用 emoji 充当文案（图标走矢量资源）。
- 不承诺未实现的能力；不写营销词（`powerful`、`effortless`）。
- 错误提示陈述事实，不指责用户：`金额无效` / `Invalid amount`。
- **品牌名不翻译**：`Minamo Ledger`、`minamo-ledger`、`kioku-no-minamo`、`記憶の水面`、`Minamo Drop` 保持原样；
  拉丁语彩蛋可写 `facies memoriae` 作为释义，但 GitHub 用户名 `kioku-no-minamo` 不改。
- **法务文本例外**：`LICENSE`、`THIRD_PARTY_NOTICES.md`、`licenses/`、App 内 license 原文是法律声明，
  不要求去人称 / 四语 / 短句；保持英文原文与版权方 notice。

---

## 标准示例：关于

```
中文
关于
一个极简的离线记账 App。
数据仅保留于本设备。网络访问严格限于 WebDAV 同步，且仅连接已配置的服务器地址。

English
About
A minimal, offline-first ledger.
Data remains on this device. Network access is strictly limited to WebDAV sync and the configured endpoint.
```

句数：标题 + 2 句；中英一一对应；无第二人称；`WebDAV`、`endpoint`、`retained` 级别术语。

## 其他示例

```
空状态      暂无记录 / 点击 + 新建记录
            No entries yet / Tap + to create one

失效输入    金额无效
            Invalid amount

同步结果    同步完成，合并 12 条记录
            Sync complete · 12 records merged

危险操作    清空全部记录？此操作不可撤销。
            Clear all records? This action cannot be undone.
```

## 格式细节

- 中文与英文、数字之间留一个空格：`合并 12 条记录`、`WebDAV 同步`、`近 6 个月`。
- 占位符保持 `%1$d` 形式，且中英顺序一致。
- 英文标签用**句首大写**（`Sync complete`），不用 Title Case；专有名词保持原样（`WebDAV`、`CSV`）。
- 不写硬换行除非是刻意的分段（`about_text` 里的 `\n` 是有意的，不是自动折行）。

## 检查清单

提交前逐条过：

1. 全文搜索 `你`、`您`、`you`、`your` —— 应为 0 处。
2. 有没有形容词堆叠、感叹号、emoji？
3. 中英是否句数一致、信息一一对应？
4. 术语是否与既有文案一致（记录 / 配置 / 同步 / 端点）？
5. 超过 30 字（18 词）的句子能否拆开？

## 范围说明

- **历史更新日志**（3.56 及更早）保留原有行文，作为开发记录；**3.57 起的新条目**按本风格撰写。
- 代码注释、README 的技术说明不受此约束（面向开发者，可以口语化）。
- 拉丁语（彩蛋语言，`LLa.kt`）同样按本规范写：去人称、短句、命令式按钮；术语表见该文件头注释。
