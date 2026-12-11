// War Land 3D - High-Fidelity Coastal Military Island Map (v5 Enhanced)
// Detailed PBR architecture, realistic asphalt highways, sandy shores, rolling horizon mountains,
// animated ocean waves, supply airdrop beacons, and floating "WARLAND" blimp!

class WarLandMap {
    constructor(scene) {
        this.scene = scene;
        this.colliders = []; // AABB { min: Vector3, max: Vector3, isStairs: bool, topY: float, isObstacle: bool }
        this.cylinderColliders = []; // Solid circular boulder/pillar colliders { x, z, radius, minY, maxY }
        this.walkableSurfaces = []; // Y-planes { y, minX, maxX, minZ, maxZ }
        this.walkableRamps = []; // Ramps { minX, maxX, minZ, maxZ, yStart, yEnd, dir: 1|-1, axis: 'z'|'x' }
        this.spatialGrid = new Map(); // Spatial partition for 60fps fast collision
        this.gridCellSize = 16;
        this.buildingConfigs = [];
        this.buildingFootprints = []; // { minX, maxX, minZ, maxZ } for zero-overlap prop placement
        this.enterableRoomSpawns = []; // Interior floor & rooftop Vector3 coordinates for world loot
        this.roadRects = [];          // { minX, maxX, minZ, maxZ } for zero-overlap tree/rock placement
        this.spawnPoints = [];
        this.blimp = null;
        this.water = null;
        this.blimpAngle = 0;
        this.waterTime = 0;
        this.islandRadius = 520;
        this.isMobileWebView = /Android|wv|Mobile/i.test(navigator.userAgent || '') || !!window.AndroidBridge;
    }

    // Builds a sleek high-FPS staircase visual (sloped stringer ramp + 3 accent treads = 4 meshes instead of 12!)
    // while keeping smooth walkable ramp physics 100% identical for climbing all floors & rooftops!
    addStairFlightVisual(bGroup, stairX, stairStartZ, dirZ, baseY, floorH, stepW, stepRun, mat) {
        const slopeLen = Math.hypot(stepRun, floorH);
        const slopeAngle = Math.atan2(floorH, stepRun);
        const midZ = stairStartZ + dirZ * (stepRun * 0.5);
        const midY = baseY + floorH * 0.5;

        const rampMesh = new THREE.Mesh(new THREE.BoxGeometry(stepW, 0.24, slopeLen), mat);
        rampMesh.position.set(stairX, midY - 0.12, midZ);
        rampMesh.rotation.x = dirZ > 0 ? -slopeAngle : slopeAngle;
        bGroup.add(rampMesh);

        // 3 clean step accent treads for tactical readability at minimal draw-call cost
        const treadCount = this.isMobileWebView ? 3 : 6;
        const treadD = stepRun / treadCount;
        const treadH = floorH / treadCount;
        for (let i = 0; i < treadCount; i++) {
            const ty = baseY + (i + 0.5) * treadH;
            const tz = stairStartZ + dirZ * (i + 0.5) * treadD;
            const tread = new THREE.Mesh(new THREE.BoxGeometry(stepW + 0.04, 0.14, Math.min(0.45, treadD * 0.65)), mat);
            tread.position.set(stairX, ty, tz);
            bGroup.add(tread);
        }
    }

    addCylinderCollider(x, z, radius, minY = 0, maxY = 4.5) {
        this.cylinderColliders.push({ x, z, radius, minY, maxY });
    }

    registerFootprint(cx, cz, halfW, halfD) {
        this.buildingFootprints.push({
            minX: cx - halfW,
            maxX: cx + halfW,
            minZ: cz - halfD,
            maxZ: cz + halfD
        });
    }

    registerRoadRect(cx, cz, width, length) {
        this.roadRects.push({
            minX: cx - width / 2,
            maxX: cx + width / 2,
            minZ: cz - length / 2,
            maxZ: cz + length / 2
        });
    }

    isClearForProp(x, z, pad = 3.5) {
        // Keep inside walkable island shore
        if (Math.hypot(x, z) > 495) return false;
        for (let i = 0; i < this.roadRects.length; i++) {
            const r = this.roadRects[i];
            if (x >= r.minX - pad && x <= r.maxX + pad && z >= r.minZ - pad && z <= r.maxZ + pad) {
                return false;
            }
        }
        for (let i = 0; i < this.buildingFootprints.length; i++) {
            const b = this.buildingFootprints[i];
            if (x >= b.minX - pad && x <= b.maxX + pad && z >= b.minZ - pad && z <= b.maxZ + pad) {
                return false;
            }
        }
        return true;
    }

    addWalkableSurface(surf) {
        this.walkableSurfaces.push(surf);
    }

    addWalkableRamp(minX, maxX, minZ, maxZ, yStart, yEnd, dir = 1, axis = 'z') {
        this.walkableRamps.push({
            minX, maxX, minZ, maxZ, yStart, yEnd, dir, axis
        });
    }

    getNearbyColliders(x, z, radius = 2.0) {
        const minCellX = Math.floor((x - radius) / this.gridCellSize);
        const maxCellX = Math.floor((x + radius) / this.gridCellSize);
        const minCellZ = Math.floor((z - radius) / this.gridCellSize);
        const maxCellZ = Math.floor((z + radius) / this.gridCellSize);
        const nearby = [];
        const seen = new Set();
        for (let cx = minCellX; cx <= maxCellX; cx++) {
            for (let cz = minCellZ; cz <= maxCellZ; cz++) {
                const list = this.spatialGrid.get(`${cx},${cz}`);
                if (list) {
                    for (let i = 0; i < list.length; i++) {
                        const c = list[i];
                        if (!seen.has(c)) {
                            seen.add(c);
                            nearby.push(c);
                        }
                    }
                }
            }
        }
        return nearby;
    }

    buildMap() {
        this.createTerrainAndOcean();
        this.createRoadsAndBridges();
        this.createCityBlocksDistrict();
        this.createModernResidentialDistrict();
        this.createMultiStoryBuildings();
        this.createIndustrialLandmarks();
        this.createMilitaryHangarsAndContainers();
        this.createAircraftWreckageAndVehicles();
        this.createWatchtowersAndBunkers();
        this.createFoliageAndProps();
        this.createHorizonMountains();
        this.createFloatingBlimp();
        this.generateSpawnPoints();
    }

    createTerrainAndOcean() {
        const allowShadows = !this.isMobileWebView;
        // 1. Vast Ocean Water Plane with Sun Specular (3600m x 3600m)
        const waterSegs = this.isMobileWebView ? 12 : 32;
        const waterGeom = new THREE.PlaneGeometry(3600, 3600, waterSegs, waterSegs);
        const waterMat = new THREE.MeshStandardMaterial({
            color: 0x0E7490,
            roughness: 0.12,
            metalness: 0.65,
            transparent: true,
            opacity: 0.9
        });
        this.water = new THREE.Mesh(waterGeom, waterMat);
        this.water.rotation.x = -Math.PI / 2;
        this.water.position.y = -0.55;
        this.scene.add(this.water);

        // 2. High-Vibrancy Tropical Grass Texture (256px on mobile for instant startup, 512px on desktop)
        const grassDim = this.isMobileWebView ? 256 : 512;
        const groundCanvas = document.createElement('canvas');
        groundCanvas.width = grassDim;
        groundCanvas.height = grassDim;
        const gctx = groundCanvas.getContext('2d');

        // Natural sun-baked meadow: muted greens with soil & dry-grass variation (no neon)
        gctx.fillStyle = '#4F7A2E';
        gctx.fillRect(0, 0, grassDim, grassDim);
        const grassHues = ['#456F27', '#5B8A34', '#6A9A3D', '#3E6424', '#7FA651', '#86A85A', '#56803A'];
        const bladeCount = this.isMobileWebView ? 2600 : 9000;
        for (let i = 0; i < bladeCount; i++) {
            const gx = Math.random() * grassDim;
            const gy = Math.random() * grassDim;
            const len = Math.random() * 5 + 2;
            gctx.strokeStyle = grassHues[Math.floor(Math.random() * grassHues.length)];
            gctx.lineWidth = Math.random() * 1.4 + 0.6;
            gctx.globalAlpha = 0.55 + Math.random() * 0.45;
            gctx.beginPath();
            gctx.moveTo(gx, gy);
            gctx.lineTo(gx + (Math.random() - 0.5) * 2.5, gy - len);
            gctx.stroke();
        }
        // soft soil / dry patches
        for (let i = 0; i < (this.isMobileWebView ? 26 : 60); i++) {
            const gx = Math.random() * grassDim, gy = Math.random() * grassDim, r = 6 + Math.random() * 18;
            const grd = gctx.createRadialGradient(gx, gy, 0, gx, gy, r);
            const dry = Math.random() < 0.5;
            grd.addColorStop(0, dry ? 'rgba(150,140,80,0.35)' : 'rgba(95,75,45,0.28)');
            grd.addColorStop(1, 'rgba(0,0,0,0)');
            gctx.globalAlpha = 1;
            gctx.fillStyle = grd;
            gctx.fillRect(gx - r, gy - r, r * 2, r * 2);
        }
        gctx.globalAlpha = 1;

        const groundTex = new THREE.CanvasTexture(groundCanvas);
        groundTex.wrapS = THREE.RepeatWrapping;
        groundTex.wrapT = THREE.RepeatWrapping;
        groundTex.repeat.set(90, 90);
        groundTex.anisotropy = this.isMobileWebView ? 2 : 4;

        // Main Island Ground Surface (Expanded 520m Radius, Top sits at Y = 0.0)
        const islandGeom = new THREE.CylinderGeometry(520, 555, 3.0, this.isMobileWebView ? 48 : 72);
        const islandMat = new THREE.MeshStandardMaterial({
            map: groundTex,
            roughness: 0.75,
            metalness: 0.05
        });
        const island = new THREE.Mesh(islandGeom, islandMat);
        island.position.y = -1.5; // Top face sits at Y = 0.0!
        island.receiveShadow = allowShadows;
        this.scene.add(island);

        // Walkable ground plane at Y = 0
        this.walkableSurfaces.push({
            y: 0.0,
            minX: -510,
            maxX: 510,
            minZ: -510,
            maxZ: 510
        });

        // 3. Sandy Shoreline Ring (475m to 530m, sits at Y = 0.02)
        const sandGeom = new THREE.RingGeometry(475, 530, this.isMobileWebView ? 48 : 72);
        const sandMat = new THREE.MeshStandardMaterial({
            color: 0xE3CF9A,
            roughness: 0.9,
            metalness: 0.05,
            side: THREE.DoubleSide
        });
        const sand = new THREE.Mesh(sandGeom, sandMat);
        sand.rotation.x = -Math.PI / 2;
        sand.position.y = 0.02;
        sand.receiveShadow = allowShadows;
        this.scene.add(sand);
    }

    createRoadsAndBridges() {
        // High-Quality Asphalt Road Texture with Markings
        const roadCanvas = document.createElement('canvas');
        roadCanvas.width = 128;
        roadCanvas.height = 512;
        const rctx = roadCanvas.getContext('2d');

        // Dark Asphalt
        rctx.fillStyle = '#1E293B';
        rctx.fillRect(0, 0, 128, 512);

        // Yellow Edge Lines
        rctx.fillStyle = '#F59E0B';
        rctx.fillRect(4, 0, 4, 512);
        rctx.fillRect(120, 0, 4, 512);

        // White Dashed Center Divider Line
        rctx.fillStyle = '#F8FAFC';
        for (let y = 0; y < 512; y += 48) {
            rctx.fillRect(62, y, 4, 28);
        }

        const makeRoadMat = (repeatY) => {
            const tex = new THREE.CanvasTexture(roadCanvas);
            tex.wrapS = THREE.RepeatWrapping;
            tex.wrapT = THREE.RepeatWrapping;
            tex.repeat.set(1, repeatY);
            return new THREE.MeshStandardMaterial({ map: tex, roughness: 0.75, metalness: 0.1 });
        };

        const addRoad = (cx, cz, width, length, isEW = false, yPos = 0.04) => {
            const geom = new THREE.PlaneGeometry(width, length);
            const mat = makeRoadMat(Math.max(4, Math.round(length / 22)));
            const mesh = new THREE.Mesh(geom, mat);
            if (isEW) {
                mesh.rotation.set(-Math.PI / 2, 0, Math.PI / 2);
                this.registerRoadRect(cx, cz, length, width);
            } else {
                mesh.rotation.x = -Math.PI / 2;
                this.registerRoadRect(cx, cz, width, length);
            }
            mesh.position.set(cx, yPos, cz);
            mesh.receiveShadow = true;
            this.scene.add(mesh);
        };

        // 1. Main North-South Highway (860m long across island)
        addRoad(0, 0, 16, 860, false, 0.04);

        // 2. Main East-West Cross Highway (860m long)
        addRoad(0, 0, 16, 860, true, 0.045);

        // 3. West Downtown Commercial Avenue & Cross Street
        addRoad(-185, -30, 14, 420, false, 0.05);
        addRoad(-155, -140, 12, 310, true, 0.052);

        // 4. North-East Modern Suburb Boulevard & Cross Street
        addRoad(165, -165, 12, 330, false, 0.05);
        addRoad(155, -170, 12, 310, true, 0.052);

        // 5. South Industrial Access Road
        addRoad(-20, 210, 12, 440, true, 0.05);

        // 6. East Airbase & Supercar Runway (36m wide, 300m long at x=255, z=30..330)
        const runwayMat = new THREE.MeshStandardMaterial({ color: 0x0F172A, roughness: 0.65, metalness: 0.2 });
        const runwayGeom = new THREE.PlaneGeometry(36, 300);
        const runway = new THREE.Mesh(runwayGeom, runwayMat);
        runway.rotation.x = -Math.PI / 2;
        runway.position.set(255, 0.06, 180);
        runway.receiveShadow = true;
        this.scene.add(runway);
        this.registerRoadRect(255, 180, 46, 310);

        // Runway Yellow Dashed Center Line & Threshold Stripes
        const rwLineMat = new THREE.MeshBasicMaterial({ color: 0xF59E0B });
        const rwLine = new THREE.Mesh(new THREE.PlaneGeometry(1.8, 286), rwLineMat);
        rwLine.rotation.x = -Math.PI / 2;
        rwLine.position.set(255, 0.07, 180);
        this.scene.add(rwLine);

        // 7. Coastal Bridge extending over eastern ocean (x: 420..560)
        const bridgeGeom = new THREE.BoxGeometry(140, 1.4, 18);
        const bridgeMat = new THREE.MeshStandardMaterial({ color: 0x475569, metalness: 0.6, roughness: 0.35 });
        const bridge = new THREE.Mesh(bridgeGeom, bridgeMat);
        bridge.position.set(490, 0.7, 0);
        bridge.castShadow = true;
        bridge.receiveShadow = true;
        this.scene.add(bridge);
        this.registerRoadRect(490, 0, 145, 22);

        this.addBoxCollider(bridge.position, new THREE.Vector3(140, 1.4, 18), true, 1.4);
        this.walkableSurfaces.push({
            y: 1.4,
            minX: 420, maxX: 560,
            minZ: -9, maxZ: 9
        });
    }

