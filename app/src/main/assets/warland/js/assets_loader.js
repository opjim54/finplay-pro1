// War Land 3D - Master Blender Asset Loader & Instancer (v7 Mobile-Safe Zero-OOM)
// Sequential lightweight GLB loading (~5.3MB total), automatic mobile texture downscaling,
// articulated 3D tactical operatives, and low-poly supercar/city fallbacks for rock-solid 60fps

class BlenderAssetLoader {
    constructor() {
        this.models = {};
        this.animations = {};
        this.isLoaded = false;
        this.isMobileWebView = /Android|wv|Mobile/i.test(navigator.userAgent || '') || !!window.AndroidBridge;
        this.assetBaseUrl = this._computeLocalAssetBaseUrl();

        // Dedicated LoadingManager that maps every GLB & texture dependency to the local asset bundle
        this.loadingManager = (typeof THREE !== 'undefined' && typeof THREE.LoadingManager !== 'undefined')
            ? new THREE.LoadingManager()
            : null;
        if (this.loadingManager && typeof this.loadingManager.setURLModifier === 'function') {
            this.loadingManager.setURLModifier((url) => this.resolveAssetUrl(url));
        }

        this.loader = (typeof THREE !== 'undefined' && typeof THREE.GLTFLoader !== 'undefined')
            ? new THREE.GLTFLoader(this.loadingManager || undefined)
            : null;
        if (this.loader) {
            if (typeof this.loader.setCrossOrigin === 'function') {
                this.loader.setCrossOrigin('anonymous');
            }
            if (typeof this.loader.setResourcePath === 'function') {
                this.loader.setResourcePath(this.assetBaseUrl + 'assets/models/');
            }
        }
        this._sharedOpMats = new Map();

        // Batch-preloaded asset caches (eliminates mid-match HUD & texture jank)
        this._weaponIconTemplates = new Map();  // weaponId -> SVGElement template
        this._weaponIconBitmaps = new Map();    // weaponId -> decoded HTMLImageElement
        this._weaponIconDataUrls = new Map();   // weaponId -> data:image/svg+xml URL
        this._characterTextures = new Map();    // paletteKey -> CanvasTexture / material cache
        this._gpuWarmedTextures = new WeakSet();
        this._batchPreloadDone = false;

        // Canonical local bundle manifest covering 100% of bundled GLB models & animation packs
        // Critical rigged characters & animations stream FIRST (optimised LOD GLBs: player 35k tris, bots 19k tris)
        this.assetManifest = {
            anims_combat:        { path: 'assets/animations/anims_combat_pack.glb',      mobileBoot: true, critical: true },
            char_freya:          { path: 'assets/models/character_freya_lite.glb',       mobileBoot: true, critical: true },
            char_bot:            { path: 'assets/models/character_freya_bot.glb',        mobileBoot: false },
            // Lightweight Props & Weapons (loaded on both mobile WebView & desktop)
            gloowall:            { path: 'assets/models/prop_gloowall.glb',              mobileBoot: true },
            tree_oak:            { path: 'assets/models/prop_tree_stylized.glb',         mobileBoot: true },
            tree_palm:           { path: 'assets/models/prop_tree_stylized.glb',         mobileBoot: true },
            rock:                { path: 'assets/models/prop_rock_boulder.glb',          mobileBoot: true },
            cooling_tower:       { path: 'assets/models/prop_cooling_tower.glb',         mobileBoot: true },
            watchtower:          { path: 'assets/models/prop_watchtower.glb',            mobileBoot: true },
            airdrop_crate:       { path: 'assets/models/prop_airdrop_crate.glb',         mobileBoot: true },
            container:           { path: 'assets/models/prop_shipping_container.glb',    mobileBoot: true },
            gun_ak47:            { path: 'assets/models/gun_ak47.glb',                   mobileBoot: true },
            gun_awm:             { path: 'assets/models/gun_awm.glb',                    mobileBoot: true },
            gun_shotgun:         { path: 'assets/models/gun_shotgun.glb',                mobileBoot: true },
            parachute:           { path: 'assets/models/prop_parachute.glb',             mobileBoot: false },
            // Lightweight Modular Building GLBs (~120KB combined — safe for mobile & desktop)
            building_hangar:     { path: 'assets/models/building_hangar_depot.glb',      mobileBoot: true },
            building_barracks:   { path: 'assets/models/building_military_barracks.glb', mobileBoot: true },
            building_multistory: { path: 'assets/models/building_multistory.glb',        mobileBoot: true },
            building_townhouse:  { path: 'assets/models/building_tactical_townhouse.glb',mobileBoot: true },
            building_villa:      { path: 'assets/models/building_villa_terracotta.glb',  mobileBoot: true },
            // Heavier desktop-only extras (mobile uses lightweight equivalents)
            building_modern:     { path: 'assets/models/building_modern_houses.glb',     mobileBoot: false },
            tree_oak_detailed:   { path: 'assets/models/prop_tree_oak_detailed.glb',     mobileBoot: false },
            gun_deagle:          { path: 'assets/models/gun_deagle.glb',                 mobileBoot: false }
        };
        this._botMatCache = new Map();
    }

    _computeLocalAssetBaseUrl() {
        try {
            const href = (typeof document !== 'undefined' && document.baseURI)
                ? document.baseURI
                : (typeof window !== 'undefined' && window.location ? window.location.href : '');
            if (href && /^(https?|file):/i.test(href)) {
                const base = new URL('./', href).href;
                return base.endsWith('/') ? base : (base + '/');
            }
        } catch (_) {}
        return './';
    }

    resolveAssetUrl(url) {
        if (typeof url !== 'string' || !url) return url;
        const trimmed = url.trim();
        // Preserve embedded blob/data URIs and already-resolved absolute URLs
        if (/^(blob:|data:|https?:\/\/|file:\/\/)/i.test(trimmed)) {
            return trimmed;
        }
        // Normalize leading slashes or ./ prefixes into the local WarLand bundle base URL
        let cleanRel = trimmed.replace(/^\.\/+/, '');
        if (cleanRel.startsWith('/assets/warland/')) {
            cleanRel = cleanRel.slice('/assets/warland/'.length);
        } else if (cleanRel.startsWith('/')) {
            cleanRel = cleanRel.replace(/^\/+/, '');
        }
        return this.assetBaseUrl + cleanRel;
    }

    getAssetManifest() {
        return this.assetManifest;
    }

