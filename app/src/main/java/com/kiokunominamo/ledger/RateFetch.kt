package com.kiokunominamo.ledger

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 批量拉取汇率（ECB 参考价，走 frankfurter.app，免费、无需 key）。
 *
 * 口径：接口给的是「1 本位币 = x 外币」，而本库存的是「1 外币 = rate/1e6 本位币」，
 * 所以 `rate = 1e6 / x`。**只覆盖拉得到的币种**，拉不到（接口不支持 / 断网）的保持原样。
 *
 * 拉取是**覆盖**：用户手工填的值会被换成参考价——但 `Db.setRate` 会把旧值写进
 * `rate_history`，所以还能在汇率历史里找回。
 */
object RateFetch {

    sealed class Result {
        /** iso → 1 单位该币种值多少本位币（micro）。 */
        data class Ok(val rates: Map<String, Long>) : Result()
        data class Err(val message: String) : Result()
    }

    private const val BASE_URL = "https://api.frankfurter.app/latest?from="

    /**
     * 在后台线程拉，回来后切到主线程回调。
     *
     * 弱网：连接 / 读超时这类异常最多重试 3 次（间隔 0.4s、0.8s）；HTTP 错误（4xx/5xx）不重试。
     */
    fun fetch(base: String, wanted: List<String>, onDone: (Result) -> Unit) {
        Thread {
            var res: Result? = null
            var last = ""
            for (attempt in 0 until 3) {
                try {
                    res = blocking(base, wanted)
                    break
                } catch (e: Exception) {
                    last = e.message ?: e.javaClass.simpleName
                }
                if (attempt < 2) Thread.sleep(400L * (attempt + 1))
            }
            val out = res ?: Result.Err(last.ifEmpty { "network" })
            Handler(Looper.getMainLooper()).post { onDone(out) }
        }.apply { isDaemon = true }.start()
    }

    private fun blocking(base: String, wanted: List<String>): Result {
        val conn = (URL(BASE_URL + base).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) return Result.Err("HTTP $code")
            val root = try {
                JSONObject(body)
            } catch (e: Exception) {
                return Result.Err("bad json")
            }
            val rates = root.optJSONObject("rates") ?: return Result.Err("no rates")
            val out = HashMap<String, Long>()
            for (iso in wanted) {
                if (iso == base) continue
                val x = rates.optDouble(iso, 0.0)
                if (x <= 0.0) continue
                val micro = Math.round(1_000_000.0 / x)
                if (micro > 0L) out[iso] = micro
            }
            if (out.isEmpty()) return Result.Err("no supported currency")
            return Result.Ok(out)
        } finally {
            conn.disconnect()
        }
    }
}
