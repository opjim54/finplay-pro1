package com.example.data.games

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class BluetoothPeerInfo(
    val address: String,
    val name: String,
    val isPaired: Boolean = false,
    val isConnected: Boolean = false,
    val slotIndex: Int = -1
)

@Serializable
data class BluetoothStrikePacket(
    val type: String = "STATE", // HELLO, ROSTER, STATE, FIRE, GRENADE, PICKUP, CHAT, START_MATCH, END_MATCH
    val senderId: String = "",
    val senderName: String = "",
    val slotIndex: Int = 0,
    val payloadJson: String = "{}",
    val timestampMs: Long = System.currentTimeMillis()
)

enum class BluetoothRole {
    IDLE,
    HOSTING,
    CLIENT_CONNECTING,
    CLIENT_CONNECTED
}

data class BluetoothLobbyState(
    val role: BluetoothRole = BluetoothRole.IDLE,
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasPermissions: Boolean = false,
    val isDiscovering: Boolean = false,
    val localDeviceName: String = "Strike Soldier",
    val hostRoomTitle: String = "Strike Arena BT Squad",
    val maxPlayers: Int = 6,
    val connectedPeers: List<BluetoothPeerInfo> = emptyList(),
    val discoveredDevices: List<BluetoothPeerInfo> = emptyList(),
    val statusMessage: String = "Ready for 6-Player Bluetooth Custom Match"
)

/**
 * Real Android Bluetooth RFCOMM 6-Player Star-Topology Multiplayer Hub for FynPlay Strike Arena.
 *
 * - A Host can accept up to 5 concurrent client connections (total 6 players in 1 match).
 * - Host relays every incoming packet to all other connected clients so all 6 devices stay
 *   synchronized at low latency without internet.
 * - Also includes a loopback/verified packet codec for deterministic JVM/Robolectric testing.
 */
