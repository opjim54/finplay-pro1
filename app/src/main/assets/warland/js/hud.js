// War Land 3D - Free Fire Style Custom HUD, Touch Virtual Joystick & Settings

class WarLandHud {
    constructor() {
        this.inputVector = new THREE.Vector2(); // x: -1..1, y: -1..1
        this.isFiring = false;
        this.isAiming = false;
        this.cameraTouchId = null;
        this.lastTouchX = 0;
        this.lastTouchY = 0;

        this.touchSensitivity = 0.0035;
        this.aliveCount = 20;
        this.killCount = 0;
        this.isCustomizingHud = false;
        this.keyboardSprintActive = false;

        this.initDomElements();
        this.bindTouchEvents();
        this.bindMouseControls();
        this.bindKeyboardFallback();
    }

    // Zero-lag tap binding for mobile + desktop: prevents touchstart+click double-fire AND stops cameraZone bleed
    _bindTapButton(id, handler) {
        const el = document.getElementById(id);
        if (!el) return null;
        let lastTouchTime = 0;

        el.addEventListener('touchstart', (e) => {
            e.preventDefault();
            e.stopPropagation();
            lastTouchTime = performance.now();
            handler(e, el);
        }, { passive: false });

        el.addEventListener('click', (e) => {
            if (performance.now() - lastTouchTime < 450) return;
            e.stopPropagation();
            handler(e, el);
        });
        return el;
    }

    initDomElements() {
        this.hpFill = document.getElementById('hpFill');
        this.hpText = document.getElementById('hpText');
        this.armorFill = document.getElementById('armorFill');
        this.armorText = document.getElementById('armorText');
        this.aliveText = document.getElementById('aliveText');
        this.killText = document.getElementById('killText');
        this.ammoInMagText = document.getElementById('ammoInMag');
        this.ammoReserveText = document.getElementById('ammoReserve');
        this.weaponNameText = document.getElementById('weaponName');
        this.scopeOverlay = document.getElementById('scopeOverlay');
        this.killFeedContainer = document.getElementById('killFeed');
        this.emoteWheel = document.getElementById('emoteWheel');
        this.settingsModal = document.getElementById('settingsModal');
        this.spectateBanner = document.getElementById('spectateBanner');
        this.matchOverModal = document.getElementById('matchOverModal');

        // Safe Zone HUD Elements
        this.safeZoneHud = document.getElementById('safeZoneHud');
        this.safeZonePhaseText = document.getElementById('safeZonePhaseText');
        this.safeZoneStatusText = document.getElementById('safeZoneStatusText');
        this.safeZoneTimerText = document.getElementById('safeZoneTimerText');
        this.safeZoneWarnPill = document.getElementById('safeZoneWarnPill');
        this.stormVignette = document.getElementById('stormVignette');
        this.zoneAlertToast = document.getElementById('zoneAlertToast');

        // Tactical Recon Drone HUD Elements
        this.btnDrone = document.getElementById('btnDrone');
        this.droneBadge = document.getElementById('droneBadge');
        this.droneScanBanner = document.getElementById('droneScanBanner');

        // Joystick elements
        this.joystickZone = document.getElementById('joystickZone');
        this.joystickThumb = document.getElementById('joystickThumb');
        this.joystickBase = document.getElementById('joystickBase');

        // Cached combat HUD DOM refs (prevents per-shot DOM lookups & innerHTML reparsing)
        this.fireBtn = document.getElementById('btnFire');
        this.combatCrosshair = document.getElementById('combatCrosshair');
        this.grenadeCountBadge = document.getElementById('grenadeCountBadge');
        this._lastFireBtnMelee = null;
        this._weaponSlotCache = {};

        // Tactical Backpack & Nearby Ground Loot DOM refs
        this.btnBag = document.getElementById('btnBag');
        this.bagCountBadge = document.getElementById('bagCountBadge');
        this.nearbyLootBar = document.getElementById('nearbyLootBar');
        this.backpackModal = document.getElementById('backpackModal');
        this.bagGroundPane = document.getElementById('bagGroundPane');
        this.bagPackPane = document.getElementById('bagPackPane');
        this.bagGroundList = document.getElementById('bagGroundList');
        this.bagPackList = document.getElementById('bagPackList');
        this.bagCapText = document.getElementById('bagCapText');
        this.bagCapFill = document.getElementById('bagCapFill');
        this.bagDragGhost = document.getElementById('bagDragGhost');
        this.isBackpackOpen = false;
        this._lastNearbyItems = [];
        this._lastNearbySig = '';
        this._bagDragState = null;

        this.bindBackpackControls();
    }

