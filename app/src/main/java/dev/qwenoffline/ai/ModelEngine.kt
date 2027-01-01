package dev.qwenoffline.ai

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.arm.aichat.UnsupportedArchitectureException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Real adapter over the pinned upstream llama.cpp Android binding. */
class LlamaCppModelEngine(context: Context) {
    private val appContext = context.applicationContext
    private val inference: InferenceEngine = AiChat.getInferenceEngine(appContext)
    private var retainedDescriptor: ParcelFileDescriptor? = null

    @Volatile
    var isLoaded: Boolean = false
        private set

    fun currentStateLabel(): String = inference.state.value.javaClass.simpleName

    suspend fun load(uri: Uri, tuning: EffectiveTuning): EngineResult = withContext(Dispatchers.IO) {
        unloadInternal()
        validateGgufHeader(uri)
        val opened = appContext.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("اندروید نتوانست فایل مدل را باز کند.")
        if (opened.statSize == 0L) {
            opened.close()
            throw IOException("فایل مدل خالی است؛ یک فایل GGUF معتبر انتخاب کن.")
        }

        val modelPath = try {
            val size = opened.statSize
            val seekable = size > 0L && runCatching {
                Os.lseek(opened.fileDescriptor, 0L, OsConstants.SEEK_CUR)
                Os.lseek(opened.fileDescriptor, 0L, OsConstants.SEEK_SET)
            }.isSuccess

            if (seekable) {
                retainedDescriptor = opened
                "/proc/self/fd/${opened.fd}"
            } else {
                opened.close()
                importToPrivateStorage(uri, size)
            }
        } catch (error: Throwable) {
            runCatching { opened.close() }
            throw error
        }

        try {
            val initialState = try {
                withTimeout(180_000L) {
                    inference.state.first {
                        it is InferenceEngine.State.Initialized || it is InferenceEngine.State.Error
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                throw IOException("راه‌اندازی موتور محلی بیش از ۱۸۰ ثانیه طول کشید. وضعیت موتور: ${inference.state.value.javaClass.simpleName}", timeout)
            }
            if (initialState is InferenceEngine.State.Error) throw initialState.exception

            inference.configure(
                contextTokens = tuning.tuning.contextTokens,
                cpuThreads = tuning.tuning.cpuThreads,
                batchSize = tuning.tuning.batchSize
            )
            inference.loadModel(modelPath)
            inference.setSystemPrompt(
                "تو Qwen، دستیار آفلاین فارسی در یک دستگاه اندرویدی هستی. " +
                    "پاسخ‌ها دقیق، آموزشی و ساختارمند باشند. اگر متن بازیابی‌شده از کتابخانهٔ محلی ارائه شد، " +
                    "آن را منبع احتمالی بدان، نام سند را ذکر کن و در صورت نبود شواهد حدس نزن."
            )
            isLoaded = true
            EngineResult(
                loaded = true,
                message = "مدل با llama.cpp بارگذاری شد · Context ${tuning.tuning.contextTokens} · " +
                    "${tuning.tuning.cpuThreads} thread · Batch ${tuning.tuning.batchSize}"
            )
        } catch (error: Throwable) {
            runCatching { inference.cleanUp() }
            retainedDescriptor?.close()
            retainedDescriptor = null
            if (error is UnsupportedArchitectureException) {
                throw IOException("معماری این فایل GGUF توسط نسخهٔ فعلی موتور پشتیبانی نمی‌شود. گزارش کامل را کپی کن تا نسخهٔ مناسب موتور بررسی شود.", error)
            }
            throw error
        }
    }

    fun generate(prompt: String): Flow<String> {
        check(isLoaded) { "ابتدا مدل را بارگذاری کن." }
        return inference.sendUserPrompt(prompt, predictLength = 1024)
    }

    suspend fun benchmark(promptTokens: Int = 256, generatedTokens: Int = 96): String =
        withContext(Dispatchers.IO) {
            check(isLoaded) { "ابتدا مدل را بارگذاری کن." }
            inference.bench(pp = promptTokens, tg = generatedTokens, pl = 1, nr = 3)
        }

    suspend fun unload() = withContext(Dispatchers.IO) { unloadInternal() }

    private suspend fun unloadInternal() {
        if (isLoaded) {
            runCatching { inference.cleanUp() }
            isLoaded = false
        }
        retainedDescriptor?.close()
        retainedDescriptor = null
    }

    private fun validateGgufHeader(uri: Uri) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("اندروید نتوانست محتوای فایل مدل را بخواند.")
        input.use { stream ->
            val magic = ByteArray(4)
            var offset = 0
            while (offset < magic.size) {
                val count = stream.read(magic, offset, magic.size - offset)
                if (count < 0) throw IOException("فایل مدل ناقص است؛ سربرگ GGUF خوانده نشد.")
                offset += count
            }
            if (magic[0] != 0x47.toByte() || magic[1] != 0x47.toByte() ||
                magic[2] != 0x55.toByte() || magic[3] != 0x46.toByte()) {
                throw IOException("فایل انتخاب‌شده GGUF معتبر نیست. فایل اصلی مدل با پسوند .gguf را انتخاب کن؛ فایل ZIP یا فایل ناقص قابل بارگذاری نیست.")
            }
        }
    }
    private fun importToPrivateStorage(uri: Uri, knownSize: Long): String {
        val directory = File(appContext.filesDir, "models").apply { mkdirs() }
        val available = StatFs(directory.absolutePath).availableBytes
        val reserve = 256L * 1024L * 1024L
        if (knownSize > 0 && available < knownSize + reserve) {
            throw IOException("فضای آزاد برای واردکردن مدل کافی نیست؛ فایل حدود ${(knownSize / 1_000_000_000.0).toInt()} گیگابایت است.")
        }
        val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "qwen-model.gguf"
        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
            if (it.endsWith(".gguf", ignoreCase = true)) it else "qwen-model.gguf"
        }
        val target = File(directory, safeName)
        val temporary = File(directory, "$safeName.part")
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(temporary).use { output ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        } ?: throw IOException("جریان فایل مدل قابل خواندن نیست.")
        if (knownSize > 0L && temporary.length() != knownSize) {
            temporary.delete()
            throw IOException("حجم فایل واردشده با اندازهٔ اصلی برابر نیست؛ فایل ناقص است.")
        }
        try {
            // Replace atomically where supported; never reuse a same-sized but different GGUF.
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (error: Throwable) {
            temporary.delete()
            throw IOException("ذخیرهٔ امن مدل در حافظهٔ خصوصی برنامه ناموفق بود: ${error.message}")
        }
        return target.absolutePath
    }
}

data class EngineResult(val loaded: Boolean, val message: String)
