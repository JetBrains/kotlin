/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js

import org.jetbrains.kotlin.backend.common.ir.BackendKlibSymbols
import org.jetbrains.kotlin.backend.common.ir.PreSerializationJsSymbols
import org.jetbrains.kotlin.backend.common.ir.PreSerializationWebSymbols
import org.jetbrains.kotlin.builtins.PrimitiveType
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.ir.*
import org.jetbrains.kotlin.ir.declarations.StageController
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrPropertySymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.hasShape
import org.jetbrains.kotlin.ir.util.isFunctionOrKFunction
import org.jetbrains.kotlin.ir.util.kotlinPackageFqn
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import java.util.*

abstract class BackendWebSymbols(
    irBuiltIns: IrBuiltIns,
) : PreSerializationWebSymbols, BackendKlibSymbols(irBuiltIns) {
    abstract val throwISE: IrSimpleFunctionSymbol
    abstract val throwIAE: IrSimpleFunctionSymbol

    open val coroutineImpl: IrClassSymbol = ClassIds.coroutineImpl.classSymbol()
    override val continuationClass: IrClassSymbol = ClassIds.continuation.classSymbol()
    override val coroutineSuspendedGetter: IrSimpleFunctionSymbol by CallableIds.coroutineSuspended.getterSymbol()

    val coroutineImplLabelPropertyGetter: IrSimpleFunctionSymbol by CallableIds.coroutineState.getterSymbol()
    val coroutineImplLabelPropertySetter: IrSimpleFunctionSymbol by CallableIds.coroutineState.setterSymbol()
    val coroutineImplResultSymbolGetter: IrSimpleFunctionSymbol by CallableIds.coroutineResult.getterSymbol()
    val coroutineImplExceptionPropertyGetter: IrSimpleFunctionSymbol by CallableIds.coroutineException.getterSymbol()
    val coroutineImplExceptionPropertySetter: IrSimpleFunctionSymbol by CallableIds.coroutineException.setterSymbol()
    val coroutineImplExceptionStatePropertyGetter: IrSimpleFunctionSymbol by CallableIds.coroutineExceptionState.getterSymbol()
    val coroutineImplExceptionStatePropertySetter: IrSimpleFunctionSymbol by CallableIds.coroutineExceptionState.setterSymbol()

    val testFun: IrSimpleFunctionSymbol? by CallableIds.test.functionSymbolOrNull()
    val suiteFun: IrSimpleFunctionSymbol? by CallableIds.suite.functionSymbolOrNull()
    val enumEntries: IrClassSymbol = ClassIds.EnumEntries.classSymbol()
    val createEnumEntries: IrSimpleFunctionSymbol by CallableIds.enumEntries
        .functionSymbol { it.parameters.firstOrNull()?.type?.isFunctionOrKFunction() == false }
}

