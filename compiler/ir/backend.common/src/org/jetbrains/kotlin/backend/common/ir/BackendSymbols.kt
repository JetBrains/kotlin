/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.ir

import org.jetbrains.kotlin.builtins.PrimitiveType
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.ir.*
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.util.OperatorNameConventions

@OptIn(InternalSymbolFinderAPI::class)
abstract class BackendSymbols(irBuiltIns: IrBuiltIns) : PreSerializationSymbols.Impl(irBuiltIns) {
    val primitiveIteratorsByType = mapOf(
        PrimitiveType.BOOLEAN to irBuiltIns.booleanIterator,
        PrimitiveType.CHAR to irBuiltIns.charIterator,
        PrimitiveType.BYTE to irBuiltIns.byteIterator,
        PrimitiveType.SHORT to irBuiltIns.shortIterator,
        PrimitiveType.INT to irBuiltIns.intIterator,
        PrimitiveType.FLOAT to irBuiltIns.floatIterator,
        PrimitiveType.LONG to irBuiltIns.longIterator,
        PrimitiveType.DOUBLE to irBuiltIns.doubleIterator,
    )

    // The "...OrNull" variants are used for the classes below because the minimal stdlib used in tests do not include those classes.
    // It was not feasible to add them to the JS reduced runtime because all its transitive dependencies also need to be
    // added, which would include a lot of the full stdlib.
    val uIntProgression: IrClassSymbol? = ClassIds.UIntProgression.classSymbolOrNull()
    val uLongProgression: IrClassSymbol? = ClassIds.ULongProgression.classSymbolOrNull()
    val uIntRange: IrClassSymbol? = ClassIds.UIntRange.classSymbolOrNull()
    val uLongRange: IrClassSymbol? = ClassIds.ULongRange.classSymbolOrNull()
    val sequence: IrClassSymbol? = ClassIds.Sequence.classSymbolOrNull()

    val charProgression: IrClassSymbol = ClassIds.CharProgression.classSymbol()
    val intProgression: IrClassSymbol = ClassIds.IntProgression.classSymbol()
    val longProgression: IrClassSymbol = ClassIds.LongProgression.classSymbol()
    val progressionClasses = listOfNotNull(charProgression, intProgression, longProgression, uIntProgression, uLongProgression)

    val charRange: IrClassSymbol = ClassIds.CharRange.classSymbol()
    val intRange: IrClassSymbol = ClassIds.IntRange.classSymbol()
    val longRange: IrClassSymbol = ClassIds.LongRange.classSymbol()
    val rangeClasses = listOfNotNull(charRange, intRange, longRange, uIntRange, uLongRange)

    val closedRange: IrClassSymbol = ClassIds.ClosedRange.classSymbol()
    val openEndRange: IrClassSymbol = ClassIds.OpenEndRange.classSymbol()

    abstract val getProgressionLastElementByReturnType: Map<IrClassifierSymbol, IrSimpleFunctionSymbol>

    val toUIntByExtensionReceiver: Map<IrClassifierSymbol, IrSimpleFunctionSymbol> by CallableIds.toUIntExtension.functionSymbolAssociatedBy {
        it.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classifierOrFail
            ?: error("Expected extension receiver for ${it.render()}")
    }

    val toULongByExtensionReceiver: Map<IrClassifierSymbol, IrSimpleFunctionSymbol> by CallableIds.toULongExtension.functionSymbolAssociatedBy {
        it.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classifierOrFail
            ?: error("Expected extension receiver for ${it.render()}")
    }

    val integerClasses = listOf(irBuiltIns.byteClass, irBuiltIns.shortClass, irBuiltIns.intClass, irBuiltIns.longClass)

    val progressionElementTypes: Collection<IrType> by lazy {
        listOfNotNull(
            irBuiltIns.byteClass, irBuiltIns.shortClass, irBuiltIns.intClass, irBuiltIns.longClass, irBuiltIns.charClass,
            irBuiltIns.ubyteClass, irBuiltIns.ushortClass, irBuiltIns.uintClass, irBuiltIns.ulongClass
        ).map { it.defaultType }
    }

    val extensionToString: IrSimpleFunctionSymbol by CallableIds.extensionToString.functionSymbol {
        it.hasShape(extensionReceiver = true, parameterTypes = listOf(irBuiltIns.anyNType))
    }
    val memberToString: IrSimpleFunctionSymbol by CallableIds.memberToString.functionSymbol()
    val extensionStringPlus: IrSimpleFunctionSymbol by CallableIds.extensionStringPlus.functionSymbol {
        it.hasShape(
            extensionReceiver = true,
            regularParameters = 1,
            parameterTypes = listOf(irBuiltIns.stringType.makeNullable(), irBuiltIns.anyNType)
        )
    }
    val memberStringPlus: IrSimpleFunctionSymbol by CallableIds.memberPlus.functionSymbol()

    abstract val throwNullPointerException: IrSimpleFunctionSymbol
    abstract val throwTypeCastException: IrSimpleFunctionSymbol

    abstract val throwKotlinNothingValueException: IrSimpleFunctionSymbol

    abstract val stringBuilder: IrClassSymbol

    abstract val coroutineSuspendedGetter: IrSimpleFunctionSymbol

    abstract val getContinuation: IrSimpleFunctionSymbol

