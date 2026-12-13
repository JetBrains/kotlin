import kotlin.test.*
import lib.*

@Test
fun runTest() {
    Derived.y
    assertEquals(expectedInitLog(), initLog)
}
