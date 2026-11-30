package com.example.ui.screens.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.games.GameSoundEffect
import com.example.domain.games.GameSoundEngine
import com.example.i18n.LanguageManager
import com.example.ui.theme.LocalMidnightRoyalColors
import kotlin.math.roundToInt

@Composable
fun UniversalBotControlBar(
    playVsBot: Boolean,
    accuracyPercent: Int,
    onToggleBot: (Boolean) -> Unit,
    onAccuracyChange: (Int) -> Unit,
    onOpenRules: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { GameSoundEngine.init(context) }

    val soundEnabled by GameSoundEngine.soundEnabled.collectAsStateWithLifecycle()
    val gStrings by LanguageManager.gameStrings.collectAsStateWithLifecycle()
    val royal = LocalMidnightRoyalColors.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.borderDefault),
        shadowElevation = if (royal.isDark) 0.dp else 1.5.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.SmartToy,
                        contentDescription = null,
                        tint = royal.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        gStrings.playVsBot,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = royal.textPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = playVsBot,
                        onCheckedChange = {
                            GameSoundEngine.play(GameSoundEffect.TAP)
                            onToggleBot(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = royal.onPrimary,
                            checkedTrackColor = royal.primary,
                            uncheckedThumbColor = royal.textSecondary,
                            uncheckedTrackColor = royal.surfaceInteractive
                        ),
                        modifier = Modifier.testTag("game_play_vs_bot_switch")
                    )
                }

                FilterChip(
                    selected = soundEnabled,
                    onClick = { GameSoundEngine.toggleSound(context) },
                    leadingIcon = {
                        Icon(
                            if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = if (soundEnabled) gStrings.soundOn else gStrings.soundOff,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (soundEnabled) gStrings.soundOn else gStrings.soundOff,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = royal.surfaceInteractive,
                        labelColor = royal.textSecondary,
                        iconColor = royal.textSecondary,
                        selectedContainerColor = royal.primarySoft,
                        selectedLabelColor = royal.primary,
                        selectedLeadingIconColor = royal.primary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = soundEnabled,
                        borderColor = royal.borderDefault,
                        selectedBorderColor = royal.primary.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.testTag("game_sound_toggle_btn")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        GameSoundEngine.play(GameSoundEffect.TAP)
                        onOpenRules()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, royal.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("game_rules_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = royal.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(gStrings.rules, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        GameSoundEngine.play(GameSoundEffect.TAP)
                        onRestart()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, royal.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("game_restart_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = gStrings.newMatch, tint = royal.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(gStrings.newMatch, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }

            AnimatedVisibility(
                visible = playVsBot,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            gStrings.botAccuracy,
                            style = MaterialTheme.typography.labelMedium,
                            color = royal.textSecondary
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = royal.goldSoft,
                            border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = gStrings.botTier(accuracyPercent),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = royal.gold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Slider(
                        value = accuracyPercent.toFloat(),
                        onValueChange = { raw ->
                            val snapped = (raw / 5f).roundToInt() * 5
                            onAccuracyChange(snapped.coerceIn(10, 100))
                        },
                        valueRange = 10f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = royal.primary,
                            activeTrackColor = royal.primary,
                            inactiveTrackColor = royal.surfaceInteractive
                        ),
                        modifier = Modifier.testTag("game_bot_accuracy_slider")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameRulesModalSheet(
    gameId: ArenaGameId,
    onDismiss: () -> Unit
) {
    val gStrings by LanguageManager.gameStrings.collectAsStateWithLifecycle()
    val royal = LocalMidnightRoyalColors.current
    val (tagline, sections) = gStrings.ruleTaglineAndSections(gameId)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = royal.bgSecondary,
        contentColor = royal.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "✦ ${gStrings.gameTitle(gameId)} ✦",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = royal.primary
            )
            Text(
                text = tagline,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium
                ),
                color = royal.gold
            )

            sections.forEach { sec ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = royal.surfaceCard,
                    border = BorderStroke(1.dp, royal.borderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "◈ ${sec.heading}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = royal.primary
                        )
                        sec.bullets.forEach { bullet ->
                            Text(
                                text = "• $bullet",
                                style = MaterialTheme.typography.bodyMedium,
                                color = royal.textPrimary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