    // ── WEST DOWNTOWN COMMERCIAL DISTRICT (building_city_blocks.glb + building_multistory.glb) ──
    createCityBlocksDistrict() {
        if (!window.blenderAssetLoader) return;
        const cityConfigs = [
            // North-West Commercial Blocks (between x=-100..-310, z=-250..-35, clear of West Ave x=-185 & Cross z=-140)
            { name: 'bina',     x: -115, z: -55,  rot: 0 },
            { name: 'bina.001', x: -115, z: -102, rot: Math.PI / 2 },
            { name: 'bina.002', x: -115, z: -185, rot: 0 },
            { name: 'bina.003', x: -115, z: -235, rot: 0 },
            { name: 'bina.004', x: -245, z: -55,  rot: Math.PI / 2 },
            { name: 'bina.005', x: -255, z: -105, rot: 0 },
            { name: 'bina.006', x: -245, z: -185, rot: 0 },
            { name: 'bina.007', x: -255, z: -235, rot: Math.PI / 2 },
            { name: 'bina.008', x: -305, z: -90,  rot: 0 },
            // South-West Commercial Plaza (west of West Avenue, z=+45..+145)
            { name: 'bina.009', x: -240, z: 55,   rot: 0 },
            { name: 'bina.010', x: -295, z: 65,   rot: Math.PI / 2 },
            { name: 'bina.014', x: -245, z: 125,  rot: 0 }
        ];

        const activeCity = this.isMobileWebView ? cityConfigs.filter((_, i) => i % 3 === 0) : cityConfigs;
        activeCity.forEach((cfg, idx) => {
            // Every downtown building is genuinely enterable with open doorways, interior floors & stairs!
            const bType = (idx % 3 === 0) ? 'tower4' : ((idx % 3 === 1) ? 'townhouse' : 'villa');
            const w = (bType === 'tower4') ? 15 : ((bType === 'townhouse') ? 12 : 16);
            const d = (bType === 'tower4') ? 13 : ((bType === 'townhouse') ? 12 : 14);
            this.buildAccessibleBuilding(cfg.x, cfg.z, bType, 0);
            this.registerFootprint(cfg.x, cfg.z, w / 2 + 2.5, d / 2 + 2.5);
            this.buildingConfigs.push({ x: cfg.x, z: cfg.z, w, d, type: bType, rot: 0 });
        });

        // Multi-Story Enterable Commercial Apartment Towers
        const multiConfigs = [
            { x: -140, z: 55 },
            { x: -140, z: 115 },
            { x: -305, z: -185 },
            { x: -295, z: 135 }
        ];
        const activeMulti = this.isMobileWebView ? multiConfigs.slice(0, 2) : multiConfigs;
        activeMulti.forEach((cfg, idx) => {
            const bType = (idx % 2 === 0) ? 'tower4' : 'townhouse';
            const w = (bType === 'tower4') ? 15 : 12;
            const d = (bType === 'tower4') ? 13 : 12;
            this.buildAccessibleBuilding(cfg.x, cfg.z, bType, 0);
            this.registerFootprint(cfg.x, cfg.z, w / 2 + 2.5, d / 2 + 2.5);
            this.buildingConfigs.push({ x: cfg.x, z: cfg.z, w, d, type: bType, rot: 0 });
        });
    }

    // ── NORTH-EAST MODERN RESIDENTIAL SUBURB (100% Enterable Houses & Villas) ──
    createModernResidentialDistrict() {
        const modernConfigs = [
            // South-West Quadrant of NE Suburb (x: 80..135, z: -55..-140)
            { idx: 0,  x: 92,  z: -62  },
            { idx: 1,  x: 132, z: -62  },
            { idx: 2,  x: 92,  z: -118 },
            { idx: 3,  x: 132, z: -118 },
            // South-East Quadrant of NE Suburb (x: 200..295, z: -62..-125)
            { idx: 4,  x: 205, z: -62  },
            { idx: 5,  x: 255, z: -62  },
            { idx: 6,  x: 205, z: -118 },
            { idx: 7,  x: 255, z: -118 },
            { idx: 8,  x: 300, z: -90  },
            // North-West Quadrant of NE Suburb (x: 85..135, z: -210..-285)
            { idx: 9,  x: 92,  z: -215 },
            { idx: 10, x: 132, z: -215 },
            { idx: 11, x: 112, z: -275 },
            // North-East Quadrant of NE Suburb (x: 205..270, z: -215..-275)
            { idx: 12, x: 205, z: -215 },
            { idx: 13, x: 258, z: -215 },
            { idx: 14, x: 225, z: -275 }
        ];

        const activeModern = this.isMobileWebView ? modernConfigs.filter((_, i) => i % 3 === 0) : modernConfigs;
        activeModern.forEach(cfg => {
            const bType = (cfg.idx % 3 === 2) ? 'townhouse' : 'villa';
            const w = (bType === 'townhouse') ? 12 : 16;
            const d = (bType === 'townhouse') ? 12 : 14;
            this.buildAccessibleBuilding(cfg.x, cfg.z, bType, 0);
            this.registerFootprint(cfg.x, cfg.z, w / 2 + 2.5, d / 2 + 2.5);
            this.buildingConfigs.push({ x: cfg.x, z: cfg.z, w, d, type: bType, rot: 0 });
        });
    }

    createMultiStoryBuildings() {
        // Enterable multi-floor buildings with interior stairs, balconies & rooftops — zero overlap with GLB districts!
        const allBuildingConfigs = [
            // Central Crossroads Tactical Hub (near 0,0)
            { x: 38,  z: -38,  type: 'villa',     rot: 0, w: 16, d: 14, core: true },
            { x: -42, z: -44,  type: 'townhouse', rot: 0, w: 12, d: 12, core: true },
            { x: 42,  z: 44,   type: 'barracks',  rot: 0, w: 22, d: 10, core: true },
            { x: -42, z: 42,   type: 'villa',     rot: 0, w: 16, d: 14, core: true },

            // Iconic 4-Story Enterable Tactical Towers (All 4 Floors + Rooftop Chad!)
            { x: 44,  z: -94,  type: 'tower4',    rot: 0, w: 15, d: 13, core: true },
            { x: -44, z: -108, type: 'tower4',    rot: 0, w: 15, d: 13, core: false },
            { x: 38,  z: 92,   type: 'tower4',    rot: 0, w: 15, d: 13, core: false },
            { x: -40, z: 108,  type: 'tower4',    rot: 0, w: 15, d: 13, core: true },

            // North Hills Compound (along NS Highway North)
            { x: -42, z: -180, type: 'villa',     rot: 0, w: 16, d: 14, core: true },
            { x: 40,  z: -195, type: 'townhouse', rot: 0, w: 12, d: 12, core: false },
            { x: -38, z: -275, type: 'barracks',  rot: 0, w: 22, d: 10, core: true },
            { x: 42,  z: -285, type: 'villa',     rot: 0, w: 16, d: 14, core: false },

            // South-Central Military Garrison (between EW highway and South Industrial road)
            { x: -72, z: 95,   type: 'townhouse', rot: 0, w: 12, d: 12, core: false },
            { x: -65, z: 155,  type: 'barracks',  rot: 0, w: 22, d: 10, core: true },
            { x: 48,  z: 135,  type: 'townhouse', rot: 0, w: 12, d: 12, core: true },
            { x: 105, z: 90,   type: 'villa',     rot: 0, w: 16, d: 14, core: false },
            { x: 105, z: 160,  type: 'barracks',  rot: 0, w: 22, d: 10, core: false },

            // East Airbase Hangars (flanking West side of Runway x=255)
            { x: 198, z: 105,  type: 'hangar',    rot: 0, w: 20, d: 28, core: true },
            { x: 198, z: 225,  type: 'hangar',    rot: 0, w: 20, d: 28, core: true }
        ];

        const buildingConfigs = this.isMobileWebView
            ? allBuildingConfigs.filter(c => c.core)
            : allBuildingConfigs;

        this.buildingConfigs.push(...buildingConfigs);
        buildingConfigs.forEach(cfg => {
            this.buildAccessibleBuilding(cfg.x, cfg.z, cfg.type, cfg.rot);
            this.registerFootprint(cfg.x, cfg.z, (cfg.w || 16) / 2 + 2.5, (cfg.d || 16) / 2 + 2.5);
        });
    }

    initBuildingTextures() {
        if (this._buildingMats) return this._buildingMats;

        // 1. Warm Mediterranean Stucco Plaster Texture
        const stuccoDim = this.isMobileWebView ? 128 : 256;
        const stuccoCanvas = document.createElement('canvas');
        stuccoCanvas.width = stuccoDim; stuccoCanvas.height = stuccoDim;
        const sctx = stuccoCanvas.getContext('2d');
        sctx.fillStyle = '#F5EFE6';
        sctx.fillRect(0, 0, stuccoDim, stuccoDim);
        sctx.fillStyle = '#E8DEC8';
        const speckleCount = this.isMobileWebView ? 400 : 4000;
        for (let i = 0; i < speckleCount; i++) {
            sctx.fillRect(Math.random() * stuccoDim, Math.random() * stuccoDim, 1.5, 1.5);
        }
        const stuccoTex = new THREE.CanvasTexture(stuccoCanvas);
        stuccoTex.wrapS = THREE.RepeatWrapping; stuccoTex.wrapT = THREE.RepeatWrapping;
        stuccoTex.repeat.set(3, 3);

        // 2. Cobblestone / Brick Plinth Foundation Texture
        const brickCanvas = document.createElement('canvas');
        brickCanvas.width = 256; brickCanvas.height = 256;
        const bctx = brickCanvas.getContext('2d');
        bctx.fillStyle = '#64748B';
        bctx.fillRect(0, 0, 256, 256);
        bctx.strokeStyle = '#334155';
        bctx.lineWidth = 2;
        for (let y = 0; y < 256; y += 16) {
            bctx.beginPath(); bctx.moveTo(0, y); bctx.lineTo(256, y); bctx.stroke();
            const offset = (y % 32 === 0) ? 0 : 16;
            for (let x = offset; x < 256; x += 32) {
                bctx.beginPath(); bctx.moveTo(x, y); bctx.lineTo(x, y + 16); bctx.stroke();
            }
        }
        const brickTex = new THREE.CanvasTexture(brickCanvas);
        brickTex.wrapS = THREE.RepeatWrapping; brickTex.wrapT = THREE.RepeatWrapping;
        brickTex.repeat.set(4, 4);

        // 3. Parquet Hardwood Interior Floor Texture
        const woodCanvas = document.createElement('canvas');
        woodCanvas.width = 256; woodCanvas.height = 256;
        const wctx = woodCanvas.getContext('2d');
        wctx.fillStyle = '#92400E';
        wctx.fillRect(0, 0, 256, 256);
        wctx.fillStyle = '#78350F';
        for (let y = 0; y < 256; y += 24) {
            wctx.fillRect(0, y, 256, 1.5);
            wctx.fillStyle = (y % 48 === 0) ? '#B45309' : '#78350F';
            wctx.fillRect(0, y + 1.5, 256, 22.5);
        }
        const woodTex = new THREE.CanvasTexture(woodCanvas);
        woodTex.wrapS = THREE.RepeatWrapping; woodTex.wrapT = THREE.RepeatWrapping;
        woodTex.repeat.set(3, 3);

        // 4. Terracotta Spanish Clay Roof Tile Texture
        const roofCanvas = document.createElement('canvas');
        roofCanvas.width = 256; roofCanvas.height = 256;
        const rctx = roofCanvas.getContext('2d');
        rctx.fillStyle = '#C2410C';
        rctx.fillRect(0, 0, 256, 256);
        for (let y = 0; y < 256; y += 16) {
            rctx.fillStyle = '#9A3412';
            rctx.fillRect(0, y, 256, 3);
            rctx.fillStyle = '#EA580C';
            rctx.fillRect(0, y + 3, 256, 13);
        }
        const roofTex = new THREE.CanvasTexture(roofCanvas);
        roofTex.wrapS = THREE.RepeatWrapping; roofTex.wrapT = THREE.RepeatWrapping;
        roofTex.repeat.set(4, 4);

        this._buildingMats = {
            stucco: new THREE.MeshStandardMaterial({ map: stuccoTex, roughness: 0.75, metalness: 0.05 }),
            brick: new THREE.MeshStandardMaterial({ map: brickTex, roughness: 0.85, metalness: 0.1 }),
            wood: new THREE.MeshStandardMaterial({ map: woodTex, roughness: 0.65, metalness: 0.05 }),
            roof: new THREE.MeshStandardMaterial({ map: roofTex, roughness: 0.6, metalness: 0.05 }),
            glass: new THREE.MeshStandardMaterial({ color: 0x38BDF8, roughness: 0.1, metalness: 0.8, transparent: true, opacity: 0.5 }),
            trim: new THREE.MeshStandardMaterial({ color: 0x451A03, roughness: 0.5, metalness: 0.1 }),
            concrete: new THREE.MeshStandardMaterial({ color: 0x94A3B8, roughness: 0.8, metalness: 0.1 })
        };
        return this._buildingMats;
    }

    buildAccessibleBuilding(posX, posZ, type, rotation = 0) {
        const mats = this.initBuildingTextures();

        if (type === 'villa') {
            this.buildEnterableVilla(posX, posZ, mats);
        } else if (type === 'townhouse') {
            this.buildEnterableTownhouse(posX, posZ, mats);
        } else if (type === 'tower4') {
            this.buildEnterableFourStoryTower(posX, posZ, mats);
        } else if (type === 'barracks') {
            this.buildEnterableBarracks(posX, posZ, mats);
        } else if (type === 'hangar') {
            this.buildEnterableHangar(posX, posZ, mats);
        }
    }

