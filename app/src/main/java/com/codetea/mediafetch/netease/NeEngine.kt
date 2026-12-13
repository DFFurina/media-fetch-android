package com.codetea.mediafetch.netease

import com.codetea.mediafetch.core.Artifact
import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Http
import com.codetea.mediafetch.core.Logs
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Prefs
import com.codetea.mediafetch.core.SourceEngine
import com.codetea.mediafetch.core.Sources
import com.codetea.mediafetch.spl.SplWriter
import org.json.JSONObject

/**
 * 网易云音乐引擎。
 * 搜索：cloudsearch/pc（新缩写 ar/al/dt），失败降级 search/get（旧字段 artists/album/duration）。
 * 解析：player/url/v1 取直链（必须登录），歌词走 song/lyric 并交给 SplWriter。
 */
object NeEngine : SourceEngine {
    override val source: String = Sources.NETEASE
    override val displayName: String = "网易云音乐"
    override val subDir: String = "网易云音乐"
    override val defaultQuality: String = "exhigh"

    private const val CLOUDSEARCH = "/api/cloudsearch/pc"
    private const val SEARCH_FALLBACK = "/api/search/get"
    private const val PLAYER_URL = "/api/song/enhance/player/url/v1"
    private const val LYRIC = "/api/song/lyric"
    private const val ACCOUNT = "/api/nuser/account/get"

    /** 匿名拿不到播放地址，未登录直接给这句 */
    private const val LOGIN_HINT = "网易云需要登录后才能获取播放地址，请先在「登录」里扫码"

    override fun qualityOptions(): List<Pair<String, String>> = listOf(
        "标准 standard" to "standard",
        "较高 higher" to "higher",
        "极高 exhigh" to "exhigh",
        "无损 lossless" to "lossless",
        "Hi-Res hires" to "hires",
    )

    // ---------- 搜索 ----------

    override suspend fun search(keyword: String, page: Int, pageSize: Int): List<MediaItem> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val offset = (if (page < 1) 0 else page - 1) * pageSize
        val briefs = ArrayList<String>(2)

        // 主路径：cloudsearch/pc，明文 JSON
        try {
            val o = NeApi.postJson(
                CLOUDSEARCH,
                form = mapOf(
                    "s" to kw,
                    "type" to "1",
                    "offset" to offset.toString(),
                    "limit" to pageSize.toString(),
                    "total" to "true",
                ),
                what = "搜索",
            )
            val songs = songsOf(o)
            if (!songs.isNullOrEmpty()) return songs.map { toMediaItem(it) }
            briefs.add("cloudsearch/pc 无结果 ${NeApi.brief(o.toString())}")
        } catch (e: Throwable) {
            briefs.add("cloudsearch/pc 异常 ${e.message}")
            Logs.w("网易云搜索(cloudsearch)失败: ${e.message}")
        }

        // 降级：search/get，旧字段名
        try {
            val o = NeApi.getJson(
                SEARCH_FALLBACK,
                mapOf(
                    "s" to kw,
                    "type" to "1",
                    "offset" to offset.toString(),
                    "limit" to pageSize.toString(),
                ),
                "搜索(降级)",
            )
            val songs = songsOf(o)
            if (!songs.isNullOrEmpty()) return songs.map { toMediaItem(it) }
            briefs.add("search/get 无结果 ${NeApi.brief(o.toString())}")
        } catch (e: Throwable) {
            briefs.add("search/get 异常 ${e.message}")
            Logs.w("网易云搜索(降级)失败: ${e.message}")
        }

