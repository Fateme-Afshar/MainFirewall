# تست‌های خودکار

تست‌های دستی شبکه در `docs/test-cases.md` و جزئیات تست‌های سرویس در `docs/service-test-cases.md` هستند؛ این سند فقط تست‌های کدی (JUnit) را توضیح می‌دهد.

## چه کلاسی چه چیزی را تست می‌کند؟

| کلاس تست | نوع | اجرا روی | پوشش |
|---|---|---|---|
| `IpBlockManagerTest` | Unit | JVM | نگه‌داشتن لیست IP بلاک‌شده: اضافه‌کردن، جایگزینی، پاک‌شدن |
| `IpBlockRepositoryImplTest` | Unit | JVM | نرمال‌سازی IPv4: صفرهای اضافه (`008.…`)، رد IP نامعتبر و سرریز (`256.…`) |
| `AppInformationMapperTest` | Unit | JVM | تبدیل Entity↔Domain بدون کسر فیلد؛ صفرشدن مصرف در `AppListModel.toDomain()` |
| `ConvertersTest` | Unit | JVM | `StringListConverter` و `DateConverter`: رفت‌وبرگشت و null/خالی |
| `ByteFormatterTest` | Unit | JVM | `ByteFormatter`: تبدیل B/KB/MB/GB/TB، مستقل از لوکال دستگاه، صفرکردن مقدار منفی و نبود عدد GB کاذب |
| `ConverterExtentionFunctionsTest` | Unit | JVM | `formatBytes`: تبدیل B/KB/MB/GB و محدود کردن مقادیر منفی |
| `IpValidationExtensionTest` | Unit | JVM | `isValidIPv4`: چهار اکتت، محدوده ۰..۲۵۵، رد صفر ابتدایی/علامت/فاصله/رقم غیرلاتین/IPv6 |
| `UpdateDeviceApplicationUseCaseTest` | Unit | JVM | جمع مصرف بعد از فایروال روی آپدیت‌های پیاپی، نادیده‌گرفتن پکیج ناشناخته و Δ غیرمثبت، اشباع در سرریز |
| `AutoStartGateTest` | Unit | JVM | قفل یک‌بارمصرف autostart صفحه فایروال: فقط یک مصرف، reset و رفتار تحت فراخوانی هم‌زمان |
| `LiveTrafficCalculatorTest` | Unit | JVM | محاسبه ترافیک زنده از شمارنده نیتیو: Δ سشن جاری، جلوگیری از منفی/سرریز و ری‌ست کانتر |
| `FirewallPolicyTest` | Unit | JVM | ترتیب تصمیم `checkPacketAllowed` (خود اپ ← سیستمی ← block-all ← قانون IP ← اپ ناشناخته ← قانون شبکه)، انقضای قانون IP، پارس IP، fingerprint اپ‌ها، متن اعلان و گارد `onRevoke` |
| `PendingUsageTrackerTest` | Unit | JVM | جمع مصرف هر پکیج، نادیده‌گرفتن مقادیر نامعتبر، کسر فقط مقادیر نوشته‌شده در صورت خطای DB |
| `AppInformationDaoPagingTest` | Instrumented | امولاتور/دستگاه | پیجینگ واقعی Room: ترتیب، عدم تکرار و جاافتادگی در ۱۲۰ ردیف؛ فیلتر بیشترین/صفر مصرف؛ سرچ و COUNT؛ آپدیت سراسری فلگ |
| `IpRepositoryImplTest` | Instrumented | امولاتور/دستگاه | رفت‌وبرگشت لیست IP در DataStore با Fake DataStore؛ مسیر فعال IP در سرویس |

نکته: مسیر JSON در `IpRepositoryImpl` از `org.json` اندروید استفاده می‌کند و روی JVM استاب برمی‌گرداند؛ برای همین تستش instrumented نوشته شده، نه unit.

## اجرا

در Android Studio روی اسم کلاس راست‌کلیک و Run بگیرید، یا از ترمینال:

```bash
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest

# فقط یک کلاس:
./gradlew testDebugUnitTest --tests "com.amnpardaz.firewall.features.firewall_management.domain.manager.IpBlockManagerTest"
```

## چه چیزی هنوز خودکار نیست؟

- **مسیر JNI / TUN و چرخه زندگی واقعی `VpnService`**: به اندروید و کتابخانه نیتیو وابسته است؛ با تست‌های دستی `TC-DL-*`, `TC-IP-*`, `TC-FW-*`, `TC-TR-*` پوشش داده می‌شود.
- **UI و دیالوگ‌های پرمیشن**: دستی، طبق `docs/test-cases.md`.

منطق خالص تصمیم و مصرف سرویس در `FirewallPolicy` و `PendingUsageTracker` جدا شده و توسط تست‌های JVM بالا پوشش داده می‌شود.

## یکسان‌سازی نمایش حجم

قبلاً سه فرمتر جدا برای حجم وجود داشت (`ConverterExtentionFunctions.formatBytes`، `AppListPresentation.formatBytes` و `AppDetailsPresentation.formatInternetUsage`) با واحدها و لوکال متفاوت. اکنون همه از `core/data/extiontions/ByteFormatter` استفاده می‌کنند و `ByteFormatterTest` تنها منبع انتظارات آن است.

## جزئیات کیس‌های واحد (بخش اول: منطق خالص قابل‌تست روی JVM)

