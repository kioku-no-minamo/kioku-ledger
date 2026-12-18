package com.kiokunominamo.ledger

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 一本账：一个 SQLite 文件，完全隔离的账户/科目/凭证。 */
class Book(val id: String, val name: String, val file: String) {

    /**
     * 显示名。**`name` 为空 = 出厂默认**，跟随界面语言（`book_default`）。
     *
     * 账本名是用户数据（存在 `books.json` 里），不能像 UI 文案那样实时翻译；
     * 但内置那本的名字是我们起的，写死成某种语言，切语言后就露馅
     * （踩过：中文界面首启建的库，切成英文仍显示「默认账本」）。
     * 所以新建/重建一律存空串，显示时才取文案；用户改过名就尊重数据。
     */
    fun displayName(): String = name.ifEmpty { L.t("book_default") }

    override fun toString(): String = displayName()
}

/**
 * 账本注册表（`files/books.json`）：账本清单 + 当前账本。
 *
 * 为什么一个账本一个库文件，而不是单库加 `book_id` 列：
 * 表结构和现有 `minamo-ledger.db` 都不用动——老库自动成为第一本，新账本是同结构的新文件；
 * 切换账本只是换一个 [Db]，删账本就是删文件，也不会有一条写错的 `where book_id` 把两本
 * 账串在一起。
 */
object Books {

    private const val FILE = "books.json"

    /**
     * 历代「默认账本」的写死名字。只用于把老注册表归一成空串，
     * **不参与显示**——显示一律走 [Book.displayName]。
     */
    private val LEGACY_DEFAULT_NAMES = setOf(
        "默认账本", "Default book", "既定の帳簿", "Codex praedefinitus"
    )
    private const val LEGACY_FILE = "minamo-ledger.db"
    const val DEFAULT_ID = "default"

    private fun path(ctx: Context): File = File(ctx.filesDir, FILE)

    /** 读注册表；不存在就建一本「默认账本」，沿用旧的 minamo-ledger.db。 */
    fun load(ctx: Context): List<Book> {
        val f = path(ctx)
        if (f.exists()) {
            try {
                val root = JSONObject(f.readText(Charsets.UTF_8))
                val arr = root.optJSONArray("books") ?: JSONArray()
                val out = ArrayList<Book>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "")
                    val file = o.optString("file", "")
                    if (id.isEmpty() || file.isEmpty()) continue
                    val name = o.optString("name", "")
                    // 老版本把默认名按当时的界面语言写死进了注册表：内置那本遇到
                    // 这四个历史默认名就归一成空串，之后跟随界面语言
                    out.add(Book(id, if (id == DEFAULT_ID && name in LEGACY_DEFAULT_NAMES) "" else name, file))
                }
                if (out.isNotEmpty()) return out
            } catch (e: Exception) {
                // 注册表坏了就重建，至少不挡住启动
            }
        }
        val legacy = File(ctx.filesDir, LEGACY_FILE).exists()
        val first = Book(DEFAULT_ID, "", LEGACY_FILE)
        write(ctx, listOf(first), if (legacy) DEFAULT_ID else DEFAULT_ID)
        return listOf(first)
    }

    private fun readRoot(ctx: Context): JSONObject = try {
        JSONObject(path(ctx).readText(Charsets.UTF_8))
    } catch (e: Exception) {
        JSONObject()
    }

    private fun write(ctx: Context, books: List<Book>, currentId: String) {
        val arr = JSONArray()
        for (b in books) {
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("name", b.name)
                put("file", b.file)
            })
        }
        val root = JSONObject().apply {
            put("current", currentId)
            put("books", arr)
        }
        path(ctx).writeText(root.toString(), Charsets.UTF_8)
    }

    fun currentId(ctx: Context): String {
        val id = readRoot(ctx).optString("current", "")
        val books = load(ctx)
        return if (books.any { it.id == id }) id else books.first().id
    }

    fun current(ctx: Context): Book {
        val id = currentId(ctx)
        return load(ctx).firstOrNull { it.id == id } ?: load(ctx).first()
    }

    fun switchTo(ctx: Context, id: String) {
        val books = load(ctx)
        if (books.none { it.id == id }) return
        write(ctx, books, id)
    }

    fun create(ctx: Context, name: String): Book {
        val books = load(ctx).toMutableList()
        val id = "b" + System.currentTimeMillis().toString(36)
        val book = Book(id, name, "minamo-ledger-$id.db")
        books.add(book)
        write(ctx, books, id)
        return book
    }

    fun rename(ctx: Context, id: String, name: String) {
        val books = load(ctx).map { if (it.id == id) Book(it.id, name, it.file) else it }
        write(ctx, books, currentId(ctx))
    }

    /** 删账本：连库文件一起删。删掉的若是当前账本，落到第一本；一本不剩就重建默认账本。 */
    fun delete(ctx: Context, id: String): String {
        val books = load(ctx)
        val victim = books.firstOrNull { it.id == id } ?: return currentId(ctx)
        ctx.deleteDatabase(victim.file)
        val rest = books.filter { it.id != id }.toMutableList()
        if (rest.isEmpty()) {
            val fresh = Book(DEFAULT_ID, "", LEGACY_FILE)
            write(ctx, listOf(fresh), fresh.id)
            return fresh.id
        }
        val next = if (currentId(ctx) == id) rest.first().id else currentId(ctx)
        write(ctx, rest, next)
        return next
    }
}
