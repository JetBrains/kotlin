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
public sealed class KtSourceElementKind {
    public abstract val shouldSkipErrorTypeReporting: Boolean
}

public data object KtRealSourceElementKind : KtSourceElementKind() {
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
public sealed class KtFakeSourceElementKind(final override val shouldSkipErrorTypeReporting: Boolean = false) : KtSourceElementKind() {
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
    public object ImplicitTypeRef : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * for errors on smartcast types then the type is brought in by an implicit this receiver expression
     */
    public object ImplicitThisReceiverExpression : KtFakeSourceElementKind()

    /**
     * for implicit context parameter arguments of calls.
     */
    public object ImplicitContextParameterArgument : KtFakeSourceElementKind()

    /**
     * for type arguments that were inferred as opposed to specified
     * explicitly via `<>`
     */
    public object ImplicitTypeArgument : KtFakeSourceElementKind()

    /**
     * for ConeErrorTypes seen through a typealias expansion
     */
    public object ErroneousTypealiasExpansion : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * for return types of anonymous functions, because ImplicitTypeRef
     * may sometimes hide the diagnostic turning red code into green
     */
    public object ImplicitFunctionReturnType : KtFakeSourceElementKind()

    /**
     * for each class special class self type ref is created
     * and have a fake source referencing it
     */
    public object ClassSelfTypeRef : KtFakeSourceElementKind()

    /**
     * FirErrorTypeRef may be built using unresolved firExpression
     * and have a fake source referencing it
     */
    public object ErrorTypeRef : KtFakeSourceElementKind()

    /**
     * For the function type kept as the partially resolved type ref of an incomplete function type (`context(A)` or `context(A) B`
     * without the parameter list and the arrow). It refers to the whole type reference, which is the source of the error type ref.
     * Diagnostics are not reported on it, but its nested type refs are checked as in a complete function type.
     */
    public object IncompleteFunctionType : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * For properties without accessors, FIR generates default getters and setters, as well as default backing fields.
     */
    public sealed class DefaultAccessor : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true) {
        /**
         * A default backing field. Its real source is the property or return type reference (for the backing field's return type).
         *
         * The backing field is a default "accessor" for historical reasons: The same `DefaultAccessor` fake element kind was applied not
         * only to default getters and setters, but also to default backing fields.
         */
        public object BackingField : DefaultAccessor()

        /**
         * A default getter. Its real source is the property.
         */
        public object Getter : DefaultAccessor()

        /**
         * A default setter. Its real source is the property.
         */
        public object Setter : DefaultAccessor() {
            /**
             * The value parameter of a default [Setter]. Its real source is the property.
             */
            public object ValueParameter : DefaultAccessor()
        }
    }

    /**
     * For delegated properties, FIR generates getters and setters with calls to the delegate, which are covered by the various fake
     * source element kinds defined in this class.
     */
    public sealed class DelegatedPropertyAccessor : KtFakeSourceElementKind() {
        /**
         * The delegate expression of a delegated property. Its real source is the call that creates the delegate.
         */
        public object DelegateExpression : DelegatedPropertyAccessor()

        /**
         * The delegate field of a delegated property. Its source refers to the call that creates the delegate.
         */
        public object DelegatedPropertyDelegateField : DelegatedPropertyAccessor()

        /**
         * A delegated property getter. Its real source is the explicit getter declaration if present, or otherwise the call that creates
         * the delegate.
         */
        public object Getter : DelegatedPropertyAccessor()

        /**
         * A delegated property setter. Its real source is the explicit setter declaration if present, or otherwise the call that creates
         * the delegate.
         */
        public object Setter : DelegatedPropertyAccessor() {
            /**
             * The value parameter of a delegated property [Setter]. Its real source is the explicit setter declaration if present, or
             * otherwise the call that creates the delegate.
             */
            public object ValueParameter : DelegatedPropertyAccessor()
        }
    }

    /**
     * for kt classes without implicit primary constructor one is generated
     * with a fake source which refers to containing class
     */
    public object ImplicitConstructor : KtFakeSourceElementKind()

    /**
     * for constructor type parameters, because they refer to the same source
     * as the class type parameters themselves
     */
    public object ConstructorTypeParameter : KtFakeSourceElementKind()

    /**
     * for a type parameter created for a `where` constraint on a name that is not a declared type parameter,
     * the source refers to the first constraint subject with this name
     */
    public object DanglingTypeParameter : KtFakeSourceElementKind()

