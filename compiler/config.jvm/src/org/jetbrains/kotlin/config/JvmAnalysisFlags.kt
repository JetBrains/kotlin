/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config

import org.jetbrains.kotlin.load.java.JavaTypeEnhancementState
import kotlin.reflect.KProperty

object JvmAnalysisFlags {
    @JvmStatic
    val strictMetadataVersionSemantics: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val javaTypeEnhancementState: AnalysisFlag<JavaTypeEnhancementState?> by Delegates.JavaTypeEnhancementStateNullByDefault

    @JvmStatic
    val jvmDefaultMode: AnalysisFlag<JvmDefaultMode?> by Delegates.JvmDefaultModeNullByDefault

    @JvmStatic
    val valhallaValueClasses: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val inheritMultifileParts: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val sanitizeParentheses: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val suppressMissingBuiltinsError: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val enableJvmPreview: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val outputBuiltinsMetadata: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    @JvmStatic
    val implicitJvmExposeBoxed: AnalysisFlag<Boolean> by AnalysisFlag.Delegates.Boolean

    private object Delegates {
        object JavaTypeEnhancementStateNullByDefault {
            operator fun provideDelegate(instance: Any?, property: KProperty<*>): AnalysisFlag.Delegate<JavaTypeEnhancementState?> =
                AnalysisFlag.Delegate(property.name, null)
        }

        object JvmDefaultModeNullByDefault {
            operator fun provideDelegate(instance: Any?, property: KProperty<*>): AnalysisFlag.Delegate<JvmDefaultMode?> =
                AnalysisFlag.Delegate(property.name, null)
        }
    }
}
