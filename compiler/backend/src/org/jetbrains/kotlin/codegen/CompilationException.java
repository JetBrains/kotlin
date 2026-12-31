/*
 * Copyright 2000-2017 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.kotlin.backend.common.BackendExceptionWithContext;
import org.jetbrains.kotlin.utils.exceptions.ExceptionUtilKt;

public class CompilationException extends BackendExceptionWithContext {
    public CompilationException(@NotNull String message, @Nullable Throwable cause) {
        super(ExceptionUtilKt.getExceptionMessage("Back-end (JVM)", message, cause, null), cause);
    }
}
