package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = EspressoInk,
    onPrimary = Color.White,
    primaryContainer = IvorySurfaceVariant,
    onPrimaryContainer = EspressoInk,
    secondary = EmeraldPrimary,
    onSecondary = Color.White,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = OnEmeraldContainer,
    tertiary = AgentBlue,
    onTertiary = Color.White,
    tertiaryContainer = StatusInfoContainerLight,
    onTertiaryContainer = AgentBlue,
    background = IvoryBackground,
    onBackground = EspressoInk,
    surface = IvorySurface,
    onSurface = EspressoInk,
    surfaceVariant = IvorySurfaceVariant,
    onSurfaceVariant = WarmMutedInk,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFBF8),
    surfaceContainer = IvorySurfaceMuted,
    surfaceContainerHigh = IvorySurfaceVariant,
    surfaceContainerHighest = Color(0xFFE7E2D8),
    outline = IvoryOutline,
    outlineVariant = IvoryOutlineSubtle,
    error = StatusError,
    onError = Color.White,
    errorContainer = StatusErrorContainerLight,
    onErrorContainer = StatusError
)

private val DarkColorScheme = darkColorScheme(
    primary = ObsidianInk,
    onPrimary = EspressoInk,
    primaryContainer = ObsidianSurfaceVariant,
    onPrimaryContainer = ObsidianInk,
    secondary = EmeraldDark,
    onSecondary = Color(0xFF06261D),
    secondaryContainer = EmeraldDarkContainer,
    onSecondaryContainer = OnEmeraldDarkContainer,
    tertiary = Color(0xFF6EA8FF),
    onTertiary = Color(0xFF0C2346),
    tertiaryContainer = StatusInfoContainerDark,
    onTertiaryContainer = Color(0xFFC6DEFF),
    background = ObsidianBackground,
    onBackground = ObsidianInk,
    surface = ObsidianSurface,
    onSurface = ObsidianInk,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianMutedInk,
    surfaceContainerLowest = Color(0xFF0D0C0A),
    surfaceContainerLow = Color(0xFF171613),
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceVariant,
    surfaceContainerHighest = Color(0xFF312E29),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF282520),
    error = Color(0xFFFF7A72),
    onError = Color(0xFF3D0C0A),
    errorContainer = StatusErrorContainerDark,
    onErrorContainer = Color(0xFFFFCFCB)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

data class AppSemanticColors(
    val isDark: Boolean,
    val diffAddedBg: Color,
    val diffRemovedBg: Color,
    val diffAddedText: Color,
    val diffRemovedText: Color,
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusInfo: Color,
    val statusInfoBg: Color,
    val agentPurpleTint: Color,
    val agentOrangeTint: Color,
    val agentBlueTint: Color,
    val agentGreenTint: Color
)

val LocalSemanticColors = staticCompositionLocalOf {
    AppSemanticColors(
        isDark = false,
        diffAddedBg = DiffAddedBgLight,
        diffRemovedBg = DiffRemovedBgLight,
        diffAddedText = DiffAddedText,
        diffRemovedText = DiffRemovedText,
        statusSuccess = StatusSuccess,
        statusWarning = StatusWarning,
        statusInfo = StatusInfo,
        statusInfoBg = StatusInfoContainerLight,
        agentPurpleTint = AgentPurpleTintLight,
        agentOrangeTint = AgentOrangeTintLight,
        agentBlueTint = AgentBlueTintLight,
        agentGreenTint = AgentGreenTintLight
    )
}

enum class AppLanguage(val code: String, val isRtl: Boolean, val displayName: String) {
    ARABIC("ar", true, "العربية"),
    ENGLISH("en", false, "English")
}

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

@Composable
fun ApkAgentProTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    language: AppLanguage = AppLanguage.ARABIC,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val semanticColors = AppSemanticColors(
        isDark = isDark,
        diffAddedBg = if (isDark) DiffAddedBgDark else DiffAddedBgLight,
        diffRemovedBg = if (isDark) DiffRemovedBgDark else DiffRemovedBgLight,
        diffAddedText = if (isDark) Color(0xFF66E2A5) else DiffAddedText,
        diffRemovedText = if (isDark) Color(0xFFFF8F8A) else DiffRemovedText,
        statusSuccess = if (isDark) EmeraldDark else StatusSuccess,
        statusWarning = if (isDark) Color(0xFFF0AD4E) else StatusWarning,
        statusInfo = if (isDark) Color(0xFF7CB4FF) else StatusInfo,
        statusInfoBg = if (isDark) StatusInfoContainerDark else StatusInfoContainerLight,
        agentPurpleTint = if (isDark) AgentPurpleTintDark else AgentPurpleTintLight,
        agentOrangeTint = if (isDark) AgentOrangeTintDark else AgentOrangeTintLight,
        agentBlueTint = if (isDark) AgentBlueTintDark else AgentBlueTintLight,
        agentGreenTint = if (isDark) AgentGreenTintDark else AgentGreenTintLight
    )

    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalSemanticColors provides semanticColors,
        LocalLayoutDirection provides layoutDirection
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
