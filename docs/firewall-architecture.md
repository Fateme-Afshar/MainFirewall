# نحوه کار فایروال و نقش کلاس‌ها

## توضیح ۳۰ ثانیه‌ای برای شروع ارائه

اندروید اجازه نمی‌دهد بدون روت ترافیک همه اپ‌ها را ببینیم؛ پس اپ یک **VPN service** می‌سازد و ترافیک را از یک اینترفیس مجازی به نام **TUN** رد می‌کند. انجین نیتیو NetGard در C پکت‌ها را می‌خواند و فوروارد می‌کند، اما برای هر اتصال جدید از لایه Kotlin می‌پرسد: «این پکت مجاز است؟» Kotlin بر اساس **اپ (UID)**، **نوع شبکه** و **IP مقصد** تصمیم می‌گیرد: مجاز = فوروارد، غیرمجاز = حذف.

## نقشه کلی

```text
UI
 ├─ سوییچ فایروال ──> DataStore: isFirewallOn ──> Service
 ├─ تاگل هر اپ ─────> Room: wifiAllowed / mobileDataAllowed ──> Service
 ├─ سوییچ‌های هدر ──> UPDATE همه ردیف‌های Room ──> Service
 └─ لیست IP ────────> DataStore: ipList ──> Service

FirewallVpnService (Kotlin)
 ├─ نقشه اپ‌ها: uid/package -> AppInformationModel
 ├─ نقشه IPها: IPKey(uid,protocol,port,version) -> IPRule
 └─ کش وضعیت شبکه: Wi-Fi / Metered / Connected

TUN ──> libnetguard (C, epoll)
          │
          ├─ برای سشن جدید: isAddressAllowed(Packet) ──> Kotlin
          ├─ اگر UID معلوم نیست: getUidQ(...) ──> Kotlin/Java
          ├─ مجاز: فوروارد داخل C      بلاک: drop داخل C
          └─ بعد از بستن سشن: accountUsage(Usage) ──> Kotlin ──> Room
```

## کلاس‌ها و نقش دقیق آن‌ها

### لایه UI

| کلاس | کار |
|---|---|
| `MainActivity` | هاست Compose و نویگیشن؛ مدیریت دیالوگ‌های پرمیشن و `configChanges` |
| `FirewallManagementPresentation` | سوییچ اصلی روشن/خاموش؛ `VpnService.prepare()` را صدا می‌زند؛ `startFireWall()` / `stopFireWall()` |
| `FirewallManagementViewModel` | `updateFirewallConnectionState()` وضعیت را در DataStore می‌نویسد؛ ترافیک و وضعیت اتصال را برای UI expose می‌کند |
| `AppListViewModel` | لیست اپ‌ها، پیجینگ ۵۰تایی، سرچ و فیلتر؛ تاگل تکی اپ؛ سوییچ‌های هدر در `updateNetworkType()` |
| `AppDetailsViewModel` | تاگل Wi-Fi/Mobile یک اپ؛ مصرف کل و بعد فایروال؛ چک دسترسی Usage |
| `SettingViewModel` | ویرایش لیست IP؛ `updateIpList()` آن را در DataStore ذخیره می‌کند |

### لایه داده و دامنه

| کلاس | کار |
|---|---|
| `AppInformationEntity` / `AppInformationModel` | ردیف هر اپ: `uid`، `packageName`، `wifiAllowed`، `mobileDataAllowed`، دو شمارنده مصرف |
| `AppInformationDao` | کوئری‌های Room؛ آپدیت فلگ تکی و سراسری (`updateAllWifiAccessState` و …)؛ پیجینگ با `LIMIT/OFFSET` |
| `DeviceApplicationRepositoryImpl` | واسط DAO؛ Entity را به Model تبدیل می‌کند (`toDomain` / `toEntity`) |
| `FirewallRepositoryImpl` | خواندن/نوشتن `isFirewallOn` در DataStore_preferences |
| `IpRepositoryImpl` | خواندن/نوشتن `ipList` در DataStore به‌صورت JSON string list |
| `NetworkTypeRepositoryImpl` | خواندن/نوشتن `networkType`؛ فقط برای وضعیت UI هدر است، تصمیم سرویس از فلگ‌های Room می‌آید |
| `FirewallTrafficObserver` | یک `StateFlow<Long>` ساده برای رساندن Traffic زنده از Service به UI |
| `LastFirewallConnectionStateObserver` | یک `StateFlow<Boolean>` برای وضعیت روشن/خاموش در UI |
| `IpListObserver` / `NetworkTypeObserver` | نگهدارنده in-memory آخرین مقدار لیست IP و نوع شبکه برای UI |

