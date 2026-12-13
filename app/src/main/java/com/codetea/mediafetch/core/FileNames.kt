package com.codetea.mediafetch.core

import java.util.regex.Pattern

/** 文件名清洗，与桌面端脚本保持一致的行为 */
object FileNames {
    private val ILLEGAL = Pattern.compile("[\\\\/:*?\"<>|\\x00-\\x1f]")
    private val WINDOWS_RESERVED = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )

    /** 去掉非法字符、压缩空白、限长；空串退化为 unknown */
    @JvmStatic
    fun safe(value: String?, limit: Int = 110): String {
        var s = ILLEGAL.matcher(value ?: "").replaceAll("_").trim().trim('.')
        s = s.replace(Regex("\\s+"), " ").take(limit).trim().trimEnd('.', ' ')
        if (s.isEmpty()) s = "unknown"
        if (s.uppercase() in WINDOWS_RESERVED) s = "_$s"
        return s
    }

    /** 从任意文本/链接里抠出 BV 号 */
    @JvmStatic
    fun findBvid(text: String?): String? {
        val m = Regex("(?i)(BV[0-9A-Za-z]{10})").find(text ?: "") ?: return null
        return m.groupValues[1].let { "BV" + it.substring(2) }
    }

    /** 从任意文本/链接里抠出网易云歌曲 id */
    @JvmStatic
    fun findSongId(text: String?): String? {
        val t = text ?: ""
        Regex("[?&#]id=(\\d{3,})").find(t)?.let { return it.groupValues[1] }
        Regex("song/(\\d{3,})").find(t)?.let { return it.groupValues[1] }
        Regex("^\\s*(\\d{3,})\\s*$").find(t)?.let { return it.groupValues[1] }
        return null
    }
}
