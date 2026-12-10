/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.cli.CliDiagnostics.COMPILER_ARGUMENTS_ERROR
import org.jetbrains.kotlin.cli.CliDiagnostics.COMPILER_ARGUMENTS_WARNING
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.getRuntimeJdkVersion
import org.jetbrains.kotlin.cli.common.getLibraryFromHome
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.jvm.modules.CoreJrtFileSystem
import org.jetbrains.kotlin.cli.jvm.modules.JavaModuleInfoSourceReader
import org.jetbrains.kotlin.cli.jvm.modules.parseJavaModuleAccessOption
import org.jetbrains.kotlin.cli.jvm.modules.parseJavaModulePatch
import org.jetbrains.kotlin.cli.jvm.modules.putJavaModuleInfoSourceReader
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.cli.reportInfo
import org.jetbrains.kotlin.cli.reportLog
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.java.direct.modules.readJavaModuleInfoSource
import org.jetbrains.kotlin.utils.KotlinPaths
import org.jetbrains.kotlin.utils.PathUtil
import java.io.File

fun CompilerConfiguration.setupJvmSpecificArguments(arguments: K2JVMCompilerArguments) {
    put(JVMConfigurationKeys.INCLUDE_RUNTIME, arguments.includeRuntime)
    put(JVMConfigurationKeys.NO_REFLECT, arguments.noReflect)
    put(JVMConfigurationKeys.NO_STDLIB, arguments.noStdlib)

    putIfNotNull(JVMConfigurationKeys.FRIEND_PATHS, arguments.friendPaths?.asList())

    val releaseTargetArg = arguments.jdkRelease
    val jvmTargetArg = arguments.jvmTarget
    if (releaseTargetArg != null) {
        val value =
            when (releaseTargetArg) {
                "1.6" -> 6
                "1.7" -> 7
                "1.8" -> 8
                else -> releaseTargetArg.toIntOrNull()
            }
        if (value == null || value < 6) {
            this.report(COMPILER_ARGUMENTS_ERROR, "Unknown JDK release version: $releaseTargetArg")
        } else {
            //don't use release flag if it equals to compilation JDK version
            if (value != getRuntimeJdkVersion() || arguments.jdkHome != null) {
                put(JVMConfigurationKeys.JDK_RELEASE, value)
            }
            if (jvmTargetArg != null && !isCompatibleJvmTargetAndRelease(jvmTargetArg, releaseTargetArg)) {
                val suggestion =
                    if (value < 8) "Please change the value of the 'jvm-target' option to 1.8"
                    else "Please remove the '-jvm-target' option"
                this.report(
                    COMPILER_ARGUMENTS_ERROR,
                    "'-Xjdk-release=$releaseTargetArg' option conflicts with '-jvm-target $jvmTargetArg'. $suggestion"
                )
            }
        }
    }

    val jvmTargetValue = when (releaseTargetArg) {
        "6", "1.6", "7", "1.7" -> {
            if (jvmTargetArg == null) {
                this.report(
                    COMPILER_ARGUMENTS_ERROR,
                    "'-Xjdk-release=$releaseTargetArg' option requires JVM target explicitly set to 1.8. " +
                            "Please specify the '-jvm-target' option"
                )
            }
            jvmTargetArg
        }
        "8" -> "1.8"
        null -> jvmTargetArg
        else -> releaseTargetArg
    }
    if (jvmTargetValue != null) {
        val jvmTarget = JvmTarget.fromString(jvmTargetValue)
        if (jvmTarget != null) {
            put(JVMConfigurationKeys.JVM_TARGET, jvmTarget)
            if (jvmTarget == JvmTarget.JVM_1_6) {
                this.report(
                    COMPILER_ARGUMENTS_ERROR,
                    "JVM target 1.6 is no longer supported. Please migrate to JVM target 1.8 or above"
                )
            }
        } else {
            this.report(
                COMPILER_ARGUMENTS_ERROR, "Unknown JVM target version: $jvmTargetValue\n" +
                        "Supported versions: ${JvmTarget.supportedValues().joinToString { it.description }}"
            )
        }
    }

    val jvmTarget = get(JVMConfigurationKeys.JVM_TARGET) ?: JvmTarget.DEFAULT

    if (arguments.valhallaValueClasses && !isJvmTargetValhallaCompatible(jvmTarget, arguments.enableJvmPreview)) {
        this.report(
            COMPILER_ARGUMENTS_ERROR,
            "Valhalla value classes ('-Xvalhalla-value-classes') require JVM target 28 or later and the '-Xjvm-enable-preview' flag."
        )
    }

    val stringConcat = arguments.stringConcat
    if (stringConcat != null) {
        val runtimeStringConcat = JvmStringConcat.fromString(stringConcat)
        if (runtimeStringConcat != null) {
            put(JVMConfigurationKeys.STRING_CONCAT, runtimeStringConcat)
            if (jvmTarget.majorVersion < JvmTarget.JVM_9.majorVersion && runtimeStringConcat != JvmStringConcat.INLINE) {
                this.report(
                    COMPILER_ARGUMENTS_WARNING,
                    "`-Xstring-concat=$stringConcat` does nothing with JVM target `${jvmTarget.description}`."
                )
            }
        } else {
            this.report(
                COMPILER_ARGUMENTS_ERROR, "Unknown `-Xstring-concat` mode: $stringConcat\n" +
                        "Supported modes: ${JvmStringConcat.entries.joinToString { it.description }}"
            )
        }
    }

    val whenExpressionsGeneration = arguments.whenExpressionsGeneration
    if (whenExpressionsGeneration != null) {
        val whenGenerationScheme = JvmWhenGenerationScheme.fromString(whenExpressionsGeneration)
        if (whenGenerationScheme != null) {
            put(JVMConfigurationKeys.WHEN_GENERATION_SCHEME, whenGenerationScheme)
            if (jvmTarget.majorVersion < JvmTarget.JVM_21.majorVersion && whenGenerationScheme != JvmWhenGenerationScheme.INLINE) {
                this.report(
                    COMPILER_ARGUMENTS_WARNING,
                    "`-Xwhen-expressions=$whenExpressionsGeneration` does nothing with JVM target `${jvmTarget.description}`."
                )
            }
        } else {
            this.report(
                COMPILER_ARGUMENTS_ERROR, "Unknown `-Xwhen-expressions` mode: $whenExpressionsGeneration\n" +
                        "Supported modes: ${JvmWhenGenerationScheme.entries.joinToString { it.description }}"
            )
        }
    }

    handleClosureGenerationSchemeArgument("-Xsam-conversions", arguments.samConversions, JVMConfigurationKeys.SAM_CONVERSIONS)
    handleClosureGenerationSchemeArgument("-Xlambdas", arguments.lambdas, JVMConfigurationKeys.LAMBDAS)

    addAll(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, arguments.additionalJavaModules?.asList())
    reportJavaModuleOptionBelowRelease9("-Xadd-modules", arguments.additionalJavaModules)
    addJavaModuleAccessOptions(
        JVMConfigurationKeys.ADDITIONAL_JAVA_MODULE_READS, "-Xadd-reads", arguments.additionalJavaModuleReads, isExports = false,
    )
    addJavaModuleAccessOptions(
        JVMConfigurationKeys.ADDITIONAL_JAVA_MODULE_EXPORTS, "-Xadd-exports", arguments.additionalJavaModuleExports, isExports = true,
    )
    addJavaModulePatches(arguments.javaModulePatches)

    put(JVMConfigurationKeys.IGNORED_ANNOTATIONS_FOR_BRIDGES, arguments.ignoredAnnotationsForBridges?.toList().orEmpty())

    put(JVMConfigurationKeys.USE_METADATA_ON_INCREMENTAL_CLASSPATH, arguments.useMetadataOnIncrementalClasspath)
    put(JVMConfigurationKeys.USE_JAVA_DIRECT, arguments.javaDirect)
    put(JVMConfigurationKeys.USE_NIO_JVM_DEPENDENCIES_INDEX, arguments.useNioJvmDependenciesIndex)
    arguments.analysisApiFrontend?.let { mode ->
        if (mode == "phases" || mode == "direct") {
            put(JVMConfigurationKeys.ANALYSIS_API_FRONTEND_MODE, mode)
        } else {
            report(COMPILER_ARGUMENTS_ERROR, "Unknown value for parameter -Xanalysis-api-frontend: '$mode'. Value should be one of {phases, direct}")
        }
    }
}

