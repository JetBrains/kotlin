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

package org.jetbrains.kotlin.cli.jvm.modules

import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.PsiJavaModule
import com.intellij.util.io.URLUtil
import org.jetbrains.kotlin.analyzer.CompilationErrorException
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCliJavaFileManagerImpl
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.index.isReadableRoot
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleFinder
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleInfo
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleInfo.FileReadingException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

/**
 * Finds the system modules of the JDK at [jdkHome]: the modules of its image (`jrt:`), or for `-Xjdk-release` the module signatures in
 * its `lib/ct.sym`. The modules are listed and their descriptors read through NIO and [rootEntries]; the [VirtualFile]s of their roots
 * and descriptors are found only when the PSI Java view asks for them.
 *
 * @param javaFileManager Resolves the annotation classes of a `module-info` anywhere on the classpath, lazily: the
 *  classpath index is built after the modules are, so the lookup must not run while a module is being read. `null` leaves
 *  the annotation classes unresolved.
 */
class CliJavaModuleFinder(
    private val jdkHome: File?,
    private val configuration: CompilerConfiguration,
    private val javaFileManager: KotlinCliJavaFileManagerImpl?,
    private val jdkRelease: Int?,
    private val rootRegistry: JavaRootRegistry,
    private val rootEntries: JvmRootEntryFactory = rootRegistry.vfsEntries,
) : JavaModuleFinder {

    private val jdkRoot: Path? = jdkHome?.path?.let(JvmRootLocation::localPath)?.toAbsoluteRootPath()

    /**
     * The JDK home as the paths of its [CoreJrtVirtualFile]s spell it. Both the image of [jrtModulePaths] and the [VirtualFile]s of
     * [registerJrtModule] are looked up by it, so that they share one `jrt:` file system, which [CoreJrtFileSystem] caches by this string.
     */
    private val jrtJdkHome: String? = jdkRoot?.invariantSeparatorsPathString

    /** The module directories of the JDK image by name, as [CoreJrtVirtualFile] lists them; empty if the JDK has no image. */
    private val jrtModulePaths: Map<String, Path> by lazy {
        val modules = jrtJdkHome?.let(CoreJrtFileSystem::imageRoot)?.resolve("modules")
        if (modules == null || !Files.isDirectory(modules)) return@lazy emptyMap()
        try {
            Files.newDirectoryStream(modules).use { paths -> paths.associateBy { it.fileName.toString() } }
        } catch (_: IOException) {
            emptyMap()
        }
    }

    private val userModules = linkedMapOf<String, JavaModule>()

    private val ctSymPath: Path? by lazy {
        if (jdkHome == null) return@lazy reportError("JDK_HOME path is not specified in compiler configuration")

        // The message predates reading the JDK through NIO; it reports a JDK home that is not a directory.
        val jdkRoot = jdkRoot?.takeIf { Files.isDirectory(it) }
            ?: return@lazy reportError("Can't create virtual file for JDK root under ${jdkHome.path}")

        val lib = jdkRoot.resolve("lib").takeIf { Files.isDirectory(it) }
            ?: return@lazy reportError("Can't find `lib` folder under JDK root: ${jdkHome.path}")

        lib.resolve("ct.sym").takeIf { Files.isRegularFile(it) }
            ?: reportError("This JDK does not have the 'ct.sym' file required for the '-Xjdk-release=$jdkRelease' option: ${jdkHome.path}")
    }

    /**
     * The whole `ct.sym` archive as a root, through which its release folders are listed and module signatures read. Its id is the path of
     * its [VirtualFile], with `!/`, which is not the id of any root on a user's classpath; the roots of the modules have ids of their own
     * (see [createModuleFromSignature]), although they share this archive.
     */
    private val ctSymRoot: JavaRoot? by lazy {
        val ctSymPath = ctSymPath ?: return@lazy null
        val ctSymRootPath = ctSymPath.invariantSeparatorsPathString + URLUtil.JAR_SEPARATOR
        val id = rootRegistry.register(JvmClasspathRootId(ctSymRootPath), JvmRootLocation.ArchiveDirectory(ctSymPath, "")) {
            StandardFileSystems.jar()?.findFileByPath(ctSymRootPath)
        }
        JavaRoot(id, JavaRoot.RootType.BINARY)
    }

    private val ctSymRootEntry: JvmRootEntry? by lazy {
        val root = ctSymRoot ?: return@lazy null
        try {
            rootEntries.createRootEntry(root).takeIf { it.isReadableRoot }
        } catch (_: IOException) {
            null
        } ?: reportError("Can't open `ct.sym` as jar file, file path: $ctSymPath ")
    }

    private val compilationJdkVersion by lazy {
        // Observe all JDK codes from folder name chars in ct.sym file,
        //  there should be maximal one corresponding to used compilation JDK
        ctSymRootEntry?.children?.maxOfOrNull {
            if (it.name == "META-INF") -1
            else it.name.substringBeforeLast("-modules").maxOf { char ->
                char.toString().toIntOrNull(36) ?: -1
            }
        } ?: -1
    }

    private val ctSymModules by lazy {
        collectModuleRoots()
    }

    private val isCompilationJDK12OrLater
        get() = compilationJdkVersion >= 12

    private val useLastJdkApi: Boolean
        get() = jdkRelease == null || jdkRelease == compilationJdkVersion

    fun addUserModule(module: JavaModule) {
        userModules.putIfAbsent(module.name, module)
    }

    // Copies of modules with the roots given with -Xpatch-module, by name, see patchModule.
    private val patchedModules = hashMapOf<String, JavaModule>()

    /**
     * Makes [findModule] and [systemModules] return a copy of the module named [moduleName] with [roots] before its own roots, and returns
     * the copy. With [hasPatchedSources], the copy is the module of the sources being compiled. Patching a module again replaces the
     * previous copy.
     */
    fun patchModule(moduleName: String, roots: List<JavaModule.Root>, hasPatchedSources: Boolean = false): JavaModule? {
        val module = findUnpatchedModule(moduleName) ?: return null
        val moduleRoots = roots + module.moduleRoots
        val patched = when (module) {
            is JavaModule.Explicit -> JavaModule.Explicit(
                module.moduleInfo, moduleRoots, { module.moduleInfoFile }, isSourceModule = hasPatchedSources || module.isSourceModule,
                module.isJdkModuleFromCtSym,
            )
            is JavaModule.Automatic -> JavaModule.Automatic(module.name, moduleRoots, hasPatchedSources)
            else -> error("Unknown module: $module (${module.javaClass})")
        }
        patchedModules[moduleName] = patched
        return patched
    }

    val allObservableModules: Sequence<JavaModule>
        get() = systemModules + userModules.values

    //Cache system modules for JDK 9-11 to preserve virtual files as one folder could be mapped to several modules
    private val systemModulesCache = mutableMapOf<String, JavaModule.Explicit>()

    val systemModules: Sequence<JavaModule.Explicit>
        get() {
            val modules = if (useLastJdkApi) jrtModulePaths.values.asSequence().mapNotNull(this::findJrtModule) else
                ctSymModules.values.asSequence().mapNotNull(this::findCtSymModule)
            return modules.map { module -> patchedModules[module.name] as? JavaModule.Explicit ?: module }
        }

    override fun findModule(name: String): JavaModule? = patchedModules[name] ?: findUnpatchedModule(name)

    /**
     * The module named [name] without the roots given with `-Xpatch-module`.
     */
    fun findUnpatchedModule(name: String): JavaModule? =
        when {
            useLastJdkApi -> jrtModulePaths[name]?.let(this::findJrtModule)
            else -> ctSymModules[name]?.let(this::findCtSymModule)
        } ?: userModules[name]

    private fun findJrtModule(moduleRoot: Path): JavaModule.Explicit? {
        // The directory of a module in the image is named after the module.
        systemModulesCache[moduleRoot.fileName.toString()]?.let { return it }
        val root = registerJrtModule(moduleRoot)
        val moduleInfo = readModuleInfo(rootEntries.createRootEntry(root), PsiJavaModule.MODULE_INFO_CLS_FILE, root) ?: return null
        return systemModulesCache.getOrPut(moduleInfo.moduleName) {
            JavaModule.Explicit(
                moduleInfo,
                listOf(JavaModule.Root(root.id, isBinary = true)),
                { findFile(root, PsiJavaModule.MODULE_INFO_CLS_FILE) },
                isSourceModule = false,
            )
        }
    }

    private fun findCtSymModule(folder: CtSymFolder): JavaModule.Explicit? {
        val ctSymRoot = ctSymRoot ?: return null
        val moduleInfo = readModuleInfo(folder.entry, MODULE_INFO_SIG_FILE, ctSymRoot) ?: return null
        return systemModulesCache.getOrPut(moduleInfo.moduleName) {
            JavaModule.Explicit(
                moduleInfo,
                createModuleFromSignature(moduleInfo),
                { findFile(ctSymRoot, "${folder.pathInArchive}/$MODULE_INFO_SIG_FILE") },
                isSourceModule = false,
                isJdkModuleFromCtSym = true,
            )
        }
    }

    private fun readModuleInfo(directory: JvmRootEntry, fileName: String, root: JavaRoot): JavaModuleInfo? {
        val handle = directory.findChild(fileName)?.toHandle(root) ?: return null
        return try {
            readJavaModuleInfo(handle) { javaFileManager?.findClassOnClasspath(it) }
        } catch (e: FileReadingException) {
            reportError(e.message + "\nCaused by: ${e.cause::class.java.name}: ${e.cause.message}")
            throw CompilationErrorException()
        }
    }

    private fun findFile(root: JavaRoot, relativePath: String): VirtualFile =
        rootRegistry.virtualFile(root).findFileByRelativePath(relativePath)
            ?: error("Can't find $relativePath in the JDK root '${root.id.id}'")

    /** Registers the JDK module [moduleRoot] with the id and location of its [CoreJrtVirtualFile]. */
    private fun registerJrtModule(moduleRoot: Path): JavaRoot {
        // Only called for the modules of [jrtModulePaths], which exist only with a JDK home.
        val path = checkNotNull(jrtJdkHome) + URLUtil.JAR_SEPARATOR + moduleRoot
        val id = rootRegistry.register(JvmClasspathRootId(path), JvmRootLocation.JrtModule(moduleRoot, path)) {
            VirtualFileManager.getInstance().getFileSystem(StandardFileSystems.JRT_PROTOCOL)?.findFileByPath(path)
        }
        return JavaRoot(id, JavaRoot.RootType.BINARY)
    }

    private fun createModuleFromSignature(moduleInfo: JavaModuleInfo): List<JavaModule.Root> {
        return listOfNotNull(createModuleFromSignature(!isCompilationJDK12OrLater, isCompilationJDK12OrLater, moduleInfo))
    }

    private fun createModuleFromSignature(
        filterPackages: Boolean,
        filterModules: Boolean,
        moduleInfo: JavaModuleInfo
    ): JavaModule.Root? {
        // The missing `ct.sym` has been reported already.
        val ctSymPath = ctSymPath ?: return null
        val ctSymRoot = ctSymRoot ?: return null
        val packageParts =
            if (!filterPackages) emptyMap()
            else hashMapOf<String, Boolean>().also { parts ->
                moduleInfo.exports.forEach {
                    for (part in generateSequence(it.packageFqName) { part -> if (!part.isRoot) part.parent() else null }) {
                        parts[part.asString()] = false
                    }
                }
                //Do it separately to avoid reset to false
                moduleInfo.exports.forEach {
                    parts[it.packageFqName.asString()] = true
                }
            }

        val moduleFolders =
            if (filterModules)
                listFoldersForRelease.filter { folder -> folder.name == moduleInfo.moduleName }
            else
                listFoldersForRelease

        // Every ct.sym module root reports the same path (`.../ct.sym!//`), so their identity cannot come from the path.
        val rootId =
            JvmClasspathRootId("${ctSymPath.invariantSeparatorsPathString}${URLUtil.JAR_SEPARATOR}$jdkRelease/${moduleInfo.moduleName}")

        val location = JvmRootLocation.CtSym(
            moduleFolders.map { JvmRootLocation.ArchiveDirectory(ctSymPath, it.pathInArchive) },
            packageParts,
            skipPackageCheck = !filterPackages,
        )
        rootRegistry.register(rootId, location) register@{
            val ctSymRootFolder = rootRegistry.findVirtualFile(ctSymRoot.id) ?: return@register null
            CtSymDirectoryContainer(
                ctSymRootFolder,
                moduleFolders.map { ctSymRootFolder.findFileByRelativePath(it.pathInArchive) ?: return@register null },
                packageParts,
                "",
                moduleInfo.moduleName,
                skipPackageCheck = !filterPackages
            )
        }
        return JavaModule.Root(rootId, isBinary = true, isBinarySignature = true)
    }

    private fun codeFor(release: Int): String = release.toString(36).uppercase()

    private fun matchesRelease(fileName: String, release: Int) =
        !fileName.contains("-") && fileName.contains(codeFor(release)) // skip `*-modules`


    /** The root of the JDK classes for `-Xjdk-release` below 9, or `null` if `ct.sym` is missing. */
    val nonModuleRoot: JavaModule.Root? by lazy {
        createModuleFromSignature(
            filterPackages = false,
            filterModules = false,
            moduleInfo = JavaModuleInfo("*", emptyList(), emptyList(), emptyList())
        )
    }

    private class CtSymFolder(val entry: JvmRootEntry, val pathInArchive: String) {
        val name: String
            get() = entry.name
    }

    private val listFoldersForRelease: List<CtSymFolder> by lazy {
        val ctSymRootEntry = ctSymRootEntry ?: return@lazy emptyList()
        ctSymRootEntry.children.filter { matchesRelease(it.name, jdkRelease!!) }.flatMap { releaseFolder ->
            if (isCompilationJDK12OrLater)
                releaseFolder.children.map { CtSymFolder(it, "${releaseFolder.name}/${it.name}") }
            else {
                listOf(CtSymFolder(releaseFolder, releaseFolder.name))
            }
        }.apply {
            if (isEmpty()) reportError("'-Xjdk-release=${jdkRelease}' option is not supported by used JDK: ${jdkHome?.path}")
        }
    }

    private fun collectModuleRoots(): Map<String, CtSymFolder> {
        val result = mutableMapOf<String, CtSymFolder>()
        if (isCompilationJDK12OrLater) {
            listFoldersForRelease.forEach { modulesRoot ->
                modulesRoot.entry.findChild(MODULE_INFO_SIG_FILE)?.let {
                    result[modulesRoot.name] = modulesRoot
                }
            }
        } else {
            val ctSymRootEntry = ctSymRootEntry
            if (this.jdkRelease!! > 8 && ctSymRootEntry != null) {
                val modulesFolderName = codeFor(jdkRelease) + if (!isCompilationJDK12OrLater) "-modules" else ""
                ctSymRootEntry.findChild(modulesFolderName)?.apply {
                    children.forEach {
                        result[it.name] = CtSymFolder(it, "$modulesFolderName/${it.name}")
                    }
                } ?: reportError("Can't find modules signatures in `ct.sym` file for `-Xjdk-release=$jdkRelease` in $ctSymPath")
            }
        }
        return result
    }

    private fun reportError(message: String): Nothing? {
        configuration.report(CliDiagnostics.JAVA_MODULE_RESOLUTION_ERROR, message)
        return null
    }

    private companion object {
        const val MODULE_INFO_SIG_FILE = PsiJavaModule.MODULE_INFO_CLASS + ".sig"
    }
}