    bindTouchEvents() {
        let joystickTouchId = null;
        this.isJoystickDragging = false;

        const updateJoystickFromPointer = (clientX, clientY) => {
            const rect = this.joystickZone.getBoundingClientRect();
            const centerX = rect.left + rect.width * 0.5;
            const centerY = rect.top + rect.height * 0.5;

            const dx = clientX - centerX;
            const dy = clientY - centerY;
            const dist = Math.hypot(dx, dy);
            const maxRadius = 45;

            const clampedDist = Math.min(dist, maxRadius);
            const angle = Math.atan2(dy, dx);

            const clampedX = Math.cos(angle) * clampedDist;
            const clampedY = Math.sin(angle) * clampedDist;

            this.joystickThumb.style.transform = `translate(${clampedX}px, ${clampedY}px)`;
            this.inputVector.x = clampedX / maxRadius;
            this.inputVector.y = -clampedY / maxRadius; // Forward is negative Y in screen coordinates
        };

        const resetJoystick = () => {
            this.isJoystickDragging = false;
            joystickTouchId = null;
            this.inputVector.set(0, 0);
            this.joystickThumb.style.transform = 'translate(0px, 0px)';
        };

        // 1. Mobile Touch Joystick
        this.joystickZone.addEventListener('touchstart', (e) => {
            e.preventDefault();
            const touch = e.changedTouches[0];
            joystickTouchId = touch.identifier;
            this.isJoystickDragging = true;
            updateJoystickFromPointer(touch.clientX, touch.clientY);
        }, { passive: false });

        window.addEventListener('touchmove', (e) => {
            for (let i = 0; i < e.changedTouches.length; i++) {
                const touch = e.changedTouches[i];
                if (touch.identifier === joystickTouchId) {
                    updateJoystickFromPointer(touch.clientX, touch.clientY);
                } else if (touch.identifier === this.cameraTouchId && window.player) {
                    const dx = touch.clientX - this.lastTouchX;
                    const dy = touch.clientY - this.lastTouchY;
                    this.lastTouchX = touch.clientX;
                    this.lastTouchY = touch.clientY;

                    // Rotate Player Horizontally and Camera Vertically
                    window.player.rotationY -= dx * this.touchSensitivity;
                    window.player.pitch = Math.max(-0.45, Math.min(0.85, window.player.pitch + dy * this.touchSensitivity));
                }
            }
        }, { passive: false });

        const endJoystickTouch = (e) => {
            for (let i = 0; i < e.changedTouches.length; i++) {
                if (e.changedTouches[i].identifier === joystickTouchId) {
                    resetJoystick();
                }
                if (e.changedTouches[i].identifier === this.cameraTouchId) {
                    this.cameraTouchId = null;
                }
            }
        };
        window.addEventListener('touchend', endJoystickTouch);
        window.addEventListener('touchcancel', endJoystickTouch);

        // Desktop Mouse Drag Support for Virtual Joystick
        this.joystickZone.addEventListener('mousedown', (e) => {
            e.preventDefault();
            this.isJoystickDragging = true;
            updateJoystickFromPointer(e.clientX, e.clientY);
        });

        window.addEventListener('mousemove', (e) => {
            if (this.isJoystickDragging && joystickTouchId === null) {
                updateJoystickFromPointer(e.clientX, e.clientY);
            }
        });

        window.addEventListener('mouseup', () => {
            if (this.isJoystickDragging && joystickTouchId === null) {
                resetJoystick();
            }
        });

        // 2. Camera Touch Pan Zone (Right Side Screen Pan)
        const cameraTouchZone = document.getElementById('cameraZone');
        if (cameraTouchZone) {
            cameraTouchZone.addEventListener('touchstart', (e) => {
                const touch = e.changedTouches[0];
                this.cameraTouchId = touch.identifier;
                this.lastTouchX = touch.clientX;
                this.lastTouchY = touch.clientY;
            });
        }

        // 3. Fire Button (touchstart + stopPropagation so firing never rotates camera accidentally)
        const fireBtn = document.getElementById('btnFire');
        if (fireBtn) {
            fireBtn.addEventListener('touchstart', (e) => { e.preventDefault(); e.stopPropagation(); this.isFiring = true; }, { passive: false });
            fireBtn.addEventListener('touchend', (e) => { e.preventDefault(); e.stopPropagation(); this.isFiring = false; }, { passive: false });
            fireBtn.addEventListener('touchcancel', () => { this.isFiring = false; });
            fireBtn.addEventListener('mousedown', (e) => { e.stopPropagation(); this.isFiring = true; });
            window.addEventListener('mouseup', () => { this.isFiring = false; });
        }

        // 4. Action Mobility & Combat Buttons (instant touch response, zero double-fire, zero camera bleed)
        this._bindTapButton('btnJump', () => {
            if (window.player) window.player.jump();
        });

        this._bindTapButton('btnCrouch', () => {
            if (!window.player) return;
            window.player.posture = (window.player.posture === 'CROUCH') ? 'STAND' : 'CROUCH';
            if (window.player.posture === 'CROUCH' && window.player.autoRun) {
                window.player.setAutoRun(false);
            }
            document.getElementById('btnCrouch')?.classList.toggle('active', window.player.posture === 'CROUCH');
            document.getElementById('btnProne')?.classList.remove('active');
        });

        this._bindTapButton('btnProne', () => {
            if (!window.player) return;
            window.player.posture = (window.player.posture === 'PRONE') ? 'STAND' : 'PRONE';
            if (window.player.posture === 'PRONE' && window.player.autoRun) {
                window.player.setAutoRun(false);
            }
            document.getElementById('btnProne')?.classList.toggle('active', window.player.posture === 'PRONE');
            document.getElementById('btnCrouch')?.classList.remove('active');
        });

        // Dedicated Auto-Run / Sprint Toggle Button (runs automatically in screen/camera facing direction!)
        this._bindTapButton('btnSprint', () => {
            if (!window.player) return;
            window.player.setAutoRun(!window.player.autoRun);
        });

        // Dedicated Tactical Slide Button
        this._bindTapButton('btnSlide', () => {
            if (window.player) window.player.startSlide();
        });

        this._bindTapButton('btnScope', () => {
            this.toggleScope();
        });

        this._bindTapButton('btnReload', () => {
            if (window.inventory) window.inventory.startReload();
        });

        this._bindTapButton('btnGrenade', () => {
            if (window.gameEngine) window.gameEngine.throwGrenade();
        });

        this._bindTapButton('btnMedkit', () => {
            if (window.player) window.player.healMedkit();
        });

        // 5. Emote Wheel Triggers
        document.getElementById('btnEmoteWheel')?.addEventListener('click', () => {
            this.emoteWheel.classList.toggle('hidden');
        });

        document.querySelectorAll('.emote-option').forEach(btn => {
            btn.addEventListener('click', (e) => {
                const emote = btn.getAttribute('data-emote');
                if (window.player) window.player.triggerEmote(emote);
                this.emoteWheel.classList.add('hidden');
            });
        });

        // 6. Weapon Slots (0: Fists, 1: Primary 1, 2: Primary 2, 3: Pistol)
        for (let i = 0; i <= 3; i++) {
            document.getElementById(`slot${i}`)?.addEventListener('click', () => {
                if (window.inventory) window.inventory.switchSlot(i);
            });
        }

        // Parachute Deploy Button Handler
        const chuteBtn = document.getElementById('btnDeployChute');
        if (chuteBtn) {
            chuteBtn.addEventListener('click', () => {
                if (window.player) window.player.deployParachute();
                chuteBtn.style.display = 'none';
            });
        }

        // 7. Settings Modal
        document.getElementById('btnSettings')?.addEventListener('click', () => {
            this.settingsModal.classList.remove('hidden');
        });
        document.getElementById('btnCloseSettings')?.addEventListener('click', () => {
            this.settingsModal.classList.add('hidden');
        });

        // 8. Game Shop Modal & Purchases
        const shopModal = document.getElementById('shopModal');
        const coinsVal = document.getElementById('shopCoinsVal');
        const updateCoinsDisplay = () => {
            let coins = parseInt(localStorage.getItem('warland_coins') || '250', 10);
            if (coinsVal) coinsVal.textContent = coins;
        };

        document.getElementById('btnShop')?.addEventListener('click', () => {
            updateCoinsDisplay();
            const curChar = localStorage.getItem('warland_skin') || window.activeSkinId || 'freya';
            const curGun = localStorage.getItem('warland_weapon_skin') || (window.warLandBridge && window.warLandBridge.equippedGunSkin) || 'war_gun_dragon_ak';
            document.querySelectorAll('.shop-buy-btn[data-type="skin"]').forEach(b => {
                const match = b.getAttribute('data-id') === curChar;
                b.textContent = match ? 'EQUIPPED' : 'EQUIP';
                b.classList.toggle('equipped', match);
            });
            document.querySelectorAll('.shop-buy-btn[data-type="gun_skin"]').forEach(b => {
                const match = b.getAttribute('data-id') === curGun;
                b.textContent = match ? 'EQUIPPED' : 'EQUIP';
                b.classList.toggle('equipped', match);
            });
            this.renderGlooSkinsShop(updateCoinsDisplay);
            shopModal?.classList.remove('hidden');
        });
        document.getElementById('btnCloseShop')?.addEventListener('click', () => {
            shopModal?.classList.add('hidden');
        });

        // Shop Tabs
        document.querySelectorAll('.shop-tab').forEach(tab => {
            tab.addEventListener('click', () => {
                document.querySelectorAll('.shop-tab').forEach(t => t.classList.remove('active'));
                tab.classList.add('active');
                const target = tab.getAttribute('data-tab');
                document.querySelectorAll('.shop-content-pane').forEach(p => p.classList.add('hidden'));
                document.getElementById(target)?.classList.remove('hidden');
            });
        });

        // Shop Item Purchases (Punch Power, Gloo Walls, Ammo, Skins)
        document.querySelectorAll('.shop-buy-btn').forEach(btn => {
            btn.addEventListener('click', () => {
                const bType = btn.getAttribute('data-type');
                const bId = btn.getAttribute('data-id');
                const bCost = parseInt(btn.getAttribute('data-cost') || '0', 10);
                let coins = parseInt(localStorage.getItem('warland_coins') || '250', 10);

                if (bType === 'punch') {
                    if (coins >= bCost) {
                        coins -= bCost;
                        localStorage.setItem('warland_coins', coins);
                        localStorage.setItem('warland_punch_power', bId);
                        if (window.inventory && window.inventory.weapons[0]) {
                            window.inventory.weapons[0].damage = window.inventory.getPunchDamage();
                        }
                        btn.textContent = 'EQUIPPED';
                        btn.classList.add('equipped');
                        updateCoinsDisplay();
                        this.updateWeaponUi();
                        if (window.soundEngine) window.soundEngine.playLootPickup();
                    } else {
                        alert('Not enough coins! Eliminate enemies or win matches to earn coins.');
                    }
                } else if (bType === 'gloo') {
                    if (coins >= bCost) {
                        coins -= bCost;
                        localStorage.setItem('warland_coins', coins);
                        if (window.gameEngine) {
                            window.gameEngine.playerGlooWallCount = Math.min(6, window.gameEngine.playerGlooWallCount + 3);
                            this.updateGlooUi(window.gameEngine.playerGlooWallCount);
                        }
                        updateCoinsDisplay();
                        if (window.soundEngine) window.soundEngine.playLootPickup();
                    }
                } else if (bType === 'ammo') {
                    if (coins >= bCost) {
                        coins -= bCost;
                        localStorage.setItem('warland_coins', coins);
                        if (window.inventory) {
                            for (let s = 1; s <= 3; s++) {
                                if (window.inventory.weapons[s]) {
                                    window.inventory.weapons[s].reserveAmmo += 60;
                                }
                            }
                            this.updateWeaponUi();
                        }
                        updateCoinsDisplay();
                        if (window.soundEngine) window.soundEngine.playLootPickup();
                    }
                } else if (bType === 'skin') {
                    window.activeSkinId = bId;
                    localStorage.setItem('warland_skin', bId);
                    document.querySelectorAll('.shop-buy-btn[data-type="skin"]').forEach(b => {
                        b.textContent = 'EQUIP';
                        b.classList.remove('equipped');
                    });
                    btn.textContent = 'EQUIPPED';
                    btn.classList.add('equipped');
                    if (window.player && typeof window.player.applySkin === 'function') {
                        window.player.applySkin(bId);
                    }
                    if (window.soundEngine) window.soundEngine.playLootPickup();
                } else if (bType === 'gun_skin') {
                    localStorage.setItem('warland_weapon_skin', bId);
                    document.querySelectorAll('.shop-buy-btn[data-type="gun_skin"]').forEach(b => {
                        b.textContent = 'EQUIP';
                        b.classList.remove('equipped');
                    });
                    btn.textContent = 'EQUIPPED';
                    btn.classList.add('equipped');
                    if (window.player && typeof window.player.applyWeaponSkin === 'function') {
                        window.player.applyWeaponSkin(bId);
                    }
                    if (window.soundEngine) window.soundEngine.playLootPickup();
                }
            });
        });

        document.getElementById('sensSlider')?.addEventListener('input', (e) => {
            this.touchSensitivity = 0.0015 + (e.target.value / 100) * 0.006;
        });

        document.getElementById('volSlider')?.addEventListener('input', (e) => {
            if (window.soundEngine) window.soundEngine.masterVolume = e.target.value / 100;
        });

        // 7b. Master HUD Opacity Slider inside #settingsModal
        const masterOpacitySlider = document.getElementById('hudMasterOpacitySlider');
        const masterOpacityVal = document.getElementById('hudMasterOpacityVal');
        const syncMasterOpacityUi = (pct) => {
            const clampedPct = Math.max(15, Math.min(100, Math.round(pct)));
            if (masterOpacitySlider) masterOpacitySlider.value = String(clampedPct);
            if (masterOpacityVal) masterOpacityVal.textContent = `${clampedPct}%`;
        };
        if (window.hudCustomizer && typeof window.hudCustomizer.getMasterOpacity === 'function') {
            syncMasterOpacityUi(window.hudCustomizer.getMasterOpacity() * 100);
        }
        masterOpacitySlider?.addEventListener('input', (e) => {
            const pct = Number(e.target.value);
            syncMasterOpacityUi(pct);
            if (window.hudCustomizer && typeof window.hudCustomizer.setMasterOpacity === 'function') {
                window.hudCustomizer.setMasterOpacity(pct / 100);
            }
        });

        // 7c. Minimap Visibility Toggle Button on top of #minimapWrapper
        const minimapWrapper = document.getElementById('minimapWrapper');
        const btnToggleMinimap = document.getElementById('btnToggleMinimap');
        const applyMinimapCollapsed = (collapsed) => {
            if (!minimapWrapper || !btnToggleMinimap) return;
            minimapWrapper.classList.toggle('minimap-collapsed', !!collapsed);
            btnToggleMinimap.textContent = collapsed ? '🗺️ Map' : '🗺️ Hide';
            btnToggleMinimap.setAttribute('aria-pressed', collapsed ? 'false' : 'true');
            try {
                localStorage.setItem('warland_minimap_collapsed', collapsed ? '1' : '0');
            } catch (err) {}
        };
        try {
            const savedCollapsed = localStorage.getItem('warland_minimap_collapsed') === '1';
            applyMinimapCollapsed(savedCollapsed);
        } catch (err) {}
        this._bindTapButton('btnToggleMinimap', () => {
            const isCurrentlyCollapsed = minimapWrapper?.classList.contains('minimap-collapsed');
            applyMinimapCollapsed(!isCurrentlyCollapsed);
        });

        // 8. Custom HUD Layout Editor (Drag-Anywhere)
        document.getElementById('btnCustomizeHud')?.addEventListener('click', () => {
            this.settingsModal?.classList.add('hidden');
            if (window.hudCustomizer && typeof window.hudCustomizer.enterLayoutEditor === 'function') {
                window.hudCustomizer.enterLayoutEditor();
            } else if (window.hudCustomizer) {
                window.hudCustomizer.openModal();
            } else {
                this.toggleCustomizeHud();
            }
        });

        // 9. Free Fire Gloo Wall Deploy Button
        this._bindTapButton('btnGlooWall', () => {
            if (window.gameEngine) window.gameEngine.deployGlooWall();
        });

        // 10. Tactical Recon Drone Deploy Button (10s Minimap Enemy Scan)
        this._bindTapButton('btnDrone', () => {
            if (window.gameEngine) window.gameEngine.deployTacticalDrone();
        });
    }