private fun CompilerConfiguration.addJavaModuleAccessOptions(
    key: CompilerConfigurationKey<List<String>>, flag: String, values: Array<String>, isExports: Boolean,
) {
    reportJavaModuleOptionBelowRelease9(flag, values)
    for (value in values) {
        val option = parseJavaModuleAccessOption(value, isExports)
        if (option == null) {
            val syntax =
                if (isExports) "<module>/<package>=<other-module>(,<other-module>)*" else "<module>=<other-module>(,<other-module>)*"
            this.report(COMPILER_ARGUMENTS_ERROR, "Bad value for '$flag': '$value'.\nExpected: '$syntax'.")
            continue
        }
        for (name in option.badNames) {
            this.report(COMPILER_ARGUMENTS_WARNING, "Bad name in value for '$flag': '$name'.")
        }
        add(key, value)
    }
}

// Like javac, which rejects the option with a release below 9. Module handling is skipped there, so the option would have no effect.
private fun CompilerConfiguration.reportJavaModuleOptionBelowRelease9(flag: String, values: Array<String>) {
    val jdkRelease = get(JVMConfigurationKeys.JDK_RELEASE) ?: return
    if (jdkRelease < 9 && values.isNotEmpty()) {
        this.report(COMPILER_ARGUMENTS_ERROR, "'$flag' is not allowed with '-Xjdk-release=$jdkRelease'.")
    }
}

