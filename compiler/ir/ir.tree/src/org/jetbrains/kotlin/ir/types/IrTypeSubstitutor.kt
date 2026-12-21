/*
 * Copyright 2010-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.types

import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.impl.*
import org.jetbrains.kotlin.ir.util.AbstractTypeRemapper
import org.jetbrains.kotlin.ir.util.TypeRemapper
import org.jetbrains.kotlin.ir.util.chainedWith
import org.jetbrains.kotlin.ir.util.eraseTypeParameters
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.superTypes
import org.jetbrains.kotlin.types.TypeSubstitutor
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.types.model.TypeSubstitutorMarker
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.memoryOptimizedMap

abstract class AbstractIrTypeSubstitutor : TypeSubstitutorMarker, TypeRemapper {

    companion object {
        /**
         * Returns a substitutor, which would be able to substitute type parameters of [parentClass]
         * and all classes in between with arguments of [type].
         *
         * Returns null, if [type] is not subclass of [parentClass]
         */
        fun forSuperClass(parentClass: IrClassSymbol, type: IrSimpleType): TypeRemapper? {
            return forSuperClass(parentClass, type.classifier)?.chainedWith(forType(type))
        }

        /**
         * Returns a substitutor, which would be able to substitute type parameters of [parentClass]
         * and all classes in between with type parameters of [childClass].
         *
         * Returns null, if [childClass] is not subclass of [parentClass]
         */
        fun forSuperClass(parentClass: IrClassSymbol, childClass: IrClassifierSymbol): TypeRemapper? {
            if (parentClass == childClass) return TypeRemapper.Empty
            return createSupertypeSubstitutor(parentClass, childClass)
        }

        /**
         * Returns a substitutor, which would be able to substitute type parameters
         * of [IrType::classifier] of the given type with its arguments.
         *
         * The type parameters are those of the class itself followed by the ones captured from the enclosing declarations,
         * see [extractTypeParameters]. They are matched with the arguments of the type by position.
         *
         * The number of arguments is supposed to be equal to the number of type parameters. The cases below are bugs,
         * which are tolerated here only as a safeguard:
         * - The type may have no arguments for some of the captured type parameters. For example, [starProjectedType] of
         *   an anonymous object declared in a generic function has no arguments at all.
         * - The type may have more arguments than the class has type parameters, if a lowering has moved the class to a declaration
         *   where some of the captured type parameters are not available. For example, on JVM, an anonymous object in the default
         *   value of a parameter of a generic member function is moved to a static function, which has no type parameters
         *   of the containing class.
         *
         * A type parameter that has no argument is not substituted, and an argument that has no type parameter is ignored.
         */
        fun forType(type: IrSimpleType): TypeRemapper {
            val clazz = type.classOrNull ?: return TypeRemapper.Empty
            val substitution = extractTypeParameters(clazz.owner)
                .zip(type.arguments) { typeParameter, argument -> typeParameter.symbol to argument }
                .toMap()
            if (substitution.isEmpty()) return Empty
            return IrTypeSubstitutor(substitution, allowEmptySubstitution = true)
        }
    }
}

/**
 * A base class for IrTypeParameter -> IrTypeArgument mappings.
 *
 * Used to substitute type parameters with type arguments, e.g. to:
 * * Get a return type of function based on its arguments
 * * Replace class type parameters with its declarations side arguments
 *
 * Replacements can be type projections, in case top-level result is projection, it got approximated:
 * * in/out got approximated to the type without projection
 * * star got approximated to replaced original type parameter upper bound
 *
 * Type annotations are merged by default between annotations on parameter usage and replacements,
 * this behavior can be overridden by inheritors, other annotations are copied as-is.
 *
 * When possible, types are not recreated, but the existing object is reused
 */
abstract class BaseIrTypeSubstitutor : AbstractTypeRemapper() {
    abstract fun getSubstitutionArgument(typeParameter: IrTypeParameterSymbol): IrTypeArgument?

    abstract fun isEmptySubstitution(): Boolean

    final override fun remapTypeOrNull(type: IrType): IrType? {
        if (isEmptySubstitution()) return null
        return when (val result = remapTypeArgumentOrNull(type)) {
            null -> null
            is IrStarProjection -> type.eraseTypeParameters()
            is IrTypeProjection -> result.type
        }
    }

