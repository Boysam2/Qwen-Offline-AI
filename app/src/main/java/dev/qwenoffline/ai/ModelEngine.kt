package dev.qwenoffline.ai

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.Flow

interface ModelEngine {
    val engineName: String
    suspend fun load(context: Context, modelUri: Uri): EngineResult
    fun generate(prompt: String): Flow<String>
    suspend fun unload()
}

data class EngineResult(val loaded: Boolean, val message: String)

/** Explicit placeholder: never pretends that model inference is available. */
class RuntimeNotIntegratedEngine : ModelEngine {
    override val engineName = "llama.cpp — integration pending"
    override suspend fun load(context: Context, modelUri: Uri) = EngineResult(false, "موتور Native هنوز متصل نشده است.")
    override fun generate(prompt: String): Flow<String> = kotlinx.coroutines.flow.flow {
        throw IllegalStateException("No inference backend is connected")
    }
    override suspend fun unload() = Unit
}
