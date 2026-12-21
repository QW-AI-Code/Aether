<div dir="ltr" align="left">

## Aether 1.9.0

App version **1.9.0** · version code **22** (split codes 22001 ARMv7, 22002 ARM64, 22003 universal, 22004 x86_64) · engine core **2.5.0** (up from 2.4.0).
Installs over the previous Aether when signed with the same key (the bundled public CI test key is used by default). Only what is new in 1.9.0 is listed here.

### Engine core updated to 2.5.0

The vendored Aether engine was raised from core **2.4.0** to **2.5.0**. Upstream split the connection logic into its own modules — MASQUE, Masque-in-Masque, Gool and WireGuard each now live in their own file instead of one large entry point. Every behaviour the app had already tuned on top of the engine was carried forward onto the new structure and re-verified line by line, in particular:

- The netstack's TCP congestion control (`socket-tcp-cubic`), which the upload-speed fix from 1.2.8 depends on.
- The quick-reconnect RTT/handshake budget for MASQUE and WireGuard/Gool, and the scan RTT floor that follows a rejected cached endpoint.
- The `Tor → Psiphon` chain carry-through, and the Masque-in-Masque QUIC-first attempt with its HTTP/2 fallback.
- The dead-peer TCP timeout tuning (6× keepalive) and the orphaned-socket linger.

None of this changes anything you need to set — it is the same tuned behaviour, running on the refreshed engine.

### Engine: NAT64 prefix support

The engine can now reach IPv4-only services from an IPv6-only network through a NAT64 prefix (automatic, a country code, or an explicit `/96` prefix). A new "NAT64 prefix" field was added next to the API host setting (Settings > Advanced > TLS/API) to set it; left empty, it stays off and a normal connection behaves exactly as before.

### Build

- The engine's `Cargo.lock` was refreshed against core 2.5.0; the `smoltcp` pin that the upload-speed fix (1.2.8-r4) depends on was kept as-is rather than taken from upstream, since upstream's feature list still ships without a congestion-control algorithm.
- `boring` / `tokio-boring` raised to 5.3 (unchanged dependency set otherwise).

</div>

<div dir="rtl" align="right">

## ‏Aether نسخهٔ 1.9.0

‏نسخهٔ برنامه <span dir="ltr">**1.9.0**</span> · کد نسخه <span dir="ltr">**22**</span> (کدهای تفکیکی: <span dir="ltr">22001</span> ARMv7، <span dir="ltr">22002</span> ARM64، <span dir="ltr">22003</span> universal، <span dir="ltr">22004</span> x86_64) · هستهٔ موتور <span dir="ltr">**2.5.0**</span> (ارتقا از <span dir="ltr">2.4.0</span>).
در صورت امضا با همان کلید، روی نسخهٔ قبلی نصب می‌شود. در این‌جا فقط تازه‌های نسخهٔ <bdi>1.9.0</bdi> آمده است.

### موتور هسته به نسخهٔ 2.5.0 ارتقا یافت

موتور اتر از هستهٔ <bdi>2.4.0</bdi> به <bdi>2.5.0</bdi> رسید. نسخهٔ بالادست منطق اتصال را به ماژول‌های جداگانه تقسیم کرده — <bdi>MASQUE</bdi>، <bdi>Masque-in-Masque</bdi>، <bdi>Gool</bdi> و <bdi>WireGuard</bdi> هرکدام حالا فایل خودشان را دارند، به‌جای یک نقطهٔ ورود بزرگ. هر رفتاری که برنامه قبلاً روی موتور تنظیم کرده بود، روی ساختار جدید بازبینی و حفظ شد؛ به‌خصوص:

- کنترل ازدحام <bdi>TCP</bdi> شبکهٔ موتور (<bdi>socket-tcp-cubic</bdi>) که رفع مشکل کندی آپلود از نسخهٔ <bdi>1.2.8</bdi> به آن وابسته است.
- بودجهٔ <bdi>RTT</bdi>/زمان اتصال‌برقراری برای اتصال سریع <bdi>MASQUE</bdi> و <bdi>WireGuard</bdi>/<bdi>Gool</bdi>، و «کف <bdi>RTT</bdi>» اسکن بعد از رد یک اتصال ذخیره‌شده.
- زنجیرهٔ <bdi>Tor → Psiphon</bdi>، و تلاش اول با <bdi>QUIC</bdi> در <bdi>Masque-in-Masque</bdi> با بازگشت به <bdi>HTTP/2</bdi>.
- تنظیم زمان قطع اتصال همتای بی‌پاسخ (۶ برابر ضربان زنده‌ماندن) و مهلت سوکت‌های بی‌صاحب.

هیچ‌کدام از این‌ها چیزی را برای تنظیم شما تغییر نمی‌دهد — همان رفتار تنظیم‌شدهٔ قبلی است، روی موتور تازه‌شده.

### موتور: پشتیبانی از پیشوند NAT64

موتور حالا می‌تواند از یک شبکهٔ فقط-<bdi>IPv6</bdi>، از طریق پیشوند <bdi>NAT64</bdi> (خودکار، کد کشور، یا پیشوند <bdi>/96</bdi> دستی)، به سرویس‌های <bdi>IPv4</bdi> برسد. فیلد تازهٔ «پیشوند NAT64» کنار هاست <bdi>API</bdi> (تنظیمات > پیشرفته > <bdi>TLS/API</bdi>) اضافه شد؛ خالی بماند یعنی خاموش و اتصال معمولی تغییری نمی‌کند.

### بیلد

- فایل قفل وابستگی‌های موتور (<bdi>Cargo.lock</bdi>) با هستهٔ <bdi>2.5.0</bdi> هم‌تراز شد؛ پین نسخهٔ <bdi>smoltcp</bdi> که رفع مشکل کندی آپلود (<bdi>1.2.8-r4</bdi>) به آن وابسته است دست‌نخورده نگه داشته شد، چون فهرست ویژگی‌های بالادست هنوز بدون الگوریتم کنترل ازدحام است.
- <bdi>boring</bdi> / <bdi>tokio-boring</bdi> به <bdi>5.3</bdi> رسید (بقیهٔ وابستگی‌ها تغییری نکردند).

</div>
