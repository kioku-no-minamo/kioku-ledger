package dev.m.coinbook

import java.time.LocalDate
import java.time.YearMonth

/** 极简 i18n：中英双语，运行时切换。文案风格见 docs/COPY_STYLE.md。 */
object L {
    var lang: String = "zh"

    private fun en() = lang == "en"

    private val zh = mapOf(
        "app_name" to "记账本",
        "tab_home" to "首页",
        "tab_stats" to "统计",
        "tab_settings" to "设置",
        "subtitle" to "离线账本 · 逐笔记录",
        "expense_month" to "本月支出",
        "income_month" to "本月收入",
        "balance" to "结余",
        "budget" to "月度预算",
        "budget_left" to "剩余",
        "budget_over" to "已超支",
        "budget_hint" to "设置月度预算",
        "recent" to "最近记录",
        "no_records" to "暂无记录\n点击 + 新建记录",
        "no_records_month" to "本月暂无记录",
        "new_entry" to "新建记录",
        "edit_entry" to "编辑记录",
        "expense" to "支出",
        "income" to "收入",
        "amount" to "金额",
        "category" to "分类",
        "account" to "账户",
        "accounts" to "账户与科目",
        "subjects" to "科目",
        "transfer" to "转账",
        "transfer_to" to "转账到…",
        "transfer_from" to "转出：%1\$s · 选择转入账户",
        "opening_balance" to "期初余额",
        "opening_current" to "当前余额 %1\$s",
        "opening_hint" to "输入目标余额，差额计入权益。",
        "opening_no_change" to "余额未变",
        "opening_no_equity" to "权益科目缺失",
        "add" to "新增",
        "rename" to "重命名",
        "archive" to "归档",
        "restore" to "恢复",
        "archived" to "已归档",
        "asset" to "资产",
        "liability" to "负债",
        "equity" to "权益",
        "net_assets" to "净资产",
        "reversed" to "已冲销",
        "date" to "日期",
        "note" to "备注",
        "note_hint" to "备注（选填）",
        "save" to "保存",
        "delete" to "删除",
        "cancel" to "取消",
        "ok" to "确定",
        "saved" to "已保存",
        "deleted" to "已删除",
        "invalid_amount" to "金额无效",
        "delete_q" to "删除该记录？",
        "clear_q" to "清空全部记录？此操作不可撤销。",
        "import_csv" to "导入 CSV",
        "dav_section" to "WebDAV 同步",
        "dav_url" to "服务器地址",
        "dav_user" to "账号",
        "dav_pass" to "密码",
        "dav_sync_now" to "立即同步",
        "last_sync" to "上次同步",
        "never" to "从未",
        "not_set" to "未配置",
        "syncing" to "同步中…",
        "sync_ok" to "同步完成，合并 %1\$d 条记录",
        "sync_fail" to "同步失败",
        "no_url" to "请先配置 WebDAV 服务器地址",
        "import_ok" to "已导入 %1\$d 条记录，跳过 %2\$d 条重复",
        "import_none" to "无可导入的记录",
        "import_fail" to "导入失败",
        "import_skip_transfer" to "已跳过转账 %1\$d 条",
        "clear" to "清空数据",
        "clear_done" to "已清空",
        "export" to "导出 CSV",
        "export_title" to "选择保存位置",
        "export_done" to "已导出",
        "export_fail" to "导出失败",
        "language" to "语言 / Language",
        "currency" to "货币符号",
        "set_budget" to "设置月度预算",
        "budget_zero_tip" to "输入 0 关闭预算提醒",
        "stats_by_cat" to "分类占比",
        "stats_trend" to "近 6 个月支出",
        "stats_avg" to "日均支出",
        "stats_count" to "笔数",
        "stats_no_data" to "本月暂无支出",
        "total" to "合计",
        "about" to "关于",
        "about_text" to "一个极简的离线记账 App。\n数据仅保留于本设备。网络访问严格限于 WebDAV 同步，且仅连接已配置的服务器地址。",
        "version" to "版本",
        "changelog" to "更新日志",
        "close" to "关闭",
        "today" to "今天",
        "yesterday" to "昨天",
        "week_1" to "周一", "week_2" to "周二", "week_3" to "周三", "week_4" to "周四",
        "week_5" to "周五", "week_6" to "周六", "week_7" to "周日",
        "cat_food" to "餐饮", "cat_transport" to "交通", "cat_shopping" to "购物",
        "cat_fun" to "休闲", "cat_home" to "居住", "cat_health" to "医疗",
        "cat_edu" to "教育", "cat_other" to "其他",
        "cat_salary" to "工资", "cat_bonus" to "奖金", "cat_invest" to "理财",
        "cat_other_in" to "其他"
    )

