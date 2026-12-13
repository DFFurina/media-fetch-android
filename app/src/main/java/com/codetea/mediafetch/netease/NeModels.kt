package com.codetea.mediafetch.netease

import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Sources
import org.json.JSONArray
import org.json.JSONObject

/**
 * 搜索结果里的一首歌。
 * 字段名同时兼容 cloudsearch/pc 的新缩写（ar/al/dt）与 search/get 的旧字段（artists/album/duration）。
 */
data class NeSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val cover: String,
    val durationMs: Long,
    val fee: Int,
) {
    /** fee=1 会员曲 / fee=4 付费专辑；只作提示，不阻止下载 */
    val paywalled: Boolean get() = fee == 1 || fee == 4

    fun toMediaItem(): MediaItem = MediaItem(
        source = Sources.NETEASE,
        id = id,
        title = title,
        artist = artist,
        album = album,
        cover = cover,
        durationMs = durationMs,
        paywalled = paywalled,
        note = if (fee != 0) "VIP" else "",
    )
}

/** JSONObject -> MediaItem，字段名两套都认 */
fun toMediaItem(song: JSONObject): MediaItem = parseSong(song).toMediaItem()

fun parseSong(song: JSONObject): NeSong {
    val artists = song.arr("ar") ?: song.arr("artists")
    val names = ArrayList<String>(2)
    if (artists != null) {
        for (i in 0 until artists.length()) {
            val name = artists.optJSONObject(i)?.str("name").orEmpty()
            if (name.isNotBlank()) names.add(name)
        }
    }
    val album = song.obj("al") ?: song.obj("album")
    val dt = song.optLong("dt", 0L).takeIf { it > 0L } ?: song.optLong("duration", 0L)
    return NeSong(
        id = song.str("id"),
        title = stripEm(song.str("name")),
        artist = names.joinToString("、"),
        album = album?.str("name").orEmpty(),
        cover = album?.str("picUrl").orEmpty(),
        durationMs = dt,
        fee = song.optInt("fee", 0),
    )
}

private val EM_TAG = Regex("<[^>]+>")

/** 去掉搜索高亮标签：<em class="keyword">晴天</em> -> 晴天 */
fun stripEm(s: String): String = EM_TAG.replace(s, "").trim()

/** 音质由高到低 */
private val LEVELS = listOf("hires", "lossless", "exhigh", "higher", "standard")

/** 请求音质 -> 降级链：从请求档开始逐级往下，最多 5 次 */
fun levelChain(quality: String): List<String> {
    val i = LEVELS.indexOf(quality.trim().lowercase())
    return if (i < 0) listOf("exhigh", "higher", "standard") else LEVELS.drop(i)
}

/** lossless/hires 走 flac，其余走 mp3 */
fun encodeTypeFor(level: String): String =
    if (level == "lossless" || level == "hires") "flac" else "mp3"

/** 扩展名：响应 type 或直链里出现 flac 就用 flac */
fun extFor(type: String?, url: String?): String {
    val t = (type ?: "").trim().lowercase()
    val u = (url ?: "").lowercase()
    return if (t == "flac" || u.contains(".flac")) "flac" else "mp3"
}

/** 取值：字段缺失或 JSON null 都当空串（org.json 的 optString 对 null 会返回 "null"） */
internal fun JSONObject.str(name: String): String {
    if (isNull(name)) return ""
    return optString(name, "").trim()
}

internal fun JSONObject.obj(name: String): JSONObject? = optJSONObject(name)

internal fun JSONObject.arr(name: String): JSONArray? = optJSONArray(name)
