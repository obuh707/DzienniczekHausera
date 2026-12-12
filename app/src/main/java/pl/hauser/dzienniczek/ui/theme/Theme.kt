package pl.hauser.dzienniczek.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import pl.hauser.dzienniczek.data.HauserState

val Ink = Color(0xFF16202A)
val Muted = Color(0xFF4A5563)
val Ground = Color(0xFFF3F5F8)
val Line = Color(0xFFD5DAE1)
val EmptySlot = Color(0xFFE6E9EE)
val Accent = Color(0xFF1F6FB2)
val AccentSoft = Color(0xFFEAF1F9)
val Positive = Color(0xFF2F5D3A)

/** Kolory stanów różnią się też jasnością, nie tylko odcieniem – tak jak w prototypie. */
val HauserState.color: Color
    get() = when (this) {
        HauserState.SLEEP -> Color(0xFF3F4A5A)
        HauserState.OFF -> Color(0xFFE07A1F)
        HauserState.ON -> Color(0xFF1F6FB2)
        HauserState.ON_NON_TROUBLESOME_DYSK -> Color(0xFF7FB6E6)
        HauserState.ON_TROUBLESOME_DYSK -> Color(0xFF8B3FB8)
    }

private val colors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = Ground,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = Muted,
    outline = Line,
)

// Większe niż domyślne rozmiary tekstu – z myślą o czytaniu w stanie OFF.
private val typography = Typography(
    headlineSmall = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
)

@Composable
fun DiaryTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
