cmake_minimum_required(VERSION 3.22.1)
project("mmtube_native" LANGUAGES CXX)

add_library(mmtube_native SHARED
    mmtube_native.cpp
)

target_compile_features(mmtube_native PRIVATE cxx_std_20)

# Optimization #3 & #27: 16 KB Memory Page Size Alignment for Android 15-17+
target_link_options(mmtube_native PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(mmtube_native
    ${log-lib}
    ${android-lib}
)
