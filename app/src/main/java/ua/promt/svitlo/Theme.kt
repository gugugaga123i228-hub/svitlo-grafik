package ua.promt.svitlo

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Pal {
    val On = Color(0xFF22C38E)
    val Off = Color(0xFFF0545C)
    val Maybe = Color(0xFFFFB020)
    val accents = listOf(
        "Лаванда" to Color(0xFF8189F7),
        "Бурштин" to Color(0xFFFFB300),
        "Блакить" to Color(0xFF4A9DFF),
        "Смарагд" to Color(0xFF2ECC71),
        "Фіалка" to Color(0xFFA77BFF),
        "Рубін" to Color(0xFFFF5370),
        "Бірюза" to Color(0xFF26C6DA),
    )

    fun slot(s: Slot) = when (s) {
        Slot.ON -> On
        Slot.OFF -> Off
        Slot.MAYBE -> Maybe
    }
}

@Composable
fun SvitloTheme(s: Settings, content: @Composable () -> Unit) {
    val dark = when (s.theme) {
        1 -> false
        2, 3 -> true
        else -> isSystemInDarkTheme()
    }
    val accent = Pal.accents.getOrElse(s.accent) { Pal.accents[0] }.second
    val onAccent = if (accent.luminance() > 0.5f) Color(0xFF1A1300) else Color.White
    val scheme = if (dark) {
        val black = s.theme == 3
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent.copy(alpha = 0.22f).compositeOver(Color(0xFF1B1E24)),
            onPrimaryContainer = Color.White,
            secondaryContainer = Color(0xFF2A2F38),
            background = if (black) Color.Black else Color(0xFF121214),
            surface = if (black) Color.Black else Color(0xFF121214),
            surfaceContainer = if (black) Color(0xFF0F0F11) else Color(0xFF1E1E21),
            surfaceContainerHigh = if (black) Color(0xFF17171A) else Color(0xFF27272B),
            surfaceContainerHighest = if (black) Color(0xFF26262C) else Color(0xFF363A47),
            surfaceContainerLow = if (black) Color(0xFF09090A) else Color(0xFF171A1F),
        )
    } else {
        lightColorScheme(
            primary = accent.darken(),
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.18f).compositeOver(Color.White),
            onPrimaryContainer = Color(0xFF1A1A1A),
            background = Color(0xFFF6F7F9),
            surface = Color(0xFFF6F7F9),
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color.White,
            surfaceContainerLow = Color(0xFFFAFBFC),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
private fun Color.darken(): Color = Color(red * 0.72f, green * 0.72f, blue * 0.72f, alpha)
private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}