نکته صادقانه برای پرسش احتمالی: `BlockedIpDao`، `BlockedIpEntity` و `IpBlockManager` در کد و دیتابیس ثبت شده‌اند، اما **مسیر فعال فعلی بلاک IP**، مسیر DataStore یعنی `IpRepositoryImpl -> GetIpListUseCase -> FirewallVpnService` است.

### قلب فایروال: `FirewallVpnService`

این کلاس در `features/firewall_management/data/service/FirewallService.kt` است و از `ServiceSinkhole` ارث می‌برد. خودش `VpnService` نیست؛ میزبان Java نیتیو است و منطق تصمیم اینجاست.

| متد | چه کار می‌کند؟ |
|---|---|
| `onCreate()` | ساخت کانتکست نیتیو؛ ثبت کال‌بک شبکه؛ شروع ۳ کالکتور: لیست IP، لیست اپ‌ها، روشن/خاموش بودن فایروال |
| `isAddressAllowed(packet)` | ورودی از نیتیو. تصمیم را از `checkPacketAllowed()` می‌گیرد؛ اگر مجاز بود `Allowed()` برمی‌گرداند، اگر نه `null`. شمارنده‌های Analyzed/Allowed/Blocked را جلو می‌برد. خطا = fail-closed یعنی بلاک |
| `checkPacketAllowed(...)` | خودِ مغز تصمیم؛ ترتیب دقیقش در بخش بعد آمده |
| `isAppAllowedOnCurrentNetwork(app, state)` | اگر شبکه قطع است: بلاک. اگر شبکه metered است: فلگ موبایل اپ. وگرنه: فلگ Wi-Fi اپ |
| `getNetworkState()` | از `ConnectivityManager` می‌خواند: Wi-Fi هست یا نه، metered هست یا نه، وصل هست یا نه |
| `currentNetworkState()` / `freshNetworkState()` | تصمیم پکت از کش استفاده می‌کند؛ کش بیشتر از ۲ ثانیه تازه نیست وگرنه رفرش می‌شود |
| `registerNetworkStateCallback()` | با `registerDefaultNetworkCallback` هر تغییر شبکه را فوری می‌گیرد تا کش دست نخورده نماند |
| `parseBlockedIps(ips)` | تشخیص و تبدیل IPها: هر رشته با `InetAddress.getByName()` پارس می‌شود؛ نامعتبرها هشدار می‌گیرند و رد می‌شوند؛ `0.0.0.0` جدا به‌عنوان block-all نگه داشته می‌شود |
| `prepareUidIPFilters()` | برای هر UID شناخته‌شده و هر IP بلاک‌شده، برای پروتکل‌های ICMP/TCP/UDP/ICMPv6 یک `IPRule(block=true)` می‌سازد و در مپ می‌گذارد |
| `IPKey` | کلید مپ فیلتر: نسخه IP + پروتکل + پورت + UID. پورت فقط برای TCP/UDP معنا دارد؛ بقیه پروتکل‌ها پورت ۰ می‌گیرند |
| `resolveAppByUid(uid)` | از روی UID اول پکیج‌ها را پیدا می‌کند، بعد اپ را از نقشه پکیج برمی‌دارد |
| `resolveUidByPackage(pkg)` | برعکس: از `PackageManager.getApplicationInfo(pkg).uid` |
| `getApplicationPackages(uid)` | `packageManager.getPackagesForUid(uid)`؛ نتیجه‌اش کش می‌شود |
| `appsFingerprint(apps)` | هش ترتیبی روی `uid + packageName + wifiAllowed + mobileDataAllowed`. اگر فقط مصرف عوض شده باشد، نقشه‌ها بی‌دلیل rebuild نمی‌شوند |
| `accountUsage(usage)` | کال‌بک نیتیو بعد از بسته‌شدن سشن؛ `Sent + Received` را برای پکیج‌های آن UID در `pendingUsage` جمع می‌کند |
| `flushPendingUsage()` | با Mutex در Room می‌نویسد؛ فقط مقدار واقعاً نوشته‌شده از صف کم می‌شود تا خطای دیتابیس دلتا را گم نکند |
| `startVpn()` | ساخت `Builder`: آدرس TUN، روت همه IPv4 و `2000::/3` برای IPv6، DNSها، MTU، و خود اپ در `addDisallowedApplication`. بعد `establish()`، سپس `jni_start` و ترد `jni_run` |
| `getDnsServers()` | DNS پیش‌فرض سیستم با `Util.getDefaultDNS()`؛ اگر خالی بود fallback به DNSهای عمومی |
| `stopNativeTunnel()` | `jni_stop` ← `join` ترد ← `jni_clear`؛ هرکدام زیر `jniLock` |
| `stopVpn()` | کنسل حلقه نگهداری؛ توقف تونل؛ فلش نهایی مصرف؛ بستن TUN |
| `startMaintenanceLoop()` | حلقه تطبیقی: poll ترافیک + فلش مصرف + آپدیت اعلان؛ ۵ ثانیه وقتی فعال است، ۳۰ ثانیه در بیکاری |
| `pollLiveTraffic()` | `jni_get_traffic(ctx) - trafficBaseline`؛ یعنی ترافیک زنده همین سشن |
| `nativeExit(reason)` | وقتی انجین نیتیو خودش خارج شد، وضعیت ذخیره‌شده را خاموش می‌کند تا UI دروغ نگوید روشن است |
| `onRevoke()` | اندروید فقط یک VPN هم‌زمان دارد: وقتی اپ دیگری VPN وصل می‌کند یا کاربر از پنل سیستم قطع می‌کند، اینترفیس ما غیرفعال می‌شود **ولی fd بسته نمی‌شود**؛ پس هیچ خطایی به نیتیو نمی‌رسد و `nativeExit` صدا زده نمی‌شود. این کال‌بک تنها خبرِ رسیدن ماست ← `updateLastFirewallConnectionState(false)` (قبلاً فقط `stopSelf()` پیش‌فرض اجرا می‌شد و فلگ روی true می‌ماند، پس صفحه «protected» را نشان می‌داد). دو گارد لازم است: اگر تونلی از ما برپا نشده، یا revoke کمتر از `REVOKE_SETTLE_MS` بعد از `establish()` خودمان رسید ( dispatch قدیمی؛ خود `prepare()` هم revoke می‌فرستد) آن را نادیده می‌گیریم، وگرنه toggle با خودش می‌جنگد و فایروال روشن نمی‌شود |
| `onStartCommand()` | اکشن Stop اعلان (`ACTION_STOP_VPN`) را می‌گیرد، وضعیت را خاموش persist می‌کند و سرویس را می‌بندد |

