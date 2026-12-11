# FinPlay Pro — Apex Fury 3D Car Racing & Multi-Session Arena Plan

A full 3D WebGL highway combat racing game (**Apex Fury 3D**) featuring live switchable camera angles, winding obstacle-packed tracks, Game Shop guns and rocket launchers, coin-based vehicle repair mechanics, and a universal 6-player parallel multi-session matchmaking system across the Game Arena.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> All four core product directions below were confirmed during discovery and govern the design and implementation.

- **Visual Style & Engine**: **Full 3D WebGL highway combat** rendered smoothly at 60fps using hardware-accelerated Three.js with dynamic lighting, curved spline roads, elevation changes, destructible/static obstacles, and particle explosions.
- **Game Shop Weapons & Coin Repair**: **Buy in Game Shop, repair car with Coins** — players purchase mounted guns and rocket launchers permanently or by tier in the FinPlay Armory using Game Coins, and must spend Game Coins in the Pit Garage to repair damaged or wrecked cars before re-entering races.
- **Universal 6-Player Parallel Sessions**: **Auto-open next parallel session (Session 2, 3, …)** — every live game session caps at 6 players max, and whenever an active session fills up (`6/6`), the Arena automatically spins up the next numbered parallel session so incoming players never hit a dead-end "server full" wall.
- **On-Screen Controls**: **Left/Right steer buttons, auto-gas, and dedicated Fire / Launcher buttons** (plus Nitro boost and live Camera Switch toggle) tuned cleanly for thumb ergonomics in landscape mode.

---

## 1. Overview & Core Concept

- **What It Does**: Adds **Apex Fury 3D**, an arcade-sim 3D combat road racer integrated directly into FinPlay Pro's Game Arena, Game Shop, Dual Wallet, Tournaments, Offline Bot Practice, Online Multiplayer, Bluetooth Custom Rooms, and Agora Voice Chat. Simultaneously upgrades the Arena matchmaking layer so all multiplayer-enabled games enforce a 6-player per-session seat limit while seamlessly scaling into parallel sessions (`Session #1`, `Session #2`, `Session #3`).
- **Target Audience & Context**: FinPlay Pro players looking for fast, competitive, replayable 3D action races—playable solo offline against smart AI rivals, locally over Bluetooth with friends, or online in 6-car combat tournaments with live voice comms.
- **Key Value**: Combines skill-based driving on curving obstacle highways with tactical coin-driven progression (upgrading guns/launchers in the Game Shop and managing vehicle durability & repair costs).

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Garage & Pre-Race Check**:
   - Player selects **Apex Fury 3D** from the Game Arena hub (with custom 3D neon-highway hero banner and category badge `3D RACING`).
   - Lobby displays car health (`100%` down to `0%`), equipped car body, Game Shop **Primary Gun** & **Rocket Launcher** slots, Race Distance selector (`2 KM Sprint`, `5 KM Highway`, `10 KM Endurance`), Mode selector (`Offline vs AI`, `Online 6P`, `Bluetooth Custom`, `Tournament`), and current **Session #** status.
   - **Repair Gate**: If the car is wrecked (`HP == 0%`) or heavily damaged below safe threshold (`< 25%`), the **Race** action transforms into **Repair Car (X Game Coins)**. Tapping opens the Pit Repair modal; if Game Coins suffice, coins are deducted atomically and the car restores to `100%` with spark/wrench feedback. If coins are insufficient, the user is guided directly to convert/top up coins or claim practice/daily rewards.
