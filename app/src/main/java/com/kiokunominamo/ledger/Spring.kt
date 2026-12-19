package com.kiokunominamo.ledger

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Material 3 Expressive 的 motion spring 数据层（纯 Kotlin，不依赖 Android，可在 JVM 测试）。
 *
 * 来源：Material 3 Expressive motion tokens（ExpressiveMotionTokens / StandardMotionTokens）
 * 与 M3 Expressive Web 的 spring 表：
 *
 * | token                     | expressive ζ / k | standard ζ / k |
 * | fast-spatial              | 0.6 / 800        | 0.9 / 1400     |
 * | default-spatial           | 0.8 / 380        | 0.9 / 700      |
 * | slow-spatial              | 0.8 / 200        | 0.9 / 300      |
 * | fast-effects              | 1 / 3800         | 1 / 3800       |
 * | default-effects           | 1 / 1600         | 1 / 1600       |
 * | slow-effects              | 1 / 800          | 1 / 800        |
 *
 * ζ = damping ratio（1 = 不 overshoot），k = stiffness，mass = 1；这两组数值与
 * AndroidX `ExpressiveMotionTokens` / `StandardMotionTokens` 一致。
 * `settleMs` 取 M3 官方 Web conversion table 的近似时长（不是自估）：
 * expressive/standard spatial fast / default / slow = 350 / 500 / 650（standard slow 750）ms；
 * effects = 150 / 200 / 300 ms。我们把位移曲线按 1ms 采样，导出到 [SpringCurve] 给
 * framework `ValueAnimator` / `ViewPropertyAnimator` 使用。
 *
 * **spatial 弹簧可以过冲**（位置 / 大小 / 缩放 / 旋转 / 圆角 / 形状），
 * **effects 弹簧从不超过 1**（透明度 / 颜色 / 海拔）。不要拿 spatial 去动 alpha，
 * 也不要拿 effects 做位移——这是 M3E motion 与旧 cubic-bezier 的根本差别。
 */
object M3ESpring {

    // ---- Expressive（默认 scheme；hero / 关键交互） ----
    val expressiveFastSpatial = SpringSpec(0.6f, 800f, 350L)
    val expressiveDefaultSpatial = SpringSpec(0.8f, 380f, 500L)
    val expressiveSlowSpatial = SpringSpec(0.8f, 200f, 650L)
    val expressiveFastEffects = SpringSpec(1f, 3800f, 150L)
    val expressiveDefaultEffects = SpringSpec(1f, 1600f, 200L)
    val expressiveSlowEffects = SpringSpec(1f, 800f, 300L)

    // ---- Standard（安静 scheme；低频 / 低强调状态） ----
    val standardFastSpatial = SpringSpec(0.9f, 1400f, 350L)
    val standardDefaultSpatial = SpringSpec(0.9f, 700f, 500L)
    val standardSlowSpatial = SpringSpec(0.9f, 300f, 750L)
    val standardFastEffects = SpringSpec(1f, 3800f, 150L)
    val standardDefaultEffects = SpringSpec(1f, 1600f, 200L)
    val standardSlowEffects = SpringSpec(1f, 800f, 300L)
}

data class SpringSpec(
    /** Damping ratio: <1 overshoots, 1 never overshoots. */
    val damping: Float,
    /** Stiffness (mass = 1). */
    val stiffness: Float,
    /** Settle duration in milliseconds (Compose's estimate for the CSS curve). */
    val settleMs: Long
)

/**
 * 一段真实阻尼弹簧的 step response：初值 0、目标 1、初速度 0。
 *
 * 用 1ms 采样成查找表；`at(f)` 在相邻采样间线性插值。Clamp 两端：f<=0 → 0，f>=1 → 1。
 * 过冲段返回值可 >1（spatial 弹簧）；effects 弹簧 ζ=1，始终 ≤1。
 */
class SpringCurve(val spec: SpringSpec) {

    private val samples: FloatArray

    init {
        require(spec.settleMs > 0L) { "settleMs must be positive" }
        require(spec.stiffness > 0f) { "stiffness must be positive" }
        val n = spec.settleMs.toInt()
        samples = FloatArray(n + 1) { i ->
            if (i == n) 1f else solve(i / 1000.0).toFloat()
        }
    }

    /** 在归一化时间 [fraction]（0..1，对应 0..settleMs）处的进度。 */
    fun at(fraction: Float): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        val pos = fraction * (samples.size - 1)
        val i = pos.toInt()
        val t = pos - i
        val a = samples[i]
        val b = samples[minOf(i + 1, samples.lastIndex)]
        return a + (b - a) * t
    }

    /** 用于测试 / 文档：整段曲线的最大进度（spatial 可 >1）。 */
    fun peak(): Float = samples.maxOrNull() ?: 1f

    private fun solve(t: Double): Double {
        val z = spec.damping.toDouble()
        val w0 = sqrt(spec.stiffness.toDouble())
        val a = z * w0
        return when {
            abs(z - 1.0) < 1e-5 -> {
                // Critically damped: no overshoot.
                1.0 - exp(-w0 * t) * (1.0 + w0 * t)
            }
            z < 1.0 -> {
                // Underdamped: may overshoot; decays back to 1.
                val wd = w0 * sqrt(1.0 - z * z)
                val e = exp(-a * t)
                1.0 - e * (cos(wd * t) + (a / wd) * kotlin.math.sin(wd * t))
            }
            else -> {
                // Overdamped (unused by current tokens, kept for completeness).
                val s = w0 * sqrt(z * z - 1.0)
                val r1 = -a + s
                val r2 = -a - s
                1.0 + (r2 * exp(r1 * t) - r1 * exp(r2 * t)) / (r1 - r2)
            }
        }
    }
}

/** 同一个 spec 的曲线只算一次。 */
object SpringCurves {
    private val cache = HashMap<SpringSpec, SpringCurve>()
    fun of(spec: SpringSpec): SpringCurve = synchronized(cache) {
        cache.getOrPut(spec) { SpringCurve(spec) }
    }
}
