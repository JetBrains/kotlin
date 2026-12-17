/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.JvmLoweringTrigger
import org.jetbrains.kotlin.backend.jvm.shouldSkipByAbsenceOfTriggers
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering as CommonForLoopsLowering

internal class JvmForLoopsLowering(context: JvmBackendContext) : CommonForLoopsLowering(context) {
    override fun lower(irFile: IrFile) {
        if (irFile.shouldSkipByAbsenceOfTriggers(context, JvmLoweringTrigger.FOR_LOOP)) return
        super.lower(irFile)
    }
}
