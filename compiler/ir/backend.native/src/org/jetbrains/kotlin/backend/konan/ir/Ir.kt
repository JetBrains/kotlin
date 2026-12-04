/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.ir

import org.jetbrains.kotlin.backend.common.ErrorReportingContext
import org.jetbrains.kotlin.backend.common.ir.BackendKlibSymbols
import org.jetbrains.kotlin.backend.common.ir.PreSerializationNativeSymbols
import org.jetbrains.kotlin.backend.konan.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.*
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.konan.config.generateTestRunner
import org.jetbrains.kotlin.konan.config.konanEntryPoint
import org.jetbrains.kotlin.konan.config.konanProducedArtifactKind
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.util.OperatorNameConventions

object KonanNameConventions {
    val setWithoutBoundCheck: org.jetbrains.kotlin.name.Name = Name.special("<setWithoutBoundCheck>")
    val getWithoutBoundCheck: org.jetbrains.kotlin.name.Name = Name.special("<getWithoutBoundCheck>")
}

// TODO: KT-77494 - move this class ids into more appropriate places.
private object ClassIds {
    // Native classes
    private val String.nativeClassId get() = ClassId(KonanFqNames.packageName, Name.identifier(this))
    val immutableBlob = "ImmutableBlob".nativeClassId

    // Annotations
    val threadLocal = ClassId.topLevel(KonanFqNames.threadLocal)
    val eagerInitialization = ClassId.topLevel(KonanFqNames.eagerInitialization)
    val noInline = ClassId.topLevel(KonanFqNames.noInline)
    val symbolName = ClassId.topLevel(RuntimeNames.symbolNameAnnotation)
    val filterExceptions = ClassId.topLevel(RuntimeNames.filterExceptions)
    val exportForCppRuntime = ClassId.topLevel(RuntimeNames.exportForCppRuntime)
    val typedIntrinsic = ClassId.topLevel(RuntimeNames.typedIntrinsicAnnotation)
    val transparentForDebugger = ClassId.topLevel(KonanFqNames.transparentForDebugger)

    // Internal classes
    private val String.internalClassId get() = ClassId(RuntimeNames.kotlinNativeInternalPackageName, Name.identifier(this))
    val kFunctionImpl = "KFunctionImpl".internalClassId
    val kFunctionDescription = "KFunctionDescription".internalClassId
    val kFunctionDescriptionCorrect = kFunctionDescription.createNestedClassId(Name.identifier("Correct"))
    val kFunctionDescriptionLinkageError = kFunctionDescription.createNestedClassId(Name.identifier("LinkageError"))
    val kSuspendFunctionImpl = "KSuspendFunctionImpl".internalClassId
    val kProperty0Impl = "KProperty0Impl".internalClassId
    val kProperty1Impl = "KProperty1Impl".internalClassId
    val kProperty2Impl = "KProperty2Impl".internalClassId
    val kMutableProperty0Impl = "KMutableProperty0Impl".internalClassId
    val kMutableProperty1Impl = "KMutableProperty1Impl".internalClassId
    val kMutableProperty2Impl = "KMutableProperty2Impl".internalClassId
    val kLocalDelegatedPropertyImpl = "KLocalDelegatedPropertyImpl".internalClassId
    val kLocalDelegatedMutablePropertyImpl = "KLocalDelegatedMutablePropertyImpl".internalClassId
    val kClassImpl = "KClassImpl".internalClassId
    val kClassUnsupportedImpl = "KClassUnsupportedImpl".internalClassId
    val kTypeParameterImpl = "KTypeParameterImpl".internalClassId
    val kTypeImplForTypeParametersWithRecursiveBounds = "KTypeImplForTypeParametersWithRecursiveBounds".internalClassId
    val kTypeProjectionList = "KTypeProjectionList".internalClassId
    val nativePtr = "NativePtr".internalClassId
    val functionAdapter = "FunctionAdapter".internalClassId
    val defaultConstructorMarker = "DefaultConstructorMarker".internalClassId

    // Internal test classes
    private val String.internalTestClassId get() = ClassId(RuntimeNames.kotlinNativeInternalTestPackageName, Name.identifier(this))
    val testInitializer = "TestInitializer".internalTestClassId
    val testsProcessed = "TestsProcessed".internalTestClassId

    // Interop classes
    private val String.interopClassId get() = ClassId(InteropFqNames.packageName, Name.identifier(this))
    private val String.interopInternalClassId get() = ClassId(InteropFqNames.internalPackageName, Name.identifier(this))