    bindMouseControls() {
        const canvas = document.getElementById('gameCanvas');
        if (!canvas) return;

        let isMouseDragging = false;
        let lastMouseX = 0;
        let lastMouseY = 0;
        let mouseStartX = 0;
        let mouseStartY = 0;

        // Pointer Lock & Drag Look initiation
        window.addEventListener('mousedown', (e) => {
            // Ignore if clicking UI buttons, modals, joystick, or top bar
            if (e.target.closest('button, .hud-action-btn, #joystickZone, .game-modal, #topBar, .inventory-slot, .emote-option')) return;

            isMouseDragging = true;
            lastMouseX = e.clientX;
            lastMouseY = e.clientY;
            mouseStartX = e.clientX;
            mouseStartY = e.clientY;

            if (e.button === 0) {
                // If pointer lock is already active, left click fires
                if (document.pointerLockElement) {
                    this.isFiring = true;
                }
            } else if (e.button === 2) {
                e.preventDefault();
                this.toggleScope();
            }
        });

        // Mouse movement (works BOTH in Pointer Lock AND normal mouse drag!)
        window.addEventListener('mousemove', (e) => {
            if (!window.player) return;

            if (document.pointerLockElement) {
                // 1. Pointer Lock Mouse Look (Desktop full-screen 360 view)
                const sens = 0.0024 * (this.touchSensitivity / 0.0035);
                window.player.rotationY -= e.movementX * sens;
                window.player.pitch = Math.max(-0.65, Math.min(0.85, window.player.pitch + e.movementY * sens));
            } else if (isMouseDragging) {
                // 2. Direct Mouse Drag Look (works smoothly without needing Pointer Lock!)
                const dx = e.clientX - lastMouseX;
                const dy = e.clientY - lastMouseY;
                lastMouseX = e.clientX;
                lastMouseY = e.clientY;

                const sens = 0.0042 * (this.touchSensitivity / 0.0035);
                window.player.rotationY -= dx * sens;
                window.player.pitch = Math.max(-0.65, Math.min(0.85, window.player.pitch + dy * sens));
            }
        });

        window.addEventListener('mouseup', (e) => {
            if (e.button === 0) {
                this.isFiring = false;
            }

            if (isMouseDragging) {
                const distMoved = Math.hypot(e.clientX - mouseStartX, e.clientY - mouseStartY);
                isMouseDragging = false;

                // If user did a quick click without dragging across the screen
                if (distMoved < 6 && e.button === 0) {
                    if (!document.pointerLockElement && canvas && typeof canvas.requestPointerLock === 'function') {
                        try {
                            const lockPromise = canvas.requestPointerLock();
                            if (lockPromise && typeof lockPromise.catch === 'function') {
                                lockPromise.catch(() => {});
                            }
                        } catch (_) {}
                    }
                    if (window.gameEngine) {
                        window.gameEngine.fireActiveWeapon();
                    }
                }
            }
        });

        window.addEventListener('contextmenu', (e) => {
            e.preventDefault();
        });
    }

    updateGlooUi(count) {
        const badge = document.getElementById('glooCountBadge');
        if (badge) badge.innerText = count;
    }

    updateDroneUi(active, timer, cooldown, detectedCount) {
        if (this.btnDrone) {
            this.btnDrone.classList.toggle('drone-scanning', !!active);
            this.btnDrone.classList.toggle('cooldown', !active && cooldown > 0);
        }
        if (this.droneBadge) {
            if (active) {
                this.droneBadge.textContent = `${Math.ceil(timer)}s`;
            } else if (cooldown > 0) {
                this.droneBadge.textContent = `${Math.ceil(cooldown)}s`;
            } else {
                this.droneBadge.textContent = 'RDY';
            }
        }
        if (this.droneScanBanner) {
            if (active) {
                this.droneScanBanner.classList.remove('hidden');
                this.droneScanBanner.textContent = `🛸 RECON DRONE • ${timer.toFixed(1)}s • ${detectedCount} HOSTILES ON RADAR`;
            } else {
                this.droneScanBanner.classList.add('hidden');
            }
        }
    }

