/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder

import com.intellij.mock.MockVirtualFileSystem
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiPrimitiveType
import com.intellij.psi.PsiTypes
import com.intellij.psi.impl.source.PsiClassReferenceType
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.javaInterop.asPsiClass
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.resolution.*
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.findClass
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.jetbrains.kotlin.test.MockLibraryUtil
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.junit.jupiter.api.Assertions
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.io.path.absolutePathString
import kotlin.io.path.createTempDirectory
import kotlin.io.path.extension
import kotlin.streams.asSequence

@OptIn(KaExperimentalApi::class)
fun KtCallExpression.assertIsSuccessfulCallOf(
    callableId: CallableId,
    additionalCheck: (KaFunctionSymbol) -> Unit = {},
) {
    analyze(this) {
        val attempt = tryResolveCall()
        Assertions.assertInstanceOf(KaSimpleCallResolutionSuccess::class.java, attempt)
        val symbol = attempt?.successful?.function?.symbol
        Assertions.assertInstanceOf(KaNamedFunctionSymbol::class.java, symbol); symbol as KaNamedFunctionSymbol
        Assertions.assertEquals(callableId, symbol.callableId)
        additionalCheck.invoke(symbol)
    }
}

@OptIn(KaExperimentalApi::class)
fun KtCallExpression.assertIsCallOf(
    callableId: CallableId,
    additionalCheck: (KaFunctionSymbol) -> Unit = {},
) {
    analyze(this) {
        val attempt = tryResolveCall()
        val symbol = attempt?.single?.function?.symbol
        Assertions.assertInstanceOf(KaNamedFunctionSymbol::class.java, symbol); symbol as KaNamedFunctionSymbol
        Assertions.assertEquals(callableId, symbol.callableId)
        additionalCheck.invoke(symbol)
    }
}

@OptIn(KaExperimentalApi::class)
fun KtCallExpression.assertIsUnresolvedCall() {
    analyze(this) {
        Assertions.assertNull(tryResolveCall()?.successful, "The call `$text` must not be resolved")
    }
}

/**
 * Checks that the call in the single file of [files] is resolved to `foo` from the `otherModuleUsage` test data.
 */
fun checkOtherModuleUsage(files: List<PsiFile>) {
    val ktFile = files.single() as KtFile
    val ktCallExpression = ktFile.findDescendantOfType<KtCallExpression>()!!
    ktCallExpression.assertIsSuccessfulCallOf(CallableId(FqName.ROOT, Name.identifier("foo")))
}

/**
 * Checks the call in `main.kt` of [files] from the `conflict` test data with [check].
 */
fun checkConflictUsage(
    files: List<PsiFile>,
    check: KtCallExpression.(CallableId, (KaFunctionSymbol) -> Unit) -> Unit,
    additionalCheck: (KaFunctionSymbol) -> Unit,
) {
    val ktFile = files.first { it.name == "main.kt" } as KtFile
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

/**
 * Finds `org.test.KotlinClass` from the `lightClasses` test data as a [PsiClass] through the Analysis API.
 */
@OptIn(KaExperimentalApi::class)
fun KaModule.findKotlinClassAsPsi(): PsiClass? = analyze(this) {
    findClass(ClassId.fromString("org/test/KotlinClass"))!!.asPsiClass()
}

fun Project.findLightClass(fqName: String): PsiClass? =
    JavaPsiFacade.getInstance(this).findClass(fqName, GlobalSearchScope.projectScope(this))

fun Project.findLibraryClass(fqName: String): PsiClass? =
    JavaPsiFacade.getInstance(this).findClass(fqName, GlobalSearchScope.allScope(this))

fun Project.findDecompiledFile(psiClass: PsiClass): KtFile =
    PsiManager.getInstance(this).findFile(psiClass.containingFile.virtualFile) as KtFile

/**
 * Whether the stub of the file is loaded. Unlike [KtFile.getStub], it doesn't build the stub.
 */
@Suppress("UnstableApiUsage")
val KtFile.isStubLoaded: Boolean
    get() = derefStub() != null

/**
 * Checks the light class of `org.test.KotlinClass` from the `lightClasses` test data.
 */
fun checkKotlinPsiClass(kotlinPsiClass: PsiClass) {
    val fooMethod = kotlinPsiClass.methods.single { it.name == "foo" }
    val fooParameter = fooMethod.parameterList.getParameter(0)!!

    val fooParameterType = fooParameter.type as PsiPrimitiveType
    assert(fooParameterType == PsiTypes.intType())

    val fooReturnType = fooMethod.returnType as PsiClassReferenceType
    assert(fooReturnType.canonicalText == "java.lang.String")
    assert(fooReturnType.resolve() == null)
}

internal fun compileCommonKlib(kLibSourcesRoot: Path, outputParentDirectory: Path): Path {
    val ktFiles = Files.walk(kLibSourcesRoot).use { paths -> paths.asSequence().filter { it.extension == "kt" }.toList() }
    val testKlib = createTempDirectory(outputParentDirectory, "testLibrary").resolve("library.klib")

    val arguments = buildList {
        ktFiles.mapTo(this) { it.absolutePathString() }
        add("-d")
        add(testKlib.absolutePathString())
        add("-cp")
        add(StandardLibrariesPathProviderForKotlinProject.commonStdlibForTests().absolutePath)
    }
    MockLibraryUtil.runMetadataCompiler(arguments)

    return testKlib
}

internal fun compileToJar(sourceRoot: Path, outputParentDirectory: Path): Path =
    compileToJar(sourceRoot, outputParentDirectory, additionalArguments = emptyList())

internal fun compileToJar(sourceRoot: Path, outputParentDirectory: Path, additionalArguments: List<String>): Path {
    val ktFiles = Files.walk(sourceRoot).use { paths -> paths.asSequence().filter { it.extension == "kt" }.toList() }
    val testJar = createTempDirectory(outputParentDirectory, "testLibrary").resolve("library.jar")

    val arguments = buildList {
        ktFiles.mapTo(this) { it.absolutePathString() }
        add("-d")
        add(testJar.absolutePathString())
        addAll(additionalArguments)
    }
    MockLibraryUtil.runJvmCompiler(arguments)

    return testJar
}

internal fun createDumbVirtualFile(
    project: Project,
    fileName: String,
    text: String,
    fileSystem: VirtualFileSystem = MockVirtualFileSystem(),
): VirtualFile {
    val factory = KtPsiFactory(project, markGenerated = false)
    val ktFile = factory.createFile(fileName, text)

    return object : VirtualFile() {
        override fun getFileSystem(): VirtualFileSystem = fileSystem

        override fun getName(): String = fileName

        override fun getPath(): String = "/$fileName"

        override fun isWritable(): Boolean = false

        override fun isDirectory(): Boolean = false

        override fun isValid(): Boolean = ktFile.isValid

        override fun getParent(): VirtualFile? = null

        override fun getChildren(): Array<VirtualFile> = emptyArray()

        override fun getInputStream(): InputStream {
            error("Not yet implemented")
        }

        override fun getOutputStream(requestor: Any?, newModificationStamp: Long, newTimeStamp: Long): OutputStream {
            error("Not yet implemented")
        }

        override fun contentsToByteArray(): ByteArray = ktFile.text.toByteArray()

        override fun getLength(): Long = ktFile.textLength.toLong()

        private val timeStamp = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)

        override fun getTimeStamp(): Long = timeStamp

        override fun refresh(asynchronous: Boolean, recursive: Boolean, postRunnable: Runnable?) {}
    }
}
