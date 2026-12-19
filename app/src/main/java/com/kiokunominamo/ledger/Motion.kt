package com.kiokunominamo.ledger

import android.content.Context
import android.provider.Settings
import android.view.animation.PathInterpolator
import android.view.animation.OvershootInterpolator
import android.animation.TimeInterpolator

/**
 * M3 motion tokens（缓动曲线 + 时长）。
 *
 * 之前用的是 `DecelerateInterpolator(1.6f)` 加 220ms 这种"感觉差不多"的值，
 * 这里换成规范里那几条 cubic-bezier。M3 的四类过渡（container transform /
 * shared axis / fade through / fade）都靠这组曲线组合出来。
 */
object Motion {

    // ---- easing ----
    /** 强调：进入快、收尾长，用于主要过渡。 */
    val emphasized: TimeInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    val emphasizedDecelerate: TimeInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val emphasizedAccelerate: TimeInterpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

    /** 标准：短距离、小范围变化。 */
    val standard: TimeInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    val standardDecelerate: TimeInterpolator = PathInterpolator(0f, 0f, 0f, 1f)
    val standardAccelerate: TimeInterpolator = PathInterpolator(0.3f, 0f, 1f, 1f)

    /**
     * M3 Expressive 的 spatial spring 在这里用轻量 overshoot 近似：
     * 按压回弹时允许极少量过冲（≈1–2%），不引入 androidx.dynamicanimation。
     */
    val expressiveSpatial: TimeInterpolator = OvershootInterpolator(0.9f)

    // ---- duration (ms) ----
    const val SHORT1 = 50L
    const val SHORT2 = 100L
    const val SHORT3 = 150L
    const val SHORT4 = 200L
    const val MEDIUM1 = 250L
    const val MEDIUM2 = 300L
    const val MEDIUM4 = 400L
    const val LONG2 = 500L

    /** 无障碍设置里关掉动画后，所有过渡退化为瞬切。 */
    fun enabled(ctx: Context): Boolean = try {
        Settings.Global.getFloat(
            ctx.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) != 0f
    } catch (e: Exception) {
        true
    }

    /**
     * 调试用慢放系数。排查动效时临时改成 8~10f 慢慢看，
     * 正常发布必须是 1f。
     */
    const val DEBUG_SLOWMO = 1f

    /** 时长按系统动画倍率缩放（部分 ROM 会调成 0.5x）。 */
    fun scaled(ctx: Context, duration: Long): Long = try {
        val scale = Settings.Global.getFloat(
            ctx.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        (duration * scale * DEBUG_SLOWMO).toLong().coerceAtLeast(1L)
    } catch (e: Exception) {
        (duration * DEBUG_SLOWMO).toLong()
    }
}
/**
 * M3 motion 的**语义入口**。
 *
 * 之前调用点各自写 `Motion.scaled(this, Motion.MEDIUM2)` 并自己挑曲线，同一种过渡在不同地方
 * 用了不同参数（页面切换、容器变换、状态变化混着来）。这里把 M3 的三类过渡固定下来：
 *
 * - **容器变换**（编辑页 ↔ FAB）：MEDIUM4 + emphasizedDecelerate
 * - **页面切换**（fade through / shared axis）：退出 SHORT2 加速、进入 MEDIUM2 减速
 * - **状态变化**（选中、按下、显隐）：SHORT4 + emphasizedDecelerate
 */
object MotionSpec {
    /** 容器变换（大 ↔ 小，跨页面层级的共享元素）。 */
    fun containerMs(ctx: Context): Long = Motion.scaled(ctx, Motion.MEDIUM4)

    /** 页面切换退出段：短、加速（M3 fade through 的 scale-out 用 90ms）。 */
    fun pageOutMs(ctx: Context): Long = Motion.scaled(ctx, 90)

    /** 页面切换进入段。 */
    fun pageInMs(ctx: Context): Long = Motion.scaled(ctx, Motion.MEDIUM2)

    /** 状态变化（chip 选中、FAB 显隐、导航指示器）。 */
    fun stateMs(ctx: Context): Long = Motion.scaled(ctx, Motion.SHORT4)

    /** M3E 弹性按压回弹（比旧 stateMs 稍长，给 spatial spring 留出 settle 时间）。 */
    fun expressiveMs(ctx: Context): Long = Motion.scaled(ctx, Motion.MEDIUM2)

    val enter: TimeInterpolator get() = Motion.emphasizedDecelerate
    val exit: TimeInterpolator get() = Motion.emphasizedAccelerate
    val expressive: TimeInterpolator get() = Motion.expressiveSpatial
    val pageOut: TimeInterpolator get() = Motion.standardAccelerate
    val pageIn: TimeInterpolator get() = Motion.standardDecelerate
}