    /**
     * for constructors which do not have delegated constructor call the fake one is generated
     * with a fake sources which refers to the original constructor
     */
    public object DelegatingConstructorCall : KtFakeSourceElementKind()

    /**
     * for enum entry with bodies the initializer in a form of anonymous object is generated
     * with a fake sources which refers to the enum entry
     */
    public object EnumInitializer : KtFakeSourceElementKind()

    /**
     *  for lambdas with implicit return the return statement is generated which is labeled
     *  with a fake sources which refers to the target expression
     */
    public object GeneratedLambdaLabel : KtFakeSourceElementKind()

    /**
     * for error element which is created for dangling modifier lists
     */
    public object DanglingModifierList : KtFakeSourceElementKind()

    /** for lambdas & functions with expression bodies the return statement is added
     * with a fake sources which refers to the return target
     */
    public sealed class ImplicitReturn : KtFakeSourceElementKind() {
        public object FromExpressionBody : ImplicitReturn()

        public object FromLastStatement : ImplicitReturn()
    }

    public sealed class ImplicitUnit : KtFakeSourceElementKind() {
        /** this source is used for implicit returns from empty lambdas {}
         * fake source refers to the lambda expression
         */
        public object ForEmptyLambda : ImplicitUnit()

        /** this source is used for 'return' without given value converted to 'return Unit'
         * fake source refers to the return statement
         */
        public object Return : ImplicitUnit()

        /** this source is used for `a[i] = b` or `a[i] += b` converted to `{ a[i] = b; Unit }`
         * fake source refers to the assignment statement
         */
        public object IndexedAssignmentCoercion : ImplicitUnit()
    }

    /**
     * delegates are wrapped into FirWrappedDelegateExpression
     * with a fake sources which refers to delegated expression
     */
    public object WrappedDelegate : KtFakeSourceElementKind()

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
    public object DesugaredForLoop : KtFakeSourceElementKind()

    public object ImplicitInvokeCall : KtFakeSourceElementKind()

    /**
     * Consider an atomic qualified access like `i`. In the FIR tree, both the FirQualifiedAccessExpression and its calleeReference uses
     * `i` as the source. Hence, this fake kind is set on the `calleeReference` to make sure no PSI element is shared by multiple FIR
     * elements. This also applies to `this` and `super` references.
     */
    public object ReferenceInAtomicQualifiedAccess : KtFakeSourceElementKind()

    /**
     * For enum classes, FIR generates the `valueOf()` and `values()` functions, which are covered by the various fake source element kinds
     * defined in this class.
     */
    public sealed class EnumGeneratedDeclaration : KtFakeSourceElementKind() {
        /**
         * The source kind of an enum class's `values()` function. Its real source is the corresponding enum class.
         */
        public object ValuesFunction : EnumGeneratedDeclaration() {
            /**
             * The source kind of a return type reference of the generated [ValuesFunction]. Its real source is the corresponding enum
             * class.
             */
            public object ReturnType : EnumGeneratedDeclaration()
        }

        /**
         * The source kind of an enum class's `valueOf()` function. Its real source is the corresponding enum class.
         */
        public object ValueOfFunction : EnumGeneratedDeclaration() {
            /**
             * The source kind of the return type reference of the generated [ValueOfFunction]. Its real source is the corresponding
             * enum class.
             */
            public object ReturnType : EnumGeneratedDeclaration()

            /**
             * The source kind of the parameter of the generated [ValueOfFunction]. Its real source is the corresponding enum class.
             */
            public object Parameter : EnumGeneratedDeclaration()

            /**
             * The source kind of the parameter type reference of the generated [ValueOfFunction]. Its real source is the corresponding enum
             * class.
             */
            public object ParameterType : EnumGeneratedDeclaration()
        }

        /**
         * The source kind of an enum class's `entries` property. Its real source is the corresponding enum class.
         */
        public object EntriesProperty : EnumGeneratedDeclaration() {
            /**
             * The source kind of the return type of the [EntriesProperty]. Its real source is the corresponding enum class.
             */
            public object ReturnType : EnumGeneratedDeclaration()

            /**
             * The source kind of the getter of the [EntriesProperty]. Its real source is the corresponding enum class.
             */
            public object Getter : EnumGeneratedDeclaration() {
                /**
                 * The source kind of the return type of the [Getter]. Its real source is the corresponding enum class.
                 */
                public object ReturnType : EnumGeneratedDeclaration()
            }
        }

