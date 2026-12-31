# انتخاب runtime برای GGUF روی Android

## انتخاب فعلی

از binding رسمی Android در مخزن `ggml-org/llama.cpp/examples/llama.android` استفاده می‌شود. دلیل انتخاب: مسیر Android نگه‌داری‌شده، API Kotlin برای بارگذاری و تولید جریانی، و CMake/NDK رسمی برای اجرای محلی GGUF.

## Pin و build

- upstream commit: `08a6a337a7979aa632ce4720b2b9c4a7044fa3f1`
- NDK: `29.0.13113456`
- CMake: `3.31.6`
- ABI هدف: `arm64-v8a`
- مدل: `Qwen3.5-4B-Q4_K_M.gguf`

اسکریپت `scripts/fetch-llama-cpp.sh` نسخهٔ دقیق را دریافت می‌کند و API تنظیم Context/threads/Batch را به binding اضافه می‌کند. مقدارهای پیش‌فرض محافظه‌کارانه‌اند؛ کارایی واقعی باید روی دستگاه اندازه‌گیری شود.

## نکات کارایی

- سرعت decode با prefill یکسان نیست؛ هر دو باید جداگانه اندازه‌گیری شوند.
- دمای دستگاه، حافظهٔ آزاد، Context و تعداد thread بر سرعت پایدار اثر می‌گذارند.
- فقط وقتی backend واقعاً load و benchmark شود می‌توان از شتاب‌دهی آن حرف زد.
- این نسخه از CPU path رسمی استفاده می‌کند؛ GPU/NPU acceleration هنوز اثبات نشده است.
- برای دستگاه‌های ARM64، ساخت یک ABI حجم بسته را نسبت به APK چندمعماری کاهش می‌دهد.

## محدودیت multimodal

binding فعلی به مسیر متن متصل است. فایل `mmproj` به‌تنهایی vision را فعال نمی‌کند؛ برای تصویر باید API multimodal native و ورودی image embedding به صورت مستقل پیاده‌سازی و آزموده شود.
