// ISSUE: KT-86149

import lombok.experimental.SuperBuilder
import kotlin.test.assertEquals

@SuperBuilder
open class Employee(val name: String, val salary: Int)

@SuperBuilder
class Manager(name: String, salary: Int, val reports: Int) : Employee(name, salary)

@SuperBuilder
class Engineer(name: String, salary: Int, val language: String) : Employee(name, salary)

fun box(): String {
    val manager = Manager.builder().name("Ann").salary(100).reports(5).build()
    val engineer = Engineer.builder().language("Kotlin").salary(90).name("Bob").build()

    assertEquals("Ann", manager.name)
    assertEquals(100, manager.salary)
    assertEquals(5, manager.reports)

    assertEquals("Bob", engineer.name)
    assertEquals(90, engineer.salary)
    assertEquals("Kotlin", engineer.language)

    val staff: List<Employee> = listOf(manager, engineer, Employee.builder().name("Carl").salary(50).build())
    assertEquals(240, staff.sumOf { it.salary })

    return "OK"
}
