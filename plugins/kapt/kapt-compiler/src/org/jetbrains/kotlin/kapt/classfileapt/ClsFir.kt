/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.backend.FirAnnotationSourceElement
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.declarations.evaluateAs
import org.jetbrains.kotlin.fir.expressions.FirCollectionLiteral
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirGetClassCall
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.toReference
import org.jetbrains.kotlin.fir.references.impl.FirPropertyFromParameterResolvedNamedReference
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.syntax.syntaxComponent
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.FirArrayOfCallTransformer
import org.jetbrains.kotlin.fir.types.ConeErrorType
import org.jetbrains.kotlin.fir.types.contains
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.fir.useArrayLiteralResolution
import org.jetbrains.kotlin.fir.withSession
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.util.convertTo
import org.jetbrains.kotlin.ir.util.isEnumClass
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.kapt.KaptContextForStubGeneration
import org.jetbrains.kotlin.kapt.base.KaptFlag
import org.jetbrains.kotlin.kapt.stubs.CLASS_LIKE_ELEMENT_TYPES
import org.jetbrains.kotlin.kapt.stubs.extractComment
import org.jetbrains.kotlin.kapt.util.kdocText
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.util.ArrayLiteralResolution
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.tree.FieldNode

/**
 * What class nodes lack and the stub converter takes from FIR: the initializers it writes for fields (javac's constant values of final
 * fields) and KDoc. The same rules as `KaptStubConverter.convertPropertyInitializer` and `KaptDocCommentKeeper`.
 */
internal class ClsFirInitializers(private val kaptContext: KaptContextForStubGeneration) {
    /**
     * The constant javac sees for [field] in its stub, if any. The stub of a final field has an initializer: the `ConstantValue`, else
     * the FIR initializer if it evaluates to a constant, else the default value of the type; javac sees a constant if it is a literal
     * of a primitive type or `String`.
     */
    @OptIn(SymbolInternals::class)
    fun stubConstant(field: FieldNode, origin: IrDeclaration?): Any? {
        if (field.access and Opcodes.ACC_FINAL == 0) return null
        if (field.desc.length != 1 && field.desc != "Ljava/lang/String;") return null
        field.value?.let { return ClsEnv.coerceConstant(it, field.desc) }

        val irField = origin as? IrField
        if (irField?.type?.classOrNull?.owner?.let { it.isEnumClass && it.isInsideCompanionObject() } == true) return null

        val firProperty = (irField?.metadata as? FirMetadataSource.Property)?.fir
        if (firProperty != null && kaptContext.firSession != null) {
            val initializer = firProperty.initializer
            if (initializer != null) {
                val reference = initializer.toReference(kaptContext.firSession)
                val expression =
                    if (kaptContext.options[KaptFlag.DUMP_DEFAULT_PARAMETER_VALUES])
                        ((reference as? FirPropertyFromParameterResolvedNamedReference)?.resolvedSymbol?.fir as? FirValueParameter)
                            ?.defaultValue ?: initializer
                    else initializer
                val value = evaluateFirExpression(expression)
                if (value != null) return ClsEnv.coerceConstant(value, field.desc)
            }
        }

        // The default value of the type; none for `String`.
        return ClsEnv.coerceConstant(0, field.desc)
    }

    private fun IrDeclaration.isInsideCompanionObject(): Boolean {
        val parent = parent
        if (parent is IrClass && parent.isCompanion) return true
        return (parent as? IrDeclaration)?.isInsideCompanionObject() ?: false
    }

    /** `KaptStubConverter.evaluateFirExpression`. */
    private fun evaluateFirExpression(initialExpression: FirExpression): Any? {
        val session = kaptContext.firSession ?: return null
        val expression =
            if (initialExpression is FirFunctionCall && withSession(session) { useArrayLiteralResolution() }) {
                @OptIn(ArrayLiteralResolution::class)
                FirArrayOfCallTransformer().transformFunctionCall(initialExpression, session)
            } else initialExpression

        val result = try {
            expression.evaluateAs<FirElement>(session)
        } catch (_: Exception) {
            null
        } ?: return null

        return when (result) {
            is FirLiteralExpression -> result.value?.let { constValue ->
                when (result.kind) {
                    ConstantValueKind.Int -> convertTo<Int>(constValue)
                    ConstantValueKind.UnsignedInt -> convertTo<Int>(constValue)
                    ConstantValueKind.Byte -> convertTo<Byte>(constValue)
                    ConstantValueKind.UnsignedByte -> convertTo<Byte>(constValue)
                    ConstantValueKind.Short -> convertTo<Short>(constValue)
                    ConstantValueKind.UnsignedShort -> convertTo<Short>(constValue)
                    else -> constValue
                }
            }
            is FirCollectionLiteral -> result.argumentList.arguments.map(::evaluateFirExpression)
            else -> null
        }
    }

    /** `KaptDocCommentKeeper.saveKDocComment`: the KDoc of the origin, not copied from a class to its implicit constructor. */
    fun docComment(declaration: IrDeclaration): String? {
        val source = kaptContext.firSourceOf(declaration) ?: return null
        if (declaration is IrConstructor && source.syntaxId in CLASS_LIKE_ELEMENT_TYPES) return null
        val session = kaptContext.firSession ?: return null
        val text = source.kdocText(syntax = session.syntaxComponent) ?: return null
        return extractComment(text)
    }
}

/**
 * Whether an argument of [annotations] refers to an unresolved class, by a class literal or an enum entry: the classfile lacks such
 * arguments, while the stub converter writes them from FIR (`convertAnnotationArgumentWithNameFir`).
 */
internal fun hasUnresolvedReference(annotations: List<IrAnnotation>): Boolean = annotations.any { annotation ->
    val fir = (annotation.source as? FirAnnotationSourceElement)?.fir ?: return@any false
    var found = false
    fir.accept(object : FirVisitorVoid() {
        override fun visitElement(element: FirElement) {
            if (found) return
            if ((element is FirGetClassCall || element is FirPropertyAccessExpression) &&
                element.resolvedType.contains { it is ConeErrorType }
            ) {
                found = true
            } else {
                element.acceptChildren(this)
            }
        }
    })
    found
}
