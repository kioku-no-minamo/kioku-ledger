package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import java.time.YearMonth
import java.util.concurrent.Executors

/**
 * 桌面小组件：本月支出 + 月度预算进度。
 *
 * 没有 Gradle / AndroidX，所以只用系统 [AppWidgetProvider] + [RemoteViews]；
 * 布局见 `res/layout/widget_ledger.xml`。数据口径跟首页 hero 共用 [budgetMeter]。
 *
 * **数据库不能在主线程读**：广播里用 `goAsync()` 延长生命周期，实际查询与
 * RemoteViews 的构建都在后台线程完成；从 Activity 退到桌面时也走同一个后台入口。
 * 不按 `appWidgetId` 存任何状态，所以删除 / 重建 / 放多个小组件都不需要清理。
 */
class LedgerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        WidgetUpdater.refreshAsync(context.applicationContext, appWidgetIds) { pending.finish() }
    }

    /**
     * 拖动改变大小时立即重排。布局本身是可伸缩的（金额自动缩字号），这里只需要
     * 重新下发一次，避免 launcher 沿用旧尺寸缓存。
     */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        val pending = goAsync()
        WidgetUpdater.refreshAsync(context.applicationContext, intArrayOf(appWidgetId)) { pending.finish() }
    }

    companion object {
        private const val TAG = "KiokuLedgerWidget"

        /**
         * Activity 退出到桌面 / 语言或本位币切换后刷新所有已放置的小组件。
         *
         * 不做成对外广播：同一进程内直接拿 AppWidgetManager 的 id 列表，后台线程算完
         * 再 update；调用方用 try/catch 兜底，widget 的异常绝不能拖垮记账主流程。
         */
        fun requestRefresh(context: Context) {
            try {
                val app = context.applicationContext
                val ids = AppWidgetManager.getInstance(app)
                    .getAppWidgetIds(ComponentName(app, LedgerWidgetProvider::class.java))
                if (ids.isEmpty()) return
                WidgetUpdater.refreshAsync(app, ids, null)
            } catch (t: Throwable) {
                Log.w(TAG, "widget refresh skipped", t)
            }
        }
    }
}

internal object WidgetUpdater {
    private const val TAG = "KiokuLedgerWidget"

