package com.codetea.mediafetch.spl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SplWriter 行为测试：纯 JVM，不碰 Android */
class SplWriterTest {

    /** 毫秒不足 3 位右补 0 */
    @Test
    fun timestampPadding() {
        assertEquals("[00:12.500]", SplWriter.timestamp(12500L))
        assertEquals("[00:12.050]", SplWriter.timestamp(12050L))
        assertEquals("[103:03.405]", SplWriter.timestamp(6183405L))
        assertEquals("[00:00.000]", SplWriter.timestamp(0L))
        assertEquals("[00:12.500]你好\n[00:12.050]世界\n", SplWriter.merge("[0:12.5]你好\n[0:12.05]世界\n", null))
    }

    /** 非法时间戳（[1:02:03]、秒超位数）不能崩 */
    @Test
    fun invalidTimestampDoesNotCrash() {
        val out = SplWriter.merge("[1:02:03]乱写\n[3:102.5]再来\n", null)
        assertTrue(out.endsWith("\n"))
        assertTrue(out.contains("乱写"))
        assertTrue(out.contains("再来"))
    }

    /** 同时间戳翻译：inline 模式不带时间戳，紧跟原文下一行 */
    @Test
    fun inlineTranslation() {
        val out = SplWriter.merge(
            "[00:01.000]原文\n[00:02.000]第二句\n",
            "[00:01.000]译1\n[00:02.000]译2\n",
        )
        assertEquals("[00:01.000]原文\n译1\n[00:02.000]第二句\n译2\n", out)
    }

    /** pair 模式：翻译行带同时间戳 */
    @Test
    fun pairModeTranslation() {
        val out = SplWriter.merge("[00:01.000]原文\n[00:02.000]第二句\n", "[00:01.000]译1\n", SplWriter.MODE_PAIR)
        assertEquals("[00:01.000]原文\n[00:01.000]译1\n[00:02.000]第二句\n", out)
    }

    /** 多行翻译：同时间戳多行全部保留 */
    @Test
    fun multiLineTranslation() {
        val out = SplWriter.merge("[00:01.000]原文\n", "[00:01.000]译1\n[00:01.000]译2\n")
        assertEquals("[00:01.000]原文\n译1\n译2\n", out)
        val plain = SplWriter.merge("[00:01.000]原文\n译1\n译2\n", null)
        assertEquals("[00:01.000]原文\n译1\n译2\n", plain)
    }

    /** 元数据字段行原样保留在开头，且不当歌词 */
    @Test
    fun metadataKeptAtTop() {
        val out = SplWriter.merge("[ti:歌名]\n[ar:歌手]\n[al:专辑]\n[offset:0]\n[00:01.000]原文\n", "[00:01.000]译1\n")
        assertEquals("[ti:歌名]\n[ar:歌手]\n[al:专辑]\n[offset:0]\n[00:01.000]原文\n译1\n", out)
    }

    /** [awlrc:...] 行被忽略，其后紧跟的无时间戳行仍算上一句的翻译 */
    @Test
    fun awlrcLineIgnored() {
        val src = "[00:01.000]原文\n[awlrc:lrc:SGVsbG8=,awlrc:V29ybGQ=]\nHello\n"
        assertEquals("[00:01.000]原文\nHello\n", SplWriter.merge(src, null))
    }

    /** 一行多时间戳前缀（重复行）不丢失 */
    @Test
    fun repeatLineKeepsAllTimestamps() {
        assertEquals("[00:01.000][00:05.000]你好\n", SplWriter.merge("[00:01.000][00:05.000]你好\n", null))
    }

    /** 行内逐字时间戳原样透传，不被拆行 */
    @Test
    fun wordTimestampsPassThrough() {
        val out = SplWriter.merge("[00:01.000]你好[00:02.000]椒盐音乐[00:03.000]\n", "[00:01.000]Hi\n")
        assertEquals("[00:01.000]你好[00:02.000]椒盐音乐[00:03.000]\nHi\n", out)
    }

    /** 无时间戳的纯文本歌词 -> [00:00.000] + 全文用 " / " 连接 */
    @Test
    fun plainTextLyric() {
        assertEquals("[00:00.000]第一行 / 第二行\n", SplWriter.merge("第一行\n第二行\n", null))
    }

    /** 原文空 / 都空 */
    @Test
    fun emptyOriginal() {
        assertEquals("[00:00.000]（本曲暂无歌词）\n", SplWriter.merge(null, null))
        assertEquals("[00:00.000]（本曲暂无歌词）\n", SplWriter.merge("", ""))
        assertEquals("[00:00.000]译1 / 译2\n", SplWriter.merge(null, "[00:01.000]译1\n[00:02.000]译2\n"))
    }

    /** 没有翻译时只输出原文行 */
    @Test
    fun noTranslation() {
        assertEquals("[00:01.000]原文\n", SplWriter.merge("[00:01.000]原文\n", "[00:09.000]对不上\n"))
    }

    /** 行尾是 \n，不出现 \r */
    @Test
    fun lineEndings() {
        val out = SplWriter.merge("[00:01.000]原文\r\n", "[00:01.000]译1\r\n")
        assertEquals("[00:01.000]原文\n译1\n", out)
        assertFalse(out.contains("\r"))
    }

    /** 输出必须能被 SplParser 按规范读回（自洽性） */
    @Test
    fun outputIsValidSpl() {
        val inline = SplParser.parse(SplWriter.merge("[ti:歌名]\n[00:01.000]原文\n[00:02.000]第二句\n", "[00:01.000]译1\n[00:02.000]译2\n"))
        assertEquals(listOf("原文", "第二句"), inline.map { it.text })
        assertEquals(listOf("译1"), inline[0].translation)
        assertEquals(listOf("译2"), inline[1].translation)
        val pair = SplParser.parse(SplWriter.merge("[00:01.000]原文\n", "[00:01.000]译1\n", SplWriter.MODE_PAIR))
        assertEquals(listOf("原文"), pair.map { it.text })
        assertEquals(listOf("译1"), pair[0].translation)
    }

    /** 公开签名里不出现 android 类型 */
    @Test
    fun noAndroidTypesInSignature() {
        for (cls in listOf(SplWriter::class.java, SplParser::class.java, SplLine::class.java)) {
            for (m in cls.methods) {
                val types = m.parameterTypes.toList() + m.returnType
                for (t in types) assertFalse("${cls.simpleName}.${m.name} -> ${t.name}", t.name.startsWith("android."))
            }
        }
    }
}
