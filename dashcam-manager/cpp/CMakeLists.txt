# Minimum CMake version required
cmake_minimum_required(VERSION 3.4.1)

# Project name
project("libdashcammanager")

# Add all .cpp files in the current directory
file(GLOB_RECURSE SOURCE_FILES "*.cpp")

# Create the shared library
add_library(libdashcammanager SHARED ${SOURCE_FILES})

# Include directories
include_directories("include")

include_directories(${ANDROID_STL_INCLUDE_DIRS})

# Find and link required libraries
find_library(log-lib log)            # Logging
find_library(android-lib android)    # Android framework
find_library(mediandk-lib mediandk)  # Media framework
find_library(jnigraphics-lib jnigraphics)  # For Android Bitmap operations

# Link the libraries to the target
target_link_libraries(
        libdashcammanager
        ${log-lib}
        ${android-lib}
        ${mediandk-lib}
        ${jnigraphics-lib}
)

target_compile_options(libdashcammanager PRIVATE -fexceptions -frtti)

# Set architecture-specific compiler flags (optional)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(libdashcammanager PRIVATE -march=armv7-a)
elseif(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(libdashcammanager PRIVATE -march=armv8-a)
elseif(ANDROID_ABI STREQUAL "x86")
    target_compile_options(libdashcammanager PRIVATE -march=i686)
elseif(ANDROID_ABI STREQUAL "x86_64")
    target_compile_options(libdashcammanager PRIVATE -march=x86-64)
endif()