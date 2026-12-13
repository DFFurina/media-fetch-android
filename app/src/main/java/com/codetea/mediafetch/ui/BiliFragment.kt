package com.codetea.mediafetch.ui

import com.codetea.mediafetch.core.FileNames
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Sources

/** 哔哩哔哩搜索页 */
class BiliFragment : SearchFragment() {

    override val source: String = Sources.BILIBILI

    override val hintText: String = "搜索视频，或粘贴 BV 号 / 视频链接"

    override fun buildDirectItem(text: String): MediaItem? {
        val bv = FileNames.findBvid(text) ?: return null
        return MediaItem(
            source = Sources.BILIBILI,
            id = bv,
            title = "BV 视频 $bv",
            artist = "Bilibili",
        )
    }
}
