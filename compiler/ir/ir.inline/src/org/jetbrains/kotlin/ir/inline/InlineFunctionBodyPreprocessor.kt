/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.inline

import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.types.impl.IrStarProjectionImpl
import org.jetbrains.kotlin.ir.types.impl.buildSimpleType
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.utils.memoryOptimizedMap

/**
 * @property typeArguments
 * A map of type parameter symbols to the corresponding types, used for substituting type parameters during inlining.
 * There are 3 cases that can be encountered:
 *   1. The type parameter symbol exists in the map, but the value is null => ERASE the type.
 *   2. The type parameter symbol exists in the map, and there is a non-null value => SUBSTITUTE the type.
 *   3. The type parameter symbol does not exist in the map => LEAVE_AS_IS.
 *
 * @property outerScopeParameters
 * A set of type parameters that lie outside inline function.
 * These parameters must be removed from the type of local class that is declared inside inline function.
 * See `typeParameterRemoverInLocalClasses` for details.
 */
internal class InlineFunctionBodyPreprocessor(
    val typeArguments: Map<IrTypeParameterSymbol, IrType?>,
    val outerScopeParameters: Set<IrTypeParameterSymbol>,
) {
    @Suppress("UNCHECKED_CAST")
    private val parametersToSubstitute: Map<IrTypeParameterSymbol, IrType> =
        typeArguments.filterValues { it != null } as Map<IrTypeParameterSymbol, IrType>
    private val parametersToErase: Set<IrTypeParameterSymbol> = typeArguments.filter { it.value == null }.keys

    fun preprocess(irElement: IrFunction): IrFunction {
        // Create new symbols.
        irElement.acceptVoid(symbolRemapper)

        // Copy IR.
        val result = irElement.transform(copier, data = null) as IrFunction

        result.patchDeclarationParents(irElement.parent)

        // Make all arguments regular and noinline if needed.
        for ([originalParameter, newParameter] in irElement.parameters.zip(result.parameters)) {
            newParameter.kind = IrParameterKind.Regular
            // It can become inline accidentally because of substitution of type parameter to inline function
            // To revert it we mark it as noinline explicitly
            if (!originalParameter.isInlineParameter() && newParameter.isInlineParameter()) {
                newParameter.isNoinline = true
            }
        }

        return result
    }

    private val symbolRemapper = object : DeepCopySymbolRemapper() {
        override fun getReferencedTypeParameter(symbol: IrTypeParameterSymbol): IrClassifierSymbol {
            // erased symbols can't come here, except for a single case - inside typeOf call type argument.
            // in all other cases they would be substituted before coming here. For typeOf we need to just keep them as is,
            // so let's do it.
            if (symbol in parametersToErase) return symbol
            return super.getReferencedTypeParameter(symbol)
        }
    }

    /**
     * Type arguments of a type that represents a class consist of
     * * type parameters of that class
     * * type parameters of all the outer scopes (an outer class or an outer function)
     *
     * For example
     * ```
     * inline fun <R> test(r: R) = object { // anomymous object capture `R`
     *     fun run(): R {
     *         class Local() { // `Local` captures `R`
     *             fun foo(): R = r
     *         }
     *         return Local().foo() // Here the result typy of `Local()` call is `Local<R>` despite the fact that `Local` has no type parameters.
     *     }
     * }
     * ```
     *
     * When a class is inlined its scope changes, so the `IrType` of that class must also be changed.
     * We remove these out of scope type parameters of a type with this substitutor.
     */
    private val typeParameterRemoverInLocalClasses: AbstractIrTypeSubstitutor = object : AbstractIrTypeSubstitutor() {
        private val cache: MutableMap<IrClassSymbol, List<IrTypeParameter>> = mutableMapOf()

        private fun remapTypeArguments(arguments: List<IrTypeArgument>): List<IrTypeArgument>? {
            var anyChanged = false
            val result = arguments.memoryOptimizedMap {
                val remappedArgument = remapTypeArgument(it)
                if (remappedArgument != it) anyChanged = true
                remappedArgument
            }
            return if (anyChanged) result else null
        }

        private fun remapTypeArgument(typeArgument: IrTypeArgument): IrTypeArgument {
            return when (typeArgument) {
                is IrTypeProjection -> makeTypeProjection(substitute(typeArgument.type), typeArgument.variance)
                is IrStarProjection -> typeArgument
            }
        }

        override fun substitute(type: IrType): IrType {
            if (type !is IrSimpleType) return type
            if (symbolRemapper.getReferencedClassifier(type.classifier) == type.classifier) {
                val newArgs = remapTypeArguments(type.arguments) ?: return type
                return type.buildSimpleType { arguments = newArgs }
            }

            val localClass = type.classifier as? IrClassSymbol ?: return type

            val typeParameters = cache.getOrPut(localClass) { extractTypeParameters(localClass.owner) }
            val newArgs = typeParameters.zip(type.arguments)
                .filter { [typeParameter, _] -> typeParameter.symbol !in outerScopeParameters }
                .map { [_, arg] -> remapTypeArgument(arg) }
            return type.buildSimpleType { arguments = newArgs }
        }
    }

    private val nonReifiedTypeParameterSubstitutor: AbstractIrTypeSubstitutor = object : BaseIrTypeSubstitutor() {
        private val inProgress = mutableSetOf<IrTypeParameterSymbol>()
        // We need to avoid computing erasures for unused parameters, as they still exist in functions
        // loaded from klibs, but computing erasure would lead to exception because of unbound symbols
        // in super-types. So we cache them on-demand instead of computing in advance.
        private val erasureCache = mutableMapOf<IrTypeParameterSymbol, IrType>()
        override fun getSubstitutionArgument(typeParameter: IrTypeParameterSymbol): IrTypeArgument {
            if (typeParameter !in parametersToErase) return typeParameter.defaultType
            // We have found a type with recursive upper bound. Let's erase it to star at some point.
            // That's not correct, but the best we can do.
            if (typeParameter in inProgress) return IrStarProjectionImpl
            return erasureCache.getOrPut(typeParameter) {
                // Pick the (necessarily unique) non-interface upper bound if it exists.
                val superTypes = typeParameter.owner.superTypes
                val superClass = superTypes.firstOrNull {
                    it.classOrNull?.owner?.isInterface == false
                }
                val upperBound = superClass ?: superTypes.first()
                inProgress.add(typeParameter)
                // Note: an upper bound can be another type parameter, and it can be reified.
                // So we need to call [allTypeParameterSubstitutor], not just substitute recursively by ourselves.
                // As this remapper is chained, it can call this remapper back if needed.
                val substitutedUpperBound = allTypeParameterSubstitutor.substitute(upperBound)
                inProgress.remove(typeParameter)
                substitutedUpperBound
            }
        }

        override fun isEmptySubstitution(): Boolean {
            return parametersToErase.isEmpty()
        }
    }
    private val reifiedTypeParameterSubstitutor = IrTypeSubstitutor(parametersToSubstitute, allowEmptySubstitution = true)

    /**
     * There are several types of classifiers that can happen inside the tree:
     * * Classes defined outside the inline function (should be kept as is, can be unbound)
     * * Local classes defined inside the inline function (need to be replaced with copied local class symbol)
     * * Type parameters that need to be substituted (reified type parameters)
     * * Type parameters that need to be erased (non-reifed type parameters and some type parameters of outer scopes)
     * * Type parameters that need to be kept as is (type parameters of common outer scopes of inline function and its call-site)
     * * Type parameters that need to be remapped to type parameter of copied function (reified in case of storing to klib)
     *
     * Also, there is a special case -- in typeOf function type argument position type parameters that are not substituted need to be kept as is.
     *
     * To achieve this, we have several type substitutors and use appropriate ones in different places.
     *
     * 1. [typeParameterRemoverInLocalClasses] removes type parameters from local classes that will become out of scope.
     * 2. [nonReifiedTypeParameterSubstitutor] substitutes type parameters with their erasure, when it's required
     * 3. [reifiedTypeParameterSubstitutor] substitutes type parameters with their call-site value when it's required.
     * 4. [allTypeParameterSubstitutor] does 1, 2 and 3 at the same time.
     * 5. Type remapper within [DeepCopyIrTreeWithSymbols] remaps all kinds of local symbols (both type parameters and local classes)
     *    * [symbolRemapper] is it's part, and can be used separately if needed to do this substitution on classifiers.
     *    * As a special case [symbolRemapper] keeps references to erased symbols in place. See comments inside it for details.
     */
    private val allTypeParameterSubstitutor = typeParameterRemoverInLocalClasses
        .chainedWith(reifiedTypeParameterSubstitutor)
        .chainedWith(nonReifiedTypeParameterSubstitutor)

    private val copier = object : DeepCopyIrTreeWithSymbols(symbolRemapper, null) {

        override fun remapTypeImpl(type: IrType): IrType {
            return super.remapTypeImpl(allTypeParameterSubstitutor.substitute(type))
        }

        override fun visitCall(expression: IrCall): IrCall {
            return super.visitCall(expression).also {
                if (expression.symbol.isTypeOfIntrinsic()) {
                    // We need to call super.remap here because we need to remap local classes.
                    it.typeArguments[0] = super.remapTypeImpl(reifiedTypeParameterSubstitutor.substitute(expression.typeArguments[0]!!))
                }
            }
        }

        override fun visitClassReference(expression: IrClassReference): IrClassReference {
            return super.visitClassReference(expression).also {
                val symbol = expression.symbol
                if (symbol is IrTypeParameterSymbol) {
                    val replacement = reifiedTypeParameterSubstitutor.getSubstitutionArgument(symbol)?.typeOrFail?.classifierOrFail ?: symbol
                    it.symbol = symbolRemapper.getReferencedClassifier(replacement)
                }
            }
        }
    }

}
