package com.codetea.mediafetch.bilibili

import com.codetea.mediafetch.core.Artifact
import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Logs
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.SourceEngine
import com.codetea.mediafetch.core.Sources
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * B 站引擎：搜索走 WBI 签名，解析走 playurl 的 durl（单文件 mp4，不转码不拉伸）。
 * 用法：BiliEngine.search("关键词", 1) / BiliEngine.resolve(item, "80")。
 */
object BiliEngine : SourceEngine {
    override val source: String = Sources.BILIBILI
    override val displayName: String = "哔哩哔哩"
    override val subDir: String = "Bilibili"
    override val defaultQuality: String = "80"

    private const val SEARCH_WBI = "${BiliApi.HOST}/x/web-interface/wbi/search/type"
    private const val SEARCH_PLAIN = "${BiliApi.HOST}/x/web-interface/search/type"
    private const val VIEW = "${BiliApi.HOST}/x/web-interface/view"
    private const val PLAYURL = "${BiliApi.HOST}/x/player/playurl"

    /** qn -> 码率权重，用于就近降级 */
    private val QN_WEIGHT = mapOf(
        16 to 1, 32 to 2, 64 to 3, 74 to 4, 80 to 5,
        112 to 6, 116 to 6, 120 to 7, 125 to 8, 126 to 9, 127 to 10,
    )

    private val HTML_TAG = Regex("<[^>]+>")

    private val HTML_ENTITIES = mapOf(
        "&quot;" to "\"",
        "&amp;" to "&",
        "&lt;" to "<",
        "&gt;" to ">",
        "&#39;" to "'",
        "&apos;" to "'",
        "&nbsp;" to " ",
        "&lsquo;" to "‘",
        "&rsquo;" to "’",
        "&ldquo;" to "“",
        "&rdquo;" to "”",
        "&hellip;" to "…",
    )

    override fun qualityOptions(): List<Pair<String, String>> = listOf(
        "1080P 高码率 112" to "112",
        "1080P 80" to "80",
        "720P 64" to "64",
        "480P 32" to "32",
        "360P 16" to "16",
    )

    // ---------- 搜索 ----------

    override suspend fun search(keyword: String, page: Int, pageSize: Int): List<MediaItem> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        BiliApi.ensureBuvid()

        val pg = if (page < 1) 1 else page
        val enc = BiliApi.urlEncode(kw)
        val plain = "$SEARCH_PLAIN?search_type=video&keyword=$enc&page=$pg&page_size=$pageSize"

        // 签名只是 best-effort：服务端当前不校验 w_rid，拿不到密钥就直接发未签名请求
        var signed: String? = null
        try {
            signed = "$SEARCH_WBI?" + BiliApi.encWbi(
                mapOf(
                    "search_type" to "video",
                    "keyword" to kw,
                    "page" to pg.toString(),
                    "page_size" to pageSize.toString(),
                ),
                BiliApi.mixinKey(),
            )
        } catch (e: Throwable) {
            Logs.w("WBI 签名不可用，改用未签名搜索: ${e.message}")
        }

