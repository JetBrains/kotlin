/*
 * Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

package org.jetbrains.kotlin.backend.konan.llvm

import kotlinx.cinterop.toCValues
import kotlinx.cinterop.toKString
import llvm.*
import org.jetbrains.kotlin.backend.konan.*
import org.jetbrains.kotlin.backend.konan.NativeBackendContext
import org.jetbrains.kotlin.backend.konan.lower.originalConstructor
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.path
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.library.KotlinLibrary

internal sealed class SlotType {
    // An object is statically allocated on stack.
    object STACK : SlotType()

    // Frame local arena slot can be used.
    object ARENA : SlotType()

    // Return slot can be used.
    object RETURN : SlotType()

    // Return slot, if it is an arena, can be used.
    object RETURN_IF_ARENA : SlotType()

    // Param slot, if it is an arena, can be used.
    class PARAM_IF_ARENA(val parameter: Int) : SlotType()

    // Params slot, if it is an arena, can be used.
    class PARAMS_IF_ARENA(val parameters: IntArray, val useReturnSlot: Boolean) : SlotType()

    // Anonymous slot.
    object ANONYMOUS : SlotType()

    // Unknown slot type.
    object UNKNOWN : SlotType()
}

// Lifetimes class of reference, computed by escape analysis.
internal sealed class Lifetime(val slotType: SlotType) {
    object STACK : Lifetime(SlotType.STACK) {
        override fun toString(): String {
            return "STACK"
        }
    }

    class STACK_ARRAY(val size: Int) : Lifetime(SlotType.STACK) {
        override fun toString() = "STACK_ARRAY[$size]"
    }

    // If reference is frame-local (only obtained from some call and never leaves).
    object LOCAL : Lifetime(SlotType.ARENA) {
        override fun toString(): String {
            return "LOCAL"
        }
    }

    // If reference is only returned.
    object RETURN_VALUE : Lifetime(SlotType.ANONYMOUS) {
        override fun toString(): String {
            return "RETURN_VALUE"
        }
    }

    // If reference is set as field of references of class RETURN_VALUE or INDIRECT_RETURN_VALUE.
    object INDIRECT_RETURN_VALUE : Lifetime(SlotType.RETURN_IF_ARENA) {
        override fun toString(): String {
            return "INDIRECT_RETURN_VALUE"
        }
    }

    // If reference is stored to the field of an incoming parameters.
    class PARAMETER_FIELD(val parameter: Int) : Lifetime(SlotType.PARAM_IF_ARENA(parameter)) {
        override fun toString(): String {
            return "PARAMETER_FIELD($parameter)"
        }
    }

    // If reference is stored to the field of an incoming parameters.
    class PARAMETERS_FIELD(val parameters: IntArray, val useReturnSlot: Boolean)
        : Lifetime(SlotType.PARAMS_IF_ARENA(parameters, useReturnSlot)) {
        override fun toString(): String {
            return "PARAMETERS_FIELD(${parameters.contentToString()}, useReturnSlot='$useReturnSlot')"
        }
    }

    // If reference refers to the global (either global object or global variable).
    object GLOBAL : Lifetime(SlotType.ANONYMOUS) {
        override fun toString(): String {
            return "GLOBAL"
        }
    }

    // If reference used to throw.
    object THROW : Lifetime(SlotType.ANONYMOUS) {
        override fun toString(): String {
            return "THROW"
        }
    }

    // If reference used as an argument of outgoing function. Class can be improved by escape analysis
    // of called function.
    object ARGUMENT : Lifetime(SlotType.ANONYMOUS) {
        override fun toString(): String {
            return "ARGUMENT"
        }
    }

    // If reference class is unknown.
    object UNKNOWN : Lifetime(SlotType.UNKNOWN) {
        override fun toString(): String {
            return "UNKNOWN"
        }
    }

    // If reference class is irrelevant.
    object IRRELEVANT : Lifetime(SlotType.UNKNOWN) {
        override fun toString(): String {
            return "IRRELEVANT"
        }
    }
}

/**
 * Provides utility methods to the implementer.
 */
internal interface ContextUtils : RuntimeAware {
    val generationState: NativeGenerationState

    val context: NativeBackendContext
        get() = generationState.context

    override val runtime: Runtime
        get() = generationState.llvm.runtime

    val argumentAbiInfo: TargetAbiInfo
        get() = context.targetAbiInfo

    /**
     * Describes the target platform.
     *
     * TODO: using [llvmTargetData] usually results in generating non-portable bitcode.
     */
    val llvmTargetData: LLVMTargetDataRef
        get() = runtime.targetData

