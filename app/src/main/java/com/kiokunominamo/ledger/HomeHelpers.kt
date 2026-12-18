package com.kiokunominamo.ledger

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import kotlin.math.abs

    internal fun MainActivity.monthSwitcher(): LinearLayout {
        // M3 里月份切换不是一个自带底色的长胶囊：用 1dp 描边的 outlined 容器，
        // 让它在页面上"退后"，视觉焦点留给金额。
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(0x00000000, Shape.M, c.outlineVariant)
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        }
        // 换月要丢掉「某一天」——日号只对当前这个月有意义，留着会变成「下个月 6 日」的隐身筛选
        fun go(delta: Long) {
            month = month.plusMonths(delta)
            if (dimFilters.any { it.day != null }) dimFilters = dimFilters.filterNot { it.day != null }
            showPage(page)
        }
        val prev = iconButton(R.drawable.ic_chevron_left) { go(-1) }
        val next = iconButton(R.drawable.ic_chevron_right) { go(1) }
        val label = txt(L.monthLabel(month), TypeRole.BodyMedium.size, c.onSurface, true).apply { gravity = Gravity.CENTER }
        row.addView(prev, LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)))
        row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(next, LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)))
        return row
    }

    internal fun MainActivity.iconButton(res: Int, tint: Int = c.onSurface, action: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageResource(res)
            setColorFilter(tint)
            // M3 icon button：24dp 图标装在 40dp 容器里（padding = (40-24)/2 = 8）
            val p = dp((Size.iconButton - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { action() }
        }

    internal fun MainActivity.sectionLabel(s: String): TextView =
        txt(s, TypeRole.LabelMedium.size, c.onSurfaceVariant, true)

    internal fun MainActivity.emptyCard(msg: String): LinearLayout {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.xxl), dp(Space.l), dp(Space.xxl))
        }
        v.addView(
            txt(msg, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(Space.m), 0, 0)
            }
        )
        return v
    }
