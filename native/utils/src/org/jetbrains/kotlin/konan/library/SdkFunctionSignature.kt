/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.library

import org.jetbrains.kotlin.io.propertyList
import org.jetbrains.kotlin.library.KotlinLibrary

/**
 * The SDK contract is part of the KLIB manifest so tools can discover requirements without linking IR.
 * Include the return type because a Kotlin function's ordinary link signature can omit it.
 */
data class SdkFunctionSignature(
    val name: String,
    val parameterTypes: List<String>,
    val returnType: String,
) {
    init {
        require(name.matches(qualifiedName)) { "Invalid SDK function name '$name'." }
        for (type in parameterTypes + returnType) {
            require(type.removeSuffix("?").matches(qualifiedName)) { "Invalid SDK function type '$type'." }
        }
    }

    override fun toString(): String = "$name(${parameterTypes.joinToString(",")}):$returnType"

    companion object {
        private val qualifiedName = Regex("[A-Za-z_][A-Za-z_0-9]*(?:\\.[A-Za-z_][A-Za-z_0-9]*)*")

        fun parse(text: String): SdkFunctionSignature {
            val name = text.substringBefore('(')
            val parameters = text.substringAfter('(').substringBefore("):")
            val signature = SdkFunctionSignature(
                name,
                if (parameters.isEmpty()) emptyList() else parameters.split(','),
                text.substringAfter("):"),
            )
            require(signature.toString() == text) { "Invalid SDK function signature '$text'." }
            return signature
        }
    }
}

/** Generate suggestions only. A build must never pick up unreviewed placeholders automatically. */
fun generateSdkBindingsTemplate(libraries: Collection<KotlinLibrary>): String {
    fun signatures(key: String) = libraries.flatMap { it.manifestProperties.propertyList(key) }.toSet()
    val missing = signatures(KLIB_PROPERTY_SDK_REQUIREMENTS) - signatures(KLIB_PROPERTY_SDK_PROVIDERS)
    if (missing.isEmpty()) return "// All SDK requirements have providers.\n"

    return buildString {
        // Without a package, the functions can use types from the root package.
        appendLine("@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)")
        val names = mutableSetOf<String>()
        for (text in missing.sorted()) {
            val signature = SdkFunctionSignature.parse(text)
            val base = "provide_" + signature.name.substringAfterLast('.')
            var name = base
            var suffix = 0
            while (!names.add(name)) name = "${base}_${++suffix}"
            val parameters = signature.parameterTypes.mapIndexed { index, type -> "arg$index: ${type.quoteKeywords()}" }
            appendLine()
            appendLine("@kotlin.native.ProvidesSdkFunction(\"${signature.name}\")")
            appendLine("public fun $name(${parameters.joinToString()}): ${signature.returnType.quoteKeywords()} =")
            appendLine("    TODO(\"Implement ${signature.name}\")")
        }
    }
}

private val keywords = setOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object",
    "package", "return", "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while",
)

private fun String.quoteKeywords(): String = Regex("\\w+").replace(this) { if (it.value in keywords) "`${it.value}`" else it.value }
