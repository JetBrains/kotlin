/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UnstableApiUsage")

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure

import com.intellij.DynamicBundle
import com.intellij.codeInsight.ContainerProvider
import com.intellij.codeInsight.ExternalAnnotationsManager
import com.intellij.codeInsight.InferredAnnotationsManager
import com.intellij.codeInsight.runner.JavaMainMethodProvider
import com.intellij.core.CoreApplicationEnvironment
import com.intellij.core.CoreApplicationEnvironment.registerApplicationExtensionPoint
import com.intellij.core.CoreJavaFileManager
import com.intellij.core.CorePackageIndex
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.mock.MockProject
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.PackageIndex
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.impl.ZipHandler
import com.intellij.psi.*
import com.intellij.psi.impl.PsiJavaModuleModificationTracker
import com.intellij.psi.impl.file.impl.JavaFileManager
import com.intellij.psi.impl.smartPointers.PsiClassReferenceTypePointerFactory
import com.intellij.psi.impl.smartPointers.SmartPointerAnchorProvider
import com.intellij.psi.impl.smartPointers.SmartPointerManagerImpl
import com.intellij.psi.impl.smartPointers.SmartTypePointerManagerImpl
import com.intellij.psi.meta.MetaDataContributor
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.ProjectScope
import com.intellij.util.io.URLUtil.JAR_PROTOCOL
import com.intellij.util.io.URLUtil.JAR_SEPARATOR
import com.intellij.util.messages.impl.PluginListenerDescriptor
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.platform.java.KotlinJavaModuleAccessibilityChecker
import org.jetbrains.kotlin.analysis.api.platform.java.KotlinJavaModuleAnnotationsProvider
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinModuleDependentsProvider
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinProjectStructureProvider
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibrarySourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.allDirectDependencies
import org.jetbrains.kotlin.analysis.api.resolve.extensions.KaResolveExtensionProvider
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.analysis.api.standalone.fir.KotlinCoreApplicationEnvironmentForAnalysisApiTests
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneIndexCache
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneJvmDependenciesIndex
import org.jetbrains.kotlin.analysis.api.standalone.fir.java.KotlinStandaloneJavaModuleAccessibilityChecker
import org.jetbrains.kotlin.analysis.api.standalone.fir.java.KotlinStandaloneJavaModuleAnnotationsProvider
import org.jetbrains.kotlin.analysis.api.standalone.fir.java.StandaloneJavaModuleResolver
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory.registerJavaPsiFacade
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.StandaloneLibraryScopeConstructionMode
import org.jetbrains.kotlin.analysis.decompiler.psi.BuiltinsVirtualFileProvider
import org.jetbrains.kotlin.analysis.decompiler.stub.file.ClsKotlinBinaryClassCache
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.createForAnalysisApi
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.compiler.*
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmDependenciesDynamicCompoundIndex
import org.jetbrains.kotlin.cli.jvm.index.SingleJavaFileRootsIndex
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.CoreJrtFileSystem
import org.jetbrains.kotlin.cli.jvm.modules.JavaModuleGraph
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import org.jetbrains.kotlin.library.KlibConstants.KLIB_FILE_EXTENSION_WITH_DOT
import org.jetbrains.kotlin.load.kotlin.MetadataFinderFactory
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.psi.KtPlatformInterface
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import org.jetbrains.kotlin.utils.FileUtilKt
import org.jetbrains.kotlin.utils.topologicalSort
import org.picocontainer.PicoContainer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isDirectory