    abstract val continuationClass: IrClassSymbol

    abstract val returnIfSuspended: IrSimpleFunctionSymbol

    abstract val functionAdapter: IrClassSymbol

    abstract val defaultConstructorMarker: IrClassSymbol

    /**
     * `<T, R> (v: T): R` reinterpreting a value of inline class type `T` as its unboxed representation `R`.
     */
    open val unsafeCoerceToUnboxedIntrinsic: IrSimpleFunctionSymbol?
        get() = null

    /**
     * `<T, R> (v: T): R` reinterpreting the unboxed representation `T` of inline class type `R` as a value of `R`.
     */
    open val unsafeCoerceFromUnboxedIntrinsic: IrSimpleFunctionSymbol?
        get() = null

    open val getWithoutBoundCheckName: Name?
        get() = null

    open val setWithoutBoundCheckName: Name?
        get() = null

    open fun arraySizePropertyGetter(arrayType: IrType): IrSimpleFunction =
        arrayType.getClass()!!.getPropertyGetter("size")!!.owner

    open fun arrayElementGetter(arrayType: IrType, intType: IrType): IrSimpleFunction {
        val isArray = arrayType.isArray() || arrayType.isPrimitiveArray()
        val getFunctionName = if (isArray && getWithoutBoundCheckName != null) getWithoutBoundCheckName else OperatorNameConventions.GET
        return arrayType.getClass()!!.functions.single {
            it.name == getFunctionName &&
                    it.hasShape(dispatchReceiver = true, regularParameters = 1, parameterTypes = listOf(null, intType))
        }
    }

    /**
     * Determines whether the provided function call is free of side effects.
     * If it is, then we consider this function to be pure and that unblocks some backend optimizations.
     */
    open fun isSideEffectFree(call: IrCall): Boolean {
        return false
    }
}

abstract class BackendKlibSymbols(irBuiltIns: IrBuiltIns) : PreSerializationKlibSymbols, BackendSymbols(irBuiltIns) {
    final override val getProgressionLastElementByReturnType: Map<IrClassifierSymbol, IrSimpleFunctionSymbol> by CallableId(StandardNames.KOTLIN_INTERNAL_FQ_NAME, Name.identifier("getProgressionLastElement")).functionSymbolAssociatedBy {
        it.returnType.classifierOrFail
    }

    val primitiveSharedVariableBoxes: Map<IrType, PreSerializationKlibSymbols.SharedVariableBoxClassInfo> = PrimitiveType.entries.associate {
        irBuiltIns.primitiveTypeToIrType[it]!! to findSharedVariableBoxClass(it)
    }

    val arraysContentEquals: Map<IrType, IrSimpleFunctionSymbol> by contentEquals.functionSymbolAssociatedBy(
        condition = { it.hasShape(extensionReceiver = true, regularParameters = 1) && it.parameters[0].type.isNullable() },
        getKey = { it.parameters[0].type.makeNotNull() }
    )

    val staticInitializationFailure by staticInitializationFailureCallableId.functionSymbol()

    companion object {
        private val String.collectionsCallableId get() = CallableId(StandardNames.COLLECTIONS_PACKAGE_FQ_NAME, Name.identifier(this))
        private val contentEquals = "contentEquals".collectionsCallableId

        private val String.baseInternalCallableId get() = CallableId(StandardClassIds.BASE_INTERNAL_PACKAGE, Name.identifier(this))
        private val staticInitializationFailureCallableId = "staticInitializationFailure".baseInternalCallableId
    }
}

private object ClassIds {
    private val String.rangesClassId get() = ClassId(StandardNames.RANGES_PACKAGE_FQ_NAME, Name.identifier(this))
    val CharProgression = "CharProgression".rangesClassId
    val IntProgression = "IntProgression".rangesClassId
    val LongProgression = "LongProgression".rangesClassId
    val CharRange = "CharRange".rangesClassId
    val IntRange = "IntRange".rangesClassId
    val LongRange = "LongRange".rangesClassId
    val ClosedRange = "ClosedRange".rangesClassId
    val OpenEndRange = "OpenEndRange".rangesClassId
    val UIntProgression = "UIntProgression".rangesClassId
    val ULongProgression = "ULongProgression".rangesClassId
    val UIntRange = "UIntRange".rangesClassId
    val ULongRange = "ULongRange".rangesClassId

    private val String.sequencesClassId get() = ClassId(StandardClassIds.BASE_SEQUENCES_PACKAGE, Name.identifier(this))
    val Sequence = "Sequence".sequencesClassId
}

private object CallableIds {
    private val Name.baseCallableId: CallableId get() = CallableId(StandardNames.BUILT_INS_PACKAGE_FQ_NAME, this)
    val toUIntExtension: CallableId = OperatorNameConventions.TO_UINT.baseCallableId
    val toULongExtension: CallableId = OperatorNameConventions.TO_ULONG.baseCallableId

    val extensionToString: CallableId = OperatorNameConventions.TO_STRING.baseCallableId
    val extensionStringPlus: CallableId = OperatorNameConventions.PLUS.baseCallableId
    val memberToString: CallableId = CallableId(StandardClassIds.Any, OperatorNameConventions.TO_STRING)
    val memberPlus: CallableId = CallableId(StandardClassIds.String, OperatorNameConventions.PLUS)
}
