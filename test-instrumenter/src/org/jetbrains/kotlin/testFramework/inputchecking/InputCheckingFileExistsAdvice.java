/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.testFramework.inputchecking;

import net.bytebuddy.asm.Advice;

import java.io.File;

public class InputCheckingFileExistsAdvice {

    @Advice.OnMethodExit
    public static void advice(@Advice.This File file, @Advice.Return boolean fileExistsReturnValue) {
        if (fileExistsReturnValue) {
            TestInputsChecker.getInstance().checkPath(file.getPath());
        } else {
            // We allow non-existent files as we don't consider them inputs (even if created later)
            // See detailed explanation in test-inputs-check/README.md
            TestInputsChecker.getInstance().recordAbsentPath(file.getPath());
        }
    }
}
