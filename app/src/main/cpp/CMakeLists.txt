# Narrow JNI bridge over rust-rcs-client (lifecycle + text send/receive only).
# Headers and .so come from the sibling rust-rcs-client checkout (Apache-2.0);
# nothing is vendored. Build the .so first: sh tools-build-native-so.sh
cmake_minimum_required(VERSION 3.18.1)
project("openrcs_rcs_jni")

add_library(openrcs_rcs_jni SHARED rcs_jni.cpp)

# Sibling checkout layout; override with -DRUST_RCS_CLIENT_DIR=... if moved.
if(NOT DEFINED RUST_RCS_CLIENT_DIR)
    get_filename_component(WORKSPACE "${PROJECT_SOURCE_DIR}/../../../../.." ABSOLUTE)
    set(RUST_RCS_CLIENT_DIR "${WORKSPACE}/rust-rcs-client")
endif()
set(RUST_RCS_CORE_DIR "${WORKSPACE}/rust-rcs-core")

add_library(rcs-rust SHARED IMPORTED)
set_target_properties(rcs-rust PROPERTIES
    IMPORTED_LOCATION "${PROJECT_SOURCE_DIR}/libs/${CMAKE_ANDROID_ARCH_ABI}/librust_rcs_client.so")

target_include_directories(openrcs_rcs_jni PRIVATE
    "${RUST_RCS_CLIENT_DIR}/src"
    "${RUST_RCS_CORE_DIR}/src")

find_library(log-lib log)
target_link_libraries(openrcs_rcs_jni ${log-lib} rcs-rust)
