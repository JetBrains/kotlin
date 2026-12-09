/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.services.configuration

import com.intellij.psi.PsiJavaModule.MODULE_INFO_FILE
import com.intellij.util.currentJavaVersion
import com.intellij.util.lang.JavaVersion
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.moduleChunk
import org.jetbrains.kotlin.cli.common.modules.ModuleBuilder
import org.jetbrains.kotlin.cli.common.modules.ModuleChunk
import org.jetbrains.kotlin.cli.jvm.addModularRootIfNotNull
import org.jetbrains.kotlin.cli.jvm.config.*
import org.jetbrains.kotlin.cli.jvm.configureJavaModuleInfoSourceReader
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmLoweringsPipelinePhase
import org.jetbrains.kotlin.codegen.ClassBuilderFactories
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaseSet
import org.jetbrains.kotlin.platform.jvm.isJvm
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.MockLibraryUtil.compileJavaFilesLibraryToJar
import org.jetbrains.kotlin.test.TestJdkKind
import org.jetbrains.kotlin.test.backend.handlers.PhasedIrDumpHandler
import org.jetbrains.kotlin.test.cli.CliDirectives
import org.jetbrains.kotlin.test.cli.CliDirectives.ADDITIONAL_JAVA_MODULES
import org.jetbrains.kotlin.test.cli.CliDirectives.FORCE_COMPILE_AS_JAVA_MODULE
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.FIR_PARSER
import org.jetbrains.kotlin.test.directives.ForeignAnnotationsDirectives.ENABLE_FOREIGN_ANNOTATIONS
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.ASSERTIONS_MODE
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.DISABLE_OPTIMIZATION
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.ENHANCED_COROUTINES_DEBUGGING
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.IGNORED_ANNOTATIONS_FOR_BRIDGES
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.JDK_KIND
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.JVM_TARGET
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.LAMBDAS
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.PROVIDE_JAVA_AS_BINARIES
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.SAM_CONVERSIONS
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.STRING_CONCAT
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.USE_OLD_INLINE_CLASSES_MANGLING_SCHEME
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.USE_PSI_CLASS_FILES_READING
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.USE_PSI_JAVA_FACADE
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.USE_VFS_JVM_DEPENDENCIES_INDEX
import org.jetbrains.kotlin.test.directives.JvmEnvironmentConfigurationDirectives.WHEN_EXPRESSIONS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.ALLOW_KOTLIN_PACKAGE
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.DISABLE_CALL_ASSERTIONS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.DISABLE_PARAM_ASSERTIONS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.EMIT_JVM_TYPE_ANNOTATIONS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.ENABLE_JVM_PREVIEW
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.JDK_RELEASE
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.NO_NEW_JAVA_ANNOTATION_TARGETS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.NO_UNIFIED_NULL_CHECKS
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.PARAMETERS_METADATA
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives.USE_TYPE_TABLE
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.directives.model.singleOrZeroValue
import org.jetbrains.kotlin.test.model.DependencyDescription
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.TestFile
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.*
import org.jetbrains.kotlin.test.services.jvm.compileKotlinToDiskAndGetOutputDir
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.test.util.joinToArrayString
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import java.io.File