    val llvm: CodegenLlvmHelpers
        get() = generationState.llvm

    val staticData: KotlinStaticData
        get() = generationState.llvm.staticData

    /**
     * TODO: maybe it'd be better to replace with [IrDeclaration::isEffectivelyExternal()],
     * or just drop all [else] branches of corresponding conditionals.
     */
    fun isExternal(declaration: IrDeclaration): Boolean {
        return !generationState.llvmModuleSpecification.containsDeclaration(declaration)
    }

    fun linkageOf(irFunction: IrSimpleFunction): LLVMLinkage {
        if (isExternal(irFunction) || irFunction.isExported)
            return LLVMLinkage.LLVMExternalLinkage
        if (irFunction.isImplementationOfExportedFakeOverride)
            return LLVMLinkage.LLVMExternalLinkage
        if (context.config.producePerFileCache) {
            val originalFunction = irFunction.originalConstructor ?: irFunction
            if (originalFunction.isCalledFromExportedInlineFunction)
                return LLVMLinkage.LLVMExternalLinkage
        }

        return LLVMLinkage.LLVMInternalLinkage
    }

    /**
     * LLVM function generated from the Kotlin function.
     * It may be declared as external function prototype.
     */
    val IrSimpleFunction.llvmFunction: LlvmFunction
        get() = llvmFunctionOrNull ?: error("$name in ${file.name}/${parent.fqNameForIrSerialization}")

    val IrSimpleFunction.llvmFunctionOrNull: LlvmFunction?
        get() {
            assert(this.isReal) {
                this.computeFullName()
            }
            return if (isExternal(this)) {
                runtime.addedLLVMExternalFunctions.getOrPut(this) {
                    val symbolName = this.computeSymbolName(context, forImplementation = true)
                    val proto = LlvmFunctionProto(this, symbolName, this@ContextUtils, LLVMLinkage.LLVMExternalLinkage)
                    llvm.externalFunction(proto)
                }
            } else {
                generationState.llvmDeclarations.forFunctionOrNull(this)
            }
        }

    /**
     * Address of entry point of [llvmFunction].
     */
    val IrSimpleFunction.entryPointAddress: ConstPointer
        get() = llvmFunction.toConstPointer()

    /**
     * [this] function as a pointer that C code can call. On arm64e, it is signed with the IA key and no discriminator,
     * as C code expects.
     */
    fun ConstPointer.toCFunctionPointer(): ConstCFunctionPointer = constCFunctionPointer(this.llvm)

    /**
     * [this] function as an entry of a vtable or an itable. The runtime's C++ code also calls, copies and stores these
     * entries, so they are signed as C function pointers, see [CodegenLlvmHelpers.kotlinVtableFunctionPointerAuth].
     */
    fun ConstPointer.toKotlinVtableFunctionPointer(): ConstPointer = toCFunctionPointer()

    /**
     * [function] as a pointer that C code calls, see [toCFunctionPointer].
     */
    fun constCFunctionPointer(function: LLVMValueRef): ConstCFunctionPointer {
        val pointer = llvm.signedPointer(constPointer(function), PtrAuthKey.IA)
        return object : ConstCFunctionPointer {
            override val llvm = pointer.llvm
        }
    }

    val IrClass.typeInfoPtr: ConstPointer
        get() {
            return if (isExternal(this)) {
                val typeInfoSymbolName = if (KonanBinaryInterface.isExported(this)) {
                    this.computeTypeInfoSymbolName()
                } else {
                    this.computePrivateTypeInfoSymbolName(file.path)
                }

                generationState.dependenciesTracker.add(this)
                constPointer(importGlobal(typeInfoSymbolName, runtime.typeInfoType))
            } else {
                generationState.llvmDeclarations.forClass(this).typeInfo
            }
        }

    /**
     * Pointer to type info for given class.
     * It may be declared as pointer to external variable.
     */
    val IrClass.llvmTypeInfoPtr: LLVMValueRef
        get() = typeInfoPtr.llvm

    val IrClass.objectBodyType: ObjectBodyType
        get() {
            return if (isExternal(this)) {
                runtime.addedLLVMExternalObjectBodyTypes.getOrPut(this) {
                    val classBodyTypeName = if (KonanBinaryInterface.isExported(this)) {
                        this.computeClassBodyTypeName()
                    } else {
                        this.computePrivateClassBodyTypeName(file.path)
                    }

                    generationState.dependenciesTracker.add(this)
                    createClassBody(classBodyTypeName, this)
                }
            } else {
                generationState.llvmDeclarations.forClass(this).bodyType
            }
        }
}