    val cToKotlinBridge = InteropFqNames.cToKotlinBridgeName.interopInternalClassId
    val kotlinToCBridge = InteropFqNames.kotlinToCBridgeName.interopInternalClassId
    val nativePointed = InteropFqNames.nativePointedName.interopClassId
    val interopCPointer = InteropFqNames.cPointerName.interopClassId
    val interopMemScope = InteropFqNames.memScopeName.interopClassId
    val interopCOpaque = InteropFqNames.cOpaqueName.interopClassId
    val interopObjCObject = InteropFqNames.objCObjectName.interopClassId
    val interopObjCObjectBase = InteropFqNames.objCObjectBaseName.interopClassId
    val interopObjCObjectBaseMeta = InteropFqNames.objCObjectBaseMetaName.interopClassId
    val interopObjCClass = InteropFqNames.objCClassName.interopClassId
    val interopObjCClassOf = InteropFqNames.objCClassOfName.interopClassId
    val interopObjCProtocol = InteropFqNames.objCProtocolName.interopClassId
    val interopForeignObjCObject = InteropFqNames.foreignObjCObjectName.interopClassId
    val interopCEnumVar = InteropFqNames.cEnumVarName.interopClassId
    val interopCPrimitiveVar = InteropFqNames.cPrimitiveVarName.interopClassId
    val interopCPrimitiveVarType = interopCPrimitiveVar.createNestedClassId(Name.identifier(InteropFqNames.TypeName))
    val nativeMemUtils = InteropFqNames.nativeMemUtilsName.interopClassId
    val cStuctVar = InteropFqNames.cStructVarName.interopClassId
    val cStructVarType = cStuctVar.createNestedClassId(Name.identifier(InteropFqNames.TypeName))
    val objCMethodImp = InteropFqNames.objCMethodImpName.interopClassId

    // Internal interop classes
    private val String.internalInteropClassId get() = ClassId(RuntimeNames.kotlinxCInteropInternalPackageName, Name.identifier(this))
    val objectiveCKClassImpl = "ObjectiveCKClassImpl".internalInteropClassId

    // Reflection classes
    private val String.reflectionClassId get() = ClassId(StandardNames.KOTLIN_REFLECT_FQ_NAME, Name.identifier(this))
    val kType = "KType".reflectionClassId
    val kTypeImpl = "KTypeImpl".reflectionClassId

    // Special standard library classes
    val stringBuilder = ClassId(StandardNames.TEXT_PACKAGE_FQ_NAME, Name.identifier("StringBuilder"))
    val enumEntries = ClassId(FqName("kotlin.enums"), Name.identifier("EnumEntries"))
    val continuation = ClassId(StandardNames.COROUTINES_PACKAGE_FQ_NAME, Name.identifier("Continuation"))
    val cancellationException = ClassId.topLevel(KonanFqNames.cancellationException)
    val kotlinResult = ClassId(StandardNames.BUILT_INS_PACKAGE_FQ_NAME, Name.identifier("Result"))

    // Internal coroutines classes
    private val String.internalCoroutinesClassId
        get() = ClassId(RuntimeNames.kotlinNativeCoroutinesInternalPackageName, Name.identifier(this))
    val baseContinuationImpl = "BaseContinuationImpl".internalCoroutinesClassId
    val restrictedContinuationImpl = "RestrictedContinuationImpl".internalCoroutinesClassId
    val continuationImpl = "ContinuationImpl".internalCoroutinesClassId
}

// TODO: KT-77494 - move this callable ids into more appropriate places.
private object CallableIds {

    // Native functions
    private val String.nativeCallableId get() = CallableId(KonanFqNames.packageName, Name.identifier(this))
    val processUnhandledException = "processUnhandledException".nativeCallableId
    val terminateWithUnhandledException = "terminateWithUnhandledException".nativeCallableId

    // Internal functions
    private val String.internalCallableId get() = CallableId(RuntimeNames.kotlinNativeInternalPackageName, Name.identifier(this))
    val immutableBlobOfImpl = "immutableBlobOfImpl".internalCallableId
    val trapOnUndeclaredException = "trapOnUndeclaredException".internalCallableId
    val resumeContinuation = "resumeContinuation".internalCallableId
    val resumeContinuationWithException = "resumeContinuationWithException".internalCallableId
    val getCoroutineSuspended = "getCoroutineSuspended".internalCallableId
    val interceptedContinuation = "interceptedContinuation".internalCallableId
    val getNativeNullPtr = "getNativeNullPtr".internalCallableId
    val reinterpret = "reinterpret".internalCallableId
    val theUnitInstance = "theUnitInstance".internalCallableId
    val throwArithmeticException = "ThrowArithmeticException".internalCallableId
    val throwIndexOutOfBoundsException = "ThrowIndexOutOfBoundsException".internalCallableId
    val throwNullPointerException = "ThrowNullPointerException".internalCallableId
    val throwNoWhenBranchMatchedException = "ThrowNoWhenBranchMatchedException".internalCallableId
    val throwIrLinkageError = CallableId(StandardClassIds.BASE_INTERNAL_PACKAGE, Name.identifier("throwIrLinkageError"))
    val throwTypeCastException = "ThrowTypeCastException".internalCallableId
    val throwKotlinNothingValueException = "ThrowKotlinNothingValueException".internalCallableId
    val throwClassCastException = "ThrowClassCastException".internalCallableId
    val throwInvalidReceiverTypeException = "ThrowInvalidReceiverTypeException".internalCallableId
    val throwIllegalStateException = "ThrowIllegalStateException".internalCallableId
    val throwIllegalStateExceptionWithMessage = "ThrowIllegalStateExceptionWithMessage".internalCallableId
    val throwIllegalArgumentExceptionWithMessage = "ThrowIllegalArgumentExceptionWithMessage".internalCallableId
    val valuesForEnum = "valuesForEnum".internalCallableId
    val valueOfForEnum = "valueOfForEnum".internalCallableId
    val createUninitializedInstance = "createUninitializedInstance".internalCallableId
    val createUninitializedArray = "createUninitializedArray".internalCallableId
    val createEmptyString = "createEmptyString".internalCallableId
    val initInstance = "initInstance".internalCallableId
    val isSubtype = "isSubtype".internalCallableId
    val downcast = "downcast".internalCallableId
    val checkNotNull = "checkNotNull".internalCallableId
    val getContinuation = "getContinuation".internalCallableId
    val returnIfSuspended = "returnIfSuspended".internalCallableId
    val saveCoroutineState = "saveCoroutineState".internalCallableId
    val restoreCoroutineState = "restoreCoroutineState".internalCallableId
    val getObjectTypeInfo = "getObjectTypeInfo".internalCallableId
    val areEqualByValue = "areEqualByValue".internalCallableId
    val ieee754Equals = "ieee754Equals".internalCallableId
    fun inBoxCache(type: BoxCache) = "in${type.name.lowercase().replaceFirstChar(Char::uppercaseChar)}BoxCache".internalCallableId
    fun getCached(type: BoxCache) = "getCached${type.name.lowercase().replaceFirstChar(Char::uppercaseChar)}Box".internalCallableId

