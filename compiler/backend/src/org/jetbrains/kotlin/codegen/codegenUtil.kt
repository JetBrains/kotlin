/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen

import org.jetbrains.kotlin.codegen.inline.ReificationArgument
import org.jetbrains.kotlin.codegen.inline.ReifiedTypeInliner
import org.jetbrains.kotlin.codegen.inline.ReifiedTypeParametersUsages
import org.jetbrains.kotlin.codegen.intrinsics.IntrinsicMethods
import org.jetbrains.kotlin.codegen.intrinsics.TypeIntrinsics
import org.jetbrains.kotlin.codegen.state.JvmBackendConfig
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.arguments
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.org.objectweb.asm.AnnotationVisitor
import org.jetbrains.org.objectweb.asm.Label
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.commons.InstructionAdapter
import org.jetbrains.org.objectweb.asm.tree.LabelNode

fun generateIsCheck(v: InstructionAdapter, type: IrType, asmType: Type) {
    if (type.isNullable()) {
        val nonNull = Label()
        val end = Label()

        with(v) {
            dup()
            ifnonnull(nonNull)
            pop()
            iconst(1)
            goTo(end)
            mark(nonNull)
            TypeIntrinsics.instanceOf(this, type, asmType)
            mark(end)
        }
    } else {
        TypeIntrinsics.instanceOf(v, type, asmType)
    }
}

fun ReifiedTypeInliner.IntrinsicsSupport.generateAsCast(v: InstructionAdapter, type: IrType, asmType: Type, isSafe: Boolean) {
    if (!isSafe) {
        if (!type.isNullable()) {
            generateNullCheckForNonSafeAs(v, type, asmType)
        }
    } else {
        with(v) {
            dup()
            TypeIntrinsics.instanceOf(v, type, asmType)
            val ok = Label()
            ifne(ok)
            pop()
            aconst(null)
            mark(ok)
        }
    }

    TypeIntrinsics.checkcast(v, type, asmType, isSafe)
}

private fun ReifiedTypeInliner.IntrinsicsSupport.generateNullCheckForNonSafeAs(v: InstructionAdapter, type: IrType, asmType: Type) {
    with(v) {
        dup()
        if (config.shouldUseOptimizedNullCastMessages(type, isInInlineScope)) {
            aconst(asmType)
            invokestatic(IntrinsicMethods.INTRINSICS_CLASS_NAME, "checkNotNullInCast", "(Ljava/lang/Object;Ljava/lang/Class;)V", false)
        } else {
            val message = "null cannot be cast to non-null type " + type.render()
            if (config.unifiedNullChecks) {
                aconst(message)
                invokestatic(IntrinsicMethods.INTRINSICS_CLASS_NAME, "checkNotNull", "(Ljava/lang/Object;Ljava/lang/String;)V", false)
            } else {
                val nonnull = Label()
                ifnonnull(nonnull)
                AsmUtil.genThrow(v, "kotlin/TypeCastException", message)
                mark(nonnull)
            }
        }
    }
}

fun JvmBackendConfig.shouldUseOptimizedNullCastMessages(type: IrType, inInlineScope: Boolean): Boolean =
    isOptimizedNullCastMessagesEnabled(inInlineScope) &&
            // Keep more detailed messages for types with generic arguments and type-parameter-based types.
            type is IrSimpleType && type.classifierOrNull is IrClassSymbol && type.arguments.isEmpty()

class JvmKotlinType(val type: Type, val irType: IrType? = null)

fun FqName.topLevelClassInternalName() = JvmClassName.internalNameByClassId(ClassId(parent(), shortName()))
fun FqName.topLevelClassAsmType(): Type = Type.getObjectType(topLevelClassInternalName())

