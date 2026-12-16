/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

/**
 * The key of the JUnit resource lock which all Lincheck test classes must hold, via `@ResourceLock(LINCHECK_RESOURCE_LOCK)`.
 *
 * Lincheck's class transformation uses global caches which aren't thread-safe, so concurrent Lincheck runs in the same JVM can fail with
 * a `ConcurrentModificationException` during class loading. The lock is exclusive, so Lincheck test classes don't run concurrently with
 * each other, and the test methods of a class holding it run one after another.
 */
const val LINCHECK_RESOURCE_LOCK: String = "Lincheck"
