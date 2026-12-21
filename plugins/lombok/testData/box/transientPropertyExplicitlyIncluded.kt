// ISSUE: KT-92828
// WITH_STDLIB
// IGNORE_BACKEND: JVM
// Fails with explicitly included transient property is ignored, as per issue

// FILE: J1.java

import lombok.EqualsAndHashCode;

@EqualsAndHashCode
public class J1 {
    @EqualsAndHashCode.Include transient int kept;
    public J1(int kept) { this.kept = kept; }
}

// FILE: J3.java

import lombok.EqualsAndHashCode;

@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class J3 {
    @EqualsAndHashCode.Include int id;
    @EqualsAndHashCode.Include transient int kept;
    public J3(int id, int kept) { this.id = id; this.kept = kept; }
}

// FILE: kotlinxSerializationTransient.kt

package kotlinx.serialization

import kotlin.annotation.AnnotationTarget

@Target(AnnotationTarget.PROPERTY)
annotation class Transient

// FILE: test.kt

import lombok.Data
import lombok.EqualsAndHashCode
import lombok.ToString
import kotlin.properties.Delegates

// Explicitly included transient properties must be compared.

@EqualsAndHashCode class C1(@EqualsAndHashCode.Include @Transient var kept: Int)
@Data class C2(@EqualsAndHashCode.Include @Transient var kept: Int)

@EqualsAndHashCode class C4 { @EqualsAndHashCode.Include @Transient var kept: Int = 0 }
@EqualsAndHashCode class C5(@EqualsAndHashCode.Include @field:Transient var kept: Int)
@EqualsAndHashCode class C6(@EqualsAndHashCode.Include @Transient val kept: Int)
@EqualsAndHashCode class C7 { @EqualsAndHashCode.Include @Transient lateinit var kept: String }
@EqualsAndHashCode class C8(@EqualsAndHashCode.Include @Transient private var kept: Int)
@EqualsAndHashCode class C9(@EqualsAndHashCode.Include @JvmField @Transient var kept: Int)
@EqualsAndHashCode class C10 { @EqualsAndHashCode.Include @Transient var kept: Int = 0; get() = field; set(v) { field = v } }
@EqualsAndHashCode class C11(@EqualsAndHashCode.Include @Transient var `$kept`: Int)
@EqualsAndHashCode class C35 { @delegate:EqualsAndHashCode.Include @delegate:Transient var kept: Int by Delegates.notNull() }

@EqualsAndHashCode class C12(@EqualsAndHashCode.Include @Transient var kept: Int?)
@EqualsAndHashCode class C13(@EqualsAndHashCode.Include @Transient var kept: String)
@EqualsAndHashCode class C14<T>(@EqualsAndHashCode.Include @Transient var kept: T)
@EqualsAndHashCode class C15(@EqualsAndHashCode.Include @Transient var kept: IntArray)

@EqualsAndHashCode class C21(@EqualsAndHashCode.Include @Transient var kept: Int, val id: Int)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
class C16(@EqualsAndHashCode.Include val id: Int, @EqualsAndHashCode.Include @Transient var kept: Int)

@EqualsAndHashCode open class C18(@EqualsAndHashCode.Include @Transient var kept: Int)
class Outer19 { @EqualsAndHashCode class C19(@EqualsAndHashCode.Include @Transient var kept: Int) }

@EqualsAndHashCode open class P20(@EqualsAndHashCode.Include @Transient var kept: Int)
@EqualsAndHashCode(callSuper = true) class C20(kept: Int, val extra: Int) : P20(kept)
@EqualsAndHashCode abstract class P27(@EqualsAndHashCode.Include @Transient var kept: Int)
@EqualsAndHashCode(callSuper = true) class C27(kept: Int) : P27(kept)

@EqualsAndHashCode class C22(@EqualsAndHashCode.Include @Transient var kept: Int)

// Must keep working.

