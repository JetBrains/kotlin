/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */
import org.jetbrains.kotlin.PlatformInfo
import org.jetbrains.kotlin.bitcode.CompileToBitcodeExtension
import org.jetbrains.kotlin.cacheFlavor
import org.jetbrains.kotlin.cpp.CppUsage
import org.jetbrains.kotlin.dependencies.NativeDependenciesExtension
import org.jetbrains.kotlin.gradle.plugin.konan.tasks.KonanCacheTask
import org.jetbrains.kotlin.gradle.plugin.konan.tasks.KonanCompileTask
import org.jetbrains.kotlin.konan.target.*
import org.jetbrains.kotlin.library.KOTLIN_NATIVE_STDLIB_NAME
import org.jetbrains.kotlin.nativeDistribution.nativeDistribution
import org.jetbrains.kotlin.nativeDistribution.registerNativeBootstrapDistribution
import org.jetbrains.kotlin.platformManager
import org.jetbrains.kotlin.konan.target.Architecture as TargetArchitecture

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    id("base")
    id("compile-to-bitcode")
}

val breakpad = configurations.dependencyScope("breakpad")
val breakpadClasspath = configurations.resolvable("breakpadClasspath") {
    extendsFrom(breakpad.get())
}
val googletest = configurations.dependencyScope("googletest")
val googletestClasspath = configurations.resolvable("googletestClasspath") {
    extendsFrom(googletest.get())
}
dependencies {
    breakpad("google:breakpad:2024.02.16@zip")
    // GTest 1.10.0 doesn't properly register skipped tests in an XML-report.
    // Therefore we use a fixed commit form the master branch where this problem is already fixed.
    // https://github.com/google/googletest/commit/07f4869221012b16b7f9ee685d94856e1fc9f361
    googletest("google:googletest:07f4869221012b16b7f9ee685d94856e1fc9f361@zip")
}

if (HostManager.host == KonanTarget.MACOS_ARM64) {
    project.jvmToolchains {
        jdkVersion = JdkMajorVersion.JDK_17_0
    }
}

val breakpadLocationNoDependency = layout.buildDirectory.dir("breakpad")

val unpackBreakpad = tasks.register<Sync>("unpackBreakpad") {
    from(breakpadClasspath.map { zipTree(it.singleFile) })
    eachFile {
        relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray())
    }
    includeEmptyDirs = false
    into(breakpadLocationNoDependency)
}

val breakpadSources = configurations.create("breakpadSources") {
    isCanBeConsumed = true
    isCanBeResolved = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named("sources-directory"))
        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
    }
}

artifacts {
    add(breakpadSources.name, unpackBreakpad)
}

val googletestLocationNoDependency = layout.buildDirectory.dir("googletest")

val unpackGoogletest = tasks.register<Sync>("unpackGoogletest") {
    from(googletestClasspath.map { zipTree(it.singleFile) })
    eachFile {
        relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray())
    }
    includeEmptyDirs = false
    into(googletestLocationNoDependency)
}

val targetList = enabledTargets(extensions.getByType<PlatformManager>())

// Only distributions that request Rust modules need a matching rustc and target libraries.
val rustTriples = mapOf(
        KonanTarget.MACOS_ARM64 to "aarch64-apple-darwin",
        KonanTarget.MACOS_X64 to "x86_64-apple-darwin",
        KonanTarget.IOS_ARM64 to "aarch64-apple-ios",
        KonanTarget.IOS_SIMULATOR_ARM64 to "aarch64-apple-ios-sim",
        KonanTarget.LINUX_X64 to "x86_64-unknown-linux-gnu",
        KonanTarget.LINUX_ARM64 to "aarch64-unknown-linux-gnu",
        KonanTarget.ANDROID_ARM64 to "aarch64-linux-android",
        KonanTarget.ANDROID_X64 to "x86_64-linux-android",
)
val rustTargets = providers.gradleProperty("kotlin.native.rustRuntimeTargets").orNull?.split(',').orEmpty().map { name ->
    val target = if (name == "host") HostManager.host else platformManager.targetByName(name)
    require(target in rustTriples && target in targetList) { "Unsupported Rust runtime target '$name'." }
    target
}
val rustc = providers.gradleProperty("kotlin.native.rustc").getOrElse("rustc")
val rustcVersion = providers.exec { commandLine(rustc, "-Vv") }.standardOutput.asText
val rustSources = fileTree("src/rust") { include("**/*.rs") }

