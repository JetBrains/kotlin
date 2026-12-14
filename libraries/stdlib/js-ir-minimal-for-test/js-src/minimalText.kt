/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.text

public fun String.substring(startIndex: Int): String = asDynamic().substring(startIndex)
public fun String.substring(startIndex: Int, endIndex: Int): String = asDynamic().substring(startIndex, endIndex)

/** The driver of a grouped batch of box tests escapes the messages of the tests with it, see `GroupedTestsResultProtocol`. */
public fun String.replace(oldValue: String, newValue: String): String = asDynamic().split(oldValue).join(newValue)
