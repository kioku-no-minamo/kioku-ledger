# Kioku Ledger · 简版交接

> 只讲「现在在哪、还差什么、怎么起步」。完整历史 / 坑 / 发布流程见 [docs/HANDOFF.md](docs/HANDOFF.md)；共享设计内核见 [shared/README.md](shared/README.md)。

## 现状（2026-12-22）

- 当前发布 **v3.95 / versionCode 109**（tag `v3.95`，发布提交 `83a0284`）；schema **17**；APK `KiokuLedger-3.95.apk`（11,759,958 bytes，SHA-256 `10375ACE…4463437`）。
- `github` / `aliyun` / `termux` 三个 remote 的 `main` 与 tag 已推送。
- 设计内核：[kioku-design](https://github.com/kioku-no-minamo/kioku-design) **v0.1.1**，以 git submodule 挂在 `shared/`；只含纯 Kotlin（`Type.kt` / `Tokens.kt` / `Appearance.kt` / `Colors.kt` / `Spring.kt`）与风格文档，无 Android 依赖、无 Gradle。
- Ledger 侧只剩 Android 适配：`Palette.kt` 的 `AppTheme`（Dynamic Color 读取 + 分类色）、`MotionSpec` / `SpringValue` 与全部 View。
- 真机已装 3.95；English / 深色 / 外观默认（Dynamic · Follow system · Kioku · AMOLED off）；数据 919 entries / 1838 postings 未变。
- 本次只在 `shared/` 增加文档（`INTAKE_STYLE.md`）与更新 submodule 指针，**无代码 / APK 变化**。

## 重要未做

1. **kioku-intake 还没接共享内核**（当前环境没有该仓库）。下一步：在 intake 挂同一 `kioku-design` submodule，编译 `shared/src/**/*.kt`，按 [shared/docs/INTAKE_STYLE.md](shared/docs/INTAKE_STYLE.md) 实现界面。
2. **Android UI 组件层不共享**：按钮、卡片、输入框、对话框、图表等仍要 intake 按同一套 token / 规范自己实现；重复多了再抽 Android UI 库。
3. **导入体系的两个旧缺口**：
   - 旧 JSON 备份 / 恢复不携带 schema 17 UID；恢复后再导入 Kioku ZIP，已导入去重可能失效。
   - Kioku ZIP 预览只能整笔排除，不能逐笔编辑；多腿 / 拆分类凭证需导入后在凭证编辑器修改。
4. 小尾巴：`Tokens.kt` 仍带少量账本专用图表 / 面板尺寸 token；后续可拆，不影响使用。

## 起步

```powershell
git submodule update --init --recursive
.\build.ps1
.\tools\test_ledger.ps1            # 490
.\shared\tools\test_design.ps1     # 29
```

- 设计 / 文案规范：[shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) · [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md)
- 给 intake agent 的风格约束：[shared/docs/INTAKE_STYLE.md](shared/docs/INTAKE_STYLE.md)
- 更细的交接（坑、模块、发布流程）：[docs/HANDOFF.md](docs/HANDOFF.md)
