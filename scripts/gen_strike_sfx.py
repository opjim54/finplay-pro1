"""Procedural SFX generator for FinPlay Strike Arena (original, CC0).
Layered synthesis: transients + filtered noise bodies + low-end thumps + room tails.
Usage: python3 -I gen_strike_sfx.py <out_dir>
"""
import sys, os, wave
import numpy as np
from scipy import signal

SR = 44100
rng = np.random.default_rng(20261130)
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)


def t_(dur, sr=SR):
    return np.arange(int(dur * sr)) / sr


def noise(n):
    return rng.standard_normal(n)


def brown(n):
    b = np.cumsum(rng.standard_normal(n))
    b = signal.lfilter([1, -1], [1, -0.995], b)
    return b / (np.max(np.abs(b)) + 1e-9)


def bp(x, lo, hi, order=2, sr=SR):
    sos = signal.butter(order, [lo, min(hi, sr / 2 - 100)], btype='band', fs=sr, output='sos')
    return signal.sosfilt(sos, x)


def lp(x, f, order=2, sr=SR):
    sos = signal.butter(order, min(f, sr / 2 - 100), btype='low', fs=sr, output='sos')
    return signal.sosfilt(sos, x)


def hp(x, f, order=2, sr=SR):
    sos = signal.butter(order, f, btype='high', fs=sr, output='sos')
    return signal.sosfilt(sos, x)


def env_exp(n, tau, attack=0.001, sr=SR):
    t = np.arange(n) / sr
    a = np.clip(t / max(attack, 1e-5), 0, 1)
    return a * np.exp(-t / tau)


def sweep_sine(dur, f0, f1, curve='exp', sr=SR):
    t = t_(dur, sr)
    if curve == 'exp':
        f = f0 * (f1 / f0) ** (t / dur)
    else:
        f = f0 + (f1 - f0) * (t / dur)
    ph = 2 * np.pi * np.cumsum(f) / sr
    return np.sin(ph)


def reverb(x, mix=0.25, size=1.0, damp=3500, sr=SR):
    """Small Schroeder room: 4 combs + 2 allpasses."""
    out = np.zeros(len(x) + int(0.9 * size * sr))
    xin = np.concatenate([x, np.zeros(len(out) - len(x))])
    for d, g in [(0.0297, 0.80), (0.0371, 0.78), (0.0411, 0.76), (0.0437, 0.74)]:
        D = int(d * size * sr)
        a = np.zeros(D + 1); a[0] = 1; a[D] = -g
        out += signal.lfilter([1], a, xin)
    out = lp(out, damp, sr=sr)
    for d, g in [(0.005, 0.7), (0.0017, 0.7)]:
        D = int(d * sr)
        b = np.zeros(D + 1); b[0] = -g; b[D] = 1
        a = np.zeros(D + 1); a[0] = 1; a[D] = -g
        out = signal.lfilter(b, a, out)
    out = out / (np.max(np.abs(out)) + 1e-9)
    dry = np.concatenate([x, np.zeros(len(out) - len(x))])
    return dry * (1 - mix) + out * mix * np.max(np.abs(x))


def fade_tail(x, ms=8, sr=SR):
    n = min(len(x), int(ms * sr / 1000))
    x = x.copy()
    x[-n:] *= np.linspace(1, 0, n)
    return x


def trim(x, thresh=0.003):
    idx = np.where(np.abs(x) > thresh * np.max(np.abs(x)))[0]
    return x[: idx[-1] + 1] if len(idx) else x


def normalize(x, peak_db=-1.0):
    x = x - np.mean(x)
    p = np.max(np.abs(x)) + 1e-9
    return x * (10 ** (peak_db / 20) / p)


def soft_clip(x, drive=1.5):
    return np.tanh(x * drive) / np.tanh(drive)


def write(name, x, sr=SR, peak_db=-1.0, tail=True):
    x = normalize(trim(x) if tail else x, peak_db)
    if tail:
        x = fade_tail(x)
        k = min(len(x), int(0.0015 * sr))
        x[:k] *= np.linspace(0, 1, k)
    pcm = (np.clip(x, -1, 1) * 32767).astype('<i2')
    with wave.open(os.path.join(OUT, name + '.wav'), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr); w.writeframes(pcm.tobytes())


