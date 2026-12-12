/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.jps.targets

import com.intellij.util.containers.FileCollectionFactory
import com.intellij.util.io.URLUtil
import com.intellij.util.xmlb.XmlSerializerUtil
import org.jetbrains.jps.ModuleChunk
import org.jetbrains.jps.ProjectPaths
import org.jetbrains.jps.builders.java.JavaBuilderUtil
import org.jetbrains.jps.builders.java.dependencyView.Callbacks
import org.jetbrains.jps.builders.java.dependencyView.Callbacks.Backend
import org.jetbrains.jps.builders.storage.BuildDataPaths
import org.jetbrains.jps.incremental.*
import org.jetbrains.jps.model.java.JpsJavaExtensionService
import org.jetbrains.jps.model.module.JpsSdkDependency
import org.jetbrains.jps.service.JpsServiceManager
import org.jetbrains.kotlin.build.GeneratedFile
import org.jetbrains.kotlin.build.GeneratedJvmClass
import org.jetbrains.kotlin.build.JvmBuildMetaInfo
import org.jetbrains.kotlin.build.JvmSourceRoot
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.compilerRunner.JpsCompilerEnvironment
import org.jetbrains.kotlin.compilerRunner.JpsKotlinCompilerRunner
import org.jetbrains.kotlin.compilerRunner.mergeBeans
import org.jetbrains.kotlin.compilerRunner.btapi.JpsBtaCompilerRunner
import org.jetbrains.kotlin.compilerRunner.btapi.JpsBtaJvmCompilationRequest
import org.jetbrains.kotlin.compilerRunner.btapi.JpsBtaToolchainLoader.GENERATE_COMPILER_REF_INDEX_PROPERTY
import org.jetbrains.kotlin.compilerRunner.btapi.JpsBtaToolchainLoader.useBuildToolsApi
import org.jetbrains.kotlin.config.IncrementalCompilation
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.incremental.*
import org.jetbrains.kotlin.incremental.components.*
import org.jetbrains.kotlin.jps.build.KotlinBuilder
import org.jetbrains.kotlin.jps.build.KotlinCompileContext
import org.jetbrains.kotlin.jps.build.KotlinDirtySourceFilesHolder
import org.jetbrains.kotlin.jps.incremental.JpsIncrementalCache
import org.jetbrains.kotlin.jps.incremental.JpsIncrementalJvmCache
import org.jetbrains.kotlin.jps.model.k2JvmCompilerArguments
import org.jetbrains.kotlin.jps.model.kotlinCompilerSettings
import org.jetbrains.kotlin.jps.statistic.JpsBuilderMetricReporter
import org.jetbrains.kotlin.jps.targets.impl.LookupUsageRegistrar
import org.jetbrains.kotlin.load.kotlin.incremental.components.IncrementalCache
import org.jetbrains.kotlin.load.kotlin.incremental.components.IncrementalCompilationComponents
import org.jetbrains.kotlin.modules.KotlinModuleXmlBuilder
import org.jetbrains.kotlin.modules.TargetId
import org.jetbrains.kotlin.utils.FileUtilKt
import org.jetbrains.kotlin.utils.StringUtilsKt
import org.jetbrains.kotlin.utils.keysToMap
import org.jetbrains.org.objectweb.asm.ClassReader
import java.io.File
import java.io.IOException
import java.lang.module.ModuleFinder
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths

private const val JVM_BUILD_META_INFO_FILE_NAME = "jvm-build-meta-info.txt"

