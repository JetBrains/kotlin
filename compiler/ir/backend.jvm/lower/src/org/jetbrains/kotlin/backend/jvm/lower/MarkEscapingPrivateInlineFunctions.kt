/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.ir.findInlineCallSites
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.util.isEscapingPrivateInlineFunction

@PhasePrerequisites(PrepareCallableReferencesForInlining::class)
internal class MarkEscapingPrivateInlineFunctions(private val context: JvmBackendContext) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        val resolver = irFile.findInlineCallSites(context)
        for (function in resolver.findEscapingPrivateInlineFunctions()) {
            function.isEscapingPrivateInlineFunction = true
        }
    }
}
