#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/third_party/llama.cpp"
PIN="08a6a337a7979aa632ce4720b2b9c4a7044fa3f1"
mkdir -p "$ROOT/third_party"
if [[ ! -d "$DEST/.git" ]]; then
  git clone --filter=blob:none https://github.com/ggml-org/llama.cpp.git "$DEST"
fi
git -C "$DEST" fetch --depth 1 origin "$PIN"
git -C "$DEST" checkout --detach "$PIN"
git -C "$DEST" reset --hard "$PIN"

python3 - "$DEST/examples/llama.android/lib/src/main/cpp/ai_chat.cpp" \
          "$DEST/examples/llama.android/lib/src/main/java/com/arm/aichat/InferenceEngine.kt" \
          "$DEST/examples/llama.android/lib/src/main/java/com/arm/aichat/internal/InferenceEngineImpl.kt" \
          "$DEST/examples/llama.android/lib/build.gradle.kts" <<'PY'
from pathlib import Path
import re, sys
cpp_path, api_path, impl_path, gradle_path = map(Path, sys.argv[1:])

# Runtime-configurable context, CPU threads and batch size.
s = cpp_path.read_text()
replacements = {
    r"constexpr int\s+N_THREADS_MIN\s*=\s*2;": "static int N_THREADS_MIN = 1;",
    r"constexpr int\s+N_THREADS_MAX\s*=\s*4;": "static int N_THREADS_MAX = 6;",
    r"constexpr int\s+N_THREADS_HEADROOM\s*=\s*2;": "static int N_THREADS_HEADROOM = 1;",
    r"constexpr int\s+DEFAULT_CONTEXT_SIZE\s*=\s*8192;": "static int DEFAULT_CONTEXT_SIZE = 4096;",
    r"constexpr int\s+BATCH_SIZE\s*=\s*512;": "static int BATCH_SIZE = 128;",
}
for pattern, replacement in replacements.items():
    s2, n = re.subn(pattern, replacement, s, count=1)
    if n != 1:
        raise SystemExit(f"Expected exactly one match in ai_chat.cpp for {pattern}; got {n}")
    s = s2
if "#include <algorithm>" not in s:
    s = "#include <algorithm>\n" + s
anchor = "static common_sampler                   * g_sampler;\n"
addition = '''static common_sampler                   * g_sampler;
static int g_configured_threads = 4;

extern "C" JNIEXPORT void JNICALL
Java_com_arm_aichat_internal_InferenceEngineImpl_configureNative(
        JNIEnv *, jobject, jint n_ctx, jint n_threads, jint n_batch) {
    const int cpu_count = std::max(1, (int) sysconf(_SC_NPROCESSORS_ONLN));
    DEFAULT_CONTEXT_SIZE = std::clamp((int) n_ctx, 512, 16384);
    g_configured_threads = std::clamp((int) n_threads, 1, std::min(6, cpu_count));
    BATCH_SIZE = std::clamp((int) n_batch, 16, 512);
}
'''
if anchor not in s:
    raise SystemExit("Could not find native global insertion point")
s = s.replace(anchor, addition, 1)
old = '''    const int n_threads = std::max(N_THREADS_MIN, std::min(N_THREADS_MAX,
                                                     (int) sysconf(_SC_NPROCESSORS_ONLN) -
                                                     N_THREADS_HEADROOM));'''
new = '''    const int n_threads = std::max(1, std::min(g_configured_threads,
                                                     (int) sysconf(_SC_NPROCESSORS_ONLN)));'''
if old not in s:
    raise SystemExit("Could not patch native thread selection")
s = s.replace(old, new, 1)
cpp_path.write_text(s)

api = api_path.read_text()
api_anchor = "    suspend fun loadModel(pathToModel: String)\n"
if api_anchor not in api:
    raise SystemExit("Could not locate InferenceEngine.loadModel API")
api = api.replace(api_anchor, api_anchor + "\n    /** Configure native context, CPU threads and batch before loading a model. */\n    suspend fun configure(contextTokens: Int, cpuThreads: Int, batchSize: Int)\n", 1)
api_path.write_text(api)

impl = impl_path.read_text()
external_anchor = "    @FastNative\n    private external fun load(modelPath: String): Int\n"
if external_anchor not in impl:
    raise SystemExit("Could not locate InferenceEngineImpl.load JNI declaration")
impl = impl.replace(external_anchor, external_anchor + "\n    @FastNative\n    private external fun configureNative(contextTokens: Int, cpuThreads: Int, batchSize: Int)\n", 1)
method_anchor = "    /**\n     * Load the LLM\n     */\n    override suspend fun loadModel(pathToModel: String) ="
method = '''    /** Apply conservative runtime settings before loading a model. */
    override suspend fun configure(contextTokens: Int, cpuThreads: Int, batchSize: Int) =
        withContext(llamaDispatcher) {
            check(_state.value is InferenceEngine.State.Initialized) {
                "Runtime configuration is only allowed before loading a model"
            }
            configureNative(contextTokens, cpuThreads, batchSize)
        }

'''
if method_anchor not in impl:
    raise SystemExit("Could not locate InferenceEngineImpl.loadModel implementation")
impl = impl.replace(method_anchor, method + method_anchor, 1)
init_old = '''            } catch (e: Exception) {
                Log.e(TAG, "Failed to load native library", e)
                throw e
            }'''
init_new = '''            } catch (e: Throwable) {
                Log.e(TAG, "Failed to load native library", e)
                val reported = if (e is Exception) e else RuntimeException("Native runtime initialization failed", e)
                _state.value = InferenceEngine.State.Error(reported)
            }'''
if init_old not in impl:
    raise SystemExit("Could not locate native initialization error handler")
impl = impl.replace(init_old, init_new, 1)
impl_path.write_text(impl)

# Build only ARM64 to keep the target APK compact.
gradle = gradle_path.read_text()
old_abi = 'abiFilters += listOf("arm64-v8a", "x86_64")'
if old_abi in gradle:
    gradle = gradle.replace(old_abi, 'abiFilters += listOf("arm64-v8a")', 1)
elif 'abiFilters += listOf("arm64-v8a")' not in gradle:
    raise SystemExit("Could not apply ARM64-only ABI filter")
gradle_path.write_text(gradle)
PY

printf 'llama.cpp pinned at %s\n' "$(git -C "$DEST" rev-parse HEAD)"
