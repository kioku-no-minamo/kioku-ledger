package com.kiokunominamo.ledger

object SyncEngine {

    class Result(val ok: Boolean, val message: String, val pulled: Int = 0)

    /**
     * 双向同步：先拉远端合并到本地（按 updatedAt 取新、墓碑优先），
     * 再把合并后的整包推回去。幂等，重复执行不会产生重复数据。
     */
    fun sync(store: Store): Result {
        val raw = store.davUrl.trim()
        if (raw.isEmpty()) return Result(false, "no_url")
        val url = DavEndpoint.normalize(raw) ?: return Result(false, "bad_url")
        val userAgent = "KiokuLedger/" + AppInfo.FALLBACK_VERSION

        val remote = try {
            WebDav.fetch(url, store.davUser, store.davPass, userAgent)
        } catch (e: Exception) {
            return Result(false, "fetch:" + (e.message ?: ""))
        }

        var pulled = 0
        if (!remote.isNullOrBlank()) {
            val applied = try {
                store.importBundle(remote)
            } catch (e: Exception) {
                return Result(false, "parse")
            }
            // 负值：远端是别的书 / 旧 schema / 无法解析的 JSON。必须先停下，
            // 绝不能把「拒绝合并」当 0 条变化然后拿本地包覆盖远端。
            if (applied < 0) {
                return Result(false, when (applied) {
                    -1 -> "remote_schema"
                    -2 -> "remote_parse"
                    -3 -> "remote_book"
                    else -> "remote_rejected"
                })
            }
            pulled = applied
        }

        val ok = try {
            WebDav.upload(url, store.davUser, store.davPass, store.bundleJson().toByteArray(Charsets.UTF_8), userAgent)
        } catch (e: Exception) {
            false
        }
        if (!ok) return Result(false, "upload")

        store.lastSync = System.currentTimeMillis()
        return Result(true, "ok", pulled)
    }
}
