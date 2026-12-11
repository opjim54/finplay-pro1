# FynPlay Badminton Pro (in-built Game Arena game)

A 3D badminton game that lives inside the existing **FynPlay Pro Game Arena**. It follows the same
architecture as the other 3D titles (WarLand, Apex Fury): a Three.js r128 WebGL game in
`app/src/main/assets/badminton/`, hosted by a Compose `WebView` screen with a JS bridge. Authentication,
profiles, wallet settlement, rooms, tournaments, voice and leaderboards reuse the existing app systems.

## Where things are

| Area | File(s) |
|---|---|
| Deterministic core: court geometry, rules engine (3×21 / BWF 3×15 / 1×11), drag-based shuttle physics, shot solver, hit validation, full-match verification | `assets/badminton/js/bm_core.js` (copied to `functions/badminton/bm_core.js`) |
| Contact planner (shared by humans & bots) + AI brain (5 levels) | `assets/badminton/js/bm_ai.js` |
| Match simulation: players, movement, swings, contacts, rallies, doubles rotation | `assets/badminton/js/bm_match.js` |
| Athletes: rig, IK, procedural foot planting, stroke curves, customisation | `assets/badminton/js/bm_athlete.js` |
| Court, net, racket & shuttle models, 5 stadiums, instanced crowd, scoreboards | `assets/badminton/js/bm_world.js` |
| Audio (runtime synthesis, buses, pooling, umpire TTS) | `assets/badminton/js/bm_audio.js` |
| Lobby, menus, career, practice records, settings, HUD editor, per-user storage | `assets/badminton/js/bm_ui.js` |
| Online sync protocol | `assets/badminton/js/bm_net.js` |
| Renderer, camera, HUD, controls, drills, results, host API | `assets/badminton/js/bm_game.js`, `index.html`, `css/badminton.css` |
| Android host screen + bridge | `ui/screens/games/BadmintonScreen.kt` |
| Arena wiring | `GamesArenaScreen.kt`, `GameLocalizedStrings.kt` (`ArenaGameId.BADMINTON`), `GameLobbyModalSheet.kt`, `TournamentHubView.kt`, `AdminSuperComponents.kt`, `TournamentModel.kt`, `FirestoreTournamentRepository.kt`, `FirestoreMultiplayerRepository.kt`, `PlayWalletRepository.kt`, `OnlineMatchSerializer.kt`, `TournamentCommissionCalculator.kt` |
| Server verification | `functions/badminton/verifyRoom.js`, export `verifyBadmintonRoom` in `functions/index.js` |
| Rules | `firestore.rules` (room types `BADMINTON`, `BADMINTON_DOUBLES`, tournament category `BADMINTON`, read-only `badminton_match_audit`) |
| Tests | `app/src/test/js/badminton/*.test.js` (28 tests), `firestore.test.js` (room caps) |

## Key design decisions

- **Shuttle physics**: `a = g − K|v|v` with `K = ½·ρ·Cd·A/m` (ρ 1.2, Cd 0.52, A 3.63 cm², m 5.2 g → terminal ≈ 6.7 m/s),
  fixed 240 Hz steps, swept net/floor/ceiling collision (no tunnelling at 120 m/s), net-cord handling,
  cork-first orientation with a post-hit flip. No trig or randomness in the step loop → bit-identical replays.
- **Shots**: 19 stroke types, each solved from the contact point to a target (speed- or angle-solved), so
  trajectories always follow from the real contact. Contact quality (timing vs. the ideal press moment,
  reach, contact height, balance) adds placement error and takes pace off; well-timed shots get one
  automatic net-clearance correction, badly timed ones don't.
- **Fair AI**: bots use the same movement limits, reach, windup, quality function and physics as players.
  Difficulty changes reaction time, anticipation, positioning, timing accuracy and shot selection only.
- **Rules engine** is the single source of truth; scoring is never hard-coded in UI. Entry-fee tournament
  matches use 3×21 until 3 Jan 2027 and BWF 3×15 from 4 Jan 2027 (`BMCore.formatForDate`); the host can
  pass an explicit `format` in `BadmintonApp.init`. Admins state the ruleset of hub events in the mode label
  (preset `SINGLES • 3x21`). Wiring a per-event ruleset field from hub tournaments into matches still needs a
  tournament-match flow, which FynPlay doesn't have for in-app games yet.
- **Online** (`BADMINTON` = 2 seats, `BADMINTON_DOUBLES` = 4 seats) uses the existing Firestore rooms. Only
  discrete events are sent (serve/hit with contact step, launch velocity, hitter position; rally verdict).
  Every device re-simulates and validates each hit; only the receiving side may publish a verdict and
  every device re-adjudicates it; the score is rebuilt from the rally history with the rules engine.
  Mismatches mark the match unverified, and unverified online results are **not** settled or ranked.
  A Cloud Function replays every rally server-side and writes `badminton_match_audit/{room}`.

## Manual setup still required

1. **Deploy Firestore rules** (`firebase deploy --only firestore:rules`) — without this, badminton rooms
   and `BADMINTON` tournaments are rejected by the current rules.
2. **Deploy the Cloud Function** (`firebase deploy --only functions:verifyBadmintonRoom`).
3. **Optional**: make prize settlement for online badminton require `badminton_match_audit/{room}.verified == true`.
   Today FynPlay settles from the client (existing architecture); the audit document is the server-side
   source of truth to enforce or review.
4. **Optional audio files**: see `SOUND_ASSET_LICENSES.md`.
5. Build & run in Android Studio as usual. No new Gradle dependencies were added.

## What was tested here

- `node --test app/src/test/js/badminton/*.test.js` → 28/28 pass (rules for both formats, doubles service
  rotation, physics, tunnelling, determinism, every stroke, serves, validation, full AI matches, AI
  difficulty, server verification of a real match log, tamper detection, remote-hit determinism).
- Headless Chrome (SwiftShader WebGL): lobby, AI setup, singles & doubles matches, all 5 stadiums
  rendered, all 9 drills completed or smoke-tested, result screen, and an online host-side loopback
  (start → serve → remote verdict → score) with no JS errors.

## Not verified / known limits

- The Android project was **not compiled** here (no Android SDK/network in the build environment) and the
  game was **not run on a phone**. Build in Android Studio and test on devices before release.
- Athletes, rackets, shuttles and stadiums are **procedural, original models** (no downloaded GLB/FBX). They
  are stylised, not scanned/commercial-grade characters; animation is procedural IK, not motion capture.
- Online play rides on Firestore document updates (typically 150–600 ms per event). It is playable but
  not as tight as a dedicated real-time game server; a WebSocket/UDP relay would be the next step.
- Voice uses the existing `UniversalGameCommsStrip` (Agora, backend tokens); team-only voice channels for
  doubles depend on what that component supports.
- Global / friends / country leaderboards use the existing FynPlay Arena leaderboard; weekly / monthly /
  seasonal views are computed from the player's own verified history.
