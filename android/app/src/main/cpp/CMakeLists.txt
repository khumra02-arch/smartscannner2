cmake_minimum_required(VERSION 3.22.1)
project(smartscan_jni CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# OPENCV_ANDROID_SDK is passed in from app/build.gradle.kts
set(OpenCV_DIR "${OPENCV_ANDROID_SDK}/sdk/native/jni")
find_package(OpenCV REQUIRED)
include_directories(${OpenCV_INCLUDE_DIRS})

# Shared engine sources live in <repo>/engine/src
get_filename_component(ENGINE_SRC "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../engine/src" ABSOLUTE)

add_library(smartscan_jni SHARED
    jni.cpp
    ${ENGINE_SRC}/smartscan.cpp
    ${ENGINE_SRC}/pdf_writer.cpp)
target_include_directories(smartscan_jni PRIVATE ${ENGINE_SRC})
target_link_libraries(smartscan_jni ${OpenCV_LIBS} z log)