class BackendJsSymbols(
    irBuiltIns: IrBuiltIns,
    private val stageController: StageController,
    private val compileLongAsBigint: Boolean
) : PreSerializationJsSymbols by PreSerializationJsSymbols.Impl(irBuiltIns), BackendWebSymbols(irBuiltIns) {
    val noWhenBranchMatchedException: IrSimpleFunctionSymbol by CallableIds.noWhenBranchMatchedException.functionSymbol()

    override val throwNullPointerException: IrSimpleFunctionSymbol by CallableIds.throwNpe.functionSymbol()

    override val throwTypeCastException: IrSimpleFunctionSymbol by CallableIds.throwCce.functionSymbol()

    override val throwKotlinNothingValueException: IrSimpleFunctionSymbol by CallableIds.throwKotlinNothingValueException.functionSymbol()

    override val throwISE: IrSimpleFunctionSymbol by CallableIds.throwIse.functionSymbol()

    override val throwIAE: IrSimpleFunctionSymbol by CallableIds.throwIae.functionSymbol()

    private val _stringBuilder = ClassIds.StringBuilder.classSymbolOrNull()
    override val stringBuilder: IrClassSymbol
        get() = _stringBuilder ?: TODO("Not implemented")

    override val getContinuation: IrSimpleFunctionSymbol by CallableIds.getContinuation.functionSymbol()

    val coroutineEmptyContinuation: IrPropertySymbol by CallableIds.EmptyContinuation.propertySymbol()

    override val returnIfSuspended: IrSimpleFunctionSymbol by CallableIds.returnIfSuspended.functionSymbol()

    override val functionAdapter: IrClassSymbol = ClassIds.FunctionAdapter.classSymbol()

    override val defaultConstructorMarker: IrClassSymbol = ClassIds.DefaultConstructorMarker.classSymbol()

    internal val subStringFunction: IrSimpleFunctionSymbol by CallableIds.subString.functionSymbol {
        it.hasShape(
            extensionReceiver = true,
            regularParameters = 2,
            parameterTypes = listOf(irBuiltIns.stringType, irBuiltIns.intType, irBuiltIns.intType)
        )
    }

    override fun isSideEffectFree(call: IrCall): Boolean =
        call.symbol in primitiveToLiteralConstructor.values ||
                call.symbol == arrayLiteral ||
                call.symbol == arrayConcat ||
                call.symbol == jsBoxIntrinsic ||
                call.symbol == jsUnboxIntrinsic

    // --- JS symbols ---
    // Modes
    val jsIsEs6: IrSimpleFunctionSymbol by CallableIds.jsIsEs6.functionSymbol()

    // Global variables
    val void: IrPropertySymbol by CallableIds.VOID.propertySymbol()
    val globalThis: IrPropertySymbol by CallableIds.globalThis.propertySymbol()

    // Equality operations:

    val jsEqeq: IrSimpleFunctionSymbol by CallableIds.jsEqeq.functionSymbol()
    val jsNotEq: IrSimpleFunctionSymbol by CallableIds.jsNotEq.functionSymbol()
    val jsEqeqeq: IrSimpleFunctionSymbol by CallableIds.jsEqeqeq.functionSymbol()
    val jsNotEqeq: IrSimpleFunctionSymbol by CallableIds.jsNotEqeq.functionSymbol()

    val jsGt: IrSimpleFunctionSymbol by CallableIds.jsGt.functionSymbol()
    val jsGtEq: IrSimpleFunctionSymbol by CallableIds.jsGtEq.functionSymbol()
    val jsLt: IrSimpleFunctionSymbol by CallableIds.jsLt.functionSymbol()
    val jsLtEq: IrSimpleFunctionSymbol by CallableIds.jsLtEq.functionSymbol()


    // Unary operations:

    val jsNot: IrSimpleFunctionSymbol by CallableIds.jsNot.functionSymbol()

    val jsUnaryPlus: IrSimpleFunctionSymbol by CallableIds.jsUnaryPlus.functionSymbol()
    val jsUnaryMinus: IrSimpleFunctionSymbol by CallableIds.jsUnaryMinus.functionSymbol()

    val jsPrefixInc: IrSimpleFunctionSymbol by CallableIds.jsPrefixInc.functionSymbol()
    val jsPostfixInc: IrSimpleFunctionSymbol by CallableIds.jsPostfixInc.functionSymbol()
    val jsPrefixDec: IrSimpleFunctionSymbol by CallableIds.jsPrefixDec.functionSymbol()
    val jsPostfixDec: IrSimpleFunctionSymbol by CallableIds.jsPostfixDec.functionSymbol()

    val jsDelete: IrSimpleFunctionSymbol by CallableIds.jsDelete.functionSymbol()

    val longUnaryMinus: IrSimpleFunctionSymbol by CallableIds.negate(compileLongAsBigint).functionSymbol()

    // Binary operations:

    val jsPlus: IrSimpleFunctionSymbol by CallableIds.jsPlus.functionSymbol()
    val jsMinus: IrSimpleFunctionSymbol by CallableIds.jsMinus.functionSymbol()
    val jsMult: IrSimpleFunctionSymbol by CallableIds.jsMult.functionSymbol()
    val jsDiv: IrSimpleFunctionSymbol by CallableIds.jsDiv.functionSymbol()
    val jsMod: IrSimpleFunctionSymbol by CallableIds.jsMod.functionSymbol()
    val jsIdiv: IrSimpleFunctionSymbol by CallableIds.idiv.functionSymbol()
    val jsIrem: IrSimpleFunctionSymbol by CallableIds.irem.functionSymbol()

    val jsPlusAssign: IrSimpleFunctionSymbol by CallableIds.jsPlusAssign.functionSymbol()
    val jsMinusAssign: IrSimpleFunctionSymbol by CallableIds.jsMinusAssign.functionSymbol()
    val jsMultAssign: IrSimpleFunctionSymbol by CallableIds.jsMultAssign.functionSymbol()
    val jsDivAssign: IrSimpleFunctionSymbol by CallableIds.jsDivAssign.functionSymbol()
    val jsModAssign: IrSimpleFunctionSymbol by CallableIds.jsModAssign.functionSymbol()

    val jsAnd: IrSimpleFunctionSymbol by CallableIds.jsAnd.functionSymbol()
    val jsOr: IrSimpleFunctionSymbol by CallableIds.jsOr.functionSymbol()

    val jsIn: IrSimpleFunctionSymbol by CallableIds.jsIn.functionSymbol()

    val longAdd: IrSimpleFunctionSymbol by CallableIds.add(compileLongAsBigint).functionSymbol()
    val longSubtract: IrSimpleFunctionSymbol by CallableIds.subtract(compileLongAsBigint).functionSymbol()
    val longMultiply: IrSimpleFunctionSymbol by CallableIds.multiply(compileLongAsBigint).functionSymbol()
    val longDivide: IrSimpleFunctionSymbol by CallableIds.divide(compileLongAsBigint).functionSymbol()
    val longModulo: IrSimpleFunctionSymbol by CallableIds.modulo(compileLongAsBigint).functionSymbol()

    // Bit operations:

    val jsBitAnd: IrSimpleFunctionSymbol by CallableIds.jsBitAnd.functionSymbol()
    val jsBitOr: IrSimpleFunctionSymbol by CallableIds.jsBitOr.functionSymbol()
    val jsBitXor: IrSimpleFunctionSymbol by CallableIds.jsBitXor.functionSymbol()
    val jsBitNot: IrSimpleFunctionSymbol by CallableIds.jsBitNot.functionSymbol()

    val jsBitShiftR: IrSimpleFunctionSymbol by CallableIds.jsBitShiftR.functionSymbol()
    val jsBitShiftRU: IrSimpleFunctionSymbol by CallableIds.jsBitShiftRU.functionSymbol()
    val jsBitShiftL: IrSimpleFunctionSymbol by CallableIds.jsBitShiftL.functionSymbol()

    val longAnd: IrSimpleFunctionSymbol? by CallableIds.bitwiseAnd(compileLongAsBigint).functionSymbolOrNull()
    val longOr: IrSimpleFunctionSymbol? by CallableIds.bitwiseOr(compileLongAsBigint).functionSymbolOrNull()
    val longXor: IrSimpleFunctionSymbol? by CallableIds.bitwiseXor(compileLongAsBigint).functionSymbolOrNull()
    val longInv: IrSimpleFunctionSymbol? by CallableIds.invert(compileLongAsBigint).functionSymbolOrNull()
    val longShiftLeft: IrSimpleFunctionSymbol by CallableIds.shiftLeft(compileLongAsBigint).functionSymbol()
    val longShiftRight: IrSimpleFunctionSymbol by CallableIds.shiftRight(compileLongAsBigint).functionSymbol()
    val longShiftRightUnsigned: IrSimpleFunctionSymbol by CallableIds.shiftRightUnsigned(compileLongAsBigint).functionSymbol()

    // Type checks:

    val jsInstanceOf: IrSimpleFunctionSymbol by CallableIds.jsInstanceOfIntrinsic.functionSymbol()
    val jsTypeOf: IrSimpleFunctionSymbol by CallableIds.jsTypeOf.functionSymbol()
    val isExternalObject: IrSimpleFunctionSymbol by CallableIds.isExternalObject.functionSymbol()

    val jsIsFunction: IrSimpleFunctionSymbol by CallableIds.jsIsFunction.functionSymbol()
    val jsMethodReference: IrSimpleFunctionSymbol by CallableIds.jsMethodReference.functionSymbol()

    // Number conversions:

    val jsNumberToByte: IrSimpleFunctionSymbol by CallableIds.numberToByte.functionSymbol()
    val jsNumberToDouble: IrSimpleFunctionSymbol by CallableIds.numberToDouble.functionSymbol()
    val jsNumberToInt: IrSimpleFunctionSymbol by CallableIds.numberToInt.functionSymbol()
    val jsNumberToShort: IrSimpleFunctionSymbol by CallableIds.numberToShort.functionSymbol()
    val jsNumberToLong: IrSimpleFunctionSymbol by CallableIds.numberToLong(compileLongAsBigint).functionSymbol()
    val jsNumberToChar: IrSimpleFunctionSymbol by CallableIds.numberToChar.functionSymbol()
    val jsToByte: IrSimpleFunctionSymbol by CallableIds.toByte.functionSymbol()
    val jsToShort: IrSimpleFunctionSymbol by CallableIds.toShort.functionSymbol()

    val longFromInt: IrSimpleFunctionSymbol by CallableIds.fromInt(compileLongAsBigint).functionSymbol()

    val longToByte: IrSimpleFunctionSymbol by CallableIds.convertToByte(compileLongAsBigint).functionSymbol()
    val longToNumber: IrSimpleFunctionSymbol by CallableIds.toNumber(compileLongAsBigint).functionSymbol()
    val longToShort: IrSimpleFunctionSymbol by CallableIds.convertToShort(compileLongAsBigint).functionSymbol()
    val longToInt: IrSimpleFunctionSymbol by CallableIds.convertToInt(compileLongAsBigint).functionSymbol()
    val longToChar: IrSimpleFunctionSymbol by CallableIds.convertToChar(compileLongAsBigint).functionSymbol()

    val longFromTwoInts: IrSimpleFunctionSymbol? by CallableIds.longFromTwoInts(compileLongAsBigint).functionSymbolOrNull()
    val longLowBits: IrSimpleFunctionSymbol? by CallableIds.lowBits(compileLongAsBigint).functionSymbolOrNull()
    val longHighBits: IrSimpleFunctionSymbol? by CallableIds.highBits(compileLongAsBigint).functionSymbolOrNull()

    val ulongDivideImpl: IrSimpleFunctionSymbol by CallableIds.ulongDivide(compileLongAsBigint).functionSymbol()
    val ulongRemainderImpl: IrSimpleFunctionSymbol by CallableIds.ulongRemainder(compileLongAsBigint).functionSymbol()
    val ulongToDoubleImpl: IrSimpleFunctionSymbol by CallableIds.ulongToDouble(compileLongAsBigint).functionSymbol()
    val ulongFromUnsignedSafeDoubleImpl: IrSimpleFunctionSymbol by CallableIds.ulongFromUnsignedSafeDouble(compileLongAsBigint).functionSymbol()
    val ulongToStringWithBaseImpl: IrSimpleFunctionSymbol by run {
        val functions by CallableIds.ulongToStringWithBase(compileLongAsBigint).functionSymbols()
        lazy { functions.single { it.owner.parameters.size == 2 } }
    }

    val ulongDivide: IrSimpleFunctionSymbol by CallableIds.ulongDivide.functionSymbol()
    val ulongRemainder: IrSimpleFunctionSymbol by CallableIds.ulongRemainder.functionSymbol()
    val ulongToDouble: IrSimpleFunctionSymbol by CallableIds.ulongToDouble.functionSymbol()
    val ulongFromUnsignedSafeDouble: IrSimpleFunctionSymbol by CallableIds.ulongFromUnsignedSafeDouble.functionSymbol()

    val ulongToStringWithBase: IrSimpleFunctionSymbol by run {
        val functions by CallableIds.ulongToString.functionSymbols()
        lazy { functions.single { it.owner.parameters.size == 2 } }
    }

    // RTTI:
    enum class RuntimeMetadataKind(val namePart: String, val isSpecial: Boolean = false) {
        CLASS("Class"),
        OBJECT("Object"),
        INTERFACE("Interface"),
        LAMBDA("Lambda", isSpecial = true),
        COROUTINE("Coroutine", isSpecial = true),
        FUNCTION_REFERENCE("FunctionReference", isSpecial = true),
        COMPANION_OBJECT("Companion", isSpecial = true)
    }

    private val initMetadataSymbols: Map<RuntimeMetadataKind, Lazy<IrSimpleFunctionSymbol>> = buildMap {
        for (kind in RuntimeMetadataKind.entries) {
            put(kind, "initMetadataFor${kind.namePart}".jsCallableId.functionSymbol())
        }
    }

    fun getInitMetadataSymbol(kind: RuntimeMetadataKind): IrSimpleFunctionSymbol? =
        initMetadataSymbols[kind]?.value

    val makeAssociatedObjectMapES5: IrSimpleFunctionSymbol by CallableIds.makeAssociatedObjectMapES5.functionSymbol()
    val getAssociatedObjectId: IrSimpleFunctionSymbol by CallableIds.getAssociatedObjectId.functionSymbol()
    val nextAssociatedObjectId: IrSimpleFunctionSymbol by CallableIds.nextAssociatedObjectId.functionSymbol()

    val isInterfaceSymbol: IrSimpleFunctionSymbol by CallableIds.isInterface.functionSymbol()
    val isArraySymbol: IrSimpleFunctionSymbol by CallableIds.isArray.functionSymbol()
    //    val isCharSymbol = CallableIds.isChar.functionSymbol()
    val isSuspendFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.isSuspendFunction.functionSymbol()

    val isNumberSymbol: IrSimpleFunctionSymbol by CallableIds.isNumber.functionSymbol()
    val isComparableSymbol: IrSimpleFunctionSymbol by CallableIds.isComparable.functionSymbol()
    val isCharSequenceSymbol: IrSimpleFunctionSymbol by CallableIds.isCharSequence.functionSymbol()

    val longCopyOfRange: IrSimpleFunctionSymbol by CallableIds.longCopyOfRange.functionSymbol()

    val longCopyOfRangeForBoxedLong: IrSimpleFunctionSymbol? by CallableIds.longCopyOfRange(compileLongAsBigint).functionSymbolOrNull()

    val isPrimitiveArray: Map<PrimitiveType, IrSimpleFunctionSymbol?> by run {
        val isBooleanArray by CallableIds.isBooleanArray.functionSymbol()
        val isByteArray by CallableIds.isByteArray.functionSymbol()
        val isShortArray by CallableIds.isShortArray.functionSymbol()
        val isCharArray by CallableIds.isCharArray.functionSymbol()
        val isIntArray by CallableIds.isIntArray.functionSymbol()
        val isFloatArray by CallableIds.isFloatArray.functionSymbol()
        val isLongArray by CallableIds.isLongArray(compileLongAsBigint).functionSymbolOrNull()
        val isDoubleArray by CallableIds.isDoubleArray.functionSymbol()
        lazy {
            mapOf(
                PrimitiveType.BOOLEAN to isBooleanArray,
                PrimitiveType.BYTE to isByteArray,
                PrimitiveType.SHORT to isShortArray,
                PrimitiveType.CHAR to isCharArray,
                PrimitiveType.INT to isIntArray,
                PrimitiveType.FLOAT to isFloatArray,
                PrimitiveType.LONG to isLongArray,
                PrimitiveType.DOUBLE to isDoubleArray,
            )
        }
    }

    // Enum

    val enumValueOfIntrinsic: IrSimpleFunctionSymbol by CallableIds.enumValueOfIntrinsic.functionSymbol()
    val enumValuesIntrinsic: IrSimpleFunctionSymbol by CallableIds.enumValuesIntrinsic.functionSymbol()
    val enumEntriesIntrinsic: IrSimpleFunctionSymbol by CallableIds.enumEntriesIntrinsic.functionSymbol()

    // Other:

    override val jsCode: IrSimpleFunctionSymbol by CallableIds.js.functionSymbol()
    val jsHashCode: IrSimpleFunctionSymbol by CallableIds.hashCode.functionSymbol()
    val jsGetBooleanHashCode: IrSimpleFunctionSymbol by CallableIds.getBooleanHashCode.functionSymbol()
    val jsGetNumberHashCode: IrSimpleFunctionSymbol by CallableIds.getNumberHashCode.functionSymbol()
    val jsGetObjectHashCode: IrSimpleFunctionSymbol by CallableIds.getObjectHashCode.functionSymbol()
    val jsGetStringHashCode: IrSimpleFunctionSymbol by CallableIds.getStringHashCode.functionSymbol()
    val jsBigIntHashCode: IrSimpleFunctionSymbol by CallableIds.bigIntHashCode.functionSymbol()
    val jsToString: IrSimpleFunctionSymbol by CallableIds.toString.functionSymbol()
    val jsAnyToString: IrSimpleFunctionSymbol by CallableIds.anyToString.functionSymbol()
    val jsCompareTo: IrSimpleFunctionSymbol by CallableIds.compareTo.functionSymbol()
    val jsEquals: IrSimpleFunctionSymbol by CallableIds.equals.functionSymbol()
    val jsNewTarget: IrSimpleFunctionSymbol by CallableIds.jsNewTarget.functionSymbol()
    val jsEmptyObject: IrSimpleFunctionSymbol by CallableIds.emptyObject.functionSymbol()
    val jsOpenInitializerBox: IrSimpleFunctionSymbol by CallableIds.openInitializerBox.functionSymbol()

    val longEquals: IrSimpleFunctionSymbol? by CallableIds.equalsLong(compileLongAsBigint).functionSymbolOrNull()

    val jsImul: IrSimpleFunctionSymbol by CallableIds.imul.functionSymbol()

    val jsUnreachableDeclarationLog: IrSimpleFunctionSymbol by CallableIds.unreachableDeclarationLog.functionSymbol()
    val jsUnreachableDeclarationException: IrSimpleFunctionSymbol by CallableIds.unreachableDeclarationException.functionSymbol()

    val jsNativeBoolean: IrSimpleFunctionSymbol by CallableIds.nativeBoolean.functionSymbol()
    val jsBooleanInExternalLog: IrSimpleFunctionSymbol by CallableIds.booleanInExternalLog.functionSymbol()
    val jsBooleanInExternalException: IrSimpleFunctionSymbol by CallableIds.booleanInExternalException.functionSymbol()

    val jsNewAnonymousClass: IrSimpleFunctionSymbol by CallableIds.jsNewAnonymousClass.functionSymbol()

    val longBoxedOne: IrPropertySymbol by CallableIds.longBoxedOne.propertySymbol()

    val jsGenerateInterfaceSymbol: IrSimpleFunctionSymbol by CallableIds.jsGenerateInterfaceSymbol.functionSymbol()
    val generateInterfaceSymbolById: IrSimpleFunctionSymbol by CallableIds.generateInterfaceSymbolById.functionSymbol()

    // Coroutines

    val jsYieldFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.jsYield.functionSymbol()
    val jsYieldStarFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.jsYieldStar.functionSymbol()

    val jsInvokeSuspendSuperType: IrSimpleFunctionSymbol by CallableIds.invokeSuspendSuperType.functionSymbol()
    val jsInvokeSuspendSuperTypeWithReceiver: IrSimpleFunctionSymbol by CallableIds.invokeSuspendSuperTypeWithReceiver.functionSymbol()
    val jsInvokeSuspendSuperTypeWithReceiverAndParam: IrSimpleFunctionSymbol by CallableIds.invokeSuspendSuperTypeWithReceiverAndParam.functionSymbol()

    val createCoroutineUnintercepted: Set<IrSimpleFunctionSymbol> by run {
        val list by CallableIds.createCoroutineUnintercepted.functionSymbols()
        lazy { list.toHashSet() }
    }
    val startCoroutineUninterceptedOrReturnNonGeneratorVersion: Set<IrSimpleFunctionSymbol> by run {
        val list by CallableIds.startCoroutineUninterceptedOrReturnNonGeneratorVersion.functionSymbols()
        lazy { list.toHashSet() }
    }

    val createCoroutineUninterceptedGeneratorVersion: Set<IrSimpleFunctionSymbol> by run {
        val list by CallableIds.createCoroutineUninterceptedGeneratorVersion.functionSymbols()
        lazy { list.toHashSet() }
    }
    val startCoroutineUninterceptedOrReturnGeneratorVersion: Set<IrSimpleFunctionSymbol> by run {
        val list by CallableIds.startCoroutineUninterceptedOrReturnGeneratorVersion.functionSymbols()
        lazy { list.toHashSet() }
    }

    val startCoroutineUninterceptedOrReturnGeneratorVersion1 by lazy(LazyThreadSafetyMode.NONE) {
        startCoroutineUninterceptedOrReturnGeneratorVersion.single { it.owner.hasShape(extensionReceiver = true, regularParameters = 1) }
    }
    val startCoroutineUninterceptedOrReturnGeneratorVersion2 by lazy(LazyThreadSafetyMode.NONE) {
        startCoroutineUninterceptedOrReturnGeneratorVersion.single { it.owner.hasShape(extensionReceiver = true, regularParameters = 2) }
    }

    val awaitFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.await.functionSymbol()
    val promisifyFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.promisify.functionSymbol()
    val suspendOrReturnFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.suspendOrReturn.functionSymbol()
    val orPromiseFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.orPromise.functionSymbol()
    val suspendLambdaRunFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.suspendLambdaRun.functionSymbol()

    val jsNumberRangeToNumber: IrSimpleFunctionSymbol by CallableIds.numberRangeToNumber.functionSymbol()
    val jsNumberRangeToLong: IrSimpleFunctionSymbol by CallableIds.numberRangeToLong.functionSymbol()
    val jsLongRangeToNumber: IrSimpleFunctionSymbol by CallableIds.longRangeToNumber.functionSymbol()
    val jsLongRangeToLong: IrSimpleFunctionSymbol by CallableIds.longRangeToLong.functionSymbol()

    val rangeUntilFunctions: Map<Pair<IrType, IrType>, IrSimpleFunctionSymbol> by CallableIds.until.functionSymbolAssociatedBy(
        condition = { it.hasShape(extensionReceiver = true, regularParameters = 1) },
        getKey = { it.parameters[0].type to it.parameters[1].type }
    )

    val promiseClassSymbol: IrClassSymbol = JsStandardClassIds.Promise.classSymbol()

    val longCompareToLong: IrSimpleFunctionSymbol? by CallableIds.compare(compileLongAsBigint).functionSymbolOrNull()

    val jsLongToString: IrSimpleFunctionSymbol by CallableIds.jsLongToString.functionSymbol()
    val longToStringImpl: IrSimpleFunctionSymbol by CallableIds.toStringImpl(compileLongAsBigint).functionSymbol()

    val isLongCompiledToBigInt: IrSimpleFunctionSymbol by CallableIds.isLongCompiledToBigInt.functionSymbol()

    val stringConstructorSymbol: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by StandardClassIds.String.primaryConstructorSymbol()

    val anyConstructorSymbol: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by StandardClassIds.Any.primaryConstructorSymbol()

    val kFunctionImplConstructorSymbol: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.KFunctionImpl.primaryConstructorSymbol()

    val jsObjectConstructorSymbol: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by JsStandardClassIds.JsObject.primaryConstructorSymbol()

    val unreachable: IrSimpleFunctionSymbol by CallableIds.unreachable.functionSymbol()

    val jsArguments: IrSimpleFunctionSymbol by CallableIds.jsArguments.functionSymbol()

    val jsEnsureNonNull: IrSimpleFunctionSymbol by CallableIds.ensureNotNull.functionSymbol()

    // Arrays:
    val jsArrayLength: IrSimpleFunctionSymbol by CallableIds.jsArrayLength.functionSymbol()
    val jsArrayGet: IrSimpleFunctionSymbol by CallableIds.jsArrayGet.functionSymbol()
    val jsArraySet: IrSimpleFunctionSymbol by CallableIds.jsArraySet.functionSymbol()

    val jsArrayIteratorFunction: IrSimpleFunctionSymbol by CallableIds.arrayIterator.functionSymbol()

    val jsPrimitiveArrayIteratorFunctions: Map<PrimitiveType, IrSimpleFunctionSymbol> by run {
        val lazyValues = PrimitiveType.entries.map { "${it.typeName.asString().toLowerCaseAsciiOnly()}ArrayIterator".jsCallableId.functionSymbol() }
        lazy { PrimitiveType.entries.zip(lazyValues) { type, lazy -> type to lazy.value }.toMap() }
    }

    val jsClass: IrSimpleFunctionSymbol by CallableIds.jsClassIntrinsic.functionSymbol()
    val arrayLiteral: IrSimpleFunctionSymbol by CallableIds.arrayLiteral.functionSymbol()

    // The following 3 functions are all lowered into [].slice.call(...), they only differ
    // in the number of arguments.
    // See https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Array/slice
    val jsArrayLike2Array: IrSimpleFunctionSymbol by CallableIds.jsArrayLike2Array.functionSymbol()
    val jsSliceArrayLikeFromIndex: IrSimpleFunctionSymbol by CallableIds.jsSliceArrayLikeFromIndex.functionSymbol()
    val jsSliceArrayLikeFromIndexToIndex: IrSimpleFunctionSymbol by CallableIds.jsSliceArrayLikeFromIndexToIndex.functionSymbol()

    internal inner class JsReflectionSymbols : ReflectionSymbols {
        override val createKType: IrSimpleFunctionSymbol by CallableIds.createKType.functionSymbol()
        override val createDynamicKType: IrSimpleFunctionSymbol by CallableIds.createDynamicKType.functionSymbol()
        override val createKTypeParameter: IrSimpleFunctionSymbol by CallableIds.createKTypeParameter.functionSymbol()
        override val getStarKTypeProjection: IrSimpleFunctionSymbol by CallableIds.getStarKTypeProjection.functionSymbol()
        override val createCovariantKTypeProjection: IrSimpleFunctionSymbol by CallableIds.createCovariantKTypeProjection.functionSymbol()
        override val createInvariantKTypeProjection: IrSimpleFunctionSymbol by CallableIds.createInvariantKTypeProjection.functionSymbol()
        override val createContravariantKTypeProjection: IrSimpleFunctionSymbol by CallableIds.createContravariantKTypeProjection.functionSymbol()
        override val getKClass: IrSimpleFunctionSymbol by CallableIds.getKClass.functionSymbol()
        override val getKClassFromExpression: IrSimpleFunctionSymbol by CallableIds.getKClassFromExpression.functionSymbol()
        override val kTypeClass: IrClassSymbol = StandardClassIds.KType.classSymbol()

        val kFunctionImpl: IrClassSymbol = ClassIds.KFunctionImpl.classSymbol()
    }

    val primitiveClassesObject: IrClassSymbol = ClassIds.PrimitiveClasses.classSymbol()

    internal val reflectionSymbols: JsReflectionSymbols = JsReflectionSymbols()

    val primitiveToTypedArrayMap = EnumMap(
        buildMap<PrimitiveType, String> {
            set(PrimitiveType.BYTE, "Int8")
            set(PrimitiveType.SHORT, "Int16")
            set(PrimitiveType.INT, "Int32")
            set(PrimitiveType.FLOAT, "Float32")
            set(PrimitiveType.DOUBLE, "Float64")
            if (compileLongAsBigint) {
                set(PrimitiveType.LONG, "BigInt64")
            }
        }
    )

    val primitiveToSizeConstructor: Map<PrimitiveType, IrSimpleFunctionSymbol> by run {
        val lazyValues = PrimitiveType.entries.map { type ->
            (primitiveToTypedArrayMap[type]?.let { "${it.toLowerCaseAsciiOnly()}Array".jsCallableId.functionSymbol() }
                ?: "${type.typeName.asString().toLowerCaseAsciiOnly()}Array".jsCallableId.functionSymbol())
        }
        lazy { PrimitiveType.entries.zip(lazyValues) { type, lazy -> type to lazy.value }.toMap() }
    }

    val primitiveToLiteralConstructor: Map<PrimitiveType, IrSimpleFunctionSymbol> by run {
        val lazyValues = PrimitiveType.entries.map { type ->
            (primitiveToTypedArrayMap[type]?.let { "${it.toLowerCaseAsciiOnly()}ArrayOf".jsCallableId.functionSymbol() }
                ?: "${type.typeName.asString().toLowerCaseAsciiOnly()}ArrayOf".jsCallableId.functionSymbol())
        }
        lazy { PrimitiveType.entries.zip(lazyValues) { type, lazy -> type to lazy.value }.toMap() }
    }

    val arrayConcat: IrSimpleFunctionSymbol by CallableIds.arrayConcat.functionSymbol()
    val primitiveArrayConcat: IrSimpleFunctionSymbol by CallableIds.primitiveArrayConcat.functionSymbol()
    val taggedArrayCopy: IrSimpleFunctionSymbol by CallableIds.taggedArrayCopy.functionSymbol()

    val jsArraySlice: IrSimpleFunctionSymbol by CallableIds.slice.functionSymbol()

    val jsCall: IrSimpleFunctionSymbol by CallableIds.jsCall.functionSymbol()
    val jsBind: IrSimpleFunctionSymbol by CallableIds.jsBind.functionSymbol()

    val jsNameAnnotationSymbol: IrClassSymbol = JsStandardClassIds.Annotations.JsName.classSymbol()
    val jsStaticAnnotationSymbol: IrClassSymbol = JsStandardClassIds.Annotations.JsStatic.classSymbol()
    val jsExportAnnotationSymbol: IrClassSymbol = JsStandardClassIds.Annotations.JsExport.classSymbol()

    val jsExportIgnoreAnnotationSymbol: IrClassSymbol = JsStandardClassIds.Annotations.JsExportIgnore.classSymbol()

    val jsImplicitExportAnnotationSymbol: IrClassSymbol = JsStandardClassIds.Annotations.JsImplicitExport.classSymbol()

    val charSequenceLengthPropertyGetterSymbol: IrSimpleFunctionSymbol by CallableIds.charSequenceClassLength.getterSymbol()
    val charSequenceGetFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.charSequenceClassGet.functionSymbol()
    val charSequenceSubSequenceFunctionSymbol: IrSimpleFunctionSymbol by CallableIds.charSequenceClassSubSequence.functionSymbol()

    val jsCharSequenceGet: IrSimpleFunctionSymbol by CallableIds.charSequenceGet.functionSymbol()
    val jsCharCodeAt: IrSimpleFunctionSymbol by CallableIds.charCodeAt.functionSymbol()
    val jsCharSequenceLength: IrSimpleFunctionSymbol by CallableIds.charSequenceLength.functionSymbol()
    val jsCharSequenceSubSequence: IrSimpleFunctionSymbol by CallableIds.charSequenceSubSequence.functionSymbol()

    val jsContexfulRef: IrSimpleFunctionSymbol by CallableIds.jsContextfulRef.functionSymbol()
    val jsBoxIntrinsic: IrSimpleFunctionSymbol by CallableIds.boxIntrinsic.functionSymbol()
    val jsUnboxIntrinsic: IrSimpleFunctionSymbol by CallableIds.unboxIntrinsic.functionSymbol()

    val captureStack: IrSimpleFunctionSymbol by CallableIds.captureStack.functionSymbol()

    val linkageErrorSymbol: IrSimpleFunctionSymbol by CallableIds.throwIrLinkageError.functionSymbol()

    val jsPrototypeOfSymbol: IrSimpleFunctionSymbol by CallableIds.protoOf.functionSymbol()
    val jsDefinePropertySymbol: IrSimpleFunctionSymbol by CallableIds.defineProp.functionSymbol()
    val jsObjectCreateSymbol: IrSimpleFunctionSymbol by CallableIds.objectCreate.functionSymbol()
    val jsCreateThisSymbol: IrSimpleFunctionSymbol by CallableIds.createThis.functionSymbol()
    val jsBoxApplySymbol: IrSimpleFunctionSymbol by CallableIds.boxApply.functionSymbol()
    val jsCreateExternalThisSymbol: IrSimpleFunctionSymbol by CallableIds.createExternalThis.functionSymbol()

    val throwableClass: IrClassSymbol = StandardClassIds.Throwable.classSymbol()
    val primitiveCompanionObjects: Map<org.jetbrains.kotlin.name.Name, IrClassSymbol> = primitivesWithImplicitCompanionObject().associateWith {
        ClassId(JsStandardClassIds.BASE_JS_INTERNAL_PACKAGE, Name.identifier("${it.identifier}CompanionObject")).classSymbol()
    }

    private fun primitivesWithImplicitCompanionObject(): List<Name> {
        val numbers = PrimitiveType.NUMBER_TYPES
            .filter { it.name != "LONG" && it.name != "CHAR" } // skip due to they have own explicit companions
            .map { it.typeName }

        return numbers + listOf(Name.identifier("String"), Name.identifier("Boolean"))
    }

    val newThrowableSymbol: IrSimpleFunctionSymbol by CallableIds.newThrowable.functionSymbol()
    val extendThrowableSymbol: IrSimpleFunctionSymbol by CallableIds.extendThrowable.functionSymbol()
    val setupCauseParameterSymbol: IrSimpleFunctionSymbol by CallableIds.setupCauseParameter.functionSymbol()
    val setPropertiesToThrowableInstanceSymbol: IrSimpleFunctionSymbol by CallableIds.setPropertiesToThrowableInstance.functionSymbol()

    val kpropertyBuilder: IrSimpleFunctionSymbol by CallableIds.getPropertyCallableRef.functionSymbol()
    val klocalDelegateBuilder: IrSimpleFunctionSymbol by CallableIds.getLocalDelegateReference.functionSymbol()

    val eagerInitialization: IrClassSymbol = ClassIds.EagerInitialization.classSymbol()

    val signatureIdSymbol: IrSimpleFunctionSymbol by CallableIds.signatureIdIntrinsic.functionSymbol()

    val constructCallableReferenceSymbol: IrSimpleFunctionSymbol by CallableIds.constructCallableReference.functionSymbol()

    val staticInitializationFailureWithClassName: IrSimpleFunctionSymbol by CallableIds.staticInitializationFailureWithClassName.functionSymbol()
}

