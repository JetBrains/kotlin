/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.attributes.Attribute
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType

/**
 * Tells apart the variants of [KotlinWebPlatformType.sharedNpmProjectElementsConfigurationName].
 * They share one usage, so consumers request one of them in an artifact view.
 */
internal object SharedNpmProjectArtifactAttribute {
    val attribute: Attribute<String> = Attribute.of("org.jetbrains.kotlin.sharedNpmProject.artifact", String::class.java)

    /** `package-lock.json`, with the dependency on the `npm install` task. */
    const val PACKAGE_LOCK = "packageLock"

    /** The shared npm project directory, without the dependency on the `npm install` task. */
    const val DIRECTORY_LOCATION = "directoryLocation"
}