### لایه نیتیو و Java

| کلاس/فایل | کار |
|---|---|
| `ServiceSinkhole.java` | میزبان نیتیو: `System.loadLibrary("netguard")`؛ اعلان متدهای `jni_init/start/run/stop/clear/done/get_traffic`؛ متدهای پیش‌فرض کال‌بک که `FirewallVpnService` بعضی‌هایشان را override می‌کند |
| `getUidQ(...)` در `ServiceSinkhole` | برای TCP/UDP وقتی UID سشن معلوم نیست، با `ConnectivityManager.getConnectionOwnerUid` مالک اتصال را از اندروید می‌پرسد |
| `Util.java` | `jni_getprop` برای خواندن property سیستم و `getDefaultDNS(context)` برای پیدا کردن DNS پیش‌فرض |
| `Packet.java` | داده‌ای که نیتیو از هر پکت/سشن می‌دهد: `version, protocol, saddr, sport, daddr, dport, uid, allowed` |
| `Allowed.java` | پاسخ «مجاز است»؛ خالی برگردانده می‌شود یعنی اجازه بده، `null` یعنی بلاک |
| `Usage.java` | گزارش مصرف بسته‌شدن سشن: `Uid, Sent, Received, DAddr, DPort` |
| `netguard.c` / `netguard.h` | انجین C: خواندن از TUN با `epoll`، پارس هدر IP/TCP/UDP، ساخت سوکت واقعی با `protect()` تا ترافیک خودش وارد VPN نشود، فوروارد پکت مجاز و drop پکت بلاک‌شده |
| `CMakeLists.txt` | ساخت کتابخانه `libnetguard` برای ABIهای مختلف و لینک صفحه‌های ۱۶KB |

نکته مهم نیتیو: C با اسم متد، کال‌بک Kotlin/Java را پیدا می‌کند (`isAddressAllowed`، `accountUsage`، `getUidQ`، `nativeExit` و …). برای همین نام کلاس‌ها و متدهای این لایه حساس‌اند و نباید بی‌دلیل rename شوند.