fun IrTypeSystemContext.extractReificationArgument(initialType: IrType): Pair<IrTypeParameter, ReificationArgument>? {
    var type = initialType
    var arrayDepth = 0
    // JvmIrTypeSystemContext.isMarkedNullable also handles flexible types.
    val isNullable = type.isMarkedNullable()
    while (type.isArray() || type.isNullableArray()) {
        arrayDepth++
        // TODO: warn that nullability info on argument will be lost?
        val argument = type.arguments?.singleOrNull()
        type = (argument as? IrTypeProjection)?.type ?: return null
    }

    val typeParameter = type.classifierOrNull as? IrTypeParameterSymbol ?: return null
    if (!typeParameter.owner.isReified) return null
    return Pair(typeParameter.owner, ReificationArgument(typeParameter.owner.name.asString(), isNullable, arrayDepth))
}

fun extractUsedReifiedParameters(type: IrType): ReifiedTypeParametersUsages =
    ReifiedTypeParametersUsages().apply {
        fun IrType.visit() {
            val typeParameter = classifierOrNull as? IrTypeParameterSymbol
            if (typeParameter == null) {
                for (argument in arguments.orEmpty()) {
                    (argument as? IrTypeProjection)?.type?.visit()
                }
            } else if (typeParameter.owner.isReified) {
                addUsedReifiedParameter(typeParameter.owner.name.asString())
            }
        }

        type.visit()
    }

internal fun LabelNode.linkWithLabel(): LabelNode {
    // Remember labelNode in label and vise versa.
    // Before ASM 8 there was JB patch in MethodNode that makes such linking in constructor of LabelNode.
    //
    // protected LabelNode getLabelNode(final Label label) {
    //    if (!(label.info instanceof LabelNode)) {
    //      //label.info = new LabelNode(label); //[JB: needed for Coverage agent]
    //      label.info = new LabelNode(); //ASM 8
    //    }
    //    return (LabelNode) label.info;
    //  }
    if (label.info == null) {
        label.info = this
    }
    return this
}

fun linkedLabel(): Label = LabelNode().linkWithLabel().label

// Strings in constant pool contain at most 2^16-1 = 65535 bytes.
const val STRING_UTF8_ENCODING_BYTE_LIMIT: Int = 65535

//Each CHAR could be encoded maximum in 3 bytes
fun String.isDefinitelyFitEncodingLimit() = length <= STRING_UTF8_ENCODING_BYTE_LIMIT / 3

fun splitStringConstant(value: String): List<String> {
    return if (value.isDefinitelyFitEncodingLimit()) {
        listOf(value)
    } else {
        val result = arrayListOf<String>()

        // Split strings into parts, each of which satisfies JVM class file constant pool constraints.
        // Note that even if we split surrogate pairs between parts, they will be joined on concatenation.
        var accumulatedSize = 0
        var charOffsetInString = 0
        var lastStringBeginning = 0
        val length = value.length
        while (charOffsetInString < length) {
            val charCode = value[charOffsetInString].code
            val encodedCharSize = when {
                charCode in 1..127 -> 1
                charCode <= 2047 -> 2
                else -> 3
            }
            if (accumulatedSize + encodedCharSize > STRING_UTF8_ENCODING_BYTE_LIMIT) {
                result.add(value.substring(lastStringBeginning, charOffsetInString))
                lastStringBeginning = charOffsetInString
                accumulatedSize = 0
            }
            accumulatedSize += encodedCharSize
            ++charOffsetInString
        }
        result.add(value.substring(lastStringBeginning, charOffsetInString))

        result
    }
}

fun AnnotationVisitor.visitWithSplitting(name: String?, value: String) {
    val av = visitArray(name)
    for (part in splitStringConstant(value)) {
        av.visit(null, part)
    }
    av.visitEnd()
}

fun String.encodedUTF8Size(): Int {
    var result = 0
    for (char in this) {
        val charCode = char.code
        when {
            charCode in 1..127 -> result++
            charCode <= 2047 -> result += 2
            else -> result += 3
        }
    }
    return result
}
