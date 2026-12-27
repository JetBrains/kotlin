/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

/**
 * Compiler hooks of a Kotlin/Native SDK. The compiler creates one instance per binary compilation,
 * with a public constructor without parameters. An extension can use any compiler API, because an SDK
 * only works with the Kotlin revision that built it.
 */
abstract class NativeSdkExtension {
    /** Return the default linker of the [platform], wrap it or supply an independent implementation. */
    open fun createLinker(sdk: NativeCustomSdk, platform: Platform): LinkerFlags = platform.linker

    open fun createTargetAbi(sdk: NativeCustomSdk): TargetAbi = TargetAbi()
}
