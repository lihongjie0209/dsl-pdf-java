cmake_minimum_required(VERSION 3.20)
project(reactpdf_yoga_native VERSION 3.2.1 LANGUAGES CXX)

# Yoga's upstream target is STATIC. Compile the exact same upstream source set
# as SHARED so Java FFM can resolve the existing, unmodified public C ABI.
# scripts/build-native.sh fetches and verifies the immutable upstream archive.
if(NOT DEFINED YOGA_SOURCE_DIR OR NOT EXISTS "${YOGA_SOURCE_DIR}/yoga/Yoga.h")
    message(FATAL_ERROR "Use scripts/build-native.sh, or provide verified YOGA_SOURCE_DIR")
endif()
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
file(GLOB YOGA_SOURCES CONFIGURE_DEPENDS
    "${YOGA_SOURCE_DIR}/yoga/*.cpp"
    "${YOGA_SOURCE_DIR}/yoga/**/*.cpp")
add_library(yoga SHARED ${YOGA_SOURCES})
target_include_directories(yoga PUBLIC "${YOGA_SOURCE_DIR}")
# YG_EXPORT already marks public ABI symbols with default visibility on Unix.
# The upstream header uses _WINDLL to select dllexport on Windows.
if(WIN32)
    target_compile_definitions(yoga PRIVATE _WINDLL)
endif()
set_target_properties(yoga PROPERTIES OUTPUT_NAME yoga)

include(CTest)
if(BUILD_TESTING)
    add_executable(yoga_native_smoke smoke.cpp)
    target_link_libraries(yoga_native_smoke PRIVATE yoga)
    add_test(NAME yoga_native_smoke COMMAND yoga_native_smoke)
endif()
