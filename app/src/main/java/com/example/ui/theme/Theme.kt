package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode {
    LIGHT, DARK, SYSTEM
}

/**
 * Spacing scale (8dp grid system) for Midnight Royal Design System.
 */
object MidnightSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val section = 28.dp
}

/**
 * Standardized border radius tokens for Midnight Royal Design System.
 */
object MidnightRadius {
    val sm = 10.dp
    val md = 14.dp
    val lg = 18.dp
    val xl = 22.dp
    val pill = 999.dp
}

/**
 * Complete Midnight Royal (Dark) & Royal Cloud (Light) semantic color tokens.
 */
@Immutable
data class MidnightRoyalColors(
    val isDark: Boolean,
    val bgMain: Color,
    val bgSecondary: Color,
    val bgTertiary: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val surfaceInteractive: Color,
    val primary: Color,
    val primaryHover: Color,
    val primarySoft: Color,
    val onPrimary: Color,
    val gold: Color,
    val goldDeep: Color,
    val goldSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textDisabled: Color,
    val borderDefault: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val error: Color,
    val errorSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val heroStart: Color,
    val heroEnd: Color
)

private val DarkMidnightRoyalPalette = MidnightRoyalColors(
    isDark = true,
    bgMain = MidnightBgMain,
    bgSecondary = MidnightBgSecondary,
    bgTertiary = MidnightBgTertiary,
    surfaceCard = MidnightCardSurface,
    surfaceElevated = MidnightElevatedSurface,
    surfaceInteractive = MidnightInteractiveSurface,
    primary = MidnightPrimaryBlue,
    primaryHover = MidnightPrimaryHover,
    primarySoft = MidnightPrimarySoft,
    onPrimary = MidnightOnPrimary,
    gold = MidnightGold,
    goldDeep = MidnightGoldDeep,
    goldSoft = MidnightGoldSoft,
    textPrimary = MidnightTextPrimary,
    textSecondary = MidnightTextSecondary,
    textMuted = MidnightTextMuted,
    textDisabled = MidnightTextDisabled,
    borderDefault = MidnightBorderDefault,
    borderSubtle = MidnightBorderSubtle,
    borderStrong = MidnightBorderStrong,
    success = MidnightSuccess,
    successSoft = MidnightSuccessSoft,
    warning = MidnightWarning,
    warningSoft = MidnightWarningSoft,
    error = MidnightError,
    errorSoft = MidnightErrorSoft,
    info = MidnightInfo,
    infoSoft = MidnightInfoSoft,
    heroStart = HeroGradientStart,
    heroEnd = HeroGradientEnd
)

private val LightRoyalCloudPalette = MidnightRoyalColors(
    isDark = false,
    bgMain = CloudBgMain,
    bgSecondary = CloudBgSecondary,
    bgTertiary = CloudBgTertiary,
    surfaceCard = CloudCardSurface,
    surfaceElevated = CloudElevatedSurface,
    surfaceInteractive = CloudInteractiveSurface,
    primary = CloudPrimaryBlue,
    primaryHover = CloudPrimaryHover,
    primarySoft = CloudPrimarySoft,
    onPrimary = CloudOnPrimary,
    gold = CloudGold,
    goldDeep = CloudGoldDeep,
    goldSoft = CloudGoldSoft,
    textPrimary = CloudTextPrimary,
    textSecondary = CloudTextSecondary,
    textMuted = CloudTextMuted,
    textDisabled = CloudTextDisabled,
    borderDefault = CloudBorderDefault,
    borderSubtle = CloudBorderSubtle,
    borderStrong = CloudBorderStrong,
    success = CloudSuccess,
    successSoft = CloudSuccessSoft,
    warning = CloudWarning,
    warningSoft = CloudWarningSoft,
    error = CloudError,
    errorSoft = CloudErrorSoft,
    info = CloudInfo,
    infoSoft = CloudInfoSoft,
    heroStart = HeroGradientLightStart,
    heroEnd = HeroGradientLightEnd
)

val LocalMidnightRoyalColors = staticCompositionLocalOf { DarkMidnightRoyalPalette }

@Immutable
data class FinanceExtendedColors(
    val income: Color,
    val onIncome: Color,
    val incomeContainer: Color,
    val expense: Color,
    val onExpense: Color,
    val expenseContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val transfer: Color,
    val transferContainer: Color,
    val savings: Color,
    val savingsContainer: Color,
    val cardBorder: Color,
    val isDark: Boolean,
    val champagneGold: Color = CloudGold,
    val elevatedSurface: Color = CloudBgTertiary
)

val LocalFinanceColors = staticCompositionLocalOf {
    FinanceExtendedColors(
        income = CloudSuccess,
        onIncome = Color.White,
        incomeContainer = CloudSuccessSoft,
        expense = CloudError,
        onExpense = Color.White,
        expenseContainer = CloudErrorSoft,
        warning = CloudWarning,
        warningContainer = CloudWarningSoft,
        transfer = CloudInfo,
        transferContainer = CloudInfoSoft,
        savings = SavingsVioletLight,
        savingsContainer = Color(0xFFEDE9FE),
        cardBorder = CloudBorderDefault,
        isDark = false,
        champagneGold = CloudGold,
        elevatedSurface = CloudBgTertiary
    )
}

