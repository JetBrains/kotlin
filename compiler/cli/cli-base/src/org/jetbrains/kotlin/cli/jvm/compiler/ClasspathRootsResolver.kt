/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiJavaModule
import com.intellij.psi.impl.light.LightJavaModule
import com.intellij.util.io.URLUtil
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.CliDiagnostics.ROOTS_RESOLUTION_WARNING
import org.jetbrains.kotlin.cli.jvm.modules.javaModuleInfoSourceReader
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocation
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.cli.jvm.modules.ModuleInfoClassSelection
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRootBase
import org.jetbrains.kotlin.cli.jvm.config.JvmContentRootBase
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.jvm.config.VirtualJvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.index.isReadableRoot
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.JavaModuleAccess
import org.jetbrains.kotlin.cli.jvm.modules.JavaModuleGraph
import org.jetbrains.kotlin.cli.jvm.modules.readJavaModuleInfo
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.cli.reportLog
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.KtSourcelessDiagnosticFactory
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.ClassIdToJavaClass
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.isValidJavaFqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleInfo
import org.jetbrains.kotlin.resolve.jvm.modules.KOTLIN_STDLIB_MODULE_NAME
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.jar.Attributes
import java.util.jar.Manifest
import kotlin.LazyThreadSafetyMode.NONE
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name

/**
 * @param locationToVirtualFile Finds the [VirtualFile] of a local or archive root on the first request for it.
 * @param findClassOnClasspath Resolves the annotation classes of a `module-info` anywhere on the classpath, lazily: the
 *  classpath index is built from the roots computed here, so the lookup fails if it runs while the roots are computed.
 * @param outputDirectory The identity of the output directory, which is a root of the compiled source module if it is also on the
 *  classpath or module path.
 * @param rootEntries The entries through which `module-info` files and manifests of the roots are read; the explicit binary modules
 *  find the [VirtualFile]s of their descriptors only on request.
 */