def pad(x, n):
    return np.concatenate([x, np.zeros(max(0, n - len(x)))])[:n]


def mix(*layers):
    n = max(len(l) for l in layers)
    return sum(pad(l, n) for l in layers)


# ───────────────────────────── weapons ─────────────────────────────
def gunshot(body_lo, body_hi, body_tau, thump_f, thump_tau, crack=1.0, tail_mix=0.28, tail_size=1.0,
            tail_len=0.6, ring=None, drive=1.8, var=0):
    r = np.random.default_rng(1000 + var * 17 + int(body_lo))
    n = int((tail_len + 0.1) * SR)
    nz = r.standard_normal(n)
    click = hp(nz[:int(0.004 * SR)], 2500) * env_exp(int(0.004 * SR), 0.0012) * 1.2 * crack
    body = bp(nz, body_lo * (1 + 0.06 * var), body_hi) * env_exp(n, body_tau * (1 + 0.08 * var), 0.0006)
    th = sweep_sine(thump_tau * 5, thump_f * 1.8, thump_f, 'exp') * env_exp(int(thump_tau * 5 * SR), thump_tau, 0.001)
    layers = [click, body * 1.0, th * 0.9]
    if ring:
        rt = t_(0.08)
        layers.append(np.sin(2 * np.pi * ring * rt) * np.exp(-rt / 0.02) * 0.18)
    x = soft_clip(mix(*layers), drive)
    x = reverb(x, tail_mix, tail_size, damp=3000)
    return x[:n]


WEAPONS = {
    'pistol_fire':  dict(body_lo=500, body_hi=5000, body_tau=0.030, thump_f=110, thump_tau=0.03, tail_len=0.45, ring=3100),
    'smg_fire':     dict(body_lo=800, body_hi=7000, body_tau=0.018, thump_f=130, thump_tau=0.02, tail_len=0.30, tail_mix=0.2, ring=3600),
    'rifle_fire':   dict(body_lo=350, body_hi=6000, body_tau=0.040, thump_f=85, thump_tau=0.045, tail_len=0.6, ring=2700, drive=2.2),
    'shotgun_fire': dict(body_lo=180, body_hi=4200, body_tau=0.085, thump_f=60, thump_tau=0.08, tail_len=0.95, tail_mix=0.32, tail_size=1.3, drive=2.6),
    'sniper_fire':  dict(body_lo=250, body_hi=8000, body_tau=0.06, thump_f=55, thump_tau=0.09, crack=1.6, tail_len=1.4, tail_mix=0.42, tail_size=1.8, drive=2.8),
    'lmg_fire':     dict(body_lo=220, body_hi=4800, body_tau=0.045, thump_f=70, thump_tau=0.05, tail_len=0.55, drive=2.4),
}
for name, kw in WEAPONS.items():
    for v in range(3):
        write(name if v == 0 else f'{name}__{v + 1}', gunshot(var=v, **kw), peak_db=-0.8)


def rocket(var=0):
    d = 1.0
    n = int(d * SR)
    ign = gunshot(150, 3000, 0.05, 55, 0.07, tail_len=0.3, var=var) * 0.8
    t = t_(d)
    cut = 600 + 2600 * np.minimum(1, t / 0.25)
    # time-varying lowpass via short blocks
    out = np.zeros(n); blk = 512; zi = None
    for i in range(0, n, blk):
        sos = signal.butter(2, cut[i], btype='low', fs=SR, output='sos')
        seg = noise(min(blk, n - i))
        out[i:i + blk] = signal.sosfilt(sos, seg)
    out *= env_exp(n, 0.35, 0.03) * 0.9
    return mix(ign, out)


for v in range(2):
    write('rocket_fire' if v == 0 else f'rocket_fire__{v + 1}', rocket(v))


def energy(var=0):
    d = 0.42
    t = t_(d)
    f = 1800 * (0.18) ** (t / d) * (1 + 0.05 * var)
    car = np.sin(2 * np.pi * np.cumsum(f) / SR + 3.2 * np.sin(2 * np.pi * 95 * t))
    zap = car * np.exp(-t / 0.12)
    sub = sweep_sine(d, 220, 60) * np.exp(-t / 0.09) * 0.7
    hiss = hp(noise(len(t)), 5000) * np.exp(-t / 0.03) * 0.3
    rel = np.minimum(1, (d - t) / 0.05)
    return reverb(soft_clip((zap + sub + hiss) * rel, 1.6), 0.25, 0.8)


