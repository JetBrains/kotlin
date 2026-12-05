/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.kotlinExtension
import org.jetbrains.kotlin.gradle.plugin.kotlinToolingVersion
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.BaseModel
import org.jetbrains.kotlin.importmodels.proto.Version
import org.jetbrains.kotlin.importmodels.proto.baseModel
import org.jetbrains.kotlin.importmodels.proto.version
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion

internal fun Project.baseImportModel(): BaseModel = baseModel {
    id = KotlinImportModelIds.BASE
    pluginVersion = kotlinToolingVersion.toImportModelVersion()
    capabilities += appliedImportModelCapabilities()
}

// The strict accessor: the producer exists only on projects with a Kotlin plugin applied,
// so a missing `kotlin` extension is a broken state that serveRequest answers with INTERNAL_ERROR
private fun Project.appliedImportModelCapabilities(): List<BaseModel.Capability> = when (kotlinExtension) {
    is KotlinJvmProjectExtension -> listOf(BaseModel.Capability.CAPABILITY_KOTLIN_JVM)
    else -> emptyList()
}.sorted()

internal fun KotlinToolingVersion.toImportModelVersion(): Version = version {
    major = this@toImportModelVersion.major
    minor = this@toImportModelVersion.minor
    patch = this@toImportModelVersion.patch
    this@toImportModelVersion.classifier?.let { classifier = it }
}
