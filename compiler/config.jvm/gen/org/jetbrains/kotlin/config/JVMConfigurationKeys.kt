/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("IncorrectFormatting", "unused")

package org.jetbrains.kotlin.config

/*
 * This file was generated automatically
 * DO NOT MODIFY IT MANUALLY
 */

import java.io.File
import org.jetbrains.kotlin.incremental.components.ICJvmCommonMetadataTracker
import org.jetbrains.kotlin.load.kotlin.incremental.components.IncrementalCompilationComponents
import org.jetbrains.kotlin.modules.Module

object JVMConfigurationKeys {
    @JvmField
    val OUTPUT_DIRECTORY: CompilerConfigurationKey<File> = CompilerConfigurationKey.create<File>("OUTPUT_DIRECTORY")

    @JvmField
    val OUTPUT_JAR: CompilerConfigurationKey<File> = CompilerConfigurationKey.create<File>("OUTPUT_JAR")

    // Include runtime to the resulting .jar file.
    @JvmField
    val INCLUDE_RUNTIME: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("INCLUDE_RUNTIME")

    @JvmField
    val JDK_HOME: CompilerConfigurationKey<File> = CompilerConfigurationKey.create<File>("JDK_HOME")

    @JvmField
    val NO_JDK: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_JDK")

    @JvmField
    val DISABLE_STANDARD_SCRIPT_DEFINITION: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("DISABLE_STANDARD_SCRIPT_DEFINITION")

    @JvmField
    val DISABLE_CALL_ASSERTIONS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("DISABLE_CALL_ASSERTIONS")

    @JvmField
    val DISABLE_RECEIVER_ASSERTIONS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("DISABLE_RECEIVER_ASSERTIONS")

    @JvmField
    val DISABLE_PARAM_ASSERTIONS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("DISABLE_PARAM_ASSERTIONS")

    @JvmField
    val ASSERTIONS_MODE: CompilerConfigurationKey<JVMAssertionsMode> = CompilerConfigurationKey.create<JVMAssertionsMode>("ASSERTIONS_MODE")

    @JvmField
    val DISABLE_OPTIMIZATION: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("DISABLE_OPTIMIZATION")

    @JvmField
    val USE_TYPE_TABLE: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("USE_TYPE_TABLE")

    @JvmField
    val JVM_TARGET: CompilerConfigurationKey<JvmTarget> = CompilerConfigurationKey.create<JvmTarget>("JVM_TARGET")

    @JvmField
    val PARAMETERS_METADATA: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("PARAMETERS_METADATA")

    @JvmField
    val INCREMENTAL_COMPILATION_COMPONENTS: CompilerConfigurationKey<IncrementalCompilationComponents> = CompilerConfigurationKey.create<IncrementalCompilationComponents>("INCREMENTAL_COMPILATION_COMPONENTS")

    @JvmField
    val MODULE_XML_FILE: CompilerConfigurationKey<File> = CompilerConfigurationKey.create<File>("MODULE_XML_FILE")

    @JvmField
    val MODULES: CompilerConfigurationKey<List<Module>> = CompilerConfigurationKey.create<List<Module>>("MODULES")

    @JvmField
    val FRIEND_PATHS: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("FRIEND_PATHS")

    // Use a slower, PSI-based, class files reading implementation.
    @JvmField
    val USE_PSI_CLASS_FILES_READING: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("USE_PSI_CLASS_FILES_READING")

    @JvmField
    val USE_FAST_JAR_FILE_SYSTEM: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("USE_FAST_JAR_FILE_SYSTEM")

    @JvmField
    val ADDITIONAL_JAVA_MODULES: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("ADDITIONAL_JAVA_MODULES")

    @JvmField
    val ADDITIONAL_JAVA_MODULE_READS: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("ADDITIONAL_JAVA_MODULE_READS")

    @JvmField
    val ADDITIONAL_JAVA_MODULE_EXPORTS: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("ADDITIONAL_JAVA_MODULE_EXPORTS")

    @JvmField
    val JAVA_MODULE_PATCHES: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("JAVA_MODULE_PATCHES")

