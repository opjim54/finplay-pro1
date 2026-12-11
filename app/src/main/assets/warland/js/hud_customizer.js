// =========================================================================
// WARLAND PRO - INTERACTIVE DRAG-ANYWHERE CUSTOM HUD LAYOUT EDITOR (v2)
// Supports dragging ANY HUD button/control freely to anywhere on screen
// (touch + mouse), resizing button scale (60%-150%), adjusting opacity,
// toggling visibility, saving per-player in localStorage, and resetting.
// =========================================================================
class HudCustomizer {
    constructor() {
        this.storageKey = 'warland_hud_layout_v2';
        this.isEditing = false;
        this.selectedId = null;
        this.dragState = null;

        this.controls = [
            { id: 'btnFire', name: '🔥 Fire Button' },
            { id: 'btnScope', name: '🎯 Scope / Aim' },
            { id: 'btnJump', name: '⬆️ Jump' },
            { id: 'btnCrouch', name: '🦆 Crouch' },
            { id: 'btnProne', name: '🛌 Prone' },
            { id: 'btnSprint', name: '⚡ Auto-Run' },
            { id: 'btnSlide', name: '💨 Slide' },
            { id: 'btnReload', name: '🔄 Reload' },
            { id: 'btnGrenade', name: '💣 Grenade' },
            { id: 'btnGlooWall', name: '🛡️ Gloo Wall' },
            { id: 'btnDrone', name: '🛸 Recon Drone' },
            { id: 'btnMedkit', name: '💊 Medkit' },
            { id: 'btnBag', name: '🎒 Backpack' },
            { id: 'btnEmoteWheel', name: '💃 Emote Wheel' },
            { id: 'joystickZone', name: '🕹️ Move Joystick' },
            { id: 'weaponStrip', name: '🔫 Weapon Bar' },
            { id: 'minimapWrapper', name: '🗺️ Minimap Radar' },
            { id: 'voiceHudDock', name: '🎙️ Voice Controls' },
            { id: 'btnVoicePtt', name: '🗣️ Push-To-Talk' }
        ];

        this.defaultSettings = {};
        this.controls.forEach(c => {
            this.defaultSettings[c.id] = {
                visible: true,
                opacity: 1.0,
                scale: 1.0,
                leftPct: null,
                topPct: null
            };
        });

        this.settings = this.loadSettings();
        this.backupBeforeEdit = null;

        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', () => this.init());
        } else {
            this.init();
        }
    }

    init() {
        this.ensureEditorOverlay();
        this.applyAllSettings();
        this.bindGlobalDragHandlers();

        // Keep button positions responsive on orientation/resize changes
        window.addEventListener('resize', () => {
            this.applyAllSettings();
        });
    }

    loadSettings() {
        try {
            const raw = localStorage.getItem(this.storageKey);
            if (!raw) return JSON.parse(JSON.stringify(this.defaultSettings));
            const parsed = JSON.parse(raw);
            const merged = JSON.parse(JSON.stringify(this.defaultSettings));
            this.controls.forEach(c => {
                if (parsed[c.id]) {
                    merged[c.id] = Object.assign({}, merged[c.id], parsed[c.id]);
                }
            });
            return merged;
        } catch (e) {
            return JSON.parse(JSON.stringify(this.defaultSettings));
        }
    }

    saveSettings() {
        try {
            localStorage.setItem(this.storageKey, JSON.stringify(this.settings));
        } catch (e) {}
    }

    applyAllSettings() {
        this.controls.forEach(c => this.applyControl(c.id));
    }

    applyControl(id) {
        const el = document.getElementById(id);
        if (!el) return;
        const cfg = this.settings[id] || this.defaultSettings[id];
        if (!cfg) return;

        // Preserve original inline layout reset when null
        if (cfg.leftPct !== null && cfg.topPct !== null && !isNaN(cfg.leftPct) && !isNaN(cfg.topPct)) {
            el.style.position = 'fixed';
            el.style.left = Math.max(0, Math.min(92, cfg.leftPct)).toFixed(2) + '%';
            el.style.top = Math.max(0, Math.min(92, cfg.topPct)).toFixed(2) + '%';
            el.style.right = 'auto';
            el.style.bottom = 'auto';
        } else {
            el.style.left = '';
            el.style.top = '';
            el.style.right = '';
            el.style.bottom = '';
            if (id !== 'minimapWrapper') {
                el.style.position = '';
            }
        }

        const scale = Math.max(0.6, Math.min(1.5, Number(cfg.scale) || 1.0));
        if (Math.abs(scale - 1.0) > 0.01) {
            el.style.transform = `scale(${scale.toFixed(2)})`;
            el.style.transformOrigin = 'center center';
        } else {
            el.style.transform = '';
        }

        const op = Math.max(0.15, Math.min(1.0, Number(cfg.opacity) || 1.0));
        if (this.isEditing) {
            el.style.display = '';
            el.style.opacity = cfg.visible ? String(op) : '0.28';
        } else {
            el.style.display = cfg.visible ? '' : 'none';
            el.style.opacity = String(op);
        }
    }

    ensureEditorOverlay() {
        if (document.getElementById('hudLayoutEditorBar')) return;

        const style = document.createElement('style');
        style.textContent = `
            .hud-draggable-active {
                outline: 2px dashed rgba(250, 204, 21, 0.92) !important;
                outline-offset: 2px !important;
                box-shadow: 0 0 18px rgba(250, 204, 21, 0.45) !important;
                cursor: grab !important;
                touch-action: none !important;
                z-index: 60 !important;
            }
            .hud-draggable-selected {
                outline: 2.5px solid #22d3ee !important;
                box-shadow: 0 0 24px rgba(34, 211, 238, 0.85) !important;
                z-index: 65 !important;
            }
            #hudLayoutEditorBar {
                position: fixed;
                top: 10px;
                left: 50%;
                transform: translateX(-50%);
                z-index: 250;
                display: none;
                flex-direction: column;
                gap: 7px;
                width: min(500px, 92vw);
                padding: 10px 14px;
                border-radius: 16px;
                background: rgba(9, 14, 26, 0.94);
                border: 1.5px solid rgba(56, 189, 248, 0.72);
                box-shadow: 0 14px 36px rgba(0, 0, 0, 0.65);
                backdrop-filter: blur(10px);
                color: #f8fafc;
                font-family: 'Outfit', system-ui, sans-serif;
                pointer-events: auto;
            }
            #hudLayoutEditorBar.active { display: flex; }
            .hud-ed-row {
                display: flex;
                align-items: center;
                justify-content: space-between;
                gap: 8px;
                flex-wrap: wrap;
            }
            .hud-ed-title {
                font-size: 12px;
                font-weight: 800;
                color: #fde047;
                letter-spacing: 0.4px;
            }
            .hud-ed-hint {
                font-size: 10.5px;
                color: #94a3b8;
            }
            .hud-ed-sliders {
                display: grid;
                grid-template-columns: 1fr 1fr auto;
                gap: 10px;
                align-items: center;
                background: rgba(255,255,255,0.05);
                border-radius: 10px;
                padding: 6px 10px;
            }
            .hud-ed-slider-box {
                display: flex;
                flex-direction: column;
                gap: 2px;
                font-size: 10px;
                font-weight: 700;
                color: #cbd5e1;
            }
            .hud-ed-slider-box input[type=range] {
                width: 100%;
                accent-color: #38bdf8;
                height: 18px;
            }
            .hud-ed-btn {
                border: none;
                border-radius: 9px;
                padding: 6px 11px;
                font-size: 11px;
                font-weight: 800;
                cursor: pointer;
                color: #fff;
                background: rgba(255,255,255,0.12);
                border: 1px solid rgba(255,255,255,0.2);
            }
            .hud-ed-btn.save {
                background: linear-gradient(135deg, #059669, #10b981);
                border-color: #34d399;
            }
            .hud-ed-btn.reset {
                background: rgba(239, 68, 68, 0.22);
                border-color: rgba(248, 113, 113, 0.55);
                color: #fecaca;
            }
            .hud-ed-btn.toggle-vis {
                background: rgba(56, 189, 248, 0.22);
                border-color: rgba(56, 189, 248, 0.55);
                color: #bae6fd;
            }
        `;
        document.head.appendChild(style);

        const bar = document.createElement('div');
        bar.id = 'hudLayoutEditorBar';
        bar.innerHTML = `
            <div class="hud-ed-row">
                <div>
                    <div class="hud-ed-title">✋ CUSTOM HUD LAYOUT — DRAG ANY BUTTON ANYWHERE</div>
                    <div class="hud-ed-hint" id="hudEdSelectedLabel">Tap &amp; drag any highlighted control to reposition</div>
                </div>
                <div style="display:flex; gap:6px;">
                    <button id="hudEdResetOne" class="hud-ed-btn">↺ Reset One</button>
                    <button id="hudEdResetAll" class="hud-ed-btn reset">Reset All</button>
                    <button id="hudEdCancel" class="hud-ed-btn">Cancel</button>
                    <button id="hudEdSave" class="hud-ed-btn save">💾 Save</button>
                </div>
            </div>
            <div class="hud-ed-sliders">
                <div class="hud-ed-slider-box">
                    <span>SIZE: <b id="hudEdScaleVal">100%</b></span>
                    <input type="range" id="hudEdScaleSlider" min="60" max="150" value="100" />
                </div>
                <div class="hud-ed-slider-box">
                    <span>OPACITY: <b id="hudEdOpacityVal">100%</b></span>
                    <input type="range" id="hudEdOpacitySlider" min="20" max="100" value="100" />
                </div>
                <button id="hudEdToggleVis" class="hud-ed-btn toggle-vis">👁 Visible</button>
            </div>
        `;
        document.body.appendChild(bar);

        document.getElementById('hudEdSave').addEventListener('click', () => this.exitLayoutEditor(true));
        document.getElementById('hudEdCancel').addEventListener('click', () => this.exitLayoutEditor(false));
        document.getElementById('hudEdResetAll').addEventListener('click', () => this.resetAll());
        document.getElementById('hudEdResetOne').addEventListener('click', () => this.resetSelected());
        document.getElementById('hudEdToggleVis').addEventListener('click', () => {
            if (!this.selectedId) return;
            const cfg = this.settings[this.selectedId];
            cfg.visible = !cfg.visible;
            this.applyControl(this.selectedId);
            this.syncToolbarForSelected();
        });
        document.getElementById('hudEdScaleSlider').addEventListener('input', (e) => {
            if (!this.selectedId) return;
            const val = parseInt(e.target.value, 10) / 100;
            this.settings[this.selectedId].scale = val;
            document.getElementById('hudEdScaleVal').textContent = Math.round(val * 100) + '%';
            this.applyControl(this.selectedId);
        });
        document.getElementById('hudEdOpacitySlider').addEventListener('input', (e) => {
            if (!this.selectedId) return;
            const val = parseInt(e.target.value, 10) / 100;
            this.settings[this.selectedId].opacity = val;
            document.getElementById('hudEdOpacityVal').textContent = Math.round(val * 100) + '%';
            this.applyControl(this.selectedId);
        });
    }

    openModal() {
        // Direct interactive drag-and-drop Custom HUD editor on screen!
        this.enterLayoutEditor();
    }

    enterLayoutEditor() {
        if (this.isEditing) {
            this.exitLayoutEditor(true);
            return;
        }
        this.isEditing = true;
        this.backupBeforeEdit = JSON.parse(JSON.stringify(this.settings));

        // Ensure HUD layer is visible while customizing even if opened from menu
        const hudLayer = document.getElementById('hudLayer');
        if (hudLayer) {
            this._wasHudHidden = hudLayer.classList.contains('hidden');
            hudLayer.classList.remove('hidden');
        }

        const bar = document.getElementById('hudLayoutEditorBar');
        if (bar) bar.classList.add('active');

        this.controls.forEach(c => {
            const el = document.getElementById(c.id);
            if (!el) return;
            el.classList.add('hud-draggable-active');
            this.applyControl(c.id);
        });

        this.selectControl(this.selectedId || 'btnFire');
        if (window.hudManager) window.hudManager.isCustomizingHud = true;
    }

    exitLayoutEditor(save) {
        if (!this.isEditing) return;
        if (!save && this.backupBeforeEdit) {
            this.settings = this.backupBeforeEdit;
        } else if (save) {
            this.saveSettings();
        }
        this.isEditing = false;
        this.dragState = null;

        const bar = document.getElementById('hudLayoutEditorBar');
        if (bar) bar.classList.remove('active');

        this.controls.forEach(c => {
            const el = document.getElementById(c.id);
            if (!el) return;
            el.classList.remove('hud-draggable-active', 'hud-draggable-selected');
        });

        this.applyAllSettings();

        const hudLayer = document.getElementById('hudLayer');
        if (hudLayer && this._wasHudHidden) {
            hudLayer.classList.add('hidden');
        }
        if (window.hudManager) {
            window.hudManager.isCustomizingHud = false;
            if (save && typeof window.hudManager.addKillFeed === 'function') {
                window.hudManager.addKillFeed('🎛️ CUSTOM HUD', 'LAYOUT SAVED', 'SYSTEM', false);
            }
        }
    }

    selectControl(id) {
        this.selectedId = id;
        this.controls.forEach(c => {
            const el = document.getElementById(c.id);
            if (el) el.classList.toggle('hud-draggable-selected', c.id === id);
        });
        this.syncToolbarForSelected();
    }

    syncToolbarForSelected() {
        const meta = this.controls.find(c => c.id === this.selectedId);
        const cfg = this.settings[this.selectedId];
        if (!meta || !cfg) return;
        const lbl = document.getElementById('hudEdSelectedLabel');
        const scaleSl = document.getElementById('hudEdScaleSlider');
        const scaleVal = document.getElementById('hudEdScaleVal');
        const opSl = document.getElementById('hudEdOpacitySlider');
        const opVal = document.getElementById('hudEdOpacityVal');
        const visBtn = document.getElementById('hudEdToggleVis');

        if (lbl) lbl.textContent = `Selected: ${meta.name} — drag freely anywhere on screen`;
        if (scaleSl) scaleSl.value = String(Math.round((cfg.scale || 1.0) * 100));
        if (scaleVal) scaleVal.textContent = Math.round((cfg.scale || 1.0) * 100) + '%';
        if (opSl) opSl.value = String(Math.round((cfg.opacity || 1.0) * 100));
        if (opVal) opVal.textContent = Math.round((cfg.opacity || 1.0) * 100) + '%';
        if (visBtn) visBtn.textContent = cfg.visible ? '👁 Visible' : '🙈 Hidden';
    }

    resetSelected() {
        if (!this.selectedId) return;
        this.settings[this.selectedId] = JSON.parse(JSON.stringify(this.defaultSettings[this.selectedId]));
        this.applyControl(this.selectedId);
        this.syncToolbarForSelected();
    }

    resetAll() {
        this.settings = JSON.parse(JSON.stringify(this.defaultSettings));
        this.saveSettings();
        this.applyAllSettings();
        if (this.selectedId) this.syncToolbarForSelected();
    }

    bindGlobalDragHandlers() {
        const getPoint = (e) => {
            if (e.touches && e.touches.length > 0) {
                return { x: e.touches[0].clientX, y: e.touches[0].clientY };
            }
            return { x: e.clientX, y: e.clientY };
        };

        const findControlTarget = (target) => {
            let cur = target;
            while (cur && cur !== document.body) {
                if (cur.id && this.controls.some(c => c.id === cur.id)) {
                    return cur;
                }
                cur = cur.parentElement;
            }
            return null;
        };

        const onDown = (e) => {
            if (!this.isEditing) return;
            const editorBar = document.getElementById('hudLayoutEditorBar');
            if (editorBar && editorBar.contains(e.target)) return;

            const el = findControlTarget(e.target);
            if (!el) return;

            e.preventDefault();
            e.stopPropagation();

            this.selectControl(el.id);
            const pt = getPoint(e);
            const rect = el.getBoundingClientRect();
            this.dragState = {
                id: el.id,
                el,
                offsetX: pt.x - rect.left,
                offsetY: pt.y - rect.top,
                width: rect.width,
                height: rect.height
            };
        };

        const onMove = (e) => {
            if (!this.isEditing || !this.dragState) return;
            e.preventDefault();
            e.stopPropagation();

            const pt = getPoint(e);
            const vw = Math.max(window.innerWidth, 320);
            const vh = Math.max(window.innerHeight, 240);
            const maxLeft = Math.max(8, vw - this.dragState.width - 6);
            const maxTop = Math.max(8, vh - this.dragState.height - 6);

            const clampedLeft = Math.max(6, Math.min(maxLeft, pt.x - this.dragState.offsetX));
            const clampedTop = Math.max(6, Math.min(maxTop, pt.y - this.dragState.offsetY));

            const cfg = this.settings[this.dragState.id];
            cfg.leftPct = (clampedLeft / vw) * 100;
            cfg.topPct = (clampedTop / vh) * 100;
            this.applyControl(this.dragState.id);
        };

        const onUp = () => {
            if (this.dragState) {
                this.dragState = null;
            }
        };

        // Capture phase ensures game buttons don't fire while repositioning HUD!
        window.addEventListener('touchstart', onDown, { capture: true, passive: false });
        window.addEventListener('touchmove', onMove, { capture: true, passive: false });
        window.addEventListener('touchend', onUp, { capture: true });
        window.addEventListener('touchcancel', onUp, { capture: true });
        window.addEventListener('mousedown', onDown, { capture: true });
        window.addEventListener('mousemove', onMove, { capture: true });
        window.addEventListener('mouseup', onUp, { capture: true });
    }
}

window.hudCustomizer = new HudCustomizer();
