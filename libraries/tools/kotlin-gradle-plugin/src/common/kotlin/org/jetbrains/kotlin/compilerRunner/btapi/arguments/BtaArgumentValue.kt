/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.arguments

import java.io.Serializable
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Serializable form of a Build Tools API compiler argument value.
 *
 * BTA argument values may contain types that are not [Serializable] (e.g. [Path]),
 * so they are converted into this form to be passed into Gradle workers.
 */
internal sealed interface BtaArgumentValue : Serializable {
    fun decode(): Any?

    /** `null`, [Boolean], [Int], [String] or a BTA enum value. */
    data class Plain(val value: Serializable?) : BtaArgumentValue {
        override fun decode(): Any? = value
    }

    data class PathValue(val path: String) : BtaArgumentValue {
        override fun decode(): Path = Paths.get(path)
    }

    data class StringArrayValue(val values: List<String>) : BtaArgumentValue {
        override fun decode(): Array<String> = values.toTypedArray()
    }

    data class ListValue(val values: List<BtaArgumentValue>) : BtaArgumentValue {
        override fun decode(): List<Any?> = values.map { it.decode() }
    }

    companion object {
        fun encode(value: Any?): BtaArgumentValue = when (value) {
            null -> Plain(null)
            is Boolean, is Int, is String, is Enum<*> -> Plain(value as Serializable)
            is Path -> PathValue(value.toString())
            is Array<*> -> StringArrayValue(
                value.map {
                    it as? String ?: throw IllegalArgumentException("Unsupported Build Tools API array argument element: $it")
                }
            )
            is List<*> -> ListValue(value.map { encode(it) })
            else -> throw IllegalArgumentException(
                "Unsupported Build Tools API compiler argument value type: ${value.javaClass.name}"
            )
        }
    }
}

/**
 * Check if the value carries no information.
 *
 * Returns `true` on `null`, `false` or an empty collection.
 */
internal val BtaArgumentValue.isEmptyValue: Boolean
    get() = when (this) {
        is BtaArgumentValue.Plain -> value == null || value == false
        is BtaArgumentValue.PathValue -> false
        is BtaArgumentValue.StringArrayValue -> values.isEmpty()
        is BtaArgumentValue.ListValue -> values.isEmpty()
    }