private val LightColorScheme = lightColorScheme(
    primary = CloudPrimaryBlue,
    onPrimary = CloudOnPrimary,
    primaryContainer = CloudPrimarySoft,
    onPrimaryContainer = Color(0xFF0B3573),
    secondary = CloudSuccess,
    onSecondary = Color.White,
    secondaryContainer = CloudSuccessSoft,
    onSecondaryContainer = Color(0xFF0A4331),
    tertiary = CloudGold,
    onTertiary = Color.White,
    tertiaryContainer = CloudGoldSoft,
    onTertiaryContainer = Color(0xFF4C360B),
    background = CloudBgMain,
    onBackground = CloudTextPrimary,
    surface = CloudCardSurface,
    onSurface = CloudTextPrimary,
    surfaceVariant = CloudBgTertiary,
    onSurfaceVariant = CloudTextSecondary,
    outline = CloudBorderStrong,
    outlineVariant = CloudBorderDefault,
    error = CloudError,
    onError = Color.White,
    errorContainer = CloudErrorSoft,
    onErrorContainer = Color(0xFF7A1725)
)

private val DarkColorScheme = darkColorScheme(
    primary = MidnightPrimaryBlue,
    onPrimary = MidnightOnPrimary,
    primaryContainer = MidnightPrimarySoft,
    onPrimaryContainer = Color(0xFFD7E9FF),
    secondary = MidnightSuccess,
    onSecondary = Color(0xFF04291D),
    secondaryContainer = MidnightSuccessSoft,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = MidnightGold,
    onTertiary = Color(0xFF281B05),
    tertiaryContainer = MidnightGoldSoft,
    onTertiaryContainer = Color(0xFFFDE6B2),
    background = MidnightBgMain,
    onBackground = MidnightTextPrimary,
    surface = MidnightCardSurface,
    onSurface = MidnightTextPrimary,
    surfaceVariant = MidnightElevatedSurface,
    onSurfaceVariant = MidnightTextSecondary,
    outline = MidnightBorderStrong,
    outlineVariant = MidnightBorderDefault,
    error = MidnightError,
    onError = Color(0xFF3E0A13),
    errorContainer = MidnightErrorSoft,
    onErrorContainer = Color(0xFFFFD9DF)
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
private fun animateSchemeColor(target: Color): Color {
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 220),
        label = "theme_color"
    )
    return animated
}

@Composable
fun SmartFinanceTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val targetScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val animatedColorScheme: ColorScheme = targetScheme.copy(
        background = animateSchemeColor(targetScheme.background),
        surface = animateSchemeColor(targetScheme.surface),
        surfaceVariant = animateSchemeColor(targetScheme.surfaceVariant),
        primary = animateSchemeColor(targetScheme.primary),
        onBackground = animateSchemeColor(targetScheme.onBackground),
        onSurface = animateSchemeColor(targetScheme.onSurface)
    )

    val targetRoyal = if (darkTheme) DarkMidnightRoyalPalette else LightRoyalCloudPalette
    val animatedRoyal = targetRoyal.copy(
        bgMain = animateSchemeColor(targetRoyal.bgMain),
        bgSecondary = animateSchemeColor(targetRoyal.bgSecondary),
        surfaceCard = animateSchemeColor(targetRoyal.surfaceCard),
        surfaceElevated = animateSchemeColor(targetRoyal.surfaceElevated),
        primary = animateSchemeColor(targetRoyal.primary),
        gold = animateSchemeColor(targetRoyal.gold),
        textPrimary = animateSchemeColor(targetRoyal.textPrimary),
        textSecondary = animateSchemeColor(targetRoyal.textSecondary),
        borderDefault = animateSchemeColor(targetRoyal.borderDefault)
    )

    val extendedColors = if (darkTheme) {
        FinanceExtendedColors(
            income = MidnightSuccess,
            onIncome = Color(0xFF04291D),
            incomeContainer = MidnightSuccessSoft,
            expense = MidnightError,
            onExpense = Color(0xFF3E0A13),
            expenseContainer = MidnightErrorSoft,
            warning = MidnightWarning,
            warningContainer = MidnightWarningSoft,
            transfer = MidnightInfo,
            transferContainer = MidnightInfoSoft,
            savings = SavingsVioletDark,
            savingsContainer = Color(0xFF2B2252),
            cardBorder = animatedRoyal.borderDefault,
            isDark = true,
            champagneGold = animatedRoyal.gold,
            elevatedSurface = animatedRoyal.surfaceElevated
        )
    } else {
        FinanceExtendedColors(
            income = CloudSuccess,
            onIncome = Color.White,
            incomeContainer = CloudSuccessSoft,
            expense = CloudError,
            onExpense = Color.White,
            expenseContainer = CloudErrorSoft,
            warning = CloudWarning,
            warningContainer = CloudWarningSoft,
            transfer = CloudInfo,
            transferContainer = CloudInfoSoft,
            savings = SavingsVioletLight,
            savingsContainer = Color(0xFFEDE9FE),
            cardBorder = animatedRoyal.borderDefault,
            isDark = false,
            champagneGold = animatedRoyal.gold,
            elevatedSurface = animatedRoyal.bgTertiary
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalMidnightRoyalColors provides animatedRoyal,
        LocalFinanceColors provides extendedColors
    ) {
        MaterialTheme(
            colorScheme = animatedColorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
