package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.StylishTextEngine
import com.example.ui.theme.LocalFinanceColors
import kotlin.random.Random

private enum class StudioSubTab(val label: String) {
    FONTS("Fonts (64+)"),
    SYMBOLS("Symbols (540+)"),
    BUILDER("Name Builder"),
    FRAMES("Frames (32+)"),
    ART("Kaomoji & Art")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StylishTextStudioView(
    onCopy: (String) -> Unit,
    onSaveToNote: (String) -> Unit,
    onPaste: () -> String = { "" },
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current

    var text by remember { mutableStateOf("FinPlay Pro") }
    var composedBar by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(StudioSubTab.FONTS) }
    var selectedFontCat by remember { mutableStateOf("All") }
    var selectedFrameCat by remember { mutableStateOf("All") }
    var studioSearch by remember { mutableStateOf("") }
    var favoriteFontIds by remember { mutableStateOf(setOf("bold_serif", "bold_script", "bold_fraktur", "gaming_wings")) }
    var favoriteSymbols by remember { mutableStateOf(listOf("👑", "★", "✦", "꧁", "꧂", "亗", "🔥", "⚡", "❤", "✔")) }

    // Interactive Pro Name & Bio Builder state
    var builderFontIdx by remember { mutableIntStateOf(0) }
    var builderDecoIdx by remember { mutableIntStateOf(1) }
    var builderSparkles by remember { mutableStateOf(false) }

