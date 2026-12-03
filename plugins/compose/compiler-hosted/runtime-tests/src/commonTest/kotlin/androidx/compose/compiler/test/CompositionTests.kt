/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:Suppress("TestFunctionName")

package androidx.compose.compiler.test

import androidx.compose.runtime.*
import androidx.compose.runtime.mock.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.setMain
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.junit.jupiter.api.BeforeAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

// Must precede CompositionTests: the runtime-test class loader defines classes in generation order and
// has no findClass, so an implementation generated above would not resolve its supertype
fun interface FunPresenter {
    @Composable
    fun Content()
}

fun interface FunConsumer<T> {
    @Composable
    fun consume(t: T)
}

fun interface FunListener {
    fun onEvent()
}

@MustRunAlways
class CompositionTests {
    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        @BeforeAll
        @JvmStatic
        fun setupMainDispatcher() {
            Dispatchers.setMain(StandardTestDispatcher())
        }
    }

    @Test
    fun composableInAnonymousObjectDeclaration() = compositionTest {
        val list = listOf("a", "b")
        compose {
            list.forEach { s ->
                val obj = object {
                    val value by rememberUpdatedState(s)
                }
                Text(obj.value)
            }
        }

        validate {
            list.forEach {
                Text(it)
            }
        }
    }

    @Test
    fun test_crossinline_indirect() = compositionTest {
        val state = CrossInlineState()

        compose {
            state.place()
        }

        state.show {
            val s = remember { "string" }
            Text(s)
        }
        advance()
        validate {
            Text("string")
        }

        state.show {
            val i = remember { 1 }
            Text("$i")
        }
        advance()
        validate {
            Text("1")
        }
    }

    @Test
    fun composeValueClassDefaultParameter() = compositionTest {
        compose {
            DefaultValueClass()
        }
    }

    @Test
    fun groupAroundIfComposeCallInIfConditionWithShortCircuit() = compositionTest {
        var state by mutableStateOf(true)
        compose {
            ReceiveValue(if (state && getCondition()) 0 else 1)

            ReceiveValue(
                when {
                    state -> when {
                        state -> getCondition()
                        else -> false
                    }.let { if (it) 0 else 1 }
                    else -> 1
                }
            )
        }

        state = false
        advance()
    }


    @Test
    fun groupsInAComplexWhen() = compositionTest {
        val one = listOf(true, true, true, true)
        val two = listOf(false, true, true, true)
        val three = listOf(false, false, true, true)
        val four = listOf(false, false, false, true)
        val five = listOf(false, false, false, false)
        // A permutation of state transitions. This covers all state transitions from A -> B without duplicates
        val states = listOf(
            // 1
            // one, // initial
            // 1 -> 2
            two,
            // 2 -> 1
            one,
            // 1 -> 3
            three,
            // 3 -> 1
            one,
            // 1 -> 4
            four,
            // 4 -> 1
            one,
            // 1 -> 5
            five,
            // 5 -> 2
            two,
            // 2 -> 3
            three,
            // 3 -> 2
            two,
            // 2 -> 4
            four,
            // 4 -> 5
            five,
            // 5 -> 3
            three,
            // 3 -> 5
            five,
            // 5 -> 4
            four,
            // 4 -> 3
            three,
            // 3 -> 4
            four,
            // 4 -> 2
            two,
            // 2 -> 5
            five,
            // 5 -> 1
            one
        )

        var stateA by mutableStateOf(one[0])
        var stateB by mutableStateOf(one[1])
        var stateC by mutableStateOf(one[2])
        var stateD by mutableStateOf(one[3])
        val a = object {
            val value get() = stateA
        }
        val b = object {
            val value get() = stateB
        }
        val c = object {
            val value get() = stateC
        }
        val d = object {
            val value get() = stateD
        }

        compose {
            ExpectValue(
                when {
                    remember { a }.value -> 1
                    remember { b }.value -> 2
                    remember { c }.value -> 3
                    remember { d }.value -> 4
                    else -> 5
                },
                when {
                    stateA -> 1
                    stateB -> 2
                    stateC -> 3
                    stateD -> 4
                    else -> 5
                }
            )
        }

        for (state in states) {
            stateA = state[0]
            stateB = state[1]
            stateC = state[2]
            stateD = state[3]
            advance()
        }
    }

    @Test
    fun returnFromIfInlineNoinline() = compositionTest {
        var state by mutableStateOf(true)
        compose {
            OuterComposable {
                InlineLinear {
                    if (state) return@OuterComposable
                }
            }
        }

        state = false
        advance()
    }

    @Test
    fun enumParameter() = compositionTest {
        var state by mutableStateOf(TestComposeEnum.A)
        compose {
            EnumParameter(state)
            EnumNullableParameter(if (state == TestComposeEnum.A) state else null)
        }
        validate {
            Text(state.name)
            Text(if (state == TestComposeEnum.A) state.name else "null")
        }

        state = TestComposeEnum.B
        advance()
        revalidate()
    }

    @Test
    fun enumParameterInLambda() = compositionTest {
        var state by mutableStateOf(TestComposeEnum.A)
        compose {
            EnumParameterLambda { state }
        }
        validate {
            Text(state.name)
        }

        state = TestComposeEnum.B
        advance()
        revalidate()
    }

    @Test
    fun varargsInComposable() = compositionTest {
        compose {
            MultipleText("a", "b", "c")
            MultipleText()
        }
        validate {
            Text("a")
            Text("b")
            Text("c")
        }
    }

    @Test
    fun varargsInRestartableComposable() = compositionTest {
        val state1 = mutableStateOf(Unit, neverEqualPolicy())
        var counter = 0
        compose {
            RestartableVararg(state1) { counter++ }
        }

        assertEquals(1, counter)
        state1.value = Unit
        advance()

        assertEquals(2, counter)
    }

    // this test emulates behavior of Circuit / Molecule which rely on functions being
    // restartable in interfaces
    @Test
    fun interfaceComposableSkips() = compositionTest {
        var innerCounter = 0
        val innerState = mutableIntStateOf(0)
        val presenter = PresenterImpl {
            innerCounter++
            innerState.value
        }

        var counter = 0
        val state = mutableIntStateOf(0)

        compose {
            state.value // read to restart this scope
            counter++
            presenter.Content()
        }
        assertEquals(1, innerCounter)
        assertEquals(1, counter)

        state.value++
        advance()
        assertEquals(1, innerCounter)
        assertEquals(2, counter)

        innerState.value++
        advance()
        assertEquals(2, innerCounter)
        assertEquals(2, counter)
    }

    // A SAM conversion in a composable is remembered like a lambda, otherwise the consumer never skips
    @Test
    fun funInterfaceConversionIsMemoized() = compositionTest {
        val seen = mutableListOf<FunPresenter>()
        val trigger = mutableIntStateOf(0)

        compose {
            trigger.value // read to restart this scope
            // captured: a non-memoized conversion allocates every time; remembered: nothing invalidates
            val captured = remember { "Hello" }
            seen += FunPresenter { Text(captured) }
        }
        assertEquals(1, seen.size)

        trigger.value++
        advance()
        assertEquals(2, seen.size)
        assertSame(seen[0], seen[1])
    }

    // `@DontMemoize` keeps the conversion out of memoization, as for a lambda: a new instance every time
    @Test
    fun funInterfaceConversionWithDontMemoizeIsNotMemoized() = compositionTest {
        val seen = mutableListOf<FunPresenter>()
        val trigger = mutableIntStateOf(0)

        compose {
            trigger.value // read to restart this scope
            val captured = remember { "Hello" }
            seen += FunPresenter @DontMemoize { Text(captured) }
        }
        assertEquals(1, seen.size)

        trigger.value++
        advance()
        assertEquals(2, seen.size)
        assertNotSame(seen[0], seen[1])
    }

    // Same for a non-composable fun interface
    @Test
    fun samConversionWithDontMemoizeIsNotMemoized() = compositionTest {
        val seen = mutableListOf<FunListener>()
        val trigger = mutableIntStateOf(0)

        compose {
            trigger.value // read to restart this scope
            val captured = remember { "Hello" }
            seen += FunListener @DontMemoize { captured.length }
        }
        assertEquals(1, seen.size)

        trigger.value++
        advance()
        assertEquals(2, seen.size)
        assertNotSame(seen[0], seen[1])
    }

    // A conversion in an inline function is copied to each call site, with the reified type substituted
    // and the crossinline lambda inlined into the implementation
    @Test
    fun funInterfaceInInlineFunction() = compositionTest {
        compose {
            makeReifiedPresenter<String>().Content()
            makeDecoratedPresenter { "decorated" }.Content()
        }
        validate {
            Text("String")
            Text("decorated")
        }
    }

    // `FunConsumer<in String>`: the generated `consume` takes `Any`, the body uses `String`, so the
    // implementation narrows it, memoized or not
    @Test
    fun funInterfaceInVarianceNarrowsParameter() = compositionTest {
        val outer: FunConsumer<in String> = FunConsumer { Text(it.uppercase()) }
        compose {
            val inner: FunConsumer<in String> = FunConsumer { Text(it.lowercase()) }
            outer.consume("Hello")
            inner.consume("World")
        }
        validate {
            Text("HELLO")
            Text("world")
        }
    }

    // A conversion in a property initializer captures `this` and a constructor parameter, which
    // memoization doesn't see as captures. Switching to another holder must still show the new one
    @Test
    fun funInterfaceInPropertyInitializerTellsInstancesApart() = compositionTest {
        var holder by mutableStateOf(PresenterHolder("a", "b"))

        compose { ShowPresenters(holder) }
        validate {
            Text("a")
            Text("b")
        }

        holder = PresenterHolder("c", "d")
        advance()
        validate {
            Text("c")
            Text("d")
        }
    }

    // The caller can't tell if the instance changed (it comes from `remember`), so the implementation
    // compares it like a method compares `this`: skips while it's the same, runs for a new one
    @Test
    fun funInterfaceSkipsWhileTheInstanceIsTheSame() = compositionTest {
        val executions = mutableListOf<String>()
        var label by mutableStateOf("a")
        val tick = mutableIntStateOf(0)

        compose {
            tick.value // read to restart this scope
            val text = label
            val presenter = remember(text) {
                FunPresenter {
                    executions += text
                    Text(text)
                }
            }
            presenter.Content()
        }
        validate { Text("a") }

        tick.value++
        advance()
        validate { Text("a") }
        assertEquals(listOf("a"), executions)

        label = "b"
        advance()
        validate { Text("b") }
        assertEquals(listOf("a", "b"), executions)
    }

    // Each instance captures its own `var`: equal values don't make the instances equal
    @Test
    fun funInterfaceCapturingVarRunsTheNewInstance() = compositionTest {
        val tick = mutableIntStateOf(0)
        val relabel = mutableListOf<(String) -> Unit>()
        var presenter by mutableStateOf(varPresenter("a", tick, relabel))

        compose { presenter.Content() }
        validate { Text("a") }

        presenter = varPresenter("a", tick, relabel)
        advance()
        validate { Text("a") }

        relabel[1]("b")
        tick.value++ // read only by the implementation, which restarts alone
        advance()
        validate { Text("b") }
    }

    // A capture-free conversion skips when only the enclosing scope restarts and restarts alone when
    // a state it reads changes. The state is a parameter: reading one from outside is a capture
    @Test
    fun capturelessFunInterfaceSkipsAndRestartsOnItsOwn() = compositionTest {
        capturelessExecutions = 0
        val count = mutableIntStateOf(0)
        val tick = mutableIntStateOf(0)
        var enclosingExecutions = 0

        compose {
            tick.value // read to restart this scope
            enclosingExecutions++
            val consumer = FunConsumer<State<Int>> { state ->
                capturelessExecutions++
                Text("count=${state.value}")
            }
            consumer.consume(count)
        }
        validate { Text("count=0") }
        assertEquals(1, capturelessExecutions)

        tick.value++
        advance()
        validate { Text("count=0") }
        assertEquals(2, enclosingExecutions)
        assertEquals(1, capturelessExecutions)

        count.value++
        advance()
        validate { Text("count=1") }
        assertEquals(2, enclosingExecutions)
        assertEquals(2, capturelessExecutions)
    }

    // A conversion in an `init` block captures a local of the block; two holders must still differ
    @Test
    fun funInterfaceInInitBlockTellsInstancesApart() = compositionTest {
        var holder by mutableStateOf(InitPresenterHolder("a"))

        compose { holder.presenter.Content() }
        validate { Text("a") }

        holder = InitPresenterHolder("c")
        advance()
        validate { Text("c") }
    }

    // regression test for KT-74102
    @Test
    fun conditionInInlineFun() = compositionTest {
        var condition by mutableStateOf<Int?>(null)
        compose {
            // unused, but triggers the bug
            val str1 = condition?.let { stringResource() }.orEmpty()
            val str2 = condition?.let { stringResource() }.orEmpty()

            val text = remember { "str1" }
            Text(text)

            val text1 = remember { "str2" }
            Text(text1)
        }

        validate {
            Text("str1")
            Text("str2")
        }

        condition = 1
        advance()
        revalidate()
    }

    @Test
    fun earlyReturnInKey() = compositionTest {
        compose {
            Text(returnKey("a_key", "first"))

            key("key") {
                Text("before")
                return@compose
                @Suppress("UNREACHABLE_CODE")
                Text("after")
            }
        }

        validate {
            Text("first")
            Text("before")
        }
    }

    // regression test for b/401484249
    @Test
    fun composableCallInArray() = compositionTest {
        var count by mutableIntStateOf(10)
        compose {
            StringArray(count)
            val text = remember { 0 }.toString()
            Text(text)
        }

        validate {
            Text("0")
        }

        count -= 5
        advance()
        revalidate()
    }

    @Test
    fun conditionalCallInMovableGroup() = compositionTest {
        var condition by mutableStateOf(false)
        val states = mutableStateListOf(1)
        compose {
            states.forEach { state ->
                key(state) {
                    if (condition) {
                        val lambda: suspend CoroutineScope.() -> Unit = { use(state) }
                        // This call is load bearing because it doesn't introduce the group
                        // regardless of OptimizeNonSkippingGroups flag (as opposed to remember)
                        LaunchedEffect(state, lambda)
                    }
                    TwoLambdas(
                        lambda1 = { use(states); use(state) },
                        lambda2 = { use(states); use(state) }
                    )
                }
            }
        }

        condition = true
        advance()
    }

    @Test
    fun inlineWithNoinlineDefault() = compositionTest {
        compose {
            inlineWithNoinlineDefault {
                it?.invoke()
            }
            inlineWithNoinlineDefault(
                default = { Text("Not default") }
            ) {
                it?.invoke()
            }
        }
        validate {
            Text("Default")
            Text("Not default")
        }
    }

    // This test ensures that memoization is disabled in `try` expressions. It serves as a
    // regression test against b/419049140.
    @Test
    fun testMemoizationIsDisabledInTryExpressions() = compositionTest {
        fun foo(block: () -> Unit) {}

        compose {
            try {
                if (true) {
                    foo(block = {})
                    throw IllegalArgumentException("")
                }
            } catch (ignored: Exception) {
            }
        }
    }

    // Regression test for b/479646393
    @Test
    fun testInlineSwitchRemembers() = compositionTest {
        var clicked by mutableStateOf(true)

        compose {
            Modifier.thenIf(
                condition = clicked,
                ifTrue = {
                    clickable { clicked = !clicked }
                },
                ifFalse = {
                    remember { mutableStateOf(value = "Mock") }
                    clickable { clicked = !clicked }
                },
            )
        }

        clicked = !clicked
        advance()

        clicked = !clicked
        advance()
    }

    // This test ensures that code that tries to access `Any.$stable` is never generated.
    @Test
    fun testAnyIsUnstable() = compositionTest {
        compose {
            AnyParameter(Any())
        }
    }


    // Regression test for b/509945632
    @Test
    fun testInlineFunctionWith2Lambdas() = compositionTest {
        var elements by mutableStateOf(emptyList<String>())
        var counter = 0
        compose {
            // if lambdas introduce a group, `ReceiveValueGroup` is removed after update
            elements.associateBy({ it }, { it.length })
            ReceiveValueGroup(counter)
        }

        elements = List(100) { "$it" }
        counter += 10
        advance()
    }

    // Regression test for b/509945632
    @Test
    fun testInlineFunctionWith2LambdasComposable() = compositionTest {
        var elements by mutableStateOf(emptyList<String>())
        var counter = 0
        compose {
            // if not wrapped with a group, `ReceiveValueGroup` is removed after update
            elements.associateBy({
                remember { it }
            }, {
                it.length
            })
            ReceiveValueGroup(counter)
        }

        elements = List(100) { "$it" }
        counter += 10
        advance()
    }

    /**
     * This is a regression test against a bug that made it possible for a value of an unstable type
     * to get passed into code that was generated to only expect to receive values of stable types.
     * types. For more details, see https://issuetracker.google.com/issues/511102714.
     */
    @Test
    fun subtypeStabilityNeglectedRegressionTest() = compositionTest {
        val state = mutableStateOf<LoadingState<Unstable>>(LoadingState.Loading)
        val result = mutableStateOf(false)

        compose {
            SubtypeStabilityNeglectedRegressionTestEntrypoint(state.value, result)
        }

        state.value = LoadingState.Content(Unstable())
        advance()
        assertEquals(true, result.value)
    }

    /**
     * This is a regression test against a bug that made it possible for the `$changed` mask passed
     * to [ConsumeChildState] to incorrectly say that the `state` parameter is of an unstable type,
     * causing the function to skip too often. For more details, see
     * https://issuetracker.google.com/issues/522127447.
     */
    @Test
    fun castTargetTypeStabilityNeglectedTest() = compositionTest {
        val state = mutableStateOf<ParentState>(ChildState(0))
        val result = mutableStateOf(false)

        compose {
            CastTargetTypeStabilityNeglectedTestEntrypoint(state.value, result)
        }

        state.value = ChildState(1)
        advance()
        assertEquals(true, result.value)
    }

    /**
     * This is a regression test against a bug that caused miscompilation of cross-module calls to
     * getters and setters. For more details, see https://issuetracker.google.com/issues/537617330.
     */
    @Test
    @OptIn(InternalComposeApi::class)
    fun testComposableTypeRemappingOfExternalGetter() = compositionTest {
        compose {
            val movableContent = MovableContent<Unit> {}
            movableContent.content
        }
    }

    /**
     * This is a regression test against a bug that, in certain cases, prevented execution of
     * non-local `return` statements inside lambdas called from `when` expressions.
     * For more details, see https://issuetracker.google.com/issues/549552317.
     */
    @Test
    @OptIn(InternalComposeApi::class)
    fun testNonLocalReturnFromWhen() = compositionTest {
        val failed = FakeResult(RuntimeException("error"))
        var reachedCodeAfterGuard = false
        var leaked: String? = "guard-not-reached"

        compose {
            Wrapper {
                val value: String = failed.fold(
                    onSuccess = { "Ok" },
                    onFailure = {
                        stringResource()
                        return@Wrapper
                    }
                )
                leaked = value
                reachedCodeAfterGuard = true
            }

            if (reachedCodeAfterGuard) {
                error(
                    "return@Wrapper had no effect and the String-typed `val value` held: $leaked"
                )
            }
        }
    }

    /**
     * This is a regression test against a bug that caused groups to be generated incorrectly
     * whenever a `when` expression had a result that was computed by another `when` expression, and
     * the inner `when` expression had a `@Composable` call in one of its conditions.
     * For more details, see https://issuetracker.google.com/issues/546101628.
     */
    @Test
    fun testComposableCallInWhenConditionNestedInWhenResult() = compositionTest {
        val eligible = mutableStateOf(true)

        compose {
            val enabled = eligible.value && (getCondition() || false)
            val one = remember { 1 }
        }

        eligible.value = false
        advance()
    }

    // Regression test for b/588316326
    @Test
    fun testNestedInlineSwitchReturnsValue() = compositionTest {
        var a by mutableStateOf(true)
        var b by mutableStateOf(true)
        var constResult: String? = null
        var nonConstResult: String? = null

        compose {
            constResult = nestedPickConst(a, b)
            nonConstResult = nestedPickNonConst(a, b)
        }

        assertEquals("y", constResult)
        assertEquals("true:y", nonConstResult)

        b = false
        advance()
        assertEquals("y", constResult)
        assertEquals("true:y", nonConstResult)

        a = false
        b = true
        advance()
        assertEquals("z", constResult)
        assertEquals("false:true:z", nonConstResult)

        b = false
        advance()
        assertEquals("w", constResult)
        assertEquals("false:false:w", nonConstResult)
    }

    private class InitBlockLocalHolder(label: String) {
        val content: @Composable () -> Unit

        init {
            val local = label
            content = { Text(local) }
        }
    }

    private class InitializerLocalHolder(label: String) {
        val content: @Composable () -> Unit = when (val local = label) {
            else -> { { Text(local) } }
        }
    }

    private val topLevelInitializerLocalContent: @Composable () -> Unit = when (val local = "t") {
        else -> { { Text(local) } }
    }

    // Regression test for KT-92190
    // Composable lambda reading a local of an `init` block or a property initializer captures it, so
    // it must not be moved into ComposableSingletons, where the local is out of scope
    @Test
    fun composableLambdaReadsLocalOfInitializer() = compositionTest {
        compose {
            InitBlockLocalHolder("a").content()
            InitBlockLocalHolder("b").content()
            InitializerLocalHolder("c").content()
            InitializerLocalHolder("d").content()
            topLevelInitializerLocalContent()
        }
        validate {
            Text("a")
            Text("b")
            Text("c")
            Text("d")
            Text("t")
        }
    }
}