    // Interop functions
    private val String.interopCallableId get() = CallableId(InteropFqNames.packageName, Name.identifier(this))
    val nativePointedGetRawPointer = InteropFqNames.nativePointedGetRawPointerFunName.interopCallableId
    val cValueWrite = InteropFqNames.cValueWriteFunName.interopCallableId
    val cValueRead = InteropFqNames.cValueReadFunName.interopCallableId
    val allocType = InteropFqNames.allocTypeFunName.interopCallableId
    val typeOf = InteropFqNames.typeOfFunName.interopCallableId
    val cPointerGetRawValue = InteropFqNames.cPointerGetRawValueFunName.interopCallableId
    val allocObjCObject = InteropFqNames.allocObjCObjectFunName.interopCallableId
    val blockCopy = "Block_copy".interopCallableId
    val objcRelease = "objc_release".interopCallableId
    val objcRetain = "objc_retain".interopCallableId
    val objcRetainAutoreleaseReturnValue = "objc_retainAutoreleaseReturnValue".interopCallableId
    val createObjCObjectHolder = "createObjCObjectHolder".interopCallableId
    val createKotlinObjectHolder = "createKotlinObjectHolder".interopCallableId
    val unwrapKotlinObjectHolderImpl = "unwrapKotlinObjectHolderImpl".interopCallableId
    val createObjCSuperStruct = "createObjCSuperStruct".interopCallableId
    val getMessenger = "getMessenger".interopCallableId
    val getMessengerStret = "getMessengerStret".interopCallableId
    val getObjCClass = InteropFqNames.getObjCClassFunName.interopCallableId
    val objCObjectSuperInitCheck = InteropFqNames.objCObjectSuperInitCheckFunName.interopCallableId
    val objCObjectInitBy = InteropFqNames.objCObjectInitByFunName.interopCallableId
    val objCObjectRawPtr = InteropFqNames.objCObjectRawPtrFunName.interopCallableId
    val interpretObjCPointer = InteropFqNames.interpretObjCPointerFunName.interopCallableId
    val interpretObjCPointerOrNull = InteropFqNames.interpretObjCPointerOrNullFunName.interopCallableId
    val interpretNullablePointed = InteropFqNames.interpretNullablePointedFunName.interopCallableId
    val interpretCPointer = InteropFqNames.interpretCPointerFunName.interopCallableId
    val createForeignException = "CreateForeignException".interopCallableId
    val readBits = "readBits".interopCallableId
    val writeBits = "writeBits".interopCallableId

    val cstrProperty = InteropFqNames.cstrPropertyName.interopCallableId
    val wcstrProperty = InteropFqNames.wcstrPropertyName.interopCallableId
    val interopNativePointedRawPtrProperty = CallableId(ClassIds.nativePointed, Name.identifier(InteropFqNames.nativePointedRawPtrPropertyName))
    val cPointerRawValueProperty = CallableId(ClassIds.interopCPointer, Name.identifier(InteropFqNames.cPointerRawValuePropertyName))

    // Reflection functions
    private val String.reflectionCallableId get() = CallableId(StandardNames.KOTLIN_REFLECT_FQ_NAME, Name.identifier(this))
    val typeOfReflection = "typeOf".reflectionCallableId

    // Built-ins functions
    private val String.builtInsCallableId get() = CallableId(StandardNames.BUILT_INS_PACKAGE_FQ_NAME, Name.identifier(this))
    val isAssertionThrowingErrorEnabled = "isAssertionThrowingErrorEnabled".builtInsCallableId
    val getOrThrow = "getOrThrow".builtInsCallableId

    // Special stdlib public functions
    val enumEntries = CallableId(FqName("kotlin.enums"), Name.identifier("enumEntries"))
    val println = CallableId(FqName("kotlin.io"), Name.identifier("println"))
    val executeImpl = CallableId(KonanFqNames.packageName.child(Name.identifier("concurrent")), Name.identifier("executeImpl"))
    val coroutineSuspended = CallableId(StandardNames.COROUTINES_INTRINSICS_PACKAGE_FQ_NAME, StandardNames.COROUTINE_SUSPENDED_NAME)
    val invokeSuspend = CallableId(ClassIds.baseContinuationImpl, Name.identifier("invokeSuspend"))
    val anyEquals = CallableId(StandardClassIds.Any, StandardNames.EQUALS_NAME)