@OptIn(StandaloneWorkaroundApi::class)
@KaImplementationDetail
object StandaloneProjectFactory {
    fun createProjectEnvironment(
        projectDisposable: Disposable,
        unitTestMode: Boolean,
    ): KotlinCoreProjectEnvironmentBase {
        val environmentFactory = when (unitTestMode) {
            false -> KotlinCoreApplicationEnvironment.environmentFactoryForProduction
            true -> ::KotlinCoreApplicationEnvironmentForAnalysisApiTests
        }

        @OptIn(CoreEnvironmentDeprecation::class)
        val applicationEnvironment = KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(
            projectDisposable = projectDisposable,
            environmentFactory,
        )

        // JAR/klib files used in the Standalone Analysis API session remain open because of a global ZIP cache in IntelliJ.
        // Unless the cache releases all file descriptors, concurrent sessions may fail to delete archives (esp. on Windows).
        // Alive sessions aren't affected as the cache opens archives again when needed.
        Disposer.register(projectDisposable) {
            @Suppress("UnstableApiUsage")
            ZipHandler.clearFileAccessorCache()
        }

        registerApplicationExtensionPoints(applicationEnvironment)

        registerApplicationServices(applicationEnvironment)

        return object : KotlinCoreProjectEnvironmentBase(projectDisposable, applicationEnvironment) {
            init {
                registerProjectServices(project)
                registerJavaPsiFacade(project)
            }

            override fun createProject(parent: PicoContainer, parentDisposable: Disposable): MockProject {
                return object : MockProject(parent, parentDisposable) {
                    @Suppress("UnstableApiUsage")
                    override fun createListener(descriptor: PluginListenerDescriptor): Any {
                        val listenerClass = loadClass<Any>(descriptor.descriptor.listenerClassName, descriptor.pluginDescriptor)
                        val listener = listenerClass.getDeclaredConstructor(Project::class.java).newInstance(this)
                        return listener
                    }
                }
            }
        }
    }

    @OptIn(KtPlatformInterface::class)
    private fun registerApplicationServices(applicationEnvironment: KotlinCoreApplicationEnvironment) {
        val application = applicationEnvironment.application
        KotlinCoreApplicationEnvironment.underApplicationLock {
            if (application.getServiceIfCreated(KotlinStandaloneIndexCache::class.java) != null) {
                // application services already registered by som other threads, tests
                return
            }
            application.apply {
                registerService(KotlinStandaloneIndexCache::class.java, KotlinStandaloneIndexCache::class.java)
                registerService(ClsKotlinBinaryClassCache::class.java)
                registerService(
                    BuiltinsVirtualFileProvider::class.java,
                    BuiltinsVirtualFileProviderCliImpl()
                )
            }
        }
    }

    private fun registerProjectServices(project: MockProject) {
        // TODO: rewrite KtResolveExtensionProviderForTest to avoid KtResolveExtensionProvider access before initialized project
        @Suppress("UnstableApiUsage")
        CoreApplicationEnvironment.registerExtensionPoint(
            project.extensionArea,
            KaResolveExtensionProvider.EP_NAME.name,
            KaResolveExtensionProvider::class.java
        )
    }

    private fun registerApplicationExtensionPoints(applicationEnvironment: KotlinCoreApplicationEnvironment) {
        val applicationArea = applicationEnvironment.application.extensionArea
        if (!applicationArea.hasExtensionPoint(ClassTypePointerFactory.EP_NAME)) {
            KotlinCoreApplicationEnvironment.underApplicationLock {
                if (applicationArea.hasExtensionPoint(ClassTypePointerFactory.EP_NAME)) return@underApplicationLock
                registerApplicationExtensionPoint(
                    ClassTypePointerFactory.EP_NAME,
                    ClassTypePointerFactory::class.java
                )
                applicationArea.getExtensionPoint(ClassTypePointerFactory.EP_NAME)
                    .registerExtension(PsiClassReferenceTypePointerFactory(), applicationEnvironment.application)

                registerApplicationExtensionPoint(DynamicBundle.LanguageBundleEP.EP_NAME, DynamicBundle.LanguageBundleEP::class.java)
                registerApplicationExtensionPoint(FileContextProvider.EP_NAME, FileContextProvider::class.java)
                registerApplicationExtensionPoint(MetaDataContributor.EP_NAME, MetaDataContributor::class.java)
                registerApplicationExtensionPoint(JavaMainMethodProvider.EP_NAME, JavaMainMethodProvider::class.java)
                registerApplicationExtensionPoint(ContainerProvider.EP_NAME, ContainerProvider::class.java)
                registerApplicationExtensionPoint(SmartPointerAnchorProvider.EP_NAME, SmartPointerAnchorProvider::class.java)
            }
        }
    }

