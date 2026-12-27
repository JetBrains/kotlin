/*
 * Copyright 2010-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */
package org.jetbrains.kotlin.cli.utilities

import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.konan.target.PlatformManager
import org.jetbrains.kotlin.utils.KotlinNativePaths
import org.jetbrains.kotlin.native.interop.gen.jvm.InternalInteropOptions
import org.jetbrains.kotlin.native.interop.gen.jvm.Interop
import org.jetbrains.kotlin.native.interop.tool.*
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.pathString

// TODO: this function should eventually be eliminated from 'utilities'. 
// The interaction of interop and the compiler should be streamlined.

/**
 * @return null if there is no need in compiler invocation.
 * Otherwise returns array of compiler args.
 */
fun invokeInterop(flavor: String, args: Array<String>, runFromDaemon: Boolean): Array<String>? {
    check(flavor == "native") {
        "unexpected interop flavor: $flavor"
    }
    val arguments = CInteropArguments()
    arguments.argParser.parse(args)
    val outputFileName = arguments.output
    val noDefaultLibs = arguments.nodefaultlibs || arguments.nodefaultlibsDeprecated
    val nopack = arguments.nopack
    val temporaryFilesDir = arguments.tempDir
    val moduleName = arguments.moduleName
    val shortModuleName = arguments.shortModuleName

    val buildDir = Path("$outputFileName-build")
    val generatedDir = buildDir.resolve("kotlin")
    val nativesDir = buildDir.resolve("natives")
    val manifest = buildDir.resolve("manifest.properties")
    val cstubsName ="cstubs"
    val libraries = arguments.library
    val targetRequest = arguments.target
    val target = if (arguments.customSdk != null) NativeCustomSdk.PORTABLE_TARGET else PlatformManager(
        KotlinNativePaths.homePath.absolutePath,
        konanDataDir = arguments.konanDataDir).targetManager(targetRequest).target.visibleName

    val cinteropArgsToCompiler = Interop().interop("native", args,
            InternalInteropOptions(generatedDir.absolutePathString(),
                    nativesDir.absolutePathString(), manifest.pathString,
                    cstubsName
            ),
            runFromDaemon
    ) ?: return null // There is no need in compiler invocation if we're generating only metadata.

    val nativeStubs =
            arrayOf("-native-library", nativesDir.resolve("$cstubsName.bc").pathString)

    return arrayOf(
        generatedDir.pathString,
        "-produce", "library",
        "-o", outputFileName,
        "-target", target,
        "-manifest", manifest.pathString,
        "-opt-in=kotlin.native.SymbolNameIsInternal",
        "-Xtemporary-files-dir=$temporaryFilesDir") +
        nativeStubs +
        arguments.customSdk?.let { arrayOf("-$CUSTOM_SDK=$it") }.orEmpty() +
        cinteropArgsToCompiler +
        libraries.flatMap { listOf("-library", it) } +
        (if (arguments.nostdlib) arrayOf("-$NOSTDLIB") else emptyArray()) +
        (if (noDefaultLibs) arrayOf("-$NODEFAULTLIBS") else emptyArray()) +
        (if (nopack) arrayOf("-$NOPACK") else emptyArray()) +
        moduleName?.let { arrayOf("-module-name", it) }.orEmpty() +
        shortModuleName?.let { arrayOf("${K2NativeCompilerArguments::shortModuleName.cliArgument}=$it") }.orEmpty() +
        arguments.kotlincOption
}


