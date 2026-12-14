/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.jvm.checkers.expression

import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.KtInMemoryTextSourceFile
import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirQualifiedAccessExpressionChecker
import org.jetbrains.kotlin.fir.analysis.diagnostics.jvm.FirJvmErrors
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.utils.sourceElement
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.toReference
import org.jetbrains.kotlin.fir.java.BinaryClassSourceElement
import org.jetbrains.kotlin.fir.java.VirtualFileBasedSourceElement
import org.jetbrains.kotlin.fir.modules.javaModuleResolverProvider
import org.jetbrains.kotlin.fir.packageFqName
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.load.kotlin.ClassFileHandleKotlinClass
import org.jetbrains.kotlin.load.kotlin.JvmPackagePartSource
import org.jetbrains.kotlin.load.kotlin.KotlinJvmBinaryClass
import org.jetbrains.kotlin.load.kotlin.KotlinJvmBinarySourceElement
import org.jetbrains.kotlin.load.kotlin.VirtualFileKotlinClass
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.analysisContext
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver.AccessError

object FirJvmModuleAccessibilityQualifiedAccessChecker : FirQualifiedAccessExpressionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirQualifiedAccessExpression) {
        val callableSymbol = expression.calleeReference.toResolvedCallableSymbol() ?: return

        val containingClass = callableSymbol.containingClassLookupTag()
        if (containingClass != null) {
            val containingClassSymbol = containingClass.toRegularClassSymbol() ?: return
            checkClassAccess(containingClassSymbol, expression)
        } else {
            val containerSource = callableSymbol.containerSource as? JvmPackagePartSource ?: return
            val binaryClass = containerSource.knownJvmBinaryClass ?: return
            checkPackageAccess(binaryClass, containerSource.className.packageFqName, expression)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    internal fun checkClassAccess(
        symbol: FirClassSymbol<*>,
        element: FirElement
    ) {
        val packageFqName = symbol.packageFqName()
        when (val sourceElement = symbol.sourceElement) {
            is BinaryClassSourceElement -> checkPackageAccess(sourceElement.classFile, packageFqName, element)
            is VirtualFileBasedSourceElement -> checkPackageAccess(sourceElement.virtualFile, packageFqName, element)
            is KotlinJvmBinarySourceElement -> checkPackageAccess(sourceElement.binaryClass, packageFqName, element)
            else -> return
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkPackageAccess(binaryClass: KotlinJvmBinaryClass, referencedPackageFqName: FqName, element: FirElement) {
        when (binaryClass) {
            is ClassFileHandleKotlinClass -> checkPackageAccess(binaryClass.classFile, referencedPackageFqName, element)
            // The Analysis API and K1 still read Kotlin classes from virtual files.
            is VirtualFileKotlinClass -> checkPackageAccess(binaryClass.file, referencedPackageFqName, element)
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkPackageAccess(classFile: BinaryClassFileHandle, referencedPackageFqName: FqName, element: FirElement) {
        checkPackageAccess(
            referencedPackageFqName, element,
            checkByFile = { ourFile, resolver -> resolver.checkAccessibility(ourFile, classFile, referencedPackageFqName) },
            checkByPath = { ourPath, resolver -> resolver.checkAccessibility(ourPath, classFile, referencedPackageFqName) },
        )
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkPackageAccess(
        fileFromPackage: VirtualFile,
        referencedPackageFqName: FqName,
        element: FirElement,
    ) {
        checkPackageAccess(
            referencedPackageFqName, element,
            checkByFile = { ourFile, resolver -> resolver.checkAccessibility(ourFile, fileFromPackage, referencedPackageFqName) },
            checkByPath = { ourPath, resolver -> resolver.checkAccessibility(ourPath, fileFromPackage, referencedPackageFqName) },
        )
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private inline fun checkPackageAccess(
        referencedPackageFqName: FqName,
        element: FirElement,
        checkByFile: (fileFromOurModule: VirtualFile?, JavaModuleResolver) -> AccessError?,
        checkByPath: (sourceFileFromOurModule: String, JavaModuleResolver) -> AccessError?,
    ) {
        val resolver = context.session.javaModuleResolverProvider.javaModuleResolver
        val diagnostic = when (val sourceFile = context.containingFileSymbol?.sourceFile) {
            is KtPsiSourceFile -> checkByFile(
                (sourceFile.psiFile as? KtFile)?.analysisContext?.containingFile?.virtualFile
                    ?: sourceFile.psiFile.originalFile.virtualFile,
                resolver,
            )
            // In-memory sources (REPL snippets, scripts given as text) belong to no module root
            is KtInMemoryTextSourceFile, null -> checkByFile(null, resolver)
            else -> when (val path = sourceFile.path) {
                null -> checkByFile(null, resolver)
                else -> checkByPath(path, resolver)
            }
        } ?: return

        val source = element.toReference(context.session)?.source ?: element.source
        when (diagnostic) {
            is AccessError.ModuleDoesNotExportPackage -> {
                reporter.reportOn(
                    source,
                    FirJvmErrors.JAVA_MODULE_DOES_NOT_EXPORT_PACKAGE,
                    diagnostic.dependencyModuleName,
                    referencedPackageFqName.asString()
                )
            }
            is AccessError.ModuleDoesNotReadModule -> {
                reporter.reportOn(source, FirJvmErrors.JAVA_MODULE_DOES_NOT_DEPEND_ON_MODULE, diagnostic.dependencyModuleName)
            }
            AccessError.ModuleDoesNotReadUnnamedModule -> {
                reporter.reportOn(source, FirJvmErrors.JAVA_MODULE_DOES_NOT_READ_UNNAMED_MODULE)
            }
        }
    }
}