        var last = ""
        for (url in listOfNotNull(signed, plain)) {
            try {
                val body = BiliApi.raw(url)
                val o = BiliApi.parseJson(body)
                val code = BiliApi.codeOf(o)
                if (code == 0) return mapResults(o)
                last = "code=$code ${BiliApi.messageOf(o)}"
                Logs.e("B站搜索失败: $last | ${BiliApi.brief(body)}")
            } catch (e: Throwable) {
                last = e.message.orEmpty()
                Logs.e("B站搜索异常: $last")
            }
        }
        throw IOException("B站搜索失败($last)，请稍后重试或先在登录页扫码")
    }

    private fun mapResults(o: JSONObject): List<MediaItem> {
        val data = BiliApi.dataOf(o) ?: return emptyList()
        val arr = data.optJSONArray("result") ?: return emptyList()
        val out = ArrayList<MediaItem>(arr.length())
        for (i in 0 until arr.length()) {
            val x = arr.optJSONObject(i) ?: continue
            if (x.optString("type") != "video") continue
            val bvid = x.optString("bvid")
            if (bvid.isBlank()) continue
            out.add(
                MediaItem(
                    source = Sources.BILIBILI,
                    id = bvid,
                    title = clean(x.optString("title")),
                    artist = clean(x.optString("author")),
                    cover = fixUrl(x.optString("pic")),
                    durationMs = BiliApi.parseDurationMs(x.optString("duration")),
                    note = "",
                )
            )
        }
        return out
    }

    /** 去 HTML 标签 + 反转义 */
    private fun clean(text: String): String {
        if (text.isEmpty()) return ""
        var s = HTML_TAG.replace(text, "")
        for ((k, v) in HTML_ENTITIES) s = s.replace(k, v)
        return s.trim()
    }

    /** //i0.hdslb.com/... 补协议 */
    private fun fixUrl(url: String): String {
        val u = url.trim()
        return when {
            u.startsWith("//") -> "https:$u"
            u.startsWith("http://") -> "https://" + u.removePrefix("http://")
            else -> u
        }
    }

    // ---------- 解析直链 ----------

    override suspend fun resolve(item: MediaItem, quality: String): List<Artifact> {
        BiliApi.ensureBuvid()
        val bv = item.id
        if (bv.isBlank()) throw IOException("B站条目缺少 BV 号")

        val cid = if (item.cid > 0) item.cid else fetchCid(bv, item.page)
        if (cid <= 0) throw IOException("取 cid 失败($bv)，视频可能已失效")

        val want = quality.toIntOrNull() ?: defaultQuality.toInt()
        var durl = fetchDurl(bv, cid, want)

        if (durl.optJSONArray("durl") == null || durl.optJSONArray("durl")!!.length() == 0) {
            Logs.w("playurl(html5/fnval=1) 无 durl，降级 pc/fnval=1")
            durl = fetchDurlPc(bv, cid, 64)
        }

        val arr = durl.optJSONArray("durl")
        if (arr == null || arr.length() == 0) {
            throw IOException("该视频无可用 mp4 直链($bv)，可能需登录或为付费/受限内容")
        }

        val realQn = durl.optInt("quality", want)
        val format = durl.optString("format").ifBlank { "mp4" }
        if (realQn != want) Logs.w("实际清晰度 ${qnLabel(realQn)}（请求 ${qnLabel(want)} 未开放）")
        val headers = BiliApi.videoHeaders(bv)
        val base = item.baseName()
        val single = arr.length() == 1
        if (!single) Logs.w("视频为 ${arr.length()} 段，按独立文件保存（不拼接）")

        val out = ArrayList<Artifact>(arr.length())
        for (i in 0 until arr.length()) {
            val seg = arr.getJSONObject(i)
            val url = seg.optString("url")
            if (url.isBlank()) throw IOException("直链为空($bv)")
            out.add(
                Artifact(
                    fileName = if (single) "$base.mp4" else "$base.part${i + 1}.mp4",
                    url = url,
                    headers = headers,
                    kind = Artifact.Kind.MEDIA,
                    sizeHint = seg.optLong("size", -1L),
                )
            )
        }
        Logs.i("B站解析成功 qn=$realQn(${qnLabel(realQn)}) format=$format 分段=${arr.length()}")
        return out
    }

    /** 取 cid：多 P 视频用 data.pages[page-1].cid，单 P 用 data.cid */
    private suspend fun fetchCid(bvid: String, page: Int): Long {
        val o = BiliApi.json("$VIEW?bvid=${BiliApi.urlEncode(bvid)}")
        if (BiliApi.codeOf(o) != 0) {
            Logs.e("取 cid 失败: ${BiliApi.messageOf(o)}")
            return 0L
        }
        val data = BiliApi.dataOf(o) ?: return 0L
        val pages = data.optJSONArray("pages")
        if (pages != null && pages.length() > 0) {
            val idx = (if (page < 1) 1 else page) - 1
            val pick = pages.optJSONObject(idx) ?: pages.optJSONObject(0)
            val c = pick?.optLong("cid", 0L) ?: 0L
            if (c > 0) return c
        }
        return data.optLong("cid", 0L)
    }

    /** 主路径：html5 + fnval=1 单文件 mp4；qn 不被接受时自动就近降级重试 */
    private suspend fun fetchDurl(bvid: String, cid: Long, want: Int): JSONObject {
        var o = playurl(bvid, cid, want, fnval = 1, platform = "html5", fourk = true)
        if (BiliApi.codeOf(o) != 0) {
            Logs.e("playurl 失败: code=${BiliApi.codeOf(o)} ${BiliApi.messageOf(o)}")
            return JSONObject()
        }
        var data = BiliApi.dataOf(o) ?: return JSONObject()
        val accept = intList(data.optJSONArray("accept_quality"))
        if (accept.isNotEmpty() && want !in accept) {
            val near = nearest(accept, want)
            if (near != want && near > 0) {
                Logs.w("qn=$want 不可用，自动降级到 qn=$near")
                o = playurl(bvid, cid, near, fnval = 1, platform = "html5", fourk = true)
                if (BiliApi.codeOf(o) == 0) {
                    BiliApi.dataOf(o)?.let { data = it }
                }
            }
        }
        return data
    }

    /** 降级：platform=pc + fnval=1，仍是单文件 durl */
    private suspend fun fetchDurlPc(bvid: String, cid: Long, qn: Int): JSONObject {
        val o = playurl(bvid, cid, qn, fnval = 1, platform = "pc", fourk = true)
        if (BiliApi.codeOf(o) != 0) {
            Logs.e("playurl(pc) 失败: code=${BiliApi.codeOf(o)} ${BiliApi.messageOf(o)}")
            return JSONObject()
        }
        return BiliApi.dataOf(o) ?: JSONObject()
    }

    private suspend fun playurl(
        bvid: String,
        cid: Long,
        qn: Int,
        fnval: Int,
        platform: String,
        fourk: Boolean,
    ): JSONObject {
        val url = buildString {
            append(PLAYURL)
            append("?bvid=").append(BiliApi.urlEncode(bvid))
            append("&cid=").append(cid)
            append("&qn=").append(qn)
            append("&fnval=").append(fnval)
            append("&fnver=0")
            append("&fourk=").append(if (fourk) "1" else "0")
            append("&platform=").append(platform)
            append("&high_quality=1")
        }
        val body = BiliApi.raw(url, "https://www.bilibili.com/video/$bvid")
        return BiliApi.parseJson(body)
    }

    private fun intList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        val out = ArrayList<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optInt(i, 0)
            if (v > 0) out.add(v)
        }
        return out
    }

    /** accept_quality 里最接近且不高于 want 的取值；都比 want 高时取最低的那个 */
    private fun nearest(accept: List<Int>, want: Int): Int {
        val w = QN_WEIGHT[want] ?: want
        val lower = accept.filter { (QN_WEIGHT[it] ?: 0) <= w }
        if (lower.isNotEmpty()) return lower.maxByOrNull { QN_WEIGHT[it] ?: 0 } ?: want
        return accept.minByOrNull { QN_WEIGHT[it] ?: 0 } ?: want
    }

    private fun qnLabel(qn: Int): String = when (qn) {
        16 -> "360P"
        32 -> "480P"
        64 -> "720P"
        74 -> "720P60"
        80 -> "1080P"
        112 -> "1080P+"
        116 -> "1080P60"
        120 -> "4K"
        else -> "qn$qn"
    }

    // ---------- 账号 ----------

    override suspend fun currentUser(): String? {
        if (!Cookies.isLoggedIn(Sources.BILIBILI)) return null
        return BiliApi.loginName()
    }
}