    private fun registerJavaPsiFacade(project: MockProject) {
        with(project) {
            registerService(
                CoreJavaFileManager::class.java,
                this.getService(JavaFileManager::class.java) as CoreJavaFileManager
            )

            registerService(ExternalAnnotationsManager::class.java, MockExternalAnnotationsManager())
            registerService(InferredAnnotationsManager::class.java, MockInferredAnnotationsManager())

            // Java module resolution (e.g., of module import declarations in Java sources) caches its results with
            // this tracker as a dependency, so it must be present in the project.
            registerService(PsiJavaModuleModificationTracker::class.java, PsiJavaModuleModificationTracker::class.java)

            // The Java language level must be configured before Java source files are parsed. See `findJvmRootsForJavaFiles`.
            setupHighestLanguageLevel()
        }
    }

    fun registerServicesForProjectEnvironment(
        environment: KotlinCoreProjectEnvironmentBase,
        projectStructureProvider: KotlinStaticProjectStructureProvider,
        languageVersionSettings: LanguageVersionSettings = latestLanguageVersionSettings,
        jdkHome: Path? = null,
    ) {
        val project = environment.project

        @OptIn(CoreEnvironmentDeprecation::class)
        KotlinCoreProjectEnvironment.registerProjectExtensionPoints(project.extensionArea)

        project.registerService(SmartTypePointerManager::class.java, SmartTypePointerManagerImpl::class.java)
        project.registerService(SmartPointerManager::class.java, SmartPointerManagerImpl::class.java)

        val modules = projectStructureProvider.allModules
        project.registerService(KotlinProjectStructureProvider::class.java, projectStructureProvider)
        project.registerService(KotlinModuleDependentsProvider::class.java, KtStaticModuleDependentsProvider(modules))

        initialiseVirtualFileFinderServices(
            environment,
            modules,
            projectStructureProvider,
            languageVersionSettings,
            jdkHome,
        )
    }

