/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.scopes.scope
import org.jetbrains.kotlin.analysis.api.types.KaFlexibleType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

@Suppress("UNUSED")
class FlexibleTypeProjectionCreatorDslTestCases(session: KaSession, caretToType: Map<String, KaType>) :
    DslTypeCreationTestCases(session, caretToType) {
    fun testAnyAndNullableAny(): KaType? {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
        }
    }

    fun testIntAndNullableInt(): KaType? {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
        }
    }

    fun testNothingAndNullableAny(): KaType? {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
        }
    }

    fun testTwoUserTypes(): KaType? {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
        }
    }

    fun testTwoFlexibleTypes(): KaType? {
        val lowerBound1 = getTypeByCaret("lower1")
        val upperBound1 = getTypeByCaret("upper1")
        val lowerBound2 = getTypeByCaret("lower2")
        val upperBound2 = getTypeByCaret("upper2")
        val lowerFlexibleType = typeCreator.flexibleType {
            this.lowerBound = lowerBound1
            this.upperBound = upperBound1
        } ?: return null
        val upperFlexibleType = typeCreator.flexibleType {
            this.lowerBound = lowerBound2
            this.upperBound = upperBound2
        } ?: return null

        return typeCreator.flexibleType {
            this.lowerBound = lowerFlexibleType
            this.upperBound = upperFlexibleType
        }
    }

    fun testFlexibleTypeWithReplacedUpperBound(): KaType? {
        val flexibleType = getTypeByCaret("type") as KaFlexibleType
        val upperbound = getTypeByCaret("upper")
        return typeCreator.flexibleType(flexibleType) {
            upperBound = upperbound
        }
    }

    fun testWithAnnotations(): KaType? {
        val annotationClassId1 = ClassId.fromString("MyAnno1")
        val annotationClassId2 = ClassId.fromString("MyAnno2")
        val annotationClassId3 = ClassId.fromString("MyAnno3")

        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
            annotations(listOf(annotationClassId1, annotationClassId2, annotationClassId3))
        }
    }

    fun testIncompatibleBounds(): KaType? {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
        }
    }

    fun testEqualBounds(): KaType? {
        val bound = getTypeByCaret("type")
        return typeCreator.flexibleType {
            this.lowerBound = bound
            this.upperBound = bound
        }
    }

    fun testWithDefaultValues(): KaType? {
        return typeCreator.flexibleType()
    }

    fun testWithOnlyUpperBoundProvided(): KaType? {
        val type = getTypeByCaret("type")
        return typeCreator.flexibleType {
            upperBound = type
        }
    }

    fun testWithOnlyLowerBoundProvided(): KaType? {
        val type = getTypeByCaret("type")
        return typeCreator.flexibleType {
            lowerBound = type
        }
    }

    fun testWithAttributeAnnotations(): KaType? {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        return typeCreator.flexibleType {
            this.lowerBound = lowerBound
            this.upperBound = upperBound
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    /**
     * Returns the return type of `Box.get()` from the scope of `Box<(String..String?)>`,
     * built after the scope of `Box<(String..@Anno String?)>`.
     */
    fun testMemberScopeAfterAnnotatedUpperBound(): KaType? {
        val boxSymbol = getClassLikeSymbolByCaret("box")
        val stringSymbol = getClassLikeSymbolByCaret("string")
        val annotationClassId = ClassId.fromString("Anno")

        fun boxOf(upperBound: KaType): KaType? {
            val typeArgument = typeCreator.flexibleType(
                lowerBound = typeCreator.classType(stringSymbol),
                upperBound = upperBound,
            ) ?: return null

            return typeCreator.classType(boxSymbol) {
                invariantTypeArgument(typeArgument)
            }
        }

        fun KaType.getReturnType(): KaType? {
            val scope = context(session) { scope } ?: return null
            return scope.getCallableSignatures(Name.identifier("get")).single().returnType
        }

        val annotatedUpperBound = typeCreator.classType(stringSymbol) {
            isMarkedNullable = true
            annotation(annotationClassId)
        }

        val annotatedReturnType = boxOf(annotatedUpperBound)?.getReturnType() ?: return null
        check(annotationClassId in (annotatedReturnType as KaFlexibleType).upperBound.annotations) {
            "The upper bound annotation is lost in the first scope"
        }

        val plainUpperBound = typeCreator.classType(stringSymbol) {
            isMarkedNullable = true
        }

        return boxOf(plainUpperBound)?.getReturnType()
    }
}
