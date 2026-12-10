// TARGET_BACKEND: JVM
// LANGUAGE: +CompanionBlocks
// WITH_REFLECT

// FILE: declarations.kt
@Target(AnnotationTarget.FIELD)
annotation class FieldMarker(val value: String)

@Target(AnnotationTarget.PROPERTY)
annotation class PropertyMarker(val value: String)

annotation class Members(val x: Int) {
    companion {
        const val CONST = 42
        const val CONST_STRING = "const"

        @FieldMarker("field")
        const val FIELD_ANNOTATED = 1

        @PropertyMarker("property")
        const val PROPERTY_ANNOTATED = 2
    }
}

annotation class ConstInBoth {
    companion {
        const val BLOCK = "block"
    }

    companion object {
        const val OBJECT = "object"
    }
}

annotation class Proxied(val value: String = DEFAULT) {
    companion {
        const val DEFAULT = "default"

        @PropertyMarker("proxied")
        const val ANNOTATED = 1
    }
}

@Proxied
fun first() {}

@Proxied(Proxied.DEFAULT)
fun second() {}

@Proxied(Proxied.DEFAULT + "!")
fun other() {}

// FILE: J.java
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public class J {
    @Members(x = Members.CONST + 1)
    public static void annotatedFromJava() {}

    private static String fromSwitch(String value) {
        switch (value) {
            case Members.CONST_STRING: return "matched";
            case ConstInBoth.BLOCK: return "block";
            default: return "default";
        }
    }

    private static String expectPublicStaticFinal(Class<?> clazz, String name) throws Exception {
        Field field = clazz.getDeclaredField(name);
        int modifiers = field.getModifiers();
        if (!Modifier.isPublic(modifiers) || !Modifier.isStatic(modifiers) || !Modifier.isFinal(modifiers)) {
            return "fail: " + clazz.getSimpleName() + "." + name + " is not public static final: " + Modifier.toString(modifiers);
        }
        return null;
    }

    public static String test() throws Exception {
        if (Members.CONST != 42) return "fail: Members.CONST";
        if (!Members.CONST_STRING.equals("const")) return "fail: Members.CONST_STRING";
        if (Members.FIELD_ANNOTATED != 1) return "fail: Members.FIELD_ANNOTATED";
        if (Members.PROPERTY_ANNOTATED != 2) return "fail: Members.PROPERTY_ANNOTATED";
        if (!ConstInBoth.BLOCK.equals("block")) return "fail: ConstInBoth.BLOCK";
        if (!ConstInBoth.OBJECT.equals("object")) return "fail: ConstInBoth.OBJECT";

        String result;
        if ((result = expectPublicStaticFinal(Members.class, "CONST")) != null) return result;
        if ((result = expectPublicStaticFinal(Members.class, "CONST_STRING")) != null) return result;
        if ((result = expectPublicStaticFinal(Members.class, "FIELD_ANNOTATED")) != null) return result;
        if ((result = expectPublicStaticFinal(Members.class, "PROPERTY_ANNOTATED")) != null) return result;
        if ((result = expectPublicStaticFinal(ConstInBoth.class, "BLOCK")) != null) return result;
        if ((result = expectPublicStaticFinal(ConstInBoth.class, "OBJECT")) != null) return result;

        Members fromJava = J.class.getMethod("annotatedFromJava").getAnnotation(Members.class);
        if (fromJava == null || fromJava.x() != 43) return "fail: @Members(x = Members.CONST + 1) from Java";
        if (!fromSwitch("const").equals("matched")) return "fail: Members.CONST_STRING in switch";
        if (!fromSwitch("block").equals("block")) return "fail: ConstInBoth.BLOCK in switch";

        FieldMarker fieldMarker = Members.class.getDeclaredField("FIELD_ANNOTATED").getAnnotation(FieldMarker.class);
        if (fieldMarker == null || !fieldMarker.value().equals("field")) return "fail: @FieldMarker on Members.FIELD_ANNOTATED";

        return "OK";
    }
}

// FILE: box.kt
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.primaryConstructor

@Members(Members.CONST)
fun annotatedWithConst() {}

fun testProxies(): String? {
    val first = ::first.findAnnotation<Proxied>() ?: return "fail: no @Proxied on first"
    val second = ::second.findAnnotation<Proxied>() ?: return "fail: no @Proxied on second"
    val other = ::other.findAnnotation<Proxied>() ?: return "fail: no @Proxied on other"
    if (first.value != Proxied.DEFAULT) return "fail: default argument: ${first.value}"
    if (other.value != "default!") return "fail: explicit argument: ${other.value}"

    val reflectInstance = Proxied::class.primaryConstructor!!.callBy(emptyMap())
    val reflectOther = Proxied::class.primaryConstructor!!.call("default!")
    val instance = Proxied()
    val all = listOf(first, second, reflectInstance, instance)

    for (a in all) {
        for (b in all) {
            if (a != b) return "fail: $a != $b"
        }
        if (a.hashCode() != first.hashCode()) return "fail: hashCode of $a"
        if (!a.toString().contains(Proxied.DEFAULT)) return "fail: toString: $a"
        for (different in listOf(other, reflectOther, Proxied("default!"))) {
            if (a == different || different == a) return "fail: $a == $different"
        }
    }
    return null
}

fun box(): String {
    testProxies()?.let { return it }

    val argument = ::annotatedWithConst.findAnnotation<Members>()?.x
    if (argument != Members.CONST) return "fail: @Members(Members.CONST) argument: $argument"

    return J.test()
}
