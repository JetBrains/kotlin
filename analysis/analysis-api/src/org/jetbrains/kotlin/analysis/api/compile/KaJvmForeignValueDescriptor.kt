/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.compile

import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.analysis.api.KaSpi

/**
 * Descriptor for the JVM-targeted foreign value.
 *
 * The foreign value provider (`KotlinForeignValueProviderService`) can implement this interface to carry its own data.
 * The Analysis API passes the same instance to [KaCodeFragmentCapturedValue.ForeignValue.descriptor].
 * The instance is kept for as long as the code fragment analysis is cached.
 */
@KaSpi
@KaPlatformInterface
public interface KaJvmForeignValueDescriptor {
    /**
     * The JVM field signature (see https://docs.oracle.com/javase/specs/jvms/se24/html/jvms-4.html#jvms-4.7.9.1) of the represented value,
     * or the field descriptor for it (https://docs.oracle.com/javase/specs/jvms/se24/html/jvms-4.html#jvms-4.3.2).
     */
    public val typeSignature: String
}
