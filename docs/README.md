# Kioku Ledger 文档索引

公开 README 提供五种语言：根 [README.md](../README.md)（English）、
[README.zh.md](../README.zh.md)、[README.ja.md](../README.ja.md)、
[README.es.md](../README.es.md)、[README.la.md](../README.la.md)。以下维护文档
目前使用简体中文。

## 当前文档

| 文档 | 内容 |
| :--- | :--- |
| [HANDOFF.md](HANDOFF.md) | 当前工程交接：状态、架构、不变量、验证基线、已知差距与发布流程 |
| [BUILDING.md](BUILDING.md) | Windows / Termux 构建链、测试与静态守卫、签名、设备安装 |
| [DATA_AND_PRIVACY.md](DATA_AND_PRIVACY.md) | schema 18、信用卡模型、导入 / 导出、WebDAV、隐私与限制 |
| [AI_IMPORT.md](AI_IMPORT.md) | 实验性离线 AI 账单导入：Prompt、JSON 协议、逐条校验、草稿预览、手动补全、隐私与限制 |
| [READING_TABLES.md](READING_TABLES.md) | 离线拼音 / 罗马字读音表的数据来源、许可与检索算法 |

## 相关入口

- [CHANGELOG.md](../CHANGELOG.md) — 完整版本历史与未发布改动
- [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) — 第三方组件与修改说明
- [legal/](../legal/) — Apache-2.0 / OFL-1.1 原文（仅第三方许可）
- [shared/docs/M3E_NOTES.md](../shared/docs/M3E_NOTES.md) — M3 Expressive 设计规范
- [shared/docs/COPY_STYLE.md](../shared/docs/COPY_STYLE.md) — 界面文案风格（共享 v0.1.1 仍按四语口径，待上游同步）
- [shared/docs/INTAKE_STYLE.md](../shared/docs/INTAKE_STYLE.md) — intake agent 风格约束

## 阅读路径

- **第一次接手**：根 README → HANDOFF → BUILDING → 运行测试
- **改账务 / 数据 / 导入导出**：DATA_AND_PRIVACY → HANDOFF 的账务不变量 → 对应纯逻辑测试
- **改 / 验收 AI 账单导入**：AI_IMPORT → HANDOFF §3.1 → `AiImport.kt` / `AiImportPage.kt` → `LedgerTest.kt` 的 AI 断言
- **改界面 / 动效 / 图标**：shared/docs/M3E_NOTES → COPY_STYLE → `tools/check_m3e.py`
- **改语言 / 文案**：`L.kt` / `LJp.kt` / `LEspanol.kt` / `LLa.kt` → `tools/check_i18n.py` / `check_fonts.py`
- **准备发布**：HANDOFF 的发版流程 → CHANGELOG → 全量守卫 → 真机验证

## 历史归档

旧的 v3.95 详细交接已归档到 [archive/HANDOFF-v3.95.md](archive/HANDOFF-v3.95.md)。
其中包含大量逐版本验证记录与旧路径（例如 `licenses/`、四语口径、schema 17），
只作历史参考，不代表当前状态；当前事实以本索引列出的文档和代码为准。
