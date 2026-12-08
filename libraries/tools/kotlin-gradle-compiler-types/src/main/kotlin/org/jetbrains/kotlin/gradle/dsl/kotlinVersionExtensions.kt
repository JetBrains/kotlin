/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(InternalKotlinGradlePluginApi::class)
@file:Suppress("DEPRECATION") // Still the type of 'apiVersion' and 'languageVersion'

package org.jetbrains.kotlin.gradle.dsl

import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion as GradleKotlinVersion

/**
 * Converts the value of the `apiVersion` or `languageVersion` compiler option to the Build Tools API [KotlinVersion].
 *
 * Will be removed together with the deprecated [org.jetbrains.kotlin.gradle.dsl.KotlinVersion].
 *
 * @since 2.5.20
 */
@Deprecated(
    "Will be removed together with 'org.jetbrains.kotlin.gradle.dsl.KotlinVersion', when 'apiVersion' and " +
            "'languageVersion' get the type 'org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion'. " +
            "Scheduled for removal in Kotlin 2.7."
)
fun GradleKotlinVersion.toBtaKotlinVersion(): KotlinVersion =
    KotlinVersion.entries.firstOrNull { it.stringValue == version }
        ?: error("The Build Tools API on the classpath doesn't know Kotlin version $version")

/**
 * @suppress
 */
@InternalKotlinGradlePluginApi
fun KotlinVersion.toGradleKotlinVersion(): GradleKotlinVersion =
    GradleKotlinVersion.fromVersion(stringValue)

/**
 * Sets the property to the given [version].
 *
 * @since 2.5.20
 */
fun Property<GradleKotlinVersion>.set(version: KotlinVersion) {
    set(version.toGradleKotlinVersion())
}

/**
 * Sets the property to the value of the given [version] provider.
 *
 * @since 2.5.20
 */
fun Property<GradleKotlinVersion>.set(version: Provider<out KotlinVersion>) {
    set(version.map { it.toGradleKotlinVersion() })
}

/**
 * Sets the property to the given [version] with the `=` operator.
 *
 * @since 2.5.20
 */
fun Property<GradleKotlinVersion>.assign(version: KotlinVersion) {
    set(version)
}

/**
 * Sets the property to the value of the given [version] provider with the `=` operator.
 *
 * @since 2.5.20
 */
fun Property<GradleKotlinVersion>.assign(version: Provider<out KotlinVersion>) {
    set(version)
}

/**
 * Uses the given [version] if the property has no value.
 *
 * @since 2.5.20
 */
fun Property<GradleKotlinVersion>.convention(version: KotlinVersion): Property<GradleKotlinVersion> =
    convention(version.toGradleKotlinVersion())

/**
 * Uses the value of the given [version] provider if the property has no value.
 *
 * @since 2.5.20
 */
fun Property<GradleKotlinVersion>.convention(version: Provider<out KotlinVersion>): Property<GradleKotlinVersion> =
    convention(version.map { it.toGradleKotlinVersion() })
