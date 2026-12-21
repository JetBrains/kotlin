/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.scopes.scope
import org.jetbrains.kotlin.analysis.api.types.KaIntersectionType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

@Suppress("UNUSED")
class IntersectionTypeCreatorDslTestCases(session: KaSession, caretToType: Map<String, KaType>) :
    DslTypeCreationTestCases(session, caretToType) {
    fun testSingleConjunct(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.intersectionType {
            conjunct { type }
        }
    }

    fun testThreeRandomTypes(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        return typeCreator.intersectionType {
            conjunct { type1 }
            conjunct(type2)
            conjunct { type3 }
        }
    }

    fun testThreeSubtypes(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        return typeCreator.intersectionType {
            conjunct { type1 }
            conjuncts {
                listOf(type2, type3)
            }
        }
    }

    fun testThreeUserSubtypes(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        return typeCreator.intersectionType {
            conjunct { type1 }
            conjuncts(listOf(type2, type3))
        }
    }

    fun testWithError(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        return typeCreator.intersectionType {
            conjuncts(listOf(type1, type2, type3))
        }
    }

    fun testDuplicates(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.intersectionType {
            conjuncts(listOf(type, type, type))
        }
    }

    fun testAnotherIntersectionTypeAsConjunct(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        val intersection = typeCreator.intersectionType {
            conjunct { type1 }
            conjunct { type2 }
        }

        return typeCreator.intersectionType {
            conjunct(intersection)
            conjunct { type3 }
        }
    }

    fun testReassignedConjuncts(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        return typeCreator.intersectionType {
            conjunct(type1)
            conjuncts = setOf(type2, type3)
        }
    }

    fun testReassignedConjunctsWithNestedIntersection(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        val intersection = typeCreator.intersectionType {
            conjunct(type1)
            conjunct(type2)
        }

        return typeCreator.intersectionType {
            conjuncts = setOf(intersection, type3)
            conjuncts -= type1
        }
    }

    fun testRestoreSavedConjuncts(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        val type3 = getTypeByCaret("3")
        return typeCreator.intersectionType {
            conjunct(type1)
            conjunct(type2)
            val savedConjuncts = conjuncts
            conjuncts = setOf(type3)
            conjuncts(savedConjuncts)
        }
    }

    fun testSelfReassignedConjuncts(): KaType {
        val type1 = getTypeByCaret("1")
        val type2 = getTypeByCaret("2")
        return typeCreator.intersectionType {
            conjunct(type1)
            conjunct(type2)
            conjuncts = conjuncts
        }
    }

    fun testWithAnnotationsOnConjuncts(): KaType {
        val annotationClassId1 = ClassId.fromString("MyAnno1")
        val annotationClassId2 = ClassId.fromString("MyAnno2")
        val annotationClassId3 = ClassId.fromString("MyAnno3")

        val symbol1 = getClassLikeSymbolByCaret("1")
        val symbol2 = getClassLikeSymbolByCaret("2")

        return typeCreator.intersectionType {
            conjunct {
                classType(symbol1) {
                    annotations(listOf(annotationClassId1, annotationClassId2))
                }
            }

            conjunct {
                classType(symbol2) {
                    annotations(listOf(annotationClassId2, annotationClassId3))
                }
            }
        }
    }

    fun testFlexibleTypeAsConjunct(): KaType {
        val lowerBound = getTypeByCaret("lower")
        val upperBound = getTypeByCaret("upper")
        val type = getTypeByCaret("type")

        return typeCreator.intersectionType {
            flexibleType {
                this.lowerBound = lowerBound
                this.upperBound = upperBound
            }?.let {
                conjunct(it)
            }
            conjunct(type)
        }
    }

    /**
     * Returns the return type of `Box.get()` from the scope of `Box<I & J>`,
     * built after the scope of `Box<@Anno I & J>`.
     */
    fun testMemberScopeAfterAnnotatedConjunct(): KaType? {
        val boxSymbol = getClassLikeSymbolByCaret("box")
        val iSymbol = getClassLikeSymbolByCaret("i")
        val jSymbol = getClassLikeSymbolByCaret("j")
        val annotationClassId = ClassId.fromString("Anno")

        fun boxOf(firstConjunct: KaType): KaType {
            val typeArgument = typeCreator.intersectionType {
                conjunct(firstConjunct)
                conjunct(typeCreator.classType(jSymbol))
            }

            return typeCreator.classType(boxSymbol) {
                invariantTypeArgument(typeArgument)
            }
        }

        fun KaType.getReturnType(): KaType? {
            val scope = context(session) { scope } ?: return null
            return scope.getCallableSignatures(Name.identifier("get")).single().returnType
        }

        val annotatedConjunct = typeCreator.classType(iSymbol) {
            annotation(annotationClassId)
        }

        val annotatedReturnType = boxOf(annotatedConjunct).getReturnType() ?: return null
        check((annotatedReturnType as KaIntersectionType).conjuncts.any { annotationClassId in it.annotations }) {
            "The conjunct annotation is lost in the first scope"
        }

        return boxOf(typeCreator.classType(iSymbol)).getReturnType()
    }
}
