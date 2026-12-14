/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.io

/** The driver of a grouped batch of box tests reports the results of the tests with it, see `GroupedTestsResultProtocol`. */
public fun println(message: Any?) {
    js("console.log(String(message))")
}
