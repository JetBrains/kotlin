/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

/** Target-specific decisions for LLVM code generation. The defaults suit most platforms with a known architecture. */
open class TargetAbi {
    enum class IntegerType { Boolean, Byte, UByte, Short, UShort, Char, Int, UInt, Long, ULong }
    enum class Extension { SIGNEXT, ZEROEXT, NONE }
    enum class Vector128Representation { FLOAT32X4, INT128 }
    enum class ExceptionModel { ITANIUM, MICROSOFT }

    /** How the caller extends integer arguments and the callee extends integer results to a full register. */
    open fun integerExtension(type: IntegerType, default: Extension): Extension = default

    /**
     * The LLVM type used to pass and return Kotlin Vector128 values, including calls to the runtime and C bridges.
     * Use [Vector128Representation.INT128] when Clang lowers a 16-byte vector to a single integer, as on RV64GC.
     */
    open val vector128Representation: Vector128Representation get() = Vector128Representation.FLOAT32X4

    /**
     * How Kotlin code catches exceptions thrown by the C++ runtime. It must match the C++ ABI Clang uses for the SDK's triple.
     * Use [ExceptionModel.MICROSOFT] for `*-windows-msvc`, where the C runtime calls each handler as a separate function.
     */
    open val exceptionModel: ExceptionModel get() = ExceptionModel.ITANIUM
}
