/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.backend.konan.NativeLoweringContext
import org.jetbrains.kotlin.backend.konan.descriptors.synthesizedName
import org.jetbrains.kotlin.backend.konan.ir.allOverriddenFunctions
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.types.IrTypeSubstitutor
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.*
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.getOrSetIfNull
import kotlin.collections.plus

private var IrSimpleFunction.fakeOverrideAccessor: IrSimpleFunction? by irAttribute(copyByDefault = false)

private val IrSimpleFunction.isPrivateOrBelongsToPrivateClass: Boolean
    get() {
        if (DescriptorVisibilities.isPrivate(this.visibility)) return true
        val owner = this.correspondingPropertySymbol?.owner?.parent ?: this.parent
        if (owner !is IrClass) return false
        return DescriptorVisibilities.isPrivate(owner.visibility) || owner.isOriginallyLocal
    }

private val IrSimpleFunction.needsFakeOverrideAccessor: Boolean
    get() {
        if (this.isPrivateOrBelongsToPrivateClass) return false
        if (!this.isFakeOverride) return false
        return this.allOverriddenFunctions.any {
            !it.isFakeOverride && it.modality != Modality.ABSTRACT
                    && it.isPrivateOrBelongsToPrivateClass
        }
    }

/**
 * Allows to distinguish external declarations to internal ABI.
 */
internal val INTERNAL_ABI_ORIGIN = IrDeclarationOriginImpl("INTERNAL_ABI")

/**
 * Sometimes we need to reference symbols that are not declared in metadata.
 * For example, symbol might be declared during lowering.
 * In case of compiler caches, this means that it is not accessible as Lazy IR
 * and we have to explicitly add an external declaration.
 */
internal class CachesAbiSupport(private val irFactory: IrFactory) {
    fun getFakeOverrideAccessor(irFunction: IrSimpleFunction): IrSimpleFunction {
        return irFunction::fakeOverrideAccessor.getOrSetIfNull {
            val owner = irFunction.correspondingPropertySymbol?.owner?.parent ?: irFunction.parent
            owner as? IrClass ?: error("An instance method expected: ${irFunction.render()}")
            irFactory.buildFun {
                name = getMangledNameFor("${irFunction.name}_accessor", owner)
                origin = INTERNAL_ABI_ORIGIN
            }.apply {
                parent = irFunction.getPackageFragment()
                attributeOwnerId = irFunction // To be able to get the file.

                addValueParameter {
                    name = Name.identifier("inst")
                    origin = INTERNAL_ABI_ORIGIN
                    type = owner.defaultType
                }

                typeParameters = irFunction.typeParameters.map { parameter -> parameter.copyToWithoutSuperTypes(this) }

                val typeSubstitutor = IrTypeSubstitutor(
                        irFunction.typeParameters.map { it.symbol },
                        typeParameters.map { it.defaultType },
                        allowEmptySubstitution = true
                )
                irFunction.typeParameters.forEachIndexed { index, parameter ->
                    typeParameters[index].superTypes = parameter.superTypes.map { typeSubstitutor.substitute(it) }
                }
                returnType = typeSubstitutor.substitute(irFunction.returnType)

                parameters += irFunction.nonDispatchParameters.map { parameter ->
                    parameter.copyTo(
                            this,
                            type = typeSubstitutor.substitute(parameter.type),
                            defaultValue = null,
                    )
                }
            }
        }
    }

    /**
     * Generate name for declaration that will be a part of internal ABI.
     */
    private fun getMangledNameFor(declarationName: String, parent: IrClass): Name =
            "${parent.fqNameForIrSerialization}.$declarationName".synthesizedName
}

/**
 * Adds accessors to private entities.
 */
internal class ExportCachesAbiVisitor(val context: NativeLoweringContext) : FileLoweringPass {
    private val cachesAbiSupport = context.cachesAbiSupport

    override fun lower(irFile: IrFile) {
        irFile.acceptChildrenVoid(visitor)
        irFile.addChildren(visitor.addedFunctions)
    }

    private val visitor = object : IrVisitorVoid() {
        val addedFunctions = mutableListOf<IrSimpleFunction>()
        val handledFakeOverrides = mutableSetOf<IrSimpleFunction>()

        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitClass(declaration: IrClass) {
            declaration.acceptChildrenVoid(this)

            if (declaration.isOriginallyLocal || DescriptorVisibilities.isPrivate(declaration.visibility)) return
            for (irFunction in declaration.simpleFunctions()) {
                if (!irFunction.needsFakeOverrideAccessor) continue

                // Check if the base function has default values. If it does, then at the [irFunction] call sites a special generated
                // $default function will be called, but it will be generated for the base function rather than for [irFunction].
                // So in that case an accessor should be to the base function.
                val baseFunction = irFunction.resolveFakeOverrideMaybeAbstract()
                val hasDefaultValues = baseFunction?.parameters?.any { it.defaultValue != null } == true
                val accessorTarget = if (hasDefaultValues) baseFunction else irFunction
                if (accessorTarget in handledFakeOverrides) return

                val accessor = cachesAbiSupport.getFakeOverrideAccessor(accessorTarget)
                context.createIrBuilder(accessor.symbol).apply {
                    accessor.body = irBlockBody {
                        +irReturn(
                                irCall(accessorTarget.symbol, accessor.returnType, accessor.typeParameters.map { it.defaultType })
                                        .apply {
                                            accessor.parameters.forEachIndexed { idx, param -> arguments[idx] = irGet(param) }
                                        }
                        )
                    }
                }
                handledFakeOverrides.add(accessorTarget)
                addedFunctions.add(accessor)
            }
        }
    }
}

internal class ImportCachesAbiTransformer(val generationState: NativeGenerationState) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        irFile.transformChildrenVoid(Transformer(irFile))
    }

    private inner class Transformer(val irFile: IrFile) : IrElementTransformerVoid() {
        private val cachesAbiSupport = generationState.cachesAbiSupport

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)

            val callee = expression.symbol.owner
            if (!callee.needsFakeOverrideAccessor) {
                val owner = callee.parentClassOrNull ?: return expression
                val receiverType = expression.dispatchReceiver?.type?.erasedUpperBound ?: return expression
                if (!callee.isPrivateOrBelongsToPrivateClass || owner == receiverType)
                    return expression
            }
            val accessor = cachesAbiSupport.getFakeOverrideAccessor(callee)
            if (accessor.fileOrNull == irFile || generationState.llvmModuleSpecification.containsDeclaration(callee))
                return expression
            return irCall(expression, accessor)
        }
    }
}