for v in range(2):
    write('energy_fire' if v == 0 else f'energy_fire__{v + 1}', energy(v))


def seamless_loop(x, xfade=0.15):
    n = int(xfade * SR)
    a, b = x[:-n], x[-n:]
    a = a.copy()
    w = np.linspace(0, 1, n)
    a[:n] = a[:n] * w + b * (1 - w)
    return a


def flame_loop():
    d = 1.8
    n = int(d * SR)
    t = t_(d)
    roar = lp(brown(n), 900) * (0.75 + 0.25 * np.sin(2 * np.pi * 7 * t) * np.sin(2 * np.pi * 2.3 * t))
    crackle = np.zeros(n)
    idx = rng.integers(0, n, 220)
    for i in idx:
        L = int(0.003 * SR)
        crackle[i:i + L] += hp(noise(L), 3000)[: len(crackle[i:i + L])] * rng.uniform(0.2, 0.6)
    hiss = bp(noise(n), 1500, 6000) * 0.25
    x = roar * 1.2 + crackle * 0.5 + hiss
    return seamless_loop(x)


write('flamethrower_loop', flame_loop(), peak_db=-3, tail=False)


def jet_loop():
    d = 1.6
    n = int(d * SR)
    t = t_(d)
    rumble = lp(brown(n), 260) * 1.3
    hiss = bp(noise(n), 900, 5200) * (0.55 + 0.12 * np.sin(2 * np.pi * 17 * t))
    flutter = (1 + 0.08 * np.sin(2 * np.pi * 31 * t))
    return seamless_loop((rumble + hiss) * flutter)


write('jetpack_thrust', jet_loop(), peak_db=-3, tail=False)


def jet_ignite():
    d = 0.35
    t = t_(d)
    pop = bp(noise(len(t)), 300, 3000) * env_exp(len(t), 0.05, 0.004)
    wh = sweep_sine(d, 120, 420) * np.exp(-t / 0.12) * 0.4
    return reverb(pop + wh, 0.15, 0.6)


write('jetpack_ignite', jet_ignite(), peak_db=-2)


def jet_stop():
    d = 0.4
    t = t_(d)
    sp = bp(noise(len(t)), 400, 2500) * np.exp(-t / 0.08) * (1 + 0.6 * (rng.random(len(t)) > 0.97))
    return sp


write('jetpack_stop', jet_stop(), peak_db=-4)


def melee(var=0):
    d = 0.3
    t = t_(d)
    n = len(t)
    env = np.exp(-((t - 0.09) / 0.05) ** 2)
    sw = bp(noise(n), 2200 + 600 * var, 9000) * env
    slice_ = np.sin(2 * np.pi * (4200 + 300 * var) * t) * np.exp(-np.maximum(0, t - 0.1) / 0.03) * (t > 0.1) * 0.25
    return sw + slice_


for v in range(2):
    write('melee_slash' if v == 0 else f'melee_slash__{v + 1}', melee(v), peak_db=-2)


def metal_click(f=2400, tau=0.012, amp=1.0, seed=0):
    r = np.random.default_rng(seed)
    d = 0.06
    t = t_(d)
    x = hp(r.standard_normal(len(t)), 1500) * np.exp(-t / 0.002)
    for k, ratio in enumerate([1.0, 1.47, 2.09, 2.76]):
        x += np.sin(2 * np.pi * f * ratio * t + r.random() * 6) * np.exp(-t / (tau / (1 + k * 0.4))) * 0.35
    return x * amp


def reload():
    n = int(0.75 * SR)
    x = np.zeros(n)
    def put(sig, at):
        i = int(at * SR); x[i:i + len(sig)] += sig[: n - i]
    put(metal_click(1700, 0.02, 0.9, 1), 0.02)          # mag release
    put(lp(noise(int(0.12 * SR)), 1800) * env_exp(int(0.12 * SR), 0.04) * 0.5, 0.06)  # slide out
    put(metal_click(2300, 0.015, 1.0, 2), 0.38)          # mag seat
    put(metal_click(3100, 0.012, 1.2, 3), 0.58)          # bolt
    return reverb(x, 0.12, 0.5)


