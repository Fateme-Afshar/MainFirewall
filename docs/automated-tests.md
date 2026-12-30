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
| `UsageAggregatorTest` | Unit | JVM | جمع باکت‌های `NetworkStats`: باکت منفی (‎-1‎ بعضی OEMها)، صفر، سرریز و اشباع بدون عدد منفی |
| `FirewallRepositoryImplTest` | Unit | JVM | وضعیت روشن/خاموش فایروال در DataStore: پیش‌فرض خاموش، ذخیره/بازخوانی، حفظ کلیدهای دیگر، بازیابی بعد از ری‌استارت |
| `NetworkTypeRepositoryImplTest` | Instrumented | امولاتور/دستگاه | `NetworkTypeRepositoryImpl`: پیش‌فرض `both`، رفت‌وبرگشت هر چهار مقدار، شکل JSON ذخیره‌شده و fallback روی داده خراب |
| `AppInformationDaoUpdateTest` | Instrumented | امولاتور/دستگاه | کوئری‌های تغییر `AppInformationDao`: آپدیت تک‌ردیفی/سراسری فلگ‌ها، آپدیت مصرف، حذف تک/کل، شمارش‌ها و REPLACE روی کلید اصلی |
| `DeviceApplicationRepositoryImplTest` | Instrumented | امولاتور/دستگاه | نگاشت Entity↔Domain با همه فیلدها، پیجینگ/فیلترها، صفرشدن ستون‌های سنگین در `AppListModel` و شمارش ردیف‌های تغییر‌یافته |
| `FirewallManagementViewModelTest` | Instrumented | امولاتور/دستگاه | ذخیره و انتشار وضعیت روشن/خاموش، آینه‌کردن DataStore و `FirewallTrafficObserver`، قفل autostart در سطح ViewModel |
| `SettingViewModelTest` | Instrumented | امولاتور/دستگاه | انتشار تغییر نوع شبکه و لیست IP به use case و Observer، و collectorهای `ipList()`/`networkType()` |
| `AppDetailsViewModelTest` | Instrumented | امولاتور/دستگاه | پیام «App is deleted» برای ردیف ناموجود، حذف ردیف اپ حذف‌شده از DB، write-through فلگ‌های Wi-Fi/موبایل و دیالوگ دسترسی مصرف |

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
- **`AppListViewModel`**: `init` تمام اپ‌های نصب‌شده دستگاه را در DB می‌ریزد و به `PackageManager` وابسته است؛ تست پایدار آن به `TestDispatcher` + دابل `PackageManager` یا Robolectric نیاز دارد. فعلاً با `TC-AL-*` دستی پوشش داده می‌شود.
- **`ApplicationChangesReceiver`**: با `@AndroidEntryPoint` و Hilt تست می‌شود (`HiltTestApplication`) که هنوز در پروژه اضافه نشده؛ دستی با `TC-IU-*`.
- **`ServiceSinkhole` (پل JNI)**: فقط روی دستگاه واقعی معنا دارد؛ دستی با `TC-FW-*`/`TC-TR-*`.

منطق خالص تصمیم و مصرف سرویس در `FirewallPolicy` و `PendingUsageTracker` جدا شده و توسط تست‌های JVM بالا پوشش داده می‌شود.

## یافته ضمن نوشتن تست‌ها

`BaseDao.insertAll` با `OnConflictStrategy.IGNORE` تعریف شده، پس `AppListViewModel.refreshAllAppList()` که همه اپ‌های نصب‌شده را با `insertAll` می‌ریزد، ردیف‌های موجود را به‌روزرسانی نمی‌کند؛ اگر بسته‌ای دوباره نصب شود و `uid` عوض شود، ردیف قدیمی با `uid` قدیمی در DB می‌ماند و قوانین فایروال (که با uid کار می‌کنند) می‌توانند روی اپ اشتباه اعمال شوند. تست `insertAllIsIgnoreOnConflictSoExistingRowsAreKept` این رفتار را ثابت نگه می‌دارد تا تغییرش آگاهانه باشد؛ رفع پیشنهادی: کوئری `UPDATE` فقط برای `appName`/`uid` و `insert` (REPLACE) برای ردیف‌های جدید.

