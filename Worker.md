# Cloudflare Workers — راهنمای استقرار نسخه v2

فایل‌های زیر **تنها منبع معتبر کد ورکرها** هستند (همه با سینتکس ماژول ES و `export default`):

| بخش | فایل کد | دامنه‌ی v2 |
| --- | --- | --- |
| پروکسی Open-Meteo | `workers/mountain-weather-api.js` | `https://mountain-weather-api-v2.iranmountainweather.ir/` |
| دیتابیس اطلس (قلل/پیست‌ها) | `workers/mountain-api.js` | `https://mountain-api-v2.iranmountainweather.ir/` |
| قیمت‌ها و کمپین اشتراک | `workers/ir-mountain-weather-billing.js` | `https://ir-mountain-weather-billing-v2.iranmountainweather.ir/` |
| فعال‌سازی/اشتراک/تیکت + پنل ادمین | `workers/activation-codes-admin.js` | `https://activation-codes-admin-v2.iranmountainweather.ir/` |

نسخه‌ی قدیمی اپ روی دامنه‌های v1 باقی می‌ماند تا کاربران فعلی بدون اختلال کار کنند؛ نسخه‌ی جدید اپ فقط به دامنه‌های v2 وصل است.

## نکات مهم استقرار

1. **هر چهار ورکر v2 باید کد داخل فایل مربوطه را دریافت کنند.** تا قبل از آپلود، Cloudflare پاسخ پیش‌فرض `Hello World!` می‌دهد و اپ به fallback/داده‌ی آفلاین می‌رود.
2. در ورکر `activation-codes-admin-v2` این bindings و متغیرها لازم‌اند:
   - `CODES` و `SUBSCRIPTIONS` و `TICKETS`: بهتر است به همان KV Namespaceهای ورکر v1 وصل شوند تا کدهای فعال‌سازی، اشتراک‌ها و تیکت‌های کاربران فعلی برای اپ جدید هم معتبر و قابل مشاهده باشند.
   - `SESSIONS` و `RATE`: می‌توانند Namespaceهای جدا برای v2 باشند (داده‌ی موقت‌اند و جدا بودنشان از تداخل rate-limit بین v1 و v2 جلوگیری می‌کند).
   - `ADMIN_PASSWORD`: الزامی (همان رمز پنل ادمین موردنظر).
   - `TICKETS`: اگر وصل نباشد، endpointهای تیکت 503 می‌دهند ولی کد/اشتراک کار می‌کند.
   - `ALLOWED_ORIGINS`: اختیاری (برای درخواست‌های اپلیکیشن اندروید لازم نیست؛ بدون Origin پاسخ `*` برمی‌گردد).
3. در `mountain-api.js` نسخه‌ی داده `version: 6` است تا کاربرانی که قبلاً نسخه‌ی قدیمی (v1/v5) را ذخیره کرده‌اند هم یک‌بار همگام‌سازی کامل بگیرند.
4. در `mountain-weather-api.js` باگ تغییر هدرهای Immutable رفع شده؛ درخواست‌های موفق کش می‌شوند و در خطای 5xx/429/شبکه داده‌ی کهنه سرو می‌شود.
5. قیمت‌های `ir-mountain-weather-billing-v2` با پیش‌فرض‌های آفلاین اپ یکی است و `isPopular` همه‌ی پلن‌ها صریح تعریف شده (`annual` محبوب).

## تست سریع بعد از آپلود

```bash
curl -s "https://mountain-weather-api-v2.iranmountainweather.ir/v1/forecast?latitude=35.95&longitude=52.11&current=temperature_2m&forecast_days=1"
curl -s "https://mountain-api-v2.iranmountainweather.ir/" | head -c 80
curl -s "https://ir-mountain-weather-billing-v2.iranmountainweather.ir/api/billing/plans?t=1"
curl -s -o /dev/null -w "%{http_code}\n" "https://activation-codes-admin-v2.iranmountainweather.ir/"
```

پاسخ مورد انتظار: اولی JSON دارای `current`/`hourly`، دومی JSON دارای `"version":6`، سومی JSON دارای `plans`، و آخری `200`.

## آمادگی مهاجرت آینده به Express

قرارداد فعلی اپ و ورکرها (مسیرها، متدها، کدهای وضعیت، ساختار JSON و هدرهای مهم مثل `Allow`، `Cache-Control` و ETag) باید در نسخه‌ی Express دقیقاً حفظ شود تا اپ بدون تغییر کار کند. برای مهاجرت کم‌دردسر:

1. **حفظ دامنه‌های v2:** بهترین حالت این است که همین چهار دامنه‌ی v2 (از طریق DNS/پروکسی) به سرور Express وصل شوند؛ در این صورت اپ فعلی و نسخه‌های منتشرشده بدون آپدیت کار می‌کنند.
2. **در صورت تغییر دامنه:** فقط چهار ثابت `WEATHER_PROXY_BASE_URL`، `ATLAS_SYNC_URL`، `BILLING_BASE_URL` و `ACTIVATION_BASE_URL` در `ApiConfig.kt` عوض می‌شوند و هاست‌های قبلی (v1 و v2) در لیست‌های `*_MANAGED_HOSTS` باقی می‌مانند تا تنظیمات ذخیره‌شده‌ی کاربران خودکار به پیش‌فرض جدید منتقل شود. `OPEN_METEO_BASE_URL` در `.env.example` هم باید به‌روز شود.
3. **داده‌ها:** محتوای KVهای `CODES`، `SUBSCRIPTIONS`، `TICKETS` باید با همان کلیدها/IDها و ساختار JSON به PostgreSQL منتقل شود؛ `SESSIONS` و `RATE` داده‌ی موقت‌اند.
4. **نکات رفتاری که باید در Express بازتولید شوند:** تراکنش اتمیک برای مصرف کد در `verify` (به‌جای قفل KV)، کش و رفتار «سرو داده‌ی کهنه در خطای شبکه» در پروکسی آب‌وهوا، تشخیص IP کاربر با `trust proxy`، کوکی امن، منطق CORS و ETag ضعیف `W/"v6"`.
5. **تست قراردادی:** درخواست‌های بخش «تست سریع بعد از آپلود» به‌همراه تست‌های واحد قراردادی اپ (`ApiConfigTest`، `SupportTicketContractTest` و `OpenMeteoResponseValidationTest`) مرجع رفتار مورد انتظار هستند و می‌توان همین سناریوها را روی Express هم اجرا کرد.
