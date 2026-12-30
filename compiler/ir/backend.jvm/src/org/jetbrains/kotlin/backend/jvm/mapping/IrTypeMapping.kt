/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.mapping

import org.jetbrains.kotlin.backend.jvm.ir.isJvmInterface
import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.codegen.signature.JvmSignatureWriter
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.getClass
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.isKFunction
import org.jetbrains.kotlin.ir.util.isKSuspendFunction
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.resolve.jvm.AsmTypes
import org.jetbrains.org.objectweb.asm.Type

fun IrTypeMapper.mapType(irVariable: IrVariable): Type =
    mapType(irVariable.type)

fun IrTypeMapper.mapType(irValueParameter: IrValueParameter): Type =
    mapType(irValueParameter.type)

fun IrTypeMapper.mapType(irField: IrField): Type =
    mapType(irField.type)

fun IrTypeMapper.mapSupertype(irType: IrType, sw: JvmSignatureWriter): Type =
    mapType(irType, TypeMappingMode.SUPER_TYPE, sw)

fun IrTypeMapper.mapClass(irClass: IrClass): Type =
    mapType(irClass.defaultType, TypeMappingMode.CLASS_DECLARATION)

fun IrTypeMapper.mapOwner(irClass: IrClass): Type =
    mapType(irClass.defaultType, TypeMappingMode.GENERIC_ARGUMENT)

fun IrTypeMapper.mapTypeAsDeclaration(irType: IrType): Type =
    mapType(irType, TypeMappingMode.CLASS_DECLARATION)

fun IrTypeMapper.mapTypeParameter(irType: IrType, sw: JvmSignatureWriter): Type =
    mapType(irType, TypeMappingMode.GENERIC_ARGUMENT, sw)

// Return true if JVM type `actualType` with Kotlin IR type `erasedSourceType` is known to implement the interface `target`.
// This function conservatively returns false for certain cases.
// Assumes local class JVM names have been assigned.
fun IrTypeMapper.implementsJvmInterface(
    actualType: Type,
    erasedSourceType: IrType,
    target: Type,
): Boolean {
    if (actualType.sort != Type.OBJECT || target.sort != Type.OBJECT) return false
    if (actualType == AsmTypes.OBJECT_TYPE || target == AsmTypes.OBJECT_TYPE) return false
    val sourceClass = resolveVerifiedJvmClass(actualType, erasedSourceType) ?: return false
    if (actualType == target) return sourceClass.isJvmInterface
    return hasMatchingJvmSuperInterface(sourceClass, target)
}


// Resolves `erasedSourceType` to its IRClass.
// If the class matches `actualType`, return it, otherwise `null`.
// Returns `null` for KFunctions.
private fun IrTypeMapper.resolveVerifiedJvmClass(actualType: Type, erasedSourceType: IrType): IrClass? {
    val sourceClass = erasedSourceType.getClass() ?: return null
    // KFunction subtyping is different between JVM and Kotlin IR.
    if (sourceClass.symbol.isKFunction() || sourceClass.symbol.isKSuspendFunction()) return null
    if (mapClassNonMaterialized(sourceClass) != actualType) return null
    return sourceClass
}


// Return true if interface `target` is known to be a strict JVM supertype of `current`.
private fun IrTypeMapper.hasMatchingJvmSuperInterface(
    current: IrClass,
    target: Type,
    visited: MutableSet<IrClass> = mutableSetOf(current),
): Boolean {
    // Perform a walk of the supertype dag to find the target
    for (superType in current.superTypes) {
        val superClass = superType.getClass() ?: continue
        if (!visited.add(superClass)) continue
        // KFunction subtyping is different between JVM and Kotlin IR.
        if (superClass.symbol.isKFunction() || superClass.symbol.isKSuspendFunction()) continue
        if (superClass.isJvmInterface && mapClassNonMaterialized(superClass) == target) return true
        if (hasMatchingJvmSuperInterface(superClass, target, visited)) return true
    }
    return false
}

// Map the given class to the JVM reference type without materializing it.
private fun IrTypeMapper.mapClassNonMaterialized(irClass: IrClass): Type =
    mapType(irClass.defaultType, TypeMappingMode.GENERIC_ARGUMENT, materialized = false)

internal fun getJvmShortName(klass: IrClass): String =
    klass.fqNameWhenAvailable?.toUnsafe()?.let { JavaToKotlinClassMap.mapKotlinToJava(it)?.shortClassName?.asString() }
        ?: SpecialNames.safeIdentifier(klass.name).identifier

internal class PossiblyInnerIrType(
    val classifier: IrClass,
    val arguments: List<IrTypeArgument>,
    private val outerType: PossiblyInnerIrType?
) {
    fun segments(): List<PossiblyInnerIrType> = outerType?.segments().orEmpty() + this
}

internal fun IrSimpleType.buildPossiblyInnerType(): PossiblyInnerIrType? =
    buildPossiblyInnerType(classOrNull?.owner, 0)

private fun IrSimpleType.buildPossiblyInnerType(classifier: IrClass?, index: Int): PossiblyInnerIrType? {
    if (classifier == null) return null

    val toIndex = classifier.typeParameters.size + index
    if (!classifier.isInner) {
        assert(toIndex == arguments.size || classifier.visibility == DescriptorVisibilities.LOCAL) {
            "${arguments.size - toIndex} trailing arguments were found in this type: ${render()}"
        }

        return PossiblyInnerIrType(classifier, arguments.subList(index, toIndex), null)
    }

    val argumentsSubList = arguments.subList(index, toIndex)
    return PossiblyInnerIrType(
        classifier, argumentsSubList,
        buildPossiblyInnerType(classifier.parentAsClass, toIndex)
    )
}