@Composable
fun stringResource() = "string"

@Composable
fun getCondition() = remember { false }

@NonRestartableComposable
@Composable
fun ReceiveValue(value: Int) {
    val string = remember { "$value" }
    assertEquals(1, string.length)
}

@Composable
fun ReceiveValueGroup(value: Int) {
    val string = remember { "$value" }
    assertEquals(1, string.length)
}

@NonRestartableComposable
@Composable
fun ExpectValue(value: Int, expected: Int) {
    assertEquals(expected, value)
}

class CrossInlineState(content: @Composable () -> Unit = { }) {
    @PublishedApi
    internal var content by mutableStateOf(content)

    inline fun show(crossinline content: @Composable () -> Unit) {
        this.content = { content() }
    }

    @Composable
    fun place() {
        content()
    }
}

public inline fun inlineWithNoinlineDefault(
    noinline default: @Composable (() -> Unit)? = { Text("Default") },
    content: (@Composable (() -> Unit)?) -> Unit,
) {
    content(default)
}

@JvmInline
value class Data(val string: String)

@Composable
fun DefaultValueClass(
    data: Data = Data("Hello"),
) {
    println(data)
}

@Composable
fun OuterComposable(content: @Composable () -> Unit) = content()

enum class TestComposeEnum {
    A, B
}

