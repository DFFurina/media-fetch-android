package com.codetea.mediafetch.spl

import java.util.Locale
import kotlin.math.abs

/**
 * LRC -> SPL：把翻译歌词并入主歌词。
 * 引擎用法：SplWriter.merge(原文 lrc, 翻译 lrc, SplWriter.MODE_INLINE)
 */
object SplWriter {
    /** 翻译写成紧跟原文的、不带时间戳的行 */
    const val MODE_INLINE = "inline"

    /** 翻译写成同时间戳的另一行 */
    const val MODE_PAIR = "pair"

    /** 翻译整体对不上时的就近救援范围（毫秒） */
    private const val NEAR_MS = 300L

    /** 翻译行完全没有时间戳时的哨兵 */
    private const val NO_TS = -1L

    /** 毫秒 -> "[分:秒.毫秒]"，毫秒固定 3 位，分不截断 */
    @JvmStatic
    fun timestamp(ms: Long): String {
        val v = if (ms < 0L) 0L else ms
        return String.format(Locale.US, "[%02d:%02d.%03d]", v / 60000L, v / 1000L % 60L, v % 1000L)
    }

    /**
     * 合并原文与翻译，返回值以 \n 结尾（不产生 \r\n）。
     * 兼容性字段行保留在开头；[awlrc:...] 行丢弃；原文自带的翻译行按 mode 重新落位。
     */
    @JvmStatic
    @JvmOverloads
    fun merge(originalLrc: String?, translationLrc: String?, mode: String = MODE_INLINE): String {
        val sb = StringBuilder()
        val items = ArrayList<Item>()
        val plains = ArrayList<String>()
        var last: Item? = null
        for (node in SplCore.scan(originalLrc)) {
            when (node) {
                is SplCore.Node.Field -> sb.append(node.raw).append('\n')
                is SplCore.Node.Plain -> {
                    plains.add(node.text)
                    last?.own?.add(node.text)
                }
                is SplCore.Node.Lyric -> {
                    val item = Item(node.times, node.text)
                    items.add(item)
                    last = item
                }
            }
        }
        if (items.isEmpty()) {
            val texts = if (plains.isNotEmpty()) plains else translations(translationLrc).map { it.text }
            val body = if (texts.isEmpty()) "（本曲暂无歌词）" else texts.joinToString(" / ")
            return sb.append(timestamp(0L)).append(body).append('\n').toString()
        }
        val attached = attach(items, translations(translationLrc))
        val pair = mode == MODE_PAIR
        items.forEachIndexed { i, item ->
            sb.append(item.times.joinToString("") { timestamp(it) }).append(item.text).append('\n')
            for (text in item.own + attached[i].orEmpty()) {
                if (pair) sb.append(timestamp(item.times.first()))
                sb.append(text).append('\n')
            }
        }
        return sb.toString()
    }

    /** 输出用的一行：多前缀时间戳 + 文本 + 原文自带的翻译行 */
    private class Item(val times: List<Long>, val text: String) {
        val own = ArrayList<String>()
    }

    /** 一个翻译条目 */
    private class Trans(val ms: Long, val text: String)

    /** 解析翻译 LRC；整份没有时间戳时当作第一句的翻译 */
    private fun translations(text: String?): List<Trans> {
        val nodes = SplCore.scan(text)
        val timed = nodes.filterIsInstance<SplCore.Node.Lyric>().map { Trans(it.times.first(), it.text) }
        if (timed.isNotEmpty()) return timed
        val plain = nodes.filterIsInstance<SplCore.Node.Plain>().map { it.text }
        return if (plain.isEmpty()) emptyList() else listOf(Trans(NO_TS, plain.joinToString(" / ")))
    }

    /** 按同时间戳把翻译归到主歌词；一条都没对上时按 NEAR_MS 内唯一邻近行救援 */
    private fun attach(items: List<Item>, trans: List<Trans>): Map<Int, List<String>> {
        val map = LinkedHashMap<Int, MutableList<String>>()
        fun put(i: Int, t: String) {
            map.getOrPut(i) { ArrayList() }.add(t)
        }
        for (t in trans) {
            if (t.ms == NO_TS) {
                if (items.isNotEmpty()) put(0, t.text)
                continue
            }
            val i = items.indexOfFirst { t.ms in it.times }
            if (i >= 0) put(i, t.text)
        }
        if (map.isEmpty() && trans.any { it.ms != NO_TS }) {
            for (t in trans) {
                if (t.ms == NO_TS) continue
                val hits = items.indices.filter { abs(items[it].times.first() - t.ms) <= NEAR_MS }
                if (hits.size == 1) put(hits[0], t.text)
            }
        }
        return map
    }
}