    fun shareText(payload: String) {
        if (payload.isBlank()) return
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, payload)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share Stylish Text"))
        }
    }

    val previewInput = text.ifBlank { "FinPlay Pro" }
    val totalSymbolCount = remember { StylishTextEngine.symbolGroups.sumOf { it.symbols.size } }
    val fontCats = remember { listOf("All", "★ Favorites") + StylishTextEngine.fontPresets.map { it.category }.distinct() }
    val frameCats = remember { listOf("All") + StylishTextEngine.lineTemplates.map { it.category }.distinct() }

    val visibleFonts = remember(selectedFontCat, studioSearch, favoriteFontIds) {
        val base = when (selectedFontCat) {
            "All" -> StylishTextEngine.fontPresets
            "★ Favorites" -> StylishTextEngine.fontPresets.filter { it.id in favoriteFontIds }
            else -> StylishTextEngine.fontPresets.filter { it.category == selectedFontCat }
        }
        val q = studioSearch.trim().lowercase()
        val filtered = if (q.isEmpty()) base else base.filter {
            it.name.lowercase().contains(q) || it.category.lowercase().contains(q) || it.id.lowercase().contains(q)
        }
        filtered.sortedByDescending { it.id in favoriteFontIds }
    }

    val visibleSymbolGroups = remember(studioSearch) {
        val q = studioSearch.trim().lowercase()
        if (q.isEmpty()) StylishTextEngine.symbolGroups
        else StylishTextEngine.symbolGroups.filter { grp ->
            grp.name.lowercase().contains(q) || grp.symbols.any { it.contains(q) }
        }
    }

    val visibleFrames = remember(selectedFrameCat, studioSearch) {
        val byCat = if (selectedFrameCat == "All") StylishTextEngine.lineTemplates
        else StylishTextEngine.lineTemplates.filter { it.category == selectedFrameCat }
        val q = studioSearch.trim().lowercase()
        if (q.isEmpty()) byCat else byCat.filter {
            it.name.lowercase().contains(q) || it.category.lowercase().contains(q)
        }
    }

    val visibleArt = remember(studioSearch) {
        val q = studioSearch.trim().lowercase()
        if (q.isEmpty()) StylishTextEngine.kaomojiAndArt
        else StylishTextEngine.kaomojiAndArt.filter { (title, art) ->
            title.lowercase().contains(q) || art.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stylish_studio_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // World Studio Banner
        item(key = "studio_banner") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF4A044E), Color(0xFF9D174D), Color(0xFFD97706))
                            )
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFFFDE68A),
                            modifier = Modifier.padding(10.dp).size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "World Stylish Text & Symbol Vault",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "${StylishTextEngine.fontPresets.size} Global Fonts • $totalSymbolCount Symbols • ${StylishTextEngine.lineTemplates.size} Frames • Name Builder",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFCE7F3)
                        )
                    }
                }
            }
        }

        // Live Text Input + Sample Chips
        item(key = "studio_input") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Type your name, bio, or gaming tag") },
                    minLines = 1,
                    maxLines = 3,
                    trailingIcon = {
                        Row {
                            IconButton(onClick = {
                                val pasted = onPaste()
                                if (pasted.isNotBlank()) text = pasted
                            }) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Paste")
                            }
                            if (text.isNotEmpty()) {
                                IconButton(onClick = { text = "" }) {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Clear")
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stylish_text_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val samples = listOf("FinPlay Pro", "PRO GAMER", "VIP KING", "বাংলা টেক্সট", "LEGEND 999")
                    items(samples) { sample ->
                        FilterChip(
                            selected = text == sample,
                            onClick = { text = sample },
                            label = { Text(sample, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Composer Tray (whenever user appends symbols/fonts)
        if (composedBar.isNotEmpty()) {
            item(key = "composer_tray") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stylish_composer_tray")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Live Symbol & Bio Tray (${composedBar.length} chars)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        if (composedBar.isNotEmpty()) {
                                            composedBar = composedBar.dropLast(1)
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace tray", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { composedBar = "" },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear tray", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text(
                            composedBar,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onCopy(composedBar) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                            OutlinedButton(onClick = { shareText(composedBar) }) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share")
                            }
                            IconButton(onClick = { onSaveToNote(composedBar) }) {
                                Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Save tray to Note")
                            }
                        }
                    }
                }
            }
        }

        // 5 Sub-Tabs
        item(key = "studio_tabs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(StudioSubTab.entries) { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = {
                            activeTab = tab
                            studioSearch = ""
                        },
                        label = { Text(tab.label, fontWeight = if (activeTab == tab) FontWeight.Bold else FontWeight.Medium) },
                        modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        // Contextual Search Filter (for Fonts, Symbols, Frames, Art)
        if (activeTab != StudioSubTab.BUILDER) {
            item(key = "studio_search") {
                OutlinedTextField(
                    value = studioSearch,
                    onValueChange = { studioSearch = it },
                    placeholder = {
                        Text(
                            when (activeTab) {
                                StudioSubTab.FONTS -> "Filter 64+ fonts (e.g., Gothic, Gaming, Runic, Greek)..."
                                StudioSubTab.SYMBOLS -> "Filter 24 symbol vaults (e.g., Crown, Gaming, Heart, Math)..."
                                StudioSubTab.FRAMES -> "Filter 32+ frames (e.g., Wings, Box, Sniper, Sakura)..."
                                else -> "Filter kaomoji & dividers..."
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (studioSearch.isNotEmpty()) {
                            IconButton(onClick = { studioSearch = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stylish_studio_search")
                )
            }
        }

        when (activeTab) {
            StudioSubTab.FONTS -> {
                item(key = "font_cats") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(fontCats) { cat ->
                            FilterChip(
                                selected = selectedFontCat == cat,
                                onClick = { selectedFontCat = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                }

                items(visibleFonts, key = { "font_${it.id}" }) { preset ->
                    val styled = remember(previewInput, preset.id) { preset.transform(previewInput) }
                    val isFav = preset.id in favoriteFontIds
                    StylishResultCard(
                        title = preset.name,
                        badge = preset.category,
                        styledOutput = styled,
                        isFavorite = isFav,
                        onToggleFavorite = {
                            favoriteFontIds = if (isFav) favoriteFontIds - preset.id else favoriteFontIds + preset.id
                        },
                        onCopy = { onCopy(styled) },
                        onShare = { shareText(styled) },
                        onSaveToNote = { onSaveToNote(styled) },
                        onAppendTray = {
                            composedBar += styled
                            onNotify("Added to tray")
                        }
                    )
                }
            }

            StudioSubTab.SYMBOLS -> {
                // Quick Favorites Symbol Vault at top
                if (favoriteSymbols.isNotEmpty() && studioSearch.isBlank()) {
                    item(key = "fav_symbols") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, financeColors.champagneGold.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "★ Quick Favorite Symbols (Tap to Copy + Add to Tray)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = financeColors.champagneGold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    favoriteSymbols.forEach { sym ->
                                        SymbolTile(
                                            sym = sym,
                                            onClick = {
                                                composedBar += sym
                                                onCopy(sym)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(visibleSymbolGroups, key = { "symgrp_${it.name}" }) { group ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    group.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "${group.symbols.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                group.symbols.forEach { sym ->
                                    SymbolTile(
                                        sym = sym,
                                        onClick = {
                                            composedBar += sym
                                            if (sym !in favoriteSymbols) {
                                                favoriteSymbols = (listOf(sym) + favoriteSymbols).take(16)
                                            }
                                            onCopy(sym)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            StudioSubTab.BUILDER -> {
                item(key = "pro_name_builder") {
                    val selectedFont = StylishTextEngine.fontPresets[builderFontIdx.coerceIn(0, StylishTextEngine.fontPresets.lastIndex)]
                    val selectedDeco = StylishTextEngine.leftRightDecorations[builderDecoIdx.coerceIn(0, StylishTextEngine.leftRightDecorations.lastIndex)]
                    val builtName = remember(previewInput, selectedFont.id, selectedDeco.id, builderSparkles) {
                        StylishTextEngine.buildDecoratedName(previewInput, selectedFont, selectedDeco, builderSparkles)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Live Result Spotlight
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("name_builder_preview_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "LIVE PRO NAME & BIO RESULT",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = builtName,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onCopy(builtName) }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onCopy(builtName) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            builderFontIdx = Random.nextInt(StylishTextEngine.fontPresets.size)
                                            builderDecoIdx = Random.nextInt(1, StylishTextEngine.leftRightDecorations.size)
                                        },
                                        modifier = Modifier.testTag("name_builder_randomize_btn")
                                    ) {
                                        Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Random")
                                    }
                                    IconButton(onClick = { shareText(builtName) }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share name")
                                    }
                                    IconButton(onClick = {
                                        composedBar = if (composedBar.isEmpty()) builtName else "$composedBar\n$builtName"
                                        onNotify("Added to tray")
                                    }) {
                                        Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Add to tray")
                                    }
                                }
                            }
                        }

                        // Extra Sparkles Toggle
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("✨ Wrap with Extra Sparkle Aura", fontWeight = FontWeight.SemiBold)
                                Switch(checked = builderSparkles, onCheckedChange = { builderSparkles = it })
                            }
                        }

                        // Pick Left/Right Wings
                        Text("1. Choose Wings / Crown / Clan Frame", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StylishTextEngine.leftRightDecorations.forEachIndexed { idx, deco ->
                                FilterChip(
                                    selected = builderDecoIdx == idx,
                                    onClick = { builderDecoIdx = idx },
                                    label = { Text(deco.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        // Pick Font Style
                        Text("2. Choose Font Style (${StylishTextEngine.fontPresets.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StylishTextEngine.fontPresets.forEachIndexed { idx, preset ->
                                FilterChip(
                                    selected = builderFontIdx == idx,
                                    onClick = { builderFontIdx = idx },
                                    label = { Text(preset.name, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                                )
                            }
                        }
                    }
                }
            }

            StudioSubTab.FRAMES -> {
                item(key = "frame_cats") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(frameCats) { cat ->
                            FilterChip(
                                selected = selectedFrameCat == cat,
                                onClick = { selectedFrameCat = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                }

                items(visibleFrames, key = { "frame_${it.id}" }) { tpl ->
                    val wrapped = remember(previewInput, tpl.id) { tpl.wrap(previewInput) }
                    StylishResultCard(
                        title = tpl.name,
                        badge = tpl.category,
                        styledOutput = wrapped,
                        onCopy = { onCopy(wrapped) },
                        onShare = { shareText(wrapped) },
                        onSaveToNote = { onSaveToNote(wrapped) },
                        onAppendTray = {
                            composedBar = if (composedBar.isEmpty()) wrapped else "$composedBar\n$wrapped"
                            onNotify("Added frame to tray")
                        }
                    )
                }
            }

            StudioSubTab.ART -> {
                items(visibleArt, key = { "art_${it.first}" }) { (title, art) ->
                    StylishResultCard(
                        title = title,
                        badge = "Art",
                        styledOutput = art,
                        onCopy = { onCopy(art) },
                        onShare = { shareText(art) },
                        onSaveToNote = { onSaveToNote(art) },
                        onAppendTray = {
                            composedBar = if (composedBar.isEmpty()) art else "$composedBar\n$art"
                            onNotify("Added to tray")
                        }
                    )
                }
            }
        }

        item(key = "studio_bottom_spacer") {
            Spacer(modifier = Modifier.height(64.dp))
        }
    }
}

@Composable
private fun SymbolTile(
    sym: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = sym,
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun StylishResultCard(
    title: String,
    badge: String,
    styledOutput: String,
    isFavorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSaveToNote: () -> Unit,
    onAppendTray: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, financeColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = financeColors.champagneGold.copy(alpha = 0.16f)
                    ) {
                        Text(
                            badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = financeColors.champagneGold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (isFavorite != null && onToggleFavorite != null) {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Favorite font",
                                tint = if (isFavorite) financeColors.champagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            Text(
                text = styledOutput,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCopy)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onCopy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Copy", maxLines = 1)
                }
                OutlinedButton(onClick = onAppendTray) {
                    Text("+ Tray", maxLines = 1)
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Share")
                }
                IconButton(onClick = onSaveToNote) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Save to Note")
                }
            }
        }
    }
}
