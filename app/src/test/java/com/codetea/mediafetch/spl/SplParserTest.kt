package com.codetea.mediafetch.spl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SplParser 行为测试：纯 JVM，不碰 Android */
class SplParserTest {

    /** 毫秒补零：不足 3 位右补 0 */
    @Test
    fun millisecondPadding() {
        assertEquals(12500L, SplParser.parse("[0:12.5]A\n")[0].startMs)
        assertEquals(12050L, SplParser.parse("[0:12.05]A\n")[0].startMs)
        assertEquals(12000L, SplParser.parse("[0:12]A\n")[0].startMs)
    }

    /** 同时间戳的下一行是翻译 */
    @Test
    fun sameTimestampIsTranslation() {
        val lines = SplParser.parse("[00:01.000]原文\n[00:01.000]译1\n[00:02.000]第二句\n")
        assertEquals(2, lines.size)
        assertEquals(1000L, lines[0].startMs)
        assertEquals("原文", lines[0].text)
        assertEquals(listOf("译1"), lines[0].translation)
        assertEquals("第二句", lines[1].text)
        assertTrue(lines[1].translation.isEmpty())
    }

    /** 紧跟的无时间戳行是翻译，可以多行 */
    @Test
    fun followUpPlainLinesAreTranslation() {
        val lines = SplParser.parse("[00:01.000]原文\n译1\n译2\n[00:02.000]第二句\n")
        assertEquals(2, lines.size)
        assertEquals(listOf("译1", "译2"), lines[0].translation)
        assertTrue(lines[1].translation.isEmpty())
    }

    /** 只跟最后一句有关：中间出现新歌词后，之前的翻译关系断开 */
    @Test
    fun translationBindsToNearestLyric() {
        val lines = SplParser.parse("[00:01.000]甲\n[00:02.000]乙\n译乙\n")
        assertTrue(lines[0].translation.isEmpty())
        assertEquals(listOf("译乙"), lines[1].translation)
    }

    /** 兼容性字段行保留但不参与歌词，也不打断紧跟关系 */
    @Test
    fun fieldLinesIgnored() {
        val lines = SplParser.parse("[ti:歌名]\n[00:01.000]原文\n[by:某人]\n译1\n")
        assertEquals(1, lines.size)
        assertEquals("原文", lines[0].text)
        assertEquals(listOf("译1"), lines[0].translation)
    }

    /** [awlrc:...] 行整体忽略，且不影响紧跟翻译判定 */
    @Test
    fun awlrcLineIgnored() {
        val lines = SplParser.parse("[00:01.000]原文\n[awlrc:lrc:SGVsbG8=,awlrc:V29ybGQ=]\nHello\n")
        assertEquals(1, lines.size)
        assertEquals(listOf("Hello"), lines[0].translation)
    }

    /** 带时间戳的 [awlrc:...] 是歌词行，不按字段忽略 */
    @Test
    fun timedAwlrcLikeTextIsLyric() {
        val lines = SplParser.parse("[00:01.000][awlrc:lrc:SGVsbG8=]\n")
        assertEquals(1, lines.size)
        assertEquals("[awlrc:lrc:SGVsbG8=]", lines[0].text)
    }

    /** 一行多时间戳前缀展开成多行，翻译同时挂到展开后的每一行 */
    @Test
    fun multiTimestampPrefixExpands() {
        val lines = SplParser.parse("[00:01.000][00:05.000]你好\nHello\n")
        assertEquals(2, lines.size)
        assertEquals(listOf(1000L, 5000L), lines.map { it.startMs })
        assertEquals(listOf("Hello"), lines[0].translation)
        assertEquals(listOf("Hello"), lines[1].translation)
    }

    /** 行内逐字时间戳保留在一行里，不拆行 */
    @Test
    fun wordTimestampsStayInsideLine() {
        val lines = SplParser.parse("[00:01.000]你好[00:02.000]椒盐音乐[00:03.000]\n")
        assertEquals(1, lines.size)
        assertEquals("你好[00:02.000]椒盐音乐[00:03.000]", lines[0].text)
    }

    /** 只有时间戳的结束标记行不产生歌词 */
    @Test
    fun endMarkerSkipped() {
        val lines = SplParser.parse("[00:01.000]你好\n[00:02.000]\n[00:02.000]第二句\n")
        assertEquals(2, lines.size)
        assertEquals("你好", lines[0].text)
        assertEquals("第二句", lines[1].text)
        assertTrue(lines[1].translation.isEmpty())
    }

    /** 非法时间戳不崩，也不产生歌词 */
    @Test
    fun invalidTimestampDoesNotCrash() {
        assertTrue(SplParser.parse("[1:02:03]乱写\n[3:102.5]再来\n").isEmpty())
        assertTrue(SplParser.parse("").isEmpty())
        assertTrue(SplParser.parse("纯文本\n").isEmpty())
    }

    /** 纯 JVM：类可以直接被 JDK 加载 */
    @Test
    fun pureJvmLoadable() {
        assertEquals("com.codetea.mediafetch.spl.SplParser", SplParser::class.java.name)
        assertEquals("com.codetea.mediafetch.spl.SplWriter", SplWriter::class.java.name)
    }
}
