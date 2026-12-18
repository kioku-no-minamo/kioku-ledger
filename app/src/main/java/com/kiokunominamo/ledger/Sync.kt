package com.kiokunominamo.ledger

import java.net.HttpURLConnection
import java.net.URL

/** 极简 WebDAV 客户端：只用到 GET / PUT / MKCOL 三个方法，够同步单文件用。 */
object WebDav {

    private fun open(url: String, method: String, user: String, pass: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 25000
        c.instanceFollowRedirects = true
        c.useCaches = false
        if (user.isNotEmpty()) {
            val token = basicToken(user, pass)
            c.setRequestProperty("Authorization", "Basic $token")
        }
        c.setRequestProperty("User-Agent", "MinamoLedger/" + AppInfo.FALLBACK_VERSION)
        return c
    }

    fun fetch(url: String, user: String, pass: String): String? {
        val c = open(url, "GET", user, pass)
        try {
            return when (val code = c.responseCode) {
                in 200..299 -> c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                404 -> null
                401 -> throw RuntimeException("HTTP 401")
                else -> throw RuntimeException("HTTP $code")
            }
        } finally {
            c.disconnect()
        }
    }

    /**
     * 上传；遇到 404/409（目录不存在）时逐级 MKCOL 再重试一次。
     * 这是 self-hosted WebDAV 最常见的坑：文件能写，但父目录得先建。
     */
    fun upload(url: String, user: String, pass: String, body: ByteArray): Boolean {
        val code = put(url, user, pass, body)
        if (code in 200..299) return true
        if (code == 404 || code == 409) {
            ensureDirs(url, user, pass)
            return put(url, user, pass, body) in 200..299
        }
        return false
    }

    private fun put(url: String, user: String, pass: String, body: ByteArray): Int {
        val c = open(url, "PUT", user, pass)
        return try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            c.responseCode
        } catch (e: Exception) {
            -1
        } finally {
            c.disconnect()
        }
    }

    private fun ensureDirs(fileUrl: String, user: String, pass: String) {
        val u = try {
            URL(fileUrl)
        } catch (e: Exception) {
            return
        }
        val dirs = u.path.split('/').filter { it.isNotEmpty() }.dropLast(1)
        val base = u.protocol + "://" + u.host + if (u.port > 0) ":" + u.port else ""
        var acc = ""
        for (d in dirs) {
            acc += "/" + d
            mkcol("$base$acc/", user, pass)
        }
    }

    /**
     * MKCOL 只能用裸 socket 发：
     * HttpURLConnection 会校验方法名，只允许 GET/POST/HEAD/OPTIONS/PUT/DELETE/TRACE，
     * 设成 "MKCOL" 直接抛 ProtocolException，导致自动建目录静默失效。
     */
    private fun mkcol(url: String, user: String, pass: String) {
        var socket: java.net.Socket? = null
        try {
            val u = java.net.URL(url)
            val port = if (u.port > 0) u.port else if (u.protocol == "https") 443 else 80
            socket = if (u.protocol == "https") {
                val s = javax.net.ssl.SSLSocketFactory.getDefault().createSocket(u.host, port) as javax.net.ssl.SSLSocket
                try {
                    val params = s.sslParameters
                    params.serverNames = listOf(javax.net.ssl.SNIHostName(u.host))
                    s.sslParameters = params
                } catch (e: Exception) {
                }
                s
            } else {
                java.net.Socket(u.host, port)
            }
            socket.soTimeout = 15000

            val sb = StringBuilder()
            sb.append("MKCOL ").append(if (u.path.isNullOrEmpty()) "/" else u.path).append(" HTTP/1.1\r\n")
            sb.append("Host: ").append(u.host).append("\r\n")
            if (user.isNotEmpty()) {
                sb.append("Authorization: Basic ").append(basicToken(user, pass)).append("\r\n")
            }
            sb.append("Content-Length: 0\r\n")
            sb.append("Connection: close\r\n\r\n")
            socket.getOutputStream().apply {
                write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                flush()
            }
            socket.getInputStream().bufferedReader(Charsets.ISO_8859_1).readLine()
        } catch (e: Exception) {
        } finally {
            try {
                socket?.close()
            } catch (e: Exception) {
            }
        }
    }

    private fun basicToken(user: String, pass: String): String =
        java.util.Base64.getEncoder().encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
}

object SyncEngine {

    class Result(val ok: Boolean, val message: String, val pulled: Int = 0)

    /**
     * 双向同步：先拉远端合并到本地（按 updatedAt 取新、墓碑优先），
     * 再把合并后的整包推回去。幂等，重复执行不会产生重复数据。
     */
    fun sync(store: Store): Result {
        val url = store.davUrl.trim()
        if (url.isEmpty()) return Result(false, "no_url")

        val remote = try {
            WebDav.fetch(url, store.davUser, store.davPass)
        } catch (e: Exception) {
            return Result(false, "fetch:" + (e.message ?: ""))
        }

        var pulled = 0
        if (!remote.isNullOrBlank()) {
            pulled = try {
                store.importBundle(remote)
            } catch (e: Exception) {
                return Result(false, "parse")
            }
        }

        val ok = try {
            WebDav.upload(url, store.davUser, store.davPass, store.bundleJson().toByteArray(Charsets.UTF_8))
        } catch (e: Exception) {
            false
        }
        if (!ok) return Result(false, "upload")

        store.lastSync = System.currentTimeMillis()
        return Result(true, "ok", pulled)
    }
}
