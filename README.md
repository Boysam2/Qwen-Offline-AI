# Qwen Offline AI Studio

استودیوی اندرویدی مستقل برای اجرای محلی مدل‌های GGUF با رابط فارسی، چت، تختهٔ هوشمند، فضای پروژه و ابزارهای توسعه.

## وضعیت فعلی

- اسکلت Android + Kotlin + Jetpack Compose روی شاخهٔ `main` ثبت شده است.
- انتخاب فایل GGUF از طریق Storage Access Framework و رابط اولیهٔ تختهٔ رسم وجود دارد.
- ابزارهای پایهٔ تشخیص دستگاه و محدودسازی محافظه‌کارانهٔ منابع اضافه شده‌اند.
- گردش‌کار GitHub Actions برای ساخت Debug APK اضافه شده است.
- **موتور llama.cpp هنوز به اپ متصل نشده و تولید واقعی توکن فعال نیست.**
- ساخت APK و آزمون روی دستگاه واقعی هنوز باید از طریق CI و تست دستگاه تأیید شود.

جزئیات دقیق: `docs/STATUS.md` و `docs/ENGINEERING_PLAN.md`.

## مدل هدف

`Qwen3.5-4B-Q4_K_M.gguf` — مدل و فایل‌های جانبی نباید داخل APK بسته‌بندی شوند؛ کاربر باید آن‌ها را از حافظهٔ دستگاه انتخاب کند. انتخاب فایل `mmproj` به‌تنهایی به معنی فعال بودن پردازش تصویر نیست.

## ساخت

نیازمندی‌ها: JDK 17، Android SDK Platform 36، Build Tools 36.0.0 و Gradle 8.13.

```bash
gradle --no-daemon :app:assembleDebug
```

خروجی Debug در `app/build/outputs/apk/debug/app-debug.apk` قرار می‌گیرد. Workflow گیت‌هاب نیز همین خروجی را به‌عنوان Artifact منتشر می‌کند؛ APK امضاشدهٔ Release هنوز پیکربندی نشده است.

## Runtime

نامزد اصلی اجرای GGUF، پروژهٔ upstream یعنی [ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp) است. انتخاب backend باید بر اساس پشتیبانی runtime و آزمون واقعی دستگاه باشد؛ سرعت توکن تضمین نمی‌شود.

## حریم خصوصی

هیچ endpoint ابری یا کلید API در پروژه تنظیم نشده است. فایل مدل و فضای کاری باید فقط با مجوز انتخاب‌شدهٔ کاربر خوانده شوند.
