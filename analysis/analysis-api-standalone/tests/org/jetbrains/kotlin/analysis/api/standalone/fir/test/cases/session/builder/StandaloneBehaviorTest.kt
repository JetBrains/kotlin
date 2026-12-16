/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder

import com.intellij.openapi.components.serviceOrNull
import com.intellij.openapi.project.Project
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiPackage
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationValue
import org.jetbrains.kotlin.analysis.api.expressions.KaWhenMissingCase
import org.jetbrains.kotlin.analysis.api.expressions.missingCases
import org.jetbrains.kotlin.analysis.api.expressions.returnType
import org.jetbrains.kotlin.analysis.api.fir.utils.KaFirCacheCleaner
import org.jetbrains.kotlin.analysis.api.platform.packages.KotlinPackageProvider
import org.jetbrains.kotlin.analysis.api.platform.packages.createPackageProvider
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.session.analysisScope
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.session.useSiteSession
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.fir.test.AbstractStandaloneTest
import org.jetbrains.kotlin.analysis.api.symbols.findPackage
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.builtinTypes
import org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.ZipFile
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.*

class StandaloneBehaviorTest : AbstractStandaloneTest() {
    override val suiteName: Path
        get() = Paths.get("behavior")

    @Test
    fun testStubbedAnnotationArguments() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                val stdlibModule = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(StandardLibrariesPathProviderForKotlinProject.runtimeJarForTests().toPath())
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "stdlib"
                    }
                )

                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("stubbedAnnotationArguments"))
                        addRegularDependency(stdlibModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        assert(ktFile.stub != null)

        val mainClass = ktFile.declarations.first { it is KtClass && it.name == "Main" } as KtClass
        val parameter = mainClass.primaryConstructor!!.valueParameters.first()

        analyze(parameter) {
            for (annotation in parameter.symbol.annotations) {
                for (argument in annotation.arguments) {
                    val argumentExpression = argument.expression
                    if (argumentExpression is KaAnnotationValue.ArrayValue) {
                        assertEquals(3, argumentExpression.values.size)
                        return
                    }
                }
            }
        }

        error("Annotation argument wasn't found")
    }

    @Test
    fun testJavaFileWithoutPackageDoesNotLeakPackageInfoIntoRootPackage() {
        checkRootPackageIsNotAnnotated("javaFileWithoutPackage")
    }

    @Test
    fun testJavaFileWithMismatchedPackageDoesNotLeakPackageInfoIntoRootPackage() {
        checkRootPackageIsNotAnnotated("javaFileWithMismatchedPackage")
    }

    private fun checkRootPackageIsNotAnnotated(testDataDirectory: String) {
        val sourceRoot = testDataPath(testDataDirectory)
        lateinit var project: Project
        buildStandaloneAnalysisAPISession(disposable) {
            project = this.project
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                addModule(
                    buildKtSourceModule {
                        addSourceRoot(sourceRoot)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        val javaPsiFacade = JavaPsiFacade.getInstance(project)

        val myPkg = javaPsiFacade.findPackage("my.pkg") ?: error("Package 'my.pkg' must be found")
        assertEquals(listOf("java.lang.Deprecated"), myPkg.annotationQualifiedNames())

        val rootPackage = javaPsiFacade.findPackage("") ?: error("The root package must be found")
        assertEquals(emptyList(), rootPackage.annotationQualifiedNames())

        val rootPackageDirectories = rootPackage.directories.map { Paths.get(it.virtualFile.path).toRealPath() }
        assertEquals(listOf(sourceRoot.toRealPath()), rootPackageDirectories)
    }

    private fun PsiPackage.annotationQualifiedNames(): List<String?> =
        annotationList?.annotations.orEmpty().map { it.qualifiedName }

    @Test
    fun testCacheCleanerWithoutEnableCacheCleaner() {
        val project = buildProjectForCacheCleanerTest(enableCacheCleaner = false)
        assertNull(project.serviceOrNull<KaFirCacheCleaner>(), "The cache cleaner must not be registered without `enableCacheCleaner()`")
    }

    @Test
    fun testCacheCleanerWithEnableCacheCleaner() {
        val project = buildProjectForCacheCleanerTest(enableCacheCleaner = true)
        assertNotNull(project.serviceOrNull<KaFirCacheCleaner>(), "The cache cleaner must be registered with `enableCacheCleaner()`")
    }

    private fun buildProjectForCacheCleanerTest(enableCacheCleaner: Boolean): Project {
        lateinit var project: Project
        buildStandaloneAnalysisAPISession(disposable) {
            project = this.project
            if (enableCacheCleaner) {
                enableCacheCleaner()
            }

            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
            }
        }
        return project
    }

    @Test
    fun testNestedTypeAliasIndexing() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                val stdlibModule = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(StandardLibrariesPathProviderForKotlinProject.runtimeJarForTests().toPath())
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "stdlib"
                    }
                )

                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("nestedTypeAlias"))
                        addRegularDependency(stdlibModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        assert(ktFile.stub != null)

        val topLevelTypeAlias = ktFile.declarations
            .filterIsInstance<KtTypeAlias>()
            .first { it.name == "AliasToTopLevelClassInsideNested" }

        analyze(topLevelTypeAlias) {
            val typeAliasSymbol = topLevelTypeAlias.symbol
            val expandedType = typeAliasSymbol.expandedType

            assertIs<KaClassType>(expandedType)
            assertEquals(
                ClassId(FqName("kotlin"), Name.identifier("String")),
                expandedType.classId
            )
        }
    }

    @Test
    fun testWhenMissingCases() {
        lateinit var sourceModule: KaSourceModule
        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                val stdlibModule = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(StandardLibrariesPathProviderForKotlinProject.runtimeJarForTests().toPath())
                        platform = JvmPlatforms.defaultJvmPlatform
                        libraryName = "stdlib"
                    }
                )

                platform = JvmPlatforms.defaultJvmPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("whenMissingCases"))
                        addRegularDependency(stdlibModule)
                        platform = JvmPlatforms.defaultJvmPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        val ktFile = session.modulesWithFiles.getValue(sourceModule).single() as KtFile
        val testFunction = ktFile.declarations.filterIsInstance<KtNamedFunction>().single()
        val whenExpressions = testFunction.bodyBlockExpression!!.statements.filterIsInstance<KtWhenExpression>()

        @OptIn(KaExperimentalApi::class)
        val missingBranches = analyze(ktFile) {
            whenExpressions.map { whenExpression ->
                whenExpression.missingCases.map { missingCase ->
                    when (missingCase) {
                        KaWhenMissingCase.NullCase -> "null"
                        is KaWhenMissingCase.BooleanCase -> missingCase.value.toString()
                        is KaWhenMissingCase.TypeCase -> buildString {
                            if (!missingCase.isObject) append("is ")
                            append(missingCase.classId.asSingleFqName())
                            if (missingCase.ownTypeParameterCount > 0) {
                                (0..<missingCase.ownTypeParameterCount).joinTo(this, prefix = "<", postfix = ">") { "*" }
                            }
                        }
                        is KaWhenMissingCase.EnumEntryCase -> missingCase.callableId.asSingleFqName().toString()
                        KaWhenMissingCase.UnknownCase -> "else"
                        else -> fail("Unexpected missing case: $missingCase")
                    }
                }
            }
        }

        assertEquals(
            listOf(
                listOf("Direction.SOUTH", "null"),
                listOf("is Circle<*>", "Point"),
                listOf("false"),
                listOf("else"),
            ),
            missingBranches,
        )
    }

    @Test
    fun testJvmPackageProvider() {
        val sharedPlatform = JvmPlatforms.defaultJvmPlatform

        lateinit var sourceModule: KaSourceModule
        buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                val sdkModule = addModule(
                    buildKtSdkModule {
                        addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = true)
                        addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = false)
                        platform = sharedPlatform
                        libraryName = "JDK"
                    }
                )

                val stdlibModule = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(ForTestCompileRuntime.runtimeJarForTests().toPath())
                        platform = sharedPlatform
                        libraryName = "stdlib"
                    }
                )

                platform = sharedPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("packageProvider"))
                        addRegularDependency(sdkModule)
                        addRegularDependency(stdlibModule)
                        platform = sharedPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        testPackageProvider(sourceModule) {
            checkPackageExistence("foo", isKotlinOnly = true, isPlatform = false)
            checkPackageExistence("bar", isKotlinOnly = false, isPlatform = false)
            checkPackageExistence("kotlin", isKotlinOnly = true, isPlatform = true)
            checkPackageExistence("kotlin.collections", isKotlinOnly = true, isPlatform = true)
            checkPackageExistence("kotlin.jvm.functions", isKotlinOnly = false, isPlatform = true)
            checkPackageExistence("java.lang", isKotlinOnly = false, isPlatform = true)
            checkPackageExistence("java.io", isKotlinOnly = false, isPlatform = true)

            checkSubpackages("foo", emptyList())
            checkSubpackages("bar", emptyList())
            checkSubpackages("kotlin", listOf("collections", "jvm", "js"))
            checkSubpackages("kotlin.collections", listOf("unsigned", "jdk8"))
            checkSubpackages("java", listOf("lang", "io"))
        }
    }

    @Test
    fun testJsPackageProvider() {
        val sharedPlatform = JsPlatforms.defaultJsPlatform

        lateinit var sourceModule: KaSourceModule
        buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                val stdlibModule = addModule(
                    buildKtLibraryModule {
                        addBinaryRoot(ForTestCompileRuntime.stdlibJsForTests().toPath())
                        platform = sharedPlatform
                        libraryName = "stdlib"
                    }
                )

                platform = sharedPlatform
                sourceModule = addModule(
                    buildKtSourceModule {
                        addSourceRoot(testDataPath("packageProvider"))
                        addRegularDependency(stdlibModule)
                        platform = sharedPlatform
                        moduleName = "source"
                    }
                )
            }
        }

        testPackageProvider(sourceModule) {
            checkPackageExistence("foo", isKotlinOnly = true, isPlatform = false)
            checkPackageExistence("bar", isKotlinOnly = false, isPlatform = false)
            checkPackageExistence("kotlin", isKotlinOnly = true, isPlatform = false)
            checkPackageExistence("kotlin.collections", isKotlinOnly = true, isPlatform = false)
            checkPackageExistence("kotlin.jvm.functions", isKotlinOnly = false, isPlatform = false)
            checkPackageExistence("java.lang", isKotlinOnly = false, isPlatform = false)
            checkPackageExistence("java.io", isKotlinOnly = false, isPlatform = false)

            checkSubpackages("foo", emptyList())
            checkSubpackages("bar", emptyList())
            checkSubpackages("kotlin", listOf("collections", "jvm", "js"))
        }
    }

    @Test
    fun testUnpackedKlibDependency() {
        val klibFile = ForTestCompileRuntime.stdlibJsForTests()
        val tempKlibFolder = Files.createTempDirectory(klibFile.name)

        try {
            ZipFile(klibFile).use { zipFile ->
                for (zipEntry in zipFile.entries()) {
                    val targetPath = tempKlibFolder.resolve(zipEntry.name)
                    if (zipEntry.isDirectory) {
                        Files.createDirectories(targetPath)
                    } else {
                        Files.createDirectories(targetPath.parent)
                        zipFile.getInputStream(zipEntry).use { input ->
                            Files.copy(input, targetPath)
                        }
                    }
                }
            }

            val sharedPlatform = JsPlatforms.defaultJsPlatform

            lateinit var sourceModule: KaSourceModule
            val standaloneSession = buildStandaloneAnalysisAPISession(disposable) {
                buildKtModuleProvider {
                    val stdlibModule = addModule(
                        buildKtLibraryModule {
                            addBinaryRoot(tempKlibFolder)
                            platform = sharedPlatform
                            libraryName = "stdlib"
                        }
                    )

                    platform = sharedPlatform
                    sourceModule = addModule(
                        buildKtSourceModule {
                            addSourceRoot(testDataPath("packageProvider"))
                            addRegularDependency(stdlibModule)
                            platform = sharedPlatform
                            moduleName = "source"
                        }
                    )
                }
            }

            testPackageProvider(sourceModule) {
                checkPackageExistence("foo", isKotlinOnly = true, isPlatform = false)
                checkPackageExistence("bar", isKotlinOnly = false, isPlatform = false)
                checkPackageExistence("kotlin", isKotlinOnly = true, isPlatform = false)
                checkPackageExistence("kotlin.collections", isKotlinOnly = true, isPlatform = false)
                checkPackageExistence("kotlin.jvm.functions", isKotlinOnly = false, isPlatform = false)
                checkPackageExistence("java.lang", isKotlinOnly = false, isPlatform = false)
                checkPackageExistence("java.io", isKotlinOnly = false, isPlatform = false)

                checkSubpackages("foo", emptyList())
                checkSubpackages("bar", emptyList())
                checkSubpackages("kotlin", listOf("collections", "jvm", "js"))
            }

            val ktFile = standaloneSession.modulesWithFiles.getValue(sourceModule).single() as KtFile
            val testFunction = ktFile.declarations.filterIsInstance<KtNamedFunction>().single()
            analyze(ktFile) {
                @OptIn(KaExperimentalApi::class)
                val listOfStringsType = typeCreator.classType(StandardClassIds.List) {
                    invariantTypeArgument(builtinTypes.string)
                }

                assertEquals(listOfStringsType, testFunction.returnType)
            }
        } finally {
            @OptIn(ExperimentalPathApi::class)
            tempKlibFolder.deleteRecursively()
        }
    }

    private class PackageProviderTestContext(
        private val session: KaSession,
        private val packageProvider: KotlinPackageProvider,
        private val targetPlatform: TargetPlatform,
    ) {
        fun checkPackageExistence(name: String, isKotlinOnly: Boolean, isPlatform: Boolean) {
            fun check(expected: Boolean, message: String, block: () -> Boolean) {
                if (expected) {
                    assertTrue(block(), message)
                } else {
                    assertFalse(block(), message.replace("must", "must not"))
                }
            }

            val packageFqName = FqName(name)
            check(isKotlinOnly || isPlatform, "Package '$packageFqName' must exist") {
                packageProvider.doesPackageExist(packageFqName, targetPlatform)
            }
            check(isKotlinOnly || isPlatform, "Package '$packageFqName' must be visible through 'KaSession.findPackage()'") {
                findPackage(packageFqName, session = session) != null
            }
            check(isKotlinOnly, "Kotlin-only package '$packageFqName' must exist") {
                packageProvider.doesKotlinOnlyPackageExist(packageFqName)
            }
            check(isPlatform, "Platform-specific package '$packageFqName' must exist") {
                packageProvider.doesPlatformSpecificPackageExist(packageFqName, targetPlatform)
            }
        }

        fun checkSubpackages(name: String, expectedInside: List<String>) {
            val packageFqName = FqName(name)
            val actualSubpackages = packageProvider.getSubpackageNames(packageFqName, targetPlatform)
                .mapTo(HashSet()) { it.asString() }

            if (expectedInside.isEmpty()) {
                assertEquals(emptySet(), actualSubpackages, "Subpackages of '$packageFqName' must be empty")
            } else {
                for (expectedSubpackage in expectedInside) {
                    val isInside = expectedSubpackage in actualSubpackages
                    assertTrue(isInside, "Subpackage '$name.$expectedSubpackage' must exist")
                }
            }
        }
    }

    private fun testPackageProvider(module: KaModule, block: context(KaSession) PackageProviderTestContext.() -> Unit) {
        val targetPlatform = module.targetPlatform

        analyze(module) {
            val packageProvider = module.project.createPackageProvider(analysisScope)
            val packageProviderTestContext = PackageProviderTestContext(useSiteSession, packageProvider, targetPlatform)
            block(packageProviderTestContext)
        }
    }
}
