<div dir="ltr" align="left">

## Aether 1.8.0

App version **1.8.0** · version code **21** (split codes 21001 ARMv7, 21002 ARM64, 21003 universal, 21004 x86_64) · engine core **2.4.0** (unchanged).
Installs over the previous Aether when signed with the same key (the bundled public CI test key is used by default). Only what is new in 1.8.0 is listed here.

### New: Lantern as a connection mode (experimental)

Lantern's open-source client core ([radiance](https://github.com/getlantern/radiance), GPL-3.0) now runs inside Aether, the same way Psiphon and Tor do. **You do not enter any server**: on its first start Lantern registers an anonymous free user, fetches its own server list through its own anti-censorship fetcher (domain fronting and similar) and connects by itself. Lantern is free and has no data cap in Iran.

Two new modes, at the end of the list:

| Mode | Path | Exit |
|---|---|---|
| **Lantern** | you → Lantern → internet | a Lantern server |
| **Lantern → Psiphon** | you → Lantern → Psiphon → internet | Psiphon |

**How to use it**

1. **Settings → Connection → Network backend** → choose **Lantern** (or **Lantern → Psiphon**). In the **connection chain** builder, Lantern is also offered as a node: one node `Lantern`, or two nodes `Lantern → Psiphon`.
2. Tap **Connect**. The **first** connect can take one to three minutes: Lantern creates its anonymous user and downloads its configuration. Later connects are faster.
3. If **Lantern** alone does not get through, try **Lantern → Psiphon**. If neither works on this network, switch back to Aether, Tor or Psiphon.

How it runs: `liblantern.so` is radiance built with its `novpn` tag plus Aether's small launcher (`native/lantern/aetherlantern`). It opens one SOCKS5/HTTP listener on `127.0.0.1` (port 18890 or the next free one), needs no root, and stops with the session. In **Lantern → Psiphon** the engine runs as plain Psiphon dialled through that listener, exactly like `Config → Psiphon`. Lantern carries UDP, so DNS and QUIC work.

Limits: experimental; Lantern's servers belong to Lantern, so its exit is theirs; Lantern cannot be a later hop (`Aether → Lantern` is not offered). The CI builds Lantern from a pinned radiance commit and **never fails the release because of it**: if that build breaks, the APK ships without `liblantern.so` and choosing a Lantern mode says *"This build has no Lantern core"*. Every other mode is unaffected.

### Psiphon: Conduit (in-proxy volunteers) switched on

Psiphon Conduit routes Psiphon users through devices of volunteers abroad; it keeps working where Psiphon's own server addresses are blocked. Aether used to switch it off completely. It is now **on** whenever Psiphon reaches its network **by itself** (for example in **Psiphon → Config** chains), with up to half of the connection attempts allowed to use a volunteer. Nothing to set. Behind another hop (Aether → Psiphon, Tor → Psiphon, Lantern → Psiphon, Config → Psiphon) Conduit stays off, because it needs direct UDP (WebRTC) that a SOCKS hop cannot carry; those chains behave exactly as before.


### MASQUE server name (SNI) list with automatic selection (ticket #151)

According to user reports, on some IPv4 networks MASQUE over HTTP/2 is disrupted while the handshake carries the engine's built-in name `www.cloudflare.com`, and that `chatgpt.com` got through on the same line.

- The default MASQUE server name is now **`chatgpt.com`**.
- **Settings → Connection → MASQUE server name (SNI)** holds an editable list, one name per line. The default list is `chatgpt.com`, `www.chatgpt.com`, `chat.openai.com`, `speed.cloudflare.com`, `www.speedtest.net`.
- **Add suggested names** appends a longer list (`ws.chatgpt.com`, `tcr9i.chat.openai.com`, `chess.com`, `grok.com`, `github.com`, `speedtest.net`, `npmjs.com`, …); **Restore defaults** brings back the default five.
- Input is validated: blank lines, duplicates and entries that are not a host name are ignored (the invalid ones are named under the field). An empty list uses the defaults. The list is saved with the profile, so it survives a restart and every reconnect.
- Before connecting, every name gets a short TLS handshake to the MASQUE edge **on the current network** (a ClientHello only; nothing else is sent). Names the network blocks move to the end of the list.
- When a MASQUE / MASQUE×2 / Gool attempt fails, the next attempt uses the next name.
- The name that carried real traffic (the smart gate passed) is remembered for that network and tried first next time. The section shows which name was verified on this network and which were blocked.
- A name set under *Advanced core settings → MASQUE server name* is still tried first.