    @JvmField
    val EMIT_JVM_TYPE_ANNOTATIONS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("EMIT_JVM_TYPE_ANNOTATIONS")

    @JvmField
    val STRING_CONCAT: CompilerConfigurationKey<JvmStringConcat> = CompilerConfigurationKey.create<JvmStringConcat>("STRING_CONCAT")

    @JvmField
    val JDK_RELEASE: CompilerConfigurationKey<Int> = CompilerConfigurationKey.create<Int>("JDK_RELEASE")

    @JvmField
    val SAM_CONVERSIONS: CompilerConfigurationKey<JvmClosureGenerationScheme> = CompilerConfigurationKey.create<JvmClosureGenerationScheme>("SAM_CONVERSIONS")

    @JvmField
    val LAMBDAS: CompilerConfigurationKey<JvmClosureGenerationScheme> = CompilerConfigurationKey.create<JvmClosureGenerationScheme>("LAMBDAS")

    // ABI stability of class files produced by JVM IR and/or FIR.
    @JvmField
    val ABI_STABILITY: CompilerConfigurationKey<JvmAbiStability> = CompilerConfigurationKey.create<JvmAbiStability>("ABI_STABILITY")

    @JvmField
    val NO_RESET_JAR_TIMESTAMPS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_RESET_JAR_TIMESTAMPS")

    // Use pre-1.4 exception types in null checks instead of java.lang.NPE.
    @JvmField
    val NO_UNIFIED_NULL_CHECKS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_UNIFIED_NULL_CHECKS")

    // Do not generate @kotlin.jvm.internal.SourceDebugExtension annotation on a class with the copy of SMAP.
    @JvmField
    val NO_SOURCE_DEBUG_EXTENSION: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_SOURCE_DEBUG_EXTENSION")

    // Use old, 1.4 version of inline classes mangling scheme.
    @JvmField
    val USE_OLD_INLINE_CLASSES_MANGLING_SCHEME: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("USE_OLD_INLINE_CLASSES_MANGLING_SCHEME")

    @JvmField
    val ENABLE_JVM_PREVIEW: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("ENABLE_JVM_PREVIEW")

    // Don't automatically include kotlin-reflect.jar into the output if the output is a jar.
    @JvmField
    val NO_REFLECT: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_REFLECT")

    // Don't automatically include the Kotlin/JVM stdlib and kotlin-reflect into the classpath.
    @JvmField
    val NO_STDLIB: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_STDLIB")

    @JvmField
    val VALIDATE_BYTECODE: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("VALIDATE_BYTECODE")

    // Mark compiled generated code in coroutines.
    @JvmField
    val ENHANCED_COROUTINES_DEBUGGING: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("ENHANCED_COROUTINES_DEBUGGING")

    // Do not generate Java 1.8+ targets for Kotlin annotation classes.
    @JvmField
    val NO_NEW_JAVA_ANNOTATION_TARGETS: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("NO_NEW_JAVA_ANNOTATION_TARGETS")

    // Enable internal mode which causes FIR2IR to skip function bodies, used in KAPT.
    @JvmField
    val SKIP_BODIES: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("SKIP_BODIES")

    // Expression to evaluate in script mode.
    @JvmField
    val EXPRESSION_TO_EVALUATE: CompilerConfigurationKey<String> = CompilerConfigurationKey.create<String>("EXPRESSION_TO_EVALUATE")

    // Specifies generation scheme for type-checking 'when' expressions.
    @JvmField
    val WHEN_GENERATION_SCHEME: CompilerConfigurationKey<JvmWhenGenerationScheme> = CompilerConfigurationKey.create<JvmWhenGenerationScheme>("WHEN_GENERATION_SCHEME")

    // Annotations fqNames that shall be skipped while copying the annotations from the target to the bridge functions.
    @JvmField
    val IGNORED_ANNOTATIONS_FOR_BRIDGES: CompilerConfigurationKey<List<String>> = CompilerConfigurationKey.create<List<String>>("IGNORED_ANNOTATIONS_FOR_BRIDGES")