/**
 * Converts this string to the sequence of bytes to be used for hashing/storing to binary/etc.
 */
internal fun stringAsBytes(str: String) = str.toByteArray(Charsets.UTF_8)

internal class ScopeInitializersGenerationState {
    var globalInitState: LLVMValueRef? = null
    var threadLocalInitState: AddressAccess? = null
    var globalEagerInitFunction: LlvmCallable? = null
    var threadLocalEagerInitFunction: LlvmCallable? = null
    fun isEmpty() = globalEagerInitFunction == null &&
            threadLocalEagerInitFunction == null &&
            globalInitState == null &&
            threadLocalInitState == null
}

internal class InitializersGenerationState {
    val fileGlobalInitStates = mutableMapOf<IrDeclarationContainer, LLVMValueRef>()
    val fileThreadLocalInitStates = mutableMapOf<IrDeclarationContainer, AddressAccess>()

    var scopeState = ScopeInitializersGenerationState()

    fun reset(newState: ScopeInitializersGenerationState) : ScopeInitializersGenerationState {
        val t = scopeState
        scopeState = newState
        return t
    }
}

internal class ConstInt1(llvm: CodegenLlvmHelpers, val value: Boolean) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int1Type, if (value) 1 else 0, 1)!!
}

internal class ConstInt8(llvm: CodegenLlvmHelpers, val value: Byte) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int8Type, value.toLong(), 1)!!
}

internal class ConstUInt8(llvm: CodegenLlvmHelpers, val value: UByte) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int8Type, value.toLong(), 1)!!
}

internal class ConstInt16(llvm: CodegenLlvmHelpers, val value: Short) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int16Type, value.toLong(), 1)!!
}

internal class ConstChar16(llvm: CodegenLlvmHelpers, val value: Char) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int16Type, value.code.toLong(), 1)!!
}

internal class ConstInt32(llvm: CodegenLlvmHelpers, val value: Int) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int32Type, value.toLong(), 1)!!
}

internal class ConstInt64(llvm: CodegenLlvmHelpers, val value: Long) : ConstValue {
    override val llvm = LLVMConstInt(llvm.int64Type, value, 1)!!
}

internal class ConstFloat32(llvm: CodegenLlvmHelpers, val value: Float) : ConstValue {
    override val llvm = LLVMConstReal(llvm.floatType, value.toDouble())!!
}

internal class ConstFloat64(llvm: CodegenLlvmHelpers, val value: Double) : ConstValue {
    override val llvm = LLVMConstReal(llvm.doubleType, value)!!
}

internal open class BasicLlvmHelpers(bitcodeContext: BitcodePostProcessingContext, val module: LLVMModuleRef) {

    val llvmContext = bitcodeContext.llvmContext
    val targetTriple by lazy {
        LLVMGetTarget(module)!!.toKString()
    }

    val runtimeAnnotationMap by lazy {
        StaticData.getGlobal(module, "llvm.global.annotations")
                ?.getInitializer()
                ?.let { getOperands(it) }
                ?.groupBy(
                        {
                            LLVMGetInitializer(
                                    if (bitcodeContext.config.useLlvmOpaquePointers) LLVMGetOperand(it, 1)
                                    else LLVMGetOperand(LLVMGetOperand(it, 1), 0)
                            )?.getAsCString() ?: ""
                        },
                        {
                            if (bitcodeContext.config.useLlvmOpaquePointers) LLVMGetOperand(it, 0)!!
                            else LLVMGetOperand(LLVMGetOperand(it, 0), 0)!!
                        }
                )
                ?.filterKeys { it != "" }
                ?: emptyMap()
    }
}

@Suppress("FunctionName", "PropertyName", "PrivatePropertyName")
internal class CodegenLlvmHelpers(private val generationState: NativeGenerationState, module: LLVMModuleRef) : BasicLlvmHelpers(generationState, module), RuntimeAware {
    private val context = generationState.context

    private fun importFunction(name: String, otherModule: LLVMModuleRef, returnsObjectType: Boolean): LlvmFunction {
        if (LLVMGetNamedFunction(module, name) != null) {
            throw IllegalArgumentException("function $name already exists")
        }

        val externalFunction = LLVMGetNamedFunction(otherModule, name) ?: throw Error("function $name not found")

        val attributesCopier = LlvmFunctionAttributeProvider.copyFromExternal(externalFunction)

        val functionType = getGlobalFunctionType(externalFunction)
        val function = LLVMAddFunction(module, name, functionType)!!

        attributesCopier.addFunctionAttributes(function)

        return LlvmFunction.Declaration(functionType, returnsObjectType, function, attributesCopier)
    }