open class JvmEnvironmentConfigurator(testServices: TestServices) : EnvironmentConfigurator(testServices) {
    companion object {
        val TEST_CONFIGURATION_KIND_KEY = CompilerConfigurationKey.create<ConfigurationKind>("TEST_CONFIGURATION_KIND_KEY")

        private val DEFAULT_JVM_TARGET_FROM_PROPERTY: String? = System.getProperty("kotlin.test.default.jvm.target")
        const val DEFAULT_JVM_VERSION_PROPERTY: String = "kotlin.test.default.jvm.version"
        val DEFAULT_JVM_VERSION_FROM_PROPERTY: String? = System.getProperty(DEFAULT_JVM_VERSION_PROPERTY)

        private const val JAVA_BINARIES_JAR_NAME = "java-binaries"

        /** Unless `USE_PSI_JAVA_FACADE` says otherwise, java-direct is used with every parser except the PSI one. */
        fun usesJavaDirect(moduleDirectives: RegisteredDirectives): Boolean {
            if (USE_PSI_JAVA_FACADE !in moduleDirectives) {
                return moduleDirectives.singleOrZeroValue(FIR_PARSER) != FirParser.Psi
            }
            val values = moduleDirectives[USE_PSI_JAVA_FACADE]
            check(values.isEmpty() || values == listOf("true") || values == listOf("false")) {
                "USE_PSI_JAVA_FACADE expects no value, true, or false, but got ${values.joinToString()}"
            }
            return values == listOf("false")
        }

        fun extractConfigurationKind(registeredDirectives: RegisteredDirectives): ConfigurationKind {
            val withStdlib = ConfigurationDirectives.WITH_STDLIB in registeredDirectives
            val withReflect = JvmEnvironmentConfigurationDirectives.WITH_REFLECT in registeredDirectives
            val noRuntime = JvmEnvironmentConfigurationDirectives.NO_RUNTIME in registeredDirectives
            if (noRuntime && withStdlib) {
                error("NO_RUNTIME and WITH_STDLIB can not be used together")
            }
            return when {
                withStdlib && !withReflect -> ConfigurationKind.NO_KOTLIN_REFLECT
                withStdlib || withReflect -> ConfigurationKind.ALL
                noRuntime -> ConfigurationKind.JDK_NO_RUNTIME
                else -> ConfigurationKind.JDK_ONLY
            }
        }

        fun extractJdkKind(registeredDirectives: RegisteredDirectives, default: TestJdkKind = TestJdkKind.MOCK_JDK): TestJdkKind {
            val fullJdkEnabled = JvmEnvironmentConfigurationDirectives.FULL_JDK in registeredDirectives
            val jdkKinds = registeredDirectives[JDK_KIND]

            if (fullJdkEnabled) {
                if (jdkKinds.isNotEmpty()) {
                    error("FULL_JDK and JDK_KIND can not be used together")
                }
                return TestJdkKind.FULL_JDK
            }

            return when (jdkKinds.size) {
                0 -> default
                1 -> jdkKinds.single()
                else -> error("Too many jdk kinds passed: ${jdkKinds.joinToArrayString()}")
            }
        }

        fun getLibraryFilesExceptRealRuntime(
            testServices: TestServices,
            configurationKind: ConfigurationKind,
            directives: RegisteredDirectives
        ): List<File> {
            val provider = testServices.standardLibrariesPathProvider
            val files = mutableListOf<File>()
            if (configurationKind.withRuntime) {
                files.add(provider.kotlinTestJarForTests())
            } else if (configurationKind.withMockRuntime) {
                files.add(provider.minimalRuntimeJarForTests())
                provider.scriptingCommonJarForTests()?.let(files::add)
            }
            if (configurationKind.withReflection) {
                files.add(provider.reflectJarForTests())
            }
            files.add(provider.getAnnotationsJar())

            if (JvmEnvironmentConfigurationDirectives.STDLIB_JDK8 in directives) {
                files.add(provider.runtimeJarForTestsWithJdk8())
            }
            return files
        }

        fun getJdkHome(jdkKindTestJdkKind: TestJdkKind): File? = when (jdkKindTestJdkKind) {
            TestJdkKind.MOCK_JDK -> null
            TestJdkKind.MODIFIED_MOCK_JDK -> null
            TestJdkKind.FULL_JDK_8 -> KtTestUtil.getJdk8Home()
            TestJdkKind.FULL_JDK_11 -> KtTestUtil.getJdk11Home()
            TestJdkKind.FULL_JDK_17 -> KtTestUtil.getJdk17Home()
            TestJdkKind.FULL_JDK_21 -> KtTestUtil.getJdk21Home()
            TestJdkKind.FULL_JDK_25 -> KtTestUtil.getJdk25Home()
            TestJdkKind.FULL_JDK_VALHALLA -> KtTestUtil.getJdkValhallaHome()
            TestJdkKind.FULL_JDK -> getJdkHomeFromProperty {
                runIf(currentJavaVersion() >= JavaVersion.compose(9)) { File(System.getProperty("java.home")) }
            }
        }

        inline fun getJdkHomeFromProperty(onNull: () -> File?): File? {
            return when (val version = DEFAULT_JVM_VERSION_FROM_PROPERTY) {
                "1.8" -> KtTestUtil.getJdk8Home()
                "11" -> KtTestUtil.getJdk11Home()
                "17" -> KtTestUtil.getJdk17Home()
                "21" -> KtTestUtil.getJdk21Home()
                null -> onNull()
                else -> error("Unknown JDK version: \"$DEFAULT_JVM_VERSION_PROPERTY=$version\". Only following versions are allowed: [1.8, 11, 17, 21]")
            }
        }

        fun getJdkClasspathRoot(jdkKind: TestJdkKind): File? = when (jdkKind) {
            TestJdkKind.MOCK_JDK -> KtTestUtil.findMockJdkRtJar()
            TestJdkKind.MODIFIED_MOCK_JDK -> KtTestUtil.findMockJdkRtModified()
            TestJdkKind.FULL_JDK_8 -> null
            TestJdkKind.FULL_JDK_11 -> null
            TestJdkKind.FULL_JDK_17 -> null
            TestJdkKind.FULL_JDK_21 -> null
            TestJdkKind.FULL_JDK_25 -> null
            TestJdkKind.FULL_JDK_VALHALLA -> null
            TestJdkKind.FULL_JDK -> null
        }

        fun getJavacReleaseOptions(jdkKind: TestJdkKind): List<String> {
            val release = jdkKind.release ?: return emptyList()
            return listOf("--release", release)
        }
    }

    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(JvmEnvironmentConfigurationDirectives, CliDirectives)