    renderGlooSkinsShop(updateCoinsDisplay) {
        const container = document.getElementById('tabGlooSkins');
        const skinsList = window.GLOO_WALL_SKINS || (typeof GLOO_WALL_SKINS !== 'undefined' ? GLOO_WALL_SKINS : null);
        const mgr = window.GlooWallSkinManager || (typeof GlooWallSkinManager !== 'undefined' ? GlooWallSkinManager : null);
        if (!container || !skinsList || !mgr) return;

        const equippedId = mgr.getEquippedId();
        container.innerHTML = '';

        skinsList.forEach((skin) => {
            const owned = mgr.isOwned(skin.id) || skin.price <= 0;
            const equipped = (skin.id === equippedId);

            const card = document.createElement('div');
            card.className = 'shop-item-card';

            const swatch = document.createElement('div');
            swatch.className = 'gloo-skin-swatch';
            swatch.style.background = skin.swatchGradient || skin.baseHex;
            swatch.style.borderColor = skin.trimHex || '#FFF';
            swatch.textContent = '🛡️';

            const details = document.createElement('div');
            details.className = 'item-details';
            const nameEl = document.createElement('div');
            nameEl.className = 'item-name';
            nameEl.textContent = `${skin.name} • ${skin.badge}`;
            const descEl = document.createElement('div');
            descEl.className = 'item-desc';
            descEl.textContent = skin.subtitle;
            details.appendChild(nameEl);
            details.appendChild(descEl);

            const btn = document.createElement('button');
            btn.className = `shop-buy-btn${equipped ? ' equipped' : ''}`;
            btn.textContent = equipped ? 'EQUIPPED' : (owned ? 'EQUIP' : `${skin.price} 💰`);
            btn.addEventListener('click', () => {
                if (equipped) return;
                if (owned) {
                    mgr.unlock(skin.id);
                    mgr.equip(skin.id);
                    if (window.soundEngine) window.soundEngine.playLootPickup();
                    this.renderGlooSkinsShop(updateCoinsDisplay);
                } else {
                    let coins = parseInt(localStorage.getItem('warland_coins') || '250', 10);
                    if (coins >= skin.price) {
                        coins -= skin.price;
                        localStorage.setItem('warland_coins', String(coins));
                        mgr.unlock(skin.id);
                        mgr.equip(skin.id);
                        if (typeof updateCoinsDisplay === 'function') updateCoinsDisplay();
                        if (window.soundEngine) window.soundEngine.playLootPickup();
                        this.renderGlooSkinsShop(updateCoinsDisplay);
                    } else {
                        alert(`Need ${skin.price} coins! Eliminate enemies or win matches to earn more coins.`);
                    }
                }
            });

            card.appendChild(swatch);
            card.appendChild(details);
            card.appendChild(btn);
            container.appendChild(card);
        });
    }

    bindKeyboardFallback() {
        const keys = {};
        window.addEventListener('keydown', (e) => {
            keys[e.key.toLowerCase()] = true;
            if (e.key === ' ' && window.player) window.player.jump();
            if (e.key.toLowerCase() === 'c' && window.player) {
                window.player.posture = (window.player.posture === 'CROUCH') ? 'STAND' : 'CROUCH';
            }
            if (e.key.toLowerCase() === 'z' && window.player) {
                window.player.posture = (window.player.posture === 'PRONE') ? 'STAND' : 'PRONE';
            }
            // Slide on Left Ctrl or X key
            if ((e.key === 'Control' || e.key.toLowerCase() === 'x') && window.player) {
                window.player.startSlide();
            }
            if (e.key.toLowerCase() === 'r' && window.inventory) window.inventory.startReload();
            if (e.key.toLowerCase() === 'g' && window.gameEngine) window.gameEngine.deployGlooWall();
            if (e.key.toLowerCase() === 'q' && window.gameEngine) window.gameEngine.deployTacticalDrone();
            if (e.key.toLowerCase() === 't' && window.gameEngine) window.gameEngine.throwGrenade();
            if (e.key.toLowerCase() === 'f' && window.gameEngine) window.gameEngine.scavengeNearbyLoot();
            if (e.key.toLowerCase() === 'h' && window.player) window.player.healMedkit();
            if (e.key.toLowerCase() === 'b' || e.key === 'Tab') {
                e.preventDefault();
                this.toggleBackpackModal();
                return;
            }
            if (e.key === 'Escape' && this.isBackpackOpen) {
                this.closeBackpackModal();
                return;
            }
            if (['0', '1', '2', '3'].includes(e.key) && window.inventory) {
                window.inventory.switchSlot(parseInt(e.key));
            }
            this.updateKeyboardInput(keys);
        });

        window.addEventListener('keyup', (e) => {
            keys[e.key.toLowerCase()] = false;
            this.updateKeyboardInput(keys);
        });
    }

    updateKeyboardInput(keys) {
        let x = 0;
        let y = 0;
        if (keys['w']) y += 1;
        if (keys['s']) y -= 1;
        if (keys['a']) x -= 1;
        if (keys['d']) x += 1;

        // Arrow keys rotate camera smoothly 360 degrees!
        if (window.player) {
            if (keys['arrowleft']) window.player.rotationY += 0.04;
            if (keys['arrowright']) window.player.rotationY -= 0.04;
            if (keys['arrowup']) window.player.pitch = Math.max(-0.65, window.player.pitch - 0.03);
            if (keys['arrowdown']) window.player.pitch = Math.min(0.85, window.player.pitch + 0.03);
        }

        if (keys['shift']) {
            this.keyboardSprintActive = true;
            if (window.player) {
                window.player.isSprinting = true;
                document.getElementById('btnSprint')?.classList.add('active');
            }
        } else if (this.keyboardSprintActive) {
            this.keyboardSprintActive = false;
            if (window.player && !window.player.autoRun) {
                window.player.isSprinting = false;
                document.getElementById('btnSprint')?.classList.remove('active');
            }
        }

        if (x !== 0 || y !== 0) {
            this.inputVector.set(x, y).normalize();
            if (this.joystickThumb && !this.isJoystickDragging) {
                this.joystickThumb.style.transform = `translate(${x * 32}px, ${-y * 32}px)`;
            }
        } else {
            this.inputVector.set(0, 0);
            if (this.joystickThumb && !this.isJoystickDragging) {
                this.joystickThumb.style.transform = 'translate(0px, 0px)';
            }
        }
    }

    toggleScope() {
        this.isAiming = !this.isAiming;
        const weapon = window.inventory ? window.inventory.getActiveWeapon() : null;

        if (this.isAiming && weapon && weapon.hasScope) {
            this.scopeOverlay.classList.remove('hidden');
        } else {
            this.scopeOverlay.classList.add('hidden');
        }

        document.getElementById('btnScope')?.classList.toggle('active', this.isAiming);
    }

    toggleCustomizeHud() {
        this.isCustomizingHud = !this.isCustomizingHud;
        const hudElements = document.querySelectorAll('.hud-draggable');

        hudElements.forEach(el => {
            if (this.isCustomizingHud) {
                el.classList.add('customizing-border');
                this.makeDraggable(el);
            } else {
                el.classList.remove('customizing-border');
            }
        });
    }

    makeDraggable(el) {
        let isDragging = false;
        let startX, startY, initX, initY;

        const onStart = (e) => {
            isDragging = true;
            const touch = e.touches ? e.touches[0] : e;
            startX = touch.clientX;
            startY = touch.clientY;
            initX = el.offsetLeft;
            initY = el.offsetTop;
        };

        const onMove = (e) => {
            if (!isDragging) return;
            const touch = e.touches ? e.touches[0] : e;
            const dx = touch.clientX - startX;
            const dy = touch.clientY - startY;
            el.style.left = `${initX + dx}px`;
            el.style.top = `${initY + dy}px`;
            el.style.bottom = 'auto';
            el.style.right = 'auto';
        };

        const onEnd = () => { isDragging = false; };

        el.addEventListener('mousedown', onStart);
        el.addEventListener('touchstart', onStart, { passive: true });
        window.addEventListener('mousemove', onMove);
        window.addEventListener('touchmove', onMove, { passive: true });
        window.addEventListener('mouseup', onEnd);
        window.addEventListener('touchend', onEnd);
    }

