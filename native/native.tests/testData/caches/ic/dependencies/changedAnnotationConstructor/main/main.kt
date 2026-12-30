import kotlin.test.*
import user.*

@Test
fun runTest() {
    assertEquals(42, Holder().answer())
    assertEquals(42, nestedAnswer())
}