@Composable
fun EnumParameter(enum: TestComposeEnum) {
    Text(enum.name)
}

@Composable
fun EnumNullableParameter(enum: TestComposeEnum?) {
    Text(enum?.name ?: "null")
}

@Composable
fun EnumParameterLambda(enum: () -> TestComposeEnum) {
    Text(enum().name)
}

@Composable
fun returnKey(key: String, value: String): String {
    key(key) {
        return value
    }
}

@Composable
fun MultipleText(vararg strings: String = emptyArray()) {
    strings.forEach { Text(it) }
}

@Composable
fun RestartableVararg(vararg states: State<Unit> = emptyArray(), invoke: () -> Unit) {
    invoke()
    for (state in states) {
        state.value
    }
}

interface Presenter {
    @Composable
    fun Content()
}

class PresenterImpl(
    private val onCompose: () -> Unit,
) : Presenter {
    @Composable
    override fun Content() {
        onCompose()
        Text("Hello")
    }
}

@Composable
fun StringArray(count: Int) =
    Array(count) {
        TwoRemembers()
    }

@Composable
fun TwoRemembers(): String {
    val string = remember { "string" }
    val string2 by remember { mutableStateOf(string) }
    return string2
}

@Composable
fun TwoLambdas(
    lambda1: () -> Unit,
    lambda2: (Int) -> Unit,
) {
    use(lambda1)
    use(lambda2)
}

