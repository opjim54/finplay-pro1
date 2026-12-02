// War Land 3D - Master WebGL Engine, Game Loop & Systems Coordinator

class GameEngine {
    constructor() {
        this.container = document.getElementById('gameContainer');
        this.canvas = document.getElementById('gameCanvas');

        this.scene = null;
        this.camera = null;
        this.renderer = null;

        this.clock = new THREE.Clock();
        this.activeGrenades = [];
        this.bulletTracers = [];
        this.explosionParticles = [];

        // Dynamic Multi-Phase Shrinking Safe Zone Circle (Forces players & bots toward island center)
        const urlParams = new URLSearchParams(window.location.search);
        this.gameMode = urlParams.get('mode') || window.gameMode || 'BATTLE_ROYALE';
        this.isZoneActive = true;
        this.safeZonePhases = [
            { waitSec: 72, shrinkSec: 45, targetRadius: 310, dps: 2.0 },
            { waitSec: 48, shrinkSec: 40, targetRadius: 175, dps: 4.5 },
            { waitSec: 38, shrinkSec: 35, targetRadius: 88,  dps: 7.5 },
            { waitSec: 32, shrinkSec: 30, targetRadius: 34,  dps: 11.0 }
        ];
        this.safeZonePhaseIdx = 0;
        this.safeZoneState = 'WAITING'; // 'WAITING' | 'SHRINKING' | 'FINAL'
        this.safeZoneTimer = this.safeZonePhases[0].waitSec;
        this.safeZoneRadius = 510;
        this.safeZoneStartRadius = 510;
        this.nextSafeZoneRadius = this.safeZonePhases[0].targetRadius;
        this.safeZoneCenter = new THREE.Vector2(0, 0);
        this.safeZoneStartCenter = new THREE.Vector2(0, 0);
        // Final focus converges near central island crossroads with subtle per-match offset
        const centerAngle = Math.random() * Math.PI * 2;
        const centerJitter = 8 + Math.random() * 20;
        this.safeZoneFinalCenter = new THREE.Vector2(
            Math.cos(centerAngle) * centerJitter,
            Math.sin(centerAngle) * centerJitter
        );
        this.nextSafeZoneCenter = this.safeZoneCenter.clone().lerp(this.safeZoneFinalCenter, 0.35);
        this.safeZoneDps = this.safeZonePhases[0].dps;
        this._stormPulseAccum = 0;
        this._zoneHudAccum = 0;
        this.safeZoneWallMesh = null;
        this.safeZoneGroundRing = null;
        this.safeZoneWallTex = null;

        // Free Fire Gloo Wall Deployable Shield System
        this.glooWalls = [];
        this.playerGlooWallCount = 3;

        // Tactical Reconnaissance Drone System (10s area enemy scan on minimap)
        this.droneActive = false;
        this.droneTimer = 0;
        this.droneDuration = 10.0;
        this.droneCooldown = 0;
        this.droneMaxCooldown = 25.0;
        this.droneScanRange = 220;
        this.droneSweepAngle = 0;
        this.dronePingTimer = 0;
        this.droneMesh = null;
        this.droneRotors = [];
        this.dronePulseRing = null;
        this.droneDetectedCount = 0;

        // Shared Particle / Tracer Resources (eliminates WebGL GPU buffer & shader leaks!)
        this._sharedSparkGeom = new THREE.SphereGeometry(0.06, 4, 4);
        this._sharedDebrisGeom = new THREE.SphereGeometry(0.35, 6, 6);
        this._sharedFireballGeom = new THREE.SphereGeometry(1.2, 14, 14);
        this._sharedRingGeom = new THREE.RingGeometry(0.6, 1.4, 28);
        this._sharedColorMats = new Map();
        this._sharedTracerMats = new Map();
        this._minimapAccum = 0;
        this._tmpDroneTarget = new THREE.Vector3();

        window.onWarLandLoadProgress = (done, total) => {
            const pct = Math.min(100, Math.round((done / Math.max(1, total)) * 100));
            const fill = document.getElementById('wlLoadBarFill');
            const st = document.getElementById('wlLoadStatus');
            if (fill) fill.style.width = `${Math.max(8, pct)}%`;
            if (st) st.textContent = `Deploying island & 3D assets... ${pct}%`;
            if (window.AndroidBridge && typeof window.AndroidBridge.onLoadProgress === 'function') {
                try { window.AndroidBridge.onLoadProgress(pct); } catch (_) {}
            }
        };

        try {
            this.initThree();
        } catch (err) {
            console.error('[WarLand] WebGL initialization failed:', err);
            if (window.AndroidBridge && typeof window.AndroidBridge.onGameError === 'function') {
                window.AndroidBridge.onGameError('3D WebGL could not initialize on this device.');
            }
            return;
        }
        const startWorld = () => {
            try {
                if (window.blenderAssetLoader && typeof window.blenderAssetLoader.warmUpGpuTextures === 'function') {
                    try { window.blenderAssetLoader.warmUpGpuTextures(this.renderer); } catch (_) {}
                }
                this.initSystems();
                this.initMinimap();
                this.animate();
            } catch (bootErr) {
                console.error('[WarLand] Startup error:', bootErr);
                const overlay = document.getElementById('loadingOverlay');
                if (overlay) overlay.classList.add('hidden');
                if (window.AndroidBridge && typeof window.AndroidBridge.onGameError === 'function') {
                    window.AndroidBridge.onGameError('War Land failed to initialize: ' + (bootErr && bootErr.message ? bootErr.message : 'Unknown error'));
                }
            }
        };

        if (window.blenderAssetLoader) {
            window.blenderAssetLoader.loadAllModels(startWorld);
        } else {
            startWorld();
        }
    }

    initThree() {
        // 1. Scene & Tropical Fog
        this.scene = new THREE.Scene();
        this.scene.background = new THREE.Color(0x38BDF8); // Vibrant tropical sky
        this.scene.fog = new THREE.FogExp2(0x38BDF8, 0.00085);

        // Atmospheric Sky Dome with vibrant tropical gradient
        const skyCanvas = document.createElement('canvas');
        skyCanvas.width = 16;
        skyCanvas.height = 256;
        const sctx = skyCanvas.getContext('2d');
        const grad = sctx.createLinearGradient(0, 0, 0, 256);
        grad.addColorStop(0.0, '#0369A1'); // Deep Azure Blue sky top
        grad.addColorStop(0.55, '#38BDF8'); // Vibrant Sky Blue
        grad.addColorStop(0.82, '#BAE6FD'); // Soft horizon cyan
        grad.addColorStop(1.0, '#FEF08A'); // Golden sunset haze at horizon
        sctx.fillStyle = grad;
        sctx.fillRect(0, 0, 16, 256);

        const skyTex = new THREE.CanvasTexture(skyCanvas);
        const skyGeom = new THREE.SphereGeometry(1500, 24, 18);
        const skyMat = new THREE.MeshBasicMaterial({ map: skyTex, side: THREE.BackSide, depthWrite: false });
        const skyDome = new THREE.Mesh(skyGeom, skyMat);
        this.scene.add(skyDome);
        this.skyDome = skyDome;

        // 2. Camera (far plane 2000 for crisp horizon & lower overdraw)
        const aspect = Math.max(window.innerWidth, 1) / Math.max(window.innerHeight, 1);
        this.camera = new THREE.PerspectiveCamera(65, aspect, 0.1, 2000);

        // 3. Renderer tuned for rock-solid Android WebView & Emulator WebGL stability (with safe fallback)
        const isMobileWebView = /Android|wv|Mobile/i.test(navigator.userAgent || '') || !!window.AndroidBridge;
        this.isMobileWebView = isMobileWebView;
        try {
            this.renderer = new THREE.WebGLRenderer({
                canvas: this.canvas,
                antialias: !isMobileWebView,
                alpha: false,
                stencil: false,
                preserveDrawingBuffer: false,
                failIfMajorPerformanceCaveat: false,
                precision: isMobileWebView ? 'mediump' : 'highp',
                powerPreference: isMobileWebView ? 'default' : 'high-performance'
            });
        } catch (firstErr) {
            console.warn('[WarLand] Retrying WebGLRenderer with minimal compatibility profile:', firstErr);
            this.renderer = new THREE.WebGLRenderer({
                canvas: this.canvas,
                antialias: false,
                alpha: false,
                depth: true,
                stencil: false,
                failIfMajorPerformanceCaveat: false,
                precision: 'lowp'
            });
        }
        const initW = Math.max(window.innerWidth || document.documentElement.clientWidth || 800, 1);
        const initH = Math.max(window.innerHeight || document.documentElement.clientHeight || 450, 1);
        this.renderer.setSize(initW, initH);
        this._maxPixelRatio = Math.min(window.devicePixelRatio || 1, isMobileWebView ? 1.35 : 1.5);
        this._currentPixelRatio = Math.min(this._maxPixelRatio, 1.0);
        this.renderer.setPixelRatio(this._currentPixelRatio);
        this._slowFrameCount = 0;
        this._animErrorCount = 0;
        this.renderer.shadowMap.enabled = !isMobileWebView;
        if (!isMobileWebView) {
            this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
        }
        // Filmic tone mapping everywhere (cheap per-pixel curve): rich colours, no blown-out neon greens
        this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
        this.renderer.toneMappingExposure = isMobileWebView ? 1.05 : 1.12;

        this.canvas.addEventListener('webglcontextlost', (e) => {
            e.preventDefault();
            console.warn('[WarLand] WebGL context lost');
        }, false);

        // 4. Lighting (Sun & Ambient — balanced for crisp, vibrant character rendering on mobile WebView)
        const hemiLight = new THREE.HemisphereLight(0xEAF4FF, 0x4B5563, isMobileWebView ? 0.95 : 0.82);
        this.scene.add(hemiLight);
        this.hemiLight = hemiLight;

        const sunLight = new THREE.DirectionalLight(0xFFFDF5, isMobileWebView ? 1.25 : 1.35);
        sunLight.position.set(80, 120, 60);
        sunLight.castShadow = !isMobileWebView;
        this.sunLight = sunLight;
        if (!isMobileWebView) {
            sunLight.shadow.mapSize.width = 1024;
            sunLight.shadow.mapSize.height = 1024;
            sunLight.shadow.camera.near = 10;
            sunLight.shadow.camera.far = 280;
            sunLight.shadow.bias = -0.0005;
            sunLight.shadow.normalBias = 0.03;
            const d = 120;
            sunLight.shadow.camera.left = -d;
            sunLight.shadow.camera.right = d;
            sunLight.shadow.camera.top = d;
            sunLight.shadow.camera.bottom = -d;
        }
        this.scene.add(sunLight);
        this.scene.add(sunLight.target);

        window.addEventListener('resize', () => {
            const w = Math.max(window.innerWidth, 1);
            const h = Math.max(window.innerHeight, 1);
            this.camera.aspect = w / h;
            this.camera.updateProjectionMatrix();
            this.renderer.setSize(w, h);
        });
    }

    initSystems() {
        // 1. Map Builder
        this.map = new WarLandMap(this.scene);
        const childrenBefore = new Set(this.scene.children);
        this.map.buildMap();
        // Freeze transforms of all static map geometry: skips ~5k matrix recomputations per frame
        const dynamicRoots = new Set([this.map.water, this.map.blimp].filter(Boolean));
        const staticRoots = [];
        for (const obj of this.scene.children) {
            if (childrenBefore.has(obj) || dynamicRoots.has(obj)) continue;
            obj.updateMatrixWorld(true);
            staticRoots.push(obj);
        }
        try {
            this._mergeStaticGeometry(staticRoots);
        } catch (mergeErr) {
            console.warn('[WarLand] Static batching skipped:', mergeErr);
        }
        for (const obj of staticRoots) {
            obj.traverse((o) => { o.matrixAutoUpdate = false; });
        }

        // 2. Player
        this.player = new PlayerController(this.scene, this.camera, this.map);
        window.player = this.player;

        // 3. Weapons & Inventory
        this.inventory = new WeaponInventory();
        window.inventory = this.inventory;

        // 4. Loot Manager
        this.lootManager = new LootManager(this.scene);
        this.spawnInitialLoot();

        // 5. Bot AI Manager (Max 20 combatants per War Land match: 1 Player + 19 AI/Peer combatants)
        this.botManager = new BotManager(this.scene, this.map);
        this.botManager.spawnBots(19);

        // 6. Multiplayer P2P & Spectator
        this.multiplayer = new MultiplayerP2p();
        window.multiplayer = this.multiplayer;

        // 7. HUD Controller
        this.hud = new WarLandHud();
        window.hud = this.hud;

        this.hud.updateHealthUi();
        this.hud.updateWeaponUi();
        this.hud.updateAliveCount();

        // Bind spectator buttons
        document.getElementById('btnSpectatePrev')?.addEventListener('click', () => {
            const living = this.botManager.getLivingBots();
            this.multiplayer.prevSpectateTarget(living);
        });
        document.getElementById('btnSpectateNext')?.addEventListener('click', () => {
            const living = this.botManager.getLivingBots();
            this.multiplayer.nextSpectateTarget(living);
        });

        // 8. Dynamic Weather System (isolated so optional VFX never blocks startup)
        try {
            if (window.WarLandWeather) {
                this.weather = new WarLandWeather(this.scene, this.sunLight, this.hemiLight, this.skyDome, this.camera);
                window.weather = this.weather;
                document.getElementById('btnWeather')?.addEventListener('click', () => {
                    if (this.weather) this.weather.cycleWeather();
                });
            }
        } catch (wErr) {
            console.warn('[WarLand] Weather init skipped:', wErr);
        }

        // 9. Battle Royale Airplane Airdrop System
        this.initAirdropPlane();

        // 9b. 3D Shrinking Safe Zone Storm Wall & Initial State
        try {
            this.initSafeZoneVisuals();
            this._publishSafeZoneState(false, 0);
            if (this.hud && typeof this.hud.updateSafeZoneUi === 'function') {
                this.hud.updateSafeZoneUi(window.safeZoneState);
            }
        } catch (zErr) {
            console.warn('[WarLand] Safe zone visuals init warning:', zErr);
        }

        // 10. Apply deferred Android Bridge profile & Armory skins once player is built
        try {
            if (window.warLandBridge && typeof window.setPlayerData === 'function') {
                window.setPlayerData(
                    window.warLandBridge.playerName,
                    window.warLandBridge.userProfilePic,
                    window.warLandBridge.equippedSkin,
                    window.warLandBridge.equippedGunSkin
                );
                if (window.warLandBridge.pendingVoiceCtx && window.warLandVoice) {
                    window.warLandVoice.setSessionContext(window.warLandBridge.pendingVoiceCtx);
                }
            }
            if (window.warLandVoice && typeof window.warLandVoice.onMatchReady === 'function') {
                window.warLandVoice.onMatchReady(this);
            }
            if (window.warLandBridge && Array.isArray(window.warLandBridge.pendingRemoteEmotes) && window.warLandBridge.pendingRemoteEmotes.length > 0) {
                const queued = window.warLandBridge.pendingRemoteEmotes.splice(0);
                for (const q of queued) {
                    this.handleRemotePlayerEmote(q);
                }
            }
        } catch (bridgeErr) {
            console.warn('[WarLand] Deferred bridge hook warning:', bridgeErr);
        }

        // Render Frame 1 immediately before dismissing loading overlay so player sees live 3D island right away!
        try {
            this.renderer.render(this.scene, this.camera);
        } catch (_) {}

        const overlay = document.getElementById('loadingOverlay');
        if (overlay) {
            overlay.classList.add('hidden');
            setTimeout(() => overlay.remove(), 450);
        }
        if (window.AndroidBridge && typeof window.AndroidBridge.onGameReady === 'function') {
            try { window.AndroidBridge.onGameReady(); } catch (_) {}
        }
    }

