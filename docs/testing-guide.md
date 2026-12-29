# راهنمای تست MainFirewall

کیس‌های اجرایی: `docs/test-cases.md`

## قبل از تست

- دستگاه واقعی برای تست شبکه لازم است: Wi-Fi، موبایل‌دیتا، حالت هواپیما.
- امولاتور `x86_64` برای UI، لیست و کانفیگ‌چنج کافی است؛ برای `TC-DL-*` به گوشی واقعی نیاز است.
- دو اپ تست آماده کنید: A با یک قانون، B آزاد. برای تست قطع سشن، یک دانلود نسبتاً بزرگ.
- صفحه وب تست سبک باشد، مثل `example.com`.

## بیلد و نصب

```bash
# ریلیز: اول نسخه قبلی را Uninstall کنید؛ بعد Clean Build بگیرید.
adb install -r app-release.apk
```

- Debug برای تست روزانه کافی است.
- در ریلیز، minify/shrink خاموش است؛ رفتار باید مثل Debug باشد.
- برای اجرای اول خالی: اپ را Clear Data کنید.

## نتیجه را چطور ببینیم؟

به ترتیب اعتماد:

1. صفحه در اپ تست لود می‌شود یا نه.
2. مصرف «بعد فایروال» در جزئیات اپ زیاد می‌شود یا ثابت می‌ماند.
3. شمارنده‌های اعلان فایروال.

## دستورات مفید

```bash
adb logcat | grep -E "Firewall|NetGuard|AndroidRuntime"
adb shell dumpsys connectivity | grep -i metered
adb shell dumpsys notification | grep -i firewall
adb shell pm grant com.amnpardaz.firewall android.permission.POST_NOTIFICATIONS
adb shell appops set --uid com.amnpardaz.firewall GET_USAGE_STATS allow
```

## اولویت‌ها

- **P0:** قبل از هر ریلیز واجب.
- **P1:** بعد از تغییر مرتبط با همان ماژول.
- **P2:** دوره‌ای یا اگر وقت بود.

اسموک ~۱۰ دقیقه‌ای: `TC-RL-01`، `TC-RL-02`، `TC-DL-01`، `TC-DL-02`، `TC-RG-01`، `TC-FW-01`، `TC-FW-02`، `TC-TR-01`

## قالب گزارش باگ

```text
عنوان:
کیس مرتبط:
Build/debug یا release + commit:
دستگاه/Android:
شبکه: Wi-Fi / Mobile / Airplane
قدم‌ها:
انتظار:
واقعی:
لاگ:
```

## وضعیت تست خودکار

تست‌های خودکار (unit برای IP/مپر/کانورتور و instrumented برای پیجینگ DAO و ذخیره IP) نوشته شده‌اند؛ فهرست و دستور اجرا در `docs/automated-tests.md`. تصمیم سرویس و JNI هنوز دستی با `TC-DL-*`/`TC-IP-*` تست می‌شود.

## Release Gate

- [ ] نسخه قبلی Uninstall و Clean Build ریلیز انجام شد.
- [ ] `TC-RL-01` و `TC-RL-02` پاس شدند.
- [ ] اسموک P0 روی گوشی واقعی پاس شد.
- [ ] رگرسیون‌های `TC-RG-01..03` پاس شدند.
- [ ] چرخش در تب‌ها و با فایروال روشن تست شد.
- [ ] ۵ دقیقه بیکاری: داغی غیرعادی یا اسپم اعلان دیده نشد.
