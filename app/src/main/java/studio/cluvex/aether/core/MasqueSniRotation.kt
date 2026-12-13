package studio.cluvex.aether.core

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import studio.cluvex.aether.model.ConnectionProfile
import studio.cluvex.aether.model.MasqueSniList
import studio.cluvex.aether.model.Protocol
import studio.cluvex.aether.model.Tls24Options
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * 1.8.0 (ticket #151): runtime side of the MASQUE server-name list.
 *
 *  - [prepare]   once per connect: every name of the list gets a short TLS
 *                handshake towards the WARP MASQUE edge ON THE CURRENT NETWORK.
 *                A name the network resets / black-holes goes to the end of the
 *                list; the name that last carried real traffic here goes first.
 *  - [applyTo]   every MASQUE / MIM / Gool engine launch gets the current name
 *                (as `AETHER_MASQUE_SNI`, the variable the core already reads).
 *  - [failed]    a failed attempt moves on to the next name.
 *  - [verified]  the gate saw real data cross the tunnel: the name is stored for
 *                this network and shown in Settings -> Connection.
 *
 * The probe sends a ClientHello and nothing else: no request, no credentials. It
 * accepts any certificate because the only question is whether the network lets
 * a handshake carrying that name complete (the engine still verifies the real
 * gateway itself). An explicit name in "Advanced core settings -> MASQUE server
 * name" stays authoritative: it is always tried first.
 */
object MasqueSniRotation {

    private const val TAG = "MasqueSni"
    private const val PREFS = "masque_sni_memory"
    private const val KEY_PREFIX = "ok:"

    /** WARP MASQUE edge (HTTP/2 over TCP 443). The handshake goes there, not to the named site. */
    private val PROBE_EDGES = listOf("162.159.198.1", "162.159.198.2")
    private const val PROBE_PORT = 443
    private const val PROBE_TIMEOUT_MS = 2_000
    private const val PREFLIGHT_BUDGET_MS = 4_500L

    data class Status(
        /** The name the current/last attempt used. */
        val current: String? = null,
        /** The name that carried real traffic on the current network, if any. */
        val verified: String? = null,
        val blocked: List<String> = emptyList(),
        val passed: List<String> = emptyList(),
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    @Volatile private var order: List<String> = emptyList()
    @Volatile private var index = 0
    @Volatile private var networkKey: String = NetworkIdentity.UNKNOWN
    @Volatile private var pinned: String? = null

    /** True for the protocols whose handshake carries the MASQUE SNI. */
    fun relevant(profile: ConnectionProfile): Boolean =
        // 1.8.0-r2: usesWarp, not usesAetherEngine (always true): Tor-only and the
        // Lantern modes build no MASQUE tunnel and must not wait for this test.
        profile.backend.usesWarp && profile.protocol != Protocol.WIREGUARD

    /** The list the user configured (or the defaults), with the advanced override first. */
    fun configured(profile: ConnectionProfile): List<String> {
        val explicit = Tls24Options.masqueSni(profile.masqueSni)
            ?.lowercase()?.takeIf(MasqueSniList::isValidName)
        return (listOfNotNull(explicit) + MasqueSniList.effective(profile.masqueSniList)).distinct()
    }

    fun remembered(context: Context, key: String): String? =
        runCatching { prefs(context).getString(KEY_PREFIX + key, null) }.getOrNull()

    /** Reads the verified name for the network the phone is on now (Settings UI). */
    fun rememberedHere(context: Context): String? = remembered(context, NetworkIdentity.key(context))

    /**
     * Builds the order for this connect. Never throws and never takes longer than
     * [PREFLIGHT_BUDGET_MS]; with no verdict at all the user's order is kept.
     */
    suspend fun prepare(context: Context, profile: ConnectionProfile) {
        val names = configured(profile)
        val key = NetworkIdentity.key(context)
        networkKey = key
        pinned = Tls24Options.masqueSni(profile.masqueSni)?.lowercase()
        val memory = remembered(context, key)
        // 1.8.0-r2: a name that already carried real traffic on THIS network goes
        // first anyway, so testing every name before each connect only delayed it
        // (2-6 s). The test now runs on a network without a verified name; a failed
        // attempt still moves on to the next name (failed()).
        val knownHere = memory != null && memory in names
        val verdicts = if (relevant(profile) && names.size > 1 && !knownHere) {
            preflight(names)
        } else {
            if (knownHere && relevant(profile)) {
                DiagnosticsLog.i(TAG, "MASQUE SNI preflight skipped: a verified name is known for this network.")
            }
            emptyMap<String, Verdict>()
        }
        val passed = verdicts.filterValues { it == Verdict.PASSED }.keys
        val blocked = verdicts.filterValues { it == Verdict.BLOCKED }.keys
        var ordered = MasqueSniList.order(names, memory, passed, blocked)
        pinned?.let { p -> if (p in ordered) ordered = listOf(p) + ordered.filter { it != p } }
        order = ordered
        index = 0
        _status.value = Status(
            current = ordered.firstOrNull(),
            verified = memory,
            blocked = ordered.filter { it in blocked },
            passed = ordered.filter { it in passed },
        )
        DiagnosticsLog.i(
            TAG,
            "MASQUE SNI order: ${ordered.joinToString(", ")}" +
                (if (blocked.isNotEmpty()) " | blocked here: ${blocked.joinToString(", ")}" else "") +
                (memory?.let { " | last verified here: $it" } ?: ""),
        )
    }

    /** The name the next MASQUE / MIM / Gool launch uses. */
    fun current(): String = order.getOrNull(index) ?: order.firstOrNull() ?: MasqueSniList.DEFAULT_SNI

    /** [profile] with the current name as its MASQUE SNI (unchanged for WireGuard). */
    fun applyTo(profile: ConnectionProfile): ConnectionProfile {
        if (!relevant(profile)) return profile
        if (order.isEmpty()) order = configured(profile)
        val sni = current()
        _status.value = _status.value.copy(current = sni)
        return profile.copy(masqueSni = sni)
    }

    /** The attempt that used [sni] failed: the next launch uses the next name. */
    fun failed(sni: String?) {
        if (order.size < 2 || sni == null || sni != current()) return
        index = (index + 1) % order.size
        val next = current()
        _status.value = _status.value.copy(current = next)
        DiagnosticsLog.w(TAG, "MASQUE SNI $sni did not carry traffic - trying $next next.")
    }

    /** Real traffic crossed a tunnel built with [sni]: remember it for this network. */
    fun verified(context: Context, sni: String?) {
        if (sni.isNullOrBlank()) return
        val key = networkKey.takeIf { it != NetworkIdentity.UNKNOWN } ?: NetworkIdentity.key(context)
        runCatching { prefs(context).edit().putString(KEY_PREFIX + key, sni).apply() }
        _status.value = _status.value.copy(current = sni, verified = sni)
        DiagnosticsLog.i(TAG, "MASQUE SNI verified with real traffic on this network: $sni")
    }

    /** "Restore defaults" also forgets what was learned per network. */
    fun forget(context: Context) {
        runCatching { prefs(context).edit().clear().apply() }
        _status.value = Status()
        order = emptyList()
        index = 0
    }

    // ------------------------------------------------------------------ probe

    enum class Verdict { PASSED, BLOCKED, UNKNOWN }

    /**
     * 1.8.0-r2: a HARD deadline. The probes are blocking socket calls, which
     * coroutine cancellation cannot interrupt, so the old `withTimeoutOrNull`
     * still waited for the slowest handshake. invokeAll returns at the deadline
     * and every probe that has not answered keeps no verdict.
     */
    private suspend fun preflight(names: List<String>): Map<String, Verdict> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val pool = java.util.concurrent.Executors.newCachedThreadPool()
        try {
            val edges = pool.invokeAll(
                PROBE_EDGES.map { ip -> java.util.concurrent.Callable { ip.takeIf { reachable(it) } } },
                PROBE_TIMEOUT_MS + 200L, java.util.concurrent.TimeUnit.MILLISECONDS,
            )
            val edge = edges.firstNotNullOfOrNull { f -> runCatching { if (f.isCancelled) null else f.get() }.getOrNull() }
                ?: return@withContext emptyMap<String, Verdict>() // the edge itself is unreachable: no verdict on names
            val left = (PREFLIGHT_BUDGET_MS - (System.currentTimeMillis() - started)).coerceAtLeast(500L)
            val futures = pool.invokeAll(
                names.map { name -> java.util.concurrent.Callable { name to probe(edge, name) } },
                left, java.util.concurrent.TimeUnit.MILLISECONDS,
            )
            futures.mapNotNull { f -> runCatching { if (f.isCancelled) null else f.get() }.getOrNull() }.toMap()
        } finally {
            pool.shutdownNow()
        }
    }

    private fun reachable(ip: String): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(ip, PROBE_PORT), PROBE_TIMEOUT_MS); true }
    }.getOrDefault(false)

    private fun probe(edge: String, name: String): Verdict {
        val raw = Socket()
        return try {
            raw.connect(InetSocketAddress(edge, PROBE_PORT), PROBE_TIMEOUT_MS)
            raw.soTimeout = PROBE_TIMEOUT_MS
            val ssl = probeContext.socketFactory.createSocket(raw, name, PROBE_PORT, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply { serverNames = listOf(SNIHostName(name)) }
            ssl.use { it.startHandshake() }
            Verdict.PASSED
        } catch (_: SocketTimeoutException) {
            Verdict.BLOCKED // ClientHello swallowed: the classic SNI black-hole
        } catch (e: SSLHandshakeException) {
            // A reset / EOF in the middle of the handshake is the network; a TLS
            // alert from the edge (e.g. unknown name) is an answer, not a block.
            if (e.message.orEmpty().contains("reset", true) || e.message.orEmpty().contains("closed", true)) {
                Verdict.BLOCKED
            } else {
                Verdict.PASSED
            }
        } catch (_: IOException) {
            Verdict.BLOCKED
        } catch (_: Exception) {
            Verdict.UNKNOWN
        } finally {
            runCatching { raw.close() }
        }
    }

    /** Handshake-only context: see the class comment for why any certificate is accepted. */
    private val probeContext: SSLContext by lazy { buildProbeContext() }

    // `@SuppressLint` cannot target a delegated property (Kotlin compile error
    // in the 1.8.0 CI run), so it sits on the function that builds the context.
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private fun buildProbeContext(): SSLContext {
        val acceptAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        return SSLContext.getInstance("TLS").apply { init(null, acceptAll, SecureRandom()) }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
