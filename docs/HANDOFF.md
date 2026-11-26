# 交接（复式记账重构 · 第 2 步进行中）

> 这份文档是给「下一个接手的人（或 AI 会话）」的：当前状态、已定决策、下一步、
> 以及这个仓库特有的坑。读完 `README.md` 与 `docs/COPY_STYLE.md` 再动手。

## 当前状态

- 版本 `3.0 / versionCode 14`；HEAD 见 `git log`
- 数据层已是**严格复式**：SQLite（`coinbook.db`），`accounts / entries / postings /
  projects / merchants / tags / posting_tags / recurring_rules / budgets` + `meta`
- v1 → v2 迁移已跑过：683 条旧记录 → 683 条两腿凭证，**逐月金额 diff 全为 0**
  （校验工具：`tools/verify_migration.py`）
- 设备账面上另有 1 条测试凭证 + 它的红字冲销（净额 0，会被 `Ledger.visible()` 折叠掉）
- 纯逻辑断言 22 条全绿：`pwsh tools/test_ledger.ps1`
- 真机自检 9 项全绿：长按设置页版本号 → `adb logcat -s CoinbookSelfTest`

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
| 维度 | `postings` 上加 projectId / merchantId（+ 标签表），**尚未接 UI** |
| CSV | 按凭证导出：两腿 1 行、多腿 N−1 行 + `entryId`；回导按 entryId 合并（第 7 步） |
| 周期/分期 | 同一张 `recurring_rules`，`totalCount` 区分；v1 只做前台补记 |

## 下一步（按优先级）

1. **验证转账（差最后一步）**
   `AccountsPage.kt` 已实现「转账到…」两步交互。缺设备端验证：
   转账 500（银行卡→支付宝）后跑自检，断言 **净资产不变**（−35,286.77）、凭证 +1。
   验证脚本注意：`uiautomator` + `grep` 时**别在模式里嵌套双引号**，上次就是这里挂的。
2. **把转账入口搬进编辑器**（可选）：编辑器分段控件加第三段「转账」。
   耦合约五处：`segControl` / `refreshSeg` / 科目卡片显隐 / 账户选择器（要两个）/
   `saveEntry` 分支。改动面大，建议单独一次提交。
3. **期初余额向导**：`Ledger.opening()` 已实现并有单测。
   在账户管理页给资产/负债账户加「期初余额」入口 → 对话框 → 落库。
   做完这个，净资产才会从 −35,286.77 变成真实值。
4. 之后按原计划：报表（净资产/账户余额/试算平衡）→ 维度 → 预算 → 周期 → CSV。

## 这个仓库的坑（都踩过）

- **构建**：Windows 侧 `.\build.ps1`，装机 `.\deploy.ps1`；设备侧 `./build.sh`。
  工具链在 `C:\ProgramData\coinbook-toolchain`（Kotlin 2.4.21 + android-37.0 + build-tools 36）
- **网络**：GitHub release CDN 与 PyPI 直连不通；用 SSH 动态转发
  （`ssh -D 17890 u0_a484@192.168.1.1`）后 `curl --proxy socks5h://127.0.0.1:17890`
- **PowerShell 5.1**：外部命令写 stderr 会被当异常 → 用 `Start-Process` + 文件重定向
- **远程脚本走 `ssh host 'bash -s'`**：PS 5.1 管道会补 `\r`，脚本末尾要留空行；
  `adb shell` 会吞掉后续 stdin，每条都要加 `< /dev/null`
- **中文不要塞进 PowerShell 的字符串替换**：引号会把解析器打断，改用 `edit` 工具
- **UI 脚本必须冷启动**：`am force-stop` + `am start` 后再跑，别假设上一个脚本的界面状态
- **坐标别靠截图目测**：用 `uiautomator dump` 取 `bounds` 再点
- **文案**：所有用户可见文本按 `docs/COPY_STYLE.md`（去人称、术语化、中英句数对应）

## 验收基线（别让这些数字变差）

```
tools/test_ledger.ps1        22 passed, 0 failed
tools/verify_migration.py    683 条，逐月 diff = 0，unbalanced none
SelfTest（真机）              9 项 PASS，visible = 总条数 − 红字对数
```