**How to enter your own names:** open Settings → Connection → MASQUE server name (SNI) and type one name per line, for example:

```
chatgpt.com
speed.cloudflare.com
www.speedtest.net
```

Results can differ between operators.

### System apps in per-app bypass (split tunneling, ticket #117)

For hotel, airport, café, university and other public Wi-Fi that needs a captive-portal login while the VPN is on.

- **Settings → Apps & proxy → Split tunneling → Choose apps** has a **Show system apps** switch. System apps can be ticked exactly like regular apps.
- The public Wi-Fi sign-in app (Captive Portal) is always first in the list. Besides `com.android.captiveportallogin` and `com.google.android.captiveportallogin`, the sign-in app of any manufacturer is found through Android's captive-portal intent, whatever its package name.
- With **Show system apps** on, Android's network-validation components (NetworkStack, Tethering) are listed right after it and can be bypassed too.
- Every entry shows the app's name and icon (system apps included); system apps are tagged as such and the package name stays visible.
- The selection is saved with the profile, so it survives a restart, every reconnect and other settings changes. A selected app stays in the list even with **Show system apps** off, so it can always be unticked.
- With Split tunneling set to **Except selected**, the selected apps bypass the VPN and use the normal connection. The routing of regular apps is unchanged.
- **Only selected** mode: if none of the chosen apps is installed any more, the tunnel now behaves like Split tunneling *Off* (as with an empty selection) instead of also capturing Aether's own engine traffic.

**How to sign in to public Wi-Fi with Aether:** while disconnected, open Settings → Apps & proxy → Split tunneling, choose **Except selected**, tap **Choose apps**, tick the sign-in app at the top (turn on **Show system apps** to add the network components as well), tap **Done** and connect.

### Fixes

