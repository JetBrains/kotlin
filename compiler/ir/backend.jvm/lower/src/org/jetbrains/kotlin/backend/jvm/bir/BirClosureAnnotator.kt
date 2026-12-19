/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.util.isLocal

internal class BirClosure(val capturedValues: List<BirValueDeclaration>, val capturedTypeParameters: List<BirTypeParameter>)

/**
 * `ClosureAnnotator.ClosureBuilder` on BIR. Type parameters are kept as IR declarations, which is what types refer to.
 */
internal class BirClosureBuilder(val owner: BirDeclaration?) {
    private val capturedValues = LinkedHashSet<BirValueDeclaration>()
    private val declaredValues = HashSet<BirValueDeclaration>()
    private val includes = LinkedHashSet<BirClosureBuilder>()

    private val potentiallyCapturedTypeParameters = HashSet<IrTypeParameter>()
    private val capturedTypeParameters = LinkedHashSet<IrTypeParameter>()

    private var closure: BirClosure? = null

    /**
     * Solves the system of equations for the dependent closures:
     * closure[V] = captured(V) + { closure[U] | U <- included(V) } - declared(V)
     */
    fun buildClosure(session: BirSession): BirClosure {
        closure?.let { return it }

        val work = collectConnectedClosures()

        do {
            var changes = false
            for (c in work) {
                if (c.updateFromIncluded()) {
                    changes = true
                }
            }
        } while (changes)

        for (c in work) {
            c.closure = BirClosure(c.capturedValues.toList(), c.capturedTypeParameters.map { session.birOf(it) as BirTypeParameter })
        }

        return closure ?: error("Closure should have been built")
    }

    private fun collectConnectedClosures(): List<BirClosureBuilder> {
        val connected = LinkedHashSet<BirClosureBuilder>()
        fun collectRec(current: BirClosureBuilder) {
            for (included in current.includes) {
                if (included.closure == null && connected.add(included)) {
                    collectRec(included)
                }
            }
        }
        connected.add(this)
        collectRec(this)
        return connected.toList().asReversed()
    }

    private fun updateFromIncluded(): Boolean {
        require(closure == null) { "Closure has already been built" }
        val capturedValuesBefore = capturedValues.size
        val capturedTypeParametersBefore = capturedTypeParameters.size
        for (subClosure in includes) {
            subClosure.capturedValues.filterTo(capturedValues) { isExternal(it) }
            subClosure.capturedTypeParameters.filterTo(capturedTypeParameters) { isExternal(it) }
        }

        return capturedValues.size != capturedValuesBefore ||
                capturedTypeParameters.size != capturedTypeParametersBefore
    }

    fun include(includingBuilder: BirClosureBuilder) {
        includes.add(includingBuilder)
    }

    fun declareVariable(valueDeclaration: BirValueDeclaration?) {
        if (valueDeclaration != null) {
            declaredValues.add(valueDeclaration)
            seeType(valueDeclaration.type)
        }
    }

    fun seeVariable(value: BirValueDeclaration) {
        if (isExternal(value)) {
            capturedValues.add(value)
        }
    }

    private fun isExternal(valueDeclaration: BirValueDeclaration): Boolean = !declaredValues.contains(valueDeclaration)

    private fun isExternal(typeParameter: IrTypeParameter): Boolean = potentiallyCapturedTypeParameters.contains(typeParameter)

    fun addPotentiallyCapturedTypeParameter(param: IrTypeParameter) {
        potentiallyCapturedTypeParameters.add(param)
    }

    fun seeType(type: IrType) {
        if (type !is IrSimpleType) return
        val classifier = type.classifier
        if (classifier is IrTypeParameterSymbol && isExternal(classifier.owner) && capturedTypeParameters.add(classifier.owner))
            classifier.owner.superTypes.forEach(::seeType)
        type.arguments.forEach {
            (it as? IrTypeProjection)?.type?.let(::seeType)
        }
    }
}

/**
 * `ClosureAnnotator` on BIR: collects the closures of the classes and functions in [root], which is a body of [declaration].
 * The elements are visited in the order of the IR visitor, which gives the order of the captured values.
 */