    updateHealthUi() {
        if (!window.player) return;
        const hpPercent = (window.player.hp / window.player.maxHp) * 100;
        this.hpFill.style.width = `${Math.max(0, hpPercent)}%`;
        this.hpText.textContent = `${Math.ceil(window.player.hp)} / ${window.player.maxHp}`;

        const armorPercent = (window.player.armor / window.player.maxArmor) * 100;
        this.armorFill.style.width = `${Math.max(0, armorPercent)}%`;
        this.armorText.textContent = `${Math.ceil(window.player.armor)} / ${window.player.maxArmor}`;
    }

    _getWeaponIconSvg(weaponId, cssClass = 'weapon-svg-icon') {
        const key = (weaponId || 'AK47').toUpperCase();
        switch (key) {
            case 'FISTS':
                return `<svg class="${cssClass}" viewBox="0 0 36 22" aria-hidden="true"><path d="M12 6.5a2 2 0 0 1 4 0v2.5h.8V5.5a2 2 0 0 1 4 0V9h.8V6.2a2 2 0 0 1 4 0v3.3h.6V8a1.8 1.8 0 0 1 3.6 0v6.2c0 3.2-2.4 5.8-5.8 5.8h-7.8c-3.1 0-5.4-2.1-5.9-5.1L9.4 10a1.9 1.9 0 0 1 2.6-2.1V6.5z"/></svg>`;
            case 'AWM':
                return `<svg class="${cssClass}" viewBox="0 0 60 22" aria-hidden="true"><path d="M19 4.5h13v2.4H29l-1 1.6h27.5v2.1H34l-1.5 2H26l-.8 3.8h-2.9l.8-3.8h-5.6l-3.4 4.2-3.4-1.2 1.6-3.8-8.3 2.4-2-2.6 10.2-3.1h9.6l1.1-1.6H19z"/></svg>`;
            case 'SPAS12':
                return `<svg class="${cssClass}" viewBox="0 0 56 22" aria-hidden="true"><path d="M4 10.2l9.5-2.6h38.5v2.3H34.5v1.5h14.2v1.8H31.5l-1.5 1.3h-7.8l-1.9 4.3h-3.4l1.5-4.3h-4.6l-7.2 2.9-2.6-1.8z"/></svg>`;
            case 'DEAGLE':
                return `<svg class="${cssClass}" viewBox="0 0 36 22" aria-hidden="true"><path d="M6 6h21.5l1.5 1.4v3.4l-2 1.2h-8.5l-.6 2.2h-2.6l.6-2.2H13l-2.6 6.8H6.5l2.2-6.8H6z"/></svg>`;
            case 'GRENADE':
                return `<svg class="${cssClass}" viewBox="0 0 24 22" aria-hidden="true"><path d="M10 3h5v2h1.8l1.6 1.8-1.3 1.2-1.1-1.2H15v1.3c2.4.7 4 3 4 5.7 0 3.4-2.7 6.2-6 6.2s-6-2.8-6-6.2c0-2.7 1.6-5 4-5.7V6H9V4.5h1V3zm2 7.5a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 0 0 0-6.4z"/></svg>`;
            case 'STORM':
                return `<svg class="${cssClass}" viewBox="0 0 24 22" aria-hidden="true"><path d="M13.5 1.5L5 12h5.5L9.5 20.5 19 9.5h-5.6L13.5 1.5z"/></svg>`;
            case 'SYSTEM':
                return `<svg class="${cssClass}" viewBox="0 0 24 22" aria-hidden="true"><path d="M12 2l8.5 3.6v5.7c0 4.6-3.5 8.5-8.5 9.7-5-1.2-8.5-5.1-8.5-9.7V5.6L12 2zm0 4.2l-4.5 2v3.1c0 2.7 1.9 5.1 4.5 6 2.6-.9 4.5-3.3 4.5-6V8.2l-4.5-2z"/></svg>`;
            case 'AK47':
            default:
                return `<svg class="${cssClass}" viewBox="0 0 56 22" aria-hidden="true"><path d="M3 10.5l9-2.2h12l2-1.8h12l1.5 1.3h12.5v2.4H39.5l-2 1.8H32l2.2 6.5-3.4.9-2.6-6.2h-4.6l-1.4 4.3h-3.1l1.2-4.3h-6.8l-7.5 3.1-3-1.4z"/></svg>`;
        }
    }

    updateSafeZoneUi(sz) {
        if (!sz || !this.safeZoneHud) return;
        this.safeZoneHud.classList.toggle('hidden', !sz.active);
        if (!sz.active) return;

        const isShrinking = sz.state === 'SHRINKING';
        const isFinal = sz.state === 'FINAL';
        this.safeZoneHud.classList.toggle('zone-shrinking', isShrinking);
        this.safeZoneHud.classList.toggle('zone-outside', !!sz.playerOutside);

        if (this.safeZonePhaseText) {
            this.safeZonePhaseText.textContent = isFinal ? 'FINAL' : `Z${sz.phase}/${sz.totalPhases}`;
        }
        if (this.safeZoneStatusText) {
            this.safeZoneStatusText.textContent = isFinal
                ? 'FINAL LOCKED'
                : (isShrinking ? 'SHRINKING' : 'SAFE ZONE');
        }
        if (this.safeZoneTimerText) {
            if (isFinal) {
                this.safeZoneTimerText.textContent = `${Math.round(sz.currentRadius)}m`;
            } else {
                const secs = Math.max(0, Math.ceil(sz.timeRemaining));
                const mins = Math.floor(secs / 60);
                const rem = secs % 60;
                this.safeZoneTimerText.textContent = `${mins}:${rem < 10 ? '0' : ''}${rem}`;
            }
        }
        if (this.safeZoneWarnPill) {
            if (sz.playerOutside) {
                const distM = Math.max(1, Math.round(sz.distToSafeEdge || 0));
                this.safeZoneWarnPill.textContent = `⚡ OUTSIDE SAFE ZONE • RUN ${distM}m (-${sz.damagePerSec.toFixed(0)} HP/s)`;
                this.safeZoneWarnPill.classList.remove('hidden');
            } else {
                this.safeZoneWarnPill.classList.add('hidden');
            }
        }
        if (this.stormVignette) {
            this.stormVignette.classList.toggle('active', !!sz.playerOutside);
        }
    }

    showZoneAlertToast(message) {
        if (!this.zoneAlertToast) return;
        this.zoneAlertToast.textContent = message;
        this.zoneAlertToast.classList.remove('hidden', 'visible');
        void this.zoneAlertToast.offsetWidth;
        this.zoneAlertToast.classList.add('visible');
        if (this._zoneToastTimer) clearTimeout(this._zoneToastTimer);
        this._zoneToastTimer = setTimeout(() => {
            if (this.zoneAlertToast) {
                this.zoneAlertToast.classList.remove('visible');
                this.zoneAlertToast.classList.add('hidden');
            }
        }, 3200);
    }

    _createWeaponIconElement(weaponId, cssClass = 'weapon-svg-icon') {
        if (window.blenderAssetLoader && typeof window.blenderAssetLoader.getWeaponIconNode === 'function') {
            const preloaded = window.blenderAssetLoader.getWeaponIconNode(weaponId, cssClass);
            if (preloaded) return preloaded;
        }
        const tpl = document.createElement('template');
        tpl.innerHTML = this._getWeaponIconSvg(weaponId, cssClass);
        return tpl.content.firstElementChild;
    }