    // ── 1. ENTERABLE 2-STORY MEDITERRANEAN VILLA ─────────────────────────────
    buildEnterableVilla(px, pz, mats) {
        const bGroup = new THREE.Group();
        bGroup.position.set(px, 0, pz);

        const w = 14, d = 10, h1 = 3.8, h2 = 3.8, totalH = 7.6;
        const halfW = w / 2, halfD = d / 2;

        // Ground Floor Parquet Slab (top surface flush at Y = 0.20)
        const floor1 = new THREE.Mesh(new THREE.BoxGeometry(w, 0.2, d), mats.wood);
        floor1.position.set(0, 0.1, 0);
        floor1.receiveShadow = true;
        bGroup.add(floor1);

        this.walkableSurfaces.push({
            y: 0.20,
            minX: px - halfW - 0.3, maxX: px + halfW + 0.3,
            minZ: pz - halfD - 0.3, maxZ: pz + halfD + 0.3
        });

        // Record interior ground, 2nd floor & rooftop points for rich building loot
        this.enterableRoomSpawns.push(
            { x: px + 2.2, y: 0.35, z: pz + 0.5 },
            { x: px - 1.5, y: 4.15, z: pz + 1.2 },
            { x: px + 1.8, y: 7.95, z: pz - 0.8 }
        );

        // Stone Base Plinth Around Exterior
        const plinth = new THREE.Mesh(new THREE.BoxGeometry(w + 0.5, 0.18, d + 0.5), mats.brick);
        plinth.position.set(0, 0.09, 0);
        bGroup.add(plinth);

        // FLOOR 1 EXTERIOR WALLS — Wide 3.6m Open Front (+Z) & Back (-Z) Doorways so you can walk straight in!
        for (const zSign of [1, -1]) {
            const cz = zSign * halfD;
            const fwL = new THREE.Mesh(new THREE.BoxGeometry(5.2, h1, 0.4), mats.stucco);
            fwL.position.set(-4.4, h1 / 2, cz);
            fwL.castShadow = true; bGroup.add(fwL);
            this.addBoxCollider(new THREE.Vector3(px - 4.4, h1 / 2, pz + cz), new THREE.Vector3(5.2, h1, 0.4), true, h1);

            const fwR = new THREE.Mesh(new THREE.BoxGeometry(5.2, h1, 0.4), mats.stucco);
            fwR.position.set(4.4, h1 / 2, cz);
            fwR.castShadow = true; bGroup.add(fwR);
            this.addBoxCollider(new THREE.Vector3(px + 4.4, h1 / 2, pz + cz), new THREE.Vector3(5.2, h1, 0.4), true, h1);

            // Overhead Doorway Lintel Header (above 2.75m — clear walk-through!)
            const doorLintel = new THREE.Mesh(new THREE.BoxGeometry(3.8, h1 - 2.75, 0.45), mats.trim);
            doorLintel.position.set(0, 2.75 + (h1 - 2.75) / 2, cz);
            bGroup.add(doorLintel);
        }

        // Left & Right Walls
        const lw = new THREE.Mesh(new THREE.BoxGeometry(0.4, h1, d), mats.stucco);
        lw.position.set(-halfW, h1 / 2, 0);
        lw.castShadow = true; bGroup.add(lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, h1 / 2, pz), new THREE.Vector3(0.4, h1, d), true, h1);

