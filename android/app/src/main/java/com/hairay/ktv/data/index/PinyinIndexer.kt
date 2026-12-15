package com.hairay.ktv.data.index

import com.hairay.ktv.data.db.SongDao
import java.text.Normalizer

/**
 * 拼音與注音首碼產生器（規格書 §8.2、FR-03）。
 * 以建構子注入的音譯函式（Android 上傳 android.icu 的 Han-Latin；JVM 測試傳 stub）取得漢語拼音，
 * 去聲調後切音節：每字首字母組成拼音首碼（例：西界→XJ），再以「聲母對照表」轉出注音首碼（例：ㄒㄐ）。
 * 非中文字元原字保留（英文取大寫首字母）；數字、標點與空白不產生首碼。
 * 限制：僅支援 BMP 上的中日韓統一表意文字（擴充 B 之後的增補平面字元不產生首碼）。
 */
class PinyinIndexer(
    private val transliterate: (String) -> String,
) {

    /** 拼音與注音首碼的組合結果。 */
    data class Initials(val pinyin: String, val zhuyin: String)

    /** 產生一段文字的拼音與注音首碼。 */
    fun index(text: String): Initials {
        val pinyin = StringBuilder()
        val zhuyin = StringBuilder()
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            when {
                isHan(ch) -> {
                    // 連續漢字一次音譯（保留詞組上下文），再逐音節取首碼
                    var runEnd = index
                    while (runEnd < text.length && isHan(text[runEnd])) runEnd += 1
                    val run = text.substring(index, runEnd)
                    pinyinSyllables(transliterate(run)).forEach { syllable ->
                        pinyin.append(syllable.first().uppercaseChar())
                        zhuyin.append(zhuyinFirstSymbol(syllable))
                    }
                    index = runEnd
                }

                ch.isLetter() && ch.code < 0x80 -> {
                    // 英文單字原字保留：首字母取大寫即為拼音與注音首碼，其餘字母略過
                    pinyin.append(ch.uppercaseChar())
                    zhuyin.append(ch.uppercaseChar())
                    var wordEnd = index + 1
                    while (wordEnd < text.length && text[wordEnd].isLetter() && text[wordEnd].code < 0x80) {
                        wordEnd += 1
                    }
                    index = wordEnd
                }

                else -> index += 1 // 數字、標點、空白與其他非中文字：不產生首碼
            }
        }
        return Initials(pinyin = pinyin.toString(), zhuyin = zhuyin.toString())
    }

    /** 拼音首字母（FR-04 搜尋用欄位內容）。 */
    fun pinyinInitials(text: String): String = index(text).pinyin

    /** 注音首碼（FR-04 搜尋用欄位內容）。 */
    fun zhuyinInitials(text: String): String = index(text).zhuyin

    /** 音譯結果 → 去除聲調符 → 切出 a-z 拼音音節（保留空白供切音節）。 */
    internal fun pinyinSyllables(transliterated: String): List<String> {
        val decomposed = Normalizer.normalize(transliterated, Normalizer.Form.NFD)
        // 只移除結合變音符（聲調，Unicode 類別 Mn）；空白需保留，作為音節分隔
        val withoutTones = decomposed
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            .lowercase()
        return withoutTones.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
    }

    /** 拼音音節 → 注音第一符號（取聲母；零聲母依韻母取首符號）。internal 供 JVM 測試直接驗證對照表。 */
    internal fun zhuyinFirstSymbol(syllable: String): String {
        val s = syllable.lowercase()
        if (s.isEmpty()) return ""
        // 零聲母但以 y/w 起頭的特殊音節（含其延伸韻母：yue/yun/wai/wen 等）
        when {
            s.startsWith("yu") -> return ZHUYIN_YU
            s.startsWith("yi") -> return ZHUYIN_YI
            s.startsWith("wu") -> return ZHUYIN_WU
        }
        if (s.length >= 2) {
            RETROFLEX_INITIALS[s.substring(0, 2)]?.let { return it }
        }
        SINGLE_INITIALS[s.substring(0, 1)]?.let { return it }
        when {
            s.startsWith("y") -> return ZHUYIN_YI
            s.startsWith("w") -> return ZHUYIN_WU
        }
        zeroInitialFinalSymbol(s)?.let { return it }
        // 無對應（非拼音音節）：原字保留取大寫
        return s.first().uppercase()
    }

    /** 零聲母韻母取首符號：候選中取最長前綴（ang 先於 an 先於 a）。 */
    private fun zeroInitialFinalSymbol(syllable: String): String? = ZERO_INITIAL_FINALS
        .filter { syllable.startsWith(it.first) }
        .maxByOrNull { it.first.length }
        ?.second

    /** 是否為中日韓統一表意文字（BMP 範圍）。 */
    private fun isHan(ch: Char): Boolean {
        val block = Character.UnicodeBlock.of(ch) ?: return false
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
    }

    private companion object {
        private val RETROFLEX_INITIALS = mapOf("zh" to "ㄓ", "ch" to "ㄔ", "sh" to "ㄕ")

        private val SINGLE_INITIALS = mapOf(
            "b" to "ㄅ", "p" to "ㄆ", "m" to "ㄇ", "f" to "ㄈ",
            "d" to "ㄉ", "t" to "ㄊ", "n" to "ㄋ", "l" to "ㄌ",
            "g" to "ㄍ", "k" to "ㄎ", "h" to "ㄏ",
            "j" to "ㄐ", "q" to "ㄑ", "x" to "ㄒ",
            "r" to "ㄖ", "z" to "ㄗ", "c" to "ㄘ", "s" to "ㄙ",
        )

        // 依長度由長到短排列，zeroInitialFinalSymbol 另取最長匹配，此處順序僅為可讀性
        private val ZERO_INITIAL_FINALS = listOf(
            "ang" to "ㄤ", "eng" to "ㄥ",
            "ai" to "ㄞ", "an" to "ㄢ", "ao" to "ㄠ",
            "ei" to "ㄟ", "en" to "ㄣ", "er" to "ㄦ", "ou" to "ㄡ",
            "a" to "ㄚ", "e" to "ㄜ", "o" to "ㄛ",
        )

        private const val ZHUYIN_YI = "ㄧ"
        private const val ZHUYIN_WU = "ㄨ"
        private const val ZHUYIN_YU = "ㄩ"
    }
}

/**
 * FR-12 手動修正入口：把使用者修正的首碼寫回資料庫並標記人工維護旗標，重新掃描時不覆蓋
 * （規格書 §8.2；修正 UI 於階段 B 提供）。
 * 支援單獨修正一邊：未修正的那邊傳 null 即完全不動其值與旗標。
 */
suspend fun SongDao.correct(
    songId: Long,
    newPinyinInitials: String?,
    newZhuyinInitials: String?,
) {
    require(newPinyinInitials != null || newZhuyinInitials != null) { "至少要修正拼音或注音其中之一" }
    if (newPinyinInitials != null && newZhuyinInitials != null) {
        // 兩者皆修正：走 @Transaction 的 correctBoth，雙 UPDATE 原子化
        correctBoth(songId, newPinyinInitials, newZhuyinInitials)
        return
    }
    if (newPinyinInitials != null) correctPinyin(songId, newPinyinInitials)
    if (newZhuyinInitials != null) correctZhuyin(songId, newZhuyinInitials)
}
