package com.kiokunominamo.ledger

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * WebDAV 地址规范化（纯 JVM，无 Android 依赖，便于回归测试）。
 *
 * 用户通常复制的是服务根地址或目录（例如 `https://dav.jianguoyun.com/dav/`），
 * 但同步需要的是可 GET / PUT 的文件 URL。空路径、以 `/` 结尾或最后一段没有
 * 扩展名的地址都按目录处理，自动补默认文件名 [DEFAULT_FILE]；已有文件 URL 原样保留。
 */
object DavEndpoint {
    const val DEFAULT_FILE = "kioku-ledger.json"
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        val u = try {
            URI(withScheme)
        } catch (e: Exception) {
            return null
        }
        val scheme = u.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = u.host ?: return null
        val path = u.path ?: ""
        val last = path.substringAfterLast('/')
        val looksLikeDir = path.isEmpty() || path.endsWith("/") || !last.contains('.')
        val filePath = if (looksLikeDir) {
            val dir = path.trimEnd('/')
            "$dir/$DEFAULT_FILE"
        } else {
            path
        }
        return try {
            URI(scheme, null, host, u.port, filePath, u.query, null).toString()
        } catch (e: Exception) {
            null
        }
    }
}

/** 极简 WebDAV 客户端：只用到 GET / PUT / MKCOL，够同步单个 JSON 文件。 */
object WebDav {
    const val DEFAULT_USER_AGENT = "KiokuLedger"

    private fun open(
        url: String,
        method: String,
        user: String,
        pass: String,
        userAgent: String
    ): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 25000
        c.instanceFollowRedirects = true
        c.useCaches = false
        if (user.isNotEmpty()) {
            c.setRequestProperty("Authorization", "Basic " + basicToken(user, pass))
        }
        c.setRequestProperty("User-Agent", userAgent)
        return c
    }

    /**
     * GET 远端 JSON；文件不存在返回 null。
     *
     * 坚果云等 WebDAV 服务对「父目录还不存在」的 GET 会返回 409（与 PUT 一致），
     * 不能把它当成鉴权 / 服务器故障——首次同步就是先 GET 到 409，再 PUT + MKCOL 建目录。
     */
    fun fetch(
        url: String,
        user: String,
        pass: String,
        userAgent: String = DEFAULT_USER_AGENT
    ): String? {
        val c = open(url, "GET", user, pass, userAgent)
        try {
            return when (val code = c.responseCode) {
                in 200..299 -> c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                404, 409 -> null
                401 -> throw RuntimeException("HTTP 401")
                else -> throw RuntimeException("HTTP $code")
            }
        } finally {
            c.disconnect()
        }
    }

    /**
     * 上传；遇到 404/409（父目录不存在）时逐级 MKCOL 再重试一次。
     * 这是 self-hosted WebDAV 最常见的坑：文件能写，但父目录得先建。
     */
    fun upload(
        url: String,
        user: String,
        pass: String,
        body: ByteArray,
        userAgent: String = DEFAULT_USER_AGENT
    ): Boolean {
        val code = put(url, user, pass, body, userAgent)
        if (code in 200..299) return true
        if (code == 404 || code == 409) {
            ensureDirs(url, user, pass, userAgent)
            return put(url, user, pass, body, userAgent) in 200..299
        }
        return false
    }

    private fun put(
        url: String,
        user: String,
        pass: String,
        body: ByteArray,
        userAgent: String
    ): Int {
        val c = open(url, "PUT", user, pass, userAgent)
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

    private fun ensureDirs(fileUrl: String, user: String, pass: String, userAgent: String) {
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
            mkcol("$base$acc/", user, pass, userAgent)
        }
    }

    /**
     * MKCOL 只能用裸 socket 发：
     * HttpURLConnection 会校验方法名，只允许 GET/POST/HEAD/OPTIONS/PUT/DELETE/TRACE，
     * 设成 "MKCOL" 直接抛 ProtocolException，导致自动建目录静默失效。
     */
    private fun mkcol(url: String, user: String, pass: String, userAgent: String) {
        var socket: java.net.Socket? = null
        try {
            val u = URL(url)
            val defaultPort = if (u.protocol == "https") 443 else 80
            val port = if (u.port > 0) u.port else defaultPort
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
            sb.append("Host: ").append(u.host)
            if (u.port > 0 && u.port != defaultPort) sb.append(":").append(u.port)
            sb.append("\r\n")
            if (user.isNotEmpty()) {
                sb.append("Authorization: Basic ").append(basicToken(user, pass)).append("\r\n")
            }
            sb.append("User-Agent: ").append(userAgent).append("\r\n")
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