        /**
         * The source kind of the enum class's `clone()` function, which may be injected on non-JVM platforms. Its real source is the
         * corresponding enum class.
         */
        public object CloneFunction : EnumGeneratedDeclaration()
    }

    /**
     * for enum classes we can have an implicit supertype ref to `Enum` with a fake source.
     */
    public object EnumSuperTypeRef : KtFakeSourceElementKind()

    /**
     * for record classes we can have an implicit supertype ref to `Record` with a fake source.
     */
    public object RecordSuperTypeRef : KtFakeSourceElementKind()

    /**
     * `when (x) { "abc" -> 42 }` --> `when(val $subj = x) { $subj == "abc" -> 42 }`
     * where `$subj == "abc"` and `$subj` have fake source which refers to `"abc"`.
     */
    public object WhenCondition : KtFakeSourceElementKind()

    /**
     * For code fragments, FIR generates a `FirCodeFragment` declaration. For type code fragments, FIR additionally generates a synthetic
     * anonymous function holding the type reference (see [TypeCodeFragment]). The various fake source element kinds defined in this class
     * cover these generated FIR elements. Their real source is the corresponding `KtCodeFragment`.
     */
    public sealed class CodeFragment : KtFakeSourceElementKind() {
        /**
         * The source kind of the `FirCodeFragment` declaration itself. Its real source is the corresponding `KtCodeFragment`.
         */
        public object CodeFragmentDeclaration : CodeFragment()

        /**
         * For `KtTypeCodeFragment`s, FIR generates a synthetic anonymous function holding the type reference.
         */
        public sealed class TypeCodeFragment : CodeFragment() {
            /**
             * The block wrapping the anonymous function expression. Its real source is the corresponding `KtTypeCodeFragment`.
             */
            public object Block : TypeCodeFragment()

            /**
             * The expression wrapping the anonymous function. Its real source is the corresponding `KtTypeCodeFragment`.
             */
            public object AnonymousFunctionExpression : TypeCodeFragment()

            /**
             * The synthetic anonymous function holding the type reference. Its real source is the corresponding `KtTypeCodeFragment`.
             */
            public object AnonymousFunction : TypeCodeFragment() {
                /**
                 * The single value parameter of [AnonymousFunction]. Its real source is the corresponding `KtTypeCodeFragment`.
                 */
                public object Parameter : TypeCodeFragment()
            }
        }
    }

    /**
     * `when { is Int -> 42 }` --> `when { $subj is Int -> 42 }`
     * where `$subj` is unresolved because there was no subject.
     */
    public object UnresolvedWhenConditionSubject : KtFakeSourceElementKind()

    /**
     * for primary constructor parameter the corresponding class property is generated
     * with a fake sources which refers to this the corresponding parameter
     */
    public object PropertyFromParameter : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * `if (true) 1` --> `if(true) { 1 }`
     * with a fake sources for the block which refers to the wrapped expression
     */
    public object SingleExpressionBlock : KtFakeSourceElementKind()

    /**
     * this source is used for a single fake block created for indexed assignments expression,
     * see ImplicitUnit.IndexedAssignmentCoercion
     */
    public object IndexedAssignmentCoercionBlock : KtFakeSourceElementKind()

    /**
     * Contract statements are wrapped in a special block to be reused between a contract FIR and a function body.
     */
    public object ContractBlock : KtFakeSourceElementKind()

    /**
     * `x++` -> `x = x.inc()`
     * `x = x++` -> `x = { val <unary> = x; x = <unary>.inc(); <unary> }`
     *
     * @param generatedElementKind This kind distinguishes the various FIR elements generated during the desugaring.
     */
    public sealed class DesugaredIncrementOrDecrement(public val generatedElementKind: GeneratedElementKind) : KtFakeSourceElementKind() {
        public enum class GeneratedElementKind {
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

        public class PrefixInc private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            public constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind): PrefixInc = PrefixInc(elementKind)
        }

