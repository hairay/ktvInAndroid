package com.hairay.ktv.data.scanner

import org.junit.Assert.assertEquals
import org.junit.Test

/** FilenameParser 的 JVM 單元測試（規格書 §8.2 檔名解析）。 */
class FilenameParserTest {

    @Test
    fun `歌手與歌名以連字符前後空白分隔`() {
        val parsed = FilenameParser.parse("周杰倫 - 晴天.mp4")
        assertEquals("晴天", parsed.title)
        assertEquals("周杰倫", parsed.artist)
    }

    @Test
    fun `無空白的連字符也要過`() {
        val parsed = FilenameParser.parse("郭靜-下一個天亮.mp4")
        assertEquals("下一個天亮", parsed.title)
        assertEquals("郭靜", parsed.artist)
    }

    @Test
    fun `無分隔符時整個檔名當歌名`() {
        val parsed = FilenameParser.parse("今夜我陪你.mp4")
        assertEquals("今夜我陪你", parsed.title)
        assertEquals(FilenameParser.DEFAULT_ARTIST, parsed.artist)
    }

    @Test
    fun `英文名稱不分大小寫`() {
        val parsed = FilenameParser.parse("SHE-老婆.mkv")
        assertEquals("老婆", parsed.title)
        assertEquals("SHE", parsed.artist)
    }

    @Test
    fun `含多個連字符時取第一個`() {
        val parsed = FilenameParser.parse("周杰倫 - 晴天-現場版.mp4")
        assertEquals("晴天-現場版", parsed.title)
        assertEquals("周杰倫", parsed.artist)
    }

    @Test
    fun `連字符空側時整串當歌名`() {
        val parsed = FilenameParser.parse("晴天 -.mp4")
        assertEquals("晴天 -", parsed.title)
        assertEquals(FilenameParser.DEFAULT_ARTIST, parsed.artist)

        val leading = FilenameParser.parse("- 晴天.mp4")
        assertEquals("- 晴天", leading.title)
        assertEquals(FilenameParser.DEFAULT_ARTIST, leading.artist)
    }

    @Test
    fun `全形連字符也視為分隔符`() {
        val parsed = FilenameParser.parse("周杰倫 － 晴天.mp4")
        assertEquals("晴天", parsed.title)
        assertEquals("周杰倫", parsed.artist)
    }

    @Test
    fun `歌名本身含點時不誤剝副檔名`() {
        val parsed = FilenameParser.parse("愛上你 - 2.0版.webm")
        assertEquals("2.0版", parsed.title)
        assertEquals("愛上你", parsed.artist)
    }

    @Test
    fun `底線分隔且結尾揚聲後綴會剝除`() {
        val parsed = FilenameParser.parse("施文彬&陳亞蘭_今夜我陪你_揚聲.mp4")
        assertEquals("今夜我陪你", parsed.title)
        assertEquals("施文彬&陳亞蘭", parsed.artist)
    }

    @Test
    fun `波浪分隔也可拆分`() {
        val parsed = FilenameParser.parse("江蕙~家後.mp4")
        assertEquals("家後", parsed.title)
        assertEquals("江蕙", parsed.artist)
    }

    @Test
    fun `無連字符時底線為寬容分隔`() {
        val parsed = FilenameParser.parse("黃乙玲_愛你無條件.mp4")
        assertEquals("愛你無條件", parsed.title)
        assertEquals("黃乙玲", parsed.artist)
    }

    @Test
    fun `連字符為主規則時揚聲後綴照樣剝除`() {
        val parsed = FilenameParser.parse("周杰倫 - 晴天_揚聲.mp4")
        assertEquals("晴天", parsed.title)
        assertEquals("周杰倫", parsed.artist)
    }

    @Test
    fun `連字符存在但空側時退回寬容分隔`() {
        // '-' 側為空不成立 → 退回 '_' 拆分
        val parsed = FilenameParser.parse("黃乙玲_愛你無條件 -.mp4")
        assertEquals("愛你無條件 -", parsed.title)
        assertEquals("黃乙玲", parsed.artist)
    }
}
