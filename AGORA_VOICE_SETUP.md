# WARLAND — Agora Multi-Account Voice Chat Setup Guide

> **Security Policy:** Agora App Certificates are **never** stored in the Android app, Three.js frontend, Git repository, or Firestore documents. They live exclusively inside **Firebase Secret Manager**, and short-lived Agora RTC tokens are generated server-side by Firebase Cloud Functions after verifying Firebase Authentication.

---

## 1. Pre-Configured Agora App IDs & Secret Key Names

| Account | Priority | Agora App ID | Firebase Secret Manager Key | Default Cutoff |
|---|---|---|---|---|
| **Account A (Primary)** | 1 | `956bf70ce6004065afd8e81842acc0e0` | `AGORA_CERT_ACCOUNT_A` | `9,990 min` (2% safety margin = `9,790 min`) |
| **Account B (Secondary)** | 2 | `c838517175524109a443fa77d32ec39a` | `AGORA_CERT_ACCOUNT_B` | `9,990 min` (2% safety margin = `9,790 min`) |

- **Firebase Project ID:** `gen-lang-client-0974217234`
- **Firestore Named Database ID:** `ai-studio-android-smartfin-8bea01c1-7401-4c50-8ad3-14afa960619b`
- **Cloud Functions Source:** `/functions/index.js` + `/functions/agoraTokenBuilder.js`

---

## 2. Store App Certificates in Firebase Secret Manager

Run these commands from the project root using Firebase CLI (paste each corresponding Agora App Certificate when prompted — never commit it to source control):

```bash
firebase use gen-lang-client-0974217234

# Account A App Certificate (for App ID 956bf70ce6004065afd8e81842acc0e0)
firebase functions:secrets:set AGORA_CERT_ACCOUNT_A

# Account B App Certificate (for App ID c838517175524109a443fa77d32ec39a)
firebase functions:secrets:set AGORA_CERT_ACCOUNT_B
```

---

## 3. Deploy Cloud Functions & Firestore Security Rules

```bash
cd functions && npm install && cd ..
firebase deploy --only functions,firestore:rules
```

Deployed HTTPS endpoints (all verify Firebase Auth `Bearer <idToken>`):
- `requestVoiceToken` — Atomically locks 1 Agora provider per `matchId`, enforces quota & monthly rollover, rotates only for new matches, and mints short-lived RTC AccessToken2 tokens.
- `reportVoiceUsage` — Atomically records real connected participant-minutes per provider and maintains monthly usage history (`voice_usage_monthly`).
- `reconcileVoiceUsage` *(Admin-only)* — Reconciles local tracking against official Agora Console billing minutes and updates threshold / safety margin %.
- `voiceProviderHealth` *(Admin-only)* — Returns provider status, remaining quota, and boolean `secretConfigured` status (never exposing certificate values).

---

## 4. Adding Future Agora Accounts from Admin Panel (No Code Edits Required)

1. Open **Admin Dashboard → Voice** tab in FinPlay Pro.
2. Tap **Add Agora Account** and enter:
   - **Account Name** (e.g. `Agora Account C`)
   - **Agora App ID** (32 hex characters)
   - **Firebase Secret Key Name** (e.g. `AGORA_CERT_ACCOUNT_C`)
   - **Monthly Limit**, **Safety Margin %**, **Priority**, and **Status** (`ACTIVE` / `STANDBY` / `DISABLED`).
3. Tap **Secret CLI** on the new card to copy the command, upload its App Certificate to Firebase Secret Manager (`firebase functions:secrets:set AGORA_CERT_ACCOUNT_C`), and bind the new secret in `functions/index.js` before redeploying functions.
4. Use **Reconcile** regularly with official Agora Console usage data to keep local estimates aligned and comply with Agora's terms and billing policies.
