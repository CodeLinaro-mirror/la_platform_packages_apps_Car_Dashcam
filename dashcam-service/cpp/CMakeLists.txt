# Minimum CMake version required
cmake_minimum_required(VERSION 4.1.2)
set(CMAKE_POLICY_VERSION_MINIMUM "3.5")

# Project name
project("dashcam-lib")

# Add all .cpp files in the current directory
file(GLOB_RECURSE SOURCE_FILES "*.cpp")

# Create the shared library
add_library(dashcam SHARED ${SOURCE_FILES})

# Include directories
include_directories("include")

# Find and link required libraries
find_library(log-lib log)            # Logging
find_library(android-lib android)    # Android framework
find_library(mediandk-lib mediandk)  # Media framework
find_library(nativewindow-lib nativewindow)  # Native window handling
find_library(nativehelper-lib nativehelper) # Native helper utilities

# --- libyuv Handling (Local or FetchContent) ---
# Try to find libyuv locally and fetch it if not found.
set(LIBYUV_SRC_DIR ${CMAKE_SOURCE_DIR}/../../../../../../external/libyuv/)

if(NOT EXISTS ${LIBYUV_SRC_DIR}/CMakeLists.txt)
    # Previous revisions kept the source files in a files subdirectory.
    set(LIBYUV_SRC_DIR ${LIBYUV_SRC_DIR}/files)
endif()

if(EXISTS ${LIBYUV_SRC_DIR})
    # Use the local libyuv.
    message(STATUS "Found local libyuv at: ${LIBYUV_SRC_DIR}")
    add_subdirectory(${LIBYUV_SRC_DIR} libyuv_build)
    include_directories(${LIBYUV_SRC_DIR}/include)
    set(LIBYUV_FOUND TRUE)
else()
    # Use FetchContent as a fallback.
    message(WARNING "Local libyuv not found at ${LIBYUV_SRC_DIR}, fetching with FetchContent...")
    include(FetchContent)
    FetchContent_Declare(
            libyuv
            GIT_REPOSITORY https://chromium.googlesource.com/libyuv/libyuv
            GIT_TAG        stable
    )
    FetchContent_MakeAvailable(libyuv)
    include_directories(${libyuv_SOURCE_DIR}/include)
    set(LIBYUV_FOUND TRUE)
endif()
# --- End libyuv Handling ---

# Link the libraries to the target
target_link_libraries(
        dashcam
        ${log-lib}
        ${android-lib}
        ${mediandk-lib}
        ${nativewindow-lib}
        ${nativehelper-lib}
        yuv
)

# Set architecture-specific compiler flags (optional)
if (ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(dashcam PRIVATE -march=armv7-a)
elseif (ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(dashcam PRIVATE -march=armv8-a)
elseif (ANDROID_ABI STREQUAL "x86")
    target_compile_options(dashcam PRIVATE -march=i686)
elseif (ANDROID_ABI STREQUAL "x86_64")
    target_compile_options(dashcam PRIVATE -march=x86-64)
endif ()
