/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.builders.declarations.v2

import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.TestIrBuiltins
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.name.Name
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class IrDeclarationBuilderCopyingTest {
    private val factory = IrFactoryImpl
    private val builtIns = TestIrBuiltins

    private val annotationClass: IrClass = factory.irClass {
        name = Name.identifier("Anno")
        kind = ClassKind.ANNOTATION_CLASS
        thisReceiver()
    }.apply { irConstructor() }

    @Test
    fun copyHeaderOfDeclarationWithMoreGeneralStaticType() {
        val source: IrFunction = factory.irFunction {
            name = Name.identifier("f")
            returnType = builtIns.unitType
            modality = Modality.OPEN
            isSuspend = true
        }
        val copy = factory.irFunction { updateFrom(source) }
        assertEquals(Modality.OPEN, copy.modality)
        assertEquals(true, copy.isSuspend)

        // The fields of a simple function keep their defaults when copying from a constructor.
        val constructor = annotationClass.constructors.single()
        val fromConstructor = factory.irFunction { updateFrom(constructor) }
        assertEquals(constructor.returnType, fromConstructor.returnType)
        assertEquals(Modality.FINAL, fromConstructor.modality)
    }

    private fun classWithProperty(): IrClass =
        factory.irClass {
            name = Name.identifier("C")
            thisReceiver()
        }.apply {
            irProperty {
                name = Name.identifier("p")
                backingField { type = builtIns.intType }
            }
        }

    @Test
    fun correspondingPropertyIsNotCopied() {
        val property = classWithProperty().properties.single()
        val field = property.backingField!!
        assertEquals(property.symbol, field.correspondingPropertySymbol)

        assertNull(factory.irField { updateFrom(field) }.correspondingPropertySymbol)

        // A declaration that refers to a property it doesn't belong to.
        val static = factory.irField {
            updateFrom(field)
            isStatic = true
            correspondingPropertySymbol = property.symbol
        }
        assertEquals(property.symbol, static.correspondingPropertySymbol)
        assertEquals(field, property.backingField)
    }

    @Test
    fun correspondingPropertyOfPropertyChildIsSetByProperty() {
        val klass = classWithProperty()
        val other = klass.properties.single()
        val property = klass.irProperty { name = Name.identifier("q") }
        assertThrows<IllegalStateException> {
            property.irBackingField {
                type = builtIns.intType
                correspondingPropertySymbol = other.symbol
            }
        }
        assertNull(property.backingField)
    }
}
