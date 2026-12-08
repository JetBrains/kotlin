/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dsl

import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.utils.defaultKotlinVersion

/**
 * [KotlinCommonCompilerOptions.languageVersion] as the Build Tools API [KotlinVersion].
 */
@Suppress("DEPRECATION") // TODO KT-92551 Read the property directly once it has the BTA type
internal val KotlinCommonCompilerOptions.btaLanguageVersion: Provider<KotlinVersion>
    get() = languageVersion.map { it.toBtaKotlinVersion() }

/**
 * [KotlinCommonCompilerOptions.apiVersion] as the Build Tools API [KotlinVersion].
 */
@Suppress("DEPRECATION") // TODO KT-92551 Read the property directly once it has the BTA type
internal val KotlinCommonCompilerOptions.btaApiVersion: Provider<KotlinVersion>
    get() = apiVersion.map { it.toBtaKotlinVersion() }

@OptIn(RemovedCompilerArgument::class)
internal val KotlinCommonCompilerOptions.usesK2: Provider<Boolean>
    get() = btaLanguageVersion
        .map { version -> version >= KotlinVersion.V2_0 }
        .orElse(defaultKotlinVersion >= KotlinVersion.V2_0)
