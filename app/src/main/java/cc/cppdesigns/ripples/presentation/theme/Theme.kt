package cc.cppdesigns.ripples.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColors = darkColorScheme(
    primary = Indigo60,
    onPrimary = Ink,
    secondary = Indigo80,
    background = Ink,
    surface = InkVariant,
)

private val LightColors = lightColorScheme(
    primary = Indigo40,
    onPrimary = Mist,
    secondary = Indigo60,
    background = Mist,
)

@Composable
fun RipplesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = RipplesTypography,
        content = content,
    )
}
