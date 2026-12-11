/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.ClassLoweringPass
import org.jetbrains.kotlin.backend.common.ir.moveBodyTo
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.jvm.*
import org.jetbrains.kotlin.backend.jvm.ir.getJvmNameFromAnnotation
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.name.Name

@PhasePrerequisites(JvmTailrecLowering::class)
internal class JvmUnionTypeLowering(private val backendContext: JvmBackendContext) : ClassLoweringPass {
    override fun lower(irClass: IrClass) {
        irClass.declarations.transformFlat {
            if (it is IrSimpleFunction &&
                it.unionTypeShouldBeHiddenButNotMangled() &&
                it.modality != ABSTRACT &&
                !it.isFakeOverride &&
                !it.isInline &&
                !it.isExternal
            ) {
                listOf(it, buildPrivateImplFunction(it))
            } else {
                null
            }
        }
    }

    private fun buildPrivateImplFunction(function: IrSimpleFunction): IrSimpleFunction {
        val baseName = function.getJvmNameFromAnnotation() ?: when {
            function.isGetter -> JvmAbi.getterName(function.correspondingPropertySymbol!!.owner.name.asString())
            function.isSetter -> JvmAbi.setterName(function.correspondingPropertySymbol!!.owner.name.asString())
            function.name.isSpecial -> error("Unhandled special name: ${function.name}")
            else -> function.name.asString()
        }

        return backendContext.irFactory.buildFun {
            updateFrom(function)
            name = Name.identifier("$baseName-impl")
            visibility = DescriptorVisibilities.PRIVATE
            modality = Modality.FINAL
            origin = JvmLoweredDeclarationOrigin.UNION_TYPE_PRIVATE_IMPL_FUNCTION
        }.apply {
            parent = function.parent
            val newTypeParameters = copyTypeParametersFrom(function)
            val typeParameterSubstitution = function.typeParameters.zip(newTypeParameters).toMap()
            returnType = function.returnType.remapTypeParameters(function, this, typeParameterSubstitution)
            parameters = function.parameters.map { it.copyTo(this, defaultValue = null, remapTypeMap = typeParameterSubstitution) }
            body = function.moveBodyTo(this)
        }.also { privateImplFunction ->
            function.body = backendContext.irFactory.createExpressionBody(
                startOffset = function.startOffset,
                endOffset = function.endOffset,
                expression =
                    IrCallImpl(
                        startOffset = function.startOffset,
                        endOffset = function.endOffset,
                        type = function.returnType,
                        symbol = privateImplFunction.symbol,
                        typeArgumentsCount = privateImplFunction.typeParameters.size,
                        origin = null,
                        superQualifierSymbol = null,
                    ).apply {
                        function.typeParameters.forEachIndexed { i, it -> typeArguments[i] = it.defaultType }
                        function.parameters.forEachIndexed { i, it -> arguments[i] = IrGetValueImpl(startOffset, endOffset, it.symbol) }
                    }
            )
        }
    }
}