class KotlinJvmModuleBuildTarget(kotlinContext: KotlinCompileContext, jpsModuleBuildTarget: ModuleBuildTarget) :
    KotlinModuleBuildTarget<JvmBuildMetaInfo>(kotlinContext, jpsModuleBuildTarget) {

    override val isIncrementalCompilationEnabled: Boolean
        get() = IncrementalCompilation.isEnabledForJvm()

    override fun createCacheStorage(paths: BuildDataPaths) =
        JpsIncrementalJvmCache(jpsModuleBuildTarget, paths, kotlinContext.icContext)

    override val compilerArgumentsFileName
        get() = JVM_BUILD_META_INFO_FILE_NAME

    override val buildMetaInfo: JvmBuildMetaInfo
        get() = JvmBuildMetaInfo()

    override val targetId: TargetId
        get() {
            val moduleName = module.k2JvmCompilerArguments.moduleName
            return if (moduleName != null) TargetId(moduleName, jpsModuleBuildTarget.targetType.typeId)
            else super.targetId
        }

    override fun makeServices(
        builder: Services.Builder,
        incrementalCaches: Map<KotlinModuleBuildTarget<*>, JpsIncrementalCache>,
        lookupTracker: LookupTracker,
        expectActualTracker: ExpectActualTracker,
        inlineConstTracker: InlineConstTracker,
        enumWhenTracker: EnumWhenTracker,
        importTracker: ImportTracker
    ) {
        super.makeServices(builder, incrementalCaches, lookupTracker, expectActualTracker, inlineConstTracker, enumWhenTracker, importTracker)

        with(builder) {
            register(
                IncrementalCompilationComponents::class.java,
                @Suppress("UNCHECKED_CAST")
                IncrementalCompilationComponentsImpl(
                    incrementalCaches.mapKeys { it.key.targetId } as Map<TargetId, IncrementalCache>
                )
            )
        }
    }

    override fun compileModuleChunk(
        commonArguments: CommonCompilerArguments,
        dirtyFilesHolder: KotlinDirtySourceFilesHolder,
        environment: JpsCompilerEnvironment,
        buildMetricReporter: JpsBuilderMetricReporter?
    ): Boolean {
        require(chunk.representativeTarget == this)

        if (chunk.targets.size > 1) {
            if (useBuildToolsApi) {
                environment.messageCollector.report(
                    CompilerMessageSeverity.ERROR,
                    "Circular dependencies are not supported when compiling through the Build Tools API. " +
                            "The following modules depend on each other: ${chunk.presentableShortName}."
                )
                return true
            }
            environment.messageCollector.report(
                CompilerMessageSeverity.STRONG_WARNING,
                "Support for circular dependencies will be dropped starting with Kotlin 2.6.0. " +
                        "The following modules depend on each other: ${chunk.presentableShortName}. "
            )
        }

        return if (useBuildToolsApi) {
            val btaSession = requireNotNull(environment.btaBuildSession) {
                "Build Tools API session is not initialized for ${chunk.presentableShortName}"
            }.getOrCreate()
            compileModuleChunkWithBuildToolsApi(commonArguments, dirtyFilesHolder, environment, btaSession)
        } else {
            compileModuleChunkWithJpsCompilerRunner(commonArguments, dirtyFilesHolder, environment, buildMetricReporter)
        }
    }

    private fun compileModuleChunkWithJpsCompilerRunner(
        commonArguments: CommonCompilerArguments,
        dirtyFilesHolder: KotlinDirtySourceFilesHolder,
        environment: JpsCompilerEnvironment,
        buildMetricReporter: JpsBuilderMetricReporter?
    ): Boolean {
        val filesSet = dirtyFilesHolder.allDirtyFiles

        val moduleFile = generateChunkModuleDescription(dirtyFilesHolder)
        if (moduleFile == null) {
            if (KotlinBuilder.LOG.isDebugEnabled) {
                KotlinBuilder.LOG.debug(
                    "Not compiling, because no files affected: " + chunk.presentableShortName
                )
            }

            // No Kotlin sources found
            return false
        }

        val module = chunk.representativeTarget.module

        if (KotlinBuilder.LOG.isDebugEnabled) {
            val totalRemovedFiles = dirtyFilesHolder.allRemovedFilesFiles.size
            KotlinBuilder.LOG.debug(
                "Compiling to JVM ${filesSet.size} files"
                        + (if (totalRemovedFiles == 0) "" else " ($totalRemovedFiles removed files)")
                        + " in " + chunk.presentableShortName
            )
        }

        try {
            val compilerRunner = JpsKotlinCompilerRunner()
            compilerRunner.runK2JvmCompiler(
                commonArguments,
                module.k2JvmCompilerArguments,
                module.kotlinCompilerSettings,
                environment,
                moduleFile,
                findModulePath(dirtyFilesHolder.context, commonArguments),
                buildMetricReporter
            )
        } finally {
            if (System.getProperty(DELETE_MODULE_FILE_PROPERTY) != "false") {
                moduleFile.delete()
            }
        }

        return true
    }

    private fun compileModuleChunkWithBuildToolsApi(
        commonArguments: CommonCompilerArguments,
        dirtyFilesHolder: KotlinDirtySourceFilesHolder,
        environment: JpsCompilerEnvironment,
        btaSession: KotlinToolchains.BuildSession,
    ): Boolean {
        val outputDirsToFilterOut = when {
            IncrementalCompilation.isEnabledForJvm() -> emptySet()
            else -> chunk.targets.mapNotNullTo(mutableSetOf()) { (it as? KotlinJvmModuleBuildTarget)?.outputDir }
        }

        val sources = collectSourcesToCompile(dirtyFilesHolder)
        if (!sources.logFiles()) {
            if (KotlinBuilder.LOG.isDebugEnabled) {
                KotlinBuilder.LOG.debug("Not compiling, because no files affected: " + chunk.presentableShortName)
            }
            return false
        }

        if (KotlinBuilder.LOG.isDebugEnabled) {
            val totalRemovedFiles = dirtyFilesHolder.allRemovedFilesFiles.size
            KotlinBuilder.LOG.debug(
                "Compiling to JVM through the Build Tools API ${dirtyFilesHolder.allDirtyFiles.size} files"
                        + (if (totalRemovedFiles == 0) "" else " ($totalRemovedFiles removed files)")
                        + " in " + chunk.presentableShortName
            )
        }

        val request = JpsBtaJvmCompilationRequest(
            targetId = targetId,
            sources = preprocessSources(sources.allFiles),
            commonSources = preprocessSources(sources.crossCompiledFiles),
            outputDirectory = outputDir,
            classpathRoots = findClassPathRoots().filter { it !in outputDirsToFilterOut },
            modulePath = findModulePath(dirtyFilesHolder.context, commonArguments),
            javaSourceRoots = findJavaSourceRoots(dirtyFilesHolder.context),
            friendDirectories = friendOutputDirs,
            modularJdkRoot = findModularJdkRoot(),
            compilerReferenceIndexDirectory = compilerReferenceIndexDirectory(),
        )

        JpsBtaCompilerRunner().runJvmCompilation(
            request,
            commonArguments,
            module.k2JvmCompilerArguments,
            module.kotlinCompilerSettings,
            environment,
            btaSession,
            dirtyFilesHolder.context,
        )

        return true
    }

    private fun compilerReferenceIndexDirectory(): Path? {
        if (!System.getProperty(GENERATE_COMPILER_REF_INDEX_PROPERTY, "false").toBoolean()) return null
        return kotlinContext.dataPaths.getTargetDataRootDir(jpsModuleBuildTarget).resolve(CriToolchain.DATA_PATH)
    }

    override fun registerOutputItems(outputConsumer: ModuleLevelBuilder.OutputConsumer, outputItems: List<GeneratedFile>) {
        if (kotlinContext.isInstrumentationEnabled) {
            val [classFiles, nonClassFiles] = outputItems.partition { it is GeneratedJvmClass }
            super.registerOutputItems(outputConsumer, nonClassFiles)

            for (output in classFiles) {
                val bytes = output.outputFile.readBytes()
                val binaryContent = BinaryContent(bytes)
                val compiledClass = CompiledClass(output.outputFile, output.sourceFiles, ClassReader(bytes).className, binaryContent)
                outputConsumer.registerCompiledClass(jpsModuleBuildTarget, compiledClass)
            }
        } else {
            super.registerOutputItems(outputConsumer, outputItems)
        }
    }

    private fun generateChunkModuleDescription(dirtyFilesHolder: KotlinDirtySourceFilesHolder): File? {
        val builder = KotlinModuleXmlBuilder()

        var hasDirtySources = false

        val targets = chunk.targets

        val outputDirs = targets.map { it.outputDir }.toSet()

        for (target in targets) {
            target as KotlinJvmModuleBuildTarget

            val outputDir = target.outputDir
            val friendDirs = target.friendOutputDirs

            val sources = target.collectSourcesToCompile(dirtyFilesHolder)

            if (sources.logFiles()) {
                hasDirtySources = true
            }

            val kotlinModuleId = target.targetId
            val allFiles = sources.allFiles
            val commonSourceFiles = sources.crossCompiledFiles

            builder.addModule(
                kotlinModuleId.name,
                outputDir.absolutePath,
                preprocessSources(allFiles),
                target.findJavaSourceRoots(dirtyFilesHolder.context),
                target.findClassPathRoots(),
                preprocessSources(commonSourceFiles),
                target.findModularJdkRoot(),
                kotlinModuleId.type,
                isTests,
                // this excludes the output directories from the class path, to be removed for true incremental compilation
                outputDirs,
                friendDirs,
                IncrementalCompilation.isEnabledForJvm()
            )
        }

        if (!hasDirtySources) return null

        val scriptFile = createTempFileForChunkModuleDesc()
        FileUtilKt.writeToFile(scriptFile, builder.asText().toString())
        return scriptFile
    }

    /**
     * Internal API for source level code preprocessors.
     *
     * Currently used in https://plugins.jetbrains.com/plugin/13355-spot-profiler-for-java
     */
    interface SourcesPreprocessor {
        /**
         * Preprocess some sources and return path to the resulting file.
         * This function should be pure and should return the same output for given input
         * (required for incremental compilation).
         */
        fun preprocessSources(srcFiles: List<File>): List<File>
    }

    fun preprocessSources(srcFiles: List<File>): List<File> {
        var result = srcFiles
        JpsServiceManager.getInstance().getExtensions(SourcesPreprocessor::class.java).forEach {
            result = it.preprocessSources(result)
        }
        return result
    }

    private fun createTempFileForChunkModuleDesc(): File {
        val readableSuffix = buildString {
            append(StringUtilsKt.sanitizeJavaIdentifier(chunk.representativeTarget.module.name))
            if (chunk.containsTests) {
                append("-test")
            }
        }
        val dir = System.getProperty("kotlin.jps.dir.for.module.files")?.let { Paths.get(it) }?.takeIf { Files.isDirectory(it) }

        fun createTempFile(dir: Path?, prefix: String?, suffix: String?): Path =
            if (dir != null) Files.createTempFile(dir, prefix, suffix) else Files.createTempFile(prefix, suffix)

        fun throwException(e: Exception, dir: Path?, message: String? = null): Path {
            val msg = buildString {
                append("Could not create module file when building chunk $chunk")
                if (dir != null) {
                    append(" in dir $dir")
                }
                if (message != null) append(message)
            }
            throw RuntimeException(msg, e)
        }

        return try {
            createTempFile(dir, "kjps", "$readableSuffix.script.xml")
        } catch (e: NoSuchFileException) {
            val parentDir = File(e.file).parentFile
            if (parentDir != null && !parentDir.exists()) {
                if (!parentDir.mkdirs()) {
                    val message = if (dir == null) {
                        val tmpPath = System.getProperty("java.io.tmpdir", null).trim().ifEmpty { null }
                        "java.io.tmpdir is set to $tmpPath and it does not exist. Attempt to create it failed with exception"
                    } else {
                        "kotlin.jps.dir.for.module.files is set to $dir and it does not exist. " +
                                "Attempt to create it failed with exception"
                    }
                    throwException(e, dir, message)
                }
            }

            try {
                createTempFile(dir, "kjps", ".script.xml")
            } catch (e: IOException) {
                throwException(e, dir)
            }
        } catch (e: IOException) {
            // sometimes files cannot be created, because file name is too long (Windows, Mac OS)
            // see https://bugs.openjdk.java.net/browse/JDK-8148023
            try {
                createTempFile(dir, "kjps", ".script.xml")
            } catch (e: IOException) {
                throwException(e, dir)
            }
        }.toFile()
    }

    private fun findClassPathRoots(): Collection<File> = allDependencies.classes().roots.filter { file ->
        val path = file.toPath()

        if (Files.notExists(path)) {
            val extension = path.fileName?.toString()?.substringAfterLast('.', "") ?: ""

            // Don't filter out files, we want to report warnings about absence through the common place
            if (extension != "class" && extension != "jar") {
                return@filter false
            }
        }

        true
    }

    /**
     * The module path for kotlinc: `-Xmodule-path` from the compiler arguments, then the dependencies whose modules are
     * required, chosen the way the JPS Java builder chooses them (`ModulePathSplitter`). Non-exported dependencies are
     * included, as for javac, although they aren't on the Kotlin classpath. Empty when the target has no module-info.java.
     *
     * The roots on the classpath stay there. Past the module's own requires, kotlinc adds only `requires transitive`
     * dependencies to the module graph, so a module required by another dependency is read from the classpath, for
     * example as the supertype of a class in a required module.
     */
    private fun findModulePath(context: CompileContext, commonArguments: CommonCompilerArguments): List<File> {
        if (chunk.targets.size > 1) return emptyList()
        val moduleInfo = JavaBuilderUtil.findModuleInfoFile(context, jpsModuleBuildTarget) ?: return emptyList()

        // Merged as in both runners
        val argumentStrings = JpsKotlinCompilerRunner().argumentStringsWithAdditional(
            mergeBeans(commonArguments, XmlSerializerUtil.createCopy(module.k2JvmCompilerArguments)),
            module.kotlinCompilerSettings,
        )
        // A `-Xmodule-path` value read from an argument file can't be removed, so the module path would be passed twice
        if (argumentStrings.any { it.startsWith("@") }) return emptyList()

        val arguments = parseCommandLineArguments<K2JVMCompilerArguments>(argumentStrings)
        val argumentsModulePath = arguments.javaModulePath?.split(File.pathSeparator).orEmpty().map(::File)
        val moduleRoots = try {
            // kotlinc ignores a second copy of a module with a warning
            val moduleNames = argumentsModulePath.filter(::isJavaModuleRoot).flatMapTo(HashSet()) { root ->
                try {
                    ModuleFinder.of(root.toPath()).findAll().map { it.descriptor().name() }
                } catch (_: Exception) {
                    // kotlinc reads some jars that ModuleFinder rejects, such as one with a class in the default package
                    emptyList()
                }
            }
            kotlinContext.modulePathSplitter.splitPath(
                moduleInfo,
                setOf(outputDir),
                // The classpath goes first, so that kotlinc uses the copy of a module that it reads classes from
                findClassPathRoots() + ProjectPaths.getCompilationModulePath(ModuleChunk(setOf(jpsModuleBuildTarget)), false),
                arguments.additionalJavaModules.toList(),
            ).first.path
                .filter { it != outputDir && isJavaModuleRoot(it) }
                .filter { root ->
                    moduleNames.add(
                        kotlinContext.javaModuleNames.computeIfAbsent(root) {
                            ModuleFinder.of(it.toPath()).findAll().first().descriptor().name()
                        }
                    )
                }
        } catch (e: Exception) {
            // Such as a syntax error in module-info.java, which the compilers report
            KotlinBuilder.LOG.info("Cannot read the required modules of $moduleInfo", e)
            return emptyList()
        }
        if (moduleRoots.isEmpty()) return emptyList()
        moduleRoots.firstOrNull { File.pathSeparator in it.path }?.let {
            KotlinBuilder.LOG.info("Cannot pass $it to -Xmodule-path, since its path contains the path separator")
            return emptyList()
        }

        return (argumentsModulePath + moduleRoots).distinct()
    }

    // kotlinc reads a directory as a module only when it has a module-info.class, and doesn't read the jars in it
    private fun isJavaModuleRoot(root: File): Boolean = root.isFile || File(root, "module-info.class").isFile

    private fun findModularJdkRoot(): File? {
        // List of paths to JRE modules in the following format:
        // jrt:///Library/Java/JavaVirtualMachines/jdk-9.jdk/Contents/Home!/java.base
        val urls = JpsJavaExtensionService.dependencies(module)
            .satisfying { dependency -> dependency is JpsSdkDependency }
            .classes().urls

        val url = urls.firstOrNull { it.startsWith(URLUtil.JRT_PROTOCOL + URLUtil.SCHEME_SEPARATOR) } ?: return null

        return File(url.substringAfter(URLUtil.JRT_PROTOCOL + URLUtil.SCHEME_SEPARATOR).substringBeforeLast(URLUtil.JAR_SEPARATOR))
    }

    private fun findJavaSourceRoots(context: CompileContext): List<JvmSourceRoot> {
        val roots = context.projectDescriptor.buildRootIndex.getTargetRoots(jpsModuleBuildTarget, context)
        val result = mutableListOf<JvmSourceRoot>()
        for (root in roots) {
            val filePath = root.rootFile
            val file = filePath.toFile()
            val prefix = root.packagePrefix
            if (Files.exists(filePath) && (Files.isDirectory(filePath) || file.extension == "java")) {
                result.add(JvmSourceRoot(file, prefix.ifEmpty { null }))
            }
        }
        return result
    }

    override fun updateCaches(
        dirtyFilesHolder: KotlinDirtySourceFilesHolder,
        jpsIncrementalCache: JpsIncrementalCache,
        files: List<GeneratedFile>,
        changesCollector: ChangesCollector,
        environment: JpsCompilerEnvironment
    ) {
        super.updateCaches(dirtyFilesHolder, jpsIncrementalCache, files, changesCollector, environment)

        updateIncrementalCache(files, jpsIncrementalCache as IncrementalJvmCache, changesCollector, null)
    }

    override val globalLookupCacheId: String
        get() = "jvm"

    override fun updateChunkMappings(
        localContext: CompileContext,
        chunk: ModuleChunk,
        dirtyFilesHolder: KotlinDirtySourceFilesHolder,
        outputItems: Map<ModuleBuildTarget, Iterable<GeneratedFile>>,
        incrementalCaches: Map<KotlinModuleBuildTarget<*>, JpsIncrementalCache>,
        environment: JpsCompilerEnvironment
    ) {
        val previousMappings = localContext.projectDescriptor.dataManager.mappings
        val callback = JavaBuilderUtil.getDependenciesRegistrar(localContext)
        val inlineConstTracker = environment.services[InlineConstTracker::class.java] as InlineConstTrackerImpl
        val enumWhenTracker = environment.services[EnumWhenTracker::class.java] as EnumWhenTrackerImpl
        val importTracker = environment.services[ImportTracker::class.java] as ImportTrackerImpl

        val targetDirtyFiles: Map<ModuleBuildTarget, Set<File>> = chunk.targets.keysToMap {
            val files = HashSet<File>()
            files.addAll(dirtyFilesHolder.getRemovedFiles(it))
            files.addAll(dirtyFilesHolder.getDirtyFiles(it).keys)
            files
        }

        fun getOldSourceFiles(target: ModuleBuildTarget, generatedClass: GeneratedJvmClass): Set<File> {
            val cache = incrementalCaches[kotlinContext.targetsBinding[target]] ?: return emptySet()
            cache as JpsIncrementalJvmCache

            val className = generatedClass.outputClass.className
            if (!cache.isMultifileFacade(className)) return emptySet()

            // In case of graph implementation of JPS
            if (KotlinBuilder.useDependencyGraph || previousMappings == null) return emptySet()

            val name = previousMappings.getName(className.internalName)
            return previousMappings.getClassSources(name).toSet()
        }

        if (KotlinBuilder.useDependencyGraph) {
            LookupUsageRegistrar().processLookupTracker(
                environment.services[LookupTracker::class.java],
                callback,
                environment.messageCollector
            )
        }
        for ([target, outputs] in outputItems) {
            for (output in outputs) {
                if (output !is GeneratedJvmClass) continue

                val sourceFiles = FileCollectionFactory.createCanonicalFileSet()
                sourceFiles.addAll(getOldSourceFiles(target, output))
                sourceFiles.removeAll(targetDirtyFiles[target] ?: emptySet())
                sourceFiles.addAll(output.sourceFiles)

                // process trackers
                for (sourceFile: File in sourceFiles) {
                    processInlineConstTracker(inlineConstTracker, sourceFile, output, callback)
                    processBothEnumWhenAndImportTrackers(enumWhenTracker, importTracker, sourceFile, output, callback)
                }

                callback.associate(
                    FileUtilKt.toSystemIndependentName(output.outputFile.normalize().absolutePath),
                    sourceFiles.map { FileUtilKt.toSystemIndependentName(it.normalize().absolutePath) },
                    ClassReader(output.outputClass.fileContents)
                )
            }
        }
        // important: in jps-dependency-graph you can't register additional dependencies after [callback.associate].
    }

    private fun processInlineConstTracker(inlineConstTracker: InlineConstTrackerImpl, sourceFile: File, output: GeneratedJvmClass, callback: Backend) {
        val cRefs = inlineConstTracker.inlineConstMap[sourceFile.path]?.mapNotNull { cRef: ConstantRef ->
            val descriptor = when (cRef.constType) {
                "Byte" -> "B"
                "Short" -> "S"
                "Int" -> "I"
                "Long" -> "J"
                "Float" -> "F"
                "Double" -> "D"
                "Boolean" -> "Z"
                "Char" -> "C"
                "String" -> "Ljava/lang/String;"
                else -> null
            } ?: return@mapNotNull null
            Callbacks.createConstantReference(cRef.owner, cRef.name, descriptor)
        } ?: return

        val className = output.outputClass.className.internalName
        callback.registerConstantReferences(className, cRefs)
    }

    private fun processBothEnumWhenAndImportTrackers(enumWhenTracker: EnumWhenTrackerImpl, importTracker: ImportTrackerImpl, sourceFile: File, output: GeneratedJvmClass, callback: Backend) {
        val enumFqNameClasses = enumWhenTracker.whenExpressionFilePathToEnumClassMap[sourceFile.path]?.map { "$it.*" }
        val importedFqNames = importTracker.filePathToImportedFqNamesMap[sourceFile.path]
        if (enumFqNameClasses == null && importedFqNames == null) return

        callback.registerImports(output.outputClass.className.internalName, importedFqNames ?: listOf(), enumFqNameClasses ?: listOf())
    }
}