    // Static batching: bakes thousands of opaque map meshes into a few hundred chunked meshes (per material,
    // per 64m cell) so mobile GPUs issue far fewer draw calls while keeping frustum culling effective.
    _mergeStaticGeometry(roots) {
        const CHUNK = 64;
        const groups = new Map();
        const v = new THREE.Vector3();
        const nm = new THREE.Matrix3();
        let before = 0;
        const isVisibleChain = (o) => { for (let p = o; p; p = p.parent) { if (!p.visible) return false; } return true; };
        for (const root of roots) {
            root.traverse((o) => {
                if (!o.isMesh || o.isSkinnedMesh || o.isInstancedMesh || !o.geometry || !o.geometry.isBufferGeometry) return;
                if (Array.isArray(o.material) || !o.material || o.material.transparent || o.material.alphaTest > 0) return;
                const g = o.geometry;
                if (!g.attributes.position || (g.morphAttributes && g.morphAttributes.position)) return;
                if (o.userData && o.userData.noBatch) return;
                if (!isVisibleChain(o)) return;
                before++;
                if (!g.boundingSphere) g.computeBoundingSphere();
                v.copy(g.boundingSphere.center).applyMatrix4(o.matrixWorld);
                const attrs = Object.keys(g.attributes).filter(k => k === 'position' || k === 'normal' || k === 'uv').sort().join(',');
                if (attrs.indexOf('normal') === -1) return;
                const key = o.material.uuid + '|' + attrs + '|' + (o.castShadow ? 1 : 0) + (o.receiveShadow ? 1 : 0) + '|' + Math.floor(v.x / CHUNK) + ',' + Math.floor(v.z / CHUNK);
                let list = groups.get(key);
                if (!list) { list = []; groups.set(key, list); }
                list.push(o);
            });
        }
        let merged = 0, removed = 0;
        for (const [key, list] of groups) {
            if (list.length < 2) continue;
            const hasUv = key.split('|')[1].indexOf('uv') !== -1;
            // split into <=65k vertex batches
            let batch = [], verts = 0;
            const flush = () => {
                if (batch.length < 2) { batch = []; verts = 0; return; }
                const pos = new Float32Array(verts * 3);
                const nor = new Float32Array(verts * 3);
                const uv = hasUv ? new Float32Array(verts * 2) : null;
                let idxCount = 0;
                for (const o of batch) idxCount += o.geometry.index ? o.geometry.index.count : o.geometry.attributes.position.count;
                const index = verts > 65535 ? new Uint32Array(idxCount) : new Uint16Array(idxCount);
                let vo = 0, io = 0;
                for (const o of batch) {
                    const g = o.geometry;
                    const P = g.attributes.position, N = g.attributes.normal, U = g.attributes.uv;
                    nm.getNormalMatrix(o.matrixWorld);
                    const flip = o.matrixWorld.determinant() < 0;
                    for (let i = 0; i < P.count; i++) {
                        v.set(P.getX(i), P.getY(i), P.getZ(i)).applyMatrix4(o.matrixWorld);
                        pos[(vo + i) * 3] = v.x; pos[(vo + i) * 3 + 1] = v.y; pos[(vo + i) * 3 + 2] = v.z;
                        v.set(N.getX(i), N.getY(i), N.getZ(i)).applyMatrix3(nm).normalize();
                        nor[(vo + i) * 3] = v.x; nor[(vo + i) * 3 + 1] = v.y; nor[(vo + i) * 3 + 2] = v.z;
                        if (uv) { uv[(vo + i) * 2] = U.getX(i); uv[(vo + i) * 2 + 1] = U.getY(i); }
                    }
                    if (g.index) {
                        const I = g.index;
                        for (let i = 0; i < I.count; i += 3) {
                            const a = I.getX(i) + vo, b = I.getX(i + 1) + vo, c = I.getX(i + 2) + vo;
                            index[io++] = a; index[io++] = flip ? c : b; index[io++] = flip ? b : c;
                        }
                    } else {
                        for (let i = 0; i < P.count; i += 3) {
                            index[io++] = vo + i; index[io++] = vo + (flip ? i + 2 : i + 1); index[io++] = vo + (flip ? i + 1 : i + 2);
                        }
                    }
                    vo += P.count;
                }
                const geom = new THREE.BufferGeometry();
                geom.setAttribute('position', new THREE.BufferAttribute(pos, 3));
                geom.setAttribute('normal', new THREE.BufferAttribute(nor, 3));
                if (uv) geom.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
                geom.setIndex(new THREE.BufferAttribute(index, 1));
                geom.computeBoundingSphere();
                geom.computeBoundingBox();
                const mesh = new THREE.Mesh(geom, batch[0].material);
                mesh.castShadow = batch[0].castShadow;
                mesh.receiveShadow = batch[0].receiveShadow;
                mesh.matrixAutoUpdate = false;
                mesh.name = 'StaticBatch';
                this.scene.add(mesh);
                for (const o of batch) { if (o.parent) o.parent.remove(o); removed++; }
                merged++;
                batch = []; verts = 0;
            };
            for (const o of list) {
                const c = o.geometry.attributes.position.count;
                if (verts + c > 65535 && batch.length) flush();
                batch.push(o); verts += c;
            }
            flush();
        }
        console.log(`[WarLand] Static batching: ${removed} meshes -> ${merged} batches (of ${before} candidates).`);
    }

    initAirdropPlane() {
        this.planeStart = new THREE.Vector3(-480, 195, -480);
        this.planeEnd = new THREE.Vector3(480, 195, 480);
        this.planeFlightDuration = 34.0;
        this.planeTimer = 0;
        this.isPlaneActive = true;

        // Vibrant Multi-Color WarLand Air-Force Tactical Transport Jet
        const plane = new THREE.Group();
        plane.position.copy(this.planeStart);
        this.planePropellers = [];
        this.planeStrobes = [];

        const royalBlueMat = new THREE.MeshStandardMaterial({ color: 0x1D4ED8, roughness: 0.34, metalness: 0.38 });
        const pearlWhiteMat = new THREE.MeshStandardMaterial({ color: 0xF8FAFC, roughness: 0.38, metalness: 0.25 });
        const crimsonMat = new THREE.MeshStandardMaterial({ color: 0xEF4444, roughness: 0.32, metalness: 0.42 });
        const solarGoldMat = new THREE.MeshStandardMaterial({ color: 0xFACC15, roughness: 0.28, metalness: 0.65 });
        const darkMetalMat = new THREE.MeshStandardMaterial({ color: 0x1E293B, roughness: 0.38, metalness: 0.72 });
        const glassMat = new THREE.MeshStandardMaterial({ color: 0x38BDF8, emissive: 0x0284C7, emissiveIntensity: 0.55, roughness: 0.08, metalness: 0.90 });
        const exhaustGlowMat = new THREE.MeshBasicMaterial({ color: 0x38BDF8, transparent: true, opacity: 0.72 });
        const rampGlowMat = new THREE.MeshBasicMaterial({ color: 0xFDE047, transparent: true, opacity: 0.65 });

        // Upper Cobalt Fuselage & Pearl White Lower Belly
        const bodyGeom = new THREE.CylinderGeometry(3.4, 3.1, 38, 18);
        bodyGeom.rotateX(Math.PI / 2);
        const body = new THREE.Mesh(bodyGeom, royalBlueMat);
        plane.add(body);

        const bellyGeom = new THREE.CylinderGeometry(3.44, 3.14, 36.5, 16, 1, false, Math.PI * 0.5, Math.PI);
        bellyGeom.rotateX(Math.PI / 2);
        bellyGeom.rotateZ(Math.PI / 2);
        const belly = new THREE.Mesh(bellyGeom, pearlWhiteMat);
        belly.position.y = -0.05;
        plane.add(belly);

        // Twin Crimson & Solar Gold Tactical Racing Stripes down Fuselage Sides
        for (const sx of [-3.32, 3.32]) {
            const crimsonStripe = new THREE.Mesh(new THREE.BoxGeometry(0.24, 0.85, 34), crimsonMat);
            crimsonStripe.position.set(sx, 0.35, 0);
            plane.add(crimsonStripe);

            const goldStripe = new THREE.Mesh(new THREE.BoxGeometry(0.26, 0.32, 35), solarGoldMat);
            goldStripe.position.set(sx, 0.92, -0.5);
            plane.add(goldStripe);
        }

        // Aerodynamic Nose Cone & Glowing Cyan Cockpit Canopy
        const noseGeom = new THREE.ConeGeometry(3.4, 9.5, 18);
        noseGeom.rotateX(-Math.PI / 2);
        const nose = new THREE.Mesh(noseGeom, crimsonMat);
        nose.position.set(0, -0.1, -23.7);
        plane.add(nose);

        const noseTip = new THREE.Mesh(new THREE.SphereGeometry(0.75, 10, 10), solarGoldMat);
        noseTip.position.set(0, -0.1, -28.2);
        plane.add(noseTip);

        const canopy = new THREE.Mesh(new THREE.SphereGeometry(2.35, 14, 10, 0, Math.PI * 2, 0, Math.PI * 0.48), glassMat);
        canopy.scale.set(1.05, 0.72, 1.85);
        canopy.position.set(0, 1.55, -18.8);
        plane.add(canopy);

        // Illuminated Open Rear Jump Ramp
        const ramp = new THREE.Mesh(new THREE.BoxGeometry(4.2, 0.45, 7.5), darkMetalMat);
        ramp.position.set(0, -1.75, 20.5);
        ramp.rotation.x = 0.28;
        plane.add(ramp);

        const rampBeacon = new THREE.Mesh(new THREE.BoxGeometry(3.6, 1.9, 0.35), rampGlowMat);
        rampBeacon.position.set(0, 0.1, 18.9);
        plane.add(rampBeacon);

        // Swept High-Lift Wings (54m wingspan) with Crimson Wingtips & Gold Racing Bands
        const wingMain = new THREE.Mesh(new THREE.BoxGeometry(50, 0.65, 6.8), pearlWhiteMat);
        wingMain.position.set(0, 1.55, -1.8);
        plane.add(wingMain);

        const wingTopStripe = new THREE.Mesh(new THREE.BoxGeometry(44, 0.14, 1.55), royalBlueMat);
        wingTopStripe.position.set(0, 1.92, -2.5);
        plane.add(wingTopStripe);

        for (const side of [-1, 1]) {
            const tip = new THREE.Mesh(new THREE.BoxGeometry(4.6, 0.72, 6.4), crimsonMat);
            tip.position.set(side * 26.8, 1.68, -1.4);
            plane.add(tip);

            const winglet = new THREE.Mesh(new THREE.BoxGeometry(0.45, 3.2, 4.4), solarGoldMat);
            winglet.position.set(side * 29.0, 3.1, -1.0);
            winglet.rotation.z = side * -0.22;
            plane.add(winglet);

            // Navigation Strobe Light (Red Port / Emerald Starboard)
            const strobeMat = new THREE.MeshBasicMaterial({ color: side < 0 ? 0xEF4444 : 0x22C55E });
            const strobe = new THREE.Mesh(new THREE.SphereGeometry(0.55, 8, 8), strobeMat);
            strobe.position.set(side * 29.1, 4.6, -1.0);
            plane.add(strobe);
            this.planeStrobes.push(strobe);
        }

        // 4 Colorful Turboprop Engine Nacelles with Spinning Quad-Blade Propellers & Turbine Glows
        for (const ex of [-15.5, -7.8, 7.8, 15.5]) {
            const engGeom = new THREE.CylinderGeometry(1.25, 1.15, 6.4, 12);
            engGeom.rotateX(Math.PI / 2);
            const eng = new THREE.Mesh(engGeom, darkMetalMat);
            eng.position.set(ex, 0.55, -3.2);
            plane.add(eng);

            const cowling = new THREE.Mesh(new THREE.CylinderGeometry(1.32, 1.32, 1.3, 12), crimsonMat);
            cowling.rotation.x = Math.PI / 2;
            cowling.position.set(ex, 0.55, -5.8);
            plane.add(cowling);

            // Spinning 4-blade propeller group + translucent motion disc
            const propGroup = new THREE.Group();
            propGroup.position.set(ex, 0.55, -6.65);

            const spinner = new THREE.Mesh(new THREE.ConeGeometry(0.55, 1.3, 10), solarGoldMat);
            spinner.rotation.x = -Math.PI / 2;
            propGroup.add(spinner);

            for (let b = 0; b < 4; b++) {
                const blade = new THREE.Mesh(new THREE.BoxGeometry(0.32, 4.7, 0.08), darkMetalMat);
                blade.rotation.z = (b * Math.PI) / 4;
                propGroup.add(blade);
            }
            const disc = new THREE.Mesh(
                new THREE.CircleGeometry(2.55, 14),
                new THREE.MeshBasicMaterial({ color: 0xBAE6FD, transparent: true, opacity: 0.30, side: THREE.DoubleSide })
            );
            propGroup.add(disc);
            plane.add(propGroup);
            this.planePropellers.push(propGroup);

            // Glowing Cyan Jet Exhaust Plume behind engine pod
            const exhaust = new THREE.Mesh(new THREE.ConeGeometry(0.85, 3.2, 10), exhaustGlowMat);
            exhaust.rotation.x = Math.PI / 2;
            exhaust.position.set(ex, 0.55, 1.6);
            plane.add(exhaust);
        }

        // Bold Vertical Tail Fin with Solar Gold Chevron & Crimson Top Stabilizer
        const tail = new THREE.Mesh(new THREE.BoxGeometry(0.65, 11.5, 7.6), royalBlueMat);
        tail.position.set(0, 6.8, 16.0);
        plane.add(tail);

        const tailGoldBand = new THREE.Mesh(new THREE.BoxGeometry(0.76, 2.2, 7.2), solarGoldMat);
        tailGoldBand.position.set(0, 8.2, 16.0);
        plane.add(tailGoldBand);

        const tailTop = new THREE.Mesh(new THREE.BoxGeometry(0.72, 2.2, 6.8), crimsonMat);
        tailTop.position.set(0, 11.4, 16.2);
        plane.add(tailTop);

        const hTail = new THREE.Mesh(new THREE.BoxGeometry(19.5, 0.5, 4.6), pearlWhiteMat);
        hTail.position.set(0, 11.8, 17.2);
        plane.add(hTail);

        const dir = new THREE.Vector3().subVectors(this.planeEnd, this.planeStart).normalize();
        plane.rotation.y = Math.atan2(dir.x, dir.z) + Math.PI;

        this.scene.add(plane);
        this.airdropPlane = plane;

        // Show HUD Flight Banner
        const planeHud = document.getElementById('planeFlightHud');
        if (planeHud) planeHud.classList.remove('hidden');

        // Bind Jump Button
        document.getElementById('btnPlaneJump')?.addEventListener('click', () => {
            if (this.player && this.player.inPlane) {
                this.player.ejectFromPlane();
            }
        });

        document.getElementById('btnDeployChute')?.addEventListener('click', () => {
            if (this.player && this.player.isSkydiving && !this.player.isParachuteOpen) {
                this.player.deployParachute();
            }
        });
    }

