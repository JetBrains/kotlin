/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.daemon.common.serialization

interface MessageVisitor {
    fun accept(message: Message): Boolean
    val supportedMessageTypes: Set<Class<out Message>>
}