    private fun importMemset(): LlvmCallable {
        val functionType = functionType(voidType, false, pointerType, int8Type, int32Type, int1Type)
        return llvmIntrinsic(
                if (context.config.useLlvmOpaquePointers) "llvm.memset.p0.i32"
                else "llvm.memset.p0i8.i32",
                functionType)
    }

    private fun llvmIntrinsic(name: String, type: LLVMTypeRef, vararg attributes: String): LlvmFunction.Declaration {
        val result = LLVMAddFunction(module, name, type)!!
        attributes.forEach {
            val kindId = getLlvmAttributeKindId(it)
            addLlvmFunctionEnumAttribute(result, kindId)
        }
        return LlvmFunction.Declaration(type, false, result, LlvmFunctionAttributeProvider.copyFromExternal(result))
    }

    internal fun externalFunction(llvmFunctionProto: LlvmFunctionProto): LlvmFunction {
        if (llvmFunctionProto.origin != null) {
            this.dependenciesTracker.add(llvmFunctionProto.origin, onlyBitcode = llvmFunctionProto.independent)
        }
        val found = LLVMGetNamedFunction(module, llvmFunctionProto.name)
        if (found != null) {
            require(getGlobalFunctionType(found) == llvmFunctionProto.signature.llvmFunctionType) {
                "Inconsistent function type of ${llvmFunctionProto.name}. Expected: ${llvmFunctionProto.signature.llvmFunctionType.toTypeString()}, " +
                        "found: ${getGlobalFunctionType(found).toTypeString()}"
            }
            require(LLVMGetLinkage(found) == llvmFunctionProto.linkage)
            return LlvmFunction.Declaration(found, llvmFunctionProto.signature)
        } else {
            return llvmFunctionProto.createLlvmFunction(context, module)
        }
    }

    internal fun externalNativeRuntimeFunction(
            name: String,
            returnType: LlvmRetType,
            parameterTypes: List<LlvmParamType> = emptyList(),
            functionAttributes: List<LlvmFunctionAttribute> = emptyList(),
            isVararg: Boolean = false
    ) = externalFunction(
            LlvmFunctionSignature(returnType, parameterTypes, isVararg, functionAttributes).toProto(
                    name,
                    origin = FunctionOrigin.FromNativeRuntime,
                    linkage = LLVMLinkage.LLVMExternalLinkage,
                    independent = false
            )
    )

    internal fun externalNativeRuntimeFunction(name: String, signature: LlvmFunctionSignature) =
            externalNativeRuntimeFunction(name, signature.returnType, signature.parameterTypes, signature.functionAttributes, signature.isVararg)

    val dependenciesTracker get() = generationState.dependenciesTracker

    val additionalProducedBitcodeFiles = mutableListOf<String>()

    val staticData = KotlinStaticData(generationState, this, module)

    private val target = context.config.target

    override val runtime get() = generationState.runtime

    init {
        LLVMSetDataLayout(module, runtime.dataLayout)
        LLVMSetTarget(module, runtime.target)
    }

    private fun importRtFunction(name: String, returnsObjectType: Boolean) = importFunction(name, runtime.llvmModule, returnsObjectType)

