/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.utils

import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.isClass
import org.jetbrains.kotlin.descriptors.isInterface
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.backend.js.*
import org.jetbrains.kotlin.ir.backend.js.ir.JsIrBuilder
import org.jetbrains.kotlin.ir.backend.js.ir.isExported
import org.jetbrains.kotlin.ir.backend.js.lower.isEs6PrimaryConstructorReplacement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.defaultArgumentsOriginalFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetFieldImpl
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrReturnableBlockSymbol
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.JsStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.butIf

val IrFile.nameWithoutExtension: String get() = name.substringBeforeLast(".kt")

fun IrClass.jsConstructorReference(context: JsIrBackendContext): IrExpression {
    return JsIrBuilder.buildCall(context.symbols.jsClass, origin = JsStatementOrigins.CLASS_REFERENCE)
        .apply {
            typeArguments[0] = defaultType
        }
}

fun IrDeclaration.isExportedMember(context: JsIrBackendContext) =
    parentClassOrNull != null && isExported(context)


fun IrAnnotationContainer.isJsStaticDeclaration(): Boolean =
    hasAnnotation(JsStandardClassIds.Annotations.JsStatic) ||
            (this as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.hasAnnotation(JsStandardClassIds.Annotations.JsStatic) == true ||
            (this as? IrProperty)?.getter?.hasAnnotation(JsStandardClassIds.Annotations.JsStatic) == true


fun IrDeclaration?.isExportedClass(context: JsIrBackendContext) =
    this is IrClass && kind.isClass && isExported(context)

fun IrDeclaration?.isExportedInterface(context: JsIrBackendContext) =
    this is IrClass && kind.isInterface && isExported(context)

fun IrReturn.isTheLastReturnStatementIn(target: IrReturnableBlockSymbol): Boolean {
    val ownerFirstStatement = target.owner.statements.singleOrNull()
    if (ownerFirstStatement is IrInlinedFunctionBlock) {
        return ownerFirstStatement.statements.lastOrNull() === this
    }
    return target.owner.statements.lastOrNull() === this
}

fun IrDeclarationWithName.getFqNameWithJsNameWhenAvailable(shouldIncludePackage: Boolean, isEsModules: Boolean): FqName {
    val name = getJsNameOrKotlinName()
    return when (val parent = parent) {
        is IrDeclarationWithName -> parent.getFqNameWithJsNameWhenAvailable(shouldIncludePackage, isEsModules).child(name)
        is IrPackageFragment ->
            (getKotlinOrJsQualifier(parent, shouldIncludePackage)?.child(name) ?: FqName(name.identifier))
                .butIf(isEsModules && this is IrClass && isObject && !isExternal) {
                    // In ES modules, static members of a top-level object actually live in the <object name>.$metadata.type namespace,
                    // rather than just the <object name> namespace.
                    it.child(Name.identifier($$"$metadata$")).child(Name.identifier("type"))
                }
        else -> FqName(name.identifier)
    }
}

fun IrConstructor.hasStrictSignature(context: JsIrBackendContext): Boolean {
    val primitives = with(context.irBuiltIns) { primitiveTypesToPrimitiveArrays.values + stringClass }
    return with(parentAsClass) {
        isExternal ||
                isExpect ||
                isAnnotationClass ||
                context.inlineClassesUtils.isClassInlineLike(this) ||
                hasDynamicSuperclass(context) ||
                symbol in primitives
    }
}

private fun IrDeclaration.getKotlinOrJsQualifier(parent: IrPackageFragment, shouldIncludePackage: Boolean): FqName? {
    return (getJsQualifier() ?: (parent as? IrFile)?.getJsQualifier())
        ?.let { FqName(it) } ?: parent.packageFqName.takeIf { shouldIncludePackage }
}

val IrClass.isInstantiableEnum: Boolean
    get() = isEnumClass && !isExpect && !isEffectivelyExternal()

val IrDeclaration.parentEnumClassOrNull: IrClass?
    get() = parents.filterIsInstance<IrClass>().firstOrNull { it.isInstantiableEnum }

fun IrFunctionSymbol.isUnitInstanceFunction(context: JsIrBackendContext): Boolean {
    return owner.origin === JsLoweredDeclarationOrigin.OBJECT_GET_INSTANCE_FUNCTION &&
            owner.returnType.classifierOrNull === context.irBuiltIns.unitClass
}

// TODO: the code is written to pass Repl tests, so we should understand. why in Repl tests we don't have backingField
fun JsIrBackendContext.getVoid(): IrExpression =
    symbols.void.owner.backingField?.let {
        IrGetFieldImpl(
            UNDEFINED_OFFSET,
            UNDEFINED_OFFSET,
            it.symbol,
            irBuiltIns.nothingNType
        )
    } ?: IrConstImpl.constNull(
        UNDEFINED_OFFSET,
        UNDEFINED_OFFSET,
        irBuiltIns.nothingNType
    )

fun irEmpty(context: JsIrBackendContext): IrExpression {
    return JsIrBuilder.buildComposite(context.dynamicType, emptyList())
}

fun IrSimpleFunction.isObjectInstanceGetter(): Boolean {
    return origin == JsLoweredDeclarationOrigin.OBJECT_GET_INSTANCE_FUNCTION
}

fun IrField.isObjectInstanceField(): Boolean {
    return origin == IrDeclarationOrigin.FIELD_FOR_OBJECT_INSTANCE
}

fun IrClass.findDefaultConstructorForReflection(): IrFunction? =
    defaultConstructorForReflection?.let { it.constructorFactory ?: it }

val IrClass.primaryConstructorReplacement: IrSimpleFunction?
    get() = findDeclaration<IrSimpleFunction> { it.isEs6PrimaryConstructorReplacement }

val IrClass.shouldGenerateObjectWithGetInstanceInEsModuleTypeScript: Boolean
    get() = !isEffectivelyExternal() && (parent as? IrClass).let { it == null || (it.isInterface && !isCompanion) }

fun IrClass.typeScriptInnerClassReference(): String {
    val name = getJsNameOrKotlinName().identifier
    if (parent !is IrClass) return name
    return "${parentAsClass.typeScriptInnerClassReference()}.$name"
}

val IrDeclarationWithName.isDataClassCopy: Boolean
    get() = this is IrSimpleFunction && (defaultArgumentsOriginalFunction ?: this).isDataClassCopy

val IrFunction.isDataClassCopy: Boolean
    get() = origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER
            && name == StandardNames.DATA_CLASS_COPY
            && parentClassOrNull?.isData == true

internal fun IrClass.hasDynamicSuperclass(context: JsIrBackendContext): Boolean =
    superClass?.symbol == context.symbols.jsDynamicSuperclass
