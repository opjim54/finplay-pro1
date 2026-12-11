package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// MIDNIGHT ROYAL — DARK MODE PALETTE
// Deep Royal Navy + Electric Royal Blue + Subtle Royal Gold
// ============================================================================
val MidnightBgMain = Color(0xFF0B1220)
val MidnightBgSecondary = Color(0xFF111C2E)
val MidnightBgTertiary = Color(0xFF142037)
val MidnightCardSurface = Color(0xFF17243A)
val MidnightElevatedSurface = Color(0xFF1D2B43)
val MidnightInteractiveSurface = Color(0xFF22334D)

val MidnightPrimaryBlue = Color(0xFF258BFF)
val MidnightPrimaryHover = Color(0xFF1876E8)
val MidnightPrimarySoft = Color(0xFF163A64)
val MidnightOnPrimary = Color(0xFFFFFFFF)

val MidnightGold = Color(0xFFF5C76A)
val MidnightGoldDeep = Color(0xFFD9A74A)
val MidnightGoldSoft = Color(0xFF3D3423)

val MidnightTextPrimary = Color(0xFFF8FAFC)
val MidnightTextSecondary = Color(0xFFB0BDD0)
val MidnightTextMuted = Color(0xFF7F90A8)
val MidnightTextDisabled = Color(0xFF56657B)

val MidnightBorderDefault = Color(0xFF26364D)
val MidnightBorderSubtle = Color(0xFF1E2D43)
val MidnightBorderStrong = Color(0xFF354963)

val MidnightSuccess = Color(0xFF22C58B)
val MidnightSuccessSoft = Color(0xFF11352C)
val MidnightWarning = Color(0xFFF5B942)
val MidnightWarningSoft = Color(0xFF3C2F16)
val MidnightError = Color(0xFFF05D6C)
val MidnightErrorSoft = Color(0xFF3E1C25)
val MidnightInfo = Color(0xFF38A5FF)
val MidnightInfoSoft = Color(0xFF133352)

// ============================================================================
// ROYAL CLOUD — LIGHT MODE PALETTE
// Clean Royal Ice Surface + Refined Royal Blue + Warm Antique Gold
// ============================================================================
val CloudBgMain = Color(0xFFF4F7FC)
val CloudBgSecondary = Color(0xFFFFFFFF)
val CloudBgTertiary = Color(0xFFEDF2F9)
val CloudCardSurface = Color(0xFFFFFFFF)
val CloudElevatedSurface = Color(0xFFFFFFFF)
val CloudInteractiveSurface = Color(0xFFEAF1FC)

val CloudPrimaryBlue = Color(0xFF176FE5)
val CloudPrimaryHover = Color(0xFF105CC4)
val CloudPrimarySoft = Color(0xFFE5F0FF)
val CloudOnPrimary = Color(0xFFFFFFFF)

val CloudGold = Color(0xFFB88932)
val CloudGoldDeep = Color(0xFF966E22)
val CloudGoldSoft = Color(0xFFF8F0DE)

val CloudTextPrimary = Color(0xFF142238)
val CloudTextSecondary = Color(0xFF53647B)
val CloudTextMuted = Color(0xFF8290A3)
val CloudTextDisabled = Color(0xFFAAB5C4)

val CloudBorderDefault = Color(0xFFE1E8F1)
val CloudBorderSubtle = Color(0xFFEDF1F6)
val CloudBorderStrong = Color(0xFFCBD6E4)

val CloudSuccess = Color(0xFF159A70)
val CloudSuccessSoft = Color(0xFFDDF5EC)
val CloudWarning = Color(0xFFC58A22)
val CloudWarningSoft = Color(0xFFFCF2DD)
val CloudError = Color(0xFFD94758)
val CloudErrorSoft = Color(0xFFFCE4E7)
val CloudInfo = Color(0xFF176FE5)
val CloudInfoSoft = Color(0xFFE5F0FF)

// ============================================================================
// BACKWARDS-COMPATIBLE SEMANTIC ALIASES FOR FINANCE / EXISTING SCREENS
// ============================================================================
val EmeraldPrimaryLight = CloudPrimaryBlue
val EmeraldOnPrimaryLight = CloudOnPrimary
val EmeraldPrimaryContainerLight = CloudPrimarySoft
val EmeraldOnPrimaryContainerLight = Color(0xFF0B3573)

val TealSecondaryLight = CloudSuccess
val TealOnSecondaryLight = Color.White
val TealSecondaryContainerLight = CloudSuccessSoft
val TealOnSecondaryContainerLight = Color(0xFF0A4331)

val GoldTertiaryLight = CloudGold
val GoldOnTertiaryLight = Color.White
val GoldTertiaryContainerLight = CloudGoldSoft
val GoldOnTertiaryContainerLight = Color(0xFF4C360B)

val LightBackground = CloudBgMain
val LightSurface = CloudCardSurface
val LightSurfaceVariant = CloudBgTertiary
val LightOnBackground = CloudTextPrimary
val LightOnSurface = CloudTextPrimary
val LightOnSurfaceVariant = CloudTextSecondary
val LightOutline = CloudBorderStrong
val LightOutlineVariant = CloudBorderDefault

val EmeraldPrimaryDark = MidnightPrimaryBlue
val EmeraldOnPrimaryDark = MidnightOnPrimary
val EmeraldPrimaryContainerDark = MidnightPrimarySoft
val EmeraldOnPrimaryContainerDark = Color(0xFFD7E9FF)

val TealSecondaryDark = MidnightSuccess
val TealOnSecondaryDark = Color(0xFF04291D)
val TealSecondaryContainerDark = MidnightSuccessSoft
val TealOnSecondaryContainerDark = Color(0xFFA7F3D0)

val GoldTertiaryDark = MidnightGold
val GoldOnTertiaryDark = Color(0xFF281B05)
val GoldTertiaryContainerDark = MidnightGoldSoft
val GoldOnTertiaryContainerDark = Color(0xFFFDE6B2)

val DarkBackground = MidnightBgMain
val DarkSurface = MidnightCardSurface
val DarkSurfaceVariant = MidnightElevatedSurface
val DarkOnBackground = MidnightTextPrimary
val DarkOnSurface = MidnightTextPrimary
val DarkOnSurfaceVariant = MidnightTextSecondary
val DarkOutline = MidnightBorderStrong
val DarkOutlineVariant = MidnightBorderDefault

val IncomeGreenLight = CloudSuccess
val IncomeGreenDark = MidnightSuccess
val ExpenseRedLight = CloudError
val ExpenseRedDark = MidnightError
val WarningAmberLight = CloudWarning
val WarningAmberDark = MidnightWarning
val TransferBlueLight = CloudInfo
val TransferBlueDark = MidnightInfo
val SavingsVioletLight = Color(0xFF6D5CE7)
val SavingsVioletDark = Color(0xFFA29BFE)
val ChampagneGoldLight = CloudGold
val ChampagneGoldDark = MidnightGold
val CardBorderLight = CloudBorderDefault
val CardBorderDark = MidnightBorderDefault

// Midnight Royal Hero Gradient Tokens
val HeroGradientStart = Color(0xFF0E1B33)
val HeroGradientEnd = Color(0xFF163A64)
val HeroGradientLightStart = Color(0xFF176FE5)
val HeroGradientLightEnd = Color(0xFF104A9C)
