package com.codetea.mediafetch.core

import android.content.SharedPreferences
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * 落在 SharedPreferences 里的 CookieJar。
 * 每个音源一个实例，key 形如 "jar:netease"。
 *
 * 序列化格式（每行一个 cookie，内部用 \t 分隔）：
 *   domain \t path \t name \t value \t expires \t secure \t httpOnly \t hostOnly
 */
class DiskCookieJar(private val store: SharedPreferences, private val key: String) : CookieJar {

    private val lock = Any()
    private val memory = LinkedHashMap<String, MutableList<Cookie>>()

    init {
        load()
    }

    private fun id(c: Cookie) = "${c.domain}\t${c.path}\t${c.name}"

    private fun load() {
        val raw = store.getString(key, null) ?: return
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 8) continue
            try {
                val c = Cookie.Builder()
                    .domain(p[0])
                    .path(p[1])
                    .name(p[2])
                    .value(p[3])
                    .apply {
                        val exp = p[4].toLongOrNull() ?: -1L
                        if (exp > 0) expiresAt(exp)
                        if (p[5] == "1") secure()
                        if (p[6] == "1") httpOnly()
                        if (p[7] == "1") hostOnlyDomain(p[0])
                    }
                    .build()
                memory.getOrPut(c.domain) { mutableListOf() }.removeAll { id(it) == id(c) }
                memory.getOrPut(c.domain) { mutableListOf() }.add(c)
            } catch (_: Throwable) {
            }
        }
    }

    private fun save() {
        val sb = StringBuilder()
        synchronized(lock) {
            memory.values.flatten().forEach { c ->
                sb.append(c.domain).append('\t')
                    .append(c.path).append('\t')
                    .append(c.name).append('\t')
                    .append(c.value).append('\t')
                    .append(c.expiresAt).append('\t')
                    .append(if (c.secure) 1 else 0).append('\t')
                    .append(if (c.httpOnly) 1 else 0).append('\t')
                    .append(if (c.hostOnly) 1 else 0).append('\n')
            }
        }
        store.edit().putString(key, sb.toString()).apply()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(lock) {
            for (c in cookies) {
                val list = memory.getOrPut(c.domain) { mutableListOf() }
                list.removeAll { id(it) == id(c) }
                list.add(c)
            }
        }
        save()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val out = ArrayList<Cookie>()
        synchronized(lock) {
            val it = memory.entries.iterator()
            var dirty = false
            while (it.hasNext()) {
                val e = it.next()
                val before = e.value.size
                e.value.removeAll { c -> (c.expiresAt in 1 until now) }
                if (e.value.size != before) dirty = true
                for (c in e.value) {
                    if (c.matches(url)) out.add(c)
                }
                if (e.value.isEmpty()) {
                    it.remove(); dirty = true
                }
            }
            if (dirty) save()
        }
        return out
    }

    /** "a=b; c=d" —— 允许带 Cookie: 前缀和行尾分号 */
    fun putRaw(raw: String, fallbackDomain: String, fallbackPath: String = "/") {
        val text = raw.trim().removePrefix("Cookie:").trim()
        val list = ArrayList<Cookie>()
        for (part in text.split(';')) {
            val kv = part.trim().split('=', limit = 2)
            if (kv.size != 2) continue
            val name = kv[0].trim()
            val value = kv[1].trim()
            if (name.isEmpty()) continue
            try {
                list.add(
                    Cookie.Builder()
                        .domain(fallbackDomain)
                        .path(fallbackPath)
                        .name(name)
                        .value(value)
                        .expiresAt(System.currentTimeMillis() + 30L * 24 * 3600 * 1000)
                        .build()
                )
            } catch (_: Throwable) {
            }
        }
        if (list.isNotEmpty()) {
            synchronized(lock) {
                for (c in list) {
                    val l = memory.getOrPut(c.domain) { mutableListOf() }
                    l.removeAll { id(it) == id(c) }
                    l.add(c)
                }
            }
            save()
        }
    }

    fun get(name: String): String? {
        synchronized(lock) {
            memory.values.forEach { l -> l.firstOrNull { it.name == name }?.let { return it.value } }
        }
        return null
    }

    fun has(name: String, minLen: Int = 8): Boolean = (get(name)?.length ?: 0) >= minLen

    fun header(): String {
        val sb = StringBuilder()
        synchronized(lock) {
            memory.values.flatten().forEach { c ->
                sb.append(c.name).append('=').append(c.value).append("; ")
            }
        }
        return sb.toString().trim()
    }

    fun clear() {
        synchronized(lock) { memory.clear() }
        store.edit().remove(key).apply()
    }
}

/** 按音源取 CookieJar */
object Cookies {
    private val jars = HashMap<String, DiskCookieJar>()

    fun init(ctx: android.content.Context) {
        val sp = ctx.getSharedPreferences("cookies", android.content.Context.MODE_PRIVATE)
        jars[Sources.NETEASE] = DiskCookieJar(sp, "jar:netease")
        jars[Sources.BILIBILI] = DiskCookieJar(sp, "jar:bilibili")
    }

    fun jar(source: String): DiskCookieJar =
        jars[source] ?: error("Cookies.init() 未调用，source=$source")

    fun header(source: String): String = jar(source).header()

    /** 关键登录 cookie 存在即视为已登录 */
    fun isLoggedIn(source: String): Boolean = when (source) {
        Sources.NETEASE -> jar(source).has("MUSIC_U", 20)
        Sources.BILIBILI -> jar(source).has("SESSDATA", 20)
        else -> false
    }

    fun clear(source: String) = jar(source).clear()
}
