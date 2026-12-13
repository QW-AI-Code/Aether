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

    private val v180 = Announcement(
        version = "1.8.0",
        shortTitle = "تازه‌های نسخهٔ 1.8.0",
        blocks = listOf(
            AnnouncementBlock.Heading("تازه‌های نسخهٔ {1.8.0}", large = true),
            AnnouncementBlock.Bullets(listOf(
                "🏮 **لنترن، حالت اتصال تازه (آزمایشی):** هستهٔ متن‌باز {Lantern} مثل سایفون و تور داخل برنامه است و **هیچ سروری لازم نیست وارد کنید**؛ خودش یک کاربر رایگان می‌سازد، سرورهایش را با روش‌های ضدسانسور خودش پیدا می‌کند و وصل می‌شود. «تنظیمات ← اتصال ← بک‌اند شبکه» را باز کنید و {Lantern} یا {Lantern → Psiphon} را انتخاب کنید (در «زنجیرهٔ اتصال» هم نود {Lantern} هست) و «اتصال» را بزنید. اولین اتصال ممکن است ۱ تا ۳ دقیقه طول بکشد. اگر {Lantern} تنها جواب نداد، {Lantern → Psiphon} را امتحان کنید.",
                "🤝 **{Conduit} سایفون روشن شد:** هر وقت سایفون خودش مستقیم وصل می‌شود (مثلاً {Psiphon → Config})، از دستگاه داوطلبان خارج از کشور هم استفاده می‌کند؛ این مسیر وقتی سرورهای خود سایفون مسدودند هم جواب می‌دهد. تنظیمی لازم ندارد.",
                "🌐 **فهرست نام سرور {MASQUE} ({SNI}) با انتخاب خودکار:** طبق گزارش کاربران، اتصال {MASQUE} روی {HTTP/2} در بعضی شبکه‌های {IPv4} با نام پیش‌فرض {www.cloudflare.com} مختل شده و {chatgpt.com} جواب داده است. پیش‌فرض حالا {chatgpt.com} است و می‌توانید فهرست خودتان را وارد کنید.",
                "✍️ **چطور وارد کنم؟** «تنظیمات ← اتصال ← نام سرور {MASQUE} ({SNI})» را باز کنید و هر نام را در یک خط بنویسید، مثلاً {chatgpt.com}، {speed.cloudflare.com} و {www.speedtest.net}. دکمهٔ «افزودن نام‌های پیشنهادی» فهرست بلندتری اضافه می‌کند و «بازگردانی پیش‌فرض» فهرست اولیه را برمی‌گرداند. خط خالی، تکراری و نام نامعتبر نادیده گرفته می‌شود و اگر فهرست خالی بماند، فهرست پیش‌فرض استفاده می‌شود.",
                "🔁 **امتحان خودکار و هوشمند:** پیش از اتصال، نام‌ها روی همان شبکه تست می‌شوند و نام‌های مسدود به انتهای فهرست می‌روند. اگر تلاش {MASQUE}، {MASQUE×2} یا {Gool} شکست بخورد، تلاش بعدی با نام بعدی انجام می‌شود. نامی که ترافیک واقعی از آن رد شد برای همان شبکه ذخیره و در همان بخش نمایش داده می‌شود. فهرست بعد از بستن برنامه و اتصال دوباره حفظ می‌شود.",
                "📱 **برنامه‌های سیستمی در تونل تفکیکی ({#117}):** در «تنظیمات ← برنامه‌ها و پراکسی ← تونل تفکیکی ← انتخاب برنامه‌ها» گزینهٔ «نمایش برنامه‌های سیستمی» هست و برنامه‌های سیستمی دقیقاً مثل برنامه‌های معمولی انتخاب می‌شوند. برنامهٔ ورود به {Wi-Fi} عمومی ({Captive Portal}) از هر سازنده‌ای همیشه اول فهرست است و با روشن‌کردن نمایش برنامه‌های سیستمی، اجزای اعتبارسنجی شبکهٔ اندروید ({NetworkStack}) هم کنارش می‌آیند. هر برنامه با نام و آیکونش نمایش داده می‌شود و انتخاب‌ها بعد از بستن برنامه و هر اتصال دوباره حفظ می‌شوند.",
                "🏨 **ورود به {Wi-Fi} هتل، فرودگاه و کافه:** وقتی قطع هستید، «تونل تفکیکی» را روی «به‌جز انتخاب‌شده‌ها» بگذارید و در «انتخاب برنامه‌ها» برنامهٔ ورود را تیک بزنید تا صفحهٔ ورود بیرون از {VPN} و با اینترنت عادی باز شود. مسیر بقیهٔ برنامه‌ها تغییری نمی‌کند.",
                "🛑 **پیام روشن‌تر کیل‌سوییچ:** وقتی تونل برنمی‌گردد و کیل‌سوییچ اینترنت را می‌بندد، برنامه حالا می‌گوید چرا و با کدام دکمه می‌توانید دوباره وصل شوید یا اینترنت را بدون {VPN} برگردانید.",
                "🔧 **ساخت مطمئن‌تر رابط {VPN}:** اگر اندروید رابط {VPN} را بار اول نسازد، برنامه چند بار دوباره تلاش می‌کند و اگر باز نشد، دلیل واقعی (مثلاً فعال‌بودن یک {VPN} دیگر) را نشان می‌دهد.",
                "🧅 **به‌روزرسانی هسته‌ها:** {lyrebird} تازه‌ترین نسخه را امتحان می‌کند ({0.6.1} پشتیبان) و {Psiphon} روی کامیت سازگار {2956a96} ساخته می‌شود. هستهٔ {Psiphon 2.0.44} عمداً استفاده نشد، چون ترابرهای پشت {CDN} را که اتر لازم دارد ندارد. {Arti 0.46} بدون تغییر ماند.",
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
                        "تغییرات شبکه را انجام دادید و باز هم نتیجه نگرفتید، متأسفانه پروتکل‌ها روی دکل یا مرکز " +
                        "مخابراتی منطقهٔ شما دچار اختلال شدید زیرساختی هستند و در آن لحظه باید سراغ فیلترشکن‌ها " +
                        "و {VPN}‌های دیگر بروید.",
                ),
            ),
        ),
    )

    /** Newest first. */
    val all: List<Announcement> = listOf(v180)

    /** What the automatic dialog shows: this version's news, else the newest. */
    fun forVersion(versionName: String): Announcement =
        all.firstOrNull { it.version == versionName } ?: all.first()
}