private fun CompilerConfiguration.addJavaModulePatches(values: Array<String>) {
    reportJavaModuleOptionBelowRelease9("-Xpatch-module", values)
    val patchedModules = HashSet<String>()
    for (value in values) {
        val moduleName = parseJavaModulePatch(value)?.first
        if (moduleName == null) {
            this.report(
                COMPILER_ARGUMENTS_ERROR, "Bad value for '-Xpatch-module': '$value'.\nExpected: '<module>=<path>(<path-separator><path>)*'."
            )
        } else if (!patchedModules.add(moduleName)) {
            this.report(COMPILER_ARGUMENTS_ERROR, "'-Xpatch-module' is specified more than once for module '$moduleName'.")
        } else {
            add(JVMConfigurationKeys.JAVA_MODULE_PATCHES, value)
        }
    }
}

private fun isCompatibleJvmTargetAndRelease(jvmTarget: String, release: String): Boolean {
    if (jvmTarget == "1.8") {
        // This is needed to be able to compile stdlib with -jvm-target 1.8 and -Xjdk-release=1.6/1.7.
        return release in listOf("6", "1.6", "7", "1.7", "8", "1.8")
    }

    return jvmTarget == release
}

private fun CompilerConfiguration.handleClosureGenerationSchemeArgument(
    flag: String,
    value: String?,
    key: CompilerConfigurationKey<JvmClosureGenerationScheme>,
) {
    if (value == null) return

    val parsedValue = JvmClosureGenerationScheme.fromString(value)
    if (parsedValue != null) {
        put(key, parsedValue)
    } else {
        this.report(
            COMPILER_ARGUMENTS_ERROR,
            "Unknown `$flag` argument: ${value}\n." +
                    "Supported arguments: ${JvmClosureGenerationScheme.entries.joinToString { it.description }}"
        )
    }
}

fun CompilerConfiguration.configureJdkHome(arguments: K2JVMCompilerArguments): Boolean {
    if (arguments.noJdk) {
        put(JVMConfigurationKeys.NO_JDK, true)

        if (arguments.jdkHome != null) {
            this.report(COMPILER_ARGUMENTS_WARNING, "The '-jdk-home' option is ignored because '-no-jdk' is specified")
        }
        return true
    }

    if (arguments.jdkHome != null) {
        val jdkHome = File(arguments.jdkHome!!)
        if (!jdkHome.exists()) {
            this.report(COMPILER_ARGUMENTS_ERROR, "JDK home directory does not exist: $jdkHome")
            return false
        }
        this.reportLog("Using JDK home directory $jdkHome")
        put(JVMConfigurationKeys.JDK_HOME, jdkHome)
    } else {
        configureJdkHomeFromSystemProperty()
    }

    return true
}