private object ClassIds {
    private val String.jsClassId get() = ClassId(JsStandardClassIds.BASE_JS_PACKAGE, Name.identifier(this))
    val FunctionAdapter = "FunctionAdapter".jsClassId
    val DefaultConstructorMarker = "DefaultConstructorMarker".jsClassId
    val EagerInitialization = "EagerInitialization".jsClassId

    // Coroutines classes
    private val String.coroutinesClassId get() = ClassId(StandardNames.COROUTINES_PACKAGE_FQ_NAME, Name.identifier(this))
    val coroutineImpl = "CoroutineImpl".coroutinesClassId
    val continuation = "Continuation".coroutinesClassId

    // Reflection
    val KFunctionImpl = ClassId(JsStandardClassIds.BASE_REFLECT_JS_INTERNAL_PACKAGE, Name.identifier("KFunctionImpl"))

    // Other
    val PrimitiveClasses = ClassId(JsStandardClassIds.BASE_REFLECT_JS_INTERNAL_PACKAGE, Name.identifier("PrimitiveClasses"))
    val EnumEntries = ClassId(StandardClassIds.BASE_ENUMS_PACKAGE, Name.identifier("EnumEntries"))
    val StringBuilder = ClassId(StandardClassIds.BASE_TEXT_PACKAGE, Name.identifier("StringBuilder"))
}

