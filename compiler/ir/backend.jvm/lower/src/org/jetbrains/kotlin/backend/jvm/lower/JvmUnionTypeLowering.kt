/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.ClassLoweringPass
import org.jetbrains.kotlin.backend.common.ir.moveBodyTo
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.jvm.*
import org.jetbrains.kotlin.backend.jvm.ir.createJvmIrBuilder
import org.jetbrains.kotlin.backend.jvm.ir.shouldKeepAccessor
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Modality.ABSTRACT
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.name.Name

@PhasePrerequisites(JvmTailrecLowering::class)
internal class JvmUnionTypeLowering(private val backendContext: JvmBackendContext) : ClassLoweringPass {
    override fun lower(irClass: IrClass) {
        irClass.declarations.transformFlat { declaration ->
            when {
                declaration is IrSimpleFunction
                    -> buildPrivateImplFunction(declaration)?.let { listOf(declaration, it) }

                declaration is IrProperty && !declaration.isConst -> listOfNotNull(
                    declaration,
                    declaration.getter?.takeIf { declaration.shouldKeepAccessor(it) }?.let(::buildPrivateImplFunction),
                    declaration.setter?.takeIf { declaration.shouldKeepAccessor(it) }?.let(::buildPrivateImplFunction),
                )

                else -> null
            }
        }
    }

    private fun buildPrivateImplFunction(function: IrSimpleFunction): IrSimpleFunction? {
        if (!function.unionTypeShouldBeHiddenButNotMangled() ||
            function.modality == ABSTRACT ||
            function.isFakeOverride ||
            function.isInline ||
            function.isExternal ||
            function.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR
        ) {
            return null
        }

        return backendContext.irFactory.buildFun {
            updateFrom(function)
            name = Name.identifier("${backendContext.defaultMethodSignatureMapper.mapFunctionName(function)}-impl")
            visibility = DescriptorVisibilities.PRIVATE
            modality = Modality.FINAL
        }.apply {
            parent = function.parent
            copyTypeParametersFrom(function)
            parameters = function.parameters.map { it.copyTo(this, defaultValue = null) }
            returnType = function.returnType.remapTypeParameters(function, this)
            body = function.moveBodyTo(this)
        }.also { privateImplFunction ->
            function.body = backendContext.createJvmIrBuilder(function.symbol, function.startOffset, function.endOffset).run {
                irExprBody(irCall(privateImplFunction.symbol, function.returnType).apply {
                    passTypeArgumentsFrom(function)
                    function.parameters.forEachIndexed { i, parameter -> arguments[i] = irGet(parameter) }
                })
            }
        }
    }
}
