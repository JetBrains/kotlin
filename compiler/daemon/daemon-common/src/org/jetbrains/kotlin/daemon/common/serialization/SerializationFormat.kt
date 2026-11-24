/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.daemon.common.serialization

import org.jetbrains.kotlin.daemon.common.SerializedDataContainer
import kotlin.reflect.KType
import kotlin.reflect.typeOf

interface SerializationFormat {
    fun <T> serialize(klass: KType, data: T): SerializedDataContainer
    fun <T> deserialize(klass: KType, data: SerializedDataContainer): T
}

inline fun <reified T> SerializationFormat.serialize(data: T): SerializedDataContainer =
    serialize(typeOf<T>(), data)

inline fun <reified T> SerializationFormat.deserialize(data: SerializedDataContainer): T =
    deserialize(typeOf<T>(), data)