    private fun initialiseVirtualFileFinderServices(
        environment: KotlinCoreProjectEnvironmentBase,
        modules: List<KaModule>,
        projectStructureProvider: KotlinStaticProjectStructureProvider,
        languageVersionSettings: LanguageVersionSettings,
        jdkHome: Path?,
    ) {
        val project = environment.project
        val sourceFiles = projectStructureProvider.allSourceFiles
        val javaFileManager = project.getService(JavaFileManager::class.java) as KotlinCliJavaFileManagerImpl
        val rootRegistry = JavaRootRegistry()
        val javaFileManagerModuleFinder = createJavaModuleFinder(jdkHome, javaFileManager, rootRegistry)

        val allSourceFileRoots = sourceFiles.map { rootRegistry.javaRoot(it.virtualFile, JavaRoot.RootType.SOURCE) }
        val jdkRoots = getDefaultJdkModuleRoots(javaFileManagerModuleFinder)
        val libraryRoots = getAllBinaryRoots(modules, environment.environment, rootRegistry)

        val rootsWithSingleJavaFileRoots = buildList {
            addAll(libraryRoots)
            addAll(allSourceFileRoots)
            addAll(jdkRoots)
        }

        val [roots, singleJavaFileRoots] =
            rootsWithSingleJavaFileRoots.partition { root ->
                val file = rootRegistry.virtualFile(root)
                file.isDirectory || file.extension != JavaFileType.DEFAULT_EXTENSION
            }

        val corePackageIndex = project.getService(PackageIndex::class.java) as CorePackageIndex

        /**
         * We set `shouldOnlyFindFirstClass` to `false` for the following reason: In Standalone, we have a global view on the project, and
         * thus the index may contain multiple relevant classes with the same name which later (after the index access) need to be filtered
         * with a scope. See [org.jetbrains.kotlin.cli.jvm.index.JvmDependenciesIndex.findClassFiles] for a more detailed explanation.
         */
        val rootsIndex = JvmDependenciesDynamicCompoundIndex(shouldOnlyFindFirstClass = false).apply {
            addIndex(KotlinStandaloneJvmDependenciesIndex(roots, rootRegistry.vfsEntries))
            indexedRoots.forEach { javaRoot ->
                val rootFile = rootRegistry.virtualFile(javaRoot)
                if (rootFile.isDirectory) {
                    if (javaRoot.type == JavaRoot.RootType.SOURCE) {
                        // NB: [JavaCoreProjectEnvironment#addSourcesToClasspath] calls:
                        //   1) [CoreJavaFileManager#addToClasspath], which is used to look up Java roots;
                        //   2) [CorePackageIndex#addToClasspath], which populates [PackageIndex]; and
                        //   3) [FileIndexFacade#addLibraryRoot], which conflicts with this SOURCE root when generating a library scope.
                        // Thus, here we manually call first two, which are used to:
                        //   1) create [PsiPackage] as a package resolution result; and
                        //   2) find directories by package name.
                        // With both supports, annotations defined in package-info.java can be properly propagated.
                        javaFileManager.addToClasspath(rootFile)
                        corePackageIndex.addToClasspath(rootFile)
                    } else {
                        environment.addSourcesToClasspath(rootFile)
                    }
                }
            }
        }

        javaFileManager.initialize(
            rootsIndex,
            listOf(
                createPackagePartsProvider(libraryRoots + jdkRoots, rootRegistry, languageVersionSettings)
                    .invoke(ProjectScope.getLibrariesScope(project))
            ),
            SingleJavaFileRootsIndex(singleJavaFileRoots, rootRegistry),
            usePsiClassFilesReading = true,
            javaModuleFinder = javaFileManagerModuleFinder,
            perfManager = null, // Don't care about pure compiler performance in Analysis API
        )

        // Don't care about pure compiler performance in Analysis API
        val fileFinderFactory = CliVirtualFileFinderFactory(rootsIndex, false, perfManager = null)
        project.registerService(VirtualFileFinderFactory::class.java, fileFinderFactory)
        project.registerService(MetadataFinderFactory::class.java, CliMetadataFinderFactory(fileFinderFactory))

        // The resolver registers source modules lazily. Sharing its finder with the Java file manager would make `findModules`
        // order-dependent. A separate finder keeps lookup stable, but Java PSI cannot resolve source modules in Standalone. Supporting
        // that requires eager registration in a shared finder.
        val resolverJavaModuleFinder = createJavaModuleFinder(jdkHome, javaFileManager, rootRegistry)
        val resolverJavaModuleGraph = JavaModuleGraph(resolverJavaModuleFinder, LockBasedStorageManager("StandaloneJavaModuleGraph"))

        // To implement the platform components required by the Analysis API for its own implementation of `JavaModuleResolver`, we use a
        // Standalone-specific compiler resolver. This is a bit of an indirection (compiler Java module resolver -> platform components ->
        // Analysis API java module resolver), but it's preferable over exposing `JavaModuleResolver` to all platforms. Furthermore, we can
        // still benefit from the common Analysis API implementation, for example its caching for Java module annotations.
        //
        // Note that the registered `JavaModuleResolver` will still be the `KaFirJavaModuleResolver` registered by the Analysis API engine,
        // not `StandaloneJavaModuleResolver`.
        val delegateJavaModuleResolver = StandaloneJavaModuleResolver(
            resolverJavaModuleGraph,
            resolverJavaModuleFinder,
            projectStructureProvider,
            project,
            fileFinderFactory,
            rootRegistry,
        )
        project.registerService(
            KotlinJavaModuleAccessibilityChecker::class.java,
            KotlinStandaloneJavaModuleAccessibilityChecker(delegateJavaModuleResolver),
        )
        project.registerService(
            KotlinJavaModuleAnnotationsProvider::class.java,
            KotlinStandaloneJavaModuleAnnotationsProvider(project, delegateJavaModuleResolver),
        )
    }

    fun getDefaultJdkModulePaths(
        project: Project,
        jdkHome: Path?,
    ): List<Path> {
        val javaFileManager = project.getService(JavaFileManager::class.java) as KotlinCliJavaFileManagerImpl
        val rootRegistry = JavaRootRegistry()
        val javaModuleFinder = createJavaModuleFinder(jdkHome, javaFileManager, rootRegistry)

        val javaRoots = getDefaultJdkModuleRoots(javaModuleFinder)
        return javaRoots.map { getBinaryPath(rootRegistry.virtualFile(it)) }
    }

