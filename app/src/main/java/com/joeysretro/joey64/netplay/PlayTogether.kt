package com.joeysretro.joey64.netplay

import android.content.Context
import android.net.wifi.WifiManager
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * Play together's rooms before the game starts (v2 screens 2026-11-06, netplay5 mockup 2026-11-10): hosting a
 * room (its code, the router line, the players, X moves one, Start the game), finding rooms on this Wi-Fi, and joining
 * one (by the list or a code) until the host starts. Then each device starts its game with the room's netplay extras
 * ([com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_HOST] / [com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_JOIN]):
 * the host's game opens the core's room server on the same port, and only once it's open are the others told to go.
 * No Joey64 server: on Wi-Fi the rooms find each other, elsewhere the code holds the host's address. Process-wide, so
 * the host's hand-over outlives the library screen.
 */
object PlayTogether {
    private const val TAG = "playtogether"
    /** Where the beacons go (the room ports are 45000-45007, [RoomCode]). */
    const val DISCOVERY_PORT = 45000
    private const val BEACON_MS = 1000L
    /** A room on the list that sent no beacon for this long is gone. */
    private const val ROOM_GONE_MS = 3500L
    private const val CONNECT_MS = 5000
    /** How long the host waits for its game's room server before telling the others the room closed. */
    private const val SERVER_WAIT_MS = 30_000L
    /** A joiner looking for the host's game's room after the lobby went (goWhenRoomOpens): one try, and the gap after. */
    private const val CONNECT_PROBE_MS = 1000
    private const val PROBE_GAP_MS = 300L
    /**
     * Connections that haven't said HELLO yet, and how long one may take (code audit 3, H6: anyone who reached the room's
     * port could open sockets without end, each holding one of Dispatchers.IO's 64 threads). Past it new ones are closed.
     */
    private const val MAX_WAITING = 4
    private const val HELLO_MS = 10_000L

    data class Me(val name: String, val device: String)
    /** [places]: how many players the room takes, the game's most (2026-11-10: a 2-player game's room has 2). */
    data class Game(val title: String, val md5: String, val file: String, val places: Int = 4)
    enum class Reach { Looking, Anywhere, RouterSaidNo, SharedAddress, AllPortsTaken }
    data class Player(val slot: Int, val name: String, val device: String, val pingMs: Int?, val you: Boolean, val host: Boolean, val thisWifi: Boolean,
                      /** The same for as long as they're in the room, whatever number they have (the host's list only). */ val id: Int = 0)

    sealed interface State
    data object Idle : State
    /**
     * [public]: on the worldwide list too (netplay6 mockup: rooms start Private). Every room shows on this Wi-Fi's
     * lists (2026-11-10); a private one is never on the worldwide list.
     */
    data class Hosting(val game: Game, val code: String?, val reach: Reach, val players: List<Player>, val public: Boolean,
                       val turned: Turned? = null) : State
    /** The last player turned away for their [version] (empty: 0.2.19 or older), until they get in. */
    data class Turned(val name: String, val version: String)
    data class Connecting(val hostName: String?) : State
    data class InRoom(val hostName: String, val game: Game, val players: List<Player>, val hostPing: Int?) : State
    /** How a join or a room ended before the game; the library shows it. */
    sealed interface Ended : State
    /** [hostName] null when the host gave none: the popup says "The host". */
    data class Closed(val hostName: String?) : Ended
    data class Full(val hostName: String?, val again: Target) : Ended
    data class Mismatch(val hostName: String?, val hostGame: Game, val mine: Game) : Ended
    /** The host has another version of Joey64, [version] (empty: 0.2.19 or older): both need the same one. */
    data class OtherVersion(val hostName: String?, val version: String) : Ended
    /** The host removed this device: from the room ([wasIn]), or as it tried to join that room again. */
    data class Removed(val hostName: String?, val wasIn: Boolean) : Ended
    /** [fromCode]: the player typed the room's code (else they picked it from a list). */
    data class Unreachable(val hostName: String?, val fromCode: Boolean = false) : Ended

    /** Where to join: an address from the list or a code ([fromCode]: typed, for what a failed join says). */
    data class Target(val ip: String, val port: Int, val hostName: String?, val fromCode: Boolean = false)

    data class FoundRoom(val ip: String, val port: Int, val hostName: String, val device: String, val game: String, val md5: String,
                         val players: Int, val code: String, val pingMs: Int?, val seenAt: Long, val version: String = "")

    /** The joiner's start: the room's game and the extras its game screen needs. */
    data class Go(val md5: String, val join: String, val name: String, val key: String? = null)

    /** This build's version, which everyone in a room must have. */
    val VERSION: String = com.joeysretro.joey64.BuildConfig.VERSION_NAME
    private val COMMIT = com.joeysretro.joey64.BuildConfig.GIT_COMMIT
    private fun logCommit(theirs: String) { if (theirs.isNotEmpty() && theirs != COMMIT) JLog.i(TAG, "the same version from another build: $theirs, this one is $COMMIT") }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** The router's way in, opened and closed in the order asked (Upnp::close joins its worker: never on the main thread, never two at once). */
    private val upnpQueue = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val _state = MutableStateFlow<State>(Idle)
    val state: StateFlow<State> = _state
    private val _rooms = MutableStateFlow<List<FoundRoom>>(emptyList())
    /** Rooms on this Wi-Fi, newest first, while [browse] runs. */
    val rooms: StateFlow<List<FoundRoom>> = _rooms
    private val _pings = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Pings to the public list's rooms by "ip:port" (their room port answers J64PING), while [browse] runs. */
    val pings: StateFlow<Map<String, Int>> = _pings
    private val _go = MutableStateFlow<Go?>(null)
    /** Set when the host says go: the library starts the game and calls [goTaken]. */
    val go: StateFlow<Go?> = _go
    fun goTaken() { _go.value = null }

