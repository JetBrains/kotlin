/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder

import com.intellij.mock.MockVirtualFileSystem
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.*
import com.intellij.psi.impl.file.impl.JavaFileManager
import com.intellij.psi.impl.source.PsiClassReferenceType
import com.intellij.psi.javadoc.PsiInlineDocTag
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.testFramework.LightVirtualFile
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaNonPublicApi
import org.jetbrains.kotlin.analysis.api.diagnostics.diagnostics
import org.jetbrains.kotlin.analysis.api.javaInterop.asPsiClass
import org.jetbrains.kotlin.analysis.api.javaInterop.callableSymbol
import org.jetbrains.kotlin.analysis.api.javaInterop.namedClassSymbol
import org.jetbrains.kotlin.analysis.api.platform.java.KotlinJavaModuleAccessibilityChecker
import org.jetbrains.kotlin.analysis.api.platform.java.KotlinJavaModuleAccessibilityError
import org.jetbrains.kotlin.analysis.api.platform.modification.publishGlobalSourceOutOfBlockModificationEvent
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KaModuleBase
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinProjectStructureProvider
import org.jetbrains.kotlin.analysis.api.projectStructure.*
import org.jetbrains.kotlin.analysis.api.resolution.*
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.fir.java.StandaloneJavaModuleResolver
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KotlinStaticProjectStructureProvider
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.test.AbstractStandaloneTest
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.analysis.api.types.fullyExpandedType
import org.jetbrains.kotlin.analysis.decompiler.psi.BuiltinsVirtualFileProvider
import org.jetbrains.kotlin.analysis.project.structure.builder.KtLibraryModuleBuilder
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.CliVirtualFileFinderFactory
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCliJavaFileManagerImpl
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.JavaModuleGraph
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.light.classes.symbol.withMultiplatformLightClassSupport
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.jetbrains.kotlin.serialization.deserialization.builtins.BuiltInSerializerProtocol
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import org.jetbrains.kotlin.test.MockLibraryUtil
import org.jetbrains.kotlin.test.testFramework.runWriteAction
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createDirectory
import kotlin.io.path.nameWithoutExtension
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(KaExperimentalApi::class)
class StandaloneSessionBuilderTest : AbstractStandaloneTest() {
    override val suiteName: Path
        get() = Paths.get("sessionBuilder")

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun testJdkSessionBuilder() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val sdk = addModule(
                    buildKtSdkModule {
                        addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = true)
                        addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = false)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "JDK"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("jdkClassUsage"))
                        addRegularDependency(sdk)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }
        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        analyze(ktFile) {
            val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
            val attempt = ktCallExpression.tryResolveCall()
            Assertions.assertInstanceOf(KaSimpleCallResolutionSuccess::class.java, attempt)
            val symbol = attempt?.successful?.function?.symbol
            Assertions.assertInstanceOf(KaConstructorSymbol::class.java, symbol); symbol as KaConstructorSymbol
            Assertions.assertEquals(ClassId.topLevel(FqName("java.lang.Thread")), symbol.containingClassId)
        }
    }

    @Test
    fun testJdkClassUsageFromNamedJavaModule() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val sdk = addModule(
                    buildKtSdkModule {
                        addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = false)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "JDK"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("javaModuleJdkUsage"))
                        addRegularDependency(sdk)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "app"
                    }
                )
            }
        }
        val ktFile = session.modulesWithFiles.getValue(sourceModule).single { it.name == "usage.kt" } as KtFile
        val diagnostics = analyze(ktFile) {
            ktFile.diagnostics().map { "${it.factoryName}: ${it.defaultMessage}" }.toList()
        }
        assertEquals(emptyList(), diagnostics)
    }

    @Test
    fun testJavadocReferenceToMemberOfUnregisteredJdk() {
        lateinit var sdkModule: KaLibraryModule
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sdkModule = buildKtSdkModule {
                    addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = true)
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "JDK"
                }
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("javadocJdkReference"))
                        addRegularDependency(sdkModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        val javaFile = session.modulesWithFiles.getValue(sourceModule).single() as PsiJavaFile
        val linkTag = javaFile.classes.single().docComment!!.descriptionElements.filterIsInstance<PsiInlineDocTag>().single()
        val isEmptyMethod = linkTag.valueElement!!.reference!!.resolve() as PsiMethod

        analyze(sourceModule) {
            assertEquals(sdkModule, isEmptyMethod.kaModule)

            val isEmptyCallableId = CallableId(ClassId.fromString("java/lang/String"), Name.identifier("isEmpty"))
            assertEquals(isEmptyCallableId, isEmptyMethod.callableSymbol?.callableId)

            val stringSymbol = isEmptyMethod.containingClass!!.namedClassSymbol!!
            assertTrue(ClassId.fromString("java/io/Serializable") in stringSymbol.superTypes.map { (it as KaClassType).classId })
        }
    }

    @Test
    fun testClassOfTransitiveUnregisteredJdk() {
        lateinit var sdkModule: KaLibraryModule
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sdkModule = buildKtSdkModule {
                    addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = true)
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "JDK"
                }
                val libraryModule = buildKtLibraryModule {
                    addBinaryRoot(ForTestCompileRuntime.runtimeJarForTests().toPath())
                    addRegularDependency(sdkModule)
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "stdlib"
                }
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("jdkClassUsage"))
                        addRegularDependency(libraryModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        val threadClass = session.findLibraryClass("java.lang.Thread")!!

        assertEquals(sdkModule, threadClass.kaModule(sourceModule))
    }

    @Test
    fun testClassOfUnregisteredLibrarySharedByTwoSourceModules() {
        val libraryRoot = testDataPath("kotlinSupertypesOfJavaLibraryClasses").resolve("library")
        val libraryJar = MockLibraryUtil.compileJvmLibraryToJar(libraryRoot.toString(), "library").toPath()
        lateinit var sourceModuleA: KaSourceModule
        lateinit var sourceModuleB: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform

                fun addSourceModuleWithOwnLibrary(name: String): KaSourceModule {
                    val libraryModule = buildKtLibraryModule {
                        addBinaryRoot(libraryJar)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "library-$name"
                    }
                    return addModule(
                        buildKtSourceModule {
                            addRegularDependency(libraryModule)
                            platform = JvmPlatforms.defaultJvmPlatform
                            moduleName = name
                        }
                    )
                }

                sourceModuleA = addSourceModuleWithOwnLibrary("a")
                sourceModuleB = addSourceModuleWithOwnLibrary("b")
            }
        }

        val javaClass = session.findLibraryClass("lib.JavaClass")!!
        val libraryModuleA = sourceModuleA.directRegularDependencies.single()
        val libraryModuleB = sourceModuleB.directRegularDependencies.single()

        assertEquals(libraryModuleA, javaClass.kaModule(sourceModuleA))
        assertEquals(libraryModuleB, javaClass.kaModule(sourceModuleB))
        assertEquals(libraryModuleA, javaClass.kaModule(useSiteModule = null))
    }

    @Test
    fun testClassOfRegisteredLibrarySharedByTwoSourceModules() {
        val libraryRoot = testDataPath("kotlinSupertypesOfJavaLibraryClasses").resolve("library")
        val libraryJar = MockLibraryUtil.compileJvmLibraryToJar(libraryRoot.toString(), "library").toPath()
        lateinit var libraryModuleA: KaLibraryModule
        lateinit var sourceModuleA: KaSourceModule
        lateinit var sourceModuleB: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform

                libraryModuleA = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(libraryJar)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "library-a"
                    }
                )
                val libraryModuleB = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(libraryJar)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "library-b"
                    }
                )
                sourceModuleA = addModule(
                    buildKtSourceModule {
                        addRegularDependency(libraryModuleA)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "a"
                    }
                )
                sourceModuleB = addModule(
                    buildKtSourceModule {
                        addRegularDependency(libraryModuleB)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "b"
                    }
                )
            }
        }

        val javaClass = session.findLibraryClass("lib.JavaClass")!!

        /**
         * Unlike the unregistered libraries in [testClassOfUnregisteredLibrarySharedByTwoSourceModules], the registered ones are found in
         * the flat list of all modules, in registration order, and the use-site module doesn't matter: the class belongs to 'library-a'
         * even for the 'b' use site, though 'b' doesn't depend on it.
         */
        assertEquals(libraryModuleA, javaClass.kaModule(sourceModuleA))
        assertEquals(libraryModuleA, javaClass.kaModule(sourceModuleB))
        assertEquals(libraryModuleA, javaClass.kaModule(useSiteModule = null))
    }

    @Test
    fun testClassOfUnregisteredJdkCoveredByFallbackDependencies() {
        lateinit var sdkModule: KaLibraryModule
        lateinit var libraryUserModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sdkModule = buildKtSdkModule {
                    addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = true)
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "JDK"
                }
                addModule(
                    buildKtSourceModule {
                        addRegularDependency(sdkModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "jdkUser"
                    }
                )

                lateinit var libraryModule: KaLibraryModule
                val fallbackDependenciesModule = FallbackDependenciesModule({ libraryModule }, coveredLibrary = sdkModule)
                libraryModule = buildKtLibraryModule {
                    addBinaryRoot(ForTestCompileRuntime.runtimeJarForTests().toPath())
                    addRegularDependency(fallbackDependenciesModule)
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "stdlib"
                }
                libraryUserModule = addModule(
                    buildKtSourceModule {
                        addRegularDependency(libraryModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "libraryUser"
                    }
                )
            }
        }

        val threadClass = session.findLibraryClass("java.lang.Thread")!!

        assertEquals(sdkModule, threadClass.kaModule(libraryUserModule))
    }

    @Test
    fun testTwoSourceFilesOrder() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("twoFiles"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }
        val ktFiles = session.modulesWithFiles.getValue(sourceModule)
        Assertions.assertEquals(listOf("source0.kt", "source1.kt"), ktFiles.map { it.name })
    }

    @Test
    fun testFollowingSymbolicLinks() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("symLinks").resolve("src"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }
        val ktFiles = session.modulesWithFiles.getValue(sourceModule)
        Assertions.assertEquals(listOf("source0.kt"), ktFiles.map { it.name })
    }

    @Test
    fun testJvmInlineOnCommon() {
        // Example from https://youtrack.jetbrains.com/issue/KT-55085
        val root = "jvmInlineOnCommon"
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = CommonPlatforms.defaultCommonPlatform
                val stdlib = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(ForTestCompileRuntime.stdlibCommonForTests().toPath())
                        platform = CommonPlatforms.defaultCommonPlatform
                        libraryName = "stdlib"
                    }
                )
                val commonModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("commonMain"))
                        addRegularDependency(stdlib)
                        platform = CommonPlatforms.defaultCommonPlatform
                        moduleName = "common"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("androidMain"))
                        addDependsOnDependency(commonModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "android"
                    }
                )
            }
        }
        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile

        // Test dependsOn dependency: expect in the common module, actual "typealias" in the platform-specific module
        val testFunction = ktFile.findDescendantOfType<KtFunction>()!!
        val localVariable = testFunction.findDescendantOfType<KtProperty>()!!
        analyze(localVariable) {
            val localVariableSymbol = localVariable.symbol
            val type = localVariableSymbol.returnType as KaClassType
            Assertions.assertEquals(
                ClassId(FqName("test.pkg"), FqName("NativePointerKeyboardModifiers"), isLocal = false),
                type.classId
            )
            // expanded to `actual` `typealias`
            val expandedType = type.fullyExpandedType
            Assertions.assertEquals(KaStandardTypeClassIds.INT, expandedType.classId)
        }

        // Test stdlib-common: @JvmInline in the common module
        val actualClass = ktFile.findDescendantOfType<KtClassOrObject>()!!
        val actualProperty = actualClass.findDescendantOfType<KtProperty>()!!
        analyze(actualProperty) {
            val symbol = actualProperty.symbol
            val type = symbol.returnType as KaClassType
            Assertions.assertEquals(
                ClassId.fromString("kotlin/jvm/JvmInline"),
                type.symbol.annotations.single().classId
            )
        }
    }

    // `compileCommonKlib` produces an unpacked KLib, i.e. a directory.
    @Test
    fun testResolveAgainstCommonKlib() = checkResolveAgainstCommonKlib { klib, _ ->
        addBinaryRoot(klib)
    }

    @Test
    fun testResolveAgainstPackedCommonKlib() = checkResolveAgainstCommonKlib { klib, _ ->
        addBinaryRoot(packKlib(klib))
    }

    @Test
    fun testResolveAgainstCommonKlibVirtualFile() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        // A directory in the local file system.
        addBinaryVirtualFile(toVirtualFile(klib))
    }

    @Test
    fun testResolveAgainstPackedCommonKlibVirtualFile() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        // The root of the KLib archive in the JAR file system.
        addBinaryVirtualFile(toVirtualFile(packKlib(klib)))
    }

    // The same KLib must be loaded only once, otherwise its declarations are ambiguous.
    @Test
    fun testResolveAgainstCommonKlibPathAndVirtualFile() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        addBinaryRoot(klib)
        addBinaryVirtualFile(toVirtualFile(klib))
    }

    @Test
    fun testResolveAgainstPackedCommonKlibPathAndVirtualFile() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        val packedKlib = packKlib(klib)
        addBinaryRoot(packedKlib)
        addBinaryVirtualFile(toVirtualFile(packedKlib))
    }

    // The OS resolves `..` after following symlinks, so the KLib must be loaded from the path root as given, not from a normalized path.
    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "Windows resolves `..` before following symlinks")
    fun testResolveAgainstCommonKlibPathThroughSymlink() = checkResolveAgainstCommonKlib { klib, _ ->
        val link = createSymbolicLinkOrSkip(tempDir.resolve("link"), klib.resolveSibling("nested").createDirectory())
        addBinaryRoot(link.resolve("..").resolve(klib.fileName))
    }

    // A symlink to the KLib is the same KLib, so it must be loaded only once.
    @Test
    fun testResolveAgainstCommonKlibSymlinkPathAndVirtualFile() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        addBinaryRoot(createSymbolicLinkOrSkip(tempDir.resolve("link"), klib))
        addBinaryVirtualFile(toVirtualFile(klib))
    }

    // The KLib must be loaded only once even if its path root is not normalized.
    @Test
    fun testResolveAgainstCommonKlibNonNormalizedPathAndVirtualFile() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        addBinaryRoot(klib.parent.resolve("..").resolve(klib.parent.fileName).resolve(klib.fileName))
        addBinaryVirtualFile(toVirtualFile(klib))
    }

    // An in-memory root has no path, so it cannot be loaded as a KLib and must be skipped.
    @Test
    fun testResolveAgainstCommonKlibVirtualFileWithInMemoryRoot() = checkResolveAgainstCommonKlib { klib, toVirtualFile ->
        addBinaryVirtualFile(toVirtualFile(klib))
        addBinaryVirtualFile(MockVirtualFileSystem().file("inMemory/default/manifest", "").root.findChild("inMemory")!!)
    }

    // A root that doesn't exist must not hide an existing root with the same normalized path.
    @Test
    fun testResolveAgainstCommonKlibWithNonExistentPath() = checkResolveAgainstCommonKlib { klib, _ ->
        val realKlib = klib.toRealPath()
        addBinaryRoot(realKlib.resolveSibling("missing").resolve("..").resolve(realKlib.fileName))
        addBinaryRoot(realKlib)
    }

    private fun checkResolveAgainstCommonKlib(
        addKlib: KtLibraryModuleBuilder.(klib: Path, toVirtualFile: (Path) -> VirtualFile) -> Unit,
    ) {
        val root = "resolveAgainstCommonKLib"
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = CommonPlatforms.defaultCommonPlatform
                val kLib = addModule(
                    buildKtLibraryModule {
                        addKlib(compileCommonKlib(testDataPath(root).resolve("klibSrc"), tempDir)) { path ->
                            StandaloneProjectFactory.getVirtualFilesForLibraryRoots(listOf(path), coreApplicationEnvironment).single()
                        }
                        platform = CommonPlatforms.defaultCommonPlatform
                        libraryName = "klib"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("src"))
                        addRegularDependency(kLib)
                        platform = CommonPlatforms.defaultCommonPlatform
                        moduleName = "source"
                    }
                )
            }
        }
        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile

        val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
        val callableId = CallableId(FqName("commonKLib"), Name.identifier("commonKLibFunction"))
        ktCallExpression.assertIsSuccessfulCallOf(callableId)

        // Call resolution tolerates duplicate KLibs, as it discards equivalent candidates, so the symbols are checked directly.
        analyze(ktFile) {
            assertEquals(1, findTopLevelCallables(callableId.packageName, callableId.callableName).count())
        }
    }

    @Test
    fun testResolveAgainstCommonKlibFromOtherModule() {
        val root = "resolveAgainstCommonKLibFromOtherModule"
        lateinit var commonModule: KaSourceModule
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = CommonPlatforms.defaultCommonPlatform
                val kLib = addModule(
                    buildKtLibraryModule {
                        val compiledKLibRoot = compileCommonKlib(testDataPath(root).resolve("klibSrc"), tempDir)
                        addBinaryRoot(compiledKLibRoot)
                        platform = CommonPlatforms.defaultCommonPlatform
                        libraryName = "klib"
                    }
                )
                commonModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("commonMain"))
                        addRegularDependency(kLib)
                        platform = CommonPlatforms.defaultCommonPlatform
                        moduleName = "common"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("jvmMain"))
                        addRegularDependency(kLib)
                        addRegularDependency(commonModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "app"
                    }
                )
            }
        }

        val ktFileInCommon = session.modulesWithFiles.getValue(commonModule).single() as KtFile
        val callInCommon = ktFileInCommon.findDescendantOfType<KtCallExpression>()!!
        callInCommon.assertIsSuccessfulCallOf(CallableId(FqName("some.example"), FqName("Person"), Name.identifier("greet")))

        val ktFileInJvm = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        val callInJvm = ktFileInJvm.findDescendantOfType<KtCallExpression>()!!
        callInJvm.assertIsSuccessfulCallOf(CallableId(FqName("common"), Name.identifier("greetEachOther")))
    }

    @Test
    fun testKotlinSourceModuleSessionBuilder() {
        val root = "otherModuleUsage"
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val dep = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("dependent"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "dependent"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("main"))
                        addRegularDependency(dep)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
        ktCallExpression.assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))

        assertEquals("main", sourceModule.name)
        assertEquals(sourceModule.name, sourceModule.stableModuleName)
    }

    @Test
    fun testKotlinSourceModuleSessionWithVirtualFile() {
        val root = "otherModuleUsage"
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val dep = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("dependent"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "dependent"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        // addSourceRoot(testDataPath(root).resolve("main"))
                        // Instead, add [VirtualFile] on-the-fly
                        val virtualFile = createDumbVirtualFile(
                            project,
                            "test.kt",
                            """
                                fun main() {
                                    foo()
                                }
                            """.trimIndent()
                        )
                        addSourceVirtualFile(virtualFile)
                        addRegularDependency(dep)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        checkOtherModuleUsage(session, sourceModule)
    }

    @Test
    fun testKotlinBinaryModuleSessionWithVirtualFile() {
        val root = "otherModuleUsage"
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val compiledJar = compileToJar(testDataPath(root).resolve("dependent"), tempDir)
                val dep = addModule(
                    buildKtLibraryModule {
                        // addBinaryRoot(compiledJar)
                        // Instead, add [VirtualFile]
                        val virtualFiles =
                            StandaloneProjectFactory.getVirtualFilesForLibraryRoots(listOf(compiledJar), coreApplicationEnvironment)
                        addBinaryVirtualFiles(virtualFiles)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "dependent"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("main"))
                        addRegularDependency(dep)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        checkOtherModuleUsage(session, sourceModule)
    }

    @Test
    fun testKotlinSourceAndBinaryModuleSessionWithVirtualFile() {
        val root = "otherModuleUsage"
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val compiledJar = compileToJar(testDataPath(root).resolve("dependent"), tempDir)
                val dep = addModule(
                    buildKtLibraryModule {
                        // addBinaryRoot(compiledJar)
                        // Instead, add [VirtualFile]
                        val virtualFiles =
                            StandaloneProjectFactory.getVirtualFilesForLibraryRoots(listOf(compiledJar), coreApplicationEnvironment)
                        addBinaryVirtualFiles(virtualFiles)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "dependent"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        // addSourceRoot(testDataPath(root).resolve("main"))
                        // Instead, add [VirtualFile] on-the-fly
                        val virtualFile = createDumbVirtualFile(
                            project,
                            "test.kt",
                            """
                                fun main() {
                                    foo()
                                }
                            """.trimIndent()
                        )
                        addSourceVirtualFile(virtualFile)
                        addRegularDependency(dep)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        checkOtherModuleUsage(session, sourceModule)
    }

    @Test
    fun testDecompiledLibraryFunctionReturnType() {
        val root = "otherModuleUsage"
        lateinit var sourceModule: KaSourceModule
        lateinit var libraryRoot: VirtualFile
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val compiledJar = compileToJar(testDataPath(root).resolve("dependent"), tempDir)
                libraryRoot = StandaloneProjectFactory
                    .getVirtualFilesForLibraryRoots(listOf(compiledJar), coreApplicationEnvironment)
                    .single()
                val dep = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(compiledJar)
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "dependent"
                    }
                )
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("main"))
                        addRegularDependency(dep)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }

        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        val decompiledFile = PsiManager.getInstance(session.project).findFile(libraryRoot.findChild("DependentKt.class")!!) as KtFile
        val decompiledFunction = decompiledFile.declarations.filterIsInstance<KtNamedFunction>().single()

        val returnTypeClassId = analyze(ktFile) {
            (decompiledFunction.symbol.returnType as KaClassType).classId
        }
        assertEquals(StandardClassIds.Unit, returnTypeClassId)
    }

    private fun checkOtherModuleUsage(
        session: StandaloneAnalysisAPISession,
        sourceModule: KaSourceModule,
    ) {
        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
        ktCallExpression.assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
    }

    @Test
    fun testCodeFragment() {
        val root = "codeFragment"

        lateinit var contextModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                contextModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "context"
                    }
                )
            }
        }

        val contextFile = session.modulesWithFiles.getValue(contextModule).single() as KtFile
        val contextElement = contextFile.findDescendantOfType<KtVariableDeclaration> { it.name == "y" }!!

        val project = contextFile.project
        val codeFragment = KtExpressionCodeFragment(project, "fragment.kt", "x - 1", imports = null, contextElement)

        val codeFragmentModule = KotlinProjectStructureProvider.getModule(project, codeFragment, useSiteModule = contextModule)
        requireIsInstance<KaDanglingFileModule>(codeFragmentModule)
        assertEquals(codeFragmentModule.contextModule, contextModule)

        analyze(codeFragment) {
            val fileSymbol = codeFragment.symbol
            assertEquals(fileSymbol.containingModule, codeFragmentModule)

            val referenceExpression = codeFragment.findDescendantOfType<KtSimpleNameExpression> { it.text == "x" }!!
            val variableSymbol = referenceExpression.resolveSuccessfulSymbol()
            assert(variableSymbol is KaLocalVariableSymbol)
        }
    }

    @Test
    fun testNonPhysicalFile() {
        val root = "nonPhysicalFile"

        lateinit var contextModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                contextModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "context"
                    }
                )
            }
        }

        val contextFile = session.modulesWithFiles.getValue(contextModule).single() as KtFile

        val project = contextFile.project

        val dummyFile = KtPsiFactory
            .contextual(contextFile, markGenerated = false, eventSystemEnabled = false)
            .createFile("dummy.kt", "fun usage() { test() }")

        assert(dummyFile.virtualFile == null)

        val dummyModule = KotlinProjectStructureProvider.getModule(project, dummyFile, useSiteModule = null)
        requireIsInstance<KaDanglingFileModule>(dummyModule)
        assertEquals(dummyModule.contextModule, contextModule)

        analyze(dummyFile) {
            val fileSymbol = dummyFile.symbol
            assertEquals(fileSymbol.containingModule, dummyModule)

            val callExpression = dummyFile.findDescendantOfType<KtCallExpression>()!!
            val call = callExpression.resolveSuccessfulCall() ?: error("Call inside a dummy file is unresolved")
            assert(call.symbol is KaNamedFunctionSymbol)
        }
    }

    @Test
    fun testJavaModuleResolverUsesProjectStructureProviderForSharedFile() {
        val setup = buildJavaModuleResolutionTestSession()
        val sharedFile = setup.session.modulesWithFiles.getValue(setup.sourceA).single { it.name == "shared.kt" }
        val dependencyFile = setup.session.modulesWithFiles.getValue(setup.dependency).single { it.name == "Dependency.java" }

        val owner = KotlinProjectStructureProvider.getModule(setup.session.project, sharedFile, useSiteModule = null)
        Assertions.assertSame(setup.sourceA, owner)

        val checker = KotlinJavaModuleAccessibilityChecker.getInstance(setup.session.project)
        Assertions.assertNull(checker.checkAccessibility(sharedFile.virtualFile, dependencyFile.virtualFile, FqName("dependency")))
    }

    @Test
    fun testJavaModuleResolverDoesNotCacheContextDependentOwnership() {
        val setup = buildJavaModuleResolutionTestSession()
        val dependencyFile = setup.session.modulesWithFiles.getValue(setup.dependency).single { it.name == "Dependency.java" }
        val contextualVirtualFile = LightVirtualFile("context.kt", KotlinFileType.INSTANCE, "")
        val contextualFile = PsiManager.getInstance(setup.session.project).findFile(contextualVirtualFile) as KtFile
        val checker = KotlinJavaModuleAccessibilityChecker.getInstance(setup.session.project)

        contextualFile.contextModule = setup.sourceA
        Assertions.assertNull(checker.checkAccessibility(contextualVirtualFile, dependencyFile.virtualFile, FqName("dependency")))

        contextualFile.contextModule = setup.sourceB
        Assertions.assertEquals(
            KotlinJavaModuleAccessibilityError.ModuleDoesNotReadModule("dependency"),
            checker.checkAccessibility(contextualVirtualFile, dependencyFile.virtualFile, FqName("dependency")),
        )
    }

    @Test
    fun testJavaModuleResolverForFileOutsideSourceModules() {
        val setup = buildJavaModuleResolutionTestSession()
        val sharedFile = setup.session.modulesWithFiles.getValue(setup.sourceA).single { it.name == "shared.kt" }
        val outsidePath = testDataPath("notUnderContentRoot").resolve("outside").resolve("outside.kt").toAbsolutePath()
        val outsideFile = setup.session.coreApplicationEnvironment.localFileSystem.findFileByPath(outsidePath.toString())
            ?: error("Cannot find a virtual file for $outsidePath")
        val checker = KotlinJavaModuleAccessibilityChecker.getInstance(setup.session.project)

        Assertions.assertNull(checker.checkAccessibility(sharedFile.virtualFile, outsideFile, FqName.ROOT))
    }

    @Test
    fun testJavaModuleLookupDoesNotDependOnAccessibilityChecks() {
        val setup = buildJavaModuleResolutionTestSession()
        val project = setup.session.project
        val javaFileManager = project.getService(JavaFileManager::class.java) as KotlinCliJavaFileManagerImpl
        val scope = GlobalSearchScope.allScope(project)
        val modulesBeforeCheck = javaFileManager.findModules("sourceA", scope)
        val sharedFile = setup.session.modulesWithFiles.getValue(setup.sourceA).single { it.name == "shared.kt" }
        val dependencyFile = setup.session.modulesWithFiles.getValue(setup.dependency).single { it.name == "Dependency.java" }
        val checker = KotlinJavaModuleAccessibilityChecker.getInstance(project)

        Assertions.assertNull(checker.checkAccessibility(sharedFile.virtualFile, dependencyFile.virtualFile, FqName("dependency")))

        val modulesAfterCheck = javaFileManager.findModules("sourceA", scope)
        Assertions.assertEquals(modulesBeforeCheck, modulesAfterCheck)
    }

    @Test
    fun testJavaModuleResolverFailsOpenForDuplicateModuleNames() {
        val root = testDataPath("javaModuleResolverDuplicateName")
        lateinit var dependency: KaSourceModule
        lateinit var sourceB: KaSourceModule
        lateinit var unnamed: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                dependency = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("javaModuleResolver").resolve("dependency"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "dependency"
                    }
                )
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("sourceA"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "sourceA"
                    }
                )
                sourceB = addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("sourceB"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "sourceB"
                    }
                )
                unnamed = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("javaModuleResolver").resolve("shared.kt"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "unnamed"
                    }
                )
            }
        }
        val sourceBFile = session.modulesWithFiles.getValue(sourceB).single()
        val dependencyFile = session.modulesWithFiles.getValue(dependency).single { it.name == "Dependency.java" }
        val unnamedFile = session.modulesWithFiles.getValue(unnamed).single()
        val checker = KotlinJavaModuleAccessibilityChecker.getInstance(session.project)

        Assertions.assertNull(checker.checkAccessibility(dependencyFile.virtualFile, sourceBFile.virtualFile, FqName.ROOT))
        Assertions.assertEquals(
            KotlinJavaModuleAccessibilityError.ModuleDoesNotReadUnnamedModule,
            checker.checkAccessibility(dependencyFile.virtualFile, unnamedFile.virtualFile, FqName.ROOT),
        )
        Assertions.assertEquals(
            KotlinJavaModuleAccessibilityError.ModuleDoesNotExportPackage("duplicate"),
            checker.checkAccessibility(unnamedFile.virtualFile, sourceBFile.virtualFile, FqName("not.exported")),
        )
    }

    @Test
    fun testJavaModuleResolverFailsOpenForSystemModuleNameClash() {
        val root = testDataPath("javaModuleResolver")
        lateinit var dependency: KaSourceModule
        lateinit var sourceB: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                dependency = addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("dependency"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "dependency"
                    }
                )
                sourceB = addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("sourceB"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "sourceB"
                    }
                )
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("javaModuleResolverSystemNameClash"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "systemNameClash"
                    }
                )
            }
        }
        val rootRegistry = JavaRootRegistry()
        val javaModuleFinder = CliJavaModuleFinder(
            Paths.get(System.getProperty("java.home")).toFile(),
            CompilerConfiguration.create(),
            findClassOnClasspath = null,
            jdkRelease = null,
            rootRegistry,
        )
        val checker = StandaloneJavaModuleResolver(
            JavaModuleGraph(javaModuleFinder, LockBasedStorageManager("StandaloneJavaModuleResolverTest")),
            javaModuleFinder,
            session.project.getService(KotlinProjectStructureProvider::class.java) as KotlinStaticProjectStructureProvider,
            session.project,
            VirtualFileFinderFactory.getInstance(session.project) as CliVirtualFileFinderFactory,
            rootRegistry,
        )
        val dependencyFile = session.modulesWithFiles.getValue(dependency).single { it.name == "Dependency.java" }
        val sourceBFile = session.modulesWithFiles.getValue(sourceB).single()

        Assertions.assertNotNull(javaModuleFinder.findModule("java.logging"))
        Assertions.assertNull(checker.checkAccessibility(dependencyFile.virtualFile, sourceBFile.virtualFile, FqName.ROOT))
    }

    private fun buildJavaModuleResolutionTestSession(): JavaModuleResolutionTestSetup {
        val root = testDataPath("javaModuleResolver")
        lateinit var sourceA: KaSourceModule
        lateinit var sourceB: KaSourceModule
        lateinit var dependency: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                dependency = addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("dependency"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "dependency"
                    }
                )
                sourceA = addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("sourceA"))
                        addSourceRoot(root.resolve("shared.kt"))
                        addRegularDependency(dependency)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "sourceA"
                    }
                )
                sourceB = addModule(
                    buildKtSourceModule {
                        addSourceRoot(root.resolve("sourceB"))
                        addSourceRoot(root.resolve("shared.kt"))
                        addRegularDependency(dependency)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "sourceB"
                    }
                )
            }
        }
        return JavaModuleResolutionTestSetup(session, sourceA, sourceB, dependency)
    }

    private data class JavaModuleResolutionTestSetup(
        val session: StandaloneAnalysisAPISession,
        val sourceA: KaSourceModule,
        val sourceB: KaSourceModule,
        val dependency: KaSourceModule,
    )

    /**
     * [org.jetbrains.kotlin.analysis.project.structure.impl.KotlinStandaloneProjectStructureProvider.getModule] creates a fresh
     * [KaNotUnderContentRootModule] on each call for a file outside all registered content roots. These instances must be equal, otherwise
     * [org.jetbrains.kotlin.analysis.low.level.api.fir.state.LLSimpleResolutionStrategyProvider] returns the wrong resolution strategy.
     */
    @Test
    fun testFileNotUnderContentRoot() {
        val root = "notUnderContentRoot"

        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("src"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }

        val project = session.project
        val outsidePath = testDataPath(root).resolve("outside").resolve("outside.kt").toAbsolutePath()
        val outsideVirtualFile = session.coreApplicationEnvironment.localFileSystem.findFileByPath(outsidePath.toString())
            ?: error("Cannot find a virtual file for $outsidePath")
        val outsideFile = PsiManager.getInstance(project).findFile(outsideVirtualFile) as KtFile

        val module1 = KotlinProjectStructureProvider.getModule(project, outsideFile, useSiteModule = null)
        val module2 = KotlinProjectStructureProvider.getModule(project, outsideFile, useSiteModule = null)
        requireIsInstance<KaNotUnderContentRootModule>(module1)
        requireIsInstance<KaNotUnderContentRootModule>(module2)
        assertEquals(module1, module2)
        assertEquals(module1.hashCode(), module2.hashCode())

        analyze(outsideFile) {
            val function = outsideFile.findDescendantOfType<KtNamedFunction> { it.name == "outsideFunction" }!!
            val functionSymbol = function.symbol
            Assertions.assertEquals(KaSymbolOrigin.SOURCE, functionSymbol.origin)

            val callExpression = outsideFile.findDescendantOfType<KtCallExpression>()!!
            val call = callExpression.resolveSuccessfulCall()
                ?: error("Call inside a file outside content roots is unresolved")
            Assertions.assertEquals(functionSymbol, call.symbol)
        }
    }

    /**
     * The not-under-content-root modules which the Analysis API creates on its own should have the platform of
     * `buildKtModuleProvider`, like the built-ins module.
     */
    @Test
    fun testNotUnderContentRootModulePlatform() {
        val root = "notUnderContentRoot"

        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = CommonPlatforms.defaultCommonPlatform
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("src"))
                        platform = CommonPlatforms.defaultCommonPlatform
                        moduleName = "main"
                    }
                )
            }
        }

        val project = session.project
        val outsidePath = testDataPath(root).resolve("outside").resolve("outside.kt").toAbsolutePath()
        val outsideVirtualFile = session.coreApplicationEnvironment.localFileSystem.findFileByPath(outsidePath.toString())
            ?: error("Cannot find a virtual file for $outsidePath")
        val outsideFile = PsiManager.getInstance(project).findFile(outsideVirtualFile) as KtFile

        // The module of a file outside the content roots.
        val outsideModule = KotlinProjectStructureProvider.getModule(project, outsideFile, useSiteModule = null)
        requireIsInstance<KaNotUnderContentRootModule>(outsideModule)
        assertEquals(CommonPlatforms.defaultCommonPlatform, outsideModule.targetPlatform)

        // The module without a PSI file, which is the context module of a dangling file without a context.
        val danglingFile = KtPsiFactory(project).createFile("dangling.kt", "fun dangling() {}")
        val danglingModule = KotlinProjectStructureProvider.getModule(project, danglingFile, useSiteModule = null)
        requireIsInstance<KaDanglingFileModule>(danglingModule)
        val contextModule = danglingModule.contextModule
        requireIsInstance<KaNotUnderContentRootModule>(contextModule)
        Assertions.assertNull(contextModule.file)
        assertEquals(CommonPlatforms.defaultCommonPlatform, contextModule.targetPlatform)
    }

    /**
     * A built-in declaration should belong to the built-ins module of the use-site module's platform, because the use-site session
     * resolves built-ins from that module. Without a use-site module, the platform of `buildKtModuleProvider` is used.
     */
    @Test
    fun testBuiltinsModulePlatform() {
        val jsModule = buildJsModuleWithJvmDefaultPlatform()
        val intPsi = findBuiltinsIntPsi(jsModule)

        val useSiteBuiltinsModule = intPsi.kaModule(useSiteModule = jsModule)
        requireIsInstance<KaBuiltinsModule>(useSiteBuiltinsModule)
        assertEquals(JsPlatforms.defaultJsPlatform, useSiteBuiltinsModule.targetPlatform)

        val defaultBuiltinsModule = intPsi.kaModule(useSiteModule = null)
        requireIsInstance<KaBuiltinsModule>(defaultBuiltinsModule)
        assertEquals(JvmPlatforms.defaultJvmPlatform, defaultBuiltinsModule.targetPlatform)
    }

    /**
     * The symbol of a built-in declaration's PSI should come from the built-ins module which the use-site session resolves built-ins
     * from.
     */
    @Test
    fun testBuiltinsSymbolFromPsi() {
        val jsModule = buildJsModuleWithJvmDefaultPlatform()
        val intPsi = findBuiltinsIntPsi(jsModule)

        analyze(jsModule) {
            val resolvedModule = findClass(StandardClassIds.Int)?.containingModule ?: error("Cannot find `kotlin.Int`")
            requireIsInstance<KaBuiltinsModule>(resolvedModule)
            assertEquals(JsPlatforms.defaultJsPlatform, resolvedModule.targetPlatform)

            val psiModule = intPsi.classSymbol?.containingModule ?: error("Cannot find the symbol of the `kotlin.Int` PSI")
            assertEquals(resolvedModule, psiModule)
        }
    }

    /**
     * Builds a session with a single JS source module without a stdlib, so that built-ins are resolved from the built-ins module. The
     * platform of `buildKtModuleProvider` is the JVM.
     */
    private fun buildJsModuleWithJvmDefaultPlatform(): KaSourceModule {
        lateinit var jsModule: KaSourceModule
        buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                jsModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("builtinsModule"))
                        platform = JsPlatforms.defaultJsPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        return jsModule
    }

    /**
     * Finds `kotlin.Int` in the decompiled built-ins file. The built-in symbols of the Standalone API have no PSI, as they are deserialized
     * without stubs.
     */
    @OptIn(KtPlatformInterface::class)
    private fun findBuiltinsIntPsi(module: KaModule): KtClassOrObject {
        val builtinsFileName = BuiltInSerializerProtocol.getBuiltInsFileName(StandardClassIds.BASE_KOTLIN_PACKAGE)
        val builtinsVirtualFile = BuiltinsVirtualFileProvider.getInstance().getBuiltinVirtualFiles().single { it.name == builtinsFileName }
        val builtinsFile = PsiManager.getInstance(module.project).findFile(builtinsVirtualFile) as KtFile
        val intName = StandardClassIds.Int.shortClassName.asString()
        return builtinsFile.declarations.filterIsInstance<KtClassOrObject>().single { it.name == intName }
    }

    /**
     * The session of a not-under-content-root module should be created for the module's platform. `kotlin.Cloneable` is provided only by
     * the JVM (and metadata) built-ins, so a file outside the content roots shouldn't see it on JS.
     */
    @Test
    fun testNotUnderContentRootSessionPlatform_js() {
        val outsideFile = buildSessionAndFindFileOutsideContentRoots(JsPlatforms.defaultJsPlatform)
        analyze(outsideFile) {
            Assertions.assertNull(findClass(StandardClassIds.Cloneable))
        }
    }

    @Test
    fun testNotUnderContentRootSessionPlatform_jvm() {
        val outsideFile = buildSessionAndFindFileOutsideContentRoots(JvmPlatforms.defaultJvmPlatform)
        analyze(outsideFile) {
            Assertions.assertNotNull(findClass(StandardClassIds.Cloneable))
        }
    }

    private fun buildSessionAndFindFileOutsideContentRoots(platform: TargetPlatform): KtFile {
        val root = "notUnderContentRoot"

        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                this.platform = platform
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("src"))
                        this.platform = platform
                        moduleName = "main"
                    }
                )
            }
        }

        val outsidePath = testDataPath(root).resolve("outside").resolve("outside.kt").toAbsolutePath()
        val outsideVirtualFile = session.coreApplicationEnvironment.localFileSystem.findFileByPath(outsidePath.toString())
            ?: error("Cannot find a virtual file for $outsidePath")
        val outsideFile = PsiManager.getInstance(session.project).findFile(outsideVirtualFile) as KtFile

        val outsideModule = KotlinProjectStructureProvider.getModule(session.project, outsideFile, useSiteModule = null)
        requireIsInstance<KaNotUnderContentRootModule>(outsideModule)
        assertEquals(platform, outsideModule.targetPlatform)

        return outsideFile
    }

    @Test
    fun testConflictYetSpecificSourceRoot_java() {
        val root = "conflict"

        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("dependent").resolve("Foo.java"))
                        addSourceRoot(testDataPath(root).resolve("main"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        checkConflictUsage(session, sourceModule, KtCallExpression::assertIsCallOf) { symbol ->
            Assertions.assertEquals(KaSymbolOrigin.JAVA_SOURCE, symbol.origin)
        }
    }

    @Test
    fun testConflictYetSpecificSourceRoot_kt() {
        val root = "conflict"

        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("dependent").resolve("Foo.kt"))
                        addSourceRoot(testDataPath(root).resolve("main"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        checkConflictUsage(session, sourceModule, KtCallExpression::assertIsSuccessfulCallOf) { symbol ->
            Assertions.assertEquals(KaSymbolOrigin.SOURCE, symbol.origin)
        }
    }

    @Test
    fun testConflict() {
        val root = "conflict"

        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath(root).resolve("dependent"))
                        addSourceRoot(testDataPath(root).resolve("main"))
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "main"
                    }
                )
            }
        }
        checkConflictUsage(session, sourceModule, KtCallExpression::assertIsSuccessfulCallOf) { symbol ->
            Assertions.assertEquals(KaSymbolOrigin.SOURCE, symbol.origin)
        }
    }

    private fun checkConflictUsage(
        session: StandaloneAnalysisAPISession,
        sourceModule: KaSourceModule,
        check: KtCallExpression.(CallableId, (KaFunctionSymbol) -> Unit) -> Unit,
        additionalCheck: (KaFunctionSymbol) -> Unit,
    ) {
        val ktFile = session.modulesWithFiles.getValue(sourceModule).first { it.name == "main.kt" } as KtFile
        val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
        check.invoke(
            ktCallExpression,
            CallableId(
                FqName.ROOT,
                FqName.fromSegments(listOf("Foo", "Companion")),
                Name.identifier("foo")
            ),
            additionalCheck
        )
    }

    @Test
    fun testJvmLightClasses() = testLightClasses(JvmPlatforms.defaultJvmPlatform) { mainModule ->
        val kotlinPsiClass = mainModule.findKotlinClassAsPsi()
        require(kotlinPsiClass != null)

        val kotlinPsiClassFromFacade = findLightClass("org.test.KotlinClass")
        require(kotlinPsiClassFromFacade == kotlinPsiClass)

        checkKotlinPsiClass(kotlinPsiClass)
    }

    @Test
    fun testCommonLightClasses() = testLightClasses(JvmPlatforms.defaultJvmPlatform) { mainModule ->
        val kotlinPsiClass = mainModule.findKotlinClassAsPsi()
        require(kotlinPsiClass != null)

        val kotlinPsiClassFromFacade = findLightClass("org.test.KotlinClass")
        require(kotlinPsiClassFromFacade == kotlinPsiClass)

        checkKotlinPsiClass(kotlinPsiClass)
    }

    /**
     * KT-89902: Kotlin classes from binary libraries must be found by [JavaPsiFacade], e.g., to resolve supertypes of light classes.
     */
    @Test
    fun testJvmLightClassesWithKotlinLibrarySupertypes() {
        val root = testDataPath("lightClassesWithKotlinLibrarySupertypes")
        val libraryRoots = listOf(ForTestCompileRuntime.runtimeJarForTests().toPath(), compileToJar(root.resolve("library"), tempDir))

        testLightClasses(JvmPlatforms.defaultJvmPlatform, root.resolve("main"), libraryRoots, withJdk = true) {
            val itemList = findLightClass("org.test.ItemList")!!
            assertEquals("kotlin.collections.AbstractList", itemList.superClass?.qualifiedName)

            val librarySubclass = findLightClass("org.test.LibrarySubclass")!!
            assertEquals("lib.LibraryClass", librarySubclass.superClass?.qualifiedName)
            assertEquals(listOf("lib.LibraryInterface"), librarySubclass.interfaces.map { it.qualifiedName })
        }
    }

    /**
     * KT-89902: Kotlin classes from binary libraries must be found by [JavaPsiFacade], e.g., to resolve references to them in Java sources.
     */
    @Test
    fun testJvmJavaReferencesToKotlinLibraryClasses() {
        val root = testDataPath("lightClassesWithKotlinLibrarySupertypes")
        val libraryRoots = listOf(ForTestCompileRuntime.runtimeJarForTests().toPath(), compileToJar(root.resolve("library"), tempDir))

        testLightClasses(JvmPlatforms.defaultJvmPlatform, root.resolve("main"), libraryRoots, withJdk = true) {
            val javaClass = JavaPsiFacade.getInstance(project).findClass("org.test.JavaClass", GlobalSearchScope.projectScope(project))!!
            val fieldTypes = javaClass.fields.map { (it.type as PsiClassReferenceType).resolve()?.qualifiedName }
            assertEquals(listOf("kotlin.jvm.functions.Function1", "kotlin.collections.AbstractMap", "lib.LibraryClass"), fieldTypes)
        }
    }

    /**
     * KT-91146: Kotlin supertypes of Java classes from binary libraries must be kept, so that subtyping and inherited members work. Before
     * KT-89902, [JavaPsiFacade] didn't find Kotlin library classes, and a supertype from the package of the Java class was then resolved by
     * the fallback for unresolved Java types in `FirSignatureEnhancement` as a flexible type, which was dropped from the supertypes.
     */
    @Test
    fun testJvmKotlinSupertypesOfJavaLibraryClasses() {
        val root = testDataPath("kotlinSupertypesOfJavaLibraryClasses")
        val libraryJar = MockLibraryUtil.compileJvmLibraryToJar(root.resolve("library").toString(), "library").toPath()

        testLightClasses(JvmPlatforms.defaultJvmPlatform, root.resolve("main"), listOf(libraryJar), withJdk = true) {
            val ktFile = modulesWithFiles.values.single().single() as KtFile
            val diagnostics = analyze(ktFile) {
                ktFile.diagnostics().map { "${it.factoryName}: ${it.defaultMessage}" }.toList()
            }
            assertEquals(emptyList(), diagnostics)
        }
    }

    /**
     * Java classes for Kotlin class files from binary libraries should be built from the class files alone, without loading the stubs or
     * ASTs of the decompiled files. The stdlib facade `CollectionsKt` inherits its parts, so looking up a method in it involves them all.
     */
    @Test
    fun testJvmClassesForKotlinLibraryClassFiles() {
        val libraryRoots = listOf(ForTestCompileRuntime.runtimeJarForTests().toPath())

        testLightClasses(JvmPlatforms.defaultJvmPlatform, libraryRoots = libraryRoots) {
            val abstractList = findLibraryClass("kotlin.collections.AbstractList")!!

            val collectionsKt = findLibraryClass("kotlin.collections.CollectionsKt")!!
            assertTrue(collectionsKt.findMethodsByName("listOf", true).isNotEmpty())

            val parts = generateSequence(collectionsKt.superClass) { it.superClass }.toList()
            assertTrue(parts.isNotEmpty())
            assertTrue(parts.all { "CollectionsKt__" in it.name!! }, parts.map { it.name }.toString())

            val decompiledFiles = (listOf(abstractList, collectionsKt) + parts).map { findDecompiledFile(it) }
            assertEquals(emptyList(), decompiledFiles.filter { it.isStubLoaded }.map { it.name })
            assertEquals(emptyList(), decompiledFiles.filter { it.isContentsLoaded }.map { it.name })

            // The navigation element of the class file is computed on demand
            assertEquals(findDecompiledFile(abstractList), abstractList.containingFile.navigationElement)
        }
    }

    @Test
    fun testJavaScriptLightClasses() = testLightClasses(JsPlatforms.defaultJsPlatform) { mainModule ->
        // By default, light classes are not available for non-JVM platforms
        require(mainModule.findKotlinClassAsPsi() == null)

        val unavailableKotlinClassFromFacade = findLightClass("org.test.KotlinClass")
        require(unavailableKotlinClassFromFacade == null)

        runWriteAction {
            /**
             * This modification event is needed to invalidate caches in [org.jetbrains.kotlin.asJava.KotlinAsJavaSupport].
             * Otherwise, the cached `null` result for the non-KMP call will be returned for [withMultiplatformLightClassSupport].
             */
            project.publishGlobalSourceOutOfBlockModificationEvent()
        }

        @OptIn(KaNonPublicApi::class)
        withMultiplatformLightClassSupport(project) {
            // The symbol must be resolved in a fresh analysis session created after the modification event above;
            // reusing a symbol from an earlier session would fail lifetime validation ('PSI has changed since creation').
            val kotlinPsiClass = mainModule.findKotlinClassAsPsi()
            require(kotlinPsiClass != null)

            val kotlinPsiClassFromFacade = findLightClass("org.test.KotlinClass")

            // Inside withMultiplatformLightClassSupport, 'JavaPsiFacade' doesn't return Kotlin LC
            require(kotlinPsiClassFromFacade == null)

            checkKotlinPsiClass(kotlinPsiClass)
        }
    }

    private fun KaModule.findKotlinClassAsPsi(): PsiClass? = analyze(this) {
        findClass(ClassId.fromString("org/test/KotlinClass"))!!.asPsiClass()
    }

    private fun StandaloneAnalysisAPISession.findLightClass(fqName: String): PsiClass? =
        JavaPsiFacade.getInstance(project).findClass(fqName, GlobalSearchScope.projectScope(project))

    private fun StandaloneAnalysisAPISession.findLibraryClass(fqName: String): PsiClass? =
        JavaPsiFacade.getInstance(project).findClass(fqName, GlobalSearchScope.allScope(project))

    private fun StandaloneAnalysisAPISession.findDecompiledFile(psiClass: PsiClass): KtFile =
        PsiManager.getInstance(project).findFile(psiClass.containingFile.virtualFile) as KtFile

    /**
     * Whether the stub of the file is loaded. Unlike [KtFile.getStub], it doesn't build the stub.
     */
    @Suppress("UnstableApiUsage")
    private val KtFile.isStubLoaded: Boolean
        get() = derefStub() != null

    private fun testLightClasses(
        platform: TargetPlatform,
        sourceRoot: Path = testDataPath("lightClasses"),
        libraryRoots: List<Path> = emptyList(),
        withJdk: Boolean = false,
        block: StandaloneAnalysisAPISession.(KaModule) -> Unit,
    ) {
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                this.platform = platform
                val jdkModule = if (withJdk) {
                    addModule(
                        buildKtSdkModule {
                            addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = false)
                            this.platform = platform
                            libraryName = "JDK"
                        }
                    )
                } else {
                    null
                }
                val libraryModules = libraryRoots.map { libraryRoot ->
                    addModule(
                        buildKtLibraryModule {
                            addBinaryRoot(libraryRoot)
                            this.platform = platform
                            libraryName = libraryRoot.nameWithoutExtension
                        }
                    )
                }
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(sourceRoot)
                        for (dependency in listOfNotNull(jdkModule) + libraryModules) {
                            addRegularDependency(dependency)
                        }
                        this.platform = platform
                        moduleName = "main"
                    }
                )
            }
        }

        val mainModule = session.modulesWithFiles.keys.single()
        session.block(mainModule)
    }

    private fun checkKotlinPsiClass(kotlinPsiClass: PsiClass) {
        val fooMethod = kotlinPsiClass.methods.single { it.name == "foo" }
        val fooParameter = fooMethod.parameterList.getParameter(0)!!

        val fooParameterType = fooParameter.type as PsiPrimitiveType
        assert(fooParameterType == PsiTypes.intType())

        val fooReturnType = fooMethod.returnType as PsiClassReferenceType
        assert(fooReturnType.canonicalText == "java.lang.String")
        assert(fooReturnType.resolve() == null)
    }
}

/**
 * Fallback dependencies of the library that [computeDependentLibrary] returns, covering the files of [coveredLibrary].
 */
private class FallbackDependenciesModule(
    private val computeDependentLibrary: () -> KaLibraryModule,
    private val coveredLibrary: KaLibraryModule,
) : KaModuleBase(), KaLibraryFallbackDependenciesModule {
    override val dependentLibrary: KaLibraryModule get() = computeDependentLibrary()
    override val directRegularDependencies: List<KaModule> get() = emptyList()
    override val directDependsOnDependencies: List<KaModule> get() = emptyList()
    override val directFriendDependencies: List<KaModule> get() = emptyList()
    override val baseContentScope: GlobalSearchScope get() = coveredLibrary.contentScope
    override val contentScope: GlobalSearchScope get() = coveredLibrary.contentScope
    override val targetPlatform: TargetPlatform get() = dependentLibrary.targetPlatform
    override val project: Project get() = dependentLibrary.project

    @KaExperimentalApi
    override val moduleDescription: String
        get() = "Fallback dependencies of '${dependentLibrary.libraryName}'"
}