### ByteFormatter — `ByteFormatterTest`

| ID | P | ورودی | انتظار |
|---|---|---|---|
| UT-BF-01 | P0 | `0`، `1`، `1023` | `0 B`، `1 B`، `1023 B` (بدون اعشار زیر کیلوبایت) |
| UT-BF-02 | P0 | `1024`، `1500` | `1.00 KB`، `1.46 KB` |
| UT-BF-03 | P0 | `1 MB`، `1.5 MB` | `1.00 MB`، `1.50 MB` |
| UT-BF-04 | P0 | `1 GB`، `42.5 GB` | `1.00 GB`، `42.50 GB` |
| UT-BF-05 | P0 | `-1`، `Long.MIN_VALUE` | `0 B` (هیچ‌وقت منفی) |
| UT-BF-06 | P1 | `1 TB` و `9999 GB` بدون فعال‌بودن واحد TB | `1024.00 GB` و `9999.00 GB` |
| UT-BF-07 | P1 | `1 TB` و `2.5 TB` با `includeTerabytes = true` | `1.00 TB` و `2.50 TB` |
| UT-BF-08 | P1 | لوکال دستگاه `de_DE` و `ar_EG` | خروجی ثابت `1.50 MB` (مستقل از لوکال) |
| UT-BF-09 | P1 | `formatBytes()` گسترش‌یافته روی `Long` | همان خروجی `ByteFormatter.format` |
| UT-BF-10 | P0 | شمارنده خراب/منفی معادل `-100 GB` | `0 B` (رگرسیون «عدد GB غیرمنطقی») |

### اعتبارسنجی IP — `IpValidationExtensionTest`

| ID | P | ورودی | انتظار |
|---|---|---|---|
| UT-IPV-01 | P0 | `0.0.0.0`، `8.8.8.8`، `192.168.1.1`، `255.255.255.255` | پذیرفته |
| UT-IPV-02 | P0 | `""`، `1`، `1.2.3`، `1.2.3.4.5`، `192.168.1.`، `.192.168.1` | رد |
| UT-IPV-03 | P1 | `192.168..1`، `...`، `1..2.3` | رد (اکتت خالی) |
| UT-IPV-04 | P0 | `256.0.0.1`، `999.1.1.1`، `1.1.1.256` | رد (خارج از محدوده) |
| UT-IPV-05 | P1 | `010.0.0.1`، `192.168.001.1` | رد (صفر ابتدایی/ابهام octal)؛ `0.0.0.0` پذیرفته |
| UT-IPV-06 | P1 | `+1.2.3.4`، `-1.2.3.4`، `1.2.3.4 `، ` 1.2.3.4`، `1.2.3.a`، `1,2,3,4` | رد |
| UT-IPV-07 | P1 | `۱۲۷.0.0.1` (ارقام غیرلاتین) | رد (وابستگی به `Char.isDigit`) |
| UT-IPV-08 | P2 | `0001.1.1.1`، `9999.1.1.1` | رد (طول اکتت > ۳) |
| UT-IPV-09 | P2 | `::1`، `2001:db8::1`، `example.com`، `localhost` | رد |

### مصرف هر اپ — `UpdateDeviceApplicationUseCaseTest`

| ID | P | سناریو | انتظار |
|---|---|---|---|
| UT-UG-01 | P0 | مقدار فعلی `100`، دو آپدیت `+50` و `+25` | ذخیره `175` و دو نوشتن `150` سپس `175` |
| UT-UG-02 | P1 | پکیج در دیتابیس نیست | هیچ نوشتنی انجام نمی‌شود و خطا نمی‌دهد |
| UT-UG-03 | P0 | Δ برابر `0`، `-1`، `Long.MIN_VALUE` | نادیده گرفته می‌شود؛ مقدار قبلی دست‌نخورده |
| UT-UG-04 | P1 | مقدار ذخیره‌شده منفی (`-100`) و Δ `+40` | `40` ذخیره می‌شود (مقدار منفی صفر تلقی می‌شود) |
| UT-UG-05 | P0 | مقدار فعلی `Long.MAX_VALUE - 10` و Δ `1000` | اشباع روی `Long.MAX_VALUE`، بدون سرریز به عدد منفی |
| UT-UG-06 | P1 | خطای نوشتن DB | مقدار قبلی حفظ می‌شود و کرَش نمی‌کند |

### قفل autostart — `AutoStartGateTest`

| ID | P | سناریو | انتظار |
|---|---|---|---|
| UT-AS-01 | P0 | سه فراخوانی پیاپی | فقط اولی `true`، بقیه `false` |
| UT-AS-02 | P1 | `tryConsume` سپس `reset` سپس `tryConsume` | `true`، `true`، سپس `false` |
| UT-AS-03 | P1 | ۱۶ ترد هم‌زمان | دقیقاً یک برنده (compare-and-set اتمیک) |

اجرای فقط این چهار کلاس:

```bash
./gradlew testDebugUnitTest \
  --tests "com.amnpardaz.firewall.core.data.extiontions.ByteFormatterTest" \
  --tests "com.amnpardaz.firewall.features.settings.presentation.IpValidationExtensionTest" \
  --tests "com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.UpdateDeviceApplicationUseCaseTest" \
  --tests "com.amnpardaz.firewall.features.firewall_management.presentation.AutoStartGateTest"
```
