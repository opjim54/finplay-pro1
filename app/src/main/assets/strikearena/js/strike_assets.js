/**
 * FynPlay Strike Arena — 2D Skeletal Cartoon Military Character Renderer
 * Renders all 16 customizable appearance slots and all 23 animation states
 * in a clean, colorful, Mini Militia-inspired tactical commando aesthetic.
 */
window.StrikeCharacterRenderer = (function () {
  'use strict';

  const PLAYER_FEET_Y = 26;

  function lookupOption(group, id) {
    const opts = window.StrikeArsenal.CUSTOMIZATION_OPTIONS[group] || [];
    return opts.find(function (o) { return o.id === id; }) || opts[0] || {};
  }

  /**
   * Renders a soldier on a 2D canvas context at (player.x, player.y).
   * Can also be called by the Character Customization Studio preview canvas!
   */
  function drawSoldier(ctx, player, timeSec, isPreview) {
    ctx.save();
    ctx.translate(player.x, player.y);

    if (isPreview) {
      ctx.scale(2.15, 2.15);
    }

    const app = player.appearance || window.StrikeArsenal.DEFAULT_LOADOUT.appearance;
    const skin = lookupOption('skinTone', app.skinTone);
    const hair = lookupOption('hairStyle', app.hairStyle);
    const hairColorOpt = lookupOption('hairColor', app.hairColor);
    const hairCol = hairColorOpt.hex || hair.color || '#1E293B';
    const helmet = lookupOption('helmetType', app.helmetType);
    const glasses = lookupOption('glassesStyle', app.glassesStyle);
    const outfit = lookupOption('outfitColor', app.outfitColor);
    const vest = lookupOption('vestArmor', app.vestArmor);
    const gloves = lookupOption('glovesStyle', app.glovesStyle);
    const boots = lookupOption('shoesBoots', app.shoesBoots);
    const jetpack = lookupOption('backpackJet', app.backpackJet);

    const anim = player.animState || 'IDLE';
    const aimAngle = typeof player.aimAngle === 'number' ? player.aimAngle : 0;
    const facingLeft = Math.cos(aimAngle) < 0;

    // ── Per-soldier animation controller: smooth state blending, speed-synced gait (no foot sliding),
    //    landing squash, jetpack lean, turn squash, hit flinch, fall-over death & respawn pop ──
    const av = player._av || (player._av = {
      t: timeSec, phase: 0, walkW: 0, amp: 0, pose: 0, bob: 0, lean: 0, crouch: 0, squash: 0,
      wasGround: true, airVy: 0, faceS: facingLeft ? -1 : 1, deadT: 0, wasDead: false, spawnPop: 0, flinch: 0, hitPrev: false
    });
    const dtA = isPreview ? 1 / 60 : Math.min(0.1, Math.max(0, timeSec - av.t));
    av.t = timeSec;
    const ease = function (rate) { return 1 - Math.exp(-rate * dtA); };
    const vx = player.vx || 0;
    const speed = Math.abs(vx);
    const grounded = isPreview ? true : !!player.onGround;
    const dead = anim === 'DEATH' || player.hp <= 0;
    const isJet = anim === 'JETPACK_ACTIVATE' || anim === 'JETPACK_HOVER' || anim === 'JETPACK_FLY_UP' || anim === 'JETPACK_FLY_DOWN' || !!player.jetpacking;

    // gait phase advances with distance travelled (stride ~ 30px per half cycle)
    const moving = grounded && speed > 14 && !dead;
    if (moving) av.phase += (speed * dtA / 30) * Math.PI;
    av.walkW += ((moving ? 1 : 0) - av.walkW) * ease(12);
    av.amp += ((moving ? Math.min(0.85, 0.22 + speed / 250) : 0) - av.amp) * ease(10);

    let poseT = 0, bobT = 0, leanT = 0, crouchT = 0;
    if (dead) {
      poseT = 0.2;
    } else if (isJet) {
      poseT = 0.28 + Math.sin(timeSec * 9) * 0.05;
      bobT = Math.sin(timeSec * 12) * 1.6;
      leanT = Math.max(-0.28, Math.min(0.28, vx * 0.0011)) * (facingLeft ? -1 : 1);
    } else if (!grounded) {
      poseT = (player.vy || 0) < 0 ? 0.55 : -0.25;
      leanT = Math.max(-0.15, Math.min(0.15, vx * 0.0006)) * (facingLeft ? -1 : 1);
    } else if (anim === 'CROUCH' || player.crouching) {
      crouchT = 7; leanT = 0.12;
    } else if (anim === 'VICTORY_POSE') {
      bobT = -Math.abs(Math.sin(timeSec * 8)) * 6;
    } else if (anim === 'DEFEAT_POSE') {
      crouchT = 8; leanT = 0.25;
    } else if (!moving) {
      bobT = Math.sin(timeSec * 3.4 + (player.id ? String(player.id).length : 0)) * 1.2; // breathing
    }
    if (moving) {
      bobT += -Math.abs(Math.sin(av.phase)) * (1.4 + speed / 90);
      leanT += Math.min(0.16, speed / 1300) * (Math.sign(vx) === (facingLeft ? -1 : 1) ? 1 : -0.6);
    }
    av.pose += (poseT - av.pose) * ease(10);
    av.bob += (bobT - av.bob) * ease(18);
    av.lean += (leanT - av.lean) * ease(9);
    av.crouch += (crouchT - av.crouch) * ease(16);

    // landing squash & air tracking
    if (!grounded) av.airVy = player.vy || 0;
    if (grounded && !av.wasGround && av.airVy > 140) av.squash = Math.min(1, av.airVy / 520);
    av.wasGround = grounded;
    av.squash *= Math.exp(-11 * dtA);

    // hit flinch
    const hitNow = (player.hitFlashTimer || 0) > 0;
    if (hitNow && !av.hitPrev) av.flinch = 1;
    av.hitPrev = hitNow;
    av.flinch *= Math.exp(-9 * dtA);

    // turning: body flips through a quick squash instead of snapping
    av.faceS += ((facingLeft ? -1 : 1) - av.faceS) * ease(26);
    const faceScale = Math.abs(av.faceS) < 0.18 ? (av.faceS < 0 ? -0.18 : 0.18) : av.faceS;

    // death fall & respawn pop
    if (dead) { av.deadT += dtA; av.wasDead = true; }
    else { if (av.wasDead) { av.spawnPop = 1; av.wasDead = false; } av.deadT = 0; }
    av.spawnPop *= Math.exp(-7 * dtA);

    const bodyBobY = av.bob;
    const torsoLean = av.lean - av.flinch * 0.2;
    const legSwing = av.walkW * Math.sin(av.phase) * av.amp + (1 - av.walkW) * av.pose;
    const crouchOffset = av.crouch;

    // ground contact shadow
    if (!isPreview && grounded && !dead) {
      ctx.save();
      ctx.globalAlpha = 0.22;
      ctx.fillStyle = '#020617';
      ctx.beginPath();
      ctx.ellipse(0, PLAYER_FEET_Y, 15 + av.squash * 4, 3.6, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    if (dead) {
      const fallK = Math.min(1, av.deadT * 3.4);
      const fall = fallK * fallK * (3 - 2 * fallK);
      ctx.translate(0, fall * 12);
      ctx.rotate((facingLeft ? -1 : 1) * fall * Math.PI / 2.1);
      ctx.globalAlpha = av.deadT > 2.0 ? Math.max(0.25, 0.85 - (av.deadT - 2.0)) : 0.9;
    } else if (anim === 'RESPAWN') {
      ctx.globalAlpha = 0.65 + 0.35 * Math.sin(timeSec * 18);
    }
    if (av.spawnPop > 0.01 || av.squash > 0.01) {
      const sx = 1 + av.squash * 0.16 - av.spawnPop * 0.2;
      const sy = 1 - av.squash * 0.2 + av.spawnPop * 0.25;
      ctx.translate(0, PLAYER_FEET_Y);
      ctx.scale(sx, sy);
      ctx.translate(0, -PLAYER_FEET_Y);
    }

    // Damage hit flash
    const hitFlash = player.hitFlashTimer > 0 || anim === 'DAMAGE_HIT';

    // Active Shield Aura
    if ((player.shield || 0) > 0 && player.hp > 0) {
      ctx.save();
      ctx.beginPath();
      ctx.arc(0, -4, 34, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(56, 189, 248, 0.55)';
      ctx.lineWidth = 2.5;
      ctx.stroke();
      ctx.fillStyle = 'rgba(56, 189, 248, 0.10)';
      ctx.fill();
      ctx.restore();
    }

    // Damage Boost Aura
    if ((player.damageBoostTimer || 0) > 0) {
      ctx.save();
      ctx.beginPath();
      ctx.arc(0, -4, 31, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(244, 63, 94, 0.65)';
      ctx.lineWidth = 2;
      ctx.setLineDash([5, 4]);
      ctx.stroke();
      ctx.restore();
    }

    ctx.save();
    ctx.scale(faceScale, 1);
    ctx.translate(0, bodyBobY + crouchOffset);
    ctx.rotate(torsoLean);

    // 1. JETPACK BACKPACK & TWIN THRUSTER FLAMES
    ctx.save();
    ctx.translate(-13, -10);
    ctx.fillStyle = jetpack.color || '#334155';
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 2;
    roundRect(ctx, -6, -12, 11, 24, 4, true, true);
    // Fuel level gauge slit on pack
    const fuelPct = Math.max(0, Math.min(1, (player.fuel != null ? player.fuel : 100) / (player.maxFuel || 100)));
    ctx.fillStyle = '#0F172A';
    ctx.fillRect(-3.5, -8, 4, 14);
    ctx.fillStyle = fuelPct > 0.3 ? '#38BDF8' : '#F59E0B';
    ctx.fillRect(-3.5, 6 - 14 * fuelPct, 4, 14 * fuelPct);
    // Twin Thruster Nozzles
    ctx.fillStyle = '#1E293B';
    ctx.fillRect(-6, 11, 4.5, 5);
    ctx.fillRect(-0.5, 11, 4.5, 5);

    // Twin Plasma Thruster Flames
    if (
      player.jetpacking ||
      anim === 'JETPACK_ACTIVATE' ||
      anim === 'JETPACK_HOVER' ||
      anim === 'JETPACK_FLY_UP'
    ) {
      const flicker = Math.sin(timeSec * 58) * 3.5 + Math.cos(timeSec * 37) * 2.5;
      const flameLen = (player.jetpacking ? 22 : 14) + flicker;
      [-3.8, 1.8].forEach(function (nx) {
        const grad = ctx.createLinearGradient(nx, 15, nx, 15 + flameLen);
        grad.addColorStop(0, '#FFFFFF');
        grad.addColorStop(0.35, jetpack.flame || '#38BDF8');
        grad.addColorStop(0.75, '#F97316');
        grad.addColorStop(1, 'rgba(249, 115, 22, 0)');
        ctx.fillStyle = grad;
        ctx.beginPath();
        ctx.moveTo(nx - 3.2, 15);
        ctx.lineTo(nx + 3.2, 15);
        ctx.lineTo(nx, 15 + flameLen);
        ctx.closePath();
        ctx.fill();
      });
    }
    ctx.restore();

    // 2. LEGS & COMBAT BOOTS
    drawLeg(ctx, -4, 10 - crouchOffset * 0.4, -legSwing, outfit.secondary || '#14532D', boots.color || '#0F172A');
    drawLeg(ctx, 4, 10 - crouchOffset * 0.4, legSwing, outfit.primary || '#15803D', boots.color || '#0F172A');

    // 3. TORSO, UNIFORM, VEST & BELT
    ctx.save();
    ctx.fillStyle = hitFlash ? '#FFFFFF' : (outfit.primary || '#15803D');
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 2;
    roundRect(ctx, -11, -14, 22, 25, 6, true, true);

    // Tactical Vest / Armor Plate
    ctx.fillStyle = hitFlash ? '#FCA5A5' : (vest.color || '#1E293B');
    roundRect(ctx, -10, -11, 20, 17, 4, true, true);

    // Ammo Pouches & Belt
    ctx.fillStyle = '#0F172A';
    ctx.fillRect(-11, 6, 22, 4);
    ctx.fillStyle = '#D97706';
    ctx.fillRect(-3, 6, 6, 4);

    // Shoulder Bandolier / Pauldron
    if (app.shoulderAccessory === 'bandolier_shells') {
      ctx.strokeStyle = '#F59E0B';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.moveTo(-9, -12);
      ctx.lineTo(9, 5);
      ctx.stroke();
    } else if (app.shoulderAccessory === 'pauldron_armor') {
      ctx.fillStyle = helmet.accent || '#10B981';
      roundRect(ctx, -13, -14, 9, 8, 3, true, true);
    }
    ctx.restore();

    // 4. HEAD — Mini Militia–style big doodle head: expressive eyes & brows, Hasi / Rag mouths,
    //    Gof (mustache), Dari (beard), Chul (hair) layered correctly, helmet sits ON TOP (never hides face)
    ctx.save();
    ctx.translate(0, -27);
    drawMiliHead(ctx, {
      app: app,
      skinHex: hitFlash ? '#FFFFFF' : (skin.hex || '#F1C27D'),
      hairCol: hairCol,
      helmet: helmet,
      glasses: glasses,
      team: player.team,
      timeSec: timeSec,
      speed: speed,
      seed: player.x || 0,
      dead: dead,
      blinkSeed: (player.id ? String(player.id).length * 1.7 : 0) + (player.name ? player.name.length : 0)
    });
    ctx.restore();

    ctx.restore(); // End facing-flipped torso/head transform

    // 5. AIMING ARMS, HANDS & EQUIPPED WEAPON (Full 360-degree rotation)
    const weapon = window.StrikeArsenal.getWeapon(player.weaponId || 'ar_strike');
    ctx.save();
    ctx.translate(0, -6 + bodyBobY + crouchOffset);

    let effectiveAngle = aimAngle;
    let recoilBackPx = 0;
    // Smooth weapon kick + slide back on shoot
    if (anim === 'SHOOT' || anim === 'RECOIL' || (player.recoilKick || 0) > 0) {
      const rk = player.recoilKick || 0.08;
      effectiveAngle += rk * (facingLeft ? 1 : -1);
      recoilBackPx = Math.min(5.5, rk * 36);
    } else if (anim === 'RELOAD') {
      effectiveAngle += Math.sin(timeSec * 16) * 0.25;
    }

    ctx.rotate(effectiveAngle);
    if (facingLeft) {
      ctx.scale(1, -1);
    }
    if (recoilBackPx > 0) {
      ctx.translate(-recoilBackPx, 0);
    }

    // Sniper / Tactical Laser Sight (clipped to raycast impact length when available)
    if (weapon.laserSight && player.hp > 0 && !isPreview) {
      const laserDist = Math.max(36, Math.min(720, player.laserLen || 460));
      const lCol = weapon.laserColor || '#EF4444';
      ctx.save();
      ctx.strokeStyle = lCol;
      ctx.globalAlpha = player.scoped ? 0.85 : 0.45;
      ctx.lineWidth = player.scoped ? 1.8 : 1.25;
      ctx.setLineDash(player.scoped ? [] : [7, 4]);
      ctx.beginPath();
      ctx.moveTo(28, -2);
      ctx.lineTo(laserDist, -2);
      ctx.stroke();
      // Glowing laser target dot at wall/enemy contact
      ctx.setLineDash([]);
      ctx.fillStyle = lCol;
      ctx.globalAlpha = 0.95;
      ctx.beginPath();
      ctx.arc(laserDist, -2, player.scoped ? 3.5 : 2.3, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    // Detailed Colorful Mini Militia Weapon Silhouette + Hands
    drawWeaponSprite(ctx, weapon, gloves.color || '#0F172A', outfit.primary || '#15803D', timeSec);

    // Muzzle Flash
    if ((player.muzzleFlashTimer || 0) > 0 && !weapon.isMelee) {
      const mOff = getMuzzleOffset(weapon);
      ctx.save();
      ctx.translate(mOff, -2);
      ctx.fillStyle = weapon.tracerColor || '#FDE047';
      ctx.beginPath();
      ctx.moveTo(0, -6.5);
      ctx.lineTo(18 + Math.random() * 10, 0);
      ctx.lineTo(0, 6.5);
      ctx.closePath();
      ctx.fill();
      ctx.fillStyle = '#FFFFFF';
      ctx.beginPath();
      ctx.moveTo(0, -3);
      ctx.lineTo(10, 0);
      ctx.lineTo(0, 3);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    }

    ctx.restore(); // End weapon aim transform

    // 6. OVERHEAD NAMEPLATE, HEALTH BAR, SHIELD BAR & LIVE VOICE RING
    if (!isPreview) {
      ctx.save();
      ctx.translate(0, -52);

      // Agora Voice Speaking Indicator Ring
      if (player.isSpeaking) {
        ctx.fillStyle = '#10B981';
        ctx.beginPath();
        ctx.arc(0, -16, 6 + Math.sin(timeSec * 16) * 1.5, 0, Math.PI * 2);
        ctx.fill();
        ctx.font = 'bold 9px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('🔊', 0, -13);
      }

      // Player Name & Team Tag
      ctx.font = 'bold 11px sans-serif';
      ctx.textAlign = 'center';
      const teamColor = player.team === 1
        ? '#F87171'
        : player.team === 2
          ? '#60A5FA'
          : player.isLocal
            ? '#34D399'
            : '#FDE047';
      ctx.fillStyle = 'rgba(15, 23, 42, 0.78)';
      roundRect(ctx, -42, -10, 84, 22, 5, true, false);

      ctx.fillStyle = teamColor;
      const cleanName = (player.name || 'Soldier').substring(0, 10);
      ctx.fillText(cleanName, 7, 1);
      // Mini Militia rank insignia beside the name
      drawRankInsignia(ctx, player.rankLevel || 1, -32, -2, 13);

      // Health Bar
      const hpRatio = Math.max(0, Math.min(1, (player.hp || 0) / 100));
      ctx.fillStyle = '#1E293B';
      ctx.fillRect(-26, 4, 52, 4.5);
      ctx.fillStyle = hpRatio > 0.5 ? '#22C55E' : hpRatio > 0.25 ? '#F59E0B' : '#EF4444';
      ctx.fillRect(-26, 4, 52 * hpRatio, 4.5);

      // Shield Bar
      if ((player.shield || 0) > 0) {
        const shRatio = Math.max(0, Math.min(1, player.shield / 100));
        ctx.fillStyle = '#38BDF8';
        ctx.fillRect(-26, 9, 52 * shRatio, 2.5);
      }

      // Reloading status badge + progress bar
      if (anim === 'RELOAD') {
        ctx.fillStyle = 'rgba(15, 23, 42, 0.85)';
        roundRect(ctx, -26, -20, 52, 8, 4, true, false);
        const relProg = Math.max(0.08, Math.min(1, 1 - ((player.reloadTimerMs || 0) / 1400)));
        ctx.fillStyle = '#FACC15';
        roundRect(ctx, -25, -19, 50 * relProg, 6, 3, true, false);
        ctx.fillStyle = '#FEF08A';
        ctx.font = 'bold 8px sans-serif';
        ctx.fillText('RELOAD', 0, -23);
      }

      ctx.restore();
    }

    ctx.restore();
  }

  // ─────────────────────────────────────────────────────────────────────────────
  // Mini Militia–style doodle head (drawn facing +X; caller handles the flip)
  // ─────────────────────────────────────────────────────────────────────────────
  function shade(hex, amt) {
    const h = (hex || '#000000').replace('#', '');
    const n = parseInt(h.length === 3 ? h.split('').map(function (c) { return c + c; }).join('') : h, 16) || 0;
    let r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
    r = Math.max(0, Math.min(255, Math.round(r + amt * 255)));
    g = Math.max(0, Math.min(255, Math.round(g + amt * 255)));
    b = Math.max(0, Math.min(255, Math.round(b + amt * 255)));
    return 'rgb(' + r + ',' + g + ',' + b + ')';
  }

  function drawMiliHead(ctx, o) {
    const app = o.app || {};
    const R = app.headShape === 'compact_scout' ? 14 : 15.5;
    const OUT = '#0B1220';
    const face = app.faceType || 'face_hasi';
    const hairStyle = app.hairStyle || 'chul_crew';
    const hasHelmet = app.helmetType && app.helmetType !== 'none';
    const hairCol = o.hairCol || '#1E293B';
    const t = o.timeSec || 0;

    // --- Back hair volume (behind skull) ---
    ctx.fillStyle = hairCol;
    ctx.strokeStyle = OUT;
    ctx.lineWidth = 2;
    if (!hasHelmet && hairStyle === 'chul_afro') {
      ctx.beginPath();
      ctx.arc(-2, -5, R + 6, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
    }

    // --- Skull with soft shading ---
    const g = ctx.createRadialGradient(4, -6, 2, 0, 0, R + 2);
    g.addColorStop(0, shade(o.skinHex, 0.10));
    g.addColorStop(0.7, o.skinHex);
    g.addColorStop(1, shade(o.skinHex, -0.12));
    ctx.fillStyle = g;
    ctx.lineWidth = 2.4;
    ctx.beginPath();
    ctx.ellipse(0, 0, R, R * 0.96, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
    // Ear (back side)
    ctx.fillStyle = shade(o.skinHex, -0.06);
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.ellipse(-R * 0.62, 1.5, 3.2, 4.2, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    // --- Beard (Dari) wraps the jaw, drawn before mouth/mustache ---
    const dari = app.beardStyle || 'dari_clean';
    if (dari !== 'dari_clean') {
      ctx.save();
      ctx.beginPath();
      ctx.ellipse(0, 0, R - 0.6, R * 0.96 - 0.6, 0, 0, Math.PI * 2);
      ctx.clip();
      if (dari === 'dari_stubble') {
        ctx.fillStyle = 'rgba(30,41,59,0.28)';
        ctx.beginPath();
        ctx.ellipse(3, 8.5, R * 0.95, 7.5, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = 'rgba(15,23,42,0.45)';
        for (let i = 0; i < 18; i++) {
          const a = (i / 18) * Math.PI;
          ctx.fillRect(3 + Math.cos(a) * 10 - 0.5, 7 + Math.sin(a) * 5, 1, 1);
        }
      } else {
        ctx.fillStyle = hairCol;
        ctx.beginPath();
        if (dari === 'dari_goatee') {
          ctx.ellipse(8, 11, 4.2, 4.8, 0, 0, Math.PI * 2);
        } else if (dari === 'dari_spartan') {
          ctx.moveTo(-R * 0.55, 0);
          ctx.quadraticCurveTo(-4, 12, 6, R + 6);
          ctx.quadraticCurveTo(R * 0.9, 10, R, 2);
          ctx.lineTo(R, 6);
          ctx.closePath();
        } else { // dari_full
          ctx.moveTo(-R * 0.62, -1);
          ctx.quadraticCurveTo(-6, 15, 6, R + 2);
          ctx.quadraticCurveTo(R * 0.95, 12, R, 2);
          ctx.lineTo(R, 7);
          ctx.closePath();
        }
        ctx.fill();
        // hair texture strokes
        ctx.strokeStyle = 'rgba(255,255,255,0.18)';
        ctx.lineWidth = 1;
        for (let i = 0; i < 4; i++) {
          ctx.beginPath();
          ctx.moveTo(1 + i * 3, 9 + (i % 2));
          ctx.lineTo(2 + i * 3, 12.5 + (i % 2));
          ctx.stroke();
        }
      }
      ctx.restore();
      if (dari === 'dari_spartan' || dari === 'dari_full') {
        ctx.strokeStyle = OUT;
        ctx.lineWidth = 1.6;
        ctx.beginPath();
        ctx.moveTo(-R * 0.55, 6);
        ctx.quadraticCurveTo(-3, dari === 'dari_spartan' ? R + 4 : R + 1, 7, dari === 'dari_spartan' ? R + 5.5 : R + 1.5);
        ctx.stroke();
      }
    }

    // --- Eyes (big doodle eyes, two visible in 3/4 view) ---
    const blinkPhase = (t * 0.55 + (o.blinkSeed || 0) * 0.13) % 4;
    const blinking = !o.dead && blinkPhase > 3.86;
    const eyeY = -2.2;
    const eyes = [{ x: 3.2, r: 3.7 }, { x: 10.6, r: 3.3 }];
    if (o.dead) {
      ctx.strokeStyle = OUT;
      ctx.lineWidth = 1.8;
      eyes.forEach(function (e) {
        ctx.beginPath();
        ctx.moveTo(e.x - 2.4, eyeY - 2.4); ctx.lineTo(e.x + 2.4, eyeY + 2.4);
        ctx.moveTo(e.x + 2.4, eyeY - 2.4); ctx.lineTo(e.x - 2.4, eyeY + 2.4);
        ctx.stroke();
      });
    } else {
      eyes.forEach(function (e) {
        ctx.fillStyle = '#FFFFFF';
        ctx.strokeStyle = OUT;
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.ellipse(e.x, eyeY, e.r * 0.82, blinking ? 0.6 : e.r, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        if (!blinking) {
          const angry = face === 'face_rag';
          ctx.fillStyle = angry ? '#7F1D1D' : '#0B1220';
          ctx.beginPath();
          ctx.arc(e.x + 1.1, eyeY + (face === 'face_focus' ? 0 : 0.4), e.r * (face === 'face_focus' ? 0.42 : 0.5), 0, Math.PI * 2);
          ctx.fill();
          ctx.fillStyle = '#FFFFFF';
          ctx.beginPath();
          ctx.arc(e.x + 1.8, eyeY - 0.8, 0.8, 0, Math.PI * 2);
          ctx.fill();
          if (angry) { // rage: top lid cut
            ctx.fillStyle = o.skinHex;
            ctx.beginPath();
            ctx.moveTo(e.x - e.r, eyeY - e.r - 1);
            ctx.lineTo(e.x + e.r, eyeY - e.r - 1);
            ctx.lineTo(e.x + e.r, eyeY - 0.6);
            ctx.closePath();
            ctx.fill();
          }
        }
      });
    }

    // --- Brows per expression ---
    ctx.strokeStyle = shade(hairCol, -0.1);
    ctx.lineCap = 'round';
    ctx.lineWidth = 2.1;
    ctx.beginPath();
    if (face === 'face_rag') {
      ctx.moveTo(0, -8.2); ctx.lineTo(6.2, -5.6);
      ctx.moveTo(8.2, -5.4); ctx.lineTo(13.6, -8.4);
    } else if (face === 'face_hasi') {
      ctx.moveTo(0.4, -7.4); ctx.quadraticCurveTo(3.2, -9.6, 6, -7.6);
      ctx.moveTo(8.4, -7.4); ctx.quadraticCurveTo(10.8, -9.4, 13.2, -7.3);
    } else if (face === 'face_smirk') {
      ctx.moveTo(0.5, -7.2); ctx.lineTo(5.8, -7.0);
      ctx.moveTo(8.2, -8.6); ctx.quadraticCurveTo(10.8, -10, 13.4, -8.2);
    } else { // focus / grit / scar
      ctx.moveTo(0.3, -7.0); ctx.lineTo(6, -6.4);
      ctx.moveTo(8.4, -6.4); ctx.lineTo(13.4, -7.0);
    }
    ctx.stroke();

    // --- Nose ---
    ctx.fillStyle = shade(o.skinHex, -0.1);
    ctx.strokeStyle = OUT;
    ctx.lineWidth = 1.2;
    ctx.beginPath();
    ctx.ellipse(R - 0.8, 2.6, 2.6, 2.1, 0, -Math.PI * 0.5, Math.PI * 0.75);
    ctx.fill();
    ctx.stroke();

    // --- Mouth per expression (Hasi / Rag / Smirk / Focus) ---
    const mx = 7.5, my = 8.4;
    ctx.lineWidth = 1.6;
    ctx.strokeStyle = OUT;
    if (o.dead) {
      ctx.beginPath(); ctx.moveTo(mx - 3, my); ctx.lineTo(mx + 3, my); ctx.stroke();
    } else if (face === 'face_hasi') {
      ctx.fillStyle = '#7F1D1D';
      ctx.beginPath();
      ctx.moveTo(mx - 4.6, my - 1);
      ctx.quadraticCurveTo(mx, my + 6.4, mx + 4.6, my - 1.2);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(mx - 3.4, my - 0.9, 6.8, 1.7);
      ctx.fillStyle = '#FB7185';
      ctx.beginPath();
      ctx.ellipse(mx + 0.4, my + 2.6, 1.8, 1, 0, 0, Math.PI * 2);
      ctx.fill();
      // blush
      ctx.fillStyle = 'rgba(244,114,182,0.35)';
      ctx.beginPath();
      ctx.ellipse(13, 4.6, 2.4, 1.4, 0, 0, Math.PI * 2);
      ctx.fill();
    } else if (face === 'face_rag') {
      ctx.fillStyle = '#FFFFFF';
      ctx.beginPath();
      ctx.moveTo(mx - 4.4, my + 2.4);
      ctx.quadraticCurveTo(mx, my - 2.4, mx + 4.4, my + 2.4);
      ctx.lineTo(mx + 4.4, my + 3.4);
      ctx.lineTo(mx - 4.4, my + 3.4);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      ctx.beginPath();
      for (let k = -3; k <= 3; k += 2) { ctx.moveTo(mx + k, my + 0.6); ctx.lineTo(mx + k, my + 3.3); }
      ctx.lineWidth = 0.8;
      ctx.stroke();
      // anger vein
      ctx.strokeStyle = '#DC2626';
      ctx.lineWidth = 1.2;
      ctx.beginPath();
      ctx.moveTo(-6, -9); ctx.lineTo(-4, -7.4); ctx.moveTo(-4, -9.4); ctx.lineTo(-6.2, -7.2);
      ctx.stroke();
    } else if (face === 'face_smirk') {
      ctx.beginPath();
      ctx.moveTo(mx - 3.6, my + 1);
      ctx.quadraticCurveTo(mx + 1, my + 2.2, mx + 4.4, my - 1.4);
      ctx.stroke();
    } else {
      ctx.beginPath();
      ctx.moveTo(mx - 3.4, my + 0.8);
      ctx.lineTo(mx + 3.6, my + 0.4);
      ctx.stroke();
    }
    if (face === 'veteran_scar') {
      ctx.strokeStyle = '#B91C1C';
      ctx.lineWidth = 1.3;
      ctx.beginPath();
      ctx.moveTo(9.5, -9); ctx.lineTo(12.5, 2.5);
      ctx.moveTo(10, -6.5); ctx.lineTo(12, -6.9);
      ctx.moveTo(10.7, -3.5); ctx.lineTo(12.7, -3.9);
      ctx.stroke();
    }

    // --- Mustache (Gof) ---
    const gof = app.mustacheStyle || 'gof_none';
    if (gof !== 'gof_none') {
      ctx.fillStyle = hairCol;
      ctx.strokeStyle = OUT;
      ctx.lineWidth = 1.1;
      ctx.beginPath();
      if (gof === 'gof_pencil') {
        ctx.moveTo(mx - 4.2, my - 1.9);
        ctx.quadraticCurveTo(mx, my - 3.6, mx + 4.6, my - 2.1);
        ctx.lineTo(mx + 4.6, my - 1.2);
        ctx.quadraticCurveTo(mx, my - 2.5, mx - 4.2, my - 1.1);
        ctx.closePath();
      } else if (gof === 'gof_handlebar') {
        ctx.moveTo(mx, my - 3.4);
        ctx.quadraticCurveTo(mx + 5, my - 4.4, mx + 6.6, my - 1);
        ctx.quadraticCurveTo(mx + 8.4, my - 4.6, mx + 7.6, my - 5.6);
        ctx.quadraticCurveTo(mx + 6.4, my - 1.8, mx, my - 1.2);
        ctx.quadraticCurveTo(mx - 6.4, my - 1.8, mx - 7.6, my - 5.6);
        ctx.quadraticCurveTo(mx - 8.4, my - 4.6, mx - 6.6, my - 1);
        ctx.quadraticCurveTo(mx - 5, my - 4.4, mx, my - 3.4);
      } else if (gof === 'gof_walrus') {
        ctx.moveTo(mx - 6, my - 3.8);
        ctx.quadraticCurveTo(mx, my - 6.2, mx + 6.2, my - 3.8);
        ctx.quadraticCurveTo(mx + 6.4, my + 1.6, mx + 4.2, my + 1.8);
        ctx.lineTo(mx - 4.2, my + 1.8);
        ctx.quadraticCurveTo(mx - 6.4, my + 1.6, mx - 6, my - 3.8);
      } else { // gof_military chevron
        ctx.moveTo(mx - 5, my - 1.2);
        ctx.lineTo(mx, my - 4.2);
        ctx.lineTo(mx + 5.2, my - 1.2);
        ctx.lineTo(mx + 4.4, my - 0.2);
        ctx.lineTo(mx, my - 2.6);
        ctx.lineTo(mx - 4.2, my - 0.2);
        ctx.closePath();
      }
      ctx.fill();
      ctx.stroke();
    }

    // --- Eyewear ---
    if (app.glassesStyle && app.glassesStyle !== 'none' && o.glasses && o.glasses.color) {
      ctx.fillStyle = o.glasses.color;
      ctx.strokeStyle = OUT;
      ctx.lineWidth = 1.4;
      roundRect(ctx, -0.6, -5.8, 15.6, 7.2, 3, true, true);
      ctx.fillStyle = 'rgba(255,255,255,0.5)';
      ctx.fillRect(1.4, -4.6, 4.5, 1.6);
      ctx.fillRect(9.2, -4.6, 3.5, 1.6);
      ctx.strokeStyle = OUT;
      ctx.beginPath(); ctx.moveTo(-0.6, -2.5); ctx.lineTo(-R * 0.6, -1.5); ctx.stroke();
    }

    // --- Hair (Chul) on top of skull ---
    if (!hasHelmet) {
      ctx.fillStyle = hairCol;
      ctx.strokeStyle = OUT;
      ctx.lineWidth = 1.8;
      const hs = hairStyle;
      ctx.beginPath();
      if (hs === 'chul_spiky' || hs === 'spiky_brown') {
        ctx.moveTo(-R - 1, 0);
        ctx.lineTo(-R - 4, -8); ctx.lineTo(-R * 0.6, -9);
        ctx.lineTo(-R * 0.55, -R - 6); ctx.lineTo(-2, -R + 1);
        ctx.lineTo(2, -R - 8); ctx.lineTo(5, -R + 1);
        ctx.lineTo(R * 0.7, -R - 4); ctx.lineTo(R * 0.6, -8);
        ctx.lineTo(R + 3, -9); ctx.lineTo(R * 0.85, -5);
        ctx.quadraticCurveTo(0, -9, -R * 0.5, -4);
        ctx.lineTo(-R * 0.7, 2);
        ctx.closePath();
      } else if (hs === 'chul_mohawk' || hs === 'mohawk_crimson') {
        ctx.moveTo(-6, -R + 1);
        for (let k = 0; k < 5; k++) {
          ctx.lineTo(-6 + k * 3.4, -R - 9 + (k % 2) * 3);
          ctx.lineTo(-4.3 + k * 3.4, -R + 0.5);
        }
        ctx.closePath();
        ctx.fill(); ctx.stroke();
        // shaved sides
        ctx.fillStyle = 'rgba(30,41,59,0.22)';
        ctx.beginPath();
        ctx.arc(0, -2, R - 1, Math.PI * 1.05, Math.PI * 1.95);
        ctx.arc(0, -2, R - 5, Math.PI * 1.95, Math.PI * 1.05, true);
        ctx.closePath();
      } else if (hs === 'chul_afro') {
        ctx.arc(-1, -7, R + 2.5, Math.PI * 0.95, Math.PI * 2.08);
        ctx.quadraticCurveTo(R * 0.6, -6, R * 0.2, -7);
        ctx.quadraticCurveTo(-4, -5, -R * 0.75, 1);
        ctx.closePath();
      } else if (hs === 'chul_sidepart' || hs === 'blonde_ace') {
        ctx.moveTo(-R - 0.5, 2);
        ctx.arc(0, -1, R + 1.2, Math.PI * 0.96, Math.PI * 1.9);
        ctx.quadraticCurveTo(R + 2, -6, R * 0.9, -4);
        ctx.quadraticCurveTo(4, -12, -2, -8);
        ctx.quadraticCurveTo(-8, -5, -R * 0.72, 2);
        ctx.closePath();
      } else if (hs === 'chul_bald') {
        // no hair, just a sheen
        ctx.closePath();
      } else if (hs === 'silver_ghost') {
        ctx.moveTo(-R - 0.5, 3);
        ctx.arc(0, -1, R + 1.4, Math.PI * 0.94, Math.PI * 1.98);
        ctx.lineTo(R * 0.4, -10);
        ctx.lineTo(R * 0.2, -6);
        ctx.lineTo(-2, -9);
        ctx.lineTo(-5, -5);
        ctx.quadraticCurveTo(-9, -3, -R * 0.72, 3);
        ctx.closePath();
      } else { // crew / buzz
        ctx.moveTo(-R - 0.3, 1);
        ctx.arc(0, -1.5, R + 0.9, Math.PI * 0.97, Math.PI * 1.96);
        ctx.quadraticCurveTo(R * 0.4, -9.5, -R * 0.2, -8.4);
        ctx.quadraticCurveTo(-R * 0.6, -6, -R * 0.68, 1);
        ctx.closePath();
      }
      ctx.fill();
      if (hs !== 'chul_bald') ctx.stroke();
      // Sheen
      ctx.fillStyle = 'rgba(255,255,255,0.22)';
      ctx.beginPath();
      ctx.ellipse(-2, -R + 2.5, 4.5, 1.6, -0.3, 0, Math.PI * 2);
      ctx.fill();
    } else {
      // --- Helmet / beret sits on top, rim above the brows ---
      const hc = (o.helmet && o.helmet.color) || '#334155';
      const ac = (o.helmet && o.helmet.accent) || '#10B981';
      ctx.strokeStyle = OUT;
      ctx.lineWidth = 2;
      if (app.helmetType === 'beret_red') {
        ctx.fillStyle = hc;
        ctx.beginPath();
        ctx.ellipse(-2, -R + 3, R + 3, 7.5, -0.18, 0, Math.PI * 2);
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = ac;
        ctx.beginPath(); ctx.arc(7, -R + 2, 2.6, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
      } else {
        const hg = ctx.createLinearGradient(0, -R - 6, 0, -4);
        hg.addColorStop(0, shade(hc, 0.14));
        hg.addColorStop(1, shade(hc, -0.08));
        ctx.fillStyle = hg;
        ctx.beginPath();
        ctx.moveTo(-R - 2.5, -4.5);
        ctx.quadraticCurveTo(-R - 2, -R - 6.5, 0, -R - 6.5);
        ctx.quadraticCurveTo(R + 2.5, -R - 6.5, R + 3.5, -6.5);
        ctx.lineTo(R + 5, -5);
        ctx.lineTo(-R - 2.5, -4.5);
        ctx.closePath();
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = ac;
        ctx.fillRect(-R + 1, -11.5, R * 2 - 2, 3);
        ctx.strokeRect(-R + 1, -11.5, R * 2 - 2, 3);
        // chin strap
        ctx.strokeStyle = 'rgba(15,23,42,0.75)';
        ctx.lineWidth = 1.2;
        ctx.beginPath(); ctx.moveTo(-R * 0.55, -4); ctx.quadraticCurveTo(-4, 9, 4, 12); ctx.stroke();
        if (app.headAccessory === 'nvg_quad') {
          ctx.fillStyle = '#0F172A';
          ctx.fillRect(R - 4, -R - 3, 8, 6);
          ctx.fillStyle = '#10B981';
          ctx.beginPath(); ctx.arc(R + 3, -R, 2, 0, Math.PI * 2); ctx.fill();
        }
      }
    }

    // --- Team headband (team modes only) — instantly readable friend / foe colour ---
    if (o.team === 1 || o.team === 2) {
      const bandColor = o.team === 1 ? '#EF4444' : '#3B82F6';
      const windWave = Math.sin(t * 14 + (o.seed || 0) * 0.05) * (2.5 + Math.min(4, (o.speed || 0) * 0.015));
      ctx.fillStyle = bandColor;
      ctx.strokeStyle = OUT;
      ctx.lineWidth = 1.3;
      const by = hasHelmet ? -6.5 : -9.5;
      ctx.fillRect(-R + 0.5, by, R * 2 - 1, 3.2);
      ctx.beginPath();
      ctx.moveTo(-R + 1, by + 1.5);
      ctx.quadraticCurveTo(-R - 7, by + windWave, -R - 13, by + 3 + windWave * 1.4);
      ctx.lineTo(-R - 11, by + 6 + windWave * 1.2);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }
    ctx.lineCap = 'butt';
  }

  // ── Mini Militia–style rank insignia (chevrons → bars → leaves → stars) ──
  function drawRankInsignia(ctx, level, cx, cy, size) {
    const lv = Math.max(1, Math.min(22, level | 0));
    const s = (size || 18) / 18;
    ctx.save();
    ctx.translate(cx, cy);
    ctx.scale(s, s);
    // shield plate
    const tierColor = lv <= 4 ? '#64748B' : lv <= 12 ? '#B45309' : lv <= 18 ? '#1D4ED8' : '#7C3AED';
    const grd = ctx.createLinearGradient(0, -10, 0, 10);
    grd.addColorStop(0, shade(tierColor, 0.18));
    grd.addColorStop(1, shade(tierColor, -0.12));
    ctx.fillStyle = grd;
    ctx.strokeStyle = '#0B1220';
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.moveTo(-9, -9); ctx.lineTo(9, -9); ctx.lineTo(9, 3);
    ctx.quadraticCurveTo(9, 9, 0, 11); ctx.quadraticCurveTo(-9, 9, -9, 3);
    ctx.closePath();
    ctx.fill(); ctx.stroke();
    ctx.fillStyle = '#FDE047';
    ctx.strokeStyle = '#78350F';
    ctx.lineWidth = 0.8;
    function chevron(y) {
      ctx.beginPath();
      ctx.moveTo(-6, y + 2); ctx.lineTo(0, y - 2); ctx.lineTo(6, y + 2);
      ctx.lineTo(6, y + 4.2); ctx.lineTo(0, y + 0.2); ctx.lineTo(-6, y + 4.2);
      ctx.closePath(); ctx.fill(); ctx.stroke();
    }
    function star(x, y, r) {
      ctx.beginPath();
      for (let i = 0; i < 10; i++) {
        const a = -Math.PI / 2 + i * Math.PI / 5;
        const rr = i % 2 === 0 ? r : r * 0.45;
        ctx.lineTo(x + Math.cos(a) * rr, y + Math.sin(a) * rr);
      }
      ctx.closePath(); ctx.fill(); ctx.stroke();
    }
    if (lv === 1) {
      star(0, 0, 4);
    } else if (lv <= 12) {
      // 2..12 : 1..3 chevrons, + rockers (arcs) for senior NCOs
      const chev = ((lv - 2) % 3) + 1;
      for (let i = 0; i < chev; i++) chevron(-6 + i * 4);
      const rockers = Math.floor((lv - 2) / 3);
      for (let r = 0; r < rockers; r++) {
        ctx.beginPath();
        ctx.moveTo(-6, 5 + r * 2.4); ctx.quadraticCurveTo(0, 9 + r * 2.4, 6, 5 + r * 2.4);
        ctx.lineWidth = 1.6; ctx.strokeStyle = '#FDE047'; ctx.stroke();
        ctx.lineWidth = 0.8; ctx.strokeStyle = '#78350F';
      }
    } else if (lv <= 15) {
      // officers: bars
      const bars = lv - 12;
      ctx.fillStyle = lv === 13 ? '#FCD34D' : '#E2E8F0';
      for (let i = 0; i < bars; i++) {
        const x = (i - (bars - 1) / 2) * 5;
        ctx.fillRect(x - 1.6, -6, 3.2, 11); ctx.strokeRect(x - 1.6, -6, 3.2, 11);
      }
    } else if (lv <= 18) {
      // field officers: oak leaf / eagle
      ctx.fillStyle = lv === 16 ? '#FCD34D' : '#E2E8F0';
      ctx.beginPath();
      ctx.ellipse(0, 0, 4.2, 6.6, 0, 0, Math.PI * 2);
      ctx.fill(); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(0, -6); ctx.lineTo(0, 6); ctx.stroke();
      if (lv === 18) { star(-6, -5, 2.4); star(6, -5, 2.4); }
    } else {
      // generals: 1..4 stars
      const st = lv - 18;
      ctx.fillStyle = '#FDE047';
      for (let i = 0; i < st; i++) {
        const x = (i - (st - 1) / 2) * (st > 2 ? 4.4 : 6);
        star(x, st > 2 && i % 2 ? 2 : -1, st > 2 ? 2.8 : 3.6);
      }
    }
    ctx.restore();
  }

  function drawLeg(ctx, offsetX, offsetY, angle, pantColor, bootColor) {
    ctx.save();
    ctx.translate(offsetX, offsetY);
    ctx.rotate(angle);
    ctx.fillStyle = pantColor;
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 1.8;
    roundRect(ctx, -3.5, 0, 7, 13, 3, true, true);
    ctx.fillStyle = bootColor;
    roundRect(ctx, -4, 10, 9.5, 6, 2.5, true, true);
    ctx.restore();
  }

  function getMuzzleOffset(weapon) {
    const t = weapon.artType || '';
    if (t.indexOf('sniper') === 0) return 44;
    if (t === 'rpg' || t === 'minigun' || t === 'lmg' || t === 'railgun') return 38;
    if (t === 'pistol' || t === 'deagle' || t === 'dual_pistol' || t === 'revolver' || t === 'smg_uzi' || t === 'dual_uzi') return 26;
    return 34;
  }

  function drawScopeMount(ctx, weapon, x, y) {
    const sc = weapon.scope;
    if (!sc || sc.type === 'IRON') return;
    ctx.save();
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 1.1;
    if (sc.type === 'SNIPER') {
      // Classic long telescopic sniper optic with glowing front lens
      ctx.fillStyle = '#0F172A';
      ctx.fillRect(x + 2, y + 1.5, 2, 3);
      ctx.fillRect(x + 11, y + 1.5, 2, 3);
      ctx.fillStyle = '#1E293B';
      roundRect(ctx, x - 2, y - 3, 18, 4.5, 1.8, true, true);
      ctx.fillStyle = sc.reticleColor || '#38BDF8';
      ctx.fillRect(x + 14.5, y - 2.3, 2, 3.1);
    } else if (sc.type === 'ACOG') {
      ctx.fillStyle = '#1E293B';
      roundRect(ctx, x, y - 2.5, 12, 4.2, 1.5, true, true);
      ctx.fillStyle = sc.reticleColor || '#4ADE80';
      ctx.fillRect(x + 10, y - 1.8, 2, 2.6);
    } else if (sc.type === 'HOLO') {
      ctx.fillStyle = '#1E293B';
      roundRect(ctx, x + 2, y - 2.2, 8, 3.8, 1.2, true, true);
      ctx.fillStyle = sc.reticleColor || '#38BDF8';
      ctx.fillRect(x + 5, y - 1.4, 2.2, 1.8);
    } else if (sc.type === 'REDDOT') {
      ctx.fillStyle = '#1E293B';
      ctx.fillRect(x + 3, y - 1.8, 6, 3);
      ctx.fillStyle = sc.reticleColor || '#EF4444';
      ctx.fillRect(x + 5, y - 1.2, 2, 1.6);
    }
    ctx.restore();
  }

  function drawDetailedWeapon(ctx, weapon, opts) {
    if (!weapon) return;
    const scale = (opts && opts.scale) || 1;
    const timeSec = (opts && opts.timeSec) || 0;
    const art = weapon.artType || 'ar_m4';
    const body = weapon.bodyColor || weapon.color || '#334155';
    const accent = weapon.accentColor || weapon.color || '#38BDF8';
    const trim = weapon.trimColor || '#0F172A';

    ctx.save();
    if (scale !== 1) ctx.scale(scale, scale);
    ctx.strokeStyle = '#0B1120';
    ctx.lineWidth = 1.45;
    ctx.lineJoin = 'round';

    if (art === 'melee' || art === 'machete') {
      // Handle + curved cyber blade
      ctx.fillStyle = trim;
      roundRect(ctx, 4, -3, 9, 5.5, 2, true, true);
      ctx.fillStyle = body;
      ctx.beginPath();
      ctx.moveTo(13, -4.5);
      ctx.lineTo(art === 'machete' ? 35 : 28, -2.5);
      ctx.lineTo(art === 'machete' ? 32 : 24, 3.5);
      ctx.lineTo(13, 2.5);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = accent;
      ctx.fillRect(15, -3.2, art === 'machete' ? 16 : 10, 1.5);
    } else if (art === 'pistol' || art === 'deagle' || art === 'dual_pistol' || art === 'revolver') {
      const isDeagle = art === 'deagle';
      const drawSingle = function (ox, oy) {
        ctx.save();
        ctx.translate(ox, oy);
        // Grip
        ctx.fillStyle = trim;
        ctx.beginPath();
        ctx.moveTo(8, 0);
        ctx.lineTo(13, 0);
        ctx.lineTo(11, 8.5);
        ctx.lineTo(6.5, 8);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();
        // Slide / Barrel
        ctx.fillStyle = body;
        roundRect(ctx, 7, -5.2, isDeagle ? 18 : 14, isDeagle ? 5.6 : 4.6, 1.5, true, true);
        ctx.fillStyle = accent;
        ctx.fillRect(9.5, -4.2, isDeagle ? 13 : 9, 2);
        if (art === 'revolver') {
          // Revolver cylinder
          ctx.fillStyle = '#64748B';
          ctx.beginPath();
          ctx.arc(13.5, -1.5, 3.2, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
          ctx.fillStyle = '#E2E8F0';
          ctx.fillRect(16, -4.6, 10, 3);
        }
        drawScopeMount(ctx, weapon, 8, -5.5);
        ctx.restore();
      };
      if (art === 'dual_pistol') {
        drawSingle(-2, -3.5);
        drawSingle(4, 2.5);
      } else {
        drawSingle(0, 0);
      }
    } else if (art === 'smg_uzi' || art === 'dual_uzi') {
      const drawUzi = function (ox, oy) {
        ctx.save();
        ctx.translate(ox, oy);
        // Long vertical magazine through grip
        ctx.fillStyle = trim;
        ctx.fillRect(11, 0, 4.2, 11);
        ctx.strokeRect(11, 0, 4.2, 11);
        // Compact boxy receiver + stub barrel
        ctx.fillStyle = body;
        roundRect(ctx, 6, -5.5, 15, 6.2, 1.5, true, true);
        ctx.fillStyle = accent;
        ctx.fillRect(8, -4.2, 10, 2.4);
        ctx.fillStyle = '#0F172A';
        ctx.fillRect(21, -3.8, 5, 2.4);
        ctx.restore();
      };
      if (art === 'dual_uzi') {
        drawUzi(-2, -4);
        drawUzi(4, 2.5);
      } else {
        drawUzi(0, 0);
      }
    } else if (art === 'smg_mp5' || art === 'smg_p90' || art === 'smg_vector') {
      // Compact stock
      ctx.fillStyle = trim;
      roundRect(ctx, 0, -4, 8, 5, 1.2, true, true);
      // Receiver
      ctx.fillStyle = body;
      roundRect(ctx, 6, -5.5, 19, 6.4, 2, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(8, -4.2, 13, 2.4);
      // Distinct magazine per SMG
      ctx.fillStyle = trim;
      if (art === 'smg_p90') {
        ctx.fillStyle = '#F59E0B';
        ctx.fillRect(8, -7.2, 13, 2.1); // Top translucent P90 mag
      } else {
        ctx.beginPath();
        ctx.moveTo(15, 0.5);
        ctx.lineTo(19, 0.5);
        ctx.lineTo(20.5, 9.5);
        ctx.lineTo(16.5, 9.5);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();
      }
      // Barrel & suppressor tip
      ctx.fillStyle = '#1E293B';
      ctx.fillRect(25, -4, 6, 2.8);
      drawScopeMount(ctx, weapon, 9, -5.8);
    } else if (art === 'ar_ak') {
      // Classic wooden AK-47 stock + handguard + iconic curved banana mag
      ctx.fillStyle = '#B45309';
      ctx.beginPath();
      ctx.moveTo(-2, -3.5);
      ctx.lineTo(7, -4.2);
      ctx.lineTo(7, 1.5);
      ctx.lineTo(-2, 3.5);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      // Steel receiver
      ctx.fillStyle = body;
      roundRect(ctx, 6, -5.2, 16, 6, 1.5, true, true);
      // Wooden foregrip handguard
      ctx.fillStyle = '#C2410C';
      roundRect(ctx, 19, -4.5, 9, 4.5, 1.2, true, true);
      // Barrel + front sight
      ctx.fillStyle = '#0F172A';
      ctx.fillRect(28, -3.8, 7.5, 2.2);
      ctx.fillRect(32, -6.2, 1.8, 3);
      // Curved banana mag
      ctx.fillStyle = '#78350F';
      ctx.beginPath();
      ctx.moveTo(15, 0.8);
      ctx.lineTo(19.5, 0.8);
      ctx.lineTo(22.5, 10.5);
      ctx.lineTo(17.8, 10.5);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      drawScopeMount(ctx, weapon, 8, -5.5);
    } else if (art === 'ar_m4' || art === 'ar_scar' || art === 'ar_bullpup') {
      const isBullpup = art === 'ar_bullpup';
      // Tactical stock
      ctx.fillStyle = trim;
      roundRect(ctx, -2, -4.5, 10, 6.2, 1.5, true, true);
      // Main body
      ctx.fillStyle = body;
      roundRect(ctx, 6, -5.6, 21, 6.4, 2, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(8, -4.2, 16, 2.5);
      // Magazine (rear for bullpup, front for M4/SCAR)
      ctx.fillStyle = trim;
      ctx.fillRect(isBullpup ? 3.5 : 16.5, 0.6, 4.4, 8.5);
      ctx.strokeRect(isBullpup ? 3.5 : 16.5, 0.6, 4.4, 8.5);
      // Barrel + muzzle brake
      ctx.fillStyle = '#0F172A';
      ctx.fillRect(27, -4.1, 8, 2.6);
      ctx.fillStyle = accent;
      ctx.fillRect(33, -4.7, 2.5, 3.8);
      drawScopeMount(ctx, weapon, 9, -6);
    } else if (art === 'shotgun' || art === 'shotgun_drum' || art === 'shotgun_double') {
      // Stock
      ctx.fillStyle = art === 'shotgun_double' ? '#92400E' : trim;
      ctx.beginPath();
      ctx.moveTo(-2, -3);
      ctx.lineTo(8, -4.2);
      ctx.lineTo(8, 1.5);
      ctx.lineTo(-2, 4);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      // Receiver + Twin/Pump Barrel
      ctx.fillStyle = body;
      roundRect(ctx, 7, -5.2, art === 'shotgun_double' ? 18 : 24, 5.5, 1.5, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(14, -1.2, 11, 3.2); // Pump forend
      if (art === 'shotgun_drum') {
        // Large drum magazine
        ctx.fillStyle = '#1E293B';
        ctx.beginPath();
        ctx.arc(17, 4.5, 5.2, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = accent;
        ctx.beginPath();
        ctx.arc(17, 4.5, 2.1, 0, Math.PI * 2);
        ctx.fill();
      } else if (art === 'shotgun_double') {
        ctx.fillStyle = '#E2E8F0';
        ctx.fillRect(12, -5.2, 14, 2.2);
        ctx.fillRect(12, -2.5, 14, 2.2);
      }
      drawScopeMount(ctx, weapon, 9, -5.6);
    } else if (art.indexOf('sniper') === 0) {
      const isHeavy = art === 'sniper_heavy';
      // Sniper rifle stock with cheek rest
      ctx.fillStyle = art === 'sniper_wood' ? '#92400E' : trim;
      roundRect(ctx, -4, -4.8, 12, 7, 1.8, true, true);
      // Long chassis
      ctx.fillStyle = body;
      roundRect(ctx, 7, -5.4, 22, isHeavy ? 7 : 5.6, 1.6, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(9, -4.2, 16, 2.2);
      // Extra-long precision barrel + heavy muzzle brake
      ctx.fillStyle = '#0F172A';
      ctx.fillRect(28, -4.2, isHeavy ? 17 : 14, isHeavy ? 3.2 : 2.2);
      ctx.fillStyle = accent;
      ctx.fillRect(isHeavy ? 42 : 39, -5.3, 4.2, isHeavy ? 5.4 : 4.2);
      // Sniper magazine + folded bipod
      ctx.fillStyle = trim;
      ctx.fillRect(14, 0.5, 5.5, 6.5);
      ctx.strokeStyle = '#64748B';
      ctx.beginPath();
      ctx.moveTo(27, 0);
      ctx.lineTo(31, 6);
      ctx.stroke();
      drawScopeMount(ctx, weapon, 9, -6.2);
    } else if (art === 'lmg') {
      // M249 SAW Heavy Machine Gun + Ammo Box + Belt
      ctx.fillStyle = trim;
      roundRect(ctx, -3, -4.5, 10, 7, 1.6, true, true);
      ctx.fillStyle = body;
      roundRect(ctx, 6, -6.2, 24, 8, 2, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(8, -4.8, 19, 2.8);
      // Green/Gold Ammo Box underneath
      ctx.fillStyle = '#15803D';
      roundRect(ctx, 13, 1.5, 9, 8, 1.5, true, true);
      ctx.fillStyle = '#FACC15';
      ctx.fillRect(15, 2.5, 5, 2); // Bullet belt links
      // Heavy barrel
      ctx.fillStyle = '#1E293B';
      ctx.fillRect(30, -4.5, 8.5, 3.6);
      drawScopeMount(ctx, weapon, 10, -6.6);
    } else if (art === 'minigun') {
      // M134 Rotary Minigun with spinning multi-barrels + top handle
      ctx.fillStyle = '#1E293B';
      roundRect(ctx, 2, -6.5, 15, 11.5, 2.5, true, true);
      ctx.strokeStyle = accent;
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(5, -6.5);
      ctx.lineTo(5, -10.5);
      ctx.lineTo(15, -10.5);
      ctx.lineTo(15, -6.5);
      ctx.stroke();
      ctx.strokeStyle = '#0B1120';
      ctx.lineWidth = 1.3;
      // 3 stacked rotary barrels
      const wobble = Math.sin(timeSec * 30) * 0.7;
      ctx.fillStyle = '#94A3B8';
      ctx.fillRect(17, -5.2 + wobble, 21, 2.2);
      ctx.fillRect(17, -1.8, 21, 2.2);
      ctx.fillRect(17, 1.6 - wobble, 21, 2.2);
      // Barrel clamp rings
      ctx.fillStyle = trim;
      ctx.fillRect(23, -6, 3, 10.5);
      ctx.fillRect(33, -6, 3, 10.5);
    } else if (art === 'rpg') {
      // Iconic Mini Militia RPG-7 launch tube + flared exhaust + bright red warhead
      ctx.fillStyle = body;
      roundRect(ctx, -4, -4.6, 32, 6.4, 2, true, true);
      ctx.fillStyle = trim;
      ctx.fillRect(6, -5.1, 12, 7.4); // Wood heat-shield wrap
      // Rear exhaust flare
      ctx.fillStyle = '#1E293B';
      ctx.beginPath();
      ctx.moveTo(-4, -4.5);
      ctx.lineTo(-9, -6.5);
      ctx.lineTo(-9, 3.5);
      ctx.lineTo(-4, 1.8);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      // Bright crimson-orange warhead cone protruding from front
      ctx.fillStyle = accent;
      ctx.beginPath();
      ctx.moveTo(28, -5.2);
      ctx.lineTo(39, -1.4);
      ctx.lineTo(28, 2.6);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      drawScopeMount(ctx, weapon, 10, -5.6);
    } else if (art === 'grenade_launcher') {
      // M79 Thumper chunky tube + wood stock + brass shell accent
      ctx.fillStyle = '#92400E';
      roundRect(ctx, -2, -3.8, 10, 6.5, 1.5, true, true);
      ctx.fillStyle = body;
      roundRect(ctx, 7, -6.2, 23, 8.2, 2.2, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(10, -4.6, 15, 3.2);
      ctx.fillStyle = '#0F172A';
      ctx.fillRect(29, -5.4, 3.5, 6.6);
      drawScopeMount(ctx, weapon, 10, -6.6);
    } else if (art === 'flamethrower') {
      // Red/Yellow Flamethrower with under-slung fuel tank + glowing pilot flame!
      ctx.fillStyle = body;
      roundRect(ctx, 4, -5.5, 25, 6.5, 2, true, true);
      // Yellow pressurized fuel canister beneath
      ctx.fillStyle = accent;
      roundRect(ctx, 10, 1, 13, 6.5, 3, true, true);
      // Nozzle + live glowing pilot flame
      ctx.fillStyle = '#1E293B';
      ctx.fillRect(29, -4.2, 6, 3.6);
      ctx.fillStyle = '#F97316';
      ctx.beginPath();
      ctx.arc(36.5, -2.5 + Math.sin(timeSec * 25) * 1.2, 3.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#FEF08A';
      ctx.beginPath();
      ctx.arc(36.2, -2.5, 1.6, 0, Math.PI * 2);
      ctx.fill();
    } else if (art === 'sawgun') {
      // Mini Militia Buzzsaw Launcher with bright metallic spinning blade!
      ctx.fillStyle = body;
      roundRect(ctx, 4, -5.8, 22, 8, 2, true, true);
      ctx.fillStyle = trim;
      ctx.fillRect(8, -4.5, 12, 3);
      // Spinning saw blade protruding at front
      ctx.save();
      ctx.translate(29, -2);
      ctx.rotate(timeSec * 14);
      ctx.fillStyle = '#E2E8F0';
      ctx.beginPath();
      for (let i = 0; i < 8; i++) {
        const a = (i / 8) * Math.PI * 2;
        const rOut = 7.2;
        const rIn = 4.5;
        ctx.lineTo(Math.cos(a) * rOut, Math.sin(a) * rOut);
        ctx.lineTo(Math.cos(a + 0.35) * rIn, Math.sin(a + 0.35) * rIn);
      }
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#EF4444';
      ctx.beginPath();
      ctx.arc(0, 0, 2.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
      drawScopeMount(ctx, weapon, 8, -6.2);
    } else if (art === 'railgun' || art === 'laser') {
      // Sci-fi Plasma / Laser Rifle with glowing energy rails & power core
      ctx.fillStyle = trim;
      roundRect(ctx, 0, -5, 9, 6.5, 1.5, true, true);
      ctx.fillStyle = body;
      roundRect(ctx, 7, -6, 26, 7.5, 2, true, true);
      // Glowing energy core coils
      ctx.fillStyle = accent;
      ctx.fillRect(11, -4.6, 4, 4.5);
      ctx.fillRect(17, -4.6, 4, 4.5);
      ctx.fillRect(23, -4.6, 9, 2.2);
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(32, -4.6, 5, 2);
      drawScopeMount(ctx, weapon, 9, -6.5);
    } else {
      // Fallback tactical rifle
      ctx.fillStyle = body;
      roundRect(ctx, 6, -5, 24, 6.2, 2, true, true);
      ctx.fillStyle = accent;
      ctx.fillRect(9, -3.8, 15, 2.5);
      drawScopeMount(ctx, weapon, 9, -5.5);
    }

    ctx.restore();
  }

  function drawWeaponSprite(ctx, weapon, gloveColor, sleeveColor, timeSec) {
    // Back arm
    ctx.fillStyle = sleeveColor;
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 1.6;
    roundRect(ctx, -2, -3, 14, 6, 3, true, true);

    drawDetailedWeapon(ctx, weapon, { scale: 1.0, timeSec: timeSec || 0 });

    // Front Gloved Hand
    ctx.fillStyle = gloveColor;
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 1.3;
    ctx.beginPath();
    ctx.arc(12, 0.5, 3.8, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
  }

  function roundRect(ctx, x, y, w, h, r, fill, stroke) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
    if (fill) ctx.fill();
    if (stroke) ctx.stroke();
  }

  return {
    drawSoldier,
    drawDetailedWeapon,
    drawRankInsignia
  };
})();
