package com.codetea.mediafetch.netease

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯函数单测：不触碰网络与 android.* */
class NePureTest {

    @Test
    fun stripEmRemovesHighlight() {
        assertEquals("晴天", stripEm("<em class=\"keyword\">晴天</em>"))
        assertEquals("晴天 - 周杰伦", stripEm("<em class='keyword'>晴天</em> - 周杰伦"))
        assertEquals("no tag", stripEm(" no tag "))
    }

    @Test
    fun levelChainGoesDownFromRequested() {
        assertEquals(listOf("hires", "lossless", "exhigh", "higher", "standard"), levelChain("hires"))
        assertEquals(listOf("lossless", "exhigh", "higher", "standard"), levelChain("lossless"))
        assertEquals(listOf("exhigh", "higher", "standard"), levelChain("exhigh"))
        assertEquals(listOf("higher", "standard"), levelChain("higher"))
        assertEquals(listOf("standard"), levelChain("standard"))
        assertEquals(listOf("exhigh", "higher", "standard"), levelChain("unknown"))
        assertEquals(listOf("exhigh", "higher", "standard"), levelChain(" EXHIGH "))
    }

    @Test
    fun encodeTypeAndExt() {
        assertEquals("flac", encodeTypeFor("lossless"))
        assertEquals("flac", encodeTypeFor("hires"))
        assertEquals("mp3", encodeTypeFor("exhigh"))
        assertEquals("flac", extFor("flac", "http://x/y.mp3"))
        assertEquals("flac", extFor(null, "http://x/y.flac?auth=1"))
        assertEquals("mp3", extFor("mp3", "http://x/y.mp3"))
        assertEquals("mp3", extFor(null, null))
    }

    @Test
    fun qualityOptionsShape() {
        val opts = NeEngine.qualityOptions()
        assertEquals(5, opts.size)
        assertEquals("exhigh", NeEngine.defaultQuality)
        assertEquals("standard", opts.first().second)
        assertEquals("hires", opts.last().second)
        assertEquals(5, opts.map { it.second }.toSet().size)
    }
}
