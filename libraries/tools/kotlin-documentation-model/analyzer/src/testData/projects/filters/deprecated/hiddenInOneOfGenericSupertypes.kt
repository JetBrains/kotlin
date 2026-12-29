// MODULE: main
// FILE: test/Child.kt
package test

interface Hidden<T> {
    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    fun f(t: T)

    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    val p: Any

    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    fun hiddenInBoth(t: T)
}

interface Visible<T> {
    fun f(t: T)

    val p: String

    @Deprecated("hidden", level = DeprecationLevel.HIDDEN)
    fun hiddenInBoth(t: T)
}

interface HiddenAndVisible<T> : Hidden<T>, Visible<T>

interface VisibleAndHidden<T> : Visible<T>, Hidden<T>

interface ChildOfHiddenAndVisible : HiddenAndVisible<String>

interface ChildOfVisibleAndHidden : VisibleAndHidden<String>
