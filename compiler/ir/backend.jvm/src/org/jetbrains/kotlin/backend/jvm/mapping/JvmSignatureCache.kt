/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.mapping

import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.codegen.signature.JvmSignatureWriter
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isArray
import org.jetbrains.kotlin.ir.util.getArrayElementType
import org.jetbrains.kotlin.ir.util.isTopLevelDeclaration
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode
import org.jetbrains.kotlin.resolve.jvm.jvmSignature.JvmMethodSignature
import org.jetbrains.org.objectweb.asm.Type
import java.util.concurrent.ConcurrentHashMap

/**
 * The class that has to be mentioned in the `InnerClasses` attribute of a class file where this type is materialized:
 * the class of the type, or the class of the innermost element type if it's an array.
 */
fun IrType.classForInnerClassInfo(irBuiltIns: IrBuiltIns): IrClass? {
    var type = this
    while (type.isArray()) {
        type = type.getArrayElementType(irBuiltIns)
    }
    return type.classOrNull?.owner
}

/**
 * Caches the signatures that are mapped many times for the same function during code generation, when IR is not transformed anymore.
 *
 * Mapping of a signature has a side effect: the type mapper of the class being generated records the classes mentioned in the signature
 * to write the `InnerClasses` attribute of that class. To make a cached signature usable in any class, the classes that would be recorded
 * are stored together with it in [Signature.innerClasses], and the user of the cache has to record them for the class it generates.
 */
class JvmSignatureCache(private val context: JvmBackendContext) {
    class Signature<out T>(
        val value: T,
        /**
         * The classes that are recorded for `InnerClasses` when the signature is mapped, in the order of recording.
         * Top-level classes are omitted, because they don't get into `InnerClasses`.
         */
        val innerClasses: List<IrClass>,
    )

    /**
     * A signature mapper that records the classes mentioned in the signatures it maps into its own list.
     * A new one is created for each signature, so that signatures can be mapped in different threads at the same time.
     */
    private class RecordingSignatureMapper(context: JvmBackendContext) {
        val innerClasses = ArrayList<IrClass>()

        private val typeMapper = object : IrTypeMapper(context) {
            override fun mapType(type: IrType, mode: TypeMappingMode, sw: JvmSignatureWriter?, materialized: Boolean): Type {
                if (materialized) {
                    val irClass = type.classForInnerClassInfo(context.irBuiltIns)
                    if (irClass != null && !irClass.isTopLevelDeclaration) {
                        innerClasses.add(irClass)
                    }
                }
                return super.mapType(type, mode, sw, materialized)
            }
        }

        val methodSignatureMapper = MethodSignatureMapper(context, typeMapper)
    }

    private val callableMethods = ConcurrentHashMap<IrSimpleFunction, Signature<IrCallableMethod>>()
    private val fakeOverrideSignatures = ConcurrentHashMap<IrFunction, Signature<JvmMethodSignature>>()

    /**
     * Same as [MethodSignatureMapper.mapToCallableMethod] for a call that is neither a super call nor a call from a bridge:
     * the result for such a call depends only on the callee.
     */
    fun mapToCallableMethod(expression: IrCall, caller: IrFunction?): Signature<IrCallableMethod> {
        return callableMethods.getOrPut(expression.symbol.owner) {
            recordingInnerClasses { it.mapToCallableMethod(expression, caller) }
        }
    }

    /**
     * Same as [MethodSignatureMapper.mapFakeOverrideSignatureSkipGeneric].
     */
    fun mapFakeOverrideSignatureSkipGeneric(function: IrFunction): Signature<JvmMethodSignature> =
        fakeOverrideSignatures.getOrPut(function) {
            recordingInnerClasses { it.mapFakeOverrideSignatureSkipGeneric(function) }
        }

    private inline fun <T> recordingInnerClasses(map: (MethodSignatureMapper) -> T): Signature<T> {
        val mapper = RecordingSignatureMapper(context)
        val value = map(mapper.methodSignatureMapper)
        return Signature(value, mapper.innerClasses.ifEmpty { emptyList() })
    }
}