    fun endedSeen() { if (_state.value is Ended) _state.value = Idle }

    // ---- finding rooms on this Wi-Fi ----

    private var browseJob: Job? = null
    private var multicast: WifiManager.MulticastLock? = null

    // The game's low-latency Wi-Fi lock (MainActivity.netWifiLockSet), held while rooms are looked for or a room is
    // open, so the pings show what the game will get (Android applies it only with the app in front and the screen on).
    private var lowLatency: WifiManager.WifiLock? = null
    @Volatile private var appContext: Context? = null

    @Synchronized private fun lowLatencyCheck() {
        val want = browseJob != null || server != null || joinSocket != null
        runCatching {
            if (want && lowLatency == null) {
                val wm = appContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
                lowLatency = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "joey64:netplay-lobby").apply { setReferenceCounted(false) }
            }
            val l = lowLatency ?: return
            if (want && !l.isHeld) { l.acquire(); JLog.i(TAG, "low-latency Wi-Fi lock on (held ${l.isHeld})") }
            else if (!want && l.isHeld) { l.release(); JLog.i(TAG, "low-latency Wi-Fi lock off") }
        }.onFailure { JLog.w(TAG, "low-latency Wi-Fi lock: $it") }
    }

    /** Listens for rooms on this Wi-Fi until [stopBrowsing]. */
    fun browse(context: Context) {
        if (browseJob?.isActive == true) return
        appContext = context.applicationContext
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        // Some Wi-Fi drivers drop broadcasts to apps without it.
        multicast = try { wifi?.createMulticastLock("joey64-rooms")?.apply { setReferenceCounted(false); acquire() } } catch (e: Exception) { null }
        browseJob = scope.launch {
            val sock = try {
                DatagramSocket(null).apply { reuseAddress = true; broadcast = true; soTimeout = 500; bind(InetSocketAddress(DISCOVERY_PORT)) }
            } catch (e: Exception) { JLog.w(TAG, "can't listen for rooms on this Wi-Fi: $e"); return@launch }
            JLog.i(TAG, "looking for rooms on this Wi-Fi")
            val buf = ByteArray(1500)
            // by "ip:port": each round is PingBurst.COUNT pings PingBurst.GAP_MS apart, the round's best shows
            val bursts = java.util.concurrent.ConcurrentHashMap<String, PingBurst>()
            val pinger = launch {
                while (isActive) {
                    val targets = (_rooms.value.map { it.ip to it.port } + RoomList.rooms.value.orEmpty().map { it.ip to it.port }).distinct()
                    for (i in 0 until PingBurst.COUNT) {
                        val t = System.currentTimeMillis()
                        val m = "J64PING\t$t".toByteArray()
                        for ((ip, port) in targets) try {
                            if (i == 0) bursts.getOrPut("$ip:$port") { PingBurst() }.start(t)
                            sock.send(DatagramPacket(m, m.size, InetAddress.getByName(ip), port))
                        } catch (e: Exception) { }
                        if (i < PingBurst.COUNT - 1) delay(PingBurst.GAP_MS)
                    }
                    delay(1000 - (PingBurst.COUNT - 1) * PingBurst.GAP_MS)
                }
            }
            try {
                while (isActive) {
                    val p = DatagramPacket(buf, buf.size)
                    val got = try { sock.receive(p); true } catch (e: java.net.SocketTimeoutException) { false }
                    val now = System.currentTimeMillis()
                    if (got && p.address != null) {
                        val text = String(p.data, p.offset, p.length, Charsets.UTF_8)
                        val ip = p.address.hostAddress ?: ""
                        LobbyLines.parseBeacon(text)?.let { b ->
                            if (!isOwnAddress(p.address)) upsertRoom(ip, b, now)
                        }
                        if (text.startsWith("J64PONG\t")) {
                            val t = text.substringAfter('\t').trim().toLongOrNull()
                            val ms = t?.let { bursts["$ip:${p.port}"]?.answer(it, now) }
                            if (ms != null) {
                                _rooms.value = _rooms.value.map { if (it.ip == ip && it.port == p.port) it.copy(pingMs = ms) else it }
                                _pings.value = _pings.value + ("$ip:${p.port}" to ms)
                            }
                        }
                    }
                    _rooms.value = _rooms.value.filter { now - it.seenAt < ROOM_GONE_MS }
                }
            } finally { pinger.cancel(); sock.close() }
        }
        lowLatencyCheck()
    }

    private fun upsertRoom(ip: String, b: LobbyLines.Beacon, now: Long) {
        val old = _rooms.value.firstOrNull { it.ip == ip && it.port == b.port }
        val r = FoundRoom(ip, b.port, b.hostName, b.device, b.game, b.md5, b.players, b.code, old?.pingMs, now, b.version)
        if (old == null) JLog.i(TAG, "a room on this Wi-Fi: ${b.game}, ${b.players} players")
        _rooms.value = listOf(r) + _rooms.value.filter { !(it.ip == ip && it.port == b.port) }
    }

    fun stopBrowsing() {
        browseJob?.cancel(); browseJob = null
        try { multicast?.release() } catch (e: Exception) { }
        multicast = null
        lowLatencyCheck()
        _rooms.value = emptyList()
        _pings.value = emptyMap()
    }

    // ---- hosting ----

    private class Joiner(val socket: Socket, val out: PrintWriter, val id: Int, val who: LobbyLines.Who, val thisWifi: Boolean) {
        val name get() = who.name
        val device get() = who.device
        val burst = PingBurst()
        val ping: Int? get() = burst.shown
        fun send(line: String) = synchronized(out) { out.print(line); out.print('\n'); out.flush(); !out.checkError() }
    }

    private var hostJob: Job? = null
    private var server: ServerSocket? = null
    private var udp: DatagramSocket? = null
    private var hostPort = 0
    private var hostMe: Me? = null
    private var hostGame: Game? = null
    /** Who has which number: null = this device (the host). */
    private val slots = LinkedHashMap<Joiner?, Int>()
    private val joinerIds = java.util.concurrent.atomic.AtomicInteger()
    /** Who the host removed from this room; kept in memory only, and gone with the room. Under [lock]. */
    private val removed = ArrayList<LobbyLines.Who>()
    /** The last one with another version ([Turned]). Under [lock]. */
    private var turned: Pair<LobbyLines.Who, String>? = null
    private val lock = Any()
    private var lanCode: String? = null
    private var outsideCode: String? = null
    private var reach = Reach.Looking

    /** Debug builds (`SHOW --es what net-reach-<state>`, `net-reach-off`): the next room takes this UPnP state
     *  (upnp.h) instead of the router's, to see each Reach line without changing the router. */
    @Volatile var debugRouterState: Int? = null
    @Volatile private var public = false

    /** Opens a room for [game] on the first free port of 45000-45007. False when none could be opened. */
    fun host(context: Context, me: Me, game: Game): Boolean {
        RouterAddress.set(context) // before the room asks the router for its port (NAT-PMP needs it)
        appContext = context.applicationContext
        leave()
        for (i in 0 until RoomCode.PORTS) {
            val port = RoomCode.BASE_PORT + i
            try {
                val s = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
                val u = try { DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(port)) } }
                    catch (e: Exception) { s.close(); throw e }
                server = s; udp = u; hostPort = port; break
            } catch (e: Exception) { JLog.i(TAG, "port $port is taken: $e") }
        }
        val s = server ?: run { JLog.e(TAG, "no room port free (45000-45007)"); return false }
        hostMe = me; hostGame = game
        synchronized(lock) { slots.clear(); slots[null] = 1; removed.clear(); turned = null }
        lanCode = lanAddress()?.let { RoomCode.encode(it, hostPort) }
        outsideCode = null
        reach = Reach.Looking
        public = false
        JLog.i(TAG, "room open for ${game.title} (${game.places} players) on port $hostPort (this Wi-Fi ${lanAddress() ?: "?"})")
        publishHost()
        val port = hostPort
        upnpQueue.execute { NativeBridge.netplayUpnpOpen(port) }
        hostJob = scope.launch {
            launch { acceptLoop(s) }
            launch { udpLoop() }
            launch { routerLoop() }
            while (isActive) {
                beacon()
                pingAll()
                delay(BEACON_MS)
            }
        }
        lowLatencyCheck()
        return true
    }

    private suspend fun routerLoop() {
        while (true) {
            // The count before the read: an answer between the two still wakes the wait below.
            val seen = NativeBridge.hostEvent(NativeBridge.EVENT_UPNP)
            val (st, outside) = NativeBridge.netplayOutside().split(' ', limit = 2).let { (debugRouterState ?: it.getOrNull(0)?.toIntOrNull() ?: 0) to it.getOrNull(1).orEmpty().trim() }
            val r = when (st) { 1 -> Reach.Looking; 2 -> Reach.Anywhere; 5 -> Reach.SharedAddress; 6 -> Reach.AllPortsTaken; 0 -> Reach.Looking; else -> Reach.RouterSaidNo }
            // The router may give another outside port than the room's own (another room on this network holds it).
            if (r == Reach.Anywhere) outsideCode = RoomCode.encode(outside.substringBeforeLast(':'), outside.substringAfterLast(':').toIntOrNull() ?: hostPort)
            if (r != reach) { reach = r; JLog.i(TAG, "the router: $r" + if (r == Reach.Anywhere) " (${com.joeysretro.joey64.LogMask.addresses(outside)})" else ""); publishHost() }
            if (st != 1 && st != 0) return
            // Woken when the router's answer changes (HostEvents Upnp; closing the room sets it Off), not read every
            // 250 ms. 60 s at most, in 2 s steps that stop once the room's scope is gone (audit 0.2.9 low: the native
            // wait can't be cancelled, so leaving held an IO thread up to 60 s).
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                var left = 60_000
                while (left > 0 && kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive != false &&
                    NativeBridge.waitHostEvent(NativeBridge.EVENT_UPNP, seen + 1, 2_000) < seen + 1) left -= 2_000
            }
            kotlinx.coroutines.yield() // cancelled meanwhile: stop here
        }
    }

    /** Connections not yet past HELLO ([MAX_WAITING]). */
    private val waiting = java.util.concurrent.atomic.AtomicInteger()

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val sock = try { s.accept() } catch (e: Exception) { return }
            if (waiting.incrementAndGet() > MAX_WAITING) {
                waiting.decrementAndGet()
                JLog.i(TAG, "a connection turned away: $MAX_WAITING are already waiting to say hello")
                try { sock.close() } catch (e: Exception) { }
                continue
            }
            scope.launch { serveJoiner(sock) }
        }
    }

    /** Serves one connection; it holds a [waiting] place until its HELLO is taken. */
    private fun serveJoiner(sock: Socket) {
        var joiner: Joiner? = null
        val helloed = java.util.concurrent.atomic.AtomicBoolean(false)
        fun stopWaiting() { if (helloed.compareAndSet(false, true)) waiting.decrementAndGet() }
        // No HELLO in time: the socket is closed, which ends a read however slowly its bytes come.
        val deadline = scope.launch { delay(HELLO_MS); if (!helloed.get()) { JLog.i(TAG, "a connection said no hello in time"); try { sock.close() } catch (e: Exception) { } } }
        try {
            sock.tcpNoDelay = true
            sock.soTimeout = 15_000
            val out = PrintWriter(sock.getOutputStream().bufferedWriter(Charsets.UTF_8))
            val input = sock.getInputStream().buffered()
            val me = hostMe ?: return; val game = hostGame ?: return
            synchronized(out) { out.print(LobbyLines.room(me.name, me.device, game.title, game.md5, game.file, VERSION, COMMIT) + "\n"); out.flush() }
            fun whoIs(f: List<String>) = LobbyLines.Who(sock.inetAddress?.hostAddress ?: "", f[2].ifEmpty { "Player" }, f[3])
            fun wasRemoved(who: LobbyLines.Who) = synchronized(lock) { removed.any { LobbyLines.same(it, who, isPrivate(sock.inetAddress)) } }
            fun turnAway(who: LobbyLines.Who, version: String) {
                JLog.i(TAG, "a player turned away: their Joey64 is ${version.ifEmpty { "0.2.19 or older" }}, this one is $VERSION")
                synchronized(lock) { turned = who to version }
                publishHost()
            }
            while (true) {
                val l = LobbyLines.readLine(input) ?: break
                val f = LobbyLines.split(l)
                when (f[0]) {
                    // A joiner that read this room's version and has another one.
                    "VERSION" -> {
                        if (joiner != null || f.size < 5) continue
                        val who = whoIs(f); val version = LobbyLines.version(f, 4)
                        if (version != VERSION && !wasRemoved(who)) turnAway(who, version)
                        break
                    }
                    "HELLO" -> {
                        if (joiner != null || f.size < 5) continue
                        val who = whoIs(f)
                        val thisWifi = isPrivate(sock.inetAddress)
                        // Older versions don't know REMOVED, so CLOSED follows it.
                        if (wasRemoved(who)) {
                            synchronized(out) { out.print("REMOVED\nCLOSED\n"); out.flush() }
                            JLog.i(TAG, "a player turned away: removed from this room before"); break
                        }
                        val version = LobbyLines.version(f, 5)
                        if (version != VERSION) {
                            synchronized(out) { out.print(LobbyLines.olderRoomLine(me.name, me.device, VERSION) + "\n"); out.flush() }
                            turnAway(who, version); break
                        }
                        logCommit(f.getOrElse(6) { "" })
                        val md5 = f[4].lowercase()
                        if (md5 != game.md5.lowercase()) { synchronized(out) { out.print("MISMATCH\n"); out.flush() }; JLog.i(TAG, "a player turned away: another copy"); break }
                        val j = Joiner(sock, out, joinerIds.incrementAndGet(), who, thisWifi)
                        val slot = synchronized(lock) { LobbyLines.freeSlot(slots.values, game.places)?.also { slots[j] = it } }
                        if (slot == null) { synchronized(out) { out.print("FULL\n"); out.flush() }; JLog.i(TAG, "a player turned away: the room is full"); break }
                        joiner = j
                        synchronized(lock) { if (turned?.let { LobbyLines.same(it.first, who, thisWifi) } == true) turned = null }
                        stopWaiting(); deadline.cancel()
                        j.send(LobbyLines.line("WELCOME", slot))
                        JLog.i(TAG, "player $slot (${j.device}) joined" + if (j.thisWifi) ", this Wi-Fi" else ", from outside")
                        publishHost(); sendPlayers()
                    }
                    "PING" -> joiner?.send(LobbyLines.line("PONG", f.getOrElse(1) { "" })) ?: synchronized(out) { out.print(LobbyLines.line("PONG", f.getOrElse(1) { "" }) + "\n"); out.flush() }
                    "PONG" -> f.getOrNull(1)?.toLongOrNull()?.let { t -> joiner?.burst?.answer(t, System.currentTimeMillis()) }
                    "BYE" -> break
                }
            }
        } catch (e: Exception) {
            // A socket this room closed itself (Close the room, a missed PING) ends the read as expected: not logged.
            if (joiner != null && !sock.isClosed) JLog.i(TAG, "a player's connection: $e")
        } finally {
            stopWaiting(); deadline.cancel()
            val j = joiner
            if (j != null && !handingOver) {
                // One the host removed is out of the list already ([remove]).
                val was = synchronized(lock) { slots.remove(j) }
                if (was != null) {
                    JLog.i(TAG, "player $was left the room")
                    publishHost(); sendPlayers()
                }
            }
            if (!handingOver) try { sock.close() } catch (e: Exception) { }
        }
    }

    private fun udpLoop() {
        val u = udp ?: return
        val buf = ByteArray(512)
        while (!u.isClosed) {
            val p = DatagramPacket(buf, buf.size)
            try { u.receive(p) } catch (e: Exception) { return }
            val text = String(p.data, p.offset, p.length, Charsets.UTF_8)
            // A joiner on this Wi-Fi with this room's code asks who has it, so it joins at the Wi-Fi address.
            if (text.startsWith("J64FIND\t")) try {
                val asked = RoomCode.clean(text.substringAfter('\t').trim())
                if (asked.isNotEmpty() && (asked == lanCode || asked == outsideCode)) {
                    val m = LobbyLines.line("J64HERE", asked, hostPort).toByteArray()
                    u.send(DatagramPacket(m, m.size, p.address, p.port))
                }
            } catch (e: Exception) { }
            if (text.startsWith("J64PING\t")) try {
                val m = ("J64PONG\t" + text.substringAfter('\t')).toByteArray()
                u.send(DatagramPacket(m, m.size, p.address, p.port))
            } catch (e: Exception) { }
        }
    }

    private fun beacon() {
        val u = udp ?: return; val me = hostMe ?: return; val game = hostGame ?: return
        val count = synchronized(lock) { slots.size }
        val m = LobbyLines.beacon(LobbyLines.Beacon(hostPort, me.name, me.device, game.title, game.md5, count, outsideCode ?: lanCode ?: "", VERSION)).toByteArray()
        for (b in broadcastAddresses()) try { u.send(DatagramPacket(m, m.size, b, DISCOVERY_PORT)) } catch (e: Exception) { }
    }

    private suspend fun pingAll() {
        val list = synchronized(lock) { slots.keys.filterNotNull() }
        for (i in 0 until PingBurst.COUNT) {
            val t = System.currentTimeMillis()
            for (j in list) {
                if (i == 0) j.burst.start(t)
                if (!j.send(LobbyLines.line("PING", t))) try { j.socket.close() } catch (e: Exception) { }
            }
            if (i < PingBurst.COUNT - 1) delay(PingBurst.GAP_MS)
        }
        if (list.isNotEmpty()) { publishHost(); sendPlayers() }
    }

    private fun entries(): List<LobbyLines.Entry> = synchronized(lock) {
        slots.map { (j, s) ->
            if (j == null) LobbyLines.Entry(s, hostMe?.name ?: "Host", hostMe?.device ?: "", "host", null)
            else LobbyLines.Entry(s, j.name, j.device, if (j.thisWifi) "wifi" else "online", j.ping)
        }.sortedBy { it.slot }
    }

    private fun sendPlayers() {
        val line = LobbyLines.line("PLAYERS") + "\t" + LobbyLines.players(entries())
        for (j in synchronized(lock) { slots.keys.filterNotNull() }) j.send(line)
    }

    private fun publishHost() {
        val game = hostGame ?: return
        // Only while the room is open (not after Start the game or Close the room).
        if (server == null || (_state.value !is Hosting && _state.value !is Idle)) return
        val players = synchronized(lock) {
            slots.map { (j, s) ->
                if (j == null) Player(s, hostMe?.name ?: "", hostMe?.device ?: "", null, you = true, host = true, thisWifi = true)
                else Player(s, j.name, j.device, j.ping, you = false, host = false, thisWifi = j.thisWifi, id = j.id)
            }.sortedBy { it.slot }
        }
        _state.value = Hosting(game, (if (reach == Reach.Anywhere) outsideCode else null) ?: lanCode, reach, players, public,
            synchronized(lock) { turned?.let { Turned(it.first.name, it.second) } })
        RoomList.hosting(if (public && reach == Reach.Anywhere) RoomList.Listing(hostMe?.name ?: "", hostMe?.device ?: "", game.title, game.md5,
            players.size, outsideCode ?: "", VERSION) else null)
    }

    /** Who can join (mockup screens 5-7): Private (the code, and this Wi-Fi) or Public (the worldwide list too). */
    fun setPublic(on: Boolean) {
        public = on
        JLog.i(TAG, "the room is now " + if (on) "public" else "private")
        publishHost()
    }

    /** X on a player (mockup screen 3): to the next number, swapping with whoever has it. */
    /** X on a player: they move to the next number (swapping); false when [slot] is empty. */
    fun movePlayer(slot: Int): Boolean {
        val places = hostGame?.places ?: 4
        synchronized(lock) {
            // The host's key is null, so look for the entry: an empty number has none and nothing moves.
            val entry = slots.entries.firstOrNull { it.value == slot } ?: return false
            val moved = LobbyLines.move(slots.toMap(), entry.key, places)
            slots.clear(); slots.putAll(moved)
        }
        JLog.i(TAG, "player $slot moved to ${LobbyLines.nextSlot(slot, places)}")
        publishHost()
        // Called from the UI (X): socket writes go off the main thread (StrictMode killed the launcher).
        scope.launch { sendPlayers() }
        return true
    }

    /** The host removes the player with this [Player.id]: they leave now, and can't join this room again. */
    fun remove(id: Int) {
        val j = synchronized(lock) {
            if (handingOver) return
            val j = slots.keys.firstOrNull { it?.id == id } ?: return
            JLog.i(TAG, "player ${slots.remove(j)} removed from the room"); removed += j.who
            j
        }
        publishHost()
        // Called from the UI: socket writes go off the main thread.
        scope.launch {
            j.send("REMOVED"); j.send("CLOSED")
            try { j.socket.close() } catch (e: Exception) { }
            sendPlayers()
        }
    }

    @Volatile private var handingOver = false

    /**
     * The host's extras for its own game: "port:players" and its own number, or null when no room is open; [keys] the
     * joiners' one-time keys by place ([LobbyLines.roomKeys]), which the game's room checks their registrations against.
     */
    data class HostStart(val serve: String, val join: String, val name: String, val keys: String)

    /**
     * Start the game: the others are told to wait, the room stops listening (its port is the game's room server's
     * from now on), and once this device's game has the server open the others are told to go.
     */
    fun startGame(): HostStart? {
        val s = server ?: return null
        val me = hostMe ?: return null
        val joiners = synchronized(lock) { handingOver = true; slots.keys.filterNotNull().map { it to slots[it]!! } }
        val count = joiners.size + 1
        // One key each, for the place it's given with (code audit 3, M21: anyone who reached the room's port could take
        // a joiner's place by registering first). Never logged: the session logs can be shared.
        val keys = joiners.associate { (j, _) -> j to LobbyLines.newKey() }
        val mySlot = synchronized(lock) { slots[null] ?: 1 }
        RoomList.hosting(null)
        hostJob?.cancel(); hostJob = null
        try { s.close() } catch (e: Exception) { }
        try { udp?.close() } catch (e: Exception) { }
        server = null; udp = null
        val port = hostPort
        JLog.i(TAG, "starting the game: $count players, this device is player $mySlot")
        _state.value = Idle
        scope.launch {
            for ((j, _) in joiners) j.send(LobbyLines.line("START", keys[j]!!))
            val t0 = System.currentTimeMillis()
            // The game's room server is up when the bridge says this device hosts a room: woken when it opens
            // (HostEvents RoomServer), [SERVER_WAIT_MS] at most.
            while (NativeBridge.netplayInfo().getOrElse(1) { 0 } == 0) {
                val seen = NativeBridge.hostEvent(NativeBridge.EVENT_ROOM_SERVER)
                if (NativeBridge.netplayInfo().getOrElse(1) { 0 } != 0) break
                val left = SERVER_WAIT_MS - (System.currentTimeMillis() - t0)
                if (left <= 0) break
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { NativeBridge.waitHostEvent(NativeBridge.EVENT_ROOM_SERVER, seen + 1, left.toInt()) }
            }
            val up = NativeBridge.netplayInfo().getOrElse(1) { 0 } != 0
            JLog.i(TAG, if (up) "the game's room is open after ${System.currentTimeMillis() - t0} ms: telling the others" else "the game's room didn't open: closing")
            for ((j, slot) in joiners) {
                j.send(if (up) LobbyLines.line("GO", slot, port, keys[j]!!) else "CLOSED")
                try { j.socket.close() } catch (e: Exception) { }
            }
            synchronized(lock) { slots.clear(); removed.clear(); turned = null }
            handingOver = false
        }
        return HostStart("$port:$count:auto", "127.0.0.1:$port:$mySlot", me.name,
            LobbyLines.roomKeys(joiners.associate { (j, slot) -> slot to keys[j]!! }))
    }

    /**
     * Debug builds only (SHOW net-room): Your room with a made-up second player and no server, socket or list entry, so
     * its screens (B asks Close the room?) can be checked without hosting. [leave] takes it away.
     */
    fun debugRoom(game: Game, turned: Turned? = null) {
        if (_state.value !is Idle) return
        _state.value = Hosting(game, "K7QM4XTP", Reach.Anywhere, listOf(
            Player(1, "You", android.os.Build.MODEL, null, you = true, host = true, thisWifi = true),
            Player(2, "Sam", "Odin 3", 42, you = false, host = false, thisWifi = true, id = 1)), public = false, turned = turned)
    }

    /** Debug builds only (SHOW net-joining): "Joining Sam's room…" with no socket; B (Cancel, [leave]) takes it away. */
    fun debugJoining() { if (_state.value is Idle) _state.value = Connecting("Sam") }

    /** Close the room (or leave one): the others are told, the router's way in is closed. */
    fun leave() {
        hostJob?.cancel(); hostJob = null
        // Called from the UI: the state changes here, the socket writes and the router go off the main thread.
        val wasHost = server != null
        val joiners = synchronized(lock) { slots.keys.filterNotNull() }
        val oldServer = server; val oldUdp = udp
        if (wasHost) {
            server = null; udp = null
            RoomList.hosting(null)
            JLog.i(TAG, "room closed")
        }
        synchronized(lock) { slots.clear(); removed.clear(); turned = null }
        joinJob?.cancel(); joinJob = null
        val oldJoin = joinSocket
        joinSocket = null
        if (wasHost) upnpQueue.execute { NativeBridge.netplayUpnpClose() }
        if (wasHost || oldJoin != null) scope.launch {
            if (wasHost) {
                for (j in joiners) { j.send("CLOSED"); try { j.socket.close() } catch (e: Exception) { } }
                try { oldServer?.close() } catch (e: Exception) { }
                try { oldUdp?.close() } catch (e: Exception) { }
            }
            oldJoin?.let { s -> try { PrintWriter(s.getOutputStream()).apply { print("BYE\n"); flush() } } catch (e: Exception) { }; try { s.close() } catch (e: Exception) { } }
        }
        if (_state.value !is Ended) _state.value = Idle
        lowLatencyCheck()
    }

    // ---- joining ----

    private var joinJob: Job? = null
    private var joinSocket: Socket? = null

    /**
     * After START the host's lobby went without a GO (Thor 2026-11-11: its game started in a fresh process because a
     * game had run in the launcher's process before, and the lobby died with the old process, so the joiner waited for
     * good). The game's room takes over the lobby's port, so this device goes once that port takes a connection again:
     * a connection that never registers is dropped by the room and isn't a player. False after [SERVER_WAIT_MS].
     */
    private suspend fun goWhenRoomOpens(me: Me, target: Target, slot: Int, game: Game?, key: String?): Boolean {
        val g = game ?: return false
        if (slot !in 1..4) return false
        JLog.i(TAG, "the host's lobby closed after START: looking for its game's room on port ${target.port}")
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < SERVER_WAIT_MS) {
            val open = try { Socket().use { it.connect(InetSocketAddress(target.ip, target.port), CONNECT_PROBE_MS) }; true } catch (e: java.io.IOException) { false }
            if (open) {
                JLog.i(TAG, "go: player $slot on port ${target.port} (the game's room answered after ${System.currentTimeMillis() - t0} ms)")
                _state.value = Idle
                _go.value = Go(g.md5, "${target.ip}:${target.port}:$slot", me.name, key)
                return true
            }
            delay(PROBE_GAP_MS)
        }
        JLog.i(TAG, "the host's game's room didn't open in ${SERVER_WAIT_MS / 1000} s")
        return false
    }

    /**
     * Joins the room at [target]. [findGame]: this library's game with that MD5 (the room says which game it plays);
     * [mine]: the game Play together was opened from, for the mismatch's "yours is".
     */
    fun join(me: Me, target: Target, mine: Game, findGame: (String) -> Game?) {
        leave()
        _state.value = Connecting(target.hostName)
        // Another player's public address stays out of the session log (Share logs; code audit 3, p1 L4).
        JLog.i(TAG, com.joeysretro.joey64.LogMask.addresses("joining a room at ${target.ip}:${target.port}"))
        joinJob = scope.launch {
            val sock = Socket()
            joinSocket = sock
            lowLatencyCheck()
            var hostName = target.hostName
            var game: Game? = null
            var hostGame = Game("", "", "")
            var pinger: Job? = null
            var gone = true
            var slot = 0
            // START came, then no GO: the host's game may have started in a fresh process (a game had run in its
            // launcher's process before), which ends the lobby with it, so this device looks for the game's room itself.
            var startedAt = 0L
            // START <key>: this place's key, so the fallback above can still register with the game's room (M21 keys).
            var startKey: String? = null
            var closed = false
            try {
                sock.connect(InetSocketAddress(target.ip, target.port), CONNECT_MS)
                sock.tcpNoDelay = true
                sock.soTimeout = 15_000
                val out = PrintWriter(sock.getOutputStream().bufferedWriter(Charsets.UTF_8))
                fun send(l: String) = synchronized(out) { out.print(l); out.print('\n'); out.flush() }
                val input = sock.getInputStream().buffered()
                var players = emptyList<Player>()
                var hostPing: Int? = null
                val hostBurst = PingBurst()
                pinger = launch {
                    while (isActive) {
                        delay(1000 - (PingBurst.COUNT - 1) * PingBurst.GAP_MS)
                        for (i in 0 until PingBurst.COUNT) {
                            val t = System.currentTimeMillis()
                            if (i == 0) hostBurst.start(t)
                            try { send(LobbyLines.line("PING", t)) } catch (e: Exception) { }
                            if (i < PingBurst.COUNT - 1) delay(PingBurst.GAP_MS)
                        }
                    }
                }
                while (isActive) {
                    val l = LobbyLines.readLine(input) ?: break
                    val f = LobbyLines.split(l)
                    when (f[0]) {
                        "ROOM" -> {
                            if (f.size < 7) break
                            hostName = f[2]
                            val version = LobbyLines.version(f, 7)
                            if (version != VERSION) {
                                JLog.i(TAG, "the room's Joey64 is ${version.ifEmpty { "0.2.19 or older" }}, this one is $VERSION: not joining")
                                try { send(LobbyLines.otherVersion(me.name, me.device, VERSION)) } catch (e: java.io.IOException) { }
                                _state.value = OtherVersion(f[2].ifEmpty { target.hostName }, version)
                                gone = false; break
                            }
                            logCommit(f.getOrElse(8) { "" })
                            hostGame = Game(f[4], f[5].lowercase(), f[6])
                            val have = findGame(hostGame.md5)
                            if (have == null) {
                                JLog.i(TAG, "the room plays ${hostGame.title} (${hostGame.md5}), not in this library")
                                _state.value = Mismatch(hostName, hostGame, mine)
                                gone = false; break
                            }
                            game = have
                            send(LobbyLines.hello(me.name, me.device, have.md5, VERSION, COMMIT))
                        }
                        "WELCOME" -> { slot = f.getOrNull(1)?.toIntOrNull() ?: 0; JLog.i(TAG, "in the room as player $slot") }
                        "PLAYERS" -> {
                            players = LobbyLines.parsePlayers(f.getOrElse(1) { "" }).map { e ->
                                Player(e.slot, e.name, e.device, if (e.where == "host") hostPing else null, you = e.slot == slot, host = e.where == "host", thisWifi = e.where == "wifi")
                            }
                            game?.let { _state.value = InRoom(hostName ?: "", it, players, hostPing) }
                        }
                        "PING" -> send(LobbyLines.line("PONG", f.getOrElse(1) { "" }))
                        "PONG" -> f.getOrNull(1)?.toLongOrNull()?.let { t ->
                            hostPing = hostBurst.answer(t, System.currentTimeMillis())
                            game?.let { g -> _state.value = InRoom(hostName ?: "", g, players.map { if (it.host) it.copy(pingMs = hostPing) else it }, hostPing) }
                        }
                        "FULL" -> { _state.value = Full(hostName, target.copy(hostName = hostName)); gone = false; break }
                        "REMOVED" -> { JLog.i(TAG, "removed from the room"); _state.value = Removed(hostName, wasIn = slot > 0); gone = false; break }
                        "MISMATCH" -> { _state.value = Mismatch(hostName, hostGame, mine); gone = false; break }
                        "START" -> { JLog.i(TAG, "the host is starting the game"); startKey = LobbyLines.parseKey(f.getOrNull(1)); startedAt = System.currentTimeMillis(); sock.soTimeout = (SERVER_WAIT_MS + 5000).toInt() }
                        "GO" -> {
                            val s = f.getOrNull(1)?.toIntOrNull() ?: slot
                            // It goes to the game as the player number: only 1 to 4 (code audit 3, p3 L7).
                            if (s !in 1..4) { JLog.w(TAG, "go: player $s isn't 1 to 4, leaving the room"); break }
                            // The game's room server takes over the room's port, so the game goes where the lobby was
                            // reached: from outside that is the router's outside port, which can differ from the host's own.
                            val port = target.port
                            val g = game ?: break
                            val key = LobbyLines.parseKey(f.getOrNull(3))
                            JLog.i(TAG, "go: player $s on port $port (the host's own ${f.getOrNull(2) ?: "?"})" + if (key == null) ", no key" else ", with its key")
                            _state.value = Idle
                            _go.value = Go(g.md5, "${target.ip}:$port:$s", me.name, key)
                            gone = false; break
                        }
                        "CLOSED" -> { closed = true; break }
                    }
                }
                if (gone && startedAt > 0 && !closed && joinSocket === sock && goWhenRoomOpens(me, target, slot, game, startKey)) gone = false
                if (gone && joinSocket === sock) { JLog.i(TAG, "the host closed the room"); _state.value = Closed(hostName) }
            } catch (e: Exception) {
                if (joinSocket !== sock) return@launch // left
                if (startedAt > 0 && !closed && goWhenRoomOpens(me, target, slot, game, startKey)) return@launch
                JLog.i(TAG, com.joeysretro.joey64.LogMask.addresses("can't reach ${target.ip}:${target.port}: $e"))
                _state.value = if (game == null) Unreachable(hostName, target.fromCode) else Closed(hostName)
            } finally {
                pinger?.cancel()
                try { sock.close() } catch (e: Exception) { }
                if (joinSocket === sock) joinSocket = null
                lowLatencyCheck()
            }
        }
    }

    /**
     * A room whose listing already says another version: its host is told who couldn't join ([Turned]), as [join] does once
     * the room answers. In the background; nothing shows here, and a room that is gone or now has this version hears nothing.
     */
    fun tellOtherVersion(me: Me, target: Target) {
        scope.launch {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(target.ip, target.port), CONNECT_MS)
                    s.soTimeout = CONNECT_MS
                    val f = LobbyLines.split(LobbyLines.readLine(s.getInputStream().buffered()) ?: return@use)
                    if (f[0] != "ROOM" || LobbyLines.version(f, 7).let { it.isEmpty() || it == VERSION }) return@use
                    s.getOutputStream().apply { write((LobbyLines.otherVersion(me.name, me.device, VERSION) + "\n").toByteArray(Charsets.UTF_8)); flush() }
                }
            } catch (e: java.io.IOException) { JLog.i(TAG, com.joeysretro.joey64.LogMask.addresses("the room of another version wasn't told: $e")) }
        }
    }

    /**
     * A typed code: null when it isn't one. A room on this Wi-Fi with that code (listed, or answering a J64FIND
     * broadcast) is joined at its Wi-Fi address, since many routers can't loop back to their own outside address.
     * Blocking (up to ~0.6 s): call off the main thread.
     */
    fun targetForCode(code: String): Target? {
        val c = RoomCode.clean(code)
        val room = RoomCode.decode(c) ?: return null
        _rooms.value.firstOrNull { RoomCode.clean(it.code) == c }?.let { return Target(it.ip, it.port, it.hostName) }
        findOnWifi(c)?.let { return it }
        return Target(room.ip, room.port, null)
    }

    private fun findOnWifi(code: String): Target? = try {
        DatagramSocket().use { s ->
            s.broadcast = true; s.soTimeout = 300
            val m = LobbyLines.line("J64FIND", code).toByteArray()
            var found: Target? = null
            for (round in 0 until 2) {
                if (found != null) break
                for (b in broadcastAddresses()) for (port in RoomCode.BASE_PORT until RoomCode.BASE_PORT + RoomCode.PORTS)
                    try { s.send(DatagramPacket(m, m.size, b, port)) } catch (e: Exception) { }
                val buf = ByteArray(256)
                val t0 = System.currentTimeMillis()
                while (found == null && System.currentTimeMillis() - t0 < 300) {
                    val p = DatagramPacket(buf, buf.size)
                    try { s.receive(p) } catch (e: java.net.SocketTimeoutException) { break }
                    val f = LobbyLines.split(String(p.data, p.offset, p.length, Charsets.UTF_8))
                    val port = f.getOrNull(2)?.toIntOrNull()
                    val ip = p.address?.hostAddress
                    if (f.size >= 3 && f[0] == "J64HERE" && RoomCode.clean(f[1]) == code && port != null && ip != null) {
                        JLog.i(TAG, "the room with that code is on this Wi-Fi at $ip:$port")
                        found = Target(ip, port, null)
                    }
                }
            }
            found
        }
    } catch (e: Exception) { JLog.w(TAG, "can't look for the code on this Wi-Fi: $e"); null }

    // ---- addresses ----

    private fun ipv4s(): List<Pair<NetworkInterface, java.net.InterfaceAddress>> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { n -> n.interfaceAddresses.filter { it.address is Inet4Address }.map { n to it } }
    } catch (e: Exception) { emptyList() }

    /** This device's Wi-Fi address (wlan first). */
    fun lanAddress(): String? = ipv4s().sortedBy { if (it.first.name.startsWith("wlan")) 0 else 1 }
        .firstOrNull { it.second.address.isSiteLocalAddress }?.second?.address?.hostAddress

    private fun broadcastAddresses(): List<InetAddress> =
        (ipv4s().mapNotNull { it.second.broadcast } + InetAddress.getByName("255.255.255.255")).distinct()

    private fun isOwnAddress(a: InetAddress) = ipv4s().any { it.second.address == a }

    private fun isPrivate(a: InetAddress?) = a != null && (a.isSiteLocalAddress || a.isLinkLocalAddress || a.isLoopbackAddress)
}