    val allocInstanceFunction = importRtFunction("AllocInstance", true)
    val allocArrayFunction = importRtFunction("AllocArrayInstance", true)
    val registerGlobalFunction = importRtFunction("RegisterGlobal", false)
    val updateHeapRefFunction = importRtFunction("UpdateHeapRef", false)
    val updateStackRefFunction = importRtFunction("UpdateStackRef", false)
    val updateReturnRefFunction = importRtFunction("UpdateReturnRef", false)
    val zeroHeapRefFunction = importRtFunction("ZeroHeapRef", false)
    val zeroArrayRefsFunction = importRtFunction("ZeroArrayRefs", false)
    val enterFrameFunction = importRtFunction("EnterFrame", false)
    val leaveFrameFunction = importRtFunction("LeaveFrame", false)
    val setCurrentFrameFunction = importRtFunction("SetCurrentFrame", false)
    val checkCurrentFrameFunction = importRtFunction("CheckCurrentFrame", false)
    val lookupInterfaceTableRecord = importRtFunction("LookupInterfaceTableRecord", false)
    val isSubtypeFunction = importRtFunction("IsSubtype", false)
    val isSubclassFastFunction = importRtFunction("IsSubclassFast", false)
    val getTypeInfo = importRtFunction("Kotlin_Any_getTypeInfo", false)
    val throwExceptionFunction = importRtFunction("ThrowException", false)
    val appendToInitalizersTail = importRtFunction("AppendToInitializersTail", false)
    val callInitGlobalPossiblyLock = importRtFunction("CallInitGlobalPossiblyLock", false)
    val callInitThreadLocal = importRtFunction("CallInitThreadLocal", false)
    val addTLSRecord = importRtFunction("AddTLSRecord", false)
    val lookupTLS = importRtFunction("LookupTLS", false)
    val initRuntimeIfNeeded = importRtFunction("Kotlin_initRuntimeIfNeeded", false)
    val Kotlin_getExceptionObject = importRtFunction("Kotlin_getExceptionObject", true)

    // These cannot be `Kotlin_native_internal_ref_`, because when compiling module with stdlib, these functions
    // are already present.
    val Kotlin_mm_createRetainedExternalRCRef by lazy { importRtFunction("Kotlin_mm_createRetainedExternalRCRef", false) }
    val Kotlin_mm_releaseExternalRCRef by lazy { importRtFunction("Kotlin_mm_releaseExternalRCRef", false) }
    val Kotlin_mm_disposeExternalRCRef by lazy { importRtFunction("Kotlin_mm_disposeExternalRCRef", false) }

    val createKotlinObjCClass by lazy { importRtFunction("CreateKotlinObjCClass", false) }
    val getObjCKotlinTypeInfo by lazy { importRtFunction("GetObjCKotlinTypeInfo", false) }
    val missingInitImp by lazy { importRtFunction("MissingInitImp", false) }

    val Kotlin_mm_switchThreadStateNative by lazy {
        importRtFunction(
                if (generationState.shouldOptimize()) "Kotlin_mm_switchThreadStateNative" else "Kotlin_mm_switchThreadStateNative_debug",
                false
        )
    }
    val Kotlin_mm_switchThreadStateRunnable by lazy {
        importRtFunction(
                if (generationState.shouldOptimize()) "Kotlin_mm_switchThreadStateRunnable" else "Kotlin_mm_switchThreadStateRunnable_debug",
                false
        )
    }

    val Kotlin_Interop_DoesObjectConformToProtocol by lazy { importRtFunction("Kotlin_Interop_DoesObjectConformToProtocol", false) }
    val Kotlin_Interop_DoesObjectConformToProtocolByName by lazy { importRtFunction("Kotlin_Interop_DoesObjectConformToProtocolByName", false) }
    val Kotlin_Interop_IsObjectKindOfClass by lazy { importRtFunction("Kotlin_Interop_IsObjectKindOfClass", false) }

    val Kotlin_ObjCExport_refToLocalObjC by lazy { importRtFunction("Kotlin_ObjCExport_refToLocalObjC", false) }
    val Kotlin_ObjCExport_refToRetainedObjC by lazy { importRtFunction("Kotlin_ObjCExport_refToRetainedObjC", false) }
    val Kotlin_ObjCExport_refFromObjC by lazy { importRtFunction("Kotlin_ObjCExport_refFromObjC", true) }
    val Kotlin_ObjCExport_CreateRetainedNSStringFromKString by lazy { importRtFunction("Kotlin_ObjCExport_CreateRetainedNSStringFromKString", false) }
    val Kotlin_ObjCExport_convertUnitToRetained by lazy { importRtFunction("Kotlin_ObjCExport_convertUnitToRetained", false) }
    val Kotlin_ObjCExport_GetAssociatedObject by lazy { importRtFunction("Kotlin_ObjCExport_GetAssociatedObject", false) }
    val Kotlin_ObjCExport_AbstractMethodCalled by lazy { importRtFunction("Kotlin_ObjCExport_AbstractMethodCalled", false) }
    val Kotlin_ObjCExport_AbstractClassConstructorCalled by lazy { importRtFunction("Kotlin_ObjCExport_AbstractClassConstructorCalled", false) }
    val Kotlin_ObjCExport_RethrowExceptionAsNSError by lazy { importRtFunction("Kotlin_ObjCExport_RethrowExceptionAsNSError", false) }
    val Kotlin_ObjCExport_WrapExceptionToNSError by lazy { importRtFunction("Kotlin_ObjCExport_WrapExceptionToNSError", false) }
    val Kotlin_ObjCExport_NSErrorAsException by lazy { importRtFunction("Kotlin_ObjCExport_NSErrorAsException", true) }
    val Kotlin_ObjCExport_AllocInstanceWithAssociatedObject by lazy { importRtFunction("Kotlin_ObjCExport_AllocInstanceWithAssociatedObject", true) }
    val Kotlin_ObjCExport_createContinuationArgument by lazy { importRtFunction("Kotlin_ObjCExport_createContinuationArgument", true) }
    val Kotlin_ObjCExport_createUnitContinuationArgument by lazy { importRtFunction("Kotlin_ObjCExport_createUnitContinuationArgument", true) }
    val Kotlin_ObjCExport_resumeContinuation by lazy { importRtFunction("Kotlin_ObjCExport_resumeContinuation", false) }

