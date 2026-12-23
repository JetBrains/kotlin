/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.platform.declarations

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.serviceOrNull
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.analysis.api.compile.KaJvmForeignValueDescriptor
import org.jetbrains.kotlin.analysis.api.platform.KotlinOptionalPlatformComponent
import org.jetbrains.kotlin.psi.KtCodeFragment

/**
 * Contributor for external values injected into the [KtCodeFragment].
 *
 * A *foreign value* is a value of arbitrary type injected into a local scope of a code fragment:
 * - During code analysis, it behaves like a regular local variable with a given Java type (flexible if non-primitive).
 * - During compilation (through [org.jetbrains.kotlin.analysis.api.components.KaCompilerFacility]),
 *   it is submitted as an external parameter to the facade method of a code fragment.
 * - On runtime, the caller must explicitly pass the instance of an appropriate type to the facade method. To understand the order,
 *   the call site should check [org.jetbrains.kotlin.analysis.api.components.KaCompilationResult.Success.capturedValues].
 */
@KaPlatformInterface
public interface KotlinForeignValueProviderService : KotlinOptionalPlatformComponent {
    /**
     * Returns the ordered map of foreign values in the format: `mapOf(name to descriptor)`,
     * where `name` is an allowed Kotlin identifier name, and `descriptor` is a [KaJvmForeignValueDescriptor] providing the value type.
     */
    public fun getForeignValueDescriptors(codeFragment: KtCodeFragment): Map<String, KaJvmForeignValueDescriptor> {
        @Suppress("DEPRECATION")
        return getForeignValues(codeFragment).mapValues { SignatureForeignValueDescriptor(typeSignature = it.value) }
    }

    /**
     * Returns the ordered map of foreign values in the format: `mapOf(name to signature)`,
     * where `name` is an allowed Kotlin identifier name, and `signature` is a JVM field signature
     * (see https://docs.oracle.com/javase/specs/jvms/se24/html/jvms-4.html#jvms-4.7.9.1),
     * or a field descriptor (https://docs.oracle.com/javase/specs/jvms/se24/html/jvms-4.html#jvms-4.3.2).
     */
    @Deprecated(
        message = "Override 'getForeignValueDescriptors()' instead.",
        replaceWith = ReplaceWith("getForeignValueDescriptors(codeFragment)"),
    )
    public fun getForeignValues(codeFragment: KtCodeFragment): Map<String, String> = emptyMap()

    @KaPlatformInterface
    public companion object {
        public fun getInstance(): KotlinForeignValueProviderService? = ApplicationManager.getApplication().serviceOrNull()
    }
}

private data class SignatureForeignValueDescriptor(override val typeSignature: String) : KaJvmForeignValueDescriptor