    private val eng = mapOf(
        "app_name" to "Coinbook",
        "tab_home" to "Home",
        "tab_stats" to "Stats",
        "tab_settings" to "Settings",
        "subtitle" to "Offline ledger · per-entry records",
        "expense_month" to "Expenses this month",
        "income_month" to "Income this month",
        "balance" to "Balance",
        "budget" to "Monthly budget",
        "budget_left" to "Remaining",
        "budget_over" to "Exceeded",
        "budget_hint" to "Set monthly budget",
        "recent" to "Recent entries",
        "no_records" to "No entries yet\nTap + to create one",
        "no_records_month" to "No entries this month",
        "new_entry" to "New record",
        "edit_entry" to "Edit record",
        "expense" to "Expense",
        "income" to "Income",
        "amount" to "Amount",
        "category" to "Category",
        "account" to "Account",
        "accounts" to "Accounts & categories",
        "subjects" to "Categories",
        "transfer" to "Transfer",
        "transfer_to" to "Transfer to…",
        "transfer_from" to "From %1\$s · select a target account",
        "opening_balance" to "Opening balance",
        "opening_current" to "Current balance %1\$s",
        "opening_hint" to "Enter the target balance; the difference posts to equity.",
        "opening_no_change" to "Balance unchanged",
        "opening_no_equity" to "Missing equity account",
        "add" to "Add",
        "rename" to "Rename",
        "archive" to "Archive",
        "restore" to "Restore",
        "archived" to "Archived",
        "asset" to "Asset",
        "liability" to "Liability",
        "equity" to "Equity",
        "net_assets" to "Net assets",
        "reversed" to "Reversed",
        "date" to "Date",
        "note" to "Note",
        "note_hint" to "Optional note",
        "save" to "Save",
        "delete" to "Delete",
        "cancel" to "Cancel",
        "ok" to "OK",
        "saved" to "Saved",
        "deleted" to "Deleted",
        "invalid_amount" to "Invalid amount",
        "delete_q" to "Delete this record?",
        "clear_q" to "Clear all records? This action cannot be undone.",
        "import_csv" to "Import CSV",
        "dav_section" to "WebDAV sync",
        "dav_url" to "Endpoint",
        "dav_user" to "Username",
        "dav_pass" to "Password",
        "dav_sync_now" to "Sync now",
        "last_sync" to "Last sync",
        "never" to "Never",
        "not_set" to "Not configured",
        "syncing" to "Syncing…",
        "sync_ok" to "Sync complete · %1\$d records merged",
        "sync_fail" to "Sync failed",
        "no_url" to "Configure the WebDAV endpoint first",
        "import_ok" to "%1\$d records imported · %2\$d duplicates skipped",
        "import_none" to "No records to import",
        "import_fail" to "Import failed",
        "import_skip_transfer" to "%1\$d transfers skipped",
        "clear" to "Clear data",
        "clear_done" to "Cleared",
        "export" to "Export CSV",
        "export_title" to "Select a location",
        "export_done" to "Exported",
        "export_fail" to "Export failed",
        "language" to "Language / 语言",
        "currency" to "Currency",
        "set_budget" to "Set monthly budget",
        "budget_zero_tip" to "Entering 0 disables the budget reminder",
        "stats_by_cat" to "Share by category",
        "stats_trend" to "Expenses, last 6 months",
        "stats_avg" to "Daily average",
        "stats_count" to "Records",
        "stats_no_data" to "No expenses this month",
        "total" to "Total",
        "about" to "About",
        "about_text" to "A minimal, offline-first ledger.\nData remains on this device. Network access is strictly limited to WebDAV sync and the configured endpoint.",
        "version" to "Version",
        "changelog" to "Changelog",
        "close" to "Close",
        "today" to "Today",
        "yesterday" to "Yesterday",
        "week_1" to "Mon", "week_2" to "Tue", "week_3" to "Wed", "week_4" to "Thu",
        "week_5" to "Fri", "week_6" to "Sat", "week_7" to "Sun",
        "cat_food" to "Food", "cat_transport" to "Transport", "cat_shopping" to "Shopping",
        "cat_fun" to "Leisure", "cat_home" to "Housing", "cat_health" to "Medical",
        "cat_edu" to "Education", "cat_other" to "Other",
        "cat_salary" to "Salary", "cat_bonus" to "Bonus", "cat_invest" to "Investment",
        "cat_other_in" to "Other"
    )

    fun t(k: String): String = (if (en()) eng[k] else zh[k]) ?: k

    fun cat(key: String): String = t("cat_$key")

    private val enMonths = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    fun monthLabel(ym: YearMonth): String =
        if (en()) "${enMonths[ym.monthValue - 1]} ${ym.year}" else "${ym.year}年${ym.monthValue}月"

    fun shortMonth(ym: YearMonth): String =
        if (en()) enMonths[ym.monthValue - 1] else "${ym.monthValue}月"

    fun dayLabel(d: LocalDate): String {
        val today = LocalDate.now()
        return when {
            d == today -> t("today")
            d == today.minusDays(1) -> t("yesterday")
            else -> if (en()) "${enMonths[d.monthValue - 1]} ${d.dayOfMonth}, ${t("week_${d.dayOfWeek.value}")}"
            else "${d.monthValue}月${d.dayOfMonth}日 ${t("week_${d.dayOfWeek.value}")}"
        }
    }

    val EXPENSE_CATS = listOf(
        "food" to "🍜", "transport" to "🚌", "shopping" to "🛍️", "fun" to "🎮",
        "home" to "🏠", "health" to "💊", "edu" to "📚", "other" to "✨"
    )

    val INCOME_CATS = listOf(
        "salary" to "💰", "bonus" to "🎁", "invest" to "📈", "other_in" to "🪙"
    )

    fun emoji(key: String): String {
        EXPENSE_CATS.forEach { if (it.first == key) return it.second }
        INCOME_CATS.forEach { if (it.first == key) return it.second }
        return "✨"
    }
}
