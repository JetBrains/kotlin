/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.resolve.calls.inference.components

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.resolve.calls.inference.model.VariableWithConstraints
import org.jetbrains.kotlin.resolve.calls.model.ExpectedTypeAsStaticReceiverAtomMarker
import org.jetbrains.kotlin.resolve.calls.model.FunctionLikeAtomMarker
import org.jetbrains.kotlin.resolve.calls.model.PostponedResolvedAtomMarker
import org.jetbrains.kotlin.types.model.KotlinTypeMarker
import org.jetbrains.kotlin.types.model.TypeConstructorMarker
import org.jetbrains.kotlin.types.model.freshTypeConstructor
import org.jetbrains.kotlin.types.model.typeConstructor
import org.jetbrains.kotlin.utils.SmartSet

class TypeVariableDependencyInformationProvider(
    private val notFixedTypeVariables: Map<TypeConstructorMarker, VariableWithConstraints>,
    private val postponedKtPrimitives: List<PostponedResolvedAtomMarker>,
    private val topLevelType: KotlinTypeMarker?,
    private val typeSystemContext: VariableFixationFinder.Context,
    private val languageVersionSettings: LanguageVersionSettings,
) {

    private val outerTypeVariables: Set<TypeConstructorMarker>? =
        typeSystemContext.outerTypeVariables

    /**
     * The dependency graph is quite expensive to compute, while the provider may be
     * created even when it is never actually used (e.g., for a call without postponed
     * arguments), so the graph is built lazily on the first query.
     *
     * NB: The provider is always used locally, so we don't need to worry about thread safety.
     */
    private val information: DependencyInformation by lazy(LazyThreadSafetyMode.NONE) { DependencyInformation() }

    fun isVariableRelatedToTopLevelType(variable: TypeConstructorMarker) =
        information.relatedToTopLevelType.contains(variable)

    fun isRelatedToAtomWithExpectedTypeAsStaticReceiver(variable: TypeConstructorMarker) =
        information.relatedToAtomsWithExpectedTypeAsStaticReceiver.contains(variable)

    fun isRelatedToOuterTypeVariable(variable: TypeConstructorMarker): Boolean =
        if (languageVersionSettings.supportsFeature(LanguageFeature.PCLAEnhancementsIn21))
            information.relatedToOuterTypeVariables?.contains(variable) == true
        else
            oldIsRelatedToOuterTypeVariable(variable)

    // This one shall be removed together with LV 2.0.
    // The problem with this definition is that it doesn't consider Xv ~ Yv related if one of them is used inside an input type of
    // postponed atom and another is used as an output type.
    private fun oldIsRelatedToOuterTypeVariable(variable: TypeConstructorMarker): Boolean {
        val outerTypeVariables = outerTypeVariables ?: return false
        val myDependent = getDeeplyDependentVariables(variable) ?: return false
        return myDependent.any { it in outerTypeVariables }
    }

    fun isVariableRelatedToAnyOutputType(variable: TypeConstructorMarker) = information.relatedToAllOutputTypes.contains(variable)

    fun getDeeplyDependentVariables(variable: TypeConstructorMarker) = information.deepTypeVariableDependencies[variable]

    fun getShallowlyDependentVariables(variable: TypeConstructorMarker) = information.shallowTypeVariableDependencies[variable]

    fun areVariablesDependentShallowly(a: TypeConstructorMarker, b: TypeConstructorMarker): Boolean {
        if (a == b) return true

        val shallowDependencies = information.shallowTypeVariableDependencies[a] ?: return false

        return shallowDependencies.any { it == b } ||
                information.shallowTypeVariableDependencies.values.any { dependencies -> a in dependencies && b in dependencies }
    }

    private inner class DependencyInformation {
        /*
         * Not oriented edges
         * TypeVariable(A) has UPPER(Function1<TypeVariable(B), R>) => A and B are related deeply
         */
        val deepTypeVariableDependencies: MutableMap<TypeConstructorMarker, MutableSet<TypeConstructorMarker>> = hashMapOf()

        /*
         * Not oriented edges
         * TypeVariable(A) has UPPER(TypeVariable(B)) => A and B are related shallowly
         */
        val shallowTypeVariableDependencies: MutableMap<TypeConstructorMarker, MutableSet<TypeConstructorMarker>> = hashMapOf()

        // Oriented edges
        val postponeArgumentsEdges: MutableMap<TypeConstructorMarker, MutableSet<TypeConstructorMarker>> = hashMapOf()

        val relatedToAllOutputTypes: MutableSet<TypeConstructorMarker> = hashSetOf()
        val relatedToTopLevelType: MutableSet<TypeConstructorMarker> = hashSetOf()
        val relatedToAtomsWithExpectedTypeAsStaticReceiver: MutableSet<TypeConstructorMarker> = hashSetOf()
        var relatedToOuterTypeVariables: MutableSet<TypeConstructorMarker>? = null

        init {
            computeConstraintEdges()
            computePostponeArgumentsEdges()
            computeRelatedToAllOutputTypes()
            computeRelatedToTopLevelType()
            computeRelatedToAtomsWithExpectedTypeAsStaticReceiver()
            computeRelatedToTopOuterTypeVariables()
        }

        private fun computeConstraintEdges() {
            fun addConstraintEdgeForDeepDependency(from: TypeConstructorMarker, to: TypeConstructorMarker) {
                deepTypeVariableDependencies.getOrPut(from) { linkedSetOf() }.add(to)
                deepTypeVariableDependencies.getOrPut(to) { linkedSetOf() }.add(from)
            }

            fun addConstraintEdgeForShallowDependency(from: TypeConstructorMarker, to: TypeConstructorMarker) {
                shallowTypeVariableDependencies.getOrPut(from) { linkedSetOf() }.add(to)
                shallowTypeVariableDependencies.getOrPut(to) { linkedSetOf() }.add(from)
            }

            for (variableWithConstraints in notFixedTypeVariables.values) {
                val from = variableWithConstraints.typeVariable.freshTypeConstructor(typeSystemContext)

                for (constraint in variableWithConstraints.constraints) {
                    val constraintTypeConstructor = constraint.type.typeConstructor(c = typeSystemContext)

                    constraint.type.forAllMyTypeVariables {
                        if (isMyTypeVariable(it)) {
                            addConstraintEdgeForDeepDependency(from, it)
                        }
                    }
                    if (isMyTypeVariable(constraintTypeConstructor)) {
                        addConstraintEdgeForShallowDependency(from, constraintTypeConstructor)
                    }
                }
            }
        }

        private fun computePostponeArgumentsEdges() {
            fun addPostponeArgumentsEdges(from: TypeConstructorMarker, to: TypeConstructorMarker) {
                postponeArgumentsEdges.getOrPut(from) { hashSetOf() }.add(to)
            }

            for (argument in postponedKtPrimitives) {
                if (argument.analyzed || argument !is FunctionLikeAtomMarker) continue

                val typeVariablesInOutputType = SmartSet.create<TypeConstructorMarker>()
                (argument.outputType ?: continue).forAllMyTypeVariables { typeVariablesInOutputType.add(it) }
                if (typeVariablesInOutputType.isEmpty()) continue

                for (inputType in argument.inputTypes) {
                    inputType.forAllMyTypeVariables { from ->
                        for (to in typeVariablesInOutputType) {
                            addPostponeArgumentsEdges(from, to)
                        }
                    }
                }
            }
        }

        private fun computeRelatedToAllOutputTypes() {
            for (argument in postponedKtPrimitives) {
                if (argument.analyzed || argument !is FunctionLikeAtomMarker) continue
                (argument.outputType ?: continue).forAllMyTypeVariables {
                    addAllRelatedNodes(relatedToAllOutputTypes, it, includePostponedEdges = false)
                }
            }
        }

        private fun computeRelatedToTopLevelType() {
            if (topLevelType == null) return
            topLevelType.forAllMyTypeVariables {
                addAllRelatedNodes(relatedToTopLevelType, it, includePostponedEdges = true)
            }
        }

        private fun computeRelatedToAtomsWithExpectedTypeAsStaticReceiver() {
            for (argument in postponedKtPrimitives) {
                if (argument.analyzed || argument !is ExpectedTypeAsStaticReceiverAtomMarker) continue
                val expectedType = argument.expectedType ?: continue
                val expectedTypeConstructor = expectedType.typeConstructor(c = typeSystemContext)
                if (isMyTypeVariable(expectedTypeConstructor)) {
                    addAllRelatedNodes(
                        relatedToAtomsWithExpectedTypeAsStaticReceiver,
                        expectedTypeConstructor,
                        includePostponedEdges = true
                    )
                }
            }
        }

        private fun computeRelatedToTopOuterTypeVariables() {
            val outerTypeVariables = outerTypeVariables ?: return
            relatedToOuterTypeVariables = mutableSetOf()
            for (outerTypeVariable in outerTypeVariables) {
                addAllRelatedNodes(relatedToOuterTypeVariables!!, outerTypeVariable, includePostponedEdges = true)
            }
        }

        private fun isMyTypeVariable(typeConstructor: TypeConstructorMarker) = notFixedTypeVariables.containsKey(typeConstructor)

        private fun KotlinTypeMarker.forAllMyTypeVariables(action: (TypeConstructorMarker) -> Unit) =
            with(typeSystemContext) {
                contains {
                    val typeConstructor = it.typeConstructor()
                    if (isMyTypeVariable(typeConstructor)) action(typeConstructor)
                    false
                }
            }


        private fun getConstraintEdges(from: TypeConstructorMarker): Set<TypeConstructorMarker> =
            deepTypeVariableDependencies[from] ?: emptySet()

        private fun getPostponeEdges(from: TypeConstructorMarker): Set<TypeConstructorMarker> = postponeArgumentsEdges[from] ?: emptySet()

        private fun addAllRelatedNodes(to: MutableSet<TypeConstructorMarker>, node: TypeConstructorMarker, includePostponedEdges: Boolean) {
            if (to.add(node)) {
                for (relatedNode in getConstraintEdges(node)) {
                    addAllRelatedNodes(to, relatedNode, includePostponedEdges)
                }
                if (includePostponedEdges) {
                    for (relatedNode in getPostponeEdges(node)) {
                        addAllRelatedNodes(to, relatedNode, includePostponedEdges)
                    }
                }
            }
        }
    }
}