class ClasspathRootsResolver(
    private val configuration: CompilerConfiguration,
    private val additionalModules: List<String>,
    private val locationToVirtualFile: (JvmRootLocation) -> VirtualFile?,
    private val javaModuleFinder: CliJavaModuleFinder,
    private val requireStdlibModule: Boolean,
    private val outputDirectory: JvmClasspathRootId?,
    private val findClassOnClasspath: ClassIdToJavaClass,
    private val jdkRelease: Int?,
    hasKotlinSources: Boolean,
    private val rootRegistry: JavaRootRegistry,
    private val rootEntries: JvmRootEntryFactory = rootRegistry.vfsEntries,
) {
    val javaModuleGraph = JavaModuleGraph(javaModuleFinder)

    // Only report Java module-related errors if there's at least one Kotlin source file in the module. Otherwise the compiler would only
    // report those errors and not the more important "no source files" error which is handled later, after the roots have been computed.
    private val reportErrors = hasKotlinSources

    private var computingRoots = false

    private val findClassOnClasspathAfterRoots: ClassIdToJavaClass = { classId ->
        check(!computingRoots) { "The classpath cannot be searched for $classId while its roots are computed" }
        findClassOnClasspath(classId)
    }

    /**
     * Values of `-Xadd-reads` and `-Xadd-exports` for the module graph, computed by the first call to [convertClasspathRoots].
     */
    var javaModuleAccess: JavaModuleAccess = JavaModuleAccess.EMPTY
        private set

    // Roots passed to a later call, such as script dependencies, are resolved without the source module, so `-Xadd-reads`,
    // `-Xadd-exports`, and `-Xpatch-module` are only resolved on the first call.
    private var hasConvertedRoots = false

    private val javaModuleOptionsResolver = JavaModuleOptionsResolver(
        configuration, javaModuleFinder, registerPatchRoot = { registerLocalRoot(it, "Patch path", fileIsArchive = true) }, jdkRelease, reportError = { reportError(it) },
        reportWarning = { reportWarning(it) },
    )

    /**
     * @param roots The roots to index: directories and archives.
     * @param singleJavaFileRoots The Java source files passed as roots, which are not indexed as directories
     *  (see `SingleJavaFileRootsIndex`).
     */
    data class RootsAndModules(val roots: List<JavaRoot>, val modules: List<JavaModule>, val singleJavaFileRoots: List<JavaRoot>)

    private data class RootWithPrefix(val root: JvmClasspathRootId, val packagePrefix: String?)

    private data class ModulePathRoot(val root: JvmClasspathRootId, val contentRoot: JvmModulePathRoot, val isJar: Boolean)

    fun convertClasspathRoots(contentRoots: List<ContentRoot>): RootsAndModules {
        val javaSourceRoots = mutableListOf<RootWithPrefix>()
        val jvmClasspathRoots = mutableListOf<JvmClasspathRootId>()
        val jvmModulePathRoots = mutableListOf<ModulePathRoot>()
        val jvmModulePathRootsFromClasspath = mutableSetOf<JvmClasspathRootId>()
        val jvmModulePathRootsGiven = mutableSetOf<JvmClasspathRootId>()
        val sourceRootFiles = mutableListOf<SourceRootFile>()

        for (contentRoot in contentRoots) {
            if (contentRoot is KotlinSourceRoot) sourceRootFiles += SourceRootFile(File(contentRoot.path), KotlinFileType.EXTENSION)
            if (contentRoot !is JvmContentRootBase) continue
            if (contentRoot is JavaSourceRoot) sourceRootFiles += SourceRootFile(contentRoot.file, JavaFileType.DEFAULT_EXTENSION)
            val root = registerContentRoot(contentRoot) ?: continue
            when (contentRoot) {
                is JavaSourceRoot -> javaSourceRoots += RootWithPrefix(root, contentRoot.packagePrefix)
                is JvmClasspathRootBase -> jvmClasspathRoots += root
                is JvmModulePathRoot -> {
                    jvmModulePathRoots += ModulePathRoot(root, contentRoot, rootRegistry.location(root) is JvmRootLocation.ArchiveDirectory)
                    (if (contentRoot.isFromClasspath) jvmModulePathRootsFromClasspath else jvmModulePathRootsGiven) += root
                }
                else -> error("Unknown root type: $contentRoot")
            }
        }

        // Like javac, a root given with the module path too is read from the module path.
        val rootsFromClasspath = jvmModulePathRootsFromClasspath - jvmModulePathRootsGiven
        computingRoots = true
        try {
            return computeRoots(javaSourceRoots, jvmClasspathRoots, jvmModulePathRoots, rootsFromClasspath, sourceRootFiles)
                .also { hasConvertedRoots = true }
        } finally {
            computingRoots = false
        }
    }

    /** Registers [contentRoot] in [rootRegistry] and returns its id, or `null` if it does not exist. */
    private fun registerContentRoot(contentRoot: JvmContentRootBase): JvmClasspathRootId? = when (contentRoot) {
        is VirtualJvmClasspathRoot -> rootRegistry.register(contentRoot.file)
        is JvmClasspathRoot -> registerLocalRoot(contentRoot.file, "Classpath entry", fileIsArchive = true)
        is JvmModulePathRoot -> registerLocalRoot(contentRoot.file, "Java module root", fileIsArchive = true)
        is JavaSourceRoot -> registerLocalRoot(contentRoot.file, "Java source root", fileIsArchive = false)
        else -> error("Unexpected root: $contentRoot")
    }

    /**
     * The id and the location of a root are its absolute path, see [toAbsoluteRootPath]. An archive is registered without opening it; if it
     * cannot be opened, the root has no entries.
     */
    private fun registerLocalRoot(file: File, rootDescription: String, fileIsArchive: Boolean): JvmClasspathRootId? {
        val path = file.toPath().toAbsoluteRootPath()
        val location = when {
            fileIsArchive && Files.isRegularFile(path) -> JvmRootLocation.ArchiveDirectory(path, "")
            Files.isDirectory(path) -> JvmRootLocation.LocalDirectory(path)
            Files.exists(path) -> JvmRootLocation.LocalFile(path)
            else -> {
                configuration.report(ROOTS_RESOLUTION_WARNING, "$rootDescription points to a non-existent location: $file")
                return null
            }
        }
        return rootRegistry.register(JvmClasspathRootId.of(path), location) { locationToVirtualFile(location) }
    }

    private fun computeRoots(
        javaSourceRoots: List<RootWithPrefix>,
        jvmClasspathRoots: List<JvmClasspathRootId>,
        jvmModulePathRoots: List<ModulePathRoot>,
        jvmModulePathRootsFromClasspath: Set<JvmClasspathRootId>,
        sourceRootFiles: List<SourceRootFile>,
    ): RootsAndModules {
        val result = mutableListOf<JavaRoot>()
        val modules = mutableListOf<JavaModule>()

        val outputDirectoryRoot = outputDirectory?.takeIf { outputDirectory ->
            outputDirectory in jvmClasspathRoots || jvmModulePathRoots.any { it.root == outputDirectory }
        }

        for ((root, packagePrefix) in javaSourceRoots) {
            val modularRoot = modularSourceRoot(root, outputDirectoryRoot)
            if (modularRoot != null) {
                modules += modularRoot
            } else {
                result += JavaRoot(root, JavaRoot.RootType.SOURCE, packagePrefix?.let { prefix ->
                    if (isValidJavaFqName(prefix)) FqName(prefix)
                    else null.also {
                        reportWarning("Invalid package prefix name is ignored: $prefix")
                    }
                })
            }
        }

        // Like javac, the sources are members of a patched module only when no module-info.java is among them.
        val hasModularRoots = jdkRelease == null || jdkRelease >= 9
        val patchedSourceModuleName =
            if (!hasConvertedRoots && modules.isEmpty() && hasModularRoots) {
                javaModuleOptionsResolver.findModuleWithPatchedSources(sourceRootFiles)
            } else null

        for (root in jvmClasspathRoots) {
            result += JavaRoot(root, JavaRoot.RootType.BINARY)
        }

        val outputDirectoryAddedAsPartOfModule =
            outputDirectory != null && modules.any { module -> module.moduleRoots.any { it.id == outputDirectory } }

        for (root in jvmModulePathRoots) {
            // Do not add output directory as a separate module if we're compiling an explicit named module.
            // It's going to be included as a root of our module in modularSourceRoot.
            if (outputDirectoryAddedAsPartOfModule && root.root == outputDirectory) continue

            val module = modularBinaryRoot(root)
            if (module != null) {
                modules += module
            }
        }
        if (hasModularRoots) {
            addModularRoots(modules, result, jvmModulePathRootsFromClasspath, patchedSourceModuleName, outputDirectoryRoot)
        } else {
            //TODO: see also `addJvmSdkRoots` usages, some refactoring is required with moving such logic into one place
            javaModuleFinder.nonModuleRoot?.let { nonModuleRoot ->
                result += JavaRoot(nonModuleRoot.id, JavaRoot.RootType.BINARY_SIG)
            }
        }

        val [singleJavaFileRoots, roots] = result.partition(::isSingleJavaFileRoot)
        return RootsAndModules(roots, modules, singleJavaFileRoots)
    }

    /** Whatever the type of the root: a host may pass a Java file as a [VirtualJvmClasspathRoot], which is a binary root. */
    private fun isSingleJavaFileRoot(root: JavaRoot): Boolean = when (val location = rootRegistry.location(root.id)) {
        is JvmRootLocation.LocalFile -> location.path.extension == JavaFileType.DEFAULT_EXTENSION
        JvmRootLocation.VirtualOnly ->
            rootRegistry.virtualFile(root.id).let { !it.isDirectory && it.extension == JavaFileType.DEFAULT_EXTENSION }
        else -> false
    }

    private fun findSourceModuleInfo(root: JvmClasspathRootId): Pair<VirtualFile, JavaModuleInfo>? {
        // Decided by the name, so that a single Java source is not opened before it is indexed.
        val location = rootRegistry.location(root)
        if (location is JvmRootLocation.LocalFile && location.path.name != PsiJavaModule.MODULE_INFO_FILE) return null
        val javaRoot = JavaRoot(root, JavaRoot.RootType.SOURCE)
        val rootEntry = rootEntries.createRootEntry(javaRoot)
        val moduleInfoEntry =
            when {
                rootEntry.isDirectory -> rootEntry.findChild(PsiJavaModule.MODULE_INFO_FILE)
                rootEntry.name == PsiJavaModule.MODULE_INFO_FILE -> rootEntry
                else -> null
            } ?: return null
        val moduleInfoFile = rootRegistry.virtualFile(root).let { file ->
            if (rootEntry.isDirectory) file.findChild(PsiJavaModule.MODULE_INFO_FILE) else file
        } ?: return null

        val reader = configuration.javaModuleInfoSourceReader ?: run {
            // Not gated by `reportErrors`: this is a misconfiguration of the compiler, and silently treating a modular source root as
            // unnamed would change the accessibility results.
            report(
                CliDiagnostics.CLASSPATH_RESOLUTION_ERROR,
                "Cannot read '${PsiJavaModule.MODULE_INFO_FILE}': no reader is configured. " +
                        "Set it with 'CompilerConfiguration.putJavaModuleInfoSourceReader' or 'configureJavaModulesContentRoots'",
                moduleInfoFile.path
            )
            return null
        }
        // Read as UTF-8, javac's default and what java-direct uses for all Java sources.
        val text = try {
            String(moduleInfoEntry.toHandle(javaRoot).readBytes(), Charsets.UTF_8)
        } catch (_: IOException) {
            return null
        }
        val moduleInfo = reader.read(text, findClassOnClasspathAfterRoots) ?: return null

        return moduleInfoFile to moduleInfo
    }

    private fun modularSourceRoot(root: JvmClasspathRootId, outputDirectoryRoot: JvmClasspathRootId?): JavaModule.Explicit? {
        val [moduleInfoFile, moduleInfo] = findSourceModuleInfo(root) ?: return null
        val sourceRoot = JavaModule.Root(root, isBinary = false)
        val roots =
            if (outputDirectoryRoot != null)
                listOf(sourceRoot, JavaModule.Root(outputDirectoryRoot, isBinary = true))
            else listOf(sourceRoot)
        return JavaModule.Explicit(moduleInfo, roots, moduleInfoFile)
    }

    private fun modularBinaryRoot(modulePathRoot: ModulePathRoot): JavaModule? {
        val [root, contentRoot, isJar] = modulePathRoot
        val javaRoot = JavaRoot(root, JavaRoot.RootType.BINARY)
        val rootEntry = rootEntries.createRootEntry(javaRoot)
        // Skipped like a module path archive which the jar file system could not open before roots were registered by location; a valid
        // archive without classes is still an automatic module.
        if (!rootEntry.isReadableRoot) return null
        val metaInf by lazy(NONE) { rootEntry.findChild(META_INF) }
        val manifest = lazy(NONE) { readManifestAttributes(metaInf, javaRoot) }

        val moduleInfoEntry = ModuleInfoClassSelection.select(
            rootModuleInfo = rootEntry.findChild(PsiJavaModule.MODULE_INFO_CLS_FILE)?.let {
                ModuleInfoEntry(PsiJavaModule.MODULE_INFO_CLS_FILE, it)
            },
            isJar = isJar,
            isMultiRelease = { ModuleInfoClassSelection.isMultiReleaseJar(manifest.value) },
            versionedModuleInfos = { findVersionSpecificModuleInfos(metaInf) },
        )

        if (moduleInfoEntry != null) {
            val handle = moduleInfoEntry.entry.toHandle(javaRoot)
            val moduleInfo = readJavaModuleInfo(handle, findClassOnClasspathAfterRoots) ?: return null
            return JavaModule.Explicit(
                moduleInfo,
                listOf(JavaModule.Root(root, isBinary = true)),
                {
                    rootRegistry.virtualFile(root).findFileByRelativePath(moduleInfoEntry.relativePath)
                        ?: error("No virtual file for ${moduleInfoEntry.relativePath} in ${handle.pathForDiagnostics}")
                },
                isSourceModule = false,
            )
        }

        // Only .jar files can be automatic modules
        if (isJar) {
            val moduleRoot = listOf(JavaModule.Root(root, isBinary = true))

            val automaticModuleName = manifest.value?.getValue(AUTOMATIC_MODULE_NAME)
            if (automaticModuleName != null) {
                return JavaModule.Automatic(automaticModuleName, moduleRoot)
            }

            val moduleName = LightJavaModule.moduleName(contentRoot.file.nameWithoutExtension)
            if (moduleName.isEmpty()) {
                reportError("Cannot infer automatic module name for the file", rootPathForDiagnostics(root))
                return null
            }
            return JavaModule.Automatic(moduleName, moduleRoot)
        }

        return null
    }

    /**
     * The `module-info.class` entries under `META-INF/versions/<n>/` with their paths relative to the root, keyed by `<n>`
     * (see [ModuleInfoClassSelection.select]).
     */
    private fun findVersionSpecificModuleInfos(metaInf: JvmRootEntry?): Map<String, ModuleInfoEntry> {
        val versionsDir = metaInf?.findChild("versions") ?: return emptyMap()
        return versionsDir.children.mapNotNull { versionDir ->
            versionDir.findChild(PsiJavaModule.MODULE_INFO_CLS_FILE)?.let {
                versionDir.name to ModuleInfoEntry("$META_INF/versions/${versionDir.name}/${PsiJavaModule.MODULE_INFO_CLS_FILE}", it)
            }
        }.toMap()
    }

    private fun readManifestAttributes(metaInf: JvmRootEntry?, javaRoot: JavaRoot): Attributes? {
        val manifestEntry = metaInf?.findChild("MANIFEST.MF") ?: return null
        return try {
            Manifest(manifestEntry.toHandle(javaRoot).readBytes().inputStream()).mainAttributes
        } catch (_: IOException) {
            null
        }
    }

    private fun addModularRoots(
        modules: MutableList<JavaModule>,
        result: MutableList<JavaRoot>,
        rootsFromClasspath: Set<JvmClasspathRootId>,
        patchedSourceModuleName: String?,
        outputDirectoryRoot: JvmClasspathRootId?,
    ) {
        // In current implementation, at most one source module is supported. This can be relaxed in the future if we support another
        // compilation mode, similar to java's --module-source-path
        val sourceModules = modules.filter(JavaModule::isSourceModule)
        if (sourceModules.size > 1) {
            for (module in sourceModules) {
                reportError("Too many source module declarations found", module.moduleInfoFile)
            }
            return
        }

        for (module in modules) {
            // Compared without the patch roots, since on a later call the modules from the module path are created again without them.
            val existing = javaModuleFinder.findUnpatchedModule(module.name)
            if (existing == null) {
                javaModuleFinder.addUserModule(module)
            } else if (module.moduleRoots != existing.moduleRoots) {
                val thisPath = module.moduleRoots.firstOrNull()?.let { rootPathForDiagnostics(it.id) }
                val existingPath = existing.moduleRoots.firstOrNull()?.let { rootPathForDiagnostics(it.id) }
                val atExistingPath = if (existingPath == null) "" else " at: $existingPath"
                reportWarning(
                    "The root is ignored because a module with the same name '${module.name}' " +
                            "has been found earlier on the module path$atExistingPath", thisPath
                )
            }
        }
        val sourceModule = sourceModules.singleOrNull() ?: patchedSourceModuleName?.let { moduleName ->
            // Classes compiled earlier from the sources are in the output directory, which incremental compilation puts on the classpath.
            val outputDirectoryModuleRoot = outputDirectoryRoot?.let { JavaModule.Root(it, isBinary = true) }
            // As for any patched module, the patch paths are binary roots, so the classes in them are members of the module. The sources
            // in them are members because the module is the source module, see CliJavaModuleResolver.findJavaModule.
            val roots = javaModuleOptionsResolver.patchRoots(moduleName) + listOfNotNull(outputDirectoryModuleRoot)
            javaModuleFinder.patchModule(moduleName, roots, hasPatchedSources = true)
                ?: null.also { reportError("Module in '-Xpatch-module' not found: '$moduleName'.") }
        }

        if (javaModuleFinder.allObservableModules.none()) return

        val addAllModulePathToRoots = "ALL-MODULE-PATH" in additionalModules
        // Like javac, ALL-MODULE-PATH is allowed for the sources of an automatic module, which is only possible with -Xpatch-module.
        if (addAllModulePathToRoots && sourceModule != null && sourceModule !is JavaModule.Automatic) {
            reportError("'-Xadd-modules=ALL-MODULE-PATH' can only be used when compiling the unnamed module or an automatic module.")
            return
        }

        val rootModules = when {
            sourceModule != null -> listOf(sourceModule.name) + additionalModules.flatMap { moduleName ->
                if (moduleName == "ALL-MODULE-PATH") modules.map(JavaModule::name) else listOf(moduleName)
            }
            addAllModulePathToRoots -> modules.map(JavaModule::name)
            else -> javaModuleFinder.computeDefaultRootModules() + additionalModules
        }

        val allDependencies = javaModuleGraph.getAllDependencies(rootModules)
        // Compatibility, see KT-66622: the implicitly added stdlib used to come together with the automatic module
        // `kotlin.script.runtime`, which (as any automatic module) made all observable automatic modules part of the graph.
        // The script runtime is not added implicitly anymore, so this behavior is emulated for the implicitly added stdlib.
        // TODO(KT-66622): remove this compatibility code after the real fix
        val implicitAutomaticModulesCompatibility = KOTLIN_STDLIB_MODULE_NAME in additionalModules
        if (implicitAutomaticModulesCompatibility ||
            allDependencies.any { moduleName -> javaModuleFinder.findModule(moduleName) is JavaModule.Automatic }
        ) {
            // According to java.lang.module javadoc, if at least one automatic module is added to the module graph,
            // all observable automatic modules should be added.
            // There are no automatic modules in the JDK, so we select all automatic modules out of user modules
            for (module in modules) {
                if (module is JavaModule.Automatic) {
                    allDependencies += module.name
                }
            }
        }

        if (!hasConvertedRoots) {
            // Modules read only from classpath roots that are also added to the module path. A module of the same name given with the
            // module path is added first, so the root from the classpath is ignored.
            val modulesFromClasspath = modules.mapTo(hashSetOf(), JavaModule::name).filterTo(hashSetOf()) { name ->
                javaModuleFinder.findUnpatchedModule(name)?.moduleRoots.orEmpty().any { it.id in rootsFromClasspath }
            }
            javaModuleAccess = javaModuleOptionsResolver.resolve(allDependencies, modulesFromClasspath, patchedSourceModuleName)
        }
        // These modules are passed on to CliJavaModuleResolver, so they are replaced with the patched copies, and the module of the sources
        // is added even if it is a JDK module. A module ignored because of another one with the same name is left as is.
        modules.replaceAll { module ->
            if (javaModuleFinder.findUnpatchedModule(module.name) === module) javaModuleFinder.findModule(module.name)!! else module
        }
        if (patchedSourceModuleName != null && sourceModule != null && sourceModule !in modules) {
            modules += sourceModule
        }

        log("Loading modules: $allDependencies")

        // Like javac, the classes in a patch path replace those of the module, also when the module is given with the classpath too.
        val patchRootIds = javaModuleOptionsResolver.patchRootIds
        for (moduleName in allDependencies) {
            val module = javaModuleFinder.findModule(moduleName)
            if (module == null) {
                reportError("Module $moduleName cannot be found in the module graph")
            } else {
                val [patched, unpatched] = module.getJavaModuleRoots().partition { it.id in patchRootIds }
                result.addAll(0, patched)
                result.addAll(unpatched)
            }
        }

        if (requireStdlibModule && sourceModule != null && !javaModuleGraph.reads(sourceModule.name, KOTLIN_STDLIB_MODULE_NAME) &&
            !(KOTLIN_STDLIB_MODULE_NAME in allDependencies && javaModuleGraph.readsAdditionally(
                javaModuleAccess, sourceModule.name, KOTLIN_STDLIB_MODULE_NAME, modulesFromClasspath = emptySet()
            ))
        ) {
            reportError(
                "The Kotlin standard library is not found in the module graph. " + if (patchedSourceModuleName != null) {
                    "To compile the sources in '-Xpatch-module', add '-Xadd-reads=${sourceModule.name}=$KOTLIN_STDLIB_MODULE_NAME'."
                } else {
                    "Please ensure you have the 'requires $KOTLIN_STDLIB_MODULE_NAME' clause in your module definition"
                },
                sourceModule.moduleInfoFile
            )
        }
    }

    /** The local directory or file of [root] (the archive of an archive root, the JDK home of a JRT root), spelled as a VFS path. */
    private fun rootPathForDiagnostics(root: JvmClasspathRootId): String =
        when (val location = rootRegistry.location(root)) {
            is JvmRootLocation.LocalDirectory -> location.path.invariantSeparatorsPathString
            is JvmRootLocation.LocalFile -> location.path.invariantSeparatorsPathString
            is JvmRootLocation.ArchiveDirectory -> location.archive.invariantSeparatorsPathString
            is JvmRootLocation.JrtModule -> location.pathForDiagnostics.substringBefore(URLUtil.JAR_SEPARATOR)
            is JvmRootLocation.CtSym, JvmRootLocation.VirtualOnly ->
                rootRegistry.virtualFile(root).let { VfsUtilCore.getVirtualFileForJar(it) ?: it }.path
        }

    private fun reportError(message: String, file: VirtualFile? = null) {
        reportError(message, file?.path)
    }

    private fun reportError(message: String, path: String?) {
        if (!reportErrors) return
        report(CliDiagnostics.CLASSPATH_RESOLUTION_ERROR, message, path)
    }

    private fun reportWarning(message: String, path: String? = null) {
        report(CliDiagnostics.CLASSPATH_RESOLUTION_WARNING, message, path)
    }

    /** [path] is spelled as a virtual file path. */
    private fun report(factory: KtSourcelessDiagnosticFactory, message: String, path: String?) {
        val location = path?.let { CompilerMessageLocation.create(FileUtil.toSystemDependentName(it)) }
        configuration.report(factory, message, location)
    }

    private fun log(message: String) {
        configuration.reportLog(message)
    }

    private companion object {
        const val AUTOMATIC_MODULE_NAME = "Automatic-Module-Name"
        const val META_INF = "META-INF"
    }

    private class ModuleInfoEntry(val relativePath: String, val entry: JvmRootEntry)
}
