package com.hairay.ktv.data.index

import org.junit.Assert.assertEquals
import org.junit.Test

/** PinyinIndexer 的 JVM 單元測試：注入 stub 音譯函式，驗證首碼抽取與注音對照（規格書 §8.2）。 */
class PinyinIndexerTest {

    /** 模擬 android.icu 的 Han-Latin：中文查表、非中文字原樣保留。 */
    private val stubTransliterate: (String) -> String = { text ->
        when (text) {
            "西界" -> "xī jiè"
            "郭靜" -> "guō jìng"
            "愛人" -> "ài rén"
            "五月天" -> "wǔ yuè tiān"
            else -> text
        }
    }

    private val indexer = PinyinIndexer(stubTransliterate)

    @Test
    fun `西界為XJ與ㄒㄐ`() {
        assertEquals("XJ", indexer.pinyinInitials("西界"))
        assertEquals("ㄒㄐ", indexer.zhuyinInitials("西界"))
    }

    @Test
    fun `郭靜為GJ與ㄍㄐ`() {
        assertEquals("GJ", indexer.pinyinInitials("郭靜"))
        assertEquals("ㄍㄐ", indexer.zhuyinInitials("郭靜"))
    }

    @Test
    fun `愛人為AR與ㄞㄖ`() {
        // 零聲母韻母 ai → ㄞ；聲母 r → ㄖ
        assertEquals("AR", indexer.pinyinInitials("愛人"))
        assertEquals("ㄞㄖ", indexer.zhuyinInitials("愛人"))
    }

    @Test
    fun `五月天為WYT與ㄨㄩㄊ`() {
        // wu → ㄨ、yue（yu 起頭）→ ㄩ、聲母 t → ㄊ
        assertEquals("WYT", indexer.pinyinInitials("五月天"))
        assertEquals("ㄨㄩㄊ", indexer.zhuyinInitials("五月天"))
    }

    @Test
    fun `英文原字保留取大寫`() {
        val initials = indexer.index("Top of the World")
        assertEquals("TOTW", initials.pinyin)
        assertEquals("TOTW", initials.zhuyin)
    }

    @Test
    fun `中英混合各自處理`() {
        val initials = indexer.index("五月天SHE")
        assertEquals("WYTS", initials.pinyin)
        assertEquals("ㄨㄩㄊS", initials.zhuyin)
    }

    @Test
    fun `聲母與零聲母對照表`() {
        // 捲舌音、一般聲母、零聲母韻母、y/w 起頭特殊音節
        val syllables = listOf("zhu", "chi", "shi", "ren", "zi", "ci", "si")
        assertEquals(
            "ㄓㄔㄕㄖㄗㄘㄙ",
            syllables.joinToString("") { indexer.zhuyinFirstSymbol(it) },
        )
        assertEquals("ㄞ", indexer.zhuyinFirstSymbol("ai"))
        assertEquals("ㄦ", indexer.zhuyinFirstSymbol("er"))
        assertEquals("ㄧ", indexer.zhuyinFirstSymbol("ying"))
        assertEquals("ㄩ", indexer.zhuyinFirstSymbol("yue"))
        assertEquals("ㄨ", indexer.zhuyinFirstSymbol("wen"))
        assertEquals("ㄤ", indexer.zhuyinFirstSymbol("ang"))
    }

    @Test
    fun `聲調符不影響切音節`() {
        // 第三聲的 ǎ 之類由 Normalizer 分解後移除；stub 直接給去聲調前的字串驗證分解流程
        assertEquals(listOf("xi", "jie"), indexer.pinyinSyllables("xī jiè"))
        assertEquals(listOf("wu", "yue", "tian"), indexer.pinyinSyllables("wǔ yuè tiān"))
    }
}