    updateWeaponUi() {
        if (!window.inventory) return;
        const weapon = window.inventory.getActiveWeapon();
        const activeSlot = window.inventory.activeSlot;

        const fireBtn = this.fireBtn || document.getElementById('btnFire');
        if (weapon.isMelee) {
            const meleeName = `🥊 ${weapon.name}`;
            if (this.weaponNameText && this.weaponNameText.textContent !== meleeName) {
                this.weaponNameText.textContent = meleeName;
            }
            const pwrText = `PWR ${weapon.damage}`;
            if (this.ammoInMagText && this.ammoInMagText.textContent !== pwrText) {
                this.ammoInMagText.textContent = pwrText;
            }
            if (this.ammoReserveText && this.ammoReserveText.textContent !== '∞') {
                this.ammoReserveText.textContent = '∞';
            }
            if (fireBtn && this._lastFireBtnMelee !== true) {
                this._lastFireBtnMelee = true;
                fireBtn.textContent = '🥊';
                fireBtn.style.background = 'radial-gradient(circle, rgba(245,158,11,0.9) 0%, rgba(180,83,9,0.9) 100%)';
                fireBtn.style.borderColor = '#F59E0B';
            }
        } else {
            if (this.weaponNameText && this.weaponNameText.textContent !== weapon.name) {
                this.weaponNameText.textContent = weapon.name;
            }
            const magStr = String(weapon.ammoInMag);
            const resStr = String(weapon.reserveAmmo);
            if (this.ammoInMagText && this.ammoInMagText.textContent !== magStr) {
                this.ammoInMagText.textContent = magStr;
            }
            if (this.ammoReserveText && this.ammoReserveText.textContent !== resStr) {
                this.ammoReserveText.textContent = resStr;
            }
            if (fireBtn && this._lastFireBtnMelee !== false) {
                this._lastFireBtnMelee = false;
                fireBtn.textContent = '🎯';
                fireBtn.style.background = 'radial-gradient(circle, rgba(220,38,38,0.85) 0%, rgba(15,23,42,0.95) 100%)';
                fireBtn.style.borderColor = '#EF4444';
            }
        }

        // Slots: 0 (Fists), 1 (Primary 1), 2 (Primary 2), 3 (Pistol)
        // Uses batch-preloaded SVG DOM clones + diff caching so weapon strip updates cause ZERO innerHTML jank!
        const slotDefs = [
            { id: 'slot0', num: '0', fallbackIcon: 'FISTS',  fallbackTitle: 'Bare Fists',      data: window.inventory.weapons[0] },
            { id: 'slot1', num: '1', fallbackIcon: 'AK47',   fallbackTitle: 'Primary Slot 1',  data: window.inventory.weapons[1] },
            { id: 'slot2', num: '2', fallbackIcon: 'AWM',    fallbackTitle: 'Primary Slot 2',  data: window.inventory.weapons[2] },
            { id: 'slot3', num: '3', fallbackIcon: 'DEAGLE', fallbackTitle: 'Sidearm Slot',    data: window.inventory.weapons[3] }
        ];

        for (let idx = 0; idx < slotDefs.length; idx++) {
            const slot = slotDefs[idx];
            let entry = this._weaponSlotCache[slot.id];
            if (!entry) {
                const el = document.getElementById(slot.id);
                if (!el) continue;
                el.textContent = '';
                const numSpan = document.createElement('span');
                numSpan.className = 'weapon-slot-num';
                numSpan.textContent = slot.num;
                const iconWrap = document.createElement('span');
                iconWrap.className = 'weapon-icon-wrap';
                el.appendChild(numSpan);
                el.appendChild(iconWrap);
                entry = { el, iconWrap, lastIconId: null, lastTitle: null };
                this._weaponSlotCache[slot.id] = entry;
            }

            const iconId = (slot.data ? slot.data.id : slot.fallbackIcon).toUpperCase();
            const titleText = slot.data ? slot.data.name : slot.fallbackTitle;

            if (entry.lastTitle !== titleText) {
                entry.lastTitle = titleText;
                entry.el.title = titleText;
                entry.el.setAttribute('aria-label', titleText);
            }
            if (entry.lastIconId !== iconId) {
                entry.lastIconId = iconId;
                const iconNode = this._createWeaponIconElement(iconId, 'weapon-svg-icon');
                if (iconNode) {
                    entry.iconWrap.replaceChildren(iconNode);
                }
            }
            entry.el.classList.toggle('active-slot', activeSlot === idx);
            entry.el.classList.toggle('empty-slot', !slot.data);
        }

        // Update Dynamic Crosshair mode
        const crosshair = this.combatCrosshair || document.getElementById('combatCrosshair');
        if (crosshair) {
            crosshair.classList.toggle('melee-mode', !!weapon.isMelee);
        }
        this.updateGrenadeUi();
    }

    updateGrenadeUi(count) {
        const badge = document.getElementById('grenadeCountBadge');
        if (badge) {
            const val = (count !== undefined) ? count : (window.inventory ? window.inventory.grenadeCount : 0);
            badge.textContent = val;
            badge.style.display = (val > 0) ? 'flex' : 'none';
        }
    }

    setCrosshairState(moving, firing, crouch, targetLocked) {
        const ch = document.getElementById('combatCrosshair');
        if (!ch) return;
        ch.classList.toggle('spread-moving', !!moving && !firing);
        ch.classList.toggle('spread-firing', !!firing);
        ch.classList.toggle('crouch-tight', !!crouch && !moving && !firing);
        ch.classList.toggle('target-locked', !!targetLocked);
    }

    hideParachutePrompt() {
        const hud = document.getElementById('chuteDeployHud');
        if (hud) hud.classList.add('hidden');
        const btn = document.getElementById('btnDeployChute');
        if (btn) {
            btn.style.display = 'none';
            btn.classList.add('hidden');
        }
    }

    updateAliveCount() {
        if (window.gameEngine && window.gameEngine.botManager) {
            this.aliveCount = window.gameEngine.botManager.getAliveCount() + (window.player && window.player.isAlive ? 1 : 0);
            this.aliveText.textContent = this.aliveCount;
        }
    }

    addKillFeedEntry(killer, victim, weaponId = null) {
        if (!this.killFeedContainer) return;

        const isSystem = (killer === 'System');
        const isPlayerKiller = (
            killer === 'You' ||
            killer === 'Player' ||
            killer === 'Warrior_Pro' ||
            killer === (window.playerIgn || 'Player')
        );
        const resolvedWeapon = weaponId
            || (isSystem ? 'SYSTEM' : (isPlayerKiller && window.inventory ? window.inventory.getActiveWeapon().id : 'AK47'));

        const frag = document.createDocumentFragment();
        const item = document.createElement('div');
        item.className = `kill-feed-item${isPlayerKiller ? ' player-kill' : ''}`;

        const killerSpan = document.createElement('span');
        killerSpan.className = 'killer';
        killerSpan.textContent = killer;

        const weaponBadge = document.createElement('span');
        weaponBadge.className = 'kill-weapon-badge';
        const iconNode = this._createWeaponIconElement(resolvedWeapon, 'kill-weapon-icon');
        if (iconNode) weaponBadge.appendChild(iconNode);

        const victimSpan = document.createElement('span');
        victimSpan.className = 'victim';
        victimSpan.textContent = victim;

        item.appendChild(killerSpan);
        item.appendChild(weaponBadge);
        item.appendChild(victimSpan);
        item.dataset.dingPlayed = '1';
        frag.appendChild(item);
        this.killFeedContainer.prepend(frag);

        // Play satisfying 'ding' sound whenever an item appears in the kill feed
        if (window.soundEngine && typeof window.soundEngine.playKillFeedDing === 'function') {
            window.soundEngine.playKillFeedDing(isPlayerKiller);
        }

        // Keep at most 4 active kill feed entries; smoothly fade out any older overflow item
        const items = this.killFeedContainer.querySelectorAll('.kill-feed-item:not(.fading-fast)');
        if (items.length > 4) {
            const oldest = items[items.length - 1];
            oldest.classList.add('fading-fast');
            setTimeout(() => oldest.remove(), 460);
        }

        // Smoothly fades out over 5 seconds via CSS @keyframes killFeedFadeLifecycle, then removes cleanly
        setTimeout(() => {
            if (item.parentNode) item.remove();
        }, 5050);

        if (isPlayerKiller) {
            this.killCount++;
            if (this.killText) this.killText.textContent = this.killCount;
            if (window.soundEngine) window.soundEngine.playHitMarker(true);
        }
    }

    _spawnVictoryConfetti(container) {
        if (!container) return;
        container.innerHTML = '';
        const palette = ['#FACC15', '#F59E0B', '#34D399', '#38BDF8', '#FB7185', '#FFFFFF'];
        for (let i = 0; i < 28; i++) {
            const piece = document.createElement('span');
            piece.className = 'confetti-piece';
            piece.style.left = `${4 + Math.random() * 92}%`;
            piece.style.backgroundColor = palette[i % palette.length];
            piece.style.setProperty('--dur', `${1.9 + Math.random() * 1.4}s`);
            piece.style.setProperty('--delay', `${(Math.random() * 0.55).toFixed(2)}s`);
            piece.style.setProperty('--drift', `${Math.round((Math.random() - 0.5) * 140)}px`);
            container.appendChild(piece);
        }
    }

