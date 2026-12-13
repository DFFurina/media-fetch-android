package com.codetea.mediafetch.core

/** 音源标识 */
object Sources {
    const val NETEASE = "netease"
    const val BILIBILI = "bilibili"
}

/**
 * 一条可下载的媒体条目（搜索结果 / 解析结果统一用这个）。
 *
 * @param id    网易云=歌曲 id，B站=BV 号
 * @param cid   B站分 P 的 cid，网易云=0
 * @param page  B站分 P 序号，从 1 开始
 */
data class MediaItem(
    val source: String,
    val id: String,
    val cid: Long = 0L,
    val page: Int = 1,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val cover: String = "",
    val durationMs: Long = 0L,
    /** true=需要付费/会员，仅作提示，不阻止下载 */
    val paywalled: Boolean = false,
    /** 备注：如 "1080P" / "SQ" / "分P 2" */
    val note: String = "",
) {
    /** 落盘用的基础名（不含目录、不含扩展名），由各引擎自行拼接 */
    fun baseName(prefixId: Boolean = false): String {
        val a = artist.ifBlank { "未知" }
        val raw = if (source == Sources.BILIBILI) "$title - $a" else "$title - $a"
        return FileNames.safe(if (prefixId) "$raw [$id]" else raw)
    }
}

/**
 * 一个待下载的具体文件。引擎只需把 URL 和请求头拼好，
 * 真正的下载、进度、断点续传、落盘都由 [Downloader] 负责。
 *
 * @param inline 非 null 时表示内容由引擎直接生成（例如 SPL 歌词），此时忽略 [url]
 */
data class Artifact(
    val fileName: String,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val inline: String? = null,
    val kind: Kind = Kind.MEDIA,
    val sizeHint: Long = -1L,
) {
    enum class Kind { MEDIA, LYRIC }
}

/** 各音源必须实现的接口。实现必须是线程安全/可并发调用的。 */
interface SourceEngine {
    val source: String
    val displayName: String

    /** 默认音质标识（见 Prefs 注释） */
    val defaultQuality: String

    /** 音质下拉选项：显示名 -> 取值 */
    fun qualityOptions(): List<Pair<String, String>>

    /** 搜索，失败抛异常（IOException / IllegalStateException） */
    suspend fun search(keyword: String, page: Int, pageSize: Int = 30): List<MediaItem>

    /**
     * 解析该条目最终需要下载的文件（通常：音频/视频 1 个 + 歌词 0~1 个）。
     * @param quality 音质标识
     */
    suspend fun resolve(item: MediaItem, quality: String): List<Artifact>

    /** 落盘子目录名，例如 "网易云音乐" / "Bilibili" */
    val subDir: String

    /** 当前账号昵称；未登录返回 null */
    suspend fun currentUser(): String?
}

/** 二维码登录流程；网易云与 B站结构一致 */
interface QrLoginFlow {
    /** 生成二维码：content 是要编码进二维码的文本，key 用于轮询 */
    suspend fun qrStart(): QrStart
    /** 轮询一次状态 */
    suspend fun qrPoll(start: QrStart): QrPoll
    /** 轮询成功后调用，把昵称取回来 */
    suspend fun afterSuccess(): String?
}

data class QrStart(val content: String, val key: String)

sealed class QrPoll {
    /** 等待扫码 */
    object Wait : QrPoll()
    /** 已扫码，等待确认 */
    object Scanned : QrPoll()
    /** 二维码过期，需要重新生成 */
    object Expired : QrPoll()
    data class Done(val nickname: String? = null) : QrPoll()
    data class Failed(val message: String) : QrPoll()
}

/** 手机号 + 短信验证码登录（目前网易云支持） */
interface PhoneLoginFlow {
    /** 发送验证码；成功返回 null，失败返回错误信息 */
    suspend fun sendSms(phone: String, countryCode: String = "86"): String?
    /** 提交验证码；成功返回 null，失败返回错误信息 */
    suspend fun loginBySms(phone: String, captcha: String, countryCode: String = "86"): String?
}
