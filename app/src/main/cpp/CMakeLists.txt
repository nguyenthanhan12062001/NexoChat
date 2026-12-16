cmake_minimum_required(VERSION 3.22.1)
project(harness_local LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(ANDROID)
    add_library(harness_device SHARED device_info.cpp)
    target_link_libraries(harness_device PRIVATE dl)
    target_link_options(harness_device PRIVATE "-Wl,-z,max-page-size=16384")

    # Pseudo-terminal for the interactive Terminal.
    add_library(harness_pty SHARED pty.cpp)
    target_link_options(harness_pty PRIVATE "-Wl,-z,max-page-size=16384")

    # Wireless debugging pairing.
    find_package(boringssl REQUIRED CONFIG)
    add_library(harness_adb SHARED adb_pairing.cpp)
    target_link_libraries(harness_adb PRIVATE log boringssl::crypto_static)
    target_link_options(harness_adb PRIVATE "-Wl,-z,max-page-size=16384")
endif()
