package com.example.ui.screens.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PlayWalletEntity
import com.example.domain.games.ArmoryItem
import com.example.domain.games.ArmoryItemCategory
import com.example.domain.games.PlayArmoryCatalog
import com.example.ui.theme.LocalMidnightRoyalColors

@Composable
fun PlayArmoryTabContent(
    wallet: PlayWalletEntity,
    gStrings: GameUiStrings,
    onBuyItem: (String) -> Unit,
    onEquipItem: (String) -> Unit,
    onRepairCar: () -> Unit = {}
) {
    val royal = LocalMidnightRoyalColors.current
    var selectedCategory by remember { mutableStateOf(ArmoryItemCategory.VOICE_PACK) }
    val ownedSet = remember(wallet.ownedItemsCsv) { PlayArmoryCatalog.ownedItemSet(wallet) }
    val skillCharges = remember(wallet.skillChargesJson) { PlayArmoryCatalog.parseSkillCharges(wallet.skillChargesJson) }
    val equippedVoicePack = remember(wallet.skillChargesJson) { PlayArmoryCatalog.equippedVoicePack(wallet) }
    val voiceSecondsLeft = remember(wallet.skillChargesJson) { PlayArmoryCatalog.voiceSecondsRemaining(wallet) }
    val totalVoiceSeconds = remember(wallet.skillChargesJson) { PlayArmoryCatalog.totalVoiceSecondsRemaining(wallet) }
    val carHpPercent = remember(wallet.skillChargesJson) { PlayArmoryCatalog.carHpPercent(wallet) }
    val carRepairCost = remember(carHpPercent) { PlayArmoryCatalog.carRepairCostCoins(carHpPercent) }
    val eqCarBody = remember(wallet.ownedItemsCsv, wallet.skillChargesJson) { PlayArmoryCatalog.equippedCarBodyId(wallet) }
    val eqCarGun = remember(wallet.ownedItemsCsv, wallet.skillChargesJson) { PlayArmoryCatalog.equippedCarGunId(wallet) }
    val eqCarLauncher = remember(wallet.ownedItemsCsv, wallet.skillChargesJson) { PlayArmoryCatalog.equippedCarLauncherId(wallet) }
    val filteredItems = remember(selectedCategory) {
        PlayArmoryCatalog.items.filter { it.category == selectedCategory }
    }

    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = royal.surfaceCard,
        labelColor = royal.textSecondary,
        selectedContainerColor = royal.primary,
        selectedLabelColor = royal.onPrimary
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(royal.bgMain),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "armory_banner") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(
                    1.2.dp,
                    Brush.linearGradient(listOf(royal.gold.copy(alpha = 0.85f), royal.primary.copy(alpha = 0.65f)))
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .background(Brush.linearGradient(listOf(royal.heroStart, royal.heroEnd)))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "✦ ${gStrings.armoryShopTitle}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = Color(0xFFF5C76A)
                        )
                        Text(
                            text = gStrings.armoryShopSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD7E9FF)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0B1220).copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = gStrings.gameWalletTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFF5C76A)
                            )
                            Text(
                                text = "🪙 ${wallet.gameBalance.toInt()}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = if (voiceSecondsLeft > 0 && equippedVoicePack != null) {
                                    "${equippedVoicePack.iconGlyph} ${equippedVoicePack.voiceShortLabel} • ${PlayArmoryCatalog.formatVoiceTime(voiceSecondsLeft)}"
                                } else {
                                    if (gStrings.isBn) "🎙️ ০:০০" else "🎙️ 00:00"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                color = if (voiceSecondsLeft > 0) Color(0xFF4ADE80) else Color(0xFFFCA5A5)
                            )
                        }
                    }
                }
            }
        }

        item(key = "armory_category_filter") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabs = listOf(
                    Triple(ArmoryItemCategory.CAR_BODY, if (gStrings.isBn) "🏎️ রেসিং কার" else "🏎️ Cars", "armory_cat_car_body"),
                    Triple(ArmoryItemCategory.CAR_GUN, if (gStrings.isBn) "🔫 কার গান" else "🔫 Car Guns", "armory_cat_car_gun"),
                    Triple(ArmoryItemCategory.CAR_LAUNCHER, if (gStrings.isBn) "🚀 রকেট লঞ্চার" else "🚀 Launchers", "armory_cat_car_launcher"),
                    Triple(ArmoryItemCategory.VOICE_PACK, if (gStrings.isBn) "🎙️ ভয়েস প্যাক" else "🎙️ Voice Packs", "armory_cat_voice_packs"),
                    Triple(ArmoryItemCategory.BOARD_SKIN, gStrings.boardSkinsTab, "armory_cat_skins"),
                    Triple(ArmoryItemCategory.WAR_CHARACTER, if (gStrings.isBn) "ওয়ার ল্যান্ড ক্যারেক্টার" else "War Characters", "armory_cat_war_char"),
                    Triple(ArmoryItemCategory.WAR_WEAPON_SKIN, if (gStrings.isBn) "অস্ত্র স্কিন" else "Gun Skins", "armory_cat_war_gun"),
                    Triple(ArmoryItemCategory.EMOTE, if (gStrings.isBn) "ইমোটস" else "Emotes", "armory_cat_emotes"),
                    Triple(ArmoryItemCategory.CONSUMABLE_CARD, if (gStrings.isBn) "কার্ড ও স্পেশাল" else "Cards & Special", "armory_cat_cards"),
                    Triple(ArmoryItemCategory.AVATAR, gStrings.avatarsTab, "armory_cat_avatars"),
                    Triple(ArmoryItemCategory.SKILL, gStrings.skillsTab, "armory_cat_skills")
                )
                tabs.forEach { (cat, label, tag) ->
                    val selected = selectedCategory == cat
                    FilterChip(
                        selected = selected,
                        onClick = { selectedCategory = cat },
                        colors = chipColors,
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = royal.borderDefault,
                            selectedBorderColor = royal.primary
                        ),
                        label = {
                            Text(
                                label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                            )
                        },
                        modifier = Modifier.testTag(tag)
                    )
                }
            }
        }

        if (carHpPercent < 100 ||
            selectedCategory == ArmoryItemCategory.CAR_BODY ||
            selectedCategory == ArmoryItemCategory.CAR_GUN ||
            selectedCategory == ArmoryItemCategory.CAR_LAUNCHER
        ) {
            item(key = "car_pit_garage_repair_card") {
                val isWrecked = carHpPercent <= 0
                val hpColor = when {
                    carHpPercent <= 25 -> Color(0xFFEF4444)
                    carHpPercent <= 65 -> Color(0xFFF59E0B)
                    else -> Color(0xFF22C55E)
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = royal.surfaceCard,
                    border = BorderStroke(1.3.dp, hpColor.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("armory_car_repair_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isWrecked) {
                                        if (gStrings.isBn) "💥 গাড়ি অকেজো! কয়েনে মেরামত করুন" else "💥 Car Wrecked! Repair Required"
                                    } else {
                                        if (gStrings.isBn) "🏎️ পিট গ্যারেজ • গাড়ির অবস্থা ($carHpPercent% HP)" else "🏎️ Pit Garage • Car Condition ($carHpPercent% HP)"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isWrecked) Color(0xFFF87171) else royal.textPrimary
                                )
                                Text(
                                    text = if (carHpPercent >= 100) {
                                        if (gStrings.isBn) "আপনার রেসিং কার ১০০% ফিট আছে!" else "Your racing chassis is at 100% showroom durability."
                                    } else {
                                        if (gStrings.isBn) "কয়েন খরচ করে ১০০% HP-তে রিস্টোর করুন" else "Spend Game Coins to repair chassis damage to 100% HP."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = royal.textSecondary
                                )
                            }
                            if (carHpPercent < 100) {
                                Button(
                                    onClick = onRepairCar,
                                    enabled = wallet.gameBalance >= carRepairCost,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = royal.gold,
                                        contentColor = if (royal.isDark) Color(0xFF141005) else Color.White,
                                        disabledContainerColor = royal.surfaceElevated,
                                        disabledContentColor = royal.textDisabled
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("armory_repair_car_btn")
                                ) {
                                    Text(
                                        text = if (gStrings.isBn) "🔧 🪙${carRepairCost.toInt()}" else "🔧 Repair 🪙${carRepairCost.toInt()}",
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { (carHpPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(50)),
                            color = hpColor,
                            trackColor = royal.surfaceElevated,
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        if (selectedCategory == ArmoryItemCategory.VOICE_PACK) {
            item(key = "voice_pack_equipped_spotlight") {
                EquippedVoicePackSpotlightCard(
                    equippedPack = equippedVoicePack,
                    equippedRemainingSec = voiceSecondsLeft,
                    totalReserveSec = totalVoiceSeconds,
                    isBn = gStrings.isBn
                )
            }

            items(filteredItems, key = { it.id }) { pack ->
                val packSec = remember(wallet.skillChargesJson, pack.id) {
                    PlayArmoryCatalog.voicePackSeconds(wallet, pack.id)
                }
                val isEquippedPack = equippedVoicePack?.id == pack.id && packSec > 0
                VoicePackArmoryCard(
                    item = pack,
                    packSecondsRemaining = packSec,
                    isEquipped = isEquippedPack,
                    canAfford = wallet.gameBalance >= pack.priceGameCoins,
                    gStrings = gStrings,
                    onBuy = { onBuyItem(pack.id) },
                    onEquip = { onEquipItem(pack.id) }
                )
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                val remainingDays = remember(wallet.ownedItemsCsv, item.id) {
                    PlayArmoryCatalog.getRemainingDays(wallet, item.id)
                }
                val isExpired = remember(wallet.ownedItemsCsv, item.id) {
                    PlayArmoryCatalog.isItemExpired(wallet, item.id)
                }
                val isCarDefaultFree = item.id == PlayArmoryCatalog.CAR_BODY_INTERCEPTOR
                val isEquippedItem = (item.category == ArmoryItemCategory.BOARD_SKIN && wallet.equippedBoardSkinId == item.id) ||
                    (item.category == ArmoryItemCategory.AVATAR && wallet.equippedAvatarId == item.id) ||
                    (item.category == ArmoryItemCategory.CAR_BODY && eqCarBody == item.id) ||
                    (item.category == ArmoryItemCategory.CAR_GUN && eqCarGun == item.id) ||
                    (item.category == ArmoryItemCategory.CAR_LAUNCHER && eqCarLauncher == item.id)
                ArmoryItemCard(
                    item = item,
                    isOwned = !item.isConsumable && (isCarDefaultFree || (item.id in ownedSet && !isExpired)),
                    isExpired = isExpired,
                    remainingDays = remainingDays,
                    isEquipped = isEquippedItem,
                    chargeCount = skillCharges[item.id] ?: 0,
                    canAfford = wallet.gameBalance >= item.priceGameCoins,
                    gStrings = gStrings,
                    onBuy = { onBuyItem(item.id) },
                    onEquip = { onEquipItem(item.id) }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EquippedVoicePackSpotlightCard(
    equippedPack: ArmoryItem?,
    equippedRemainingSec: Int,
    totalReserveSec: Int,
    isBn: Boolean
) {
    val royal = LocalMidnightRoyalColors.current
    val activePack = equippedPack?.takeIf { equippedRemainingSec > 0 }
    val hasActivePack = activePack != null
    val accent = if (activePack != null) Color(activePack.previewAccentHex) else Color(0xFFEF4444)
    val progress = if (activePack != null && activePack.voiceDurationSeconds > 0) {
        (equippedRemainingSec.toFloat() / activePack.voiceDurationSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = royal.surfaceCard,
        border = BorderStroke(
            width = 1.4.dp,
            brush = Brush.linearGradient(
                listOf(
                    accent.copy(alpha = 0.85f),
                    if (hasActivePack) Color(0xFF10B981).copy(alpha = 0.55f) else royal.borderDefault
                )
            )
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("armory_equipped_voice_pack_card")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent.copy(alpha = if (royal.isDark) 0.18f else 0.10f),
                            royal.surfaceCard
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (hasActivePack) Icons.Default.GraphicEq else Icons.Default.MicOff,
                        contentDescription = null,
                        tint = if (hasActivePack) Color(0xFF34D399) else Color(0xFFF87171),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (hasActivePack) {
                            if (isBn) "ভয়েস HUD-এ সক্রিয় প্যাক" else "EQUIPPED IN VOICE HUD"
                        } else {
                            if (isBn) "কোনো ভয়েস প্যাক সক্রিয় নেই" else "NO VOICE PACK EQUIPPED"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (hasActivePack) Color(0xFF34D399) else Color(0xFFF87171)
                    )
                }

                if (totalReserveSec > equippedRemainingSec && totalReserveSec > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = royal.surfaceElevated
                    ) {
                        Text(
                            text = if (isBn) {
                                "মোট: ${PlayArmoryCatalog.formatVoiceTime(totalReserveSec)}"
                            } else {
                                "Total: ${PlayArmoryCatalog.formatVoiceTime(totalReserveSec)}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = royal.textSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (activePack != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = equippedPack.iconGlyph, fontSize = 26.sp)
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (isBn) equippedPack.titleBn else equippedPack.titleEn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = royal.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isBn) {
                                "গেম চলাকালীন ভয়েস HUD-এ এই প্যাকের টাইমার চলবে"
                            } else {
                                "Duration timer syncs live in WarLand & All-Games Voice HUD"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = royal.textSecondary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF064E3B).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.75f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = if (isBn) "বাকি সময়" else "Remaining duration",
                                tint = Color(0xFF6EE7B7),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = PlayArmoryCatalog.formatVoiceTime(equippedRemainingSec),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = Color.White,
                                modifier = Modifier.testTag("armory_equipped_voice_timer")
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = accent,
                    trackColor = royal.surfaceElevated,
                    strokeCap = StrokeCap.Round
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = if (isBn) {
                            "গেম খেলে অর্জিত কয়েন দিয়ে নিচের যেকোনো ক্যারেক্টার ভয়েস প্যাক কিনুন। ইকুইপ করলে ভয়েস HUD-এ লাইভ টাইমার দেখাবে।"
                        } else {
                            "Use your earned Game Coins to unlock a Character Voice Pack below. Once equipped, its live duration timer appears in the in-game Voice HUD."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = royal.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoicePackArmoryCard(
    item: ArmoryItem,
    packSecondsRemaining: Int,
    isEquipped: Boolean,
    canAfford: Boolean,
    gStrings: GameUiStrings,
    onBuy: () -> Unit,
    onEquip: () -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val accent = Color(item.previewAccentHex)
    val hasDuration = packSecondsRemaining > 0
    val durationAddedLabel = remember(item.voiceDurationSeconds) {
        val mins = item.voiceDurationSeconds / 60
        if (mins >= 60 && mins % 60 == 0) "+${mins / 60}h" else "+${mins}m"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = royal.surfaceCard,
        border = BorderStroke(
            width = if (isEquipped) 1.6.dp else 1.dp,
            color = when {
                isEquipped -> Color(0xFF34D399)
                hasDuration -> accent.copy(alpha = 0.6f)
                else -> royal.borderDefault
            }
        ),
        shadowElevation = if (royal.isDark) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("armory_voice_pack_card_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(royal.surfaceElevated)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = item.iconGlyph, fontSize = 26.sp)
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (gStrings.isBn) item.titleBn else item.titleEn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = royal.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = durationAddedLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = if (gStrings.isBn) item.descBn else item.descEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = royal.textSecondary
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = if (hasDuration) royal.success else royal.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (hasDuration) {
                                if (gStrings.isBn) {
                                    "বাকি সময়: ${PlayArmoryCatalog.formatVoiceTime(packSecondsRemaining)}"
                                } else {
                                    "Remaining: ${PlayArmoryCatalog.formatVoiceTime(packSecondsRemaining)}"
                                }
                            } else {
                                if (gStrings.isBn) "লকড • ০:০০ বাকি" else "Locked • 00:00 remaining"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = if (hasDuration) royal.success else royal.gold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                when {
                    isEquipped -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = royal.successSoft,
                            border = BorderStroke(1.dp, royal.success.copy(alpha = 0.6f)),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = royal.success,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = gStrings.equippedLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = royal.success
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onBuy,
                            enabled = canAfford,
                            border = BorderStroke(
                                1.dp,
                                if (canAfford) royal.gold.copy(alpha = 0.75f) else royal.borderDefault
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.gold),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("armory_buy_${item.id}")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = if (gStrings.isBn) "টপ-আপ 🪙${item.priceGameCoins.toInt()}" else "Top Up 🪙${item.priceGameCoins.toInt()}",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    hasDuration -> {
                        OutlinedButton(
                            onClick = onEquip,
                            border = BorderStroke(1.2.dp, accent),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("armory_equip_${item.id}")
                        ) {
                            Text(gStrings.equipLabel, fontWeight = FontWeight.ExtraBold)
                        }
                        Button(
                            onClick = onBuy,
                            enabled = canAfford,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = royal.gold,
                                contentColor = if (royal.isDark) Color(0xFF141005) else Color.White,
                                disabledContainerColor = royal.surfaceElevated,
                                disabledContentColor = royal.textDisabled
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("armory_buy_${item.id}")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("🪙${item.priceGameCoins.toInt()}", fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    else -> {
                        Button(
                            onClick = onBuy,
                            enabled = canAfford,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = royal.gold,
                                contentColor = if (royal.isDark) Color(0xFF141005) else Color.White,
                                disabledContainerColor = royal.surfaceElevated,
                                disabledContentColor = royal.textDisabled
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("armory_buy_${item.id}")
                        ) {
                            Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (gStrings.isBn) "কিনুন 🪙${item.priceGameCoins.toInt()}" else "Buy 🪙${item.priceGameCoins.toInt()}",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArmoryItemCard(
    item: ArmoryItem,
    isOwned: Boolean,
    isExpired: Boolean = false,
    remainingDays: Int? = null,
    isEquipped: Boolean,
    chargeCount: Int,
    canAfford: Boolean,
    gStrings: GameUiStrings,
    onBuy: () -> Unit,
    onEquip: () -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val accent = Color(item.previewAccentHex)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = royal.surfaceCard,
        border = BorderStroke(
            width = if (isEquipped) 1.5.dp else 1.dp,
            color = if (isEquipped) royal.gold else royal.borderDefault
        ),
        shadowElevation = if (royal.isDark) 0.dp else 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(royal.surfaceElevated)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = item.iconGlyph, fontSize = 24.sp, color = accent)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (gStrings.isBn) item.titleBn else item.titleEn,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = royal.textPrimary
                )
                Text(
                    text = if (gStrings.isBn) item.descBn else item.descEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = royal.textSecondary
                )
                if (item.isConsumable) {
                    Text(
                        text = "${gStrings.chargesCountLabel}: $chargeCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = royal.success
                    )
                } else if (isExpired) {
                    Text(
                        text = if (gStrings.isBn) "⚠️ মেয়াদ শেষ — কয়েন দিয়ে রিনিউ করুন" else "⚠️ Expired — Renew with Coins",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = royal.error
                    )
                } else if (remainingDays != null && remainingDays < 900) {
                    Text(
                        text = if (gStrings.isBn) "⏳ আর $remainingDays দিন মেয়াদ বাকি" else "⏳ $remainingDays days validity left",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = royal.gold
                    )
                } else if (item.validityDays != null && !isOwned) {
                    Text(
                        text = if (gStrings.isBn) "📅 মেয়াদ: ${item.validityDays} দিন" else "📅 Validity: ${item.validityDays} Days",
                        style = MaterialTheme.typography.labelSmall,
                        color = royal.success
                    )
                }
            }
            when {
                isEquipped -> {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = royal.successSoft,
                        border = BorderStroke(1.dp, royal.success.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = royal.success, modifier = Modifier.size(16.dp))
                            Text(gStrings.equippedLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = royal.success)
                        }
                    }
                }
                isOwned -> {
                    OutlinedButton(
                        onClick = onEquip,
                        border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.gold),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("armory_equip_${item.id}")
                    ) {
                        Text(gStrings.equipLabel, fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    Button(
                        onClick = onBuy,
                        enabled = canAfford,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = royal.gold,
                            contentColor = if (royal.isDark) Color(0xFF141005) else Color.White,
                            disabledContainerColor = royal.surfaceElevated,
                            disabledContentColor = royal.textDisabled
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("armory_buy_${item.id}")
                    ) {
                        Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("🪙${item.priceGameCoins.toInt()}", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}
