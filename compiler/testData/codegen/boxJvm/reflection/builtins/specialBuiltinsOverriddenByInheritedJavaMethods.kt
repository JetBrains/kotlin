// TARGET_BACKEND: JVM
// WITH_REFLECT
// FULL_JDK
// FILE: test/Base.java
package test;

public class Base {
    public boolean contains(Object o) {
        return "Base".equals(o);
    }

    public int size() {
        return 1;
    }

    public String remove(int index) {
        return "Base" + index;
    }
}

// FILE: test/CharSequenceBase.java
package test;

public class CharSequenceBase {
    public char charAt(int index) {
        return 'B';
    }

    public int length() {
        return 4;
    }
}

// FILE: test/JavaCollection.java
package test;

import java.util.*;

public class JavaCollection extends Base implements Collection<String> {
    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public Iterator<String> iterator() {
        return null;
    }

    @Override
    public Object[] toArray() {
        return null;
    }

    @Override
    public <T> T[] toArray(T[] a) {
        return null;
    }

    @Override
    public boolean add(String s) {
        return false;
    }

    @Override
    public boolean remove(Object o) {
        return false;
    }

    @Override
    public boolean containsAll(Collection<?> c) {
        return false;
    }

    @Override
    public boolean addAll(Collection<? extends String> c) {
        return false;
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        return false;
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        return false;
    }

    @Override
    public void clear() {
    }
}

// FILE: test/JavaList.java
package test;

public abstract class JavaList extends Base implements java.util.List<String> {
}

// FILE: test/JavaCharSequence.java
package test;

public class JavaCharSequence extends CharSequenceBase implements CharSequence {
    @Override
    public CharSequence subSequence(int start, int end) {
        return null;
    }
}

// FILE: box.kt
package test

import kotlin.reflect.KCallable
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

abstract class KotlinSubclassOfJavaList : JavaList()

class KotlinSubclassOfJavaCharSequence : JavaCharSequence()

private fun check(expected: List<String>, klass: KClass<*>) {
    val names = setOf("contains", "size", "remove", "removeAt", "charAt", "get", "length")
    assertEquals(
        expected,
        klass.members.filter { it.name in names }.map { it.toString() }.sorted(),
    )
}

private fun KClass<*>.member(name: String): KCallable<*> =
    members.single { it.name == name }

fun box(): String {
    check(
        listOf(
            "fun test.JavaCollection.contains(kotlin.String!): kotlin.Boolean",
            "fun test.JavaCollection.remove(kotlin.Int): kotlin.String!",
            "fun test.JavaCollection.remove(kotlin.String!): kotlin.Boolean",
            "val test.JavaCollection.size: kotlin.Int",
        ),
        JavaCollection::class,
    )
    val collection = JavaCollection()
    assertEquals(true, JavaCollection::class.member("contains").call(collection, "Base"))
    assertEquals(false, JavaCollection::class.member("contains").call(collection, ""))
    assertEquals(1, JavaCollection::class.member("size").call(collection))
    assertEquals(true, JavaCollection::contains.call(collection, "Base"))

    for (klass in listOf(JavaList::class, KotlinSubclassOfJavaList::class)) {
        val name = klass.qualifiedName
        check(
            listOf(
                "fun $name.contains(kotlin.String!): kotlin.Boolean",
                "fun $name.get(kotlin.Int): kotlin.String!",
                "fun $name.remove(kotlin.String!): kotlin.Boolean",
                "fun $name.removeAt(kotlin.Int): kotlin.String!",
                "val $name.size: kotlin.Int",
            ),
            klass,
        )
        assertTrue(klass.member("get").isAbstract)
        assertTrue(klass.member("remove").isAbstract)
    }

    for (klass in listOf(JavaCharSequence::class, KotlinSubclassOfJavaCharSequence::class)) {
        val name = klass.qualifiedName
        check(
            listOf(
                "fun $name.get(kotlin.Int): kotlin.Char",
                "val $name.length: kotlin.Int",
            ),
            klass,
        )
        val charSequence = if (klass == JavaCharSequence::class) JavaCharSequence() else KotlinSubclassOfJavaCharSequence()
        assertEquals(4, klass.member("length").call(charSequence))
        assertTrue((klass.member("get") as KFunction<*>).isOperator)
    }
    assertEquals(4, KotlinSubclassOfJavaCharSequence::length.get(KotlinSubclassOfJavaCharSequence()))
    assertFalse(JavaCharSequence::class.member("get").isAbstract)

    return "OK"
}