## سخت‌سازی داده‌های ذخیره‌شده

`NetworkTypeRepositoryImpl` و `IpRepositoryImpl` حالا مقدار خراب (JSON نامعتبر یا نام enum ناشناس) را با مقدار پیش‌فرض (`both` و لیست خالی) جایگزین می‌کنند و کرش نمی‌دهند؛ چون هم سرویس فایروال و هم UI این flowها را collect می‌کنند. `NetworkTypeRepositoryImplTest` و `IpRepositoryImplTest` این رفتار را پوشش می‌دهند.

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

## جزئیات بخش دوم: fake و instrumentation

### جمع مصرف شبکه — `UsageAggregatorTest` (Unit)

| ID | P | ورودی | انتظار |
|---|---|---|---|
| UT-AG-01 | P1 | لیست خالی / فقط باکت صفر | `0` |
| UT-AG-02 | P0 | یک باکت `rx=1000, tx=500` | `1500` |
| UT-AG-03 | P0 | باکت موبایل + باکت Wi-Fi | جمع هر دو |
| UT-AG-04 | P0 | باکت `-1/-1` بین دو باکت سالم | مقدار منفی کسر نمی‌شود |
| UT-AG-05 | P1 | همه باکت‌ها منفی (`-1` و `Long.MIN_VALUE`) | `0` |
| UT-AG-06 | P0 | `Long.MAX_VALUE - 10` + `1000` | اشباع روی `Long.MAX_VALUE`، نه عدد منفی |
| UT-AG-07 | P0 | `Long.MIN_VALUE` و `Long.MAX_VALUE` با هم | خروجی هرگز منفی نیست |

### وضعیت فایروال در DataStore — `FirewallRepositoryImplTest` (Unit)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| UT-FWREPO-01 | P0 | هیچ مقداری ذخیره نشده | `false` |
| UT-FWREPO-02 | P0 | ذخیره `true` | بازخوانی `true` |
| UT-FWREPO-03 | P0 | `true` بعد `false` | بازخوانی `false` |
| UT-FWREPO-04 | P1 | چند آپدیت پیاپی با مقدار متغیر | آخرین مقدار باقی می‌ماند |
| UT-FWREPO-05 | P1 | کلید preference دیگر از قبل موجود است | آن کلید حفظ می‌شود |
| UT-FWREPO-06 | P0 | مقدار `true` از قبل (شبیه‌سازی ری‌استارت پروسه) | در استارت‌آپ `true` خوانده می‌شود |

### نوع شبکه — `NetworkTypeRepositoryImplTest` (Instrumented)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| IT-NT-01 | P0 | بدون مقدار ذخیره‌شده | `NetworkType.both` |
| IT-NT-02 | P0 | رفت‌وبرگشت `wifi`/`mobileData`/`both`/`none` | همان مقدار |
| IT-NT-03 | P1 | دو آپدیت پیاپی | آخرین مقدار |
| IT-NT-04 | P1 | مقدار ذخیره‌شده | `{"networkType":"mobileData"}` زیر کلید `networkType` |
| IT-NT-05 | P0 | JSON خراب (`not-a-json`) | fallback به `both`، بدون کرش |
| IT-NT-06 | P0 | نام enum ناشناس (`satellite`) | fallback به `both`، بدون کرش |