private fun use(value: Any?) {}

private object Modifier

private inline fun Modifier.thenIf(
    condition: Boolean,
    ifFalse: Modifier.() -> Modifier,
    ifTrue: Modifier.() -> Modifier,
) = if (condition) {
    ifTrue()
} else {
    ifFalse()
}

private fun Modifier.clickable(f: () -> Unit): Modifier = this

@Composable
fun AnyParameter(any: Any = Any()) {
    use(any)
}

internal class Unstable {
    @Suppress("unused")
    var x: Int = 0
}

internal sealed class LoadingState<T> {
    data object Loading : LoadingState<Unstable>()
    data class Content<T : Any>(var data: T) : LoadingState<T>()
}

@Composable
internal fun <T> LoadingContent(state: LoadingState<T>, result: MutableState<Boolean>) {
    LaunchedEffect(state) {
        if (state is LoadingState.Content<*>) {
            result.value = true
        }
    }
}

internal open class ParentState

internal class ChildState(val value: Int) : ParentState()

// This function and [ChildState] need to be in the same file so that the stability of [ChildState]
// is `Stability.Stable` from the perspective of this function.
@Composable
internal fun ConsumeChildState(state: ChildState, result: MutableState<Boolean>) {
    LaunchedEffect(state) {
        if (state.value > 0) {
            result.value = true
        }
    }
}

