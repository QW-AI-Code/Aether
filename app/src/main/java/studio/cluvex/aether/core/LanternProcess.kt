package studio.cluvex.aether.core

import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 1.8.0 (same version): Lantern's open-source core as a separate process.
 *
 * `liblantern.so` is radiance (github.com/getlantern/radiance, GPL-3.0) built
 * with its `novpn` tag plus Aether's launcher (`native/lantern/aetherlantern`):
 * a static linux executable shipped in jniLibs exactly like `libpsiphon.so` and
 * `libxray.so`. It opens ONE mixed SOCKS5/HTTP listener on loopback, registers
 * an anonymous free Lantern user on first start, fetches Lantern's server config
 * through Lantern's own censorship-resistant fetcher and connects by itself, so
 * the user enters no server at all.
 *
 * It prints `AETHER-LANTERN READY <addr>` once its listener carries traffic;
 * [awaitReady] waits for that line. Stdin stays open for the whole session: the
 * launcher runs with `-watch-stdin`, so it exits by itself when this app's
 * process dies and the pipe closes, and never outlives the VPN.
 *
 * It never loops back into the tunnel: like the engine, Psiphon and Xray it runs
 * in this app's uid, which the VPN interface excludes.
 */
class LanternProcess(private val nativeLibDir: String, private val filesDir: File) {

    @Volatile private var process: Process? = null
    private val ready = AtomicBoolean(false)

    /** The listener of the running process, 0 when stopped. */
    @Volatile var port: Int = 0
        private set

    fun available(): Boolean = File(nativeLibDir, BINARY).isFile

    fun isAlive(): Boolean = process?.isAlive == true

    fun isReady(): Boolean = ready.get() && isAlive()

    /**
     * Starts Lantern on 127.0.0.1:[listenPort].
     *
     * @param env extra environment, e.g. `SSL_CERT_FILE` (a static linux binary on
     *   Android has no CA store of its own; [PsiphonBootstrap] exports one).
     * @param resolvers DNS servers for the lookups made outside sing-box (Android
     *   has no /etc/resolv.conf).
     */
    fun start(listenPort: Int, env: Map<String, String>, resolvers: List<String>) {
        stop()
        val bin = File(nativeLibDir, BINARY)
        check(bin.isFile) { MISSING }
        val data = File(filesDir, DATA_DIR).apply { mkdirs() }
        val logs = File(data, "logs").apply { mkdirs() }
        val args = mutableListOf(
            bin.absolutePath,
            "-listen", "127.0.0.1:$listenPort",
            "-data", data.absolutePath,
            "-logs", logs.absolutePath,
            "-locale", "fa-IR",
            "-watch-stdin",
        )
        if (resolvers.isNotEmpty()) {
            args += "-dns"
            args += resolvers.joinToString(",")
        }
        val builder = ProcessBuilder(args)
            .directory(data)
            .redirectErrorStream(true)
        builder.environment().apply {
            putAll(env)
            put("HOME", data.absolutePath)
            put("TMPDIR", data.absolutePath)
            PROXY_VARS.forEach { remove(it) }
        }
        ready.set(false)
        port = listenPort
        val proc = builder.start()
        process = proc
        DiagnosticsLog.i(TAG, "Spawned $BINARY, listener 127.0.0.1:$listenPort")
        Thread({
            try {
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (line.startsWith(READY_MARK)) {
                            ready.set(true)
                            DiagnosticsLog.i(TAG, "Lantern is connected and listening on 127.0.0.1:$listenPort")
                        } else if (line.startsWith(STATUS_MARK)) {
                            DiagnosticsLog.i(TAG, studio.cluvex.aether.custom.XrayProcess.redact(line.removePrefix(STATUS_MARK).trim()))
                        } else if (line.isNotBlank()) {
                            DiagnosticsLog.d(TAG, studio.cluvex.aether.custom.XrayProcess.redact(line))
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                ready.set(false)
                DiagnosticsLog.w(TAG, "Lantern output stream closed.")
            }
        }, "lantern-log").apply { isDaemon = true }.start()
    }

    /** Waits until Lantern reports READY, the process dies or [timeoutMs] passes. */
    fun awaitReady(timeoutMs: Long, cancelled: () -> Boolean = { false }): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (ready.get()) return isAlive()
            if (!isAlive() || cancelled()) return false
            Thread.sleep(POLL_MS)
        }
        return false
    }

    fun stop() {
        val proc = process
        process = null
        ready.set(false)
        port = 0
        if (proc != null) {
            runCatching {
                // Closing stdin is the graceful stop (-watch-stdin): Lantern
                // disconnects and saves its state. Then the usual escalation.
                runCatching { proc.outputStream.close() }
                if (!proc.waitFor(GRACEFUL_EXIT_MS, TimeUnit.MILLISECONDS)) {
                    proc.destroy()
                    if (!proc.waitFor(GRACEFUL_EXIT_MS, TimeUnit.MILLISECONDS)) proc.destroyForcibly()
                }
            }
        }
    }

    companion object {
        const val BINARY = "liblantern.so"
        const val TAG = "lantern"
        const val MISSING = "This APK does not contain the Lantern core (liblantern.so)."

        /** First start registers a user and fetches the config through fronting: be patient. */
        const val START_TIMEOUT_MS = 180_000L

        private const val DATA_DIR = "lantern"
        private const val READY_MARK = "AETHER-LANTERN READY"
        private const val STATUS_MARK = "AETHER-LANTERN"
        private const val GRACEFUL_EXIT_MS = 1_500L
        private const val POLL_MS = 250L
        private const val PREFERRED_PORT = 18_890
        private val PROXY_VARS = listOf(
            "HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "NO_PROXY",
            "http_proxy", "https_proxy", "all_proxy", "no_proxy",
        )

        /** A free loopback port for Lantern's listener, never one of [avoid]. */
        fun pickPort(avoid: Set<Int>): Int {
            for (i in 0 until 60) {
                val candidate = PREFERRED_PORT + i
                if (candidate in avoid) continue
                val free = runCatching {
                    ServerSocket().use { s ->
                        s.reuseAddress = false
                        s.bind(InetSocketAddress("127.0.0.1", candidate))
                    }
                    true
                }.getOrDefault(false)
                if (free) return candidate
            }
            return ServerSocket(0).use { it.localPort }
        }
    }
}
