package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.games.MultiplayerRoomDoc
import com.example.data.games.PlayWalletRepository
import com.example.data.games.TournamentGameType
import com.example.data.local.AppDatabase
import com.example.data.local.GameMatchResult
import com.example.data.local.PlayWalletEntity
import com.example.domain.games.ArmoryItemCategory
import com.example.domain.games.OnlineMatchSerializer
import com.example.domain.games.PlayArmoryCatalog
import com.example.i18n.AppLanguage
import com.example.ui.screens.games.ArenaGameId
import com.example.ui.screens.games.gameStringsFor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarRacingAndSessionTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: PlayWalletRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = PlayWalletRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun carRacing_modelsSerializationAndBilingualStrings_areRegistered() {
        assertTrue(ArenaGameId.entries.contains(ArenaGameId.CAR_RACING))
        assertEquals(TournamentGameType.CAR_RACING, TournamentGameType.fromWire("CAR_RACING"))
        assertTrue(TournamentGameType.ALLOWED_WIRE_VALUES.contains("CAR_RACING"))
        assertTrue(PlayWalletRepository.ALL_INBUILT_GAME_IDS.contains("CAR_RACING"))

        val initialPayload = OnlineMatchSerializer.initialPayloadForGame("CAR_RACING")
        assertTrue(initialPayload.contains("\"maxPlayers\":6"))
        assertTrue(initialPayload.contains("\"distanceMeters\":5000"))

        val enStrings = gameStringsFor(AppLanguage.ENGLISH)
        val bnStrings = gameStringsFor(AppLanguage.BANGLA)
        assertTrue(enStrings.gameTitle(ArenaGameId.CAR_RACING).contains("Apex Fury"))
        assertTrue(bnStrings.gameTitle(ArenaGameId.CAR_RACING).isNotBlank())
        assertTrue(enStrings.gameSubtitle(ArenaGameId.CAR_RACING).contains("6P"))

        val (enTagline, enSections) = enStrings.ruleTaglineAndSections(ArenaGameId.CAR_RACING)
        val (bnTagline, bnSections) = bnStrings.ruleTaglineAndSections(ArenaGameId.CAR_RACING)
        assertTrue(enTagline.contains("Highway"))
        assertTrue(bnTagline.isNotBlank())
        assertEquals(3, enSections.size)
        assertEquals(3, bnSections.size)
    }

    @Test
    fun carArmoryCatalog_durabilityZeroPercentPreservedAndRepairCostCalculated() {
        val freshWallet = PlayWalletEntity(ownerUserId = 101L, gameBalance = 100.0)
        assertEquals(100, PlayArmoryCatalog.carHpPercent(freshWallet))
        assertEquals(0.0, PlayArmoryCatalog.carRepairCostCoins(100), 0.001)

        val wreckedWallet = PlayArmoryCatalog.withCarHpPercent(freshWallet, 0)
        assertEquals("0% HP must persist cleanly in skillChargesJson", 0, PlayArmoryCatalog.carHpPercent(wreckedWallet))
        assertEquals(35.0, PlayArmoryCatalog.carRepairCostCoins(0), 0.001)

        val scratchedWallet = PlayArmoryCatalog.withCarHpPercent(freshWallet, 95)
        assertEquals(95, PlayArmoryCatalog.carHpPercent(scratchedWallet))
        assertEquals("Minimum repair cost should clamp to 5 coins", 5.0, PlayArmoryCatalog.carRepairCostCoins(95), 0.001)

        val gunItems = PlayArmoryCatalog.items.filter { it.category == ArmoryItemCategory.CAR_GUN }
        val launcherItems = PlayArmoryCatalog.items.filter { it.category == ArmoryItemCategory.CAR_LAUNCHER }
        val bodyItems = PlayArmoryCatalog.items.filter { it.category == ArmoryItemCategory.CAR_BODY }
        assertEquals(13, bodyItems.size)
        assertTrue(bodyItems.all { it.priceGameCoins <= 85.0 })
        assertTrue(gunItems.size >= 2)
        assertTrue(launcherItems.size >= 2)
    }

    @Test
    fun carRacingModels_all13BlenderGlbsAndCombatPhysicsHooksExist() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val modelFiles = assets.list("carracing/models")?.toSet() ?: emptySet()
        PlayArmoryCatalog.CAR_BODY_IDS.forEach { bodyId ->
            assertTrue("Missing GLB for $bodyId", modelFiles.contains("$bodyId.glb"))
        }

        val engineJs = assets.open("carracing/js/racing_engine.js").bufferedReader().use { it.readText() }
        assertTrue(engineJs.contains("applyWeaponRigPose"))
        assertTrue(engineJs.contains("spawnCrashDebris"))
        assertTrue(engineJs.contains("roadCurvatureX"))
        assertTrue(engineJs.contains("refreshGarageTurntable"))
    }

    @Test
    fun playWalletRepository_carEquipmentPurchaseAndCoinRepairLifecycle() = runBlocking {
        val userId = 42L

        // 1 online win -> 75 Game Coins
        repo.awardMatchCompletionCoins(userId, "CAR_RACING", GameMatchResult.WIN, isOnlineOrFriend = true)
            .getOrThrow()

        // Buy Viper Rocket Launcher (60 coins) -> 15 coins left
        val afterLauncher = repo.purchaseArmoryItem(userId, PlayArmoryCatalog.CAR_LAUNCHER_VIPER).getOrThrow()
        assertEquals(15.0, afterLauncher.gameBalance, 0.01)
        assertEquals(PlayArmoryCatalog.CAR_LAUNCHER_VIPER, PlayArmoryCatalog.equippedCarLauncherId(afterLauncher))

        // Wreck car to 0% HP (repair cost = 35 coins > 15 coins remaining)
        val wrecked = repo.saveCarHpPercent(userId, 0).getOrThrow()
        assertEquals(0, PlayArmoryCatalog.carHpPercent(wrecked))

        val failedRepair = repo.repairCarWithCoins(userId)
        assertTrue("Repair must fail when Game Coins are below 35", failedRepair.isFailure)

        // Earn another 75 coins -> 90 Game Coins total; buy Vulcan MG (40 coins) -> 50 left
        repo.awardMatchCompletionCoins(userId, "CAR_RACING", GameMatchResult.WIN, isOnlineOrFriend = true)
            .getOrThrow()
        val afterGun = repo.purchaseArmoryItem(userId, PlayArmoryCatalog.CAR_GUN_VULCAN).getOrThrow()
        assertEquals(50.0, afterGun.gameBalance, 0.01)
        assertEquals(PlayArmoryCatalog.CAR_GUN_VULCAN, PlayArmoryCatalog.equippedCarGunId(afterGun))
        assertEquals(PlayArmoryCatalog.CAR_LAUNCHER_VIPER, PlayArmoryCatalog.equippedCarLauncherId(afterGun))

        // Repair with Coins -> deducts 35 coins, restores 100% HP
        val (repairedWallet, costPaid) = repo.repairCarWithCoins(userId).getOrThrow()
        assertEquals(35.0, costPaid, 0.01)
        assertEquals(15.0, repairedWallet.gameBalance, 0.01)
        assertEquals(100, PlayArmoryCatalog.carHpPercent(repairedWallet))
    }

    @Test
    fun parallelSessionAllocator_enforces6PlayerCapAndRollsIntoNextSession() {
        val room1 = MultiplayerRoomDoc(
            roomCode = "RACE01",
            gameType = "CAR_RACING",
            hostUid = "u1",
            hostName = "Driver1",
            memberUids = listOf("u1", "u2", "u3", "u4", "u5", "u6"),
            status = "PLAYING",
            sessionNumber = 1
        )
        val afterOneFull = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "CAR_RACING",
            activeRooms = listOf(room1),
            maxConcurrentSeats = 30,
            multiplayerEnabled = true
        )
        assertEquals(6, afterOneFull.sessionCapPerMatch)
        assertEquals(1, afterOneFull.activeSessions.size)
        assertEquals("FULL", afterOneFull.activeSessions[0].status)
        assertEquals(2, afterOneFull.nextOpenSessionNumber)
        assertFalse(afterOneFull.isServerBusy)

        val room2 = room1.copy(
            roomCode = "RACE02",
            hostUid = "u7",
            hostName = "Driver7",
            memberUids = listOf("u7", "u8", "u9", "u10", "u11", "u12"),
            sessionNumber = 2
        )
        val afterTwoFull = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "CAR_RACING",
            activeRooms = listOf(room1, room2),
            maxConcurrentSeats = 30,
            multiplayerEnabled = true
        )
        assertEquals(2, afterTwoFull.activeSessions.size)
        assertEquals("FULL", afterTwoFull.activeSessions[1].status)
        assertEquals(3, afterTwoFull.nextOpenSessionNumber)
        assertEquals(6, afterTwoFull.sessionCapPerMatch)

        val room3Partial = room1.copy(
            roomCode = "RACE03",
            hostUid = "u13",
            hostName = "Driver13",
            memberUids = listOf("u13", "u14"),
            status = "WAITING",
            sessionNumber = 3
        )
        val withOpenSeat = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "CAR_RACING",
            activeRooms = listOf(room1, room2, room3Partial),
            maxConcurrentSeats = 30,
            multiplayerEnabled = true
        )
        assertEquals(3, withOpenSeat.nextOpenSessionNumber)
        assertEquals(4, withOpenSeat.openSeats)

        val disabled = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "CAR_RACING",
            activeRooms = listOf(room1),
            maxConcurrentSeats = 30,
            multiplayerEnabled = false
        )
        assertTrue(disabled.isServerBusy)
    }

    @Test
    fun carRacingAssets_includeNitroParticlesAndCriticalDamagePulseOverlay() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val html = assets.open("carracing/index.html").bufferedReader().use { it.readText() }
        val css = assets.open("carracing/css/racing.css").bufferedReader().use { it.readText() }
        val engineJs = assets.open("carracing/js/racing_engine.js").bufferedReader().use { it.readText() }
        val nitroParticlesJs = assets.open("carracing/js/nitro_particles.js").bufferedReader().use { it.readText() }
        val audioJs = assets.open("carracing/js/racing_audio.js").bufferedReader().use { it.readText() }

        assertTrue(html.contains("id=\"critical-damage-overlay\""))
        assertTrue(html.contains("id=\"nitro-speed-overlay\""))
        assertTrue(html.contains("id=\"nitro-hud-particles\""))
        assertTrue(html.contains("src=\"js/nitro_particles.js\""))
        assertTrue(html.contains("id=\"race-minimap-canvas\""))
        assertTrue(html.contains("id=\"hud-drift-pill\""))
        assertTrue(css.contains("@keyframes critDamagePulse"))
        assertTrue(css.contains("@keyframes nitroSpeedStreaks"))
        assertTrue(css.contains("#nitro-hud-particles"))
        assertTrue(css.contains(".btn-nitro.igniting"))
        assertTrue(css.contains("#race-minimap-wrap"))
        assertTrue(engineJs.contains("function spawnNitroTrail("))
        assertTrue(engineJs.contains("function triggerNitroIgnition("))
        assertTrue(engineJs.contains("onNitroButtonActivated"))
        assertTrue(engineJs.contains("function spawnTireSmoke("))
        assertTrue(engineJs.contains("function renderMinimap("))
        assertTrue(engineJs.contains("driftBoostTimer"))
        assertTrue(engineJs.contains("me.hp > 0 && me.hp < 30"))
        assertTrue(engineJs.contains("nitroParticles"))
        assertTrue(nitroParticlesJs.contains("window.NitroParticleSystem"))
        assertTrue(nitroParticlesJs.contains("function triggerIgnitionBurst("))
        assertTrue(nitroParticlesJs.contains("function emitExhaustStream("))
        assertTrue(nitroParticlesJs.contains("function triggerHudButtonBurst("))
        assertTrue(audioJs.contains("function playNitroIgnite("))

        // Dynamic Drift-Cam Perspective & Weapon Cooldown Ring Overlays
        assertTrue(html.contains("id=\"gun-cooldown-ring\""))
        assertTrue(html.contains("id=\"launcher-cooldown-ring\""))
        assertTrue(html.contains("id=\"gun-cooldown-text\""))
        assertTrue(html.contains("id=\"launcher-cooldown-text\""))
        assertTrue(css.contains(".cooldown-ring-svg"))
        assertTrue(css.contains(".cooldown-ring-progress"))
        assertTrue(css.contains("@keyframes weaponReadyFlash"))
        assertTrue(engineJs.contains("driftCamRoll"))
        assertTrue(engineJs.contains("camera.rotateZ(driftCamRoll)"))
        assertTrue(engineJs.contains("driftCamLatOffset"))
        assertTrue(engineJs.contains("function updateWeaponCooldownRings("))
        assertTrue(engineJs.contains("function updateSingleCooldownRing("))
        assertTrue(engineJs.contains("COOLDOWN_RING_CIRCUMFERENCE"))

        // 60 FPS Smooth Performance Pooling, Procedural Premium Visuals & Winnable Racing Balance
        assertTrue(engineJs.contains("antialias: false"))
        assertTrue(engineJs.contains("effectPools"))
        assertTrue(engineJs.contains("createSunsetSkyTexture"))
        assertTrue(engineJs.contains("createAsphaltTexture"))
        assertTrue(engineJs.contains("slipstreamTimer"))
        assertTrue(nitroParticlesJs.contains("MAX_3D_PARTICLES"))
    }

    @Test
    fun perGamePlayerCaps_enforceNaturalCapacitiesAndRollover() {
        // Verify natural per-game caps for all 11 games
        assertEquals(20, FirestoreMultiplayerRepository.quickMatchSeatCap("WAR_LAND"))
        assertEquals(6, FirestoreMultiplayerRepository.quickMatchSeatCap("CAR_RACING"))
        assertEquals(6, FirestoreMultiplayerRepository.quickMatchSeatCap("STRIKE_ARENA"))
        assertEquals(5, FirestoreMultiplayerRepository.quickMatchSeatCap("LUDO"))
        assertEquals(4, FirestoreMultiplayerRepository.quickMatchSeatCap("SNAKES_LADDERS"))
        assertEquals(4, FirestoreMultiplayerRepository.quickMatchSeatCap("FRUIT_SLASH"))
        assertEquals(2, FirestoreMultiplayerRepository.quickMatchSeatCap("CARROM"))
        assertEquals(2, FirestoreMultiplayerRepository.quickMatchSeatCap("BALL_POOL"))
        assertEquals(2, FirestoreMultiplayerRepository.quickMatchSeatCap("SHOLO_GUTI"))
        assertEquals(2, FirestoreMultiplayerRepository.quickMatchSeatCap("CHESS"))
        assertEquals(2, FirestoreMultiplayerRepository.quickMatchSeatCap("CONNECT_FOUR"))

        // War Land 20-player session rollover check: 19/20 is still open (1 open seat); 20/20 rolls into Session #2
        val warLand19 = MultiplayerRoomDoc(
            roomCode = "WRLD01",
            gameType = "WAR_LAND",
            hostUid = "w1",
            hostName = "Commander1",
            memberUids = (1..19).map { "w$it" },
            status = "PLAYING",
            sessionNumber = 1
        )
        val status19 = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "WAR_LAND",
            activeRooms = listOf(warLand19),
            maxConcurrentSeats = 40,
            multiplayerEnabled = true
        )
        assertEquals(20, status19.sessionCapPerMatch)
        assertEquals(19, status19.activeSessions[0].occupiedSeats)
        assertEquals(20, status19.activeSessions[0].maxSeats)
        assertEquals(1, status19.nextOpenSessionNumber)
        assertEquals(1, status19.openSeats)

        val warLand20 = warLand19.copy(memberUids = (1..20).map { "w$it" })
        val status20 = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "WAR_LAND",
            activeRooms = listOf(warLand20),
            maxConcurrentSeats = 40,
            multiplayerEnabled = true
        )
        assertEquals("FULL", status20.activeSessions[0].status)
        assertEquals(20, status20.activeSessions[0].occupiedSeats)
        assertEquals(2, status20.nextOpenSessionNumber)

        // Royal Ludo 5-player session rollover check: 5/5 is FULL -> Session #2
        val ludo5 = MultiplayerRoomDoc(
            roomCode = "LUDO01",
            gameType = "LUDO",
            hostUid = "l1",
            hostName = "King1",
            memberUids = listOf("l1", "l2", "l3", "l4", "l5"),
            status = "PLAYING",
            sessionNumber = 1
        )
        val ludoStatus = FirestoreMultiplayerRepository.computeParallelSessionStatus(
            gameType = "LUDO",
            activeRooms = listOf(ludo5),
            maxConcurrentSeats = 15,
            multiplayerEnabled = true
        )
        assertEquals(5, ludoStatus.sessionCapPerMatch)
        assertEquals("FULL", ludoStatus.activeSessions[0].status)
        assertEquals(2, ludoStatus.nextOpenSessionNumber)

        // Initial online payloads & War Land 3D assets reflect 20-player max
        assertTrue(OnlineMatchSerializer.initialPayloadForGame("WAR_LAND").contains("\"maxPlayers\":20"))
        assertTrue(OnlineMatchSerializer.initialPayloadForGame("FRUIT_SLASH").contains("\"maxPlayers\":4"))

        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val warHtml = assets.open("warland/index.html").bufferedReader().use { it.readText() }
        val warEngine = assets.open("warland/js/engine.js").bufferedReader().use { it.readText() }
        assertTrue(warHtml.contains("<span id=\"aliveText\">20</span>"))
        assertTrue(warEngine.contains("this.botManager.spawnBots(19)"))
    }
}

