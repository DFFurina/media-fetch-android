package com.codetea.mediafetch.bilibili

import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Http
import com.codetea.mediafetch.core.Logs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * B 站接口底层：统一请求头 + WBI 签名 + buvid3 游客态。
 * Cookie 由 Cookies.jar("bilibili") 自动带入，这里不手写 Cookie 头。
 */
internal object BiliApi {
    const val HOST = "https://api.bilibili.com"
    const val PASSPORT = "https://passport.bilibili.com"
    const val HOME = "https://www.bilibili.com/"
    const val REFERER_WWW = "https://www.bilibili.com/"

    /** 接口统一请求头 */
    val headers: Map<String, String> = mapOf(
        "User-Agent" to Http.UA_DESKTOP,
        "Referer" to REFERER_WWW,
        "Origin" to "https://www.bilibili.com",
        "Accept" to "application/json, text/plain, */*",
        "Accept-Language" to "zh-CN,zh;q=0.9",
    )

    /** 播放直链专用请求头 */
    fun videoHeaders(bvid: String): Map<String, String> = mapOf(
        "User-Agent" to Http.UA_DESKTOP,
        "Referer" to "https://www.bilibili.com/video/$bvid",
        "Origin" to "https://www.bilibili.com",
    )

    val navUrl: String get() = "$HOST/x/web-interface/nav"

