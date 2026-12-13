package com.codetea.mediafetch.core

import android.content.Context
import android.content.SharedPreferences

/**
 * 极简设置存储。所有 key 都在这里集中声明，UI / 引擎都只通过本类读写。
 */
object Prefs {
    private const val FILE = "mediafetch"
    lateinit var prefs: SharedPreferences
        private set

    fun init(ctx: Context) {
        if (!::prefs.isInitialized) prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    /** SAF 目标目录（持久化授权后的 uri 字符串）；null=未选择 */
    var treeUri: String?
        get() = prefs.getString("treeUri", null)
        set(v) = prefs.edit().putString("treeUri", v).apply()

    /** 未选 SAF 时的兜底目录展示名 */
    var localDirLabel: String?
        get() = prefs.getString("localDirLabel", null)
        set(v) = prefs.edit().putString("localDirLabel", v).apply()

    /** 网易云音质: standard / higher / exhigh / lossless / hires */
    var neteaseQuality: String
        get() = prefs.getString("neQuality", "exhigh") ?: "exhigh"
        set(v) = prefs.edit().putString("neQuality", v).apply()

    /** B站清晰度 qn: 16=360P 32=480P 64=720P 80=1080P 112=1080P+ 120=4K */
    var biliQuality: String
        get() = prefs.getString("biliQuality", "80") ?: "80"
        set(v) = prefs.edit().putString("biliQuality", v).apply()

    /** 同时保存 SPL 歌词 */
    var splEnabled: Boolean
        get() = prefs.getBoolean("spl", true)
        set(v) = prefs.edit().putBoolean("spl", v).apply()

    /** 同时保存原始 LRC / 翻译 LRC */
    var saveRawLrc: Boolean
        get() = prefs.getBoolean("rawLrc", true)
        set(v) = prefs.edit().putBoolean("rawLrc", v).apply()

    /** SPL 里翻译的写法: inline=原文 紧跟 无时间戳翻译行；pair=同时间戳两行 */
    var splTranslationMode: String
        get() = prefs.getString("splMode", "inline") ?: "inline"
        set(v) = prefs.edit().putString("splMode", v).apply()

    /** 每个音源单独建子目录 */
    var perSourceDir: Boolean
        get() = prefs.getBoolean("perSourceDir", true)
        set(v) = prefs.edit().putBoolean("perSourceDir", v).apply()

    /** 并发下载数 */
    var concurrency: Int
        get() = prefs.getInt("concurrency", 3)
        set(v) = prefs.edit().putInt("concurrency", v.coerceIn(1, 8)).apply()

    fun quality(source: String): String =
        if (source == Sources.BILIBILI) biliQuality else neteaseQuality

    fun setQuality(source: String, value: String) {
        if (source == Sources.BILIBILI) biliQuality = value else neteaseQuality = value
    }
}
