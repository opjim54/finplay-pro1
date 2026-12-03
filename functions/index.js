'use strict';

/**
 * WARLAND — Multi-Account Agora RTC Voice Chat Backend (Firebase Cloud Functions v2)
 *
 * Security & Consistency Guarantees:
 * 1. Every request verifies a Firebase Authentication ID token (Bearer token).
 * 2. Agora App Certificates are NEVER stored in code, Firestore, or client bundles;
 *    they are resolved strictly from Firebase Secret Manager (`process.env[secretKeyName]`).
 * 3. Strict Match Session Consistency: Every matchId is atomically bound to exactly ONE
 *    Agora provider account for its entire lifetime. Reconnects reuse the original provider.
 *    Provider rotation happens ONLY when assigning a brand-new match.
 * 4. Atomic Quota Accounting: Tracks real connected participant-minutes per provider with
 *    monthly period rollover (`YYYY-MM`), safety margin %, 80%/90%/98% threshold alerts,
 *    and admin billing reconciliation.
 */

const { onRequest } = require('firebase-functions/v2/https');
const { defineSecret } = require('firebase-functions/params');
const admin = require('firebase-admin');
const { getFirestore, FieldValue } = require('firebase-admin/firestore');
const { buildRtcToken, RtcRole, isHex32 } = require('./agoraTokenBuilder');

if (!admin.apps.length) {
  admin.initializeApp();
}

const FIRESTORE_DATABASE_ID = 'ai-studio-android-smartfin-8bea01c1-7401-4c50-8ad3-14afa960619b';
const db = getFirestore(admin.app(), FIRESTORE_DATABASE_ID);

// Firebase Secret Manager bindings for primary Agora accounts.
// Additional accounts added via Admin Portal can be bound here or via Firebase Functions env secrets.
const AGORA_CERT_ACCOUNT_A = defineSecret('AGORA_CERT_ACCOUNT_A');
const AGORA_CERT_ACCOUNT_B = defineSecret('AGORA_CERT_ACCOUNT_B');

const ADMIN_EMAIL = 'abulha1975shem1975@gmail.com';
const DEFAULT_THRESHOLD_MINUTES = 9990;
const DEFAULT_SAFETY_MARGIN_PERCENT = 2;
const TOKEN_TTL_SECONDS = 1800; // 30 minutes (renewed automatically before expiry)

const DEFAULT_PROVIDERS = [
  {
    providerId: 'agora_account_a',
    accountName: 'Agora Primary (Account A)',
    appId: '956bf70ce6004065afd8e81842acc0e0',
    secretKeyName: 'AGORA_CERT_ACCOUNT_A',
    status: 'ACTIVE',
    priority: 1,
    monthlyThresholdMinutes: DEFAULT_THRESHOLD_MINUTES,
    safetyMarginPercent: DEFAULT_SAFETY_MARGIN_PERCENT,
  },
  {
    providerId: 'agora_account_b',
    accountName: 'Agora Secondary (Account B)',
    appId: 'c838517175524109a443fa77d32ec39a',
    secretKeyName: 'AGORA_CERT_ACCOUNT_B',
    status: 'STANDBY',
    priority: 2,
    monthlyThresholdMinutes: DEFAULT_THRESHOLD_MINUTES,
    safetyMarginPercent: DEFAULT_SAFETY_MARGIN_PERCENT,
  },
];

function currentPeriodKey(date = new Date()) {
  const y = date.getUTCFullYear();
  const m = String(date.getUTCMonth() + 1).padStart(2, '0');
  return `${y}-${m}`;
}

function sanitizeId(raw, maxLen = 40) {
  return String(raw || '')
    .trim()
    .replace(/[^a-zA-Z0-9_\-]/g, '')
    .slice(0, maxLen);
}

function effectiveLimitMinutes(provider) {
  const threshold = Math.max(0, Number(provider.monthlyThresholdMinutes ?? DEFAULT_THRESHOLD_MINUTES));
  const margin = Math.max(0, Math.min(50, Number(provider.safetyMarginPercent ?? DEFAULT_SAFETY_MARGIN_PERCENT)));
  return Math.floor(threshold * (1 - margin / 100));
}

