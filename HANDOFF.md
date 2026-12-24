# Kioku Ledger · 简版交接

> 只讲「现在在哪、还差什么、怎么起步」。完整历史 / 坑 / 发布流程见 [docs/HANDOFF.md](docs/HANDOFF.md)；共享设计内核见 [shared/README.md](shared/README.md)。

## 现状（2026-12-22）

- 最新发布仍是 **v3.95 / versionCode 109**（tag `v3.95`，发布提交 `83a0284`）；已发布包 schema **17**。
- **当前工作区未发布：信用卡账户模型重构，schema 18。** `groupKey=credit` 定义信用卡工具，叶子账户的落库 `type` 统一为 `LIABILITY`，只是固定信用方向（正余额 = 欠款、负余额 = 溢缴）；报表的当前性质由 `Account.statementType(balance)` 按余额派生：欠款进负债、溢缴款进资产。`Ledger.expense/income/refund/fee`（含 FX）、周期、导入与旧 CSV 已按账户方向处理。
- schema 17→18 的迁移在 `Db.onUpgrade`：Credit card 组的旧 `ASSET` 型账户，其 postings 的本位币 / 原币金额取反，账户改 `LIABILITY`，并提升所属凭证的 `updated_at`；已有 `LIABILITY` 型的信用卡历史保持不动。账户页增加独立 Credit cards 组，移入该组会把资产型历史转换为信用方向。
- 旧 JSON 备份 / WebDAV 的 schema `< 18` 快照一律拒绝（`Ledger.MIN_COMPAT = 18`），不会把旧资产方向分录按新语义静默漏掉；Kioku 无损包只接受 schema 18。
- **WebDAV 首次同步修复（未发版）**：GET 404/409（文件 / 父目录不存在）视为远端为空；PUT 409 后 MKCOL 建缺失父目录再重试；目录 URL 自动补 `kioku-ledger.json`；远端无效 / 旧 schema / 别的账本返回负值，同步中止上传，不能覆盖远端。地址栏使用 URI 输入类型并关闭联想 / 个性化学习 / 自动填充，真机 Gboard 已不再显示电话号码候选；密码字段在 `setSingleLine` 后重新装回 `PasswordTransformationMethod`，恢复掩码。
- **Android 返回键（未发版）**：`OnBackInvokedDispatcher` 统一接系统返回（API 33+，manifest `enableOnBackInvokedCallback=true`），旧 `onBackPressed` 仅 API≤32；`BackPolicy` 统一优先级：底部面板 → 过渡动画 → 编辑页（拆分回原单腿草稿 / 先收内置键盘 / 关闭）→ 宽屏右栏 → 首页选中 → 二级页来路 → 退出。`MdDialog` 在 API 33+ 用 OVERLAY 回调，嵌套 `AmountPad` 先收面板、再按才关对话框；`BottomSheet` 退场动画期间仍消费返回，连按不会穿透退页。真机 Android 16 已验收 Settings 返回 Home、编辑器先收键盘再关闭、根 Home 退出回上一应用。
- 本次工作区验证：`tools/test_ledger.ps1` **531 passed / 0 failed**（新增返回优先级 9 项、WebDAV 回归 6 项、信用卡模型 26 项）、`table_parser_test.ps1` 98 passed、`check_i18n.py` / `check_m3e.py` / `check_fonts.py` 通过、Android `build.ps1` 编译成功（82 源文件 / 332 类）。本机 Android 17 模拟器实测 Settings / Stats / Reports / Accounts / Search 返回链、编辑器内置键盘先收、拆分可回退原单腿草稿（含暂不平衡）、MoreSheet / AmountPad 与全屏对话框嵌套返回、连按不穿透、根 Home 退出；真机 Android 16 实测 Settings 返回 Home、编辑器先收键盘再关闭、根 Home 退到上一应用，数据与余额基线不变。**尚未发版 / 尚未提交。**
- `github` / `aliyun` / `termux` 三个 remote 的 `main` 与 tag 已推送（最新提交以 `git log` 为准；本次改动尚在本 worktree）。
- 设计内核：[kioku-design](https://github.com/kioku-no-minamo/kioku-design) **v0.1.1**，以 git submodule 挂在 `shared/`；只含纯 Kotlin 与风格文档，无 Android 依赖、无 Gradle。

## 已确认暂不处理

1. Android UI 组件层共享。
2. 旧格式 / 旧备份兼容（包括旧 JSON 备份的 UID）。
3. Kioku ZIP 预览逐笔编辑。
4. `Tokens.kt` 中少量账本专用 token 的拆分。

## 起步

```powershell
git submodule update --init --recursive
.\build.ps1
.\tools\test_ledger.ps1            # 522
.\shared\tools\test_design.ps1     # 29
```

- 设计 / 文案规范：[shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) · [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md)
- 给 intake agent 的风格约束：[shared/docs/INTAKE_STYLE.md](shared/docs/INTAKE_STYLE.md)
- 更细的交接（坑、模块、发布流程）：[docs/HANDOFF.md](docs/HANDOFF.md)