        const rw = new THREE.Mesh(new THREE.BoxGeometry(0.4, h1, d), mats.stucco);
        rw.position.set(halfW, h1 / 2, 0);
        rw.castShadow = true; bGroup.add(rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, h1 / 2, pz), new THREE.Vector3(0.4, h1, d), true, h1);

        // STAIRCASE 1: GROUND TO FLOOR 2 (Inner left wall, front to back)
        const stepWidth = 2.0;
        const stepRun = 5.0;
        const stairStartX = -halfW + 0.6 + stepWidth / 2;
        const stairStartZ = -halfD + 1.2;
        this.addStairFlightVisual(bGroup, stairStartX, stairStartZ, 1, 0, h1, stepWidth, stepRun, mats.trim);

        // Smooth elevation ramp for Staircase 1
        this.addWalkableRamp(
            px + stairStartX - stepWidth / 2 - 0.2,
            px + stairStartX + stepWidth / 2 + 0.2,
            pz + stairStartZ - 0.2,
            pz + stairStartZ + stepRun + 0.4,
            0.1, h1, 1, 'z'
        );

        // FLOOR 2 SLAB (Y = 3.8, leaves left stair opening clear!)
        const f2Right = new THREE.Mesh(new THREE.BoxGeometry(w - 3.0, 0.25, d), mats.wood);
        f2Right.position.set(1.5, h1, 0);
        f2Right.receiveShadow = true;
        bGroup.add(f2Right);

        this.walkableSurfaces.push({
            y: h1,
            minX: px - halfW + 2.8, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        // Floor 2 back landing connecting top of stairs
        const f2BackLanding = new THREE.Mesh(new THREE.BoxGeometry(3.0, 0.25, d - stepRun - 1.2), mats.wood);
        f2BackLanding.position.set(-halfW + 1.5, h1, halfD - (d - stepRun - 1.2) / 2);
        bGroup.add(f2BackLanding);

        this.walkableSurfaces.push({
            y: h1,
            minX: px - halfW, maxX: px - halfW + 3.0,
            minZ: pz + halfD - (d - stepRun - 1.2), maxZ: pz + halfD
        });

        // FLOOR 2 WALLS & BALCONY (Y = 3.8 to 7.6)
        const f2FwL = new THREE.Mesh(new THREE.BoxGeometry(5.2, h2, 0.4), mats.stucco);
        f2FwL.position.set(-4.2, h1 + h2 / 2, halfD);
        bGroup.add(f2FwL);
        this.addBoxCollider(new THREE.Vector3(px - 4.2, h1 + h2 / 2, pz + halfD), new THREE.Vector3(5.2, h2, 0.4), true, totalH);

        const f2FwR = new THREE.Mesh(new THREE.BoxGeometry(5.2, h2, 0.4), mats.stucco);
        f2FwR.position.set(4.2, h1 + h2 / 2, halfD);
        bGroup.add(f2FwR);
        this.addBoxCollider(new THREE.Vector3(px + 4.2, h1 + h2 / 2, pz + halfD), new THREE.Vector3(5.2, h2, 0.4), true, totalH);

        // Front Balcony Terrace (Extending 2.5m forward from 2nd floor)
        const balconyFloor = new THREE.Mesh(new THREE.BoxGeometry(6.5, 0.25, 2.5), mats.brick);
        balconyFloor.position.set(0, h1, halfD + 1.25);
        bGroup.add(balconyFloor);
        this.walkableSurfaces.push({
            y: h1,
            minX: px - 3.25, maxX: px + 3.25,
            minZ: pz + halfD, maxZ: pz + halfD + 2.5
        });

        const railing = new THREE.Mesh(new THREE.BoxGeometry(6.5, 0.9, 0.15), mats.trim);
        railing.position.set(0, h1 + 0.45, halfD + 2.45);
        bGroup.add(railing);
        this.addBoxCollider(new THREE.Vector3(px, h1 + 0.45, pz + halfD + 2.45), new THREE.Vector3(6.5, 0.9, 0.15), true, h1 + 0.9);

        // Floor 2 Perimeter Walls
        const f2Bw = new THREE.Mesh(new THREE.BoxGeometry(w, h2, 0.4), mats.stucco);
        f2Bw.position.set(0, h1 + h2 / 2, -halfD);
        bGroup.add(f2Bw);
        this.addBoxCollider(new THREE.Vector3(px, h1 + h2 / 2, pz - halfD), new THREE.Vector3(w, h2, 0.4), true, totalH);

        const f2Lw = new THREE.Mesh(new THREE.BoxGeometry(0.4, h2, d), mats.stucco);
        f2Lw.position.set(-halfW, h1 + h2 / 2, 0);
        bGroup.add(f2Lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, h1 + h2 / 2, pz), new THREE.Vector3(0.4, h2, d), true, totalH);

        const f2Rw = new THREE.Mesh(new THREE.BoxGeometry(0.4, h2, d), mats.stucco);
        f2Rw.position.set(halfW, h1 + h2 / 2, 0);
        bGroup.add(f2Rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, h1 + h2 / 2, pz), new THREE.Vector3(0.4, h2, d), true, totalH);

        // STAIRCASE 2: FLOOR 2 TO ROOFTOP (Along inner right wall, back to front)
        const stair2StartX = halfW - 0.6 - stepWidth / 2;
        const stair2StartZ = halfD - 1.2;
        this.addStairFlightVisual(bGroup, stair2StartX, stair2StartZ, -1, h1, h2, stepWidth, stepRun, mats.trim);

        // Walkable ramp for Staircase 2
        this.addWalkableRamp(
            px + stair2StartX - stepWidth / 2 - 0.2,
            px + stair2StartX + stepWidth / 2 + 0.2,
            pz + stair2StartZ - stepRun - 0.4,
            pz + stair2StartZ + 0.2,
            h1, totalH, -1, 'z'
        );

        // ROOFTOP SLAB WITH OPEN STAIRWELL (Y = 7.6)
        const roofLeft = new THREE.Mesh(new THREE.BoxGeometry(w - 3.0, 0.35, d), mats.roof);
        roofLeft.position.set(-1.5, totalH, 0);
        roofLeft.receiveShadow = true;
        bGroup.add(roofLeft);

        this.walkableSurfaces.push({
            y: totalH,
            minX: px - halfW, maxX: px + halfW - 2.8,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        // Front roof section forward of the stair exit:
        const roofFrontRight = new THREE.Mesh(new THREE.BoxGeometry(3.0, 0.35, d - stepRun - 1.2), mats.roof);
        roofFrontRight.position.set(halfW - 1.5, totalH, -halfD + (d - stepRun - 1.2) / 2);
        bGroup.add(roofFrontRight);

        this.walkableSurfaces.push({
            y: totalH,
            minX: px + halfW - 3.0, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz - halfD + (d - stepRun - 1.2)
        });

        // 1.0m High Parapet Walls with Sniper Slits on Rooftop
        const parapetFront = new THREE.Mesh(new THREE.BoxGeometry(w, 1.0, 0.25), mats.brick);
        parapetFront.position.set(0, totalH + 0.5, halfD);
        bGroup.add(parapetFront);
        this.addBoxCollider(new THREE.Vector3(px, totalH + 0.5, pz + halfD), new THREE.Vector3(w, 1.0, 0.25), true, totalH + 1.0);

        const parapetBack = new THREE.Mesh(new THREE.BoxGeometry(w, 1.0, 0.25), mats.brick);
        parapetBack.position.set(0, totalH + 0.5, -halfD);
        bGroup.add(parapetBack);
        this.addBoxCollider(new THREE.Vector3(px, totalH + 0.5, pz - halfD), new THREE.Vector3(w, 1.0, 0.25), true, totalH + 1.0);

        const parapetLeft = new THREE.Mesh(new THREE.BoxGeometry(0.25, 1.0, d), mats.brick);
        parapetLeft.position.set(-halfW, totalH + 0.5, 0);
        bGroup.add(parapetLeft);
        this.addBoxCollider(new THREE.Vector3(px - halfW, totalH + 0.5, pz), new THREE.Vector3(0.25, 1.0, d), true, totalH + 1.0);

        const parapetRight = new THREE.Mesh(new THREE.BoxGeometry(0.25, 1.0, d), mats.brick);
        parapetRight.position.set(halfW, totalH + 0.5, 0);
        bGroup.add(parapetRight);
        this.addBoxCollider(new THREE.Vector3(px + halfW, totalH + 0.5, pz), new THREE.Vector3(0.25, 1.0, d), true, totalH + 1.0);

        // Tactical Rooftop Sniper Crate (High ground vantage)
        const crateGeom = new THREE.BoxGeometry(1.2, 0.8, 1.2);
        const crateMat = new THREE.MeshStandardMaterial({ color: 0x78350F, roughness: 0.8 });
        const roofCrate = new THREE.Mesh(crateGeom, crateMat);
        roofCrate.position.set(-3.5, totalH + 0.4, -2.5);
        bGroup.add(roofCrate);
        this.addBoxCollider(new THREE.Vector3(px - 3.5, totalH + 0.4, pz - 2.5), new THREE.Vector3(1.2, 0.8, 1.2), true, totalH + 0.8);

        this.scene.add(bGroup);
    }

    // ── 2. ENTERABLE 3-STORY TACTICAL TOWNHOUSE ──────────────────────────────
    buildEnterableTownhouse(px, pz, mats) {
        const bGroup = new THREE.Group();
        bGroup.position.set(px, 0, pz);

        const w = 10, d = 10, fH = 3.8, totalH = 11.4;
        const halfW = w / 2, halfD = d / 2;

        // Base Floor (top surface flush at Y = 0.20)
        const baseFloor = new THREE.Mesh(new THREE.BoxGeometry(w, 0.2, d), mats.concrete);
        baseFloor.position.set(0, 0.1, 0);
        bGroup.add(baseFloor);

        this.walkableSurfaces.push({
            y: 0.20,
            minX: px - halfW - 0.3, maxX: px + halfW + 0.3,
            minZ: pz - halfD - 0.3, maxZ: pz + halfD + 0.3
        });

        this.enterableRoomSpawns.push(
            { x: px + 1.5, y: 0.36, z: pz + 0.4 },
            { x: px + 1.2, y: 4.15, z: pz - 0.6 },
            { x: px - 0.8, y: 7.95, z: pz + 0.8 },
            { x: px + 1.2, y: 11.75, z: pz - 0.6 }
        );

        // Floor 1 Walls — Wide 3.2m Open Front (+Z) & Back (-Z) Doorways!
        for (const zSign of [1, -1]) {
            const cz = zSign * halfD;
            const fwL = new THREE.Mesh(new THREE.BoxGeometry(3.4, fH, 0.4), mats.brick);
            fwL.position.set(-3.3, fH / 2, cz);
            bGroup.add(fwL);
            this.addBoxCollider(new THREE.Vector3(px - 3.3, fH / 2, pz + cz), new THREE.Vector3(3.4, fH, 0.4), true, fH);

            const fwR = new THREE.Mesh(new THREE.BoxGeometry(3.4, fH, 0.4), mats.brick);
            fwR.position.set(3.3, fH / 2, cz);
            bGroup.add(fwR);
            this.addBoxCollider(new THREE.Vector3(px + 3.3, fH / 2, pz + cz), new THREE.Vector3(3.4, fH, 0.4), true, fH);

            const lintel = new THREE.Mesh(new THREE.BoxGeometry(3.4, fH - 2.75, 0.44), mats.trim);
            lintel.position.set(0, 2.75 + (fH - 2.75) / 2, cz);
            bGroup.add(lintel);
        }

        const lw = new THREE.Mesh(new THREE.BoxGeometry(0.4, fH, d), mats.brick);
        lw.position.set(-halfW, fH / 2, 0);
        bGroup.add(lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, fH / 2, pz), new THREE.Vector3(0.4, fH, d), true, fH);

        const rw = new THREE.Mesh(new THREE.BoxGeometry(0.4, fH, d), mats.brick);
        rw.position.set(halfW, fH / 2, 0);
        bGroup.add(rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, fH / 2, pz), new THREE.Vector3(0.4, fH, d), true, fH);

        // STAIRS 1: GROUND TO FLOOR 2 (Left wall, front to back)
        const stepW = 1.8;
        const stepRun = 4.8;
        const s1X = -halfW + 0.5 + stepW / 2;
        const s1Z = -halfD + 1.0;
        this.addStairFlightVisual(bGroup, s1X, s1Z, 1, 0, fH, stepW, stepRun, mats.trim);

        this.addWalkableRamp(
            px + s1X - stepW / 2 - 0.2,
            px + s1X + stepW / 2 + 0.2,
            pz + s1Z - 0.2,
            pz + s1Z + stepRun + 0.4,
            0.1, fH, 1, 'z'
        );

        // FLOOR 2 SLAB (Y = 3.8)
        const f2Slab = new THREE.Mesh(new THREE.BoxGeometry(w - 2.5, 0.25, d), mats.concrete);
        f2Slab.position.set(1.25, fH, 0);
        bGroup.add(f2Slab);

        this.walkableSurfaces.push({
            y: fH,
            minX: px - halfW + 2.3, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        // Floor 2 back landing:
        const f2BackLanding = new THREE.Mesh(new THREE.BoxGeometry(2.5, 0.25, d - stepRun - 1.0), mats.concrete);
        f2BackLanding.position.set(-halfW + 1.25, fH, halfD - (d - stepRun - 1.0) / 2);
        bGroup.add(f2BackLanding);

        this.walkableSurfaces.push({
            y: fH,
            minX: px - halfW, maxX: px - halfW + 2.5,
            minZ: pz + halfD - (d - stepRun - 1.0), maxZ: pz + halfD
        });

        // Floor 2 Perimeter Walls & Balcony
        const f2bw = new THREE.Mesh(new THREE.BoxGeometry(w, fH, 0.4), mats.stucco);
        f2bw.position.set(0, fH + fH / 2, -halfD);
        bGroup.add(f2bw);
        this.addBoxCollider(new THREE.Vector3(px, fH + fH / 2, pz - halfD), new THREE.Vector3(w, fH, 0.4), true, fH * 2);

        const f2lw = new THREE.Mesh(new THREE.BoxGeometry(0.4, fH, d), mats.stucco);
        f2lw.position.set(-halfW, fH + fH / 2, 0);
        bGroup.add(f2lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, fH + fH / 2, pz), new THREE.Vector3(0.4, fH, d), true, fH * 2);

        const f2rw = new THREE.Mesh(new THREE.BoxGeometry(0.4, fH, d), mats.stucco);
        f2rw.position.set(halfW, fH + fH / 2, 0);
        bGroup.add(f2rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, fH + fH / 2, pz), new THREE.Vector3(0.4, fH, d), true, fH * 2);

        // Floor 2 Front Wall with safe waist-high shooting window (prevents falling off Floor 2)
        const f2fwL = new THREE.Mesh(new THREE.BoxGeometry(3.2, fH, 0.4), mats.stucco);
        f2fwL.position.set(-3.4, fH + fH / 2, halfD);
        bGroup.add(f2fwL);
        this.addBoxCollider(new THREE.Vector3(px - 3.4, fH + fH / 2, pz + halfD), new THREE.Vector3(3.2, fH, 0.4), true, fH * 2);

        const f2fwR = new THREE.Mesh(new THREE.BoxGeometry(3.2, fH, 0.4), mats.stucco);
        f2fwR.position.set(3.4, fH + fH / 2, halfD);
        bGroup.add(f2fwR);
        this.addBoxCollider(new THREE.Vector3(px + 3.4, fH + fH / 2, pz + halfD), new THREE.Vector3(3.2, fH, 0.4), true, fH * 2);

        const f2Sill = new THREE.Mesh(new THREE.BoxGeometry(3.8, 1.1, 0.4), mats.trim);
        f2Sill.position.set(0, fH + 0.55, halfD);
        bGroup.add(f2Sill);
        this.addBoxCollider(new THREE.Vector3(px, fH + 0.55, pz + halfD), new THREE.Vector3(3.8, 1.1, 0.4), true, fH + 1.1);

        const f2Header = new THREE.Mesh(new THREE.BoxGeometry(3.8, 0.9, 0.4), mats.stucco);
        f2Header.position.set(0, fH + fH - 0.45, halfD);
        bGroup.add(f2Header);

        // STAIRS 2: FLOOR 2 TO FLOOR 3 (Right wall, back to front)
        const s2X = halfW - 0.5 - stepW / 2;
        const s2Z = halfD - 1.0;
        this.addStairFlightVisual(bGroup, s2X, s2Z, -1, fH, fH, stepW, stepRun, mats.trim);

        this.addWalkableRamp(
            px + s2X - stepW / 2 - 0.2,
            px + s2X + stepW / 2 + 0.2,
            pz + s2Z - stepRun - 0.4,
            pz + s2Z + 0.2,
            fH, fH * 2, -1, 'z'
        );

        // FLOOR 3 SLAB (Y = 7.6)
        const f3Slab = new THREE.Mesh(new THREE.BoxGeometry(w - 2.5, 0.25, d), mats.concrete);
        f3Slab.position.set(-1.25, fH * 2, 0);
        bGroup.add(f3Slab);

        this.walkableSurfaces.push({
            y: fH * 2,
            minX: px - halfW, maxX: px + halfW - 2.3,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        const f3FrontLanding = new THREE.Mesh(new THREE.BoxGeometry(2.5, 0.25, d - stepRun - 1.0), mats.concrete);
        f3FrontLanding.position.set(halfW - 1.25, fH * 2, -halfD + (d - stepRun - 1.0) / 2);
        bGroup.add(f3FrontLanding);

        this.walkableSurfaces.push({
            y: fH * 2,
            minX: px + halfW - 2.5, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz - halfD + (d - stepRun - 1.0)
        });

        // Floor 3 Walls
        const f3bw = new THREE.Mesh(new THREE.BoxGeometry(w, fH, 0.4), mats.stucco);
        f3bw.position.set(0, fH * 2 + fH / 2, -halfD);
        bGroup.add(f3bw);
        this.addBoxCollider(new THREE.Vector3(px, fH * 2 + fH / 2, pz - halfD), new THREE.Vector3(w, fH, 0.4), true, totalH);

        const f3lw = new THREE.Mesh(new THREE.BoxGeometry(0.4, fH, d), mats.stucco);
        f3lw.position.set(-halfW, fH * 2 + fH / 2, 0);
        bGroup.add(f3lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, fH * 2 + fH / 2, pz), new THREE.Vector3(0.4, fH, d), true, totalH);

        const f3rw = new THREE.Mesh(new THREE.BoxGeometry(0.4, fH, d), mats.stucco);
        f3rw.position.set(halfW, fH * 2 + fH / 2, 0);
        bGroup.add(f3rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, fH * 2 + fH / 2, pz), new THREE.Vector3(0.4, fH, d), true, totalH);

        // Floor 3 Front Wall with panoramic tactical window sill
        const f3fwL = new THREE.Mesh(new THREE.BoxGeometry(3.2, fH, 0.4), mats.stucco);
        f3fwL.position.set(-3.4, fH * 2 + fH / 2, halfD);
        bGroup.add(f3fwL);
        this.addBoxCollider(new THREE.Vector3(px - 3.4, fH * 2 + fH / 2, pz + halfD), new THREE.Vector3(3.2, fH, 0.4), true, totalH);

        const f3fwR = new THREE.Mesh(new THREE.BoxGeometry(3.2, fH, 0.4), mats.stucco);
        f3fwR.position.set(3.4, fH * 2 + fH / 2, halfD);
        bGroup.add(f3fwR);
        this.addBoxCollider(new THREE.Vector3(px + 3.4, fH * 2 + fH / 2, pz + halfD), new THREE.Vector3(3.2, fH, 0.4), true, totalH);

        const f3Sill = new THREE.Mesh(new THREE.BoxGeometry(3.8, 1.1, 0.4), mats.trim);
        f3Sill.position.set(0, fH * 2 + 0.55, halfD);
        bGroup.add(f3Sill);
        this.addBoxCollider(new THREE.Vector3(px, fH * 2 + 0.55, pz + halfD), new THREE.Vector3(3.8, 1.1, 0.4), true, fH * 2 + 1.1);

        const f3Header = new THREE.Mesh(new THREE.BoxGeometry(3.8, 0.9, 0.4), mats.stucco);
        f3Header.position.set(0, fH * 2 + fH - 0.45, halfD);
        bGroup.add(f3Header);

        // STAIRS 3: FLOOR 3 TO ROOFTOP OBSERVATION DECK (Left wall, front to back)
        this.addStairFlightVisual(bGroup, s1X, s1Z, 1, fH * 2, fH, stepW, stepRun, mats.trim);

        this.addWalkableRamp(
            px + s1X - stepW / 2 - 0.2,
            px + s1X + stepW / 2 + 0.2,
            pz + s1Z - 0.2,
            pz + s1Z + stepRun + 0.4,
            fH * 2, totalH, 1, 'z'
        );

        // ROOFTOP SLAB (Y = 11.4) WITH STAIR OPENING
        const roofSlabRight = new THREE.Mesh(new THREE.BoxGeometry(w - 2.5, 0.35, d), mats.concrete);
        roofSlabRight.position.set(1.25, totalH, 0);
        bGroup.add(roofSlabRight);

        this.walkableSurfaces.push({
            y: totalH,
            minX: px - halfW + 2.3, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        const roofBackLanding = new THREE.Mesh(new THREE.BoxGeometry(2.5, 0.35, d - stepRun - 1.0), mats.concrete);
        roofBackLanding.position.set(-halfW + 1.25, totalH, halfD - (d - stepRun - 1.0) / 2);
        bGroup.add(roofBackLanding);

        this.walkableSurfaces.push({
            y: totalH,
            minX: px - halfW, maxX: px - halfW + 2.5,
            minZ: pz + halfD - (d - stepRun - 1.0), maxZ: pz + halfD
        });

        // Rooftop Sniper Parapet (1.0m high) on all 4 edges
        const pFront = new THREE.Mesh(new THREE.BoxGeometry(w, 1.0, 0.3), mats.brick);
        pFront.position.set(0, totalH + 0.5, halfD);
        bGroup.add(pFront);
        this.addBoxCollider(new THREE.Vector3(px, totalH + 0.5, pz + halfD), new THREE.Vector3(w, 1.0, 0.3), true, totalH + 1.0);

        const pBack = new THREE.Mesh(new THREE.BoxGeometry(w, 1.0, 0.3), mats.brick);
        pBack.position.set(0, totalH + 0.5, -halfD);
        bGroup.add(pBack);
        this.addBoxCollider(new THREE.Vector3(px, totalH + 0.5, pz - halfD), new THREE.Vector3(w, 1.0, 0.3), true, totalH + 1.0);

        const pLeft = new THREE.Mesh(new THREE.BoxGeometry(0.3, 1.0, d), mats.brick);
        pLeft.position.set(-halfW, totalH + 0.5, 0);
        bGroup.add(pLeft);
        this.addBoxCollider(new THREE.Vector3(px - halfW, totalH + 0.5, pz), new THREE.Vector3(0.3, 1.0, d), true, totalH + 1.0);

        const pRight = new THREE.Mesh(new THREE.BoxGeometry(0.3, 1.0, d), mats.brick);
        pRight.position.set(halfW, totalH + 0.5, 0);
        bGroup.add(pRight);
        this.addBoxCollider(new THREE.Vector3(px + halfW, totalH + 0.5, pz), new THREE.Vector3(0.3, 1.0, d), true, totalH + 1.0);

        // Tactical Sniper Deck Box on Roof
        const deckCrate = new THREE.Mesh(new THREE.BoxGeometry(1.4, 0.8, 1.4), mats.concrete);
        deckCrate.position.set(2.0, totalH + 0.4, 2.0);
        bGroup.add(deckCrate);
        this.addBoxCollider(new THREE.Vector3(px + 2.0, totalH + 0.4, pz + 2.0), new THREE.Vector3(1.4, 0.8, 1.4), true, totalH + 0.8);

        this.scene.add(bGroup);
    }

    // ── 2b. ENTERABLE 4-STORY TACTICAL TOWER (4 FULL FLOORS + WALKABLE ROOFTOP CHAD) ──
    buildEnterableFourStoryTower(px, pz, mats) {
        const bGroup = new THREE.Group();
        bGroup.position.set(px, 0, pz);

        const w = 14, d = 12, fH = 3.8;
        const floors = 4;
        const totalH = fH * floors; // 15.2m Rooftop Chad!
        const halfW = w / 2, halfD = d / 2;

        // Distinct vibrant exterior trim material so 4-story towers stand out tactically
        if (!this._towerAccentMat) {
            this._towerAccentMat = new THREE.MeshStandardMaterial({ color: 0x1D4ED8, roughness: 0.45, metalness: 0.25 });
            this._towerGoldTrim  = new THREE.MeshStandardMaterial({ color: 0xF59E0B, roughness: 0.35, metalness: 0.55 });
            this._towerStairMat  = new THREE.MeshStandardMaterial({ color: 0x334155, roughness: 0.65, metalness: 0.30 });
            this._towerBeaconMat = new THREE.MeshBasicMaterial({ color: 0x38BDF8 });
        }

        // Ground Floor Base Slab (top surface flush at Y = 0.22)
        const baseFloor = new THREE.Mesh(new THREE.BoxGeometry(w, 0.24, d), mats.concrete);
        baseFloor.position.set(0, 0.1, 0);
        bGroup.add(baseFloor);
        this.walkableSurfaces.push({
            y: 0.22,
            minX: px - halfW - 0.3, maxX: px + halfW + 0.3,
            minZ: pz - halfD - 0.3, maxZ: pz + halfD + 0.3
        });

        this.enterableRoomSpawns.push(
            { x: px + 2.0, y: 0.38, z: pz },
            { x: px - 1.2, y: 4.15, z: pz + 1.0 },
            { x: px + 1.6, y: 7.95, z: pz - 0.8 },
            { x: px + 0.5, y: 11.75, z: pz + 0.8 },
            { x: px + 1.5, y: 15.55, z: pz - 1.2 }
        );

        const numSteps = 11;
        const stepW = 2.2;
        const stepRun = 5.6;
        const stepD = stepRun / numSteps;
        const stepH = fH / numSteps;
        const stairStripW = 2.9;

        const addWallWithWindow = (cx, cy, cz, len, isZAxis, wallMat) => {
            const winW = 4.0;
            const sideLen = (len - winW) / 2;
            const thick = 0.4;
            if (!isZAxis) {
                // Wall along X axis
                const segL = new THREE.Mesh(new THREE.BoxGeometry(sideLen, fH, thick), wallMat);
                segL.position.set(cx - (winW / 2 + sideLen / 2), cy + fH / 2, cz);
                bGroup.add(segL);
                this.addBoxCollider(new THREE.Vector3(px + segL.position.x, segL.position.y, pz + cz), new THREE.Vector3(sideLen, fH, thick), true, cy + fH);

                const segR = new THREE.Mesh(new THREE.BoxGeometry(sideLen, fH, thick), wallMat);
                segR.position.set(cx + (winW / 2 + sideLen / 2), cy + fH / 2, cz);
                bGroup.add(segR);
                this.addBoxCollider(new THREE.Vector3(px + segR.position.x, segR.position.y, pz + cz), new THREE.Vector3(sideLen, fH, thick), true, cy + fH);

                // Waist-high protective shooting sill (1.1m)
                const sill = new THREE.Mesh(new THREE.BoxGeometry(winW + 0.1, 1.1, thick), this._towerAccentMat);
                sill.position.set(cx, cy + 0.55, cz);
                bGroup.add(sill);
                this.addBoxCollider(new THREE.Vector3(px + cx, cy + 0.55, pz + cz), new THREE.Vector3(winW + 0.1, 1.1, thick), true, cy + 1.1);

                // Overhead lintel
                const lintel = new THREE.Mesh(new THREE.BoxGeometry(winW + 0.1, 0.85, thick), wallMat);
                lintel.position.set(cx, cy + fH - 0.425, cz);
                bGroup.add(lintel);
            } else {
                // Wall along Z axis
                const segL = new THREE.Mesh(new THREE.BoxGeometry(thick, fH, sideLen), wallMat);
                segL.position.set(cx, cy + fH / 2, cz - (winW / 2 + sideLen / 2));
                bGroup.add(segL);
                this.addBoxCollider(new THREE.Vector3(px + cx, segL.position.y, pz + segL.position.z), new THREE.Vector3(thick, fH, sideLen), true, cy + fH);

                const segR = new THREE.Mesh(new THREE.BoxGeometry(thick, fH, sideLen), wallMat);
                segR.position.set(cx, cy + fH / 2, cz + (winW / 2 + sideLen / 2));
                bGroup.add(segR);
                this.addBoxCollider(new THREE.Vector3(px + cx, segR.position.y, pz + segR.position.z), new THREE.Vector3(thick, fH, sideLen), true, cy + fH);

                const sill = new THREE.Mesh(new THREE.BoxGeometry(thick, 1.1, winW + 0.1), this._towerAccentMat);
                sill.position.set(cx, cy + 0.55, cz);
                bGroup.add(sill);
                this.addBoxCollider(new THREE.Vector3(px + cx, cy + 0.55, pz + cz), new THREE.Vector3(thick, 1.1, winW + 0.1), true, cy + 1.1);

                const lintel = new THREE.Mesh(new THREE.BoxGeometry(thick, 0.85, winW + 0.1), wallMat);
                lintel.position.set(cx, cy + fH - 0.425, cz);
                bGroup.add(lintel);
            }
        };

        // Build all 4 floors + alternating staircases leading up to Rooftop Chad (Y = 15.2m)
        for (let fl = 0; fl < floors; fl++) {
            const baseY = fl * fH;
            const topY = (fl + 1) * fH;
            const wallMat = (fl === 0) ? mats.brick : mats.stucco;

            // Exterior decorative gold floor band
            const bandF = new THREE.Mesh(new THREE.BoxGeometry(w + 0.25, 0.22, 0.16), this._towerGoldTrim);
            bandF.position.set(0, topY, halfD + 0.18);
            bGroup.add(bandF);
            const bandB = bandF.clone();
            bandB.position.z = -halfD - 0.18;
            bGroup.add(bandB);

            if (fl === 0) {
                // Ground floor: Wide 3.6m open front (+Z) and back (-Z) double tactical doorways!
                const sideW = (w - 3.6) / 2;
                for (const zSign of [1, -1]) {
                    const cz = zSign * halfD;
                    const wl = new THREE.Mesh(new THREE.BoxGeometry(sideW, fH, 0.4), wallMat);
                    wl.position.set(-(1.8 + sideW / 2), baseY + fH / 2, cz);
                    bGroup.add(wl);
                    this.addBoxCollider(new THREE.Vector3(px + wl.position.x, wl.position.y, pz + cz), new THREE.Vector3(sideW, fH, 0.4), true, topY);

                    const wr = new THREE.Mesh(new THREE.BoxGeometry(sideW, fH, 0.4), wallMat);
                    wr.position.set(1.8 + sideW / 2, baseY + fH / 2, cz);
                    bGroup.add(wr);
                    this.addBoxCollider(new THREE.Vector3(px + wr.position.x, wr.position.y, pz + cz), new THREE.Vector3(sideW, fH, 0.4), true, topY);

                    const lintel = new THREE.Mesh(new THREE.BoxGeometry(3.8, fH - 2.75, 0.45), this._towerAccentMat);
                    lintel.position.set(0, 2.75 + (fH - 2.75) / 2, cz);
                    bGroup.add(lintel);
                }
                addWallWithWindow(-halfW, baseY, 0, d, true, wallMat);
                addWallWithWindow( halfW, baseY, 0, d, true, wallMat);
            } else {
                // Floors 2, 3, 4: All 4 perimeter walls with tactical sniper windows
                addWallWithWindow(0, baseY,  halfD, w, false, wallMat);
                addWallWithWindow(0, baseY, -halfD, w, false, wallMat);
                addWallWithWindow(-halfW, baseY, 0, d, true, wallMat);
                addWallWithWindow( halfW, baseY, 0, d, true, wallMat);
            }

            // Alternating Interior Staircase (Even floors: left side climbing +Z; Odd floors: right side climbing -Z)
            const climbLeft = (fl % 2 === 0);
            const stairX = climbLeft ? (-halfW + 0.45 + stepW / 2) : (halfW - 0.45 - stepW / 2);
            const stairStartZ = climbLeft ? (-halfD + 1.4) : (halfD - 1.4);
            const dirZ = climbLeft ? 1 : -1;
            this.addStairFlightVisual(bGroup, stairX, stairStartZ, dirZ, baseY, fH, stepW, stepRun, this._towerStairMat);

            // Smooth walkable ramp spanning entire flight with generous landing overlap (+0.35m)
            const rMinZ = climbLeft ? (pz + stairStartZ - 0.25) : (pz + stairStartZ - stepRun - 0.35);
            const rMaxZ = climbLeft ? (pz + stairStartZ + stepRun + 0.35) : (pz + stairStartZ + 0.25);
            this.addWalkableRamp(
                px + stairX - stepW / 2 - 0.25,
                px + stairX + stepW / 2 + 0.25,
                rMinZ, rMaxZ,
                Math.max(0.1, baseY), topY, dirZ, 'z'
            );

            // Upper Floor Slab (at Y = topY) leaving clean stairwell opening for this flight!
            const mainSlabW = w - stairStripW;
            const mainSlabCenterX = climbLeft ? (stairStripW / 2) : (-stairStripW / 2);
            const mainSlab = new THREE.Mesh(new THREE.BoxGeometry(mainSlabW, 0.28, d), mats.concrete);
            mainSlab.position.set(mainSlabCenterX, topY, 0);
            bGroup.add(mainSlab);

            this.walkableSurfaces.push({
                y: topY,
                minX: px + mainSlabCenterX - mainSlabW / 2 - 0.15,
                maxX: px + mainSlabCenterX + mainSlabW / 2 + 0.15,
                minZ: pz - halfD,
                maxZ: pz + halfD
            });

            // Landing deck directly at top of stairs so player steps effortlessly onto next floor / rooftop
            const landingDepth = d - stepRun - 1.4;
            const landingX = climbLeft ? (-halfW + stairStripW / 2) : (halfW - stairStripW / 2);
            const landingZ = climbLeft ? (halfD - landingDepth / 2) : (-halfD + landingDepth / 2);
            const landingSlab = new THREE.Mesh(new THREE.BoxGeometry(stairStripW, 0.28, landingDepth), mats.concrete);
            landingSlab.position.set(landingX, topY, landingZ);
            bGroup.add(landingSlab);

            this.walkableSurfaces.push({
                y: topY,
                minX: px + landingX - stairStripW / 2,
                maxX: px + landingX + stairStripW / 2,
                minZ: pz + landingZ - landingDepth / 2 - 0.15,
                maxZ: pz + landingZ + landingDepth / 2 + 0.15
            });
        }

        // ── ROOFTOP CHAD (Y = 15.2m): Protective Parapets, Cover Crates & Radio Beacon ──
        const pH = 1.05;
        const pF = new THREE.Mesh(new THREE.BoxGeometry(w, pH, 0.35), this._towerAccentMat);
        pF.position.set(0, totalH + pH / 2, halfD);
        bGroup.add(pF);
        this.addBoxCollider(new THREE.Vector3(px, totalH + pH / 2, pz + halfD), new THREE.Vector3(w, pH, 0.35), true, totalH + pH);

        const pB = new THREE.Mesh(new THREE.BoxGeometry(w, pH, 0.35), this._towerAccentMat);
        pB.position.set(0, totalH + pH / 2, -halfD);
        bGroup.add(pB);
        this.addBoxCollider(new THREE.Vector3(px, totalH + pH / 2, pz - halfD), new THREE.Vector3(w, pH, 0.35), true, totalH + pH);

        const pL = new THREE.Mesh(new THREE.BoxGeometry(0.35, pH, d), this._towerAccentMat);
        pL.position.set(-halfW, totalH + pH / 2, 0);
        bGroup.add(pL);
        this.addBoxCollider(new THREE.Vector3(px - halfW, totalH + pH / 2, pz), new THREE.Vector3(0.35, pH, d), true, totalH + pH);

        const pR = new THREE.Mesh(new THREE.BoxGeometry(0.35, pH, d), this._towerAccentMat);
        pR.position.set(halfW, totalH + pH / 2, 0);
        bGroup.add(pR);
        this.addBoxCollider(new THREE.Vector3(px + halfW, totalH + pH / 2, pz), new THREE.Vector3(0.35, pH, d), true, totalH + pH);

        // Tactical Sniper Cover Crates on Rooftop Chad
        const crate1 = new THREE.Mesh(new THREE.BoxGeometry(1.8, 0.95, 1.4), mats.wood);
        crate1.position.set(0, totalH + 0.475, 1.2);
        bGroup.add(crate1);
        this.addBoxCollider(new THREE.Vector3(px, totalH + 0.475, pz + 1.2), new THREE.Vector3(1.8, 0.95, 1.4), true, totalH + 0.95);

        const crate2 = new THREE.Mesh(new THREE.BoxGeometry(1.5, 0.95, 1.5), this._towerStairMat);
        crate2.position.set(-2.5, totalH + 0.475, -2.5);
        bGroup.add(crate2);
        this.addBoxCollider(new THREE.Vector3(px - 2.5, totalH + 0.475, pz - 2.5), new THREE.Vector3(1.5, 0.95, 1.5), true, totalH + 0.95);

        // Rooftop Tactical Radio Antenna & Glowing Cyan Beacon (visible landmark across island)
        const mast = new THREE.Mesh(new THREE.CylinderGeometry(0.08, 0.14, 4.2, 8), this._towerStairMat);
        mast.position.set(-halfW + 1.1, totalH + 2.1, -halfD + 1.1);
        bGroup.add(mast);

        const beacon = new THREE.Mesh(new THREE.SphereGeometry(0.28, 10, 10), this._towerBeaconMat);
        beacon.position.set(-halfW + 1.1, totalH + 4.3, -halfD + 1.1);
        bGroup.add(beacon);

        this.scene.add(bGroup);
    }

    // ── 3. ENTERABLE MILITARY BARRACKS ───────────────────────────────────────
    buildEnterableBarracks(px, pz, mats) {
        const bGroup = new THREE.Group();
        bGroup.position.set(px, 0, pz);

        const w = 20, d = 8, h = 4.2;
        const halfW = w / 2, halfD = d / 2;

        // Base Floor
        const floor = new THREE.Mesh(new THREE.BoxGeometry(w, 0.2, d), mats.concrete);
        floor.position.set(0, 0.1, 0);
        bGroup.add(floor);

        this.walkableSurfaces.push({
            y: 0.1,
            minX: px - halfW, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        // Front Wall Left & Right (Leaving open entrance in middle: 3.2m wide)
        const fwL = new THREE.Mesh(new THREE.BoxGeometry(8.2, h, 0.35), mats.brick);
        fwL.position.set(-5.6, h / 2, halfD);
        bGroup.add(fwL);
        this.addBoxCollider(new THREE.Vector3(px - 5.6, h / 2, pz + halfD), new THREE.Vector3(8.2, h, 0.35), true, h);

        const fwR = new THREE.Mesh(new THREE.BoxGeometry(8.2, h, 0.35), mats.brick);
        fwR.position.set(5.6, h / 2, halfD);
        bGroup.add(fwR);
        this.addBoxCollider(new THREE.Vector3(px + 5.6, h / 2, pz + halfD), new THREE.Vector3(8.2, h, 0.35), true, h);

        // Rear Wall with back exit opening
        const bwL = new THREE.Mesh(new THREE.BoxGeometry(8.2, h, 0.35), mats.brick);
        bwL.position.set(-5.6, h / 2, -halfD);
        bGroup.add(bwL);
        this.addBoxCollider(new THREE.Vector3(px - 5.6, h / 2, pz - halfD), new THREE.Vector3(8.2, h, 0.35), true, h);

        const bwR = new THREE.Mesh(new THREE.BoxGeometry(8.2, h, 0.35), mats.brick);
        bwR.position.set(5.6, h / 2, -halfD);
        bGroup.add(bwR);
        this.addBoxCollider(new THREE.Vector3(px + 5.6, h / 2, pz - halfD), new THREE.Vector3(8.2, h, 0.35), true, h);

        // Left & Right end walls
        const lw = new THREE.Mesh(new THREE.BoxGeometry(0.35, h, d), mats.brick);
        lw.position.set(-halfW, h / 2, 0);
        bGroup.add(lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, h / 2, pz), new THREE.Vector3(0.35, h, d), true, h);

        const rw = new THREE.Mesh(new THREE.BoxGeometry(0.35, h, d), mats.brick);
        rw.position.set(halfW, h / 2, 0);
        bGroup.add(rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, h / 2, pz), new THREE.Vector3(0.35, h, d), true, h);

        // Exterior Steel Stairs to Roof (Along right end wall)
        const bStepW = 1.6;
        const bStepRun = 5.0;
        const bStairX = halfW + 0.2 + bStepW / 2;
        const bStairZ = -halfD + 1.2;
        this.addStairFlightVisual(bGroup, bStairX, bStairZ, 1, 0, h, bStepW, bStepRun, mats.trim);

        this.addWalkableRamp(
            px + bStairX - bStepW / 2 - 0.2,
            px + bStairX + bStepW / 2 + 0.2,
            pz + bStairZ - 0.2,
            pz + bStairZ + bStepRun + 0.4,
            0.1, h, 1, 'z'
        );

        // Walkable Flat Barracks Roof (Y = 4.2)
        const roofSlab = new THREE.Mesh(new THREE.BoxGeometry(w, 0.35, d), mats.concrete);
        roofSlab.position.set(0, h, 0);
        bGroup.add(roofSlab);

        this.walkableSurfaces.push({
            y: h,
            minX: px - halfW, maxX: px + halfW + bStepW + 0.4,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        // Parapet around roof
        const bParapetF = new THREE.Mesh(new THREE.BoxGeometry(w, 0.9, 0.25), mats.brick);
        bParapetF.position.set(0, h + 0.45, halfD);
        bGroup.add(bParapetF);
        this.addBoxCollider(new THREE.Vector3(px, h + 0.45, pz + halfD), new THREE.Vector3(w, 0.9, 0.25), true, h + 0.9);

        const bParapetB = new THREE.Mesh(new THREE.BoxGeometry(w, 0.9, 0.25), mats.brick);
        bParapetB.position.set(0, h + 0.45, -halfD);
        bGroup.add(bParapetB);
        this.addBoxCollider(new THREE.Vector3(px, h + 0.45, pz - halfD), new THREE.Vector3(w, 0.9, 0.25), true, h + 0.9);

        this.scene.add(bGroup);
    }
    buildEnterableHangar(px, pz, mats) {
        const bGroup = new THREE.Group();
        bGroup.position.set(px, 0, pz);

        const w = 18, d = 26, h = 8.5;
        const halfW = w / 2, halfD = d / 2;

        // Concrete Floor Slab
        const floor = new THREE.Mesh(new THREE.BoxGeometry(w, 0.2, d), mats.concrete);
        floor.position.set(0, 0.1, 0);
        bGroup.add(floor);

        // Walkable surface for Hangar Ground Floor
        this.walkableSurfaces.push({
            y: 0.1,
            minX: px - halfW, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        // Front Wall Left & Right Pillars (Massive Open Hangar Gate in center: 10m wide!)
        const fwL = new THREE.Mesh(new THREE.BoxGeometry(3.8, h, 0.5), mats.brick);
        fwL.position.set(-halfW + 1.9, h / 2, halfD);
        bGroup.add(fwL);
        this.addBoxCollider(new THREE.Vector3(px - halfW + 1.9, h / 2, pz + halfD), new THREE.Vector3(3.8, h, 0.5), true, h);

        const fwR = new THREE.Mesh(new THREE.BoxGeometry(3.8, h, 0.5), mats.brick);
        fwR.position.set(halfW - 1.9, h / 2, halfD);
        bGroup.add(fwR);
        this.addBoxCollider(new THREE.Vector3(px + halfW - 1.9, h / 2, pz + halfD), new THREE.Vector3(3.8, h, 0.5), true, h);

        // Rear Wall Left & Right Pillars (Open Rear Gate: 10m wide)
        const bwL = new THREE.Mesh(new THREE.BoxGeometry(3.8, h, 0.5), mats.brick);
        bwL.position.set(-halfW + 1.9, h / 2, -halfD);
        bGroup.add(bwL);
        this.addBoxCollider(new THREE.Vector3(px - halfW + 1.9, h / 2, pz - halfD), new THREE.Vector3(3.8, h, 0.5), true, h);

        const bwR = new THREE.Mesh(new THREE.BoxGeometry(3.8, h, 0.5), mats.brick);
        bwR.position.set(halfW - 1.9, h / 2, -halfD);
        bGroup.add(bwR);
        this.addBoxCollider(new THREE.Vector3(px + halfW - 1.9, h / 2, pz - halfD), new THREE.Vector3(3.8, h, 0.5), true, h);

        // Left & Right Solid Industrial Walls
        const lw = new THREE.Mesh(new THREE.BoxGeometry(0.5, h, d), mats.stucco);
        lw.position.set(-halfW, h / 2, 0);
        bGroup.add(lw);
        this.addBoxCollider(new THREE.Vector3(px - halfW, h / 2, pz), new THREE.Vector3(0.5, h, d), true, h);

        const rw = new THREE.Mesh(new THREE.BoxGeometry(0.5, h, d), mats.stucco);
        rw.position.set(halfW, h / 2, 0);
        bGroup.add(rw);
        this.addBoxCollider(new THREE.Vector3(px + halfW, h / 2, pz), new THREE.Vector3(0.5, h, d), true, h);

        // Vaulted Industrial Roof Arch
        const roofGeom = new THREE.CylinderGeometry(halfW + 0.5, halfW + 0.5, d + 1.0, 16, 1, false, 0, Math.PI);
        roofGeom.rotateZ(Math.PI / 2);
        roofGeom.rotateY(Math.PI / 2);
        const roofMesh = new THREE.Mesh(roofGeom, mats.roof);
        roofMesh.position.set(0, h, 0);
        bGroup.add(roofMesh);

        this.walkableSurfaces.push({
            y: h + 1.5,
            minX: px - halfW, maxX: px + halfW,
            minZ: pz - halfD, maxZ: pz + halfD
        });

        this.scene.add(bGroup);
    }

    createIndustrialLandmarks() {
        // 1. Massive Cooling Tower in South Industrial Power Plant
        if (window.blenderAssetLoader && window.blenderAssetLoader.models['cooling_tower']) {
            const blenderTower = window.blenderAssetLoader.createCoolingTowerInstance(-95, 275);
            if (blenderTower) {
                this.scene.add(blenderTower);
                const sz = blenderTower.userData.bboxSize || new THREE.Vector3(34, 46, 34);
                this.addBoxCollider(new THREE.Vector3(-95, sz.y / 2, 275), sz, true, sz.y);
                this.registerFootprint(-95, 275, sz.x / 2 + 4, sz.z / 2 + 4);
            }
        }

        // 2. Telecommunication / Radio Tower with blinking beacon (South-West Industrial Ridge)
        const radioGroup = new THREE.Group();
        radioGroup.position.set(-165, 0, 270);

        const mastGeom = new THREE.CylinderGeometry(0.8, 4.5, 56, 4);
        const mastMat = new THREE.MeshStandardMaterial({ color: 0xDC2626, metalness: 0.7, roughness: 0.3 });
        const mast = new THREE.Mesh(mastGeom, mastMat);
        mast.position.y = 28;
        mast.castShadow = true;
        radioGroup.add(mast);

        const beaconGeom = new THREE.SphereGeometry(0.8, 8, 8);
        const beaconMat = new THREE.MeshBasicMaterial({ color: 0xEF4444 });
        const beacon = new THREE.Mesh(beaconGeom, beaconMat);
        beacon.position.y = 56.5;
        radioGroup.add(beacon);

        this.scene.add(radioGroup);
        this.addBoxCollider(new THREE.Vector3(-165, 28, 270), new THREE.Vector3(6, 56, 6), true, 56);
        this.registerFootprint(-165, 270, 8, 8);
    }

    createMilitaryHangarsAndContainers() {
        // Multi-colored Shipping Containers Cluster (South Port & Airbase Apron)
        const containerColors = [0xDC2626, 0x2563EB, 0xEAB308, 0x16A34A, 0x475569];
        const containerSpawns = [
            // South Industrial Port Yard
            { x: -35, y: 1.3, z: 255, c: containerColors[0] },
            { x: -35, y: 1.3, z: 262, c: containerColors[1] },
            { x: -35, y: 3.9, z: 258, c: containerColors[2] }, // Stacked
            { x: -24, y: 1.3, z: 258, c: containerColors[3] },
            // East Airbase Cargo Apron
            { x: 168, y: 1.3, z: 160, c: containerColors[0] },
            { x: 168, y: 1.3, z: 167, c: containerColors[1] },
            { x: 168, y: 3.9, z: 163, c: containerColors[4] },
            { x: 168, y: 1.3, z: 280, c: containerColors[2] },
            { x: 168, y: 1.3, z: 287, c: containerColors[3] }
        ];

        containerSpawns.forEach(cs => {
            if (window.blenderAssetLoader && window.blenderAssetLoader.models['container']) {
                const bCont = window.blenderAssetLoader.createContainerInstance(cs.x, cs.y - 1.3, cs.z, cs.c);
                if (bCont) this.scene.add(bCont);
            }
            this.addBoxCollider(new THREE.Vector3(cs.x, cs.y, cs.z), new THREE.Vector3(6.5, 2.6, 2.8), true, cs.y + 1.3);
            this.registerFootprint(cs.x, cs.z, 4.5, 3.0);
        });
    }

    createAircraftWreckageAndVehicles() {
        // Gleaming McLaren P1 GTR Supercar parked on the East Airbase Runway!
        if (window.blenderAssetLoader && typeof window.blenderAssetLoader.createMcLarenInstance === 'function') {
            const mclaren = window.blenderAssetLoader.createMcLarenInstance(255, 0.08, 125, Math.PI / 14);
            if (mclaren) {
                this.scene.add(mclaren);
                this.addBoxCollider(new THREE.Vector3(255, 0.7, 125), new THREE.Vector3(2.3, 1.4, 4.8), true, 1.4);
                this.registerFootprint(255, 125, 4.5, 5.5);
            }
        }
    }

    createWatchtowersAndBunkers() {
        const towerLocs = [
            { x: 0,    z: -340 }, // Northern Highway Checkpoint
            { x: -210, z: 245 },  // South-West Coast Overlook
            { x: 155,  z: 295 },  // South-East Airbase Overlook
            { x: -330, z: 0 }     // Western Highway Outpost
        ];

        towerLocs.forEach(loc => {
            if (window.blenderAssetLoader && window.blenderAssetLoader.models['watchtower']) {
                const bTower = window.blenderAssetLoader.createWatchtowerInstance(loc.x, loc.z);
                if (bTower) this.scene.add(bTower);
            }

            // 4 Corner Post colliders (leaves center open to walk through)
            const postDist = 1.8;
            this.addBoxCollider(new THREE.Vector3(loc.x - postDist, 6.0, loc.z - postDist), new THREE.Vector3(0.5, 12.0, 0.5), true, 12.0);
            this.addBoxCollider(new THREE.Vector3(loc.x + postDist, 6.0, loc.z - postDist), new THREE.Vector3(0.5, 12.0, 0.5), true, 12.0);
            this.addBoxCollider(new THREE.Vector3(loc.x - postDist, 6.0, loc.z + postDist), new THREE.Vector3(0.5, 12.0, 0.5), true, 12.0);
            this.addBoxCollider(new THREE.Vector3(loc.x + postDist, 6.0, loc.z + postDist), new THREE.Vector3(0.5, 12.0, 0.5), true, 12.0);

            // Access ramp / stairs to top platform:
            this.addWalkableRamp(loc.x - 1.0, loc.x + 1.0, loc.z - 6.5, loc.z - 1.2, 0.1, 12.0, 1, 'z');

            // Top observation platform at Y = 12.0
            this.walkableSurfaces.push({
                y: 12.0,
                minX: loc.x - 2.5, maxX: loc.x + 2.5,
                minZ: loc.z - 2.5, maxZ: loc.z + 2.5
            });
            this.registerFootprint(loc.x, loc.z, 5.0, 8.0);
        });
    }

    createFoliageAndProps() {
        if (!window.blenderAssetLoader) return;

        // Deterministic seeded PRNG so island forests look hand-crafted and consistent every match
        let seed = 42197;
        const nextRand = () => {
            seed = (seed * 1664525 + 1013904223) >>> 0;
            return seed / 4294967296;
        };

        // 1. Detailed Oak Trees across parklands, hillsides & forest belts (strict road & building clearance!)
        const targetOaks = this.isMobileWebView ? 30 : 72;
        let oaksPlaced = 0;
        for (let attempt = 0; attempt < 220 && oaksPlaced < targetOaks; attempt++) {
            const angle = nextRand() * Math.PI * 2;
            const dist = 55 + nextRand() * 405;
            const px = Math.cos(angle) * dist;
            const pz = Math.sin(angle) * dist;

            if (!this.isClearForProp(px, pz, 5.5)) continue;

            const scale = 0.85 + nextRand() * 0.4;
            const tree = window.blenderAssetLoader.createTreeInstance(px, pz, 'oak', scale);
            if (tree) {
                this.scene.add(tree);
                // Solid trunk collider so players & bullets interact cleanly with forest cover
                this.addBoxCollider(new THREE.Vector3(px, 2.5, pz), new THREE.Vector3(0.95, 5.0, 0.95), true, 5.0);
                this.registerFootprint(px, pz, 3.2, 3.2);
                oaksPlaced++;
            }
        }

        // 2. Coastal Tropical Palm Ring (lining golden sandy beaches, skipping Eastern Bridge)
        const targetPalms = this.isMobileWebView ? 22 : 46;
        for (let i = 0; i < targetPalms; i++) {
            const angle = (i / targetPalms) * Math.PI * 2;
            const dist = 468 + (i % 4) * 7;
            const px = Math.cos(angle) * dist;
            const pz = Math.sin(angle) * dist;

            if (!this.isClearForProp(px, pz, 4.0)) continue;

            const palm = window.blenderAssetLoader.createTreeInstance(px, pz, 'palm', 1.0 + nextRand() * 0.35);
            if (palm) {
                this.scene.add(palm);
                this.addBoxCollider(new THREE.Vector3(px, 2.5, pz), new THREE.Vector3(0.8, 5.0, 0.8), true, 5.0);
            }
        }

        // 3. Modern Suburb & Boulevard Accent Palms
        const resPalms = [
            { x: 75,  z: -62 },  { x: 152, z: -62 },  { x: 178, z: -62 },
            { x: 152, z: -120 }, { x: 178, z: -120 }, { x: 152, z: -215 },
            { x: 178, z: -215 }, { x: 14,  z: -24 },  { x: -14, z: -24 },
            { x: 14,  z: 70 },   { x: -14, z: 70 },   { x: 14,  z: -135 },
            { x: -14, z: -135 }, { x: 14,  z: 175 },  { x: -14, z: 175 }
        ];
        const activeResPalms = this.isMobileWebView ? resPalms.filter((_, i) => i % 2 === 0) : resPalms;
        activeResPalms.forEach(p => {
            if (!this.isClearForProp(p.x, p.z, 1.8)) return;
            const palm = window.blenderAssetLoader.createTreeInstance(p.x, p.z, 'palm', 1.12);
            if (palm) {
                this.scene.add(palm);
                this.addBoxCollider(new THREE.Vector3(p.x, 2.5, p.z), new THREE.Vector3(0.75, 5.0, 0.75), true, 5.0);
            }
        });

        // 4. Smooth Sculpted Natural Rock Boulders Across Open Fields (360-degree solid cylinder colliders — ZERO clipping!)
        const targetRocks = this.isMobileWebView ? 16 : 36;
        let rocksPlaced = 0;
        for (let attempt = 0; attempt < 120 && rocksPlaced < targetRocks; attempt++) {
            const angle = nextRand() * Math.PI * 2;
            const dist = 55 + nextRand() * 395;
            const px = Math.cos(angle) * dist;
            const pz = Math.sin(angle) * dist;

            if (!this.isClearForProp(px, pz, 4.8)) continue;

            const scale = 0.95 + nextRand() * 0.68;
            const rock = window.blenderAssetLoader.createRockInstance(px, pz, scale);
            if (rock) {
                this.scene.add(rock);
                const colRad = (rock.userData.colliderRadius || (1.6 * scale)) + 0.12;
                const colH = (rock.userData.colliderHeight || (1.7 * scale)) + 0.6;
                this.addCylinderCollider(px, pz, colRad, -0.5, colH);
                this.registerFootprint(px, pz, colRad + 1.5, colRad + 1.5);
                rocksPlaced++;
            }
        }

        // 5. Iconic Roadside Supply Airdrop Crate (FIXED: grounded cleanly at Y=0, pos (18, 0, -24))
        const dropCrate = window.blenderAssetLoader.createAirdropInstance(18, 0, -24);
        if (dropCrate) {
            this.scene.add(dropCrate);
            this.addBoxCollider(new THREE.Vector3(18, 0.75, -24), new THREE.Vector3(1.6, 1.5, 1.6), true, 1.5);
        }

        // Towering Golden Light Pillar shooting into the sky from the airdrop
        const beamGeom = new THREE.CylinderGeometry(0.45, 1.15, 80, 14);
        const beamMat = new THREE.MeshBasicMaterial({
            color: 0xFACC15,
            transparent: true,
            opacity: 0.45,
            side: THREE.DoubleSide,
            depthWrite: false
        });
        const lightBeam = new THREE.Mesh(beamGeom, beamMat);
        lightBeam.position.set(18, 40, -24);
        this.scene.add(lightBeam);
    }

    createHorizonMountains() {
        // One continuous, naturally-shaded mountain ridge around the island (single draw call, fog-blended):
        // layered value-noise heights + vertex colours (forest -> rock -> snow) instead of striped cones.
        const seg = this.isMobileWebView ? 160 : 256;
        const rows = this.isMobileWebView ? 7 : 10;
        const inner = 690, outer = 1150;
        const hash = (n) => { const x = Math.sin(n * 127.1) * 43758.5453; return x - Math.floor(x); };
        const noise1 = (x) => { const i = Math.floor(x), f = x - i; const u = f * f * (3 - 2 * f); return hash(i) * (1 - u) + hash(i + 1) * u; };
        const ridge = (a) => {
            const t = a / (Math.PI * 2);
            return 0.55 * noise1(t * 9) + 0.3 * noise1(t * 23 + 7.3) + 0.15 * noise1(t * 57 + 1.7);
        };
        const pos = [], col = [], idx = [];
        const cForest = new THREE.Color(0x2F4F2A), cRock = new THREE.Color(0x6B6F73), cRockDark = new THREE.Color(0x4A4E54), cSnow = new THREE.Color(0xF1F5F9);
        const c = new THREE.Color();
        for (let r = 0; r <= rows; r++) {
            const rt = r / rows;
            const radius = inner + (outer - inner) * rt;
            const profile = Math.sin(Math.min(1, rt * 1.25) * Math.PI); // 0 at edges, peak ~40%
            for (let i = 0; i <= seg; i++) {
                const a = (i / seg) * Math.PI * 2;
                const n = ridge(a + rt * 0.35);
                const jag = noise1(i * 0.9 + r * 13.1) * 0.18;
                const h = Math.max(0, (n * 0.85 + jag) * profile) * 300 - 12;
                pos.push(Math.cos(a) * radius, h, Math.sin(a) * radius);
                const hn = h / 260;
                if (hn < 0.28) c.copy(cForest).lerp(cRockDark, hn / 0.28 * 0.6);
                else if (hn < 0.62) c.copy(cRockDark).lerp(cRock, (hn - 0.28) / 0.34);
                else c.copy(cRock).lerp(cSnow, Math.min(1, (hn - 0.62) / 0.12));
                const shade = 0.88 + jag * 0.6;
                col.push(c.r * shade, c.g * shade, c.b * shade);
            }
        }
        const W = seg + 1;
        for (let r = 0; r < rows; r++) {
            for (let i = 0; i < seg; i++) {
                const a = r * W + i, b = a + 1, d = a + W, e = d + 1;
                idx.push(a, d, b, b, d, e);
            }
        }
        const geom = new THREE.BufferGeometry();
        geom.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
        geom.setAttribute('color', new THREE.Float32BufferAttribute(col, 3));
        geom.setIndex(idx);
        geom.computeVertexNormals();
        const mat = new THREE.MeshStandardMaterial({ vertexColors: true, flatShading: true, roughness: 0.95, metalness: 0.0 });
        const ridgeMesh = new THREE.Mesh(geom, mat);
        ridgeMesh.userData.noBatch = true;
        ridgeMesh.name = 'HorizonRidge';
        this.scene.add(ridgeMesh);
    }

    createFloatingBlimp() {
        this.blimp = new THREE.Group();
        this.blimp.position.set(0, 95, -260);

        const blimpBodyMat = new THREE.MeshStandardMaterial({ color: 0xF59E0B, metalness: 0.4, roughness: 0.3 });
        const blimpGeom = new THREE.SphereGeometry(15, 20, 16);
        blimpGeom.scale(1.0, 0.7, 2.6);
        const blimpMesh = new THREE.Mesh(blimpGeom, blimpBodyMat);
        this.blimp.add(blimpMesh);

        const stripeMat = new THREE.MeshStandardMaterial({ color: 0x1E3A8A, roughness: 0.4 });
        const stripeGeom = new THREE.CylinderGeometry(15.2, 15.2, 4.2, 24, 1, true);
        stripeGeom.scale(1.0, 2.4, 0.65);
        stripeGeom.rotateZ(Math.PI / 2);
        const stripe = new THREE.Mesh(stripeGeom, stripeMat);
        this.blimp.add(stripe);

        const gondolaMat = new THREE.MeshStandardMaterial({ color: 0x0F172A, roughness: 0.5 });
        const gondolaGeom = new THREE.BoxGeometry(3.8, 2.6, 12.5);
        const gondola = new THREE.Mesh(gondolaGeom, gondolaMat);
        gondola.position.y = -11.0;
        this.blimp.add(gondola);

        this.scene.add(this.blimp);
    }

    update(dt) {
        if (this.blimp) {
            this.blimpAngle += dt * 0.04;
            const bx = Math.cos(this.blimpAngle) * 300;
            const bz = Math.sin(this.blimpAngle) * 300;
            this.blimp.position.x = bx;
            this.blimp.position.z = bz;
            this.blimp.rotation.y = -this.blimpAngle + Math.PI / 2;
        }

        if (this.water) {
            this.waterTime += dt * 1.5;
            this.water.position.y = -0.55 + Math.sin(this.waterTime) * 0.08;
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // PHYSICS CORE v2 — numeric spatial hash, swept sub-stepping, wall sliding,
    // oriented (rotated) dynamic boxes, robust ground/ceiling probing & raycasts.
    // ═══════════════════════════════════════════════════════════════════════
    _cellKey(cx, cz) {
        return (cx + 2048) * 4096 + (cz + 2048);
    }

    _gridInsert(grid, item, minX, maxX, minZ, maxZ) {
        const cs = this.gridCellSize;
        const x0 = Math.floor(minX / cs), x1 = Math.floor(maxX / cs);
        const z0 = Math.floor(minZ / cs), z1 = Math.floor(maxZ / cs);
        for (let cx = x0; cx <= x1; cx++) {
            for (let cz = z0; cz <= z1; cz++) {
                const k = this._cellKey(cx, cz);
                let list = grid.get(k);
                if (!list) { list = []; grid.set(k, list); }
                list.push(item);
            }
        }
    }

    _gridRemove(grid, item, minX, maxX, minZ, maxZ) {
        const cs = this.gridCellSize;
        const x0 = Math.floor(minX / cs), x1 = Math.floor(maxX / cs);
        const z0 = Math.floor(minZ / cs), z1 = Math.floor(maxZ / cs);
        for (let cx = x0; cx <= x1; cx++) {
            for (let cz = z0; cz <= z1; cz++) {
                const list = grid.get(this._cellKey(cx, cz));
                if (!list) continue;
                const i = list.indexOf(item);
                if (i !== -1) list.splice(i, 1);
            }
        }
    }

    addBoxCollider(pos, size, isObstacle = true, topY = 0, isStairs = false) {
        const col = {
            min: new THREE.Vector3(pos.x - size.x / 2, pos.y - size.y / 2, pos.z - size.z / 2),
            max: new THREE.Vector3(pos.x + size.x / 2, pos.y + size.y / 2, pos.z + size.z / 2),
            isObstacle: isObstacle,
            topY: topY || (pos.y + size.y / 2),
            isStairs: isStairs,
            _q: 0
        };
        this.colliders.push(col);
        this._gridInsert(this.spatialGrid, col, col.min.x, col.max.x, col.min.z, col.max.z);
        return col;
    }

    // Rotated (yaw) solid box for runtime props such as Gloo Walls. Returns the collider handle.
    addDynamicBoxCollider(center, halfX, halfZ, minY, maxY, rotY = 0, extra = {}) {
        const c = Math.cos(rotY), s = Math.sin(rotY);
        const ex = Math.abs(c) * halfX + Math.abs(s) * halfZ;
        const ez = Math.abs(s) * halfX + Math.abs(c) * halfZ;
        const col = Object.assign({
            min: new THREE.Vector3(center.x - ex, minY, center.z - ez),
            max: new THREE.Vector3(center.x + ex, maxY, center.z + ez),
            isObstacle: true,
            topY: maxY,
            isStairs: false,
            obb: { cx: center.x, cz: center.z, hx: halfX, hz: halfZ, cos: c, sin: s },
            _q: 0
        }, extra);
        this.colliders.push(col);
        this._gridInsert(this.spatialGrid, col, col.min.x, col.max.x, col.min.z, col.max.z);
        return col;
    }

    removeCollider(col) {
        if (!col) return;
        const i = this.colliders.indexOf(col);
        if (i !== -1) this.colliders.splice(i, 1);
        this._gridRemove(this.spatialGrid, col, col.min.x, col.max.x, col.min.z, col.max.z);
    }

    getNearbyColliders(x, z, radius = 2.0, out = null) {
        const cs = this.gridCellSize;
        const x0 = Math.floor((x - radius) / cs), x1 = Math.floor((x + radius) / cs);
        const z0 = Math.floor((z - radius) / cs), z1 = Math.floor((z + radius) / cs);
        const res = out || [];
        res.length = 0;
        const stamp = (this._queryStamp = (this._queryStamp || 0) + 1);
        for (let cx = x0; cx <= x1; cx++) {
            for (let cz = z0; cz <= z1; cz++) {
                const list = this.spatialGrid.get(this._cellKey(cx, cz));
                if (!list) continue;
                for (let i = 0; i < list.length; i++) {
                    const c = list[i];
                    if (c._q === stamp) continue;
                    c._q = stamp;
                    res.push(c);
                }
            }
        }
        return res;
    }

    // Static grid for walkable floors, stair ramps and cylinder rocks (rebuilt if the map grows)
    _ensureStaticGrid() {
        const sig = this.walkableSurfaces.length * 1e6 + this.walkableRamps.length * 1e3 + this.cylinderColliders.length;
        if (this._staticGrid && this._staticSig === sig) return;
        this._staticSig = sig;
        const g = new Map();
        const put = (kind, item, minX, maxX, minZ, maxZ) => {
            const cs = this.gridCellSize;
            for (let cx = Math.floor(minX / cs); cx <= Math.floor(maxX / cs); cx++) {
                for (let cz = Math.floor(minZ / cs); cz <= Math.floor(maxZ / cs); cz++) {
                    const k = this._cellKey(cx, cz);
                    let cell = g.get(k);
                    if (!cell) { cell = { s: [], r: [], c: [] }; g.set(k, cell); }
                    cell[kind].push(item);
                }
            }
        };
        for (const sf of this.walkableSurfaces) put('s', sf, sf.minX, sf.maxX, sf.minZ, sf.maxZ);
        for (const rp of this.walkableRamps) put('r', rp, rp.minX, rp.maxX, rp.minZ, rp.maxZ);
        for (const cy of this.cylinderColliders) put('c', cy, cy.x - cy.radius - 1.2, cy.x + cy.radius + 1.2, cy.z - cy.radius - 1.2, cy.z + cy.radius + 1.2);
        this._staticGrid = g;
        this._emptyCell = { s: [], r: [], c: [] };
    }

    _staticCell(x, z) {
        const cs = this.gridCellSize;
        return this._staticGrid.get(this._cellKey(Math.floor(x / cs), Math.floor(z / cs))) || this._emptyCell;
    }

    _rampHeight(ramp, x, z) {
        let t;
        if (ramp.axis === 'x') {
            const span = ramp.maxX - ramp.minX;
            t = span > 0.001 ? (x - ramp.minX) / span : 0;
        } else {
            const span = ramp.maxZ - ramp.minZ;
            t = span > 0.001 ? (z - ramp.minZ) / span : 0;
        }
        t = t < 0 ? 0 : (t > 1 ? 1 : t);
        return (ramp.dir > 0) ? (ramp.yStart + t * (ramp.yEnd - ramp.yStart)) : (ramp.yEnd - t * (ramp.yEnd - ramp.yStart));
    }

    // Highest standable height under (x,z) that is not above feetY + stepUp.
    probeGround(x, z, feetY, stepUp = 0.65, radius = 0.0) {
        this._ensureStaticGrid();
        let ground = 0.0;
        const lim = feetY + stepUp;
        const cell = this._staticCell(x, z);
        const S = cell.s;
        for (let i = 0; i < S.length; i++) {
            const sf = S[i];
            if (sf.y <= lim && sf.y > ground && x >= sf.minX && x <= sf.maxX && z >= sf.minZ && z <= sf.maxZ) ground = sf.y;
        }
        const R = cell.r;
        for (let i = 0; i < R.length; i++) {
            const rp = R[i];
            if (x >= rp.minX && x <= rp.maxX && z >= rp.minZ && z <= rp.maxZ) {
                const ry = this._rampHeight(rp, x, z);
                if (ry <= lim && ry > ground) ground = ry;
            }
        }
        // Tops of solid boxes (crates, containers, rooftops, curbs) you are standing over
        const cols = this.getNearbyColliders(x, z, 0.5, this._probeBuf || (this._probeBuf = []));
        const pad = radius * 0.35;
        for (let i = 0; i < cols.length; i++) {
            const c = cols[i];
            if (c.isStairs) continue;
            const top = c.topY;
            if (top > lim || top <= ground) continue;
            if (c.obb) {
                const o = c.obb;
                const dx = x - o.cx, dz = z - o.cz;
                const lx = dx * o.cos - dz * o.sin, lz = dx * o.sin + dz * o.cos;
                if (Math.abs(lx) <= o.hx + pad && Math.abs(lz) <= o.hz + pad) ground = top;
            } else if (x >= c.min.x - pad && x <= c.max.x + pad && z >= c.min.z - pad && z <= c.max.z + pad) {
                ground = top;
            }
        }
        return ground;
    }

    // Push a circle (x,z,r) out of one collider. Returns true if moved. Writes into this._pp.
    _pushOut(c, px, pz, r) {
        if (c.obb) {
            const o = c.obb;
            const dx = px - o.cx, dz = pz - o.cz;
            // world -> local (rotate by -yaw)
            const lx = dx * o.cos - dz * o.sin;
            const lz = dx * o.sin + dz * o.cos;
            const res = this._pushOutLocal(lx, lz, -o.hx, o.hx, -o.hz, o.hz, r);
            if (!res) return false;
            const nx = res[0], nz = res[1];
            // local -> world
            this._pp[0] = o.cx + nx * o.cos + nz * o.sin;
            this._pp[1] = o.cz - nx * o.sin + nz * o.cos;
            return true;
        }
        const res = this._pushOutLocal(px, pz, c.min.x, c.max.x, c.min.z, c.max.z, r);
        if (!res) return false;
        this._pp[0] = res[0];
        this._pp[1] = res[1];
        return true;
    }

    _pushOutLocal(px, pz, minX, maxX, minZ, maxZ, r) {
        const cx = px < minX ? minX : (px > maxX ? maxX : px);
        const cz = pz < minZ ? minZ : (pz > maxZ ? maxZ : pz);
        const dx = px - cx, dz = pz - cz;
        const d2 = dx * dx + dz * dz;
        const out = this._lp || (this._lp = [0, 0]);
        if (d2 > 1e-10) {
            if (d2 >= r * r) return null;
            const d = Math.sqrt(d2);
            const k = (r - d) / d;
            out[0] = px + dx * k;
            out[1] = pz + dz * k;
            return out;
        }
        // Centre is inside the box: exit through the nearest face (allows smooth sliding, never sticks)
        const toL = px - minX, toR = maxX - px, toB = pz - minZ, toF = maxZ - pz;
        const m = Math.min(toL, toR, toB, toF);
        out[0] = px; out[1] = pz;
        if (m === toL) out[0] = minX - r;
        else if (m === toR) out[0] = maxX + r;
        else if (m === toB) out[1] = minZ - r;
        else out[1] = maxZ + r;
        return out;
    }

    /**
     * Character sweep: moves a vertical capsule (feet at currentPos) toward nextPos.
     * Horizontal motion is sub-stepped so fast sprinting/sliding can never tunnel through 0.4m walls.
     * Returns { position, groundY, ceilingY, hitWall } (position is a reused vector when `out` given).
     */
    resolveCollision(currentPos, nextPos, radius = 0.45, height = 1.8, opts = null) {
        this._ensureStaticGrid();
        if (!this._pp) this._pp = [0, 0];
        const stepUp = (opts && opts.stepUp !== undefined) ? opts.stepUp : 0.55;
        const finalPos = (opts && opts.out) ? opts.out.copy(nextPos) : nextPos.clone();
        const feetY = currentPos.y;

        let px = currentPos.x, pz = currentPos.z;
        const mx = nextPos.x - px, mz = nextPos.z - pz;
        const dist = Math.hypot(mx, mz);
        const steps = Math.min(12, Math.max(1, Math.ceil(dist / (radius * 0.5))));
        const sx = mx / steps, sz = mz / steps;
        let hitWall = false;
        const buf = this._colBuf || (this._colBuf = []);
        const cols = this.getNearbyColliders(px + mx * 0.5, pz + mz * 0.5, dist * 0.5 + radius + 1.0, buf);

        for (let st = 0; st < steps; st++) {
            px += sx; pz += sz;
            for (let pass = 0; pass < 2; pass++) {
                let moved = false;
                for (let i = 0; i < cols.length; i++) {
                    const c = cols[i];
                    if (c.isStairs) continue;
                    if (c.max.y <= feetY + 0.05) continue;                 // below feet
                    if (c.min.y >= feetY + height - 0.1) continue;          // above head (doorway lintels)
                    if (c.topY <= feetY + stepUp) continue;                 // low enough to step onto
                    if (this._pushOut(c, px, pz, radius)) {
                        px = this._pp[0]; pz = this._pp[1];
                        moved = true; hitWall = true;
                    }
                }
                // Cylinder rocks / pillars
                const cyls = this._staticCell(px, pz).c;
                for (let i = 0; i < cyls.length; i++) {
                    const cy = cyls[i];
                    if (feetY >= cy.maxY || feetY + height <= cy.minY) continue;
                    let dx = px - cy.x, dz = pz - cy.z;
                    const md = cy.radius + radius;
                    let d2 = dx * dx + dz * dz;
                    if (d2 < md * md) {
                        if (d2 < 1e-8) {
                            dx = currentPos.x - cy.x; dz = currentPos.z - cy.z;
                            d2 = dx * dx + dz * dz;
                            if (d2 < 1e-8) { dx = 1; dz = 0; d2 = 1; }
                        }
                        const k = (md + 0.005) / Math.sqrt(d2);
                        px = cy.x + dx * k;
                        pz = cy.z + dz * k;
                        moved = true; hitWall = true;
                    }
                }
                if (!moved) break;
            }
        }
        finalPos.x = px;
        finalPos.z = pz;

        // Ground: probe from the higher of current/next feet so fast falls never skip a floor
        const probeFrom = Math.max(feetY, nextPos.y);
        const groundY = this.probeGround(px, pz, probeFrom, stepUp, radius);

        // Ceiling: lowest solid underside above the head
        let ceilingY = 999.0;
        for (let i = 0; i < cols.length; i++) {
            const c = cols[i];
            if (c.isStairs) continue;
            if (c.min.y > feetY + 0.6 && c.min.y < ceilingY && c.min.y <= Math.max(feetY, nextPos.y) + height + 0.3) {
                if (px >= c.min.x && px <= c.max.x && pz >= c.min.z && pz <= c.max.z) ceilingY = c.min.y;
            }
        }
        return { position: finalPos, groundY: groundY, ceilingY: ceilingY, hitWall: hitWall };
    }

    /**
     * Ray vs. solid world (boxes, oriented boxes, rock cylinders, ground plane). DDA over the spatial hash.
     * Returns { dist, collider, point } or null.
     */
    raycast(origin, dir, maxDist = 500, opts = null) {
        this._ensureStaticGrid();
        const obstaclesOnly = !(opts && opts.allSolids);
        const ignore = opts && opts.ignore;
        let best = maxDist, bestCol = null;
        // ground plane
        if (dir.y < -1e-6) {
            const tg = -origin.y / dir.y;
            if (tg > 0 && tg < best) { best = tg; bestCol = 'ground'; }
        }
        const cs = this.gridCellSize;
        let cx = Math.floor(origin.x / cs), cz = Math.floor(origin.z / cs);
        const stepX = dir.x > 0 ? 1 : -1, stepZ = dir.z > 0 ? 1 : -1;
        const tdx = Math.abs(dir.x) > 1e-9 ? Math.abs(cs / dir.x) : Infinity;
        const tdz = Math.abs(dir.z) > 1e-9 ? Math.abs(cs / dir.z) : Infinity;
        let tmx = Math.abs(dir.x) > 1e-9 ? ((dir.x > 0 ? (cx + 1) * cs - origin.x : origin.x - cx * cs) / Math.abs(dir.x)) : Infinity;
        let tmz = Math.abs(dir.z) > 1e-9 ? ((dir.z > 0 ? (cz + 1) * cs - origin.z : origin.z - cz * cs) / Math.abs(dir.z)) : Infinity;
        const stamp = (this._queryStamp = (this._queryStamp || 0) + 1);
        let tCell = 0;
        for (let guard = 0; guard < 128 && tCell <= best; guard++) {
            const list = this.spatialGrid.get(this._cellKey(cx, cz));
            if (list) {
                for (let i = 0; i < list.length; i++) {
                    const c = list[i];
                    if (c._q === stamp) continue;
                    c._q = stamp;
                    if (c === ignore) continue;
                    if (obstaclesOnly && c.isObstacle === false) continue;
                    const t = this._rayCollider(origin, dir, c, best);
                    if (t !== null && t < best) { best = t; bestCol = c; }
                }
            }
            const cell = this._staticGrid.get(this._cellKey(cx, cz));
            if (cell) {
                for (let i = 0; i < cell.c.length; i++) {
                    const cy = cell.c[i];
                    const t = this._rayCylinder(origin, dir, cy, best);
                    if (t !== null && t < best) { best = t; bestCol = cy; }
                }
            }
            if (tmx < tmz) { tCell = tmx; tmx += tdx; cx += stepX; }
            else { tCell = tmz; tmz += tdz; cz += stepZ; }
        }
        if (!bestCol) return null;
        const point = new THREE.Vector3().copy(origin).addScaledVector(dir, best);
        return { dist: best, collider: bestCol, point };
    }

    _raySlab(o, d, min, max, tMax) {
        let t0 = 0, t1 = tMax;
        for (let a = 0; a < 3; a++) {
            const oa = a === 0 ? o.x : (a === 1 ? o.y : o.z);
            const da = a === 0 ? d.x : (a === 1 ? d.y : d.z);
            const mn = a === 0 ? min.x : (a === 1 ? min.y : min.z);
            const mx = a === 0 ? max.x : (a === 1 ? max.y : max.z);
            if (Math.abs(da) < 1e-9) {
                if (oa < mn || oa > mx) return null;
            } else {
                let ta = (mn - oa) / da, tb = (mx - oa) / da;
                if (ta > tb) { const tmp = ta; ta = tb; tb = tmp; }
                if (ta > t0) t0 = ta;
                if (tb < t1) t1 = tb;
                if (t0 > t1) return null;
            }
        }
        return t0;
    }

    _rayCollider(o, d, c, tMax) {
        if (!c.obb) return this._raySlab(o, d, c.min, c.max, tMax);
        const b = c.obb;
        const ox = o.x - b.cx, oz = o.z - b.cz;
        const lo = this._rlo || (this._rlo = new THREE.Vector3());
        const ld = this._rld || (this._rld = new THREE.Vector3());
        lo.set(ox * b.cos - oz * b.sin, o.y, ox * b.sin + oz * b.cos);
        ld.set(d.x * b.cos - d.z * b.sin, d.y, d.x * b.sin + d.z * b.cos);
        const mn = this._rmn || (this._rmn = new THREE.Vector3());
        const mx = this._rmx || (this._rmx = new THREE.Vector3());
        mn.set(-b.hx, c.min.y, -b.hz); mx.set(b.hx, c.max.y, b.hz);
        return this._raySlab(lo, ld, mn, mx, tMax);
    }

    _rayCylinder(o, d, cy, tMax) {
        const ox = o.x - cy.x, oz = o.z - cy.z;
        const a = d.x * d.x + d.z * d.z;
        if (a < 1e-12) return null;
        const b = 2 * (ox * d.x + oz * d.z);
        const c = ox * ox + oz * oz - cy.radius * cy.radius;
        const disc = b * b - 4 * a * c;
        if (disc < 0) return null;
        const sq = Math.sqrt(disc);
        let t = (-b - sq) / (2 * a);
        if (t < 0) t = (-b + sq) / (2 * a);
        if (t < 0 || t > tMax) return null;
        const y = o.y + d.y * t;
        if (y < cy.minY || y > cy.maxY) return null;
        return t;
    }

    // Line-of-sight helper between two points (true = clear)
    hasLineOfSight(a, b, ignore = null) {
        const dir = this._losDir || (this._losDir = new THREE.Vector3());
        dir.subVectors(b, a);
        const len = dir.length();
        if (len < 1e-4) return true;
        dir.multiplyScalar(1 / len);
        const hit = this.raycast(a, dir, len - 0.05, ignore ? { ignore } : null);
        return !hit;
    }

    generateSpawnPoints() {
        for (let i = 0; i < 48; i++) {
            const angle = (i / 48) * Math.PI * 2;
            const r = 40 + Math.random() * 380;
            const sx = Math.cos(angle) * r;
            const sz = Math.sin(angle) * r;
            if (this.isClearForProp(sx, sz, 2.0)) {
                this.spawnPoints.push(new THREE.Vector3(sx, 0, sz));
            }
        }
    }
}

window.WarLandMap = WarLandMap;