fun CompilerConfiguration.configureJdkHomeFromSystemProperty() {
    val javaHome = File(System.getProperty("java.home"))
    this.reportLog("Using JDK home inferred from java.home: $javaHome")
    put(JVMConfigurationKeys.JDK_HOME, javaHome)
}

fun CompilerConfiguration.configureJavaModulesContentRoots(arguments: K2JVMCompilerArguments) {
    configureJavaModuleInfoSourceReader()
    for (modularRoot in arguments.javaModulePath?.split(File.pathSeparatorChar).orEmpty()) {
        add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(File(modularRoot)))
    }
}

/** Lets the classpath resolution read `module-info.java` files of Java source roots, see [JavaModuleInfoSourceReader]. */
fun CompilerConfiguration.configureJavaModuleInfoSourceReader() {
    putJavaModuleInfoSourceReader(JavaModuleInfoSourceReader(::readJavaModuleInfoSource))
}

fun CompilerConfiguration.configureContentRootsFromClassPath(arguments: K2JVMCompilerArguments) {
    for (path in arguments.classpath?.split(File.pathSeparatorChar).orEmpty()) {
        add(CLIConfigurationKeys.CONTENT_ROOTS, JvmClasspathRoot(File(path)))
    }
}

fun CompilerConfiguration.configureStandardLibs(paths: KotlinPaths?, arguments: K2JVMCompilerArguments) {
    configureStandardLibs(
        paths,
        KotlinPaths::stdlibPath,
        KotlinPaths::reflectPath,
        arguments
    )
}

fun <PathProvider : Any> CompilerConfiguration.configureStandardLibs(
    paths: PathProvider?,
    stdlibPath: (PathProvider) -> File,
    reflectPath: (PathProvider) -> File,
    arguments: K2JVMCompilerArguments,
) {
    val jdkRelease = get(JVMConfigurationKeys.JDK_RELEASE)
    val isModularJava = isModularJava() && (jdkRelease == null || jdkRelease >= 9)

    fun addRoot(moduleName: String, libraryName: String, getLibrary: (PathProvider) -> File, noLibraryArgument: String) {
        addModularRootIfNotNull(
            isModularJava, moduleName,
            getLibraryFromHome(paths, getLibrary, libraryName, this, noLibraryArgument)
        )
    }

    if (!arguments.noStdlib) {
        addRoot("kotlin.stdlib", PathUtil.KOTLIN_JAVA_STDLIB_JAR, stdlibPath, "'-no-stdlib'")
    }
    // "-no-stdlib" implies "-no-reflect": otherwise we would be able to transitively read stdlib classes through kotlin-reflect,
    // which is likely not what user wants since s/he manually provided "-no-stdlib"
    if (!arguments.noReflect && !arguments.noStdlib) {
        addRoot("kotlin.reflect", PathUtil.KOTLIN_JAVA_REFLECT_JAR, reflectPath, "'-no-reflect' or '-no-stdlib'")
    }
}

fun CompilerConfiguration.isModularJava(): Boolean {
    return get(JVMConfigurationKeys.JDK_HOME)?.let {
        CoreJrtFileSystem.isModularJdk(it)
    } ?: false
}

fun CompilerConfiguration.addModularRootIfNotNull(isModularJava: Boolean, moduleName: String, file: File?) {
    when {
        file == null -> {
        }
        isModularJava -> {
            add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(file))
            add(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, moduleName)
        }
        else -> add(CLIConfigurationKeys.CONTENT_ROOTS, JvmClasspathRoot(file))
    }
}