### کوئری‌های تغییر DAO — `AppInformationDaoUpdateTest` (Instrumented)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| IT-DAO-01 | P0 | `updateWifiAllowedState` روی یک اپ | فقط همان ردیف تغییر می‌کند؛ خروجی `1` |
| IT-DAO-02 | P0 | `updateMobileDataAllowedState` روی یک اپ | فقط همان ردیف تغییر می‌کند؛ خروجی `1` |
| IT-DAO-03 | P1 | آپدیت روی پکیج ناموجود | خروجی `0` برای هر چهار کوئری آپدیت |
| IT-DAO-04 | P0 | `updateAllWifiAccessState(false)` | هر ۳ ردیف تغییر می‌کند؛ خروجی `3` |
| IT-DAO-05 | P0 | `updateAllMobileAccessState(false)` | هر ۳ ردیف تغییر می‌کند؛ خروجی `3` |
| IT-DAO-06 | P1 | خاموش و بعد روشن‌کردن سراسری | همه فلگ‌ها برمی‌گردند |
| IT-DAO-07 | P0 | `updateInternetUsageAfterFirewall` | مقدار مصرف «بعد فایروال» عوض می‌شود و ستون `totalInternetUsage` دست‌نخورده می‌ماند |
| IT-DAO-08 | P1 | `updateTotalInternetUsage` | فقط ستون کل عوض می‌شود |
| IT-DAO-09 | P1 | `getInternetUsageAfterFirewall`/`getTotalInternetUsage` بعد از آپدیت | flow مقدار جدید را emit می‌کند |
| IT-DAO-10 | P2 | `get` روی پکیج ناموجود | `null` |
| IT-DAO-11 | P0 | `deleteAppWithPackageName` | فقط همان ردیف حذف می‌شود؛ خروجی `1` |
| IT-DAO-12 | P2 | حذف دوباره همان اپ | بار دوم `0` |
| IT-DAO-13 | P1 | `deleteAll` | جدول خالی و تعداد حذف‌شده برمی‌گردد |
| IT-DAO-14 | P0 | `insert` دوباره همان `packageName` | ردیف جایگزین می‌شود (REPLACE، نه تکراری) و شمارش ثابت می‌ماند |
| IT-DAO-17 | P1 | `insertAll` دوباره همان `packageName` | رفتار فعلی `IGNORE` مستند و ثابت می‌شود: ردیف قبلی (نام/uid قدیمی) دست‌نخورده می‌ماند |
| IT-DAO-15 | P1 | `getTotalCount` با سرچ | شمارش درست |
| IT-DAO-16 | P1 | `getZeroUsageCount` قبل/بعد از آپدیت مصرف | شمارش صفرها کاهش می‌یابد |

### مخزن Room — `DeviceApplicationRepositoryImplTest` (Instrumented)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| IT-REPO-01 | P0 | درج و بازخوانی یک اپ | همه فیلدها (uid، نام، مصرف کل، مصرف بعد فایروال، فلگ‌ها) حفظ می‌شوند |
| IT-REPO-02 | P2 | `get` روی پکیج ناموجود | `null` |
| IT-REPO-03 | P1 | `insertAll` سه اپ | `getTotalCount == 3` |
| IT-REPO-04 | P1 | `getPageAll` | ردیف‌های `AppListModel` با `totalInternetUsage = 0` و `internetUsageAfterFirewall = 0` نگاشت می‌شوند |
| IT-REPO-05 | P0 | فیلترهای بیشترین/کمترین/صفر مصرف | ترتیب و مجموعه درست |
| IT-REPO-06 | P1 | سرچ در پیجینگ و شمارش | فقط اپ‌های منطبق |
| IT-REPO-07 | P0 | آپدیت مصرف | خروجی `1` برای ردیف موجود و `0` برای ناموجود؛ مقدار ذخیره می‌شود |
| IT-REPO-08 | P1 | `updateWifiState`/`updateMobileDataState` | از طریق flow قابل مشاهده است |
| IT-REPO-09 | P1 | آپدیت سراسری فلگ‌ها | همه اپ‌ها تغییر می‌کنند؛ خروجی برابر تعداد |
| IT-REPO-10 | P1 | حذف تک اپ و حذف همه | خروجی درست و مخزن خالی می‌شود |
| IT-REPO-11 | P1 | `getInternetUsageAfterFirewall` بعد از آپدیت | مقدار جدید |
| IT-REPO-12 | P1 | لیست‌های بیشترین/کمترین مصرف | ترتیب درست |

