package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.games.BluetoothStrikePacket
import com.example.data.games.StrikeArenaBluetoothManager
import com.example.data.games.TournamentGameType
import com.example.domain.games.OnlineMatchSerializer
import com.example.i18n.AppLanguage
import com.example.ui.screens.games.ArenaGameId
import com.example.ui.screens.games.gameStringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StrikeArenaGameTest {

    @Test
    fun strikeArena_isRegisteredInArenaAndTournamentModels() {
        assertTrue(ArenaGameId.entries.contains(ArenaGameId.STRIKE_ARENA))
        assertEquals(
            TournamentGameType.STRIKE_ARENA,
            TournamentGameType.fromWire("STRIKE_ARENA")
        )
        assertTrue(TournamentGameType.ALLOWED_WIRE_VALUES.contains("STRIKE_ARENA"))
    }

    @Test
    fun strikeArena_localizedStringsAndRules_areCompleteInEnglishAndBangla() {
        val enStrings = gameStringsFor(AppLanguage.ENGLISH)
        val bnStrings = gameStringsFor(AppLanguage.BANGLA)

        assertTrue(enStrings.gameTitle(ArenaGameId.STRIKE_ARENA).contains("Strike Arena"))
        assertTrue(bnStrings.gameTitle(ArenaGameId.STRIKE_ARENA).isNotBlank())
        assertTrue(enStrings.gameSubtitle(ArenaGameId.STRIKE_ARENA).contains("6P"))

        val (enTagline, enSections) = enStrings.ruleTaglineAndSections(ArenaGameId.STRIKE_ARENA)
        assertTrue(enTagline.contains("6-Player"))
        assertEquals(3, enSections.size)
    }

    @Test
    fun strikeArena_initialOnlinePayload_enforcesMax6Players() {
        val payload = OnlineMatchSerializer.initialPayloadForGame("STRIKE_ARENA")
        assertTrue(payload.contains("\"maxPlayers\":6"))
        assertTrue(payload.contains("\"mapId\":\"jungle_battlefield\""))
    }

    @Test
    fun strikeArena_bluetoothPacketCodec_roundTripsCleanly() {
        val packet = BluetoothStrikePacket(
            type = "STATE",
            senderId = "soldier_01",
            senderName = "ApexCommando",
            slotIndex = 2,
            payloadJson = "{\"x\":512,\"y\":740,\"hp\":100,\"jetpacking\":true}"
        )
        val encoded = StrikeArenaBluetoothManager.encodePacket(packet)
        val decoded = StrikeArenaBluetoothManager.decodePacket(encoded)
        assertNotNull(decoded)
        assertEquals("STATE", decoded?.type)
        assertEquals("soldier_01", decoded?.senderId)
        assertEquals("ApexCommando", decoded?.senderName)
        assertEquals(2, decoded?.slotIndex)
        assertEquals(6, StrikeArenaBluetoothManager.MAX_PLAYERS)
    }

    @Test
    fun strikeArenaAssets_includeFixedGrenadePhysicsDirectBodyExplosionAndDeathScream() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val gameJs = assets.open("strikearena/js/strike_game.js").bufferedReader().use { it.readText() }
        val audioJs = assets.open("strikearena/js/strike_audio.js").bufferedReader().use { it.readText() }
        val weaponsJs = assets.open("strikearena/js/strike_weapons.js").bufferedReader().use { it.readText() }

        assertTrue(gameJs.contains("function applyGrenadeForce("))
        assertTrue(gameJs.contains("const FIXED_DT = 1 / 60"))
        assertTrue(gameJs.contains("function computeMapBounds("))
        assertTrue(gameJs.contains("function resolvePlayerSeparation("))
        assertTrue(gameJs.contains("naturalLobLift"))
        assertTrue(gameJs.contains("bodyHit && hitEnemy"))
        assertTrue(gameJs.contains("DIRECT BOOM"))
        assertTrue(gameJs.contains("directHitTargetId"))
        assertTrue(gameJs.contains("playDeathScream"))
        assertTrue(gameJs.contains("explosionRings"))
        assertTrue(gameJs.contains("explosionFlashes"))
        assertTrue(audioJs.contains("function playDeathScream("))
        assertTrue(audioJs.contains("enemy_death_scream"))
        assertTrue(weaponsJs.contains("throwSpeed: 500"))
    }

    @Test
    fun strikeArenaAssets_includeMiniMilitiaArsenalScopesLootDropsAndColorfulMaps() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val html = assets.open("strikearena/index.html").bufferedReader().use { it.readText() }
        val css = assets.open("strikearena/css/strike.css").bufferedReader().use { it.readText() }
        val weaponsJs = assets.open("strikearena/js/strike_weapons.js").bufferedReader().use { it.readText() }
        val assetsJs = assets.open("strikearena/js/strike_assets.js").bufferedReader().use { it.readText() }
        val mapsJs = assets.open("strikearena/js/strike_maps.js").bufferedReader().use { it.readText() }
        val gameJs = assets.open("strikearena/js/strike_game.js").bufferedReader().use { it.readText() }

        // Expanded Mini Militia Arsenal (36 guns + 4 grenade types) & per-gun scopes
        assertTrue(weaponsJs.contains("snp_barrett"))
        assertTrue(weaponsJs.contains("hvy_minigun"))
        assertTrue(weaponsJs.contains("smg_dual_uzi"))
        assertTrue(weaponsJs.contains("spc_saw_launcher"))
        assertTrue(weaponsJs.contains("hvy_grenade_launcher"))
        assertTrue(weaponsJs.contains("function getWeaponScope("))
        assertTrue(weaponsJs.contains("function getRandomLootWeaponId("))
        assertTrue(weaponsJs.contains("Toxic Gas Grenade"))
        assertTrue(weaponsJs.contains("Proximity Mine"))

        // Colorful Detailed Weapon Sprites & Mini Militia Map Aesthetics
        assertTrue(assetsJs.contains("function drawDetailedWeapon("))
        assertTrue(mapsJs.contains("Outpost — Classic Valley"))
        assertTrue(mapsJs.contains("caveZones"))
        assertTrue(mapsJs.contains("topCapColor"))

        // Enemy Weapon Drops, Parachute Airdrops, Equip Flow, & Scope Reticle Overlay
        assertTrue(html.contains("id=\"hud-equip-btn\""))
        assertTrue(html.contains("id=\"hud-scope-label\""))
        assertTrue(css.contains(".hud-equip-btn"))
        assertTrue(gameJs.contains("function spawnDroppedWeapon("))
        assertTrue(gameJs.contains("function spawnDroppedGrenade("))
        assertTrue(gameJs.contains("function equipNearbyLoot("))
        assertTrue(gameJs.contains("function spawnSupplyDrop("))
        assertTrue(gameJs.contains("function drawScopeOverlay("))
        assertTrue(gameJs.contains("function buildMapPatterns("))
        assertTrue(gameJs.contains("function drawCaveZones("))
    }

    @Test
    fun strikeArenaAssets_includeOverhauledMapGraphicsAndErgonomicDefaultCustomHud() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val html = assets.open("strikearena/index.html").bufferedReader().use { it.readText() }
        val css = assets.open("strikearena/css/strike.css").bufferedReader().use { it.readText() }
        val hudJs = assets.open("strikearena/js/strike_hud_editor.js").bufferedReader().use { it.readText() }
        val gameJs = assets.open("strikearena/js/strike_game.js").bufferedReader().use { it.readText() }

        // Ergonomic v2 Default Custom HUD + Left-Hand + 4-Finger Claw presets + responsive scaling
        assertTrue(hudJs.contains("finplay_strike_hud_profiles_v2"))
        assertTrue(hudJs.contains("RIGHT_HANDED_PRESET"))
        assertTrue(hudJs.contains("LEFT_HANDED_PRESET"))
        assertTrue(hudJs.contains("CLAW_PRO_PRESET"))
        assertTrue(hudJs.contains("function getResponsiveScaleFactor("))
        assertTrue(hudJs.contains("function sanitizeLayout("))
        assertTrue(html.contains("StrikeHudEditor.applyPreset('CLAW')"))
        assertTrue(css.contains("#combat-hud-layer.hud-editing-active"))

        // Matched ambient themes and platform styles across all 7 maps
        assertTrue(gameJs.contains("const amb = currentMap.ambientType || 'outpost'"))
        assertTrue(gameJs.contains("amb === 'hightower'"))
        assertTrue(gameJs.contains("amb === 'desert'"))
        assertTrue(gameJs.contains("amb === 'snow'"))
        assertTrue(gameJs.contains("amb === 'cave'"))
        assertTrue(gameJs.contains("amb === 'foundry'"))
        assertTrue(gameJs.contains("amb === 'orbital'"))
        assertTrue(gameJs.contains("style === 'stone_brick'"))
        assertTrue(gameJs.contains("style === 'sandstone'"))
        assertTrue(gameJs.contains("style === 'cyber_deck'"))
        assertTrue(gameJs.contains("style === 'snow_ice'"))
        assertTrue(gameJs.contains("style === 'earth_steel'"))
    }
}