        for (b in briefs) Logs.e("网易云搜索 $b")
        throw IllegalStateException("网易云搜索失败: ${briefs.joinToString(" | ")}")
    }

    /** result.songs，兼容顶层 songs */
    private fun songsOf(o: JSONObject): List<JSONObject>? {
        val arr = o.obj("result")?.arr("songs") ?: o.arr("songs") ?: return null
        val out = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            val one = arr.optJSONObject(i)
            if (one != null) out.add(one)
        }
        return out
    }

    // ---------- 解析直链 ----------

    override suspend fun resolve(item: MediaItem, quality: String): List<Artifact> {
        if (!Cookies.isLoggedIn(source)) throw IllegalStateException(LOGIN_HINT)
        val audio = resolveAudio(item, quality)
        val base = item.baseName()
        val out = ArrayList<Artifact>(4)
        out.add(
            Artifact(
                fileName = "$base.${audio.ext}",
                url = audio.url,
                headers = mediaHeaders(),
                kind = Artifact.Kind.MEDIA,
                sizeHint = audio.size,
            )
        )
        out.addAll(lyricArtifacts(item, base))
        return out
    }

    private class Audio(val url: String, val ext: String, val size: Long)

    /** 逐级降级取直链；只有试听片段时先用着，不阻断下载 */
    private suspend fun resolveAudio(item: MediaItem, quality: String): Audio {
        var trial: Audio? = null
        var lastCode = -1
        for (level in levelChain(quality)) {
            val o = try {
                NeApi.getJson(
                    PLAYER_URL,
                    mapOf(
                        "ids" to "[${item.id}]",
                        "level" to level,
                        "encodeType" to encodeTypeFor(level),
                        "x-real-ip" to NeApi.REAL_IP,
                    ),
                    "获取播放地址($level)",
                )
            } catch (e: Throwable) {
                Logs.w("播放地址 $level 失败: ${e.message}")
                null
            }
            val d = o?.arr("data")?.optJSONObject(0)
            if (d == null) continue
            lastCode = d.optInt("code", -1)
            val url = d.str("url")
            if (url.isBlank()) {
                Logs.w("$level 无直链 code=$lastCode")
                continue
            }
            val one = Audio(url, extFor(d.str("type"), url), d.optLong("size", -1L))
            if (d.isNull("freeTrialInfo")) return one
            Logs.w("$level 只返回试听片段，继续降级")
            if (trial == null) trial = one
        }
        trial?.let { return it }
        throw IllegalStateException("获取播放地址失败(code=$lastCode)，该歌曲可能需要 VIP 会员或已下架")
    }

    private fun mediaHeaders(): Map<String, String> = mapOf(
        "User-Agent" to Http.UA_ANDROID,
        "Referer" to "${NeApi.BASE}/",
    )

    // ---------- 歌词 ----------

    /** 歌词失败只记日志，不影响音频下载 */
    private suspend fun lyricArtifacts(item: MediaItem, base: String): List<Artifact> {
        val out = ArrayList<Artifact>(3)
        var orig = ""
        var trans = ""
        try {
            val o = NeApi.getJson(
                LYRIC,
                mapOf("id" to item.id, "lv" to "-1", "kv" to "-1", "tv" to "-1"),
                "获取歌词",
            )
            orig = o.obj("lrc")?.str("lyric").orEmpty()
            trans = o.obj("tlyric")?.str("lyric").orEmpty()
        } catch (e: Throwable) {
            Logs.w("歌词获取失败 ${item.title}: ${e.message}")
            return out
        }
        if (orig.isBlank() && trans.isBlank()) return out
        if (Prefs.splEnabled) {
            out.add(
                Artifact(
                    fileName = "$base.spl",
                    inline = SplWriter.merge(orig, trans, Prefs.splTranslationMode),
                    kind = Artifact.Kind.LYRIC,
                )
            )
        }
        if (Prefs.saveRawLrc && orig.isNotBlank()) {
            out.add(
                Artifact(
                    fileName = "OrigLyrics/$base.lrc",
                    inline = orig,
                    kind = Artifact.Kind.LYRIC,
                )
            )
            if (trans.isNotBlank()) {
                out.add(
                    Artifact(
                        fileName = "TransLyrics/$base.lrc",
                        inline = trans,
                        kind = Artifact.Kind.LYRIC,
                    )
                )
            }
        }
        return out
    }

    // ---------- 账号 ----------

    override suspend fun currentUser(): String? {
        if (!Cookies.isLoggedIn(source)) return null
        return try {
            NeApi.getJson(ACCOUNT, what = "获取账号")
                .obj("profile")?.str("nickname")?.takeIf { it.isNotBlank() }
        } catch (e: Throwable) {
            Logs.w("获取网易云账号失败: ${e.message}")
            null
        }
    }
}