    private val Kotlin_ObjCExport_NSIntegerTypeProvider by lazy { importRtFunction("Kotlin_ObjCExport_NSIntegerTypeProvider", false) }
    private val Kotlin_longTypeProvider by lazy { importRtFunction("Kotlin_longTypeProvider", false) }

    val Kotlin_mm_safePointFunctionPrologue by lazy { importRtFunction("Kotlin_mm_safePointFunctionPrologue", false) }
    val Kotlin_mm_safePointWhileLoopBody by lazy { importRtFunction("Kotlin_mm_safePointWhileLoopBody", false) }

    val Kotlin_processObjectInMark by lazy { importRtFunction("Kotlin_processObjectInMark", false) }
    val Kotlin_processArrayInMark by lazy { importRtFunction("Kotlin_processArrayInMark", false) }
    val Kotlin_processEmptyObjectInMark by lazy { importRtFunction("Kotlin_processEmptyObjectInMark", false) }

    val UpdateVolatileHeapRef by lazy { importRtFunction("UpdateVolatileHeapRef", false) }
    val CompareAndSetVolatileHeapRef by lazy { importRtFunction("CompareAndSetVolatileHeapRef", false) }
    val CompareAndSwapVolatileHeapRef by lazy { importRtFunction("CompareAndSwapVolatileHeapRef", true) }
    val GetAndSetVolatileHeapRef by lazy { importRtFunction("GetAndSetVolatileHeapRef", true) }

    // TODO: Consider implementing them directly in the code generator.
    val Kotlin_arrayGetElementAddress by lazy { importRtFunction("Kotlin_arrayGetElementAddress", false) }
    val Kotlin_intArrayGetElementAddress by lazy { importRtFunction("Kotlin_intArrayGetElementAddress", false) }
    val Kotlin_longArrayGetElementAddress by lazy { importRtFunction("Kotlin_longArrayGetElementAddress", false) }

    val usedFunctions = mutableListOf<LlvmCallable>()
    val usedGlobals = mutableListOf<LLVMValueRef>()
    val compilerUsedGlobals = mutableListOf<LLVMValueRef>()
    val irStaticInitializers = mutableListOf<IrStaticInitializer>()
    val otherStaticInitializers = mutableListOf<LlvmCallable>()
    val initializersGenerationState = InitializersGenerationState()
    val boxCacheGlobals = mutableMapOf<BoxCache, StaticData.Global>()

    val int1Type = LLVMInt1TypeInContext(llvmContext)!!
    val int8Type = LLVMInt8TypeInContext(llvmContext)!!
    val int16Type = LLVMInt16TypeInContext(llvmContext)!!
    val int32Type = LLVMInt32TypeInContext(llvmContext)!!
    val int64Type = LLVMInt64TypeInContext(llvmContext)!!
    val intptrType = LLVMIntPtrTypeInContext(llvmContext, runtime.targetData)!!
    val floatType = LLVMFloatTypeInContext(llvmContext)!!
    val doubleType = LLVMDoubleTypeInContext(llvmContext)!!
    val vector128Type = LLVMVectorType(floatType, 4)!!
    val voidType = LLVMVoidTypeInContext(llvmContext)!!
    val pointerType = runtime.pointerType

    fun structType(vararg types: LLVMTypeRef): LLVMTypeRef = structType(types.toList())

    fun struct(vararg elements: ConstValue, packed: Boolean = false) =
            Struct(structType(elements.map { it.llvmType }, packed), *elements)

