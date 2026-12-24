# 构建、测试与部署

Kioku Ledger 不使用 Gradle、AndroidX 或 Compose。`build.ps1`（Windows）与
`build.sh`（Termux / 设备本地）是同一条构建链的两份实现：
资源编译 → link → `javac(R.java)` → `kotlinc` → `d8` → 打包 → `zipalign` → `apksigner`。

## 0. 先初始化共享设计内核

```bash
git submodule update --init --recursive
```

`shared/` 指向 [kioku-design](https://github.com/kioku-no-minamo/kioku-design)
（当前 v0.1.1）。源码编译包含 `app/src/main/java` 和 `shared/src` 的 Kotlin 文件；
缺 submodule 时构建会直接报错。

## 1. Windows

```powershell
cd kioku-ledger
.\build.ps1
.\build.ps1 -KeepWork    # 保留 build/ 中间产物
```

默认工具链位于 `C:\ProgramData\kioku-ledger-toolchain`，本机使用：

- `kotlinc`（Kotlin 2.x）+ `kotlin-stdlib.jar`
- Android SDK `platforms/android-37.0/android.jar`
- build-tools `36.0.0`（`aapt2` / `d8` / `zipalign` / `apksigner`）
- 与真机已安装包相同的 debug keystore

可用环境变量覆盖：`KIOKU_TOOLCHAIN`、`ANDROID_SDK_ROOT` / `ANDROID_HOME`、
`ANDROID_PLATFORM`、`ANDROID_BUILD_TOOLS`。产物为仓库根目录的
`KiokuLedger-<versionName>.apk`（当前约 11.5 MiB）。

签名必须与设备上已安装的包一致，否则 `adb install -r` 会报
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`；发版换签名需先卸载旧包（会丢本机数据，先备份）。

## 2. Termux / 设备本地

```bash
pkg install openjdk-21 kotlin aapt2 d8 zipalign zip unzip
# 需要 Android SDK: platforms/android-35/android.jar + build-tools 35.0.0
cd ~/workspace/kioku-ledger
./build.sh
```

Termux 需使用其自带的原生 arm64 `aapt2`；Android SDK 中的 x86_64 `aapt2`
在手机上是 `Exec format error`。`build.sh` 的默认 SDK 路径是 `$HOME/android-sdk`。

## 3. 测试与静态守卫

在仓库根目录运行（Windows 工具链示例）：

```powershell
.\tools\test_ledger.ps1        # 纯 JVM 逻辑断言（含共享设计内核）
.\shared\tools\test_design.ps1 # kioku-design 独立测试
.\tools\table_parser_test.ps1  # 导入表格解析
python tools/check_i18n.py     # zh / en / ja / es / la 五表齐平 + 占位符一致
python tools/check_m3e.py      # M3E 规范与许可文件存在性
python tools/check_fonts.py    # CJK 主字体 / fallback / Mincho 子集覆盖
.\build.ps1
git diff --check
```

`tools/test_ledger.ps1` 的源清单需包含它测试的纯逻辑文件与 `tools/LedgerTest.kt`；
新增纯逻辑后把源文件加入清单。`tools/check_i18n.py` 会使用代码里的 `L.t("…")`
反查五张文案表，`tools/check_fonts.py` 会读 `L.kt` / `LJp.kt` / `LEspanol.kt` /
`LLa.kt` 与 `Changelog.kt`。**加了新 key 或新 CJK 文案必须重新跑这两个守卫。**

`tools/verify_smoke.ps1` 是按用户要求暂停的旧冒烟脚本，不要把它当当前测试入口。
`tools/verify_transfer.ps1` 只做过编译级维护，未作为发布门禁。

## 4. 安装到设备

```powershell
adb install -r KiokuLedger-3.95.apk
# 或使用本地部署助手（构建 / 安装 / 启动 / 截图）
.\deploy.ps1
.\deploy.ps1 -SkipBuild -NoShot
```

`deploy.ps1` 的 SSH / adb 地址通过本机参数提供，不写进公开文档。安装后用
`adb shell uiautomator dump` 或截图检查当前语言、数据基线与返回链；不要清数据或
打印 WebDAV 密码。设备亮度 / IME / 分辨率等属于本机状态，记录到内部验证日志即可。

## 5. 构建产物与仓库卫生

- 根目录 `KiokuLedger-*.apk`、`build/`、`shots/deploy.png` 是 ignored 产物；
  `KiokuLedger-3.95.apk.idsig` 等临时签名文件也不要提交。
- `legal/` 仅存第三方许可原文（Apache-2.0 / OFL-1.1）；项目自身许可是根 `LICENSE`
  （MIT）。不要把第三方许可放进根 `licenses/` 或 `LICENSES/`，否则 GitHub 会把它
  识别为仓库级第二许可证。
- `shared/` 的改动要先在 `kioku-design` 提交、push、tag，再更新 ledger 的 gitlink。