### اعلان‌های ViewModel سرویس — `FirewallManagementViewModelTest` (Instrumented)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| IT-VM-01 | P0 | `updateFirewallConnectionState(true)` | در repository ذخیره می‌شود و state صفحه `true` می‌شود |
| IT-VM-02 | P0 | روشن و بعد خاموش‌کردن | هر دو مقدار ذخیره می‌شوند (`[true, false]`) |
| IT-VM-03 | P1 | تغییر مقدار در DataStore | collector صفحه آینه می‌کند |
| IT-VM-04 | P1 | `tryConsumeAutoStart` + `resetAutoStart` | فقط یک‌بار مصرف و بعد از reset دوباره یک‌بار |
| IT-VM-05 | P0 | مقدار جدید در `FirewallTrafficObserver` | در `firewallTrafficState` نمایش داده می‌شود |
| IT-VM-06 | P2 | ViewModel تازه | Traffic صفر و وضعیت قطع است |

### تنظیمات — `SettingViewModelTest` (Instrumented)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| IT-VM-07 | P2 | ViewModel تازه | لیست IP خالی و `NetworkType.both` |
| IT-VM-08 | P0 | `updateNetworkType(wifi)` | در repository ذخیره و در Observer منتشر می‌شود |
| IT-VM-09 | P1 | تغییر `none` و بعد `both` | هر دو مقدار ذخیره می‌شوند |
| IT-VM-10 | P0 | `updateIpList(list)` | ذخیره و انتشار در `IpListObserver` |
| IT-VM-11 | P1 | `updateIpList(emptyList())` | لیست خالی ذخیره می‌شود (کوئری‌ها برداشته می‌شوند) |
| IT-VM-12 | P1 | `ipList()` | state از repository پر می‌شود |
| IT-VM-13 | P1 | `networkType()` | state از repository پر می‌شود |

### جزئیات اپ — `AppDetailsViewModelTest` (Instrumented)

| ID | P | سناریو | انتظار |
|---|---|---|---|
| IT-VM-14 | P0 | ردیف در DB نیست | state `ERROR` و پیام `App is deleted!`؛ دیتابیس دست‌نخورده |
| IT-VM-15 | P0 | ردیف هست ولی اپ از دستگاه حذف شده | ردیف از DB حذف می‌شود (نه اپ ناموجود در لیست بماند) و state `ERROR` |
| IT-VM-16 | P0 | `updateWifiAllowed(false)` | در DB ذخیره می‌شود |
| IT-VM-17 | P0 | `updateMobileDataAllowed(false)` | در DB ذخیره می‌شود |
| IT-VM-18 | P1 | `hasUsageAccess` | مقدار دیالوگ برابر `!hasUsageStatsPermission` |
| IT-VM-19 | P2 | `dismissUsageAccessDialog` | فلگ دیالوگ `false` |
| IT-VM-20 | P2 | ViewModel تازه | شمارنده‌ها `-1`، state `INITIAL`، پیام خطا خالی |

```bash
# فقط کلاس‌های این بخش:
./gradlew testDebugUnitTest \
  --tests "com.amnpardaz.firewall.core.data.shreMethods.UsageAggregatorTest" \
  --tests "com.amnpardaz.firewall.features.firewall_management.data.repository.FirewallRepositoryImplTest"

# همه تست‌های ابزارداری این بخش (لیست کلاس‌ها در یک خط، بدون فاصله):
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.amnpardaz.firewall.core.data.repository.NetworkTypeRepositoryImplTest,com.amnpardaz.firewall.features.managing_device_apps.data.database.dao.AppInformationDaoUpdateTest,com.amnpardaz.firewall.features.managing_device_apps.data.repository.DeviceApplicationRepositoryImplTest,com.amnpardaz.firewall.features.firewall_management.presentation.FirewallManagementViewModelTest,com.amnpardaz.firewall.features.settings.presentation.SettingViewModelTest,com.amnpardaz.firewall.features.managing_device_apps.presentation.app_details.AppDetailsViewModelTest

# یا فقط یک کلاس، از Android Studio: راست‌کلیک روی کلاس → Run
```