2. **On-Track 3D Highway Combat Racing**:
   - **Track & Obstacles**: Procedural winding asphalt highway with sweeping S-curves, hill crests, roadside neon guardrails, and mid-road hazards (concrete jersey barriers, traffic cones, oil slicks, explosive red barrels, speed boost pads, and moving rival traffic).
   - **Live Camera Switcher**: One-tap HUD camera button (`CAM`) cycles smoothly mid-race between:
     1. **Chase Cam** (dynamic behind-car perspective with speed FOV widen)
     2. **Hood / Bonnet Cam** (low aggressive nose view)
     3. **Cockpit Cam** (interior dashboard/steering view)
     4. **Drone / Elevated Cam** (wide tactical view for dodging barriers & aiming rockets)
   - **Combat & Physics**: Left/Right steer buttons with responsive counter-steering drift physics, auto-acceleration with manual Brake/Drift & Nitro surge, **Gun Fire** button (rapid tracer rounds draining rival armor), and **Rocket Launcher** button (homing/ballistic missile with trail, impact boom, shockwave knockback, and rival spin-out).
   - **Damage Telemetry**: Live damage sparks, smoke plumes at `< 40%` HP, cracked-windshield warning tint at `< 20%` HP, and explosion wreck sequence if HP hits `0%`.
3. **Name Change Card & Character/Car Customization**:
   - Tapping the racer profile badge triggers the shared **Name Change Dialog** (using `Name Change Card` charges or prompting Game Shop purchase).
   - Car paint, spoiler/chassis tier, gun skin, and launcher type synchronize live from owned Game Shop items.
4. **Universal Multi-Session Discovery (`Session #1`, `Session #2`, …)**:
   - Lobby shows active parallel sessions cleanly (e.g., `Session #1 • 6/6 Full (Racing)`, `Session #2 • 4/6 Open — Join`).
   - Tapping Quick Play or Online automatically seats the player into the newest open session `< 6/6` or creates `Session #(N+1)` seamlessly.

### Visual Identity & Theme

- **Aesthetic Direction**: High-contrast midnight motorsport cyber-asphalt aesthetic integrated cleanly with FinPlay Pro's Midnight Royal theme tokens.
- **Color Palette & Mood**: Deep obsidian tarmac (`surface` / `#0B1020`), electric cyan telemetry (`primary`), neon amber/orange nitro & launcher accents (`tertiary`), emerald repair/ready indicators (`success`), and crimson damage/danger states (`error`) referenced via semantic theme tokens.
- **Typography & Hierarchy**: Bold condensed numeric speedometer (`KM/H`), crisp distance progress bar (`1.42 / 5.00 KM`), rank badge (`1st / 6`), and high-legibility compact HUD pills with safe-area padding (`enableEdgeToEdge()`, `WindowInsets.safeDrawing` / cutout respect) and minimum `48.dp` touch targets.
- **HUD Ergonomics**: Bottom-left **Steer Left / Steer Right** large tactile pads; bottom-right **Fire Gun**, **Launch Rocket** (with cooldown ring), **Nitro Boost**, and **Brake/Drift**; top bar holds **Rank (`1/6`)**, **Distance Progress**, **Car HP Bar**, **Camera Toggle**, **Voice/Mic Pill**, and **Pause/Garage**.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1 — Rendering Stack (Local WebGL Three.js vs Native OpenGL/Canvas)**
  - *Chosen Approach*: Hardware-accelerated local WebGL (reusing the bundled Three.js runtime) hosted inside a fullscreen landscape Compose screen with a typed `@JavascriptInterface` bridge.
  - *Why*: Delivers genuine 3D winding curves, multi-angle cameras (Chase/Hood/Cockpit/Drone), lighting, and 3D car/projectile/explosion models at 60fps while reusing FinPlay Pro's proven asset-loader & bridge architecture.
  - *Alternatives Considered*: Pure 2D Compose Canvas (lacks true 3D cockpit/chase camera angles) or adding a heavy native game engine SDK (bloats APK size and build times).

- **Decision 2 — Coin-Backed Durability & Repair Economy**
  - *Chosen Approach*: Persist vehicle durability percentage (`0–100%`) and repair cost calculation in the player's local/cloud wallet profile, requiring Game Coin expenditure via the repository before launching a race when wrecked (`0%`) or optionally topping off partial damage.
  - *Why*: Prevents bypassing damage by simply closing and reopening the race, creating an authentic risk-reward loop between aggressive combat, dodging road obstacles, and Armory progression.
  - *Alternatives Considered*: Session-only HP reset (removes all economic meaning from coin-based repair).

