package dev.m.coinbook

/** 应用内更新日志：每条带中英双语文案，跟随界面语言切换。 */
object Changelog {

    class Item(private val zh: String, private val en: String) {
        fun text(): String = if (L.lang == "en") en else zh
    }

    class Entry(val version: String, val date: String, val items: List<Item>)

    private fun i(zh: String, en: String) = Item(zh, en)

    val entries: List<Entry> = listOf(
        Entry("1.1", "2026-11-26", listOf(
            i(
                "全部弹窗改为 Material You 样式：28dp 圆角、色调容器、主色文字按钮，删除/清空等危险操作用红色",
                "All dialogs rebuilt in Material You style: 28dp corners, tonal surface, primary text buttons, red for destructive actions"
            ),
            i(
                "新增自绘日历选择器，替换系统 DatePickerDialog（原版是方角灰底 + 大写 CANCEL/OK）",
                "New hand-drawn calendar picker replacing the dated system DatePickerDialog"
            ),
            i(
                "修复保存按钮高度被压成一行文字的问题",
                "Fixed the Save button collapsing to a single text line"
            ),
            i(
                "修复系统切换深/浅色后界面颜色不刷新的问题",
                "Fixed UI not refreshing after switching system dark/light mode"
            ),
            i(
                "提升深色模式下卡片与背景的对比度",
                "Improved card/background contrast in dark mode"
            ),
            i(
                "新增应用内更新日志入口，关于页显示真实版本号",
                "Added in-app changelog; About now shows the real version name"
            )
        )),
        Entry("1.0", "2026-11-26", listOf(
            i(
                "首个版本：支出/收入记账、12 个分类、按天分组的账单列表",
                "First release: expense/income entries, 12 categories, day-grouped list"
            ),
            i(
                "月度预算与进度提醒、分类环形图、近 6 个月趋势",
                "Monthly budget with progress alerts, category donut chart, 6-month trend"
            ),
            i(
                "CSV 导出、中英双语切换、自动深色模式",
                "CSV export, Chinese/English toggle, automatic dark mode"
            ),
            i(
                "自适应图标：渐变背景 + 硬币前景 + 单色主题图标",
                "Adaptive icon: gradient background, coin foreground, monochrome layer"
            )
        ))
    )

    fun latest(): Entry = entries.first()
}