## ترتیب دقیق تصمیم برای هر پکت

در `checkPacketAllowed(version, protocol, dport, daddr, uid)`:

1. اگر UID خودِ اپ است ← مجاز. (در `Builder` هم خود اپ `disallowed` شده تا وارد TUN نشود.)
2. اپ از روی UID پیدا می‌شود؛ اگر لازم شد از پکیج و بعد از نقشه پکیج.
3. اگر UID سیستمی ناشناخته است (`uid < 2000`) ← مجاز. دلیل: اپ‌های سیستم نباید با نبودن در لیست کاربر قفل شوند.
4. اگر در تنظیمات `0.0.0.0` هست ← همه مقصدها برای اپ‌های کاربر بلاک.
5. اگر مقصد در نقشه IP بلاک‌شده برای این UID هست و قانون منقضی نشده ← بلاک، حتی اگر خود اپ آزاد باشد.
6. اگر اپ کاربر ناشناخته است (`uid >= 2000` و در دیتابیس نیست) ← بلاک. این حالت تازه‌نصب‌شده‌ها قبل از همگام‌سازی هم هست.
7. در غیر این صورت قانون شبکه: قطع = بلاک؛ metered = `mobileDataAllowed`؛ غیر metered = `wifiAllowed`.

مثال ارائه:

- Chrome: Wi-Fi خاموش، Mobile روشن. روی Wi-Fi ← مرحله ۷ فلگ Wi-Fi را می‌خواند و بلاک می‌کند. روی موبایل ← metered است، فلگ موبایل را می‌خواند و اجازه می‌دهد.
- بلاک `8.8.8.8`: روی هر شبکه‌ای مرحله ۵ قبل از قانون اپ اجرا می‌شود و بلاک می‌کند؛ کافی است اپ آزاد باشد یا نه.

## شروع و توقف فایروال

```text
روشن‌کردن:
UI switch ──> VpnService.prepare() ──> اجازه کاربر ──> updateFirewallConnectionState(true)
         ──> DataStore isFirewallOn=true ──> کالکتور سرویس ──> startVpn()

خاموش‌کردن:
UI switch یا دکمه Stop اعلان ──> isFirewallOn=false ──> stopVpn() ──> stopSelf()
```

چرا وضعیت در DataStore است؟ چون UI و Service دو بخش جدا هستند؛ DataStore منبع حقیقت مشترک می‌شود و Service با Flow به تغییرش واکنش نشان می‌دهد. observers فقط برای رساندن سریع مقدار به UI هستند.

## سوییچ‌های هدر Wi-Fi / Mobile چطور اثر می‌کنند؟

در سرویس هیچ «حالت سراسری» جدا وجود ندارد. `AppListViewModel.updateNetworkType()` دو کار می‌کند:

1. مقدار نمایشی را در `NetworkType` ذخیره می‌کند (`both/wifi/mobileData/none`).
2. با `updateAllAppsWifiState` و `updateAllAppsMobileDataState` فلگ **همه ردیف‌های Room** را عوض می‌کند.

سرویس از Room دوباره می‌خواند، fingerprint عوض شده پس نقشه‌ها را rebuild می‌کند. پس هدر در واقع میان‌بُر bulk-update دیتابیس است، نه یک override در سرویس.

## تشخیص IP دقیقاً با چه کلاسی است؟

- رشته مقصد از نیتیو می‌آید: `Packet.daddr`.
- در `parseBlockedIps` با `java.net.InetAddress.getByName()` به آبجکت تبدیل و کش می‌شود (`parsedBlockedIps`).
- نوع IPv4/IPv6 از روی نوع آبجکت برگشتی تشخیص داده می‌شود (`Inet4Address` یا غیر آن).
- در `prepareUidIPFilters` این آبجکت‌ها داخل مپی با کلید `IPKey` گذاشته می‌شوند: `Map<IPKey, Map<InetAddress, IPRule>>`.
- هنگام تصمیم، `daddr` پکت دوباره با `InetAddress.getByName()` تبدیل و در همان مپ lookup می‌شود؛ اول با پورت دقیق، بعد با پورت ۰.

محدودیت مهم: بلاک IP روی **ترافیک مستقیم به همان IP** اثر می‌کند. اگر اپ از DNS رمزنگاری‌شده (DoH) یا ریدایرکتور دیگری استفاده کند، ممکن است اصلاً به آن IP وصل نشود و بلاک دیده نشود.

