package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalMidnightRoyalColors
import com.example.ui.theme.MidnightRadius
import com.example.ui.theme.MidnightSpacing
import com.example.ui.theme.TabularNumberStyle
import com.example.ui.theme.ThemeMode

/**
 * Reusable Midnight Royal Premium Button variants:
 * Primary (Electric Royal Blue), GoldPremium (Royal Gold), Secondary (Soft Surface),
 * Outline, Ghost, Danger. All enforce >= 48dp accessible touch target and press spring feedback.
 */
enum class RoyalButtonVariant {
    PRIMARY,
    GOLD_PREMIUM,
    SECONDARY,
    OUTLINE,
    GHOST,
    DANGER
}

@Composable
fun RoyalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: RoyalButtonVariant = RoyalButtonVariant.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    testTag: String? = null
) {
    val royal = LocalMidnightRoyalColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !loading) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "royal_btn_scale"
    )
    val shape = RoundedCornerShape(MidnightRadius.md)
    val baseMod = modifier
        .heightIn(min = 48.dp)
        .scale(scale)
        .let { if (testTag != null) it.testTag(testTag) else it }

    when (variant) {
        RoyalButtonVariant.OUTLINE -> {
            OutlinedButton(
                onClick = onClick,
                enabled = enabled && !loading,
                interactionSource = interactionSource,
                shape = shape,
                border = BorderStroke(1.dp, if (enabled) royal.borderStrong else royal.borderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = baseMod
            ) {
                RoyalButtonContent(text, icon, loading, royal.textPrimary)
            }
        }
        RoyalButtonVariant.GHOST -> {
            TextButton(
                onClick = onClick,
                enabled = enabled && !loading,
                interactionSource = interactionSource,
                shape = shape,
                colors = ButtonDefaults.textButtonColors(contentColor = royal.primary),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = baseMod
            ) {
                RoyalButtonContent(text, icon, loading, royal.primary)
            }
        }
        else -> {
            val containerColor = when (variant) {
                RoyalButtonVariant.PRIMARY -> royal.primary
                RoyalButtonVariant.GOLD_PREMIUM -> royal.gold
                RoyalButtonVariant.SECONDARY -> royal.surfaceInteractive
                RoyalButtonVariant.DANGER -> royal.error
                RoyalButtonVariant.OUTLINE, RoyalButtonVariant.GHOST -> royal.primary
            }
            val contentColor = when (variant) {
                RoyalButtonVariant.PRIMARY -> royal.onPrimary
                RoyalButtonVariant.GOLD_PREMIUM -> if (royal.isDark) Color(0xFF141005) else Color.White
                RoyalButtonVariant.SECONDARY -> royal.textPrimary
                RoyalButtonVariant.DANGER -> Color.White
                RoyalButtonVariant.OUTLINE, RoyalButtonVariant.GHOST -> royal.onPrimary
            }
            Button(
                onClick = onClick,
                enabled = enabled && !loading,
                interactionSource = interactionSource,
                shape = shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                    disabledContainerColor = royal.surfaceInteractive.copy(alpha = 0.5f),
                    disabledContentColor = royal.textDisabled
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = baseMod
            ) {
                RoyalButtonContent(text, icon, loading, contentColor)
            }
        }
    }
}

@Composable
private fun RoyalButtonContent(
    text: String,
    icon: ImageVector?,
    loading: Boolean,
    tint: Color
) {
    if (loading) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = tint
        )
        Spacer(Modifier.width(8.dp))
    } else if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * Standard & Elevated Midnight Royal Card with subtle hairline border and clean surface contrast.
 */