    private fun structType(types: List<LLVMTypeRef>, packed: Boolean = false): LLVMTypeRef =
            LLVMStructTypeInContext(llvmContext, types.toCValues(), types.size, if (packed) 1 else 0)!!

    fun structTypeWithFlexibleArray(original: LLVMTypeRef, newSize: Int): LLVMTypeRef {
        assert(LLVMGetTypeKind(original) == LLVMTypeKind.LLVMStructTypeKind) { "not a struct" }
        val types = (0 until LLVMCountStructElementTypes(original)).mapTo(mutableListOf()) { LLVMStructGetTypeAtIndex(original, it) }
        val array = types.last()
        assert(LLVMGetTypeKind(array) == LLVMTypeKind.LLVMArrayTypeKind && LLVMGetArrayLength(array) == 0) { "not a flexible array" }
        types[types.lastIndex] = LLVMArrayType(LLVMGetElementType(array), newSize)
        return LLVMStructTypeInContext(llvmContext, types.toCValues(), types.size, LLVMIsPackedStruct(original))!!
    }

    fun constInt1(value: Boolean) = ConstInt1(this, value)
    fun constInt8(value: Byte) = ConstInt8(this, value)
    fun constUInt8(value: UByte) = ConstUInt8(this, value)
    fun constInt16(value: Short) = ConstInt16(this, value)
    fun constChar16(value: Char) = ConstChar16(this, value)
    fun constInt32(value: Int) = ConstInt32(this, value)
    fun constInt64(value: Long) = ConstInt64(this, value)
    fun constFloat32(value: Float) = ConstFloat32(this, value)
    fun constFloat64(value: Double) = ConstFloat64(this, value)

    fun int1(value: Boolean): LLVMValueRef = constInt1(value).llvm
    fun int8(value: Byte): LLVMValueRef = constInt8(value).llvm
    fun int16(value: Short): LLVMValueRef = constInt16(value).llvm
    fun char16(value: Char): LLVMValueRef = constChar16(value).llvm
    fun int32(value: Int): LLVMValueRef = constInt32(value).llvm
    fun int64(value: Long): LLVMValueRef = constInt64(value).llvm
    fun intptr(value: Int): LLVMValueRef = LLVMConstInt(intptrType, value.toLong(), 1)!!
    fun float32(value: Float): LLVMValueRef = constFloat32(value).llvm
    fun float64(value: Double): LLVMValueRef = constFloat64(value).llvm

    val kNull = LLVMConstNull(pointerType)!!
    val kImmInt32Zero by lazy { int32(0) }
    val kImmInt32One by lazy { int32(1) }
    val kTrue by lazy { int1(true) }
    val kFalse by lazy { int1(false) }

    val nullPointer = object : ConstPointer {
        override val llvm = kNull
    }

    /**
     * Marks the module with pointer authentication ABI version 0 for user space, as Clang does. Without the mark, the
     * module's object file has no ABI version, and libtool leaves it out of static libraries, including caches.
     */
    fun addPtrAuthAbiVersion() {
        val versions = node(llvmContext, node(llvmContext, int32(0), int1(false))!!)!!
        val key = "ptrauth.abi-version"
        // Use AppendUnique, as Clang does. The runtime bitcode comes from Clang, and the IR linker rejects a flag whose
        // behavior differs between modules. Modules with the same version end up with a single entry.
        LLVMAddModuleFlag(
                module, LLVMModuleFlagBehavior.LLVMModuleFlagBehaviorAppendUnique, key, key.length.toLong(), LLVMValueAsMetadata(versions)
        )
    }

    /**
     * Returns [pointer] signed as Clang signs it, with [key], [integerDiscriminator] and, if given, [addressDiscriminator].
     * Returns [pointer] unchanged when not compiling for arm64e, and for a null pointer, which Clang does not sign either.
     */
    fun signedPointer(
            pointer: ConstPointer, key: PtrAuthKey, integerDiscriminator: Int = 0, addressDiscriminator: ConstPointer? = null,
    ): ConstPointer =
            if (context.config.arm64e && LLVMIsNull(pointer.llvm) == 0) {
                val discriminator = int64(integerDiscriminator.toLong())
                constPointer(LLVMConstantPtrAuth(pointer.llvm, int32(key.value), discriminator, addressDiscriminator?.llvm ?: kNull)!!)
            } else {
                pointer
            }

    /**
     * How virtual calls authenticate the entries of vtables and itables, if they are signed, see
     * [ContextUtils.toKotlinVtableFunctionPointer].
     */
    val kotlinVtableFunctionPointerAuth: PtrAuthBundle? by lazy {
        if (context.config.arm64e) PtrAuthBundle(int32(PtrAuthKey.IA.value), int64(0)) else null
    }