private val String.jsCallableId get() = CallableId(JsStandardClassIds.BASE_JS_PACKAGE, Name.identifier(this))

private object CallableIds {
    // Kotlin functions
    private val String.kotlinCallableId get() = CallableId(kotlinPackageFqn, Name.identifier(this))
    val throwNpe = "THROW_NPE".kotlinCallableId
    val noWhenBranchMatchedException = "noWhenBranchMatchedException".kotlinCallableId
    val throwCce = "THROW_CCE".kotlinCallableId
    val throwKotlinNothingValueException = "throwKotlinNothingValueException".kotlinCallableId
    val throwIse = "THROW_ISE".kotlinCallableId
    val throwIae = "THROW_IAE".kotlinCallableId
    val ensureNotNull = "ensureNotNull".kotlinCallableId

    // Enum functions
    private val String.enumCallableId get() = CallableId(StandardClassIds.BASE_ENUMS_PACKAGE, Name.identifier(this))
    val enumEntriesIntrinsic = "enumEntriesIntrinsic".enumCallableId

    // JS functions
    val getContinuation = "getContinuation".jsCallableId
    val returnIfSuspended = "returnIfSuspended".jsCallableId

    val jsIsEs6 = "jsIsEs6".jsCallableId
    val VOID = "VOID".jsCallableId
    val globalThis = "globalThis".jsCallableId
    val jsEqeq = "jsEqeq".jsCallableId
    val jsNotEq = "jsNotEq".jsCallableId
    val jsEqeqeq = "jsEqeqeq".jsCallableId
    val jsNotEqeq = "jsNotEqeq".jsCallableId
    val jsGt = "jsGt".jsCallableId
    val jsGtEq = "jsGtEq".jsCallableId
    val jsLt = "jsLt".jsCallableId
    val jsLtEq = "jsLtEq".jsCallableId
    val jsNot = "jsNot".jsCallableId
    val jsUnaryPlus = "jsUnaryPlus".jsCallableId
    val jsUnaryMinus = "jsUnaryMinus".jsCallableId
    val jsPrefixInc = "jsPrefixInc".jsCallableId
    val jsPostfixInc = "jsPostfixInc".jsCallableId
    val jsPrefixDec = "jsPrefixDec".jsCallableId
    val jsPostfixDec = "jsPostfixDec".jsCallableId
    val jsDelete = "jsDelete".jsCallableId
    val jsPlus = "jsPlus".jsCallableId
    val jsMinus = "jsMinus".jsCallableId
    val jsMult = "jsMult".jsCallableId
    val jsDiv = "jsDiv".jsCallableId
    val jsMod = "jsMod".jsCallableId
    val idiv = "idiv".jsCallableId
    val irem = "irem".jsCallableId
    val jsPlusAssign = "jsPlusAssign".jsCallableId
    val jsMinusAssign = "jsMinusAssign".jsCallableId
    val jsMultAssign = "jsMultAssign".jsCallableId
    val jsDivAssign = "jsDivAssign".jsCallableId
    val jsModAssign = "jsModAssign".jsCallableId
    val jsAnd = "jsAnd".jsCallableId
    val jsOr = "jsOr".jsCallableId
    val jsIn = "jsInIntrinsic".jsCallableId
    val jsBitAnd = "jsBitAnd".jsCallableId
    val jsBitOr = "jsBitOr".jsCallableId
    val jsBitXor = "jsBitXor".jsCallableId
    val jsBitNot = "jsBitNot".jsCallableId
    val jsBitShiftR = "jsBitShiftR".jsCallableId
    val jsBitShiftRU = "jsBitShiftRU".jsCallableId
    val jsBitShiftL = "jsBitShiftL".jsCallableId
    val jsInstanceOfIntrinsic = "jsInstanceOfIntrinsic".jsCallableId
    val jsTypeOf = "jsTypeOf".jsCallableId
    val jsMethodReference = "jsMethodReference".jsCallableId
    val jsIsFunction = "jsIsFunction".jsCallableId
    val isExternalObject = "isExternalObject".jsCallableId
    val numberToByte = "numberToByte".jsCallableId
    val numberToDouble = "numberToDouble".jsCallableId
    val numberToInt = "numberToInt".jsCallableId
    val numberToShort = "numberToShort".jsCallableId
    val numberToChar = "numberToChar".jsCallableId
    val toByte = "toByte".jsCallableId
    val toShort = "toShort".jsCallableId
    val nextAssociatedObjectId = "nextAssociatedObjectId".jsCallableId
    val isInterface = "isInterface".jsCallableId
    val isArray = "isArray".jsCallableId
    //    val isChar = "isChar".jsCallableId
    val isSuspendFunction = "isSuspendFunction".jsCallableId
    val isNumber = "isNumber".jsCallableId
    val isComparable = "isComparable".jsCallableId
    val isCharSequence = "isCharSequence".jsCallableId
    val longCopyOfRange = "longCopyOfRange".jsCallableId
    val isLongCompiledToBigInt = "isLongCompiledToBigInt".jsCallableId
    val isBooleanArray = "isBooleanArray".jsCallableId
    val isByteArray = "isByteArray".jsCallableId
    val isShortArray = "isShortArray".jsCallableId
    val isCharArray = "isCharArray".jsCallableId
    val isIntArray = "isIntArray".jsCallableId
    val isFloatArray = "isFloatArray".jsCallableId
    val isDoubleArray = "isDoubleArray".jsCallableId
    val enumValueOfIntrinsic = "enumValueOfIntrinsic".jsCallableId
    val enumValuesIntrinsic = "enumValuesIntrinsic".jsCallableId
    val js = "js".jsCallableId
    val hashCode = "hashCode".jsCallableId
    val getBooleanHashCode = "getBooleanHashCode".jsCallableId
    val getNumberHashCode = "getNumberHashCode".jsCallableId
    val getObjectHashCode = "getObjectHashCode".jsCallableId
    val getStringHashCode = "getStringHashCode".jsCallableId
    val bigIntHashCode = "getBigIntHashCode".jsCallableId
    val toString = "toString".jsCallableId
    val anyToString = "anyToString".jsCallableId
    val compareTo = "compareTo".jsCallableId
    val equals = "equals".jsCallableId
    val jsNewTarget = "jsNewTarget".jsCallableId
    val emptyObject = "emptyObject".jsCallableId
    val openInitializerBox = "openInitializerBox".jsCallableId
    val imul = "imul".jsCallableId
    val unreachableDeclarationLog = "unreachableDeclarationLog".jsCallableId
    val unreachableDeclarationException = "unreachableDeclarationException".jsCallableId
    val nativeBoolean = "nativeBoolean".jsCallableId
    val booleanInExternalLog = "booleanInExternalLog".jsCallableId
    val booleanInExternalException = "booleanInExternalException".jsCallableId
    val jsNewAnonymousClass = "jsNewAnonymousClass".jsCallableId
    val jsYield = "jsYield".jsCallableId
    val jsYieldStar = "jsYieldStar".jsCallableId
    val generateInterfaceSymbolById = "generateInterfaceSymbolById".jsCallableId
    val jsGenerateInterfaceSymbol = "jsGenerateInterfaceSymbol".jsCallableId
    val numberRangeToNumber = "numberRangeToNumber".jsCallableId
    val numberRangeToLong = "numberRangeToLong".jsCallableId
    val longRangeToNumber = "longRangeToNumber".jsCallableId
    val longRangeToLong = "longRangeToLong".jsCallableId
    val jsLongToString = "jsLongToString".jsCallableId
    val unreachable = "unreachable".jsCallableId
    val jsArguments = "jsArguments".jsCallableId
    val jsArrayLength = "jsArrayLength".jsCallableId
    val jsArrayGet = "jsArrayGet".jsCallableId
    val jsArraySet = "jsArraySet".jsCallableId
    val arrayIterator = "arrayIterator".jsCallableId
    val jsClassIntrinsic = "jsClassIntrinsic".jsCallableId
    val arrayLiteral = "arrayLiteral".jsCallableId
    val jsArrayLike2Array = "jsArrayLike2Array".jsCallableId
    val jsSliceArrayLikeFromIndex = "jsSliceArrayLikeFromIndex".jsCallableId
    val jsSliceArrayLikeFromIndexToIndex = "jsSliceArrayLikeFromIndexToIndex".jsCallableId
    val slice = "slice".jsCallableId
    val jsCall = "jsCall".jsCallableId
    val jsBind = "jsBind".jsCallableId
    val charSequenceGet = "charSequenceGet".jsCallableId
    val charCodeAt = "charCodeAt".jsCallableId
    val charSequenceLength = "charSequenceLength".jsCallableId
    val charSequenceSubSequence = "charSequenceSubSequence".jsCallableId
    val jsContextfulRef = "jsContextfulRef".jsCallableId
    val boxIntrinsic = "boxIntrinsic".jsCallableId
    val unboxIntrinsic = "unboxIntrinsic".jsCallableId
    val captureStack = "captureStack".jsCallableId
    val protoOf = "protoOf".jsCallableId
    val defineProp = "defineProp".jsCallableId
    val objectCreate = "objectCreate".jsCallableId
    val createThis = "createThis".jsCallableId
    val boxApply = "boxApply".jsCallableId
    val createExternalThis = "createExternalThis".jsCallableId
    val newThrowable = "newThrowable".jsCallableId
    val extendThrowable = "extendThrowable".jsCallableId
    val setupCauseParameter = "setupCauseParameter".jsCallableId
    val setPropertiesToThrowableInstance = "setPropertiesToThrowableInstance".jsCallableId
    val getPropertyCallableRef = "getPropertyCallableRef".jsCallableId
    val getLocalDelegateReference = "getLocalDelegateReference".jsCallableId
    val signatureIdIntrinsic = "signatureId".jsCallableId
    val constructCallableReference = "constructCallableReference".jsCallableId