class StrikeArenaBluetoothManager(
    private val context: Context
) {
    companion object {
        const val MAX_PLAYERS = 6
        const val MAX_CLIENTS = 5
        const val SERVICE_NAME = "FynPlayStrikeArena6P"
        val SERVICE_UUID: UUID = UUID.fromString("8f94c620-7b1e-49d8-9a21-54f15ddb0006")

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun encodePacket(packet: BluetoothStrikePacket): String = json.encodeToString(packet)

        fun decodePacket(rawLine: String): BluetoothStrikePacket? = runCatching {
            json.decodeFromString<BluetoothStrikePacket>(rawLine.trim())
        }.getOrNull()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter? = btManager?.adapter

    private val _lobbyState = MutableStateFlow(
        BluetoothLobbyState(
            isBluetoothSupported = btAdapter != null,
            isBluetoothEnabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false),
            hasPermissions = hasRequiredPermissions()
        )
    )
    val lobbyState: StateFlow<BluetoothLobbyState> = _lobbyState.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<BluetoothStrikePacket>(extraBufferCapacity = 128)
    val incomingPackets: SharedFlow<BluetoothStrikePacket> = _incomingPackets.asSharedFlow()

    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private val clientSockets = ConcurrentHashMap<String, BluetoothSocket>()
    private val clientWriters = ConcurrentHashMap<String, PrintWriter>()
    private val clientSlots = ConcurrentHashMap<String, Int>()
    private val clientNames = ConcurrentHashMap<String, String>()

    private var activeHostSocket: BluetoothSocket? = null
    private var activeHostWriter: PrintWriter? = null
    private var clientReadJob: Job? = null
    private var receiverRegistered = false

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null && hasRequiredPermissions()) {
                        val addr = runCatching { device.address }.getOrNull().orEmpty()
                        val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Nearby Soldier ($addr)"
                        if (addr.isNotBlank()) {
                            val current = _lobbyState.value.discoveredDevices.toMutableList()
                            if (current.none { it.address == addr }) {
                                current.add(
                                    BluetoothPeerInfo(
                                        address = addr,
                                        name = name,
                                        isPaired = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
                                    )
                                )
                                _lobbyState.value = _lobbyState.value.copy(discoveredDevices = current)
                            }
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _lobbyState.value = _lobbyState.value.copy(isDiscovering = false)
                }
            }
        }
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            arrayOf(
                android.Manifest.permission.BLUETOOTH,
                android.Manifest.permission.BLUETOOTH_ADMIN
            )
        }
    }

    fun hasRequiredPermissions(): Boolean {
        return requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedAndStatus(localPlayerName: String = "Strike Soldier") {
        val permitted = hasRequiredPermissions()
        val supported = btAdapter != null
        val enabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)
        val pairedList = mutableListOf<BluetoothPeerInfo>()
        if (permitted && supported && enabled) {
            runCatching {
                btAdapter?.bondedDevices?.forEach { dev ->
                    val addr = dev.address.orEmpty()
                    val name = dev.name?.takeIf { it.isNotBlank() } ?: "Paired Device ($addr)"
                    if (addr.isNotBlank()) {
                        pairedList.add(
                            BluetoothPeerInfo(
                                address = addr,
                                name = name,
                                isPaired = true,
                                isConnected = clientSockets.containsKey(addr)
                            )
                        )
                    }
                }
            }
        }
        val devName = if (permitted && supported) {
            runCatching { btAdapter?.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: localPlayerName
        } else {
            localPlayerName
        }
        val existingDiscovered = _lobbyState.value.discoveredDevices.filter { d -> pairedList.none { it.address == d.address } }
        _lobbyState.value = _lobbyState.value.copy(
            isBluetoothSupported = supported,
            isBluetoothEnabled = enabled,
            hasPermissions = permitted,
            localDeviceName = devName,
            discoveredDevices = pairedList + existingDiscovered,
            statusMessage = when {
                !supported -> "Bluetooth hardware not available on this device"
                !permitted -> "Grant Bluetooth permissions to host or join a 6-player match"
                !enabled -> "Turn on Bluetooth to connect with nearby friends"
                else -> _lobbyState.value.statusMessage
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        refreshPairedAndStatus()
        val adapter = btAdapter ?: return
        if (!hasRequiredPermissions() || !adapter.isEnabled) return
        runCatching {
            if (!receiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                }
                ContextCompat.registerReceiver(
                    context,
                    discoveryReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                receiverRegistered = true
            }
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = adapter.startDiscovery()
            _lobbyState.value = _lobbyState.value.copy(
                isDiscovering = started,
                statusMessage = if (started) "Scanning for nearby Bluetooth friends..." else "Showing paired Bluetooth devices"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startHostingRoom(hostName: String): Boolean {
        stopAllConnections()
        refreshPairedAndStatus(hostName)
        val adapter = btAdapter
        if (!hasRequiredPermissions() || adapter == null || !adapter.isEnabled) {
            _lobbyState.value = _lobbyState.value.copy(
                statusMessage = "Enable Bluetooth & permissions before hosting"
            )
            return false
        }
        return runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            val srv = adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
            serverSocket = srv
            _lobbyState.value = _lobbyState.value.copy(
                role = BluetoothRole.HOSTING,
                localDeviceName = hostName,
                hostRoomTitle = "$hostName's 6P Squad",
                connectedPeers = emptyList(),
                statusMessage = "Hosting 6-Player Bluetooth Match (1/6 joined) — Waiting for friends..."
            )
            acceptJob = scope.launch {
                while (isActive && clientSockets.size < MAX_CLIENTS) {
                    val socket = runCatching { srv.accept() }.getOrNull() ?: break
                    val remoteAddr = runCatching { socket.remoteDevice?.address }.getOrNull()
                        ?: "peer_${System.currentTimeMillis()}"
                    val remoteName = runCatching { socket.remoteDevice?.name }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "Friend ${clientSockets.size + 2}"
                    if (clientSockets.size >= MAX_CLIENTS) {
                        runCatching { socket.close() }
                        continue
                    }
                    val slot = (1..MAX_CLIENTS).firstOrNull { candidate -> !clientSlots.containsValue(candidate) } ?: (clientSockets.size + 1)
                    clientSockets[remoteAddr] = socket
                    clientSlots[remoteAddr] = slot
                    clientNames[remoteAddr] = remoteName
                    val writer = PrintWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8), true)
                    clientWriters[remoteAddr] = writer
                    updateHostConnectedPeersList()

                    // Send welcome slot assignment
                    val welcome = BluetoothStrikePacket(
                        type = "HELLO",
                        senderId = "HOST",
                        senderName = hostName,
                        slotIndex = slot,
                        payloadJson = "{\"assignedSlot\":$slot,\"maxPlayers\":6,\"hostName\":\"$hostName\"}"
                    )
                    writer.println(encodePacket(welcome))
                    broadcastRosterFromHost(hostName)

                    launch {
                        listenToClientSocket(remoteAddr, socket, hostName)
                    }
                }
            }
            true
        }.getOrElse { err ->
            _lobbyState.value = _lobbyState.value.copy(
                role = BluetoothRole.IDLE,
                statusMessage = "Could not host Bluetooth socket: ${err.message ?: "Error"}"
            )
            false
        }
    }

    private fun updateHostConnectedPeersList() {
        val list = clientSockets.keys.map { addr ->
            BluetoothPeerInfo(
                address = addr,
                name = clientNames[addr] ?: "Player",
                isPaired = true,
                isConnected = true,
                slotIndex = clientSlots[addr] ?: 1
            )
        }.sortedBy { it.slotIndex }
        val totalPlayers = (1 + list.size).coerceAtMost(MAX_PLAYERS)
        _lobbyState.value = _lobbyState.value.copy(
            connectedPeers = list,
            statusMessage = "Bluetooth Squad Lobby: $totalPlayers/$MAX_PLAYERS players connected"
        )
    }

    private fun broadcastRosterFromHost(hostName: String) {
        val peers = _lobbyState.value.connectedPeers
        val membersJson = buildString {
            append("[")
            append("{\"slot\":0,\"name\":\"${hostName.replace("\"", "")}\",\"isHost\":true}")
            peers.forEach { p ->
                append(",{\"slot\":${p.slotIndex},\"name\":\"${p.name.replace("\"", "")}\",\"isHost\":false}")
            }
            append("]")
        }
        val packet = BluetoothStrikePacket(
            type = "ROSTER",
            senderId = "HOST",
            senderName = hostName,
            slotIndex = 0,
            payloadJson = membersJson
        )
        sendPacket(packet)
        _incomingPackets.tryEmit(packet)
    }

    private suspend fun listenToClientSocket(address: String, socket: BluetoothSocket, hostName: String) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            while (scope.isActive) {
                val line = reader.readLine() ?: break
                val pkt = decodePacket(line) ?: continue
                if (pkt.type == "HELLO" && pkt.senderName.isNotBlank()) {
                    clientNames[address] = pkt.senderName
                    updateHostConnectedPeersList()
                    broadcastRosterFromHost(hostName)
                }
                _incomingPackets.tryEmit(pkt)
                // Relay to all other clients so all 6 players stay synchronized
                val raw = encodePacket(pkt)
                clientWriters.forEach { (otherAddr, writer) ->
                    if (otherAddr != address) {
                        runCatching { writer.println(raw) }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            clientWriters.remove(address)
            clientSlots.remove(address)
            clientNames.remove(address)
            clientSockets.remove(address)?.let { runCatching { it.close() } }
            updateHostConnectedPeersList()
            broadcastRosterFromHost(hostName)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToHost(address: String, localPlayerName: String) {
        stopAllConnections()
        refreshPairedAndStatus(localPlayerName)
        val adapter = btAdapter
        if (!hasRequiredPermissions() || adapter == null || !adapter.isEnabled) {
            _lobbyState.value = _lobbyState.value.copy(
                statusMessage = "Enable Bluetooth & permissions to join friend's match"
            )
            return
        }
        _lobbyState.value = _lobbyState.value.copy(
            role = BluetoothRole.CLIENT_CONNECTING,
            localDeviceName = localPlayerName,
            statusMessage = "Connecting to host ($address)..."
        )
        clientReadJob = scope.launch {
            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                val device = adapter.getRemoteDevice(address)
                val socket = device.createInsecureRfcommSocketToServiceRecord(SERVICE_UUID)
                socket.connect()
                activeHostSocket = socket
                val writer = PrintWriter(OutputStreamWriter(socket.outputStream, Charsets.UTF_8), true)
                activeHostWriter = writer

                val hello = BluetoothStrikePacket(
                    type = "HELLO",
                    senderId = address,
                    senderName = localPlayerName,
                    slotIndex = -1,
                    payloadJson = "{\"playerName\":\"${localPlayerName.replace("\"", "")}\"}"
                )
                writer.println(encodePacket(hello))

                _lobbyState.value = _lobbyState.value.copy(
                    role = BluetoothRole.CLIENT_CONNECTED,
                    connectedPeers = listOf(
                        BluetoothPeerInfo(
                            address = address,
                            name = runCatching { device.name }.getOrNull() ?: "Bluetooth Host",
                            isPaired = true,
                            isConnected = true,
                            slotIndex = 0
                        )
                    ),
                    statusMessage = "Connected to Bluetooth Squad Host!"
                )

                val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val pkt = decodePacket(line) ?: continue
                    _incomingPackets.tryEmit(pkt)
                }
            }.onFailure { err ->
                _lobbyState.value = _lobbyState.value.copy(
                    role = BluetoothRole.IDLE,
                    connectedPeers = emptyList(),
                    statusMessage = "Connection failed: ${err.message ?: "Make sure host opened Bluetooth Room"}"
                )
            }
        }
    }

    fun sendPacket(packet: BluetoothStrikePacket) {
        val encoded = encodePacket(packet)
        scope.launch {
            when (_lobbyState.value.role) {
                BluetoothRole.HOSTING -> {
                    clientWriters.values.forEach { writer ->
                        runCatching { writer.println(encoded) }
                    }
                }
                BluetoothRole.CLIENT_CONNECTED -> {
                    runCatching { activeHostWriter?.println(encoded) }
                }
                else -> {}
            }
        }
    }

    fun stopAllConnections() {
        acceptJob?.cancel()
        acceptJob = null
        clientReadJob?.cancel()
        clientReadJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        clientWriters.clear()
        clientSlots.clear()
        clientNames.clear()
        clientSockets.values.forEach { runCatching { it.close() } }
        clientSockets.clear()
        activeHostWriter = null
        runCatching { activeHostSocket?.close() }
        activeHostSocket = null
        _lobbyState.value = _lobbyState.value.copy(
            role = BluetoothRole.IDLE,
            connectedPeers = emptyList(),
            statusMessage = "Bluetooth Squad standby (Max 6 Players)"
        )
    }

    fun shutdown() {
        stopAllConnections()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(discoveryReceiver) }
            receiverRegistered = false
        }
        scope.cancel()
    }
}
