cmake_minimum_required(VERSION 3.22.1)
project(stockfish_bridge CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

file(GLOB SF_SOURCES
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/*.cpp
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/nnue/*.cpp
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/nnue/features/*.cpp
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/syzygy/*.cpp)

add_library(stockfish SHARED uci_bridge.cpp ${SF_SOURCES})

target_include_directories(stockfish PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/stockfish)

# Networks are shipped as APK assets and loaded from the app's files dir.
target_compile_definitions(stockfish PRIVATE NNUE_EMBEDDING_OFF USE_PTHREADS IS_64BIT NDEBUG)
target_compile_options(stockfish PRIVATE -O3 -Wno-deprecated-declarations)

if (ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_definitions(stockfish PRIVATE USE_NEON=8 USE_POPCNT)
elseif (ANDROID_ABI STREQUAL "x86_64")
    target_compile_definitions(stockfish PRIVATE USE_SSE41 USE_SSSE3 USE_SSE2 USE_POPCNT)
    target_compile_options(stockfish PRIVATE -msse4.1 -mssse3 -msse2 -mpopcnt)
endif ()

find_library(log-lib log)
target_link_libraries(stockfish ${log-lib})
