package com.codetea.mediafetch.ui

import com.codetea.mediafetch.core.FileNames
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Sources

/** 网易云搜索页 */
class NeFragment : SearchFragment() {

    override val source: String = Sources.NETEASE

    override val hintText: String = "搜索歌曲/歌手/歌单，或粘贴歌曲链接"

    override fun buildDirectItem(text: String): MediaItem? {
        val id = FileNames.findSongId(text) ?: return null
        return MediaItem(
            source = Sources.NETEASE,
            id = id,
            title = "歌曲 $id",
            artist = "网易云音乐",
        )
    }
}
