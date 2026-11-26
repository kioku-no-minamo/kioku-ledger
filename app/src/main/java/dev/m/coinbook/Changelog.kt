package dev.m.coinbook

/** 应用内更新日志：每条带中英双语文案，跟随界面语言切换。 */
object Changelog {

    class Item(private val zh: String, private val en: String) {
        fun text(): String = if (L.lang == "en") en else zh
    }

    class Entry(val version: String, val date: String, val items: List<Item>)

    private fun i(zh: String, en: String) = Item(zh, en)

    val entries: List<Entry> = listOf(
        Entry("1.2", "2026-11-26", listOf(
            i(
                "CSV 导入/导出改为兼容 Sprouts 格式（UTF-16LE、制表符、19 列），两边可以互导",
                "CSV import/export now compatible with Sprouts (UTF-16LE, tab-separated, 19 columns)"
            ),
            i(
                "新增 WebDAV 双向同步：按修改时间取新，删除用墓碑防止旧设备复活",
                "New two-way WebDAV sync: newest wins, deletions use tombstones so stale devices can't resurrect them"
            ),
            i(
                "服务器目录不存在时自动 MKCOL 建目录（裸 socket 实现，绕开 HttpURLConnection 的方法限制）",
                "Auto-creates missing folders via MKCOL (raw socket, bypassing HttpURLConnection's method whitelist)"
            ),
            i(
                "修复导入时误吞真实重复记录：改为按出现次数去重，重复导入仍幂等",
                "Fixed import dropping real duplicate entries: dedupe by occurrence count, still idempotent on re-import"
            ),
            i(
                "记录新增修改时间与删除标记，老数据自动迁移",
                "Records gained updatedAt/deleted fields; existing data migrates automatically"
            )
        )),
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
