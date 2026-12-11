/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen.state

import org.jetbrains.kotlin.name.FqNameUnsafe
import java.security.MessageDigest
import java.util.*

const val NOT_INLINE_CLASS_PARAMETER_PLACEHOLDER = "_"

sealed interface InfoForMangling {
    fun appendInto(b: StringBuilder, skipNonValue: Boolean)

    class Regular(
        val fqName: FqNameUnsafe,
        val isValue: Boolean,
        val isNullable: Boolean
    ) : InfoForMangling {
        override fun appendInto(b: StringBuilder, skipNonValue: Boolean) {
            if (isValue || !skipNonValue) {
                b.append('L')
                b.append(fqName)
                if (isNullable) b.append('?')
                b.append(';')
            } else {
                b.append(NOT_INLINE_CLASS_PARAMETER_PLACEHOLDER)
            }
        }
    }

    class Union(val elements: List<Regular>) : InfoForMangling {
        override fun appendInto(b: StringBuilder, skipNonValue: Boolean) {
            b.append('U')
            b.append(elements.size)
            elements.first().appendInto(b, skipNonValue = false)
            elements.drop(1).sortedBy { it.fqName.asString() }.forEach { it.appendInto(b, skipNonValue = false) }
        }
    }
}

fun collectFunctionSignatureForManglingSuffix(
    useOldManglingRules: Boolean,
    requiresFunctionNameManglingForParameterTypes: Boolean,
    fqNamesForMangling: List<InfoForMangling?>,
    returnTypeInfo: InfoForMangling?,
): String? {
    fun getSignatureElementForMangling(info: InfoForMangling?): String = buildString {
        info?.appendInto(this, skipNonValue = !useOldManglingRules)
    }

    fun collectSignatureForMangling(): String = buildString {
        fqNamesForMangling.forEachIndexed { i, info ->
            if (i != 0 && useOldManglingRules) append(", ")
            info?.appendInto(this, skipNonValue = !useOldManglingRules)
        }
    }

    if (useOldManglingRules) {
        if (requiresFunctionNameManglingForParameterTypes) {
            return collectSignatureForMangling()
        }

        // If a class member function returns inline class value, mangle its name.
        // NB here function can be a suspend function JVM view with return type replaced with 'Any',
        // should unwrap it and take original return type instead.
        if (returnTypeInfo != null) {
            return ":" + getSignatureElementForMangling(returnTypeInfo)
        }
    } else {
        // If a function accepts inline class parameters, mangle its name.
        if (requiresFunctionNameManglingForParameterTypes || returnTypeInfo != null) {
            // If a class member function returns inline class value, mangle its name.
            // NB here function can be a suspend function JVM view with return type replaced with 'Any',
            // should unwrap it and take original return type instead.
            val signature = collectSignatureForMangling() +
                    if (returnTypeInfo != null)
                        ":" + getSignatureElementForMangling(returnTypeInfo)
                    else ""
            return signature
        }
    }
    return null
}

fun md5base64(signatureForMangling: String): String {
    val d = MessageDigest.getInstance("MD5").digest(signatureForMangling.toByteArray()).copyOfRange(0, 5)
    // base64 URL encoder without padding uses exactly the characters allowed in both JVM bytecode and Dalvik bytecode names
    return Base64.getUrlEncoder().withoutPadding().encodeToString(d)
}