    // JS Long functions
    private val String.jsBoxedLongId get() = CallableId(JsStandardClassIds.BOXED_LONG_PACKAGE, Name.identifier(this))
    private val String.jsLongAsBigIntId get() = CallableId(JsStandardClassIds.LONG_AS_BIGINT_PACKAGE, Name.identifier(this))
    private fun String.jsLongId(compileLongAsBigint: Boolean) = if (compileLongAsBigint) this.jsLongAsBigIntId else this.jsBoxedLongId

    val longBoxedOne = "ONE".jsBoxedLongId

    val ulongDivide = "ulongDivide".kotlinCallableId
    val ulongRemainder = "ulongRemainder".kotlinCallableId
    val ulongToString = "ulongToString".kotlinCallableId
    val ulongToDouble = "ulongToDouble".kotlinCallableId
    val ulongFromUnsignedSafeDouble = "ulongFromUnsignedSafeDouble".kotlinCallableId

    fun negate(compileLongAsBigint: Boolean) = "negate".jsLongId(compileLongAsBigint)
    fun add(compileLongAsBigint: Boolean) = "add".jsLongId(compileLongAsBigint)
    fun subtract(compileLongAsBigint: Boolean) = "subtract".jsLongId(compileLongAsBigint)
    fun multiply(compileLongAsBigint: Boolean) = "multiply".jsLongId(compileLongAsBigint)
    fun divide(compileLongAsBigint: Boolean) = "divide".jsLongId(compileLongAsBigint)
    fun modulo(compileLongAsBigint: Boolean) = "modulo".jsLongId(compileLongAsBigint)
    fun bitwiseAnd(compileLongAsBigint: Boolean) = "bitwiseAnd".jsLongId(compileLongAsBigint)
    fun bitwiseOr(compileLongAsBigint: Boolean) = "bitwiseOr".jsLongId(compileLongAsBigint)
    fun bitwiseXor(compileLongAsBigint: Boolean) = "bitwiseXor".jsLongId(compileLongAsBigint)
    fun invert(compileLongAsBigint: Boolean) = "invert".jsLongId(compileLongAsBigint)
    fun shiftLeft(compileLongAsBigint: Boolean) = "shiftLeft".jsLongId(compileLongAsBigint)
    fun shiftRight(compileLongAsBigint: Boolean) = "shiftRight".jsLongId(compileLongAsBigint)
    fun shiftRightUnsigned(compileLongAsBigint: Boolean) = "shiftRightUnsigned".jsLongId(compileLongAsBigint)
    fun numberToLong(compileLongAsBigint: Boolean) = "numberToLong".jsLongId(compileLongAsBigint)
    fun fromInt(compileLongAsBigint: Boolean) = "fromInt".jsLongId(compileLongAsBigint)
    fun convertToByte(compileLongAsBigint: Boolean) = "convertToByte".jsLongId(compileLongAsBigint)
    fun toNumber(compileLongAsBigint: Boolean) = "toNumber".jsLongId(compileLongAsBigint)
    fun convertToShort(compileLongAsBigint: Boolean) = "convertToShort".jsLongId(compileLongAsBigint)
    fun convertToInt(compileLongAsBigint: Boolean) = "convertToInt".jsLongId(compileLongAsBigint)
    fun convertToChar(compileLongAsBigint: Boolean) = "convertToChar".jsLongId(compileLongAsBigint)
    fun longFromTwoInts(compileLongAsBigint: Boolean) = "longFromTwoInts".jsLongId(compileLongAsBigint)
    fun lowBits(compileLongAsBigint: Boolean) = "lowBits".jsLongId(compileLongAsBigint)
    fun highBits(compileLongAsBigint: Boolean) = "highBits".jsLongId(compileLongAsBigint)
    fun longCopyOfRange(compileLongAsBigint: Boolean) = "longCopyOfRange".jsLongId(compileLongAsBigint)
    fun isLongArray(compileLongAsBigint: Boolean) = "isLongArray".jsLongId(compileLongAsBigint)
    fun equalsLong(compileLongAsBigint: Boolean) = "equalsLong".jsLongId(compileLongAsBigint)
    fun compare(compileLongAsBigint: Boolean) = "compare".jsLongId(compileLongAsBigint)
    fun toStringImpl(compileLongAsBigint: Boolean) = "toStringImpl".jsLongId(compileLongAsBigint)
    fun ulongDivide(compileLongAsBigint: Boolean) = "ulongDivide".jsLongId(compileLongAsBigint)
    fun ulongRemainder(compileLongAsBigint: Boolean) = "ulongRemainder".jsLongId(compileLongAsBigint)
    fun ulongToStringWithBase(compileLongAsBigint: Boolean) = "ulongToString".jsLongId(compileLongAsBigint)
    fun ulongToDouble(compileLongAsBigint: Boolean) = "ulongToDouble".jsLongId(compileLongAsBigint)
    fun ulongFromUnsignedSafeDouble(compileLongAsBigint: Boolean) = "ulongFromUnsignedSafeDouble".jsLongId(compileLongAsBigint)

