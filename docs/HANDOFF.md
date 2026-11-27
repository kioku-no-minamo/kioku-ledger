# 交接（复式记账重构 · 第 3 步待办）

> 这份文档是给「下一个接手的人（或 AI 会话）」的：当前状态、已定决策、下一步、
> 以及这个仓库特有的坑。读完 `README.md` 与 `docs/COPY_STYLE.md` 再动手。

## 当前状态

- 版本 `3.0 / versionCode 14`；HEAD 见 `git log`
- 数据层已是**严格复式**：SQLite（`coinbook.db`），`accounts / entries / postings /
  projects / merchants / tags / posting_tags / recurring_rules / budgets` + `meta`
- v1 → v2 迁移已跑过：683 条旧记录 → 683 条两腿凭证，**逐月金额 diff 全为 0**
  （校验工具：`tools/verify_migration.py`）
- **转账已完成并真机验证**：入口在「账户与科目」页（点账户 → `转账到…` → 点另一个
  资产/负债账户 → 输金额），验证脚本 `tools/verify_transfer.ps1`
  - 资产→资产（银行卡→支付宝 500）、资产→负债（银行卡→信用卡 500，还款）各一轮
  - 两轮断言全绿：**净资产 −35,286.77 不变、凭证 +1**
- 设备账面上：4 条转账验证凭证（两两对冲、净额 0；转账不投影成记录，列表里看不到）
  + 1 条测试凭证与其红字冲销。于是条目 689、visible 687，**迁移基线仍是 683**
- 纯逻辑断言 29 条全绿：`pwsh tools/test_ledger.ps1`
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
| 转账 | 借 to / 贷 from，两条腿按**各自账户的正常方向**带符号：资产→资产 +/−，资产→负债（还款）两边都减，负债→资产（借入）两边都增；净资产恒不变 |
| 转账交互 | 两步点击（先「转账到…」，再点目标账户）；转出账户存在 `MainActivity` 上，因为页面每次重建都换实例 |
| 维度 | `postings` 上加 projectId / merchantId（+ 标签表），**尚未接 UI** |
| CSV | 按凭证导出：两腿 1 行、多腿 N−1 行 + `entryId`；回导按 entryId 合并（第 7 步） |
| 周期/分期 | 同一张 `recurring_rules`，`totalCount` 区分；v1 只做前台补记 |

## 下一步（按优先级）

1. **期初余额向导**：`Ledger.opening()` 已实现并有单测。
   在账户管理页给资产/负债账户加「期初余额」入口 → 对话框 → 落库。
   做完这个，净资产才会从 −35,286.77 变成真实值。
2. **把转账入口搬进编辑器**（可选）：编辑器分段控件加第三段「转账」。
   耦合约五处：`segControl` / `refreshSeg` / 科目卡片显隐 / 账户选择器（要两个）/
   `saveEntry` 分支。改动面大，建议单独一次提交。
3. 之后按原计划：报表（净资产/账户余额/试算平衡）→ 维度 → 预算 → 周期 → CSV。
4. 重构收尾时统一过一遍 `README.md`：它仍写着「JSON 持久化」「MainActivity 约
   1300 行」，与 SQLite + 账户/科目/转账的实际结构已不符。

## 这个仓库的坑（都踩过）

- **构建**：Windows 侧 `.\build.ps1`，装机 `.\deploy.ps1`；设备侧 `./build.sh`。
  工具链在 `C:\ProgramData\coinbook-toolchain`（Kotlin 2.4.21 + android-37.0 + build-tools 36）
- **执行策略**：这台 Windows 的 `CurrentUser` 是 `RemoteSigned`，仓库里的 `.ps1`
  仍会被拒（「未对文件进行数字签名」）。每个新会话先
  `Set-ExecutionPolicy -Scope Process Bypass -Force`，或
  `powershell -ExecutionPolicy Bypass -File .\build.ps1`
- **网络**：GitHub release CDN 与 PyPI 直连不通；用 SSH 动态转发
  （`ssh -D 17890 u0_a484@192.168.1.1`）后 `curl --proxy socks5h://127.0.0.1:17890`
- **PowerShell 5.1**：外部命令写 stderr 会被当异常 → 用 `Start-Process` + 文件重定向
- **带中文的 .ps1 存成 UTF-8 with BOM**：5.1 对无 BOM 的文件按 ANSI 解码，中文账户名
  变乱码，所有文本匹配同时失效（`tools/verify_transfer.ps1` 就是 BOM 的）
- **远程脚本走 `ssh host 'bash -s'`**：PS 5.1 管道会补 `\r`，脚本末尾要留空行；
  `adb shell` 会吞掉后续 stdin，每条都要加 `< /dev/null`
- **远程命令里别放双引号**：PS 传参时会把它们剥掉，远端 zsh 于是把 `|` 当管道。
  `uiautomator` 的筛选一律拉回 Windows 再做（见 `verify_transfer.ps1` 的 `Dump` / `Get-Nodes`）
- **中文不要塞进 PowerShell 的字符串替换**：引号会把解析器打断，改用 `edit` 工具
- **UI 脚本必须冷启动**：`am force-stop` + `am start` 后再跑，别假设上一个脚本的界面状态
- **手机屏幕会锁**：锁屏时 `uiautomator` 抓到的是锁屏，断言会莫名全红。跑之前
  `input keyevent 224`（唤醒）+ `wm dismiss-keyguard`，整轮前 `svc power stayon true`
- **手机走 Wi-Fi，SSH 会偶发 connect timeout（exit 255）**：验证脚本对 255 重试两次
- **页面每次重建都换实例**：`showPage` 每次都 `new` 一个页面对象，跨两步交互的状态
  （如转账的转出账户）必须挂在 `MainActivity` 上，否则「点完第一步就没了」
- **坐标别靠截图目测**：用 `uiautomator dump` 取 `bounds` 再点，最好直接按文本找节点
- **文案**：所有用户可见文本按 `docs/COPY_STYLE.md`（去人称、术语化、中英句数对应）

## 验收基线（别让这些数字变差）

```
tools/test_ledger.ps1        29 passed, 0 failed
tools/verify_migration.py    683 条，逐月 diff = 0，unbalanced none
tools/verify_transfer.ps1    12 checks（单轮）/ 24 checks（+ 反向还原）
SelfTest（真机）              9 项 PASS，visible = 总条数 − 红字对数
```