internal class BirClosureAnnotator(
    root: BirElementBase,
    declaration: BirDeclaration,
    private val closureBuilders: MutableMap<BirDeclaration, BirClosureBuilder>,
    private val session: BirSession,
) {
    private val rootClosureBuilder: BirClosureBuilder =
        declaration.closureBuilderOrNull ?: declaration.parentClosureBuilder ?: BirClosureBuilder(null)

    init {
        Collector(rootClosureBuilder).visitElement(root)
    }

    fun getClosure(declaration: BirDeclaration): BirClosure =
        (closureBuilders[declaration] ?: throw AssertionError("No closure builder for passed declaration")).buildClosure(session)

    private fun includeInParent(builder: BirClosureBuilder) {
        // Functions and classes are not included in a parent function when they are declared but when they are used.
        val parentBuilder = builder.owner?.parentClosureBuilder
        if (parentBuilder != null && parentBuilder.owner !is BirFunction) {
            parentBuilder.include(builder)
        }
    }

    private val BirClass.closureBuilder: BirClosureBuilder
        get() = closureBuilders.getOrPut(this) {
            val closureBuilder = BirClosureBuilder(this)

            collectPotentiallyCapturedTypeParameters(closureBuilder)

            closureBuilder.declareVariable(this.thisReceiver)
            if (this.isInner) {
                val receiver = when (val parent = this.parent) {
                    is BirClass -> parent.thisReceiver
                    else -> error("unexpected parent $parent")
                }
                closureBuilder.declareVariable(receiver)
                includeInParent(closureBuilder)
            }

            this.declarations.firstOrNull { it is BirConstructor && it.isPrimary }?.let {
                val constructor = it as BirConstructor
                constructor.nonDispatchParameters.forEach { v -> closureBuilder.declareVariable(v) }
            }

            closureBuilder
        }

    private val BirFunction.closureBuilder: BirClosureBuilder
        get() = closureBuilders.getOrPut(this) {
            val closureBuilder = BirClosureBuilder(this)

            collectPotentiallyCapturedTypeParameters(closureBuilder)

            this.parameters.forEach { closureBuilder.declareVariable(it) }
            closureBuilder.seeType(this.returnType)

            if (this is BirConstructor) {
                val constructedClass = this.parent as BirClass
                closureBuilder.declareVariable(constructedClass.thisReceiver)

                // The closure of the class is a part of the closure of the constructor.
                val classBuilder = constructedClass.closureBuilder
                closureBuilder.include(classBuilder)
            }

            closureBuilder
        }

    private fun collectPotentiallyCapturedTypeParameters(closureBuilder: BirClosureBuilder) {
        var current = closureBuilder.owner?.parentClosureBuilder
        while (current != null) {
            val container = current.owner

            if (container is BirTypeParametersContainer) {
                for (typeParameter in container.typeParameters) {
                    closureBuilder.addPotentiallyCapturedTypeParameter(typeParameter.irSymbolOwner())
                }
            }

            current = container?.parentClosureBuilder
        }
    }

    private val BirDeclaration.parentClosureBuilder: BirClosureBuilder?
        get() = when (val p = parent) {
            is BirClass -> p.closureBuilder
            is BirFunction -> p.closureBuilder
            is BirDeclaration -> p.parentClosureBuilder
            else -> null
        }

    private val BirDeclaration.closureBuilderOrNull: BirClosureBuilder?
        get() = when (this) {
            is BirClass -> closureBuilder
            is BirFunction -> closureBuilder
            else -> null
        }

    private fun processMemberAccess(declaration: BirDeclaration, parentClosure: BirClosureBuilder) {
        if ((session.irIdentityOf(declaration) as IrDeclaration).isLocal) {
            if (declaration is BirSimpleFunction && declaration.visibility != DescriptorVisibilities.LOCAL) {
                return
            }

            declaration.closureBuilderOrNull?.let { parentClosure.include(it) }
        }
    }

    private inner class Collector(private var data: BirClosureBuilder) : BirVisitor() {
        private fun visitChildren(element: BirElementBase, childrenData: BirClosureBuilder) {
            val saved = data
            data = childrenData
            element.acceptChildren(this)
            data = saved
        }

        override fun visitElement(element: BirElementBase) {
            val data = data
            when (element) {
                is BirClass -> visitChildren(element, element.closureBuilder)
                is BirFunction -> {
                    val closureBuilder = element.closureBuilder
                    visitChildren(element, closureBuilder)
                    includeInParent(closureBuilder)
                }
                is BirTypeParameter -> {
                    for (superType in element.superTypes) {
                        data.seeType(superType)
                    }
                }
                is BirVariable -> {
                    data.declareVariable(element)
                    element.acceptChildren(this)
                }
                is BirExpression -> {
                    if (element is BirValueAccessExpression) data.seeVariable(element.symbol.owner)
                    element.acceptChildren(this)
                    val typeParameterContainerScopeBuilder = (data.owner as? BirConstructor)?.closureBuilder ?: data
                    typeParameterContainerScopeBuilder.seeType(element.type)
                    when (element) {
                        is BirFunctionAccessExpression -> processMemberAccess(element.symbol.owner, data)
                        is BirFunctionReference -> processMemberAccess(element.symbol.owner, data)
                        is BirFunctionExpression -> processMemberAccess(element.function, data)
                        is BirRichFunctionReference -> processMemberAccess(element.invokeFunction, data)
                        is BirRichPropertyReference -> {
                            processMemberAccess(element.getterFunction, data)
                            element.setterFunction?.let { processMemberAccess(it, data) }
                        }
                        is BirPropertyReference -> {
                            element.getter?.let { processMemberAccess(it.owner, data) }
                            element.setter?.let { processMemberAccess(it.owner, data) }
                        }
                        else -> {}
                    }
                }
                else -> element.acceptChildren(this)
            }
        }
    }
}