write('reload_clip', reload(), peak_db=-3)


def weapon_switch():
    n = int(0.3 * SR)
    x = lp(noise(n), 2500) * env_exp(n, 0.06, 0.02) * 0.6
    c = metal_click(2600, 0.014, 1.0, 9)
    x[int(0.18 * SR):int(0.18 * SR) + len(c)] += c[: n - int(0.18 * SR)]
    return x


write('weapon_switch', weapon_switch(), peak_db=-4)
write('empty_click', metal_click(3400, 0.006, 1.0, 5), peak_db=-6)


def impact(var=0):
    r = np.random.default_rng(300 + var)
    d = 0.22
    t = t_(d)
    n = len(t)
    crack = bp(r.standard_normal(n), 1200, 9000) * np.exp(-t / 0.008)
    thud = lp(r.standard_normal(n), 600) * np.exp(-t / 0.025) * 0.8
    x = crack + thud
    if var == 2:  # ricochet
        rt = t_(0.35)
        f = 3600 * (0.55) ** (rt / 0.35)
        ric = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-rt / 0.12) * 0.35
        x = mix(x, np.concatenate([np.zeros(int(0.01 * SR)), ric]))
    return x


for v in range(3):
    write('bullet_impact' if v == 0 else f'bullet_impact__{v + 1}', impact(v), peak_db=-3)


def whiz(var=0):
    d = 0.22
    t = t_(d)
    n = len(t)
    env = np.exp(-((t - 0.08) / 0.045) ** 2)
    center = 5200 * (0.45 ** (t / d)) * (1 + 0.1 * var)
    out = np.zeros(n); blk = 256
    nz = noise(n)
    for i in range(0, n, blk):
        c = center[i]
        sos = signal.butter(2, [c * 0.7, min(c * 1.3, 20000)], btype='band', fs=SR, output='sos')
        out[i:i + blk] = signal.sosfilt(sos, nz[i:i + blk])
    return out * env


for v in range(2):
    write('bullet_whiz' if v == 0 else f'bullet_whiz__{v + 1}', whiz(v), peak_db=-4)


# ───────────────────────────── grenades & explosions ─────────────────────────────
def grenade_throw():
    d = 0.32
    t = t_(d)
    env = np.exp(-((t - 0.12) / 0.07) ** 2)
    return bp(noise(len(t)), 500, 3500) * env


write('grenade_throw', grenade_throw(), peak_db=-4)


def bounce(var=0):
    r = np.random.default_rng(50 + var)
    d = 0.25
    t = t_(d)
    x = np.zeros(len(t))
    base = 1900 + 300 * var
    for ratio, a, tau in [(1.0, 1, 0.05), (2.32, 0.6, 0.03), (3.9, 0.4, 0.02), (5.4, 0.25, 0.012)]:
        x += np.sin(2 * np.pi * base * ratio * t + r.random() * 6) * a * np.exp(-t / tau)
    x += lp(r.standard_normal(len(t)), 700) * np.exp(-t / 0.01) * 0.6
    return x


for v in range(3):
    write('grenade_bounce' if v == 0 else f'grenade_bounce__{v + 1}', bounce(v), peak_db=-5)


def explosion(var=0):
    r = np.random.default_rng(700 + var)
    d = 2.4
    n = int(d * SR)
    t = t_(d)
    boom = sweep_sine(1.2, 90 - 10 * var, 32) * env_exp(int(1.2 * SR), 0.35, 0.004) * 1.4
    body = lp(r.standard_normal(n), 1400 - 200 * var, 4) * env_exp(n, 0.45, 0.003) * 1.2
    blast = bp(r.standard_normal(n), 400, 6000) * env_exp(n, 0.08, 0.001) * 1.0
    debris = np.zeros(n)
    for i in r.integers(int(0.08 * SR), int(1.6 * SR), 70):
        L = int(r.uniform(0.002, 0.012) * SR)
        seg = hp(r.standard_normal(L), 1800) * np.exp(-np.arange(L) / (L / 3)) * r.uniform(0.05, 0.25) * np.exp(-i / SR / 0.7)
        debris[i:i + L] += seg[: n - i]
    x = soft_clip(mix(boom, body, blast, debris), 2.4)
    return reverb(x, 0.35, 1.6, damp=2200)


