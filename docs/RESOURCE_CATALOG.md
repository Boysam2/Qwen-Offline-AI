# Official integration and reference catalog

The app exposes links to these projects in its Tools screen. A reference link is not proof that the project is fully integrated.

| # | Project / docs | Intended role | Current state |
|---:|---|---|---|
| 1 | https://github.com/ggml-org/llama.cpp | GGUF inference engine | Pinned and fetched by build script |
| 2 | https://github.com/ggml-org/llama.cpp/tree/master/examples/llama.android | Android binding | Used as the native text runtime base |
| 3 | https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF | Qwen3.5 GGUF files | Target model source |
| 4 | https://huggingface.co/Qwen/Qwen3.5-4B | Qwen model card | Model reference |
| 5 | https://developer.android.com/ndk | Android native toolchain | Build dependency |
| 6 | https://cmake.org/documentation/ | Native build configuration | Build dependency |
| 7 | https://developer.android.com/jetpack/compose | Android UI toolkit | UI implementation |
| 8 | https://m3.material.io/ | Material 3 design system | UI design reference |
| 9 | https://developer.android.com/games/develop/vulkan | Vulkan on Android | Research option; not enabled in current runtime |
| 10 | https://aihub.qualcomm.com/ | Qualcomm AI model/device tooling | Device-specific research option |
| 11 | https://rive.app/ | Interactive vector animation | Optional future animation integration |
| 12 | https://github.com/airbnb/lottie-android | Lottie animation playback | Optional future animation integration |
| 13 | https://github.com/excalidraw/excalidraw | Whiteboard / diagram UX reference | UX reference; not embedded |
| 14 | https://github.com/tldraw/tldraw | Infinite canvas UX reference | UX reference; not embedded |
| 15 | https://github.com/tree-sitter/tree-sitter | Syntax-aware code parsing | Planned code-workspace integration |

## Integration gate

Before adding a dependency, record exact upstream revision, license, Android compatibility, transitive dependencies, binary size, security posture and maintenance status. External projects are opened as links until deliberate integration is implemented.