@Composable
fun Wrapper(content: @Composable () -> Unit) {
    content()
}

inline fun <reified T : Any> makeReifiedPresenter(): FunPresenter = FunPresenter {
    Text(T::class.simpleName!!)
}

inline fun makeDecoratedPresenter(crossinline text: () -> String): FunPresenter = FunPresenter {
    Text(text())
}

class PresenterHolder(parameter: String, private val property: String) {
    // captures the constructor parameter
    val byParameter = FunPresenter { Text(parameter) }

    // captures the instance
    val byInstance = FunPresenter { Text(property) }
}

@Composable
fun ShowPresenters(holder: PresenterHolder) {
    holder.byParameter.Content()
    holder.byInstance.Content()
}

class InitPresenterHolder(label: String) {
    val presenter: FunPresenter

    init {
        val local = label
        presenter = FunPresenter { Text(local) }
    }
}

fun varPresenter(label: String, tick: State<Int>, relabel: MutableList<(String) -> Unit>): FunPresenter {
    var current = label
    relabel += { current = it }
    return FunPresenter {
        tick.value
        Text(current)
    }
}

// Counted by the capture-free conversion in capturelessFunInterfaceSkipsAndRestartsOnItsOwn
var capturelessExecutions = 0

class FakeResult(val value: Exception?) {
    inline fun fold(
        onSuccess: () -> String,
        onFailure: (exception: Exception) -> String,
    ): String {
        return when (value) {
            null -> onSuccess()
            else -> onFailure(value)
        }
    }
}

private inline fun <R> pick(c: Boolean, t: () -> R, f: () -> R): R = if (c) t() else f()

@Composable
private fun nestedPickConst(a: Boolean, b: Boolean): String =
    pick(a, { "y" }, { pick(b, { "z" }, { "w" }) })

@Composable
private fun nestedPickNonConst(a: Boolean, b: Boolean): String =
    pick(a, { "$a:y" }, { pick(b, { "$a:$b:z" }, { "$a:$b:w" }) })