    // Root functions
    private val String.rootId get() = CallableId(FqName.ROOT, Name.identifier(this))
    val makeAssociatedObjectMapES5 = "makeAssociatedObjectMapES5".rootId
    val getAssociatedObjectId = "getAssociatedObjectId".rootId
    val arrayConcat = "arrayConcat".rootId
    val primitiveArrayConcat = "primitiveArrayConcat".rootId
    val taggedArrayCopy = "taggedArrayCopy".rootId

    // JS reflection functions
    private val String.reflectionCallableId get() = CallableId(JsStandardClassIds.BASE_REFLECT_JS_INTERNAL_PACKAGE, Name.identifier(this))
    val createKType = "createKType".reflectionCallableId
    val createDynamicKType = "createDynamicKType".reflectionCallableId
    val createKTypeParameter = "createKTypeParameter".reflectionCallableId
    val getStarKTypeProjection = "getStarKTypeProjection".reflectionCallableId
    val createCovariantKTypeProjection = "createCovariantKTypeProjection".reflectionCallableId
    val createInvariantKTypeProjection = "createInvariantKTypeProjection".reflectionCallableId
    val createContravariantKTypeProjection = "createContravariantKTypeProjection".reflectionCallableId
    val getKClass = "getKClass".reflectionCallableId
    val getKClassFromExpression = "getKClassFromExpression".reflectionCallableId

