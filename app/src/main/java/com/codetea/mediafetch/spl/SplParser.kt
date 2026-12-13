package com.codetea.mediafetch.spl

/**
 * 一行歌词。
 *
 * @param startMs     行首时间戳（毫秒）
 * @param text        歌词文本，行内逐字时间戳原样保留
 * @param translation 归到这一行的翻译行（可能多行）
 */
data class SplLine(
    val startMs: Long,
    val text: String,
    val translation: List<String> = emptyList(),
)

/**
 * SPL 解析器：把翻译（同时间戳的下一行、紧跟的无时间戳行）归到主歌词上。
 * 兼容性字段行、[awlrc:...] 行跳过，只有时间戳的结束标记行不产生歌词。
 * 纯 Kotlin，无 Android 依赖。
 */
object SplParser {
    /** 解析成有序歌词行；一行多前缀时间戳（重复行）会展开成多行 */
    fun parse(text: String): List<SplLine> {
        val out = ArrayList<SplLine>()
        var group = ArrayList<SplLine>()
        fun flush() {
            out.addAll(group)
            group = ArrayList()
        }
        for (node in SplCore.scan(text)) {
            when (node) {
                is SplCore.Node.Field -> {}
                is SplCore.Node.Plain -> addTranslation(group, node.text)
                is SplCore.Node.Lyric -> {
                    if (group.isNotEmpty() && group[0].startMs == node.times.first()) {
                        addTranslation(group, node.text)
                    } else {
                        flush()
                        group = ArrayList(node.times.map { SplLine(it, node.text) })
                    }
                }
            }
        }
        flush()
        return out
    }

    /** 把翻译文本补到这一组（同一行展开的多条）歌词上 */
    private fun addTranslation(group: MutableList<SplLine>, text: String) {
        for (i in group.indices) {
            group[i] = group[i].copy(translation = group[i].translation + text)
        }
    }
}

/** SplParser 与 SplWriter 共用的行级扫描 */
internal object SplCore {

    /** 扫描结果的一行 */
    sealed class Node {
        /** 兼容性字段行 [名称:内容]，原样保留 */
        data class Field(val raw: String) : Node()

        /** 歌词行；times 是行首连续的时间戳（重复行语法），text 保留行内逐字时间戳 */
        data class Lyric(val times: List<Long>, val text: String) : Node()

        /** 无时间戳的纯文本行，可能是上一句的翻译 */
        data class Plain(val text: String) : Node()
    }

    /** 时间戳：[分:秒] / [分:秒.毫秒]，分 1-3 位、秒 1-2 位、毫秒 1-6 位 */
    private val TS = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:\\.(\\d{1,6}))?\\]")

    /** awlrc 容器必须含其中至少一个子字段 */
    private val AWLRC_KEYS = setOf("lrc", "awlrc", "tlrc", "rlrc")

    /** 子字段值：Base64 字符形式，尾部可带 1-2 个 = */
    private val BASE64 = Regex("^[A-Za-z0-9+/]+={0,2}$")

    /** 扫全文；空行、[awlrc:...] 行、只有时间戳的结束标记行都不进结果 */
    fun scan(text: String?): List<Node> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Node>()
        val body = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        for (raw in body.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty() || isAwlrcLine(line)) continue
            val times = ArrayList<Long>(2)
            var pos = 0
            while (true) {
                val m = TS.find(line, pos) ?: break
                if (m.range.first != pos) break
                times.add(toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3]))
                pos = m.range.last + 1
            }
            if (times.isEmpty()) {
                out.add(if (isFieldLine(line)) Node.Field(line) else Node.Plain(line))
                continue
            }
            val text0 = line.substring(pos).trim()
            if (text0.isNotEmpty()) out.add(Node.Lyric(times, text0))
        }
        return out
    }

    /** 分/秒/毫秒 -> 毫秒；毫秒不足 3 位右补 0，超过 3 位截断（左侧对齐） */
    private fun toMs(min: String, sec: String, ms: String): Long =
        min.toLong() * 60000L + sec.toLong() * 1000L + ms.padEnd(3, '0').take(3).toInt()

    /** 整行由一个或多个 [名称:内容] 组成、且名称不是纯数字时为兼容性字段行 */
    private fun isFieldLine(line: String): Boolean {
        if (!line.startsWith("[") || !line.endsWith("]")) return false
        var i = 0
        var any = false
        while (i < line.length) {
            if (line[i] != '[') return false
            val end = line.indexOf(']', i)
            if (end < 0) return false
            val inner = line.substring(i + 1, end)
            val colon = inner.indexOf(':')
            if (colon <= 0) return false
            if (inner.substring(0, colon).all { it.isDigit() }) return false
            any = true
            i = end + 1
        }
        return any
    }

    /** LX Music 的 [awlrc:...] 容器行：整行忽略规则见 SPL 规范 */
    private fun isAwlrcLine(line: String): Boolean {
        if (line.length < 9 || !line.startsWith("[awlrc:", true) || !line.endsWith("]")) return false
        val inner = line.substring(7, line.length - 1)
        var hit = false
        for (part in inner.split(',')) {
            val colon = part.indexOf(':')
            if (colon <= 0) continue
            if (part.substring(0, colon).trim().lowercase() !in AWLRC_KEYS) continue
            if (!BASE64.matches(part.substring(colon + 1).trim())) return false
            hit = true
        }
        return hit
    }
}
