/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.serviceOrNull
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.impl.source.PsiClassReferenceType
import com.intellij.psi.search.DelegatingGlobalSearchScope
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaNonPublicApi
import org.jetbrains.kotlin.analysis.api.diagnostics.diagnostics
import org.jetbrains.kotlin.analysis.api.fir.test.cases.resolve.extensions.KaResolveExtensionFileForTests
import org.jetbrains.kotlin.analysis.api.fir.test.cases.resolve.extensions.KaResolveExtensionForTest
import org.jetbrains.kotlin.analysis.api.fir.utils.KaFirCacheCleaner
import org.jetbrains.kotlin.analysis.api.fir.utils.LibraryUtils
import org.jetbrains.kotlin.analysis.api.platform.modification.publishGlobalSourceOutOfBlockModificationEvent
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KaGlobalSearchScopeMerger
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinContentScopeRefiner
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinProjectStructureProvider
import org.jetbrains.kotlin.analysis.api.projectStructure.KaDanglingFileModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibrarySourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaNotUnderContentRootModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.resolution.KaSimpleCallResolutionSuccess
import org.jetbrains.kotlin.analysis.api.resolution.function
import org.jetbrains.kotlin.analysis.api.resolution.successful
import org.jetbrains.kotlin.analysis.api.resolution.resolveSuccessfulCall
import org.jetbrains.kotlin.analysis.api.resolution.resolveSuccessfulSymbol
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.resolution.tryResolveCall
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.analysis.api.standalone.buildAnalysisEnvironment
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.test.AbstractStandaloneTest
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaLanguageVersionBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaModuleHandle
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaProjectStructureBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.StandaloneLibraryScopeConstructionMode
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaLocalVariableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.containingModule
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.analysis.api.types.fullyExpandedType
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.light.classes.symbol.withMultiplatformLightClassSupport
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtExpressionCodeFragment
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.KtVariableDeclaration
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.jetbrains.kotlin.test.MockLibraryUtil
import org.jetbrains.kotlin.test.testFramework.runWriteAction
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.outputStream
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(KaExperimentalApi::class)
class KaEnvironmentBuilderTest : AbstractStandaloneTest() {
    override val suiteName: Path
        get() = Paths.get("sessionBuilder")

    @TempDir
    lateinit var tempDir: Path

    // region Migrated Tests

    @Test
    fun testJdkSessionBuilder() {
        buildAnalysisEnvironment {
            projectStructure {
                val sdk = libraryModule("JDK") {
                    jdkRoot(Paths.get(System.getProperty("java.home")))
                }
                sourceModule("source") {
                    sourceRoot(testDataPath("jdkClassUsage"))
                    regularDependency(sdk)
                }
            }
        }.use { environment ->
            val ktFile = environment.singleFileOf("source")
            analyze(ktFile) {
                val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
                val attempt = ktCallExpression.tryResolveCall()
                Assertions.assertInstanceOf(KaSimpleCallResolutionSuccess::class.java, attempt)
                val symbol = attempt?.successful?.function?.symbol
                Assertions.assertInstanceOf(KaConstructorSymbol::class.java, symbol); symbol as KaConstructorSymbol
                Assertions.assertEquals(ClassId.topLevel(FqName("java.lang.Thread")), symbol.containingClassId)
            }
        }
    }

