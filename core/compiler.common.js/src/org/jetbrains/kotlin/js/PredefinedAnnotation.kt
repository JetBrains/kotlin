/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js

import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.JsStandardClassIds

enum class PredefinedAnnotation(val classId: ClassId) {
    LIBRARY(JsStandardClassIds.Annotations.JsLibrary),
    NATIVE_INVOKE(JsStandardClassIds.Annotations.JsNativeInvoke),
    NATIVE_GETTER(JsStandardClassIds.Annotations.JsNativeGetter),
    NATIVE_SETTER(JsStandardClassIds.Annotations.JsNativeSetter);

    val fqName: FqName = classId.asSingleFqName()
}
