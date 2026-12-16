/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.coroutines.jvm.internal

// Copy of the stdlib function added in 2.1.21. The embedded kotlinx-serialization calls it, but Gradle 8.14 bundles stdlib 2.0.21.
@PublishedApi
@Suppress("UNUSED_PARAMETER", "unused")
internal fun nullOutSpilledVariable(value: Any?): Any? = null