    // Tracks generated in-module common metadata for KMP JVM IC
    @JvmField
    val IC_COMMON_METADATA_TRACKER: CompilerConfigurationKey<ICJvmCommonMetadataTracker> = CompilerConfigurationKey.create<ICJvmCommonMetadataTracker>("IC_COMMON_METADATA_TRACKER")

    // Use fragment metadata found on the compilation classpath to perform incremental compilation
    @JvmField
    val USE_METADATA_ON_INCREMENTAL_CLASSPATH: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("USE_METADATA_ON_INCREMENTAL_CLASSPATH")

    // Use java-direct as frontend Java facade
    @JvmField
    val USE_JAVA_DIRECT: CompilerConfigurationKey<Boolean> = CompilerConfigurationKey.create<Boolean>("USE_JAVA_DIRECT")

}

var CompilerConfiguration.outputDirectory: File?
    get() = get(JVMConfigurationKeys.OUTPUT_DIRECTORY)
    set(value) { put(JVMConfigurationKeys.OUTPUT_DIRECTORY, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.outputJar: File?
    get() = get(JVMConfigurationKeys.OUTPUT_JAR)
    set(value) { put(JVMConfigurationKeys.OUTPUT_JAR, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.includeRuntime: Boolean
    get() = getBoolean(JVMConfigurationKeys.INCLUDE_RUNTIME)
    set(value) { put(JVMConfigurationKeys.INCLUDE_RUNTIME, value) }

var CompilerConfiguration.jdkHome: File?
    get() = get(JVMConfigurationKeys.JDK_HOME)
    set(value) { put(JVMConfigurationKeys.JDK_HOME, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.noJdk: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_JDK)
    set(value) { put(JVMConfigurationKeys.NO_JDK, value) }

var CompilerConfiguration.disableStandardScriptDefinition: Boolean
    get() = getBoolean(JVMConfigurationKeys.DISABLE_STANDARD_SCRIPT_DEFINITION)
    set(value) { put(JVMConfigurationKeys.DISABLE_STANDARD_SCRIPT_DEFINITION, value) }

var CompilerConfiguration.disableCallAssertions: Boolean
    get() = getBoolean(JVMConfigurationKeys.DISABLE_CALL_ASSERTIONS)
    set(value) { put(JVMConfigurationKeys.DISABLE_CALL_ASSERTIONS, value) }

var CompilerConfiguration.disableReceiverAssertions: Boolean
    get() = getBoolean(JVMConfigurationKeys.DISABLE_RECEIVER_ASSERTIONS)
    set(value) { put(JVMConfigurationKeys.DISABLE_RECEIVER_ASSERTIONS, value) }

var CompilerConfiguration.disableParamAssertions: Boolean
    get() = getBoolean(JVMConfigurationKeys.DISABLE_PARAM_ASSERTIONS)
    set(value) { put(JVMConfigurationKeys.DISABLE_PARAM_ASSERTIONS, value) }

var CompilerConfiguration.assertionsMode: JVMAssertionsMode?
    get() = get(JVMConfigurationKeys.ASSERTIONS_MODE)
    set(value) { put(JVMConfigurationKeys.ASSERTIONS_MODE, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.disableOptimization: Boolean
    get() = getBoolean(JVMConfigurationKeys.DISABLE_OPTIMIZATION)
    set(value) { put(JVMConfigurationKeys.DISABLE_OPTIMIZATION, value) }

var CompilerConfiguration.useTypeTable: Boolean
    get() = getBoolean(JVMConfigurationKeys.USE_TYPE_TABLE)
    set(value) { put(JVMConfigurationKeys.USE_TYPE_TABLE, value) }

var CompilerConfiguration.jvmTarget: JvmTarget?
    get() = get(JVMConfigurationKeys.JVM_TARGET)
    set(value) { put(JVMConfigurationKeys.JVM_TARGET, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.parametersMetadata: Boolean
    get() = getBoolean(JVMConfigurationKeys.PARAMETERS_METADATA)
    set(value) { put(JVMConfigurationKeys.PARAMETERS_METADATA, value) }

var CompilerConfiguration.incrementalCompilationComponents: IncrementalCompilationComponents?
    get() = get(JVMConfigurationKeys.INCREMENTAL_COMPILATION_COMPONENTS)
    set(value) { putIfNotNull(JVMConfigurationKeys.INCREMENTAL_COMPILATION_COMPONENTS, value) }

var CompilerConfiguration.moduleXmlFile: File?
    get() = get(JVMConfigurationKeys.MODULE_XML_FILE)
    set(value) { put(JVMConfigurationKeys.MODULE_XML_FILE, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.modules: List<Module>
    get() = getList(JVMConfigurationKeys.MODULES)
    set(value) { put(JVMConfigurationKeys.MODULES, value) }

var CompilerConfiguration.friendPaths: List<String>
    get() = getList(JVMConfigurationKeys.FRIEND_PATHS)
    set(value) { put(JVMConfigurationKeys.FRIEND_PATHS, value) }

var CompilerConfiguration.usePsiClassFilesReading: Boolean
    get() = getBoolean(JVMConfigurationKeys.USE_PSI_CLASS_FILES_READING)
    set(value) { put(JVMConfigurationKeys.USE_PSI_CLASS_FILES_READING, value) }

var CompilerConfiguration.useFastJarFileSystem: Boolean
    get() = get(JVMConfigurationKeys.USE_FAST_JAR_FILE_SYSTEM, true)
    set(value) { put(JVMConfigurationKeys.USE_FAST_JAR_FILE_SYSTEM, value) }

var CompilerConfiguration.additionalJavaModules: List<String>
    get() = getList(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES)
    set(value) { put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, value) }

var CompilerConfiguration.additionalJavaModuleReads: List<String>
    get() = getList(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULE_READS)
    set(value) { put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULE_READS, value) }

var CompilerConfiguration.additionalJavaModuleExports: List<String>
    get() = getList(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULE_EXPORTS)
    set(value) { put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULE_EXPORTS, value) }

var CompilerConfiguration.javaModulePatches: List<String>
    get() = getList(JVMConfigurationKeys.JAVA_MODULE_PATCHES)
    set(value) { put(JVMConfigurationKeys.JAVA_MODULE_PATCHES, value) }

var CompilerConfiguration.emitJvmTypeAnnotations: Boolean
    get() = getBoolean(JVMConfigurationKeys.EMIT_JVM_TYPE_ANNOTATIONS)
    set(value) { put(JVMConfigurationKeys.EMIT_JVM_TYPE_ANNOTATIONS, value) }

var CompilerConfiguration.stringConcat: JvmStringConcat?
    get() = get(JVMConfigurationKeys.STRING_CONCAT)
    set(value) { put(JVMConfigurationKeys.STRING_CONCAT, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.jdkRelease: Int?
    get() = get(JVMConfigurationKeys.JDK_RELEASE)
    set(value) { put(JVMConfigurationKeys.JDK_RELEASE, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.samConversions: JvmClosureGenerationScheme?
    get() = get(JVMConfigurationKeys.SAM_CONVERSIONS)
    set(value) { put(JVMConfigurationKeys.SAM_CONVERSIONS, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.lambdas: JvmClosureGenerationScheme?
    get() = get(JVMConfigurationKeys.LAMBDAS)
    set(value) { put(JVMConfigurationKeys.LAMBDAS, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.abiStability: JvmAbiStability?
    get() = get(JVMConfigurationKeys.ABI_STABILITY)
    set(value) { put(JVMConfigurationKeys.ABI_STABILITY, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.noResetJarTimestamps: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_RESET_JAR_TIMESTAMPS)
    set(value) { put(JVMConfigurationKeys.NO_RESET_JAR_TIMESTAMPS, value) }

var CompilerConfiguration.noUnifiedNullChecks: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_UNIFIED_NULL_CHECKS)
    set(value) { put(JVMConfigurationKeys.NO_UNIFIED_NULL_CHECKS, value) }

var CompilerConfiguration.noSourceDebugExtension: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_SOURCE_DEBUG_EXTENSION)
    set(value) { put(JVMConfigurationKeys.NO_SOURCE_DEBUG_EXTENSION, value) }

var CompilerConfiguration.useOldInlineClassesManglingScheme: Boolean
    get() = getBoolean(JVMConfigurationKeys.USE_OLD_INLINE_CLASSES_MANGLING_SCHEME)
    set(value) { put(JVMConfigurationKeys.USE_OLD_INLINE_CLASSES_MANGLING_SCHEME, value) }

var CompilerConfiguration.enableJvmPreview: Boolean
    get() = getBoolean(JVMConfigurationKeys.ENABLE_JVM_PREVIEW)
    set(value) { put(JVMConfigurationKeys.ENABLE_JVM_PREVIEW, value) }

var CompilerConfiguration.noReflect: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_REFLECT)
    set(value) { put(JVMConfigurationKeys.NO_REFLECT, value) }

var CompilerConfiguration.noStdlib: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_STDLIB)
    set(value) { put(JVMConfigurationKeys.NO_STDLIB, value) }

var CompilerConfiguration.validateBytecode: Boolean
    get() = getBoolean(JVMConfigurationKeys.VALIDATE_BYTECODE)
    set(value) { put(JVMConfigurationKeys.VALIDATE_BYTECODE, value) }

var CompilerConfiguration.enhancedCoroutinesDebugging: Boolean
    get() = getBoolean(JVMConfigurationKeys.ENHANCED_COROUTINES_DEBUGGING)
    set(value) { put(JVMConfigurationKeys.ENHANCED_COROUTINES_DEBUGGING, value) }

var CompilerConfiguration.noNewJavaAnnotationTargets: Boolean
    get() = getBoolean(JVMConfigurationKeys.NO_NEW_JAVA_ANNOTATION_TARGETS)
    set(value) { put(JVMConfigurationKeys.NO_NEW_JAVA_ANNOTATION_TARGETS, value) }

var CompilerConfiguration.skipBodies: Boolean
    get() = getBoolean(JVMConfigurationKeys.SKIP_BODIES)
    set(value) { put(JVMConfigurationKeys.SKIP_BODIES, value) }

var CompilerConfiguration.expressionToEvaluate: String?
    get() = get(JVMConfigurationKeys.EXPRESSION_TO_EVALUATE)
    set(value) { putIfNotNull(JVMConfigurationKeys.EXPRESSION_TO_EVALUATE, value) }

var CompilerConfiguration.whenGenerationScheme: JvmWhenGenerationScheme?
    get() = get(JVMConfigurationKeys.WHEN_GENERATION_SCHEME)
    set(value) { put(JVMConfigurationKeys.WHEN_GENERATION_SCHEME, requireNotNull(value) { "nullable values are not allowed" }) }

var CompilerConfiguration.ignoredAnnotationsForBridges: List<String>
    get() = getList(JVMConfigurationKeys.IGNORED_ANNOTATIONS_FOR_BRIDGES)
    set(value) { put(JVMConfigurationKeys.IGNORED_ANNOTATIONS_FOR_BRIDGES, value) }

var CompilerConfiguration.icCommonMetadataTracker: ICJvmCommonMetadataTracker?
    get() = get(JVMConfigurationKeys.IC_COMMON_METADATA_TRACKER)
    set(value) { putIfNotNull(JVMConfigurationKeys.IC_COMMON_METADATA_TRACKER, value) }

var CompilerConfiguration.useMetadataOnIncrementalClasspath: Boolean
    get() = getBoolean(JVMConfigurationKeys.USE_METADATA_ON_INCREMENTAL_CLASSPATH)
    set(value) { put(JVMConfigurationKeys.USE_METADATA_ON_INCREMENTAL_CLASSPATH, value) }

var CompilerConfiguration.useJavaDirect: Boolean
    get() = get(JVMConfigurationKeys.USE_JAVA_DIRECT, true)
    set(value) { put(JVMConfigurationKeys.USE_JAVA_DIRECT, value) }

