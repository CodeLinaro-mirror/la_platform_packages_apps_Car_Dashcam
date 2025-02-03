# Minimum CMake version required
cmake_minimum_required(VERSION 3.4.1)

# Project name
project("libdashcam")

# Add all .cpp files in the current directory
file(GLOB_RECURSE SOURCE_FILES "*.cpp")

# Create the shared library
add_library(libdashcam SHARED ${SOURCE_FILES})

# Include directories
include_directories("include")

# Find and link required libraries
find_library(log-lib log)            # Logging
find_library(android-lib android)    # Android framework
find_library(mediandk-lib mediandk)  # Media framework
find_library(nativewindow-lib nativewindow)  # Native window handling
find_library(nativehelper-lib nativehelper) # Native helper utilities

# Find libyuv (using FetchContent if not found)
find_package(libyuv QUIET)

if(NOT libyuv_FOUND)
    include(FetchContent)
    FetchContent_Declare(
            libyuv
            GIT_REPOSITORY https://chromium.googlesource.com/libyuv/libyuv
            GIT_TAG        stable
    )
    FetchContent_MakeAvailable(libyuv)
endif()

# Include libyuv's include directory (adjust path if necessary)
include_directories(${libyuv_SOURCE_DIR}/include)

# Link the libraries to the target
target_link_libraries(
        libdashcam
        ${log-lib}
        ${android-lib}
        ${mediandk-lib}
        ${nativewindow-lib}
        ${nativehelper-lib}
        ${libyuv_LIBRARIES}
        yuv
)

# Set architecture-specific compiler flags (optional)
if (ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(libdashcam PRIVATE -march=armv7-a)
elseif (ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(libdashcam PRIVATE -march=armv8-a)
elseif (ANDROID_ABI STREQUAL "x86")
    target_compile_options(libdashcam PRIVATE -march=i686)
elseif (ANDROID_ABI STREQUAL "x86_64")
    target_compile_options(libdashcam PRIVATE -march=x86-64)
endif ()
