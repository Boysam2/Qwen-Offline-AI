# معماری استودیو

## لایه‌ها

1. **UI:** Jetpack Compose فارسی، داشبورد، چت، کتابخانهٔ درس، تخته و آزمایشگاه.
2. **Inference adapter:** `LlamaCppModelEngine`، اتصال به `AiChat` و جریان توکن‌ها.
3. **Native runtime:** binding رسمی Android از llama.cpp؛ build در زمان توسعه از upstream pin شده.
4. **Resource governor:** تنظیم اولیهٔ Context، CPU threads و Batch بر پایهٔ RAM آزاد، thermal status و باتری.
5. **Knowledge vault:** SQLite FTS4، chunking همپوشان، subject metadata و بازیابی آفلاین برای RAG.
6. **Document pipeline:** استخراج محدودشدهٔ متن از PDF/Office/EPUB و قالب‌های متنی.

## اصل فشرده‌سازی

- مدل و `mmproj` در APK قرار نمی‌گیرند.
- فقط ABI `arm64-v8a` ساخته می‌شود.
- runtime از upstream pin شده در زمان build دریافت می‌شود؛ کد بومی عظیم به مخزن اپ کپی نمی‌شود.
- فایل‌های سند در حافظهٔ موقت پردازش می‌شوند؛ آرشیوهای Office/EPUB روی دیسک extract نمی‌شوند.
- حافظهٔ درسی به قطعه‌های محدود تقسیم می‌شود و فقط قطعه‌های مرتبط وارد prompt می‌شوند.

## مواردی که هنوز نیازمند مهندسی‌اند

- backend multimodal واقعی برای تصویر و `mmproj`.
- OCR/ASR/Video pipeline اختیاری و محلی.
- ایندکس نمادهای کد، diff و workspace agent با مجوز محدود.
- تختهٔ چندصفحه‌ای با لایه‌ها، selection/lasso، اشکال، جدول، متن، تصویر، export و ارسال snapshot به مدل.
- renderer واقعی Timeline به GIF/MP4.
- بنچمارک روی چند دستگاه و تنظیم حرارتی زمان اجرا.