    // Coroutines functions
    private val String.coroutinesCallableId get() = CallableId(StandardClassIds.BASE_COROUTINES_INTRINSICS_PACKAGE, Name.identifier(this))
    val invokeSuspendSuperType = "invokeSuspendSuperType".coroutinesCallableId
    val invokeSuspendSuperTypeWithReceiver = "invokeSuspendSuperTypeWithReceiver".coroutinesCallableId
    val invokeSuspendSuperTypeWithReceiverAndParam = "invokeSuspendSuperTypeWithReceiverAndParam".coroutinesCallableId
    val createCoroutineUnintercepted = "createCoroutineUnintercepted".coroutinesCallableId
    val startCoroutineUninterceptedOrReturnNonGeneratorVersion = "startCoroutineUninterceptedOrReturnNonGeneratorVersion".coroutinesCallableId
    val createCoroutineUninterceptedGeneratorVersion = "createCoroutineUninterceptedGeneratorVersion".coroutinesCallableId
    val startCoroutineUninterceptedOrReturnGeneratorVersion = "startCoroutineUninterceptedOrReturnGeneratorVersion".coroutinesCallableId
    val await = "await".coroutinesCallableId
    val promisify = "promisify".coroutinesCallableId
    val suspendOrReturn = "suspendOrReturn".coroutinesCallableId
    val orPromise = "orPromise".coroutinesCallableId
    val suspendLambdaRun = "suspendLambdaRun".coroutinesCallableId

