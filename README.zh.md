[English](README.md) | **简体中文** | [日本語](README.ja.md) | [Español](README.es.md) | [Latina](README.la.md)

# Kioku Ledger · 記憶の水面

Kioku Ledger 是一款本地优先、**严格复式记账**的 Android 账本应用。界面使用 Kotlin
编写，采用手工打造的 Views —— **不使用 Gradle、不使用 AndroidX、不使用 Compose** ——
整个应用由一套小巧、透明的 `build.sh` / `build.ps1` 流程完成构建。

- 测试设备：OnePlus 15T (PLZ110) / Android 16
- Android 8.0+（`minSdk 26`、`targetSdk 36`）· 包名 `com.kiokunominamo.ledger`
- 每张凭证都借贷平衡；账本、报表、导入与 CSV 导出共用同一套会计模型
- 默认离线：只有在你显式配置 WebDAV 同步或点击获取汇率时才会访问网络
- 中文 / 英文 / 日文 / 西班牙文界面（外加一个拉丁文彩蛋），自定义 M3 Expressive 设计系统

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/latest%20tag-3.95-6750A4)
![license](https://img.shields.io/badge/license-MIT-2EA44F)

> **当前 `main`** 包含尚未发布的 schema 18 信用卡模型、WebDAV 首次同步修复、预测性返回支持、
> 完整的西班牙文界面、实验性离线 AI 账单导入和焕新的多语言文档。最新标记版本为 **v3.95**（versionCode 109，schema 17）。
> 详见 [CHANGELOG.md](CHANGELOG.md)。

## 功能

| 能力 | 作用 |
| :--- | :--- |
| 复式记账 | 支出、收入、转账、期初余额、退款与手续费凭证；严格的借贷平衡校验，删除时采用仅追加的冲销分录 |
| 账户与分类 | 普通 / 信用卡 / 应收 / 应付 / 其他账户分组；自定义分类树（支持一级子分类）；可重新排序与隐藏；每个账户可单独设置币种 |
| 信用卡（schema 18，未发布） | `Credit card` 是支付工具分组，具有固定的信用方向；报表性质由各账户的余额派生——欠款计入负债，溢缴款计入资产 |
| 拆分凭证 | 将简单表单拆分为多条分录；每条分录可单独设置账户、金额、借方/贷方、币种与汇率；实时校验借贷平衡。从拆分返回时，回到原来的单条分录草稿 |
| 首页与日历 | 月度支出主卡片、收入、结余、分类预算、可展开的月历（含每日净额）、日期选择与最近凭证 |
| 搜索与筛选 | 独立搜索页：备注（含优惠 / 退款备注），以及日期、类型、账户、分类、项目、商户、标签与金额等可重复叠加的 AND 条件；结果覆盖所有月份，并可打开任意凭证 |
| 统计 | 月 / 周 / 年 / 自定义区间；分类、趋势、桑基图、弦图、热力图与径向柱状图；每张图表和图例都可下钻到对应凭证 |
| 报表 | 净资产、试算平衡、会计等式校验、按账户类型与币种的余额、完整凭证流水与回收站 |
| 预算与周期记账 | 按分类设置月度预算；按月 / 周 / 双周 / 年 / 工作日规则（中国节假日），支持暂停、分期次数与补记入账 |
| 导入与导出 | 无损 Kioku CSV 包（`.zip`）、兼容 Sprouts 的 CSV、支付宝 CSV 与微信 XLSX；支持可编辑预览、账户映射、去重与导入前备份 |
| AI 账单导入（实验性） | 复制按需注入本地上下文的提示词给外部模型，再通过分享、剪贴板或 `.json` / `.txt` 文件带回 JSON。严格逐条校验与草稿预览：合法记录可微调并一次性导入；被拒记录显示原因，可「去手动填写」并预填合法字段。v1 仅本位币，不自动新建实体 |
| 备份与 WebDAV | 本地快照，可预览 / 恢复；整文件 JSON WebDAV 同步，含 90 天墓碑记录、可重试的 MKCOL 父目录创建，且不会盲目覆盖不兼容的远端数据 |
| 外观 | 七种主题种子色、Material You 动态取色、浅色 / 深色 / 跟随系统模式与 AMOLED 深色表面；偏好设置仅保存在设备本地 |
| 主屏幕小组件 | 3×2 月度支出 + 预算进度小组件，跟随主题、颜色模式与应用语言 |
| Android 导航 | 预测性返回（`OnBackInvokedDispatcher`）配合统一的返回策略：底部面板 → 对话框 → 内置键盘 → 拆分回到单条 → 编辑器 → 次级面板/页面 → 首页 → 退出 |
| 设计与无障碍 | 强制采用 M3 Expressive 设计系统、弹簧动效、大尺寸触控目标、主要控件的内容描述、可缩放字体 |
| 本地化 | 简体中文 / English / 日本語 / Español 以及 Latina 彩蛋；跟随系统语言，也可在设置中选择 |

## 快速开始

```bash
git clone --recurse-submodules https://github.com/kioku-no-minamo/kioku-ledger.git
cd kioku-ledger

./build.ps1       # Windows
# or
./build.sh        # Termux / Android device

adb install -r KiokuLedger-3.95.apk
```

设计核心位于 [kioku-design](https://github.com/kioku-no-minamo/kioku-design) 子模块（`shared/`，当前为 v0.1.1）。
全新克隆必须包含该子模块；已有克隆可运行 `git submodule update --init --recursive`。

构建工具链、测试命令与 Termux 说明见 [docs/BUILDING.md](docs/BUILDING.md)。
项目不依赖任何第三方运行时库，也不会下载 Gradle。

## 文档

完整索引见 [docs/README.md](docs/README.md)。核心文档目前以简体中文撰写。

| 文档 | 内容 |
| :--- | :--- |
| [docs/HANDOFF.md](docs/HANDOFF.md) | 当前工程状态、架构、会计不变量、模块地图与常见陷阱 |
| [docs/BUILDING.md](docs/BUILDING.md) | Windows / Termux 构建、工具链要求、APK 签名、测试与设备部署 |
| [docs/DATA_AND_PRIVACY.md](docs/DATA_AND_PRIVACY.md) | schema 18、信用卡模型、复式记账规则、导入 / 导出、WebDAV、隐私与局限 |
| [docs/AI_IMPORT.md](docs/AI_IMPORT.md) | 实验性离线 AI 账单导入：提示词构建、严格 JSON 协议、逐条校验、草稿预览、手动补全与限制 |
| [docs/READING_TABLES.md](docs/READING_TABLES.md) | 维度搜索使用的离线拼音 / 罗马字读音表，附来源与许可 |
| [CHANGELOG.md](CHANGELOG.md) | 发布历史，以及未发布的 schema 18 / WebDAV / 返回键 / 西班牙文工作 |
| [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) | 共享的 M3 Expressive 设计规范 |
| [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md) | 界面文案风格 |

## 项目结构

```text
kioku-ledger/
├── README*.md                 英文索引 + 中文 / 日本語 / Español / Latina 译本
├── LICENSE                    MIT — 适用于 Kioku Ledger 自有代码
├── legal/                     仅第三方许可文本（Apache-2.0、OFL-1.1）
├── THIRD_PARTY_NOTICES.md     组件级署名与修改说明
├── CHANGELOG.md               完整发布历史
├── build.sh / build.ps1       不使用 Gradle 的 APK 构建
├── deploy.ps1                 本地构建 / 安装 / 启动辅助脚本
├── shared/                    git 子模块 → kioku-design v0.1.1（纯 Kotlin 设计核心 + 文档）
├── docs/                      当前手册、构建指南、数据/隐私说明、读音表
├── tools/                     纯 JVM 测试、i18n / M3E / 字体校验、字体子集化、图标获取、开发用 WebDAV 服务器
├── preview/                   Kioku Drop 启动器图标预览
├── shots/                     近期 UI 验证的参考截图
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/   单 Activity 应用：MainActivity + 视图/页面类
    └── res/                             手工构建的 M3 资源、字体、矢量图标、小组件、声明
```

## 更新日志

近期版本；完整历史与详细验证记录见 [CHANGELOG.md](CHANGELOG.md)。

| 版本 | 亮点 |
| :--- | :--- |
| main（未发布） | **Schema 18 信用卡模型**、WebDAV 首次同步修复、Android 预测性返回、**西班牙文界面**、多语言 README、文档 / 许可元数据清理 |
| 3.95 | 设计核心拆分至 `kioku-design` 子模块；界面无变化 |
| 3.94 | 外观页面：7 套主题预设、动态取色、浅色 / 深色 / 跟随系统、AMOLED 深色 |
| 3.93 | 更名为 Minamo Ledger → Kioku Ledger；内部名称、数据库与包 ID 同步更新 |
| 3.92 | 无损 Kioku CSV 包 + Sprouts / 支付宝 / 微信预览导入；schema 17 稳定 UID |
| 3.91 | 统计时间范围与自适应趋势；图表下钻；匹配凭证页 |

## 隐私声明

- Kioku Ledger **默认离线**；无广告、分析、遥测或跟踪 SDK。
  清单中唯一的权限是 `INTERNET`，仅用于你配置的 WebDAV 同步和你主动触发的汇率拉取。
- 你的账本保存在应用的私有存储中。WebDAV 凭据与偏好设置保存在应用的私有 `SharedPreferences` 中；
  WebDAV 密码以明文形式存储在设备上（未加密），因此请保护好设备，并使用应用专用密码。
- 本地备份与导出仅在明确操作时创建，并保存在应用的私有文件区域，或保存到你通过系统文件选择器指定的位置。
- 同步为整文件 JSON，并非端到端加密。请使用 HTTPS WebDAV 端点。发生冲突时以较新的时间戳为准；
  如果双方都有改动，请先导出备份。

## 开发说明

本项目由作者设计，并在 AI 编程助手的协助下实现。

- 架构、会计规则、决策逻辑、调试与发布决策：作者
- 代码、测试、文档与重构：AI 辅助，由作者审阅并验证
- 核心导航、WebDAV 同步与信用卡 UI 已在真实设备（OnePlus 15T / Android 16）上实际运行验证；其余由自动化测试覆盖

AI 是工具；责任始终由人承担。作者对正确性与数据安全负责。

## 许可

Kioku Ledger 的**自有代码与品牌资产**以 [MIT License](LICENSE) 发布。

第三方组件保留各自的许可，不在 MIT 覆盖范围内：

- **Roboto** 与 **Material Symbols Rounded** — Apache License 2.0
- **Noto Sans SC / Noto Sans JP** 与 **Noto Serif JP（Kioku Mincho 子集）** — SIL Open Font License 1.1
- **Kanjidic2（EDRDG）读音数据** — CC BY-SA 4.0；**pinyin-data / jieba** — MIT（离线名称搜索读音表）

完整文本与修改说明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与 [legal/](legal/)。
`legal/` 仅存放第三方许可文本，并非仓库级许可。离线读音表及其上游许可记录在
[READING_TABLES.md](docs/READING_TABLES.md)。

---

*最后更新：2026-12-24（v3.95 之后的 main）*