    override val additionalServices: List<ServiceRegistrationData>
        get() = listOf(service(::CompiledClassesManager))

    override fun DirectiveToConfigurationKeyExtractor.provideConfigurationKeys() {
        register(STRING_CONCAT, JVMConfigurationKeys.STRING_CONCAT)
        register(ASSERTIONS_MODE, JVMConfigurationKeys.ASSERTIONS_MODE)
        register(SAM_CONVERSIONS, JVMConfigurationKeys.SAM_CONVERSIONS)
        register(LAMBDAS, JVMConfigurationKeys.LAMBDAS)
        register(USE_OLD_INLINE_CLASSES_MANGLING_SCHEME, JVMConfigurationKeys.USE_OLD_INLINE_CLASSES_MANGLING_SCHEME)
        register(ENABLE_JVM_PREVIEW, JVMConfigurationKeys.ENABLE_JVM_PREVIEW)
        register(EMIT_JVM_TYPE_ANNOTATIONS, JVMConfigurationKeys.EMIT_JVM_TYPE_ANNOTATIONS)
        register(DISABLE_PARAM_ASSERTIONS, JVMConfigurationKeys.DISABLE_PARAM_ASSERTIONS)
        register(DISABLE_CALL_ASSERTIONS, JVMConfigurationKeys.DISABLE_CALL_ASSERTIONS)
        register(NO_UNIFIED_NULL_CHECKS, JVMConfigurationKeys.NO_UNIFIED_NULL_CHECKS)
        register(PARAMETERS_METADATA, JVMConfigurationKeys.PARAMETERS_METADATA)
        register(JVM_TARGET, JVMConfigurationKeys.JVM_TARGET)
        register(JDK_RELEASE, JVMConfigurationKeys.JDK_RELEASE)
        register(USE_TYPE_TABLE, JVMConfigurationKeys.USE_TYPE_TABLE)
        register(ENHANCED_COROUTINES_DEBUGGING, JVMConfigurationKeys.ENHANCED_COROUTINES_DEBUGGING)
        register(NO_NEW_JAVA_ANNOTATION_TARGETS, JVMConfigurationKeys.NO_NEW_JAVA_ANNOTATION_TARGETS)
        register(USE_PSI_CLASS_FILES_READING, JVMConfigurationKeys.USE_PSI_CLASS_FILES_READING)
        register(USE_VFS_JVM_DEPENDENCIES_INDEX, JVMConfigurationKeys.USE_NIO_JVM_DEPENDENCIES_INDEX, isInverted = true)
        register(ALLOW_KOTLIN_PACKAGE, CLIConfigurationKeys.ALLOW_KOTLIN_PACKAGE)
        register(DISABLE_OPTIMIZATION, JVMConfigurationKeys.DISABLE_OPTIMIZATION)
        register(WHEN_EXPRESSIONS, JVMConfigurationKeys.WHEN_GENERATION_SCHEME)
    }