    private fun createJavaModuleFinder(
        jdkHome: Path?,
        javaFileManager: KotlinCliJavaFileManagerImpl,
        rootRegistry: JavaRootRegistry,
    ): CliJavaModuleFinder = CliJavaModuleFinder(
        jdkHome?.toFile(),
        createStubConfigurationForReporting(),
        javaFileManager,
        jdkRelease = null,
        rootRegistry,
    )

    /**
     * Computes the [JavaRoot]s of the JDK's default modules.
     *
     * @see ClasspathRootsResolver.addModularRoots
     */
    private fun getDefaultJdkModuleRoots(javaModuleFinder: CliJavaModuleFinder): List<JavaRoot> {
        // In contrast to `ClasspathRootsResolver.addModularRoots`, we do not need to handle automatic Java modules because JDK modules
        // aren't automatic.
        val javaModuleGraph = JavaModuleGraph(javaModuleFinder, LockBasedStorageManager.NO_LOCKS)
        return javaModuleGraph.getAllDependencies(javaModuleFinder.computeDefaultRootModules()).flatMap { moduleName ->
            val module = javaModuleFinder.findModule(moduleName) ?: return@flatMap emptyList()
            val result = module.getJavaModuleRoots()
            result
        }
    }

    /**
     * Note that [findJvmRootsForJavaFiles] parses the given [files] because it needs access to each file's package name. To avoid parsing
     * errors, [registerJavaPsiFacade] ensures that the Java language level is configured before [findJvmRootsForJavaFiles] is called.
     */
    fun findJvmRootsForJavaFiles(files: List<PsiJavaFile>): List<PsiDirectory> {
        if (files.isEmpty()) return emptyList()
        val result = mutableSetOf<PsiDirectory>()
        for (file in files) {
            val packageParts = file.packageName.takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
            var javaDir: PsiDirectory? = file.parent
            for (part in packageParts.reversed()) {
                if (javaDir?.name == part) {
                    javaDir = javaDir.parent
                } else {
                    // Error(ish): file package does not match file path.
                    // This could happen if, e.g., src/my/pkg/MyTest.java has package `test.pkg`.
                    // It is just best practice, not enforced by language spec.
                    // So, here, we just stop iterating upward the folder structure.
                    break
                }
            }
            javaDir?.let { result += it }
        }

        val rootFiles = result.mapTo(HashSet()) { it.virtualFile }
        return result.filter { root ->
            val parent = root.virtualFile.parent
            parent == null || !VfsUtilCore.isUnder(parent, rootFiles)
        }
    }

    /** The binary roots of [modules] and their dependencies, registered in [rootRegistry]. */
    fun getAllBinaryRoots(
        modules: List<KaModule>,
        environment: CoreApplicationEnvironment,
        rootRegistry: JavaRootRegistry,
    ): List<JavaRoot> {
        return buildList {
            for (module in withAllTransitiveDependencies(modules)) {
                val roots = when (module) {
                    is KaLibraryModule -> module.getJavaRoots(environment, rootRegistry)
                    is KaLibrarySourceModule -> module.binaryLibrary.getJavaRoots(environment, rootRegistry)
                    else -> emptyList()
                }

                addAll(roots)
            }
        }
    }

    /** The [VirtualFile]s of the binary roots of [modules] and their dependencies. */
    fun getAllBinaryRootFiles(
        modules: List<KaModule>,
        environment: CoreApplicationEnvironment,
    ): List<VirtualFile> {
        val rootRegistry = JavaRootRegistry()
        return getAllBinaryRoots(modules, environment, rootRegistry).map(rootRegistry::virtualFile)
    }

    fun createLibraryModuleSearchScope(
        binaryRoots: Collection<Path>,
        binaryVirtualFiles: Collection<VirtualFile>,
        environment: CoreApplicationEnvironment,
        project: Project,
    ): GlobalSearchScope =
        createLibraryModuleSearchScope(
            binaryRoots,
            binaryVirtualFiles,
            StandaloneLibraryScopeConstructionMode.ParentTraversal,
            environment,
            project,
        )