- **Decision 3 — Universal 6-Player Parallel Multi-Session Orchestration**
  - *Chosen Approach*: Introduce explicit `sessionNumber` and `maxPlayers` (default cap `6`) tracking in multiplayer room matching and seat availability queries. When all existing sessions for a game & tier reach `6/6` (or the game's session seat cap), matchmaking automatically assigns `nextSessionNumber = maxExisting + 1` and opens a fresh playable room instead of blocking with "Server Busy".
  - *Why*: Satisfies both the 6-player-per-match ceiling and uninterrupted multi-session scalability across every game in FinPlay Pro.
  - *Alternatives Considered*: Static waitlist queue (forces players to sit idle waiting for a full room to finish).

- **Decision 4 — Real-Time Combat Sync Over Firestore + Bluetooth + Agora**
  - *Chosen Approach*: Stream compact quantized telemetry frames (`distanceMeters`, `laneOffset`, `speedKmh`, `hp`, `weaponEvent`, `lapProgress`) at throttled intervals (`~150–250ms`) with deterministic client interpolation, paired with Bluetooth RFCOMM local 6-player host/client relay and existing Agora multi-account voice chat (`RECORD_AUDIO` runtime permission).
  - *Why*: Keeps Firestore document writes and Bluetooth packets small, responsive, and within security rule payload bounds (`<= 20KB`).

---

## 4. Technical Architecture & Data Strategy

### System & Multi-Session Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────────────┐
│                         FINPLAY PRO GAME ARENA                          │
│  GamesArenaScreen ──▶ GameLobbyModalSheet (Session #1, #2, #3 Live List)│
└───────────┬───────────────────────────────┬─────────────────────────────┘
            │                               │
            ▼                               ▼
┌───────────────────────────┐   ┌─────────────────────────────────────────┐
│    PlayEarnViewModel      │   │        Armory & Pit Repair Layer        │
│  • Smart Multi-Session    │   │  • Car Guns (Vulcan / Plasma)           │
│    Allocator (Max 6/Room) │   │  • Rocket Launchers (Viper / Hellfire)  │
│  • Auto-Spawn Session N+1 │   │  • Nitro / Armor Chassis Upgrades       │
│  • Tournament Settlement  │   │  • Coin-Backed Vehicle Repair Gate      │
└───────────┬───────────────┘   └───────────────────┬─────────────────────┘
            │                                       │
            ▼                                       ▼
┌─────────────────────────────────────────────────────────────────────────┐
│             CarRacingScreen (Landscape Compose + WebView Bridge)        │
│  ┌──────────────────────┐  ┌──────────────────┐  ┌───────────────────┐  │
│  │ Three.js 3D Engine   │  │ Bluetooth RFCOMM │  │ Agora Voice HUD   │  │
│  │ • Spline Winding Road│  │ 6-Player Custom  │  │ Mic Permission &  │  │
│  │ • 4 Camera Angles    │  │ Host/Client Sync │  │ Live Squad Comms  │  │
│  │ • Physics & Drift    │  └──────────────────┘  └───────────────────┘  │
│  │ • Obstacles & AI     │                                               │
│  │ • Guns/Rockets/Boom  │  ◄── Bidirectional JS ↔ Kotlin Bridge ──►     │
│  └──────────────────────┘      (Damage Persist, Repair Coins, Name Card)│
└─────────────────────────────────────────────────────────────────────────┘
            │
            ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                Firestore Cloud & Security Rules Layer                   │
│  • multiplayer_rooms: max 6 memberUids across games + sessionNumber     │
│  • tournaments: CAR_RACING category + live roster                       │
│  • users/{uid}/wallet: atomic coin deduction for gear & repairs         │
└─────────────────────────────────────────────────────────────────────────┘
```

### Data Model & State

- **Game Registry & Wallet Entities**:
  - Register `CAR_RACING` across the inbuilt game registry, Tournament categories, Admin bot-difficulty configuration, and Online Match Serializer.
  - Extend `PlayWalletEntity` / serialized Armory & garage state to track `carHpPercent` (`0..100`), `equippedCarBodyId`, `equippedCarGunId`, and `equippedCarLauncherId` alongside `ownedItemsCsv` and `customPlayerName`.
- **Armory Equipment Catalog (`PlayArmoryCatalog`)**:
  - Add new Armory categories/items purchasable with Game Coins:
    - *Car Chassis*: Interceptor GT (Starter), Apex Carbon GT, Titan Armored SUV.
    - *Car Mounted Guns*: Twin Vulcan MG, Hyperion Plasma Repeater.
    - *Car Launchers*: Viper Micro-Missile Pod, Hellfire Heavy Boom Launcher.
  - Add server-safe repair cost formula based on missing HP (`repairCostCoins = ceil((100 - hp) * 0.35)`, minimum `5` when damaged) executed inside `PlayWalletRepository` inside a Room transaction + Firestore wallet sync.
- **Universal Session & Room Model (`MultiplayerRoomDoc` & `LiveGameSeatStatus`)**:
  - Standardize `MAX_PLAYERS_PER_SESSION = 6` for multi-player arena/board rooms and add `sessionNumber: Int` (`1, 2, 3…`) to room payloads/metadata and live seat summaries.
  - Update seat availability and quick-match lookup so when `Session #K` has `6` players (or is already full for that game's format), matchmaking seamlessly creates/joins `Session #(K+1)` instead of returning `ServerBusy` (blocking only when `multiplayerEnabled == false` by Admin toggle).
  - Update `firestore.rules` to include `CAR_RACING` in allowed `gameType` lists (`multiplayer_rooms` & `tournaments`), allow up to `6` `memberUids` across multiplayer sessions cleanly under zero-trust checks, and keep existing schema validation intact.

### Interactive Component & State Mapping

- **3D Highway Physics Engine (`assets/carracing/`)**:
  - *Track & Spline Math*: Parametric curved highway segments (`curveX`, `elevationY`, road bank angle) extending over user-selected distance (`2000m`, `5000m`, `10000m`) with recycled road chunks, guardrails, lane markings, neon arches, and finish gantry for constant memory and 60fps mobile performance.
  - *Obstacle Spawner*: Places lane-based hazards (barricades, traffic cones, oil spills causing temporary traction loss, explosive barrels, ramp pads, and civilian blocker vans) scaled to track progression.
  - *Vehicle Physics*: Acceleration curve, top-speed scaling by Nitro/damage state, lateral velocity & drift slip angle, suspension pitch/roll on turns/braking/impacts, collision impulse resolution, and ground-clamped shadow/wheel spin.
  - *Weapons & Explosions*: Ray/projectile collision for mounted machine guns (rapid kinetic sparks + chip damage) and rocket launcher warheads (3D parabolic/guided rocket trail, AoE explosion sphere + shockwave ring + debris particles + rival spin-out & speed stun).
  - *Camera Controller*: Instant smooth interpolation across 4 selectable camera rigs (`CHASE`, `HOOD`, `COCKPIT`, `DRONE`) bound to the HUD Camera toggle button and persisted preference.
- **Bridge & Garage Lifecycle**:
  - `onRaceDamageUpdated(hpPercent)` syncs damage periodically and on crash/finish back to `PlayEarnViewModel` / `PlayWalletRepository`.
  - `requestCarRepair(targetHp)` invokes atomic coin deduction, updates wallet & cloud mirror, and sends `onCarRepairedFromHost(100)` back to the WebView or Garage UI.
  - `requestNameChange()` opens the universal `UniversalNameChangeDialog` wired to `CARD_NAME_CHANGE` and Game Shop redirect.
  - `sendCombatSyncPacket(json)` pushes compact telemetry over Firestore (Online), `Bluetooth` RFCOMM (Custom Friends), and coordinates with the existing Agora Voice HUD.
- **Assets & Verification**:
  - Generate custom `img_banner_car_racing` (`16:9`) and `img_icon_car_racing` (`1:1`) drawables in `res/drawable/` for the Game Arena card and Tournament Hub.
  - Verify full compilation with `compile_applet` and add/run JVM unit tests covering Car Racing physics/damage/repair coin calculations, Game Shop gear equipping, and universal 6-player multi-session auto-rollover (`Session 1 -> Session 2`).
