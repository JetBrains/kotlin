/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner

object KotlinCompilerClass {
    const val JVM = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler"
    const val JS = "org.jetbrains.kotlin.cli.js.K2JSCompiler"
    const val WASM = "org.jetbrains.kotlin.cli.js.KotlinWasmCompiler"
    const val METADATA = "org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler"
    const val NATIVE = "org.jetbrains.kotlin.cli.bc.K2Native"
}