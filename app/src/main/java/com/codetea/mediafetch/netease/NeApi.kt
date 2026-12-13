package com.codetea.mediafetch.netease

import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Http
import com.codetea.mediafetch.core.Logs
import com.codetea.mediafetch.core.Sources
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 网易云裸接口封装：统一 UA / Referer / os=pc 客户端标识，Cookie 由 CookieJar 自动附带。
 * 用法：NeApi.getJson("/api/song/lyric", mapOf("id" to id), "获取歌词")。
 */
internal object NeApi {
    const val BASE = "https://music.163.com"

    /** 桌面端标识。写进 CookieJar 而不是手写 Cookie 头：手写的会被 OkHttp 的 CookieJar 覆盖掉 */
    private const val PC_COOKIE = "os=pc; appver=8.9.70"

    /** 桌面端经验值，部分地区限制时有用 */
    const val REAL_IP = "118.88.88.88"

    @Volatile
    private var pcReady = false

    private fun ensurePcCookie() {
        if (pcReady) return
        pcReady = true
        try {
            Cookies.jar(Sources.NETEASE).putRaw(PC_COOKIE, ".music.163.com")
        } catch (e: Throwable) {
            Logs.w("网易云客户端标识写入失败: ${e.message}")
        }
    }

    /** 退出登录清空 cookie 后允许重新写入 */
    fun resetPcCookie() {
        pcReady = false
    }

    private fun headers(): Map<String, String> = mapOf(
        "Referer" to "$BASE/",
        "User-Agent" to Http.UA_ANDROID,
        "Accept" to "*/*",
        "X-Real-IP" to REAL_IP,
    )

    fun urlEncode(value: String): String = try {
        URLEncoder.encode(value, "UTF-8")
    } catch (e: Throwable) {
        value
    }

    /** BASE + path + 已编码的查询串 */
    fun url(path: String, query: Map<String, String> = emptyMap()): String {
        if (query.isEmpty()) return BASE + path
        val sb = StringBuilder(BASE).append(path)
        var first = true
        for ((k, v) in query) {
            sb.append(if (first) '?' else '&').append(k).append('=').append(urlEncode(v))
            first = false
        }
        return sb.toString()
    }

    // ---------- 基础请求 ----------

    /** GET -> JSON。网络异常原样抛出，解析失败抛 IllegalStateException（带响应前 300 字） */
    suspend fun getJson(path: String, query: Map<String, String> = emptyMap(), what: String): JSONObject {
        ensurePcCookie()
        val u = url(path, query)
        val body = request(what) { Http.get(Sources.NETEASE, u, headers()) }
        return parseJson(body, what)
    }

    /** POST -> JSON。query 放 URL 上，form 放请求体 */
    suspend fun postJson(
        path: String,
        form: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
        what: String,
    ): JSONObject {
        ensurePcCookie()
        val u = url(path, query)
        val body = request(what) { Http.postForm(Sources.NETEASE, u, form, headers()) }
        return parseJson(body, what)
    }

    private suspend fun request(what: String, block: suspend () -> String): String = try {
        block()
    } catch (e: Throwable) {
        Logs.w("$what 请求失败: ${e.message}")
        throw e
    }

    fun parseJson(body: String, what: String): JSONObject {
        val t = body.trim()
        if (t.isEmpty()) throw IllegalStateException("$what 返回空响应")
        return try {
            JSONObject(t)
        } catch (e: Throwable) {
            throw IllegalStateException("$what 解析失败: ${brief(t)}")
        }
    }

    /** 响应摘要，日志与异常提示用 */
    fun brief(body: String, limit: Int = 300): String =
        body.replace(Regex("\\s+"), " ").trim().take(limit)

    fun codeOf(o: JSONObject): Int = o.optInt("code", -1)

    fun messageOf(o: JSONObject): String {
        val m = o.str("msg").ifBlank { o.str("message") }
        return m.ifBlank { "code=${codeOf(o)}" }
    }
}
