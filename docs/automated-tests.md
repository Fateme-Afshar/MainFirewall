# تست‌های خودکار

تست‌های دستی شبکه در `docs/test-cases.md` هستند؛ این سند فقط تست‌های کدی (JUnit) را توضیح می‌دهد.

## چه کلاسی چه چیزی را تست می‌کند؟

| کلاس تست | نوع | اجرا روی | پوشش |
|---|---|---|---|
| `IpBlockManagerTest` | Unit | JVM | نگه‌داشتن لیست IP بلاک‌شده: اضافه‌کردن، جایگزینی، پاک‌شدن |
| `IpBlockRepositoryImplTest` | Unit | JVM | نرمال‌سازی IPv4: صفرهای اضافه (`008.…`)، رد IP نامعتبر و سرریز (`256.…`) |
| `AppInformationMapperTest` | Unit | JVM | تبدیل Entity↔Domain بدون کسر فیلد؛ صفرشدن مصرف در `AppListModel.toDomain()` |
| `ConvertersTest` | Unit | JVM | `StringListConverter` و `DateConverter`: رفت‌وبرگشت و null/خالی |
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

- **تصمیم `FirewallVpnService.checkPacketAllowed` و مسیر JNI**: به `VpnService`، اندروید و کتابخانه نیتیو وابسته است؛ در حال حاضر با تست‌های دستی `TC-DL-*` و `TC-IP-*` پوشش داده می‌شود.
- **UI و دیالوگ‌های پرمیشن**: دستی، طبق `docs/test-cases.md`.

قدم بعدی منطقی: جدا کردن منطق تصمیم از سرویس به یک کلاس خالص قابل‌تست، بعد unit test برای ترتیب تصمیم‌ها (خود اپ ← سیستمی ← block-all ← IP ← قانون شبکه).