    // collections functions
    private val String.collectionsId get() = CallableId(StandardNames.COLLECTIONS_PACKAGE_FQ_NAME, Name.identifier(this))
    val contentToString = "contentToString".collectionsId
    val contentHashCode = "contentHashCode".collectionsId
    val copyInto = "copyInto".collectionsId
    val copyOf = "copyOf".collectionsId

    // Internal interop functions
    private val String.internalInteropCallableId get() = CallableId(RuntimeNames.kotlinxCInteropInternalPackageName, Name.identifier(this))
    val interopCallMarker = "interopCallMarker".internalInteropCallableId
}

private fun CompilerConfiguration.getMainCallableId(): CallableId? {
    if (konanProducedArtifactKind != CompilerOutputKind.PROGRAM) return null
    konanEntryPoint?.let {
        val entryPointFqName = FqName(it)
        return CallableId(entryPointFqName.parent(), entryPointFqName.shortName())
    }
    return when (generateTestRunner) {
        TestRunnerKind.MAIN_THREAD -> CallableId(RuntimeNames.kotlinNativeInternalTestPackageName, StandardNames.MAIN)
        TestRunnerKind.WORKER -> CallableId(RuntimeNames.kotlinNativeInternalTestPackageName, Name.identifier("worker"))
        TestRunnerKind.MAIN_THREAD_NO_EXIT -> CallableId(RuntimeNames.kotlinNativeInternalTestPackageName, Name.identifier("mainNoExit"))
        TestRunnerKind.NONE, null -> CallableId(FqName.ROOT, StandardNames.MAIN)
    }
}

