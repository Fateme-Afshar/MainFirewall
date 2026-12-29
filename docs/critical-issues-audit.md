# ممیزی CPU / باتری / حافظه

**نتیجه کوتاه:** Memory leak کلاسیک و لوپ پردازش فراری پیدا نشد. یک ریسک مهم ANR هنگام توقف سرویس و چند مورد بهبود متوسط وجود دارد.

## یافته‌ها

| اولویت | مورد | کجا | اثر | فیکس پیشنهادی |
|---|---|---|---|---|
| HIGH-1 | `join()` بدون timeout + `runBlocking` در `onDestroy` | `FirewallService.stopVpn/stopNativeTunnel` | هنگ پروسس هنگام توقف سرویس؛ ریسک ANR | توقف کامل روی IO + timeout برای join |
| MEDIUM-1 | خطای upstream، collect فلوها را برای همیشه تمام می‌کند | کالکتورهای `ipList`، اپ‌ها، اتصال | سرویس بی‌صدا با قوانین کهنه ادامه می‌دهد | `.retry`/`.catch` روی خود Flow |
| MEDIUM-2 | `NetworkStatsManager` روی ترد اصلی | `AppDetailsViewModel` | jank و CPU اضافی در صفحه جزئیات | انتقال به `Dispatchers.IO` + throttle |
| MEDIUM-3 | `startNotification()` در `onCreate` بدون گارد | `FirewallService.onCreate` | ریسک آینده برای auto-start از بک‌گراند | همان try/catch موجود در `onStartCommand` |
| MEDIUM-4 | کش آیکون بدون سقف | `AppListViewModel.iconCache` | رشد RAM تا عمر پروسس | `LruCache` با سقف مشخص |

## موارد کوچک‌تر

- `onCapabilitiesChanged`: رفرش کامل وضعیت شبکه در هر کال‌بک؛ بهتر است اول کش ۲ثانیه‌ای چک شود.
- `convertToUiModels`: برای هر اپ دو بار `getApplicationInfo`؛ یک بار کافی است.
- `ServiceSinkhole.getUidQ`: برای هر سشن یک `Log.d`؛ سربارش کم است، ولی لاگ‌اسپم دارد.
- `packagesByUid` / `uidByPackage`: بدون پاک‌سازی، ولی محدود به اپ‌های نصب‌شده‌اند.
- اپیزود epoll هر ۱۰۰ms و نبود WakeLock: رفتار قابل قبول upstream NetGard.

## سالم و دست‌نخورده

- Polling تطبیقی: ۵s فعال ← ۳۰s بیکار؛ نوتیفیکیشن فقط با تغییر متن.
- Fingerprint برای جلوگیری از rebuild بی‌دلیل فیلترها.
- فلش مصرف با Mutex؛ entry صفر از `pendingUsage` حذف می‌شود.
- کش ۲ثانیه‌ای وضعیت شبکه در مسیر تصمیم پکت.
- بستن `vpnInterface`، کنسل `maintenanceJob` و scope، unregister کال‌بک شبکه.
- پیجینگ ۵۰تایی و debounce جستجو (۳۰۰ms).

## ترتیب فیکس پیشنهادی

1. HIGH-1: خروج توقف سرویس از ترد اصلی + timeout
2. MEDIUM-2: IO برای محاسبه مصرف جزئیات
3. MEDIUM-1: retry برای فلوهای سرویس
4. MEDIUM-3: گارد یکسان `startNotification`
5. MEDIUM-4: سقف‌دار کردن کش آیکون
6. موارد کوچک بالا

## تأیید روی دستگاه

این ممیزی استاتیک است. برای عدد واقعی:

```bash
adb shell dumpsys batterystats --reset
adb shell dumpsys meminfo com.amnpardaz.firewall
```

و در Android Studio از Profiler (CPU/Energy) هنگام مرور و بیکاری استفاده کنید.