    initSafeZoneVisuals() {
        // Procedural electric-cyan storm energy grid texture (lightweight 128x128 canvas)
        const canvas = document.createElement('canvas');
        canvas.width = 128;
        canvas.height = 128;
        const ctx = canvas.getContext('2d');
        const grad = ctx.createLinearGradient(0, 0, 0, 128);
        grad.addColorStop(0.0, 'rgba(14, 165, 233, 0.04)');
        grad.addColorStop(0.45, 'rgba(56, 189, 248, 0.28)');
        grad.addColorStop(0.85, 'rgba(37, 99, 235, 0.56)');
        grad.addColorStop(1.0, 'rgba(125, 211, 252, 0.88)');
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, 128, 128);

        ctx.strokeStyle = 'rgba(186, 230, 253, 0.42)';
        ctx.lineWidth = 1.5;
        for (let x = 0; x < 128; x += 32) {
            ctx.beginPath();
            ctx.moveTo(x, 0);
            ctx.lineTo(x, 128);
            ctx.stroke();
        }
        for (let y = 0; y < 128; y += 24) {
            ctx.beginPath();
            ctx.moveTo(0, y);
            ctx.lineTo(128, y);
            ctx.stroke();
        }

        const wallTex = new THREE.CanvasTexture(canvas);
        wallTex.wrapS = THREE.RepeatWrapping;
        wallTex.wrapT = THREE.RepeatWrapping;
        wallTex.repeat.set(36, 3);
        this.safeZoneWallTex = wallTex;

        const wallGeom = new THREE.CylinderGeometry(1, 1, 210, 56, 1, true);
        const wallMat = new THREE.MeshBasicMaterial({
            map: wallTex,
            color: 0x38BDF8,
            transparent: true,
            opacity: 0.3,
            side: THREE.DoubleSide,
            depthWrite: false,
            blending: THREE.AdditiveBlending
        });
        const wallMesh = new THREE.Mesh(wallGeom, wallMat);
        wallMesh.position.set(this.safeZoneCenter.x, 102, this.safeZoneCenter.y);
        wallMesh.scale.set(this.safeZoneRadius, 1, this.safeZoneRadius);
        wallMesh.renderOrder = 5;
        this.scene.add(wallMesh);
        this.safeZoneWallMesh = wallMesh;

