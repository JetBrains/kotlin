package samples.misc

import samples.*
import kotlin.test.*

class Preconditions {

    @Sample
    @Suppress("UNUSED_VARIABLE")
    fun failWithError() {
        val name: String? = null

        assertFailsWith<IllegalStateException> { val nonNullName = name ?: error("Name is missing") }
    }

    @Sample
    fun failRequireWithLazyMessage() {

        fun getIndices(count: Int): List<Int> {
            require(count >= 0) { "Count must be non-negative, was $count" }
            // ...
            return List(count) { it + 1 }
        }

        try {
            getIndices(-1)
        } catch (e: IllegalArgumentException) {
            assertPrints(e.message!!, "Count must be non-negative, was -1")
        }

        assertPrints(getIndices(3), "[1, 2, 3]")
    }

    @Sample
    fun failRequireWithoutLazyMessage() {

        fun getIndices(count: Int): List<Int> {
            require(count >= 0)
            // ...
            return List(count) { it + 1 }
        }

        try {
            getIndices(-1)
        } catch (e: IllegalArgumentException) {
            assertPrints(e.message!!, "Failed requirement.")
        }

        assertPrints(getIndices(3), "[1, 2, 3]")
    }

    @Sample
    fun failRequireNotNullWithLazyMessage() {

        fun printRequiredParam(params: Map<String, String?>) {
            val required: String = requireNotNull(params["required"]) { "Required value must be non-null" } // returns a non-null value
            println(required)
            // ...
        }

        fun printRequiredParamByUpperCase(params: Map<String, String?>) {
            val requiredParam: String? = params["required"]
            requireNotNull(requiredParam) { "Required value must be non-null" }
            // now requiredParam is smartcast to String so that it is unnecessary to use the safe call(?.)
            println(requiredParam.uppercase())
        }

        val params: MutableMap<String, String?> = mutableMapOf("required" to null)
        assertFailsWith<IllegalArgumentException> { printRequiredParam(params) }
        assertFailsWith<IllegalArgumentException> { printRequiredParamByUpperCase(params) }

        params["required"] = "non-empty-param"
        printRequiredParam(params) // prints "non-empty-param"
        printRequiredParamByUpperCase(params) // prints "NON-EMPTY-PARAM"
    }

    @Suppress("ARGUMENT_TYPE_MISMATCH") // TODO: remove
    @Sample
    fun failRequireNotErrorWithLazyMessage() {

        val userIdsToLogins = mapOf(15 to "John", 23 to "Mary")
        fun userLoginById(id: Int): String | UnknownUser {
            val login = userIdsToLogins[id]
            if (login != null) return login
            return UnknownUser(id)
        }

        fun greetUser(id: Int) {
            val userName = requireNotError<String, UnknownUser>/* TODO: remove explicit generic parameters */(userLoginById(id)) { "Can't greet an unknown user" }
            assertPrints("Mary", userName)
        }

        assertFailsWith<IllegalArgumentException> { greetUser(-1) }

        greetUser(23)
    }

    @Sample
    fun failCheckWithLazyMessage() {

        var someState: String? = null
        fun getStateValue(): String {
            val state = checkNotNull(someState) { "State must be set beforehand" }
            check(state.isNotEmpty()) { "State must be non-empty" }
            // ...
            return state
        }

        assertFailsWith<IllegalStateException> { getStateValue() }

        someState = ""
        assertFailsWith<IllegalStateException> { getStateValue() }

        someState = "non-empty-state"
        assertPrints(getStateValue(), "non-empty-state")
    }

    @Suppress("ARGUMENT_TYPE_MISMATCH") // TODO: remove
    @Sample
    fun failCheckNotErrorWithLazyMessage() {

        var connectedToNetwork = false
        fun openPage(url: String): String | NetworkError =
            if (connectedToNetwork) "<the body of $url>" else NetworkError
        fun openExampleCom(): String {
            val requestResult = openPage("https://example.com/")
            val pageContents = checkNotError<String, NetworkError>/* TODO: remove explicit generic parameters */(requestResult) { "Check your connection" }
            return pageContents
        }

        assertFailsWith<IllegalStateException> { openExampleCom() }

        connectedToNetwork = true
        assertPrints(openExampleCom(), "<the body of https://example.com/>")
    }

    // TODO: make into local classes to support running the samples on play.kotlinlang.org
    private error class UnknownUser(val id: Int)
    private error object NetworkError
}