## رومینگ چرا جدا نیست؟

در مدل داده فیلد رومینگ نداریم. سرویس فقط می‌پرسد شبکه metered هست یا نه (`ConnectivityManagerCompat.isActiveNetworkMetered`). در عمل رومینگ هم metered حساب می‌شود، پس قانونش همان `mobileDataAllowed` است. اگر روی یک اپراتور خاص metered درست تشخیص داده نشود، نقطه ضعف همین‌جاست.

## مصرف و ترافیک چطور حساب می‌شود؟

| عدد | منبع |
|---|---|
| Traffic زنده اعلان | `jni_get_traffic - baseline` در `pollLiveTraffic()`، از شمارنده نیتیو |
| شمارنده Analyzed/Allowed/Blocked | `AtomicLong`های داخل `isAddressAllowed()` |
| مصرف هر اپ بعد فایروال | `accountUsage()` نیتیو ← `pendingUsage` ← `flushPendingUsage()` ← Room |
| مصرف کل اپ در جزئیات | `NetworkStatsManager` در ViewModel؛ جدا از شمارنده نیتیو است |

## پرسش‌های احتمالی و جواب کوتاه

**چرا VPN؟** بدون روت، راه استاندارد اندروید برای گرفتن همه ترافیک همین `VpnService` و TUN است.

**چرا C/نیتیو لازم بود؟** خواندن و فوروارد پکت با سرعت بالا کار `epoll` در C است. Kotlin فقط برای سشن جدید تصمیم می‌گیرد؛ اگر برای تک‌تک پکت‌ها به Kotlin برگردیم کند و پرهزینه می‌شود.

**UID از کجا می‌آید؟** از `Packet.uid` که نیتیو می‌دهد؛ اگر نامعلوم باشد `getUidQ` با `getConnectionOwnerUid` از سیستم می‌پرسد.

**اپ ناشناخته چه می‌شود؟** سیستمی ناشناخته مجاز، کاربر ناشناخته بلاک. این fail-closed برای اپ کاربر عمدی است.

**اگر بین دو شبکه سوییچ کنیم وسط دانلود چه می‌شود؟** وضعیت شبکه با callback و کش ۲ثانیه‌ای تازه می‌شود و انجین سشن‌های باز را دوباره چک می‌کند؛ اگر قانون جدید بلاک باشد سشن بسته می‌شود.

**هدرها چرا دوباره ری‌استارت لازم ندارند؟** چون فقط فلگ‌های Room عوض می‌شوند و سرویس با Flow و fingerprint آن را همان لحظه اعمال می‌کند.

**دامنه (domain) هم بلاک می‌شود؟** در مسیر فعلی نه. `isDomainBlocked` پیش‌فرض `false` است و تصمیم روی UID + IP + نوع شبکه است؛ دامنه فقط اگر به IP بلاک‌شده resolve شود اثر می‌بیند.

**پیلود پکت خوانده یا ذخیره می‌شود؟** در هاست فعلی `logPacket` خالی است؛ تصمیم روی هدر است (UID، پروتکل، IP، پورت) و مصرف روی حجم. برای لاگ محتوای پکت کدی در مسیر فعال نیست.

**باتری چطور مدیریت شده؟** حلقه نگهداری تطبیقی ۵s/۳۰s است؛ وضعیت شبکه و پکیج‌ها کش می‌شوند؛ fingerprint جلوی rebuild بی‌دلیل را می‌گیرد. جزئیات: `docs/firewall-battery-cleanup.md`.

## واژه‌نامه

| واژه | معنی ساده |
|---|---|
| TUN | اینترفیس مجازی VPN؛ همه پکت‌ها اول به اینجا می‌آیند |
| UID | شناسه عددی اپ در اندروید |
| metered | شبکه‌ای که مصرفش حساب می‌شود؛ اینجا یعنی قانون موبایل‌دیتا |
| JNI | پل Java/Kotlin و C |
| epoll | مکانیزم کارآمد سیستمی برای منتظر ماندن روی چند سوکت/فایل در C |
| fingerprint | هش خلاصه از فیلدهای مؤثر لیست اپ‌ها برای فهمیدن «واقعاً چیزی عوض شده؟» |
| fail-closed | هنگام خطا یا ابهام، رفتار امن‌تر یعنی بلاک |