    protected open fun IrType.mergeAnnotations(annotations: List<IrAnnotation>): IrType =
        addAnnotations(annotations)

    private fun substituteTypeOrNull(irType: IrType): IrTypeArgument? {
        if (irType !is IrSimpleType) return null

        val classifier = irType.classifier
        if (classifier is IrTypeParameterSymbol) {
            return when (val typeArgument = getSubstitutionArgument(classifier)) {
                null -> null
                is IrStarProjection -> typeArgument
                is IrTypeProjection -> makeTypeProjection(
                    typeArgument.type.mergeNullability(irType).mergeAnnotations(irType.annotations),
                    typeArgument.variance,
                )
            }
        }
        return remapRecursively(irType, newClassifier = null, newAnnotations = null, fixedTypeArguments = null)
    }

    override fun remapTypeArgumentOrNull(typeArgument: IrTypeArgument): IrTypeArgument? {
        return when (typeArgument) {
            is IrStarProjection -> null
            is IrTypeProjection -> when (val replacement = substituteTypeOrNull(typeArgument.type)) {
                null -> null
                is IrStarProjection -> replacement
                is IrTypeProjection -> makeTypeProjection(
                    replacement.type, TypeSubstitutor.combine(typeArgument.variance, replacement.variance)
                )
            }
        }
    }
}

class IrTypeSubstitutor(
    private val substitution: Map<IrTypeParameterSymbol, IrTypeArgument>,
    private val allowEmptySubstitution: Boolean = false
) : BaseIrTypeSubstitutor() {
    constructor(
        typeParameters: List<IrTypeParameterSymbol>,
        typeArguments: List<IrTypeArgument>,
        allowEmptySubstitution: Boolean = false,
    ) : this(typeParameters.zip(typeArguments).toMap(), allowEmptySubstitution) {
        check(typeParameters.size == typeArguments.size) {
            "Unexpected number of type arguments: ${typeArguments.size}\n" +
                    "Type parameters are:\n" +
                    typeParameters.joinToString(separator = "\n") { it.owner.render() } +
                    "Type arguments are:\n" +
                    typeArguments.joinToString(separator = "\n") { it.render() }
        }
    }

    override fun getSubstitutionArgument(typeParameter: IrTypeParameterSymbol): IrTypeArgument? =
        substitution[typeParameter]
            ?: runIf(!allowEmptySubstitution) { error("Unsubstituted type parameter: ${typeParameter.owner.render()}") }

    override fun isEmptySubstitution(): Boolean = substitution.isEmpty()
}

internal class IrCapturedTypeSubstitutor(
    typeParameters: List<IrTypeParameterSymbol>,
    typeArguments: List<IrTypeArgument>,
    capturedTypes: List<IrCapturedType?>,
) : BaseIrTypeSubstitutor() {
    init {
        assert(typeArguments.size == typeParameters.size)
        assert(capturedTypes.size == typeParameters.size)
    }

    private val oldSubstitution = typeParameters.zip(typeArguments).toMap()
    private val capturedSubstitution = typeParameters.zip(capturedTypes).toMap()

    override fun getSubstitutionArgument(typeParameter: IrTypeParameterSymbol): IrTypeArgument {
        return capturedSubstitution[typeParameter]?.let { makeTypeProjection(it, Variance.INVARIANT) }
            ?: oldSubstitution[typeParameter]
            ?: throw AssertionError("Unsubstituted type parameter: ${typeParameter.owner.render()}")
    }

    override fun isEmptySubstitution(): Boolean = oldSubstitution.isEmpty()
}

private fun createSupertypeSubstitutor(parentClass: IrClassSymbol, childClass: IrClassifierSymbol): TypeRemapper? {
    val visited = mutableSetOf<IrClassifierSymbol>()

    fun find(childClass: IrClassifierSymbol): TypeRemapper? {
        if (childClass == parentClass) return TypeRemapper.Empty
        if (!visited.add(childClass)) return null

        for (superType in childClass.superTypes().filterIsInstance<IrSimpleType>()) {
            val otherSubstitutor = find(superType.classifier) ?: continue
            return otherSubstitutor.chainedWith(AbstractIrTypeSubstitutor.forType(superType))
        }
        return null
    }

    return find(childClass)
}