@OptIn(InternalSymbolFinderAPI::class, InternalKotlinNativeApi::class)
class BackendNativeSymbols(
    context: ErrorReportingContext,
    irBuiltIns: IrBuiltIns,
    config: CompilerConfiguration,
) : PreSerializationNativeSymbols by PreSerializationNativeSymbols.Impl(irBuiltIns), BackendKlibSymbols(irBuiltIns) {
    val entryPoint by run {
        val mainCallableId = config.getMainCallableId() ?: return@run lazyOf(null)
        val unfilteredCandidates by mainCallableId.functionSymbols()
        lazy {
            fun IrType.isArrayMaybeOutString(): Boolean {
                if (this !is IrSimpleType) return false
                if (classOrNull != irBuiltIns.arrayClass) return false
                val argument = arguments.getOrNull(0) ?: return false
                if (argument !is IrTypeProjection) return false
                return argument.type.classOrNull == irBuiltIns.stringClass
            }

            fun IrSimpleFunction.isArrayStringMain() = hasShape(
                dispatchReceiver = false,
                extensionReceiver = false,
                contextParameters = 0,
                regularParameters = 1,
            ) && parameters[0].type.isArrayMaybeOutString()

            fun IrSimpleFunction.isNoArgsMain() = hasShape(
                dispatchReceiver = false,
                extensionReceiver = false,
                contextParameters = 0,
                regularParameters = 0,
            )

            val candidates = unfilteredCandidates.map { it.owner }
                .filter {
                    it.returnType.isUnit() && it.typeParameters.isEmpty() && it.visibility.isPublicAPI
                }

            val main = candidates.singleOrNull { it.isArrayStringMain() } ?: candidates.singleOrNull { it.isNoArgsMain() }
            if (main == null) context.reportCompilationError("Could not find '$mainCallableId' function.")
            if (main.isSuspend) context.reportCompilationError("Entry point can not be a suspend function.")
            main.symbol
        }
    }

    private val nativePtr = ClassIds.nativePtr.classSymbol()
    val nativePtrType: org.jetbrains.kotlin.ir.types.IrSimpleType = nativePtr.typeWith(arguments = emptyList())

    val immutableBlobOfImpl: IrSimpleFunctionSymbol by CallableIds.immutableBlobOfImpl.functionSymbol()

    val unsignedToSignedOfSameBitWidth: Map<IrClassSymbol, IrClassSymbol> = unsignedIntegerClasses.associateWith {
        when (it) {
            irBuiltIns.ubyteClass -> irBuiltIns.byteClass
            irBuiltIns.ushortClass -> irBuiltIns.shortClass
            irBuiltIns.uintClass -> irBuiltIns.intClass
            irBuiltIns.ulongClass -> irBuiltIns.longClass
            else -> error(it.toString())
        }
    }

    val integerConversions: Map<Pair<IrClassSymbol, IrClassSymbol>, IrSimpleFunctionSymbol> by run {
        val signedIntegerClassIds = listOf(StandardClassIds.Byte, StandardClassIds.Short, StandardClassIds.Int, StandardClassIds.Long)
        val unsignedIntegerClassIds = listOf(StandardClassIds.UByte, StandardClassIds.UShort, StandardClassIds.UInt, StandardClassIds.ULong)
        val allIntegerClassIds = signedIntegerClassIds + unsignedIntegerClassIds
        val symbols = buildList {
            for (to in allIntegerClassIds) {
                val name = Name.identifier("to${to.shortClassName.asString().replaceFirstChar(Char::uppercaseChar)}")
                if (to in unsignedIntegerClassIds) {
                    add(CallableId(StandardNames.BUILT_INS_PACKAGE_FQ_NAME, name))
                }
                for (from in allIntegerClassIds) {
                    if (from in unsignedIntegerClassIds || to in signedIntegerClassIds) {
                        add(CallableId(from, name))
                    }
                }
            }
        }.map { it.functionSymbols() }
        lazy {
            symbols
                .flatMap { it.value }
                .groupBy { it.owner.parameters[0].type.classOrFail to it.owner.returnType.classOrFail }
                .mapValues { [k, v] ->
                    v.singleOrNull() ?: error("No single conversion found from ${k.first} to ${k.second}")
                }.also {
                    for (from in allIntegerClasses) {
                        for (to in allIntegerClasses) {
                            require((from to to) in it) { "No conversion not found from $from to $to" }
                        }
                    }
                }
        }
    }

    val symbolName: IrClassSymbol = ClassIds.symbolName.classSymbol()
    val filterExceptions: IrClassSymbol = ClassIds.filterExceptions.classSymbol()
    val exportForCppRuntime: IrClassSymbol = ClassIds.exportForCppRuntime.classSymbol()
    val typedIntrinsic: IrClassSymbol = ClassIds.typedIntrinsic.classSymbol()
    val cToKotlinBridge: IrClassSymbol = ClassIds.cToKotlinBridge.classSymbol()
    val kotlinToCBridge: IrClassSymbol = ClassIds.kotlinToCBridge.classSymbol()
    val interopCallMarker: IrSimpleFunctionSymbol by CallableIds.interopCallMarker.functionSymbol()

    val objCMethodImp: IrClassSymbol = ClassIds.objCMethodImp.classSymbol()

    val processUnhandledException: IrSimpleFunctionSymbol by CallableIds.processUnhandledException.functionSymbol()
    val terminateWithUnhandledException: IrSimpleFunctionSymbol by CallableIds.terminateWithUnhandledException.functionSymbol()

    val interopNativePointedGetRawPointer: IrSimpleFunctionSymbol by CallableIds.nativePointedGetRawPointer.functionSymbol {
        it.extensionReceiverClass == nativePointed
    }

    val interopCstr: IrSimpleFunctionSymbol by CallableIds.cstrProperty.getterSymbol(extensionReceiverClass = irBuiltIns.stringClass)
    val interopWcstr: IrSimpleFunctionSymbol by CallableIds.wcstrProperty.getterSymbol(extensionReceiverClass = irBuiltIns.stringClass)
    val interopMemScope: IrClassSymbol = ClassIds.interopMemScope.classSymbol()
    val interopCValueWrite: IrSimpleFunctionSymbol by CallableIds.cValueWrite.functionSymbol {
        it.extensionReceiverClass == interopCValue
    }
    val interopCValueRead: IrSimpleFunctionSymbol by CallableIds.cValueRead.functionSymbol {
        it.hasShape(
            extensionReceiver = true,
            regularParameters = 1
        )
    }
    val interopAllocType: IrSimpleFunctionSymbol by CallableIds.allocType.functionSymbol {
        it.typeParameters.isEmpty()
    }

    val interopTypeOf: IrSimpleFunctionSymbol by CallableIds.typeOf.functionSymbol()

    val interopCPointerGetRawValue: IrSimpleFunctionSymbol by CallableIds.cPointerGetRawValue.functionSymbol {
        it.extensionReceiverClass == interopCPointer
    }

    val interopAllocObjCObject: IrSimpleFunctionSymbol by CallableIds.allocObjCObject.functionSymbol()

    val interopForeignObjCObject: IrClassSymbol = ClassIds.interopForeignObjCObject.classSymbol()

    // These are possible supertypes of forward declarations - we need to reference them explicitly to force their deserialization.
    // TODO: Do it lazily.
    val interopCOpaque: IrClassSymbol = ClassIds.interopCOpaque.classSymbol()
    val interopObjCObject: IrClassSymbol = ClassIds.interopObjCObject.classSymbol()
    val interopObjCObjectBase: IrClassSymbol = ClassIds.interopObjCObjectBase.classSymbol()
    val interopObjCObjectBaseMeta: IrClassSymbol = ClassIds.interopObjCObjectBaseMeta.classSymbol()
    val interopObjCClass: IrClassSymbol = ClassIds.interopObjCClass.classSymbol()
    val interopObjCClassOf: IrClassSymbol = ClassIds.interopObjCClassOf.classSymbol()
    val interopObjCProtocol: IrClassSymbol = ClassIds.interopObjCProtocol.classSymbol()

    val interopBlockCopy: IrSimpleFunctionSymbol by CallableIds.blockCopy.functionSymbol()

    val interopObjCRelease: IrSimpleFunctionSymbol by CallableIds.objcRelease.functionSymbol()

    val interopObjCRetain: IrSimpleFunctionSymbol by CallableIds.objcRetain.functionSymbol()

    val interopObjcRetainAutoreleaseReturnValue: IrSimpleFunctionSymbol by CallableIds.objcRetainAutoreleaseReturnValue.functionSymbol()

    val interopCreateObjCObjectHolder: IrSimpleFunctionSymbol by CallableIds.createObjCObjectHolder.functionSymbol()

    val interopCreateKotlinObjectHolder: IrSimpleFunctionSymbol by CallableIds.createKotlinObjectHolder.functionSymbol()
    val interopUnwrapKotlinObjectHolderImpl: IrSimpleFunctionSymbol by CallableIds.unwrapKotlinObjectHolderImpl.functionSymbol()

    val interopCreateObjCSuperStruct: IrSimpleFunctionSymbol by CallableIds.createObjCSuperStruct.functionSymbol()

    val interopGetMessenger: IrSimpleFunctionSymbol by CallableIds.getMessenger.functionSymbol()
    val interopGetMessengerStret: IrSimpleFunctionSymbol by CallableIds.getMessengerStret.functionSymbol()

    val interopGetObjCClass: IrSimpleFunctionSymbol by CallableIds.getObjCClass.functionSymbol()
    val interopObjCObjectSuperInitCheck: IrSimpleFunctionSymbol by CallableIds.objCObjectSuperInitCheck.functionSymbol()
    val interopObjCObjectInitBy: IrSimpleFunctionSymbol by CallableIds.objCObjectInitBy.functionSymbol()
    val interopObjCObjectRawValueGetter: IrSimpleFunctionSymbol by CallableIds.objCObjectRawPtr.functionSymbol()

    val interopNativePointedRawPtrGetter: IrSimpleFunctionSymbol by CallableIds.interopNativePointedRawPtrProperty.getterSymbol()
    val interopCPointerRawValueGetter: IrSimpleFunctionSymbol by CallableIds.cPointerRawValueProperty.getterSymbol()

    val interopInterpretObjCPointer: IrSimpleFunctionSymbol by CallableIds.interpretObjCPointer.functionSymbol()
    val interopInterpretObjCPointerOrNull: IrSimpleFunctionSymbol by CallableIds.interpretObjCPointerOrNull.functionSymbol()
    val interopInterpretNullablePointed: IrSimpleFunctionSymbol by CallableIds.interpretNullablePointed.functionSymbol()
    val interopInterpretCPointer: IrSimpleFunctionSymbol by CallableIds.interpretCPointer.functionSymbol()

    val createForeignException: IrSimpleFunctionSymbol by CallableIds.createForeignException.functionSymbol()

    val nativeMemUtils: IrClassSymbol = ClassIds.nativeMemUtils.classSymbol()

    val cStructVarConstructorSymbol: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.cStuctVar.primaryConstructorSymbol()
    val structVarTypePrimaryConstructor: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.cStructVarType.primaryConstructorSymbol()

    val readBits: IrSimpleFunctionSymbol by CallableIds.readBits.functionSymbol()
    val writeBits: IrSimpleFunctionSymbol by CallableIds.writeBits.functionSymbol()

    val objCExportTrapOnUndeclaredException: IrSimpleFunctionSymbol by CallableIds.trapOnUndeclaredException.functionSymbol()
    val objCExportResumeContinuation: IrSimpleFunctionSymbol by CallableIds.resumeContinuation.functionSymbol()
    val objCExportResumeContinuationWithException: IrSimpleFunctionSymbol by CallableIds.resumeContinuationWithException.functionSymbol()
    val objCExportGetCoroutineSuspended: IrSimpleFunctionSymbol by CallableIds.getCoroutineSuspended.functionSymbol()
    val objCExportInterceptedContinuation: IrSimpleFunctionSymbol by CallableIds.interceptedContinuation.functionSymbol()

    val getNativeNullPtr: IrSimpleFunctionSymbol by CallableIds.getNativeNullPtr.functionSymbol()

    val boxCachePredicates: Map<BoxCache, IrSimpleFunctionSymbol> by run {
        val lazyValues = BoxCache.entries.map { CallableIds.inBoxCache(it).functionSymbol() }
        lazy {
            BoxCache.entries.zip(lazyValues) { boxCache, symbol -> boxCache to symbol.value }.toMap()
        }
    }

    val boxCacheGetters: Map<BoxCache, IrSimpleFunctionSymbol> by run {
        val lazyValues = BoxCache.entries.map { CallableIds.getCached(it).functionSymbol() }
        lazy {
            BoxCache.entries.zip(lazyValues) { boxCache, symbol -> boxCache to symbol.value }.toMap()
        }
    }

    val immutableBlob: IrClassSymbol = ClassIds.immutableBlob.classSymbol()

    val executeImpl: IrSimpleFunctionSymbol by CallableIds.executeImpl.functionSymbol()

    val areEqualByValueFunctions: List<IrSimpleFunctionSymbol> by CallableIds.areEqualByValue.functionSymbols()

    // TODO: this is strange. It should be a map from IrClassSymbol
    val areEqualByValue: Map<PrimitiveBinaryType, IrSimpleFunctionSymbol> by lazy {
        areEqualByValueFunctions.groupBy {
            it.owner.parameters[0].type.computePrimitiveBinaryTypeOrNull()!!
        }.mapValues {
            it.value.singleOrNull() ?: error("Several ${CallableIds.areEqualByValue} functions found for type ${it.key}")
        }
    }

    val reinterpret: IrSimpleFunctionSymbol by CallableIds.reinterpret.functionSymbol()

    val theUnitInstance: IrSimpleFunctionSymbol by CallableIds.theUnitInstance.functionSymbol()

    val ieee754Equals: List<IrSimpleFunctionSymbol> by CallableIds.ieee754Equals.functionSymbols()

    val equals: IrSimpleFunctionSymbol by CallableIds.anyEquals.functionSymbol()

    val throwArithmeticException: IrSimpleFunctionSymbol by CallableIds.throwArithmeticException.functionSymbol()

    val throwIndexOutOfBoundsException: IrSimpleFunctionSymbol by CallableIds.throwIndexOutOfBoundsException.functionSymbol()

    override val throwNullPointerException: IrSimpleFunctionSymbol by CallableIds.throwNullPointerException.functionSymbol()

    val throwNoWhenBranchMatchedException: IrSimpleFunctionSymbol by CallableIds.throwNoWhenBranchMatchedException.functionSymbol()
    val throwIrLinkageError: IrSimpleFunctionSymbol by CallableIds.throwIrLinkageError.functionSymbol()

    override val throwTypeCastException: IrSimpleFunctionSymbol by CallableIds.throwTypeCastException.functionSymbol()

    override val throwKotlinNothingValueException: IrSimpleFunctionSymbol by CallableIds.throwKotlinNothingValueException.functionSymbol()

    val throwClassCastException: IrSimpleFunctionSymbol by CallableIds.throwClassCastException.functionSymbol()

    val throwInvalidReceiverTypeException: IrSimpleFunctionSymbol by CallableIds.throwInvalidReceiverTypeException.functionSymbol()
    val throwIllegalStateException: IrSimpleFunctionSymbol by CallableIds.throwIllegalStateException.functionSymbol()
    val throwIllegalStateExceptionWithMessage: IrSimpleFunctionSymbol by CallableIds.throwIllegalStateExceptionWithMessage.functionSymbol()
    val throwIllegalArgumentExceptionWithMessage: IrSimpleFunctionSymbol by CallableIds.throwIllegalArgumentExceptionWithMessage.functionSymbol()

    override val stringBuilder: IrClassSymbol = ClassIds.stringBuilder.classSymbol()

    private val arrays = irBuiltIns.arrays
    private fun arrayToExtensionSymbolMap(callableId: CallableId, condition: (IrFunction) -> Boolean = { true }): Lazy<Map<IrClassSymbol, IrSimpleFunctionSymbol>> {
        val allSymbols by callableId.functionSymbols()
        return lazy {
            allSymbols
                .filter { !it.owner.isExpect && condition(it.owner) }
                .groupBy { it.owner.extensionReceiverClass }
                .filterKeys { it in arrays }
                .mapKeys { it.key!! }
                .mapValues { it.value.singleOrNull() ?: error("Several functions $callableId found for extension receiver ${it.key}") }
        }
    }

    val arrayContentToString by arrayToExtensionSymbolMap(CallableIds.contentToString) {
        it.extensionReceiverType?.isMarkedNullable() == true
    }
    val arrayContentHashCode by arrayToExtensionSymbolMap(CallableIds.contentHashCode) {
        it.extensionReceiverType?.isMarkedNullable() == true
    }

    val copyInto by arrayToExtensionSymbolMap(CallableIds.copyInto)
    val copyOf by arrayToExtensionSymbolMap(CallableIds.copyOf) { it.hasShape(extensionReceiver = true) }

    private fun arrayFunctionsMap(name: Name) = lazy {
        arrays.associateWith { clazz -> clazz.owner.simpleFunctions().single { it.name == name }.symbol }
    }

    private fun arrayPropertyGettersMap(name: Name) = lazy {
        arrays.associateWith { clazz -> clazz.owner.properties.single { it.name == name }.getter!!.symbol }
    }

    val arrayGet: Map<IrClassSymbol, IrSimpleFunctionSymbol> by arrayFunctionsMap(OperatorNameConventions.GET)
    val arraySet: Map<IrClassSymbol, IrSimpleFunctionSymbol> by arrayFunctionsMap(OperatorNameConventions.SET)
    val arraySize: Map<IrClassSymbol, IrSimpleFunctionSymbol> by arrayPropertyGettersMap(Name.identifier("size"))

    val valuesForEnum: IrSimpleFunctionSymbol by CallableIds.valuesForEnum.functionSymbol()

    val valueOfForEnum: IrSimpleFunctionSymbol by CallableIds.valueOfForEnum.functionSymbol()

    val createEnumEntries: IrSimpleFunctionSymbol by CallableIds.enumEntries.functionSymbol {
        it.hasShape(regularParameters = 1) && it.parameters[0].type.classOrNull == irBuiltIns.arrayClass
    }

    val enumEntriesInterface: IrClassSymbol = ClassIds.enumEntries.classSymbol()

    val createUninitializedInstance: IrSimpleFunctionSymbol by CallableIds.createUninitializedInstance.functionSymbol()

    val createUninitializedArray: IrSimpleFunctionSymbol by CallableIds.createUninitializedArray.functionSymbol()

    val createEmptyString: IrSimpleFunctionSymbol by CallableIds.createEmptyString.functionSymbol()

    val initInstance: IrSimpleFunctionSymbol by CallableIds.initInstance.functionSymbol()

    val isSubtype: IrSimpleFunctionSymbol by CallableIds.isSubtype.functionSymbol()

    val downcast: IrSimpleFunctionSymbol by CallableIds.downcast.functionSymbol()

    val checkNotNull: IrSimpleFunctionSymbol by CallableIds.checkNotNull.functionSymbol()

    val println: IrSimpleFunctionSymbol by CallableIds.println.functionSymbol {
        it.hasShape(regularParameters = 1, parameterTypes = listOf(irBuiltIns.stringType))
    }

    override val getContinuation: IrSimpleFunctionSymbol by CallableIds.getContinuation.functionSymbol()

    override val continuationClass: IrClassSymbol = ClassIds.continuation.classSymbol()

    override val returnIfSuspended: IrSimpleFunctionSymbol by CallableIds.returnIfSuspended.functionSymbol()

    val restrictedContinuationImpl: IrClassSymbol = ClassIds.restrictedContinuationImpl.classSymbol()

    val continuationImpl: IrClassSymbol = ClassIds.continuationImpl.classSymbol()

    val invokeSuspendFunction: IrSimpleFunctionSymbol by CallableIds.invokeSuspend.functionSymbol()

    override val coroutineSuspendedGetter: IrSimpleFunctionSymbol by CallableIds.coroutineSuspended.getterSymbol()

    val saveCoroutineState: IrSimpleFunctionSymbol by CallableIds.saveCoroutineState.functionSymbol()
    val restoreCoroutineState: IrSimpleFunctionSymbol by CallableIds.restoreCoroutineState.functionSymbol()

    val cancellationException: IrClassSymbol = ClassIds.cancellationException.classSymbol()

    val kotlinResult: IrClassSymbol = ClassIds.kotlinResult.classSymbol()

    val kotlinResultGetOrThrow: IrSimpleFunctionSymbol by CallableIds.getOrThrow.functionSymbol {
        it.extensionReceiverClass == kotlinResult
    }

    override val functionAdapter: IrClassSymbol = ClassIds.functionAdapter.classSymbol()

    override val defaultConstructorMarker: IrClassSymbol = ClassIds.defaultConstructorMarker.classSymbol()

    val kFunctionImpl: IrClassSymbol = ClassIds.kFunctionImpl.classSymbol()
    val kFunctionDescriptionCorrect: IrClassSymbol = ClassIds.kFunctionDescriptionCorrect.classSymbol()
    val kFunctionDescriptionLinkageError: IrClassSymbol = ClassIds.kFunctionDescriptionLinkageError.classSymbol()
    val kSuspendFunctionImpl: IrClassSymbol = ClassIds.kSuspendFunctionImpl.classSymbol()

    val kProperty0Impl: IrClassSymbol = ClassIds.kProperty0Impl.classSymbol()
    val kProperty1Impl: IrClassSymbol = ClassIds.kProperty1Impl.classSymbol()
    val kProperty2Impl: IrClassSymbol = ClassIds.kProperty2Impl.classSymbol()
    val kMutableProperty0Impl: IrClassSymbol = ClassIds.kMutableProperty0Impl.classSymbol()
    val kMutableProperty1Impl: IrClassSymbol = ClassIds.kMutableProperty1Impl.classSymbol()
    val kMutableProperty2Impl: IrClassSymbol = ClassIds.kMutableProperty2Impl.classSymbol()

    val kLocalDelegatedPropertyImpl: IrClassSymbol = ClassIds.kLocalDelegatedPropertyImpl.classSymbol()
    val kLocalDelegatedMutablePropertyImpl: IrClassSymbol = ClassIds.kLocalDelegatedMutablePropertyImpl.classSymbol()

    val kType: IrClassSymbol = ClassIds.kType.classSymbol()
    val getObjectTypeInfo: IrSimpleFunctionSymbol by CallableIds.getObjectTypeInfo.functionSymbol()
    val kClassImpl: IrClassSymbol = ClassIds.kClassImpl.classSymbol()
    val kClassImplConstructor: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.kClassImpl.primaryConstructorSymbol()
    val kClassImplIntrinsicConstructor: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.kClassImpl.noParametersConstructorSymbol()
    val kObjectiveCKClassImplIntrinsicConstructor: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.objectiveCKClassImpl.noParametersConstructorSymbol()
    val kClassUnsupportedImpl: IrClassSymbol = ClassIds.kClassUnsupportedImpl.classSymbol()
    val kTypeParameterImpl: IrClassSymbol = ClassIds.kTypeParameterImpl.classSymbol()
    val kTypeImpl: IrClassSymbol = ClassIds.kTypeImpl.classSymbol()
    val kTypeImplForTypeParametersWithRecursiveBounds: IrClassSymbol = ClassIds.kTypeImplForTypeParametersWithRecursiveBounds.classSymbol()
    val kTypeProjectionList: IrClassSymbol = ClassIds.kTypeProjectionList.classSymbol()
    val typeOf: IrSimpleFunctionSymbol by CallableIds.typeOfReflection.functionSymbol()

    val threadLocal: IrClassSymbol = ClassIds.threadLocal.classSymbol()

    val eagerInitialization: IrClassSymbol = ClassIds.eagerInitialization.classSymbol()

    val noInline: IrClassSymbol = ClassIds.noInline.classSymbol()

    val transparentForDebugger: IrClassSymbol = ClassIds.transparentForDebugger.classSymbol()

    val enumVarConstructorSymbol: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.interopCEnumVar.primaryConstructorSymbol()
    val primitiveVarTypePrimaryConstructor: org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol by ClassIds.interopCPrimitiveVarType.primaryConstructorSymbol()

    val isAssertionThrowingErrorEnabled: IrSimpleFunctionSymbol by CallableIds.isAssertionThrowingErrorEnabled.functionSymbol()

    override val getWithoutBoundCheckName: Name = KonanNameConventions.getWithoutBoundCheck

    override val setWithoutBoundCheckName: Name = KonanNameConventions.setWithoutBoundCheck

    override val testInitializer: IrClassSymbol = ClassIds.testInitializer.classSymbol()
    override val testsProcessed: IrClassSymbol = ClassIds.testsProcessed.classSymbol()
}
