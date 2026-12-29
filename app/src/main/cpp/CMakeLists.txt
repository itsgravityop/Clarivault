cmake_minimum_required(VERSION 3.22.1)
project(clarivault_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Expects a recent llama.cpp checkout (required for Qwen 3.5 Gated DeltaNet GGUF models)
# placed at: app/src/main/cpp/llama.cpp
set(LLAMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp")
if(NOT EXISTS "${LLAMA_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "llama.cpp not found at ${LLAMA_DIR}. Clone ggml-org/llama.cpp there or set enableLlamaNative=false in gradle.properties.")
endif()

add_subdirectory("${LLAMA_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/llama_build" EXCLUDE_FROM_ALL)

add_library(clarivault_llama SHARED
    llama_jni.cpp
)

target_include_directories(clarivault_llama PRIVATE
    "${LLAMA_DIR}/include"
    "${LLAMA_DIR}/ggml/include"
)

target_link_libraries(clarivault_llama
    llama
    android
    log
)