    _animateCoinCount(targetCoins) {
        const counterEl = document.getElementById('coinsWonCounter');
        const badgeEl = document.getElementById('coinsWonBadge');
        if (!counterEl || !badgeEl) return;

        if (this._coinAnimFrame) {
            cancelAnimationFrame(this._coinAnimFrame);
            this._coinAnimFrame = null;
        }

        const safeTarget = Math.max(0, Math.round(Number(targetCoins) || 0));
        counterEl.textContent = '0';
        badgeEl.classList.remove('coin-landed');
        badgeEl.classList.add('coin-counting');

        const durationMs = Math.min(1800, Math.max(850, safeTarget * 16));
        const startTime = performance.now();

        const step = (now) => {
            const elapsed = now - startTime;
            const progress = Math.min(1, elapsed / durationMs);
            // Smooth cubic ease-out
            const eased = 1 - Math.pow(1 - progress, 3);
            const currentVal = Math.round(safeTarget * eased);
            counterEl.textContent = String(currentVal);

            if (progress < 1) {
                this._coinAnimFrame = requestAnimationFrame(step);
            } else {
                counterEl.textContent = String(safeTarget);
                badgeEl.classList.remove('coin-counting');
                badgeEl.classList.add('coin-landed');
                this._coinAnimFrame = null;
            }
        };

        this._coinAnimFrame = requestAnimationFrame(step);
    }