    override fun configureCompilerConfiguration(configuration: CompilerConfiguration, module: TestModule) {
        if (!module.targetPlatform(testServices).isJvm()) return
        configureDefaultJvmTarget(configuration)
        val registeredDirectives = module.directives
        configuration.put(JVMConfigurationKeys.USE_JAVA_DIRECT, usesJavaDirect(registeredDirectives))
        configuration.configureJavaModuleInfoSourceReader()

        if (ConfigurationDirectives.WITH_KOTLIN_JVM_ANNOTATIONS in module.directives) {
            configuration.addJvmClasspathRoot(ForTestCompileRuntime.jvmAnnotationsForTests())
        }

        val jdkKind = extractJdkKind(registeredDirectives)
        getJdkHome(jdkKind)?.let { configuration.put(JVMConfigurationKeys.JDK_HOME, it) }
        getJdkClasspathRoot(jdkKind)?.let { configuration.addJvmClasspathRoot(it) }

        when (jdkKind) {
            TestJdkKind.MOCK_JDK, TestJdkKind.MODIFIED_MOCK_JDK -> {
                configuration.put(JVMConfigurationKeys.NO_JDK, true)
            }

            TestJdkKind.FULL_JDK_8 -> {}
            TestJdkKind.FULL_JDK_11 -> {}
            TestJdkKind.FULL_JDK_17 -> {}
            TestJdkKind.FULL_JDK_21 -> {}
            TestJdkKind.FULL_JDK_25 -> {}
            TestJdkKind.FULL_JDK_VALHALLA -> {}
            TestJdkKind.FULL_JDK -> {}
        }

        val configurationKind = extractConfigurationKind(registeredDirectives).also {
            configuration.put(TEST_CONFIGURATION_KIND_KEY, it)
        }

        if (configurationKind.withRuntime) {
            if (testServices.cliBasedFacadesEnabled) {
                val provider = testServices.standardLibrariesPathProvider
                val isJava9Module = module.isJava9Module
                configuration.addModularRootIfNotNull(isJava9Module, "kotlin.stdlib", provider.runtimeJarForTests())
                configuration.addModularRootIfNotNull(isJava9Module, "kotlin.scripting.common", provider.scriptingCommonJarForTests())
            } else {
                configuration.configureStandardLibs(
                    testServices.standardLibrariesPathProvider,
                    K2JVMCompilerArguments().also { it.noReflect = true }
                )
                testServices.standardLibrariesPathProvider.scriptingCommonJarForTests()?.let { configuration.addJvmClasspathRoot(it) }
            }
        }
        configuration.addJvmClasspathRoots(getLibraryFilesExceptRealRuntime(testServices, configurationKind, module.directives))

        if (CodegenTestDirectives.DUMP_IR_FOR_GIVEN_PHASES in module.directives) {
            configuration.putCustomPhaseConfigWithEnabledDump(module)
        }

        configuration.put(JVMConfigurationKeys.VALIDATE_BYTECODE, true)
        configuration.configureJdkClasspathRoots()

        configuration.registerModuleDependencies(module)

        if (ENABLE_FOREIGN_ANNOTATIONS in module.directives) {
            configuration.addJavaBinaryRootsByCompiledJavaModulesFromModuleDependencies(configurationKind, jdkKind, module)
        }

        if (IGNORED_ANNOTATIONS_FOR_BRIDGES in module.directives) {
            configuration.put(JVMConfigurationKeys.IGNORED_ANNOTATIONS_FOR_BRIDGES, module.directives[IGNORED_ANNOTATIONS_FOR_BRIDGES])
        }

        setupK2CliConfiguration(module, configuration)

        // `addSourcesForDependsOnClosure` compiles the Kotlin sources of the whole `dependsOn` closure in this
        // configuration, so its Java sources belong here too; java-direct sees only the configured Java source roots.
        val modulesWithJavaFiles = module.transitiveDependsOnDependencies(includeSelf = true, reverseOrder = true)
            .filter { it.javaFiles.isNotEmpty() }
        val javaFiles = modulesWithJavaFiles.flatMap { it.javaFiles }.ifEmpty { return }
        javaFiles.forEach { testServices.sourceFileProvider.getOrCreateRealFileForSourceFile(it) }
        val javaModuleInfoFiles = javaFiles.filter { it.name == MODULE_INFO_FILE }

        if (PROVIDE_JAVA_AS_BINARIES !in registeredDirectives) {
            if (javaModuleInfoFiles.isNotEmpty()) {
                configuration.addJavaSourceRootsByJavaModules(javaModuleInfoFiles)
            } else {
                for (moduleWithJavaFiles in modulesWithJavaFiles) {
                    configuration.addJavaSourceRoot(testServices.sourceFileProvider.getJavaSourceDirectoryForModule(moduleWithJavaFiles))
                }
            }

            // we add this as a part of the classpath only when Java files are being analyzed as sources,
            // so that relevant annotations & classes are resolved properly
            configuration.addJvmClasspathRoots(
                testServices.additionalClassPathForJavaCompilationOrAnalysis?.classPath?.map(::File).orEmpty()
            )
        } else {
            check(ENABLE_FOREIGN_ANNOTATIONS in module.directives) {
                "PROVIDE_JAVA_AS_BINARIES should be used only in combination with ENABLE_FOREIGN_ANNOTATIONS"
            }
            if (javaModuleInfoFiles.isNotEmpty()) {
                configuration.addJavaBinaryRootsByJavaModules(configurationKind, jdkKind, javaModuleInfoFiles)
            } else {
                val jvmClasspathRoots = configuration.jvmClasspathRoots.map { it.absolutePath }
                val additionalClassPath = testServices.additionalClassPathForJavaCompilationOrAnalysis?.classPath.orEmpty()
                configuration.addJvmClasspathRoot(
                    compileJavaFilesLibraryToJar(
                        testServices.sourceFileProvider.getJavaSourceDirectoryForModule(module).path,
                        "${module.name}-$JAVA_BINARIES_JAR_NAME",
                        extraJavacOptions = getJavacReleaseOptions(jdkKind),
                        extraClasspath = jvmClasspathRoots + additionalClassPath,
                    )
                )
            }
        }
    }

