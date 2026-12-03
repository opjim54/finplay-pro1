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

    // 1. JETPACK BACKPACK & THRUSTER FLAMES
    ctx.save();
    ctx.translate(-13, -10);
    ctx.fillStyle = jetpack.color || '#334155';
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 2;
    roundRect(ctx, -6, -12, 11, 24, 4, true, true);
    // Nozzle
    ctx.fillStyle = '#1E293B';
    ctx.fillRect(-5, 11, 8, 5);

    // Jetpack Flame
    if (
      player.jetpacking ||
      anim === 'JETPACK_ACTIVATE' ||
      anim === 'JETPACK_HOVER' ||
      anim === 'JETPACK_FLY_UP'
    ) {
      const flameLen = (player.jetpacking ? 18 : 12) + Math.random() * 14 + Math.sin(timeSec * 60) * 2;
      const grad = ctx.createLinearGradient(0, 15, 0, 15 + flameLen);
      grad.addColorStop(0, '#FFFFFF');
      grad.addColorStop(0.4, jetpack.flame || '#38BDF8');
      grad.addColorStop(1, 'rgba(249, 115, 22, 0)');
      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.moveTo(-5, 15);
      ctx.lineTo(4, 15);
      ctx.lineTo(-0.5, 15 + flameLen);
      ctx.closePath();
      ctx.fill();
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

    // 4. HEAD, FACE, HAIR, HELMET & EYEWEAR
    ctx.save();
    ctx.translate(0, -25);

    // Head Base (Chibi tactical proportion)
    ctx.fillStyle = hitFlash ? '#FFFFFF' : (skin.hex || '#F1C27D');
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 2.2;
    const headRadius = app.headShape === 'compact_scout' ? 12.5 : 13.5;
    ctx.beginPath();
    ctx.arc(0, 0, headRadius, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    // Facial Expression (Eyes, Brows, Mouth, Optional Veteran Scar)
    if (app.faceType === 'veteran_scar') {
      ctx.strokeStyle = '#B91C1C';
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      ctx.moveTo(2, -5);
      ctx.lineTo(5, 3);
      ctx.stroke();
    }

    // Eyes & Determined Brows
    ctx.fillStyle = '#0F172A';
    ctx.beginPath();
    ctx.arc(5, -2, 2.0, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = '#0F172A';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(2, -6);
    ctx.lineTo(8, -4.5);
    ctx.stroke();

    // Mouth / Smirk / Grit
    ctx.beginPath();
    if (app.faceType === 'cyber_visor') {
      ctx.moveTo(2, 5);
      ctx.quadraticCurveTo(5, 7, 8, 4);
    } else {
      ctx.moveTo(2, 5.5);
      ctx.lineTo(7.5, 5.5);
    }
    ctx.stroke();

    // Eyewear / Goggles / Visor
    if (app.glassesStyle !== 'none' && glasses.color) {
      ctx.fillStyle = glasses.color;
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 1.6;
      roundRect(ctx, 0, -5.5, 12, 6.5, 2.5, true, true);
      // Lens highlight
      ctx.fillStyle = 'rgba(255,255,255,0.45)';
      ctx.fillRect(2, -4.5, 4, 2);
    }

    // Hair or Helmet
    if (app.helmetType === 'none') {
      ctx.fillStyle = hair.color || '#1E293B';
      ctx.beginPath();
      ctx.arc(0, -3, headRadius + 1, Math.PI, Math.PI * 2);
      ctx.fill();
    } else {
      ctx.fillStyle = helmet.color || '#334155';
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.arc(0, -2, headRadius + 2, Math.PI * 0.92, Math.PI * 2.08);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();

      // Helmet accent stripe
      ctx.fillStyle = helmet.accent || '#10B981';
      ctx.fillRect(-8, -11, 16, 3.5);

      // NVG Mount accessory
      if (app.headAccessory === 'nvg_quad') {
        ctx.fillStyle = '#0F172A';
        ctx.fillRect(8, -12, 7, 5);
        ctx.fillStyle = '#10B981';
        ctx.beginPath();
        ctx.arc(14, -9.5, 2, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    ctx.restore();

    ctx.restore(); // End facing-flipped torso/head transform

    // 5. AIMING ARMS, HANDS & EQUIPPED WEAPON (Full 360-degree rotation)
    const weapon = window.StrikeArsenal.getWeapon(player.weaponId || 'ar_strike');
    ctx.save();
    ctx.translate(0, -6 + bodyBobY + crouchOffset);

    let effectiveAngle = aimAngle;
    // Recoil kick on shoot
    if (anim === 'SHOOT' || anim === 'RECOIL' || (player.recoilKick || 0) > 0) {
      const kick = (player.recoilKick || 0.08) * (facingLeft ? 1 : -1);
      effectiveAngle += kick;
    } else if (anim === 'RELOAD') {
      effectiveAngle += Math.sin(timeSec * 16) * 0.25;
    }

    ctx.rotate(effectiveAngle);
    if (facingLeft) {
      ctx.scale(1, -1);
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
      roundRect(ctx, -34, -10, 68, 22, 5, true, false);

      ctx.fillStyle = teamColor;
      const cleanName = (player.name || 'Soldier').substring(0, 11);
      ctx.fillText(cleanName, 0, 1);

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

      // Reloading status badge
      if (anim === 'RELOAD') {
        ctx.fillStyle = '#FACC15';
        ctx.font = 'bold 9px sans-serif';
        ctx.fillText('RELOADING...', 0, -14);
      }

      ctx.restore();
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
    drawDetailedWeapon
  };
})();