function computeAlertLevel(usedMinutes, effLimit) {
  if (effLimit <= 0) return 'EXHAUSTED';
  const ratio = usedMinutes / effLimit;
  if (ratio >= 1.0) return 'EXHAUSTED';
  if (ratio >= 0.98) return 'CRITICAL_98';
  if (ratio >= 0.90) return 'HIGH_90';
  if (ratio >= 0.80) return 'WARNING_80';
  return 'NORMAL';
}

function resolveCertificateFromSecretManager(secretKeyName) {
  const key = String(secretKeyName || '').trim();
  if (!key || !/^[A-Z0-9_]{3,64}$/.test(key)) return '';
  if (key === 'AGORA_CERT_ACCOUNT_A') {
    return (AGORA_CERT_ACCOUNT_A.value() || process.env.AGORA_CERT_ACCOUNT_A || '').trim();
  }
  if (key === 'AGORA_CERT_ACCOUNT_B') {
    return (AGORA_CERT_ACCOUNT_B.value() || process.env.AGORA_CERT_ACCOUNT_B || '').trim();
  }
  return (process.env[key] || '').trim();
}

function setCorsHeaders(res) {
  res.set('Access-Control-Allow-Origin', '*');
  res.set('Access-Control-Allow-Methods', 'POST, OPTIONS');
  res.set('Access-Control-Allow-Headers', 'Content-Type, Authorization');
  res.set('Cache-Control', 'no-store');
}

async function verifyFirebaseAuth(req) {
  const authHeader = String(req.headers.authorization || '');
  if (!authHeader.startsWith('Bearer ')) {
    const err = new Error('Missing Firebase Authentication Bearer token');
    err.statusCode = 401;
    throw err;
  }
  const idToken = authHeader.slice(7).trim();
  if (!idToken) {
    const err = new Error('Empty Firebase ID token');
    err.statusCode = 401;
    throw err;
  }
  return admin.auth().verifyIdToken(idToken);
}

async function verifyAdminAuth(req) {
  const decoded = await verifyFirebaseAuth(req);
  if (decoded.email === ADMIN_EMAIL && decoded.email_verified === true) {
    return decoded;
  }
  const adminSnap = await db.collection('admins').doc(decoded.uid).get();
  if (adminSnap.exists) {
    return decoded;
  }
  const err = new Error('Admin privileges required');
  err.statusCode = 403;
  throw err;
}

