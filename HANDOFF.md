# Kioku Ledger · 简版交接

> 2026-12-24 · 当前 `main` 在最新发布 tag **v3.95** 之后继续开发，尚未重新发版 / 打 tag。
> 当前工作树是 **schema 18**（v3.95 发布包是 schema 17），并包含 WebDAV 首次同步修复、
> Android 预测式返回、App 西班牙语、实验性离线 AI 账单导入与五语 README。

## 先看这几份

- [docs/HANDOFF.md](docs/HANDOFF.md) — 当前工程交接：架构、账务不变量、返回键、l10n、发版流程
- [docs/BUILDING.md](docs/BUILDING.md) — Windows / Termux 构建、测试、签名与安装
- [docs/DATA_AND_PRIVACY.md](docs/DATA_AND_PRIVACY.md) — schema 18、信用卡、导入导出、WebDAV、隐私
- [docs/AI_IMPORT.md](docs/AI_IMPORT.md) — 实验性离线 AI 账单导入：Prompt、JSON 协议、校验、预览、限制
- [docs/READING_TABLES.md](docs/READING_TABLES.md) — 拼音 / 罗马字读音表来源与许可
- [CHANGELOG.md](CHANGELOG.md) — 完整历史，含当前未发布内容
- [docs/archive/HANDOFF-v3.95.md](docs/archive/HANDOFF-v3.95.md) — 旧版详细坑表 / 历史验证，仅供查阅
- [shared/README.md](shared/README.md) — 共享设计内核 `kioku-design` v0.1.1

## 现状摘要

- 五语界面：简体中文 / English / 日本語 / Español，另有 Latina 彩蛋；五表各 682 key，
  `check_i18n.py` / `check_fonts.py` 通过。历史 App Changelog 的 es / la 回落英文。
- AI 账单导入（实验性）：`AiImport` 严格 JSON / 逐条校验 / Prompt / 重复检测，`AiImportPage`
  草稿预览 / 微调 / 被拒行手动预填 / 单事务入库；入口为 Import 页、剪贴板、SAF 文件、
  `ACTION_SEND` 分享。v1 仅本位币、不自动新建实体；详见 docs/AI_IMPORT.md。
- 返回键：`BackPolicy` + API 33+ `OnBackInvokedCallback`；底部面板 → 编辑页（键盘先收 /
  拆分撤销回单腿）→ 右栏 → 二级页来路 → Home → 退出。
- 数据：schema 18 信用卡固定信用方向 + 按余额派生报表性质；旧 JSON / WebDAV `<18` 拒绝。
- 许可：根 `LICENSE` 仅 MIT；第三方许可原文在 `legal/`（Apache-2.0 / OFL-1.1），
  不再放根 `licenses/`，避免 GitHub 识别出第二仓库许可证。
- 本次验证：`test_ledger.ps1` **555 passed**、`table_parser_test.ps1` **98 passed**、
  `shared/tools/test_design.ps1` **29 passed**、i18n / M3E / 字体守卫通过；build
  **86 源文件 / 375 类**；模拟器验证 AI 草稿完整流程，真机安装候选构建验证西班牙语。

## 起步

```powershell
git submodule update --init --recursive
.\build.ps1
.\tools\test_ledger.ps1
.\tools\table_parser_test.ps1
python tools\check_i18n.py
python tools\check_m3e.py
python tools\check_fonts.py
```

更细的现状、改动约束与发版步骤见 [docs/HANDOFF.md](docs/HANDOFF.md)。旧版本的逐项
记录与踩坑细节在 [docs/archive/HANDOFF-v3.95.md](docs/archive/HANDOFF-v3.95.md)。

## 已确认暂不处理

Android UI 组件层共享；旧格式 / 旧备份兼容（含旧 JSON UID）；Kioku ZIP 预览逐笔改结构；
`Tokens.kt` 中少量账本专用 token 拆分。