    /**
     * Builds the content search scope for a library module from its [binaryRoots] and [binaryVirtualFiles], using the
     * given [mode] to choose how containment in the scope is determined.
     */
    @KaImplementationDetail
    fun createLibraryModuleSearchScope(
        binaryRoots: Collection<Path>,
        binaryVirtualFiles: Collection<VirtualFile>,
        mode: StandaloneLibraryScopeConstructionMode,
        environment: CoreApplicationEnvironment,
        project: Project,
    ): GlobalSearchScope =
        createLibrarySearchScope(binaryRoots, binaryVirtualFiles, mode, environment, project)

    @Deprecated(
        "This function will become private. Use `createLibraryModuleSearchScope` instead.",
        replaceWith = ReplaceWith("createLibraryModuleSearchScope(binaryRoots, binaryVirtualFiles, environment, project)"),
    )
    fun createSearchScopeByLibraryRoots(
        binaryRoots: Collection<Path>,
        binaryVirtualFiles: Collection<VirtualFile>,
        environment: CoreApplicationEnvironment,
        project: Project,
    ): GlobalSearchScope =
        createEnumerationLibrarySearchScope(binaryRoots, binaryVirtualFiles, environment, project)

    @Deprecated(
        "This function will become private. Use `createLibraryModuleSearchScope` instead.",
        replaceWith = ReplaceWith("createLibraryModuleSearchScope(binaryRoots, binaryVirtualFiles, environment, project)"),
    )
    fun createTrieBasedSearchScopeByLibraryRoots(
        binaryRoots: Collection<Path>,
        binaryVirtualFiles: Collection<VirtualFile>,
        environment: CoreApplicationEnvironment,
        project: Project,
    ): GlobalSearchScope =
        createTrieLibrarySearchScope(binaryRoots, binaryVirtualFiles, environment, project)

