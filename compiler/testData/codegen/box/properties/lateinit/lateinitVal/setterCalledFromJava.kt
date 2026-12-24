// LANGUAGE: +LateinitVals
// TARGET_BACKEND: JVM
// WITH_STDLIB
// FILE: lib.kt

class Holder {
    lateinit val plain: String

    @set:JvmName("assign")
    lateinit val renamed: String

    companion object {
        @JvmStatic
        @set:JvmName("assignStatic")
        lateinit val static: String
    }
}

// FILE: facade.kt

@file:JvmName("Facade")

@set:JvmName("assignTopLevel")
lateinit val topLevel: String

// FILE: JavaCaller.java

public class JavaCaller {
    public static void assignAll(Holder holder) {
        holder.setPlain("J");
        holder.assign("O");
        Holder.assignStatic("K");
        Facade.assignTopLevel("!");
    }

    public static boolean secondAssignmentThrows(Holder holder) {
        try {
            holder.setPlain("again");
        } catch (Throwable e) {
            return true;
        }
        return false;
    }
}

// FILE: main.kt

fun box(): String {
    val holder = Holder()
    JavaCaller.assignAll(holder)
    if (!JavaCaller.secondAssignmentThrows(holder)) return "FAIL: no exception on the second assignment from Java"

    val result = holder.plain + holder.renamed + Holder.static + topLevel
    return if (result == "JOK!") "OK" else "FAIL: $result"
}
