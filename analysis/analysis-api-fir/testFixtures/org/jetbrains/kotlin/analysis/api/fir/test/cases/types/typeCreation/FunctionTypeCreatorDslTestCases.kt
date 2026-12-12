/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.plugin.sandbox.fir.types.PluginFunctionalNames

@Suppress("UNUSED")
class FunctionTypeCreatorDslTestCases(session: KaSession, caretToType: Map<String, KaType>) :
    DslTypeCreationTestCases(session, caretToType) {
    fun testBasicFunWithIntReturnType(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            returnType = type
        }
    }

    fun testBasicFunWithIntReturnTypeAndReceiver(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            returnType = type
            receiverType = type
        }
    }

    fun testBasicNullableFunWithUserReturnType(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            returnType = type
            isMarkedNullable = true
        }
    }

    fun testWithDefaultValues(): KaType {
        return typeCreator.functionType()
    }

    fun testReflectWithDefaultValues(): KaType {
        return typeCreator.functionType {
            isReflectType = true
        }
    }

    fun testSuspendWithDefaultValues(): KaType {
        return typeCreator.functionType {
            isSuspend = true
        }
    }

    fun testReflectAndSuspendWithDefaultValues(): KaType {
        return typeCreator.functionType {
            isReflectType = true
            isSuspend = true
        }
    }

    fun testFourIntValueParameters(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            valueParameter(Name.identifier("first"), type)
            valueParameter(Name.identifier("second")) {
                type
            }
            valueParameter(Name.identifier("third")) {
                type
            }
            valueParameter(Name.identifier("fourth"), type)
        }
    }

    fun testWithSingleContextParameter(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            contextParameter {
                type
            }
        }
    }

    fun testReflectWithSingleContextParameter(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            contextParameter {
                type
            }

            isReflectType = true
        }
    }

    fun testWithContextParameterReceiverAndValueParameter(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            contextParameter(type)
            receiverType = type
            valueParameter(Name.identifier("myParameter"), type)
        }
    }

    fun testReassignedValueParameters(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            valueParameter(Name.identifier("first"), type)
            valueParameter(Name.identifier("second"), type)
            valueParameter(Name.identifier("third"), type)
            valueParameters = valueParameters.filter { it.name != Name.identifier("second") }
        }
    }

    fun testReassignedContextParameters(): KaType {
        val stringType = getTypeByCaret("string")
        val intType = getTypeByCaret("int")
        return typeCreator.functionType {
            contextParameter(stringType)
            contextParameters = listOf(intType)
        }
    }

    fun testWithPluginAnnotation(): KaType {
        val annotationClassId = PluginFunctionalNames.MY_INLINEABLE_ANNOTATION_CLASS_ID
        return typeCreator.functionType {
            annotation(annotationClassId)
        }
    }

    fun testReflectWithStringReceiver(): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            receiverType = type
            isReflectType = true
        }
    }

    fun testWithAnnotation(): KaType {
        val annotationClassId = ClassId.fromString("MyAnno")
        return typeCreator.functionType {
            annotation { annotationClassId }
        }
    }

    fun testWithAnnotationReceiverAndContextParameter(): KaType {
        val annotationClassId = ClassId.fromString("MyAnno")
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            receiverType = type
            contextParameter { type }
            annotation(annotationClassId)
        }
    }

    fun testWithAttributeAnnotations(): KaType {
        val stringType = getTypeByCaret("string")
        val intType = getTypeByCaret("int")
        return typeCreator.functionType {
            valueParameter(name = null, stringType)
            returnType = intType
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    fun testFunctionWithMaxArity(): KaType {
        return functionTypeWithIntValueParameters(FunctionTypeKind.Function.maxArity, isSuspend = false)
    }

    fun testFunctionWithArityAboveMax(): KaType {
        return functionTypeWithIntValueParameters(FunctionTypeKind.Function.maxArity + 1, isSuspend = false)
    }

    fun testSuspendFunctionWithMaxArity(): KaType {
        return functionTypeWithIntValueParameters(FunctionTypeKind.SuspendFunction.maxArity, isSuspend = true)
    }

    fun testSuspendFunctionWithArityAboveMax(): KaType {
        return functionTypeWithIntValueParameters(FunctionTypeKind.SuspendFunction.maxArity + 1, isSuspend = true)
    }

    private fun functionTypeWithIntValueParameters(arity: Int, isSuspend: Boolean): KaType {
        val type = getTypeByCaret("type")
        return typeCreator.functionType {
            this.isSuspend = isSuspend
            repeat(arity) {
                valueParameter(name = null, type)
            }
        }
    }

    fun testWithReceiverAndAttributeAnnotations(): KaType {
        val stringType = getTypeByCaret("string")
        val intType = getTypeByCaret("int")
        return typeCreator.functionType {
            receiverType = stringType
            returnType = intType
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }
}
