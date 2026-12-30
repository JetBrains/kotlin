/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin

import org.jetbrains.kotlin.util.ArrayLiteralResolution

/**
 * The qualified name of [KtFakeSourceElementKind] followed by a dot, or `null` if qualified names are not available.
 */
private val fakeSourceElementKindNamePrefix: String? = KtFakeSourceElementKind::class.qualifiedName?.let { "$it." }

/**
 * The kind of [KtSourceElement], used to distinguish different source elements backed by the same real source.
 *
 * Source elements must be distinct, and the kind contributes to this distinction. See [KtSourceElement] for more information.
 */
sealed class KtSourceElementKind {
    abstract val shouldSkipErrorTypeReporting: Boolean
}

data object KtRealSourceElementKind : KtSourceElementKind() {
    override val shouldSkipErrorTypeReporting: Boolean
        get() = false
}

/**
 * When an element has a kind of [KtFakeSourceElementKind] it means that the relevant FIR element was created synthetically. And while this
 * definition might look a bit vague because, for example, the raw FIR builder might create a lot of "synthetic" things and we don't want to
 * treat all of them as "fake" (like `when`s created from `if`s), there is a criteria that ultimately means that one needs to use
 * [KtFakeSourceElementKind], and it's the situation when several FIR elements might share the same real source element.
 *
 * And vice versa, [KtRealSourceElementKind] means that there's a single FIR node in the resulting tree that has the same source element.
 *
 * Source elements must be distinct, and the kind contributes to this distinction. See [KtSourceElement] for more information.
 */
sealed class KtFakeSourceElementKind(final override val shouldSkipErrorTypeReporting: Boolean = false) : KtSourceElementKind() {
    /**
     * The full name of the fake source element kind. It includes its own simple name and the names of the complete nested hierarchy of
     * outer fake source element kinds, excluding [KtFakeSourceElementKind].
     *
     * For example, [EnumGeneratedDeclaration.ValuesFunction.ReturnType] has the full name
     * `EnumGeneratedDeclaration.ValuesFunction.ReturnType`.
     */
    private val fullName: String
        get() {
            val kindClass = this::class
            val qualifiedName = kindClass.qualifiedName ?: return kindClass.simpleName.orEmpty()
            val prefix = fakeSourceElementKindNamePrefix ?: return qualifiedName
            return qualifiedName.removePrefix(prefix)
        }

    override fun toString(): String = fullName

    /**
     * for some fir expression implicit return typeRef is generated
     * some of them are: break, continue, return, throw, string concat,
     * destruction parameters, function literals, explicitly boolean expressions
     */
    object ImplicitTypeRef : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * for errors on smartcast types then the type is brought in by an implicit this receiver expression
     */
    object ImplicitThisReceiverExpression : KtFakeSourceElementKind()

    /**
     * for implicit context parameter arguments of calls.
     */
    object ImplicitContextParameterArgument : KtFakeSourceElementKind()

    /**
     * for type arguments that were inferred as opposed to specified
     * explicitly via `<>`
     */
    object ImplicitTypeArgument : KtFakeSourceElementKind()

    /**
     * for ConeErrorTypes seen through a typealias expansion
     */
    object ErroneousTypealiasExpansion : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * for return types of anonymous functions, because ImplicitTypeRef
     * may sometimes hide the diagnostic turning red code into green
     */
    object ImplicitFunctionReturnType : KtFakeSourceElementKind()

    /**
     * for each class special class self type ref is created
     * and have a fake source referencing it
     */
    object ClassSelfTypeRef : KtFakeSourceElementKind()

    /**
     * FirErrorTypeRef may be built using unresolved firExpression
     * and have a fake source referencing it
     */
    object ErrorTypeRef : KtFakeSourceElementKind()

