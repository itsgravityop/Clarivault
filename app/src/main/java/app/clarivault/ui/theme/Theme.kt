package app.clarivault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.clarivault.data.CalmTheme

private val WarmPaperScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF5C725A),
    onPrimary = Color(0xFFFAF8F4),
    primaryContainer = Color(0xFFE1E8DF),
    onPrimaryContainer = Color(0xFF2B3A2A),
    secondary = Color(0xFF6F695F),
    secondaryContainer = Color(0xFFE1E8DF),
    onSecondaryContainer = Color(0xFF2B3A2A),
    background = Color(0xFFF6F3ED),
    onBackground = Color(0xFF26231F),
    surface = Color(0xFFFDFBF7),
    onSurface = Color(0xFF26231F),
    surfaceVariant = Color(0xFFEFEAE0),
    onSurfaceVariant = Color(0xFF6F695F),
    outline = Color(0xFFE5DED2),
    outlineVariant = Color(0xFFE9E2D7),
    error = Color(0xFFB34B42)
)

private val SoftSageScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF3F624D),
    onPrimary = Color(0xFFF7FAF6),
    primaryContainer = Color(0xFFD7E3D7),
    onPrimaryContainer = Color(0xFF1E3226),
    secondary = Color(0xFF58695D),
    secondaryContainer = Color(0xFFD7E3D7),
    onSecondaryContainer = Color(0xFF1E3226),
    background = Color(0xFFEFF3EE),
    onBackground = Color(0xFF1F2A22),
    surface = Color(0xFFF9FBF8),
    onSurface = Color(0xFF1F2A22),
    surfaceVariant = Color(0xFFE3EAE1),
    onSurfaceVariant = Color(0xFF58695D),
    outline = Color(0xFFD5E0D3),
    outlineVariant = Color(0xFFDCE5DA),
    error = Color(0xFFAC4A42)
)

private val NightInkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF95B492),
    onPrimary = Color(0xFF141914),
    primaryContainer = Color(0xFF2B3A2B),
    onPrimaryContainer = Color(0xFFD2E5D0),
    secondary = Color(0xFF9A9891),
    secondaryContainer = Color(0xFF2B3A2B),
    onSecondaryContainer = Color(0xFFD2E5D0),
    background = Color(0xFF17191A),
    onBackground = Color(0xFFECE9E2),
    surface = Color(0xFF1F2224),
    onSurface = Color(0xFFECE9E2),
    surfaceVariant = Color(0xFF262A2D),
    onSurfaceVariant = Color(0xFF9A9891),
    outline = Color(0xFF2F3336),
    outlineVariant = Color(0xFF292D30),
    error = Color(0xFFDE7A72)
)

private val ClarivaultTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun ClarivaultTheme(
    calmTheme: CalmTheme,
    content: @Composable () -> Unit
) {
    val scheme = when (calmTheme) {
        CalmTheme.WARM_PAPER -> WarmPaperScheme
        CalmTheme.SOFT_SAGE -> SoftSageScheme
        CalmTheme.NIGHT_INK -> NightInkScheme
        CalmTheme.SYSTEM -> if (isSystemInDarkTheme()) NightInkScheme else WarmPaperScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = ClarivaultTypography,
        content = content
    )
}
