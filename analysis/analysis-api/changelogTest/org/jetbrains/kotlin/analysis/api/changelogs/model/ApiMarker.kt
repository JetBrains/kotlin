/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

/**
 * A marker annotation the changelogs track, by the qualifier it gets in a line.
 * The audience markers say who the declaration is for; dropping the last of them makes the declaration public.
 */
internal enum class ApiMarker(val qualifier: String, val isAudience: Boolean) {
    EXPERIMENTAL("experimental", isAudience = false),
    NON_PUBLIC("non-public", isAudience = true),
    IDE_ONLY("IDE-only", isAudience = true),
    PLATFORM("platform", isAudience = true),
}
