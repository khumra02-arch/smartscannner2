cmake_minimum_required(VERSION 3.18)
project(smartscan_engine CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
if(MSVC)
  # Static CRT so the DLL has no Visual C++ redistributable dependency (matches vcpkg x64-windows-static).
  set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")
  add_compile_options(/utf-8 /W3)
endif()

find_package(OpenCV REQUIRED COMPONENTS core imgproc imgcodecs photo)
find_package(ZLIB REQUIRED)

add_library(smartscan_engine SHARED src/smartscan.cpp src/pdf_writer.cpp)
target_include_directories(smartscan_engine PUBLIC src)
target_link_libraries(smartscan_engine PRIVATE ${OpenCV_LIBS} ZLIB::ZLIB)
set_target_properties(smartscan_engine PROPERTIES PREFIX "")

option(SS_BUILD_TESTS "Build CLI and engine tests" OFF)
if(SS_BUILD_TESTS)
  enable_testing()
  add_executable(ss_cli tests/ss_cli.cpp)
  target_link_libraries(ss_cli PRIVATE smartscan_engine)

  add_executable(engine_test tests/engine_test.cpp)
  target_link_libraries(engine_test PRIVATE smartscan_engine ${OpenCV_LIBS})
  add_test(NAME engine_test COMMAND engine_test ${CMAKE_CURRENT_SOURCE_DIR}/tests/data)
endif()
