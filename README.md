# Coinbook · 记账本

一个极简的**纯本地**记账 Android App，用 Kotlin 写成，**不需要 Gradle**，在 Termux 里几条命令就能编译出 APK。

> A tiny offline ledger for Android, written in Kotlin — built with a hand-rolled
> `aapt2 → kotlinc → d8 → apksigner` toolchain instead of Gradle.

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/version-1.2-6750A4)
![license](https://img.shields.io/badge/license-TBD-lightgrey)

---

## 功能

| 分类 | 内容 |
| --- | --- |
| 记账 | 支出 / 收入两种类型，8 个支出分类（餐饮、交通、购物、娱乐、居家、健康、学习、其他）与 4 个收入分类（工资、奖金、理财、其他），金额、日期、备注齐全 |
| 管理 | 点记录即可编辑，长按删除，月度切换（‹ ›） |
| 首页 | 本月支出大字汇总、收入 / 结余、预算进度条（超支变红）、按天分组的最近记录 |
| 统计 | 环形占比图（自绘 Canvas）、分类金额与百分比、近 6 个月支出柱状趋势、日均支出与笔数 |
| 预算 | 每月一个预算额度，进度条 + 剩余/超支提示，填 0 即关闭 |
| 数据 | 一键导出 CSV（走系统「保存到」文件选择器，**不需要存储权限**），一键清空 |
| 导入 | 兼容 Sprouts 的 CSV 导入，自动识别编码/分隔符，按出现次数去重（重复导入幂等） |
| 同步 | WebDAV 双向同步：按修改时间取新、删除用墓碑（90 天）防旧设备复活，目录缺失自动 MKCOL |
| 界面 | Material You 风格：动态取色（Android 12+ 读系统主题色，低版本回退紫色）、圆角卡片、底部导航 + FAB、自动深色模式 |
| 图标 | 自适应图标（adaptive icon）：渐变背景 + 硬币前景；另含 Android 13+ 单色主题图标（monochrome） |
| 语言 | 中文 / English 应用内实时切换（`recreate()` 生效） |

## 版本记录

当前版本 **1.2**（versionCode 3）。完整记录见 [CHANGELOG.md](CHANGELOG.md)，App 内「设置 → 关于 → 更新日志」也能看到。

| 版本 | code | 主要内容 |
| --- | --- | --- |
| 1.2 | 3 | CSV 兼容 Sprouts 格式（导入/导出）、WebDAV 双向同步（墓碑防复活）、MKCOL 自动建目录 |
| 1.1 | 2 | 弹窗与日历改造为 Material You；修复保存按钮高度、深色切换不刷新、日历格子不显示；新增应用内更新日志 |
| 1.0 | 1 | 首个版本：记账 / 分类 / 预算 / 统计图表 / CSV 导出 / 中英双语 / 自适应图标 |

发版流程（就三步）：

1. `AndroidManifest.xml` 改 `android:versionCode` 和 `android:versionName`
2. 在 `CHANGELOG.md` 和 `Changelog.kt` 各加一条
3. `./build.sh` → 产出 `Coinbook-<versionName>.apk`

## 环境要求

只用 Termux 里现成的东西：

```bash
pkg install openjdk-21 kotlin aapt2 d8 zipalign zip unzip
# 还需要 Android SDK：platforms/android-35/android.jar
#                     build-tools（apksigner、zipalign、d8）
```

本项目在下面这套组合上验证通过：

- Termux + `aarch64` (arm64-v8a)
- OpenJDK 21.0.13、Kotlin 2.4.21（`kotlinc`）
- Termux 版 `aapt2`（2.20-android-16.0.0_r4，原生 arm64 二进制）
- `build-tools/35.0.0` 的 `apksigner` + `d8`（Java 实现，可跨架构运行）
- `platforms/android-35/android.jar`

> 注意：Termux 里 `$HOME/android-sdk/build-tools/*/aapt2`、`dexdump` 是 x86_64
> 二进制，执行会报 `Exec format error`。所以脚本里用的是 **Termux 仓库自带的原生
> `aapt2`**，别改成 SDK 里那个。

## 构建

```bash
cd ~/workspace/coinbook
./build.sh
```

产物：`./Coinbook-<versionName>.apk`，例如当前为 `Coinbook-1.1.apk`（约 700 KB，debug 签名）。
输出文件名和 `versionName` 都直接取自 `AndroidManifest.xml`，改一处即可。

## 安装 / 调试

```bash
adb install -r Coinbook-1.0.apk
adb shell am start -n dev.m.coinbook/.MainActivity
adb logcat -s AndroidRuntime | grep coinbook     # 看崩溃
```

有 root 的话也可以：

```bash
su -c "pm install -r $(pwd)/Coinbook-1.0.apk"
```

## 为什么不用 Gradle

不是因为讨厌 Gradle，而是这个项目的约束就是「手机本地、离线、可重复」：

- **零依赖解析**：全程不联网，不需要 AGP、AndroidX、Kotlin 插件那一堆坐标
- **秒级构建**：21 个 class 编译到 dex，整条链几秒钟跑完
- **透明**：每一步做什么、用了哪个工具，全在 `build.sh` 的 80 行里
- 代价：不能用 AndroidX / Compose / 第三方库；UI 全部用 framework 的 View 手写

另一个副作用是**弹窗**：框架的 `AlertDialog` 跟随 `Theme.Material` 的 `alertDialogTheme`，
出来是方角灰底 + 旧式文本按钮，跟运行时算出的 `Colors` 完全不搭；
`DatePickerDialog` 同理。没有 AndroidX 的 `MaterialAlertDialogBuilder` 可用，
所以对话框和日历都是自己用 `LinearLayout` 拼的（`Dialogs.kt` / `DatePicker.kt`），
好处是样式和 App 内部完全统一，代价是没有系统级的无障碍语义。

如果哪天要加依赖，正确的做法还是迁回 Gradle —— 那时 `app/src/main` 这套目录结构可以原样复用。

## 构建流程

`build.sh` 做的事，按顺序：

| 步骤 | 命令 | 作用 |
| --- | --- | --- |
| 1 | `aapt2 compile` | 把 `res/**/*.xml` 编译成 `.flat` 资源中间产物 |
| 2 | `aapt2 link` | 链接资源 + Manifest，生成未签名 APK，同时输出 `R.java` |
| 3 | `javac` | 编译 `R.java` 成 class（Kotlin 需要它来引用资源） |
| 4 | `kotlinc` | 编译全部 `.kt`，`-classpath` 挂上 `android.jar` 和 R |
| 5 | `d8` | 我们的 class + `kotlin-stdlib.jar` 一起转成 `classes.dex` |
| 6 | `zip` | 把 `classes.dex` 塞进 APK |
| 7 | `zipalign` | 4 字节对齐（否则部分系统装不上） |
| 8 | `apksigner` | 用 debug keystore 签名并校验 |

**关键点**：`kotlin-stdlib.jar` 必须一起进 dex，否则运行时会 `NoClassDefFoundError: kotlin.jvm.internal.Intrinsics`。脚本里已经处理了。

## 项目结构

```
coinbook/
├── build.sh                        # 构建脚本（80 行，无 Gradle）
├── .gitignore                      # 忽略 build/、*.apk、preview/*.png
├── .gitattributes                  # 统一换行符（LF）
├── README.md
├── Coinbook-1.1.apk                # 构建产物（文件名跟随 versionName）
├── CHANGELOG.md                    # 更新日志（应用内也会显示）
├── preview/                        # 图标预览渲染（SVG/PNG，不打进 APK）
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/dev/m/coinbook/
    │   ├── AppInfo.kt              # 版本信息
    │   ├── Model.kt                # Record 数据模型 + mergeRecords（纯逻辑，可单测）
    │   ├── SproutsCsv.kt           # Sprouts 格式的 CSV 读写与分类映射
    │   ├── Sync.kt                 # WebDAV 客户端（GET/PUT/裸 socket MKCOL）+ 同步编排
    │   ├── MainActivity.kt         # 全部页面：首页/统计/设置/记账表单
    │   ├── Palette.kt              # Material You 色板：种子色相 → 全套色调
    │   ├── Changelog.kt           # 更新日志数据（中英双语条目）
    │   ├── Dialogs.kt             # 手搓的 M3 对话框（圆角 + 主色文字按钮）
    │   ├── DatePicker.kt          # 手搓的 M3 日历选择器（替代 DatePickerDialog）
    │   ├── Store.kt                # 数据层：JSON 持久化 + 偏好设置
    │   ├── Ui.kt                   # 通用组件 + 自绘 BarView/DonutView/TrendView
    │   └── L.kt                    # 中英文案表
    └── res/
        ├── drawable/               # 前景 / 背景 / 单色三个图标层 + 导航图标（vector）
        ├── mipmap-anydpi-v26/      # 自适应图标描述（adaptive-icon）
        ├── values/                 # 浅色主题 + app_name
        └── values-night/           # 深色主题
```

代码量约 2900 行，其中 `MainActivity.kt` 一个人扛了四个页面（约 1300 行）—— 对这个体量来说比拆四个 Fragment 更好读，但如果要继续长功能，应该先按页面拆开。

## 界面实现

没有 AndroidX/Compose，全部是 framework View 手工拼装：

- **色板**：`Palette.kt` 用一个种子色相推导全套色调。Android 12+ 会先尝试读
  `android.R.color.system_accent1_200` 取系统主题色相（跟随壁纸），失败则回退紫色 `262f`
- **圆角/涟漪**：`Ui.kt` 里的 `roundBg()` / `rippleBg()` 生成 `GradientDrawable` 和 `RippleDrawable`
- **图表**：`BarView`、`DonutView`、`TrendView` 都是 `onDraw` 里直接画 Canvas，不引图表库
- **对话框**：`Dialogs.kt` 的 `MdDialog`，28dp 圆角 + surfaceHigh + 主色文字按钮，支持单选列表
- **日历**：`DatePicker.kt` 的 `MiniDatePicker`，跟随系统 locale 决定每周起始日
- **深浅色**：读 `Configuration.uiMode`，Manifest 里**不能**声明 `uiMode` 为
  `configChanges`（否则系统切主题时页面不重建、颜色是旧的）

## 数据与隐私

- 记录存在**应用私有目录** `files/records.json`，纯文本 JSON，可直接拷走
- 设置（语言、货币、预算）在 `SharedPreferences("coinbook")`
- 权限只有 `INTERNET`（仅用于你主动配置的 WebDAV 同步）；没有存储权限、没有统计 SDK
- 默认完全离线：不配置 WebDAV 就永远不会发任何网络请求
- 卸载 App 数据即消失，重要数据请定期导出 CSV

### CSV 格式

与 **Sprouts** 记账 App 的导出格式完全兼容，两边可以互导：

- **UTF-16LE + BOM**，**制表符**分隔，**LF** 换行
- 19 列固定表头：`Type / Currency / Amount / Currency rate / Project / Category / Parent Category / Account / Payment account / Account receivable / Merchant / Address / Date time / Tags / Author / Note / Image 1~3`
- 金额列带符号和货币符号：支出 `-¥14.90`，收入 `¥12000.00`
- 导入时：`Transfer` 行跳过；分类按关键词映射（餐饮/交通/购物/…中英词表），认不出来归「其他」；
  备注为空时用 `Merchant` 兜底；`Author` 列（Sprouts 里常是乱码）不参与解析

导入**不去重掉真实重复**：同一天、同金额、同分类、同备注的多笔记录会按「第几次出现」逐条比对，
所以「一天买两杯同样的奶茶」不会被吃掉；而重复导入同一个文件是幂等的。

### WebDAV 同步

`设置 → WebDAV 同步` 填地址（如 `https://dav.example.com/coinbook.json`）、账号、密码，点「立即同步」。

- 单文件同步：整包 JSON（含墓碑），不是增量协议 —— 数据量在万级以内足够
- 合并：同一 `id` 取 `updatedAt` 较新者；时间相同时墓碑优先
- 删除：打 `deleted: true` 墓碑并保留 90 天，之后清理。这样离线设备重连也不会把删除的记录拉回来
- 目录不存在（404/409）时自动逐级 `MKCOL`
- 账号密码以 Basic 认证发送，密码明文存 `SharedPreferences`；**建议用配了 HTTPS 的 WebDAV，别用裸 http 公网地址**

联调时可以用仓库里的最小 WebDAV 服务（只实现 GET/PUT/MKCOL/PROPFIND + Basic 认证）：

```bash
python3 tools/davserver.py 8765      # 账号 u / p，根目录 ~/davroot
# App 里填 http://127.0.0.1:8765/dav/coinbook.json
```

## 自定义

**改分类**：`L.kt` 里的 `EXPENSE_CATS` / `INCOME_CATS`（key → emoji），中文名在 `zh` 表加 `cat_xxx`，英文名在 `eng` 表加同名 key；颜色在 `Palette.kt` 的 `CAT_HUE` 里给个色相即可。

**改配色**：`Palette.kt` 的 `AppTheme.of()`，所有颜色都由一个种子色相 + 饱和度/明度推导。想让 App 固定某个主题色，把 `seedHue()` 的返回值改掉（默认 `262f` 是紫色）。

**改默认货币**：`Store.kt` 里 `currency` 的默认值 `"¥"`。

**改图标**：三层结构，在 `res/drawable/` 里分别改
`ic_launcher_foreground.xml`（前景，内容须留在中心 66dp 安全区内）、
`ic_launcher_background.xml`（背景，可换渐变色）、
`ic_launcher_monochrome.xml`（Android 13+ 主题图标，纯描边，系统会统一着色）。
改完可以用 `preview/` 里的方式检查：

```bash
rsvg-convert -w 432 -h 432 preview/icon_safezone.svg -o preview/icon_safezone.png
```

安全区参考图里青色虚线是 66dp 安全区（r=33），红色是启动器最大裁切（r=36）。

**改包名**：`AndroidManifest.xml` 的 `package`、源码的 `package dev.m.coinbook`、`build.sh` 里检查的 `classes/dev/m/coinbook/` 路径，三处要一起改。

## 版本控制

**远端**：两个，都是裸仓库。

| 名称 | 地址 | 角色 |
| --- | --- | --- |
| `origin` | `git@8.133.191.135:/home/git/repositories/coinbook.git` | VPS，主远端 |
| `backup` | `../remotes/coinbook.git` | 本机裸仓库，离线备份 |

```bash
git push              # 推 VPS（origin）
git push --tags       # 推版本标签
git push backup       # 再推一份本机备份
```

服务器侧仓库由 `git` 用户持有（`/home/git/repositories/coinbook.git`，属主 `git:git`），
本机 `admin` 对该目录没有权限，所以推送只能走 `git@` 账号。

**密钥坑**：这台设备的默认密钥 `id_ed25519` 没登记在服务器上，实际可用的是
`~/.ssh/id_ed25519_rikka_hub`。git 只认 `core.sshCommand`——**不支持**
`remote.<name>.sshCommand`（设了会被静默忽略，然后推送时莫名其妙地 Permission denied），
所以本仓库里配置了：

```bash
git config core.sshCommand "ssh -i ~/.ssh/id_ed25519_rikka_hub -o IdentitiesOnly=yes"
```

这是仓库级配置，**不会随 clone 带走**。换机器后要么重设，要么用环境变量：

```bash
GIT_SSH_COMMAND="ssh -i ~/.ssh/id_ed25519_rikka_hub" \
  git clone git@8.133.191.135:/home/git/repositories/coinbook.git
```

**提交信息**用中文 + 前缀，一条提交做一件事：

| 前缀 | 用途 | 示例 |
| --- | --- | --- |
| `feat:` | 新功能 | `feat: 记账页分类支持横滑` |
| `fix:` | 修 bug | `fix: 日历格子宽度塌成 0` |
| `ui:` | 纯界面/样式调整 | `ui: 弹窗改用 surfaceHigh 容器` |
| `docs:` | 文档 | `docs: 补充构建链说明` |
| `chore:` | 构建、版本号、依赖 | `chore: 版本号 1.1 (2)` |

**发版流程**（和 `CHANGELOG.md` 对齐）：

```bash
# 1. 改 Manifest 的 versionCode / versionName
# 2. CHANGELOG.md 和 Changelog.kt 各加一条
./build.sh                                   # 3. 出包并装机自测
git commit -am "chore: 版本号 1.2 (3)"        # 4. 提交
git tag -a v1.2 -m "1.2：<一句话小结>"         # 5. 打标签（与 versionName 一致）
git push && git push --tags                  # 6. 推送
```

标签名与 `versionName` 保持一致（`v1.1` ↔ `1.1`），这样 `git tag` 列表就是发版历史。

## 已知限制

- 用的是 `~/.android/debug.keystore` 签名，**只能自己装**；要分发需自建 keystore 并妥善保管
- 没有备份/恢复、没有多账本、没有周期账（房租这类固定支出要手动记）
- 数字键盘是系统输入法，没有自绘九宫格；分类是固定表，不能在 App 内增删
- 对话框与日历是手写组件，行为正确但没有 Material Components 那套完整无障碍语义
- `Changelog.kt` 与 `CHANGELOG.md` 是两份独立文案，发版时需要手动同步

- WebDAV 密码明文存 `SharedPreferences`（仅本机私有目录）；同步仅支持整包，无增量协议
- CSV 导出时「时间」取自记录 id；导入的历史数据无真实时刻，统一写 `00:00`
- 同步冲突是「时间新者胜」，没有逐字段合并或冲突提示界面

## Roadmap

- [ ] 记账页自绘数字键盘（单手输入更快，避免输入法遮挡）
- [ ] 周期记账 / 固定支出模板
- [ ] 多账本、按标签筛选
- [ ] 分类自定义排序与隐藏
- [ ] 桌面小组件（本月支出 + 预算进度）

## License

尚未添加开源协议。如需公开，建议补一个 [MIT](https://choosealicense.com/licenses/mit/)。
