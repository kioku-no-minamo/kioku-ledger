# 更新日志

版本号规则：`versionName` 采用 `MAJOR.MINOR`，每次发布 `versionCode` +1。

## [1.1] — 2026-11-26 · versionCode 2

### 新增

- **自绘日历选择器**（`DatePicker.kt`）：替换系统 `DatePickerDialog`。原版是方角灰底 + 大写 `CANCEL/OK`，与 App 的 Material You 风格割裂；新版为 28dp 圆角、主色圆形高亮选中日、‹ › 切换月份，并按系统 locale 决定每周从周几开始
- **应用内更新日志**：设置 → 关于 → 更新日志，可查看各版本改动，中英双语随界面语言切换

### 变更

- **全部弹窗改为 Material You 样式**（`Dialogs.kt`）：28dp 圆角、surfaceHigh 色调容器、21sp 标题、圆角填充输入框、主色文字按钮；删除/清空等危险操作用 error 红色
- 语言、货币选择改为带 ✓ 的单选列表
- 深色模式下 `surfaceContainer` / `surfaceHigh` 提亮约一档，改善卡片与背景的层次

### 修复

- 修复保存按钮高度被压成一行文字的问题（`addView` 传入的 `WRAP` 覆盖了按钮自身的 52dp 高度）
- 修复系统切换深/浅色后界面颜色不刷新的问题（`configChanges` 声明了 `uiMode` 却未处理，改为让 Activity 重建）
- 修复日历格子宽度塌成 0 不显示的问题（`gridBox` 漏设 `orientation = VERTICAL`）
- 修复「关于」页版本号与 Manifest 可能不一致的问题，改为运行时从 `PackageManager` 读取

## [1.0] — 2026-11-26 · versionCode 1

### 新增

- 首个版本：支出/收入记账，8 个支出分类 + 4 个收入分类
- 首页：本月支出汇总、收入/结余、按月切换、按天分组的账单列表
- 月度预算：进度条 + 剩余/超支提示，填 0 关闭
- 统计：分类环形图（自绘 Canvas）、分类占比、近 6 个月柱状趋势、日均支出
- CSV 导出（走系统「保存到」，无需存储权限）、中英双语切换、自动深色模式
- Material You 风格：动态取色（Android 12+ 读系统主题色）、圆角卡片、底部导航 + FAB
- 自适应图标：渐变背景 + 硬币前景 + Android 13 单色主题图标
