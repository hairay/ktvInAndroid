package com.hairay.ktv.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Material3 暗色主題（規格書 §5：KTV 環境光線昏暗，暗色為主；家用單機不跟隨系統亮色，
 * 保留 isSystemInDarkTheme 參數供未來需要）。字級全面放大、按鈕偏大（§5 可用性：大按鈕、
 * 遠距離可讀）。文案以繁中字面值直接寫在程式碼（家用單語，不做資源抽換）。
 */
private val KtvDarkColors = darkColorScheme(
    primary = Color(0xFFF5B041), // KTV 金
    onPrimary = Color(0xFF1C1300),
    primaryContainer = Color(0xFF5C4300),
    onPrimaryContainer = Color(0xFFFFDFA8),
    secondary = Color(0xFF4FC3F7),
    onSecondary = Color(0xFF00222F),
    secondaryContainer = Color(0xFF00495D),
    onSecondaryContainer = Color(0xFFB8ECFF),
    background = Color(0xFF121212),
    onBackground = Color(0xFFEDE1CF),
    surface = Color(0xFF1E1A14),
    onSurface = Color(0xFFEDE1CF),
    surfaceVariant = Color(0xFF332B1E),
    onSurfaceVariant = Color(0xFFD0C5B2),
    error = Color(0xFFCF6679),
    onError = Color(0xFF2C0B0F),
    errorContainer = Color(0xFF5C1A24),
    onErrorContainer = Color(0xFFF9B9C2),
    outline = Color(0xFF8A7F6D),
)

/** 字級放大（相對 M3 預設約 +2sp～+6sp）：電視側看、觸控點歌皆以可讀性優先。 */
private val KtvTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 18.sp),
    bodyMedium = TextStyle(fontSize = 16.sp),
    bodySmall = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
)

/** App 主題：一律暗色。 */
@Composable
fun KtvTheme(content: @Composable () -> Unit) {
    // isSystemInDarkTheme 僅為未來擴充保留；目前家用單機固定暗色（規格書 §5）
    isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = KtvDarkColors,
        typography = KtvTypography,
        content = content,
    )
}