    /**
     * For the function type kept as the partially resolved type ref of an incomplete function type (`context(A)` or `context(A) B`
     * without the parameter list and the arrow). It refers to the whole type reference, which is the source of the error type ref.
     * Diagnostics are not reported on it, but its nested type refs are checked as in a complete function type.
     */
    object IncompleteFunctionType : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * For properties without accessors, FIR generates default getters and setters, as well as default backing fields.
     */
    sealed class DefaultAccessor : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true) {
        /**
         * A default backing field. Its real source is the property or return type reference (for the backing field's return type).
         *
         * The backing field is a default "accessor" for historical reasons: The same `DefaultAccessor` fake element kind was applied not
         * only to default getters and setters, but also to default backing fields.
         */
        object BackingField : DefaultAccessor()

        /**
         * A default getter. Its real source is the property.
         */
        object Getter : DefaultAccessor()

        /**
         * A default setter. Its real source is the property.
         */
        object Setter : DefaultAccessor() {
            /**
             * The value parameter of a default [Setter]. Its real source is the property.
             */
            object ValueParameter : DefaultAccessor()
        }
    }

    /**
     * For delegated properties, FIR generates getters and setters with calls to the delegate, which are covered by the various fake
     * source element kinds defined in this class.
     */
    sealed class DelegatedPropertyAccessor : KtFakeSourceElementKind() {
        /**
         * The delegate expression of a delegated property. Its real source is the call that creates the delegate.
         */
        object DelegateExpression : DelegatedPropertyAccessor()

        /**
         * The delegate field of a delegated property. Its source refers to the call that creates the delegate.
         */
        object DelegatedPropertyDelegateField : DelegatedPropertyAccessor()

        /**
         * A delegated property getter. Its real source is the explicit getter declaration if present, or otherwise the call that creates
         * the delegate.
         */
        object Getter : DelegatedPropertyAccessor()

        /**
         * A delegated property setter. Its real source is the explicit setter declaration if present, or otherwise the call that creates
         * the delegate.
         */
        object Setter : DelegatedPropertyAccessor() {
            /**
             * The value parameter of a delegated property [Setter]. Its real source is the explicit setter declaration if present, or
             * otherwise the call that creates the delegate.
             */
            object ValueParameter : DelegatedPropertyAccessor()
        }
    }

    /**
     * for kt classes without implicit primary constructor one is generated
     * with a fake source which refers to containing class
     */
    object ImplicitConstructor : KtFakeSourceElementKind()

    /**
     * for constructor type parameters, because they refer to the same source
     * as the class type parameters themselves
     */
    object ConstructorTypeParameter : KtFakeSourceElementKind()

    /**
     * for a type parameter created for a `where` constraint on a name that is not a declared type parameter,
     * the source refers to the first constraint subject with this name
     */
    object DanglingTypeParameter : KtFakeSourceElementKind()

    /**
     * for constructors which do not have delegated constructor call the fake one is generated
     * with a fake sources which refers to the original constructor
     */
    object DelegatingConstructorCall : KtFakeSourceElementKind()

    /**
     * for enum entry with bodies the initializer in a form of anonymous object is generated
     * with a fake sources which refers to the enum entry
     */
    object EnumInitializer : KtFakeSourceElementKind()

    /**
     *  for lambdas with implicit return the return statement is generated which is labeled
     *  with a fake sources which refers to the target expression
     */
    object GeneratedLambdaLabel : KtFakeSourceElementKind()

    /**
     * for error element which is created for dangling modifier lists
     */
    object DanglingModifierList : KtFakeSourceElementKind()

    /** for lambdas & functions with expression bodies the return statement is added
     * with a fake sources which refers to the return target
     */
    sealed class ImplicitReturn : KtFakeSourceElementKind() {
        object FromExpressionBody : ImplicitReturn()

        object FromLastStatement : ImplicitReturn()
    }

    sealed class ImplicitUnit : KtFakeSourceElementKind() {
        /** this source is used for implicit returns from empty lambdas {}
         * fake source refers to the lambda expression
         */
        object ForEmptyLambda : ImplicitUnit()

        /** this source is used for 'return' without given value converted to 'return Unit'
         * fake source refers to the return statement
         */
        object Return : ImplicitUnit()

        /** this source is used for `a[i] = b` or `a[i] += b` converted to `{ a[i] = b; Unit }`
         * fake source refers to the assignment statement
         */
        object IndexedAssignmentCoercion : ImplicitUnit()
    }

    /**
     * delegates are wrapped into FirWrappedDelegateExpression
     * with a fake sources which refers to delegated expression
     */
    object WrappedDelegate : KtFakeSourceElementKind()

    /**
     *  `for (i in list) { println(i) }` is converted to
     *  ```
     *  val <iterator>: = list.iterator()
     *  while(<iterator>.hasNext()) {
     *    val i = <iterator>.next()
     *    println(i)
     *  }
     *  ```
     *  where the generated WHILE loop has source element of initial FOR loop,
     *  other generated elements are marked as fake ones
     */
    object DesugaredForLoop : KtFakeSourceElementKind()

    object ImplicitInvokeCall : KtFakeSourceElementKind()

    /**
     * Consider an atomic qualified access like `i`. In the FIR tree, both the FirQualifiedAccessExpression and its calleeReference uses
     * `i` as the source. Hence, this fake kind is set on the `calleeReference` to make sure no PSI element is shared by multiple FIR
     * elements. This also applies to `this` and `super` references.
     */
    object ReferenceInAtomicQualifiedAccess : KtFakeSourceElementKind()

    /**
     * For enum classes, FIR generates the `valueOf()` and `values()` functions, which are covered by the various fake source element kinds
     * defined in this class.
     */
    sealed class EnumGeneratedDeclaration : KtFakeSourceElementKind() {
        /**
         * The source kind of an enum class's `values()` function. Its real source is the corresponding enum class.
         */
        object ValuesFunction : EnumGeneratedDeclaration() {
            /**
             * The source kind of a return type reference of the generated [ValuesFunction]. Its real source is the corresponding enum
             * class.
             */
            object ReturnType : EnumGeneratedDeclaration()
        }

        /**
         * The source kind of an enum class's `valueOf()` function. Its real source is the corresponding enum class.
         */
        object ValueOfFunction : EnumGeneratedDeclaration() {
            /**
             * The source kind of the return type reference of the generated [ValueOfFunction]. Its real source is the corresponding
             * enum class.
             */
            object ReturnType : EnumGeneratedDeclaration()

            /**
             * The source kind of the parameter of the generated [ValueOfFunction]. Its real source is the corresponding enum class.
             */
            object Parameter : EnumGeneratedDeclaration()

            /**
             * The source kind of the parameter type reference of the generated [ValueOfFunction]. Its real source is the corresponding enum
             * class.
             */
            object ParameterType : EnumGeneratedDeclaration()
        }

        /**
         * The source kind of an enum class's `entries` property. Its real source is the corresponding enum class.
         */
        object EntriesProperty : EnumGeneratedDeclaration() {
            /**
             * The source kind of the return type of the [EntriesProperty]. Its real source is the corresponding enum class.
             */
            object ReturnType : EnumGeneratedDeclaration()

            /**
             * The source kind of the getter of the [EntriesProperty]. Its real source is the corresponding enum class.
             */
            object Getter : EnumGeneratedDeclaration() {
                /**
                 * The source kind of the return type of the [Getter]. Its real source is the corresponding enum class.
                 */
                object ReturnType : EnumGeneratedDeclaration()
            }
        }

        /**
         * The source kind of the enum class's `clone()` function, which may be injected on non-JVM platforms. Its real source is the
         * corresponding enum class.
         */
        object CloneFunction : EnumGeneratedDeclaration()
    }

    /**
     * for enum classes we can have an implicit supertype ref to `Enum` with a fake source.
     */
    object EnumSuperTypeRef : KtFakeSourceElementKind()

    /**
     * for record classes we can have an implicit supertype ref to `Record` with a fake source.
     */
    object RecordSuperTypeRef : KtFakeSourceElementKind()

    /**
     * `when (x) { "abc" -> 42 }` --> `when(val $subj = x) { $subj == "abc" -> 42 }`
     * where `$subj == "abc"` and `$subj` have fake source which refers to `"abc"`.
     */
    object WhenCondition : KtFakeSourceElementKind()

    /**
     * For code fragments, FIR generates a `FirCodeFragment` declaration. For type code fragments, FIR additionally generates a synthetic
     * anonymous function holding the type reference (see [TypeCodeFragment]). The various fake source element kinds defined in this class
     * cover these generated FIR elements. Their real source is the corresponding `KtCodeFragment`.
     */
    sealed class CodeFragment : KtFakeSourceElementKind() {
        /**
         * The source kind of the `FirCodeFragment` declaration itself. Its real source is the corresponding `KtCodeFragment`.
         */
        object CodeFragmentDeclaration : CodeFragment()

        /**
         * For `KtTypeCodeFragment`s, FIR generates a synthetic anonymous function holding the type reference.
         */
        sealed class TypeCodeFragment : CodeFragment() {
            /**
             * The block wrapping the anonymous function expression. Its real source is the corresponding `KtTypeCodeFragment`.
             */
            object Block : TypeCodeFragment()

            /**
             * The expression wrapping the anonymous function. Its real source is the corresponding `KtTypeCodeFragment`.
             */
            object AnonymousFunctionExpression : TypeCodeFragment()

            /**
             * The synthetic anonymous function holding the type reference. Its real source is the corresponding `KtTypeCodeFragment`.
             */
            object AnonymousFunction : TypeCodeFragment() {
                /**
                 * The single value parameter of [AnonymousFunction]. Its real source is the corresponding `KtTypeCodeFragment`.
                 */
                object Parameter : TypeCodeFragment()
            }
        }
    }

    /**
     * `when { is Int -> 42 }` --> `when { $subj is Int -> 42 }`
     * where `$subj` is unresolved because there was no subject.
     */
    object UnresolvedWhenConditionSubject : KtFakeSourceElementKind()

    /**
     * for primary constructor parameter the corresponding class property is generated
     * with a fake sources which refers to this the corresponding parameter
     */
    object PropertyFromParameter : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * `if (true) 1` --> `if(true) { 1 }`
     * with a fake sources for the block which refers to the wrapped expression
     */
    object SingleExpressionBlock : KtFakeSourceElementKind()

    /**
     * this source is used for a single fake block created for indexed assignments expression,
     * see ImplicitUnit.IndexedAssignmentCoercion
     */
    object IndexedAssignmentCoercionBlock : KtFakeSourceElementKind()

    /**
     * Contract statements are wrapped in a special block to be reused between a contract FIR and a function body.
     */
    object ContractBlock : KtFakeSourceElementKind()

    /**
     * `x++` -> `x = x.inc()`
     * `x = x++` -> `x = { val <unary> = x; x = <unary>.inc(); <unary> }`
     *
     * @param generatedElementKind This kind distinguishes the various FIR elements generated during the desugaring.
     */
    sealed class DesugaredIncrementOrDecrement(val generatedElementKind: GeneratedElementKind) : KtFakeSourceElementKind() {
        enum class GeneratedElementKind {
            /**
             * The primary receiver expression.
             */
            PrimaryReceiver,

            /**
             * The desugared block, assignment, operator call, or other main expressions.
             */
            DesugaredExpression,

            /**
             * The `<receiver>` temporary variable extracted for the explicit receiver.
             */
            ReceiverVariable,

            /**
             * The `<unary>` temporary variable holding the original value in postfix operations.
             */
            UnaryVariable,

            /**
             * In `++a[1]`, `a.get(1)` will be called twice. This kind is used for the second call reference.
             */
            SecondGetReference,
        }

        class PrefixInc private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind) = PrefixInc(elementKind)
        }

        class PrefixDec private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind) = PrefixDec(elementKind)
        }

        class PostfixInc private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind) = PostfixInc(elementKind)
        }

        class PostfixDec private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind) = PostfixDec(elementKind)
        }

        /**
         * @see GeneratedElementKind.SecondGetReference
         */
        val isSecondGetReference: Boolean
            get() = generatedElementKind == GeneratedElementKind.SecondGetReference

        /**
         * @see GeneratedElementKind.PrimaryReceiver
         */
        val forPrimaryReceiver: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.PrimaryReceiver)

        /**
         * @see GeneratedElementKind.ReceiverVariable
         */
        val forReceiverVariable: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.ReceiverVariable)

        /**
         * @see GeneratedElementKind.UnaryVariable
         */
        val forUnaryVariable: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.UnaryVariable)

        /**
         * @see GeneratedElementKind.SecondGetReference
         */
        val forSecondGetReference: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.SecondGetReference)

        protected abstract fun withGeneratedElementKind(elementKind: GeneratedElementKind): DesugaredIncrementOrDecrement

        override fun equals(other: Any?): Boolean = this === other ||
                other is DesugaredIncrementOrDecrement &&
                this::class == other::class &&
                generatedElementKind == other.generatedElementKind

        override fun hashCode(): Int = 31 * this::class.hashCode() + generatedElementKind.hashCode()

        override fun toString(): String = "${super.toString()}($generatedElementKind)"
    }

    /**
     * `x !in list` --> `!(x in list)` where `!` and `!(x in list)` will have a fake source
     */
    object DesugaredInvertedContains : KtFakeSourceElementKind()

    /**
     * For data classes, FIR generates `componentN()` and `copy()` functions, which are covered by the various fake source element kinds
     * defined in this class.
     */
    sealed class DataClassGeneratedMembers : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true) {
        /**
         * The source kind of a data class `componentN()` function. Its real source is the corresponding constructor parameter for which the
         * component function has been generated.
         */
        object ComponentFunction : DataClassGeneratedMembers()

        /**
         * The source kind of a data class `copy()` function. Its real source is the corresponding data class.
         */
        object CopyFunction : DataClassGeneratedMembers() {
            /**
             * The source kind of a parameter of the [CopyFunction]. Its real source is the corresponding data class constructor parameter.
             */
            object Parameter : DataClassGeneratedMembers()
        }

        /**
         * The source kind of a data class `equals(other: Any?)` function. Its real source is the corresponding data class.
         */
        object EqualsFunction : DataClassGeneratedMembers() {
            /**
             * The source kind of the parameter of the [EqualsFunction]. Its real source is the corresponding data class.
             */
            object Parameter : DataClassGeneratedMembers()
        }

        /**
         * The source kind of a data class `hashCode()` function. Its real source is the corresponding data class.
         */
        object HashCodeFunction : DataClassGeneratedMembers()

        /**
         * The source kind of a data class `toString()` function. Its real source is the corresponding data class.
         */
        object ToStringFunction : DataClassGeneratedMembers()
    }

    /**
     * For synthetic overrides implemented by delegation
     */
    object MembersImplementedByDelegation : KtFakeSourceElementKind()

    /**
     * `(vararg x: Int)` --> `(x: Array<out Int>)` where array type ref has a fake source kind
     */
    object ArrayTypeFromVarargParameter : KtFakeSourceElementKind()

    sealed class DestructuringInitializer : KtFakeSourceElementKind()

    /**
     * `val (a,b) = x` --> `val a = x.component1(); val b = x.component2()`
     * where componentN calls will have the fake source elements refer to the corresponding KtDestructuringDeclarationEntry
     */
    object DesugaredComponentFunctionCall : DestructuringInitializer()

    /**
     * `(val a, val bb = b) = x` --> `val a = x.a; val bb = x.b`
     * where property accesses a and b will have the fake source elements refer to the corresponding KtDestructuringDeclarationEntry
     */
    object DesugaredNameBasedDestructuring : DestructuringInitializer()

    /**
     * when smart casts applied to the expression, it is wrapped into FirSmartCastExpression
     * which type reference will have a fake source refer to a original source element of it
     */
    object SmartCastedTypeRef : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * when smart casts applied to the expression, it is wrapped into FirSmartCastExpression
     * this kind used for such FirSmartCastExpressions itself
     */
    object SmartCastExpression : KtFakeSourceElementKind()

    /**
     * for safe call expressions like a?.foo() the FirSafeCallExpression is generated
     * and it have a fake source
     */
    object DesugaredSafeCallExpression : KtFakeSourceElementKind()

    /**
     * `a > b` will be wrapped in FirComparisonExpression
     * with real source which points to initial `a > b` expression
     * and inner FirFunctionCall will refer to a fake source
     */
    object GeneratedComparisonExpression : KtFakeSourceElementKind()

    /**
     * `a ?: b` --> `when(val $subj = a) { .... }`
     * where `val $subj = a` has a fake source
     */
    object WhenGeneratedSubject : KtFakeSourceElementKind()

    /**
     * `list[0]` -> `list.get(0)` where name reference will have a fake source element
     */
    object ArrayAccessNameReference : KtFakeSourceElementKind()

    /**
     * `a += b` -> `a = a + b` or `a.plusAssign(b)`
     * `=`, `+`, and `plusAssign` will have a fake source element
     */
    sealed class DesugaredAugmentedAssign : KtFakeSourceElementKind()
    object DesugaredPlusAssign : DesugaredAugmentedAssign()
    object DesugaredMinusAssign : DesugaredAugmentedAssign()
    object DesugaredTimesAssign : DesugaredAugmentedAssign()
    object DesugaredDivAssign : DesugaredAugmentedAssign()
    object DesugaredRemAssign : DesugaredAugmentedAssign()

    object AssignmentPluginAltered : KtFakeSourceElementKind()

    /**
     * `a[b]++`
     * `b` -> `val <index0> = b` where `b` will have fake property
     */
    object ArrayIndexExpressionReference : KtFakeSourceElementKind()

    /**
     * `super.foo()` --> `super<Supertype>.foo()`
     * where `Supertype` has a fake source
     */
    object SuperCallImplicitType : KtFakeSourceElementKind()

    /**
     * `fun foo(vararg args: Int) {}`
     * `fun bar(1, 2, 3)` --> (resolved) `fun bar(VarargArgument(1, 2, 3))`
     */
    object VarargArgument : KtFakeSourceElementKind()

    /**
     * Part of desugared x?.y
     */
    object CheckedSafeCallSubject : KtFakeSourceElementKind()

    /**
     * `{ it + 1 }` --> `{ it -> it + 1 }`
     * where `it` parameter declaration has fake source
     */
    object ItLambdaParameter : KtFakeSourceElementKind()

    /**
     * For function type `context(Foo) () -> Unit`,
     * the context parameter with type `Foo` of the anonymous function.
     *
     * @param index The index of the context parameter to distinguish source elements of different lambda context parameters.
     */
    class LambdaContextParameter(private val index: Int) : KtFakeSourceElementKind() {
        override fun equals(other: Any?): Boolean = this === other || other is LambdaContextParameter && index == other.index
        override fun hashCode(): Int = 31 * this::class.hashCode() + index.hashCode()
        override fun toString(): String = "${super.toString()}($index)"
    }

    /**
     * While it doesn't have an explicit source, it still has a type that might be a ConeErrorType
     */
    object LambdaReceiver : KtFakeSourceElementKind()

    /**
     * Example:
     *
     * ```kotlin
     * fun foo() {
     *     val (a, b) = listOf(1, 2)
     * }
     * ```
     *
     * When constructing the FIR for a destructuring declaration, we initially create an `FirBlock`
     * containing the properties `<destruct>`, `a`, and `b`.
     * If the original PSI is well-formed, this block is discarded,
     * and the properties are added to the outer block (i.e., to the function body).
     * However, if the PSI is invalid, this synthetic block may persist in the FIR tree.
     */
    object DestructuringBlock : KtFakeSourceElementKind()

    /**
     * `{ (a, b) -> foo() }` -> `{ x -> val (a, b) = x; { foo() } }`
     * where the inner block `{ foo() }` has fake source
     */
    object LambdaDestructuringBlock : KtFakeSourceElementKind()

    /**
     * for java annotations implicit constructor is generated
     * with a fake source which refers to containing class
     */
    object ImplicitJavaAnnotationConstructor : KtFakeSourceElementKind()

    /**
     * for FIR elements from Java enhancement
     */
    object Enhancement : KtFakeSourceElementKind()

    /**
     * for java annotations constructor implicit parameters are generated
     * with a fake source which refers to declared annotation methods
     */
    object ImplicitAnnotationAnnotationConstructorParameter : KtFakeSourceElementKind()

    /**
     * for java records implicit constructor is generated
     * with a fake source which refers to containing class
     */
    object ImplicitJavaRecordConstructor : KtFakeSourceElementKind()

    /**
     * for java record constructor implicit parameters are generated
     * with a fake source which refers to declared record components
     */
    object ImplicitRecordConstructorParameter : KtFakeSourceElementKind()

    /**
     * for java records implicit component functions are generated
     * with a fake source which refers to corresponding component
     */
    object JavaRecordComponentFunction : KtFakeSourceElementKind()

    /**
     * for java records implicit component fields are generated
     * with a fake source which refers to corresponding component
     */
    object JavaRecordComponentField : KtFakeSourceElementKind()

    /**
     * for the implicit field storing the delegated object for class delegation
     * with a fake source that refers to the KtExpression that creates the delegate
     *
     * also for the return type of this field, which is a copy of the delegated supertype reference
     */
    object ClassDelegationField : KtFakeSourceElementKind()

    /**
     * for annotation moved to another element due to annotation use-site target
     */
    object FromUseSiteTarget : KtFakeSourceElementKind()

    /**
     * for annotation moved to another element due to annotation all use-site target
     *
     * Note: while multiplexing `@all:` targeted annotation we retain original source
     * for its first copy. The first copy is currently located on (in the given priority order):
     * getter (if any and getter is allowed target), or setter parameter (if has a setter and parameter is allowed target),
     * or parameter (if it's property from primary constructor and parameter is allowed target),
     * or backing field (if any and field is allowed target), or, at last, property itself (fallback variant).
     */
    object FromAllSiteTarget : KtFakeSourceElementKind()

    /**
     * for annotation on constructor property when the use site target allows both the parameter and the property,
     * in that case the annotation on the parameter keeps the real source kind and the copy on the property
     * gets this fake kind.
     */
    object AnnotationCopyFromConstructorParameter : KtFakeSourceElementKind()

    /**
     * for `@ParameterName` annotation call added to function types with names in the notation
     * with a fake source that refers to the value parameter in the function type notation
     * e.g., `(x: Int) -> Unit` becomes `Function1<@ParameterName("x") Int, Unit>`
     */
    object ParameterNameAnnotationCall : KtFakeSourceElementKind()

    /**
     * for implicit conversion from int to long with `.toLong` function
     * e.g. val x: Long = 1 + 1 becomes val x: Long = (1 + 1).toLong()
     */
    object IntToLongConversion : KtFakeSourceElementKind()

    /**
     * for extension receiver type the corresponding receiver parameter is generated
     * with a fake sources which refers to this the type
     */
    object ReceiverFromType : KtFakeSourceElementKind()

    /**
     * for all implicit receivers (now used for qualifiers only)
     */
    object ImplicitReceiver : KtFakeSourceElementKind()

    /**
     * for when on the LHS of an assignment an error expression appears
     */
    object AssignmentLValueError : KtFakeSourceElementKind()

    /**
     * For when the LHS of a desugared assignment has a null source.
     * In this case, the psi of `KtFakePsiSourceElement` should be set to the psi of the assignment
     */
    object DesugaredAssignmentLValueSourceIsNull : KtFakeSourceElementKind()

    /**
     * for return type of value parameters in lambdas
     */
    object ImplicitReturnTypeOfLambdaValueParameter : KtFakeSourceElementKind()

    /**
     * Synthetic calls for if/when/try/etc.
     */
    object SyntheticCall : KtFakeSourceElementKind()

    /**
     * When property doesn't have an initializer and explicit return type, but its getter's return type is specified
     */
    object PropertyTypeFromGetterReturnType : KtFakeSourceElementKind()

    /**
     * Scripts get implicit imports from their configurations
     */
    object ImplicitImport : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * For parameters and receivers inside a script, generated from the script configuration.
     *
     * The sealed subclasses cover the different kinds of script configuration entries that produce FIR declarations or receivers.
     */
    sealed class ScriptParameter(shouldSkipErrorTypeReporting: Boolean = false) : KtFakeSourceElementKind(shouldSkipErrorTypeReporting) {
        /**
         * A receiver parameter generated from the base class configuration. Its type ref to the base class has the same source, and errors
         * on it are not reported.
         */
        object BaseClassReceiverParameter : ScriptParameter(shouldSkipErrorTypeReporting = true)

        /**
         * A parameter generated from a base class constructor value parameter.
         */
        class BaseClassConstructorParameter(val index: Int) : ScriptParameter() {
            override fun equals(other: Any?): Boolean =
                this === other || other is BaseClassConstructorParameter && index == other.index

            override fun hashCode(): Int = 31 * this::class.hashCode() + index.hashCode()

            override fun toString(): String = "${super.toString()}($index)"
        }

        /**
         * An implicit receiver generated from the script configuration.
         */
        class ImplicitReceiver(val index: Int) : ScriptParameter() {
            override fun equals(other: Any?): Boolean =
                this === other || other is ImplicitReceiver && index == other.index

            override fun hashCode(): Int = 31 * this::class.hashCode() + index.hashCode()

            override fun toString(): String = "${super.toString()}($index)"
        }

        /**
         * A parameter generated from a script's provided property.
         */
        class ProvidedProperty(val index: Int) : ScriptParameter() {
            override fun equals(other: Any?): Boolean =
                this === other || other is ProvidedProperty && index == other.index

            override fun hashCode(): Int = 31 * this::class.hashCode() + index.hashCode()

            override fun toString(): String = "${super.toString()}($index)"
        }

        /**
         * A parameter generated from a script's explain field. There is at most one per script.
         */
        object ExplainField : ScriptParameter()
    }

    /**
     * For repl base class.
     */
    object ReplBaseClass : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * For repl eval function.
     */
    object ReplEvalFunction : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * When a lambda is converted to a SAM type, the expression is wrapped in an extra node
     */
    object SamConversion : KtFakeSourceElementKind()

    /**
     * When an object of a builtin numeric type is implicitly converted to or from a custom numeric expect class marked with
     * `org.jetbrains.kotlin.name.StandardClassIds.Annotations.NumericClass`.
     */
    object NumericClassConversion : KtFakeSourceElementKind()

    /**
     * When a value of one function type is converted to another function type, the expression is wrapped in an extra node
     */
    object FunctionTypeConversion : KtFakeSourceElementKind()

    /**
     * For synthetic functions created for SAM constructors.
     */
    object SamConstructor : KtFakeSourceElementKind()

    /**
     * For it.functionFromAny() calls on a stub type
     */
    object CastToAnyForStubTypes : KtFakeSourceElementKind()

    /**
     * We use the whole context parameter as the fake source for default values.
     */
    object ContextParameterDefaultValue : KtFakeSourceElementKind()

    /**
     * For compiler plugin-generated declarations.
     *
     * In most cases, [PluginGenerated.Default][Default] should be chosen. For declarations that require distinct source elements,
     * [PluginGenerated.Custom][Custom] should be chosen instead. See [Custom] for more information.
     */
    sealed class PluginGenerated : KtFakeSourceElementKind() {
        /**
         * The default source element kind for most plugin-generated declarations.
         *
         * @see PluginGenerated
         */
        object Default : PluginGenerated()

        /**
         * A custom source element kind for plugin-generated declarations that can be distinguished with a plugin-specific [marker].
         *
         * This allows compiler plugins to distinguish the source elements of generated declarations from one another. The kind is currently
         * necessary to achieve distinct source elements for local declarations injected into existing source files (see the compiler plugin
         * section in the KDoc of [KtSourceElement]).
         *
         * @property marker An object that distinguishes the plugin-generated declaration from the point of view of the compiler plugin. It
         *  must have stable [equals], [hashCode], and [toString] implementations.
         *
         * @see PluginGenerated
         */
        class Custom(val marker: Any) : PluginGenerated() {
            override fun equals(other: Any?): Boolean =
                this === other || other is Custom && marker == other.marker

            override fun hashCode(): Int = 31 * this::class.hashCode() + marker.hashCode()

            override fun toString(): String = "${super.toString()}($marker)"
        }
    }

    /**
     * To store diagnostic for erroneously resolved `arrayOf` which is being transformed to array literal.
     * Note that this may happen both with original `arrayOf` and with synthetic `arrayOf` itself created to resolve array literal.
     */
    @ArrayLiteralResolution
    object ErrorExpressionForTransformedArrayOf : KtFakeSourceElementKind()

    /**
     * To store some diagnostic for erroneously resolved top-level lambda
     * See `org.jetbrains.kotlin.config.LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument` and its usages
     */
    object ErrorExpressionForTopLevelLambda : KtFakeSourceElementKind()

    /**
     * To store diagnostics for erroneously resolved top-level collection literals.
     */
    object ErrorExpressionForTopLevelCollectionLiteral : KtFakeSourceElementKind()

    /**
     * Arbitrary error expression for which we failed to build the real PSI.
     */
    object ErrorExpression : KtFakeSourceElementKind()

    /**
     * When resolving ENTRY as `MyEnum.ENTRY` this is used for the `MyEnum` part
     */
    object QualifierForContextSensitiveResolution : KtFakeSourceElementKind()

    /**
     * When resolving a collection literal, a collection package qualifier or the explicit companion object added to the call as the explicit receiver.
     */
    object DesugaredReceiverForOperatorOfCall : KtFakeSourceElementKind()

    /**
     * When resolving a collection literal, this is used as a source for the generated callee reference.
     */
    object CalleeReferenceForOperatorOfCall : KtFakeSourceElementKind()

    /**
     * NB: IDE-only
     * For the property access expression used as a context-sensitive alternative.
     */
    object ContextSensitiveAlternative : KtFakeSourceElementKind()
    object ReferenceForContextSensitiveAlternative : KtFakeSourceElementKind()
}
