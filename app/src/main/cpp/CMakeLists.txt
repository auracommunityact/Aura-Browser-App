cmake_minimum_required(VERSION 3.22.1)
project(veyra_llama_jni LANGUAGES C CXX)

include(FetchContent)

# Pinned ggml-org/llama.cpp commit SHA (b9549: verified LLM_ARCH_GEMMA4 / gemma4.cpp + E2B PLE support)
set(VEYRA_LLAMA_CPP_COMMIT "04eb4c446d22b63449d5dc41c038987d4d8cc3a6")

# Keep APK lean and avoid unsupported Android NDK/toolchain features.
# GGML_NATIVE=OFF ensures baseline ARMv8.0-A / NEON compatibility across all arm64-v8a devices
# without forcing dotprod/i8mm instructions that older SoCs lack.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_RPC OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)

if(POLICY CMP0135)
    cmake_policy(SET CMP0135 NEW)
endif()

FetchContent_Declare(
    llama_cpp
    URL "https://github.com/ggml-org/llama.cpp/archive/${VEYRA_LLAMA_CPP_COMMIT}.tar.gz"
)
FetchContent_MakeAvailable(llama_cpp)

find_package(Threads REQUIRED)

set(VEYRA_MTMD_DIR "${llama_cpp_SOURCE_DIR}/tools/mtmd")
add_library(veyra_mtmd STATIC
    "${VEYRA_MTMD_DIR}/mtmd.cpp"
    "${VEYRA_MTMD_DIR}/mtmd-audio.cpp"
    "${VEYRA_MTMD_DIR}/mtmd-image.cpp"
    "${VEYRA_MTMD_DIR}/mtmd-helper.cpp"
    "${VEYRA_MTMD_DIR}/clip.cpp"
    "${VEYRA_MTMD_DIR}/models/cogvlm.cpp"
    "${VEYRA_MTMD_DIR}/models/conformer.cpp"
    "${VEYRA_MTMD_DIR}/models/dotsocr.cpp"
    "${VEYRA_MTMD_DIR}/models/exaone4_5.cpp"
    "${VEYRA_MTMD_DIR}/models/gemma4a.cpp"
    "${VEYRA_MTMD_DIR}/models/gemma4v.cpp"
    "${VEYRA_MTMD_DIR}/models/gemma4ua.cpp"
    "${VEYRA_MTMD_DIR}/models/gemma4uv.cpp"
    "${VEYRA_MTMD_DIR}/models/glm4v.cpp"
    "${VEYRA_MTMD_DIR}/models/granite-speech.cpp"
    "${VEYRA_MTMD_DIR}/models/granite4-vision.cpp"
    "${VEYRA_MTMD_DIR}/models/hunyuanvl.cpp"
    "${VEYRA_MTMD_DIR}/models/internvl.cpp"
    "${VEYRA_MTMD_DIR}/models/kimivl.cpp"
    "${VEYRA_MTMD_DIR}/models/kimik25.cpp"
    "${VEYRA_MTMD_DIR}/models/nemotron-v2-vl.cpp"
    "${VEYRA_MTMD_DIR}/models/llama4.cpp"
    "${VEYRA_MTMD_DIR}/models/llava.cpp"
    "${VEYRA_MTMD_DIR}/models/minicpmv.cpp"
    "${VEYRA_MTMD_DIR}/models/paddleocr.cpp"
    "${VEYRA_MTMD_DIR}/models/pixtral.cpp"
    "${VEYRA_MTMD_DIR}/models/qwen2vl.cpp"
    "${VEYRA_MTMD_DIR}/models/qwen3vl.cpp"
    "${VEYRA_MTMD_DIR}/models/mimovl.cpp"
    "${VEYRA_MTMD_DIR}/models/qwen3a.cpp"
    "${VEYRA_MTMD_DIR}/models/step3vl.cpp"
    "${VEYRA_MTMD_DIR}/models/siglip.cpp"
    "${VEYRA_MTMD_DIR}/models/whisper-enc.cpp"
    "${VEYRA_MTMD_DIR}/models/deepseekocr.cpp"
    "${VEYRA_MTMD_DIR}/models/deepseekocr2.cpp"
    "${VEYRA_MTMD_DIR}/models/mobilenetv5.cpp"
    "${VEYRA_MTMD_DIR}/models/youtuvl.cpp"
    "${VEYRA_MTMD_DIR}/models/yasa2.cpp"
)

target_compile_features(veyra_mtmd PRIVATE cxx_std_17)
target_include_directories(veyra_mtmd
    PUBLIC
        "${VEYRA_MTMD_DIR}"
    PRIVATE
        "${llama_cpp_SOURCE_DIR}"
        "${llama_cpp_SOURCE_DIR}/vendor"
)
target_link_libraries(veyra_mtmd
    PUBLIC
        llama
        ggml
    PRIVATE
        Threads::Threads
)
target_compile_options(veyra_mtmd PRIVATE -Wno-cast-qual -Wno-missing-prototypes)

add_library(veyra_llama_jni SHARED
    veyra_llama_jni.cpp
)

target_compile_features(veyra_llama_jni PRIVATE cxx_std_17)

target_compile_definitions(veyra_llama_jni PRIVATE
    VEYRA_LLAMA_CPP_COMMIT="${VEYRA_LLAMA_CPP_COMMIT}"
)

target_include_directories(veyra_llama_jni PRIVATE
    "${llama_cpp_SOURCE_DIR}/include"
    "${llama_cpp_SOURCE_DIR}/ggml/include"
    "${VEYRA_MTMD_DIR}"
)

target_link_libraries(veyra_llama_jni PRIVATE
    veyra_mtmd
    llama
    ggml
    android
    log
)

# Guarantee Android 15/16 16 KB ELF LOAD segment alignment (0x4000)
target_link_options(veyra_llama_jni PRIVATE
    "-Wl,-z,max-page-size=16384"
)
