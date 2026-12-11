'use strict';

/**
 * Pure-Node Agora AccessToken2 (v007) RTC Token Builder.
 * Implements Agora's official AccessToken2 wire format using Node built-in
 * `crypto` (HMAC-SHA256) and `zlib` (deflate), with zero external dependencies
 * and zero hardcoded credentials.
 */

const crypto = require('crypto');
const zlib = require('zlib');

const VERSION = '007';
const SERVICE_TYPE_RTC = 1;

const PRIVILEGES_RTC = Object.freeze({
  JOIN_CHANNEL: 1,
  PUBLISH_AUDIO_STREAM: 2,
  PUBLISH_VIDEO_STREAM: 3,
  PUBLISH_DATA_STREAM: 4,
});

const RtcRole = Object.freeze({
  PUBLISHER: 1,
  SUBSCRIBER: 2,
});

class ByteBuf {
  constructor() {
    this.chunks = [];
  }

  putUint16(v) {
    const b = Buffer.alloc(2);
    b.writeUInt16LE(v & 0xffff, 0);
    this.chunks.push(b);
    return this;
  }

  putUint32(v) {
    const b = Buffer.alloc(4);
    b.writeUInt32LE(v >>> 0, 0);
    this.chunks.push(b);
    return this;
  }

  putBytes(buf) {
    const data = Buffer.isBuffer(buf) ? buf : Buffer.from(buf, 'utf8');
    this.putUint16(data.length);
    this.chunks.push(data);
    return this;
  }

  putString(str) {
    return this.putBytes(Buffer.from(String(str), 'utf8'));
  }

  putTreeMapUInt32(mapObj) {
    const entries = Object.entries(mapObj)
      .map(([k, v]) => [Number(k), Number(v)])
      .sort((a, b) => a[0] - b[0]);
    this.putUint16(entries.length);
    for (const [k, v] of entries) {
      this.putUint16(k);
      this.putUint32(v);
    }
    return this;
  }

  pack() {
    return Buffer.concat(this.chunks);
  }
}

function hmacSign(key, message) {
  return crypto.createHmac('sha256', key).update(message).digest();
}

function isHex32(val) {
  return typeof val === 'string' && /^[0-9a-fA-F]{32}$/.test(val.trim());
}

/**
 * Generates an Agora RTC AccessToken2 token for a string user account or numeric UID.
 *
 * @param {object} params
 * @param {string} params.appId - 32-char Agora App ID
 * @param {string} params.appCertificate - 32-char Agora App Certificate (from Secret Manager only!)
 * @param {string} params.channelName - Match/Squad scoped channel name (1..64 safe chars)
 * @param {string|number} params.account - User account string or numeric UID
 * @param {number} [params.role=RtcRole.PUBLISHER] - RtcRole.PUBLISHER or RtcRole.SUBSCRIBER
 * @param {number} [params.tokenExpireSeconds=1800] - Token lifetime in seconds (default 30m)
 * @param {number} [params.privilegeExpireSeconds=1800] - Privilege lifetime in seconds
 * @returns {string} Agora AccessToken2 string prefixed with "007"
 */
function buildRtcToken({
  appId,
  appCertificate,
  channelName,
  account,
  role = RtcRole.PUBLISHER,
  tokenExpireSeconds = 1800,
  privilegeExpireSeconds = 1800,
}) {
  const cleanAppId = String(appId || '').trim();
  const cleanCert = String(appCertificate || '').trim();
  const cleanChannel = String(channelName || '').trim();
  const cleanAccount = account === 0 || account === '0' ? '' : String(account || '').trim();

  if (!isHex32(cleanAppId)) {
    throw new Error('Invalid Agora App ID format');
  }
  if (!isHex32(cleanCert)) {
    throw new Error('Missing or invalid Agora App Certificate in Secret Manager');
  }
  if (!cleanChannel || cleanChannel.length > 64 || !/^[a-zA-Z0-9_\-]+$/.test(cleanChannel)) {
    throw new Error('Invalid Agora channel name');
  }

  const issueTs = Math.floor(Date.now() / 1000);
  const expire = Math.max(60, Math.min(86400, Math.floor(Number(tokenExpireSeconds) || 1800)));
  const privExpire = Math.max(60, Math.min(86400, Math.floor(Number(privilegeExpireSeconds) || expire)));
  const salt = crypto.randomInt(1, 0xffffffff);

  const privileges = {};
  privileges[PRIVILEGES_RTC.JOIN_CHANNEL] = privExpire;
  if (role === RtcRole.PUBLISHER) {
    privileges[PRIVILEGES_RTC.PUBLISH_AUDIO_STREAM] = privExpire;
    privileges[PRIVILEGES_RTC.PUBLISH_DATA_STREAM] = privExpire;
  }

  // Pack ServiceRtc payload
  const serviceBuf = new ByteBuf()
    .putUint16(SERVICE_TYPE_RTC)
    .putTreeMapUInt32(privileges)
    .putString(cleanChannel)
    .putString(cleanAccount)
    .pack();

  // Signing info: appId + issueTs + expire + salt + serviceCount(1) + serviceBuf
  const signingInfo = new ByteBuf()
    .putString(cleanAppId)
    .putUint32(issueTs)
    .putUint32(expire)
    .putUint32(salt)
    .putUint16(1)
    .pack();

  const payload = Buffer.concat([signingInfo, serviceBuf]);

  // AccessToken2 derived signing key: HMAC(HMAC(cert, issueTsLE), saltLE)
  const issueTsBuf = new ByteBuf().putUint32(issueTs).pack();
  const saltBuf = new ByteBuf().putUint32(salt).pack();
  const signingKeyStep1 = hmacSign(Buffer.from(cleanCert, 'utf8'), issueTsBuf);
  const signingKey = hmacSign(signingKeyStep1, saltBuf);

  const signature = hmacSign(signingKey, payload);

  const content = new ByteBuf()
    .putBytes(signature)
    .pack();

  const fullRaw = Buffer.concat([content, payload]);
  const compressed = zlib.deflateSync(fullRaw);

  return VERSION + compressed.toString('base64');
}

module.exports = {
  RtcRole,
  PRIVILEGES_RTC,
  buildRtcToken,
  isHex32,
};