for v in range(3):
    write('explosion_blast' if v == 0 else f'explosion_blast__{v + 1}', explosion(v), peak_db=-0.5)


# ───────────────────────────── character ─────────────────────────────
def footstep(var=0):
    r = np.random.default_rng(900 + var)
    d = 0.14
    t = t_(d)
    n = len(t)
    heel = lp(r.standard_normal(n), 380 + 60 * var) * np.exp(-t / 0.018) * 1.2
    scuff = bp(r.standard_normal(n), 1800 + 300 * var, 6000) * np.exp(-np.maximum(0, t - 0.012) / 0.02) * (t > 0.01) * 0.35
    return heel + scuff


for v in range(4):
    write('footstep' if v == 0 else f'footstep__{v + 1}', footstep(v), peak_db=-6)


def jump():
    d = 0.28
    t = t_(d)
    env = np.exp(-((t - 0.07) / 0.05) ** 2)
    whoosh = bp(noise(len(t)), 400, 2500) * env * 0.7
    push = lp(noise(len(t)), 300) * np.exp(-t / 0.02)
    return whoosh + push


write('jump', jump(), peak_db=-6)


def land():
    d = 0.4
    t = t_(d)
    n = len(t)
    thud = sweep_sine(0.25, 120, 50) * env_exp(int(0.25 * SR), 0.05, 0.002)
    dust = bp(noise(n), 600, 4000) * np.exp(-t / 0.07) * 0.5
    return reverb(mix(thud, dust), 0.15, 0.6)


write('land_thud', land(), peak_db=-3)


def hurt():
    d = 0.3
    t = t_(d)
    n = len(t)
    thud = lp(noise(n), 500) * np.exp(-t / 0.04)
    f0 = 160 * (0.8 ** (t / d))
    voice = signal.sawtooth(2 * np.pi * np.cumsum(f0) / SR)
    voice = bp(voice, 350, 1300) * np.exp(-((t - 0.08) / 0.07) ** 2) * 0.6
    return thud + voice


write('player_hurt', hurt(), peak_db=-4)


# ───────────────────────────── UI & feedback ─────────────────────────────
def tone(freq, dur, kind='sine', tau=None, harm=(1,), amps=(1,)):
    t = t_(dur)
    x = np.zeros(len(t))
    for h, a in zip(harm, amps):
        if kind == 'sine':
            x += a * np.sin(2 * np.pi * freq * h * t)
        else:
            x += a * signal.sawtooth(2 * np.pi * freq * h * t)
    env = np.minimum(1, t / 0.004) * (np.exp(-t / tau) if tau else 1)
    env = env * np.minimum(1, (dur - t) / 0.02)  # click-free release
    return x * env


def seq(notes, gap, dur, **kw):
    n = int((gap * (len(notes) - 1) + dur) * SR)
    x = np.zeros(n)
    for i, f in enumerate(notes):
        s = tone(f, dur, **kw)
        j = int(i * gap * SR)
        x[j:j + len(s)] += s[: n - j]
    return x


write('pickup_item', reverb(seq([784, 988, 1318], 0.06, 0.25, tau=0.09, harm=(1, 2, 3), amps=(1, 0.3, 0.12)), 0.2, 0.7), peak_db=-5)
write('kill_confirm', reverb(seq([1046, 1568], 0.07, 0.35, tau=0.12, harm=(1, 2.01, 3), amps=(1, 0.4, 0.15)), 0.25, 0.8), peak_db=-4)
write('hit_marker', tone(1900, 0.05, tau=0.012, harm=(1, 2.7), amps=(1, 0.3)) + hp(noise(int(0.05 * SR)), 4000) * np.exp(-t_(0.05) / 0.004) * 0.3, peak_db=-8)
write('ui_click', tone(1400, 0.04, tau=0.008, harm=(1, 3), amps=(1, 0.2)), peak_db=-8)
write('countdown_beep', tone(880, 0.18, tau=0.08, harm=(1, 2), amps=(1, 0.25)), peak_db=-6)
write('match_start', reverb(mix(seq([523, 659, 784, 1046], 0.08, 0.5, kind='saw', tau=0.25, harm=(1,), amps=(1,)) * 0.5,
                               lp(sweep_sine(0.6, 200, 900), 2000) * np.exp(-t_(0.6) / 0.3) * 0.4), 0.3, 1.0), peak_db=-3)