    // Custom properties
    val coroutineState = CallableId(Name.identifier("state")).withClassId(ClassIds.coroutineImpl)
    val coroutineResult = CallableId(Name.identifier("result")).withClassId(ClassIds.coroutineImpl)
    val coroutineException = CallableId(Name.identifier("exception")).withClassId(ClassIds.coroutineImpl)
    val coroutineExceptionState = CallableId(Name.identifier("exceptionState")).withClassId(ClassIds.coroutineImpl)
    val charSequenceClassLength = CallableId(Name.identifier("length")).withClassId(StandardClassIds.CharSequence)
    val charSequenceClassGet = CallableId(Name.identifier("get")).withClassId(StandardClassIds.CharSequence)
    val charSequenceClassSubSequence = CallableId(Name.identifier("subSequence")).withClassId(StandardClassIds.CharSequence)

    // Others
    val coroutineSuspended = CallableId(StandardNames.COROUTINES_INTRINSICS_PACKAGE_FQ_NAME, StandardNames.COROUTINE_SUSPENDED_NAME)
    val subString = CallableId(StandardNames.TEXT_PACKAGE_FQ_NAME, Name.identifier("substring"))
    val until = CallableId(StandardNames.RANGES_PACKAGE_FQ_NAME, Name.identifier("until"))
    val throwIrLinkageError = CallableId(StandardClassIds.BASE_INTERNAL_PACKAGE, Name.identifier("throwIrLinkageError"))
    val enumEntries = CallableId(StandardClassIds.BASE_ENUMS_PACKAGE, Name.identifier("enumEntries"))
    val test = CallableId(StandardClassIds.BASE_TEST_PACKAGE, Name.identifier("test"))
    val suite = CallableId(StandardClassIds.BASE_TEST_PACKAGE, Name.identifier("suite"))
    val EmptyContinuation = CallableId(FqName.fromSegments(listOf("kotlin", "coroutines", "js", "internal")), Name.identifier("EmptyContinuation"))
    val staticInitializationFailureWithClassName = "staticInitializationFailureWithClassName".jsCallableId
}