    @Test
    fun testTwoSourceFilesOrder() {
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("source") {
                    sourceRoot(testDataPath("twoFiles"))
                }
            }
        }.use { environment ->
            val ktFiles = environment.sourceModulesWithFiles.values.single()
            Assertions.assertEquals(listOf("source0.kt", "source1.kt"), ktFiles.map { it.name })
        }
    }

    @Test
    fun testFollowingSymbolicLinks() {
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("source") {
                    sourceRoot(testDataPath("symLinks").resolve("src"))
                }
            }
        }.use { environment ->
            val ktFiles = environment.sourceModulesWithFiles.values.single()
            Assertions.assertEquals(listOf("source0.kt"), ktFiles.map { it.name })
        }
    }

    @Test
    fun testJvmInlineOnCommon() {
        // Example from https://youtrack.jetbrains.com/issue/KT-55085
        val root = testDataPath("jvmInlineOnCommon")
        buildAnalysisEnvironment {
            projectStructure {
                defaultTargetPlatform = CommonPlatforms.defaultCommonPlatform
                val stdlib = libraryModule("stdlib") {
                    binaryRoot(ForTestCompileRuntime.stdlibCommonForTests().toPath())
                }
                val commonModule = sourceModule("common") {
                    sourceRoot(root.resolve("commonMain"))
                    regularDependency(stdlib)
                }
                sourceModule("android") {
                    sourceRoot(root.resolve("androidMain"))
                    dependsOnDependency(commonModule)
                    targetPlatform = JvmPlatforms.defaultJvmPlatform
                }
            }
        }.use { environment ->
            val ktFile = environment.singleFileOf("android")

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
                // TODO: The common stdlib KLib isn't loaded because the library module only has binary virtual files, so the annotation
                //  is unresolved. Expected: `ClassId.fromString("kotlin/jvm/JvmInline")`.
                Assertions.assertNull(type.symbol.annotations.single().classId)
            }
        }
    }

    @Test
    fun testResolveAgainstCommonKlib() {
        val root = testDataPath("resolveAgainstCommonKLib")
        buildAnalysisEnvironment {
            projectStructure {
                defaultTargetPlatform = CommonPlatforms.defaultCommonPlatform
                val kLib = libraryModule("klib") {
                    binaryRoot(compileCommonKlib(root.resolve("klibSrc"), tempDir))
                }
                sourceModule("source") {
                    sourceRoot(root.resolve("src"))
                    regularDependency(kLib)
                }
            }
        }.use { environment ->
            val ktCallExpression = environment.singleFileOf("source").findDescendantOfType<KtCallExpression>()!!
            // TODO: The KLib isn't loaded because the library module only has binary virtual files. Expected:
            //  `assertIsSuccessfulCallOf(CallableId(FqName("commonKLib"), Name.identifier("commonKLibFunction")))`.
            ktCallExpression.assertIsUnresolvedCall()
        }
    }

    @Test
    fun testResolveAgainstCommonKlibFromOtherModule() {
        val root = testDataPath("resolveAgainstCommonKLibFromOtherModule")
        buildAnalysisEnvironment {
            projectStructure {
                defaultTargetPlatform = CommonPlatforms.defaultCommonPlatform
                val kLib = libraryModule("klib") {
                    binaryRoot(compileCommonKlib(root.resolve("klibSrc"), tempDir))
                }
                val commonModule = sourceModule("common") {
                    sourceRoot(root.resolve("commonMain"))
                    regularDependency(kLib)
                }
                sourceModule("app") {
                    sourceRoot(root.resolve("jvmMain"))
                    regularDependency(kLib)
                    regularDependency(commonModule)
                    targetPlatform = JvmPlatforms.defaultJvmPlatform
                }
            }
        }.use { environment ->
            val callInCommon = environment.singleFileOf("common").findDescendantOfType<KtCallExpression>()!!
            // TODO: The KLib isn't loaded because the library module only has binary virtual files. Expected:
            //  `assertIsSuccessfulCallOf(CallableId(FqName("some.example"), FqName("Person"), Name.identifier("greet")))`.
            callInCommon.assertIsUnresolvedCall()

            val callInJvm = environment.singleFileOf("app").findDescendantOfType<KtCallExpression>()!!
            callInJvm.assertIsSuccessfulCallOf(CallableId(FqName("common"), Name.identifier("greetEachOther")))
        }
    }

    @Test
    fun testKotlinSourceModuleSessionBuilder() {
        val root = testDataPath("otherModuleUsage")
        val sourceModuleHandle = KaModuleHandle.new<KaSourceModule>()
        buildAnalysisEnvironment {
            projectStructure {
                val dep = sourceModule("dependent") {
                    sourceRoot(root.resolve("dependent"))
                }
                sourceModule("main", sourceModuleHandle) {
                    sourceRoot(root.resolve("main"))
                    regularDependency(dep)
                }
            }
        }.use { environment ->
            val sourceModule = assertNotNull(sourceModuleHandle.module)
            checkOtherModuleUsage(environment.sourceModulesWithFiles.getValue(sourceModule))

            assertEquals("main", sourceModule.name)
            assertEquals(sourceModule.name, sourceModule.stableModuleName)
        }
    }

    @Test
    fun testKotlinSourceModuleSessionWithVirtualFile() {
        val root = testDataPath("otherModuleUsage")
        val sourceModuleHandle = KaModuleHandle.new<KaSourceModule>()
        buildAnalysisEnvironment {
            projectStructure {
                val dep = sourceModule("dependent") {
                    sourceRoot(root.resolve("dependent"))
                }
                sourceModule("main", sourceModuleHandle) {
                    // Instead of `sourceRoot(root.resolve("main"))`, add a [VirtualFile] on-the-fly
                    sourceVirtualFile(createDumbVirtualFile(this@buildAnalysisEnvironment.project, "test.kt", OTHER_MODULE_USAGE_TEXT))
                    regularDependency(dep)
                }
            }
        }.use { environment ->
            checkOtherModuleUsage(environment.sourceModulesWithFiles.getValue(assertNotNull(sourceModuleHandle.module)))
        }
    }

    @Test
    fun testKotlinBinaryModuleSessionWithVirtualFile() {
        val root = testDataPath("otherModuleUsage")
        val compiledJar = compileToJar(root.resolve("dependent"), tempDir)
        val sourceModuleHandle = KaModuleHandle.new<KaSourceModule>()
        buildAnalysisEnvironment {
            projectStructure {
                val dep = libraryModule("dependent") {
                    // Instead of `binaryRoot(compiledJar)`, add a [VirtualFile]
                    binaryVirtualFiles(listOf(findArchiveRoot(compiledJar)))
                }
                sourceModule("main", sourceModuleHandle) {
                    sourceRoot(root.resolve("main"))
                    regularDependency(dep)
                }
            }
        }.use { environment ->
            checkOtherModuleUsage(environment.sourceModulesWithFiles.getValue(assertNotNull(sourceModuleHandle.module)))
        }
    }

    @Test
    fun testKotlinSourceAndBinaryModuleSessionWithVirtualFile() {
        val root = testDataPath("otherModuleUsage")
        val compiledJar = compileToJar(root.resolve("dependent"), tempDir)
        val sourceModuleHandle = KaModuleHandle.new<KaSourceModule>()
        buildAnalysisEnvironment {
            projectStructure {
                val dep = libraryModule("dependent") {
                    // Instead of `binaryRoot(compiledJar)`, add a [VirtualFile]
                    binaryVirtualFiles(listOf(findArchiveRoot(compiledJar)))
                }
                sourceModule("main", sourceModuleHandle) {
                    // Instead of `sourceRoot(root.resolve("main"))`, add a [VirtualFile] on-the-fly
                    sourceVirtualFile(createDumbVirtualFile(this@buildAnalysisEnvironment.project, "test.kt", OTHER_MODULE_USAGE_TEXT))
                    regularDependency(dep)
                }
            }
        }.use { environment ->
            checkOtherModuleUsage(environment.sourceModulesWithFiles.getValue(assertNotNull(sourceModuleHandle.module)))
        }
    }

    @Test
    fun testCodeFragment() {
        val contextModuleHandle = KaModuleHandle.new<KaSourceModule>()
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("context", contextModuleHandle) {
                    sourceRoot(testDataPath("codeFragment"))
                }
            }
        }.use { environment ->
            val contextModule = assertNotNull(contextModuleHandle.module)
            val contextFile = environment.singleFileOf("context")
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
    }

    @Test
    fun testNonPhysicalFile() {
        val contextModuleHandle = KaModuleHandle.new<KaSourceModule>()
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("context", contextModuleHandle) {
                    sourceRoot(testDataPath("nonPhysicalFile"))
                }
            }
        }.use { environment ->
            val contextModule = assertNotNull(contextModuleHandle.module)
            val contextFile = environment.singleFileOf("context")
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
    }

    /**
     * The project structure provider creates a fresh [KaNotUnderContentRootModule] on each call for a file outside all registered content
     * roots. These instances must be equal, otherwise
     * [org.jetbrains.kotlin.analysis.low.level.api.fir.state.LLSimpleResolutionStrategyProvider] returns the wrong resolution strategy.
     */
    @Test
    fun testFileNotUnderContentRoot() {
        val root = testDataPath("notUnderContentRoot")
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main") {
                    sourceRoot(root.resolve("src"))
                }
            }
        }.use { environment ->
            val project = environment.project
            val outsideFile = project.findPsiFile(root.resolve("outside").resolve("outside.kt")) as KtFile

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
    }

    @Test
    fun testConflictYetSpecificSourceRoot_java() {
        val root = testDataPath("conflict")
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main") {
                    sourceRoot(root.resolve("dependent").resolve("Foo.java"))
                    sourceRoot(root.resolve("main"))
                }
            }
        }.use { environment ->
            checkConflictUsage(environment.sourceModulesWithFiles.values.single(), KtCallExpression::assertIsCallOf) { symbol ->
                Assertions.assertEquals(KaSymbolOrigin.JAVA_SOURCE, symbol.origin)
            }
        }
    }

    @Test
    fun testConflictYetSpecificSourceRoot_kt() {
        val root = testDataPath("conflict")
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main") {
                    sourceRoot(root.resolve("dependent").resolve("Foo.kt"))
                    sourceRoot(root.resolve("main"))
                }
            }
        }.use { environment ->
            checkConflictUsage(environment.sourceModulesWithFiles.values.single(), KtCallExpression::assertIsSuccessfulCallOf) { symbol ->
                Assertions.assertEquals(KaSymbolOrigin.SOURCE, symbol.origin)
            }
        }
    }

    @Test
    fun testConflict() {
        val root = testDataPath("conflict")
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main") {
                    sourceRoot(root.resolve("dependent"))
                    sourceRoot(root.resolve("main"))
                }
            }
        }.use { environment ->
            checkConflictUsage(environment.sourceModulesWithFiles.values.single(), KtCallExpression::assertIsSuccessfulCallOf) { symbol ->
                Assertions.assertEquals(KaSymbolOrigin.SOURCE, symbol.origin)
            }
        }
    }

    @Test
    fun testJvmLightClasses() = testLightClasses(JvmPlatforms.defaultJvmPlatform) { mainModule ->
        val kotlinPsiClass = mainModule.findKotlinClassAsPsi()
        require(kotlinPsiClass != null)

        val kotlinPsiClassFromFacade = project.findLightClass("org.test.KotlinClass")
        require(kotlinPsiClassFromFacade == kotlinPsiClass)

        checkKotlinPsiClass(kotlinPsiClass)
    }

    @Test
    fun testCommonLightClasses() = testLightClasses(JvmPlatforms.defaultJvmPlatform) { mainModule ->
        val kotlinPsiClass = mainModule.findKotlinClassAsPsi()
        require(kotlinPsiClass != null)

        val kotlinPsiClassFromFacade = project.findLightClass("org.test.KotlinClass")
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
            val itemList = project.findLightClass("org.test.ItemList")!!
            assertEquals("kotlin.collections.AbstractList", itemList.superClass?.qualifiedName)

            val librarySubclass = project.findLightClass("org.test.LibrarySubclass")!!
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
            val ktFile = sourceModulesWithFiles.values.single().single() as KtFile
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
            val abstractList = project.findLibraryClass("kotlin.collections.AbstractList")!!

            val collectionsKt = project.findLibraryClass("kotlin.collections.CollectionsKt")!!
            assertTrue(collectionsKt.findMethodsByName("listOf", true).isNotEmpty())

            val parts = generateSequence(collectionsKt.superClass) { it.superClass }.toList()
            assertTrue(parts.isNotEmpty())
            assertTrue(parts.all { "CollectionsKt__" in it.name!! }, parts.map { it.name }.toString())

            val decompiledFiles = (listOf(abstractList, collectionsKt) + parts).map { project.findDecompiledFile(it) }
            assertEquals(emptyList(), decompiledFiles.filter { it.isStubLoaded }.map { it.name })
            assertEquals(emptyList(), decompiledFiles.filter { it.isContentsLoaded }.map { it.name })

            // The navigation element of the class file is computed on demand
            assertEquals(project.findDecompiledFile(abstractList), abstractList.containingFile.navigationElement)
        }
    }

    @Test
    fun testJavaScriptLightClasses() = testLightClasses(JsPlatforms.defaultJsPlatform) { mainModule ->
        // By default, light classes are not available for non-JVM platforms
        require(mainModule.findKotlinClassAsPsi() == null)

        val unavailableKotlinClassFromFacade = project.findLightClass("org.test.KotlinClass")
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

            val kotlinPsiClassFromFacade = project.findLightClass("org.test.KotlinClass")

            // Inside withMultiplatformLightClassSupport, 'JavaPsiFacade' doesn't return Kotlin LC
            require(kotlinPsiClassFromFacade == null)

            checkKotlinPsiClass(kotlinPsiClass)
        }
    }

    private fun testLightClasses(
        platform: TargetPlatform,
        sourceRoot: Path = testDataPath("lightClasses"),
        libraryRoots: List<Path> = emptyList(),
        withJdk: Boolean = false,
        block: KaEnvironment.(KaModule) -> Unit,
    ) {
        buildAnalysisEnvironment {
            projectStructure {
                defaultTargetPlatform = platform
                val jdkModule = if (withJdk) {
                    libraryModule("JDK") {
                        jdkRoot(Paths.get(System.getProperty("java.home")))
                    }
                } else {
                    null
                }
                val libraryModules = libraryRoots.map { libraryRoot ->
                    libraryModule(libraryRoot.nameWithoutExtension) {
                        binaryRoot(libraryRoot)
                    }
                }
                sourceModule("main") {
                    sourceRoot(sourceRoot)
                    for (dependency in listOfNotNull(jdkModule) + libraryModules) {
                        regularDependency(dependency)
                    }
                }
            }
        }.use { environment ->
            environment.block(environment.sourceModulesWithFiles.keys.single())
        }
    }

    // endregion

    @Test
    fun testJdkRoot() {
        val jdkHome = Paths.get(System.getProperty("java.home"))
        val jdkHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("JDK", jdkHandle) {
                    jdkRoot(jdkHome)
                }
            }
        }.use { environment ->
            // The module exposes the JDK roots as virtual files, not as paths. The tests run on a modular JDK, for which `isJre` doesn't
            // matter.
            val jdk = assertNotNull(jdkHandle.module)
            assertTrue(jdk.isSdk, "A library module with a JDK must be an SDK")
            assertEquals(
                environment.libraryRootUrls(LibraryUtils.findClassesFromJdkHome(jdkHome, isJre = false)),
                jdk.binaryVirtualFiles.map { it.url },
            )
            assertTrue(jdk.binaryRoots.isEmpty())
        }
    }

    @Test
    fun testJdkRootDetectsLayoutOfOldJdks() {
        // A JDK older than 9 keeps its JARs in `jre/lib`, and a JRE, which includes the `jre` directory of a JDK, in `lib`.
        val jdkRtJar = tempDir.resolve("jdk8/jre/lib/rt.jar").createZipArchive()
        val jreRtJar = tempDir.resolve("jre8/lib/rt.jar").createZipArchive()
        val jdkHandle = KaModuleHandle.new<KaLibraryModule>()
        val jreHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("JDK 8", jdkHandle) {
                    jdkRoot(tempDir.resolve("jdk8"))
                }
                libraryModule("JRE 8", jreHandle) {
                    jdkRoot(tempDir.resolve("jre8"))
                }
            }
        }.use { environment ->
            val jdk = assertNotNull(jdkHandle.module)
            val jre = assertNotNull(jreHandle.module)
            assertEquals(environment.libraryRootUrls(listOf(jdkRtJar)), jdk.binaryVirtualFiles.map { it.url })
            assertEquals(environment.libraryRootUrls(listOf(jreRtJar)), jre.binaryVirtualFiles.map { it.url })
            assertNull(assertNotNull(jdkHandle.module).librarySources, "A JDK without `src.zip` must not have sources")
            assertNull(assertNotNull(jreHandle.module).librarySources, "A JRE without `src.zip` must not have sources")
        }
    }

    @Test
    fun testJdkRootAddsSourcesOfOldJdks() {
        // A JDK older than 9 keeps `src.zip` in its home, which is the parent of its `java.home`, the `jre` directory.
        tempDir.resolve("jdk8/jre/lib/rt.jar").createZipArchive()
        val sourceArchive = tempDir.resolve("jdk8/src.zip").createZipArchive("java/lang/Object.java")
        val jdkHandle = KaModuleHandle.new<KaLibraryModule>()
        val jreHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("JDK 8", jdkHandle) {
                    jdkRoot(tempDir.resolve("jdk8"))
                }
                libraryModule("JDK 8 given as its JRE", jreHandle) {
                    jdkRoot(tempDir.resolve("jdk8/jre"))
                }
            }
        }.use {
            val objectSource = findArchiveEntry(sourceArchive, "java/lang/Object.java")
            for (handle in listOf(jdkHandle, jreHandle)) {
                val jdk = assertNotNull(handle.module)
                val librarySources = assertNotNull(jdk.librarySources, "The sources of `${jdk.libraryName}` must be found")
                assertTrue(objectSource in librarySources.contentScope)
            }
        }
    }

    @Test
    fun testJdkRootAddsSourcesOfModularJdk() {
        val jdkHome = Paths.get(System.getProperty("java.home"))
        val sourceArchive = jdkHome.resolve("lib/src.zip")
        Assumptions.assumeTrue(sourceArchive.isRegularFile(), "The runtime JDK has no `src.zip`")
        val jdkHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("JDK", jdkHandle) {
                    jdkRoot(jdkHome)
                }
            }
        }.use { environment ->
            val librarySources = assertNotNull(assertNotNull(jdkHandle.module).librarySources)
            val objectSource = findArchiveEntry(sourceArchive, "java.base/java/lang/Object.java")
            assertTrue(objectSource in librarySources.contentScope)

            val objectSourceFile = assertNotNull(PsiManager.getInstance(environment.project).findFile(objectSource))
            val objectSourceModule = KotlinProjectStructureProvider.getModule(environment.project, objectSourceFile, useSiteModule = null)
            assertSame(librarySources, objectSourceModule)
        }
    }

    @Test
    fun testJdkRootWithoutClassRootsFails() {
        val notAJdk = tempDir.resolve("notAJdk").createDirectories()

        assertThrows<IllegalArgumentException> {
            buildAnalysisEnvironment {
                projectStructure {
                    libraryModule("JDK") {
                        jdkRoot(notAJdk)
                    }
                }
            }
        }
    }

    @Test
    fun testLibraryCanOnlyContainOneJdk() {
        tempDir.resolve("jdk8/jre/lib/rt.jar").createZipArchive()
        tempDir.resolve("jre8/lib/rt.jar").createZipArchive()

        assertThrows<IllegalArgumentException> {
            buildAnalysisEnvironment {
                projectStructure {
                    libraryModule("JDK") {
                        jdkRoot(tempDir.resolve("jdk8"))
                        jdkRoot(tempDir.resolve("jre8"))
                    }
                }
            }
        }
    }

    @Test
    fun testJdkRequiresJvmPlatform() {
        assertThrows<IllegalArgumentException> {
            buildAnalysisEnvironment {
                projectStructure {
                    libraryModule("JDK") {
                        jdkRoot(Paths.get(System.getProperty("java.home")))
                        targetPlatform = CommonPlatforms.defaultCommonPlatform
                    }
                }
            }
        }
    }

    @Test
    fun testIsSdkIsDerivedAndCanBeOverridden() {
        val androidJar = tempDir.resolve("android.jar").createZipArchive()
        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()
        val androidHandle = KaModuleHandle.new<KaLibraryModule>()
        val jdkHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("library", libraryHandle) {
                    binaryRoot(androidJar)
                }
                libraryModule("android", androidHandle) {
                    binaryRoot(androidJar)
                    isSdk = true
                }
                libraryModule("JDK as a plain library", jdkHandle) {
                    jdkRoot(Paths.get(System.getProperty("java.home")))
                    isSdk = false
                }
            }
        }.use {
            assertFalse(assertNotNull(libraryHandle.module).isSdk, "A library module without a JDK must not be an SDK by default")
            assertTrue(assertNotNull(androidHandle.module).isSdk, "An explicit `isSdk` must mark the library as an SDK")
            assertFalse(assertNotNull(jdkHandle.module).isSdk, "An explicit `isSdk` must override the one derived from the JDK")
        }
    }

    @Test
    fun testLibraryBinaryRoots() {
        val jar = tempDir.resolve("library.jar").createZipArchive()
        val klib = tempDir.resolve("library.klib").createZipArchive("default/manifest")
        val unpackedKlib = tempDir.resolve("unpacked.klib").createDirectories()
        val classes = tempDir.resolve("classes").createDirectories()
        val virtualJar = tempDir.resolve("virtual.jar").createZipArchive()
        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()
        lateinit var builderRootUrls: List<String>

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("library", libraryHandle) {
                    binaryRoot(jar)
                    binaryRoots(listOf(klib, unpackedKlib, tempDir.resolve("missing.jar")))
                    binaryVirtualFile(findLocalFile(classes))
                    binaryVirtualFiles(listOf(findArchiveRoot(virtualJar)))
                    builderRootUrls = binaryRoots.map { it.url }
                }
            }
        }.use {
            // JAR and KLIB archives are looked up in the JAR file system, and other paths, including an unpacked KLIB with the `.klib`
            // extension, in the local file system. A missing path is ignored.
            val expectedRootUrls = listOf(
                findArchiveRoot(jar).url,
                findArchiveRoot(klib).url,
                findLocalFile(unpackedKlib).url,
                findLocalFile(classes).url,
                findArchiveRoot(virtualJar).url,
            )
            assertEquals(expectedRootUrls, builderRootUrls)

            val library = assertNotNull(libraryHandle.module)
            assertEquals(expectedRootUrls, library.binaryVirtualFiles.map { it.url })
            assertTrue(library.binaryRoots.isEmpty())
        }
    }

    @Test
    @OptIn(StandaloneWorkaroundApi::class)
    fun testLibraryScopeConstructionMode() {
        val root = tempDir.resolve("classes").createDirectories()
        val defaultHandle = KaModuleHandle.new<KaLibraryModule>()
        val explicitHandle = KaModuleHandle.new<KaLibraryModule>()
        val otherCallHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                assertEquals(StandaloneLibraryScopeConstructionMode.ParentTraversal, defaultLibraryScopeConstructionMode)
                libraryModule("default", defaultHandle) {
                    binaryRoot(root)
                }
                libraryModule("explicit", explicitHandle) {
                    binaryRoot(root)
                    libraryScopeConstructionMode = StandaloneLibraryScopeConstructionMode.Trie
                }

                // The default is applied when the environment is built, so it also applies to the modules declared before it.
                defaultLibraryScopeConstructionMode = StandaloneLibraryScopeConstructionMode.Enumeration
            }
            projectStructure {
                // The default is local to each `projectStructure` call.
                libraryModule("otherCall", otherCallHandle) {
                    binaryRoot(root)
                }
            }
        }.use {
            val defaultScope = assertNotNull(defaultHandle.module).baseContentScope.toString()
            assertTrue(defaultScope.startsWith("Enumeration-based"), defaultScope)

            val explicitScope = assertNotNull(explicitHandle.module).baseContentScope.toString()
            assertTrue(explicitScope.startsWith("Trie-based"), explicitScope)

            val otherCallScope = assertNotNull(otherCallHandle.module).baseContentScope.toString()
            assertFalse(otherCallScope.startsWith("Enumeration-based"), otherCallScope)
        }
    }

    @Test
    fun testBaseContentScope() {
        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()
        val sourceHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("library", libraryHandle) {
                    binaryRoot(tempDir.resolve("library.jar").createZipArchive())
                    baseContentScope = GlobalSearchScope.EMPTY_SCOPE
                }
                sourceModule("source", sourceHandle) {
                    sourceRoot(testDataPath("otherModuleUsage"))
                    baseContentScope = GlobalSearchScope.EMPTY_SCOPE
                }
            }
        }.use {
            assertSame(GlobalSearchScope.EMPTY_SCOPE, assertNotNull(libraryHandle.module).baseContentScope)
            assertSame(GlobalSearchScope.EMPTY_SCOPE, assertNotNull(sourceHandle.module).baseContentScope)
        }
    }

    @Test
    fun testLibrarySources() {
        val root = testDataPath("otherModuleUsage")
        val compiledJar = compileToJar(root.resolve("dependent"), tempDir)

        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()
        buildAnalysisEnvironment {
            projectStructure {
                val base = libraryModule("base")
                libraryModule("dependent", libraryHandle) {
                    binaryRoot(compiledJar)
                    sourceRoot(root.resolve("dependent"))
                    regularDependency(base)
                    targetPlatform = JvmPlatforms.jvm8
                }
                sourceModule("main") {
                    sourceRoot(root.resolve("main"))
                    regularDependency(libraryHandle)
                }
            }
        }.use { environment ->
            val library = assertNotNull(libraryHandle.module)
            assertEquals(environment.libraryRootUrls(listOf(compiledJar)), library.binaryVirtualFiles.map { it.url })
            assertTrue(library.binaryRoots.isEmpty())

            // The library sources have the same name, platform, and dependencies as the library.
            val librarySources = assertNotNull(library.librarySources)
            assertSame(library, librarySources.binaryLibrary)
            assertEquals(library.libraryName, librarySources.libraryName)
            assertEquals(library.targetPlatform, librarySources.targetPlatform)
            assertEquals(library.directRegularDependencies, librarySources.directRegularDependencies)
            assertEquals(library.directDependsOnDependencies, librarySources.directDependsOnDependencies)
            assertEquals(library.directFriendDependencies, librarySources.directFriendDependencies)
            assertTrue(librarySources in environment.allModules)

            val sourceFile = environment.project.findPsiFile(root.resolve("dependent/dependent.kt"))
            assertTrue(sourceFile.virtualFile in librarySources.contentScope)
            val sourceFileModule = KotlinProjectStructureProvider.getModule(environment.project, sourceFile, useSiteModule = null)
            Assertions.assertInstanceOf(KaLibrarySourceModule::class.java, sourceFileModule)
            assertSame(librarySources, sourceFileModule)

            environment.singleFileOf("main").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
        }
    }

    @Test
    fun testLibrarySourcesFromVirtualFiles() {
        val root = testDataPath("otherModuleUsage")
        val compiledJar = compileToJar(root.resolve("dependent"), tempDir)
        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()

        buildAnalysisEnvironment {
            projectStructure {
                libraryModule("dependent", libraryHandle) {
                    binaryVirtualFile(findArchiveRoot(compiledJar))
                    sourceVirtualFiles(listOf(findLocalFile(root.resolve("dependent"))))
                }
            }
        }.use { environment ->
            val librarySources = assertNotNull(assertNotNull(libraryHandle.module).librarySources)
            val sourceFile = environment.project.findPsiFile(root.resolve("dependent/dependent.kt"))
            assertTrue(sourceFile.virtualFile in librarySources.contentScope)
        }
    }

    @Test
    fun testSourceRoots() {
        val sourceDirectory = tempDir.resolve("src").createDirectories()
        val kotlinFile = sourceDirectory.resolve("a.kt").apply { writeText("fun a() {}") }
        val javaFile = sourceDirectory.resolve("sub").createDirectories().resolve("B.java").apply { writeText("class B {}") }
        val scriptFile = sourceDirectory.resolve("c.kts").apply { writeText("val c = 1") }
        val textFile = sourceDirectory.resolve("readme.txt").apply { writeText("readme") }
        val singleFile = tempDir.resolve("single.kt").apply { writeText("fun single() {}") }
        val virtualFile = tempDir.resolve("virtual.kt").apply { writeText("fun virtual() {}") }
        val virtualDirectory = tempDir.resolve("virtualDirectory").createDirectories()
        val virtualDirectoryFile = virtualDirectory.resolve("d.kt").apply { writeText("fun d() {}") }
        val sourceHandle = KaModuleHandle.new<KaSourceModule>()
        lateinit var builderSourceRoots: List<VirtualFile>

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", sourceHandle) {
                    sourceRoot(sourceDirectory)
                    sourceRoots(listOf(singleFile, textFile, tempDir.resolve("missing.kt")))
                    sourceVirtualFile(findLocalFile(virtualFile))
                    sourceVirtualFiles(listOf(findLocalFile(virtualDirectory)))
                    builderSourceRoots = sourceRoots.toList()
                }
            }
        }.use { environment ->
            // A directory contributes its `.kt`, `.kts`, and `.java` files in any order. The other roots follow in the order in which they
            // were added. Other files and missing paths are ignored.
            val directoryFiles = listOf(kotlinFile, javaFile, scriptFile).map(::findLocalFile)
            assertEquals(directoryFiles.toSet(), builderSourceRoots.take(directoryFiles.size).toSet())
            assertEquals(
                listOf(singleFile, virtualFile, virtualDirectoryFile).map(::findLocalFile),
                builderSourceRoots.drop(directoryFiles.size),
            )

            val sourceModule = assertNotNull(sourceHandle.module)
            val moduleFiles = environment.sourceModulesWithFiles.getValue(sourceModule).map { it.virtualFile }
            assertEquals(builderSourceRoots.sortedBy { it.path }, moduleFiles)

            // The default content scope consists of exactly the module's source files.
            for (file in moduleFiles) {
                assertTrue(file in sourceModule.baseContentScope)
            }
            assertFalse(findLocalFile(textFile) in sourceModule.baseContentScope)
        }
    }

    @Test
    fun testLanguageVersionOfSourceAndScriptModules() {
        val firstScript = tempDir.resolve("first.kts").apply { writeText(SCRIPT_TEXT) }
        val secondScript = tempDir.resolve("second.kts").apply { writeText(SCRIPT_TEXT) }
        val defaultSourceHandle = KaModuleHandle.new<KaSourceModule>()
        val explicitSourceHandle = KaModuleHandle.new<KaSourceModule>()
        val defaultScriptHandle = KaModuleHandle.new<KaScriptModule>()
        val explicitScriptHandle = KaModuleHandle.new<KaScriptModule>()

        // Several `languageVersion` calls configure the same settings, and a later call overrides an earlier one.
        val configure: KaLanguageVersionBuilder.() -> Unit = {
            version = LanguageVersion.KOTLIN_2_0
            enable(LanguageFeature.ContextParameters)
        }
        val reconfigure: KaLanguageVersionBuilder.() -> Unit = {
            apiVersion = ApiVersion.KOTLIN_1_9
            disable(LanguageFeature.ContextParameters)
        }

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("default", defaultSourceHandle)
                sourceModule("explicit", explicitSourceHandle) {
                    languageVersion(configure)
                    languageVersion(reconfigure)
                }
                scriptModule(firstScript, defaultScriptHandle)
                scriptModule(secondScript, explicitScriptHandle) {
                    languageVersion(configure)
                    languageVersion(reconfigure)
                }
            }
        }.use {
            // Without any settings, the language version is the latest stable one, and the API version follows it.
            val defaultSettings = listOf(
                assertNotNull(defaultSourceHandle.module).languageVersionSettings,
                assertNotNull(defaultScriptHandle.module).languageVersionSettings,
            )
            for (settings in defaultSettings) {
                assertEquals(LanguageVersion.LATEST_STABLE, settings.languageVersion)
                assertEquals(ApiVersion.createByLanguageVersion(LanguageVersion.LATEST_STABLE), settings.apiVersion)
            }

            val explicitSettings = listOf(
                assertNotNull(explicitSourceHandle.module).languageVersionSettings,
                assertNotNull(explicitScriptHandle.module).languageVersionSettings,
            )
            for (settings in explicitSettings) {
                assertEquals(LanguageVersion.KOTLIN_2_0, settings.languageVersion)
                assertEquals(ApiVersion.KOTLIN_1_9, settings.apiVersion)
                assertEquals(LanguageFeature.State.DISABLED, settings.getFeatureSupport(LanguageFeature.ContextParameters))
            }
        }
    }

    @Test
    fun testScriptModuleFromFile() {
        val scriptPath = tempDir.resolve("script.kts").apply { writeText(SCRIPT_TEXT) }
        val scriptHandle = KaModuleHandle.new<KaScriptModule>()

        buildAnalysisEnvironment {
            projectStructure {
                scriptModule(scriptPath, scriptHandle)
            }
        }.use { environment ->
            val script = assertNotNull(scriptHandle.module)
            assertTrue(script in environment.allModules)
            assertEquals(FileUtil.toSystemIndependentName(scriptPath.toAbsolutePath().toString()), script.file.virtualFile.path)
            assertEquals(SCRIPT_TEXT, script.file.text)
            script.file.assertIsFileOfScriptModule(environment, script)
        }
    }

    @Test
    fun testScriptModuleFromVirtualFile() {
        val scriptPath = tempDir.resolve("script.kts").apply { writeText(SCRIPT_TEXT) }
        lateinit var scriptFile: VirtualFile
        lateinit var scriptHandle: KaModuleHandle<KaScriptModule>

        buildAnalysisEnvironment {
            projectStructure {
                scriptFile = findLocalFile(scriptPath)
                scriptHandle = scriptModule(scriptFile)
            }
        }.use { environment ->
            val script = assertNotNull(scriptHandle.module)
            assertTrue(script in environment.allModules)
            assertEquals(scriptFile, script.file.virtualFile)
            assertEquals(SCRIPT_TEXT, script.file.text)
            script.file.assertIsFileOfScriptModule(environment, script)
        }
    }

    @Test
    fun testScriptModuleRequiresScript() {
        val sourcePath = tempDir.resolve("source.kt").apply { writeText("fun foo() = 1") }
        val declarations = listOf<KaProjectStructureBuilder.() -> Unit>(
            { scriptModule(tempDir.resolve("missing.kts")) },
            { scriptModule(tempDir) },
            { scriptModule(sourcePath) },
            { scriptModule(findLocalFile(tempDir)) },
            { scriptModule(findLocalFile(sourcePath)) },
        )

        for (declaration in declarations) {
            assertThrows<IllegalArgumentException> {
                buildAnalysisEnvironment {
                    projectStructure(declaration)
                }
            }
        }
    }

    @Test
    fun testDeclarationsReturnHandles() {
        // Any extension other than `.kt` makes a file a script, including `.main.kts`.
        val firstScript = tempDir.resolve("first.main.kts").apply { writeText(SCRIPT_TEXT) }
        val secondScript = tempDir.resolve("second.kts").apply { writeText(SCRIPT_TEXT) }
        val sourceHandle = KaModuleHandle.new<KaSourceModule>()
        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()
        val scriptHandle = KaModuleHandle.new<KaScriptModule>()
        lateinit var freshHandles: List<KaModuleHandle<KaModule>>

        buildAnalysisEnvironment {
            projectStructure {
                // The overloads with a `handle` parameter return the passed handle.
                assertSame(sourceHandle, sourceModule("source", sourceHandle))
                assertSame(libraryHandle, libraryModule("library", libraryHandle))
                assertSame(scriptHandle, scriptModule(firstScript, scriptHandle))

                // The other overloads return fresh handles, which are declared, but don't have a module until the environment is built.
                freshHandles = listOf(sourceModule("freshSource"), libraryModule("freshLibrary"), scriptModule(findLocalFile(secondScript)))
                for (handle in freshHandles) {
                    assertTrue(handle.isDeclared)
                    assertNull(handle.module)
                }
            }
        }.use { environment ->
            val modules = (listOf(sourceHandle, libraryHandle, scriptHandle) + freshHandles).map { assertNotNull(it.module) }
            assertEquals(modules, environment.allModules)
        }
    }

    @Test
    fun testHandleCreatedOutsideOfBuilder() {
        val root = testDataPath("otherModuleUsage")
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        assertFalse(mainHandle.isDeclared)
        assertNull(mainHandle.module)
        assertEquals("KaModuleHandle(not declared)", mainHandle.toString())

        buildAnalysisEnvironment {
            projectStructure {
                val dependent = sourceModule("dependent") {
                    sourceRoot(root.resolve("dependent"))
                }
                sourceModule("main", mainHandle) {
                    sourceRoot(root.resolve("main"))
                    regularDependency(dependent)
                }

                assertTrue(mainHandle.isDeclared)
                assertNull(mainHandle.module, "A module must not be available before the environment is built")
                assertEquals("KaModuleHandle(declared, 'main')", mainHandle.toString())
            }
        }.use { environment ->
            val main = assertNotNull(mainHandle.module)
            assertTrue(mainHandle.isDeclared)
            assertEquals("KaModuleHandle(constructed, 'main')", mainHandle.toString())
            assertEquals("main", main.name)
            assertTrue(main in environment.allModules)

            val ktFile = environment.sourceModulesWithFiles.getValue(main).single() as KtFile
            ktFile.findDescendantOfType<KtCallExpression>()!!.assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
        }
    }

    @Test
    fun testHandleCannotBeDeclaredTwice() {
        val scriptPath = tempDir.resolve("script.kts").apply { writeText(SCRIPT_TEXT) }
        val declarations = listOf<KaProjectStructureBuilder.() -> Unit>(
            {
                val handle = KaModuleHandle.new<KaSourceModule>()
                sourceModule("first", handle)
                sourceModule("second", handle)
            },
            {
                val handle = KaModuleHandle.new<KaLibraryModule>()
                libraryModule("first", handle)
                libraryModule("second", handle)
            },
            {
                val handle = KaModuleHandle.new<KaScriptModule>()
                scriptModule(scriptPath, handle)
                scriptModule(findLocalFile(scriptPath), handle)
            },
        )

        for (declaration in declarations) {
            assertThrows<IllegalArgumentException> {
                buildAnalysisEnvironment {
                    projectStructure(declaration)
                }
            }
        }
    }

    @Test
    fun testHandleCannotBeDeclaredInTwoEnvironments() {
        val handle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("first", handle)
            }
        }.use {
            assertThrows<IllegalArgumentException> {
                buildAnalysisEnvironment {
                    projectStructure {
                        sourceModule("second", handle)
                    }
                }
            }
            assertTrue(handle.module != null, "A failed build must not reset handles declared in another environment")
        }
    }

    @Test
    fun testUndeclaredDependencyHandleFailsAndResetsHandles() {
        val root = testDataPath("otherModuleUsage")
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val undeclaredHandle = KaModuleHandle.new<KaSourceModule>()
        lateinit var failedProject: Project

        assertThrows<IllegalArgumentException> {
            buildAnalysisEnvironment {
                failedProject = project
                projectStructure {
                    sourceModule("main", mainHandle) {
                        sourceRoot(root.resolve("main"))
                        regularDependency(undeclaredHandle)
                    }
                }
            }
        }
        assertTrue(failedProject.isDisposed, "A failed build must dispose the project")
        assertFalse(mainHandle.isDeclared)
        assertNull(mainHandle.module)

        // The failed build resets the handle, so it can be declared again.
        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    sourceRoot(root.resolve("main"))
                }
            }
        }.use {
            assertNotNull(mainHandle.module)
        }
    }

    @Test
    fun testFailedInitDisposesProjectAndResetsHandles() {
        val handle = KaModuleHandle.new<KaSourceModule>()
        lateinit var failedProject: Project

        val exception = assertThrows<IllegalStateException> {
            buildAnalysisEnvironment {
                failedProject = project
                projectStructure {
                    sourceModule("main", handle)
                }
                error("The init block fails")
            }
        }
        assertEquals("The init block fails", exception.message)
        assertTrue(failedProject.isDisposed, "A failed init block must dispose the project")
        assertFalse(handle.isDeclared)
        assertNull(handle.module)
    }

    @Test
    fun testSelfDependencyFails() {
        val handle = KaModuleHandle.new<KaSourceModule>()

        assertThrows<IllegalArgumentException> {
            buildAnalysisEnvironment {
                projectStructure {
                    sourceModule("main", handle) {
                        regularDependency(handle)
                    }
                }
            }
        }
        assertFalse(handle.isDeclared)
    }

    @Test
    fun testCyclicDependency() {
        val a = tempDir.resolve("a").createDirectories().resolve("a.kt").apply { writeText("fun a() { b() }") }
        val b = tempDir.resolve("b").createDirectories().resolve("b.kt").apply { writeText("fun b() { a() }") }

        val bHandle = KaModuleHandle.new<KaSourceModule>()
        val aHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("a", aHandle) {
                    sourceRoot(a)
                    regularDependency(bHandle)
                }
                sourceModule("b", bHandle) {
                    sourceRoot(b)
                    regularDependency(aHandle)
                }
            }
        }.use { environment ->
            val aModule = assertNotNull(aHandle.module)
            val bModule = assertNotNull(bHandle.module)
            assertEquals(listOf(bModule), aModule.directRegularDependencies)
            assertEquals(listOf(aModule), bModule.directRegularDependencies)

            environment.singleFileOf("a").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("b")))
            environment.singleFileOf("b").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("a")))
        }
    }

    @Test
    fun testLambdaDependency() {
        val root = testDataPath("otherModuleUsage")
        val dependent = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main") {
                    sourceRoot(root.resolve("main"))
                    regularDependency { dependent }
                }
                sourceModule("dependent", dependent) {
                    sourceRoot(root.resolve("dependent"))
                }
            }
        }.use { environment ->
            environment.singleFileOf("main").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
        }
    }

    @Test
    fun testDependencyKinds() {
        val regularHandle = KaModuleHandle.new<KaSourceModule>()
        val dependsOnHandle = KaModuleHandle.new<KaSourceModule>()
        val friendHandle = KaModuleHandle.new<KaSourceModule>()
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val lambdaMainHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    regularDependency(regularHandle)
                    dependsOnDependency(dependsOnHandle)
                    friendDependency(friendHandle)
                }
                sourceModule("lambdaMain", lambdaMainHandle) {
                    regularDependency { regularHandle }
                    dependsOnDependency { dependsOnHandle }
                    friendDependency { friendHandle }
                }
                sourceModule("regular", regularHandle)
                sourceModule("dependsOn", dependsOnHandle)
                sourceModule("friend", friendHandle)
            }
        }.use {
            for (module in listOf(mainHandle, lambdaMainHandle).map { assertNotNull(it.module) }) {
                assertEquals(listOf(assertNotNull(regularHandle.module)), module.directRegularDependencies)
                assertEquals(listOf(assertNotNull(dependsOnHandle.module)), module.directDependsOnDependencies)
                assertEquals(listOf(assertNotNull(friendHandle.module)), module.directFriendDependencies)
            }
        }
    }

    @Test
    fun testDefaultTargetPlatformIsUsedByModules() {
        val root = testDataPath("otherModuleUsage")
        val jvmHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", jvmHandle)
            }
        }.use {
            assertEquals(JvmPlatforms.defaultJvmPlatform, assertNotNull(jvmHandle.module).targetPlatform, "The default must be JVM")
        }

        val outsideFile = tempDir.resolve("outside.kt").apply { writeText("fun outside() {}") }
        val defaultHandle = KaModuleHandle.new<KaSourceModule>()
        val explicitHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", defaultHandle) {
                    sourceRoot(root.resolve("main"))
                }
                sourceModule("explicit", explicitHandle) {
                    targetPlatform = JsPlatforms.defaultJsPlatform
                }

                // The default is applied when the environment is built, so it also applies to the modules declared before it.
                defaultTargetPlatform = CommonPlatforms.defaultCommonPlatform
            }
        }.use { environment ->
            assertEquals(CommonPlatforms.defaultCommonPlatform, assertNotNull(defaultHandle.module).targetPlatform)
            assertEquals(JsPlatforms.defaultJsPlatform, assertNotNull(explicitHandle.module).targetPlatform)

            // The modules which the Analysis API creates on its own always use the default JVM platform.
            val outsideModule = KotlinProjectStructureProvider.getModule(
                environment.project,
                environment.project.findPsiFile(outsideFile),
                useSiteModule = null,
            )
            Assertions.assertInstanceOf(KaNotUnderContentRootModule::class.java, outsideModule)
            assertEquals(JvmPlatforms.defaultJvmPlatform, outsideModule.targetPlatform)
        }
    }

    @Test
    fun testAllModulesAndSourceModulesWithFiles() {
        val mainFile = tempDir.resolve("main.kt").apply { writeText("fun main() {}") }
        val scriptPath = tempDir.resolve("script.kts").apply { writeText(SCRIPT_TEXT) }
        val librarySources = tempDir.resolve("librarySources").createDirectories()
        librarySources.resolve("library.kt").writeText("fun library() {}")
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val libraryHandle = KaModuleHandle.new<KaLibraryModule>()
        val scriptHandle = KaModuleHandle.new<KaScriptModule>()
        val emptyHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    sourceRoot(mainFile)
                    regularDependency(libraryHandle)
                }
                libraryModule("library", libraryHandle) {
                    binaryRoot(tempDir.resolve("library.jar").createZipArchive())
                    sourceRoot(librarySources)
                }
                scriptModule(scriptPath, scriptHandle)
                sourceModule("empty", emptyHandle)
            }
        }.use { environment ->
            val main = assertNotNull(mainHandle.module)
            val library = assertNotNull(libraryHandle.module)
            val empty = assertNotNull(emptyHandle.module)

            // The modules are in the order in which they were declared, and the library sources follow their library.
            assertEquals(
                listOf(main, library, assertNotNull(library.librarySources), assertNotNull(scriptHandle.module), empty),
                environment.allModules,
            )

            // Only source modules are included, not script modules or library sources.
            assertEquals(listOf(main, empty), environment.sourceModulesWithFiles.keys.toList())
            assertEquals(listOf(findLocalFile(mainFile)), environment.sourceModulesWithFiles.getValue(main).map { it.virtualFile })
            assertEquals(emptyList(), environment.sourceModulesWithFiles.getValue(empty))
        }
    }

    @Test
    fun testCloseDisposesProject() {
        lateinit var builderProject: Project
        val environment = buildAnalysisEnvironment {
            builderProject = project
        }
        assertSame(builderProject, environment.project, "The builder's project must be the project of the environment")

        assertFalse(environment.project.isDisposed)
        environment.close()
        assertTrue(environment.project.isDisposed)

        // Closing the environment again has no effect.
        environment.close()
        assertTrue(environment.project.isDisposed)
    }

    @Test
    fun testCoreApplicationEnvironment() {
        val file = tempDir.resolve("file.kt").apply { writeText("fun foo() {}") }

        buildAnalysisEnvironment().use { environment ->
            val coreApplicationEnvironment = environment.coreApplicationEnvironment
            assertSame(ApplicationManager.getApplication(), coreApplicationEnvironment.application)

            val virtualFile = assertNotNull(coreApplicationEnvironment.localFileSystem.findFileByNioFile(file))
            assertEquals("file.kt", virtualFile.name)
        }
    }

    @Test
    fun testCacheCleaner() {
        buildAnalysisEnvironment().use { environment ->
            assertNull(
                environment.project.serviceOrNull<KaFirCacheCleaner>(),
                "The cache cleaner must not be registered without `enableCacheCleaner()`",
            )
        }

        buildAnalysisEnvironment {
            enableCacheCleaner()
        }.use { environment ->
            assertNotNull(
                environment.project.serviceOrNull<KaFirCacheCleaner>(),
                "The cache cleaner must be registered with `enableCacheCleaner()`",
            )
        }
    }

    @Test
    fun testSeveralProjectStructureCalls() {
        val root = testDataPath("otherModuleUsage")
        val dependentHandle = KaModuleHandle.new<KaSourceModule>()
        val mainHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    sourceRoot(root.resolve("main"))
                    regularDependency(dependentHandle)
                }
            }
            projectStructure {
                sourceModule("dependent", dependentHandle) {
                    sourceRoot(root.resolve("dependent"))
                }

                // The defaults are local to each `projectStructure` call, so this one doesn't affect `main`.
                defaultTargetPlatform = CommonPlatforms.defaultCommonPlatform
            }
        }.use { environment ->
            val main = assertNotNull(mainHandle.module)
            val dependent = assertNotNull(dependentHandle.module)
            assertEquals(listOf(main, dependent), environment.allModules)
            assertEquals(listOf(dependent), main.directRegularDependencies)
            assertEquals(JvmPlatforms.defaultJvmPlatform, main.targetPlatform)
            assertEquals(CommonPlatforms.defaultCommonPlatform, dependent.targetPlatform)

            environment.singleFileOf("main").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
        }
    }

    @Test
    fun testLanguageVersionDefaultsAndOverrides() {
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val otherHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    languageVersion {
                        apiVersion = ApiVersion.KOTLIN_2_0
                        disable(LanguageFeature.ContextParameters)
                    }
                }
                sourceModule("other", otherHandle)

                // The defaults are set after the modules are declared, but still apply to them.
                defaultLanguageVersion {
                    version = LanguageVersion.KOTLIN_2_2
                    enable(LanguageFeature.ContextParameters)
                }
            }
        }.use {
            val main = assertNotNull(mainHandle.module).languageVersionSettings
            assertEquals(LanguageVersion.KOTLIN_2_2, main.languageVersion)
            assertEquals(ApiVersion.KOTLIN_2_0, main.apiVersion)
            assertEquals(LanguageFeature.State.DISABLED, main.getFeatureSupport(LanguageFeature.ContextParameters))

            // Without an explicit API version, the API version follows the language version.
            val other = assertNotNull(otherHandle.module).languageVersionSettings
            assertEquals(LanguageVersion.KOTLIN_2_2, other.languageVersion)
            assertEquals(ApiVersion.KOTLIN_2_2, other.apiVersion)
            assertEquals(LanguageFeature.State.ENABLED, other.getFeatureSupport(LanguageFeature.ContextParameters))
        }
    }

    @Test
    fun testLanguageVersionDefaultsAreLocalToProjectStructureCall() {
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val otherHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                defaultLanguageVersion {
                    version = LanguageVersion.KOTLIN_2_0
                }
                sourceModule("main", mainHandle)
            }
            projectStructure {
                sourceModule("other", otherHandle)
            }
        }.use {
            assertEquals(LanguageVersion.KOTLIN_2_0, assertNotNull(mainHandle.module).languageVersionSettings.languageVersion)

            // The second call starts with fresh defaults.
            assertEquals(LanguageVersion.LATEST_STABLE, assertNotNull(otherHandle.module).languageVersionSettings.languageVersion)
        }
    }

    @Test
    fun testAnalysisFlagDefaultsAndOverrides() {
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val otherHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                defaultLanguageVersion {
                    enable(AnalysisFlags.allowKotlinPackage)
                    disable(AnalysisFlags.expandTypeAliasesInTypeResolution)
                }
                sourceModule("main", mainHandle) {
                    languageVersion {
                        enable(AnalysisFlags.expandTypeAliasesInTypeResolution)
                    }
                }
                sourceModule("other", otherHandle)
            }
        }.use {
            val main = assertNotNull(mainHandle.module).languageVersionSettings
            assertTrue(main.getFlag(AnalysisFlags.allowKotlinPackage))
            assertTrue(main.getFlag(AnalysisFlags.expandTypeAliasesInTypeResolution))

            // `expandTypeAliasesInTypeResolution` is enabled by default, so the defaults disable it.
            val other = assertNotNull(otherHandle.module).languageVersionSettings
            assertTrue(other.getFlag(AnalysisFlags.allowKotlinPackage))
            assertFalse(other.getFlag(AnalysisFlags.expandTypeAliasesInTypeResolution))
        }
    }

    @Test
    fun testApiVersionGreaterThanLanguageVersionFails() {
        assertThrows<IllegalArgumentException> {
            buildAnalysisEnvironment {
                projectStructure {
                    defaultLanguageVersion {
                        version = LanguageVersion.KOTLIN_2_0
                        apiVersion = ApiVersion.KOTLIN_2_2
                    }
                    sourceModule("main")
                }
            }
        }
    }

    @Test
    fun testResolveExtensionProvider() {
        val main = tempDir.resolve("main").createDirectories().resolve("main.kt").apply {
            writeText("import generated.generatedFunction\n\nfun main() { generatedFunction() }")
        }
        val generatedFile = KaResolveExtensionFileForTests(
            fileName = "generated.kt",
            packageName = FqName("generated"),
            topLevelClassifiersNames = emptySet(),
            topLevelCallableNames = setOf("generatedFunction"),
            fileText = "package generated\n\nfun generatedFunction() {}",
        )
        val mainHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    sourceRoot(main)
                }
            }
            extensions {
                resolveExtensionProvider { module ->
                    if (module != mainHandle.module) return@resolveExtensionProvider emptyList()
                    listOf(KaResolveExtensionForTest(listOf(generatedFile), setOf(FqName("generated")), GlobalSearchScope.EMPTY_SCOPE))
                }
            }
        }.use { environment ->
            environment.singleFileOf("main").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName("generated"), Name.identifier("generatedFunction")))
        }
    }

    @Test
    fun testContentScopeRefinersFromSeveralExtensionsCalls() {
        val main = tempDir.resolve("main").createDirectories().resolve("main.kt").apply { writeText("fun main() {}") }
        val first = tempDir.resolve("first.kt").apply { writeText("fun first() {}") }
        val second = tempDir.resolve("second.kt").apply { writeText("fun second() {}") }
        val mainHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    sourceRoot(main)
                }
            }
            extensions {
                contentScopeRefiner(FileEnlargingContentScopeRefiner(mainHandle, first))
            }
            extensions {
                contentScopeRefiner(FileEnlargingContentScopeRefiner(mainHandle, second))
            }
        }.use { environment ->
            val contentScope = assertNotNull(mainHandle.module).contentScope
            assertTrue(environment.project.findPsiFile(first).virtualFile in contentScope)
            assertTrue(environment.project.findPsiFile(second).virtualFile in contentScope)
        }
    }

    @Test
    fun testGlobalSearchScopeMergeStrategy() {
        val receivedScopes = mutableListOf<List<MarkerScope>>()

        buildAnalysisEnvironment {
            extensions {
                globalSearchScopeMergeStrategy(MarkerScope::class) { scopes, _ ->
                    receivedScopes += scopes
                    listOf(MarkerScope("merged"))
                }
            }
        }.use { environment ->
            val first = MarkerScope("first")
            val second = MarkerScope("second")
            KaGlobalSearchScopeMerger.getInstance(environment.project).union(listOf(first, GlobalSearchScope.EMPTY_SCOPE, second))

            // Only the scopes of the target type are passed to the strategy.
            assertEquals(listOf(listOf(first, second)), receivedScopes)
        }
    }

    @Test
    fun testInlineDependencyDeclaration() {
        val root = testDataPath("otherModuleUsage")
        val mainHandle = KaModuleHandle.new<KaSourceModule>()
        val dependentHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                sourceModule("main", mainHandle) {
                    sourceRoot(root.resolve("main"))
                    // The dependency lambda has the project structure builder as its receiver, so it can declare the module in place.
                    regularDependency {
                        sourceModule("dependent", dependentHandle) {
                            sourceRoot(root.resolve("dependent"))
                        }
                    }
                }
            }
        }.use { environment ->
            val main = assertNotNull(mainHandle.module)
            val dependent = assertNotNull(dependentHandle.module)
            assertEquals(listOf(dependent), main.directRegularDependencies)

            environment.singleFileOf("main").findDescendantOfType<KtCallExpression>()!!
                .assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
        }
    }

    @Test
    fun testDefaultIsSingleValuePerProjectStructureCall() {
        val firstHandle = KaModuleHandle.new<KaSourceModule>()
        val secondHandle = KaModuleHandle.new<KaSourceModule>()

        buildAnalysisEnvironment {
            projectStructure {
                defaultTargetPlatform = JvmPlatforms.defaultJvmPlatform
                sourceModule("first", firstHandle)
                defaultTargetPlatform = CommonPlatforms.defaultCommonPlatform
                sourceModule("second", secondHandle)
            }
        }.use {
            // The last value in the call applies to all modules of the call.
            assertEquals(CommonPlatforms.defaultCommonPlatform, assertNotNull(firstHandle.module).targetPlatform)
            assertEquals(CommonPlatforms.defaultCommonPlatform, assertNotNull(secondHandle.module).targetPlatform)
        }
    }

    private fun KaEnvironment.singleFileOf(moduleName: String): KtFile =
        sourceModulesWithFiles.entries.single { it.key.name == moduleName }.value.single() as KtFile

    /**
     * Checks that this file is the script of [script], that the file belongs to [script], and that the calls in the file are resolved.
     */
    private fun KtFile.assertIsFileOfScriptModule(environment: KaEnvironment, script: KaScriptModule) {
        assertTrue(isScript(), "The file of a script module must be a script")
        assertTrue(virtualFile in script.contentScope)
        assertSame(script, KotlinProjectStructureProvider.getModule(environment.project, this, useSiteModule = null))

        val callExpressions = collectDescendantsOfType<KtCallExpression>()
        assertEquals(2, callExpressions.size)
        analyze(this) {
            for (callExpression in callExpressions) {
                assertNotNull(callExpression.tryResolveCall()?.successful, "The call `${callExpression.text}` must be resolved")
            }
        }
    }

    /**
     * Writes a ZIP archive with a single empty [entry] to this path.
     */
    private fun Path.createZipArchive(entry: String = "java/lang/Object.class"): Path {
        parent.createDirectories()
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(entry))
            zip.closeEntry()
        }
        return this
    }

    private fun findArchiveEntry(archive: Path, entry: String): VirtualFile {
        val url = "jar://" + FileUtil.toSystemIndependentName(archive.toAbsolutePath().toString()) + "!/" + entry
        return assertNotNull(VirtualFileManager.getInstance().findFileByUrl(url), "The archive entry `$url` must exist")
    }

    private fun findArchiveRoot(archive: Path): VirtualFile = findArchiveEntry(archive, entry = "")

    private fun Project.findPsiFile(path: Path): PsiFile {
        val virtualFile = assertNotNull(VirtualFileManager.getInstance().findFileByNioPath(path.toAbsolutePath()))
        return assertNotNull(PsiManager.getInstance(this).findFile(virtualFile))
    }

    private fun findLocalFile(path: Path): VirtualFile =
        assertNotNull(VirtualFileManager.getInstance().findFileByNioPath(path.toAbsolutePath()), "The file `$path` must exist")

    /**
     * Returns the URLs of the virtual files of the library roots at [paths], as the library module builder finds them. The roots are
     * compared by URL, so the comparison doesn't depend on the identity of the virtual files.
     */
    private fun KaEnvironment.libraryRootUrls(paths: List<Path>): List<String> =
        StandaloneProjectFactory.getVirtualFilesForLibraryRoots(paths, coreApplicationEnvironment).map { it.url }

    /**
     * Adds the file at [path] to the content scope of the module of [handle].
     */
    private class FileEnlargingContentScopeRefiner(
        private val handle: KaModuleHandle<KaModule>,
        private val path: Path,
    ) : KotlinContentScopeRefiner {
        override fun getEnlargementScopes(module: KaModule): List<GlobalSearchScope> {
            if (module != handle.module) return emptyList()
            val virtualFile = VirtualFileManager.getInstance().findFileByNioPath(path.toAbsolutePath()) ?: return emptyList()
            return listOf(GlobalSearchScope.fileScope(module.project, virtualFile))
        }
    }

    private class MarkerScope(name: String) : DelegatingGlobalSearchScope(EMPTY_SCOPE, name)

    private companion object {
        /**
         * A script which only calls its own functions, so it is resolved without any library dependencies.
         */
        const val SCRIPT_TEXT = "fun foo() = 1\nfun bar() = foo()\nbar()\n"

        /**
         * The `main` file of the `otherModuleUsage` test data, which calls `foo` from the `dependent` module.
         */
        const val OTHER_MODULE_USAGE_TEXT = "fun main() {\n    foo()\n}"
    }
}