@EqualsAndHashCode class C30(@EqualsAndHashCode.Include var kept: Int)
@EqualsAndHashCode class C33(@EqualsAndHashCode.Include @Volatile var kept: Int)
@EqualsAndHashCode class C41(@EqualsAndHashCode.Include @kotlinx.serialization.Transient var kept: Int)
@ToString class C34(@ToString.Include @Transient var kept: Int)
@Data class C38(@EqualsAndHashCode.Include @Transient var kept: Int)
@EqualsAndHashCode class C36(@Transient var skipped: Int)
@EqualsAndHashCode class C31(val id: Int, @Transient var skipped: Int)
@EqualsAndHashCode class C32(val id: Int, @EqualsAndHashCode.Exclude @Transient var skipped: Int)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
class C39(@EqualsAndHashCode.Include val id: Int, @Transient var skipped: Int)
@EqualsAndHashCode class C42(val id: Int) { @delegate:Transient var skipped: Int by Delegates.notNull() }
@EqualsAndHashCode class C43(val id: Int) { var other: Int by Delegates.notNull() }

private fun differ(name: String, a: Any, b: Any): String? =
    if (a == b) "Fail $name: explicitly included transient property is ignored" else null

private fun same(name: String, a: Any, b: Any): String? =
    if (a != b || a.hashCode() != b.hashCode()) "Fail $name: expected equal objects" else null

fun box(): String {
    differ("J1", J1(1), J1(2))?.let { return it }
    differ("J3", J3(0, 1), J3(0, 2))?.let { return it }

    differ("C1", C1(1), C1(2))?.let { return it }
    differ("C2", C2(1), C2(2))?.let { return it }
    differ("C4", C4().apply { kept = 1 }, C4().apply { kept = 2 })?.let { return it }
    differ("C5", C5(1), C5(2))?.let { return it }
    differ("C6", C6(1), C6(2))?.let { return it }
    differ("C7", C7().apply { kept = "a" }, C7().apply { kept = "b" })?.let { return it }
    differ("C8", C8(1), C8(2))?.let { return it }
    differ("C9", C9(1), C9(2))?.let { return it }
    differ("C10", C10().apply { kept = 1 }, C10().apply { kept = 2 })?.let { return it }
    differ("C11", C11(1), C11(2))?.let { return it }
    differ("C35", C35().apply { kept = 1 }, C35().apply { kept = 2 })?.let { return it }

    differ("C12", C12(1), C12(null))?.let { return it }
    differ("C13", C13("a"), C13("b"))?.let { return it }
    differ("C14", C14("a"), C14("b"))?.let { return it }
    differ("C15", C15(intArrayOf(1)), C15(intArrayOf(2)))?.let { return it }

    differ("C21", C21(1, 0), C21(2, 0))?.let { return it }
    differ("C16", C16(0, 1), C16(0, 2))?.let { return it }

    differ("C18", C18(1), C18(2))?.let { return it }
    differ("C19", Outer19.C19(1), Outer19.C19(2))?.let { return it }
    differ("C20", C20(1, 0), C20(2, 0))?.let { return it }
    differ("C27", C27(1), C27(2))?.let { return it }

    if (hashSetOf(C22(1), C22(2)).size != 2) return "Fail C22: hashSet"
    if (mapOf(C22(1) to "a", C22(2) to "b").size != 2) return "Fail C22: map"

    differ("C30", C30(1), C30(2))?.let { return it }
    differ("C33", C33(1), C33(2))?.let { return it }
    differ("C41", C41(1), C41(2))?.let { return it }
    if (C34(1).toString() != "C34(kept=1)") return "Fail C34: ${C34(1)}"
    if (C38(1).toString() != "C38(kept=1)") return "Fail C38: ${C38(1)}"
    differ("C38", C38(1), C38(2))?.let { return it }

    same("C36", C36(1), C36(2))?.let { return it }
    same("C31", C31(0, 1), C31(0, 2))?.let { return it }
    if (C31(1, 0) == C31(2, 0)) return "Fail C31: id is ignored"
    same("C32", C32(0, 1), C32(0, 2))?.let { return it }
    same("C39", C39(0, 1), C39(0, 2))?.let { return it }
    same("C42", C42(0).apply { skipped = 1 }, C42(0).apply { skipped = 2 })?.let { return it }
    if (C43(0).apply { other = 1 } == C43(0).apply { other = 2 }) return "Fail C43: delegated property is ignored"

    return "OK"
}
