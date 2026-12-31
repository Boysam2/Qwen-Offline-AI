package dev.qwenoffline.ai

data class ResourceLink(
    val title: String,
    val subtitle: String,
    val category: String,
    val url: String,
    val status: String = "مرجع رسمی"
)

object ResourceCatalog {
    val links = listOf(
        ResourceLink("llama.cpp", "موتور اصلی استنتاج محلی و GGUF", "هوش مصنوعی", "https://github.com/ggml-org/llama.cpp", "موتور منتخب"),
        ResourceLink("نمونه Android در llama.cpp", "نمونهٔ رسمی Kotlin/JNI و رابط inference اندروید", "هوش مصنوعی", "https://github.com/ggml-org/llama.cpp/tree/master/examples/llama.android", "الگوی اتصال"),
        ResourceLink("Qwen3.5-4B GGUF", "مدل اصلی Q4_K_M و فایل‌های جانبی", "مدل", "https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF", "مدل هدف"),
        ResourceLink("Qwen3.5", "صفحهٔ مدل پایه و مستندات خانوادهٔ Qwen", "مدل", "https://huggingface.co/Qwen/Qwen3.5-4B", "مرجع مدل"),
        ResourceLink("Android NDK", "کامپایل C/C++ و کتابخانه‌های بومی", "ساخت APK", "https://developer.android.com/ndk"),
        ResourceLink("CMake", "پیکربندی و ساخت لایهٔ Native", "ساخت APK", "https://cmake.org/documentation/"),
        ResourceLink("Jetpack Compose", "رابط بومی و واکنش‌گرا برای اندروید", "رابط کاربری", "https://developer.android.com/jetpack/compose"),
        ResourceLink("Material 3", "سیستم طراحی، رنگ، سطح و اجزای UI", "رابط کاربری", "https://m3.material.io/"),
        ResourceLink("Vulkan", "رابط گرافیکی و محاسباتی سطح پایین", "شتاب‌دهی", "https://developer.android.com/games/develop/vulkan"),
        ResourceLink("Qualcomm AI Hub", "مدل‌ها و آزمون‌های شتاب‌دهی روی دستگاه‌های Qualcomm", "شتاب‌دهی", "https://aihub.qualcomm.com/"),
        ResourceLink("Rive", "انیمیشن تعاملی و state machine", "انیمیشن", "https://rive.app/"),
        ResourceLink("Lottie Android", "پخش انیمیشن‌های برداری JSON", "انیمیشن", "https://github.com/airbnb/lottie-android"),
        ResourceLink("Excalidraw", "تختهٔ سفید، دیاگرام و طراحی دست‌آزاد", "تخته", "https://github.com/excalidraw/excalidraw"),
        ResourceLink("tldraw", "بوم بی‌نهایت و ابزارهای ترسیم", "تخته", "https://github.com/tldraw/tldraw"),
        ResourceLink("Tree-sitter", "تجزیهٔ نحوی کد و تحلیل ساختاری فایل‌ها", "کدنویسی", "https://github.com/tree-sitter/tree-sitter")
    )
}