@Composable
fun RoyalCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    accentGold: Boolean = false,
    cornerRadius: Dp = MidnightRadius.lg,
    contentPadding: PaddingValues = PaddingValues(MidnightSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val bgColor = if (elevated) royal.surfaceElevated else royal.surfaceCard
    val borderColor = when {
        accentGold -> royal.gold.copy(alpha = if (royal.isDark) 0.55f else 0.45f)
        elevated -> royal.borderStrong
        else -> royal.borderDefault
    }
    val clickMod = if (onClick != null) {
        Modifier.clip(shape).clickable(onClick = onClick)
    } else {
        Modifier
    }
    Surface(
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (royal.isDark) 0.dp else if (elevated) 4.dp else 1.5.dp,
        modifier = modifier.then(clickMod)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Compact Stat KPI Card using Tabular Monospace Numerals.
 */
@Composable
fun RoyalStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentColor: Color = LocalMidnightRoyalColors.current.primary,
    icon: ImageVector? = null
) {
    val royal = LocalMidnightRoyalColors.current
    Surface(
        shape = RoundedCornerShape(MidnightRadius.md),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.borderDefault),
        shadowElevation = if (royal.isDark) 0.dp else 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = royal.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = TabularNumberStyle.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = royal.textPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Semantic Pill Badge (Live, Online, Rank, Gold VIP, Warning, etc.)
 */
@Composable
fun RoyalStatusPill(
    text: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    showPulseDot: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(MidnightRadius.pill),
        color = containerColor,
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showPulseDot) {
                LivePulseDot(color = color, sizeDp = 6.dp)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
}

/**
 * Midnight Royal Search Bar with clear button and subtle border.
 */
@Composable
fun RoyalSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String = "royal_search_bar"
) {
    val royal = LocalMidnightRoyalColors.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = royal.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                Icons.Default.Search,
                contentDescription = placeholder,
                tint = royal.textMuted,
                modifier = Modifier.size(20.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = royal.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(MidnightRadius.md),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = royal.surfaceCard,
            unfocusedContainerColor = royal.surfaceCard,
            focusedBorderColor = royal.primary,
            unfocusedBorderColor = royal.borderDefault,
            focusedTextColor = royal.textPrimary,
            unfocusedTextColor = royal.textPrimary,
            cursorColor = royal.primary
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

/**
 * Accessible Visual Dark / Light / System Theme Segmented Selector.
 * Works identically in Settings, Profile, and quick theme panels.
 */
@Composable
fun RoyalThemeModeSelector(
    currentMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit,
    isBn: Boolean = false,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    val options = listOf(
        Triple(ThemeMode.DARK, if (isBn) "ডার্ক" else "Dark", Icons.Default.DarkMode),
        Triple(ThemeMode.LIGHT, if (isBn) "লাইট" else "Light", Icons.Default.LightMode),
        Triple(ThemeMode.SYSTEM, if (isBn) "সিস্টেম" else "System", Icons.Default.BrightnessAuto)
    )

    Surface(
        shape = RoundedCornerShape(MidnightRadius.md),
        color = royal.bgTertiary,
        border = BorderStroke(1.dp, royal.borderDefault),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (mode, label, icon) ->
                val selected = currentMode == mode
                Surface(
                    shape = RoundedCornerShape(MidnightRadius.sm),
                    color = if (selected) royal.primary else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, royal.primary) else null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(MidnightRadius.sm))
                        .clickable { onSelectMode(mode) }
                        .testTag("theme_selector_${mode.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = if (selected) royal.onPrimary else royal.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) royal.onPrimary else royal.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact 1-tap Theme Mode Cycle Pill for headers (Profile / Arena / Dashboard).
 */
@Composable
fun RoyalThemeQuickToggleButton(
    currentMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    val nextMode = when (currentMode) {
        ThemeMode.DARK -> ThemeMode.LIGHT
        ThemeMode.LIGHT -> ThemeMode.SYSTEM
        ThemeMode.SYSTEM -> ThemeMode.DARK
    }
    val icon = when (currentMode) {
        ThemeMode.DARK -> Icons.Default.DarkMode
        ThemeMode.LIGHT -> Icons.Default.LightMode
        ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
    }
    IconButton(
        onClick = { onSelectMode(nextMode) },
        modifier = modifier.testTag("quick_theme_toggle_btn")
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(royal.surfaceInteractive)
                .border(1.dp, royal.borderDefault, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "Switch Theme",
                tint = royal.gold,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Shimmer Skeleton Loader matching Midnight Royal Dark & Royal Cloud Light surfaces.
 */
@Composable
fun RoyalSkeletonBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MidnightRadius.md
) {
    val royal = LocalMidnightRoyalColors.current
    val transition = rememberInfiniteTransition(label = "royal_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer_alpha"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(royal.surfaceInteractive.copy(alpha = alpha))
    )
}

/**
 * Clean Progress Bar with Royal Blue or Royal Gold fill.
 */
@Composable
fun RoyalProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    useGold: Boolean = false
) {
    val royal = LocalMidnightRoyalColors.current
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        color = if (useGold) royal.gold else royal.primary,
        trackColor = royal.surfaceInteractive,
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(MidnightRadius.pill))
    )
}

/**
 * Standardized Error / Empty State Banner with retry CTA.
 */
@Composable
fun RoyalEmptyOrErrorState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val royal = LocalMidnightRoyalColors.current
    RoyalCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isError) royal.errorSoft else royal.primarySoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = if (isError) royal.error else royal.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = royal.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = royal.textSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                RoyalButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = if (isError) RoyalButtonVariant.DANGER else RoyalButtonVariant.PRIMARY
                )
            }
        }
    }
}

/**
 * Reusable Player Avatar Frame with Royal Gold or Primary Blue ring.
 */
@Composable
fun RoyalAvatarBadge(
    glyph: String,
    size: Dp = 44.dp,
    isPremium: Boolean = false,
    isOnline: Boolean = false,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    val ringBrush = if (isPremium) {
        Brush.linearGradient(listOf(royal.gold, royal.goldDeep))
    } else {
        Brush.linearGradient(listOf(royal.primary, royal.info))
    }
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(royal.surfaceElevated)
                .border(2.dp, ringBrush, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(text = glyph, fontSize = (size.value * 0.44f).sp)
        }
        if (isOnline) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(royal.success)
                    .border(2.dp, royal.surfaceCard, CircleShape)
            )
        }
    }
}
