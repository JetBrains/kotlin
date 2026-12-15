// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals
import kotlin.test.assertNotSame

// `toBuilder = true` has to be on every class of the hierarchy, as in Lombok.
@SuperBuilder(toBuilder = true)
open class Person(val name: String, val age: Int)

@SuperBuilder(toBuilder = true)
class Student(name: String, age: Int, val school: String) : Person(name, age)

@SuperBuilder(toBuilder = true)
abstract class Document(val title: String)

@SuperBuilder(toBuilder = true)
class Letter(title: String, val recipient: String) : Document(title)

fun box(): String {
    val student = Student.builder().name("Ann").age(20).school("MIT").build()
    val studentBuilder: Student.StudentBuilder<*, *> = student.toBuilder()

    val copy = studentBuilder.build()
    assertNotSame(student, copy)
    assertEquals("Ann", copy.name)
    assertEquals(20, copy.age)
    assertEquals("MIT", copy.school)

    val older = student.toBuilder().age(21).build()
    assertEquals("Ann", older.name)
    assertEquals(21, older.age)
    assertEquals("MIT", older.school)
    assertEquals(20, student.age)

    val person = Person.builder().name("Bob").age(30).build()
    val renamed = person.toBuilder().name("Rob").build()
    assertEquals("Rob", renamed.name)
    assertEquals(30, renamed.age)

    // `toBuilder()` called through the parent type still produces a builder of the runtime class.
    val asPerson: Person = student
    val rebuilt = asPerson.toBuilder().name("Kate").build()
    assertEquals<Class<*>>(Student::class.java, rebuilt.javaClass)
    assertEquals("Kate", rebuilt.name)
    assertEquals("MIT", (rebuilt as Student).school)

    val letter = Letter.builder().title("Hi").recipient("Sam").build()
    val document: Document = letter
    val readdressed = document.toBuilder().title("Hello").build()
    assertEquals("Hello", readdressed.title)
    assertEquals("Sam", (readdressed as Letter).recipient)

    return "OK"
}