        public class PrefixDec private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            public constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind): PrefixDec = PrefixDec(elementKind)
        }

        public class PostfixInc private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            public constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind): PostfixInc = PostfixInc(elementKind)
        }

        public class PostfixDec private constructor(
            generatedElementKind: GeneratedElementKind,
        ) : DesugaredIncrementOrDecrement(generatedElementKind) {
            public constructor() : this(GeneratedElementKind.DesugaredExpression)

            override fun withGeneratedElementKind(elementKind: GeneratedElementKind): PostfixDec = PostfixDec(elementKind)
        }

        /**
         * @see GeneratedElementKind.SecondGetReference
         */
        public val isSecondGetReference: Boolean
            get() = generatedElementKind == GeneratedElementKind.SecondGetReference

        /**
         * @see GeneratedElementKind.PrimaryReceiver
         */
        public val forPrimaryReceiver: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.PrimaryReceiver)

        /**
         * @see GeneratedElementKind.ReceiverVariable
         */
        public val forReceiverVariable: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.ReceiverVariable)

        /**
         * @see GeneratedElementKind.UnaryVariable
         */
        public val forUnaryVariable: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.UnaryVariable)

        /**
         * @see GeneratedElementKind.SecondGetReference
         */
        public val forSecondGetReference: DesugaredIncrementOrDecrement
            get() = withGeneratedElementKind(GeneratedElementKind.SecondGetReference)

        protected abstract fun withGeneratedElementKind(elementKind: GeneratedElementKind): DesugaredIncrementOrDecrement

        override fun equals(other: Any?): Boolean = this === other ||
                other is DesugaredIncrementOrDecrement &&
                this::class == other::class &&
                generatedElementKind == other.generatedElementKind

        override fun hashCode(): Int = Objects.hash(this::class, generatedElementKind)

        override fun toString(): String = "${super.toString()}($generatedElementKind)"
    }

    /**
     * `x !in list` --> `!(x in list)` where `!` and `!(x in list)` will have a fake source
     */
    public object DesugaredInvertedContains : KtFakeSourceElementKind()

    /**
     * For data classes, FIR generates `componentN()` and `copy()` functions, which are covered by the various fake source element kinds
     * defined in this class.
     */
    public sealed class DataClassGeneratedMembers : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true) {
        /**
         * The source kind of a data class `componentN()` function. Its real source is the corresponding constructor parameter for which the
         * component function has been generated.
         */
        public object ComponentFunction : DataClassGeneratedMembers()

        /**
         * The source kind of a data class `copy()` function. Its real source is the corresponding data class.
         */
        public object CopyFunction : DataClassGeneratedMembers() {
            /**
             * The source kind of a parameter of the [CopyFunction]. Its real source is the corresponding data class constructor parameter.
             */
            public object Parameter : DataClassGeneratedMembers()
        }

        /**
         * The source kind of a data class `equals(other: Any?)` function. Its real source is the corresponding data class.
         */
        public object EqualsFunction : DataClassGeneratedMembers() {
            /**
             * The source kind of the parameter of the [EqualsFunction]. Its real source is the corresponding data class.
             */
            public object Parameter : DataClassGeneratedMembers()
        }

        /**
         * The source kind of a data class `hashCode()` function. Its real source is the corresponding data class.
         */
        public object HashCodeFunction : DataClassGeneratedMembers()

        /**
         * The source kind of a data class `toString()` function. Its real source is the corresponding data class.
         */
        public object ToStringFunction : DataClassGeneratedMembers()
    }

    /**
     * For synthetic overrides implemented by delegation
     */
    public object MembersImplementedByDelegation : KtFakeSourceElementKind()

    /**
     * `(vararg x: Int)` --> `(x: Array<out Int>)` where array type ref has a fake source kind
     */
    public object ArrayTypeFromVarargParameter : KtFakeSourceElementKind()

    public sealed class DestructuringInitializer : KtFakeSourceElementKind()

    /**
     * `val (a,b) = x` --> `val a = x.component1(); val b = x.component2()`
     * where componentN calls will have the fake source elements refer to the corresponding KtDestructuringDeclarationEntry
     */
    public object DesugaredComponentFunctionCall : DestructuringInitializer()

    /**
     * `(val a, val bb = b) = x` --> `val a = x.a; val bb = x.b`
     * where property accesses a and b will have the fake source elements refer to the corresponding KtDestructuringDeclarationEntry
     */
    public object DesugaredNameBasedDestructuring : DestructuringInitializer()

    /**
     * when smart casts applied to the expression, it is wrapped into FirSmartCastExpression
     * which type reference will have a fake source refer to a original source element of it
     */
    public object SmartCastedTypeRef : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * when smart casts applied to the expression, it is wrapped into FirSmartCastExpression
     * this kind used for such FirSmartCastExpressions itself
     */
    public object SmartCastExpression : KtFakeSourceElementKind()

    /**
     * for safe call expressions like a?.foo() the FirSafeCallExpression is generated
     * and it have a fake source
     */
    public object DesugaredSafeCallExpression : KtFakeSourceElementKind()

    /**
     * `a > b` will be wrapped in FirComparisonExpression
     * with real source which points to initial `a > b` expression
     * and inner FirFunctionCall will refer to a fake source
     */
    public object GeneratedComparisonExpression : KtFakeSourceElementKind()

    /**
     * `a ?: b` --> `when(val $subj = a) { .... }`
     * where `val $subj = a` has a fake source
     */
    public object WhenGeneratedSubject : KtFakeSourceElementKind()

    /**
     * `list[0]` -> `list.get(0)` where name reference will have a fake source element
     */
    public object ArrayAccessNameReference : KtFakeSourceElementKind()

    /**
     * `a += b` -> `a = a + b` or `a.plusAssign(b)`
     * `=`, `+`, and `plusAssign` will have a fake source element
     */
    public sealed class DesugaredAugmentedAssign : KtFakeSourceElementKind()
    public object DesugaredPlusAssign : DesugaredAugmentedAssign()
    public object DesugaredMinusAssign : DesugaredAugmentedAssign()
    public object DesugaredTimesAssign : DesugaredAugmentedAssign()
    public object DesugaredDivAssign : DesugaredAugmentedAssign()
    public object DesugaredRemAssign : DesugaredAugmentedAssign()

    public object AssignmentPluginAltered : KtFakeSourceElementKind()

    /**
     * `a[b]++`
     * `b` -> `val <index0> = b` where `b` will have fake property
     */
    public object ArrayIndexExpressionReference : KtFakeSourceElementKind()

    /**
     * `super.foo()` --> `super<Supertype>.foo()`
     * where `Supertype` has a fake source
     */
    public object SuperCallImplicitType : KtFakeSourceElementKind()

    /**
     * `fun foo(vararg args: Int) {}`
     * `fun bar(1, 2, 3)` --> (resolved) `fun bar(VarargArgument(1, 2, 3))`
     */
    public object VarargArgument : KtFakeSourceElementKind()

    /**
     * Part of desugared x?.y
     */
    public object CheckedSafeCallSubject : KtFakeSourceElementKind()

    /**
     * `{ it + 1 }` --> `{ it -> it + 1 }`
     * where `it` parameter declaration has fake source
     */
    public object ItLambdaParameter : KtFakeSourceElementKind()

    /**
     * For function type `context(Foo) () -> Unit`,
     * the context parameter with type `Foo` of the anonymous function.
     *
     * @param index The index of the context parameter to distinguish source elements of different lambda context parameters.
     */
    public class LambdaContextParameter(private val index: Int) : KtFakeSourceElementKind() {
        override fun equals(other: Any?): Boolean = this === other || other is LambdaContextParameter && index == other.index
        override fun hashCode(): Int = Objects.hash(this::class, index.hashCode())
        override fun toString(): String = "${super.toString()}($index)"
    }

    /**
     * While it doesn't have an explicit source, it still has a type that might be a ConeErrorType
     */
    public object LambdaReceiver : KtFakeSourceElementKind()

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
    public object DestructuringBlock : KtFakeSourceElementKind()

    /**
     * `{ (a, b) -> foo() }` -> `{ x -> val (a, b) = x; { foo() } }`
     * where the inner block `{ foo() }` has fake source
     */
    public object LambdaDestructuringBlock : KtFakeSourceElementKind()

    /**
     * for java annotations implicit constructor is generated
     * with a fake source which refers to containing class
     */
    public object ImplicitJavaAnnotationConstructor : KtFakeSourceElementKind()

    /**
     * for FIR elements from Java enhancement
     */
    public object Enhancement : KtFakeSourceElementKind()

    /**
     * for java annotations constructor implicit parameters are generated
     * with a fake source which refers to declared annotation methods
     */
    public object ImplicitAnnotationAnnotationConstructorParameter : KtFakeSourceElementKind()

    /**
     * for java records implicit constructor is generated
     * with a fake source which refers to containing class
     */
    public object ImplicitJavaRecordConstructor : KtFakeSourceElementKind()

    /**
     * for java record constructor implicit parameters are generated
     * with a fake source which refers to declared record components
     */
    public object ImplicitRecordConstructorParameter : KtFakeSourceElementKind()

    /**
     * for java records implicit component functions are generated
     * with a fake source which refers to corresponding component
     */
    public object JavaRecordComponentFunction : KtFakeSourceElementKind()

    /**
     * for java records implicit component fields are generated
     * with a fake source which refers to corresponding component
     */
    public object JavaRecordComponentField : KtFakeSourceElementKind()

    /**
     * for the implicit field storing the delegated object for class delegation
     * with a fake source that refers to the KtExpression that creates the delegate
     *
     * also for the return type of this field, which is a copy of the delegated supertype reference
     */
    public object ClassDelegationField : KtFakeSourceElementKind()

    /**
     * for annotation moved to another element due to annotation use-site target
     */
    public object FromUseSiteTarget : KtFakeSourceElementKind()

    /**
     * for annotation on constructor property when the use site target allows both the parameter and the property,
     * in that case the annotation on the parameter keeps the real source kind and the copy on the property
     * gets this fake kind.
     */
    public object AnnotationCopyFromConstructorParameter : KtFakeSourceElementKind()

    /**
     * for `@ParameterName` annotation call added to function types with names in the notation
     * with a fake source that refers to the value parameter in the function type notation
     * e.g., `(x: Int) -> Unit` becomes `Function1<@ParameterName("x") Int, Unit>`
     */
    public object ParameterNameAnnotationCall : KtFakeSourceElementKind()

    /**
     * for implicit conversion from int to long with `.toLong` function
     * e.g. val x: Long = 1 + 1 becomes val x: Long = (1 + 1).toLong()
     */
    public object IntToLongConversion : KtFakeSourceElementKind()

    /**
     * for extension receiver type the corresponding receiver parameter is generated
     * with a fake sources which refers to this the type
     */
    public object ReceiverFromType : KtFakeSourceElementKind()

    /**
     * for all implicit receivers (now used for qualifiers only)
     */
    public object ImplicitReceiver : KtFakeSourceElementKind()

    /**
     * for when on the LHS of an assignment an error expression appears
     */
    public object AssignmentLValueError : KtFakeSourceElementKind()

    /**
     * For when the LHS of a desugared assignment has a null source.
     * In this case, the psi of `KtFakePsiSourceElement` should be set to the psi of the assignment
     */
    public object DesugaredAssignmentLValueSourceIsNull : KtFakeSourceElementKind()

    /**
     * for return type of value parameters in lambdas
     */
    public object ImplicitReturnTypeOfLambdaValueParameter : KtFakeSourceElementKind()

    /**
     * Synthetic calls for if/when/try/etc.
     */
    public object SyntheticCall : KtFakeSourceElementKind()

    /**
     * When property doesn't have an initializer and explicit return type, but its getter's return type is specified
     */
    public object PropertyTypeFromGetterReturnType : KtFakeSourceElementKind()

    /**
     * Scripts get implicit imports from their configurations
     */
    public object ImplicitImport : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * For parameters and receivers inside a script, generated from the script configuration.
     *
     * The sealed subclasses cover the different kinds of script configuration entries that produce FIR declarations or receivers.
     */
    public sealed class ScriptParameter(shouldSkipErrorTypeReporting: Boolean = false) : KtFakeSourceElementKind(shouldSkipErrorTypeReporting) {
        /**
         * A receiver parameter generated from the base class configuration. Its type ref to the base class has the same source, and errors
         * on it are not reported.
         */
        public object BaseClassReceiverParameter : ScriptParameter(shouldSkipErrorTypeReporting = true)

        /**
         * A parameter generated from a base class constructor value parameter.
         */
        public class BaseClassConstructorParameter(public val index: Int) : ScriptParameter() {
            override fun equals(other: Any?): Boolean =
                this === other || other is BaseClassConstructorParameter && index == other.index

            override fun hashCode(): Int = Objects.hash(this::class, index)

            override fun toString(): String = "${super.toString()}($index)"
        }

        /**
         * An implicit receiver generated from the script configuration.
         */
        public class ImplicitReceiver(public val index: Int) : ScriptParameter() {
            override fun equals(other: Any?): Boolean =
                this === other || other is ImplicitReceiver && index == other.index

            override fun hashCode(): Int = Objects.hash(this::class, index)

            override fun toString(): String = "${super.toString()}($index)"
        }

        /**
         * A parameter generated from a script's provided property.
         */
        public class ProvidedProperty(public val index: Int) : ScriptParameter() {
            override fun equals(other: Any?): Boolean =
                this === other || other is ProvidedProperty && index == other.index

            override fun hashCode(): Int = Objects.hash(this::class, index)

            override fun toString(): String = "${super.toString()}($index)"
        }

        /**
         * A parameter generated from a script's explain field. There is at most one per script.
         */
        public object ExplainField : ScriptParameter()
    }

    /**
     * For repl base class.
     */
    public object ReplBaseClass : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * For repl eval function.
     */
    public object ReplEvalFunction : KtFakeSourceElementKind(shouldSkipErrorTypeReporting = true)

    /**
     * When a lambda is converted to a SAM type, the expression is wrapped in an extra node
     */
    public object SamConversion : KtFakeSourceElementKind()

    /**
     * When an object of a builtin numeric type is implicitly converted to or from a custom numeric expect class marked with
     * `org.jetbrains.kotlin.name.StandardClassIds.Annotations.NumericClass`.
     */
    public object NumericClassConversion : KtFakeSourceElementKind()

    /**
     * When a value of one function type is converted to another function type, the expression is wrapped in an extra node
     */
    public object FunctionTypeConversion : KtFakeSourceElementKind()

    /**
     * For synthetic functions created for SAM constructors.
     */
    public object SamConstructor : KtFakeSourceElementKind()

    /**
     * For it.functionFromAny() calls on a stub type
     */
    public object CastToAnyForStubTypes : KtFakeSourceElementKind()

    /**
     * We use the whole context parameter as the fake source for default values.
     */
    public object ContextParameterDefaultValue : KtFakeSourceElementKind()

    /**
     * For compiler plugin-generated declarations.
     *
     * In most cases, [PluginGenerated.Default][Default] should be chosen. For declarations that require distinct source elements,
     * [PluginGenerated.Custom][Custom] should be chosen instead. See [Custom] for more information.
     */
    public sealed class PluginGenerated : KtFakeSourceElementKind() {
        /**
         * The default source element kind for most plugin-generated declarations.
         *
         * @see PluginGenerated
         */
        public object Default : PluginGenerated()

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
        public class Custom(public val marker: Any) : PluginGenerated() {
            override fun equals(other: Any?): Boolean =
                this === other || other is Custom && marker == other.marker

            override fun hashCode(): Int = Objects.hash(this::class, marker)

            override fun toString(): String = "${super.toString()}($marker)"
        }
    }

    /**
     * To store diagnostic for erroneously resolved `arrayOf` which is being transformed to array literal.
     * Note that this may happen both with original `arrayOf` and with synthetic `arrayOf` itself created to resolve array literal.
     */
    @ArrayLiteralResolution
    public object ErrorExpressionForTransformedArrayOf : KtFakeSourceElementKind()

    /**
     * To store some diagnostic for erroneously resolved top-level lambda
     * See `org.jetbrains.kotlin.config.LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument` and its usages
     */
    public object ErrorExpressionForTopLevelLambda : KtFakeSourceElementKind()

    /**
     * To store diagnostics for erroneously resolved top-level collection literals.
     */
    public object ErrorExpressionForTopLevelCollectionLiteral : KtFakeSourceElementKind()

    /**
     * Arbitrary error expression for which we failed to build the real PSI.
     */
    public object ErrorExpression : KtFakeSourceElementKind()

    /**
     * When resolving ENTRY as `MyEnum.ENTRY` this is used for the `MyEnum` part
     */
    public object QualifierForContextSensitiveResolution : KtFakeSourceElementKind()

    /**
     * When resolving a collection literal, a collection package qualifier or the explicit companion object added to the call as the explicit receiver.
     */
    public object DesugaredReceiverForOperatorOfCall : KtFakeSourceElementKind()

    /**
     * When resolving a collection literal, this is used as a source for the generated callee reference.
     */
    public object CalleeReferenceForOperatorOfCall : KtFakeSourceElementKind()

    /**
     * NB: IDE-only
     * For the property access expression used as a context-sensitive alternative.
     */
    public object ContextSensitiveAlternative : KtFakeSourceElementKind()
    public object ReferenceForContextSensitiveAlternative : KtFakeSourceElementKind()
}

/** A multiplatform counterpart of `java.util.Objects.hash`.*/
private object Objects {
    fun hash(vararg elements: Any?): Int {
        var result = 1

        for (element in elements) {
            result = 31 * result + element.hashCode()
        }

        return result
    }
}