    /**
     * 单线程队列：onUpdate / optionsChanged / onResume / onStop 可能挤在一起，
     * 串行执行保证最后一次刷新一定最后落到 launcher，旧结果不会覆盖新结果。
     */
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "kioku-widget").apply { isDaemon = true }
    }

    fun refreshAsync(context: Context, ids: IntArray, done: (() -> Unit)?) {
        try {
            worker.execute {
                try {
                    refresh(context, ids)
                } catch (t: Throwable) {
                    Log.w(TAG, "widget update failed", t)
                } finally {
                    try {
                        done?.invoke()
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "widget refresh rejected", t)
            try {
                done?.invoke()
            } catch (_: Throwable) {
            }
        }
    }

    private fun refresh(context: Context, ids: IntArray) {
        if (ids.isEmpty()) return
        val store = try {
            Store(context)
        } catch (t: Throwable) {
            Log.w(TAG, "cannot open ledger for widget", t)
            return
        }
        try {
            // 新装 / 从旧包升级后如果还没打开过 App，小组件也能读到迁移后的账本。
            try {
                store.migrateIfNeeded()
            } catch (t: Throwable) {
                Log.w(TAG, "widget migration skipped", t)
            }

            // 小组件跟随 App 内的语言设置（不是系统语言）；L 只依赖注入的偏好读取器。
            L.lang = store.lang
            val langPref = store.langPref
            L.langPrefProvider = { langPref }

            val ym = YearMonth.now()
            val expenseMinor = Math.round(store.expenseOf(ym) * 100.0)
            val budgetExpenseMinor = store.budgetExpenseOf(ym)
            val meter = budgetMeter(
                expenseMinor,
                store.budgetsOf(ym),
                store.subjectSpendOf(ym, includeNotInBudget = false),
                Math.round(store.budget * 100.0),
                budgetExpenseMinor
            )
            val c = AppTheme.of(
                context,
                AppearanceRules.darkFor(
                    store.colorMode,
                    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
                ),
                store.themePreset,
                store.dynamicColor,
                store.amoledDark
            )
            val currency = store.currency
            val locale = L.moneyLocale()
            val monthText = L.monthLabel(ym)
            val manager = AppWidgetManager.getInstance(context)
            for (id in ids) {
                try {
                    manager.updateAppWidget(id, build(context, c, currency, locale, monthText, expenseMinor, meter))
                } catch (t: Throwable) {
                    Log.w(TAG, "cannot update widget $id", t)
                }
            }
            Log.d(TAG, "updated ${ids.size} widget(s)")
        } finally {
            try {
                store.db.close()
            } catch (_: Throwable) {
            }
        }
    }

    internal fun build(
        context: Context,
        c: Colors,
        currency: String,
        locale: java.util.Locale,
        monthText: String,
        expenseMinor: Long,
        meter: BudgetMeter
    ): RemoteViews {
        fun money(minor: Long): String = moneyText(minor, currency, locale)

        val rv = RemoteViews(context.packageName, R.layout.widget_ledger)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        rv.setOnClickPendingIntent(R.id.widget_root, open)

        // 运行时用 ImageView 的 colorFilter 给白色圆角底图上色；API 26 起都支持。
        rv.setViewVisibility(R.id.widget_surface, View.VISIBLE)
        rv.setInt(R.id.widget_surface, "setColorFilter", c.surfaceContainerHigh)

        rv.setTextViewText(R.id.widget_brand, L.t("app_name"))
        rv.setTextColor(R.id.widget_brand, c.onSurfaceVariant)
        rv.setInt(R.id.widget_mark, "setColorFilter", c.primary)
        rv.setTextViewText(R.id.widget_month, monthText)
        rv.setTextColor(R.id.widget_month, c.onSurfaceVariant)
        rv.setTextViewText(R.id.widget_expense_label, L.t("expense_month"))
        rv.setTextColor(R.id.widget_expense_label, c.onSurfaceVariant)
        rv.setTextViewText(R.id.widget_expense, money(expenseMinor))
        rv.setTextColor(R.id.widget_expense, c.onSurface)

        val hasBudget = meter.limitMinor > 0L
        if (hasBudget) {
            val over = meter.over
            rv.setViewVisibility(R.id.widget_budget_summary, View.VISIBLE)
            rv.setViewVisibility(R.id.widget_budget_none, View.GONE)
            rv.setTextViewText(R.id.widget_budget_total, "${L.t("widget_budget")} ${money(meter.limitMinor)}")
            rv.setTextColor(R.id.widget_budget_total, c.onSurfaceVariant)
            rv.setTextViewText(
                R.id.widget_budget_state,
                "${if (over) L.t("widget_over") else L.t("widget_left")} ${money(meter.remainingMinor)}"
            )
            rv.setTextColor(R.id.widget_budget_state, if (over) c.error else c.primary)

            val percent = (meter.ratio * 100f + 0.5f).toInt().coerceIn(0, 100)
            rv.setViewVisibility(R.id.widget_progress, if (over) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.widget_progress_over, if (over) View.VISIBLE else View.GONE)
            // 两条 ProgressBar 共用静态圆角 / 底色；超支用另一条，避免 api 26-30 无法动态 tint。
            rv.setProgressBar(R.id.widget_progress, 100, if (over) 0 else percent, false)
            rv.setProgressBar(R.id.widget_progress_over, 100, if (over) percent else 0, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android 12+ 的 wallpaper 动态色在 provider 里直接算；两条都设，切换状态时不沿用旧色。
                rv.setColorStateList(
                    R.id.widget_progress, "setProgressTintList", ColorStateList.valueOf(c.primary)
                )
                rv.setColorStateList(
                    R.id.widget_progress_over, "setProgressTintList", ColorStateList.valueOf(c.error)
                )
            }
            rv.setContentDescription(
                R.id.widget_root,
                "${L.t("expense_month")} ${money(expenseMinor)} · ${L.t("widget_budget")} ${money(meter.limitMinor)} · " +
                    "${if (over) L.t("widget_over") else L.t("widget_left")} ${money(meter.remainingMinor)}"
            )
        } else {
            rv.setViewVisibility(R.id.widget_budget_summary, View.GONE)
            rv.setViewVisibility(R.id.widget_progress, View.GONE)
            rv.setViewVisibility(R.id.widget_progress_over, View.GONE)
            rv.setViewVisibility(R.id.widget_budget_none, View.VISIBLE)
            rv.setTextViewText(R.id.widget_budget_none, L.t("budget_hint"))
            rv.setTextColor(R.id.widget_budget_none, c.primary)
            rv.setContentDescription(
                R.id.widget_root,
                "${L.t("expense_month")} ${money(expenseMinor)} · ${L.t("budget_hint")}"
            )
        }
        return rv
    }
}
