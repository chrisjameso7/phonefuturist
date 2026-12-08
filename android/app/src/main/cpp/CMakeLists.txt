cmake_minimum_required(VERSION 3.22.1)
project(pfbench CXX)

set(ENGINE ${CMAKE_CURRENT_SOURCE_DIR}/../../../../engine)

add_library(pfbench SHARED pf_bench_jni.cpp pf_full_jni.cpp ${ENGINE}/pf_bench.cpp ${ENGINE}/pf_full.cpp ${ENGINE}/pf_wiki.cpp ${ENGINE}/pf_map.cpp)
target_include_directories(pfbench PRIVATE ${ENGINE})
target_compile_features(pfbench PRIVATE cxx_std_17)
# -ffp-contract=off keeps floating point identical to the web edition, so checksums match on every chip.
target_compile_options(pfbench PRIVATE -O2 -ffp-contract=off -Wall)
target_link_libraries(pfbench log jnigraphics)
# 16 KB page-size devices (Android 15+): align the library's segments to 16 KB.
target_link_options(pfbench PRIVATE "-Wl,-z,max-page-size=16384")