        // Crisp neon perimeter ring on terrain
        const ringGeom = new THREE.RingGeometry(0.988, 1.0, 72);
        const ringMat = new THREE.MeshBasicMaterial({
            color: 0x7DD3FC,
            transparent: true,
            opacity: 0.85,
            side: THREE.DoubleSide,
            depthWrite: false
        });
        const ringMesh = new THREE.Mesh(ringGeom, ringMat);
        ringMesh.rotation.x = -Math.PI / 2;
        ringMesh.position.set(this.safeZoneCenter.x, 0.22, this.safeZoneCenter.y);
        ringMesh.scale.set(this.safeZoneRadius, this.safeZoneRadius, 1);
        this.scene.add(ringMesh);
        this.safeZoneGroundRing = ringMesh;
    }

    _publishSafeZoneState(playerOutside, distToSafeEdge) {
        window.safeZoneState = {
            active: this.isZoneActive,
            phase: Math.min(this.safeZonePhaseIdx + 1, this.safeZonePhases.length),
            totalPhases: this.safeZonePhases.length,
            state: this.safeZoneState,
            timeRemaining: this.safeZoneTimer,
            currentX: this.safeZoneCenter.x,
            currentZ: this.safeZoneCenter.y,
            currentRadius: this.safeZoneRadius,
            nextX: this.nextSafeZoneCenter.x,
            nextZ: this.nextSafeZoneCenter.y,
            nextRadius: this.nextSafeZoneRadius,
            damagePerSec: this.safeZoneDps,
            playerOutside: !!playerOutside,
            distToSafeEdge: distToSafeEdge || 0
        };
    }

    updateSafeZone(dt) {
        if (!this.isZoneActive) return;

        // Delay Safe Zone countdown until player ejects from airplane (plenty of time to loot & battle!)
        const phase = this.safeZonePhases[this.safeZonePhaseIdx] || this.safeZonePhases[this.safeZonePhases.length - 1];
        this.safeZoneDps = phase.dps;
        const zoneClockRunning = !(this.player && this.player.inPlane);

        if (this.safeZoneState === 'WAITING' && zoneClockRunning) {
            this.safeZoneTimer -= dt;
            if (this.safeZoneTimer <= 0) {
                this.safeZoneState = 'SHRINKING';
                this.safeZoneTimer = phase.shrinkSec;
                this.safeZoneStartRadius = this.safeZoneRadius;
                this.safeZoneStartCenter.copy(this.safeZoneCenter);
                if (this.hud && typeof this.hud.showZoneAlertToast === 'function') {
                    this.hud.showZoneAlertToast(`⚡ SAFE ZONE PHASE ${this.safeZonePhaseIdx + 1} IS SHRINKING!`);
                }
                if (window.soundEngine && typeof window.soundEngine.playZoneShrinkAlert === 'function') {
                    window.soundEngine.playZoneShrinkAlert();
                }
            }
        } else if (this.safeZoneState === 'SHRINKING') {
            this.safeZoneTimer -= dt;
            const t = Math.min(1.0, Math.max(0.0, 1.0 - (this.safeZoneTimer / Math.max(1, phase.shrinkSec))));
            this.safeZoneRadius = THREE.MathUtils.lerp(this.safeZoneStartRadius, this.nextSafeZoneRadius, t);
            this.safeZoneCenter.lerpVectors(this.safeZoneStartCenter, this.nextSafeZoneCenter, t);

            if (this.safeZoneTimer <= 0) {
                this.safeZoneRadius = this.nextSafeZoneRadius;
                this.safeZoneCenter.copy(this.nextSafeZoneCenter);
                if (this.safeZonePhaseIdx + 1 < this.safeZonePhases.length) {
                    this.safeZonePhaseIdx++;
                    const nextP = this.safeZonePhases[this.safeZonePhaseIdx];
                    this.safeZoneState = 'WAITING';
                    this.safeZoneTimer = nextP.waitSec;
                    this.nextSafeZoneRadius = nextP.targetRadius;
                    const pull = 0.55 + (this.safeZonePhaseIdx / this.safeZonePhases.length) * 0.45;
                    this.nextSafeZoneCenter.lerpVectors(this.safeZoneCenter, this.safeZoneFinalCenter, Math.min(1, pull));
                    if (this.hud && typeof this.hud.showZoneAlertToast === 'function') {
                        this.hud.showZoneAlertToast(`🎯 NEW SAFE ZONE MARKED • PHASE ${this.safeZonePhaseIdx + 1}`);
                    }
                } else {
                    // Lock permanently at the playable minimap-sized 34m Final Showdown circle!
                    this.safeZoneState = 'FINAL';
                    this.safeZoneTimer = 0;
                    if (this.hud && typeof this.hud.showZoneAlertToast === 'function') {
                        this.hud.showZoneAlertToast(`🏆 FINAL SAFE ZONE LOCKED (${Math.round(this.safeZoneRadius)}m) — FIGHT!`);
                    }
                }
            }
        }

        // Animate 3D Storm Energy Cylinder & Terrain Ring
        if (this.safeZoneWallMesh) {
            const r = Math.max(4, this.safeZoneRadius);
            this.safeZoneWallMesh.position.set(this.safeZoneCenter.x, 102, this.safeZoneCenter.y);
            this.safeZoneWallMesh.scale.set(r, 1, r);
            if (this.safeZoneWallTex) {
                this.safeZoneWallTex.offset.y = (this.safeZoneWallTex.offset.y + dt * 0.14) % 1;
                this.safeZoneWallTex.offset.x = (this.safeZoneWallTex.offset.x + dt * 0.025) % 1;
            }
            const pulse = 0.36 + Math.sin(performance.now() * 0.004) * 0.08;
            this.safeZoneWallMesh.material.opacity = this.safeZoneState === 'SHRINKING' ? pulse + 0.1 : pulse;
        }
        if (this.safeZoneGroundRing) {
            const r = Math.max(4, this.safeZoneRadius);
            this.safeZoneGroundRing.position.set(this.safeZoneCenter.x, 0.22, this.safeZoneCenter.y);
            this.safeZoneGroundRing.scale.set(r, r, 1);
        }

        // Check Player Outside Zone & Apply Storm Damage (only after player has landed)
        let playerOutside = false;
        let distToSafeEdge = 0;
        if (this.player && this.player.isAlive && !this.player.inPlane && !this.player.isSkydiving) {
            const distFromZone = Math.hypot(
                this.player.position.x - this.safeZoneCenter.x,
                this.player.position.z - this.safeZoneCenter.y
            );
            if (distFromZone > this.safeZoneRadius) {
                playerOutside = true;
                distToSafeEdge = distFromZone - this.safeZoneRadius;
                this.player.takeDamage(this.safeZoneDps * dt);
                this._stormPulseAccum += dt;
                if (this._stormPulseAccum >= 1.35) {
                    this._stormPulseAccum = 0;
                    if (window.soundEngine && typeof window.soundEngine.playStormWarningTick === 'function') {
                        window.soundEngine.playStormWarningTick();
                    }
                }
            } else {
                this._stormPulseAccum = 0;
            }
        }

        // Apply Storm Damage to Bots outside Safe Zone so stragglers are eliminated naturally
        if (this.botManager && this.botManager.bots) {
            const botDps = this.safeZoneDps * 0.85 * dt;
            for (const bot of this.botManager.bots) {
                if (!bot.isAlive || bot.inPlane || bot.isSkydiving) continue;
                const d = Math.hypot(bot.position.x - this.safeZoneCenter.x, bot.position.z - this.safeZoneCenter.y);
                if (d > this.safeZoneRadius) {
                    bot.takeDamage(botDps, 'Safe Zone', 'STORM');
                }
            }
        }

        this._publishSafeZoneState(playerOutside, distToSafeEdge);

        // Refresh Safe Zone HUD smoothly (~5Hz to keep DOM super lightweight)
        this._zoneHudAccum += dt;
        if (this._zoneHudAccum >= 0.2) {
            this._zoneHudAccum = 0;
            if (this.hud && typeof this.hud.updateSafeZoneUi === 'function') {
                this.hud.updateSafeZoneUi(window.safeZoneState);
            }
        }
    }

    spawnInitialLoot() {
        // Spawn Ground Weapons, Armor & Medkits across all 520m districts & enterable interiors/rooftops
        const lootSpawns = [
            // Central Crossroads Enterable Villa (38, -38) & Townhouse (-42, -44)
            { t: 'GUN_AK47',   p: new THREE.Vector3(38, 4.2, -38) },     // Villa 2nd floor
            { t: 'GUN_AWM',    p: new THREE.Vector3(38, 8.0, -38) },     // Villa Rooftop
            { t: 'MEDKIT',     p: new THREE.Vector3(36, 0.4, -36) },     // Villa Living room
            { t: 'ARMOR',      p: new THREE.Vector3(-42, 4.2, -44) },    // Townhouse 2nd floor
            { t: 'GUN_DEAGLE', p: new THREE.Vector3(-42, 8.0, -44) },    // Townhouse 3rd floor
            { t: 'GUN_SPAS12', p: new THREE.Vector3(-42, 11.8, -44) },   // Townhouse Rooftop
            { t: 'GUN_AK47',   p: new THREE.Vector3(42, 0.4, 44) },      // Central Barracks
            { t: 'MEDKIT',     p: new THREE.Vector3(-42, 0.4, 42) },     // SW Crossroads Villa

            // Center Town Square & Roads
            { t: 'GUN_AK47',   p: new THREE.Vector3(8, 0.4, 8) },
            { t: 'GUN_DEAGLE', p: new THREE.Vector3(-8, 0.4, 12) },
            { t: 'GUN_SPAS12', p: new THREE.Vector3(12, 0.4, -15) },
            { t: 'AMMO',       p: new THREE.Vector3(10, 0.4, 10) },
            { t: 'ARMOR',      p: new THREE.Vector3(0, 0.4, 0) },

            // 4-Story Tactical Towers Loot (Ground, Floor 2, Floor 3, Floor 4 & Rooftop Chad!)
            { t: 'GUN_AK47',   p: new THREE.Vector3(44, 0.4, -94) },
            { t: 'ARMOR',      p: new THREE.Vector3(44, 4.2, -94) },
            { t: 'GLOO_WALL',  p: new THREE.Vector3(44, 8.0, -94) },
            { t: 'MEDKIT',     p: new THREE.Vector3(44, 11.8, -94) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(44, 15.6, -94) },
            { t: 'GUN_SPAS12', p: new THREE.Vector3(-44, 4.2, -108) },
            { t: 'GUN_AK47',   p: new THREE.Vector3(-44, 11.8, -108) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(-44, 15.6, -108) },
            { t: 'ARMOR',      p: new THREE.Vector3(38, 8.0, 92) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(38, 15.6, 92) },
            { t: 'GLOO_WALL',  p: new THREE.Vector3(-40, 8.0, 108) },
            { t: 'GUN_AK47',   p: new THREE.Vector3(-40, 15.6, 108) },

            // North Hills Compound
            { t: 'GUN_AK47',   p: new THREE.Vector3(-42, 4.2, -180) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(40, 11.8, -195) },
            { t: 'ARMOR',      p: new THREE.Vector3(-38, 0.4, -275) },
            { t: 'MEDKIT',     p: new THREE.Vector3(42, 4.2, -285) },

            // West Downtown Commercial Blocks
            { t: 'GUN_AK47',   p: new THREE.Vector3(-185, 0.4, -55) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(-185, 0.4, -140) },
            { t: 'GUN_SPAS12', p: new THREE.Vector3(-185, 0.4, 65) },
            { t: 'AMMO',       p: new THREE.Vector3(-140, 0.4, -140) },
            { t: 'MEDKIT',     p: new THREE.Vector3(-245, 0.4, -140) },
            { t: 'ARMOR',      p: new THREE.Vector3(-185, 0.4, -210) },

            // North-East Modern Residential Suburb
            { t: 'GUN_AK47',   p: new THREE.Vector3(165, 0.4, -62) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(165, 0.4, -170) },
            { t: 'GUN_DEAGLE', p: new THREE.Vector3(115, 0.4, -170) },
            { t: 'GUN_SPAS12', p: new THREE.Vector3(230, 0.4, -170) },
            { t: 'MEDKIT',     p: new THREE.Vector3(165, 0.4, -240) },
            { t: 'ARMOR',      p: new THREE.Vector3(230, 0.4, -90) },

            // South-Central Garrison & Industrial Power Plant
            { t: 'GUN_SPAS12', p: new THREE.Vector3(-72, 4.2, 95) },
            { t: 'GUN_AK47',   p: new THREE.Vector3(-65, 0.4, 155) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(48, 11.8, 135) },
            { t: 'ARMOR',      p: new THREE.Vector3(-35, 0.4, 240) },
            { t: 'AMMO',       p: new THREE.Vector3(-95, 0.4, 240) },

            // East Airbase Hangars & Runway
            { t: 'MEDKIT',     p: new THREE.Vector3(198, 0.4, 105) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(198, 0.4, 225) },
            { t: 'GUN_AK47',   p: new THREE.Vector3(245, 0.4, 125) }, // Next to McLaren on runway!
            { t: 'AMMO',       p: new THREE.Vector3(248, 0.4, 130) },

            // Watchtower Sniper Posts (Top Deck Y = 12.4)
            { t: 'GUN_AWM',    p: new THREE.Vector3(0, 12.4, -340) },
            { t: 'AMMO',       p: new THREE.Vector3(-210, 12.4, 245) },
            { t: 'MEDKIT',     p: new THREE.Vector3(155, 12.4, 295) },
            { t: 'GUN_AWM',    p: new THREE.Vector3(-330, 12.4, 0) }
        ];

        lootSpawns.forEach(item => {
            this.lootManager.spawnGroundItem(item.t, item.p);
        });

        // Spawn Free Fire Gloo Wall Pickups
        const glooSpawns = [
            new THREE.Vector3(6, 0.4, 6),
            new THREE.Vector3(-35, 0.4, -30),
            new THREE.Vector3(55, 0.4, 35),
            new THREE.Vector3(165, 0.4, -110),
            new THREE.Vector3(-185, 0.4, -80),
            new THREE.Vector3(198, 0.4, 165)
        ];
        glooSpawns.forEach(pos => {
            this.lootManager.spawnGroundItem('GLOO_WALL', pos);
        });

        // Spawn Ground Grenades across key tactical positions
        const grenadeSpawns = [
            new THREE.Vector3(12, 0.4, 18),
            new THREE.Vector3(-15, 0.4, 25),
            new THREE.Vector3(38, 4.2, -36),   // Central Villa 2nd floor
            new THREE.Vector3(-42, 4.2, -42),  // Townhouse 2nd floor
            new THREE.Vector3(-65, 0.4, 150),  // South Barracks
            new THREE.Vector3(198, 0.4, 110),  // Hangar interior
            new THREE.Vector3(165, 0.4, -155)  // NE Suburb
        ];
        grenadeSpawns.forEach(pos => {
            this.lootManager.spawnGroundItem('GRENADE', pos);
        });

        // Spawn Supply Lootboxes (Tactical Crates) across compounds, plazas & strategic checkpoints
        const lootboxSpawns = [
            new THREE.Vector3(6, 0.28, -14),
            new THREE.Vector3(-18, 0.28, 16),
            new THREE.Vector3(34, 0.35, -34),
            new THREE.Vector3(-38, 0.35, -40),
            new THREE.Vector3(46, 0.35, 42),
            new THREE.Vector3(-44, 0.35, 40),
            new THREE.Vector3(165, 0.28, -90),
            new THREE.Vector3(165, 0.28, -195),
            new THREE.Vector3(-185, 0.28, -95),
            new THREE.Vector3(-185, 0.28, 15),
            new THREE.Vector3(0, 0.28, -145),
            new THREE.Vector3(0, 0.28, 130),
            new THREE.Vector3(198, 0.35, 165),
            new THREE.Vector3(-90, 0.28, 180),
            new THREE.Vector3(95, 0.28, 125),
            new THREE.Vector3(245, 0.28, -155)
        ];
        lootboxSpawns.forEach(pos => {
            this.lootManager.spawnGroundItem('LOOT_BOX', pos);
        });

        // Populate EVERY Enterable House, Villa, Townhouse & 4-Story Tower floor/rooftop with rich varied loot!
        const roomLootCycle = [
            'GUN_AK47', 'AMMO', 'GRENADE', 'MEDKIT', 'GUN_SPAS12',
            'ARMOR', 'GLOO_WALL', 'GUN_DEAGLE', 'AMMO', 'LOOT_BOX', 'GUN_AWM', 'GRENADE'
        ];
        const roomStride = this.isMobileWebView ? 3 : 2;
        if (this.map && Array.isArray(this.map.enterableRoomSpawns)) {
            this.map.enterableRoomSpawns.forEach((pt, idx) => {
                if (idx % roomStride === 0 || (!this.isMobileWebView && pt.y > 7.0)) {
                    const lootType = roomLootCycle[idx % roomLootCycle.length];
                    this.lootManager.spawnGroundItem(lootType, new THREE.Vector3(pt.x, pt.y, pt.z));
                    if (lootType.startsWith('GUN_')) {
                        this.lootManager.spawnGroundItem('AMMO', new THREE.Vector3(pt.x + 1.15, pt.y, pt.z + 0.45));
                    }
                }
            });
        }

        // Scatter Extra Outdoor Roadside & Field Loot (Guns, Ammo, Grenades, Medkits, Gloo Walls)
        const fieldLootPool = ['GUN_AK47', 'AMMO', 'GRENADE', 'MEDKIT', 'GLOO_WALL', 'ARMOR', 'GUN_SPAS12', 'GUN_DEAGLE', 'AMMO', 'LOOT_BOX'];
        let seed = 4242;
        const nextRand = () => {
            seed = (seed * 1664525 + 1013904223) % 4294967296;
            return seed / 4294967296;
        };
        const maxScatter = this.isMobileWebView ? 18 : 36;
        let scattered = 0;
        for (let attempt = 0; attempt < 90 && scattered < maxScatter; attempt++) {
            const ang = nextRand() * Math.PI * 2;
            const r = 22 + nextRand() * 340;
            const lx = Math.cos(ang) * r;
            const lz = Math.sin(ang) * r;
            if (this.map && typeof this.map.isClearForProp === 'function' && !this.map.isClearForProp(lx, lz, 2.2)) {
                continue;
            }
            const t = fieldLootPool[scattered % fieldLootPool.length];
            this.lootManager.spawnGroundItem(t, new THREE.Vector3(lx, 0.32, lz));
            scattered++;
        }

        // Spawn Initial Parachuting Airdrop Crate matching the roadside beam
        this.lootManager.spawnAirdrop(new THREE.Vector3(18, 0.7, -24));
    }

    initMinimap() {
        this.minimapCanvas = document.getElementById('minimapCanvas');
        if (this.minimapCanvas) {
            this.minimapCtx = this.minimapCanvas.getContext('2d');
        }
    }

    throwGrenade() {
        if (!this.player || !this.inventory || this.inventory.grenadeCount <= 0) return;
        this.inventory.grenadeCount--;
        if (this.hud) this.hud.updateGrenadeUi(this.inventory.grenadeCount);
        if (typeof this.player.onThrowGrenade === 'function') {
            this.player.onThrowGrenade();
        }

        const startPos = this.player.position.clone();
        startPos.y += 1.6;

        // Throw direction along camera view
        const dir = new THREE.Vector3(
            -Math.sin(this.player.rotationY),
            Math.tan(-this.player.pitch) + 0.35, // arc upward
            -Math.cos(this.player.rotationY)
        ).normalize();

        const velocity = dir.multiplyScalar(22);
        const grenade = new ActiveGrenade(this.scene, startPos, velocity);
        this.activeGrenades.push(grenade);

        if (window.soundEngine) window.soundEngine.playReload();
    }

    rayIntersectsAABB(orig, dir, min, max, maxDist = Infinity) {
        let tmin = (min.x - orig.x) / (dir.x || 1e-6);
        let tmax = (max.x - orig.x) / (dir.x || 1e-6);
        if (tmin > tmax) [tmin, tmax] = [tmax, tmin];

        let tymin = (min.y - orig.y) / (dir.y || 1e-6);
        let tymax = (max.y - orig.y) / (dir.y || 1e-6);
        if (tymin > tymax) [tymin, tymax] = [tymax, tymin];

        if ((tmin > tymax) || (tymin > tmax)) return null;
        if (tymin > tmin) tmin = tymin;
        if (tymax < tmax) tmax = tymax;

        let tzmin = (min.z - orig.z) / (dir.z || 1e-6);
        let tzmax = (max.z - orig.z) / (dir.z || 1e-6);
        if (tzmin > tzmax) [tzmin, tzmax] = [tzmax, tzmin];

        if ((tmin > tzmax) || (tzmin > tmax)) return null;
        if (tzmin > tmin) tmin = tzmin;
        if (tzmax < tmax) tmax = tzmax;

        if (tmin < 0) {
            if (tmax < 0) return null;
            tmin = tmax;
        }
        return (tmin <= maxDist) ? tmin : null;
    }

    _getSharedColorMat(colorHex) {
        if (!this._sharedColorMats.has(colorHex)) {
            this._sharedColorMats.set(colorHex, new THREE.MeshBasicMaterial({ color: colorHex }));
        }
        return this._sharedColorMats.get(colorHex);
    }

    _getSharedTracerMat(colorHex) {
        if (!this._sharedTracerMats.has(colorHex)) {
            this._sharedTracerMats.set(colorHex, new THREE.LineBasicMaterial({ color: colorHex, linewidth: 2 }));
        }
        return this._sharedTracerMats.get(colorHex);
    }

    spawnImpactSparks(pos, colorHex = 0xF59E0B) {
        const mat = this._getSharedColorMat(colorHex);
        for (let i = 0; i < 6; i++) {
            const spark = new THREE.Mesh(this._sharedSparkGeom, mat);
            spark.position.copy(pos);
            const vel = new THREE.Vector3(
                (Math.random() - 0.5) * 4,
                Math.random() * 3 + 1,
                (Math.random() - 0.5) * 4
            );
            this.scene.add(spark);
            this.explosionParticles.push({ mesh: spark, vel: vel, life: 0.25, maxLife: 0.25, sharedResources: true });
        }
    }

    fireActiveWeapon() {
        if (!this.player || !this.player.isAlive || this.player.inPlane || this.player.isSkydiving) return;
        const weapon = this.inventory.getActiveWeapon();
        if (!weapon) return;

        // Fists Melee Punch Attack
        if (weapon.isMelee) {
            this.player.onPunchTriggered();
            return;
        }

        if (this.inventory.isReloading) return;

        const now = performance.now() * 0.001;
        if (now - this.inventory.lastFireTime < weapon.fireRate) return;
        if (weapon.ammoInMag <= 0) {
            this.inventory.startReload();
            return;
        }

        weapon.ammoInMag--;
        this.inventory.lastFireTime = now;
        this.hud.updateWeaponUi();
        if (typeof this.player.onFireTriggered === 'function') {
            this.player.onFireTriggered();
        }

        // Audio Trigger
        if (window.soundEngine && typeof window.soundEngine[weapon.sound] === 'function') {
            window.soundEngine[weapon.sound]();
        }

        // Notify nearby Bots about gunshot sound
        this.botManager.notifyGunshot(this.player.position);

        this._fireBallistics(weapon);
    }

    // Ray vs. vertical character capsule. Returns {t, y} (distance along ray & hit height) or null.
    _rayCapsule(o, d, feet, radius, maxT, bottom = 0.1, top = 1.78) {
        // Closest points between ray P(t)=o+d t and segment Q(s)=feet+(0,y,0), y in [bottom, top]
        const wx = o.x - feet.x, wy = o.y - (feet.y + bottom), wz = o.z - feet.z;
        const segLen = top - bottom;
        const b = d.y;               // d . u  (u = +Y)
        const dd = d.x * wx + d.y * wy + d.z * wz;
        const e = wy;                // u . w
        const denom = 1 - b * b;
        let t, sN;
        if (denom < 1e-6) { t = 0; sN = e; }
        else { t = (b * e - dd) / denom; sN = (e - b * dd) / denom; }
        if (sN < 0) sN = 0; else if (sN > segLen) sN = segLen;
        t = d.x * (feet.x - o.x) + d.y * (feet.y + bottom + sN - o.y) + d.z * (feet.z - o.z);
        if (t < 0 || t > maxT) return null;
        const px = o.x + d.x * t - feet.x;
        const py = o.y + d.y * t - (feet.y + bottom + sN);
        const pz = o.z + d.z * t - feet.z;
        const r = (sN > segLen - 0.32) ? radius * 0.75 : radius; // slimmer head
        if (px * px + py * py + pz * pz > r * r) return null;
        return { t, y: feet.y + bottom + sN };
    }

    // Where the crosshair (screen centre) is pointing in the world
    _computeAimPoint(range, out) {
        const cam = this.camera;
        if (!this._aimDir) { this._aimDir = new THREE.Vector3(); this._aimOrig = new THREE.Vector3(); }
        cam.getWorldDirection(this._aimDir);
        // start the camera ray just in front of the player so walls behind us never block aiming
        const toPlayer = this._tmpV1 || (this._tmpV1 = new THREE.Vector3());
        toPlayer.copy(this.player.position).sub(cam.position);
        const skip = Math.max(0.2, toPlayer.dot(this._aimDir) - 0.3);
        this._aimOrig.copy(cam.position).addScaledVector(this._aimDir, skip);
        let best = range;
        const hit = this.map.raycast(this._aimOrig, this._aimDir, range);
        if (hit) best = hit.dist;
        for (const bot of this.botManager.bots) {
            if (!bot.isAlive || bot.inPlane || bot.isSkydiving) continue;
            const h = this._rayCapsule(this._aimOrig, this._aimDir, bot.position, 0.5, best);
            if (h && h.t < best) best = h.t;
        }
        return out.copy(this._aimOrig).addScaledVector(this._aimDir, best);
    }

    _fireBallistics(weapon) {
        const p = this.player;
        const origin = new THREE.Vector3(p.position.x, p.position.y + Math.max(0.45, p.cameraHeightOffset - 0.12), p.position.z);
        const aimPoint = this._computeAimPoint(weapon.range, new THREE.Vector3());
        const baseDir = new THREE.Vector3().subVectors(aimPoint, origin);
        if (baseDir.lengthSq() < 1e-6) this.camera.getWorldDirection(baseDir);
        baseDir.normalize();

        // Spread: tighter when aiming / crouching, wider while running or airborne
        const moving = Math.hypot(p.velocity.x, p.velocity.z) > 1.0;
        let spreadMul = 1.0;
        if (this.hud.isAiming) spreadMul *= 0.4;
        if (p.posture === 'CROUCH') spreadMul *= 0.75;
        if (p.posture === 'PRONE') spreadMul *= 0.55;
        if (moving) spreadMul *= 1.6;
        if (!p.isGrounded) spreadMul *= 2.2;
        const spread = (weapon.spread || 0) * spreadMul;

        const pellets = Math.max(1, weapon.pellets || 1);
        const damagedBots = new Map();
        let tracerBudget = pellets > 1 ? 3 : 1;
        for (let k = 0; k < pellets; k++) {
            const dir = baseDir.clone();
            if (spread > 0) {
                dir.x += (Math.random() - 0.5) * spread * 2;
                dir.y += (Math.random() - 0.5) * spread * 2;
                dir.z += (Math.random() - 0.5) * spread * 2;
                dir.normalize();
            }
            const wallHit = this.map.raycast(origin, dir, weapon.range);
            let blockDist = wallHit ? wallHit.dist : weapon.range;

            let hitBot = null, hitT = blockDist, hitY = 0;
            for (const bot of this.botManager.bots) {
                if (!bot.isAlive || bot.inPlane || bot.isSkydiving) continue;
                const h = this._rayCapsule(origin, dir, bot.position, 0.48, hitT);
                if (h && h.t < hitT) { hitT = h.t; hitBot = bot; hitY = h.y; }
            }

            const end = origin.clone().addScaledVector(dir, hitBot ? hitT : blockDist);
            if (hitBot) {
                const isHeadshot = (hitY - hitBot.position.y) > 1.48;
                // damage falloff beyond 60% of the weapon's range
                const falloff = hitT > weapon.range * 0.6 ? Math.max(0.55, 1 - (hitT - weapon.range * 0.6) / (weapon.range * 0.8)) : 1;
                const dmg = (isHeadshot ? weapon.damage * weapon.headshotMultiplier : weapon.damage) * falloff;
                const prev = damagedBots.get(hitBot) || { dmg: 0, head: false };
                prev.dmg += dmg; prev.head = prev.head || isHeadshot;
                damagedBots.set(hitBot, prev);
                this.spawnImpactSparks(end, isHeadshot ? 0xEF4444 : 0xF87171);
            } else if (wallHit && wallHit.dist <= weapon.range) {
                const col = wallHit.collider;
                if (col && col.gloo && !col.gloo.isDestroyed) {
                    col.gloo.takeDamage(weapon.damage);
                    this.spawnImpactSparks(end, 0x38BDF8);
                } else {
                    this.spawnImpactSparks(end, 0x94A3B8);
                }
            }
            if (tracerBudget-- > 0) {
                this.spawnBulletTracer(origin, end, hitBot ? 0xFDE047 : (weapon.colorHex || 0xFDE047));
            }
        }

        for (const [bot, info] of damagedBots) {
            bot.takeDamage(info.dmg, window.playerIgn || "You", weapon.id);
            if (this.hud && typeof this.hud.showHitMarker === 'function') {
                try { this.hud.showHitMarker(info.head, !bot.isAlive); } catch (_) {}
            }
            if (window.soundEngine && typeof window.soundEngine.playHitMarker === 'function') {
                try { window.soundEngine.playHitMarker(info.head); } catch (_) {}
            }
        }
    }

    spawnBulletTracer(start, end, colorHex = 0xFDE047) {
        const geom = new THREE.BufferGeometry().setFromPoints([start, end]);
        const mat = this._getSharedTracerMat(colorHex);
        const line = new THREE.Line(geom, mat);
        this.scene.add(line);
        this.bulletTracers.push({ line: line, life: 0.08 });
    }

    spawnExplosionEffect(pos) {
        // 1. Expanding High-Heat Fireball Dome (reuses shared SphereGeometry!)
        const fireballMat = new THREE.MeshBasicMaterial({
            color: 0xF59E0B,
            transparent: true,
            opacity: 0.95
        });
        const fireball = new THREE.Mesh(this._sharedFireballGeom, fireballMat);
        fireball.position.copy(pos);
        this.scene.add(fireball);

        // 2. Expanding Ground Shockwave Blast Ring (reuses shared RingGeometry!)
        const ringMat = new THREE.MeshBasicMaterial({
            color: 0xEA580C,
            transparent: true,
            opacity: 0.85,
            side: THREE.DoubleSide
        });
        const ring = new THREE.Mesh(this._sharedRingGeom, ringMat);
        ring.rotation.x = -Math.PI / 2;
        ring.position.set(pos.x, pos.y + 0.05, pos.z);
        this.scene.add(ring);

        // 3. Dynamic Flash Light
        const flashLight = new THREE.PointLight(0xF59E0B, 7.0, 28);
        flashLight.position.copy(pos);
        flashLight.position.y += 1.0;
        this.scene.add(flashLight);
        setTimeout(() => {
            this.scene.remove(flashLight);
        }, 180);

        // 4. Fiery Shrapnel & Smoke Debris Particles (100% shared geometry + shared materials)
        const debrisColors = [0xEF4444, 0xF59E0B, 0x475569];
        for (let i = 0; i < 24; i++) {
            const p = new THREE.Mesh(this._sharedDebrisGeom, this._getSharedColorMat(debrisColors[i % 3]));
            const s = 0.85 + Math.random() * 1.1;
            p.scale.set(s, s, s);
            p.position.copy(pos);

            const vel = new THREE.Vector3(
                (Math.random() - 0.5) * 18,
                Math.random() * 14 + 3,
                (Math.random() - 0.5) * 18
            );
            this.scene.add(p);
            this.explosionParticles.push({ mesh: p, vel: vel, life: 0.85, maxLife: 0.85, sharedResources: true });
        }

        // Track fireball & shockwave in particle updates (unique material disposed on expiry)
        this.explosionParticles.push({
            mesh: fireball,
            vel: new THREE.Vector3(0, 1.2, 0),
            life: 0.55,
            maxLife: 0.55,
            isFireball: true,
            disposeMaterial: true
        });
        this.explosionParticles.push({
            mesh: ring,
            vel: new THREE.Vector3(0, 0, 0),
            life: 0.5,
            maxLife: 0.5,
            isShockwave: true,
            disposeMaterial: true
        });

        // 5. Camera Trauma Shake
        if (this.player && this.player.isAlive) {
            const dist = this.player.position.distanceTo(pos);
            if (dist < 38) {
                const shake = Math.max(0.12, (1 - dist / 38) * 0.6);
                if (typeof this.player.addCameraTrauma === 'function') {
                    this.player.addCameraTrauma(shake);
                } else {
                    this.player.recoilPitch = shake * 0.4;
                }
            }
        }

        // 6. Sound Effect
        if (window.soundEngine && typeof window.soundEngine.playExplosion === 'function') {
            window.soundEngine.playExplosion();
        }
    }

    onPlayerEliminated() {
        const rank = this.botManager.getAliveCount() + 1;
        const livingBots = this.botManager.getLivingBots();

        // Automatically leave voice channel & release microphone on elimination
        if (window.warLandVoice && typeof window.warLandVoice.leaveMatch === 'function') {
            window.warLandVoice.leaveMatch('ELIMINATED');
        }

        // Switch to Spectator Mode
        this.multiplayer.startSpectating(livingBots);

        // Show match over modal after 2.5s
        setTimeout(() => {
            this.hud.showMatchOverModal(false, rank, this.player.kills);
        }, 2500);
    }

    checkWinCondition() {
        if (!this.player.isAlive) return;
        const aliveBots = this.botManager.getAliveCount();
        if (aliveBots === 0) {
            if (window.warLandVoice && typeof window.warLandVoice.leaveMatch === 'function') {
                window.warLandVoice.leaveMatch('VICTORY');
            }
            // Player won! BOOYAH!
            this.hud.showMatchOverModal(true, 1, this.player.kills);
        }
    }

    updateMinimap() {
        if (!this.minimapCtx) return;
        const ctx = this.minimapCtx;
        const w = this.minimapCanvas.width;
        const h = this.minimapCanvas.height;
        const cx = w / 2;
        const cy = h / 2;
        const scale = 0.26; // Scale factor for expanded 520m island radar

        ctx.clearRect(0, 0, w, h);

        // Circular clipping region for circular radar HUD
        ctx.save();
        ctx.beginPath();
        ctx.arc(cx, cy, cx - 2, 0, Math.PI * 2);
        ctx.clip();

        // 1. Water background
        ctx.fillStyle = '#0369A1';
        ctx.fillRect(0, 0, w, h);

        // 2. Island terrain circle (Center is at 0, 0 in world coords)
        const islandScreenX = cx + (0 - this.player.position.x) * scale;
        const islandScreenY = cy + (0 - this.player.position.z) * scale;
        const islandRadius = 520 * scale;

        // Sand Shoreline Ring
        ctx.beginPath();
        ctx.arc(islandScreenX, islandScreenY, islandRadius + 10 * scale, 0, Math.PI * 2);
        ctx.fillStyle = '#FDE047';
        ctx.fill();

        // Lush Green Grass Island
        ctx.beginPath();
        ctx.arc(islandScreenX, islandScreenY, islandRadius, 0, Math.PI * 2);
        ctx.fillStyle = '#15803D';
        ctx.fill();

        // 3. Roads, Avenues, Runway & Bridge
        ctx.fillStyle = '#1E293B';
        // North-South & East-West Highways (860m)
        ctx.fillRect(islandScreenX - 8 * scale, islandScreenY - 430 * scale, 16 * scale, 860 * scale);
        ctx.fillRect(islandScreenX - 430 * scale, islandScreenY - 8 * scale, 860 * scale, 16 * scale);
        // West Downtown Avenue & Cross Street
        ctx.fillRect(islandScreenX + (-185 - 7) * scale, islandScreenY + (-30 - 210) * scale, 14 * scale, 420 * scale);
        ctx.fillRect(islandScreenX + (-155 - 155) * scale, islandScreenY + (-140 - 6) * scale, 310 * scale, 12 * scale);
        // NE Suburb Boulevard & Cross Street
        ctx.fillRect(islandScreenX + (165 - 6) * scale, islandScreenY + (-165 - 165) * scale, 12 * scale, 330 * scale);
        ctx.fillRect(islandScreenX + (155 - 155) * scale, islandScreenY + (-170 - 6) * scale, 310 * scale, 12 * scale);
        // South Industrial Road
        ctx.fillRect(islandScreenX + (-20 - 220) * scale, islandScreenY + (210 - 6) * scale, 440 * scale, 12 * scale);
        // Coastal Bridge (x: 420..560)
        ctx.fillStyle = '#64748B';
        ctx.fillRect(islandScreenX + 420 * scale, islandScreenY - 9 * scale, 140 * scale, 18 * scale);
        // East Airbase Runway (x=255, z=30..330)
        ctx.fillStyle = '#0F172A';
        ctx.fillRect(islandScreenX + (255 - 18) * scale, islandScreenY + (180 - 150) * scale, 36 * scale, 300 * scale);

        // 4. Buildings Footprints
        if (this.map && this.map.buildingConfigs) {
            for (const b of this.map.buildingConfigs) {
                const bx = cx + (b.x - this.player.position.x) * scale;
                const by = cy + (b.z - this.player.position.z) * scale;
                let bw = (b.w || 14) * scale;
                let bh = (b.d || 14) * scale;
                let bColor = '#EA580C'; // Villa terracotta
                if (b.type === 'townhouse') {
                    bColor = '#3B82F6';
                } else if (b.type === 'tower4') {
                    bColor = '#FACC15'; // Iconic 4-story enterable tower
                } else if (b.type === 'barracks') {
                    bColor = '#4ADE80';
                } else if (b.type === 'hangar') {
                    bColor = '#64748B';
                } else if (b.type === 'city') {
                    bColor = '#06B6D4'; // City commercial block
                } else if (b.type === 'modern') {
                    bColor = '#10B981'; // Modern luxury villa
                }

                ctx.save();
                ctx.translate(bx, by);
                if (b.rot) ctx.rotate(-b.rot);
                ctx.fillStyle = bColor;
                ctx.fillRect(-bw / 2, -bh / 2, bw, bh);
                ctx.strokeStyle = '#FFFFFF';
                ctx.lineWidth = 1;
                ctx.strokeRect(-bw / 2, -bh / 2, bw, bh);
                ctx.restore();
            }
        }

        // 5. Plane Flight Trajectory (if plane active)
        if (this.isPlaneActive && this.planeStart && this.planeEnd) {
            const pStartX = cx + (this.planeStart.x - this.player.position.x) * scale;
            const pStartY = cy + (this.planeStart.z - this.player.position.z) * scale;
            const pEndX = cx + (this.planeEnd.x - this.player.position.x) * scale;
            const pEndY = cy + (this.planeEnd.z - this.player.position.z) * scale;

            ctx.beginPath();
            ctx.setLineDash([4, 4]);
            ctx.moveTo(pStartX, pStartY);
            ctx.lineTo(pEndX, pEndY);
            ctx.strokeStyle = '#FACC15';
            ctx.lineWidth = 2;
            ctx.stroke();
            ctx.setLineDash([]);

            // Plane marker icon
            if (this.airdropPlane) {
                const px = cx + (this.airdropPlane.position.x - this.player.position.x) * scale;
                const py = cy + (this.airdropPlane.position.z - this.player.position.z) * scale;
                ctx.beginPath();
                ctx.arc(px, py, 4.5, 0, Math.PI * 2);
                ctx.fillStyle = '#FFFFFF';
                ctx.fill();
                ctx.strokeStyle = '#F59E0B';
                ctx.lineWidth = 2;
                ctx.stroke();
            }
        }

        // 6. Shrinking Safe Zone Storm Overlay, Current Ring (Cyan) & Next Safe Zone Ring (White Dashed)
        if (this.isZoneActive) {
            const szX = cx + (this.safeZoneCenter.x - this.player.position.x) * scale;
            const szY = cy + (this.safeZoneCenter.y - this.player.position.z) * scale;
            const szR = Math.max(4, this.safeZoneRadius * scale);

            // Translucent storm tint OUTSIDE the current safe zone circle
            ctx.save();
            ctx.beginPath();
            ctx.rect(0, 0, w, h);
            ctx.arc(szX, szY, szR, 0, Math.PI * 2, true);
            ctx.fillStyle = this.safeZoneState === 'SHRINKING'
                ? 'rgba(37, 99, 235, 0.34)'
                : 'rgba(14, 165, 233, 0.24)';
            ctx.fill('evenodd');
            ctx.restore();

            // Next target safe zone circle (crisp white dashed ring)
            if (this.safeZoneState !== 'FINAL') {
                const nX = cx + (this.nextSafeZoneCenter.x - this.player.position.x) * scale;
                const nY = cy + (this.nextSafeZoneCenter.y - this.player.position.z) * scale;
                const nR = Math.max(3, this.nextSafeZoneRadius * scale);
                ctx.save();
                ctx.beginPath();
                ctx.setLineDash([4, 3]);
                ctx.arc(nX, nY, nR, 0, Math.PI * 2);
                ctx.strokeStyle = 'rgba(255, 255, 255, 0.92)';
                ctx.lineWidth = 1.6;
                ctx.stroke();
                ctx.restore();

                // Helpful directional guide line to next safe zone when player is outside it
                const pToNext = Math.hypot(cx - nX, cy - nY);
                if (pToNext > nR) {
                    const ux = (nX - cx) / pToNext;
                    const uy = (nY - cy) / pToNext;
                    const edgeX = nX - ux * nR;
                    const edgeY = nY - uy * nR;
                    ctx.save();
                    ctx.beginPath();
                    ctx.setLineDash([2, 3]);
                    ctx.moveTo(cx, cy);
                    ctx.lineTo(edgeX, edgeY);
                    ctx.strokeStyle = 'rgba(255, 255, 255, 0.85)';
                    ctx.lineWidth = 1.3;
                    ctx.stroke();
                    ctx.restore();
                }
            }

            // Current shrinking storm border ring (electric cyan-blue)
            ctx.beginPath();
            ctx.arc(szX, szY, szR, 0, Math.PI * 2);
            ctx.strokeStyle = this.safeZoneState === 'SHRINKING' ? '#60A5FA' : '#38BDF8';
            ctx.lineWidth = 2.4;
            ctx.stroke();
        }

        // 7. Ground Loot Blips
        if (this.lootManager && this.lootManager.lootItems) {
            for (const item of this.lootManager.lootItems) {
                const lx = cx + (item.pos.x - this.player.position.x) * scale;
                const ly = cy + (item.pos.z - this.player.position.z) * scale;
                const dist = Math.hypot(lx - cx, ly - cy);
                if (dist < cx - 4) {
                    ctx.beginPath();
                    ctx.arc(lx, ly, 2.2, 0, Math.PI * 2);
                    ctx.fillStyle = (item.type === 'AIRDROP' || item.type === 'DEATH_BOX') ? '#FACC15' : 
                                    (item.type === 'GLOO_WALL' ? '#06B6D4' : '#FDE047');
                    ctx.fill();
                }
            }
        }

        // 7b. Tactical Recon Drone Radar Sweep & Scan Rings
        if (this.droneActive) {
            ctx.save();
            // Subtle cyan radar tint
            ctx.fillStyle = 'rgba(6, 182, 212, 0.14)';
            ctx.beginPath();
            ctx.arc(cx, cy, cx - 2, 0, Math.PI * 2);
            ctx.fill();

            // Concentric scan range rings
            ctx.strokeStyle = 'rgba(34, 211, 238, 0.35)';
            ctx.lineWidth = 1;
            [0.33, 0.66, 0.94].forEach((f) => {
                ctx.beginPath();
                ctx.arc(cx, cy, (cx - 4) * f, 0, Math.PI * 2);
                ctx.stroke();
            });

            // Rotating cyan radar sweep wedge
            const sweepGrad = ctx.createRadialGradient(cx, cy, 4, cx, cy, cx - 3);
            sweepGrad.addColorStop(0, 'rgba(34, 211, 238, 0.08)');
            sweepGrad.addColorStop(1, 'rgba(34, 211, 238, 0.48)');
            ctx.fillStyle = sweepGrad;
            ctx.beginPath();
            ctx.moveTo(cx, cy);
            ctx.arc(cx, cy, cx - 3, this.droneSweepAngle - 0.55, this.droneSweepAngle);
            ctx.closePath();
            ctx.fill();

            // Leading sweep line
            ctx.strokeStyle = '#67E8F9';
            ctx.lineWidth = 1.6;
            ctx.beginPath();
            ctx.moveTo(cx, cy);
            ctx.lineTo(
                cx + Math.cos(this.droneSweepAngle) * (cx - 3),
                cy + Math.sin(this.droneSweepAngle) * (cx - 3)
            );
            ctx.stroke();
            ctx.restore();
        }

        // 8. Living Bots (Close-range red dots; when Recon Drone is active, scans up to 220m with pulsing lock rings + rim directional indicators)
        if (this.botManager && this.botManager.bots) {
            const pulse = 0.5 + 0.5 * Math.sin(performance.now() * 0.012);
            const detectRange = this.droneActive ? this.droneScanRange : 58;
            for (const bot of this.botManager.bots) {
                if (!bot.isAlive || bot.inPlane) continue;
                const wx = bot.position.x - this.player.position.x;
                const wz = bot.position.z - this.player.position.z;
                const worldDist = Math.hypot(wx, wz);
                if (worldDist > detectRange) continue;

                const bx = cx + wx * scale;
                const by = cy + wz * scale;
                const dist = Math.hypot(bx - cx, by - cy);

                if (dist < cx - 5) {
                    if (this.droneActive) {
                        // Pulsing tactical recon lock ring around detected enemy
                        ctx.beginPath();
                        ctx.arc(bx, by, 4.5 + pulse * 3.2, 0, Math.PI * 2);
                        ctx.strokeStyle = `rgba(34, 211, 238, ${0.45 + pulse * 0.5})`;
                        ctx.lineWidth = 1.4;
                        ctx.stroke();
                    }
                    ctx.beginPath();
                    ctx.arc(bx, by, this.droneActive ? 3.8 : 3.0, 0, Math.PI * 2);
                    ctx.fillStyle = this.droneActive ? '#FF3B5C' : '#EF4444';
                    ctx.fill();
                    ctx.strokeStyle = this.droneActive ? '#FFFFFF' : '#7F1D1D';
                    ctx.lineWidth = 1.1;
                    ctx.stroke();
                } else if (this.droneActive) {
                    // Enemy detected by drone beyond minimap circle: show glowing directional pip on rim
                    const ang = Math.atan2(by - cy, bx - cx);
                    const rx = cx + Math.cos(ang) * (cx - 5.5);
                    const ry = cy + Math.sin(ang) * (cx - 5.5);
                    ctx.beginPath();
                    ctx.arc(rx, ry, 2.8 + pulse * 1.1, 0, Math.PI * 2);
                    ctx.fillStyle = '#22D3EE';
                    ctx.fill();
                    ctx.strokeStyle = '#EF4444';
                    ctx.lineWidth = 1.2;
                    ctx.stroke();
                }
            }
        }

        // 9. Active Gloo Walls (Cyan shield markers)
        for (const gw of this.glooWalls) {
            if (gw.isDestroyed) continue;
            const gx = cx + (gw.position.x - this.player.position.x) * scale;
            const gy = cy + (gw.position.z - this.player.position.z) * scale;
            const dist = Math.hypot(gx - cx, gy - cy);
            if (dist < cx - 4) {
                ctx.beginPath();
                ctx.arc(gx, gy, 3.0, 0, Math.PI * 2);
                ctx.fillStyle = '#06B6D4';
                ctx.fill();
            }
        }

        // 10. Player Heading Arrow in Center
        ctx.save();
        ctx.translate(cx, cy);
        ctx.rotate(-this.player.rotationY);
        ctx.fillStyle = '#38BDF8';
        ctx.strokeStyle = '#FFFFFF';
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.moveTo(0, -8);
        ctx.lineTo(6, 7);
        ctx.lineTo(0, 3.5);
        ctx.lineTo(-6, 7);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();
        ctx.restore();

        // Restore clipping
        ctx.restore();

        // Outer Compass / Radar Ring (glows cyan when Tactical Drone is scanning)
        ctx.beginPath();
        ctx.arc(cx, cy, cx - 2, 0, Math.PI * 2);
        ctx.strokeStyle = this.droneActive ? '#22D3EE' : '#F59E0B';
        ctx.lineWidth = this.droneActive ? 3.5 : 3;
        ctx.stroke();

        // North indicator 'N'
        ctx.save();
        ctx.translate(cx, cy);
        const northDist = cx - 10;
        ctx.fillStyle = '#EF4444';
        ctx.font = 'bold 11px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText('N', 0, -northDist);
        ctx.restore();
    }

    animate() {
        if (!this._boundAnimate) this._boundAnimate = () => this.animate();
        requestAnimationFrame(this._boundAnimate);
        try {
            const rawDt = this.clock.getDelta();
            const dt = Math.min(rawDt, 0.05);

            // Adaptive resolution (all devices): keeps frame time stable by trading pixels, with hysteresis
            this._frameEma = this._frameEma ? this._frameEma * 0.92 + Math.min(rawDt, 0.1) * 0.08 : rawDt;
            this._prAccum = (this._prAccum || 0) + rawDt;
            if (this._prAccum > 1.5 && !document.hidden) {
                this._prAccum = 0;
                const maxPr = this._maxPixelRatio || 1;
                const minPr = this.isMobileWebView ? 0.6 : 0.75;
                let pr = this._currentPixelRatio;
                if (this._frameEma > 1 / 44 && pr > minPr) pr = Math.max(minPr, pr - 0.1);
                else if (this._frameEma < 1 / 57 && pr < maxPr) pr = Math.min(maxPr, pr + 0.05);
                if (Math.abs(pr - this._currentPixelRatio) > 0.001) {
                    this._currentPixelRatio = pr;
                    this.renderer.setPixelRatio(pr);
                }
            }

            // Update Map Dynamics
            this.map.update(dt);

        // Update Battle Royale Airplane Flight
        if (this.isPlaneActive && this.airdropPlane) {
            this.planeTimer += dt;
            const progress = Math.min(1.0, this.planeTimer / this.planeFlightDuration);
            this.airdropPlane.position.lerpVectors(this.planeStart, this.planeEnd, progress);

            // Spin 4 quad-blade propellers & blink wingtip navigation strobes
            if (this.planePropellers) {
                for (let i = 0; i < this.planePropellers.length; i++) {
                    this.planePropellers[i].rotation.z += dt * (i % 2 === 0 ? 34 : -34);
                }
            }
            if (this.planeStrobes) {
                const strobeOn = Math.floor(performance.now() / 320) % 2 === 0;
                for (const st of this.planeStrobes) st.visible = strobeOn;
            }

            // Update bots dropping along plane flight path
            if (this.botManager) {
                this.botManager.updatePlaneDrops(progress, this.airdropPlane.position);
            }

            // Follow airplane with 360-degree free orbital camera while player is inside
            if (this.player && this.player.inPlane) {
                this.player.position.copy(this.airdropPlane.position);
                this.player.position.y -= 1.0;

                // 360-degree free orbit camera around cargo airplane
                const orbitDist = 28.0;
                const camPitch = Math.max(-0.65, Math.min(0.75, this.player.pitch));
                const horizDist = Math.cos(camPitch) * orbitDist;
                const camY = this.airdropPlane.position.y + Math.sin(camPitch) * orbitDist + 4.0;
                const camX = this.airdropPlane.position.x + Math.sin(this.player.rotationY) * horizDist;
                const camZ = this.airdropPlane.position.z + Math.cos(this.player.rotationY) * horizDist;

                this.camera.position.set(camX, Math.max(camY, 15), camZ);
                this.camera.lookAt(this.airdropPlane.position);

                // Auto-eject player near end of flight route if not jumped yet
                if (progress >= 0.88) {
                    this.player.ejectFromPlane();
                }
            }

            if (progress >= 1.0) {
                this.scene.remove(this.airdropPlane);
                this.isPlaneActive = false;
                const planeHud = document.getElementById('planeFlightHud');
                if (planeHud) planeHud.classList.add('hidden');
            }
        }

        // Update Dynamic Multi-Phase Shrinking Safe Zone (3D Wall + Storm Damage + HUD)
        this.updateSafeZone(dt);

        // Update Active Gloo Walls
        for (let i = this.glooWalls.length - 1; i >= 0; i--) {
            const gw = this.glooWalls[i];
            gw.update(dt);
            if (gw.isDestroyed) {
                this.glooWalls.splice(i, 1);
            }
        }

        // Update Tactical Reconnaissance Drone (10s scan + cooldown)
        this.updateTacticalDrone(dt);

        // Handle Player Combat Input
        if (this.hud.isFiring) {
            this.fireActiveWeapon();
        }

        // Update Inventory & Reload
        this.inventory.update(dt);

        // Update Player Controller
        this.player.update(dt, this.hud.inputVector, this.hud.isFiring, this.hud.isAiming, this.inventory.getActiveWeapon());

        // Update Spectator Camera if Eliminated
        if (this.multiplayer.isSpectating) {
            const living = this.botManager.getLivingBots();
            const target = living[this.multiplayer.spectateIndex];
            if (target) {
                const targetLook = target.position.clone().add(new THREE.Vector3(0, 1.4, 0));
                this.camera.position.set(
                    target.position.x - Math.sin(target.rotationY) * 5.0,
                    target.position.y + 2.5,
                    target.position.z - Math.cos(target.rotationY) * 5.0
                );
                this.camera.lookAt(targetLook);
            }
        }

        // Update 25 AI Bots
        this.botManager.update(dt, this.player);

        // Update Active Grenades
        for (let i = this.activeGrenades.length - 1; i >= 0; i--) {
            const g = this.activeGrenades[i];
            g.update(dt, this.map.colliders, (pos, radius, damage) => {
                // Radial damage to bots
                const blastEye = new THREE.Vector3(pos.x, pos.y + 0.3, pos.z);
                const chest = new THREE.Vector3();
                const cover = (p) => {
                    chest.set(p.x, p.y + 1.1, p.z);
                    return this.map.hasLineOfSight(blastEye, chest) ? 1.0 : 0.2; // walls absorb most of the blast
                };
                for (const bot of this.botManager.bots) {
                    if (!bot.isAlive || bot.inPlane) continue;
                    const dist = bot.position.distanceTo(pos);
                    if (dist < radius) {
                        const falloff = 1 - (dist / radius);
                        bot.takeDamage(damage * falloff * cover(bot.position), window.playerIgn || "You", 'GRENADE');
                    }
                }
                // Damage to player if in blast radius
                const pDist = this.player.position.distanceTo(pos);
                if (pDist < radius && !this.player.inPlane) {
                    const falloff = 1 - (pDist / radius);
                    this.player.takeDamage(damage * falloff * cover(this.player.position));
                }
            });
            if (g.exploded) {
                this.activeGrenades.splice(i, 1);
            }
        }

        // Update Bullet Tracers (dispose dynamic BufferGeometry cleanly to prevent WebGL leaks!)
        for (let i = this.bulletTracers.length - 1; i >= 0; i--) {
            const tracer = this.bulletTracers[i];
            tracer.life -= dt;
            if (tracer.life <= 0) {
                this.scene.remove(tracer.line);
                if (tracer.line.geometry) tracer.line.geometry.dispose();
                this.bulletTracers.splice(i, 1);
            }
        }

        // Update Explosion Particles (dispose non-shared materials cleanly)
        for (let i = this.explosionParticles.length - 1; i >= 0; i--) {
            const ep = this.explosionParticles[i];
            ep.life -= dt;
            const progress = 1.0 - Math.max(0, ep.life / (ep.maxLife || 0.7));

            if (ep.isFireball) {
                const scale = 1.0 + progress * 2.8;
                ep.mesh.scale.set(scale, scale, scale);
                if (ep.mesh.material) {
                    ep.mesh.material.opacity = Math.max(0, 1.0 - progress);
                }
            } else if (ep.isShockwave) {
                const scale = 1.0 + progress * 6.5;
                ep.mesh.scale.set(scale, scale, 1.0);
                if (ep.mesh.material) {
                    ep.mesh.material.opacity = Math.max(0, 0.85 * (1.0 - progress));
                }
            } else {
                ep.mesh.position.addScaledVector(ep.vel, dt);
                ep.vel.y -= 16.0 * dt; // gravity
                ep.mesh.scale.multiplyScalar(0.97);
            }

            if (ep.life <= 0) {
                this.scene.remove(ep.mesh);
                if (ep.disposeMaterial && ep.mesh.material) {
                    ep.mesh.material.dispose();
                }
                this.explosionParticles.splice(i, 1);
            }
        }

        // Update Ground Loot Pickups (auto-loot when walking directly over eligible ground items)
        this.lootManager.update(dt, this.player.position, (itemType, qty) => {
            return this.applyLootPickup(itemType, qty);
        });

        // Refresh Nearby Loot Strip & open Backpack UI at ~6 Hz for silky 60fps mobile performance
        this._lootUiAccum = (this._lootUiAccum || 0) + dt;
        if (this._lootUiAccum >= 0.16) {
            this._lootUiAccum = 0;
            if (this.hud && typeof this.hud.updateLootAndBagUi === 'function' && this.player && this.player.isAlive && !this.player.inPlane) {
                const nearby = this.lootManager.getNearbyItems(this.player.position, 6.2);
                this.hud.updateLootAndBagUi(nearby);
            }
        }

        // Update Minimap at ~15 FPS instead of 60 FPS to eliminate 2D canvas jank on mobile WebViews
        this._minimapAccum += dt;
        if (this._minimapAccum >= 0.066) {
            this._minimapAccum = 0;
            this.updateMinimap();
        }

        // Update Weather VFX (Rain particles, lightning & dynamic sky)
        if (this.weather) {
            this.weather.update(dt, this.player ? this.player.position : null);
        }

        // Check Match Over / Booyah!
        this.checkWinCondition();

        // Update Sun & Shadow focus centered dynamically on player (desktop only; shadows disabled on mobile WebView)
        if (!this.isMobileWebView && this.sunLight && this.player) {
            this.sunLight.position.set(
                this.player.position.x + 80,
                this.player.position.y + 120,
                this.player.position.z + 60
            );
            this.sunLight.target.position.copy(this.player.position);
            this.sunLight.target.updateMatrixWorld();
        }

        // Update 3D floating speaking indicators above player/squad heads (decoupled from physics)
        if (window.warLandVoice && typeof window.warLandVoice.update3DSpeakingIndicators === 'function') {
            window.warLandVoice.update3DSpeakingIndicators(dt);
        }

        // Render Scene
        this.renderer.render(this.scene, this.camera);
        } catch (frameErr) {
            this._animErrorCount = (this._animErrorCount || 0) + 1;
            if (this._animErrorCount <= 3) {
                console.error('[WarLand] Frame loop error:', frameErr);
            }
        }
    }

    deployGlooWall() {
        if (!this.player || !this.player.isAlive) return;
        if (this.playerGlooWallCount <= 0) return;

        this.playerGlooWallCount--;
        this.hud.updateGlooUi(this.playerGlooWallCount);

        const fwd = new THREE.Vector3(0, 0, -1).applyAxisAngle(new THREE.Vector3(0, 1, 0), this.player.rotationY);
        const dropPos = this.player.position.clone().addScaledVector(fwd, 2.8);
        dropPos.y = Math.max(0, this.player.position.y);

        const equippedSkinId = window.GlooWallSkinManager
            ? window.GlooWallSkinManager.getEquippedId()
            : 'gloo_classic';
        const glooWall = new GlooWallInstance(this.scene, dropPos, this.player.rotationY, equippedSkinId);
        this.glooWalls.push(glooWall);

        if (window.soundEngine) window.soundEngine.playGlooWallDeploy();
    }

    deployTacticalDrone() {
        if (!this.player || !this.player.isAlive || this.player.inPlane) return;
        if (this.droneActive || this.droneCooldown > 0) return;

        this.droneActive = true;
        this.droneTimer = this.droneDuration;
        this.droneSweepAngle = 0;
        this.dronePingTimer = 0.25;
        this.droneDetectedCount = this._countEnemiesInDroneRange();

        // Build 3D Quadcopter Recon Drone hovering above the player
        if (this.droneMesh) {
            this.scene.remove(this.droneMesh);
            this.droneMesh = null;
            this.droneRotors = [];
            this.dronePulseRing = null;
        }

        const group = new THREE.Group();
        const bodyMat = new THREE.MeshStandardMaterial({
            color: 0x0F172A,
            metalness: 0.72,
            roughness: 0.25
        });
        const accentMat = new THREE.MeshBasicMaterial({ color: 0x22D3EE });

        // Core hull
        const hull = new THREE.Mesh(new THREE.BoxGeometry(0.95, 0.26, 1.15), bodyMat);
        group.add(hull);

        // Glowing recon sensor eye underneath
        const sensor = new THREE.Mesh(new THREE.SphereGeometry(0.2, 10, 10), accentMat);
        sensor.position.set(0, -0.18, 0.22);
        group.add(sensor);

        // 4 arms + spinning rotors
        const armAngles = [Math.PI * 0.25, Math.PI * 0.75, Math.PI * 1.25, Math.PI * 1.75];
        this.droneRotors = [];
        for (const a of armAngles) {
            const arm = new THREE.Mesh(new THREE.BoxGeometry(0.11, 0.08, 0.95), bodyMat);
            arm.rotation.y = a;
            arm.position.set(Math.sin(a) * 0.45, 0.06, Math.cos(a) * 0.45);
            group.add(arm);

            const rotor = new THREE.Mesh(
                new THREE.CylinderGeometry(0.38, 0.38, 0.03, 12),
                new THREE.MeshBasicMaterial({ color: 0x67E8F9, transparent: true, opacity: 0.62 })
            );
            rotor.position.set(Math.sin(a) * 0.85, 0.14, Math.cos(a) * 0.85);
            group.add(rotor);
            this.droneRotors.push(rotor);
        }

        // Expanding holographic radar scan pulse ring underneath
        const pulseMat = new THREE.MeshBasicMaterial({
            color: 0x22D3EE,
            side: THREE.DoubleSide,
            transparent: true,
            opacity: 0.55
        });
        this.dronePulseRing = new THREE.Mesh(new THREE.RingGeometry(1.1, 1.65, 32), pulseMat);
        this.dronePulseRing.rotation.x = -Math.PI / 2;
        this.dronePulseRing.position.set(0, -2.2, 0);
        group.add(this.dronePulseRing);

        group.position.set(this.player.position.x, this.player.position.y + 11.5, this.player.position.z);
        this.scene.add(group);
        this.droneMesh = group;

        if (window.soundEngine && typeof window.soundEngine.playDroneDeploy === 'function') {
            window.soundEngine.playDroneDeploy();
        }
        if (this.hud) {
            if (typeof this.hud.updateDroneUi === 'function') {
                this.hud.updateDroneUi(true, this.droneTimer, 0, this.droneDetectedCount);
            }
            if (typeof this.hud.showZoneAlertToast === 'function') {
                this.hud.showZoneAlertToast(`🛸 RECON DRONE DEPLOYED • ${this.droneDetectedCount} HOSTILES SCANNED (10s)`);
            }
        }
    }

    _countEnemiesInDroneRange() {
        if (!this.botManager || !this.botManager.bots || !this.player) return 0;
        let count = 0;
        for (const bot of this.botManager.bots) {
            if (!bot.isAlive || bot.inPlane) continue;
            const d = Math.hypot(
                bot.position.x - this.player.position.x,
                bot.position.z - this.player.position.z
            );
            if (d <= this.droneScanRange) count++;
        }
        return count;
    }

    updateTacticalDrone(dt) {
        if (this.droneActive) {
            this.droneTimer = Math.max(0, this.droneTimer - dt);
            this.droneSweepAngle = (this.droneSweepAngle + dt * 3.8) % (Math.PI * 2);
            this.droneDetectedCount = this._countEnemiesInDroneRange();

            // Orbit smoothly overhead of player
            if (this.droneMesh && this.player) {
                const orbitAngle = performance.now() * 0.0014;
                const targetX = this.player.position.x + Math.cos(orbitAngle) * 3.2;
                const targetZ = this.player.position.z + Math.sin(orbitAngle) * 3.2;
                const targetY = this.player.position.y + 11.0 + Math.sin(orbitAngle * 2.1) * 0.65;
                this._tmpDroneTarget.set(targetX, targetY, targetZ);
                this.droneMesh.position.lerp(this._tmpDroneTarget, Math.min(1, dt * 5.0));
                this.droneMesh.rotation.y = -orbitAngle;

                for (const r of this.droneRotors) {
                    r.rotation.y += dt * 32;
                }
                if (this.dronePulseRing) {
                    const p = (performance.now() * 0.0011) % 1.0;
                    const s = 1.0 + p * 8.5;
                    this.dronePulseRing.scale.set(s, s, 1);
                    this.dronePulseRing.material.opacity = (1.0 - p) * 0.65;
                }
            }

            // Periodic tactical radar sonar ping every 2.0 seconds
            this.dronePingTimer -= dt;
            if (this.dronePingTimer <= 0) {
                this.dronePingTimer = 2.0;
                if (window.soundEngine && typeof window.soundEngine.playDroneRadarPing === 'function') {
                    window.soundEngine.playDroneRadarPing(this.droneDetectedCount);
                }
            }

            if (this.droneTimer <= 0) {
                this.droneActive = false;
                this.droneCooldown = this.droneMaxCooldown;
                if (this.droneMesh) {
                    this.scene.remove(this.droneMesh);
                    this.droneMesh = null;
                    this.droneRotors = [];
                    this.dronePulseRing = null;
                }
            }

            if (this.hud && typeof this.hud.updateDroneUi === 'function') {
                this.hud.updateDroneUi(this.droneActive, this.droneTimer, this.droneCooldown, this.droneDetectedCount);
            }
        } else if (this.droneCooldown > 0) {
            this.droneCooldown = Math.max(0, this.droneCooldown - dt);
            if (this.hud && typeof this.hud.updateDroneUi === 'function') {
                this.hud.updateDroneUi(false, 0, this.droneCooldown, 0);
            }
        }
    }

    applyLootPickup(itemType, qty = 1) {
        if (!this.player || !this.inventory) return false;
        this.inventory._ensureBackpackProps();
        let taken = false;

        if (itemType === 'GLOO_WALL') {
            this.playerGlooWallCount = Math.min(8, this.playerGlooWallCount + Math.max(1, qty || 2));
            if (this.hud) this.hud.updateGlooUi(this.playerGlooWallCount);
            taken = true;
        } else if (itemType.startsWith('GUN_')) {
            taken = this.inventory.pickupWeapon(itemType);
            if (this.hud) this.hud.updateWeaponUi();
        } else if (itemType === 'AMMO') {
            this.inventory.addUniversalAmmo(Math.max(15, qty || 30));
            if (this.hud) this.hud.updateWeaponUi();
            taken = true;
        } else if (itemType === 'GRENADE') {
            this.inventory.grenadeCount = Math.min(8, this.inventory.grenadeCount + Math.max(1, qty || 1));
            if (this.hud) this.hud.updateGrenadeUi(this.inventory.grenadeCount);
            taken = true;
        } else if (itemType === 'MEDKIT') {
            this.inventory.medkitCount = Math.min(8, this.inventory.medkitCount + Math.max(1, qty || 1));
            taken = true;
        } else if (itemType === 'ARMOR') {
            if (this.player.armor < this.player.maxArmor) {
                this.player.armor = this.player.maxArmor;
                if (this.hud) this.hud.updateHealthUi();
            } else {
                this.inventory.armorPlates = Math.min(4, this.inventory.armorPlates + 1);
            }
            taken = true;
        } else if (itemType === 'LOOT_BOX' || itemType === 'DEATH_BOX' || itemType === 'AIRDROP') {
            // High-value tactical supply box: grants ammo, grenade, medkit, gloo wall, armor + bonus gun if slot free!
            this.inventory.addUniversalAmmo(60);
            this.player.armor = this.player.maxArmor;
            this.playerGlooWallCount = Math.min(8, this.playerGlooWallCount + 2);
            this.inventory.grenadeCount = Math.min(8, this.inventory.grenadeCount + 1);
            this.inventory.medkitCount = Math.min(8, this.inventory.medkitCount + 1);
            if (!this.inventory.weapons[1] || !this.inventory.weapons[2]) {
                const bonusGuns = ['GUN_AK47', 'GUN_AWM', 'GUN_SPAS12'];
                this.inventory.pickupWeapon(bonusGuns[Math.floor(Math.random() * bonusGuns.length)]);
            }
            if (this.hud) {
                this.hud.updateGrenadeUi(this.inventory.grenadeCount);
                this.hud.updateGlooUi(this.playerGlooWallCount);
                this.hud.updateWeaponUi();
                this.hud.updateHealthUi();
                if (typeof this.hud.showZoneAlertToast === 'function') {
                    this.hud.showZoneAlertToast('📦 LOOTBOX OPENED • +AMMO +MEDKIT +GRENADE +GLOO');
                }
            }
            taken = true;
        }

        if (taken) {
            if (window.soundEngine) {
                if (typeof window.soundEngine.playLootPickup === 'function') window.soundEngine.playLootPickup();
                else if (typeof window.soundEngine.playReload === 'function') window.soundEngine.playReload();
            }
            this._refreshBagHudImmediate();
        }
        return taken;
    }

    pickupGroundItemById(id) {
        if (!this.lootManager || !this.player || !this.player.isAlive) return false;
        const item = this.lootManager.lootItems.find(it => it.id === id);
        if (!item) return false;
        const ok = this.applyLootPickup(item.type, item.qty);
        if (ok) {
            this.lootManager.removeItemById(id);
            this._refreshBagHudImmediate();
        }
        return ok;
    }

    dropBackpackItem(entryKey) {
        if (!this.player || !this.player.isAlive || !this.inventory || !this.lootManager) return false;
        this.inventory._ensureBackpackProps();
        let droppedType = null;
        let droppedQty = 1;

        if (entryKey && entryKey.startsWith('slot_')) {
            const slot = parseInt(entryKey.split('_')[1], 10);
            droppedType = this.inventory.dropWeaponSlot(slot);
            droppedQty = 1;
        } else if (entryKey === 'AMMO') {
            if (this.inventory.extraAmmo <= 0) return false;
            const amt = Math.min(30, this.inventory.extraAmmo);
            this.inventory.extraAmmo -= amt;
            droppedType = 'AMMO';
            droppedQty = amt;
        } else if (entryKey === 'GRENADE') {
            if (this.inventory.grenadeCount <= 0) return false;
            this.inventory.grenadeCount--;
            if (this.hud) this.hud.updateGrenadeUi(this.inventory.grenadeCount);
            droppedType = 'GRENADE';
        } else if (entryKey === 'MEDKIT') {
            if (this.inventory.medkitCount <= 0) return false;
            this.inventory.medkitCount--;
            droppedType = 'MEDKIT';
        } else if (entryKey === 'GLOO_WALL') {
            if (this.playerGlooWallCount <= 0) return false;
            this.playerGlooWallCount--;
            if (this.hud) this.hud.updateGlooUi(this.playerGlooWallCount);
            droppedType = 'GLOO_WALL';
        } else if (entryKey === 'ARMOR') {
            if (this.inventory.armorPlates <= 0) return false;
            this.inventory.armorPlates--;
            droppedType = 'ARMOR';
        }

        if (!droppedType) return false;
        this.lootManager.spawnDroppedItem(droppedType, this.player.position, this.player.rotationY, droppedQty);
        if (this.hud) this.hud.updateWeaponUi();
        this._refreshBagHudImmediate();
        return true;
    }

    useBackpackItem(entryKey) {
        if (!this.player || !this.player.isAlive || !this.inventory) return false;
        this.inventory._ensureBackpackProps();

        if (entryKey && entryKey.startsWith('slot_')) {
            const slot = parseInt(entryKey.split('_')[1], 10);
            this.inventory.switchSlot(slot);
            this._refreshBagHudImmediate();
            return true;
        } else if (entryKey === 'MEDKIT') {
            if (this.inventory.medkitCount > 0 && this.player.hp < this.player.maxHp) {
                this.inventory.medkitCount--;
                this.player.heal(75);
                if (this.hud) this.hud.updateHealthUi();
                this._refreshBagHudImmediate();
                return true;
            }
        } else if (entryKey === 'ARMOR') {
            if (this.inventory.armorPlates > 0 && this.player.armor < this.player.maxArmor) {
                this.inventory.armorPlates--;
                this.player.armor = this.player.maxArmor;
                if (this.hud) this.hud.updateHealthUi();
                this._refreshBagHudImmediate();
                return true;
            }
        } else if (entryKey === 'GRENADE') {
            if (this.hud && typeof this.hud.closeBackpackModal === 'function') this.hud.closeBackpackModal();
            this.throwGrenade();
            this._refreshBagHudImmediate();
            return true;
        } else if (entryKey === 'GLOO_WALL') {
            if (this.hud && typeof this.hud.closeBackpackModal === 'function') this.hud.closeBackpackModal();
            this.deployGlooWall();
            this._refreshBagHudImmediate();
            return true;
        }
        return false;
    }

    _refreshBagHudImmediate() {
        if (this.hud && typeof this.hud.updateLootAndBagUi === 'function' && this.lootManager && this.player) {
            const nearby = this.lootManager.getNearbyItems(this.player.position, 6.2);
            this.hud.updateLootAndBagUi(nearby, true);
        }
    }

    scavengeNearbyLoot() {
        if (!this.player || !this.player.isAlive || !this.lootManager) return;
        const nearby = this.lootManager.getNearbyItems(this.player.position, 4.5);
        if (nearby.length > 0) {
            this.pickupGroundItemById(nearby[0].id);
        }
    }

    // ── REAL-TIME MULTIPLAYER EMOTE & EMOJI SYNCHRONIZATION ──────────────────
    broadcastPlayerEmote(emoteId, glyph) {
        const senderName = window.playerIgn || (window.warLandVoice && window.warLandVoice.sessionCtx && window.warLandVoice.sessionCtx.displayName) || 'Warrior_Pro';
        const senderUid = (window.warLandVoice && window.warLandVoice.sessionCtx && window.warLandVoice.sessionCtx.uid) || 'local_player';

        if (this.multiplayer && typeof this.multiplayer.broadcastEmote === 'function') {
            this.multiplayer.broadcastEmote(emoteId, glyph, senderName, senderUid);
        } else if (window.AndroidBridge && typeof window.AndroidBridge.onPlayerEmote === 'function') {
            const animSys = window.animationSystem;
            const fsEmoji = (animSys && typeof animSys.emoteToFirestoreEmoji === 'function')
                ? animSys.emoteToFirestoreEmoji(emoteId, glyph)
                : (glyph || '👏');
            try { window.AndroidBridge.onPlayerEmote(emoteId, fsEmoji); } catch (_) {}
        }
    }

    getRemotePeerEntities() {
        if (!this.botManager || !Array.isArray(this.botManager.bots)) return [];
        return this.botManager.bots.filter(b => b && b.isRemotePeer && b.isAlive);
    }

    _resolveOrBindRemotePeer(senderUid, senderName) {
        if (!this.botManager || !Array.isArray(this.botManager.bots)) return null;
        const bots = this.botManager.bots;
        const uidKey = senderUid || ('peer_' + (senderName || 'online'));

        // 1. Existing bound online peer character
        let peer = bots.find(b => b.isAlive && b.remoteUid === uidKey);
        if (peer) {
            if (senderName && peer.name !== senderName) peer.setOnlinePeerIdentity(uidKey, senderName);
            return peer;
        }

        // 2. Bind nearest living grounded bot (or any living bot) as this online player's visible 3D avatar
        const living = bots.filter(b => b.isAlive && !b.isRemotePeer);
        if (living.length === 0) return null;

        if (this.player) {
            living.sort((a, b) => a.position.distanceToSquared(this.player.position) - b.position.distanceToSquared(this.player.position));
        }
        peer = living[0];
        peer.setOnlinePeerIdentity(uidKey, senderName || 'Online Player');

        // If peer is still in plane or very far away (> 40m) while player is grounded, bring peer into visual range so the emote is clearly seen!
        if (this.player && !this.player.inPlane && !this.player.isSkydiving) {
            const dist = peer.position.distanceTo(this.player.position);
            if (peer.inPlane || peer.isSkydiving || dist > 40) {
                const fwdX = -Math.sin(this.player.rotationY || 0);
                const fwdZ = -Math.cos(this.player.rotationY || 0);
                const targetX = this.player.position.x + fwdX * 7.5;
                const targetZ = this.player.position.z + fwdZ * 7.5;
                const probe = new THREE.Vector3(targetX, this.player.position.y + 1.0, targetZ);
                const resolved = this.map ? this.map.resolveCollision(probe, probe, 0.4, 1.8) : { position: probe, groundY: this.player.position.y };
                peer.inPlane = false;
                peer.isSkydiving = false;
                peer.isParachuteOpen = false;
                peer.isGrounded = true;
                if (peer.parachuteMount) peer.parachuteMount.visible = false;
                peer.position.set(resolved.position.x, resolved.groundY, resolved.position.z);
                peer.mesh.position.copy(peer.position);
                // Face the local player so the emote animation & floating bubble are front-and-center
                peer.rotationY = Math.atan2(this.player.position.x - peer.position.x, this.player.position.z - peer.position.z) + Math.PI;
                peer.mesh.rotation.y = peer.rotationY;
                peer.mesh.visible = true;
            }
        }
        return peer;
    }

    handleRemotePlayerEmote(payload) {
        if (!payload) return;
        const animSys = window.animationSystem;
        const rawEmote = payload.emoteId || payload.emoji || payload.glyph || 'emote_wave';
        const canonicalId = (animSys && typeof animSys.normalizeEmoteId === 'function')
            ? animSys.normalizeEmoteId(rawEmote)
            : 'emote_wave';
        const defaultGlyphs = {
            emote_wave: '👋',
            emote_heart: '❤️',
            emote_laugh: '😂',
            emote_dance: '🕺'
        };
        const glyph = payload.glyph || payload.emoji || defaultGlyphs[canonicalId] || '⭐';
        const senderName = payload.senderName || 'Online Player';
        const localUid = (window.warLandVoice && window.warLandVoice.sessionCtx && window.warLandVoice.sessionCtx.uid) || '';
        const isSelf = Boolean(payload.isSelf) || (localUid && payload.senderUid && payload.senderUid === localUid);

        // 1. Play on LOCAL character model if triggered for self or explicitly mirrored to local client
        if (payload.targetLocal || isSelf) {
            if (this.player && this.player.isAlive && !this.player.inPlane && !this.player.isSkydiving) {
                this.player.triggerEmote(canonicalId, { glyph, fromRemote: true });
            }
            if (isSelf && !payload.targetLocal) return;
        }

        // 2. Play on the REMOTE online player's 3D character model so local player sees them animate in 3D!
        const peer = this._resolveOrBindRemotePeer(payload.senderUid, senderName);
        if (peer && typeof peer.triggerEmote === 'function') {
            peer.triggerEmote(canonicalId, glyph, 4.0);
        }

        // 3. Also show crisp live HUD notification toast so player never misses an online emote even when looking away
        this._showRemoteEmoteToast(senderName, glyph, canonicalId);
        if (window.soundEngine && typeof window.soundEngine.playLootPickup === 'function') {
            try { window.soundEngine.playLootPickup(); } catch (_) {}
        }
    }

    _showRemoteEmoteToast(senderName, glyph, emoteId) {
        const el = document.getElementById('remoteEmoteToast');
        if (!el) return;
        const verbs = {
            emote_wave: 'waved',
            emote_heart: 'sent love',
            emote_laugh: 'laughed',
            emote_dance: 'is dancing'
        };
        const verb = verbs[emoteId] || 'emoted';
        el.textContent = `${glyph} ${senderName} ${verb}!`;
        el.classList.remove('hidden');
        clearTimeout(this._remoteEmoteToastTimer);
        this._remoteEmoteToastTimer = setTimeout(() => {
            el.classList.add('hidden');
        }, 3600);
    }
}

window.addEventListener('DOMContentLoaded', () => {
    window.gameEngine = new GameEngine();
});
