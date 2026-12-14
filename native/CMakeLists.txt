cmake_minimum_required(VERSION 3.20)
project(dsl_pdf_native VERSION 0.1.0 LANGUAGES C CXX)

if(NOT EXISTS "${YOGA_SOURCE_DIR}/yoga/Yoga.h" OR NOT EXISTS "${HARFBUZZ_SOURCE_DIR}/src/hb.h")
  message(FATAL_ERROR "Invoke native/build_native.py with its verified source archives")
endif()
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")

# Compile Yoga's unchanged upstream source set as a shared C ABI target.
file(GLOB YOGA_SOURCES CONFIGURE_DEPENDS "${YOGA_SOURCE_DIR}/yoga/*.cpp" "${YOGA_SOURCE_DIR}/yoga/**/*.cpp")
add_library(yoga SHARED ${YOGA_SOURCES})
target_include_directories(yoga PUBLIC "${YOGA_SOURCE_DIR}")
target_compile_features(yoga PRIVATE cxx_std_20)
set_target_properties(yoga PROPERTIES OUTPUT_NAME yoga CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN ON)
if(WIN32)
  target_compile_definitions(yoga PRIVATE _WINDLL)
endif()
if(CMAKE_CXX_COMPILER_ID STREQUAL "GNU" AND UNIX AND NOT APPLE)
  target_link_options(yoga PRIVATE -static-libstdc++ -static-libgcc "-Wl,--exclude-libs,ALL")
endif()

# Use upstream HarfBuzz CMake, keeping OpenType/built-in Unicode shaping while
# excluding optional platform libraries so no system FreeType/ICU/GLib is needed.
set(BUILD_SHARED_LIBS ON CACHE BOOL "Shared native engines" FORCE)
foreach(feature FREETYPE GRAPHITE2 GLIB ICU CORETEXT UNISCRIBE GDI DIRECTWRITE GOBJECT INTROSPECTION)
  set(HB_HAVE_${feature} OFF CACHE BOOL "No optional native dependency" FORCE)
endforeach()
set(HB_BUILD_UTILS OFF CACHE BOOL "No CLI utilities" FORCE)
set(HB_BUILD_SUBSET OFF CACHE BOOL "Java FontBox supplies font subsetting" FORCE)
add_subdirectory("${HARFBUZZ_SOURCE_DIR}" "${CMAKE_BINARY_DIR}/harfbuzz-upstream" EXCLUDE_FROM_ALL)
set_target_properties(harfbuzz PROPERTIES OUTPUT_NAME harfbuzz CXX_VISIBILITY_PRESET default)

foreach(engine yoga harfbuzz)
  set_target_properties(${engine} PROPERTIES
    LIBRARY_OUTPUT_DIRECTORY "${NATIVE_OUTPUT_DIR}"
    RUNTIME_OUTPUT_DIRECTORY "${NATIVE_OUTPUT_DIR}"
    ARCHIVE_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/import-libraries"
    MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")
  foreach(configuration DEBUG RELEASE RELWITHDEBINFO MINSIZEREL)
    set_target_properties(${engine} PROPERTIES
      LIBRARY_OUTPUT_DIRECTORY_${configuration} "${NATIVE_OUTPUT_DIR}"
      RUNTIME_OUTPUT_DIRECTORY_${configuration} "${NATIVE_OUTPUT_DIR}")
  endforeach()
  if(APPLE)
    set_target_properties(${engine} PROPERTIES MACOSX_RPATH ON INSTALL_NAME_DIR "@rpath")
  endif()
endforeach()

include(CTest)
if(BUILD_TESTING)
  add_executable(native_smoke smoke.cpp)
  target_include_directories(native_smoke PRIVATE "${YOGA_SOURCE_DIR}" "${HARFBUZZ_SOURCE_DIR}/src")
  target_link_libraries(native_smoke PRIVATE yoga harfbuzz)
  set_target_properties(native_smoke PROPERTIES RUNTIME_OUTPUT_DIRECTORY "${NATIVE_OUTPUT_DIR}")
  foreach(configuration DEBUG RELEASE RELWITHDEBINFO MINSIZEREL)
    set_target_properties(native_smoke PROPERTIES RUNTIME_OUTPUT_DIRECTORY_${configuration} "${NATIVE_OUTPUT_DIR}")
  endforeach()
  add_test(NAME official_native_engines COMMAND native_smoke)
endif()
