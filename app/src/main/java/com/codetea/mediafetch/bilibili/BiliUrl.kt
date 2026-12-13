package com.codetea.mediafetch.bilibili

import com.codetea.mediafetch.core.FileNames
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Sources

/**
 * 从用户粘贴的文本/链接里解析出 B 站条目。
 * 支持 https://www.bilibili.com/video/BV1xx411c7mD?p=2 、b23.tv 短链文本、纯 BV 号。
 * 只做识别不做网络请求，cid 交给 BiliEngine.resolve 补。
 */
fun bilibiliItemFromInput(text: String, quality: String): MediaItem? {
    val bvid = FileNames.findBvid(text) ?: return null
    val page = parsePage(text)
    return MediaItem(
        source = Sources.BILIBILI,
        id = bvid,
        cid = 0L,
        page = page,
        note = if (page > 1) "分P $page" else "",
    )
}

/** 抠分 P 序号：?p=2 / &p=2 / #p=2 / ?p=2& 都认，缺省 1 */
private fun parsePage(text: String): Int {
    val m = Regex("(?:[?&#])p=(\\d{1,4})", RegexOption.IGNORE_CASE).find(text) ?: return 1
    val n = m.groupValues[1].toIntOrNull() ?: return 1
    return if (n < 1) 1 else n
}