    private fun setupK2CliConfiguration(
        module: TestModule,
        configuration: CompilerConfiguration,
    ) {
        if (!testServices.cliBasedFacadesEnabled) return
        val outputDir = testServices.compiledClassesManager.getOutputDirForModule(module)
        configuration.moduleChunk = ModuleChunk(
            listOf(
                ModuleBuilder(
                    name = module.name,
                    outputDir = outputDir.canonicalPath,
                    type = "test-module",
                )
            )
        )
        configuration.outputDirectory = outputDir
        configuration.put(JvmLoweringsPipelinePhase.customClassBuilderFactory, ClassBuilderFactories.TEST)

        configuration.addSourcesForDependsOnClosure(module, testServices)
    }

    private fun CompilerConfiguration.addJavaSourceRootsByJavaModules(
        javaModuleInfoFiles: List<TestFile>
    ) {
        for (javaModuleInfoFile in javaModuleInfoFiles) {
            val javaModuleDir = testServices.sourceFileProvider.getOrCreateRealFileForSourceFile(javaModuleInfoFile).parentFile
            addJavaSourceRoot(javaModuleDir)
        }
    }

    private fun CompilerConfiguration.addJavaBinaryRootsByJavaModules(
        configurationKind: ConfigurationKind,
        jdkKind: TestJdkKind,
        javaModuleInfoFiles: List<TestFile>
    ) {
        val classPath = jvmClasspathRoots.map(File::getAbsolutePath)
        val modulePath = buildList {
            addAll(jvmModularRoots.map(File::getAbsolutePath))
            if (configurationKind.withRuntime) {
                add(testServices.standardLibrariesPathProvider.runtimeJarForTests().path)
            }
        }
        for (javaModuleInfoFile in javaModuleInfoFiles) {
            val javaModuleDir = testServices.sourceFileProvider.getOrCreateRealFileForSourceFile(javaModuleInfoFile).parentFile
            val javaModuleName = javaModuleInfoFile.relativePath.substringBefore('/')
            val javaModuleBinary = compileJavaFilesLibraryToJar(
                javaModuleDir.path,
                "$javaModuleName-$JAVA_BINARIES_JAR_NAME",
                extraJavacOptions = getJavacReleaseOptions(jdkKind),
                extraClasspath = classPath,
                extraModulepath = modulePath,
            )
            addModularRootIfNotNull(isModularJava = true, javaModuleName, javaModuleBinary)
        }
    }

    private fun CompilerConfiguration.addJavaBinaryRootsByCompiledJavaModulesFromModuleDependencies(
        configurationKind: ConfigurationKind,
        jdkKind: TestJdkKind,
        module: TestModule
    ) {
        val moduleDependencies = module.allDependencies.map { it.dependencyModule }
        val javaModuleInfoFilesFromModuleDependencies = moduleDependencies.mapNotNull { moduleDependency ->
            moduleDependency.javaFiles.singleOrNull { javaFile -> javaFile.name == MODULE_INFO_FILE }
        }
        addJavaBinaryRootsByJavaModules(configurationKind, jdkKind, javaModuleInfoFilesFromModuleDependencies)
    }

