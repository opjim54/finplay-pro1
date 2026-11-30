/**
 * FinPlay Strike Arena — Agora Multi-Account Voice Chat & 6-Player Network Sync Manager
 *
 * Features:
 * 1. Agora RTC Live Voice Chat (connected to FinPlay Pro's `requestVoiceToken` & `reportVoiceUsage`
 *    Cloud Functions + Voice Pack countdown + All Players / Team Only / Party Voice channels +
 *    Push-To-Talk & Continuous Mic + Speaker Mute + Individual Player Mute + Live Speaking Indicator).
 * 2. Real-Time 6-Player Online Sync (bridged to Firestore `multiplayer_rooms` via AndroidHost).
 * 3. Real-Time 6-Player Bluetooth Custom Match Sync (bridged to `StrikeArenaBluetoothManager` via AndroidHost).
 */
window.StrikeNetVoice = (function () {
  'use strict';

  const TOKEN_ENDPOINT = 'https://us-central1-gen-lang-client-0974217234.cloudfunctions.net/requestVoiceToken';
  const USAGE_ENDPOINT = 'https://us-central1-gen-lang-client-0974217234.cloudfunctions.net/reportVoiceUsage';

  let agoraClient = null;
  let localAudioTrack = null;
  let activeAppId = '';
  let activeChannel = '';
  let baseRoomCode = 'STRIKE_GLOBAL';
  let voiceChannelScope = 'ALL'; // 'ALL' | 'TEAM' | 'PARTY'
  let micMode = 'CONTINUOUS'; // 'CONTINUOUS' | 'PTT'
  let isJoinedVoice = false;
  let isMicMuted = false;
  let isSpeakerMuted = false;
  let isPttHolding = false;
  let remainingVoiceSec = 1800; // 30 mins default or synced from Android bridge
  let localTeam = 1;
  let localPlayerId = 'p_local';
  let localPlayerName = 'Soldier';

  const remoteUsers = {};
  const mutedRemoteUids = {};
  const speakingUids = {};

  let onVoiceStateChanged = null;
  let onRemoteNetworkPacket = null;

  function init(options) {
    options = options || {};
    localPlayerId = options.playerId || 'p_' + Math.floor(1000 + Math.random() * 9000);
    localPlayerName = options.playerName || 'Commando';
    baseRoomCode = options.roomCode || 'STRIKE_LOBBY';
    remainingVoiceSec = typeof options.voiceSeconds === 'number' ? options.voiceSeconds : 1800;
    onVoiceStateChanged = options.onVoiceStateChanged || function () {};
    onRemoteNetworkPacket = options.onRemoteNetworkPacket || function () {};

    // Listen to volume-indicator every 250ms when Agora is active
    setInterval(function () {
      if (isJoinedVoice && remainingVoiceSec > 0) {
        remainingVoiceSec = Math.max(0, remainingVoiceSec - 1);
        notifyVoiceUi();
      }
    }, 1000);
  }

  function computeChannelName() {
    const cleanBase = String(baseRoomCode || 'STRIKE6P').replace(/[^a-zA-Z0-9_-]/g, '').toUpperCase();
    if (voiceChannelScope === 'TEAM') {
      return 'STRIKE_' + cleanBase + '_TEAM_' + (localTeam || 1);
    }
    if (voiceChannelScope === 'PARTY') {
      return 'STRIKE_' + cleanBase + '_PARTY';
    }
    return 'STRIKE_' + cleanBase + '_ALL';
  }

  async function joinVoiceChannel(scopeOverride) {
    if (scopeOverride) {
      voiceChannelScope = scopeOverride;
    }
    if (isJoinedVoice) {
      await leaveVoiceChannel();
    }
    if (typeof window.AgoraRTC === 'undefined') {
      updateVoiceBadge('Voice Ready (Local Loop)');
      return false;
    }
    try {
      // Request audio permission from Android host first
      if (window.AndroidStrike && window.AndroidStrike.requestMicPermission) {
        window.AndroidStrike.requestMicPermission();
      }

      const channelName = computeChannelName();
      const numericUid = Math.floor(10000 + Math.random() * 89999);
      updateVoiceBadge('Connecting Voice...');

      const resp = await fetch(TOKEN_ENDPOINT, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          channelName: channelName,
          uid: numericUid,
          role: 'publisher'
        })
      });
      if (!resp.ok) throw new Error('Token HTTP ' + resp.status);
      const data = await resp.json();
      if (!data || !data.appId || !data.token) {
        throw new Error('Invalid Voice Token response');
      }

      activeAppId = data.appId;
      activeChannel = channelName;

      agoraClient = window.AgoraRTC.createClient({ mode: 'rtc', codec: 'vp8' });
      agoraClient.enableAudioVolumeIndicator();

      agoraClient.on('volume-indicator', function (volumes) {
        Object.keys(speakingUids).forEach(function (k) { speakingUids[k] = false; });
        volumes.forEach(function (v) {
          if (v.level > 8) {
            speakingUids[String(v.uid)] = true;
          }
        });
        notifyVoiceUi();
      });

      agoraClient.on('user-published', async function (user, mediaType) {
        await agoraClient.subscribe(user, mediaType);
        if (mediaType === 'audio') {
          remoteUsers[String(user.uid)] = user;
          if (!isSpeakerMuted && !mutedRemoteUids[String(user.uid)] && user.audioTrack) {
            user.audioTrack.play();
          }
          notifyVoiceUi();
        }
      });

      agoraClient.on('user-unpublished', function (user) {
        delete remoteUsers[String(user.uid)];
        delete speakingUids[String(user.uid)];
        notifyVoiceUi();
      });

      agoraClient.on('user-left', function (user) {
        delete remoteUsers[String(user.uid)];
        delete speakingUids[String(user.uid)];
        notifyVoiceUi();
      });

      await agoraClient.join(data.appId, channelName, data.token, numericUid);

      localAudioTrack = await window.AgoraRTC.createMicrophoneAudioTrack({
        AEC: true,
        ANS: true,
        AGC: true
      });
      await agoraClient.publish([localAudioTrack]);

      isJoinedVoice = true;
      if (micMode === 'PTT' && !isPttHolding) {
        await localAudioTrack.setMuted(true);
        isMicMuted = true;
      } else {
        await localAudioTrack.setMuted(false);
        isMicMuted = false;
      }

      updateVoiceBadge('LIVE: ' + voiceChannelScope);
      notifyVoiceUi();
      return true;
    } catch (err) {
      updateVoiceBadge('Voice Standby');
      notifyVoiceUi();
      return false;
    }
  }

  async function leaveVoiceChannel() {
    try {
      if (localAudioTrack) {
        localAudioTrack.stop();
        localAudioTrack.close();
        localAudioTrack = null;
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
    activeAppId = '';
    activeChannel = '';
    Object.keys(remoteUsers).forEach(function (k) { delete remoteUsers[k]; });
    Object.keys(speakingUids).forEach(function (k) { delete speakingUids[k]; });
    updateVoiceBadge('Voice Off');
    notifyVoiceUi();
  }

  async function toggleMicMute() {
    if (!isJoinedVoice) {
      await joinVoiceChannel();
      return !isMicMuted;
    }
    isMicMuted = !isMicMuted;
    if (localAudioTrack) {
      await localAudioTrack.setMuted(isMicMuted);
    }
    notifyVoiceUi();
    return !isMicMuted;
  }

  async function setPttPressed(pressed) {
    isPttHolding = !!pressed;
    if (!isJoinedVoice && pressed) {
      micMode = 'PTT';
      await joinVoiceChannel();
    }
    if (localAudioTrack) {
      isMicMuted = !isPttHolding;
      await localAudioTrack.setMuted(isMicMuted);
    }
    notifyVoiceUi();
  }

  function toggleSpeakerMute() {
    isSpeakerMuted = !isSpeakerMuted;
    Object.keys(remoteUsers).forEach(function (uid) {
      const u = remoteUsers[uid];
      if (u && u.audioTrack) {
        if (isSpeakerMuted || mutedRemoteUids[uid]) {
          u.audioTrack.stop();
        } else {
          u.audioTrack.play();
        }
      }
    });
    notifyVoiceUi();
    return !isSpeakerMuted;
  }

  function toggleMuteRemotePlayer(playerUid) {
    const key = String(playerUid);
    mutedRemoteUids[key] = !mutedRemoteUids[key];
    const u = remoteUsers[key];
    if (u && u.audioTrack) {
      if (mutedRemoteUids[key] || isSpeakerMuted) {
        u.audioTrack.stop();
      } else {
        u.audioTrack.play();
      }
    }
    notifyVoiceUi();
    return !!mutedRemoteUids[key];
  }

  async function switchVoiceScope(newScope, teamNum) {
    voiceChannelScope = newScope || 'ALL';
    if (typeof teamNum === 'number') localTeam = teamNum;
    if (isJoinedVoice) {
      await joinVoiceChannel(voiceChannelScope);
    } else {
      notifyVoiceUi();
    }
  }

  function updateVoiceBadge(text) {
    const el = document.getElementById('hud-voice-status-text');
    if (el) el.textContent = text;
  }

  function notifyVoiceUi() {
    if (onVoiceStateChanged) {
      onVoiceStateChanged({
        isJoined: isJoinedVoice,
        isMicMuted: isMicMuted,
        isSpeakerMuted: isSpeakerMuted,
        scope: voiceChannelScope,
        micMode: micMode,
        remainingSec: remainingVoiceSec,
        remoteCount: Object.keys(remoteUsers).length,
        speakingMap: speakingUids,
        mutedMap: mutedRemoteUids
      });
    }
  }

  // ---- Real-Time 6-Player Network State Broadcast (Online Firestore + Bluetooth RFCOMM) ----
  function broadcastPlayerState(transportMode, statePacket) {
    const raw = JSON.stringify(statePacket);
    if (transportMode === 'BLUETOOTH') {
      if (window.AndroidStrike && window.AndroidStrike.sendBluetoothPacket) {
        window.AndroidStrike.sendBluetoothPacket('STATE', raw);
      }
    } else if (transportMode === 'ONLINE' || transportMode === 'TOURNAMENT') {
      if (window.AndroidStrike && window.AndroidStrike.sendOnlineState) {
        window.AndroidStrike.sendOnlineState(raw);
      }
    }
  }

  function receivePacketFromHost(source, packetJson) {
    try {
      const parsed = typeof packetJson === 'string' ? JSON.parse(packetJson) : packetJson;
      if (onRemoteNetworkPacket) {
        onRemoteNetworkPacket(source, parsed);
      }
    } catch (_) {}
  }

  return {
    init,
    joinVoiceChannel,
    leaveVoiceChannel,
    toggleMicMute,
    setPttPressed,
    toggleSpeakerMute,
    toggleMuteRemotePlayer,
    switchVoiceScope,
    broadcastPlayerState,
    receivePacketFromHost,
    setRoomCode: function (code, team) {
      baseRoomCode = code || 'STRIKE6P';
      if (typeof team === 'number') localTeam = team;
    },
    isLocalSpeaking: function () {
      return isJoinedVoice && !isMicMuted;
    }
  };
})();