- **Kill switch (#131):** the lockdown message now says why traffic is blocked and what Connect / Disconnect do (a separate text for the strict kill switch).
- **VPN interface (#134):** creating the VPN interface is retried, and a failure shows the real reason (for example another VPN app being active) instead of a generic message.

### Bundled components

- **lyrebird:** the build tries the newest upstream tag (in each of its spellings, e.g. `lyrebird-0.8.1` / `0.9.0`) and falls back to `lyrebird-0.6.1`.
- **Psiphon** is built from the compatible CluvexStudio fork commit `2956a96`; the previous pin is the fallback. Upstream Psiphon 2.0.44 was deliberately not used: it lacks the CDN-fronted transports Aether needs.
- **Arti 0.46** is unchanged.
- **Build security:** the engine's `serde_json` is raised to **1.0.157** at build time (RUSTSEC-2026-0649, RUSTSEC-2026-0650, RUSTSEC-2026-0659). RUSTSEC-2026-0620 (`curve25519-dalek`) affects only its AVX-512 backend, which version 4.1.3 compiles only with a nightly compiler; the engine is built with stable Rust and the CI audit verifies this on every build.

</div>

<div dir="rtl" align="right">

## ‏Aether نسخهٔ 1.8.0

‏نسخهٔ برنامه <span dir="ltr">**1.8.0**</span> · کد نسخه <span dir="ltr">**21**</span> (کدهای تفکیکی: <span dir="ltr">21001</span> ARMv7، <span dir="ltr">21002</span> ARM64، <span dir="ltr">21003</span> universal، <span dir="ltr">21004</span> x86_64) · هستهٔ موتور <span dir="ltr">**2.4.0**</span> (بدون تغییر).
در صورت امضا با همان کلید، روی نسخهٔ قبلی نصب می‌شود. در این‌جا فقط تازه‌های نسخهٔ <bdi>1.8.0</bdi> آمده است.

### تازه: لنترن به‌عنوان حالت اتصال (آزمایشی)

هستهٔ متن‌باز کلاینت لنترن (<bdi>[radiance](https://github.com/getlantern/radiance)</bdi>، مجوز <bdi>GPL-3.0</bdi>) حالا مثل سایفون و تور داخل اتر اجرا می‌شود. **لازم نیست هیچ سروری وارد کنید**: لنترن در اولین اجرا یک کاربر رایگان و ناشناس می‌سازد، فهرست سرورهایش را با روش‌های ضدسانسور خودش (مثل <bdi>Domain Fronting</bdi>) دریافت می‌کند و خودش وصل می‌شود. لنترن در ایران رایگان و بدون محدودیت حجم است.

دو حالت تازه، در انتهای فهرست:

| حالت | مسیر | خروجی |
|---|---|---|
| **<bdi>Lantern</bdi>** | شما ← لنترن ← اینترنت | یک سرور لنترن |
| **<bdi>Lantern → Psiphon</bdi>** | شما ← لنترن ← سایفون ← اینترنت | سایفون |

**روش استفاده**

1. «تنظیمات ← اتصال ← بک‌اند شبکه» را باز کنید و **<bdi>Lantern</bdi>** (یا **<bdi>Lantern → Psiphon</bdi>**) را انتخاب کنید. در سازندهٔ **زنجیرهٔ اتصال** هم لنترن به‌عنوان یک نود آمده است: یک نود <bdi>Lantern</bdi>، یا دو نود <bdi>Lantern → Psiphon</bdi>.
2. «اتصال» را بزنید. **اولین** اتصال ممکن است یک تا سه دقیقه طول بکشد، چون لنترن کاربر ناشناسش را می‌سازد و تنظیماتش را دانلود می‌کند. اتصال‌های بعدی سریع‌ترند.
3. اگر **<bdi>Lantern</bdi>** به‌تنهایی رد نشد، **<bdi>Lantern → Psiphon</bdi>** را امتحان کنید. اگر هیچ‌کدام روی این شبکه کار نکرد، به اتر، تور یا سایفون برگردید.

نحوهٔ اجرا: <bdi>liblantern.so</bdi> همان <bdi>radiance</bdi> است که با برچسب <bdi>novpn</bdi> و همراه راه‌انداز کوچک اتر (<bdi>native/lantern/aetherlantern</bdi>) ساخته شده است. فقط یک شنوندهٔ <bdi>SOCKS5/HTTP</bdi> روی <bdi>127.0.0.1</bdi> باز می‌کند (پورت <bdi>18890</bdi> یا اولین پورت آزاد بعدی)، به روت نیاز ندارد و با پایان نشست متوقف می‌شود. در حالت **<bdi>Lantern → Psiphon</bdi>** موتور به‌صورت سایفون خالص از داخل همان شنونده وصل می‌شود، دقیقاً مثل <bdi>Config → Psiphon</bdi>. لنترن <bdi>UDP</bdi> را هم حمل می‌کند، پس <bdi>DNS</bdi> و <bdi>QUIC</bdi> کار می‌کنند. تله‌متری لنترن خاموش است.

محدودیت‌ها: آزمایشی است؛ سرورها متعلق به لنترن‌اند و خروجی هم مال آن‌هاست؛ لنترن فقط می‌تواند هاپ اول باشد (<bdi>Aether → Lantern</bdi> ارائه نمی‌شود). CI لنترن را از یک کامیت ثابت <bdi>radiance</bdi> می‌سازد و **هرگز به‌خاطر آن انتشار را متوقف نمی‌کند**: اگر ساخت آن شکست بخورد، <bdi>APK</bdi> بدون <bdi>liblantern.so</bdi> ساخته می‌شود و انتخاب حالت لنترن پیام «این نسخه هستهٔ لنترن را ندارد» می‌دهد. بقیهٔ حالت‌ها تغییری نمی‌کنند.

### سایفون: <bdi>Conduit</bdi> (داوطلبان <bdi>in-proxy</bdi>) روشن شد

<bdi>Psiphon Conduit</bdi> کاربران سایفون را از دستگاه داوطلبان خارج از کشور عبور می‌دهد و جایی که آدرس سرورهای خود سایفون مسدود است هم کار می‌کند. اتر قبلاً آن را کاملاً خاموش کرده بود. حالا هر وقت سایفون **خودش مستقیم** به شبکه‌اش وصل شود (مثلاً در زنجیره‌های **<bdi>Psiphon → Config</bdi>**)، <bdi>Conduit</bdi> **روشن** است و تا نیمی از تلاش‌های اتصال می‌توانند از یک داوطلب استفاده کنند. تنظیمی لازم ندارد. وقتی هاپ دیگری جلوی سایفون باشد (<bdi>Aether → Psiphon</bdi>، <bdi>Tor → Psiphon</bdi>، <bdi>Lantern → Psiphon</bdi>، <bdi>Config → Psiphon</bdi>) <bdi>Conduit</bdi> خاموش می‌ماند، چون به <bdi>UDP</bdi> مستقیم (<bdi>WebRTC</bdi>) نیاز دارد که از یک هاپ <bdi>SOCKS</bdi> رد نمی‌شود؛ این زنجیره‌ها دقیقاً مثل قبل کار می‌کنند.

### فهرست نام سرور <bdi>MASQUE</bdi> (<bdi>SNI</bdi>) با انتخاب خودکار (تیکت <bdi>#151</bdi>)

طبق گزارش کاربران، اتصال <bdi>MASQUE</bdi> روی <bdi>HTTP/2</bdi> در بعضی شبکه‌های <bdi>IPv4</bdi> با نام پیش‌فرض <bdi>www.cloudflare.com</bdi> دچار اختلال شده و <bdi>chatgpt.com</bdi> روی همان خط جواب داده است.

- نام سرور پیش‌فرض <bdi>MASQUE</bdi> حالا **<bdi>chatgpt.com</bdi>** است.
- در «تنظیمات ← اتصال ← نام سرور <bdi>MASQUE (SNI)</bdi>» یک فهرست قابل ویرایش هست؛ هر نام در یک خط. فهرست پیش‌فرض: <bdi>chatgpt.com</bdi>، <bdi>www.chatgpt.com</bdi>، <bdi>chat.openai.com</bdi>، <bdi>speed.cloudflare.com</bdi>، <bdi>www.speedtest.net</bdi>.
- دکمهٔ «افزودن نام‌های پیشنهادی» فهرست بلندتری اضافه می‌کند و «بازگردانی پیش‌فرض» همان پنج نام اولیه را برمی‌گرداند.
- ورودی اعتبارسنجی می‌شود: خط خالی، نام تکراری و ورودی‌ای که نام سرور نیست نادیده گرفته می‌شود. اگر فهرست خالی بماند، فهرست پیش‌فرض استفاده می‌شود. فهرست بعد از بستن برنامه و هر اتصال دوباره حفظ می‌شود.
- پیش از اتصال، هر نام روی **همین شبکه** با یک دست‌دهی کوتاه تست می‌شود و نام‌های مسدود به انتهای فهرست می‌روند.
- اگر تلاش <bdi>MASQUE</bdi>، <bdi>MASQUE×2</bdi> یا <bdi>Gool</bdi> شکست بخورد، تلاش بعدی با نام بعدی انجام می‌شود.
- نامی که ترافیک واقعی از آن رد شد برای همان شبکه ذخیره می‌شود و دفعهٔ بعد اول امتحان می‌شود. همان بخش نشان می‌دهد کدام نام روی این شبکه تأیید شد.

**چطور نام‌ها را وارد کنم؟** «تنظیمات ← اتصال ← نام سرور <bdi>MASQUE (SNI)</bdi>» را باز کنید و هر نام را در یک خط بنویسید؛ مثلاً:

<div dir="ltr" align="left">

```
chatgpt.com
speed.cloudflare.com
www.speedtest.net
```

</div>

نتیجه ممکن است بسته به اپراتور فرق کند.

### برنامه‌های سیستمی در تونل تفکیکی (تیکت <bdi>#117</bdi>)

برای <bdi>Wi-Fi</bdi> هتل، فرودگاه، کافه، دانشگاه و شبکه‌های عمومی دیگری که با روشن‌بودن <bdi>VPN</bdi> به ورود از صفحهٔ <bdi>Captive Portal</bdi> نیاز دارند.

- در «تنظیمات ← برنامه‌ها و پراکسی ← تونل تفکیکی ← انتخاب برنامه‌ها» گزینهٔ «نمایش برنامه‌های سیستمی» هست و برنامه‌های سیستمی دقیقاً مثل برنامه‌های معمولی انتخاب می‌شوند.
- برنامهٔ ورود به <bdi>Wi-Fi</bdi> عمومی (<bdi>Captive Portal</bdi>) همیشه اول فهرست است. علاوه بر <bdi>com.android.captiveportallogin</bdi> و <bdi>com.google.android.captiveportallogin</bdi>، برنامهٔ ورودِ هر سازنده‌ای از راه <bdi>intent</bdi> مخصوص <bdi>Captive Portal</bdi> در اندروید پیدا می‌شود، با هر نام بسته‌ای.
- با روشن‌کردن «نمایش برنامه‌های سیستمی»، اجزای اعتبارسنجی شبکهٔ اندروید (<bdi>NetworkStack</bdi> و <bdi>Tethering</bdi>) درست بعد از آن می‌آیند و می‌شود آن‌ها را هم از تونل بیرون گذاشت.
- هر ردیف نام و آیکون برنامه را نشان می‌دهد (برنامه‌های سیستمی هم)؛ برنامه‌های سیستمی برچسب دارند و نام بسته هم دیده می‌شود.
- انتخاب‌ها همراه پروفایل ذخیره می‌شوند و بعد از بستن برنامه، هر اتصال دوباره و تغییر تنظیمات دیگر حفظ می‌شوند. برنامهٔ انتخاب‌شده حتی با خاموش‌بودن «نمایش برنامه‌های سیستمی» در فهرست می‌ماند تا همیشه بشود تیکش را برداشت.
- وقتی «تونل تفکیکی» روی «به‌جز انتخاب‌شده‌ها» باشد، برنامه‌های انتخاب‌شده بیرون از <bdi>VPN</bdi> و با اینترنت عادی وصل می‌شوند. مسیر برنامه‌های معمولی تغییری نکرده است.
- حالت «فقط انتخاب‌شده‌ها»: اگر هیچ‌کدام از برنامه‌های انتخاب‌شده دیگر نصب نباشد، تونل حالا مثل «خاموش» رفتار می‌کند (مثل فهرست خالی) و دیگر ترافیک موتور خود اتر را هم داخل تونل نمی‌برد.

**چطور با اتر به <bdi>Wi-Fi</bdi> عمومی وارد شوم؟** وقتی قطع هستید، «تنظیمات ← برنامه‌ها و پراکسی ← تونل تفکیکی» را باز کنید، «به‌جز انتخاب‌شده‌ها» را بزنید، «انتخاب برنامه‌ها» را باز کنید و برنامهٔ ورود را در بالای فهرست تیک بزنید (برای اجزای شبکه، «نمایش برنامه‌های سیستمی» را روشن کنید)، «تمام» را بزنید و وصل شوید.

### رفع اشکال‌ها

- **کیل‌سوییچ (<bdi>#131</bdi>):** پیام قفل حالا می‌گوید چرا ترافیک بسته شده و دکمه‌های «اتصال» و «قطع اتصال» چه می‌کنند (با متن جدا برای کیل‌سوییچ سخت‌گیرانه).
- **رابط <bdi>VPN</bdi> (<bdi>#134</bdi>):** ساخت رابط <bdi>VPN</bdi> چند بار دوباره تلاش می‌شود و در صورت شکست، دلیل واقعی (مثلاً فعال‌بودن یک برنامهٔ <bdi>VPN</bdi> دیگر) نمایش داده می‌شود.

### اجزای همراه

- <bdi>lyrebird</bdi> تازه‌ترین تگ بالادست را امتحان می‌کند و در صورت شکست به <bdi>0.6.1</bdi> برمی‌گردد.
- <bdi>Psiphon</bdi> روی کامیت سازگار <bdi>2956a96</bdi> ساخته می‌شود (پین قبلی پشتیبان است). <bdi>Psiphon 2.0.44</bdi> عمداً استفاده نشد، چون ترابرهای پشت <bdi>CDN</bdi> را که اتر لازم دارد ندارد.
- <bdi>Arti 0.46</bdi> بدون تغییر ماند.
- **امنیت بیلد:** <bdi>serde_json</bdi> موتور هنگام بیلد به <bdi>1.0.157</bdi> می‌رسد (<bdi>RUSTSEC-2026-0649</bdi>، <bdi>RUSTSEC-2026-0650</bdi>، <bdi>RUSTSEC-2026-0659</bdi>). <bdi>RUSTSEC-2026-0620</bdi> (<bdi>curve25519-dalek</bdi>) فقط بک‌اند <bdi>AVX-512</bdi> را درگیر می‌کند که نسخهٔ <bdi>4.1.3</bdi> آن را فقط با کامپایلر <bdi>nightly</bdi> می‌سازد؛ موتور با <bdi>Rust</bdi> پایدار ساخته می‌شود و ممیزی <bdi>CI</bdi> این را در هر بیلد بررسی می‌کند.

</div>