    private fun configureDefaultJvmTarget(configuration: CompilerConfiguration) {
        if (DEFAULT_JVM_TARGET_FROM_PROPERTY == null) return
        val customDefaultTarget = JvmTarget.fromString(DEFAULT_JVM_TARGET_FROM_PROPERTY)
            ?: error("Can't construct JvmTarget for $DEFAULT_JVM_TARGET_FROM_PROPERTY")
        val originalTarget = configuration[JVMConfigurationKeys.JVM_TARGET]
        if (originalTarget == null || customDefaultTarget.majorVersion > originalTarget.majorVersion) {
            // It's not safe to substitute target in general
            // because it can affect generated bytecode and original behaviour should be tested somehow.
            // Original behaviour testing is performed by
            //
            //      codegenTest(target = 6, jvm = "Last", jdk = mostRecentJdk)
            //      codegenTest(target = 8, jvm = "Last", jdk = mostRecentJdk)
            //
            // in compiler/tests-different-jdk/build.gradle.kts
            configuration.put(JVMConfigurationKeys.JVM_TARGET, customDefaultTarget)
        }
    }

    private fun CompilerConfiguration.putCustomPhaseConfigWithEnabledDump(module: TestModule) {
        val dumpDirectory = testServices.getOrCreateTempDirectory(PhasedIrDumpHandler.DUMPED_IR_FOLDER_NAME)
        val phases = module.directives[CodegenTestDirectives.DUMP_IR_FOR_GIVEN_PHASES]
        if (phases.isNotEmpty()) {
            phaseConfig = PhaseConfig(
                toDumpStateBefore = if (phases.contains("ALL_BEFORE") || phases.contains("ALL")) PhaseSet.All else PhaseSet.Enum(phases.toSet()),
                toDumpStateAfter = if (phases.contains("ALL_AFTER") || phases.contains("ALL")) PhaseSet.All else PhaseSet.Enum(phases.toSet()),
                dumpToDirectory = dumpDirectory.absolutePath
            )
        }
    }

    private val TestModule.isJava9Module: Boolean
        get() = files.any(TestFile::isModuleInfoJavaFile) || FORCE_COMPILE_AS_JAVA_MODULE in directives

    private fun CompilerConfiguration.registerModuleDependencies(module: TestModule) {
        val isJava9Module = module.isJava9Module
        for (dependency in module.allDependencies.filter { it.kind == DependencyKind.Binary }.toFileList()) {
            if (isJava9Module) {
                add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(dependency))
            }
            if (FORCE_COMPILE_AS_JAVA_MODULE !in module.directives) {
                addJvmClasspathRoot(dependency)
            }
        }

        val binaryFriends = module.friendDependencies.filter { it.kind == DependencyKind.Binary }
        if (binaryFriends.isNotEmpty()) {
            put(JVMConfigurationKeys.FRIEND_PATHS, binaryFriends.toFileList().map { it.absolutePath })
        }
        addAll(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, module.directives[ADDITIONAL_JAVA_MODULES])
    }

    private fun List<DependencyDescription>.toFileList(): List<File> = this.flatMap(::convertDependencyToFileList)

    protected open fun convertDependencyToFileList(dependency: DependencyDescription): List<File> {
        val friendModule = dependency.dependencyModule
        return listOf(testServices.compiledClassesManager.compileKotlinToDiskAndGetOutputDir(friendModule, classFileFactory = null))
    }
}

// This should be used as a classpath entries when Java classes are being compiled/analyzed to become a binary/source dependencies of kt-files
// But in case the Java files are compiled it should not belong to the classpath of the module where test kt-files belong.
// Currently, it's used for jsr305.jar, for which it's necessary to make sure that once some library uses the annotation from that jar,
// we still don't need the jar itself when using the library to read the annotations.
// (as they have been written to the class-files as fully-qualified names)
class AdditionalClassPathForJavaCompilationOrAnalysis(val classPath: List<String>) : TestService

val TestServices.additionalClassPathForJavaCompilationOrAnalysis by TestServices.nullableTestServiceAccessor<AdditionalClassPathForJavaCompilationOrAnalysis>()

class JvmEnvironmentConfiguratorForSeparateKmpCompilation(
    testServices: TestServices
) : DelegatingEnvironmentConfiguratorForSeparateKmpCompilation(testServices, ::JvmEnvironmentConfigurator) {
    override fun shouldApply(module: TestModule): Boolean {
        return module.isLeafModuleInMppGraph(testServices)
    }
}