fun CompilerConfiguration.configureAdvancedJvmOptions(arguments: K2JVMCompilerArguments) {
    put(JVMConfigurationKeys.PARAMETERS_METADATA, arguments.javaParameters)

    val abiStability = JvmAbiStability.fromStringOrNull(arguments.abiStability)
    if (arguments.abiStability != null) {
        if (abiStability == null) {
            this.report(
                COMPILER_ARGUMENTS_ERROR,
                "Unknown ABI stability mode: ${arguments.abiStability}, supported modes: ${JvmAbiStability.entries.map { it.description }}"
            )
        } else {
            put(JVMConfigurationKeys.ABI_STABILITY, abiStability)
        }
    }

    put(JVMConfigurationKeys.DISABLE_CALL_ASSERTIONS, arguments.noCallAssertions)
    put(JVMConfigurationKeys.DISABLE_RECEIVER_ASSERTIONS, arguments.noReceiverAssertions)
    put(JVMConfigurationKeys.DISABLE_PARAM_ASSERTIONS, arguments.noParamAssertions)
    put(JVMConfigurationKeys.DISABLE_OPTIMIZATION, arguments.noOptimize)
    put(JVMConfigurationKeys.EMIT_JVM_TYPE_ANNOTATIONS, arguments.emitJvmTypeAnnotations)
    put(JVMConfigurationKeys.NO_RESET_JAR_TIMESTAMPS, arguments.noResetJarTimestamps)
    put(JVMConfigurationKeys.NO_UNIFIED_NULL_CHECKS, arguments.noUnifiedNullChecks)
    put(JVMConfigurationKeys.NO_SOURCE_DEBUG_EXTENSION, arguments.noSourceDebugExtension)

    put(JVMConfigurationKeys.VALIDATE_BYTECODE, arguments.validateBytecode)

    put(JVMConfigurationKeys.ENHANCED_COROUTINES_DEBUGGING, arguments.enhancedCoroutinesDebugging)
    put(JVMConfigurationKeys.NO_NEW_JAVA_ANNOTATION_TARGETS, arguments.noNewJavaAnnotationTargets)

    val assertionsMode =
        JVMAssertionsMode.fromStringOrNull(arguments.assertionsMode)
    if (assertionsMode == null) {
        this.report(
            COMPILER_ARGUMENTS_ERROR,
            "Unknown assertions mode: ${arguments.assertionsMode}, supported modes: ${JVMAssertionsMode.entries.map { it.description }}"
        )
    }
    put(JVMConfigurationKeys.ASSERTIONS_MODE, assertionsMode ?: JVMAssertionsMode.DEFAULT)

    put(JVMConfigurationKeys.USE_TYPE_TABLE, arguments.useTypeTable)
    put(JVMConfigurationKeys.USE_PSI_CLASS_FILES_READING, arguments.useOldClassFilesReading)
    arguments.useFastJarFileSystem?.let { put(JVMConfigurationKeys.USE_FAST_JAR_FILE_SYSTEM, it) }

    if (arguments.useOldClassFilesReading) {
        this.reportInfo("Using the old java class files reading implementation")
    }

    put(CLIConfigurationKeys.ALLOW_KOTLIN_PACKAGE, arguments.allowKotlinPackage)
    put(JVMConfigurationKeys.USE_OLD_INLINE_CLASSES_MANGLING_SCHEME, arguments.useOldInlineClassesManglingScheme)
    put(JVMConfigurationKeys.ENABLE_JVM_PREVIEW, arguments.enableJvmPreview)

    if (arguments.enableJvmPreview) {
        this.reportInfo("Using preview Java language features")
    }

    val nThreadsRaw = parseBackendThreads(arguments.backendThreads)
    val nThreads = if (nThreadsRaw == 0) Runtime.getRuntime().availableProcessors() else nThreadsRaw
    if (nThreads > 1) {
        this.reportLog("Running backend in parallel with $nThreads threads")
    }
    put(CommonConfigurationKeys.PARALLEL_BACKEND_THREADS, nThreads)
}

private fun CompilerConfiguration.parseBackendThreads(stringValue: String): Int {
    val value = stringValue.toIntOrNull()
    if (value == null) {
        this.report(
            COMPILER_ARGUMENTS_ERROR,
            "Cannot parse -Xbackend-threads value: \"$stringValue\". Please use an integer number"
        )
        return 1
    }
    if (value < 0) {
        this.report(
            COMPILER_ARGUMENTS_ERROR,
            "-Xbackend-threads value cannot be negative"
        )
        return 1
    }
    return value
}
