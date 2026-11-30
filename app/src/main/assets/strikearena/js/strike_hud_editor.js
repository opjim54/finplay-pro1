/**
 * FinPlay Strike Arena — Interactive Custom Touch HUD Editor (Ergonomic Mini Militia Pro Default)
 * Supports:
 * - Zero-overlap ergonomic default right-handed, left-handed, and 4-finger claw presets
 * - Drag-and-drop button repositioning with viewport-safe clamping
 * - Button size scaling (0.65x to 1.65x) & opacity slider (0.25 to 1.0)
 * - Optional button hide/restore toggle
 * - 3 Savable Custom Control Profiles persisted in localStorage
 */
window.StrikeHudEditor = (function () {
  'use strict';

  // Bumped to v2 so all devices automatically receive the properly arranged zero-overlap default HUD
  const STORAGE_KEY = 'finplay_strike_hud_profiles_v2';

  const RIGHT_HANDED_PRESET = {
    moveStick:   { xPct: 12.5, yPct: 74.0, scale: 0.96, opacity: 0.88, hidden: false, label: 'Move Stick' },
    jetpackBtn:  { xPct: 24.5, yPct: 66.0, scale: 0.96, opacity: 0.92, hidden: false, label: 'Jetpack Thrust' },
    jumpBtn:     { xPct: 23.0, yPct: 86.0, scale: 0.88, opacity: 0.88, hidden: false, label: 'Jump' },
    voicePttBtn: { xPct: 6.5,  yPct: 48.0, scale: 0.82, opacity: 0.86, hidden: false, label: 'Voice Push-To-Talk' },

    aimStick:    { xPct: 87.0, yPct: 74.0, scale: 1.00, opacity: 0.90, hidden: false, label: 'Aim & Fire Stick' },
    grenadeBtn:  { xPct: 88.5, yPct: 48.0, scale: 0.92, opacity: 0.92, hidden: false, label: 'Throw Grenade' },
    scopeBtn:    { xPct: 75.5, yPct: 50.0, scale: 0.90, opacity: 0.90, hidden: false, label: 'Zoom Scope' },
    swapBtn:     { xPct: 73.5, yPct: 68.5, scale: 0.88, opacity: 0.88, hidden: false, label: 'Swap Weapon' },
    reloadBtn:   { xPct: 74.5, yPct: 86.5, scale: 0.88, opacity: 0.88, hidden: false, label: 'Reload' },
    meleeBtn:    { xPct: 65.0, yPct: 86.5, scale: 0.85, opacity: 0.86, hidden: false, label: 'Melee Slash' }
  };

  const LEFT_HANDED_PRESET = {
    moveStick:   { xPct: 87.5, yPct: 74.0, scale: 0.96, opacity: 0.88, hidden: false, label: 'Move Stick' },
    jetpackBtn:  { xPct: 75.5, yPct: 66.0, scale: 0.96, opacity: 0.92, hidden: false, label: 'Jetpack Thrust' },
    jumpBtn:     { xPct: 77.0, yPct: 86.0, scale: 0.88, opacity: 0.88, hidden: false, label: 'Jump' },
    voicePttBtn: { xPct: 93.5, yPct: 50.0, scale: 0.82, opacity: 0.86, hidden: false, label: 'Voice Push-To-Talk' },

    aimStick:    { xPct: 13.0, yPct: 74.0, scale: 1.00, opacity: 0.90, hidden: false, label: 'Aim & Fire Stick' },
    grenadeBtn:  { xPct: 11.5, yPct: 48.0, scale: 0.92, opacity: 0.92, hidden: false, label: 'Throw Grenade' },
    scopeBtn:    { xPct: 24.5, yPct: 50.0, scale: 0.90, opacity: 0.90, hidden: false, label: 'Zoom Scope' },
    swapBtn:     { xPct: 26.5, yPct: 68.5, scale: 0.88, opacity: 0.88, hidden: false, label: 'Swap Weapon' },
    reloadBtn:   { xPct: 25.5, yPct: 86.5, scale: 0.88, opacity: 0.88, hidden: false, label: 'Reload' },
    meleeBtn:    { xPct: 35.0, yPct: 86.5, scale: 0.85, opacity: 0.86, hidden: false, label: 'Melee Slash' }
  };

  const CLAW_PRO_PRESET = {
    moveStick:   { xPct: 13.0, yPct: 75.0, scale: 0.95, opacity: 0.86, hidden: false, label: 'Move Stick' },
    jetpackBtn:  { xPct: 11.5, yPct: 44.0, scale: 0.96, opacity: 0.92, hidden: false, label: 'Jetpack Thrust' },
    jumpBtn:     { xPct: 23.0, yPct: 50.0, scale: 0.88, opacity: 0.88, hidden: false, label: 'Jump' },
    voicePttBtn: { xPct: 25.5, yPct: 86.0, scale: 0.82, opacity: 0.84, hidden: false, label: 'Voice Push-To-Talk' },

    aimStick:    { xPct: 86.5, yPct: 75.0, scale: 1.00, opacity: 0.90, hidden: false, label: 'Aim & Fire Stick' },
    scopeBtn:    { xPct: 72.0, yPct: 44.0, scale: 0.92, opacity: 0.92, hidden: false, label: 'Zoom Scope' },
    grenadeBtn:  { xPct: 88.0, yPct: 48.0, scale: 0.92, opacity: 0.92, hidden: false, label: 'Throw Grenade' },
    swapBtn:     { xPct: 73.5, yPct: 66.0, scale: 0.88, opacity: 0.88, hidden: false, label: 'Swap Weapon' },
    reloadBtn:   { xPct: 74.5, yPct: 86.0, scale: 0.88, opacity: 0.88, hidden: false, label: 'Reload' },
    meleeBtn:    { xPct: 64.5, yPct: 86.0, scale: 0.86, opacity: 0.86, hidden: false, label: 'Melee Slash' }
  };

  let state = loadState();
  let selectedKey = 'aimStick';
  let isEditorOpen = false;

  function cloneLayout(layout) {
    return JSON.parse(JSON.stringify(layout));
  }

  function sanitizeLayout(rawLayout, fallbackPreset) {
    const clean = cloneLayout(fallbackPreset);
    if (!rawLayout || typeof rawLayout !== 'object') return clean;
    Object.keys(clean).forEach(function (k) {
      if (rawLayout[k] && typeof rawLayout[k] === 'object') {
        clean[k] = Object.assign({}, clean[k], rawLayout[k]);
        clean[k].xPct = Math.max(5, Math.min(95, Number(clean[k].xPct) || clean[k].xPct));
        clean[k].yPct = Math.max(16, Math.min(92, Number(clean[k].yPct) || clean[k].yPct));
        clean[k].scale = Math.max(0.65, Math.min(1.65, Number(clean[k].scale) || 1));
        clean[k].opacity = Math.max(0.25, Math.min(1.0, Number(clean[k].opacity) || 0.9));
      }
    });
    return clean;
  }

  function loadState() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (parsed && parsed.profiles && parsed.profiles.length === 3) {
          parsed.profiles[0].layout = sanitizeLayout(parsed.profiles[0].layout, RIGHT_HANDED_PRESET);
          parsed.profiles[1].layout = sanitizeLayout(parsed.profiles[1].layout, LEFT_HANDED_PRESET);
          parsed.profiles[2].layout = sanitizeLayout(parsed.profiles[2].layout, CLAW_PRO_PRESET);
          return parsed;
        }
      }
    } catch (_) {}
    return {
      activeProfileIndex: 0,
      profiles: [
        { name: 'Profile 1 (Right-Hand Pro)', layout: cloneLayout(RIGHT_HANDED_PRESET) },
        { name: 'Profile 2 (Left-Hand)', layout: cloneLayout(LEFT_HANDED_PRESET) },
        { name: 'Profile 3 (4-Finger Claw)', layout: cloneLayout(CLAW_PRO_PRESET) }
      ]
    };
  }

  function saveState() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch (_) {}
    applyHudToDom();
  }

  function getActiveLayout() {
    const idx = state.activeProfileIndex || 0;
    return (state.profiles[idx] && state.profiles[idx].layout) || RIGHT_HANDED_PRESET;
  }

  function getResponsiveScaleFactor() {
    const w = window.innerWidth || 840;
    const h = window.innerHeight || 400;
    // Gently scale touch controls on compact phone viewports so no controls ever clip or collide
    const hFactor = Math.min(1.06, Math.max(0.76, h / 410));
    const wFactor = Math.min(1.06, Math.max(0.78, w / 820));
    return Math.min(hFactor, wFactor);
  }

  function applyHudToDom() {
    const layout = getActiveLayout();
    const respScale = getResponsiveScaleFactor();
    Object.keys(layout).forEach(function (key) {
      const cfg = layout[key];
      const el = document.querySelector('[data-hud-key="' + key + '"]');
      if (!el) return;
      const finalScale = Math.round(((cfg.scale || 1) * respScale) * 1000) / 1000;
      el.style.left = cfg.xPct + '%';
      el.style.top = cfg.yPct + '%';
      el.style.transform = 'translate(-50%, -50%) scale(' + finalScale + ')';
      el.style.opacity = cfg.hidden ? (isEditorOpen ? '0.28' : '0.0') : String(cfg.opacity || 0.9);
      el.style.pointerEvents = (cfg.hidden && !isEditorOpen) ? 'none' : 'auto';
      el.classList.toggle('hud-selected-edit', isEditorOpen && selectedKey === key);
    });
  }

  function setProfile(index) {
    state.activeProfileIndex = Math.max(0, Math.min(2, index));
    saveState();
    syncEditorSliders();
  }

  function applyPreset(presetType) {
    const idx = state.activeProfileIndex || 0;
    let preset = RIGHT_HANDED_PRESET;
    if (presetType === 'LEFT') preset = LEFT_HANDED_PRESET;
    else if (presetType === 'CLAW') preset = CLAW_PRO_PRESET;
    state.profiles[idx].layout = cloneLayout(preset);
    saveState();
    syncEditorSliders();
  }

  function updateSelectedControl(patch) {
    const layout = getActiveLayout();
    if (!layout[selectedKey]) return;
    Object.assign(layout[selectedKey], patch);
    layout[selectedKey].xPct = Math.max(5, Math.min(95, layout[selectedKey].xPct));
    layout[selectedKey].yPct = Math.max(16, Math.min(92, layout[selectedKey].yPct));
    layout[selectedKey].scale = Math.max(0.65, Math.min(1.65, layout[selectedKey].scale));
    layout[selectedKey].opacity = Math.max(0.25, Math.min(1.0, layout[selectedKey].opacity));
    saveState();
  }

  function bindEditorDragEvents() {
    const hudNodes = document.querySelectorAll('[data-hud-key]');
    hudNodes.forEach(function (node) {
      let dragging = false;
      const key = node.getAttribute('data-hud-key');

      node.addEventListener('pointerdown', function (e) {
        if (!isEditorOpen) return;
        e.stopPropagation();
        e.preventDefault();
        selectedKey = key;
        dragging = true;
        node.setPointerCapture(e.pointerId);
        syncEditorSliders();
        applyHudToDom();
      });

      node.addEventListener('pointermove', function (e) {
        if (!isEditorOpen || !dragging) return;
        e.stopPropagation();
        e.preventDefault();
        const w = window.innerWidth || 840;
        const h = window.innerHeight || 400;
        // Snap gently to 0.5% grid for crisp alignment
        const xPct = Math.round(((e.clientX / w) * 100) * 2) / 2;
        const yPct = Math.round(((e.clientY / h) * 100) * 2) / 2;
        updateSelectedControl({ xPct: xPct, yPct: yPct });
      });

      const stopDrag = function () { dragging = false; };
      node.addEventListener('pointerup', stopDrag);
      node.addEventListener('pointercancel', stopDrag);
    });
  }

  function syncEditorSliders() {
    const layout = getActiveLayout();
    const cfg = layout[selectedKey];
    if (!cfg) return;
    const lbl = document.getElementById('hud-edit-selected-name');
    const scaleInput = document.getElementById('hud-edit-scale');
    const opInput = document.getElementById('hud-edit-opacity');
    const hideBtn = document.getElementById('hud-edit-hide-btn');
    if (lbl) lbl.textContent = cfg.label || selectedKey;
    if (scaleInput) scaleInput.value = Math.round((cfg.scale || 1) * 100);
    if (opInput) opInput.value = Math.round((cfg.opacity || 0.9) * 100);
    if (hideBtn) hideBtn.textContent = cfg.hidden ? 'Restore Button' : 'Hide Button';
  }

  function openEditor(open) {
    isEditorOpen = !!open;
    const panel = document.getElementById('hud-editor-toolbar');
    const combatHud = document.getElementById('combat-hud-layer');
    if (panel) panel.style.display = isEditorOpen ? 'flex' : 'none';
    if (combatHud) {
      combatHud.classList.toggle('hud-editing-active', isEditorOpen);
    }
    syncEditorSliders();
    applyHudToDom();
  }

  function init() {
    bindEditorDragEvents();
    window.addEventListener('resize', applyHudToDom);
    applyHudToDom();
  }

  return {
    init,
    openEditor,
    setProfile,
    applyPreset,
    updateSelectedControl,
    getActiveLayout,
    applyHudToDom,
    syncEditorSliders,
    isEditing: function () { return isEditorOpen; }
  };
})();
