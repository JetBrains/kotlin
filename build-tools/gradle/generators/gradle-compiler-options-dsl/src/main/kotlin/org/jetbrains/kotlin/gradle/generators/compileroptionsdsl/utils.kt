/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import org.jetbrains.kotlin.arguments.dsl.base.KotlinReleaseVersion
import org.jetbrains.kotlin.arguments.dsl.types.KotlinVersion

internal fun latestStableKotlinVersion(): KotlinVersion =
    KotlinVersion.entries.last { it.releaseVersionsMetadata.stabilizedVersion != null }

internal fun KotlinReleaseVersion?.isReachedBy(release: KotlinReleaseVersion): Boolean = this != null && this <= release
