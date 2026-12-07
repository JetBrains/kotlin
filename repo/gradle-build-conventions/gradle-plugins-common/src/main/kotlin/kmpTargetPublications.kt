/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget

private const val ROOT_PUBLICATION_NAME = "kotlinMultiplatform"
private const val METADATA_TARGET_NAME = "metadata"

/**
 * Runs [configure] once for every Maven publication of every target.
 * The root `kotlinMultiplatform` publication is passed with the `metadata` target.
 *
 * TODO(KT-85034): Replace with `targets.configureEach { mavenPublication { ... } }` after the bootstrap update.
 *  KGP versions without the KT-85034 fix do not run the `mavenPublication` actions of the metadata target
 *  for the root publication, so this function configures the root publication explicitly.
 *  KGP versions with the fix also run those actions for it,
 *  so this function skips publications that are already configured, to avoid duplicate artifacts and SBOM targets.
 */
fun KotlinMultiplatformExtension.configureTargetPublications(configure: KotlinTarget.(MavenPublication) -> Unit) {
    val configuredPublications = mutableSetOf<String>()
    fun KotlinTarget.configureOnce(publication: MavenPublication) {
        if (configuredPublications.add(publication.name)) configure(publication)
    }

    targets.configureEach {
        val target = this
        mavenPublication { target.configureOnce(this) }
    }

    project.pluginManager.withPlugin("maven-publish") {
        project.extensions.getByType<PublishingExtension>().publications
            .withType<MavenPublication>()
            .matching { it.name == ROOT_PUBLICATION_NAME }
            .configureEach { targets.getByName(METADATA_TARGET_NAME).configureOnce(this) }
    }
}
