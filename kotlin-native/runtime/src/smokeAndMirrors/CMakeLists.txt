# The C and C++ libraries of this package, for a build without SwiftPM: RDSMCore and what it links, plus the
# standalone @encode engine. The Swift modules stay with SwiftPM.
#
#   cmake -S . -B .build-cmake && cmake --build .build-cmake
#
# Each library is static and mirrors the SwiftPM target of the same name. A consumer of RDSMCore links the Objective-C
# runtime and the Swift runtime through it, and links as C++.

cmake_minimum_required(VERSION 3.24)
project(SmokeAndMirrors LANGUAGES C CXX)

if(NOT APPLE)
    message(FATAL_ERROR "SmokeAndMirrors builds only for Apple platforms")
endif()

option(RDSM_SMALL_DEFAULT_ALLOCATOR_ARENA
    "Make the default allocator's region 64 MB on macOS and Mac Catalyst, as it is elsewhere" OFF)
option(RDSM_BUILD_SMOKE "Build and register the C smoke test" ${PROJECT_IS_TOP_LEVEL})

set(RDSM_SOURCES "${CMAKE_CURRENT_SOURCE_DIR}/Sources")

function(rdsm_cxx17 target)
    set_target_properties(${target} PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON CXX_EXTENSIONS ON)
endfunction()

# The shared C prelude: ABI macros, the error type and the reference-counted object.
add_library(RDSMCommon STATIC "${RDSM_SOURCES}/RDSMCommon/object.c")
target_include_directories(RDSMCommon PUBLIC "${RDSM_SOURCES}/RDSMCommon/include")
target_link_libraries(RDSMCommon PUBLIC objc)

# The vendored Swift demangler behind a C shim. Each file in compile/ includes one vendored source.
file(GLOB RDSM_MANGLING_SOURCES CONFIGURE_DEPENDS
    "${RDSM_SOURCES}/RDSMManglingCore/*.cpp"
    "${RDSM_SOURCES}/RDSMManglingCore/compile/*.cpp")
add_library(RDSMManglingCore STATIC ${RDSM_MANGLING_SOURCES})
rdsm_cxx17(RDSMManglingCore)
target_include_directories(RDSMManglingCore
    PUBLIC "${RDSM_SOURCES}/RDSMManglingCore/include"
    PRIVATE
        "${RDSM_SOURCES}/RDSMManglingCore/vendored/include"
        "${RDSM_SOURCES}/RDSMManglingCore/vendored/stdlib/include"
        "${RDSM_SOURCES}/RDSMManglingCore/vendored/stdlib/public/SwiftShims")
target_compile_definitions(RDSMManglingCore PRIVATE
    SWIFT_INLINE_NAMESPACE=__rdsm_demangling
    SWIFT_SUPPORT_OLD_MANGLING=1
    SWIFT_STDLIB_HAS_TYPE_PRINTING=1)
target_link_libraries(RDSMManglingCore PUBLIC RDSMCommon)

# The core. The vendored ABI headers are private to it; its public headers are pure C.
file(GLOB_RECURSE RDSM_CORE_SOURCES CONFIGURE_DEPENDS "${RDSM_SOURCES}/RDSMCore/*.cpp")
add_library(RDSMCore STATIC ${RDSM_CORE_SOURCES})
rdsm_cxx17(RDSMCore)
target_include_directories(RDSMCore
    PUBLIC "${RDSM_SOURCES}/RDSMCore/include"
    PRIVATE "${RDSM_SOURCES}/RDSMCore" "${RDSM_SOURCES}/ABI/include")
target_compile_definitions(RDSMCore PRIVATE
    $<$<CONFIG:Debug>:RDSM_DEBUG_CHECKS>
    $<$<BOOL:${RDSM_SMALL_DEFAULT_ALLOCATOR_ARENA}>:RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE=67108864>)
# The Swift runtime's stub library is in the SDK; the linker resolves this path against it.
target_link_directories(RDSMCore INTERFACE /usr/lib/swift)
target_link_libraries(RDSMCore
    PUBLIC RDSMCommon swiftCore
    PRIVATE RDSMManglingCore)

# The @encode engine, which nothing above needs.
file(GLOB RDSM_TYPE_ENCODING_SOURCES CONFIGURE_DEPENDS "${RDSM_SOURCES}/RDSMTypeEncodingCore/src/*.c")
add_library(RDSMTypeEncodingCore STATIC ${RDSM_TYPE_ENCODING_SOURCES})
target_include_directories(RDSMTypeEncodingCore PUBLIC "${RDSM_SOURCES}/RDSMTypeEncodingCore/include")
target_link_libraries(RDSMTypeEncodingCore PUBLIC RDSMCommon)

if(RDSM_BUILD_SMOKE)
    enable_testing()
    add_executable(RDSMCMakeSmoke "${CMAKE_CURRENT_SOURCE_DIR}/Tests/CMakeSmoke/CMakeSmoke.c")
    # Whole archives, so every object's references must resolve, not just the ones the smoke reaches.
    target_link_libraries(RDSMCMakeSmoke PRIVATE
        "$<LINK_LIBRARY:WHOLE_ARCHIVE,RDSMCore,RDSMManglingCore,RDSMCommon,RDSMTypeEncodingCore>")
    add_test(NAME RDSMCMakeSmoke COMMAND RDSMCMakeSmoke)
endif()
