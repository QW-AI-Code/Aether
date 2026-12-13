package studio.cluvex.aether.model

/**
 * 1.8.0 (ticket #151): the user-editable list of MASQUE server names (SNI).
 *
 * Field reports from inside Iran showed MASQUE over HTTP/2 being disrupted on
 * some IPv4 networks while the ClientHello carried the engine's built-in name
 * (`www.cloudflare.com`), and `chatgpt.com` getting through on the same line.
 * The default name is therefore `chatgpt.com`, and the user can keep a list -
 * one name per line - that the connection tries in order: names that the
 * pre-flight test sees blocked on the current network move to the end, a
 * failed MASQUE / MIM / Gool attempt moves on to the next name, and the name
 * that carried real traffic is remembered for that network.
 *
 * VALUE layer only (pure Kotlin, unit-tested): parsing, validation, de-duplication
 * and ordering. The runtime side lives in `core/MasqueSniRotation.kt`.
 */
object MasqueSniList {

    /** The name used when nothing else is known. */
    const val DEFAULT_SNI = "chatgpt.com"

    /** The list a fresh install (and "Restore defaults") starts from. */
    val DEFAULTS: List<String> = listOf(
        "chatgpt.com",
        "www.chatgpt.com",
        "chat.openai.com",
        "speed.cloudflare.com",
        "www.speedtest.net",
    )

    /** What "Add suggested names" appends (duplicates are dropped on merge). */
    val SUGGESTED: List<String> = listOf(
        "chatgpt.com",
        "www.chatgpt.com",
        "chat.openai.com",
        "ws.chatgpt.com",
        "android.chat.openai.com",
        "tcr9i.chat.openai.com",
        "chess.com",
        "cloudflareinsights.com",
        "grok.com",
        "elsevier.com",
        "app.hubspot.com",
        "ilovepdf.com",
        "tgju.org",
        "hcaptcha.com",
        "github.com",
        "sciencedirect.com",
        "researchgate.net",
        "hyundai.com",
        "verizon.com",
        "scopus.com",
        "sourceforge.net",
        "speedtest.net",
        "npmjs.com",
        "tandfonline.com",
        "speedtest.org",
        "speed.cloudflare.com",
        "www.speedtest.net",
    )

    /** Upper bound so a pasted wall of text can not make the pre-flight test endless. */
    const val MAX_NAMES = 64

    val DEFAULT_TEXT: String = DEFAULTS.joinToString("\n")

    /**
     * A single DNS host name: 1..253 chars, labels of 1..63 letters / digits /
     * hyphens (not at the edges), at least one dot, no trailing dot, not an IP.
     */
    fun isValidName(raw: String): Boolean {
        val v = raw.trim().lowercase()
        if (v.isEmpty() || v.length > 253 || !v.contains('.')) return false
        val labels = v.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        if (labels.all { l -> l.all { it in '0'..'9' } }) return false // dotted IPv4
        return labels.all { l ->
            l.first() != '-' && l.last() != '-' &&
                l.all { c -> c in 'a'..'z' || c in '0'..'9' || c == '-' }
        }
    }

    /** One entry per line (commas, spaces and semicolons also separate). */
    private fun tokens(raw: String): List<String> =
        raw.split('\n', '\r', ',', ';', ' ', '\t')
            .map { it.trim().trimEnd('.').lowercase() }
            .filter { it.isNotEmpty() }

    /** Valid, de-duplicated names in the order typed (at most [MAX_NAMES]). */
    fun parse(raw: String): List<String> =
        tokens(raw).filter(::isValidName).distinct().take(MAX_NAMES)

    /** Entries the user typed that are not a usable host name (shown as an error). */
    fun invalidEntries(raw: String): List<String> =
        tokens(raw).filterNot(::isValidName).distinct()

    /** The list the connection uses: the user's, or [DEFAULTS] when it is empty. */
    fun effective(raw: String): List<String> = parse(raw).ifEmpty { DEFAULTS }

    /** The canonical text form (one per line) the settings store keeps. */
    fun format(names: List<String>): String = names.joinToString("\n")

    /** [current] followed by every name of [extra] it does not have yet. */
    fun merge(current: String, extra: List<String>): String =
        format((parse(current) + extra.filter(::isValidName)).distinct().take(MAX_NAMES))

    /**
     * Order for one connection on one network:
     *  1. the name that last carried real traffic on this network ([remembered]),
     *  2. names that passed the pre-flight test, in the user's order,
     *  3. names that were not tested (no verdict),
     *  4. names the pre-flight test saw blocked - kept, but last.
     */
    fun order(
        names: List<String>,
        remembered: String?,
        passed: Set<String>,
        blocked: Set<String>,
    ): List<String> {
        val base = names.distinct()
        val head = remembered?.takeIf { it in base && it !in blocked }
        val rest = base.filter { it != head }
        val ok = rest.filter { it in passed && it !in blocked }
        val unknown = rest.filter { it !in passed && it !in blocked }
        val bad = rest.filter { it in blocked }
        return listOfNotNull(head) + ok + unknown + bad
    }
}
