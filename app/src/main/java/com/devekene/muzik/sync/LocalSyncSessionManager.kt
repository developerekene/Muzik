package com.devekene.muzik.sync

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Immutable
import com.devekene.muzik.data.model.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

private const val TAG = "LocalSyncManager"
private const val NSD_SERVICE_TYPE = "_muziksync._tcp."

enum class SyncRole {
    IDLE,
    HOST,
    JOINED
}

@Immutable
data class DiscoveredSyncRoom(
    val serviceName: String,
    val hostAddress: String,
    val port: Int
)

@Immutable
data class SyncSessionState(
    val role: SyncRole = SyncRole.IDLE,
    val roomName: String = "",
    val hostIp: String = "",
    val controlPort: Int = 0,
    val connectedPeers: List<String> = emptyList(),
    val isDiscovering: Boolean = false,
    val discoveredRooms: List<DiscoveredSyncRoom> = emptyList(),
    val statusText: String = "Offline • Host or join a local Wi-Fi listening room",
    val clockOffsetMs: Long = 0L,
    val lastSyncedTrackTitle: String? = null,
    val errorMessage: String? = null
)

sealed interface SyncPlaybackCommand {
    data class LoadAndSyncTrack(
        val localFile: File,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val formatLabel: String,
        val positionMs: Long,
        val isPlaying: Boolean,
        val playbackSpeed: Float
    ) : SyncPlaybackCommand

    data class SyncTransport(
        val positionMs: Long,
        val isPlaying: Boolean,
        val playbackSpeed: Float
    ) : SyncPlaybackCommand
}

class LocalSyncSessionManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _state = MutableStateFlow(SyncSessionState())
    val state: StateFlow<SyncSessionState> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<SyncPlaybackCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<SyncPlaybackCommand> = _commands.asSharedFlow()

    // Host sockets & peers
    private var controlServerSocket: ServerSocket? = null
    private var httpServerSocket: ServerSocket? = null
    private var httpPort: Int = 0
    private var hostJob: Job? = null
    private var httpJob: Job? = null
    private var heartbeatJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private val peerWriters = CopyOnWriteArrayList<Pair<String, BufferedWriter>>()

    @Volatile
    private var hostCurrentTrack: AudioTrack? = null

    @Volatile
    private var hostPositionMs: Long = 0L

    @Volatile
    private var hostIsPlaying: Boolean = false

    @Volatile
    private var hostPlaybackSpeed: Float = 1f

    @Volatile
    private var hostStateUpdatedAtMs: Long = 0L

    // Client socket
    private var clientSocket: Socket? = null
    private var clientJob: Job? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var lastDownloadedTrackId: String? = null
    private var lastDownloadedFile: File? = null

    fun startHosting(roomName: String, initialTrack: AudioTrack?, positionMs: Long, isPlaying: Boolean, speed: Float) {
        stopSession()
        val cleanName = roomName.trim().ifBlank { "${Build.MODEL} Room" }.take(28)
        hostCurrentTrack = initialTrack
        hostPositionMs = positionMs
        hostIsPlaying = isPlaying
        hostPlaybackSpeed = speed
        hostStateUpdatedAtMs = System.currentTimeMillis()

        hostJob = scope.launch {
            try {
                val ctrlSocket = ServerSocket(0)
                val fileSocket = ServerSocket(0)
                controlServerSocket = ctrlSocket
                httpServerSocket = fileSocket
                httpPort = fileSocket.localPort
                val localIp = findLocalIpv4Address() ?: "127.0.0.1"

                _state.update {
                    it.copy(
                        role = SyncRole.HOST,
                        roomName = cleanName,
                        hostIp = localIp,
                        controlPort = ctrlSocket.localPort,
                        connectedPeers = emptyList(),
                        statusText = "Hosting \"$cleanName\" on $localIp:${ctrlSocket.localPort}",
                        lastSyncedTrackTitle = initialTrack?.title,
                        errorMessage = null
                    )
                }

                registerNsdService(cleanName, ctrlSocket.localPort)
                startHttpFileServer(fileSocket)
                startHeartbeatLoop()

                while (isActive && !ctrlSocket.isClosed) {
                    val peerSocket = try {
                        ctrlSocket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handlePeerConnection(peerSocket) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start host room", e)
                _state.update {
                    it.copy(
                        role = SyncRole.IDLE,
                        errorMessage = "Could not host Wi-Fi room: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    fun updateHostPlaybackState(
        track: AudioTrack?,
        positionMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float
    ) {
        if (_state.value.role != SyncRole.HOST) return
        hostCurrentTrack = track
        hostPositionMs = positionMs
        hostIsPlaying = isPlaying
        hostPlaybackSpeed = playbackSpeed
        hostStateUpdatedAtMs = System.currentTimeMillis()
        _state.update { it.copy(lastSyncedTrackTitle = track?.title) }
        scope.launch { broadcastStateToPeers() }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && _state.value.role == SyncRole.HOST) {
                delay(3000L)
                if (peerWriters.isNotEmpty() && hostCurrentTrack != null) {
                    broadcastStateToPeers()
                }
            }
        }
    }

    private fun handlePeerConnection(socket: Socket) {
        val peerName = socket.inetAddress?.hostAddress ?: "Peer"
        var writerEntry: Pair<String, BufferedWriter>? = null
        try {
            socket.tcpNoDelay = true
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
            writerEntry = peerName to writer
            peerWriters.add(writerEntry)
            updatePeerList()

            // Immediately send current playback state
            sendStateJson(writer)

            while (!socket.isClosed) {
                val line = reader.readLine() ?: break
                val msg = runCatching { JSONObject(line) }.getOrNull() ?: continue
                when (msg.optString("type")) {
                    "PING" -> {
                        val clientTs = msg.optLong("clientTs", 0L)
                        val pong = JSONObject().apply {
                            put("type", "PONG")
                            put("clientTs", clientTs)
                            put("hostTs", System.currentTimeMillis())
                        }
                        synchronized(writer) {
                            writer.write(pong.toString())
                            writer.newLine()
                            writer.flush()
                        }
                    }
                    "HELLO" -> {
                        val name = msg.optString("deviceName").ifBlank { peerName }
                        peerWriters.remove(writerEntry)
                        writerEntry = name to writer
                        peerWriters.add(writerEntry)
                        updatePeerList()
                        sendStateJson(writer)
                    }
                }
            }
        } catch (_: Exception) {
            // Peer disconnected
        } finally {
            writerEntry?.let { peerWriters.remove(it) }
            runCatching { socket.close() }
            updatePeerList()
        }
    }

    private fun updatePeerList() {
        val names = peerWriters.map { it.first }
        _state.update { it.copy(connectedPeers = names) }
    }

    private fun buildStatePayload(): JSONObject? {
        val track = hostCurrentTrack ?: return null
        val elapsedSinceUpdate = if (hostIsPlaying) {
            ((System.currentTimeMillis() - hostStateUpdatedAtMs) * hostPlaybackSpeed).toLong().coerceAtLeast(0L)
        } else 0L
        val currentPos = (hostPositionMs + elapsedSinceUpdate).coerceAtLeast(0L)
        val ip = _state.value.hostIp

        return JSONObject().apply {
            put("type", "STATE")
            put("trackId", track.id.toString())
            put("title", track.title)
            put("artist", track.artist)
            put("durationMs", track.durationMs)
            put("formatLabel", track.formatLabel)
            put("fileUrl", "http://$ip:$httpPort/current_track")
            put("positionMs", currentPos)
            put("isPlaying", hostIsPlaying)
            put("playbackSpeed", hostPlaybackSpeed.toDouble())
            put("hostTs", System.currentTimeMillis())
        }
    }

    private fun sendStateJson(writer: BufferedWriter) {
        val payload = buildStatePayload() ?: return
        runCatching {
            synchronized(writer) {
                writer.write(payload.toString())
                writer.newLine()
                writer.flush()
            }
        }
    }

    private fun broadcastStateToPeers() {
        val payload = buildStatePayload() ?: return
        val serialized = payload.toString()
        val dead = mutableListOf<Pair<String, BufferedWriter>>()
        for (entry in peerWriters) {
            val ok = runCatching {
                synchronized(entry.second) {
                    entry.second.write(serialized)
                    entry.second.newLine()
                    entry.second.flush()
                }
            }.isSuccess
            if (!ok) dead.add(entry)
        }
        if (dead.isNotEmpty()) {
            peerWriters.removeAll(dead.toSet())
            updatePeerList()
        }
    }

    private fun startHttpFileServer(serverSocket: ServerSocket) {
        httpJob?.cancel()
        httpJob = scope.launch {
            while (isActive && !serverSocket.isClosed) {
                val client = try {
                    serverSocket.accept()
                } catch (_: Exception) {
                    break
                }
                launch { serveCurrentTrackHttp(client) }
            }
        }
    }

    private fun serveCurrentTrackHttp(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            // Consume HTTP request headers
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val track = hostCurrentTrack
            val out = socket.getOutputStream()
            if (track == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                out.flush()
                return
            }

            val uri = Uri.parse(track.uriString)
            val input = when (uri.scheme) {
                "file" -> File(uri.path ?: "").takeIf { it.exists() }?.inputStream()
                else -> context.contentResolver.openInputStream(uri)
            }
            if (input == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                out.flush()
                return
            }

            input.use { stream ->
                val header = "HTTP/1.1 200 OK\r\nContent-Type: ${track.mimeType}\r\nConnection: close\r\n\r\n"
                out.write(header.toByteArray())
                stream.copyTo(out, bufferSize = 16 * 1024)
                out.flush()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Local HTTP track transfer error", e)
        } finally {
            runCatching { socket.close() }
        }
    }

    fun startDiscovery() {
        stopDiscovery()
        acquireMulticastLock()
        _state.update {
            it.copy(
                isDiscovering = true,
                discoveredRooms = emptyList(),
                errorMessage = null
            )
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) = Unit

            override fun onServiceFound(service: NsdServiceInfo?) {
                if (service == null) return
                if (!service.serviceType.contains("_muziksync")) return
                runCatching {
                    @Suppress("DEPRECATION")
                    nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                            val host = serviceInfo?.host?.hostAddress ?: return
                            val port = serviceInfo.port
                            val name = serviceInfo.serviceName ?: "Muzik Room"
                            val room = DiscoveredSyncRoom(name, host, port)
                            _state.update { current ->
                                val updated = (current.discoveredRooms.filterNot {
                                    it.hostAddress == host && it.port == port
                                } + room)
                                current.copy(discoveredRooms = updated)
                            }
                        }
                    })
                }
            }

            override fun onServiceLost(service: NsdServiceInfo?) {
                val lostName = service?.serviceName ?: return
                _state.update { current ->
                    current.copy(discoveredRooms = current.discoveredRooms.filterNot { it.serviceName == lostName })
                }
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                _state.update { it.copy(isDiscovering = false) }
            }

            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                _state.update {
                    it.copy(
                        isDiscovering = false,
                        errorMessage = "Wi-Fi discovery unavailable (code $errorCode). You can still join by IP & Port."
                    )
                }
            }

            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
                _state.update { it.copy(isDiscovering = false) }
            }
        }
        discoveryListener = listener
        runCatching {
            nsdManager?.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { e ->
            _state.update {
                it.copy(
                    isDiscovering = false,
                    errorMessage = e.localizedMessage ?: "Failed to scan Wi-Fi rooms."
                )
            }
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        releaseMulticastLock()
        _state.update { it.copy(isDiscovering = false) }
    }

    fun joinRoom(hostIp: String, port: Int, roomLabel: String = "$hostIp:$port") {
        stopSession()
        val trimmedIp = hostIp.trim()
        if (trimmedIp.isBlank() || port <= 0) {
            _state.update { it.copy(errorMessage = "Enter a valid local IP address and port.") }
            return
        }

        clientJob = scope.launch {
            try {
                _state.update {
                    it.copy(
                        statusText = "Connecting to $roomLabel…",
                        errorMessage = null
                    )
                }
                val socket = Socket()
                socket.connect(InetSocketAddress(trimmedIp, port), 5000)
                socket.tcpNoDelay = true
                clientSocket = socket

                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))

                // Send HELLO and initial clock PING
                val hello = JSONObject().apply {
                    put("type", "HELLO")
                    put("deviceName", Build.MODEL)
                }
                val ping = JSONObject().apply {
                    put("type", "PING")
                    put("clientTs", System.currentTimeMillis())
                }
                writer.write(hello.toString())
                writer.newLine()
                writer.write(ping.toString())
                writer.newLine()
                writer.flush()

                _state.update {
                    it.copy(
                        role = SyncRole.JOINED,
                        roomName = roomLabel,
                        hostIp = trimmedIp,
                        controlPort = port,
                        statusText = "Synced with $roomLabel over local Wi-Fi",
                        errorMessage = null
                    )
                }

                while (isActive && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    val msg = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    when (msg.optString("type")) {
                        "PONG" -> {
                            val sentAt = msg.optLong("clientTs", 0L)
                            val hostTs = msg.optLong("hostTs", 0L)
                            val now = System.currentTimeMillis()
                            val rtt = (now - sentAt).coerceAtLeast(0L)
                            val estimatedHostNow = hostTs + (rtt / 2L)
                            val offset = estimatedHostNow - now
                            _state.update { it.copy(clockOffsetMs = offset) }
                        }
                        "STATE" -> handleHostStateMessage(msg)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Join room failed or disconnected", e)
                _state.update {
                    it.copy(
                        role = SyncRole.IDLE,
                        statusText = "Disconnected from room",
                        errorMessage = "Could not connect to $trimmedIp:$port — make sure both devices are on the same Wi-Fi."
                    )
                }
            } finally {
                runCatching { clientSocket?.close() }
                clientSocket = null
                if (_state.value.role == SyncRole.JOINED) {
                    _state.update {
                        it.copy(role = SyncRole.IDLE, statusText = "Host ended the Listen Together room")
                    }
                }
            }
        }
    }

    private suspend fun handleHostStateMessage(msg: JSONObject) {
        val trackId = msg.optString("trackId")
        val title = msg.optString("title", "Shared Track")
        val artist = msg.optString("artist", "Host Library")
        val durationMs = msg.optLong("durationMs", 0L)
        val formatLabel = msg.optString("formatLabel", "AUDIO")
        val fileUrl = msg.optString("fileUrl")
        val basePosMs = msg.optLong("positionMs", 0L)
        val isPlaying = msg.optBoolean("isPlaying", false)
        val speed = msg.optDouble("playbackSpeed", 1.0).toFloat().coerceIn(0.5f, 2.0f)
        val hostTs = msg.optLong("hostTs", System.currentTimeMillis())

        val estimatedHostNow = System.currentTimeMillis() + _state.value.clockOffsetMs
        val transitDeltaMs = if (isPlaying) {
            ((estimatedHostNow - hostTs) * speed).toLong().coerceIn(0L, 4000L)
        } else 0L
        val compensatedPosMs = (basePosMs + transitDeltaMs).coerceAtLeast(0L)

        _state.update { it.copy(lastSyncedTrackTitle = title) }

        if (trackId != lastDownloadedTrackId || lastDownloadedFile?.exists() != true) {
            val cached = downloadHostTrack(fileUrl, trackId, formatLabel)
            if (cached != null) {
                lastDownloadedTrackId = trackId
                lastDownloadedFile = cached
                _commands.emit(
                    SyncPlaybackCommand.LoadAndSyncTrack(
                        localFile = cached,
                        title = title,
                        artist = artist,
                        durationMs = durationMs,
                        formatLabel = formatLabel,
                        positionMs = compensatedPosMs,
                        isPlaying = isPlaying,
                        playbackSpeed = speed
                    )
                )
            }
        } else {
            _commands.emit(
                SyncPlaybackCommand.SyncTransport(
                    positionMs = compensatedPosMs,
                    isPlaying = isPlaying,
                    playbackSpeed = speed
                )
            )
        }
    }

    private suspend fun downloadHostTrack(fileUrl: String, trackId: String, formatLabel: String): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = URL(fileUrl)
                val host = parsed.host
                val port = if (parsed.port > 0) parsed.port else 80
                val path = parsed.file.ifBlank { "/current_track" }
                val dir = File(context.cacheDir, "sync_tracks").apply { mkdirs() }
                val ext = formatLabel.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "audio" }
                val outFile = File(dir, "sync_${trackId.hashCode()}.$ext")

                // Use a direct LAN TCP socket so Android's usesCleartextTraffic="false"
                // continues protecting internet traffic while local Wi-Fi sync works on API 28+.
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 5_000)
                    socket.soTimeout = 15_000
                    val req = "GET $path HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
                    socket.getOutputStream().flush()

                    val input = socket.getInputStream().buffered(16 * 1024)
                    val headerBuf = java.io.ByteArrayOutputStream()
                    var prev3 = 0
                    var prev2 = 0
                    var prev1 = 0
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        headerBuf.write(b)
                        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                            break
                        }
                        prev3 = prev2
                        prev2 = prev1
                        prev1 = b
                        if (headerBuf.size() > 16 * 1024) break
                    }
                    val statusLine = headerBuf.toString(Charsets.US_ASCII.name()).lineSequence().firstOrNull().orEmpty()
                    if (!statusLine.contains(" 200")) {
                        throw java.io.IOException("Unexpected host HTTP response: $statusLine")
                    }
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 16 * 1024)
                    }
                }
                if (outFile.length() == 0L) null else outFile
            }.getOrElse {
                Log.e(TAG, "Failed downloading shared host track", it)
                null
            }
        }

    private fun registerNsdService(roomName: String, port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = roomName
            serviceType = NSD_SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo?) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onServiceUnregistered(arg0: NsdServiceInfo?) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            nsdManager?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopSession() {
        stopDiscovery()
        heartbeatJob?.cancel()
        heartbeatJob = null
        hostJob?.cancel()
        hostJob = null
        httpJob?.cancel()
        httpJob = null
        clientJob?.cancel()
        clientJob = null

        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null

        peerWriters.clear()
        runCatching { controlServerSocket?.close() }
        runCatching { httpServerSocket?.close() }
        runCatching { clientSocket?.close() }
        controlServerSocket = null
        httpServerSocket = null
        clientSocket = null
        lastDownloadedTrackId = null

        _state.update {
            SyncSessionState(
                statusText = "Offline • Host or join a local Wi-Fi listening room"
            )
        }
    }

    private fun findLocalIpv4Address(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock("muzik_nsd_lock")?.apply {
                setReferenceCounted(true)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    fun release() {
        stopSession()
        scope.cancel()
    }
}