// NOTE: the list of modules is duplicated in `RuntimeModule.kt`
bitcode {
    // Cannot use output of `unpackGoogletest` to support Gradle Configuration Cache working before `unpackGoogletest`
    // actually had a chance to run.
    googleTestHeadersNoDependency.from(
            googletestLocationNoDependency.map { it.dir("googletest/include") },
            googletestLocationNoDependency.map { it.dir("googlemock/include") }
    )
    googleTestHeadersDependency.set(unpackGoogletest.name)

    allTargets {
        val fixBrokenMacroExpansionInXcode15_3: List<String> = when (target) {
            KonanTarget.MACOS_ARM64, KonanTarget.MACOS_X64 -> hashMapOf(
                "TARGET_OS_OSX" to "1",
            )
            KonanTarget.IOS_ARM64 -> hashMapOf(
                "TARGET_OS_EMBEDDED" to "1",
                "TARGET_OS_IPHONE" to "1",
                "TARGET_OS_IOS" to "1",
            )
            KonanTarget.TVOS_ARM64 -> hashMapOf(
                "TARGET_OS_EMBEDDED" to "1",
                "TARGET_OS_IPHONE" to "1",
                "TARGET_OS_TV" to "1",
            )
            KonanTarget.WATCHOS_ARM64, KonanTarget.WATCHOS_DEVICE_ARM64 -> hashMapOf(
                "TARGET_OS_EMBEDDED" to "1",
                "TARGET_OS_IPHONE" to "1",
                "TARGET_OS_WATCH" to "1",
            )
            else -> emptyMap()
            }.map { "-D${it.key}=${it.value}" }

        // todo: remove me when KT-87902 is done
        val ignoreUnknownSdkAttributesInXcode27: List<String> =
                if (target.family.isAppleFamily) listOf("-Wno-unknown-attributes") else emptyList()

        val clangArgsSpecificForKonanSources: List<String> = run {
            val konanOptions = listOfNotNull(
                    target.architecture.name.takeIf { target != KonanTarget.WATCHOS_ARM64 },
                    "ARM32".takeIf { target == KonanTarget.WATCHOS_ARM64 },
                    target.family.name.takeIf { target.family != Family.MINGW },
                    "WINDOWS".takeIf { target.family == Family.MINGW },
                    "MACOSX".takeIf { target.family == Family.OSX },
                    "APPLE".takeIf { target.family.isAppleFamily },

                    "NO_64BIT_ATOMIC".takeUnless { target.supports64BitAtomics() },
                    "NO_UNALIGNED_ACCESS".takeUnless { target.supportsUnalignedAccess() },
                    "FORBID_BUILTIN_MUL_OVERFLOW".takeUnless { target.supports64BitMulOverflow() },

                    "OBJC_INTEROP".takeIf { target.supportsObjcInterop() },
                    "HAS_FOUNDATION_FRAMEWORK".takeIf { target.hasFoundationFramework() },
                    "HAS_UIKIT_FRAMEWORK".takeIf { target.hasUIKitFramework() },
                    "REPORT_BACKTRACE_TO_IOS_CRASH_LOG".takeIf { target.supportsIosCrashLog() },
                    "SUPPORTS_GRAND_CENTRAL_DISPATCH".takeIf { target.supportsGrandCentralDispatch },
                    "SUPPORTS_SIGNPOSTS".takeIf { target.supportsSignposts },
            ).map { "KONAN_$it=1" }
            val otherOptions = listOfNotNull(
                    "USE_ELF_SYMBOLS=1".takeIf { target.binaryFormat() == BinaryFormat.ELF },
                    "ELFSIZE=${target.pointerBits()}".takeIf { target.binaryFormat() == BinaryFormat.ELF },
                    "MACHSIZE=${target.pointerBits()}".takeIf { target.binaryFormat() == BinaryFormat.MACH_O },
                    "__ANDROID__".takeIf { target.family == Family.ANDROID },
                    "USE_PE_COFF_SYMBOLS=1".takeIf { target.binaryFormat() == BinaryFormat.PE_COFF },
                    "UNICODE".takeIf { target.family == Family.MINGW },
                    "USE_WINAPI_UNWIND=1".takeIf { target.supportsWinAPIUnwind() },
                    "USE_GCC_UNWIND=1".takeIf { target.supportsGccUnwind() }
            )
            (konanOptions + otherOptions).map { "-D$it" } + fixBrokenMacroExpansionInXcode15_3 + ignoreUnknownSdkAttributesInXcode27
        }

        defaultCompilerArgs.addAll(listOfNotNull(
                "-gdwarf-2".takeIf { kotlinBuildProperties.isNativeRuntimeDebugInfoEnabled },
                "-std=c++17",
                "-Werror",
                "-O2",
                "-fno-aligned-allocation", // TODO: Remove when all targets support aligned allocation in C++ runtime.
                "-Wall",
                "-Wextra",
                "-Wno-unused-parameter",  // False positives with polymorphic functions.
        ) + clangArgsSpecificForKonanSources)

        module("runtime") {
            srcRoot.set(layout.projectDirectory.dir("src/main"))
            headersDirs.from("src/utfcpp/cpp")
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        if (target in rustTargets && sanitizer == null) {
            val triple = rustTriples.getValue(target)
            val rustIr = layout.buildDirectory.file("rust/$target/runtime.ll")
            val unwindSource = layout.projectDirectory.file("src/rust/unwind.ll")
            val unwindIr = layout.buildDirectory.file("rust/$target/unwind.ll")
            val compileRust = tasks.register<Exec>("${target}CompileRustRuntime") {
                inputs.files(rustSources).withPathSensitivity(PathSensitivity.RELATIVE)
                inputs.property("rustcVersion", rustcVersion)
                inputs.property("triple", triple)
                inputs.file(unwindSource).withPathSensitivity(PathSensitivity.RELATIVE)
                outputs.files(rustIr, unwindIr)
                // Kotlin exceptions must be able to cross extern "C-unwind" call sites.
                commandLine(rustc, "--edition=2021", "--crate-type=lib", "--crate-name=konan_runtime",
                        "--target=$triple", "-Copt-level=3", "-Cpanic=unwind", "-Ccodegen-units=1",
                        "--emit=llvm-ir", "src/rust/lib.rs", "-o", rustIr.get().asFile)
                doLast {
                    // There is no Rust panic runtime in a Kotlin/Native binary. All
                    // rustc landing pads must be cleanups for foreign exceptions.
                    // Give them the same personality as the compiler's Kotlin frames.
                    val file = rustIr.get().asFile
                    val ir = file.readText()
                    check(!ir.contains("panic_cannot_unwind")) { "A throwing call crossed a non-unwinding Rust boundary" }
                    check("@rust_eh_personality" in ir) { "Unexpected rustc exception personality" }
                    check(!Regex("""(?m)^\s*(catch|filter)\s""").containsMatchIn(ir)) {
                        "Rust runtime landing pads must be cleanup-only"
                    }
                    file.writeText(ir.replace("@rust_eh_personality", "@__gxx_personality_v0"))

                    // The hand-written catch clauses share rustc's target ABI.
                    val header = ir.lineSequence().filter { it.startsWith("target datalayout =") || it.startsWith("target triple =") }
                    unwindIr.get().asFile.writeText(header.joinToString("\n", postfix = "\n") + unwindSource.asFile.readText())
                }
            }

            module("rust_runtime") {
                srcRoot.set(layout.projectDirectory.dir("src/rust"))
                headersDirs.from("src/main/cpp", "src/utfcpp/cpp")
                compilerArgs.add("-DKONAN_RUST_RUNTIME=1")
                linkerArgs.add(rustIr.map { it.asFile.absolutePath })
                linkerArgs.add(unwindIr.map { it.asFile.absolutePath })
                sourceSets {
                    main {
                        task.configure {
                            dependsOn(compileRust)
                            inputs.file(rustIr)
                            inputs.file(unwindIr)
                        }
                    }
                }
            }
            module("rust_support") {
                srcRoot.set(layout.projectDirectory.dir("src/main"))
                headersDirs.from("src/utfcpp/cpp")
                compilerArgs.add("-DKONAN_RUST_RUNTIME=1")
                sourceSets {
                    main {
                        inputFiles.exclude("Arrays.cpp", "Boxing.cpp", "Interop.cpp", "KotlinMath.cpp", "KString.cpp",
                                "Monitor.cpp", "Operator.cpp", "ToString.cpp")
                    }
                    testFixtures {}
                    test {}
                }
            }
            module("rust_alloc") {
                srcRoot.set(layout.projectDirectory.dir("src/alloc/rust"))
                headersDirs.from("src/main/cpp", "src/alloc/custom/cpp")
                compilerArgs.add("-DKONAN_RUST_RUNTIME=1")
                sourceSets {
                    main {}
                    testFixtures {}
                }
            }
            for (collector in listOf("rust_cms_gc", "rust_gc")) {
                module(collector) {
                    srcRoot.set(layout.projectDirectory.dir("src/gc/rust"))
                    headersDirs.from("src/main/cpp")
                    compilerArgs.add("-DKONAN_RUST_RUNTIME=1")
                    if (collector == "rust_cms_gc") compilerArgs.add("-DKONAN_RUST_CMS=1")
                    sourceSets {
                        main {}
                        test {}
                    }
                }
            }
            for (policy in listOf("manual", "adaptive", "aggressive")) {
                module("rust_${policy}_gcScheduler") {
                    srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/rust"))
                    headersDirs.from("src/main/cpp", "src/rust/cpp")
                    compilerArgs.add("-DKONAN_RUST_RUNTIME=1")
                    compilerArgs.add("-DKONAN_RUST_SCHEDULER_${policy.uppercase()}=1")
                    sourceSets {
                        main {}
                        if (policy != "manual") {
                            test {
                                inputFiles.from(layout.projectDirectory.dir("src/gcScheduler/$policy/cpp"))
                                // The Rust tracker has its own capacity, collision and stack depth tests.
                                inputFiles.exclude("SafePointTrackerTest.cpp")
                            }
                        }
                    }
                }
            }
            val rustTestSupport = listOf(
                    "rust_runtime", "rust_alloc", "noop_externalCallsChecker", "objc", "noop_crashHandler"
            )
            testsGroup("rust_runtime_test") {
                testedModules.add("rust_support")
                testSupportModules.addAll("rust_cms_gc", "rust_manual_gcScheduler")
                testSupportModules.addAll(rustTestSupport)
            }
            for (collector in listOf("rust_cms_gc", "rust_gc")) {
                testsGroup("${collector}_test") {
                    testedModules.add(collector)
                    testSupportModules.addAll("rust_support", "rust_manual_gcScheduler")
                    testSupportModules.addAll(rustTestSupport)
                }
            }
            for (policy in listOf("adaptive", "aggressive")) {
                testsGroup("rust_${policy}_gcScheduler_test") {
                    testedModules.add("rust_${policy}_gcScheduler")
                    testSupportModules.addAll("rust_support", "rust_cms_gc")
                    testSupportModules.addAll(rustTestSupport)
                }
            }
        }

        testsGroup("runtime_test") {
            testedModules.addAll("runtime")
            testSupportModules.addAll("noop_externalCallsChecker", "custom_alloc", "noop_gc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        // Headers from here get reused by Swift Export, so this module should not depend on anything in the runtime
        module("objcExport") {
            // There must not be any implementation files, only headers.
            sourceSets {}
        }

        module("utfcpp") {
            // Header-only library
            sourceSets {}
        }

        module("breakpad") {
            srcRoot.fileProvider(unpackBreakpad.map { it.destinationDir })
            val sources = listOf(
                    "client/mac/crash_generation/crash_generation_client.cc",
                    "client/mac/handler/breakpad_nlist_64.cc",
                    "client/mac/handler/dynamic_images.cc",
                    "client/mac/handler/exception_handler.cc",
                    "client/mac/handler/minidump_generator.cc",
                    "client/mac/handler/protected_memory_allocator.cc",
                    "client/minidump_file_writer.cc",
                    "common/mac/MachIPC.mm",
                    "common/mac/arch_utilities.cc",
                    "common/mac/file_id.cc",
                    "common/mac/macho_id.cc",
                    "common/mac/macho_utilities.cc",
                    "common/mac/macho_walker.cc",
                    "common/mac/string_utilities.cc",
                    "common/mac/bootstrap_compat.cc",
                    "common/convert_UTF.cc",
                    "common/md5.cc",
                    "common/string_conversion.cc",
            )
            sourceSets {
                main {
                    inputFiles.from(srcRoot.dir("src"))
                    inputFiles.setIncludes(sources)
                    headersDirs.setFrom(project.layout.projectDirectory.dir("src/breakpad/cpp"))
                }
            }
            // Make sure breakpad sources are downloaded when building the corresponding compilation database entry
            dependencies.add(unpackBreakpad)
            compilerArgs.set(listOf(
                    "-std=c++17",
                    "-DHAVE_MACH_O_NLIST_H",
                    "-DHAVE_CONFIG_H",
            ))

            onlyIf { it.family == Family.OSX }
        }

        module("libbacktrace") {
            val elfSize = when (target.architecture) {
                TargetArchitecture.X64, TargetArchitecture.ARM64 -> 64
                TargetArchitecture.X86, TargetArchitecture.ARM32 -> 32
            }
            val useMachO = target.family.isAppleFamily
            val useElf = target.family in listOf(Family.LINUX, Family.ANDROID)

            sourceSets {
                main {
                    inputFiles.from(srcRoot.dir("c"))
                    inputFiles.include(listOfNotNull(
                            "atomic.c",
                            "backtrace.c",
                            "dwarf.c",
                            "elf.c".takeIf { useElf },
                            "fileline.c",
                            "macho.c".takeIf { useMachO },
                            "mmap.c",
                            "mmapio.c",
                            "posix.c",
                            "print.c",
                            "simple.c",
                            "sort.c",
                            "state.c"
                    ))
                    headersDirs.setFrom(srcRoot.dir("c/include"))
                }
            }

            compiler.set("clang")
            compilerArgs.set(listOfNotNull(
                    "-std=gnu11",
                    "-funwind-tables",
                    "-Werror",
                    "-W",
                    "-Wall",
                    "-Wwrite-strings",
                    "-Wstrict-prototypes",
                    "-Wmissing-prototypes",
                    "-Wold-style-definition",
                    "-Wmissing-format-attribute",
                    "-Wcast-qual",
                    "-O2",
                    "-DBACKTRACE_ELF_SIZE=$elfSize".takeIf { useElf },
                    "-Wno-atomic-alignment"
            ))

            onlyIf { it.supportsLibBacktrace() }
        }

        module("compiler_interface") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("launcher") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("debug") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("custom_alloc") {
            srcRoot.set(layout.projectDirectory.dir("src/alloc/custom"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
                testFixtures {}
            }
        }

        testsGroup("custom_alloc_test") {
            testedModules.addAll("custom_alloc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "noop_gc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        module("legacy_alloc") {
            srcRoot.set(layout.projectDirectory.dir("src/alloc/legacy"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
                testFixtures {}
            }
        }

        testsGroup("legacy_alloc_test") {
            testedModules.addAll("legacy_alloc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "noop_gc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        module("exceptionsSupport") {
            srcRoot.set(layout.projectDirectory.dir("src/exceptions_support"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("source_info_core_symbolication") {
            srcRoot.set(layout.projectDirectory.dir("src/source_info/core_symbolication"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }

            onlyIf { it.supportsCoreSymbolication() }
        }

        module("source_info_libbacktrace") {
            srcRoot.set(layout.projectDirectory.dir("src/source_info/libbacktrace"))
            headersDirs.from(files("src/main/cpp", "src/libbacktrace/c/include"))
            sourceSets {
                main {}
            }

            onlyIf { it.supportsLibBacktrace() }
        }

        module("objc") {
            headersDirs.from(files("src/objcExport/cpp", "src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("googletest") {
            srcRoot.fileProvider(unpackGoogletest.map { it.destinationDir.resolve("googletest") })
            sourceSets {
                testFixtures {
                    inputFiles.from(srcRoot.dir("src"))
                    // That's how googletest/CMakeLists.txt builds gtest library.
                    inputFiles.include("gtest-all.cc")
                    // Cannot use output of `unpackGoogletest` to support Gradle Configuration Cache working before `unpackGoogletest`
                    // actually had a chance to run.
                    headersDirs.setFrom(
                            googletestLocationNoDependency.map { it.dir("googletest") },
                            googletestLocationNoDependency.map { it.dir("googletest/include") },
                    )
                    // `inputFiles` above is a `ConfigurableFileTree`. It gets resolved into a `FileCollection` during configuration phase
                    // in order to become an input for the `ClangFrontend` task. At configuration phase the result of `unpackGoogletest` is
                    // not yet available. Therefore, `inputFiles` expands into an empty list. To make it work correctly, we have to manually
                    // override the sources for the `ClangFrontend` task  here.
                    compileTask.configure {
                        inputFiles.setFrom(srcRoot.dir("src/gtest-all.cc"))
                    }
                }
            }
            compilerArgs.set(listOf("-std=c++17", "-O2"))
            // Make sure googletest sources are downloaded when building the corresponding compilation database entry
            dependencies.add(unpackGoogletest)
        }

        module("googlemock") {
            srcRoot.fileProvider(unpackGoogletest.map { it.destinationDir.resolve("googlemock") })
            sourceSets {
                testFixtures {
                    inputFiles.from(srcRoot.dir("src"))
                    // That's how googlemock/CMakeLists.txt builds gtest library.
                    inputFiles.include("gmock-all.cc")
                    // Cannot use output of `unpackGoogletest` to support Gradle Configuration Cache working before `unpackGoogletest`
                    // actually had a chance to run.
                    headersDirs.setFrom(
                            googletestLocationNoDependency.map { it.dir("googlemock") },
                            googletestLocationNoDependency.map { it.dir("googlemock/include") },
                            googletestLocationNoDependency.map { it.dir("googletest/include") },
                    )
                    // `inputFiles` above is a `ConfigurableFileTree`. It gets resolved into a `FileCollection` during configuration phase
                    // in order to become an input for the `ClangFrontend` task. At configuration phase the result of `unpackGoogletest` is
                    // not yet available. Therefore, `inputFiles` expands into an empty list. To make it work correctly, we have to manually
                    // override the sources for the `ClangFrontend` task  here.
                    compileTask.configure {
                        inputFiles.setFrom(srcRoot.dir("src/gmock-all.cc"))
                    }
                }
            }
            compilerArgs.set(listOf("-std=c++17", "-O2"))
            // Make sure googletest sources are downloaded when building the corresponding compilation database entry
            dependencies.add(unpackGoogletest)
        }

        module("test_support") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                testFixtures {
                    inputFiles.include("**/*.cpp", "**/*.mm")
                }
            }
        }

        module("noop_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/noop"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
            }
        }

        module("same_thread_ms_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/stms"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("stms_gc_test") {
            testedModules.addAll("same_thread_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "legacy_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        testsGroup("stms_gc_custom_test") {
            testedModules.addAll("same_thread_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        module("pmcs_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/pmcs"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("pmcs_gc_test") {
            testedModules.addAll("pmcs_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "legacy_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        testsGroup("pmcs_gc_custom_test") {
            testedModules.addAll("pmcs_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        module("concurrent_ms_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/cms"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("cms_gc_test") {
            testedModules.addAll("concurrent_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "legacy_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        testsGroup("cms_gc_custom_test") {
            testedModules.addAll("concurrent_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
        }

        module("manual_gcScheduler") {
            srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/manual"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("adaptive_gcScheduler") {
            srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/adaptive"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
            }
        }

        testsGroup("adaptive_gcScheduler_test") {
            testedModules.addAll("adaptive_gcScheduler")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "noop_gc", "objc", "noop_crashHandler")
        }

        module("aggressive_gcScheduler") {
            srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/aggressive"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
            }
        }

        testsGroup("aggressive_gcScheduler_test") {
            testedModules.addAll("aggressive_gcScheduler")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "noop_gc", "objc", "noop_crashHandler")
        }

        module("impl_externalCallsChecker") {
            srcRoot.set(layout.projectDirectory.dir("src/externalCallsChecker/impl"))
            headersDirs.from("src/main/cpp")
            sourceSets {
                main {}
            }
        }

        module("noop_externalCallsChecker") {
            srcRoot.set(layout.projectDirectory.dir("src/externalCallsChecker/noop"))
            headersDirs.from("src/main/cpp")
            sourceSets {
                main {}
            }
        }

        module("impl_crashHandler") {
            srcRoot.set(layout.projectDirectory.dir("src/crashHandler/impl"))
            // Cannot use output of `unpackBreakpad` to support Gradle Configuration Cache working before `unpackBreakpad`
            // actually had a chance to run.
            headersDirs.from("src/main/cpp", "src/breakpad/cpp", breakpadLocationNoDependency.get().dir("src"))
            sourceSets {
                main {
                    // This task depends on breakpad headers being present.
                    compileTask.configure {
                        dependsOn(unpackBreakpad)
                    }
                }
            }
            onlyIf { it.family == Family.OSX }
        }

        module("noop_crashHandler") {
            srcRoot.set(layout.projectDirectory.dir("src/crashHandler/noop"))
            headersDirs.from("src/main/cpp")
            sourceSets {
                main {}
            }
        }

        module("xctest_launcher") {
            headersDirs.from(files("src/main/cpp"))

            sourceSets {
                main {}
            }
            onlyIf { it.family.isAppleFamily }
        }
    }
}

val objcExportApi = configurations.create("objcExportApi") {
    isCanBeConsumed = true
    isCanBeResolved = false
    attributes {
        attribute(CppUsage.USAGE_ATTRIBUTE, objects.named(CppUsage.API))
        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
    }
}

artifacts {
    // This should be a "public headers" directory and this configuration with artifacts should be defined by
    // CompileToBitcodePlugin itself.
    add(objcExportApi.name, layout.projectDirectory.dir("src/objcExport/cpp"))
}

val runtimeBitcode = configurations.create("runtimeBitcode") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(CppUsage.USAGE_ATTRIBUTE, objects.named(CppUsage.LLVM_BITCODE))
    }
}

dependencies {
    runtimeBitcode(project(":kotlin-native:runtime"))
}

targetList.forEach { target ->
    // TODO: replace with a more convenient user-facing task that can build for a specific target.
    //       like compileToBitcode with optional argument --target.
    tasks.register("${target}Runtime") {
        description = "Build all main runtime modules for $target"
        group = CompileToBitcodeExtension.BUILD_TASK_GROUP
        val dependencies = runtimeBitcode.incoming.artifactView {
            attributes {
                attribute(TargetWithSanitizer.TARGET_ATTRIBUTE, target.withSanitizer())
            }
        }.files
        dependsOn(dependencies)
    }
}

val hostRuntime = tasks.register("hostRuntime") {
    description = "Build all main runtime modules for host"
    group = CompileToBitcodeExtension.BUILD_TASK_GROUP
    dependsOn("${PlatformInfo.hostName}Runtime")
}

val hostRuntimeTests = tasks.register("hostRuntimeTests") {
    description = "Runs all runtime tests for host"
    group = CompileToBitcodeExtension.VERIFICATION_TASK_GROUP
    dependsOn("${PlatformInfo.hostName}RuntimeTests")
}

if (HostManager.host in rustTargets) {
    val testBinary = layout.buildDirectory.file("rust/${HostManager.host}/unitTests")
    val compileTests = tasks.register<Exec>("compileRustRuntimeUnitTests") {
        inputs.files(rustSources).withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.property("rustcVersion", rustcVersion)
        outputs.file(testBinary)
        commandLine(rustc, "--edition=2021", "--test", "-O", "src/rust/lib.rs", "-o", testBinary.get().asFile)
    }
    val unitTests = tasks.register<Exec>("rustRuntimeUnitTests") {
        description = "Runs the Rust runtime unit tests on the host"
        group = CompileToBitcodeExtension.VERIFICATION_TASK_GROUP
        dependsOn(compileTests)
        commandLine(testBinary.get().asFile)
    }
    hostRuntimeTests.configure { dependsOn(unitTests) }
}

tasks.named("assemble") {
    dependsOn(targetList.map { "${it}Runtime" })
}

val hostAssemble = tasks.register("hostAssemble") {
    dependsOn("${PlatformInfo.hostName}Runtime")
}

tasks.named("clean", Delete::class) {
    this.delete(layout.buildDirectory)

    // Make sure `clean` always run, when requested.
    this.outputs.upToDateWhen { false }
}

// region: Stdlib

val nativeBootstrapDistribution = registerNativeBootstrapDistribution()

val stdlibBuildTask = tasks.register("stdlibBuildTask", KonanCompileTask::class) {
    group = BasePlugin.BUILD_GROUP
    description = "Build the Kotlin/Native standard library"

    this.compilerDistributionRoot.set(nativeBootstrapDistribution.map { it.root })

    this.outputDirectory.set(
            layout.buildDirectory.dir("stdlib/${HostManager.hostName}/stdlib")
    )

    this.extraOpts.addAll(listOfNotNull(
            "-no-default-libs",
            "-nostdlib",
            "-Werror".takeIf { !kotlinBuildProperties.disableWerror },
            "-Xallow-kotlin-package",
            "-Xexplicit-api=strict",
            "-Xexpect-actual-classes",
            *dogfoodedExperimentalFeatures.toTypedArray(),
            redundantCliArgWarningSuppression,
            "-module-name", KOTLIN_NATIVE_STDLIB_NAME,
            "-opt-in=kotlin.RequiresOptIn",
            "-opt-in=kotlin.contracts.ExperimentalContracts",
            "-opt-in=kotlin.ExperimentalMultiplatform",
            "-opt-in=kotlin.native.internal.InternalForKotlinNative",
            "-Xdont-warn-on-error-suppression",
            "-Xstdlib-compilation",
            "-Xklib-relative-path-base=${rootDir.canonicalPath}",

            // See libraries/stdlib/build.gradle.kts:
            "-Xreturn-value-checker=full",

            "-Xfragment-refines=nativeMain:nativeWasm,nativeMain:nativeWasmWasi,nativeMain:common,nativeWasmWasi:nativeWasm,nativeWasm:common,nativeWasm:commonNonJvm,commonNonJvm:common",
            "-Xmanifest-native-targets=${platformManager.targetValues.filterNot { it.name in removedTargetNames }.joinToString(separator = ",") { it.visibleName }}",
    ))

    val common = sourceSets.create("common") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("common/src/kotlin"))
        srcDir(project(":kotlin-stdlib").projectDir.resolve("common/src/generated"))
        srcDir(project(":kotlin-stdlib").projectDir.resolve("unsigned/src"))
        srcDir(project.files(project(":kotlin-stdlib").projectDir.resolve("src")).builtBy(":prepare:build.version:writeStdlibVersion"))
        srcDir(project(":kotlin-test").projectDir.resolve("annotations-common/src/main/kotlin"))
        srcDir(project(":kotlin-test").projectDir.resolve("common/src/main/kotlin"))
    }

    val commonNonJvm = sourceSets.create("commonNonJvm") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("common-non-jvm/src"))
    }

    val nativeWasm = sourceSets.create("nativeWasm") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("native-wasm/src/"))
    }

    val nativeWasmWasi = sourceSets.create("nativeWasmWasi") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("native-wasm/wasi/"))
    }

    val nativeMain = sourceSets.create("nativeMain") {
        srcDir(project(":kotlin-native:Interop:Runtime").projectDir.resolve("src/main/kotlin"))
        srcDir(project(":kotlin-native:Interop:Runtime").projectDir.resolve("src/native/kotlin"))
        srcDir(project.file("src/main/kotlin"))
    }
}

val nativeStdlib = tasks.register("nativeStdlib", Sync::class) {
    from(stdlibBuildTask)
    into(project.layout.buildDirectory.dir("nativeStdlib"))
}
val nativeStdlibConf = configurations.consumable("nativeStdlib")
artifacts {
    add(nativeStdlibConf.name, nativeStdlib)
}

val cacheableTargetNames = platformManager.hostPlatform.cacheableTargets

cacheableTargetNames.forEach { targetName ->
    for (withOptimizations in listOf(false, true)) {
        val optSuffix = if (withOptimizations) "Opt" else ""
        tasks.register("${targetName}StdlibCache${optSuffix}", KonanCacheTask::class.java) {
            val dist = nativeDistribution

            // Requires Native distribution with stdlib klib and runtime modules for `targetName`.
            this.compilerDistributionRoot.set(dist.map { it.root })
            dependsOn(":kotlin-native:distCompiler")
            dependsOn(":kotlin-native:${targetName}CrossDistRuntime")
            inputs.dir(dist.map { it.runtime(targetName) }) // manually depend on runtime modules (stdlib cache links these modules in)

            this.klib.fileProvider(nativeStdlib.map { it.destinationDir })
            this.target.set(targetName)
            this.withOptimizations.set(withOptimizations)
            this.makePerFileCache.set(!withOptimizations)
            // This path is used in `:kotlin-native:${targetName}StdlibCache`
            val cacheFlavor = cacheFlavor(targetName, withOptimizations)
            this.cacheDirectory.set(layout.buildDirectory.dir("cache/$targetName/$cacheFlavor"))
            this.cacheName.set(KOTLIN_NATIVE_STDLIB_NAME)
            this.useLlvmLibtoolDarwin.set(true)
            dependsOn(
                    project.extensions.getByType<NativeDependenciesExtension>()
                            .targetDependency(platformManager.targetByName(targetName)))
        }
    }
}

// endregion
