/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.objcexport

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.objcexport.analysisApiUtils.isVisibleInObjC

/**
 * See K1 [org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportTranslatorImpl.toObjCMembers]
 */
context(session: KaSession)
internal fun getPropertyAccessorsIfNeeded(callable: KaCallableSymbol): List<KaCallableSymbol> {
    return if (callable is KaPropertySymbol && !isObjCProperty(callable)) {
        if (isVisibleInObjC(callable)) {
            listOfNotNull(callable.getter, callable.setter)
        } else {
            emptyList()
        }
    } else {
        listOf(callable)
    }
}