async function ensureDefaultProvidersSeeded() {
  const colRef = db.collection('voice_providers');
  const existing = await colRef.limit(1).get();
  if (!existing.empty) return;

  const period = currentPeriodKey();
  const batch = db.batch();
  for (const p of DEFAULT_PROVIDERS) {
    batch.set(colRef.doc(p.providerId), {
      providerId: p.providerId,
      accountName: p.accountName,
      appId: p.appId,
      secretKeyName: p.secretKeyName,
      status: p.status,
      priority: p.priority,
      monthlyThresholdMinutes: p.monthlyThresholdMinutes,
      safetyMarginPercent: p.safetyMarginPercent,
      monthlyParticipantMinutes: 0,
      currentPeriodKey: period,
      activeSessions: 0,
      alertLevel: 'NORMAL',
      lastReconciledMinutes: 0,
      reconciliationDeltaMinutes: 0,
      lastReconciledAt: null,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
  }
  await batch.commit();
}

function buildScopedChannelName(matchId, squadId, channelScope) {
  const cleanMatch = sanitizeId(matchId, 24);
  const cleanSquad = sanitizeId(squadId || 'sq1', 16) || 'sq1';
  if (String(channelScope || 'SQUAD').toUpperCase() === 'MATCH') {
    return `wl_${cleanMatch}_all`;
  }
  return `wl_${cleanMatch}_sq_${cleanSquad}`;
}

/**
 * 1. POST /requestVoiceToken
 * Authenticates player, atomically locks 1 Agora provider per matchId (or reuses existing lock),
 * checks quota + monthly rollover, rotates for NEW matches only, and mints a short-lived RTC token.
 */
exports.requestVoiceToken = onRequest(
  {
    region: 'us-central1',
    secrets: [AGORA_CERT_ACCOUNT_A, AGORA_CERT_ACCOUNT_B],
    timeoutSeconds: 20,
    memory: '256MiB',
  },
  async (req, res) => {
    setCorsHeaders(res);
    if (req.method === 'OPTIONS') return res.status(204).send('');
    if (req.method !== 'POST') return res.status(405).json({ error: 'Method Not Allowed' });

    try {
      const decoded = await verifyFirebaseAuth(req);
      const body = req.body || {};
      const matchId = sanitizeId(body.matchId, 36);
      const squadId = sanitizeId(body.squadId || 'sq1', 20) || 'sq1';
      const channelScope = String(body.channelScope || 'SQUAD').toUpperCase() === 'MATCH' ? 'MATCH' : 'SQUAD';
      const isReconnect = Boolean(body.isReconnect);

      if (!matchId || matchId.length < 4) {
        return res.status(400).json({ error: 'Valid matchId is required' });
      }

      await ensureDefaultProvidersSeeded();

      const period = currentPeriodKey();
      const channelName = buildScopedChannelName(matchId, squadId, channelScope);
      const sessionRef = db.collection('voice_match_sessions').doc(matchId);
      const providersCol = db.collection('voice_providers');

      const assignment = await db.runTransaction(async (tx) => {
        const sessionSnap = await tx.get(sessionRef);
        const providersSnap = await tx.get(providersCol);

        const providers = providersSnap.docs.map((d) => ({
          id: d.id,
          ref: d.ref,
          ...d.data(),
        }));

        // Step A: Handle monthly period rollover cleanly before evaluating remaining quota
        for (const p of providers) {
          if (p.currentPeriodKey && p.currentPeriodKey !== period) {
            const archiveId = `${p.id}_${p.currentPeriodKey}`;
            const archiveRef = db.collection('voice_usage_monthly').doc(archiveId);
            tx.set(
              archiveRef,
              {
                providerId: p.id,
                accountName: p.accountName || p.id,
                periodKey: p.currentPeriodKey,
                participantMinutes: Number(p.monthlyParticipantMinutes || 0),
                thresholdMinutes: Number(p.monthlyThresholdMinutes || DEFAULT_THRESHOLD_MINUTES),
                reconciledMinutes: Number(p.lastReconciledMinutes || 0),
                archivedAt: FieldValue.serverTimestamp(),
              },
              { merge: true }
            );
            p.monthlyParticipantMinutes = 0;
            p.currentPeriodKey = period;
            p.alertLevel = 'NORMAL';
            tx.update(p.ref, {
              monthlyParticipantMinutes: 0,
              currentPeriodKey: period,
              alertLevel: 'NORMAL',
              updatedAt: FieldValue.serverTimestamp(),
            });
          }
        }

        // Step B: STRICT MATCH SESSION CONSISTENCY — Reuse existing locked provider for this matchId!
        if (sessionSnap.exists) {
          const existingSession = sessionSnap.data();
          const lockedProvider = providers.find((p) => p.id === existingSession.providerId);
          if (!lockedProvider) {
            return {
              available: false,
              reason: 'LOCKED_PROVIDER_MISSING',
              message: 'The original voice provider for this match is unavailable.',
            };
          }

          // Track participant membership & active sessions without duplicating on reconnect
          const participants = Array.isArray(existingSession.participantUids)
            ? existingSession.participantUids
            : [];
          const isNewParticipant = !participants.includes(decoded.uid);
          if (isNewParticipant) {
            tx.update(sessionRef, {
              participantUids: FieldValue.arrayUnion(decoded.uid),
              updatedAt: FieldValue.serverTimestamp(),
            });
            tx.update(lockedProvider.ref, {
              activeSessions: FieldValue.increment(1),
              updatedAt: FieldValue.serverTimestamp(),
            });
          } else if (!isReconnect) {
            tx.update(sessionRef, { updatedAt: FieldValue.serverTimestamp() });
          }

          return {
            available: true,
            isNewMatch: false,
            provider: lockedProvider,
            channelName,
          };
        }

        // Step C: Brand-new match — Select highest-priority eligible provider with remaining quota
        const candidates = providers
          .filter((p) => {
            const st = String(p.status || 'DISABLED').toUpperCase();
            if (st !== 'ACTIVE' && st !== 'STANDBY') return false;
            if (!isHex32(p.appId)) return false;
            const used = Number(p.monthlyParticipantMinutes || 0);
            const limit = effectiveLimitMinutes(p);
            return used < limit;
          })
          .sort((a, b) => {
            const aActive = String(a.status).toUpperCase() === 'ACTIVE' ? 0 : 1;
            const bActive = String(b.status).toUpperCase() === 'ACTIVE' ? 0 : 1;
            if (aActive !== bActive) return aActive - bActive;
            return Number(a.priority || 999) - Number(b.priority || 999);
          });

        if (candidates.length === 0) {
          return {
            available: false,
            reason: 'VOICE_QUOTA_EXHAUSTED',
            message:
              'Voice chat is temporarily paused for new matches because all configured Agora accounts reached their monthly quota. Gameplay continues normally.',
          };
        }

        // Try candidates in order; if a candidate lacks its Secret Manager certificate or fails token signing,
        // automatically fail over to the next eligible provider BEFORE locking the match session.
        let chosen = null;
        let mintedToken = null;
        for (const cand of candidates) {
          const cert = resolveCertificateFromSecretManager(cand.secretKeyName);
          if (!isHex32(cert)) {
            console.warn(`[WarLandVoice] Skipping provider ${cand.id}: secret ${cand.secretKeyName} not configured.`);
            continue;
          }
          try {
            mintedToken = buildRtcToken({
              appId: cand.appId,
              appCertificate: cert,
              channelName,
              account: decoded.uid,
              role: RtcRole.PUBLISHER,
              tokenExpireSeconds: TOKEN_TTL_SECONDS,
              privilegeExpireSeconds: TOKEN_TTL_SECONDS,
            });
            chosen = cand;
            break;
          } catch (tokenErr) {
            console.error(`[WarLandVoice] Token signing failed for provider ${cand.id}:`, tokenErr.message);
          }
        }

        if (!chosen || !mintedToken) {
          return {
            available: false,
            reason: 'PROVIDER_SECRET_UNAVAILABLE',
            message:
              'Voice chat credentials are not yet activated on the server. Gameplay continues normally.',
          };
        }

        // Atomically lock this matchId to the chosen provider forever
        tx.set(sessionRef, {
          matchId,
          providerId: chosen.id,
          accountName: chosen.accountName || chosen.id,
          appId: chosen.appId,
          periodKey: period,
          status: 'ACTIVE',
          participantUids: [decoded.uid],
          createdByUid: decoded.uid,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        });

        // Promote standby provider to ACTIVE if primary rotated out
        const providerUpdates = {
          activeSessions: FieldValue.increment(1),
          updatedAt: FieldValue.serverTimestamp(),
        };
        if (String(chosen.status).toUpperCase() === 'STANDBY') {
          providerUpdates.status = 'ACTIVE';
        }
        tx.update(chosen.ref, providerUpdates);

        return {
          available: true,
          isNewMatch: true,
          provider: chosen,
          token: mintedToken,
          channelName,
        };
      });

      if (!assignment.available) {
        return res.status(200).json(assignment);
      }

      // If existing match session was reused, mint fresh token using the locked provider's secret now
      let rtcToken = assignment.token;
      if (!rtcToken) {
        const cert = resolveCertificateFromSecretManager(assignment.provider.secretKeyName);
        if (!isHex32(cert)) {
          return res.status(200).json({
            available: false,
            reason: 'LOCKED_PROVIDER_SECRET_MISSING',
            message: 'Voice server credentials for this match are unavailable.',
          });
        }
        rtcToken = buildRtcToken({
          appId: assignment.provider.appId,
          appCertificate: cert,
          channelName: assignment.channelName,
          account: decoded.uid,
          role: RtcRole.PUBLISHER,
          tokenExpireSeconds: TOKEN_TTL_SECONDS,
          privilegeExpireSeconds: TOKEN_TTL_SECONDS,
        });
      }

      const nowSec = Math.floor(Date.now() / 1000);
      return res.status(200).json({
        available: true,
        appId: assignment.provider.appId,
        token: rtcToken,
        channelName: assignment.channelName,
        uid: decoded.uid,
        providerId: assignment.provider.id,
        providerName: assignment.provider.accountName || assignment.provider.id,
        expiresAt: (nowSec + TOKEN_TTL_SECONDS) * 1000,
        expiresInSeconds: TOKEN_TTL_SECONDS,
      });
    } catch (err) {
      const code = err.statusCode || 500;
      console.error('[WarLandVoice] requestVoiceToken error:', err.message);
      return res.status(code).json({
        available: false,
        error: code === 401 ? 'Unauthorized' : 'Voice token request failed',
      });
    }
  }
);

/**
 * 2. POST /reportVoiceUsage
 * Records actual connected participant seconds for a match's locked provider.
 * Counts real connected audio participation across every player, updates monthly history,
 * and computes quota alert thresholds (80% / 90% / 98% / EXHAUSTED).
 */
exports.reportVoiceUsage = onRequest(
  {
    region: 'us-central1',
    timeoutSeconds: 15,
    memory: '256MiB',
  },
  async (req, res) => {
    setCorsHeaders(res);
    if (req.method === 'OPTIONS') return res.status(204).send('');
    if (req.method !== 'POST') return res.status(405).json({ error: 'Method Not Allowed' });

    try {
      const decoded = await verifyFirebaseAuth(req);
      const body = req.body || {};
      const matchId = sanitizeId(body.matchId, 36);
      const connectedSeconds = Math.max(0, Math.min(7200, Math.round(Number(body.connectedSeconds || 0))));
      const sessionEnded = Boolean(body.sessionEnded);

      if (!matchId) {
        return res.status(400).json({ error: 'matchId is required' });
      }

      const deltaMinutes = Number((connectedSeconds / 60).toFixed(4));
      const period = currentPeriodKey();
      const sessionRef = db.collection('voice_match_sessions').doc(matchId);

      const summary = await db.runTransaction(async (tx) => {
        const sessionSnap = await tx.get(sessionRef);
        if (!sessionSnap.exists) {
          return { recorded: false, reason: 'SESSION_NOT_FOUND' };
        }
        const session = sessionSnap.data();
        const providerRef = db.collection('voice_providers').doc(session.providerId);
        const providerSnap = await tx.get(providerRef);
        if (!providerSnap.exists) {
          return { recorded: false, reason: 'PROVIDER_NOT_FOUND' };
        }

        const provider = providerSnap.data();
        const currentUsed = Number(provider.monthlyParticipantMinutes || 0);
        const updatedUsed = Number((currentUsed + deltaMinutes).toFixed(2));
        const effLimit = effectiveLimitMinutes(provider);
        const alertLevel = computeAlertLevel(updatedUsed, effLimit);

        const activeSessions = Math.max(
          0,
          Number(provider.activeSessions || 0) - (sessionEnded ? 1 : 0)
        );

        tx.update(providerRef, {
          monthlyParticipantMinutes: updatedUsed,
          currentPeriodKey: period,
          activeSessions,
          alertLevel,
          updatedAt: FieldValue.serverTimestamp(),
        });

        // Update monthly history document atomically
        const monthlyRef = db.collection('voice_usage_monthly').doc(`${session.providerId}_${period}`);
        tx.set(
          monthlyRef,
          {
            providerId: session.providerId,
            accountName: provider.accountName || session.providerId,
            periodKey: period,
            participantMinutes: updatedUsed,
            thresholdMinutes: Number(provider.monthlyThresholdMinutes || DEFAULT_THRESHOLD_MINUTES),
            effectiveLimitMinutes: effLimit,
            alertLevel,
            updatedAt: FieldValue.serverTimestamp(),
          },
          { merge: true }
        );

        if (sessionEnded) {
          tx.update(sessionRef, {
            endedParticipantUids: FieldValue.arrayUnion(decoded.uid),
            updatedAt: FieldValue.serverTimestamp(),
          });
        }

        return {
          recorded: true,
          providerId: session.providerId,
          monthlyParticipantMinutes: updatedUsed,
          effectiveLimitMinutes: effLimit,
          alertLevel,
        };
      });

      return res.status(200).json(summary);
    } catch (err) {
      const code = err.statusCode || 500;
      console.error('[WarLandVoice] reportVoiceUsage error:', err.message);
      return res.status(code).json({ error: code === 401 ? 'Unauthorized' : 'Failed to record voice usage' });
    }
  }
);

/**
 * 3. POST /reconcileVoiceUsage (Admin-Only)
 * Reconciles local estimated participant-minutes against verified Agora Console billing usage
 * and optionally updates safety margin / monthly threshold.
 */
exports.reconcileVoiceUsage = onRequest(
  {
    region: 'us-central1',
    timeoutSeconds: 15,
    memory: '256MiB',
  },
  async (req, res) => {
    setCorsHeaders(res);
    if (req.method === 'OPTIONS') return res.status(204).send('');
    if (req.method !== 'POST') return res.status(405).json({ error: 'Method Not Allowed' });

    try {
      const adminUser = await verifyAdminAuth(req);
      const body = req.body || {};
      const providerId = sanitizeId(body.providerId, 64);
      const verifiedMinutes = Number(body.verifiedMinutes);
      const safetyMarginPercent =
        body.safetyMarginPercent !== undefined ? Number(body.safetyMarginPercent) : undefined;
      const monthlyThresholdMinutes =
        body.monthlyThresholdMinutes !== undefined ? Number(body.monthlyThresholdMinutes) : undefined;

      if (!providerId || !Number.isFinite(verifiedMinutes) || verifiedMinutes < 0 || verifiedMinutes > 10000000) {
        return res.status(400).json({ error: 'Valid providerId and non-negative verifiedMinutes required' });
      }

      const period = currentPeriodKey();
      const providerRef = db.collection('voice_providers').doc(providerId);

      const result = await db.runTransaction(async (tx) => {
        const snap = await tx.get(providerRef);
        if (!snap.exists) {
          const e = new Error('Provider not found');
          e.statusCode = 404;
          throw e;
        }
        const cur = snap.data();
        const prevEst = Number(cur.monthlyParticipantMinutes || 0);
        const delta = Number((verifiedMinutes - prevEst).toFixed(2));
        const nextThreshold =
          monthlyThresholdMinutes !== undefined && Number.isFinite(monthlyThresholdMinutes)
            ? Math.max(100, Math.min(10000000, Math.round(monthlyThresholdMinutes)))
            : Number(cur.monthlyThresholdMinutes || DEFAULT_THRESHOLD_MINUTES);
        const nextMargin =
          safetyMarginPercent !== undefined && Number.isFinite(safetyMarginPercent)
            ? Math.max(0, Math.min(50, Math.round(safetyMarginPercent)))
            : Number(cur.safetyMarginPercent || DEFAULT_SAFETY_MARGIN_PERCENT);

        const effLimit = effectiveLimitMinutes({
          monthlyThresholdMinutes: nextThreshold,
          safetyMarginPercent: nextMargin,
        });
        const alertLevel = computeAlertLevel(verifiedMinutes, effLimit);

        tx.update(providerRef, {
          monthlyParticipantMinutes: Number(verifiedMinutes.toFixed(2)),
          monthlyThresholdMinutes: nextThreshold,
          safetyMarginPercent: nextMargin,
          lastReconciledMinutes: Number(verifiedMinutes.toFixed(2)),
          reconciliationDeltaMinutes: delta,
          lastReconciledAt: FieldValue.serverTimestamp(),
          lastReconciledBy: adminUser.email || adminUser.uid,
          alertLevel,
          currentPeriodKey: period,
          updatedAt: FieldValue.serverTimestamp(),
        });

        const monthlyRef = db.collection('voice_usage_monthly').doc(`${providerId}_${period}`);
        tx.set(
          monthlyRef,
          {
            providerId,
            accountName: cur.accountName || providerId,
            periodKey: period,
            participantMinutes: Number(verifiedMinutes.toFixed(2)),
            reconciledMinutes: Number(verifiedMinutes.toFixed(2)),
            thresholdMinutes: nextThreshold,
            effectiveLimitMinutes: effLimit,
            alertLevel,
            updatedAt: FieldValue.serverTimestamp(),
          },
          { merge: true }
        );

        return {
          providerId,
          verifiedMinutes: Number(verifiedMinutes.toFixed(2)),
          reconciliationDeltaMinutes: delta,
          effectiveLimitMinutes: effLimit,
          alertLevel,
        };
      });

      return res.status(200).json({ ok: true, ...result });
    } catch (err) {
      const code = err.statusCode || 500;
      console.error('[WarLandVoice] reconcileVoiceUsage error:', err.message);
      return res.status(code).json({ error: err.message || 'Reconciliation failed' });
    }
  }
);

/**
 * 4. POST /voiceProviderHealth (Admin-Only)
 * Returns live status, quota, active sessions, and boolean `secretConfigured` check
 * for every Agora provider — NEVER exposing any certificate or token values.
 */
exports.voiceProviderHealth = onRequest(
  {
    region: 'us-central1',
    secrets: [AGORA_CERT_ACCOUNT_A, AGORA_CERT_ACCOUNT_B],
    timeoutSeconds: 15,
    memory: '256MiB',
  },
  async (req, res) => {
    setCorsHeaders(res);
    if (req.method === 'OPTIONS') return res.status(204).send('');
    if (req.method !== 'POST' && req.method !== 'GET') {
      return res.status(405).json({ error: 'Method Not Allowed' });
    }

    try {
      await verifyAdminAuth(req);
      await ensureDefaultProvidersSeeded();

      const snap = await db.collection('voice_providers').orderBy('priority', 'asc').get();
      const providers = snap.docs.map((doc) => {
        const d = doc.data();
        const used = Number(d.monthlyParticipantMinutes || 0);
        const effLimit = effectiveLimitMinutes(d);
        const secretConfigured = isHex32(resolveCertificateFromSecretManager(d.secretKeyName));
        const eligible =
          (d.status === 'ACTIVE' || d.status === 'STANDBY') &&
          isHex32(d.appId) &&
          secretConfigured &&
          used < effLimit;

        return {
          providerId: doc.id,
          accountName: d.accountName,
          appId: d.appId,
          secretKeyName: d.secretKeyName,
          secretConfigured,
          status: d.status,
          priority: d.priority,
          monthlyParticipantMinutes: used,
          monthlyThresholdMinutes: Number(d.monthlyThresholdMinutes || DEFAULT_THRESHOLD_MINUTES),
          safetyMarginPercent: Number(d.safetyMarginPercent || DEFAULT_SAFETY_MARGIN_PERCENT),
          effectiveLimitMinutes: effLimit,
          remainingMinutes: Math.max(0, Number((effLimit - used).toFixed(2))),
          activeSessions: Number(d.activeSessions || 0),
          alertLevel: computeAlertLevel(used, effLimit),
          eligibleForNewMatches: eligible,
        };
      });

      const activeForNewMatches =
        providers.find((p) => p.eligibleForNewMatches && p.status === 'ACTIVE') ||
        providers.find((p) => p.eligibleForNewMatches) ||
        null;

      return res.status(200).json({
        ok: true,
        periodKey: currentPeriodKey(),
        currentProviderForNewMatches: activeForNewMatches ? activeForNewMatches.providerId : null,
        providers,
      });
    } catch (err) {
      const code = err.statusCode || 500;
      console.error('[WarLandVoice] voiceProviderHealth error:', err.message);
      return res.status(code).json({ error: err.message || 'Health check failed' });
    }
  }
);

// ---------------------------------------------------------------------------
// FinPlay Badminton Pro — authoritative replay/verification of online rooms
// ---------------------------------------------------------------------------
const { onDocumentUpdated } = require('firebase-functions/v2/firestore');
const badmintonVerify = require('./badminton/verifyRoom');

exports.verifyBadmintonRoom = onDocumentUpdated(
  { document: 'multiplayer_rooms/{roomCode}', database: FIRESTORE_DATABASE_ID, region: 'us-central1' },
  async (event) => {
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || (after.gameType !== 'BADMINTON' && after.gameType !== 'BADMINTON_DOUBLES')) return;
    try {
      await badmintonVerify.handleRoomUpdate(db, sanitizeId(event.params.roomCode, 12), after, FieldValue);
    } catch (e) {
      console.error('verifyBadmintonRoom failed', event.params.roomCode, e);
    }
  }
);
