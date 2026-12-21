package studio.cluvex.aether.ui.announcements

/**
 * The announcements shown in the "What's new" dialog and kept in
 * Settings → پیام‌ها و اطلاعیه‌ها.
 *
 * ## Inline markup used in the strings below
 *
 *  * `**…**`  strong (pure white, bold)
 *  * `*…*`    emphasis (italic)
 *  * `{…}`    a LEFT-TO-RIGHT island - the Compose equivalent of `<bdi>` /
 *             `<span dir="ltr">`. It is rendered between U+2066 LEFT-TO-RIGHT
 *             ISOLATE and U+2069 POP DIRECTIONAL ISOLATE, so English words,
 *             protocol names and chain arrows (`{Config → Psiphon}`) are laid out
 *             LTR internally while the brackets and punctuation around them keep
 *             the Persian paragraph's direction. EVERY Latin run goes in braces.
 *  * `\n`     a line break inside the same block (the HTML `<br>`).
 *
 * To publish news for a new version, add an [Announcement] at the TOP of [all].
 */
data class Announcement(
    /** The versionName this announcement belongs to, e.g. "1.8.0". */
    val version: String,
    /** Short title for the archive list. */
    val shortTitle: String,
    val blocks: List<AnnouncementBlock>,
)

sealed interface AnnouncementBlock {
    /** `<h2>` / `<h3>` in the accent colour. */
    data class Heading(val text: String, val large: Boolean = false) : AnnouncementBlock

    /** A paragraph; [note] is the smaller, muted `#94a3b8` hint style. */
    data class Paragraph(val text: String, val note: Boolean = false) : AnnouncementBlock

    /** `<ul>`. */
    data class Bullets(val items: List<String>) : AnnouncementBlock

    /** `<ol>`, numbered with Persian digits. */
    data class Numbered(val items: List<String>) : AnnouncementBlock

    /** The amber "important" box with the start-side (right, in RTL) border. */
    data class Warning(val text: String) : AnnouncementBlock
}

object Announcements {

    private val v190 = Announcement(
        version = "1.9.0",
        shortTitle = "تازه‌های نسخهٔ 1.9.0",
        blocks = listOf(
            AnnouncementBlock.Heading("تازه‌های نسخهٔ {1.9.0}", large = true),
            AnnouncementBlock.Bullets(listOf(
                "🧩 **موتور هستهٔ اتر به نسخهٔ {2.5.0} ارتقا یافت:** بخش‌های {MASQUE}، {Masque-in-Masque}، {Gool} و {WireGuard} هرکدام به ماژول جداگانهٔ خودشان منتقل شدند. همهٔ رفتارهای تنظیم‌شدهٔ قبلی — کنترل ازدحام {TCP} (برای جلوگیری از افت سرعت)، اتصال سریع با بودجهٔ {RTT}، زنجیرهٔ {Tor → Psiphon}، و تلاش اول با {QUIC} در {Masque-in-Masque} — روی ساختار جدید بازبینی و حفظ شده‌اند؛ چیزی از پشت‌صحنه برای شما تغییر نمی‌کند.",
                "🌐 **پیشوند {NAT64} برای شبکه‌های فقط-{IPv6}:** موتور حالا می‌تواند از طریق پیشوند {NAT64} (خودکار، خاموش، کد کشور یا پیشوند {/96} دستی) به سرویس‌های {IPv4} برسد؛ کنترل تازه‌اش در تنظیمات پیشرفته (بخش {API}/{SNI}) اضافه شد. خالی = خاموش؛ اتصال‌های معمولی تغییری نمی‌کنند.",
                "🛡️ **پایداری اتصال مجدد:** بررسی بودجهٔ {RTT} برای اتصال سریع و «کف {RTT}» اسکن مجدد، که در {1.8.0} برای {WireGuard}/{Gool} و {MASQUE} اضافه شده بود، با ساختار جدید موتور هماهنگ و دوباره تأیید شد.",
                "🏗️ **پایداری بیلد:** وابستگی‌های موتور و فایل قفل آن‌ها ({Cargo.lock}) با نسخهٔ جدید هسته هم‌تراز شدند؛ پین نسخهٔ {smoltcp} که برای رفع مشکل کندی آپلود لازم بود همچنان حفظ شده است.",
            )),
        ) + listOf(
            AnnouncementBlock.Heading("🛠 اگر به هیچ وجه متصل نشدید چه کنید؟"),
            AnnouncementBlock.Numbered(
                listOf(
                    "✈️ **ریست آی‌پی و شبکه:** در گوشی، دستگاه را ۲ تا ۳ دقیقه روی **حالت پرواز " +
                        "({Airplane Mode})** بگذارید؛ در اینترنت خانگی، مودم وای‌فای را ۳ دقیقه کاملاً خاموش " +
                        "کرده و مجدداً روشن کنید تا {IP} شما تغییر کند.",
                    "🔄 **تست و خطا:** گزینه‌های مختلف {DPI} را در برنامه تغییر دهید یا کانفیگ‌های اختصاصی " +
                        "سالم دیگری را در زنجیره‌ها تست کنید.",
                    "🚪 **کلام آخر و واقع‌بینانه:** اگر تمام حالت‌ها، کانکشن‌های اختصاصی، تنظیمات {DPI} و " +
                        "تغییرات شبکه را انجام دادید و باز هم نتیجه نگرفتید، متأسفانه پروتکل‌های روی دکل یا مرکز " +
                        "مخابراتی منطقهٔ شما دچار اختلال شدید زیرساختی هستند و در آن لحظه باید سراغ فیلترشکن‌ها " +
                        "و {VPN}‌های دیگر بروید.",
                ),
            ),
        ),
    )

    /** Newest first. */
    val all: List<Announcement> = listOf(v190)

    /** What the automatic dialog shows: this version's news, else the newest. */
    fun forVersion(versionName: String): Announcement =
        all.firstOrNull { it.version == versionName } ?: all.first()
}
