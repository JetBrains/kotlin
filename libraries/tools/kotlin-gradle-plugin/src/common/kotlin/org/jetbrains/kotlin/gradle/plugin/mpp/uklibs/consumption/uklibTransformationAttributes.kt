/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.uklibs.consumption

import org.gradle.api.attributes.Attribute

internal val isUklib = Attribute.of("org.jetbrains.kotlin.uklib", String::class.java)
internal val isUklibTrue = "true"

/**
 * These attributes are only used for transforms in the resolvable configurations. They are not used in consumable configurations and are
 * never published.
 */
internal val uklibStateAttribute = Attribute.of("org.jetbrains.kotlin.uklibState", String::class.java)
internal val uklibStateDecompressed = "decompressed"

internal val uklibViewAttribute = Attribute.of("org.jetbrains.kotlin.uklibView", String::class.java)
internal val uklibViewAttributeWholeUklib = "whole_uklib"
internal val uklibViewAttributeMetadataCompilationOutputs = "metadata_compilation_outputs"

internal val uklibManifestArtifactType = "uklibManifest"
