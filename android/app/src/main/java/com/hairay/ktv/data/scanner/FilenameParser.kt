package com.hairay.ktv.data.scanner

/**
 * 檔名解析器（規格書 §8.2、FR-03）。
 * 主規則「歌手 - 歌名」：對第一個出現的 -（容許前後空白，亦容許全形 －）拆分，兩側皆非空才成立；
 * 拆不出時整個檔名（去副檔名）當歌名，歌手用預設值。
 * §8.2 之外的寬容擴充（相容既有歌庫命名慣例，比照網頁版 server.js）：
 *  - 無 `-` 時依序嘗試 `_`、`~` 作為分隔符（同樣取第一個、兩側皆非空才成立）；
 *  - 比對前先剝除結尾 `_揚聲`（不分大小寫）。
 * 與網頁版 server.js 差異：server.js 依位置取第一個分隔符，本實作依類型優先（`-` 恆優先）。
 * 純 JVM 邏輯、無 Android 依賴，可直接單元測試。
 */
object FilenameParser {

    /** 解析不到歌手時的預設值（比照既有網頁版歌庫慣例）。 */
    const val DEFAULT_ARTIST = "群星 / KTV伴唱"

    /** 解析結果。 */
    data class Parsed(val title: String, val artist: String)

    fun parse(fileName: String): Parsed {
        val baseName = stripVideoExtension(fileName)
        val stripped = stripYangShengSuffix(baseName)
        // 主規則：第一個 '-'（半形或全形）；多個 '-' 時右側整段留在歌名
        parseByFirstSeparator(stripped, '-', '－')?.let { return it }
        // 寬容擴充：無 '-'（或 '-' 拆分不成立）時依序嘗試 '_'、'~'
        parseByFirstSeparator(stripped, '_')?.let { return it }
        parseByFirstSeparator(stripped, '~')?.let { return it }
        return Parsed(title = stripped.trim(), artist = DEFAULT_ARTIST)
    }

    /** 取第一個分隔符拆分，兩側皆非空才成立；否則回傳 null 由呼叫端換下一個分隔符或 fallback。 */
    private fun parseByFirstSeparator(text: String, vararg separators: Char): Parsed? {
        val separatorIndex = text.indexOfFirst { it in separators }
        if (separatorIndex <= 0) return null
        val artist = text.substring(0, separatorIndex).trim()
        val title = text.substring(separatorIndex + 1).trim()
        return if (artist.isNotEmpty() && title.isNotEmpty()) Parsed(title = title, artist = artist) else null
    }

    /** 剝除結尾 `_揚聲`（不分大小寫）；剝完為空則不剝。 */
    private fun stripYangShengSuffix(name: String): String =
        if (name.endsWith(YANG_SHENG_SUFFIX, ignoreCase = true) && name.length > YANG_SHENG_SUFFIX.length) {
            name.dropLast(YANG_SHENG_SUFFIX.length)
        } else {
            name
        }

    /** 去掉副檔名：只剝除已知影片格式副檔名，歌名本身含 '.' 時不受影響。 */
    private fun stripVideoExtension(fileName: String): String {
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == fileName.length - 1) return fileName
        val extension = fileName.substring(dotIndex + 1).lowercase()
        return if (extension in VIDEO_EXTENSIONS) fileName.substring(0, dotIndex) else fileName
    }

    private const val YANG_SHENG_SUFFIX = "_揚聲"

    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "mpg", "mpeg", "avi", "webm", "mov", "m4v")
}
