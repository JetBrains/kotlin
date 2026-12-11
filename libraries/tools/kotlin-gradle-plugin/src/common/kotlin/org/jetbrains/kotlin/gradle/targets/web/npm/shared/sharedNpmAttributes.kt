/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.model.ObjectFactory
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetAttribute
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.utils.named

private const val NPM_DEPENDENCIES_REPORT_USAGE = "kotlinNpmDependenciesReport"

private const val SHARED_NPM_PROJECT_USAGE = "kotlinSharedNpmProject"

/**
 * The attributes of the installed shared npm project,
 * see [SharedNpmProjectConsumableConfigurations] and [SharedNpmProjectResolvableConfigurations].
 */
internal fun sharedNpmProjectAttributes(
    objects: ObjectFactory,
    attributes: AttributeContainer,
    platform: KotlinWebPlatformType,
) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(SHARED_NPM_PROJECT_USAGE))
    attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
    attributes.platformAttributes(platform)
}

/** The attributes of the npm dependency reports that the projects with [platform] targets offer to the shared npm project. */
internal fun npmDependenciesReportAttributes(
    objects: ObjectFactory,
    attributes: AttributeContainer,
    platform: KotlinWebPlatformType,
) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(NPM_DEPENDENCIES_REPORT_USAGE))
    attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
    attributes.platformAttributes(platform)
}

/** Sets the attributes that tell the JS and the WasmJS variants apart. */
private fun AttributeContainer.platformAttributes(platform: KotlinWebPlatformType) {
    when (platform) {
        KotlinWebPlatformType.JS -> attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
        KotlinWebPlatformType.WasmJS -> {
            attribute(KotlinPlatformType.attribute, KotlinPlatformType.wasm)
            attribute(KotlinWasmTargetAttribute.wasmTargetAttribute, KotlinWasmTargetAttribute.js)
        }
    }
}
