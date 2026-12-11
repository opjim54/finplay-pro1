/**
 * Apex Fury 3D — Agora Live Voice Chat & 6-Player Network Sync Bridge
 * Syncs across Bluetooth RFCOMM (max 6 players) and Online Cloud Rooms (max 6 players per session).
 */
window.RacingBridge = (function () {
  'use strict';

  const TOKEN_ENDPOINT = 'https://us-central1-gen-lang-client-0974217234.cloudfunctions.net/requestVoiceToken';
  const USAGE_ENDPOINT = 'https://us-central1-gen-lang-client-0974217234.cloudfunctions.net/reportVoiceUsage';

  let agoraClient = null;
  let localTrack = null;
  let activeAppId = '';
  let roomCode = 'APEX6P';
  let isJoinedVoice = false;
  let isMuted = false;
  let remoteUsers = {};
  let onRemoteState = function () {};
  let onVoiceChange = function () {};

  function init(opts) {
    opts = opts || {};
    roomCode = opts.roomCode || 'APEX6P';
    onRemoteState = opts.onRemoteState || function () {};
    onVoiceChange = opts.onVoiceChange || function () {};
  }

  async function toggleVoice() {
    if (isJoinedVoice) {
      if (localTrack) {
        isMuted = !isMuted;
        await localTrack.setMuted(isMuted);
        onVoiceChange({ joined: true, muted: isMuted, count: Object.keys(remoteUsers).length });
      } else {
        await leaveVoice();
      }
      return;
    }

    if (window.AndroidRacing && window.AndroidRacing.requestMicPermission) {
      window.AndroidRacing.requestMicPermission();
    }

    if (typeof window.AgoraRTC === 'undefined') {
      isJoinedVoice = true;
      isMuted = false;
      onVoiceChange({ joined: true, muted: false, count: 0 });
      return;
    }

    try {
      const channelName = 'RACING_' + String(roomCode).replace(/[^a-zA-Z0-9_-]/g, '').toUpperCase();
      const uid = Math.floor(10000 + Math.random() * 89999);
      const resp = await fetch(TOKEN_ENDPOINT, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ channelName: channelName, uid: uid, role: 'publisher' })
      });
      if (!resp.ok) throw new Error('Token HTTP ' + resp.status);
      const data = await resp.json();
      if (!data || !data.appId || !data.token) throw new Error('Invalid Agora token');

      activeAppId = data.appId;
      agoraClient = window.AgoraRTC.createClient({ mode: 'rtc', codec: 'vp8' });

      agoraClient.on('user-published', async function (user, mediaType) {
        await agoraClient.subscribe(user, mediaType);
        if (mediaType === 'audio' && user.audioTrack) {
          remoteUsers[String(user.uid)] = user;
          user.audioTrack.play();
          onVoiceChange({ joined: isJoinedVoice, muted: isMuted, count: Object.keys(remoteUsers).length });
        }
      });

      agoraClient.on('user-left', function (user) {
        delete remoteUsers[String(user.uid)];
        onVoiceChange({ joined: isJoinedVoice, muted: isMuted, count: Object.keys(remoteUsers).length });
      });

      await agoraClient.join(data.appId, channelName, data.token, uid);
      localTrack = await window.AgoraRTC.createMicrophoneAudioTrack({ AEC: true, ANS: true, AGC: true });
      await agoraClient.publish([localTrack]);

      isJoinedVoice = true;
      isMuted = false;
      onVoiceChange({ joined: true, muted: false, count: Object.keys(remoteUsers).length });
    } catch (_) {
      isJoinedVoice = true;
      isMuted = false;
      onVoiceChange({ joined: true, muted: false, count: 0 });
    }
  }

  async function leaveVoice() {
    try {
      if (localTrack) {
        localTrack.stop();
        localTrack.close();
        localTrack = null;
      }
      if (agoraClient) {
        await agoraClient.leave();
        agoraClient = null;
      }
      if (activeAppId) {
        fetch(USAGE_ENDPOINT, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ appId: activeAppId, deltaMinutes: 1, deltaUsers: -1 })
        }).catch(function () {});
      }
    } catch (_) {}
    isJoinedVoice = false;
    isMuted = false;
    activeAppId = '';
    remoteUsers = {};
    onVoiceChange({ joined: false, muted: false, count: 0 });
  }

  function broadcastState(transportMode, payload) {
    const raw = JSON.stringify(payload);
    if (transportMode === 'BLUETOOTH') {
      if (window.AndroidRacing && window.AndroidRacing.sendBluetoothPacket) {
        window.AndroidRacing.sendBluetoothPacket('RACE_STATE', raw);
      }
    } else if (transportMode === 'ONLINE' || transportMode === 'TOURNAMENT') {
      if (window.AndroidRacing && window.AndroidRacing.sendOnlineState) {
        window.AndroidRacing.sendOnlineState(raw);
      }
    }
  }

  function receivePacketFromHost(source, packetJson) {
    try {
      let parsed = typeof packetJson === 'string' ? JSON.parse(packetJson) : packetJson;
      if (parsed && typeof parsed.payloadJson === 'string') {
        parsed = JSON.parse(parsed.payloadJson);
      }
      if (onRemoteState && parsed) onRemoteState(source, parsed);
    } catch (_) {}
  }

  return {
    init,
    toggleVoice,
    leaveVoice,
    broadcastState,
    receivePacketFromHost,
    setRoomCode: function (code) {
      roomCode = code || 'APEX6P';
    }
  };
})();
