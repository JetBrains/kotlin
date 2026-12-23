/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization

import org.jetbrains.kotlin.backend.common.serialization.encodings.ClassFlags
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.declarations.IrValueClassKind
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.name.Name
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ClassFlagsTest {
    @Test
    fun valueClassKindIsEncodedInFlags() {
        val inlineKind = IrValueClassKind.Inline(lazy { error("The flags don't depend on the representation") })
        for (valueClassKind in listOf(IrValueClassKind.NonValue, inlineKind, IrValueClassKind.Full)) {
            val irClass = IrFactoryImpl.buildClass {
                name = Name.identifier("C")
                this.valueClassKind = valueClassKind
            }
            val flags = ClassFlags.decode(ClassFlags.encode(irClass, LanguageVersionSettingsImpl.DEFAULT))

            assertEquals(valueClassKind != IrValueClassKind.NonValue, flags.isValue, "isValue of $valueClassKind")
            assertEquals(valueClassKind == IrValueClassKind.Full, flags.isFullValue, "isFullValue of $valueClassKind")
        }
    }
}