    /** WBI 混入密钥表的固定乱序（公开常量） */
    private val MIXIN_KEY_ENC_TAB = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
    )
    private val WBI_UNSAFE = "'!()*".toCharArray()

    private const val KEY_TTL_MS = 3600_000L

    @Volatile
    private var cachedKey: String? = null

    @Volatile
    private var cachedAt: Long = 0L

    private val keyMutex = Mutex()
    private val buvidMutex = Mutex()

    // ---------- 基础请求 ----------

    /** 带统一请求头 GET，返回原始文本 */
    internal suspend fun raw(url: String, referer: String? = null): String {
        val h = if (referer == null) headers else headers + ("Referer" to referer)
        return Http.get("bilibili", url, h)
    }

    /** 带统一请求头 GET，返回 JSON 根对象 */
    internal suspend fun json(url: String, referer: String? = null): JSONObject =
        parseJson(raw(url, referer))

    /**
     * 只接受 JSON 响应：B 站风控会直接返回 412 HTML，
     * 此时 JSONObject() 会抛无法理解的异常，这里统一转成可读错误。
     */
    internal fun parseJson(body: String): JSONObject {
        val t = body.trimStart()
        if (t.isEmpty()) throw IllegalStateException("B站响应为空")
        if (!t.startsWith("{")) {
            Logs.e("B站响应非 JSON: ${brief(body, 160)}")
            throw IllegalStateException("B站风控拦截(-412)，请稍后重试或先扫码登录")
        }
        return JSONObject(t)
    }

    internal suspend fun nav(): JSONObject = json(navUrl)

    /** 响应 snippet，用于日志与报错 */
    internal fun brief(body: String, limit: Int = 240): String =
        body.replace(Regex("\\s+"), " ").take(limit)

    /** JSON 面板里 code/message 的安全取值 */
    internal fun codeOf(o: JSONObject): Int = o.optInt("code", -1)

    internal fun messageOf(o: JSONObject): String =
        o.optString("message").ifBlank { o.optString("msg") }.ifBlank { "未知错误" }

    internal fun dataOf(o: JSONObject): JSONObject? = o.optJSONObject("data")

    /** 解析 "12:34" / "1:02:03" 为毫秒，失败返回 0 */
    internal fun parseDurationMs(text: String?): Long {
        val s = text?.trim().orEmpty()
        if (s.isEmpty()) return 0L
        var total = 0L
        var seen = false
        for (part in s.split(':')) {
            val n = part.trim().toLongOrNull() ?: return 0L
            total = total * 60L + n
            seen = true
        }
        return if (seen) total * 1000L else 0L
    }

    /**
     * 与 Python urlencode（quote_plus）一致的 query 编码：
     * 保留 a-zA-Z0-9_.-~，空格转 +，其余百分号编码。
     * 签名必须与拼出的 query 完全一致，所以这里不能换成别的实现。
     */
    internal fun percentEncode(value: String): String {
        val sb = StringBuilder()
        for (b in value.toByteArray(Charsets.UTF_8)) {
            val c = (b.toInt() and 0xFF).toChar()
            when {
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' || c == '.' || c == '~' ->
                    sb.append(c)
                c == ' ' -> sb.append('+')
                else -> sb.append('%').append(String.format(Locale.US, "%02X", b.toInt() and 0xFF))
            }
        }
        return sb.toString()
    }

    /** query 参数编码（含中文），用于非 WBI 路径 */
    internal fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** MD5 小写十六进制 */
    internal fun md5(s: String): String {
        val d = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(d.size * 2)
        for (b in d) sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        return sb.toString()
    }

    // ---------- WBI 签名 ----------

    /**
     * 取 WBI 混入密钥：nav 的 wbi_img img_url/sub_url 取文件名拼 64 位，
     * 再按 MIXIN_KEY_ENC_TAB 重排取前 32 位。内存缓存 1 小时。
     */
    suspend fun mixinKey(): String {
        val now = System.currentTimeMillis()
        val cached = cachedKey
        if (cached != null && now - cachedAt < KEY_TTL_MS) return cached
        return keyMutex.withLock {
            val c = cachedKey
            val t = System.currentTimeMillis()
            if (c != null && t - cachedAt < KEY_TTL_MS) return@withLock c
            val resp = nav()
            val img = dataOf(resp)?.optJSONObject("wbi_img")
            val imgUrl = img?.optString("img_url").orEmpty()
            val subUrl = img?.optString("sub_url").orEmpty()
            val imgKey = imgUrl.substringAfterLast('/').substringBeforeLast('.')
            val subKey = subUrl.substringAfterLast('/').substringBeforeLast('.')
            if (imgKey.length < 8 || subKey.length < 8) {
                throw IllegalStateException("WBI 密钥获取失败：nav code=${codeOf(resp)} ${messageOf(resp)}")
            }
            val raw = imgKey + subKey
            val sb = StringBuilder(32)
            for (idx in MIXIN_KEY_ENC_TAB) {
                if (idx < raw.length) sb.append(raw[idx])
                if (sb.length >= 32) break
            }
            val key = sb.toString()
            cachedKey = key
            cachedAt = t
            Logs.d("WBI 密钥已刷新")
            key
        }
    }

    /**
     * 生成带 w_rid 的 query：
     * 参数按 key 升序 -> 值去掉 !'()* -> k=v&... -> 追加 wts -> md5(query+mixinKey) 得 w_rid。
     */
    fun encWbi(params: Map<String, String>, mixinKey: String): String {
        val sorted = params.entries.sortedBy { it.key }
        val sb = StringBuilder()
        for ((k, v) in sorted) {
            var clean = v
            for (ch in WBI_UNSAFE) clean = clean.replace(ch.toString(), "")
            if (sb.isNotEmpty()) sb.append('&')
            sb.append(percentEncode(k)).append('=').append(percentEncode(clean))
        }
        val wts = System.currentTimeMillis() / 1000L
        sb.append("&wts=").append(wts)
        val query = sb.toString()
        return "$query&w_rid=${md5(query + mixinKey)}"
    }

    // ---------- 游客态 ----------

    /** 首次访问首页让 Set-Cookie 落盘（buvid3 / b_nut），已有则跳过 */
    suspend fun ensureBuvid() {
        val jar = Cookies.jar("bilibili")
        if (jar.get("buvid3") != null) return
        buvidMutex.withLock {
            if (Cookies.jar("bilibili").get("buvid3") != null) return@withLock
            try {
                Http.get("bilibili", HOME, headers)
                val b = Cookies.jar("bilibili").get("buvid3")
                if (b == null) Logs.w("buvid3 未下发，搜索可能被风控") else Logs.d("buvid3 已获取")
            } catch (e: Throwable) {
                Logs.w("获取 buvid3 失败: ${e.message}")
            }
        }
    }

    /** 当前登录用户昵称；未登录或请求失败返回 null */
    suspend fun loginName(): String? = try {
        dataOf(nav())?.optString("uname")?.takeIf { it.isNotBlank() }
    } catch (e: Throwable) {
        Logs.w("读取 B 站昵称失败: ${e.message}")
        null
    }
}