    /**
     * Finds the virtual files of the library [roots]: a JAR or KLIB archive in the JAR file system, a JDK module given as
     * `<JDK home>!/<module name>` in the JRT file system, and any other root, such as a directory with class files or an unpacked KLIB,
     * in the local file system. An archive is recognized by the `.jar` or `.klib` extension, but a directory with such a name, e.g. an
     * unpacked KLIB in `library.klib`, is not an archive. Roots that can't be found are skipped.
     */
    fun getVirtualFilesForLibraryRoots(
        roots: Collection<Path>,
        environment: CoreApplicationEnvironment,
    ): List<VirtualFile> {
        return roots.mapNotNull { path ->
            val pathString = FileUtilKt.toSystemIndependentName(path.toAbsolutePath().toString())
            when {
                pathString.endsWith(JAR_PROTOCOL) || pathString.endsWith(KLIB_FILE_EXTENSION) -> {
                    if (Files.exists(path)) {
                        environment.jarFileSystem.findFileByPath(pathString + JAR_SEPARATOR)
                    } else {
                        null
                    }
                (pathString.endsWith(".$JAR_PROTOCOL") || pathString.endsWith(KLIB_FILE_EXTENSION_WITH_DOT)) && !path.isDirectory() -> {
                    environment.jarFileSystem.findFileByPath(pathString + JAR_SEPARATOR)
                }

                pathString.contains(JAR_SEPARATOR) -> {
                    environment.jrtFileSystem?.findFileByPath(adjustModulePath(normalizeJdkHome(pathString)))
                }

                else -> {
                    VirtualFileManager.getInstance().findFileByNioPath(path)
                }
            }
        }.distinct()
    }

    private fun withAllTransitiveDependencies(ktModules: List<KaModule>): List<KaModule> {
        // here, the lists are reversed to ensure that in the result, the earlier module from `ktModules`
        // will also appear earlier (ceteris paribus)
        return topologicalSort(ktModules.reversed()) {
            allDirectDependencies().asIterable().reversed()
        }
    }

    private fun KaLibraryModule.getJavaRoots(environment: CoreApplicationEnvironment, rootRegistry: JavaRootRegistry): List<JavaRoot> {
        val binaryRootsAsVirtualFiles = getVirtualFilesForLibraryRoots(binaryRoots, environment) + binaryVirtualFiles
        return binaryRootsAsVirtualFiles.map { root ->
            rootRegistry.javaRoot(root, JavaRoot.RootType.BINARY)
        }
    }

    /**
     * Spells the JDK home of a `<JDK home>!/<module name>` path as `CliJavaModuleFinder` does, absolute and normalized
     * (see [toAbsoluteRootPath]), so that both look up the JDK modules in the same `jrt:` file system, which is cached
     * by the JDK home string.
     */
    private fun normalizeJdkHome(pathString: String): String {
        val jdkHome = Paths.get(pathString.substringBefore(JAR_SEPARATOR)).toAbsoluteRootPath().invariantSeparatorsPathString
        return jdkHome + JAR_SEPARATOR + pathString.substringAfter(JAR_SEPARATOR)
    }

    private fun adjustModulePath(pathString: String): String {
        return if (pathString.contains(JAR_SEPARATOR)) {
            // URLs loaded from JDK point to module names in a JRT protocol format,
            // e.g., "jrt:///path/to/jdk/home!/java.base" (JRT protocol prefix + JDK home path + JAR separator + module name)
            // After protocol erasure, we will see "/path/to/jdk/home!/java.base" as a binary root.
            // CoreJrtFileSystem.CoreJrtHandler#findFile, which uses Path#resolve, finds a virtual file path to the file itself,
            // e.g., "/path/to/jdk/home!/modules/java.base". (JDK home path + JAR separator + actual file path)
            // To work with that JRT handler, a hacky workaround here is to add "modules" before the module name so that it can
            // find the actual file path.
            // See [LLFirJavaFacadeForBinaries#getBinaryPath] and [StandaloneProjectFactory#getBinaryPath] for a similar hack.
            val [libHomePath, pathInImage] = CoreJrtFileSystem.splitPath(pathString)
            libHomePath + JAR_SEPARATOR + "modules/$pathInImage"
        } else
            pathString
    }

    // From [LLFirJavaFacadeForBinaries#getBinaryPath]
    private fun getBinaryPath(virtualFile: VirtualFile): Path {
        val path = virtualFile.path
        return when {
            ".$JAR_PROTOCOL$JAR_SEPARATOR" in path ->
                Paths.get(path.substringBefore(JAR_SEPARATOR))
            JAR_SEPARATOR in path && "modules/" in path -> {
                // CoreJrtFileSystem.CoreJrtHandler#findFile, which uses Path#resolve, finds a virtual file path to the file itself,
                // e.g., "/path/to/jdk/home!/modules/java.base/java/lang/Object.class". (JDK home path + JAR separator + actual file path)
                // URLs loaded from JDK, though, point to module names in a JRT protocol format,
                // e.g., "jrt:///path/to/jdk/home!/java.base" (JRT protocol prefix + JDK home path + JAR separator + module name)
                // After splitting at the JAR separator, it is regarded as a root directory "/java.base".
                // To work with LibraryPathFilter, a hacky workaround here is to remove "modules/" from actual file path.
                // e.g. "/path/to/jdk/home!/java.base/java/lang/Object.class", which, from Path viewpoint, belongs to "/java.base",
                // after splitting at the JAR separator, in a similar way.
                // See [StandaloneProjectFactory#getAllBinaryRoots] for a similar hack.
                Paths.get(path.replace("modules/", ""))
            }
            else ->
                Paths.get(path)
        }
    }

    fun createPackagePartsProvider(
        libraryRoots: List<JavaRoot>,
        rootRegistry: JavaRootRegistry,
        languageVersionSettings: LanguageVersionSettings = latestLanguageVersionSettings,
    ): (GlobalSearchScope) -> JvmPackagePartProvider = { scope ->
        JvmPackagePartProvider(languageVersionSettings, rootRegistry) { it in scope }.apply {
            addRoots(libraryRoots, createStubConfigurationForReporting())
        }
    }

    private val latestLanguageVersionSettings: LanguageVersionSettings =
        LanguageVersionSettingsImpl(LanguageVersion.LATEST_STABLE, ApiVersion.LATEST)

    @OptIn(LLFirInternals::class)
    private fun createStubConfigurationForReporting(): CompilerConfiguration {
        return CompilerConfiguration.createForAnalysisApi(BaseDiagnosticsCollector.DoNothing, MessageCollector.NONE)
    }
}