    val memsetFunction = importMemset()

    val llvmTrap = llvmIntrinsic(
            "llvm.trap",
            functionType(voidType, false),
            "cold", "noreturn", "nounwind"
    )

    val llvmEhTypeidFor = llvmIntrinsic(
            "llvm.eh.typeid.for.p0",
            functionType(int32Type, false, pointerType),
            *listOfNotNull(
                    "nounwind",
            ).toTypedArray()
    )

    val llvmPtrAuthBlend by lazy {
        llvmIntrinsic("llvm.ptrauth.blend", functionType(int64Type, false, int64Type, int64Type), "nounwind")
    }

    val llvmPtrAuthSign by lazy {
        llvmIntrinsic("llvm.ptrauth.sign", functionType(int64Type, false, int64Type, int32Type, int64Type), "nounwind")
    }

    var tlsCount = 0

    val tlsKey by lazy {
        val global = LLVMAddGlobal(module, pointerType, "__KonanTlsKey")!!
        LLVMSetLinkage(global, LLVMLinkage.LLVMInternalLinkage)
        LLVMSetInitializer(global, kNull)
        global
    }

    private val personalityFunctionName = when (target) {
        KonanTarget.MINGW_X64 -> "__gxx_personality_seh0"
        else -> "__gxx_personality_v0"
    }

    val cxxStdTerminate = externalNativeRuntimeFunction(
            "_ZSt9terminatev", // mangled C++ 'std::terminate'
            returnType = LlvmRetType(voidType, isObjectType = false),
            functionAttributes = listOf(LlvmFunctionAttribute.NoUnwind)
    )

    val gxxPersonalityFunction = externalNativeRuntimeFunction(
            personalityFunctionName,
            returnType = LlvmRetType(int32Type, isObjectType = false),
            functionAttributes = listOf(LlvmFunctionAttribute.NoUnwind),
            isVararg = true
    )

    val cxaBeginCatchFunction = externalNativeRuntimeFunction(
            "__cxa_begin_catch",
            returnType = LlvmRetType(pointerType, isObjectType = false),
            functionAttributes = listOf(LlvmFunctionAttribute.NoUnwind),
            parameterTypes = listOf(LlvmParamType(pointerType))
    )

    val cxaEndCatchFunction = externalNativeRuntimeFunction(
            "__cxa_end_catch",
            returnType = LlvmRetType(voidType, isObjectType = false),
            functionAttributes = listOf(LlvmFunctionAttribute.NoUnwind)
    )

    private fun getSizeOfTypeInBits(type: LLVMTypeRef): Long {
        return LLVMSizeOfTypeInBits(runtime.targetData, type)
    }

    /**
     * Width of NSInteger in bits.
     */
    val nsIntegerTypeWidth: Long by lazy {
        getSizeOfTypeInBits(Kotlin_ObjCExport_NSIntegerTypeProvider.returnType)
    }

    /**
     * Width of C long type in bits.
     */
    val longTypeWidth: Long by lazy {
        getSizeOfTypeInBits(Kotlin_longTypeProvider.returnType)
    }
}

/**
 * Keys of arm64e pointer authentication, numbered as in LLVM.
 */
internal enum class PtrAuthKey(val value: Int) {
    IA(0),
    DA(2),
}

class IrStaticInitializer(val konanLibrary: KotlinLibrary?, val runtimeInitializer: RuntimeInitializer)

/**
 * Function of the [CodeGeneratorVisitor.kInitFuncType] type (aka `Initializer` in `Runtime.h`).
 */
@JvmInline
value class RuntimeInitializer(val llvmCallable: LlvmCallable)

context(llvm: CodegenLlvmHelpers)
internal fun Boolean.toLlvmConstInt32(): ConstInt32 =
        llvm.constInt32(if (this) 1 else 0)

context(llvm: CodegenLlvmHelpers)
internal fun Int.toLlvmConstInt32(): ConstInt32 =
        llvm.constInt32(this)

context(llvm: CodegenLlvmHelpers)
internal fun UByte.toLlvmConstUInt8(): ConstUInt8 =
        llvm.constUInt8(this)

context(llvm: CodegenLlvmHelpers)
internal fun String?.toCStringLiteral(): ConstPointer =
        if (this != null) llvm.staticData.cStringLiteral(this) else llvm.nullPointer
