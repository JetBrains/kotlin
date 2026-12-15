/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.lower.*
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.isPublicAbi
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.descriptors.toIrBasedDescriptor
import org.jetbrains.kotlin.ir.descriptors.toIrBasedKotlinType
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.inlineScopeVisibility
import org.jetbrains.kotlin.ir.util.isAnonymousObject
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.parentDeclarationsWithSelf
import org.jetbrains.kotlin.load.java.JavaDescriptorVisibilities
import org.jetbrains.kotlin.load.java.ValueClassParameterNames
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.utils.filterIsInstanceAnd

/**
 * Moves local declarations to classes.
 */
@PhasePrerequisites(FunctionReferenceLowering::class, SharedVariablesLowering::class, MarkEscapingPrivateInlineFunctions::class)
internal class JvmLocalDeclarationsLowering(override val context: JvmBackendContext) : LocalDeclarationsLowering(
    context,
    JvmVisibilityPolicy,
    forceFieldsForInlineCaptures = true,
    remapCapturedTypesInExtractedLocalDeclarations = false,
    closureBuilders = context.evaluatorData?.localDeclarationsData?.closureBuilders ?: mutableMapOf(),
    transformedDeclarations = context.evaluatorData?.localDeclarationsData?.transformedDeclarations ?: mutableMapOf(),
    newParameterToCaptured = context.evaluatorData?.localDeclarationsData?.newParameterToCaptured ?: mutableMapOf(),
    newParameterToOld = context.evaluatorData?.localDeclarationsData?.newParameterToOld ?: mutableMapOf(),
    oldParameterToNew = context.evaluatorData?.localDeclarationsData?.oldParameterToNew ?: mutableMapOf(),
    considerRichFunctionReferenceInvokeFunctionsAsLocal = true,
) {
    override fun processLocalClass(declaration: IrClass, inPublicInlineScope: Boolean) {
        if (inPublicInlineScope) {
            declaration.isPublicAbi = true
        }
    }

    override fun getReplacementSymbolForCaptured(container: IrDeclaration, symbol: IrValueSymbol): IrValueSymbol {
        if (context.evaluatorData?.evaluatorGeneratedFunction == container && !symbol.owner.parentDeclarationsWithSelf.contains(container)) {
            val newParameter = (container as IrFunction).addValueParameter {
                type = symbol.owner.type
                name = symbol.owner.name
            }
            context.newFragmentCaptureParameters.add(
                Triple(
                    symbol.owner.name.asString(),
                    symbol.owner.type.toIrBasedKotlinType(),
                    symbol.owner.toIrBasedDescriptor()
                )
            )
            return newParameter.symbol
        }
        return symbol
    }

    /**
     * An inliner regenerates a class in an inline function and finds its captured fields by their names.
     * The parameters of a lifted lambda give the names of the fields that the inliner adds, such as `$u$inlined`.
     * An inliner of an older compiler does not know the encoded names of [ValueClassParameterNames], so these names get the source name.
     * A labeled receiver `$this$label` gets the field `$this_label`, as before the encoding.
     * A receiver without a label had the special name `<this>` before the encoding, so it gets this name again.
     */
    override fun capturedValueBaseName(declaration: IrValueDeclaration, container: IrDeclaration): Name {
        if (container.inlineScopeVisibility == null) return declaration.name
        val decoded = ValueClassParameterNames.decodeValueClassParameterNameOrNull(declaration.name.asString()) ?: return declaration.name
        val name = decoded.parameterName
        if (name.startsWith(AsmUtil.LABELED_THIS_PARAMETER)) return Name.identifier("this_" + name.removePrefix(AsmUtil.LABELED_THIS_PARAMETER))
        if (name == AsmUtil.RECEIVER_PARAMETER_NAME) return SpecialNames.THIS
        return Name.identifier(name)
    }

    override fun IrClass.getConstructorsThatCouldCaptureParamsWithoutFieldCreating(): Iterable<IrConstructor> =
        declarations.filterIsInstanceAnd<IrConstructor> {
            it.delegationKind(context) == ConstructorDelegationKind.CALLS_SUPER
        }
}

internal val IrClass.isGeneratedLambdaClass: Boolean
    get() = origin == JvmLoweredDeclarationOrigin.LAMBDA_IMPL ||
            origin == JvmLoweredDeclarationOrigin.SUSPEND_LAMBDA ||
            origin == JvmLoweredDeclarationOrigin.FUNCTION_REFERENCE_IMPL ||
            origin == JvmLoweredDeclarationOrigin.GENERATED_PROPERTY_REFERENCE

internal object JvmVisibilityPolicy : VisibilityPolicy {
    // Note: any condition that results in non-`LOCAL` visibility here should be duplicated in `JvmLocalDeclarationPopupLowering`,
    // else it won't detect the class as local.
    override fun forClass(declaration: IrClass, inPublicInlineScope: Boolean): DescriptorVisibility =
        if (declaration.isGeneratedLambdaClass) {
            scopedVisibility(inPublicInlineScope)
        } else {
            declaration.visibility
        }

    override fun forConstructor(declaration: IrConstructor, inInlineFunctionScope: Boolean): DescriptorVisibility =
        if (declaration.parentAsClass.isAnonymousObject)
            scopedVisibility(inInlineFunctionScope)
        else
            declaration.visibility

    override fun forCapturedField(value: IrValueSymbol): DescriptorVisibility =
        JavaDescriptorVisibilities.PACKAGE_VISIBILITY // avoid requiring a synthetic accessor for it

    private fun scopedVisibility(makePublic: Boolean): DescriptorVisibility =
        if (makePublic) DescriptorVisibilities.PUBLIC else JavaDescriptorVisibilities.PACKAGE_VISIBILITY
}