    // ── BATCH 1: PRELOAD & PARSE ALL WEAPON ICON TEMPLATES + DECODED BITMAPS ───
    preloadWeaponIconsBatch() {
        const svgDefs = {
            FISTS:   { vb: '0 0 36 22', d: 'M12 6.5a2 2 0 0 1 4 0v2.5h.8V5.5a2 2 0 0 1 4 0V9h.8V6.2a2 2 0 0 1 4 0v3.3h.6V8a1.8 1.8 0 0 1 3.6 0v6.2c0 3.2-2.4 5.8-5.8 5.8h-7.8c-3.1 0-5.4-2.1-5.9-5.1L9.4 10a1.9 1.9 0 0 1 2.6-2.1V6.5z' },
            AWM:     { vb: '0 0 60 22', d: 'M19 4.5h13v2.4H29l-1 1.6h27.5v2.1H34l-1.5 2H26l-.8 3.8h-2.9l.8-3.8h-5.6l-3.4 4.2-3.4-1.2 1.6-3.8-8.3 2.4-2-2.6 10.2-3.1h9.6l1.1-1.6H19z' },
            SPAS12:  { vb: '0 0 56 22', d: 'M4 10.2l9.5-2.6h38.5v2.3H34.5v1.5h14.2v1.8H31.5l-1.5 1.3h-7.8l-1.9 4.3h-3.4l1.5-4.3h-4.6l-7.2 2.9-2.6-1.8z' },
            DEAGLE:  { vb: '0 0 36 22', d: 'M6 6h21.5l1.5 1.4v3.4l-2 1.2h-8.5l-.6 2.2h-2.6l.6-2.2H13l-2.6 6.8H6.5l2.2-6.8H6z' },
            GRENADE: { vb: '0 0 24 22', d: 'M10 3h5v2h1.8l1.6 1.8-1.3 1.2-1.1-1.2H15v1.3c2.4.7 4 3 4 5.7 0 3.4-2.7 6.2-6 6.2s-6-2.8-6-6.2c0-2.7 1.6-5 4-5.7V6H9V4.5h1V3zm2 7.5a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 0 0 0-6.4z' },
            STORM:   { vb: '0 0 24 22', d: 'M13.5 1.5L5 12h5.5L9.5 20.5 19 9.5h-5.6L13.5 1.5z' },
            SYSTEM:  { vb: '0 0 24 22', d: 'M12 2l8.5 3.6v5.7c0 4.6-3.5 8.5-8.5 9.7-5-1.2-8.5-5.1-8.5-9.7V5.6L12 2zm0 4.2l-4.5 2v3.1c0 2.7 1.9 5.1 4.5 6 2.6-.9 4.5-3.3 4.5-6V8.2l-4.5-2z' },
            AK47:    { vb: '0 0 56 22', d: 'M3 10.5l9-2.2h12l2-1.8h12l1.5 1.3h12.5v2.4H39.5l-2 1.8H32l2.2 6.5-3.4.9-2.6-6.2h-4.6l-1.4 4.3h-3.1l1.2-4.3h-6.8l-7.5 3.1-3-1.4z' }
        };

        const SVG_NS = 'http://www.w3.org/2000/svg';
        const decodePromises = [];

        for (const [id, def] of Object.entries(svgDefs)) {
            if (!this._weaponIconTemplates.has(id) && typeof document !== 'undefined') {
                const svgEl = document.createElementNS(SVG_NS, 'svg');
                svgEl.setAttribute('viewBox', def.vb);
                svgEl.setAttribute('aria-hidden', 'true');
                svgEl.setAttribute('focusable', 'false');
                const pathEl = document.createElementNS(SVG_NS, 'path');
                pathEl.setAttribute('d', def.d);
                svgEl.appendChild(pathEl);
                this._weaponIconTemplates.set(id, svgEl);
            }

            if (!this._weaponIconDataUrls.has(id)) {
                const markup = `<svg xmlns="${SVG_NS}" viewBox="${def.vb}" fill="#FFFFFF"><path d="${def.d}"/></svg>`;
                const dataUrl = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(markup)}`;
                this._weaponIconDataUrls.set(id, dataUrl);

                if (typeof Image !== 'undefined') {
                    const img = new Image();
                    img.decoding = 'async';
                    img.src = dataUrl;
                    this._weaponIconBitmaps.set(id, img);
                    if (typeof img.decode === 'function') {
                        decodePromises.push(img.decode().catch(() => {}));
                    }
                }
            }
        }

        return Promise.allSettled(decodePromises);
    }

    // Returns a fast O(1) cloned <svg> DOM node (zero innerHTML parsing during combat!)
    getWeaponIconNode(weaponId, cssClass = 'weapon-svg-icon') {
        if (this._weaponIconTemplates.size === 0) {
            this.preloadWeaponIconsBatch();
        }
        const key = (weaponId || 'AK47').toUpperCase();
        const template = this._weaponIconTemplates.get(key) || this._weaponIconTemplates.get('AK47');
        if (!template) return null;
        const clone = template.cloneNode(true);
        clone.setAttribute('class', cssClass);
        return clone;
    }

    getWeaponIconDataUrl(weaponId) {
        if (this._weaponIconDataUrls.size === 0) {
            this.preloadWeaponIconsBatch();
        }
        const key = (weaponId || 'AK47').toUpperCase();
        return this._weaponIconDataUrls.get(key) || this._weaponIconDataUrls.get('AK47') || '';
    }

    // ── BATCH 2: PRELOAD CHARACTER TACTICAL TEXTURES, PALETTES & GLOO WALL SKINS ─
    preloadCharacterAndSkinTexturesBatch() {
        const paletteKeys = [
            'freya', 'war_char_eva', 'sophia', 'war_char_crimson',
            'asian', 'war_char_commando', 'war_char_zane', 'war_char_neon',
            'war_char_cyborg', 'mercenary', 'medic'
        ];

        // Pre-warm shared material cache for all character skins & bot archetypes
        for (const key of paletteKeys) {
            const pal = this._resolveCharPalette(key);
            this._getOpMat(pal.armor, 0.44, 0.28);
            this._getOpMat(pal.vest, 0.62, 0.16);
            this._getOpMat(pal.accent, 0.30, 0.72);
            this._getOpMat(pal.pants, 0.74, 0.08);
            this._getOpMat(pal.visor, 0.14, 0.65);

            // Generate lightweight 64x64 tactical fabric micro-weave texture per outfit palette once
            if (!this._characterTextures.has(key) && typeof document !== 'undefined' && typeof THREE !== 'undefined') {
                const c = document.createElement('canvas');
                c.width = 64;
                c.height = 64;
                const ctx = c.getContext('2d');
                if (ctx) {
                    const baseHex = '#' + pal.armor.toString(16).padStart(6, '0');
                    const accentHex = '#' + pal.accent.toString(16).padStart(6, '0');
                    ctx.fillStyle = baseHex;
                    ctx.fillRect(0, 0, 64, 64);
                    ctx.fillStyle = 'rgba(0,0,0,0.16)';
                    for (let y = 0; y < 64; y += 8) {
                        for (let x = (y % 16 === 0 ? 0 : 4); x < 64; x += 8) {
                            ctx.fillRect(x, y, 4, 4);
                        }
                    }
                    ctx.fillStyle = accentHex;
                    ctx.globalAlpha = 0.22;
                    ctx.fillRect(0, 28, 64, 4);
                    ctx.globalAlpha = 1.0;

                    const tex = new THREE.CanvasTexture(c);
                    tex.wrapS = THREE.RepeatWrapping;
                    tex.wrapT = THREE.RepeatWrapping;
                    tex.generateMipmaps = false;
                    tex.minFilter = THREE.LinearFilter;
                    tex.magFilter = THREE.LinearFilter;
                    tex.needsUpdate = true;
                    this._characterTextures.set(key, tex);
                }
            }
        }

        // Pre-warm all Gloo Wall procedural skin textures in one batch so first deploy has zero stutter
        if (window.GlooWallSkinManager && Array.isArray(window.GLOO_WALL_SKINS)) {
            for (const skin of window.GLOO_WALL_SKINS) {
                try {
                    window.GlooWallSkinManager.getTexture(skin.id);
                } catch (_) {}
            }
        }
    }

    // Uploads preloaded character, rigged-model, and Gloo Wall textures to WebGL GPU ahead of frame 1
    warmUpGpuTextures(renderer) {
        if (!renderer || typeof renderer.initTexture !== 'function') return;
        const initTex = (tex) => {
            if (!tex || this._gpuWarmedTextures.has(tex)) return;
            try {
                renderer.initTexture(tex);
                this._gpuWarmedTextures.add(tex);
            } catch (_) {}
        };

        for (const tex of this._characterTextures.values()) initTex(tex);

        const freya = this.models['char_freya'];
        if (freya) {
            freya.traverse((child) => {
                if (!child.isMesh || !child.material) return;
                const mats = Array.isArray(child.material) ? child.material : [child.material];
                mats.forEach((m) => {
                    if (m && m.map) initTex(m.map);
                    if (m && m.emissiveMap) initTex(m.emissiveMap);
                });
            });
        }

        if (window.GlooWallSkinManager && Array.isArray(window.GLOO_WALL_SKINS)) {
            for (const skin of window.GLOO_WALL_SKINS) {
                try {
                    const tex = window.GlooWallSkinManager.getTexture(skin.id);
                    initTex(tex);
                } catch (_) {}
            }
        }
    }

    // Captures immutable rest-pose bone transforms right after GLB parse (before any mixer mutates them)
    _captureRestBonePoses(rigScene) {
        if (!rigScene || rigScene.userData.restBonePoses) return;
        const poses = new Map();
        rigScene.traverse((node) => {
            if (node.isBone) {
                poses.set(node.name, {
                    pos: node.position.clone(),
                    quat: node.quaternion.clone(),
                    scale: node.scale.clone()
                });
            }
        });
        rigScene.userData.restBonePoses = poses;
    }

    _restoreRestBonePoses(rigScene) {
        const poses = rigScene && rigScene.userData && rigScene.userData.restBonePoses;
        if (!poses) return;
        rigScene.traverse((node) => {
            if (node.isBone && poses.has(node.name)) {
                const p = poses.get(node.name);
                node.position.copy(p.pos);
                node.quaternion.copy(p.quat);
                node.scale.copy(p.scale);
            }
        });
        rigScene.updateMatrixWorld(true);
    }

    _downscaleTexture(tex, maxDim = 256) {
        if (!tex || !tex.image) return tex;
        try {
            const img = tex.image;
            const w = img.width || img.naturalWidth || 0;
            const h = img.height || img.naturalHeight || 0;
            if (w <= maxDim && h <= maxDim) return tex;
            if (w <= 0 || h <= 0) return tex;

            const scale = maxDim / Math.max(w, h);
            const nw = Math.max(16, Math.round(w * scale));
            const nh = Math.max(16, Math.round(h * scale));
            const canvas = document.createElement('canvas');
            canvas.width = nw;
            canvas.height = nh;
            const ctx = canvas.getContext('2d');
            if (!ctx) return tex;
            ctx.drawImage(img, 0, 0, nw, nh);
            if (typeof img.close === 'function') {
                try { img.close(); } catch (_) {}
            }
            tex.image = canvas;
            tex.format = THREE.RGBAFormat;
            tex.generateMipmaps = false;
            tex.minFilter = THREE.LinearFilter;
            tex.magFilter = THREE.LinearFilter;
            tex.needsUpdate = true;
        } catch (_) {
            // Keep original texture if canvas draw is unsupported
        }
        return tex;
    }

    _optimizeMaterialForMobile(m, isModern) {
        if (!m) return;
        const mName = (m.name || '').toLowerCase();
        if (
            mName.includes('hair') || mName.includes('bushy') ||
            mName.includes('stubble') || mName.includes('eyelash') ||
            mName.includes('leaf') || mName.includes('foliage') ||
            mName.includes('palm') || mName.includes('banana')
        ) {
            m.transparent = false;
            m.alphaTest = 0.35;
            m.depthWrite = true;
            m.side = THREE.DoubleSide;
        } else if (isModern) {
            m.side = THREE.DoubleSide;
        }

        if (this.isMobileWebView) {
            // Avoid expensive full-screen KHR_materials_transmission render pass (e.g., Gloo Wall ice) on mobile WebGL
            if (typeof m.transmission === 'number' && m.transmission > 0) {
                m.transmission = 0;
                m.transparent = true;
                m.opacity = Math.min(typeof m.opacity === 'number' ? m.opacity : 1.0, 0.78);
            }

            // Downscale primary diffuse/emissive maps to 256px max and keep WebGL2-safe RGBAFormat
            if (m.map) {
                this._downscaleTexture(m.map, 256);
                if (m.map.format === THREE.RGBFormat) m.map.format = THREE.RGBAFormat;
            }
            if (m.emissiveMap) {
                this._downscaleTexture(m.emissiveMap, 256);
                if (m.emissiveMap.format === THREE.RGBFormat) m.emissiveMap.format = THREE.RGBAFormat;
            }

            // Dispose heavy auxiliary PBR texture maps on Android WebView to prevent Chromium renderer OOM
            const heavyMaps = ['normalMap', 'roughnessMap', 'metalnessMap', 'aoMap', 'bumpMap', 'displacementMap', 'alphaMap', 'transmissionMap'];
            for (const key of heavyMaps) {
                if (m[key]) {
                    try {
                        if (m[key].image && typeof m[key].image.close === 'function') {
                            m[key].image.close();
                        }
                        m[key].dispose();
                    } catch (_) {}
                    m[key] = null;
                }
            }
            m.needsUpdate = true;
        }
    }

    loadAllModels(onComplete) {
        // Phase 0: Immediately execute batch preloading for HUD weapon icons & character/skin textures
        if (!this._batchPreloadDone) {
            this._batchPreloadDone = true;
            this.preloadWeaponIconsBatch();
            this.preloadCharacterAndSkinTexturesBatch();
        }

        if (!this.loader) {
            console.warn("[BlenderLoader] THREE.GLTFLoader not available, using procedural fallback");
            this.isLoaded = true;
            if (onComplete) onComplete();
            return;
        }

        // Build active boot manifest from the canonical local asset bundle registry:
        // Mobile WebView loads all 17 lightweight local GLBs (~1.5MB total) and skips the 5 multi-MB desktop GLBs
        // (character_freya 8.7MB, anims_combat 2.5MB, building_modern 2.2MB, gun_deagle 1.3MB, tree_oak_detailed 666KB).
        const modelFiles = {};
        for (const [key, entry] of Object.entries(this.assetManifest)) {
            if (!this.isMobileWebView || entry.mobileBoot) {
                modelFiles[key] = this.resolveAssetUrl(entry.path);
            }
        }

        // Group aliases by unique resolved GLB URL so every file is fetched & parsed exactly ONCE
        const pathToKeys = new Map();
        for (const [key, resolvedPath] of Object.entries(modelFiles)) {
            if (!pathToKeys.has(resolvedPath)) pathToKeys.set(resolvedPath, []);
            pathToKeys.get(resolvedPath).push(key);
        }

        const uniqueEntries = Array.from(pathToKeys.entries());
        let loadedCount = 0;
        let queueAborted = false;

        const criticalPaths = new Set();
        for (const [key, entry] of Object.entries(this.assetManifest)) {
            if (entry.critical && modelFiles[key]) criticalPaths.add(modelFiles[key]);
        }
        let criticalDone = 0;

        const finishBoot = () => {
            if (!this.isLoaded) {
                this.isLoaded = true;
                console.log(`[BlenderLoader] Ready: ${loadedCount}/${uniqueEntries.length} local bundle GLBs (${Object.keys(this.models).length} aliases).`);
                if (onComplete) onComplete();
            }
        };

        const checkCompletion = (path) => {
            loadedCount++;
            if (path && criticalPaths.has(path)) criticalDone++;
            if (typeof window.onWarLandLoadProgress === 'function') {
                window.onWarLandLoadProgress(loadedCount, uniqueEntries.length);
            }
            if (loadedCount >= uniqueEntries.length) {
                finishBoot();
            }
        };

        // Safety: never hang boot. Start once characters are in (props keep streaming), or after a hard cap.
        const bootStart = performance.now();
        const bootPoll = setInterval(() => {
            if (this.isLoaded) { clearInterval(bootPoll); return; }
            const elapsed = performance.now() - bootStart;
            const softCap = this.isMobileWebView ? 6000 : 5500;
            if ((criticalDone >= criticalPaths.size && elapsed > softCap) || elapsed > 15000) {
                clearInterval(bootPoll);
                console.warn("[BlenderLoader] Fast-starting game; remaining props stream in the background.");
                finishBoot();
            }
        }, 250);

        // Strictly sequential (1 GLB at a time) with per-model watchdog & GC yield to prevent Android WebView hangs
        let nextIdx = 0;

        const pumpQueue = () => {
            if (nextIdx >= uniqueEntries.length) return;
            const [path, aliases] = uniqueEntries[nextIdx++];
            const primaryKey = aliases[0];
            const isFoliageOrRock = primaryKey.includes('tree') || primaryKey.includes('rock');
            const isBuilding = primaryKey.includes('building') || primaryKey.includes('cooling_tower');
            const isModern = primaryKey === 'building_modern';
            const isAnimPack = primaryKey === 'anims_combat';
            const isCharacter = primaryKey.startsWith('char_');

            let settled = false;
            const perAssetWatchdog = setTimeout(() => {
                if (settled) return;
                settled = true;
                console.warn(`[BlenderLoader] Timeout skipping slow asset ${path}`);
                checkCompletion(path);
                setTimeout(pumpQueue, 8);
            }, isAnimPack || isCharacter ? 12000 : (this.isMobileWebView ? 4000 : 5000));

            this.loader.load(
                path,
                (gltf) => {
                    if (settled) return;
                    settled = true;
                    clearTimeout(perAssetWatchdog);
                    if (isAnimPack) {
                        if (gltf.animations && gltf.animations.length > 0) {
                            this.animations['combat'] = gltf.animations;
                            if (window.animationSystem) {
                                // Pass gltf.scene so AnimationSystem captures true Mixamo source rest-pose axes!
                                window.animationSystem.loadAnimationsFromGLB(gltf.animations, gltf.scene);
                            }
                        }
                        checkCompletion(path);
                        setTimeout(pumpQueue, 8);
                        return;
                    }

                    let hasSkinned = false;
                    gltf.scene.traverse((child) => {
                        if (child.isSkinnedMesh) {
                            hasSkinned = true;
                            child.frustumCulled = false; // Prevent skinned mesh disappearing when animated
                        }
                        if (child.isMesh) {
                            child.castShadow = !this.isMobileWebView && !isFoliageOrRock && !isBuilding;
                            child.receiveShadow = !this.isMobileWebView;
                            if (!child.isSkinnedMesh) child.frustumCulled = true;

                            if (child.material) {
                                const mats = Array.isArray(child.material) ? child.material : [child.material];
                                mats.forEach(m => {
                                    this._optimizeMaterialForMobile(m, isModern);
                                    if (isCharacter && m.color && !m.userData.baseColor) {
                                        m.userData.baseColor = m.color.clone();
                                    }
                                });
                            }
                        }
                    });

                    if (!hasSkinned && (primaryKey.startsWith('gun_') || primaryKey === 'parachute' || primaryKey === 'airdrop_crate' || primaryKey === 'gloowall' || isFoliageOrRock || primaryKey === 'watchtower' || primaryKey === 'container')) {
                        try {
                            const flat = this._flattenByMaterial(gltf.scene);
                            if (flat !== gltf.scene) gltf.scene = flat;
                        } catch (flatErr) { console.warn('[BlenderLoader] flatten skipped', primaryKey, flatErr); }
                    }
                    gltf.scene.userData.hasSkinnedMesh = hasSkinned;
                    gltf.scene.userData.modelKey = primaryKey;
                    if (isCharacter && hasSkinned) {
                        this._captureRestBonePoses(gltf.scene);
                    }
                    aliases.forEach((key) => {
                        this.models[key] = gltf.scene;
                    });

                    // Warm newly loaded character textures immediately if renderer is already initialized
                    if (isCharacter && window.gameEngine && window.gameEngine.renderer) {
                        this.warmUpGpuTextures(window.gameEngine.renderer);
                    }

                    // If player already spawned with fallback before char_freya finished streaming, hot-swap!
                    if (primaryKey === 'char_freya' && window.player && (!window.player.blenderModel || !window.player.blenderModel.userData.hasSkinnedMesh)) {
                        const activeSkin = localStorage.getItem('warland_skin') || window.activeSkinId || 'freya';
                        window.player.applySkin(activeSkin);
                    }

                    checkCompletion(path);
                    setTimeout(pumpQueue, 12);
                },
                undefined,
                (err) => {
                    if (settled) return;
                    settled = true;
                    clearTimeout(perAssetWatchdog);
                    console.warn(`[BlenderLoader] Skip/fallback for ${path}:`, err);
                    checkCompletion(path);
                    setTimeout(pumpQueue, 8);
                }
            );
        };

        pumpQueue();
    }

    _getOpMat(hex, roughness = 0.55, metalness = 0.15) {
        const key = `${hex}_${roughness}_${metalness}`;
        let mat = this._sharedOpMats.get(key);
        if (!mat) {
            mat = new THREE.MeshStandardMaterial({ color: hex, roughness, metalness });
            this._sharedOpMats.set(key, mat);
        }
        return mat;
    }

    // Properly clones meshes; shares static materials by default for 60fps
    _safeClone(src, cloneMaterials = false) {
        if (!src) return null;
        const clone = src.clone();
        if (cloneMaterials) {
            clone.traverse(node => {
                if (node.isMesh && node.material) {
                    if (Array.isArray(node.material)) {
                        node.material = node.material.map(m => m.clone());
                    } else {
                        node.material = node.material.clone();
                    }
                }
            });
        }
        clone.userData.hasSkinnedMesh = false;
        return clone;
    }

    // Grounds a cloned mesh inside a pivot Group so its base sits cleanly at Y = 0 and X/Z are centered
    _wrapAndGround(rawClone, targetHeight = null, maxExtent = null, centerXZ = true) {
        const wrapper = new THREE.Group();
        rawClone.position.set(0, 0, 0);
        wrapper.add(rawClone);
        wrapper.updateMatrixWorld(true);

        let box = new THREE.Box3().setFromObject(rawClone);
        let size = new THREE.Vector3();
        box.getSize(size);

        if (targetHeight && size.y > 0.0001) {
            const s = targetHeight / size.y;
            rawClone.scale.multiplyScalar(s);
            wrapper.updateMatrixWorld(true);
            box = new THREE.Box3().setFromObject(rawClone);
            box.getSize(size);
        } else if (maxExtent) {
            const maxDim = Math.max(size.x, size.y, size.z);
            if (maxDim > 0.0001) {
                const s = maxExtent / maxDim;
                rawClone.scale.multiplyScalar(s);
                wrapper.updateMatrixWorld(true);
                box = new THREE.Box3().setFromObject(rawClone);
                box.getSize(size);
            }
        }

        const center = new THREE.Vector3();
        box.getCenter(center);

        if (centerXZ) {
            rawClone.position.x -= center.x;
            rawClone.position.z -= center.z;
        }
        rawClone.position.y -= box.min.y;

        wrapper.updateMatrixWorld(true);
        const finalBox = new THREE.Box3().setFromObject(wrapper);
        const finalSize = new THREE.Vector3();
        finalBox.getSize(finalSize);
        wrapper.userData.bboxSize = finalSize;
        return wrapper;
    }

    // ── REALISTIC SKINNED 3D PLAYER (MIXAMO RIG) + SLEEK SCULPTED NON-BLOCKY BOTS ──
    _resolveCharPalette(charType) {
        const key = (charType || 'freya').toLowerCase();
        const palettes = {
            'freya':              { armor: 0x1D4ED8, vest: 0x0F172A, accent: 0xF5C76A, pants: 0x1E293B, visor: 0x38BDF8, outfitTint: null },
            'female':             { armor: 0x1D4ED8, vest: 0x0F172A, accent: 0xF5C76A, pants: 0x1E293B, visor: 0x38BDF8, outfitTint: null },
            'war_char_eva':       { armor: 0x0369A1, vest: 0x0F172A, accent: 0xF5C76A, pants: 0x1E293B, visor: 0x38BDF8, outfitTint: 0x7DD3FC },
            'eva':                { armor: 0x0369A1, vest: 0x0F172A, accent: 0xF5C76A, pants: 0x1E293B, visor: 0x38BDF8, outfitTint: 0x7DD3FC },
            'sophia':             { armor: 0xB91C1C, vest: 0x111827, accent: 0xFACC15, pants: 0x1F2937, visor: 0xF59E0B, outfitTint: 0xF87171 },
            'war_char_sophia':    { armor: 0xB91C1C, vest: 0x111827, accent: 0xFACC15, pants: 0x1F2937, visor: 0xF59E0B, outfitTint: 0xF87171 },
            'war_char_crimson':   { armor: 0x991B1B, vest: 0x111827, accent: 0xF59E0B, pants: 0x1F2937, visor: 0xEF4444, outfitTint: 0xEF4444 },
            'asian':              { armor: 0x0F766E, vest: 0x111827, accent: 0x34D399, pants: 0x1E293B, visor: 0x2DD4BF, outfitTint: 0x34D399 },
            'war_char_commando':  { armor: 0x15803D, vest: 0x1C1917, accent: 0xF5C76A, pants: 0x292524, visor: 0x22C55E, outfitTint: 0x86EFAC },
            'commando':           { armor: 0x15803D, vest: 0x1C1917, accent: 0xF5C76A, pants: 0x292524, visor: 0x22C55E, outfitTint: 0x86EFAC },
            'war_char_zane':      { armor: 0x334155, vest: 0x0F172A, accent: 0xF5C76A, pants: 0x1E293B, visor: 0xF59E0B, outfitTint: 0xCBD5E1 },
            'war_char_neon':      { armor: 0x0284C7, vest: 0x0B1220, accent: 0x22D3EE, pants: 0x172554, visor: 0x22D3EE, outfitTint: 0x38BDF8 },
            'war_char_cyborg':    { armor: 0x4C1D95, vest: 0x0B1220, accent: 0xA78BFA, pants: 0x17243A, visor: 0xC084FC, outfitTint: 0xC084FC },
            'cyborg':             { armor: 0x4C1D95, vest: 0x0B1220, accent: 0x258BFF, pants: 0x17243A, visor: 0x60A5FA, outfitTint: 0xC084FC },
            'mercenary':          { armor: 0x7C2D12, vest: 0x18181B, accent: 0xFB923C, pants: 0x27272A, visor: 0xF97316, outfitTint: 0xFDBA74 },
            'medic':              { armor: 0xE2E8F0, vest: 0x1E293B, accent: 0xEF4444, pants: 0x334155, visor: 0x38BDF8, outfitTint: 0xF8FAFC }
        };
        return palettes[key] || palettes['freya'];
    }

    _tintRiggedCharacterOutfit(rigScene, charType) {
        const pal = this._resolveCharPalette(charType);
        const tintColor = pal.outfitTint ? new THREE.Color(pal.outfitTint) : null;
        const clothingKeywords = ['top', 'skirt', 'cap', 'stocking', 'under', 'vest', 'armor', 'cloth', 'jacket'];

        rigScene.traverse((child) => {
            if (!child.isMesh || !child.material) return;
            const mats = Array.isArray(child.material) ? child.material : [child.material];
            const meshName = (child.name || '').toLowerCase();
            mats.forEach((m) => {
                if (!m || !m.color) return;
                if (!m.userData.baseColor) m.userData.baseColor = m.color.clone();
                const matName = (m.name || '').toLowerCase();
                const isOutfit = clothingKeywords.some(k => matName.includes(k) || meshName.includes(k));
                if (isOutfit) {
                    if (tintColor) {
                        m.color.copy(m.userData.baseColor).lerp(tintColor, 0.52);
                    } else {
                        m.color.copy(m.userData.baseColor);
                    }
                    m.needsUpdate = true;
                }
            });
        });
    }

    // Collapses a static multi-mesh GLB (guns, props) into one mesh per material => 1-3 draw calls instead of 10-25
    _flattenByMaterial(root) {
        let skinned = false;
        root.traverse((o) => { if (o.isSkinnedMesh) skinned = true; });
        if (skinned) return root;
        root.updateMatrixWorld(true);
        const inv = new THREE.Matrix4().copy(root.matrixWorld).invert();
        const buckets = new Map();
        const m = new THREE.Matrix4();
        const nm = new THREE.Matrix3();
        const v = new THREE.Vector3();
        let meshCount = 0;
        root.traverse((o) => {
            if (!o.isMesh || !o.geometry || !o.geometry.attributes.position) return;
            meshCount++;
            const g = o.geometry;
            const mats = Array.isArray(o.material) ? o.material : [o.material];
            const groups = (Array.isArray(o.material) && g.groups && g.groups.length) ? g.groups
                : [{ start: 0, count: g.index ? g.index.count : g.attributes.position.count, materialIndex: 0 }];
            m.multiplyMatrices(inv, o.matrixWorld);
            for (const grp of groups) {
                const mat = mats[grp.materialIndex || 0];
                if (!mat) continue;
                let b = buckets.get(mat);
                if (!b) { b = { pos: [], nor: [], uv: [], idx: [], vcount: 0, cast: false }; buckets.set(mat, b); }
                b.cast = b.cast || o.castShadow;
                const P = g.attributes.position, N = g.attributes.normal, U = g.attributes.uv;
                nm.getNormalMatrix(m);
                const flip = m.determinant() < 0;
                const base = b.vcount;
                // copy the whole vertex range once per mesh+material (simple & safe)
                for (let i = 0; i < P.count; i++) {
                    v.set(P.getX(i), P.getY(i), P.getZ(i)).applyMatrix4(m);
                    b.pos.push(v.x, v.y, v.z);
                    if (N) { v.set(N.getX(i), N.getY(i), N.getZ(i)).applyMatrix3(nm).normalize(); b.nor.push(v.x, v.y, v.z); }
                    else b.nor.push(0, 1, 0);
                    if (U) b.uv.push(U.getX(i), U.getY(i)); else b.uv.push(0, 0);
                }
                b.vcount += P.count;
                const end = grp.start + grp.count;
                for (let i = grp.start; i < end; i += 3) {
                    const a = (g.index ? g.index.getX(i) : i) + base;
                    const c1 = (g.index ? g.index.getX(i + 1) : i + 1) + base;
                    const c2 = (g.index ? g.index.getX(i + 2) : i + 2) + base;
                    b.idx.push(a, flip ? c2 : c1, flip ? c1 : c2);
                }
            }
        });
        if (meshCount <= buckets.size) return root;
        const out = new THREE.Group();
        out.name = root.name;
        out.userData = root.userData;
        for (const [mat, b] of buckets) {
            const geom = new THREE.BufferGeometry();
            geom.setAttribute('position', new THREE.Float32BufferAttribute(b.pos, 3));
            geom.setAttribute('normal', new THREE.Float32BufferAttribute(b.nor, 3));
            geom.setAttribute('uv', new THREE.Float32BufferAttribute(b.uv, 2));
            geom.setIndex(b.vcount > 65535 ? new THREE.Uint32BufferAttribute(b.idx, 1) : new THREE.Uint16BufferAttribute(b.idx, 1));
            geom.computeBoundingSphere();
            const mesh = new THREE.Mesh(geom, mat);
            mesh.castShadow = b.cast;
            mesh.receiveShadow = !this.isMobileWebView;
            out.add(mesh);
        }
        return out;
    }

    // Deep clone that re-binds every SkinnedMesh to the cloned bones (equivalent of SkeletonUtils.clone)
    _cloneSkinned(source) {
        const sourceLookup = new Map();
        const cloneLookup = new Map();
        const clone = source.clone();
        const walk = (a, b) => {
            sourceLookup.set(b, a);
            cloneLookup.set(a, b);
            for (let i = 0; i < a.children.length; i++) walk(a.children[i], b.children[i]);
        };
        walk(source, clone);
        clone.traverse((node) => {
            if (!node.isSkinnedMesh) return;
            const src = sourceLookup.get(node);
            if (!src || !src.skeleton || !Array.isArray(src.skeleton.bones)) return;
            const srcBones = src.skeleton.bones;
            node.skeleton = src.skeleton.clone();
            node.bindMatrix.copy(src.bindMatrix);
            node.skeleton.bones = srcBones.map((b) => cloneLookup.get(b) || b);
            node.bind(node.skeleton, node.bindMatrix);
        });
        return clone;
    }

    // Outfit tint per bot archetype; materials are cloned once per archetype and shared (few shader programs)
    _applyBotOutfit(rig, charType) {
        const key = (charType || 'freya').toLowerCase();
        let cache = this._botMatCache.get(key);
        if (!cache) { cache = new Map(); this._botMatCache.set(key, cache); }
        const pal = this._resolveCharPalette(key);
        const tint = pal.outfitTint ? new THREE.Color(pal.outfitTint) : null;
        const clothing = ['top', 'skirt', 'cap', 'stocking', 'under', 'vest', 'armor', 'cloth', 'jacket'];
        rig.traverse((n) => {
            if (!n.isMesh || !n.material) return;
            const apply = (m) => {
                if (!m) return m;
                const name = (m.name || '').toLowerCase();
                if (!tint || !clothing.some(k => name.includes(k))) return m;
                let cm = cache.get(m.uuid);
                if (!cm) {
                    cm = m.clone();
                    cm.color.copy(m.color).lerp(tint, 0.55);
                    cache.set(m.uuid, cm);
                }
                return cm;
            };
            n.material = Array.isArray(n.material) ? n.material.map(apply) : apply(n.material);
        });
    }

    createCharacterInstance(charType, options = {}) {
        const preferSkinned = !!(options && options.preferSkinned);

        // 1. Clean Realistic Non-Blocky Rigged 3D Model for Player (with full 22-clip retargeted Mixamo animations!)
        if (preferSkinned && this.models['char_freya'] && this.models['char_freya'].userData.hasSkinnedMesh) {
            const rigScene = this.models['char_freya'];
            // Reset transform AND restore immutable rest bone pose before wrapping so repeated applySkin calls never distort/double-scale
            if (rigScene.parent) rigScene.parent.remove(rigScene);
            rigScene.position.set(0, 0, 0);
            rigScene.rotation.set(0, 0, 0);
            rigScene.scale.set(1, 1, 1);
            this._restoreRestBonePoses(rigScene);

            this._tintRiggedCharacterOutfit(rigScene, charType);

            const wrapper = this._wrapAndGround(rigScene, 1.76, null, true);
            wrapper.name = `RiggedOperative_${charType || 'freya'}`;
            wrapper.userData.hasSkinnedMesh = true;
            wrapper.userData.isArticulatedOperative = false;
            wrapper.userData.characterKey = charType || 'freya';
            wrapper.userData.modelKey = rigScene.userData.modelKey || 'char_freya';
            return wrapper;
        }

        // 1b. Real rigged character for AI bots on desktop only (mobile WebView uses fast 11-joint operatives)
        const botSrc = this.models['char_bot'];
        if (!preferSkinned && !this.isMobileWebView && options.allowSkinned !== false && botSrc && botSrc.userData.hasSkinnedMesh && typeof THREE.SkinnedMesh !== 'undefined') {
            try {
                const rig = this._cloneSkinned(botSrc);
                rig.position.set(0, 0, 0);
                rig.rotation.set(0, 0, 0);
                rig.scale.set(1, 1, 1);
                rig.userData.restBonePoses = botSrc.userData.restBonePoses;
                rig.userData.hasSkinnedMesh = true;
                rig.userData.modelKey = botSrc.userData.modelKey || 'char_bot';
                this._applyBotOutfit(rig, charType);
                rig.traverse((n) => {
                    if (n.isSkinnedMesh) {
                        n.frustumCulled = true;
                        n.castShadow = false;
                        if (n.geometry && !n.geometry.boundingSphere) n.geometry.computeBoundingSphere();
                        if (n.geometry && n.geometry.boundingSphere && !n.geometry.userData.inflated) {
                            n.geometry.boundingSphere.radius *= 1.6; // animated poses stay inside
                            n.geometry.userData.inflated = true;
                        }
                    }
                });
                const wrapper = this._wrapAndGround(rig, 1.76, null, true);
                wrapper.name = `RiggedBot_${charType || 'freya'}`;
                wrapper.userData.hasSkinnedMesh = true;
                wrapper.userData.isArticulatedOperative = false;
                wrapper.userData.characterKey = charType || 'freya';
                wrapper.userData.modelKey = rig.userData.modelKey;
                return wrapper;
            } catch (e) {
                console.warn('[BlenderLoader] Skinned bot clone failed, using operative fallback', e);
            }
        }

        // 2. Sleek Sculpted Non-Blocky 11-Joint Humanoid Operative (60fps Zero-OOM for Mobile WebView & AI Bots)
        if (!this._sharedOpGeoms) {
            this._sharedOpGeoms = {
                hip: new THREE.CylinderGeometry(0.165, 0.155, 0.17, 12),
                belt: new THREE.CylinderGeometry(0.174, 0.174, 0.055, 12),
                chest: new THREE.CylinderGeometry(0.205, 0.155, 0.48, 12),
                chestPlate: new THREE.CylinderGeometry(0.212, 0.168, 0.32, 12),
                shoulderBridge: new THREE.SphereGeometry(0.18, 12, 8),
                chestEmblem: new THREE.CylinderGeometry(0.052, 0.052, 0.032, 10),
                magPouch: new THREE.BoxGeometry(0.068, 0.105, 0.045),
                backpack: new THREE.CylinderGeometry(0.125, 0.135, 0.33, 10),
                packCap: new THREE.SphereGeometry(0.125, 10, 6),
                antenna: new THREE.CylinderGeometry(0.008, 0.012, 0.22, 6),
                neck: new THREE.CylinderGeometry(0.058, 0.072, 0.09, 10),
                skull: new THREE.SphereGeometry(0.138, 12, 12),
                helmet: new THREE.SphereGeometry(0.158, 12, 10, 0, Math.PI * 2, 0, Math.PI * 0.60),
                helmetBrim: new THREE.BoxGeometry(0.22, 0.028, 0.09),
                visor: new THREE.BoxGeometry(0.215, 0.078, 0.065),
                earpiece: new THREE.CylinderGeometry(0.038, 0.038, 0.032, 8),
                pauldron: new THREE.SphereGeometry(0.082, 10, 8),
                upperArm: new THREE.CylinderGeometry(0.064, 0.052, 0.27, 10),
                elbow: new THREE.SphereGeometry(0.053, 8, 8),
                lowerArm: new THREE.CylinderGeometry(0.052, 0.041, 0.24, 10),
                glove: new THREE.SphereGeometry(0.048, 8, 8),
                hipJoint: new THREE.SphereGeometry(0.086, 10, 8),
                thigh: new THREE.CylinderGeometry(0.088, 0.068, 0.39, 10),
                kneepad: new THREE.SphereGeometry(0.066, 8, 8),
                shin: new THREE.CylinderGeometry(0.066, 0.052, 0.35, 10),
                bootAnkle: new THREE.CylinderGeometry(0.058, 0.064, 0.11, 10),
                bootToe: new THREE.SphereGeometry(0.066, 10, 8)
            };
        }
        const G = this._sharedOpGeoms;
        const pal = this._resolveCharPalette(charType);
        const armorMat = this._getOpMat(pal.armor, 0.44, 0.28);
        const vestMat = this._getOpMat(pal.vest, 0.58, 0.22);
        const accentMat = this._getOpMat(pal.accent, 0.28, 0.68);
        const pantsMat = this._getOpMat(pal.pants, 0.68, 0.12);
        const skinMat = this._getOpMat(0xE8BE9E, 0.64, 0.04);
        const bootMat = this._getOpMat(0x0B101B, 0.72, 0.16);
        const visorMat = this._getOpMat(pal.visor, 0.08, 0.92);

        const root = new THREE.Group();
        root.name = `Operative_${charType || 'freya'}`;

        // Local space convention (before player.js/bot_ai.js rotates root by Math.PI):
        // Front = +Z, Back = -Z, Up = +Y, Character Left = +X, Character Right = -X

        // 1. Sculpted Pelvis pivot (hip height = 0.88m so boots sit cleanly on y = 0)
        const pelvis = new THREE.Group();
        pelvis.name = 'Char_Pelvis';
        pelvis.position.set(0, 0.88, 0);
        pelvis.userData.restY = 0.88;
        root.add(pelvis);

        const hipMesh = new THREE.Mesh(G.hip, vestMat);
        hipMesh.scale.set(1.12, 1.0, 0.74);
        pelvis.add(hipMesh);

        const belt = new THREE.Mesh(G.belt, accentMat);
        belt.scale.set(1.12, 1.0, 0.76);
        belt.position.y = 0.05;
        pelvis.add(belt);

        // 2. Contoured Athletic Torso pivot (waist -> broad shoulders)
        const torso = new THREE.Group();
        torso.name = 'Char_Torso';
        torso.position.set(0, 0.08, 0);
        pelvis.add(torso);

        const chest = new THREE.Mesh(G.chest, armorMat);
        chest.scale.set(1.12, 1.0, 0.72);
        chest.position.y = 0.25;
        torso.add(chest);

        const chestPlate = new THREE.Mesh(G.chestPlate, vestMat);
        chestPlate.scale.set(1.10, 1.0, 0.78);
        chestPlate.position.y = 0.27;
        torso.add(chestPlate);

        const shoulderBridge = new THREE.Mesh(G.shoulderBridge, armorMat);
        shoulderBridge.scale.set(1.42, 0.48, 0.72);
        shoulderBridge.position.set(0, 0.44, 0);
        torso.add(shoulderBridge);

        // Front (+Z) glowing core emblem & twin tactical mag pouches
        const chestEmblem = new THREE.Mesh(G.chestEmblem, visorMat);
        chestEmblem.rotation.x = Math.PI / 2;
        chestEmblem.position.set(0, 0.35, 0.158);
        torso.add(chestEmblem);

        const pouchL = new THREE.Mesh(G.magPouch, accentMat);
        pouchL.position.set(0.082, 0.17, 0.145);
        torso.add(pouchL);

        const pouchR = new THREE.Mesh(G.magPouch, accentMat);
        pouchR.position.set(-0.082, 0.17, 0.145);
        torso.add(pouchR);

        // Back (-Z) Contoured Tactical Backpack + Comms Antenna
        const backpack = new THREE.Mesh(G.backpack, vestMat);
        backpack.scale.set(1.05, 1.0, 0.62);
        backpack.position.set(0, 0.28, -0.17);
        torso.add(backpack);

        const packCap = new THREE.Mesh(G.packCap, accentMat);
        packCap.scale.set(1.02, 0.45, 0.60);
        packCap.position.set(0, 0.43, -0.17);
        torso.add(packCap);

        const antenna = new THREE.Mesh(G.antenna, bootMat);
        antenna.position.set(-0.085, 0.54, -0.18);
        torso.add(antenna);

        // 3. Sculpted Head + Tactical Helmet + Unmistakable Front Visor (+Z)
        const head = new THREE.Group();
        head.name = 'Char_Head';
        head.position.set(0, 0.52, 0);
        torso.add(head);

        const neck = new THREE.Mesh(G.neck, skinMat);
        neck.position.y = 0.035;
        head.add(neck);

        const skull = new THREE.Mesh(G.skull, skinMat);
        skull.scale.set(0.92, 1.08, 0.98);
        skull.position.y = 0.175;
        head.add(skull);

        const helmet = new THREE.Mesh(G.helmet, vestMat);
        helmet.scale.set(0.98, 1.05, 1.04);
        helmet.position.y = 0.19;
        head.add(helmet);

        // Front helmet tactical brim (+Z)
        const helmetBrim = new THREE.Mesh(G.helmetBrim, accentMat);
        helmetBrim.position.set(0, 0.235, 0.118);
        helmetBrim.rotation.x = 0.12;
        head.add(helmetBrim);

        // Unmistakable Front Tactical Goggles / Glowing Visor (+Z)
        const visor = new THREE.Mesh(G.visor, visorMat);
        visor.position.set(0, 0.185, 0.122);
        head.add(visor);

        // Comms headset earpieces (±X)
        const earL = new THREE.Mesh(G.earpiece, accentMat);
        earL.rotation.z = Math.PI / 2;
        earL.position.set(0.142, 0.175, 0.0);
        head.add(earL);

        const earR = new THREE.Mesh(G.earpiece, accentMat);
        earR.rotation.z = Math.PI / 2;
        earR.position.set(-0.142, 0.175, 0.0);
        head.add(earR);

        // 4. Smooth Tapered Articulated Arms (Shoulder + Elbow Pivots)
        const buildArm = (upperName, foreName, xOffset) => {
            const shoulder = new THREE.Group();
            shoulder.name = upperName;
            shoulder.position.set(xOffset, 0.43, 0);

            const pauldron = new THREE.Mesh(G.pauldron, accentMat);
            pauldron.scale.set(1.05, 0.85, 1.05);
            shoulder.add(pauldron);

            const upper = new THREE.Mesh(G.upperArm, armorMat);
            upper.position.y = -0.145;
            shoulder.add(upper);

            const forearm = new THREE.Group();
            forearm.name = foreName;
            forearm.position.set(0, -0.28, 0);
            shoulder.add(forearm);

            const elbowJoint = new THREE.Mesh(G.elbow, vestMat);
            forearm.add(elbowJoint);

            const lower = new THREE.Mesh(G.lowerArm, vestMat);
            lower.position.y = -0.125;
            forearm.add(lower);

            const glove = new THREE.Mesh(G.glove, bootMat);
            glove.scale.set(0.95, 1.15, 1.08);
            glove.position.set(0, -0.265, 0.01);
            forearm.add(glove);

            return shoulder;
        };

        torso.add(buildArm('Char_Arm_L', 'Char_Forearm_L', +0.265));
        torso.add(buildArm('Char_Arm_R', 'Char_Forearm_R', -0.265));

        // 5. Smooth Tapered Articulated Legs (Hip + Knee Pivots)
        const buildLeg = (thighName, calfName, xOffset) => {
            const hip = new THREE.Group();
            hip.name = thighName;
            hip.position.set(xOffset, -0.05, 0);

            const hipJoint = new THREE.Mesh(G.hipJoint, pantsMat);
            hip.add(hipJoint);

            const thigh = new THREE.Mesh(G.thigh, pantsMat);
            thigh.position.y = -0.20;
            hip.add(thigh);

            const calf = new THREE.Group();
            calf.name = calfName;
            calf.position.set(0, -0.39, 0);
            hip.add(calf);

            const kneepad = new THREE.Mesh(G.kneepad, accentMat);
            kneepad.scale.set(0.95, 0.85, 1.12);
            kneepad.position.set(0, 0.0, 0.028);
            calf.add(kneepad);

            const shin = new THREE.Mesh(G.shin, pantsMat);
            shin.position.y = -0.18;
            calf.add(shin);

            const bootAnkle = new THREE.Mesh(G.bootAnkle, bootMat);
            bootAnkle.position.set(0, -0.34, 0.01);
            calf.add(bootAnkle);

            const bootToe = new THREE.Mesh(G.bootToe, bootMat);
            bootToe.scale.set(0.98, 0.78, 1.65);
            bootToe.position.set(0, -0.385, 0.062);
            calf.add(bootToe);

            return hip;
        };

        pelvis.add(buildLeg('Char_Leg_L', 'Char_Calf_L', +0.11));
        pelvis.add(buildLeg('Char_Leg_R', 'Char_Calf_R', -0.11));

        root.userData.hasSkinnedMesh = false;
        root.userData.isArticulatedOperative = true;
        root.userData.animations = [];
        root.userData.characterKey = charType || 'freya';
        // Perf: ~40 primitive meshes per operative -> ~10 merged meshes (one per rigid limb & finish).
        // Animated joints (Char_*) keep their transforms, so every animation still works.
        try { this._mergeRigidParts(root); } catch (e) { console.warn('[WarLand] rigid merge skipped', e); }
        return root;
    }

    _mergedOpMat(metalBucket, rough) {
        if (!this._mergedOpMats) this._mergedOpMats = new Map();
        const key = metalBucket + '_' + rough.toFixed(1);
        let m = this._mergedOpMats.get(key);
        if (!m) {
            m = new THREE.MeshStandardMaterial({
                color: 0xffffff,
                vertexColors: true,
                roughness: rough,
                metalness: metalBucket === 'metal' ? 0.7 : 0.18
            });
            this._mergedOpMats.set(key, m);
        }
        return m;
    }

    _mergeRigidParts(root) {
        const nodes = [];
        root.traverse((n) => nodes.push(n));
        const tmpM = new THREE.Matrix4();
        const tmpN = new THREE.Matrix3();
        const v = new THREE.Vector3();
        for (const parent of nodes) {
            const leaves = parent.children.filter((c) =>
                c.isMesh && !c.isSkinnedMesh && c.children.length === 0 &&
                !(c.name && c.name.indexOf('Char_') === 0) &&
                c.material && !Array.isArray(c.material) && !c.material.map &&
                !c.material.transparent && c.geometry && c.geometry.attributes && c.geometry.attributes.position
            );
            if (leaves.length < 2) continue;
            const buckets = new Map();
            for (const leaf of leaves) {
                const mat = leaf.material;
                const metal = (mat.metalness || 0) >= 0.5 ? 'metal' : 'matte';
                const rough = Math.round((mat.roughness == null ? 0.6 : mat.roughness) * 2.5) / 2.5;
                const key = metal + '_' + rough.toFixed(1);
                if (!buckets.has(key)) buckets.set(key, { metal, rough, list: [] });
                buckets.get(key).list.push(leaf);
            }
            buckets.forEach((b) => {
                if (b.list.length < 2) return;
                let vCount = 0, iCount = 0;
                b.list.forEach((m) => {
                    const g = m.geometry;
                    vCount += g.attributes.position.count;
                    iCount += g.index ? g.index.count : g.attributes.position.count;
                });
                const pos = new Float32Array(vCount * 3);
                const nor = new Float32Array(vCount * 3);
                const col = new Float32Array(vCount * 3);
                const idx = vCount > 65535 ? new Uint32Array(iCount) : new Uint16Array(iCount);
                let vo = 0, io = 0;
                b.list.forEach((m) => {
                    m.updateMatrix();
                    tmpM.copy(m.matrix);
                    tmpN.getNormalMatrix(tmpM);
                    const g = m.geometry;
                    const P = g.attributes.position, N = g.attributes.normal;
                    const c = m.material.color || new THREE.Color(0xffffff);
                    for (let i = 0; i < P.count; i++) {
                        v.fromBufferAttribute(P, i).applyMatrix4(tmpM);
                        pos[(vo + i) * 3] = v.x; pos[(vo + i) * 3 + 1] = v.y; pos[(vo + i) * 3 + 2] = v.z;
                        if (N) {
                            v.fromBufferAttribute(N, i).applyMatrix3(tmpN).normalize();
                            nor[(vo + i) * 3] = v.x; nor[(vo + i) * 3 + 1] = v.y; nor[(vo + i) * 3 + 2] = v.z;
                        }
                        col[(vo + i) * 3] = c.r; col[(vo + i) * 3 + 1] = c.g; col[(vo + i) * 3 + 2] = c.b;
                    }
                    if (g.index) {
                        const I = g.index.array;
                        for (let k = 0; k < g.index.count; k++) idx[io + k] = I[k] + vo;
                        io += g.index.count;
                    } else {
                        for (let k = 0; k < P.count; k++) idx[io + k] = vo + k;
                        io += P.count;
                    }
                    vo += P.count;
                });
                const merged = new THREE.BufferGeometry();
                merged.setAttribute('position', new THREE.BufferAttribute(pos, 3));
                merged.setAttribute('normal', new THREE.BufferAttribute(nor, 3));
                merged.setAttribute('color', new THREE.BufferAttribute(col, 3));
                merged.setIndex(new THREE.BufferAttribute(idx, 1));
                merged.computeBoundingSphere();
                const mesh = new THREE.Mesh(merged, this._mergedOpMat(b.metal, b.rough));
                mesh.name = 'MergedRigid_' + (parent.name || 'part');
                mesh.castShadow = b.list.some((m) => m.castShadow);
                mesh.receiveShadow = b.list.some((m) => m.receiveShadow);
                b.list.forEach((m) => parent.remove(m));
                parent.add(mesh);
            });
        }
    }

    // ── SUPPLIED BUILDING INSTANCES (GROUNDED WITH EXACT BBOX METADATA) ──────
    createBuildingInstance(type, posX, posZ, rotY) {
        const keyMap = {
            'villa':      'building_villa',
            'townhouse':  'building_townhouse',
            'barracks':   'building_barracks',
            'hangar':     'building_hangar',
            'multistory': 'building_multistory'
        };
        const key = keyMap[type] || 'building_barracks';
        const src = this.models[key];
        if (!src) return null;

        const raw = this._safeClone(src, false);
        const g = this._wrapAndGround(raw, null, null, true);
        g.position.set(posX || 0, 0, posZ || 0);
        if (rotY) g.rotation.y = rotY;
        return g;
    }

    createCityBuildingInstance(binaIndex, posX, posZ, rotY, scale = 1.0) {
        // Use lightweight 40KB multistory GLB for city towers so downtown looks full at < 1% RAM
        const src = this.models['building_multistory'] || this.models['building_townhouse'];
        if (!src) return null;

        const raw = this._safeClone(src, false);
        const g = this._wrapAndGround(raw, null, null, true);
        const hash = typeof binaIndex === 'string'
            ? binaIndex.split('').reduce((a, ch) => a + ch.charCodeAt(0), 0)
            : Math.abs(binaIndex || 0);
        const heightBoost = 1.05 + (hash % 4) * 0.24;
        g.scale.set(scale * 1.1, scale * heightBoost, scale * 1.1);
        g.position.set(posX || 0, 0, posZ || 0);
        if (rotY) g.rotation.y = rotY;

        g.updateMatrixWorld(true);
        const wb = new THREE.Box3().setFromObject(g);
        g.position.y -= wb.min.y;
        const ws = new THREE.Vector3();
        wb.getSize(ws);
        g.userData.worldBoxSize = ws;
        return g;
    }

    createModernHouseInstance(houseIndex, posX, posZ, rotY, scale = 1.0) {
        const src = this.models['building_modern'];
        if (!src) {
            return this.createBuildingInstance('villa', posX, posZ, rotY);
        }
        const safeHouses = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 14, 15, 16, 17, 18, 19, 20];
        const houseNum = safeHouses[Math.floor(Math.abs(Number(houseIndex) || 0)) % safeHouses.length];
        const houseName = `house${houseNum}`;
        const foundHouse = src.getObjectByName(houseName);
        if (!foundHouse) return null;

        const clone = this._safeClone(foundHouse, false);
        clone.rotation.set(0, 0, 0);
        clone.scale.set(Math.abs(clone.scale.x), Math.abs(clone.scale.y), Math.abs(clone.scale.z));

        const group = this._wrapAndGround(clone, null, null, true);
        if (scale !== 1.0) group.scale.multiplyScalar(scale);
        group.position.set(posX || 0, 0, posZ || 0);
        if (rotY) group.rotation.y = rotY;

        group.updateMatrixWorld(true);
        const wb = new THREE.Box3().setFromObject(group);
        group.position.y -= wb.min.y;
        const ws = new THREE.Vector3();
        wb.getSize(ws);
        group.userData.worldBoxSize = ws;
        return group;
    }

    createCoolingTowerInstance(posX, posZ) {
        const src = this.models['cooling_tower'];
        if (!src) return null;
        const g = this._wrapAndGround(this._safeClone(src, false), 46, null, true);
        g.position.set(posX || 0, 0, posZ || 0);
        return g;
    }

    createWatchtowerInstance(posX, posZ) {
        const src = this.models['watchtower'];
        if (!src) return null;
        const g = this._wrapAndGround(this._safeClone(src, false), 14.5, null, true);
        g.position.set(posX || 0, 0, posZ || 0);
        return g;
    }

    createContainerInstance(posX, posY, posZ, colorHex) {
        const src = this.models['container'];
        if (!src) return null;
        const raw = this._safeClone(src, !!colorHex);
        const g = this._wrapAndGround(raw, 2.6, null, true);
        g.position.set(posX || 0, posY || 0, posZ || 0);
        if (colorHex) {
            g.traverse(c => {
                if (c.isMesh && c.material && c.material.color) {
                    c.material.color.setHex(colorHex);
                }
            });
        }
        return g;
    }

    // Sleek Low-Poly 3D Tactical Supercar (Zero OOM, < 2KB RAM)
    createMcLarenInstance(posX, posY, posZ, rotY) {
        const car = new THREE.Group();
        const bodyMat = this._getOpMat(0x258BFF, 0.22, 0.75);
        const trimMat = this._getOpMat(0x0B1220, 0.45, 0.4);
        const glassMat = this._getOpMat(0x0F172A, 0.1, 0.9);
        const goldMat = this._getOpMat(0xF5C76A, 0.25, 0.8);
        const tireMat = this._getOpMat(0x111827, 0.85, 0.1);
        const tailMat = this._getOpMat(0xEF4444, 0.2, 0.2);

        const chassis = new THREE.Mesh(new THREE.BoxGeometry(2.05, 0.56, 4.65), bodyMat);
        chassis.position.y = 0.56;
        car.add(chassis);

        const cabin = new THREE.Mesh(new THREE.BoxGeometry(1.52, 0.48, 2.05), glassMat);
        cabin.position.set(0, 1.02, -0.15);
        car.add(cabin);

        const wing = new THREE.Mesh(new THREE.BoxGeometry(2.1, 0.08, 0.42), trimMat);
        wing.position.set(0, 1.15, -2.05);
        car.add(wing);

        const headL = new THREE.Mesh(new THREE.BoxGeometry(0.45, 0.12, 0.1), goldMat);
        headL.position.set(-0.65, 0.62, 2.33);
        car.add(headL);

        const headR = headL.clone();
        headR.position.x = 0.65;
        car.add(headR);

        const tailBar = new THREE.Mesh(new THREE.BoxGeometry(1.7, 0.12, 0.1), tailMat);
        tailBar.position.set(0, 0.68, -2.33);
        car.add(tailBar);

        const wheelGeom = new THREE.CylinderGeometry(0.36, 0.36, 0.28, 12);
        wheelGeom.rotateZ(Math.PI / 2);
        [
            [-1.02, 0.36,  1.38],
            [ 1.02, 0.36,  1.38],
            [-1.02, 0.36, -1.42],
            [ 1.02, 0.36, -1.42]
        ].forEach(([wx, wy, wz]) => {
            const w = new THREE.Mesh(wheelGeom, tireMat);
            w.position.set(wx, wy, wz);
            car.add(w);
        });

        car.position.set(posX || 0, posY || 0, posZ || 0);
        if (rotY) car.rotation.y = rotY;
        return car;
    }

    createTreeInstance(posX, posZ, type, scale) {
        let x = 0, z = 0, treeType = 'oak', s = 1.0;
        if (typeof posX === 'string') {
            treeType = posX;
        } else {
            x = posX || 0;
            z = posZ || 0;
            treeType = type || 'oak';
            s = scale || 1.0;
        }

        let key = 'tree_oak';
        let targetH = 8.4;
        if (treeType === 'palm') {
            key = 'tree_oak';
            targetH = 7.6;
        } else if (treeType === 'oak_detailed') {
            key = this.models['tree_oak_detailed'] ? 'tree_oak_detailed' : 'tree_oak';
            targetH = 9.2;
        } else {
            key = this.models['tree_oak'] ? 'tree_oak' : 'tree_oak_detailed';
            targetH = 8.4;
        }
        const src = this.models[key] || this.models['tree_oak'] || this.models['tree_oak_detailed'];
        if (!src) return null;

        const raw = this._safeClone(src, false);
        const g = this._wrapAndGround(raw, targetH * s, null, true);
        g.position.set(x, 0, z);
        g.rotation.y = Math.random() * Math.PI * 2;
        return g;
    }

    _initSmoothRockAssets() {
        if (this._smoothRockReady) return;
        this._smoothRockReady = true;

        // Procedural weathered coastal granite + subtle moss texture
        const canvas = document.createElement('canvas');
        canvas.width = 256;
        canvas.height = 256;
        const ctx = canvas.getContext('2d');
        const grad = ctx.createLinearGradient(0, 0, 0, 256);
        grad.addColorStop(0, '#8E949B');
        grad.addColorStop(0.55, '#737980');
        grad.addColorStop(1, '#585E65');
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, 256, 256);

        // Soft mineral veins and smooth sedimentary variation
        for (let i = 0; i < 42; i++) {
            const x = Math.random() * 256;
            const y = Math.random() * 256;
            const rx = 18 + Math.random() * 44;
            const ry = 8 + Math.random() * 20;
            ctx.fillStyle = i % 3 === 0 ? 'rgba(180, 188, 196, 0.14)' : 'rgba(55, 62, 70, 0.16)';
            ctx.beginPath();
            ctx.ellipse(x, y, rx, ry, (Math.random() - 0.5) * 0.6, 0, Math.PI * 2);
            ctx.fill();
        }
        // Subtle moss tint near upper bands
        for (let i = 0; i < 18; i++) {
            const x = Math.random() * 256;
            const y = Math.random() * 110;
            const r = 10 + Math.random() * 22;
            ctx.fillStyle = 'rgba(92, 118, 78, 0.16)';
            ctx.beginPath();
            ctx.arc(x, y, r, 0, Math.PI * 2);
            ctx.fill();
        }

        const rockTex = new THREE.CanvasTexture(canvas);
        rockTex.wrapS = THREE.RepeatWrapping;
        rockTex.wrapT = THREE.RepeatWrapping;
        rockTex.repeat.set(2, 2);

        this._smoothRockMats = [
            new THREE.MeshStandardMaterial({ map: rockTex, color: 0xD2D6DC, roughness: 0.86, metalness: 0.04, flatShading: false }),
            new THREE.MeshStandardMaterial({ map: rockTex, color: 0xC4BDB2, roughness: 0.88, metalness: 0.03, flatShading: false }),
            new THREE.MeshStandardMaterial({ map: rockTex, color: 0xBAC4C8, roughness: 0.84, metalness: 0.05, flatShading: false })
        ];

        // Build 3 cached smooth organic boulder geometry variants (zero per-rock allocations)
        const buildSmoothLobe = (seed, rx, ry, rz) => {
            const geom = new THREE.SphereGeometry(1, 24, 18);
            const pos = geom.attributes.position;
            const v = new THREE.Vector3();
            for (let i = 0; i < pos.count; i++) {
                v.fromBufferAttribute(pos, i);
                // Smooth low-frequency harmonic undulation (never jagged or spiky)
                const n1 = Math.sin(v.x * 2.1 + seed) * Math.cos(v.y * 1.9 - seed * 0.7) * 0.10;
                const n2 = Math.cos(v.z * 2.4 + seed * 1.3) * Math.sin(v.x * 1.7 + v.z * 1.5) * 0.07;
                const n3 = Math.sin((v.x + v.y + v.z) * 3.1 + seed * 2.0) * 0.035;
                const disp = 1.0 + n1 + n2 + n3;

                let nx = v.x * rx * disp;
                let ny = v.y * ry * disp;
                let nz = v.z * rz * disp;

                // Gently flatten bottom so the boulder seats naturally into the terrain
                if (ny < -ry * 0.32) {
                    ny = -ry * 0.32 + (ny + ry * 0.32) * 0.25;
                }
                // Slight taper near crest for organic natural dome
                if (ny > 0) {
                    const taper = 1.0 - (ny / (ry * 1.25)) * 0.12;
                    nx *= taper;
                    nz *= taper;
                }
                pos.setXYZ(i, nx, ny + ry * 0.36, nz);
            }
            geom.computeVertexNormals();
            return geom;
        };

        this._smoothRockVariants = [
            {
                main: buildSmoothLobe(1.1, 1.38, 1.08, 1.22),
                side: buildSmoothLobe(4.2, 0.78, 0.64, 0.74),
                sideOffset: new THREE.Vector3(0.85, -0.04, 0.36),
                radius: 1.58,
                height: 1.55
            },
            {
                main: buildSmoothLobe(2.7, 1.48, 1.18, 1.32),
                side: buildSmoothLobe(5.9, 0.84, 0.70, 0.80),
                sideOffset: new THREE.Vector3(-0.78, -0.02, 0.48),
                radius: 1.66,
                height: 1.68
            },
            {
                main: buildSmoothLobe(3.8, 1.32, 1.26, 1.28),
                side: buildSmoothLobe(7.1, 0.72, 0.58, 0.70),
                sideOffset: new THREE.Vector3(0.66, -0.05, -0.58),
                radius: 1.52,
                height: 1.78
            }
        ];
    }

    createRockInstance(posX, posZ, scale) {
        this._initSmoothRockAssets();
        let x = 0, z = 0, s = 1.0;
        if (typeof posX === 'number' && typeof posZ === 'number') {
            x = posX;
            z = posZ;
            s = scale || 1.0;
        }

        const safeX = Number.isFinite(x) ? x : 0;
        const safeZ = Number.isFinite(z) ? z : 0;
        const variantIdx = Math.abs(Math.trunc(safeX * 13 + safeZ * 29)) % this._smoothRockVariants.length;
        const variant = this._smoothRockVariants[variantIdx] || this._smoothRockVariants[0];
        const mat = this._smoothRockMats[variantIdx % this._smoothRockMats.length] || this._smoothRockMats[0];

        const g = new THREE.Group();
        const allowShadows = !this.isMobileWebView;
        const mainMesh = new THREE.Mesh(variant.main, mat);
        mainMesh.castShadow = allowShadows;
        mainMesh.receiveShadow = allowShadows;
        g.add(mainMesh);

        const sideMesh = new THREE.Mesh(variant.side, mat);
        sideMesh.position.copy(variant.sideOffset);
        sideMesh.castShadow = allowShadows;
        sideMesh.receiveShadow = allowShadows;
        g.add(sideMesh);

        g.scale.setScalar(s);
        g.position.set(x, -0.06, z);
        g.rotation.y = Math.random() * Math.PI * 2;

        // Compute exact world-aligned radial collider metadata so player can NEVER clip inside rocks
        const outerRadius = variant.radius * s;
        const outerHeight = variant.height * s;
        g.userData.colliderRadius = outerRadius;
        g.userData.colliderHeight = outerHeight;
        g.userData.bboxSize = new THREE.Vector3(outerRadius * 2.0, outerHeight, outerRadius * 2.0);
        return g;
    }

    createGlooWallInstance(posX, posY, posZ, rotY) {
        const src = this.models['gloowall'];
        if (!src) return null;
        const raw = this._safeClone(src, true);
        const g = this._wrapAndGround(raw, 2.7, null, true);
        if (posX !== undefined) g.position.set(posX, posY || 0, posZ || 0);
        if (rotY !== undefined) g.rotation.y = rotY;
        return g;
    }

    createAirdropInstance(posX, posY, posZ) {
        const src = this.models['airdrop_crate'];
        if (!src) return null;
        const raw = this._safeClone(src, false);
        const g = this._wrapAndGround(raw, 1.5, null, true);
        if (posX !== undefined) g.position.set(posX, posY || 0, posZ || 0);
        return g;
    }

    applyWeaponSkinToMesh(gunGroup, skinId) {
        if (!gunGroup || !skinId || skinId === 'default' || skinId === 'none') return;
        const skinPresets = {
            'war_gun_dragon_ak':     { color: 0xDC2626, emissive: 0x7C2D12, emissiveIntensity: 0.42, metalness: 0.72, roughness: 0.28 },
            'war_gun_gold_awm':      { color: 0xF5C76A, emissive: 0x78350F, emissiveIntensity: 0.32, metalness: 0.88, roughness: 0.18 },
            'war_gun_cyber_shotgun': { color: 0x0EA5E9, emissive: 0x0369A1, emissiveIntensity: 0.48, metalness: 0.76, roughness: 0.22 },
            'war_gun_emerald_ops':   { color: 0x10B981, emissive: 0x064E3B, emissiveIntensity: 0.34, metalness: 0.62, roughness: 0.34 },
            'war_gun_obsidian':      { color: 0x334155, emissive: 0x1E293B, emissiveIntensity: 0.20, metalness: 0.85, roughness: 0.24 }
        };
        const preset = skinPresets[skinId];
        if (!preset) return;
        const targetColor = new THREE.Color(preset.color);
        const targetEmissive = new THREE.Color(preset.emissive);

        gunGroup.traverse((node) => {
            if (!node.isMesh || !node.material) return;
            const mats = Array.isArray(node.material) ? node.material : [node.material];
            mats.forEach((m) => {
                if (!m) return;
                if (m.color) m.color.lerp(targetColor, 0.70);
                if (m.emissive) {
                    m.emissive.copy(targetEmissive);
                    m.emissiveIntensity = preset.emissiveIntensity;
                }
                if (typeof m.metalness === 'number') m.metalness = preset.metalness;
                if (typeof m.roughness === 'number') m.roughness = preset.roughness;
                m.needsUpdate = true;
            });
        });
    }

    createWeaponInstance(weaponKey, skinId = null) {
        const keyMap = {
            'GUN_AK47':   'gun_ak47',
            'GUN_AWM':    'gun_awm',
            'GUN_SPAS12': 'gun_shotgun',
            'GUN_DEAGLE': 'gun_deagle',
            'AK47':       'gun_ak47',
            'AWM':        'gun_awm',
            'SPAS12':     'gun_shotgun',
            'DEAGLE':     'gun_deagle'
        };
        const key = keyMap[weaponKey] || 'gun_ak47';

        // Sleek lightweight procedural Desert Eagle pistol when 1.4MB GLB is skipped on mobile WebView
        if (key === 'gun_deagle' && !this.models['gun_deagle']) {
            const pistol = new THREE.Group();
            const slideMat = this._getOpMat(0xCBD5E1, 0.25, 0.82);
            const gripMat = this._getOpMat(0x1E293B, 0.72, 0.20);
            const barrel = new THREE.Mesh(new THREE.BoxGeometry(0.055, 0.075, 0.28), slideMat);
            barrel.position.set(0, 0.045, -0.02);
            pistol.add(barrel);
            const grip = new THREE.Mesh(new THREE.BoxGeometry(0.048, 0.13, 0.075), gripMat);
            grip.position.set(0, -0.045, 0.075);
            grip.rotation.x = 0.24;
            pistol.add(grip);
            if (skinId && skinId !== 'default' && skinId !== 'none') {
                this.applyWeaponSkinToMesh(pistol, skinId);
            }
            return pistol;
        }

        const src = this.models[key] || this.models['gun_ak47'];
        if (!src) return null;

        const hasCustomSkin = !!(skinId && skinId !== 'default' && skinId !== 'none');
        const raw = this._safeClone(src, hasCustomSkin);
        const targetLengths = {
            'gun_ak47':    0.88,
            'gun_awm':     1.14,
            'gun_shotgun': 0.94,
            'gun_deagle':  0.30
        };
        const targetLen = targetLengths[key] || 0.88;

        const group = new THREE.Group();
        raw.position.set(0, 0, 0);
        group.add(raw);
        group.updateMatrixWorld(true);

        const b = new THREE.Box3().setFromObject(raw);
        const sz = new THREE.Vector3();
        b.getSize(sz);
        const maxDim = Math.max(sz.x, sz.y, sz.z);
        if (maxDim > 0.0001) {
            const s = targetLen / maxDim;
            raw.scale.multiplyScalar(s);
        }

        group.updateMatrixWorld(true);
        const b2 = new THREE.Box3().setFromObject(raw);
        const sz2 = new THREE.Vector3();
        b2.getSize(sz2);
        if (sz2.x > sz2.z * 1.4) {
            raw.rotation.y += Math.PI / 2;
        }

        group.updateMatrixWorld(true);
        const b3 = new THREE.Box3().setFromObject(raw);
        const c3 = new THREE.Vector3();
        b3.getCenter(c3);
        raw.position.sub(c3);

        if (hasCustomSkin) {
            this.applyWeaponSkinToMesh(group, skinId);
        }

        return group;
    }

    createParachuteInstance() {
        // Anchored at character WAIST height (y = 0 in mount space = 0.95m world height)
        // Includes: Tactical Waist Harness Belt + Leg/Chest Straps + Carabiner Risers +
        // 8 Taut 3D Suspension Cords (dori) connecting canopy directly to body!
        const rig = new THREE.Group();
        rig.name = 'ParachuteHarnessRig';

        const harnessMat = this._getOpMat(0x111827, 0.72, 0.22);
        const accentMat  = this._getOpMat(0xFACC15, 0.30, 0.75); // Solar gold buckles & carabiners
        const ropeMat    = this._getOpMat(0xE2E8F0, 0.55, 0.15); // Crisp visible braided tactical cords (dori)
        const riserMat   = this._getOpMat(0xF97316, 0.45, 0.25); // High-visibility orange riser webbing

        // 1. Waist Harness Belt hugging character torso/waist (y = 0.0)
        const waistBelt = new THREE.Mesh(
            new THREE.CylinderGeometry(0.225, 0.220, 0.085, 16, 1, true),
            harnessMat
        );
        waistBelt.scale.set(1.12, 1.0, 0.78);
        waistBelt.position.set(0, 0.02, 0);
        rig.add(waistBelt);

        // Front & Back Gold Quick-Release Waist Buckles
        const frontBuckle = new THREE.Mesh(new THREE.BoxGeometry(0.11, 0.095, 0.045), accentMat);
        frontBuckle.position.set(0, 0.02, -0.185);
        rig.add(frontBuckle);

        const backPackRig = new THREE.Mesh(new THREE.BoxGeometry(0.26, 0.36, 0.11), harnessMat);
        backPackRig.position.set(0, 0.26, 0.19);
        rig.add(backPackRig);

        const packStripe = new THREE.Mesh(new THREE.BoxGeometry(0.27, 0.055, 0.115), accentMat);
        packStripe.position.set(0, 0.30, 0.19);
        rig.add(packStripe);

        // 2. Dual Shoulder / Chest Straps + Leg Harness Loops + Carabiner D-Rings
        const helperAddCord = (pA, pB, radius, mat) => {
            const diff = new THREE.Vector3().subVectors(pB, pA);
            const len = diff.length();
            if (len < 0.001) return;
            const cyl = new THREE.Mesh(new THREE.CylinderGeometry(radius, radius, len, 6), mat);
            cyl.position.copy(pA).addScaledVector(diff, 0.5);
            cyl.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), diff.normalize());
            rig.add(cyl);
        };

        const waistL = new THREE.Vector3(-0.22, 0.04, 0.02);
        const waistR = new THREE.Vector3( 0.22, 0.04, 0.02);
        const shldrL = new THREE.Vector3(-0.23, 0.54, 0.00);
        const shldrR = new THREE.Vector3( 0.23, 0.54, 0.00);
        const riserL = new THREE.Vector3(-0.34, 1.05, 0.00);
        const riserR = new THREE.Vector3( 0.34, 1.05, 0.00);

        // Front & Back Torso Straps (waist -> shoulder carabiners)
        helperAddCord(new THREE.Vector3(-0.18, 0.04, -0.14), shldrL, 0.022, harnessMat);
        helperAddCord(new THREE.Vector3( 0.18, 0.04, -0.14), shldrR, 0.022, harnessMat);
        helperAddCord(new THREE.Vector3(-0.18, 0.04,  0.15), shldrL, 0.022, harnessMat);
        helperAddCord(new THREE.Vector3( 0.18, 0.04,  0.15), shldrR, 0.022, harnessMat);
        // Chest cross-strap
        helperAddCord(new THREE.Vector3(-0.20, 0.34, -0.12), new THREE.Vector3(0.20, 0.34, -0.12), 0.020, accentMat);
        // Waist side tension cords directly up to risers (clearly visible from behind!)
        helperAddCord(waistL, riserL, 0.018, riserMat);
        helperAddCord(waistR, riserR, 0.018, riserMat);
        helperAddCord(shldrL, riserL, 0.022, riserMat);
        helperAddCord(shldrR, riserR, 0.022, riserMat);

        // Gold Carabiner Rings at Shoulder & Riser Split
        [shldrL, shldrR, riserL, riserR].forEach((pt) => {
            const ring = new THREE.Mesh(new THREE.TorusGeometry(0.038, 0.011, 6, 12), accentMat);
            ring.position.copy(pt);
            rig.add(ring);
        });

        // 3. Canopy Overhead (y = 2.65m above waist)
        const canopyY = 2.62;
        const src = this.models['parachute'];
        if (src) {
            const canopy = this._wrapAndGround(this._safeClone(src, false), 2.35, null, true);
            canopy.position.set(0, canopyY, 0);
            rig.add(canopy);
        } else {
            // Vibrant multi-color Battle Royale tactical canopy fallback
            const dome = new THREE.Mesh(
                new THREE.SphereGeometry(2.1, 16, 10, 0, Math.PI * 2, 0, Math.PI * 0.48),
                new THREE.MeshStandardMaterial({ color: 0xEF4444, roughness: 0.55, side: THREE.DoubleSide })
            );
            dome.scale.set(1.25, 0.72, 0.92);
            dome.position.set(0, canopyY + 0.15, 0);
            rig.add(dome);
        }

        // 4. 8 Taut Braided Suspension Cords (dori) fanning cleanly from Left/Right Risers to Canopy Rim!
        const leftAnchors = [
            new THREE.Vector3(-1.85, canopyY + 0.22, -0.58),
            new THREE.Vector3(-1.42, canopyY + 0.32,  0.62),
            new THREE.Vector3(-0.78, canopyY + 0.38, -0.74),
            new THREE.Vector3(-0.62, canopyY + 0.38,  0.74)
        ];
        const rightAnchors = [
            new THREE.Vector3( 1.85, canopyY + 0.22, -0.58),
            new THREE.Vector3( 1.42, canopyY + 0.32,  0.62),
            new THREE.Vector3( 0.78, canopyY + 0.38, -0.74),
            new THREE.Vector3( 0.62, canopyY + 0.38,  0.74)
        ];

        leftAnchors.forEach((anchor) => helperAddCord(riserL, anchor, 0.015, ropeMat));
        rightAnchors.forEach((anchor) => helperAddCord(riserR, anchor, 0.015, ropeMat));

        return rig;
    }
}

window.blenderAssetLoader = new BlenderAssetLoader();
