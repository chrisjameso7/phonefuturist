cmake_minimum_required(VERSION 3.24)
project(pfbench CXX)

# The phone app's own engine, so a PC and a phone run the same code and check the same checksums.
set(ENGINE ${CMAKE_CURRENT_SOURCE_DIR}/../../android/engine)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded")

if(NOT CMAKE_CXX_COMPILER_ID MATCHES "Clang")
  message(FATAL_ERROR "Build PF Bench with Clang (-T ClangCL). The phone app uses Clang, and another compiler would change the scores.")
endif()

# Match the phone build: -O2 and no fused multiply-adds. CMake's Release default is already /O2.
add_compile_options(/clang:-O2 /clang:-ffp-contract=off /W3 /DNOMINMAX /DUNICODE /D_UNICODE)

# PF Volume's shaders are compiled here, once, so the app never waits for them.
find_program(FXC fxc HINTS "$ENV{WindowsSdkVerBinPath}/x64" "C:/Program Files (x86)/Windows Kits/10/bin/${CMAKE_VS_WINDOWS_TARGET_PLATFORM_VERSION}/x64" REQUIRED)
foreach(stage "vs_5_0;cover" "ps_5_0;scene")
  list(GET stage 0 profile)
  list(GET stage 1 entry)
  add_custom_command(OUTPUT ${CMAKE_BINARY_DIR}/volume_${entry}.h
    COMMAND ${FXC} /nologo /O3 /T ${profile} /E ${entry} /Vn volume_${entry} /Fh ${CMAKE_BINARY_DIR}/volume_${entry}.h ${CMAKE_CURRENT_SOURCE_DIR}/volume.hlsl
    DEPENDS volume.hlsl VERBATIM)
endforeach()

add_library(pfbench SHARED ${CMAKE_BINARY_DIR}/volume_cover.h ${CMAKE_BINARY_DIR}/volume_scene.h pf_volume.cpp pf_device.cpp pf_windows.cpp pf_gpu.cpp pf_monitor.cpp ${ENGINE}/pf_bench.cpp ${ENGINE}/pf_full.cpp ${ENGINE}/pf_wiki.cpp ${ENGINE}/pf_map.cpp)
target_include_directories(pfbench PRIVATE ${ENGINE} ${CMAKE_BINARY_DIR})
target_link_libraries(pfbench PRIVATE d3d11 dxgi d3dcompiler dxguid pdh)

add_executable(pf_selftest ${ENGINE}/selftest.cpp ${ENGINE}/pf_bench.cpp)
target_include_directories(pf_selftest PRIVATE ${ENGINE})

add_executable(pf_full_selftest ${ENGINE}/full_selftest.cpp ${ENGINE}/pf_full.cpp ${ENGINE}/pf_bench.cpp)
target_include_directories(pf_full_selftest PRIVATE ${ENGINE})

add_executable(pf_check pf_check.cpp)
target_link_libraries(pf_check PRIVATE pfbench)
