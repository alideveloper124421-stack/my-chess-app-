cmake_minimum_required(VERSION 3.22.1)
project(stockfish_jni LANGUAGES CXX)

add_library(stockfish_jni SHARED
    stockfish_jni.cpp
)

target_compile_options(stockfish_jni PRIVATE
    -std=c++17
    -O3
    -Wall
    -Wextra
)

# Android 15, 16 & 17 (API 35-37) mandatory 16 KB ELF page-size alignment
target_link_options(stockfish_jni PRIVATE
    -Wl,-z,max-page-size=16384
    -Wl,-z,common-page-size=16384
)

find_library(log-lib log)
target_link_libraries(stockfish_jni
    ${log-lib}
    dl
)
