/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.compile

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

/**
 * A value which a compiled code fragment captures from its context, such as a local variable, a receiver, or the containing class.
 *
 * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
 */
@KaExperimentalApi
public sealed class KaCodeFragmentCapturedValue(
    public val name: String,
    public val isMutated: Boolean,
    public val isCrossingInlineBounds: Boolean,
    public val depthRelativeToCurrentFrame: Int
) {
    public open val displayText: String
        get() = name

    override fun toString(): String {
        return this::class.simpleName + "[name: " + name + "; isMutated: " + isMutated + "; displayText: " + displayText + "]"
    }

    /** Represents a local variable or a parameter. */
    @KaExperimentalApi
    public class Local @KaImplementationDetail public constructor(
        name: Name,
        isMutated: Boolean,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue(name.asString(), isMutated, isCrossingInlineBounds, depthRelativeToCurrentFrame)

    /** Represents a delegated local variable (`val local by...`). */
    @KaExperimentalApi
    public class LocalDelegate @KaImplementationDetail public constructor(
        name: Name,
        isMutated: Boolean,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue(name.asString(), isMutated, isCrossingInlineBounds, depthRelativeToCurrentFrame) {
        override val displayText: String
            get() = $$"$$name$delegate"
    }

    /** Represents a backing field (a `field` variable inside a property accessor). */
    @KaExperimentalApi
    public class BackingField @KaImplementationDetail public constructor(
        name: Name,
        isMutated: Boolean,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue(name.asString(), isMutated, isCrossingInlineBounds, depthRelativeToCurrentFrame) {
        override val displayText: String
            get() = "field"
    }

    /** Represents a captured outer class. */
    @KaExperimentalApi
    public class ContainingClass @KaImplementationDetail public constructor(
        private val classId: ClassId,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue("<this>", isMutated = false, isCrossingInlineBounds, depthRelativeToCurrentFrame) {
        override val displayText: String
            get() {
                val simpleName = classId.shortClassName
                return if (simpleName.isSpecial) "this" else "this@" + simpleName.asString()
            }
    }

    /** Represents a captured super class (`super.foo()`). */
    @KaExperimentalApi
    public class SuperClass @KaImplementationDetail public constructor(
        private val classId: ClassId,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue("<super>", isMutated = false, isCrossingInlineBounds, depthRelativeToCurrentFrame) {
        override val displayText: String
            get() = "super@" + classId.shortClassName.asString()
    }

    /** Represents an extension receiver. */
    @KaExperimentalApi
    public class ExtensionReceiver @KaImplementationDetail public constructor(
        labelName: String,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue(labelName, isMutated = false, isCrossingInlineBounds, depthRelativeToCurrentFrame) {
        override val displayText: String
            get() = "this@$name"
    }

    /** Represents a context receiver. */
    @KaExperimentalApi
    public class ContextReceiver @KaImplementationDetail public constructor(
        public val index: Int,
        labelName: Name,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue(labelName.asString(), isMutated = false, isCrossingInlineBounds, depthRelativeToCurrentFrame) {
        override val displayText: String
            get() = "this@$name"
    }

    /** Represents an externally provided value. */
    @KaExperimentalApi
    public class ForeignValue @KaImplementationDetail @KaPlatformInterface public constructor(
        name: Name,
        /** The descriptor that the foreign value provider gave for this value. */
        @property:KaPlatformInterface
        public val descriptor: KaJvmForeignValueDescriptor,
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue(name.asString(), isMutated = false, isCrossingInlineBounds, depthRelativeToCurrentFrame)

    /** Represents a `coroutineContext` call. */
    @KaExperimentalApi
    public class CoroutineContext @KaImplementationDetail public constructor(
        isCrossingInlineBounds: Boolean,
        depthRelativeToCurrentFrame: Int
    ) : KaCodeFragmentCapturedValue("coroutineContext", isMutated = false, isCrossingInlineBounds, depthRelativeToCurrentFrame)
}