def brass_chord(freqs, dur, tau):
    x = sum(lp(tone(f, dur, kind='saw', tau=tau), 2400) for f in freqs)
    return x


vic = np.concatenate([
    brass_chord([392, 494, 587], 0.16, 0.2),
    brass_chord([523, 659, 784], 0.16, 0.2),
    brass_chord([587, 740, 880], 0.16, 0.2),
    brass_chord([784, 988, 1175], 1.2, 0.5),
])
write('victory_fanfare', reverb(vic, 0.3, 1.2), peak_db=-3)
def_ = np.concatenate([
    brass_chord([392, 466], 0.3, 0.3),
    brass_chord([349, 415], 0.3, 0.3),
    brass_chord([294, 349, 415], 1.1, 0.5),
])
write('defeat_cue', reverb(lp(def_, 1400), 0.3, 1.2), peak_db=-4)


# ───────────────────────────── ambience loops (22.05 kHz, seamless) ─────────────────────────────
ASR = 22050


def amb(kind, d=8.0):
    n = int(d * ASR)
    t = np.arange(n) / ASR
    r = np.random.default_rng(sum(map(ord, kind)) * 7919)
    wind = lp(brown(n), 500, sr=ASR) * (0.6 + 0.4 * np.sin(2 * np.pi * t / d * 2) ** 2)
    x = wind * 0.8
    if kind == 'jungle':
        for _ in range(40):  # insects / birds chirps
            f = r.uniform(2500, 5200); L = int(r.uniform(0.04, 0.12) * ASR); i = r.integers(0, n - L)
            tt = np.arange(L) / ASR
            x[i:i + L] += np.sin(2 * np.pi * (f + 400 * np.sin(2 * np.pi * 30 * tt)) * tt) * np.hanning(L) * r.uniform(0.05, 0.15)
        x += bp(r.standard_normal(n), 3500, 7000, sr=ASR) * 0.04 * (1 + np.sin(2 * np.pi * 11 * t))
    elif kind == 'industrial':
        x += np.sin(2 * np.pi * 60 * t) * 0.12 + np.sin(2 * np.pi * 120 * t) * 0.06
        for _ in range(10):
            L = int(0.08 * ASR); i = r.integers(0, n - L)
            tt = np.arange(L) / ASR
            x[i:i + L] += np.sin(2 * np.pi * r.uniform(300, 900) * tt) * np.exp(-tt / 0.03) * 0.12
    elif kind == 'cave':
        x = lp(brown(n), 200, sr=ASR) * 0.5
        for _ in range(14):  # drips
            L = int(0.06 * ASR); i = r.integers(0, n - L)
            tt = np.arange(L) / ASR
            f = r.uniform(900, 1700) * (1 + 2 * tt)
            x[i:i + L] += np.sin(2 * np.pi * np.cumsum(f) / ASR) * np.exp(-tt / 0.02) * 0.25
        x = reverb(x, 0.45, 2.0, damp=2500, sr=ASR)[:n]
    elif kind == 'snow':
        x = lp(brown(n), 900, sr=ASR) * (0.7 + 0.3 * np.sin(2 * np.pi * t / d) ** 2) + bp(r.standard_normal(n), 2000, 6000, sr=ASR) * 0.05
    elif kind == 'scifi':
        x = x * 0.4 + np.sin(2 * np.pi * 55 * t) * 0.15 + np.sin(2 * np.pi * 82.5 * t + np.sin(2 * np.pi * 0.25 * t)) * 0.1
    xf = int(0.5 * ASR)
    a = x[:-xf].copy(); w = np.linspace(0, 1, xf)
    a[:xf] = a[:xf] * w + x[-xf:] * (1 - w)
    return a


for k in ['wind', 'jungle', 'industrial', 'cave', 'snow', 'scifi']:
    write('ambient_' + k, amb(k), sr=ASR, peak_db=-6, tail=False)

print('done', len(os.listdir(OUT)), 'files')
