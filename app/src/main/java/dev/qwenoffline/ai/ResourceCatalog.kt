package dev.qwenoffline.ai

data class ResourceLink(val title: String, val description: String, val url: String)
object ResourceCatalog {
    val links = listOf(
        ResourceLink("llama.cpp", "موتور استنتاج GGUF", "https://github.com/ggml-org/llama.cpp"),
        ResourceLink("llama.android", "نمونهٔ رسمی Android", "https://github.com/ggml-org/llama.cpp/tree/master/examples/llama.android"),
        ResourceLink("Qwen3.5 GGUF", "مدل هدف", "https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF"),
        ResourceLink("Android NDK", "ساخت Native", "https://developer.android.com/ndk"),
        ResourceLink("CMake", "سیستم ساخت C/C++", "https://cmake.org/documentation/"),
        ResourceLink("Jetpack Compose", "رابط اندروید", "https://developer.android.com/jetpack/compose"),
        ResourceLink("Material 3", "سیستم طراحی", "https://m3.material.io/"),
        ResourceLink("Vulkan", "شتاب‌دهی گرافیکی", "https://developer.android.com/games/develop/vulkan"),
        ResourceLink("Qualcomm AI Hub", "مدل‌ها و آزمون دستگاه", "https://aihub.qualcomm.com/"),
        ResourceLink("Rive", "انیمیشن تعاملی", "https://rive.app/"),
        ResourceLink("Lottie", "انیمیشن برداری", "https://github.com/airbnb/lottie-android"),
        ResourceLink("Excalidraw", "تخته و دیاگرام", "https://github.com/excalidraw/excalidraw"),
        ResourceLink("tldraw", "بوم بی‌نهایت", "https://github.com/tldraw/tldraw"),
        ResourceLink("Tree-sitter", "تجزیهٔ ساختاری کد", "https://github.com/tree-sitter/tree-sitter"),
        ResourceLink("Android Developers", "مستندات رسمی", "https://developer.android.com/")
    )
}