    showMatchOverModal(isWinner, rank, kills) {
        const modal = this.matchOverModal;
        if (!modal) return;

        modal.classList.remove('hidden', 'outcome-victory', 'outcome-loss');
        // Force reflow so CSS keyframe banner animations re-trigger cleanly
        void modal.offsetWidth;
        modal.classList.add(isWinner ? 'outcome-victory' : 'outcome-loss');

        const emblemEl = document.getElementById('matchOutcomeEmblem');
        const kickerEl = document.getElementById('matchOutcomeKicker');
        const titleEl = document.getElementById('matchOutcomeTitle');
        const descEl = document.getElementById('matchOutcomeDesc');
        const statRankEl = document.getElementById('matchStatRank');
        const statKillsEl = document.getElementById('matchStatKills');
        const confettiLayer = document.getElementById('matchConfettiLayer');

        if (emblemEl) emblemEl.textContent = isWinner ? '🏆' : '💀';
        if (kickerEl) kickerEl.textContent = isWinner ? 'VICTORY' : 'DEFEAT';
        if (titleEl) {
            titleEl.textContent = isWinner
                ? 'BOOYAH! #1 CHAMPION'
                : `LOSS • ELIMINATED (#${rank})`;
        }
        if (descEl) {
            descEl.textContent = isWinner
                ? `Dominated WarLand with ${kills} eliminations!`
                : `Finished Rank #${rank} with ${kills} eliminations • Try again!`;
        }
        if (statRankEl) statRankEl.textContent = `#${rank}`;
        if (statKillsEl) statKillsEl.textContent = String(kills);

        if (isWinner) {
            this._spawnVictoryConfetti(confettiLayer);
        } else if (confettiLayer) {
            confettiLayer.innerHTML = '';
        }

        const coinsEarned = (kills * 5) + (isWinner ? 50 : (rank <= 3 ? 30 : 5));
        this._animateCoinCount(coinsEarned);

        if (isWinner && window.soundEngine) {
            window.soundEngine.playVictory();
        }

        // Bridge to Android Kotlin WebView
        if (typeof window.onMatchCompleted === 'function') {
            window.onMatchCompleted(kills, rank, coinsEarned);
        } else if (window.WarLandBridge && typeof window.WarLandBridge.onMatchCompleted === 'function') {
            window.WarLandBridge.onMatchCompleted(kills, rank, coinsEarned);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // INTERACTIVE TACTICAL BACKPACK & NEARBY GROUND LOOT (DRAG-DROP + CLICK)
    // ═══════════════════════════════════════════════════════════════════════
    bindBackpackControls() {
        this._bindTapButton('btnBag', () => this.toggleBackpackModal());
        this._bindTapButton('btnCloseBackpack', () => this.closeBackpackModal());

        if (this.backpackModal) {
            this.backpackModal.addEventListener('click', (e) => {
                if (e.target === this.backpackModal) this.closeBackpackModal();
            });
        }

        // Global pointer move/up handlers for smooth Touch & Mouse Drag-and-Drop
        const onDragMove = (e) => {
            if (!this._bagDragState) return;
            const pt = e.touches ? e.touches[0] : e;
            if (!pt) return;
            const dx = pt.clientX - this._bagDragState.startX;
            const dy = pt.clientY - this._bagDragState.startY;
            if (!this._bagDragState.active && Math.hypot(dx, dy) > 8) {
                this._bagDragState.active = true;
                if (this.bagDragGhost) {
                    this.bagDragGhost.textContent = `${this._bagDragState.icon} ${this._bagDragState.label}`;
                    this.bagDragGhost.classList.add('visible');
                }
            }
            if (!this._bagDragState.active) return;
            if (e.cancelable) e.preventDefault();

            if (this.bagDragGhost) {
                this.bagDragGhost.style.left = `${pt.clientX}px`;
                this.bagDragGhost.style.top = `${pt.clientY}px`;
            }

            const overGround = this._isPointInEl(pt.clientX, pt.clientY, this.bagGroundPane);
            const overPack = this._isPointInEl(pt.clientX, pt.clientY, this.bagPackPane);
            if (this.bagPackPane) {
                this.bagPackPane.classList.toggle('drop-hover-add', this._bagDragState.source === 'ground' && overPack);
            }
            if (this.bagGroundPane) {
                this.bagGroundPane.classList.toggle('drop-hover-remove', this._bagDragState.source === 'bag' && overGround);
            }
        };

        const onDragEnd = (e) => {
            if (!this._bagDragState) return;
            const state = this._bagDragState;
            this._bagDragState = null;

            if (this.bagDragGhost) this.bagDragGhost.classList.remove('visible');
            if (this.bagPackPane) this.bagPackPane.classList.remove('drop-hover-add');
            if (this.bagGroundPane) this.bagGroundPane.classList.remove('drop-hover-remove');

            if (!state.active) return;
            const pt = (e.changedTouches && e.changedTouches[0]) ? e.changedTouches[0] : e;
            if (!pt || !window.gameEngine) return;

            if (state.source === 'ground' && this._isPointInEl(pt.clientX, pt.clientY, this.bagPackPane)) {
                window.gameEngine.pickupGroundItemById(state.id);
            } else if (state.source === 'bag' && (this._isPointInEl(pt.clientX, pt.clientY, this.bagGroundPane) || !this._isPointInEl(pt.clientX, pt.clientY, this.bagPackPane))) {
                window.gameEngine.dropBackpackItem(state.key);
            }
        };

        window.addEventListener('mousemove', onDragMove);
        window.addEventListener('mouseup', onDragEnd);
        window.addEventListener('touchmove', onDragMove, { passive: false });
        window.addEventListener('touchend', onDragEnd);
        window.addEventListener('touchcancel', onDragEnd);
    }

    _isPointInEl(x, y, el) {
        if (!el) return false;
        const r = el.getBoundingClientRect();
        return x >= r.left && x <= r.right && y >= r.top && y <= r.bottom;
    }

    toggleBackpackModal() {
        if (this.isBackpackOpen) this.closeBackpackModal();
        else this.openBackpackModal();
    }

    openBackpackModal() {
        if (!this.backpackModal) return;
        this.isBackpackOpen = true;
        this.isFiring = false;
        this.backpackModal.classList.remove('hidden');
        if (document.pointerLockElement) {
            document.exitPointerLock?.();
        }
        if (window.gameEngine && window.gameEngine.lootManager && window.player) {
            this._lastNearbyItems = window.gameEngine.lootManager.getNearbyItems(window.player.position, 6.2);
        }
        this._renderBackpackModal();
    }

    closeBackpackModal() {
        if (!this.backpackModal) return;
        this.isBackpackOpen = false;
        this._bagDragState = null;
        if (this.bagDragGhost) this.bagDragGhost.classList.remove('visible');
        this.backpackModal.classList.add('hidden');
    }

    updateLootAndBagUi(nearbyItems = [], force = false) {
        this._lastNearbyItems = nearbyItems;

        // 1. Update Bag Button Badge + Nearby Pulse
        if (window.inventory && typeof window.inventory.getBackpackUsage === 'function') {
            const usage = window.inventory.getBackpackUsage();
            if (this.bagCountBadge) {
                this.bagCountBadge.textContent = String(usage.count);
            }
        }
        if (this.btnBag) {
            this.btnBag.classList.toggle('bag-has-nearby', nearbyItems.length > 0);
        }

        // 2. Update Quick Nearby Ground Loot Strip (only re-render DOM when items actually changed)
        const sig = nearbyItems.map(i => `${i.id}:${i.qty}`).join('|');
        if (force || sig !== this._lastNearbySig) {
            this._lastNearbySig = sig;
            this._renderNearbyLootBar(nearbyItems);
            if (this.isBackpackOpen) {
                this._renderBackpackModal();
            }
        } else if (this.isBackpackOpen && force) {
            this._renderBackpackModal();
        }
    }

    _renderNearbyLootBar(nearbyItems) {
        if (!this.nearbyLootBar) return;
        if (!nearbyItems || nearbyItems.length === 0 || this.isBackpackOpen) {
            this.nearbyLootBar.classList.add('hidden');
            return;
        }
        this.nearbyLootBar.classList.remove('hidden');
        const frag = document.createDocumentFragment();
        const shown = nearbyItems.slice(0, 4);
        for (const item of shown) {
            const chip = document.createElement('button');
            chip.type = 'button';
            chip.className = `nearby-chip rarity-${item.rarity || 'common'}`;
            const qtyLabel = (item.qty > 1) ? ` ×${item.qty}` : '';
            chip.innerHTML = `<span>${item.icon}</span><span>${item.label}${qtyLabel}</span><span class="nearby-chip-tag">+TAKE</span>`;
            const takeHandler = (e) => {
                e.preventDefault();
                e.stopPropagation();
                if (window.gameEngine) window.gameEngine.pickupGroundItemById(item.id);
            };
            chip.addEventListener('touchstart', takeHandler, { passive: false });
            chip.addEventListener('click', takeHandler);
            frag.appendChild(chip);
        }
        this.nearbyLootBar.replaceChildren(frag);
    }

    _renderBackpackModal() {
        if (!this.backpackModal || !this.bagGroundList || !this.bagPackList) return;

        // Capacity Header
        if (window.inventory && typeof window.inventory.getBackpackUsage === 'function') {
            const usage = window.inventory.getBackpackUsage();
            if (this.bagCapText) this.bagCapText.textContent = `${usage.used} / ${usage.capacity}`;
            if (this.bagCapFill) {
                const pct = Math.min(100, Math.round((usage.used / Math.max(1, usage.capacity)) * 100));
                this.bagCapFill.style.width = `${pct}%`;
            }
        }

        // Left Column: Nearby Ground Loot
        const groundFrag = document.createDocumentFragment();
        if (!this._lastNearbyItems || this._lastNearbyItems.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'bag-empty';
            empty.textContent = 'No ground loot nearby.\nDrag any item from your Bag here to drop it on the ground!';
            groundFrag.appendChild(empty);
        } else {
            for (const item of this._lastNearbyItems) {
                const row = document.createElement('div');
                row.className = `bag-item-row rarity-${item.rarity || 'common'}`;

                const iconEl = document.createElement('div');
                iconEl.className = 'bag-item-icon';
                iconEl.textContent = item.icon;

                const infoEl = document.createElement('div');
                infoEl.className = 'bag-item-info';
                const nameEl = document.createElement('div');
                nameEl.className = 'bag-item-name';
                nameEl.textContent = item.qty > 1 ? `${item.label} ×${item.qty}` : item.label;
                const metaEl = document.createElement('div');
                metaEl.className = 'bag-item-meta';
                metaEl.textContent = `${item.dist.toFixed(1)}m away • Drag → Bag`;
                infoEl.append(nameEl, metaEl);

                const actionsEl = document.createElement('div');
                actionsEl.className = 'bag-item-actions';
                const takeBtn = document.createElement('button');
                takeBtn.type = 'button';
                takeBtn.className = 'bag-act-btn btn-take';
                takeBtn.textContent = '+ Take';
                takeBtn.addEventListener('click', (e) => {
                    e.stopPropagation();
                    if (window.gameEngine) window.gameEngine.pickupGroundItemById(item.id);
                });
                actionsEl.appendChild(takeBtn);

                row.append(iconEl, infoEl, actionsEl);
                this._attachBagRowDrag(row, {
                    source: 'ground',
                    id: item.id,
                    icon: item.icon,
                    label: item.label
                });
                groundFrag.appendChild(row);
            }
        }
        this.bagGroundList.replaceChildren(groundFrag);

        // Right Column: My Backpack & Equipped Weapons
        const packItems = (window.inventory && typeof window.inventory.getBackpackItems === 'function')
            ? window.inventory.getBackpackItems()
            : [];
        const packFrag = document.createDocumentFragment();
        if (packItems.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'bag-empty';
            empty.textContent = 'Your backpack is empty.\nExplore houses & lootboxes to collect gear!';
            packFrag.appendChild(empty);
        } else {
            for (const item of packItems) {
                const row = document.createElement('div');
                row.className = `bag-item-row rarity-${item.rarity || 'common'}${item.isEquipped ? ' is-equipped' : ''}`;

                const iconEl = document.createElement('div');
                iconEl.className = 'bag-item-icon';
                iconEl.textContent = item.icon;

                const infoEl = document.createElement('div');
                infoEl.className = 'bag-item-info';
                const nameEl = document.createElement('div');
                nameEl.className = 'bag-item-name';
                nameEl.textContent = item.isEquipped ? `${item.label} ★` : item.label;
                const metaEl = document.createElement('div');
                metaEl.className = 'bag-item-meta';
                metaEl.textContent = item.sublabel;
                infoEl.append(nameEl, metaEl);

                const actionsEl = document.createElement('div');
                actionsEl.className = 'bag-item-actions';

                if (item.canEquip || item.canUse) {
                    const useBtn = document.createElement('button');
                    useBtn.type = 'button';
                    useBtn.className = 'bag-act-btn btn-use';
                    useBtn.textContent = item.canEquip ? 'Equip' : 'Use';
                    useBtn.addEventListener('click', (e) => {
                        e.stopPropagation();
                        if (window.gameEngine) window.gameEngine.useBackpackItem(item.key);
                    });
                    actionsEl.appendChild(useBtn);
                }

                if (item.canDrop) {
                    const dropBtn = document.createElement('button');
                    dropBtn.type = 'button';
                    dropBtn.className = 'bag-act-btn btn-drop';
                    dropBtn.textContent = 'Drop';
                    dropBtn.addEventListener('click', (e) => {
                        e.stopPropagation();
                        if (window.gameEngine) window.gameEngine.dropBackpackItem(item.key);
                    });
                    actionsEl.appendChild(dropBtn);
                }

                row.append(iconEl, infoEl, actionsEl);
                this._attachBagRowDrag(row, {
                    source: 'bag',
                    key: item.key,
                    icon: item.icon,
                    label: item.label
                });
                packFrag.appendChild(row);
            }
        }
        this.bagPackList.replaceChildren(packFrag);
    }

    _attachBagRowDrag(rowEl, payload) {
        const startDrag = (e) => {
            if (e.target && e.target.closest('button')) return;
            const pt = e.touches ? e.touches[0] : e;
            if (!pt) return;
            this._bagDragState = {
                ...payload,
                startX: pt.clientX,
                startY: pt.clientY,
                active: false
            };
        };
        rowEl.addEventListener('mousedown', startDrag);
        rowEl.addEventListener('touchstart', startDrag, { passive: true });
    }
}

window.WarLandHud = WarLandHud;

// ── Hit marker & damage feedback (premium combat feel) ─────────────────────
WarLandHud.prototype.showHitMarker = function (isHeadshot, isKill) {
    const el = document.getElementById('hitMarker');
    if (!el) return;
    el.classList.toggle('head', !!isHeadshot);
    el.classList.toggle('kill', !!isKill);
    el.classList.add('show');
    clearTimeout(this._hitMarkerT);
    this._hitMarkerT = setTimeout(() => el.classList.remove('show'), isKill ? 260 : 110);
};
WarLandHud.prototype.flashDamage = function () {
    const el = document.getElementById('damageVignette');
    if (!el) return;
    el.classList.add('show');
    clearTimeout(this._dmgT);
    this._dmgT = setTimeout(() => el.classList.remove('show'), 90);
};
