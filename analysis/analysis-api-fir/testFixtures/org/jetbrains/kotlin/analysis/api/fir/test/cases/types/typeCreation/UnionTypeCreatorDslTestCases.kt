/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaUnionType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

@Suppress("UNUSED")
class UnionTypeCreatorDslTestCases(session: KaSession, caretToType: Map<String, KaType>) :
    DslTypeCreationTestCases(session, caretToType) {
    fun testPrimaryTypeAndErrorTypes(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        val error2 = getTypeByCaret("error2")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
            errorType { error2 }
        }
    }

    fun testErrorTypesOnly(): KaType {
        val error1 = getTypeByCaret("error1")
        val error2 = getTypeByCaret("error2")
        return typeCreator.unionType {
            errorTypes(listOf(error1, error2))
        }
    }

    fun testPrimaryTypeOnly(): KaType {
        val primary = getTypeByCaret("primary")
        return typeCreator.unionType {
            primaryType = primary
        }
    }

    fun testSingleErrorType(): KaType {
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            errorType(error1)
        }
    }

    fun testNoTypes(): KaType {
        return typeCreator.unionType()
    }

    fun testDuplicates(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorTypes { listOf(error1, error1) }
        }
    }

    fun testNullablePrimaryType(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
        }
    }

    fun testUnionTypeAsPrimaryType(): KaType {
        val primary = getTypeByCaret("primary")
        val error2 = getTypeByCaret("error2")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error2)
        }
    }

    fun testUnionTypeAsErrorType(): KaType {
        val primary = getTypeByCaret("primary")
        val errors = getTypeByCaret("errors")
        return typeCreator.unionType {
            primaryType = primary
            errorType(errors)
        }
    }

    fun testErrorTypeAsPrimaryType(): KaType {
        val error1 = getTypeByCaret("error1")
        val error2 = getTypeByCaret("error2")
        return typeCreator.unionType {
            primaryType = error1
            errorType(error2)
        }
    }

    fun testNullableErrorTypeAsPrimaryType(): KaType {
        val error1 = getTypeByCaret("error1")
        val error2 = getTypeByCaret("error2")
        return typeCreator.unionType {
            primaryType = error1
            errorType(error2)
        }
    }

    fun testTypeParameters(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
        }
    }

    fun testNonErrorTypeAsErrorType(): KaType {
        val primary = getTypeByCaret("primary")
        val nonError = getTypeByCaret("nonError")
        return typeCreator.unionType {
            primaryType = primary
            errorType(nonError)
        }
    }

    fun testNullableErrorType(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
        }
    }

    fun testTypeAliasAsPrimaryType(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
        }
    }

    fun testTypeAliasOfErrorTypesAsPrimaryTypeOnly(): KaType {
        val errors = getTypeByCaret("errors")
        return typeCreator.unionType {
            primaryType = errors
        }
    }

    fun testTypeAliasAsErrorType(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
        }
    }

    fun testExtensionFunctionTypeOnly(): KaType {
        val primary = getTypeByCaret("primary")
        return typeCreator.unionType {
            primaryType = primary
        }
    }

    fun testDuplicateErrorTypesOnly(): KaType {
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            errorType(error1)
            errorType(error1)
        }
    }

    fun testFlexibleUnionTypeAsPrimaryType(): KaType {
        val union = getTypeByCaret("union")
        val nullableUnion = getTypeByCaret("nullableUnion")
        val error2 = getTypeByCaret("error2")
        val flexibleUnion = typeCreator.flexibleType(lowerBound = union, upperBound = nullableUnion)
            ?: error("Cannot create a flexible union type")

        return typeCreator.unionType {
            primaryType = flexibleUnion
            errorType(error2)
        }
    }

    fun testFlexibleErrorType(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        val nullableError1 = getTypeByCaret("nullableError1")
        val flexibleError = typeCreator.flexibleType(lowerBound = error1, upperBound = nullableError1)
            ?: error("Cannot create a flexible error type")

        return typeCreator.unionType {
            primaryType = primary
            errorType(flexibleError)
        }
    }

    fun testWithAnnotation(): KaType {
        val primary = getTypeByCaret("primary")
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            primaryType = primary
            errorType(error1)
            annotation(ClassId.topLevel(FqName.topLevel(Name.identifier("Anno"))))
        }
    }

    fun testRoundTripOfUnionTypes(): KaType {
        val types = listOf("errors", "nullableErrors", "nullablePrimary").map(::getTypeByCaret)
        val rebuiltTypes = types.map { type ->
            val unionType = type as KaUnionType
            typeCreator.unionType {
                primaryType = unionType.primaryType
                errorTypes(unionType.errorTypes)
            }
        }

        for ([type, rebuiltType] in types.zip(rebuiltTypes)) {
            check(rebuiltType == type) { "The rebuilt type $rebuiltType isn't equal to $type" }
        }

        return rebuiltTypes[1]
    }

    fun testFlexibleTypeWithUnionLowerBound(): KaType {
        val union = getTypeByCaret("union")
        val nullableAny = getTypeByCaret("nullableAny")
        val error2 = getTypeByCaret("error2")
        val flexibleType = typeCreator.flexibleType(lowerBound = union, upperBound = nullableAny)
            ?: error("Cannot create a flexible type")

        return typeCreator.unionType {
            primaryType = flexibleType
            errorType(error2)
        }
    }

    fun testSingleErrorTypeWithAnnotation(): KaType {
        val error1 = getTypeByCaret("error1")
        return typeCreator.unionType {
            errorType(error1)
            annotation(ClassId.topLevel(FqName.topLevel(Name.identifier("Anno"))))
        }
    }

    fun testTypeAliasToNothingAsPrimaryType(): KaType {
        val never = getTypeByCaret("never")
        val error1 = getTypeByCaret("error1")
        val error2 = getTypeByCaret("error2")
        return typeCreator.unionType {
            primaryType = never
            errorTypes(listOf(error1, error2))
        }
    }

    fun testUnresolvedErrorType(): KaType {
        val primary = getTypeByCaret("primary")
        val unresolved = getTypeByCaret("unresolved")
        return typeCreator.unionType {
            primaryType = primary
            errorType(unresolved)
        }
    }
}
